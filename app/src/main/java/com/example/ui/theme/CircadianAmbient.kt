package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
    val ambientWash: Color
)

@Immutable
data class AmbientUiSettings(
    val circadianEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val isDarkTheme: Boolean = true,
    val circadianMood: CircadianMood? = null
)

val LocalAmbientUiSettings = staticCompositionLocalOf { AmbientUiSettings() }

fun circadianMoodForHour(hourOfDay: Int, isDarkTheme: Boolean): CircadianMood {
    val hour = ((hourOfDay % 24) + 24) % 24
    val phase = when (hour) {
        in 5..8 -> CircadianPhase.DAWN
        in 9..16 -> CircadianPhase.DAYLIGHT
        in 17..20 -> CircadianPhase.DUSK
        else -> CircadianPhase.NIGHT
    }
    return when (phase) {
        CircadianPhase.DAWN -> if (isDarkTheme) {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFFFDBA74),   // Soft morning peach
                secondaryGlow = Color(0xFFFB7185), // Warm rose mist
                ambientWash = Color(0x22FDBA74)
            )
        } else {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFFEA580C),
                secondaryGlow = Color(0xFFE11D48),
                ambientWash = Color(0x14FDBA74)
            )
        }
        CircadianPhase.DAYLIGHT -> if (isDarkTheme) {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFF38BDF8),   // Sky cyan
                secondaryGlow = Color(0xFF10E3A2), // Crisp aurora jade
                ambientWash = Color(0x1C38BDF8)
            )
        } else {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFF0284C7),
                secondaryGlow = Color(0xFF007A5A),
                ambientWash = Color(0x1238BDF8)
            )
        }
        CircadianPhase.DUSK -> if (isDarkTheme) {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFFF59E0B),   // Golden sunset amber
                secondaryGlow = Color(0xFFA78BFA), // Twilight violet
                ambientWash = Color(0x20F59E0B)
            )
        } else {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFFD97706),
                secondaryGlow = Color(0xFF7C3AED),
                ambientWash = Color(0x14F59E0B)
            )
        }
        CircadianPhase.NIGHT -> if (isDarkTheme) {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFF6366F1),   // Deep starlight indigo
                secondaryGlow = Color(0xFF10E3A2), // Aurora emerald
                ambientWash = Color(0x1E6366F1)
            )
        } else {
            CircadianMood(
                phase = phase,
                primaryGlow = Color(0xFF4F46E5),
                secondaryGlow = Color(0xFF0D9488),
                ambientWash = Color(0x126366F1)
            )
        }
    }
}

@Composable
fun rememberCircadianMood(
    enabled: Boolean,
    isDarkTheme: Boolean
): CircadianMood? {
    var currentHour by remember {
        mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    }

    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        while (true) {
            currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            delay(60_000L)
        }
    }

    if (!enabled) return null

    val target = remember(currentHour, isDarkTheme) {
        circadianMoodForHour(currentHour, isDarkTheme)
    }

    val animatedPrimary by animateColorAsState(
        targetValue = target.primaryGlow,
        animationSpec = tween(durationMillis = 1200),
        label = "circadian_primary_glow"
    )
    val animatedSecondary by animateColorAsState(
        targetValue = target.secondaryGlow,
        animationSpec = tween(durationMillis = 1200),
        label = "circadian_secondary_glow"
    )
    val animatedWash by animateColorAsState(
        targetValue = target.ambientWash,
        animationSpec = tween(durationMillis = 1200),
        label = "circadian_ambient_wash"
    )

    return CircadianMood(
        phase = target.phase,
        primaryGlow = animatedPrimary,
        secondaryGlow = animatedSecondary,
        ambientWash = animatedWash
    )
}

fun Modifier.ambientCircadianBackdrop(
    mood: CircadianMood?,
    intensity: Float = 1f,
    centerYFraction: Float = 0.14f
): Modifier {
    if (mood == null) return this
    val clampedIntensity = intensity.coerceIn(0.2f, 1.5f)
    return this.drawBehind {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawBehind

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    mood.primaryGlow.copy(alpha = (0.14f * clampedIntensity).coerceAtMost(0.30f)),
                    mood.primaryGlow.copy(alpha = (0.05f * clampedIntensity).coerceAtMost(0.12f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.22f, h * centerYFraction),
                radius = w * 0.85f
            ),
            radius = w * 0.85f,
            center = Offset(w * 0.22f, h * centerYFraction)
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    mood.secondaryGlow.copy(alpha = (0.11f * clampedIntensity).coerceAtMost(0.24f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.86f, h * (centerYFraction + 0.18f)),
                radius = w * 0.72f
            ),
            radius = w * 0.72f,
            center = Offset(w * 0.86f, h * (centerYFraction + 0.18f))
        )
    }
}
