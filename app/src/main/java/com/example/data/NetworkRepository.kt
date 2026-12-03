package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.RouteInfo
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.model.ConnectionType
import com.example.model.LanDevice
import com.example.model.NetworkInfo
import com.example.model.PublicIpInfo
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

class NetworkRepository(private val context: Context) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build()

    fun getNetworkDetails(): NetworkInfo {
        val activeNetwork = connectivityManager.activeNetwork
        val caps = connectivityManager.getNetworkCapabilities(activeNetwork)
        val linkProps = connectivityManager.getLinkProperties(activeNetwork)

        if (activeNetwork == null || caps == null) {
            return NetworkInfo(
                isConnected = false,
                connectionType = ConnectionType.NONE,
                ssid = "Not Connected",
                deviceIp = "0.0.0.0",
                gatewayIp = "0.0.0.0"
            )
        }

        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val isMobile = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val isEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)

        val connType = when {
            isWifi -> ConnectionType.WIFI
            isMobile -> ConnectionType.MOBILE
            isEthernet -> ConnectionType.ETHERNET
            else -> ConnectionType.NONE
        }

        var ssid = if (isWifi) "Connected Wi-Fi" else if (isMobile) "Mobile Data" else "Ethernet"
        var bssid = "N/A"
        var linkSpeed = 0
        var frequency = 0
        var rssi = -100
        var signalLevel = 0

        if (isWifi && wifiManager != null) {
            val wifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                caps.transportInfo as? WifiInfo ?: wifiManager.connectionInfo
            } else {
                @Suppress("DEPRECATION")
                wifiManager.connectionInfo
            }

            wifiInfo?.let { info ->
                val rawSsid = info.ssid
                if (!rawSsid.isNullOrBlank() && rawSsid != "<unknown ssid>" && rawSsid != "0x") {
                    ssid = rawSsid.replace("\"", "")
                }
                if (!info.bssid.isNullOrBlank() && info.bssid != "02:00:00:00:00:00") {
                    bssid = info.bssid
                }
                linkSpeed = info.linkSpeed
                frequency = info.frequency
                rssi = info.rssi
                signalLevel = WifiManager.calculateSignalLevel(rssi, 5)
            }
        }

        var gatewayIp = "192.168.1.1"
        var detectedGateway = false

        linkProps?.routes?.forEach { route: RouteInfo ->
            if (route.isDefaultRoute && route.gateway is Inet4Address) {
                route.gateway?.hostAddress?.let {
                    gatewayIp = it
                    detectedGateway = true
                }
            }
        }

        @Suppress("DEPRECATION")
        val dhcp = wifiManager?.dhcpInfo
        if (!detectedGateway && dhcp != null && dhcp.gateway != 0) {
            gatewayIp = intToIp(dhcp.gateway)
        }

        var deviceIp = "0.0.0.0"
        linkProps?.linkAddresses?.forEach { addr ->
            val inet = addr.address
            if (inet is Inet4Address && !inet.isLoopbackAddress) {
                deviceIp = inet.hostAddress ?: "0.0.0.0"
            }
        }
        if (deviceIp == "0.0.0.0" && dhcp != null && dhcp.ipAddress != 0) {
            deviceIp = intToIp(dhcp.ipAddress)
        }
        if (deviceIp == "0.0.0.0") {
            deviceIp = getLocalIpAddress()
        }

        var subnetMask = "255.255.255.0"
        if (dhcp != null && dhcp.netmask != 0) {
            subnetMask = intToIp(dhcp.netmask)
        }

        var dns1 = "8.8.8.8"
        var dns2 = "8.8.4.4"
        val dnsList = linkProps?.dnsServers
        if (!dnsList.isNullOrEmpty()) {
            dnsList.getOrNull(0)?.hostAddress?.let { dns1 = it }
            dnsList.getOrNull(1)?.hostAddress?.let { dns2 = it }
        } else if (dhcp != null) {
            if (dhcp.dns1 != 0) dns1 = intToIp(dhcp.dns1)
            if (dhcp.dns2 != 0) dns2 = intToIp(dhcp.dns2)
        }

        return NetworkInfo(
            isConnected = true,
            connectionType = connType,
            ssid = ssid,
            bssid = bssid,
            deviceIp = deviceIp,
            gatewayIp = gatewayIp,
            subnetMask = subnetMask,
            dns1 = dns1,
            dns2 = dns2,
            linkSpeedMbps = linkSpeed,
            frequencyMhz = frequency,
            rssi = rssi,
            signalLevel = signalLevel,
            broadcastIp = calculateBroadcast(deviceIp, subnetMask)
        )
    }

    suspend fun fetchPublicIpAndIsp(): PublicIpInfo = withContext(Dispatchers.IO) {
        val activeNetwork = connectivityManager.activeNetwork
        val caps = connectivityManager.getNetworkCapabilities(activeNetwork)
        if (activeNetwork == null || caps == null) {
            return@withContext PublicIpInfo(
                ip = "Not Available",
                isp = "Offline / Local Only",
                city = "—",
                country = "—",
                querySuccess = false
            )
        }

        val endpoints = listOf(
            "https://api.ip.sb/geoip",
            "https://ipwho.is/",
            "https://ipinfo.io/json",
            "https://get.geojs.io/v1/ip/geo.json",
            "https://ipapi.co/json/",
            "http://ip-api.com/json/?fields=status,query,isp,org,as,city,country",
            "https://whois.pconline.com.cn/ipJson.jsp?json=true"
        )

        var partialResult: PublicIpInfo? = null

        for (url in endpoints) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android) RouterConfig/1.0")
                    .header("Accept", "application/json")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val bytes = response.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty()) {
                            val body = if (url.contains("pconline.com.cn")) {
                                String(bytes, Charset.forName("GB18030"))
                            } else {
                                String(bytes, Charsets.UTF_8)
                            }
                            if (body.isNotBlank()) {
                                val parsed = parsePublicIpJson(body)
                                if (parsed != null) {
                                    if (parsed.isp.isNotBlank() &&
                                        parsed.isp != "—" &&
                                        parsed.isp != "Unknown ISP"
                                    ) {
                                        return@withContext parsed
                                    }
                                    if (partialResult == null) {
                                        partialResult = parsed
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (partialResult != null) {
            return@withContext partialResult!!
        }

        try {
            val request = Request.Builder()
                .url("https://api.ipify.org?format=json")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string()
                    if (!body.isNullOrBlank()) {
                        val map = mapAdapter.fromJson(body)
                        val ip = map?.nonBlankString("ip")
                        if (ip != null) {
                            return@withContext PublicIpInfo(
                                ip = ip,
                                isp = "Unavailable",
                                city = "—",
                                country = "—",
                                querySuccess = true
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        return@withContext PublicIpInfo(
            ip = "Not Available",
            isp = "Offline / Local Only",
            city = "—",
            country = "—",
            querySuccess = false
        )
    }

    suspend fun pingHost(host: String): Pair<Boolean, Long> = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        if (cleanHost.isBlank()) return@withContext Pair(false, -1L)
        val start = System.currentTimeMillis()
        try {
            val address = InetAddress.getByName(cleanHost)
            if (address.isReachable(1500)) {
                val duration = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                return@withContext Pair(true, duration)
            }
            val fallbackPorts = listOf(80, 443, 53)
            for (port in fallbackPorts) {
                try {
                    val tcpStart = System.currentTimeMillis()
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(address, port), 1200)
                        val elapsed = (System.currentTimeMillis() - tcpStart).coerceAtLeast(1L)
                        return@withContext Pair(true, elapsed)
                    }
                } catch (_: Exception) {
                }
            }
            Pair(false, -1L)
        } catch (_: Exception) {
            Pair(false, -1L)
        }
    }

    suspend fun scanLocalSubnet(gatewayIp: String, currentDeviceIp: String): List<LanDevice> = withContext(Dispatchers.IO) {
        val prefix = gatewayIp.substringBeforeLast(".")
        if (prefix.isBlank()) return@withContext emptyList()

        val jobs = (1..30).map { hostNum ->
            async {
                val targetIp = "$prefix.$hostNum"
                try {
                    val start = System.currentTimeMillis()
                    val addr = InetAddress.getByName(targetIp)
                    var reachable = addr.isReachable(300)
                    if (!reachable && targetIp != gatewayIp && targetIp != currentDeviceIp) {
                        for (port in listOf(80, 443, 53)) {
                            try {
                                Socket().use { socket ->
                                    socket.connect(InetSocketAddress(addr, port), 200)
                                    reachable = true
                                }
                                if (reachable) break
                            } catch (_: Exception) {
                            }
                        }
                    }
                    val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    if (reachable || targetIp == gatewayIp || targetIp == currentDeviceIp) {
                        val hostName = try { addr.canonicalHostName ?: "Client Device" } catch (_: Exception) { "Device" }
                        LanDevice(
                            ip = targetIp,
                            hostname = when {
                                targetIp == gatewayIp -> "Gateway Router"
                                targetIp == currentDeviceIp -> "This Device (Phone)"
                                else -> hostName
                            },
                            responseTimeMs = elapsed,
                            isGateway = (targetIp == gatewayIp),
                            isCurrentDevice = (targetIp == currentDeviceIp)
                        )
                    } else null
                } catch (_: Exception) {
                    null
                }
            }
        }

        jobs.awaitAll().filterNotNull().sortedBy { dev ->
            if (dev.isGateway) 0 else if (dev.isCurrentDevice) 1 else 2
        }
    }

    internal companion object {
        private val mapAdapter = Moshi.Builder().build().adapter<Map<String, Any?>>(
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        )

        private fun Map<*, *>.nonBlankString(vararg keys: String): String? {
            for (key in keys) {
                val raw = this[key] ?: continue
                val value = raw.toString().trim()
                if (value.isNotBlank() && !value.equals("null", ignoreCase = true)) {
                    return value
                }
            }
            return null
        }

        private fun cleanAsnPrefix(raw: String): String {
            return raw.replaceFirst(Regex("^AS\\d+\\s+", RegexOption.IGNORE_CASE), "").trim()
        }

        internal fun parsePublicIpJson(body: String): PublicIpInfo? {
            return try {
                val map = mapAdapter.fromJson(body) ?: return null
                if (map["success"] == false) {
                    return null
                }
                if (map["status"]?.toString() == "fail") {
                    return null
                }

                val ip = map.nonBlankString("ip", "query") ?: return null
                val connectionObj = map["connection"] as? Map<*, *>

                val addrIspFallback = map.nonBlankString("addr")?.let { addr ->
                    val parts = addr.trim().split(Regex("\\s+"))
                    if (parts.size >= 2) parts.last() else addr.trim()
                }

                val rawIsp = connectionObj?.nonBlankString("isp", "org")
                    ?: map.nonBlankString("isp", "organization_name", "org", "organization", "as")
                    ?: addrIspFallback

                val cleanedIsp = rawIsp?.let { candidate ->
                    val stripped = cleanAsnPrefix(candidate)
                    stripped.ifBlank { candidate }
                } ?: "Unknown ISP"

                val city = map.nonBlankString("city") ?: "—"
                val country = map.nonBlankString("country_name", "country", "pro") ?: "—"

                PublicIpInfo(
                    ip = ip,
                    isp = cleanedIsp,
                    city = city,
                    country = country,
                    querySuccess = true
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun intToIp(ipInt: Int): String {
        return (ipInt and 0xFF).toString() + "." +
                ((ipInt shr 8) and 0xFF) + "." +
                ((ipInt shr 16) and 0xFF) + "." +
                ((ipInt shr 24) and 0xFF)
    }

    private fun getLocalIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: "0.0.0.0"
                    }
                }
            }
        } catch (_: Exception) {
        }
        return "0.0.0.0"
    }

    private fun calculateBroadcast(ip: String, mask: String): String {
        return try {
            val ipParts = ip.split(".").map { it.toInt() }
            val maskParts = mask.split(".").map { it.toInt() }
            if (ipParts.size == 4 && maskParts.size == 4) {
                val broadcastParts = (0..3).map { i ->
                    ipParts[i] or (255 - maskParts[i])
                }
                broadcastParts.joinToString(".")
            } else "255.255.255.255"
        } catch (_: Exception) {
            "255.255.255.255"
        }
    }
}
