package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.SpeedPhase
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.DangerRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

object OoklaGaugeScale {
    private val anchors = listOf(
        0f to 0.00f,
        10f to 0.25f,
        35f to 0.50f,
        100f to 0.75f,
        1000f to 1.00f
    )

    fun mapSpeedToRatio(speedMbps: Float): Float {
        if (speedMbps <= 0f) return 0f
        if (speedMbps >= 1000f) return 1f
        for (i in 0 until anchors.size - 1) {
            val (s0, r0) = anchors[i]
            val (s1, r1) = anchors[i + 1]
            if (speedMbps <= s1) {
                val t = (speedMbps - s0) / (s1 - s0)
                return r0 + t * (r1 - r0)
            }
        }
        return 1f
    }
}

@Composable
fun SpeedGauge(
    speedMbps: Float,
    phase: SpeedPhase,
    modifier: Modifier = Modifier
) {
    val isTesting = phase == SpeedPhase.PINGING ||
        phase == SpeedPhase.DOWNLOADING ||
        phase == SpeedPhase.UPLOADING

    val targetRatio = OoklaGaugeScale.mapSpeedToRatio(speedMbps)
    val animatedRatio by animateFloatAsState(
        targetValue = targetRatio,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 170f),
        label = "gauge_ratio"
    )
    val animatedSpeed by animateFloatAsState(
        targetValue = speedMbps,
        animationSpec = tween(durationMillis = 160, easing = LinearOutSlowInEasing),
        label = "gauge_speed"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "gauge_live_effects")
    val pulseGlow by infiniteTransition.animateFloat(
        initialValue = 0.30f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_glow"
    )
    val pingRadarSweep by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ping_radar_sweep"
    )
    val outerWaveRadius by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "outer_wave_radius"
    )

    val primaryArcColor = when (phase) {
        SpeedPhase.UPLOADING -> SuccessGreen
        SpeedPhase.ERROR -> DangerRed
        SpeedPhase.PINGING -> WarningAmber
        else -> CyanPrimary
    }
    val secondaryArcColor = when (phase) {
        SpeedPhase.UPLOADING -> CyanAccent
        SpeedPhase.ERROR -> DangerRed
        SpeedPhase.PINGING -> CyanPrimary
        else -> ElectricBlue
    }
    val phaseLabel = when (phase) {
        SpeedPhase.IDLE -> "READY"
        SpeedPhase.PINGING -> "PINGING"
        SpeedPhase.DOWNLOADING -> "DOWNLOAD"
        SpeedPhase.UPLOADING -> "UPLOAD"
        SpeedPhase.COMPLETED -> "COMPLETE"
        SpeedPhase.ERROR -> "ERROR"
    }

    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val tickInactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f)
    val labelTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val needleHubBg = MaterialTheme.colorScheme.surface
    val textMeasurer = rememberTextMeasurer()

    val tickMarks = listOf(0, 5, 10, 20, 35, 50, 100, 250, 500, 1000)

    Box(
        modifier = modifier.size(276.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val strokeWidth = minDim * 0.068f
            val padding = strokeWidth * 1.45f
            val arcDiameter = minDim - padding * 2f
            val topLeft = Offset(padding, padding)
            val arcSize = Size(arcDiameter, arcDiameter)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = arcDiameter / 2f

            val startAngle = 140f
            val totalSweep = 260f

            // Subtle pulsing outer halo ring during active test
            if (isTesting) {
                drawCircle(
                    color = primaryArcColor.copy(alpha = 0.10f * pulseGlow),
                    radius = radius * outerWaveRadius + strokeWidth * 0.4f,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Background arc track
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            // Active Ping radar sweep when pinging before throughput starts
            if (phase == SpeedPhase.PINGING) {
                val segmentSweep = 54f
                val segmentStart = startAngle + pingRadarSweep * (totalSweep - segmentSweep)
                drawArc(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            primaryArcColor.copy(alpha = 0.15f),
                            primaryArcColor,
                            secondaryArcColor
                        )
                    ),
                    startAngle = segmentStart,
                    sweepAngle = segmentSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }

            // Active progress sweep arc
            val activeSweep = totalSweep * animatedRatio.coerceIn(0f, 1f)
            if (activeSweep > 0.5f) {
                // Soft glow under the progress arc
                drawArc(
                    color = primaryArcColor.copy(alpha = if (isTesting) 0.24f * pulseGlow else 0.16f),
                    startAngle = startAngle,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth * 1.55f, cap = StrokeCap.Round)
                )

                drawArc(
                    brush = Brush.linearGradient(
                        colors = listOf(secondaryArcColor, primaryArcColor, CyanAccent)
                    ),
                    startAngle = startAngle,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }

            // Scale tick marks and numeric labels
            val tickOuterR = radius - strokeWidth * 0.85f
            val tickInnerR = tickOuterR - 8.dp.toPx()
            val labelR = tickInnerR - 14.dp.toPx()

            tickMarks.forEach { speedMark ->
                val markRatio = OoklaGaugeScale.mapSpeedToRatio(speedMark.toFloat())
                val angleDeg = startAngle + totalSweep * markRatio
                val rad = angleDeg * (PI / 180.0)
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                val passed = animatedRatio >= markRatio - 0.005f

                drawLine(
                    color = if (passed && activeSweep > 0.5f) primaryArcColor else tickInactiveColor,
                    start = Offset(center.x + cosA * tickInnerR, center.y + sinA * tickInnerR),
                    end = Offset(center.x + cosA * tickOuterR, center.y + sinA * tickOuterR),
                    strokeWidth = if (speedMark in listOf(0, 10, 35, 100, 1000)) 2.4.dp.toPx() else 1.4.dp.toPx(),
                    cap = StrokeCap.Round
                )

                if (speedMark in listOf(0, 10, 35, 100, 250, 1000)) {
                    val textLayout = textMeasurer.measure(
                        text = speedMark.toString(),
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = if (passed && activeSweep > 0.5f) FontWeight.Bold else FontWeight.Medium,
                            color = if (passed && activeSweep > 0.5f) primaryArcColor else labelTextColor
                        )
                    )
                    val lx = center.x + cosA * labelR - textLayout.size.width / 2f
                    val ly = center.y + sinA * labelR - textLayout.size.height / 2f
                    drawText(textLayoutResult = textLayout, topLeft = Offset(lx, ly))
                }
            }

            // Animated needle + glowing tip dot
            val needleAngleDeg = if (phase == SpeedPhase.PINGING) {
                startAngle + pingRadarSweep * totalSweep * 0.35f
            } else {
                startAngle + totalSweep * animatedRatio.coerceIn(0f, 1f)
            }
            val needleRad = needleAngleDeg * (PI / 180.0)
            val cosN = cos(needleRad).toFloat()
            val sinN = sin(needleRad).toFloat()
            val perpX = -sinN
            val perpY = cosN

            val needleLen = radius - strokeWidth * 0.72f
            val tip = Offset(center.x + cosN * needleLen, center.y + sinN * needleLen)
            val baseHalf = 4.5.dp.toPx()

            val needlePath = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(center.x + perpX * baseHalf, center.y + perpY * baseHalf)
                lineTo(center.x - cosN * 12.dp.toPx(), center.y - sinN * 12.dp.toPx())
                lineTo(center.x - perpX * baseHalf, center.y - perpY * baseHalf)
                close()
            }
            drawPath(
                path = needlePath,
                brush = Brush.linearGradient(
                    colors = listOf(primaryArcColor.copy(alpha = 0.85f), Color.White)
                )
            )

            // Tip glow on arc
            val arcTip = Offset(center.x + cosN * radius, center.y + sinN * radius)
            if (isTesting || activeSweep > 0.5f) {
                drawCircle(
                    color = primaryArcColor.copy(alpha = 0.35f * pulseGlow),
                    radius = strokeWidth * 0.85f,
                    center = arcTip
                )
                drawCircle(
                    color = Color.White,
                    radius = strokeWidth * 0.30f,
                    center = arcTip
                )
            }

            // Center Hub
            drawCircle(
                color = primaryArcColor.copy(alpha = 0.25f),
                radius = 12.dp.toPx(),
                center = center
            )
            drawCircle(
                color = needleHubBg,
                radius = 9.dp.toPx(),
                center = center
            )
            drawCircle(
                color = primaryArcColor,
                radius = 4.5.dp.toPx(),
                center = center
            )
        }

        // Digital Readout at bottom-center opening of the arc
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = when {
                    animatedSpeed >= 100f -> String.format(Locale.US, "%.0f", animatedSpeed)
                    animatedSpeed >= 10f -> String.format(Locale.US, "%.1f", animatedSpeed)
                    else -> String.format(Locale.US, "%.2f", animatedSpeed)
                },
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 34.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Mbps",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = primaryArcColor.copy(alpha = 0.16f)
            ) {
                Text(
                    text = phaseLabel,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp
                    ),
                    color = primaryArcColor
                )
            }
        }
    }
}

@Composable
fun SpeedWaveformChart(
    downloadSamples: List<Float>,
    uploadSamples: List<Float>,
    phase: SpeedPhase,
    modifier: Modifier = Modifier
) {
    val isLive = phase == SpeedPhase.PINGING ||
        phase == SpeedPhase.DOWNLOADING ||
        phase == SpeedPhase.UPLOADING

    val rawMax = max(
        downloadSamples.maxOrNull() ?: 0f,
        uploadSamples.maxOrNull() ?: 0f
    ).coerceAtLeast(10f)
    val animatedMaxScale by animateFloatAsState(
        targetValue = rawMax * 1.15f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "waveform_scale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "waveform_live")
    val shimmerOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "waveform_shimmer"
    )
    val dotPulse by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "waveform_dot_pulse"
    )

    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val axisLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textMeasurer = rememberTextMeasurer()

    Column(modifier = modifier.fillMaxWidth()) {
        // Legend Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendChip(color = CyanPrimary, label = "Download")
                LegendChip(color = SuccessGreen, label = "Upload")
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isLive) CyanPrimary.copy(alpha = 0.16f) else gridColor
            ) {
                Text(
                    text = when {
                        isLive -> "LIVE"
                        phase == SpeedPhase.COMPLETED -> "COMPLETE"
                        else -> "READY"
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isLive) CyanPrimary else axisLabelColor
                )
            }
        }

        // Animated Waveform Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(144.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val chartLeft = 36.dp.toPx()
                val chartW = (w - chartLeft - 6.dp.toPx()).coerceAtLeast(10f)
                val chartTop = 6.dp.toPx()
                val chartH = (h - chartTop * 2f).coerceAtLeast(10f)

                // Horizontal dashed grid + scale numbers
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                val levels = listOf(1.0f, 0.5f, 0.0f)
                levels.forEach { level ->
                    val y = chartTop + chartH * (1f - level)
                    drawLine(
                        color = gridColor,
                        start = Offset(chartLeft, y),
                        end = Offset(chartLeft + chartW, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = if (level > 0f) dashEffect else null
                    )
                    val labelValue = (animatedMaxScale * level).toInt().toString()
                    val layout = textMeasurer.measure(
                        text = labelValue,
                        style = TextStyle(fontSize = 9.sp, color = axisLabelColor)
                    )
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(0f, (y - layout.size.height / 2f).coerceIn(0f, h - layout.size.height))
                    )
                }

                // When pinging or idle with no samples yet, draw an animated scanning baseline wave
                if (downloadSamples.isEmpty() && uploadSamples.isEmpty()) {
                    val wavePath = Path()
                    val fillPath = Path()
                    val steps = 48
                    val baselineY = chartTop + chartH * 0.78f
                    val amp = if (isLive) chartH * 0.14f else chartH * 0.04f
                    val phaseShift = shimmerOffset * 2f * PI.toFloat()

                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = chartLeft + t * chartW
                        val wave = sin(t * 4f * PI.toFloat() - phaseShift) * amp
                        val y = (baselineY + wave).coerceIn(chartTop, chartTop + chartH)
                        if (i == 0) {
                            wavePath.moveTo(x, y)
                            fillPath.moveTo(x, chartTop + chartH)
                            fillPath.lineTo(x, y)
                        } else {
                            wavePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(chartLeft + chartW, chartTop + chartH)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                (if (isLive) WarningAmber else CyanPrimary).copy(alpha = 0.18f),
                                Color.Transparent
                            ),
                            startY = chartTop,
                            endY = chartTop + chartH
                        )
                    )
                    drawPath(
                        path = wavePath,
                        color = (if (isLive) WarningAmber else CyanPrimary).copy(alpha = if (isLive) 0.75f else 0.35f),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )

                    if (isLive) {
                        val scanX = chartLeft + shimmerOffset * chartW
                        drawLine(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, CyanAccent.copy(alpha = 0.7f), Color.Transparent)
                            ),
                            start = Offset(scanX, chartTop),
                            end = Offset(scanX, chartTop + chartH),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                    return@Canvas
                }

                // Helper to plot smooth Bezier curve + fill gradient + live pulsing endpoint
                fun drawSeries(
                    samples: List<Float>,
                    lineColor: Color,
                    isActiveSeries: Boolean,
                    slotOffsetFraction: Float,
                    slotWidthFraction: Float
                ) {
                    if (samples.isEmpty()) return
                    val slotStartX = chartLeft + chartW * slotOffsetFraction
                    val slotWidth = chartW * slotWidthFraction
                    val count = samples.size
                    val points = samples.mapIndexed { idx, value ->
                        val frac = if (count == 1) 1f else idx.toFloat() / (count - 1).coerceAtLeast(1)
                        val x = slotStartX + frac * slotWidth
                        val ratio = (value / animatedMaxScale).coerceIn(0f, 1f)
                        val y = chartTop + chartH * (1f - ratio)
                        Offset(x, y)
                    }

                    val strokePath = Path()
                    val fillPath = Path()
                    if (points.size == 1) {
                        val p = points.first()
                        strokePath.moveTo(slotStartX, chartTop + chartH)
                        strokePath.lineTo(p.x, p.y)
                        fillPath.moveTo(slotStartX, chartTop + chartH)
                        fillPath.lineTo(p.x, p.y)
                        fillPath.lineTo(p.x, chartTop + chartH)
                        fillPath.close()
                    } else {
                        strokePath.moveTo(points.first().x, points.first().y)
                        fillPath.moveTo(points.first().x, chartTop + chartH)
                        fillPath.lineTo(points.first().x, points.first().y)
                        for (i in 0 until points.lastIndex) {
                            val p0 = points[i]
                            val p1 = points[i + 1]
                            val midX = (p0.x + p1.x) / 2f
                            strokePath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                            fillPath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                        }
                        fillPath.lineTo(points.last().x, chartTop + chartH)
                        fillPath.close()
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.34f), lineColor.copy(alpha = 0.02f)),
                            startY = chartTop,
                            endY = chartTop + chartH
                        )
                    )
                    drawPath(
                        path = strokePath,
                        color = lineColor,
                        style = Stroke(
                            width = 2.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    if (isActiveSeries) {
                        val lastPt = points.last()
                        drawCircle(
                            color = lineColor.copy(alpha = 0.30f),
                            radius = 7.dp.toPx() * dotPulse,
                            center = lastPt
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 3.5.dp.toPx(),
                            center = lastPt
                        )
                        drawCircle(
                            color = lineColor,
                            radius = 2.2.dp.toPx(),
                            center = lastPt
                        )

                        // Vertical guide line at live sample
                        drawRoundRect(
                            color = lineColor.copy(alpha = 0.25f),
                            topLeft = Offset(lastPt.x - 0.8.dp.toPx(), lastPt.y),
                            size = Size(1.6.dp.toPx(), (chartTop + chartH - lastPt.y).coerceAtLeast(0f)),
                            cornerRadius = CornerRadius(2f, 2f)
                        )
                    }
                }

                // Draw Download in first 54% width and Upload in remaining 44% (or full width if single phase)
                val hasUpload = uploadSamples.isNotEmpty() || phase == SpeedPhase.UPLOADING
                if (hasUpload) {
                    drawSeries(
                        samples = downloadSamples,
                        lineColor = CyanPrimary,
                        isActiveSeries = phase == SpeedPhase.DOWNLOADING,
                        slotOffsetFraction = 0f,
                        slotWidthFraction = 0.52f
                    )
                    drawSeries(
                        samples = uploadSamples,
                        lineColor = SuccessGreen,
                        isActiveSeries = phase == SpeedPhase.UPLOADING,
                        slotOffsetFraction = 0.54f,
                        slotWidthFraction = 0.46f
                    )
                } else {
                    drawSeries(
                        samples = downloadSamples,
                        lineColor = CyanPrimary,
                        isActiveSeries = phase == SpeedPhase.DOWNLOADING,
                        slotOffsetFraction = 0f,
                        slotWidthFraction = 1.0f
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendChip(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
