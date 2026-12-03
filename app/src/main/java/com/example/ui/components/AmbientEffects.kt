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
 * Serene, smooth infinite breathing dot for live focus timers and online friend presence.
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
        .size(dotSize * 2.1f)
        .let { if (testTag != null) it.testTag(testTag) else it }

    Box(
        modifier = boxModifier,
        contentAlignment = Alignment.Center
    ) {
        if (isPulsing) {
            val transition = rememberInfiniteTransition(label = "breathing_pulse_dot")
            val scale by transition.animateFloat(
                initialValue = 1.0f,
                targetValue = 2.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "pulse_halo_scale"
            )
            val alpha by transition.animateFloat(
                initialValue = 0.52f,
                targetValue = 0.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "pulse_halo_alpha"
            )

            Canvas(modifier = Modifier.matchParentSize()) {
                val baseRadius = dotSize.toPx() * 0.5f
                drawCircle(
                    color = color.copy(alpha = alpha),
                    radius = (baseRadius * scale).coerceAtMost(size.minDimension * 0.5f),
                    center = Offset(size.width * 0.5f, size.height * 0.5f)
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
 * Gentle multi-second breathing radial aura behind active focus timers.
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
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "focus_aura_breath"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val minDim = minOf(w, h)
        val radius = minDim * (0.48f + 0.14f * breathFraction)
        val primaryAlpha = 0.14f + 0.12f * breathFraction
        val secondaryAlpha = 0.06f + 0.08f * breathFraction
        val center = Offset(w * 0.5f, h * 0.5f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = primaryAlpha),
                    secondaryColor.copy(alpha = secondaryAlpha),
                    Color.Transparent
                ),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
    }
}
