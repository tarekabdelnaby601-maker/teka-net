package com.tarek.tekanet.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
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
private val DarkColors = darkColorScheme(
    primary = MintBright,
    onPrimary = Color(0xFF04231D),
    primaryContainer = MintDeep,
    onPrimaryContainer = Color(0xFFEAF5F2),
    secondary = Azure,
    onSecondary = Color(0xFF04121F),
    secondaryContainer = Color(0xFF10303F),
    onSecondaryContainer = Color(0xFFD6ECFF),
    tertiary = Mint,
    onTertiary = Color(0xFF04231D),
    tertiaryContainer = Color(0xFF0F3B34),
    onTertiaryContainer = Color(0xFFB9F5E6),
    background = Ink,
    onBackground = TextMain,
    surface = InkCardMid,
    onSurface = TextMain,
    surfaceVariant = InkCardTop,
    onSurfaceVariant = TextMuted,
    surfaceContainer = InkCardTop,
    surfaceContainerHigh = InkCardSmallTop,
    outline = TextFaint,
    outlineVariant = Hairline,
    error = Danger,
    onError = Color(0xFF2A0505),
    errorContainer = Color(0xFF3A1111),
    onErrorContainer = Color(0xFFFFD9D9),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0E7A63),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBFE9DE),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF1668A8),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6ECFF),
    onSecondaryContainer = Color(0xFF04223A),
    tertiary = Color(0xFF0E7A63),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCCEFE7),
    onTertiaryContainer = Color(0xFF06231D),
    background = Paper,
    onBackground = PaperText,
    surface = PaperCard,
    onSurface = PaperText,
    surfaceVariant = PaperCardAlt,
    onSurfaceVariant = PaperMuted,
    surfaceContainer = PaperCard,
    surfaceContainerHigh = PaperCardAlt,
    outline = PaperMuted,
    outlineVariant = PaperHairline,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFFB3261E),
)

/** True while the dark (mockup) scheme is active, so surfaces can draw their glows. */
val LocalDarkTheme = staticCompositionLocalOf { true }

val TekaNetShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

/**
 * Arabic-only app: layout direction is pinned to RTL whatever the phone's language is.
 */
@Composable
fun TekaNetTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalDarkTheme provides darkTheme,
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
