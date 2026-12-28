package com.tarek.tekanet.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Dark is the design the mockup sets, so it is the default. A light variant of the same
 * teal language exists for a phone that is set to light mode, so nothing looks broken.
 */
// The Material scheme is a projection of the token palette, not a second set of colours:
// a component that reads primary or surfaceVariant gets the sheet's turquoise and glass
// without any screen having to name a colour.
private val DarkColors = darkColorScheme(
    primary = DarkPalette.accent,
    onPrimary = DarkPalette.onAccent,
    primaryContainer = DarkPalette.sunken,
    onPrimaryContainer = DarkPalette.textPrimary,
    secondary = DarkPalette.accentAlt,
    onSecondary = DarkPalette.onAccent,
    secondaryContainer = DarkPalette.raisedHigh,
    onSecondaryContainer = DarkPalette.textPrimary,
    tertiary = DarkPalette.positive,
    onTertiary = DarkPalette.onAccent,
    tertiaryContainer = DarkPalette.raised,
    onTertiaryContainer = DarkPalette.textPrimary,
    background = DarkPalette.base,
    onBackground = DarkPalette.textPrimary,
    surface = DarkPalette.raised,
    onSurface = DarkPalette.textPrimary,
    surfaceVariant = DarkPalette.raisedHigh,
    onSurfaceVariant = DarkPalette.textSecondary,
    surfaceContainer = DarkPalette.raised,
    surfaceContainerHigh = DarkPalette.raisedHigh,
    outline = DarkPalette.textTertiary,
    outlineVariant = DarkPalette.hairline,
    error = DarkPalette.danger,
    onError = Color(0xFF2A0505),
    errorContainer = Color(0xFF3A1111),
    onErrorContainer = Color(0xFFFFD9D9),
)

private val LightColors = lightColorScheme(
    primary = LightPalette.accent,
    onPrimary = LightPalette.onAccent,
    primaryContainer = LightPalette.tileDevices,
    onPrimaryContainer = LightPalette.onTile,
    secondary = LightPalette.accentAlt,
    onSecondary = Color.White,
    secondaryContainer = LightPalette.raisedHigh,
    onSecondaryContainer = LightPalette.textPrimary,
    tertiary = LightPalette.positive,
    onTertiary = Color.White,
    tertiaryContainer = LightPalette.sunken,
    onTertiaryContainer = LightPalette.textPrimary,
    background = LightPalette.base,
    onBackground = LightPalette.textPrimary,
    surface = LightPalette.raisedHigh,
    onSurface = LightPalette.textPrimary,
    surfaceVariant = LightPalette.sunken,
    onSurfaceVariant = LightPalette.textSecondary,
    surfaceContainer = LightPalette.raisedHigh,
    surfaceContainerHigh = LightPalette.sunken,
    outline = LightPalette.textTertiary,
    outlineVariant = LightPalette.hairline,
    error = LightPalette.danger,
    onError = Color.White,
    errorContainer = Color(0x1FC0563A),
    onErrorContainer = LightPalette.danger,
)

/** True while the dark (mockup) scheme is active, so surfaces can draw their glows. */
val LocalDarkTheme = staticCompositionLocalOf { true }

val TekaNetShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/**
 * Arabic-only app: layout direction is pinned to RTL whatever the phone's language is.
 */
@Composable
fun TekaNetTheme(
    darkTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    // The whole app, both roles: smaller on every phone, smallest on narrow ones, and a
    // large system font is capped.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val width = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val scale = (width / 440f).coerceIn(0.78f, 0.92f)
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
            density.density * scale,
            density.fontScale.coerceAtMost(1.1f),
        ),
        LocalDarkTheme provides false,
        LocalPalette provides if (darkTheme) DarkPalette else LightPalette,
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = TekaTypography,
            shapes = TekaNetShapes,
            content = content,
        )
    }
}
