package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAmbientUiSettings

/**
 * Performs gentle tactile haptics only when user preference enables ambient haptics.
 */
@Composable
fun rememberAmbientHaptic(): (HapticFeedbackType) -> Unit {
    val haptic = LocalHapticFeedback.current
    val enabled = LocalAmbientUiSettings.current.hapticsEnabled
    return { type ->
        if (enabled) {
            runCatching { haptic.performHapticFeedback(type) }
        }
    }
}

/**
 * Visible, serene infinite breathing dot + halo ring for active focus timers and live peer presence.
 */
@Composable
fun BreathingPulseDot(
    color: Color,
    isPulsing: Boolean,
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp,
    borderColor: Color? = null,
    testTag: String? = null
) {
    val boxModifier = modifier
        .size(dotSize * 2.8f)
        .let { if (testTag != null) it.testTag(testTag) else it }

    Box(
        modifier = boxModifier,
        contentAlignment = Alignment.Center
    ) {
        if (isPulsing) {
            val transition = rememberInfiniteTransition(label = "breathing_pulse_dot")
            val progress by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "pulse_halo_progress"
            )

            Canvas(modifier = Modifier.matchParentSize()) {
                val minRadius = dotSize.toPx() * 0.48f
                val maxRadius = (size.minDimension * 0.48f).coerceAtLeast(minRadius + 2f)
                val radius = minRadius + (maxRadius - minRadius) * progress
                val alpha = (1f - progress) * 0.72f
                val center = Offset(size.width * 0.5f, size.height * 0.5f)

                drawCircle(
                    color = color.copy(alpha = alpha * 0.38f),
                    radius = radius,
                    center = center
                )
                drawCircle(
                    color = color.copy(alpha = alpha),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
        }

        val coreMod = Modifier
            .size(dotSize)
            .clip(CircleShape)
            .background(color)
            .let {
                if (borderColor != null) it.border(1.5.dp, borderColor, CircleShape) else it
            }

        Box(modifier = coreMod)
    }
}

/**
 * Visible multi-second breathing radial aurora + pulsing halo ring behind active focus timers.
 */
@Composable
fun BreathingFocusAura(
    isRunning: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    if (!isRunning) return
    val transition = rememberInfiniteTransition(label = "focus_timer_aura")
    val breathFraction by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "focus_aura_breath"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val minDim = minOf(w, h)
        val radius = minDim * (0.42f + 0.14f * breathFraction)
        val primaryAlpha = 0.22f + 0.16f * breathFraction
        val secondaryAlpha = 0.10f + 0.10f * breathFraction
        val center = Offset(w * 0.5f, h * 0.5f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = primaryAlpha),
                    secondaryColor.copy(alpha = secondaryAlpha),
                    Color.Transparent
                ),
                center = center,
                radius = radius * 1.25f
            ),
            radius = radius * 1.25f,
            center = center
        )

        drawCircle(
            color = primaryColor.copy(alpha = 0.16f + 0.20f * breathFraction),
            radius = radius * 0.72f,
            center = center,
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
}
