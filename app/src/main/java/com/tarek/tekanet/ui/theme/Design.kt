package com.tarek.tekanet.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.unit.sp

/**
 * The design system, in one place.
 *
 * Everything on a screen comes from here: five text sizes and one weight per role, one
 * spacing scale, one radius family, three surface levels, and semantic colours instead of
 * colours picked per screen. A screen that reaches outside this file for a colour or a
 * size is a bug, because that is exactly how an app starts looking assembled rather than
 * designed.
 */

/** The spacing scale. Every gap on every screen is one of these five. */
object Space {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x6 = 24.dp
}

/** One radius family: small controls, cards, and the one big sheet. */
object Radius {
    val sm = 10.dp
    val md = 14.dp
    val lg = 22.dp
}

/**
 * Five sizes, one weight each.
 *
 * The app had eleven text styles in use, which is why two screens that should have looked
 * like one product did not. A figure is the only style allowed to be this large, and the
 * only one that is bold.
 */
object TekText {
    /** The one figure size in the app: a tile's number, a hero total. */
    val display = TextStyle(
        fontFamily = CairoFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 44.sp,
    )

    /** Screen titles and card titles. */
    val title = TextStyle(
        fontFamily = CairoFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    )

    /** Running text and list rows. */
    val body = TextStyle(
        fontFamily = CairoFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
    )

    /** Button and strip labels, and anything that names a thing. */
    val label = TextStyle(
        fontFamily = CairoFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    )

    /** The small print under a figure, timestamps, units. */
    val micro = TextStyle(
        fontFamily = CairoFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp,
    )
}

/**
 * The colours a screen may use, by meaning rather than by hue.
 *
 * `accent` is the app's own colour and the only one that means "this is the thing to look
 * at". The tile colours exist because the reference page colours a figure by what it
 * measures, and the same figure has to keep the same colour on every screen.
 */
data class Palette(
    val base: Color,
    val raised: Color,
    val raisedHigh: Color,
    val sunken: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentAlt: Color,
    val positive: Color,
    val warning: Color,
    val danger: Color,
    val tileData: Color,
    val tilePackage: Color,
    val tileDevices: Color,
    val tileAlerts: Color,
    val tileChart: Color,
    val tileTools: Color,
    val tileLock: Color,
    val onTile: Color,
    val shadow: Color,
)

/**
 * One accent, one family of tints.
 *
 * The old palette had a bright mint accent, a blue second accent, a separate green for
 * "fine", and seven tile colours each at its own saturation: it read as several products
 * stacked in one app. Everything chromatic here is now one hue - a calm teal-green - with
 * its tints and shades, and the semantic colours (fine, warning, danger) are the only other
 * hues, held at the same chroma so nothing shouts over anything else.
 */
val DarkPalette = Palette(
    base = Color(0xFF070D0E),
    raised = Color(0xFF101A1A),
    raisedHigh = Color(0xFF162322),
    sunken = Color(0xFF050A0A),
    hairline = Color(0x1F8FE3D2),
    textPrimary = Color(0xFFE9F4F1),
    textSecondary = Color(0xFF9FB9B3),
    textTertiary = Color(0xFF6E8A85),
    accent = Color(0xFF3ACFB0),
    onAccent = Color(0xFF04231D),
    // The same family, cooler and quieter: a second accent, not a second palette.
    accentAlt = Color(0xFF2FA9C0),
    positive = Color(0xFF4FD08A),
    warning = Color(0xFFE0A44A),
    danger = Color(0xFFE5645F),
    // Equal chroma and equal lightness: seven hues that sit beside each other instead of
    // competing. This is what makes a grid of tiles read as one system.
    tileData = Color(0xFF12856F),
    tilePackage = Color(0xFF2A6FA8),
    tileDevices = Color(0xFF3A6E8F),
    tileAlerts = Color(0xFFA9761F),
    tileChart = Color(0xFF5A54A8),
    tileTools = Color(0xFF2A403E),
    tileLock = Color(0xFF8E4356),
    onTile = Color(0xFFF4FFFC),
    shadow = Color(0xFF000000),
)

val LightPalette = Palette(
    base = Color(0xFFF4FAF9),
    raised = Color(0xFFFFFFFF),
    raisedHigh = Color(0xFFFFFFFF),
    sunken = Color(0xFFE8F1EF),
    hairline = Color(0x1A0E5F52),
    textPrimary = Color(0xFF0A1F1B),
    textSecondary = Color(0xFF476660),
    textTertiary = Color(0xFF6E8B85),
    accent = Color(0xFF0E7A63),
    onAccent = Color(0xFFFFFFFF),
    accentAlt = Color(0xFF166A88),
    positive = Color(0xFF1E9A63),
    warning = Color(0xFF8A5B12),
    danger = Color(0xFFB03A34),
    tileData = Color(0xFF0C6E5B),
    tilePackage = Color(0xFF205E8E),
    tileDevices = Color(0xFF2F5E7A),
    tileAlerts = Color(0xFF8A5F12),
    tileChart = Color(0xFF4A4490),
    tileTools = Color(0xFF2C4442),
    tileLock = Color(0xFF7C3A4B),
    onTile = Color(0xFFF4FFFC),
    shadow = Color(0x22000000),
)

/**
 * The palette in force. Read it, never a literal: a screen that names a colour is a screen
 * that will drift the moment the palette changes.
 */
val LocalPalette = androidx.compose.runtime.staticCompositionLocalOf { DarkPalette }

/** How high a surface sits: flat on the page, raised, or raised and lit. */
enum class Surface { Flat, Raised, Floating }

/**
 * Paints a surface: the material, the lit top edge and the shadow.
 *
 * The lit edge is what makes a card read as a physical panel rather than a rectangle of
 * colour, and it is drawn rather than layered so a card costs one draw call.
 */
fun Modifier.surface(
    palette: Palette,
    level: Surface = Surface.Raised,
    shape: Shape = RoundedCornerShape(Radius.md),
): Modifier = this
    .then(
        if (level == Surface.Flat) Modifier else Modifier.shadow(
            elevation = if (level == Surface.Floating) 18.dp else 10.dp,
            shape = shape,
            ambientColor = palette.shadow,
            spotColor = palette.shadow,
        ),
    )
    .clip(shape)
    .drawBehind {
        val top = when (level) {
            Surface.Flat -> palette.sunken
            Surface.Raised -> palette.raised
            Surface.Floating -> palette.raisedHigh
        }
        drawRect(
            Brush.verticalGradient(
                colors = listOf(top, palette.base),
                startY = 0f,
                endY = size.height * 1.1f,
            ),
        )
        // The lit top edge: one line of light where the panel would catch it.
        drawRect(
            Brush.verticalGradient(
                colors = listOf(palette.textPrimary.copy(alpha = 0.07f), Color.Transparent),
                startY = 0f,
                endY = size.height * 0.35f,
            ),
        )
        drawRect(
            Brush.horizontalGradient(
                colors = listOf(Color.Transparent, palette.accent.copy(alpha = 0.10f), Color.Transparent),
                startX = 0f,
                endX = size.width,
            ),
            topLeft = Offset(0f, size.height - 1.5f),
            size = androidx.compose.ui.geometry.Size(size.width, 1.5f),
        )
    }
    .border(1.dp, palette.hairline, shape)

/**
 * The press response every tappable gets: it sinks and dims a little, then comes back.
 *
 * One behaviour for the whole app, so a tap feels the same on a tile, a row and a button.
 */
fun Modifier.pressSink(pressed: Boolean): Modifier = graphicsLayer {
    val scale = if (pressed) 0.985f else 1f
    scaleX = scale
    scaleY = scale
    alpha = if (pressed) 0.94f else 1f
}

/**
 * A panel: the only container the app uses.
 *
 * `onClick` is present or it is not - a panel that looks tappable and is not is the thing
 * that makes an interface feel dead.
 */
@Composable
fun Panel(
    palette: Palette,
    modifier: Modifier = Modifier,
    level: Surface = Surface.Raised,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(Radius.md)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .surface(palette, level, shape)
            .pressSink(pressed)
            .then(
                if (onClick != null) {
                    Modifier.combinedClick(onClick, interaction)
                } else {
                    Modifier
                },
            )
            .padding(Space.x4),
        verticalArrangement = Arrangement.spacedBy(Space.x3),
        content = content,
    )
}

/** clickable with a shared interaction source, so the sink and the ripple agree. */
@Composable
private fun Modifier.combinedClick(
    onClick: () -> Unit,
    interaction: MutableInteractionSource,
): Modifier = this.clickable(
    interactionSource = interaction,
    indication = LocalIndication.current,
    onClick = onClick,
)

/**
 * A screen that has nothing in it yet says what it is for and offers the one thing that
 * fills it. A blank area is what makes an app look unfinished.
 */
@Composable
fun EmptyPanel(
    palette: Palette,
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Panel(palette = palette, level = Surface.Flat) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(palette.accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(Space.x3))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = TekText.label, color = palette.textPrimary)
                Text(body, style = TekText.micro, color = palette.textTertiary)
            }
        }
        if (actionLabel != null && onAction != null) {
            androidx.compose.material3.TextButton(onClick = onAction) {
                Text(actionLabel, style = TekText.label, color = palette.accent)
            }
        }
    }
}

/** A screen that is still reading says so in the same place its content will appear. */
@Composable
fun LoadingPanel(palette: Palette, label: String, lines: Int = 3) {
    Panel(palette = palette, level = Surface.Flat) {
        Text(label, style = TekText.label, color = palette.textSecondary)
        repeat(lines) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (index == lines - 1) 0.6f else 1f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(palette.textPrimary.copy(alpha = 0.06f)),
            )
        }
    }
}

/** A screen that failed says what failed, and what to do about it. */
@Composable
fun ErrorPanel(
    palette: Palette,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Panel(palette = palette, level = Surface.Flat) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = palette.danger,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(Space.x2))
            Text(title, style = TekText.label, color = palette.textPrimary)
        }
        Text(body, style = TekText.micro, color = palette.textSecondary)
        if (actionLabel != null && onAction != null) {
            androidx.compose.material3.TextButton(onClick = onAction) {
                Text(actionLabel, style = TekText.label, color = palette.accent)
            }
        }
    }
}

/** Centred small print, used at the foot of a panel that needs one more sentence. */
@Composable
fun PanelNote(text: String, color: Color) {
    Text(
        text = text,
        style = TekText.micro,
        color = color,
        textAlign = TextAlign.Start,
        modifier = Modifier.fillMaxWidth(),
    )
}
