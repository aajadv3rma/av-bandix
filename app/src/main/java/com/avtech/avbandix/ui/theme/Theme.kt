package com.avtech.avbandix.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Good = Color(0xFF18B87A)
val Warn = Color(0xFFE8A317)
val Bad = Color(0xFFE5484D)

private val Light = lightColorScheme(
    primary = Color(0xFF3454E8), onPrimary = Color.White,
    primaryContainer = Color(0xFFDFE5FF), onPrimaryContainer = Color(0xFF0B1A66),
    secondary = Color(0xFF51607F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E9F6), onSecondaryContainer = Color(0xFF17213B),
    tertiary = Color(0xFF007F72), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC6F3EC), onTertiaryContainer = Color(0xFF00201C),
    background = Color(0xFFF4F6FB), onBackground = Color(0xFF111729),
    surface = Color(0xFFF4F6FB), onSurface = Color(0xFF111729),
    surfaceVariant = Color(0xFFE6EAF3), onSurfaceVariant = Color(0xFF525C74),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFECEFF7),
    surfaceContainerHighest = Color(0xFFE4E8F2),
    outline = Color(0xFF8790A8), outlineVariant = Color(0xFFD5DAE8),
    error = Color(0xFFC62F36), errorContainer = Color(0xFFFFDAD8), onErrorContainer = Color(0xFF410006),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF93A8FF), onPrimary = Color(0xFF07186B),
    primaryContainer = Color(0xFF253679), onPrimaryContainer = Color(0xFFDFE5FF),
    secondary = Color(0xFFB7C3E0), onSecondary = Color(0xFF212C45),
    secondaryContainer = Color(0xFF232D47), onSecondaryContainer = Color(0xFFDEE5FA),
    tertiary = Color(0xFF4FDCCB), onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF0B4C44), onTertiaryContainer = Color(0xFFC6F3EC),
    background = Color(0xFF080C16), onBackground = Color(0xFFE6E9F4),
    surface = Color(0xFF080C16), onSurface = Color(0xFFE6E9F4),
    surfaceVariant = Color(0xFF1C243A), onSurfaceVariant = Color(0xFFA5AEC7),
    surfaceContainerLowest = Color(0xFF050810), surfaceContainerLow = Color(0xFF101627),
    surfaceContainer = Color(0xFF111829), surfaceContainerHigh = Color(0xFF192136),
    surfaceContainerHighest = Color(0xFF222B44),
    outline = Color(0xFF6B7594), outlineVariant = Color(0xFF283149),
    error = Color(0xFFFFB3AF), errorContainer = Color(0xFF73141B), onErrorContainer = Color(0xFFFFDAD8),
)

@Composable
private fun fade(c: Color): Color {
    val v by animateColorAsState(c, tween(450), label = "theme")
    return v
}

/** Cross-fades every surface when the theme flips. */
@Composable
private fun ColorScheme.animated(): ColorScheme = copy(
    primary = fade(primary), onPrimary = fade(onPrimary),
    primaryContainer = fade(primaryContainer), onPrimaryContainer = fade(onPrimaryContainer),
    secondaryContainer = fade(secondaryContainer), onSecondaryContainer = fade(onSecondaryContainer),
    tertiary = fade(tertiary),
    background = fade(background), onBackground = fade(onBackground),
    surface = fade(surface), onSurface = fade(onSurface),
    surfaceVariant = fade(surfaceVariant), onSurfaceVariant = fade(onSurfaceVariant),
    surfaceContainerLow = fade(surfaceContainerLow), surfaceContainer = fade(surfaceContainer),
    surfaceContainerHigh = fade(surfaceContainerHigh), surfaceContainerHighest = fade(surfaceContainerHighest),
    outline = fade(outline), outlineVariant = fade(outlineVariant),
)

private val base = Typography()
private val AppType = base.copy(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = base.labelSmall.copy(letterSpacing = 0.8.sp),
)

@Composable
fun BandixTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = (if (dark) Dark else Light).animated(),
        typography = AppType,
        shapes = Shapes(
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(16.dp),
        ),
        content = content,
    )
}
