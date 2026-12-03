package com.example.data

import com.example.model.SpeedPhase
import com.example.model.SpeedTestState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

class SpeedTestManager {

    companion object {
        private const val DOWNLOAD_DURATION_MS = 6_500L
        private const val UPLOAD_DURATION_MS = 5_500L
        private const val SAMPLE_INTERVAL_MS = 100L
        private const val WINDOW_MS = 700L

        private val PING_TARGETS = listOf(
            PingTarget("Cloudflare Edge", "https://speed.cloudflare.com/cdn-cgi/trace", "1.1.1.1", 443),
            PingTarget("Cloudflare DNS", "https://1.1.1.1/cdn-cgi/trace", "1.0.0.1", 443),
            PingTarget("AliDNS Global", "https://dns.alidns.com/resolve?name=example.com", "223.5.5.5", 443),
            PingTarget("Google Public", "https://www.gstatic.com/generate_204", "8.8.8.8", 443)
        )

        private val DOWNLOAD_URLS = listOf(
            "https://speed.cloudflare.com/__down?bytes=25000000",
            "https://speed.cloudflare.com/__down?bytes=50000000",
            "https://proof.ovh.net/files/10Mb.dat",
            "https://cachefly.cachefly.net/10mb.test",
            "https://speed.hetzner.de/10MB.bin"
        )

        private val UPLOAD_URLS = listOf(
            "https://speed.cloudflare.com/__up",
            "https://httpbin.org/post",
            "https://postman-echo.com/post"
        )

        fun calculateThroughputMbps(bytes: Long, durationMs: Long): Float {
            if (bytes <= 0L || durationMs <= 0L) return 0f
            val seconds = durationMs / 1000f
            val bitsPerSecond = (bytes * 8f) / seconds
            return bitsPerSecond / 1_000_000f
        }
    }

    private data class PingTarget(
        val label: String,
        val httpUrl: String,
        val host: String,
        val port: Int
    )

    private data class ByteSample(
        val timeMs: Long,
        val totalBytes: Long
    )

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun runSpeedTest(): Flow<SpeedTestState> = channelFlow {
        // 1. Select best server & measure Ping + Jitter smoothly
        var selectedServer = PING_TARGETS.first()
        val latencies = mutableListOf<Long>()
        var attempts = 0
        var failures = 0

        send(
            SpeedTestState(
                phase = SpeedPhase.PINGING,
                progress = 0.02f,
                statusMessage = "Finding optimal test server..."
            )
        )

        // Quick server selection probe
        var bestLatency = Long.MAX_VALUE
        for ((idx, target) in PING_TARGETS.withIndex()) {
            if (!isActive) return@channelFlow
            val rtt = measureSinglePing(target)
            if (rtt > 0L && rtt < bestLatency) {
                bestLatency = rtt
                selectedServer = target
            }
            val currentPing = if (bestLatency == Long.MAX_VALUE) 0L else bestLatency
            send(
                SpeedTestState(
                    phase = SpeedPhase.PINGING,
                    pingMs = currentPing,
                    minPingMs = currentPing,
                    serverLabel = selectedServer.label,
                    progress = 0.03f + (idx + 1) * 0.015f,
                    statusMessage = "Testing latency (${selectedServer.label})..."
                )
            )
            delay(40)
        }

        // Measure 5 ping samples on the chosen target for jitter calculation
        repeat(5) { step ->
            if (!isActive) return@channelFlow
            attempts++
            val rtt = measureSinglePing(selectedServer)
            if (rtt > 0L) {
                latencies.add(rtt)
            } else {
                failures++
            }
            val avgPing = if (latencies.isNotEmpty()) latencies.average().roundToLong() else 0L
            val minPing = latencies.minOrNull() ?: 0L
            val jitter = computeJitter(latencies)
            val loss = if (attempts > 0) ((failures * 100f) / attempts).toInt() else 0

            send(
                SpeedTestState(
                    phase = SpeedPhase.PINGING,
                    pingMs = avgPing,
                    minPingMs = minPing,
                    jitterMs = jitter,
                    packetLossPercent = loss,
                    serverLabel = selectedServer.label,
                    progress = 0.09f + (step + 1) * 0.012f,
                    statusMessage = if (avgPing > 0L) {
                        "Ping ${avgPing} ms • Jitter ${jitter} ms"
                    } else {
                        "Checking network responsiveness..."
                    }
                )
            )
            delay(60)
        }

        if (latencies.isEmpty()) {
            send(
                SpeedTestState(
                    phase = SpeedPhase.ERROR,
                    packetLossPercent = 100,
                    serverLabel = selectedServer.label,
                    progress = 0f,
                    statusMessage = "No internet response. Check your Wi-Fi or mobile connection."
                )
            )
            return@channelFlow
        }

        val finalPingMs = latencies.average().roundToLong()
        val finalMinPingMs = latencies.minOrNull() ?: finalPingMs
        val finalJitterMs = computeJitter(latencies)
        val finalPacketLoss = ((failures * 100f) / max(1, attempts)).toInt()

        // 2. Download Throughput Test
        val downloadedBytes = AtomicLong(0L)
        val downloadActive = AtomicBoolean(true)
        val downloadSamples = mutableListOf<Float>()
        var peakDownloadMbps = 0f
        var smoothedDownloadMbps = 0f
        var finalDownloadMbps = 0f

        coroutineScope {
            val workerCount = 3
            val workers = List(workerCount) { workerIndex ->
                launch(Dispatchers.IO) {
                    var urlIndex = workerIndex % DOWNLOAD_URLS.size
                    val buffer = ByteArray(16 * 1024)
                    while (isActive && downloadActive.get()) {
                        val url = DOWNLOAD_URLS[urlIndex % DOWNLOAD_URLS.size]
                        urlIndex++
                        try {
                            val req = Request.Builder()
                                .url(url)
                                .header("Cache-Control", "no-cache")
                                .header("User-Agent", "RouterConfigSpeedTest/1.0")
                                .build()
                            client.newCall(req).execute().use { response ->
                                if (response.isSuccessful) {
                                    val stream = response.body?.byteStream()
                                    if (stream != null) {
                                        while (isActive && downloadActive.get()) {
                                            val read = stream.read(buffer)
                                            if (read == -1) break
                                            if (read > 0) {
                                                downloadedBytes.addAndGet(read.toLong())
                                            }
                                        }
                                    }
                                } else {
                                    delay(120)
                                }
                            }
                        } catch (_: Exception) {
                            delay(120)
                        }
                    }
                }
            }

            val dlStartMs = System.currentTimeMillis()
            val windowHistory = ArrayDeque<ByteSample>()
            windowHistory.addLast(ByteSample(dlStartMs, 0L))

            while (isActive) {
                val now = System.currentTimeMillis()
                val elapsed = now - dlStartMs
                if (elapsed >= DOWNLOAD_DURATION_MS) break

                val total = downloadedBytes.get()
                windowHistory.addLast(ByteSample(now, total))
                while (windowHistory.size > 2 && now - windowHistory.first().timeMs > WINDOW_MS) {
                    windowHistory.removeFirst()
                }

                val oldest = windowHistory.first()
                val windowDuration = (now - oldest.timeMs).coerceAtLeast(1L)
                val windowBytes = (total - oldest.totalBytes).coerceAtLeast(0L)
                val instantMbps = calculateThroughputMbps(windowBytes, windowDuration)
                val cumulativeMbps = calculateThroughputMbps(total, elapsed.coerceAtLeast(1L))

                val targetSample = when {
                    total == 0L -> 0f
                    elapsed < 700L -> max(instantMbps, cumulativeMbps)
                    else -> instantMbps * 0.7f + cumulativeMbps * 0.3f
                }

                smoothedDownloadMbps = if (smoothedDownloadMbps == 0f) {
                    targetSample
                } else {
                    smoothedDownloadMbps * 0.52f + targetSample * 0.48f
                }

                if (smoothedDownloadMbps > peakDownloadMbps) {
                    peakDownloadMbps = smoothedDownloadMbps
                }
                if (total > 0L) {
                    downloadSamples.add(smoothedDownloadMbps)
                    if (downloadSamples.size > 70) {
                        downloadSamples.removeAt(0)
                    }
                }
                finalDownloadMbps = if (cumulativeMbps > 0f) cumulativeMbps else smoothedDownloadMbps

                val dlProgress = 0.15f + (elapsed.toFloat() / DOWNLOAD_DURATION_MS) * 0.45f
                val dataUsedMb = total / (1024f * 1024f)

                send(
                    SpeedTestState(
                        phase = SpeedPhase.DOWNLOADING,
                        currentSpeedMbps = smoothedDownloadMbps,
                        downloadSpeedMbps = finalDownloadMbps,
                        peakDownloadMbps = peakDownloadMbps,
                        pingMs = finalPingMs,
                        minPingMs = finalMinPingMs,
                        jitterMs = finalJitterMs,
                        packetLossPercent = finalPacketLoss,
                        dataUsedMb = dataUsedMb,
                        serverLabel = selectedServer.label,
                        downloadSamples = downloadSamples.toList(),
                        uploadSamples = emptyList(),
                        progress = dlProgress.coerceIn(0.15f, 0.60f),
                        statusMessage = if (total == 0L) {
                            "Connecting download streams..."
                        } else {
                            "Testing download speed..."
                        }
                    )
                )
                delay(SAMPLE_INTERVAL_MS)
            }

            downloadActive.set(false)
            workers.forEach { it.cancel() }
        }

        val totalDownloadedBytes = downloadedBytes.get()
        if (finalDownloadMbps <= 0f && totalDownloadedBytes > 0L) {
            finalDownloadMbps = calculateThroughputMbps(totalDownloadedBytes, DOWNLOAD_DURATION_MS)
        }

        // Smooth transition pause between Download & Upload
        delay(200)

        // 3. Upload Throughput Test
        val uploadedBytes = AtomicLong(0L)
        val uploadActive = AtomicBoolean(true)
        val uploadSamples = mutableListOf<Float>()
        var peakUploadMbps = 0f
        var smoothedUploadMbps = 0f
        var finalUploadMbps = 0f

        val payloadChunk = ByteArray(16 * 1024) { (it % 251).toByte() }
        val octetMediaType = "application/octet-stream".toMediaType()

        coroutineScope {
            val workerCount = 2
            val workers = List(workerCount) { workerIndex ->
                launch(Dispatchers.IO) {
                    var urlIndex = workerIndex % UPLOAD_URLS.size
                    while (isActive && uploadActive.get()) {
                        val url = UPLOAD_URLS[urlIndex % UPLOAD_URLS.size]
                        urlIndex++
                        val chunkBytesCount = 1_500_000L // 1.5 MB per POST burst
                        val streamingBody = object : RequestBody() {
                            override fun contentType() = octetMediaType
                            override fun contentLength(): Long = chunkBytesCount
                            override fun writeTo(sink: BufferedSink) {
                                var sent = 0L
                                while (sent < chunkBytesCount && isActive && uploadActive.get()) {
                                    val toWrite = minOf(payloadChunk.size.toLong(), chunkBytesCount - sent).toInt()
                                    sink.write(payloadChunk, 0, toWrite)
                                    sink.flush()
                                    uploadedBytes.addAndGet(toWrite.toLong())
                                    sent += toWrite
                                }
                            }
                        }

                        try {
                            val req = Request.Builder()
                                .url(url)
                                .post(streamingBody)
                                .header("Cache-Control", "no-cache")
                                .header("User-Agent", "RouterConfigSpeedTest/1.0")
                                .build()
                            client.newCall(req).execute().use { /* consumed */ }
                        } catch (_: Exception) {
                            delay(150)
                        }
                    }
                }
            }

            val ulStartMs = System.currentTimeMillis()
            val windowHistory = ArrayDeque<ByteSample>()
            windowHistory.addLast(ByteSample(ulStartMs, 0L))

            while (isActive) {
                val now = System.currentTimeMillis()
                val elapsed = now - ulStartMs
                if (elapsed >= UPLOAD_DURATION_MS) break

                val total = uploadedBytes.get()
                windowHistory.addLast(ByteSample(now, total))
                while (windowHistory.size > 2 && now - windowHistory.first().timeMs > WINDOW_MS) {
                    windowHistory.removeFirst()
                }

                val oldest = windowHistory.first()
                val windowDuration = (now - oldest.timeMs).coerceAtLeast(1L)
                val windowBytes = (total - oldest.totalBytes).coerceAtLeast(0L)
                val instantMbps = calculateThroughputMbps(windowBytes, windowDuration)
                val cumulativeMbps = calculateThroughputMbps(total, elapsed.coerceAtLeast(1L))

                val targetSample = when {
                    total == 0L -> 0f
                    elapsed < 700L -> max(instantMbps, cumulativeMbps)
                    else -> instantMbps * 0.65f + cumulativeMbps * 0.35f
                }

                smoothedUploadMbps = if (smoothedUploadMbps == 0f) {
                    targetSample
                } else {
                    smoothedUploadMbps * 0.55f + targetSample * 0.45f
                }

                if (smoothedUploadMbps > peakUploadMbps) {
                    peakUploadMbps = smoothedUploadMbps
                }
                if (total > 0L) {
                    uploadSamples.add(smoothedUploadMbps)
                    if (uploadSamples.size > 70) {
                        uploadSamples.removeAt(0)
                    }
                }
                finalUploadMbps = if (cumulativeMbps > 0f) cumulativeMbps else smoothedUploadMbps

                val ulProgress = 0.60f + (elapsed.toFloat() / UPLOAD_DURATION_MS) * 0.39f
                val totalDataUsedMb = (totalDownloadedBytes + total) / (1024f * 1024f)

                send(
                    SpeedTestState(
                        phase = SpeedPhase.UPLOADING,
                        currentSpeedMbps = smoothedUploadMbps,
                        downloadSpeedMbps = finalDownloadMbps,
                        uploadSpeedMbps = finalUploadMbps,
                        peakDownloadMbps = peakDownloadMbps,
                        peakUploadMbps = peakUploadMbps,
                        pingMs = finalPingMs,
                        minPingMs = finalMinPingMs,
                        jitterMs = finalJitterMs,
                        packetLossPercent = finalPacketLoss,
                        dataUsedMb = totalDataUsedMb,
                        serverLabel = selectedServer.label,
                        downloadSamples = downloadSamples.toList(),
                        uploadSamples = uploadSamples.toList(),
                        progress = ulProgress.coerceIn(0.60f, 0.99f),
                        statusMessage = if (total == 0L) {
                            "Preparing upload stream..."
                        } else {
                            "Testing upload speed..."
                        }
                    )
                )
                delay(SAMPLE_INTERVAL_MS)
            }

            uploadActive.set(false)
            workers.forEach { it.cancel() }
        }

        val totalUploadedBytes = uploadedBytes.get()
        if (finalUploadMbps <= 0f && totalUploadedBytes > 0L) {
            finalUploadMbps = calculateThroughputMbps(totalUploadedBytes, UPLOAD_DURATION_MS)
        }
        val totalDataMb = (totalDownloadedBytes + totalUploadedBytes) / (1024f * 1024f)

        // 4. Final Completed Summary
        send(
            SpeedTestState(
                phase = SpeedPhase.COMPLETED,
                currentSpeedMbps = finalDownloadMbps,
                downloadSpeedMbps = finalDownloadMbps,
                uploadSpeedMbps = finalUploadMbps,
                peakDownloadMbps = max(peakDownloadMbps, finalDownloadMbps),
                peakUploadMbps = max(peakUploadMbps, finalUploadMbps),
                pingMs = finalPingMs,
                minPingMs = finalMinPingMs,
                jitterMs = finalJitterMs,
                packetLossPercent = finalPacketLoss,
                dataUsedMb = totalDataMb,
                serverLabel = selectedServer.label,
                downloadSamples = downloadSamples.toList(),
                uploadSamples = uploadSamples.toList(),
                progress = 1f,
                statusMessage = "Speed test complete"
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun measureSinglePing(target: PingTarget): Long {
        // Try fast TCP connect first for clean RTT, fallback to lightweight HTTP HEAD
        val tcpStart = System.nanoTime()
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(target.host, target.port), 1_800)
            }
            val elapsedMs = (System.nanoTime() - tcpStart) / 1_000_000L
            return elapsedMs.coerceAtLeast(1L)
        } catch (_: IOException) {
            // Fall through to HTTP probe
        }

        val httpStart = System.nanoTime()
        return try {
            val req = Request.Builder()
                .url(target.httpUrl)
                .head()
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(req).execute().use { response ->
                if (response.isSuccessful || response.code in 200..399) {
                    ((System.nanoTime() - httpStart) / 1_000_000L).coerceAtLeast(1L)
                } else {
                    -1L
                }
            }
        } catch (_: Exception) {
            -1L
        }
    }

    private fun computeJitter(samples: List<Long>): Long {
        if (samples.size < 2) return 0L
        var totalDiff = 0L
        for (i in 1 until samples.size) {
            totalDiff += abs(samples[i] - samples[i - 1])
        }
        return totalDiff / (samples.size - 1)
    }
}
