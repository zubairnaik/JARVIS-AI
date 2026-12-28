package com.jarvis.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisColors
import kotlin.math.cos
import kotlin.math.sin

enum class CoreState {
    IDLE, LISTENING, THINKING, SPEAKING, CONFIRMING, ERROR
}

@Composable
fun JarvisCore(
    coreState: CoreState,
    audioLevel: Float,
    modifier: Modifier = Modifier,
    size: Dp = 190.dp
) {
    val transition = rememberInfiniteTransition(label = "jarvis_core")

    val primaryColor by animateColorAsState(
        targetValue = when (coreState) {
            CoreState.IDLE -> JarvisColors.HoloCyan
            CoreState.LISTENING -> Color(0xFF00D4FF)
            CoreState.THINKING -> JarvisColors.VioletPulse
            CoreState.SPEAKING -> JarvisColors.EmeraldGlow
            CoreState.CONFIRMING -> JarvisColors.AmberWarn
            CoreState.ERROR -> JarvisColors.AlertCoral
        },
        animationSpec = tween(260),
        label = "core_primary"
    )

    val outerRotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (coreState) {
                    CoreState.THINKING -> 2400
                    CoreState.LISTENING -> 3800
                    CoreState.SPEAKING -> 4600
                    CoreState.CONFIRMING -> 6500
                    CoreState.ERROR -> 9000
                    CoreState.IDLE -> 14000
                },
                easing = LinearEasing
            )
        ),
        label = "outer_rot"
    )

    val innerRotation by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (coreState) {
                    CoreState.THINKING -> 1700
                    CoreState.LISTENING -> 2900
                    CoreState.SPEAKING -> 3400
                    CoreState.CONFIRMING -> 5200
                    CoreState.ERROR -> 8000
                    CoreState.IDLE -> 10000
                },
                easing = LinearEasing
            )
        ),
        label = "inner_rot"
    )

    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (coreState == CoreState.LISTENING) 700 else 1300),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val waveRipple by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing)
        ),
        label = "wave_ripple"
    )

    val reactiveBoost by animateFloatAsState(
        targetValue = when (coreState) {
            CoreState.LISTENING -> 1.04f + audioLevel * 0.28f
            CoreState.SPEAKING -> 1.12f
            CoreState.THINKING -> 1.07f
            CoreState.CONFIRMING -> 1.05f
            CoreState.ERROR -> 1.03f
            CoreState.IDLE -> 1f
        },
        animationSpec = tween(120),
        label = "reactive_boost"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = (this.size.minDimension / 2f) * 0.85f

            // Radial holographic glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.34f),
                        JarvisColors.CoreBlue.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * 1.18f * reactiveBoost
                ),
                center = center,
                radius = baseRadius * 1.18f * reactiveBoost
            )

            // Animated voice ripple ring while listening or speaking
            if (coreState == CoreState.LISTENING || coreState == CoreState.SPEAKING) {
                val rippleRadius = baseRadius * (0.72f + waveRipple * 0.42f)
                drawCircle(
                    color = primaryColor.copy(alpha = (1f - waveRipple) * 0.48f),
                    radius = rippleRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Outer segmented arc ring
            rotate(degrees = outerRotation, pivot = center) {
                val r = baseRadius
                val arcRect = Size(r * 2, r * 2)
                val topLeft = Offset(center.x - r, center.y - r)
                val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)

                for (i in 0 until 4) {
                    drawArc(
                        color = primaryColor.copy(alpha = 0.88f),
                        startAngle = i * 90f + 12f,
                        sweepAngle = 54f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcRect,
                        style = stroke
                    )
                }
            }

            // Audio-reactive calibration tick marks
            val tickRadius = baseRadius * 0.82f
            for (angle in 0 until 360 step 15) {
                val rad = Math.toRadians(angle.toDouble())
                val audioKick = if (coreState == CoreState.LISTENING) {
                    ((angle % 45) / 45f) * audioLevel * 10.dp.toPx()
                } else 0f
                val inner = (if (angle % 45 == 0) tickRadius - 8.dp.toPx() else tickRadius - 4.dp.toPx()) - audioKick * 0.4f
                val outer = tickRadius + audioKick * 0.6f
                drawLine(
                    color = primaryColor.copy(alpha = if (angle % 45 == 0) 0.78f else 0.28f),
                    start = Offset(
                        center.x + (inner * cos(rad)).toFloat(),
                        center.y + (inner * sin(rad)).toFloat()
                    ),
                    end = Offset(
                        center.x + (outer * cos(rad)).toFloat(),
                        center.y + (outer * sin(rad)).toFloat()
                    ),
                    strokeWidth = if (angle % 45 == 0) 2.dp.toPx() else 1.dp.toPx()
                )
            }

            // Counter-rotating inner ring
            rotate(degrees = innerRotation, pivot = center) {
                val r = baseRadius * 0.63f
                val arcRect = Size(r * 2, r * 2)
                val topLeft = Offset(center.x - r, center.y - r)
                val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)

                for (i in 0 until 3) {
                    drawArc(
                        color = primaryColor.copy(alpha = 0.72f),
                        startAngle = i * 120f + 18f,
                        sweepAngle = 72f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcRect,
                        style = stroke
                    )
                }
            }

            // Pulsing central reactor core
            val coreRadius = baseRadius * 0.37f * pulse * reactiveBoost
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.28f),
                        JarvisColors.DarkNavy
                    ),
                    center = center,
                    radius = coreRadius
                ),
                radius = coreRadius,
                center = center
            )
            drawCircle(
                color = primaryColor.copy(alpha = 0.90f),
                radius = coreRadius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        Text(
            text = when (coreState) {
                CoreState.IDLE -> "JARVIS"
                CoreState.LISTENING -> "LISTEN"
                CoreState.THINKING -> "THINK"
                CoreState.SPEAKING -> "VOICE"
                CoreState.CONFIRMING -> "CONFIRM"
                CoreState.ERROR -> "ALERT"
            },
            color = JarvisColors.TextPrimary,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.8.sp
        )
    }
}
