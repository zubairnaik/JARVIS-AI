package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisColors
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun VoiceWaveform(
    coreState: CoreState,
    audioLevel: Float,
    modifier: Modifier = Modifier,
    barCount: Int = 28
) {
    val transition = rememberInfiniteTransition(label = "voice_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing)
        ),
        label = "wave_phase"
    )

    val barColor: Color = when (coreState) {
        CoreState.LISTENING -> Color(0xFF00D4FF)
        CoreState.SPEAKING -> JarvisColors.EmeraldGlow
        CoreState.THINKING -> JarvisColors.VioletPulse
        CoreState.CONFIRMING -> JarvisColors.AmberWarn
        CoreState.ERROR -> JarvisColors.AlertCoral
        CoreState.IDLE -> JarvisColors.HoloCyan.copy(alpha = 0.45f)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        val spacing = size.width / barCount
        val barWidth = (spacing * 0.56f).coerceAtLeast(3f)
        val centerY = size.height / 2f
        val maxH = size.height * 0.88f

        val energy = when (coreState) {
            CoreState.LISTENING -> (0.28f + audioLevel * 0.72f).coerceIn(0.28f, 1f)
            CoreState.SPEAKING -> 0.68f
            CoreState.THINKING -> 0.42f
            CoreState.CONFIRMING -> 0.25f
            CoreState.ERROR -> 0.30f
            CoreState.IDLE -> 0.14f
        }

        for (i in 0 until barCount) {
            val norm = (i.toFloat() / (barCount - 1)) * 2f - 1f
            val envelope = (1f - norm * norm).coerceAtLeast(0.18f)
            val wave = abs(sin(phase + i * 0.55f))
            val heightPx = (maxH * energy * envelope * (0.35f + 0.65f * wave)).coerceAtLeast(4f)
            val x = i * spacing + (spacing - barWidth) / 2f
            drawRoundRect(
                color = barColor.copy(alpha = (0.35f + 0.65f * envelope).coerceIn(0.2f, 1f)),
                topLeft = Offset(x, centerY - heightPx / 2f),
                size = Size(barWidth, heightPx),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
