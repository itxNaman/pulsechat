package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import java.util.Calendar

enum class CircadianMode(val key: String, val label: String) {
    AUTO("auto", "Auto"),
    DAWN("dawn", "Dawn Warmth"),
    DAYLIGHT("daylight", "Crisp Daylight"),
    DUSK("dusk", "Sunset Amber"),
    NIGHT("night", "Midnight Aurora");

    fun next(): CircadianMode {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromKey(key: String?): CircadianMode = entries.find { it.key == key } ?: AUTO
    }
}

enum class CircadianPhase(val label: String) {
    DAWN("Dawn Warmth"),
    DAYLIGHT("Crisp Daylight"),
    DUSK("Sunset Amber"),
    NIGHT("Midnight Aurora")
}

@Immutable
data class CircadianMood(
    val phase: CircadianPhase,
    val primaryGlow: Color,
    val secondaryGlow: Color,
    val ambientWash: Color,
    val isManualOverride: Boolean = false
)

@Immutable
data class AmbientUiSettings(
    val circadianEnabled: Boolean = true,
    val circadianMode: CircadianMode = CircadianMode.AUTO,
    val hapticsEnabled: Boolean = true,
    val isDarkTheme: Boolean = true,
    val circadianMood: CircadianMood? = null
)

val LocalAmbientUiSettings = staticCompositionLocalOf { AmbientUiSettings() }

fun circadianMoodForHour(
    hourOfDay: Int,
    isDarkTheme: Boolean,
    modeOverride: CircadianMode = CircadianMode.AUTO
): CircadianMood {
    val phase = when (modeOverride) {
        CircadianMode.DAWN -> CircadianPhase.DAWN
        CircadianMode.DAYLIGHT -> CircadianPhase.DAYLIGHT
        CircadianMode.DUSK -> CircadianPhase.DUSK
        CircadianMode.NIGHT -> CircadianPhase.NIGHT
        CircadianMode.AUTO -> {
            val hour = ((hourOfDay % 24) + 24) % 24
            when (hour) {
                in 5..8 -> CircadianPhase.DAWN
                in 9..16 -> CircadianPhase.DAYLIGHT
                in 17..20 -> CircadianPhase.DUSK
                else -> CircadianPhase.NIGHT
            }
        }
    }
    val isManual = modeOverride != CircadianMode.AUTO
    return when (phase) {
        CircadianPhase.DAWN -> if (isDarkTheme) {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFFFFB067),   // Warm sunrise coral-amber
                secondaryGlow = Color(0xFFFB7185), // Rose mist
                ambientWash = Color(0x38FFB067),
                isManualOverride = isManual
            )
        } else {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFFF97316),
                secondaryGlow = Color(0xFFF43F5E),
                ambientWash = Color(0x28F97316),
                isManualOverride = isManual
            )
        }
        CircadianPhase.DAYLIGHT -> if (isDarkTheme) {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFF38BDF8),   // Crisp sky cyan
                secondaryGlow = Color(0xFF10E3A2), // Luminous aurora jade
                ambientWash = Color(0x3438BDF8),
                isManualOverride = isManual
            )
        } else {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFF0EA5E9),
                secondaryGlow = Color(0xFF059669),
                ambientWash = Color(0x260EA5E9),
                isManualOverride = isManual
            )
        }
        CircadianPhase.DUSK -> if (isDarkTheme) {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFFF59E0B),   // Golden sunset amber
                secondaryGlow = Color(0xFFC084FC), // Twilight orchid
                ambientWash = Color(0x36F59E0B),
                isManualOverride = isManual
            )
        } else {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFFD97706),
                secondaryGlow = Color(0xFF9333EA),
                ambientWash = Color(0x28D97706),
                isManualOverride = isManual
            )
        }
        CircadianPhase.NIGHT -> if (isDarkTheme) {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFF818CF8),   // Luminous starlight indigo
                secondaryGlow = Color(0xFF10E3A2), // Aurora emerald
                ambientWash = Color(0x34818CF8),
                isManualOverride = isManual
            )
        } else {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFF6366F1),
                secondaryGlow = Color(0xFF0D9488),
                ambientWash = Color(0x246366F1),
                isManualOverride = isManual
            )
        }
    }
}

@Composable
fun rememberCircadianMood(
    enabled: Boolean,
    isDarkTheme: Boolean,
    modeOverride: CircadianMode = CircadianMode.AUTO
): CircadianMood? {
    var currentHour by remember {
        mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    }

    LaunchedEffect(enabled, modeOverride) {
        if (!enabled || modeOverride != CircadianMode.AUTO) return@LaunchedEffect
        while (true) {
            currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            delay(60_000L)
        }
    }

    if (!enabled) return null

    val target = remember(currentHour, isDarkTheme, modeOverride) {
        circadianMoodForHour(currentHour, isDarkTheme, modeOverride)
    }

    val animatedPrimary by animateColorAsState(
        targetValue = target.primaryGlow,
        animationSpec = tween(durationMillis = 900),
        label = "circadian_primary_glow"
    )
    val animatedSecondary by animateColorAsState(
        targetValue = target.secondaryGlow,
        animationSpec = tween(durationMillis = 900),
        label = "circadian_secondary_glow"
    )
    val animatedWash by animateColorAsState(
        targetValue = target.ambientWash,
        animationSpec = tween(durationMillis = 900),
        label = "circadian_ambient_wash"
    )

    return CircadianMood(
        phase = target.phase,
        primaryGlow = animatedPrimary,
        secondaryGlow = animatedSecondary,
        ambientWash = animatedWash,
        isManualOverride = target.isManualOverride
    )
}

/**
 * Full-screen subtle animated ambient light wash that renders behind transparent Scaffolds and frosted surfaces
 * so circadian warmth/coolness is clearly visible and organic.
 */
@Composable
fun CircadianAmbientLayer(
    mood: CircadianMood?,
    modifier: Modifier = Modifier,
    intensity: Float = 1f
) {
    if (mood == null) return
    val clamped = intensity.coerceIn(0.3f, 1.4f)
    val transition = rememberInfiniteTransition(label = "circadian_ambient_drift")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "circadian_drift_fraction"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val orb1Center = Offset(w * (0.14f + 0.08f * drift), h * (0.09f + 0.03f * drift))
        val orb1Radius = w * (0.78f + 0.08f * drift)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    mood.primaryGlow.copy(alpha = (0.30f * clamped).coerceAtMost(0.45f)),
                    mood.primaryGlow.copy(alpha = (0.12f * clamped).coerceAtMost(0.24f)),
                    Color.Transparent
                ),
                center = orb1Center,
                radius = orb1Radius
            ),
            radius = orb1Radius,
            center = orb1Center
        )

        val orb2Center = Offset(w * (0.90f - 0.07f * drift), h * (0.28f - 0.04f * drift))
        val orb2Radius = w * (0.70f + 0.06f * (1f - drift))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    mood.secondaryGlow.copy(alpha = (0.24f * clamped).coerceAtMost(0.38f)),
                    mood.secondaryGlow.copy(alpha = (0.09f * clamped).coerceAtMost(0.18f)),
                    Color.Transparent
                ),
                center = orb2Center,
                radius = orb2Radius
            ),
            radius = orb2Radius,
            center = orb2Center
        )

        val orb3Center = Offset(w * (0.50f + 0.06f * (1f - drift)), h * 0.92f)
        val orb3Radius = w * 0.85f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    mood.primaryGlow.copy(alpha = (0.16f * clamped).coerceAtMost(0.28f)),
                    Color.Transparent
                ),
                center = orb3Center,
                radius = orb3Radius
            ),
            radius = orb3Radius,
            center = orb3Center
        )
    }
}

fun Modifier.ambientCircadianBackdrop(
    mood: CircadianMood?,
    intensity: Float = 1f,
    centerYFraction: Float = 0.14f
): Modifier {
    if (mood == null) return this
    val clampedIntensity = intensity.coerceIn(0.3f, 1.5f)
    return this.drawBehind {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawBehind

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    mood.primaryGlow.copy(alpha = (0.28f * clampedIntensity).coerceAtMost(0.42f)),
                    mood.primaryGlow.copy(alpha = (0.11f * clampedIntensity).coerceAtMost(0.22f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.18f, h * centerYFraction),
                radius = w * 0.85f
            ),
            radius = w * 0.85f,
            center = Offset(w * 0.18f, h * centerYFraction)
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    mood.secondaryGlow.copy(alpha = (0.22f * clampedIntensity).coerceAtMost(0.34f)),
                    mood.secondaryGlow.copy(alpha = (0.08f * clampedIntensity).coerceAtMost(0.16f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.88f, h * (centerYFraction + 0.18f)),
                radius = w * 0.72f
            ),
            radius = w * 0.72f,
            center = Offset(w * 0.88f, h * (centerYFraction + 0.18f))
        )
    }
}
