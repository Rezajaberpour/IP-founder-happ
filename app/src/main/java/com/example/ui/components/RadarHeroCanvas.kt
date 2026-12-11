package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SlateBorder

@Composable
fun RadarHeroBanner(
    isScanning: Boolean,
    statusText: String,
    currentProbeIp: String,
    activeThreads: Int,
    recentLatencies: List<Int>,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "radar_sweep")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )
    val pulseRadius by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_radius"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(ObsidianSurface)
            .border(1.dp, SlateBorder, RoundedCornerShape(24.dp))
    ) {
        // Atmospheric cyber radar artwork
        Image(
            painter = painterResource(id = R.drawable.img_radar_banner),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = if (isScanning) 0.36f else 0.22f,
            modifier = Modifier
                .matchParentSize()
        )

        // Gradient scrim for crisp contrast
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            ObsidianSurface.copy(alpha = 0.92f),
                            ObsidianSurface.copy(alpha = 0.65f),
                            ObsidianSurface.copy(alpha = 0.88f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Animated Sonar Scope
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(82.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxR = size.minDimension / 2f - 4.dp.toPx()

                        // Concentric rings
                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                        listOf(0.38f, 0.7f, 1f).forEach { factor ->
                            drawCircle(
                                color = CyanElectric.copy(alpha = 0.28f),
                                radius = maxR * factor,
                                center = center,
                                style = Stroke(width = 1.2.dp.toPx(), pathEffect = if (factor < 1f) dashEffect else null)
                            )
                        }

                        // Crosshair
                        drawLine(
                            color = CyanElectric.copy(alpha = 0.16f),
                            start = Offset(center.x - maxR, center.y),
                            end = Offset(center.x + maxR, center.y),
                            strokeWidth = 1.dp.toPx()
                        )
                        drawLine(
                            color = CyanElectric.copy(alpha = 0.16f),
                            start = Offset(center.x, center.y - maxR),
                            end = Offset(center.x, center.y + maxR),
                            strokeWidth = 1.dp.toPx()
                        )

                        if (isScanning) {
                            // Expanding sonar pulse
                            drawCircle(
                                color = EmeraldSignal.copy(alpha = (1f - pulseRadius) * 0.45f),
                                radius = maxR * pulseRadius,
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )

                            // Rotating radar sweep cone
                            rotate(degrees = sweepAngle, pivot = center) {
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        0.0f to Color.Transparent,
                                        0.18f to CyanElectric.copy(alpha = 0.45f),
                                        0.20f to EmeraldSignal.copy(alpha = 0.85f),
                                        0.21f to Color.Transparent,
                                        center = center
                                    ),
                                    startAngle = 0f,
                                    sweepAngle = 75f,
                                    useCenter = true,
                                    topLeft = Offset(center.x - maxR, center.y - maxR),
                                    size = Size(maxR * 2, maxR * 2)
                                )
                            }
                        }

                        // Core dot
                        drawCircle(
                            color = if (isScanning) EmeraldSignal else CyanElectric,
                            radius = 5.dp.toPx(),
                            center = center
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                // Status & Live Telemetry
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isScanning) EmeraldSignal else CyanElectric)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = if (isScanning && currentProbeIp.isNotBlank()) {
                            "→ $currentProbeIp  (${activeThreads}T)"
                        } else {
                            "TCP + TLS SNI + HTTP /cdn-cgi/trace"
                        },
                        style = MonoSmallStyle,
                        color = if (isScanning) CyanElectric else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Live Latency Sparkline
                    LatencySparkline(
                        values = recentLatencies,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun LatencySparkline(
    values: List<Int>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (values.size < 2) {
            drawLine(
                color = SlateBorder.copy(alpha = 0.6f),
                start = Offset(0f, size.height * 0.7f),
                end = Offset(size.width, size.height * 0.7f),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            )
            return@Canvas
        }

        val maxVal = (values.maxOrNull() ?: 300).coerceAtLeast(100).toFloat()
        val minVal = (values.minOrNull() ?: 0).toFloat()
        val range = (maxVal - minVal).coerceAtLeast(30f)
        val stepX = size.width / (values.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()

        values.forEachIndexed { index, v ->
            val x = index * stepX
            val normalized = ((v - minVal) / range).coerceIn(0f, 1f)
            val y = size.height - (normalized * (size.height - 6.dp.toPx())) - 3.dp.toPx()
            if (index == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            if (index == values.lastIndex) {
                fillPath.lineTo(x, size.height)
                fillPath.close()
            }
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(CyanElectric.copy(alpha = 0.28f), Color.Transparent)
            )
        )
        drawPath(
            path = linePath,
            color = CyanElectric,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
