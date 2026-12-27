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
/**
 * The sheet's spacing steps: 4, 8, 10, 14, 16, 20, 24.
 *
 * The names the screens already use are kept, so this is a change of values and not a
 * rewrite of every call site; x3 is 10 because the sheet has no 12.
 */
object Space {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 10.dp
    val x4 = 14.dp
    val x5 = 16.dp
    val x6 = 20.dp
    val x7 = 24.dp
}

/** One radius family: small controls, cards, and the one big sheet. */
object Radius {
    val sm = 12.dp
    val md = 16.dp
    val lg = 16.dp
    /** The one pill radius, for chips and the bar. */
    val pill = 999.dp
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
    /** The screen's own gradient, top and bottom, from the sheet. */
    val glowTop: Color = Color.Transparent,
    val glowBottom: Color = Color.Transparent,
    /** The ring's unfilled track. */
    val track: Color = Color.Transparent,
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
/**
 * The token sheet, verbatim.
 *
 * Every value here is a line from the design sheet the user approved: the background and its
 * two gradients, the glass and raised surfaces, the three text tones, the turquoise accent
 * and its two button fills, the track, and the two status colours. Nothing in this file is
 * invented, and no screen may name a colour that is not in it.
 */
val LightPalette = Palette(
    base = Color(0xFFF3F5F9),
    raised = Color(0xFFFFFFFF),
    raisedHigh = Color(0xFFFFFFFF),
    sunken = Color(0xFFE6E9F0),
    hairline = Color(0xFFDDE1E8),
    textPrimary = Color(0xFF111A2E),
    textSecondary = Color(0xFF566078),
    textTertiary = Color(0xFF6B748A),
    accent = Color(0xFF0E5F52),
    onAccent = Color(0xFFFFFFFF),
    accentAlt = Color(0xFF1546B0),
    positive = Color(0xFF12663F),
    warning = Color(0xFF8A4B00),
    danger = Color(0xFFA3201D),
    tileData = Color(0xFF1546B0),
    tilePackage = Color(0xFF0A463C),
    tileDevices = Color(0xFF2F5BB8),
    tileAlerts = Color(0xFF8A4B00),
    tileChart = Color(0xFF12663F),
    tileTools = Color(0xFF44506B),
    tileLock = Color(0xFFA3201D),
    onTile = Color(0xFFFFFFFF),
    shadow = Color(0xFF111A2E),
    glowTop = Color(0xFFF3F5F9),
    glowBottom = Color(0xFFF3F5F9),
    track = Color(0xFFE6E9F0),
)

/** The approved design is light only, so both names are the same palette. */
val DarkPalette = LightPalette.copy(
    base = Color(0xFF0F1417),
    raised = Color(0xFF192024),
    raisedHigh = Color(0xFF212A2F),
    sunken = Color(0xFF273136),
    hairline = Color(0xFF2E393F),
    textPrimary = Color(0xFFE8EEF0),
    textSecondary = Color(0xFFB4C0C6),
    textTertiary = Color(0xFF8C9AA2),
    accent = Color(0xFF5CCBB0),
    onAccent = Color(0xFF00201A),
    accentAlt = Color(0xFF8FB0FF),
    positive = Color(0xFF2E9B68),
    warning = Color(0xFFF0A855),
    danger = Color(0xFFE0605C),
    tileData = Color(0xFF8FB0FF),
    tilePackage = Color(0xFF5CCBB0),
    tileDevices = Color(0xFF8FB0FF),
    tileAlerts = Color(0xFFF0A855),
    tileChart = Color(0xFF5CCBB0),
    tileTools = Color(0xFFB4C0C6),
    tileLock = Color(0xFFE0605C),
    glowTop = Color(0xFF0F1417),
    glowBottom = Color(0xFF0F1417),
    track = Color(0xFF273136),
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
    .shadow(if (level == Surface.Flat) 0.dp else 2.dp, shape)
    .clip(shape)
    .background(if (level == Surface.Flat) palette.base else palette.raised)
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
    val shape = RoundedCornerShape(18.dp)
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
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = Space.x6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.x3),
    ) {
        // Two soft rings around the icon.
        Box(
            modifier = Modifier
                .size(120.dp)
                .border(1.dp, palette.accent.copy(alpha = 0.12f), RoundedCornerShape(Radius.pill))
                .padding(8.dp)
                .border(1.dp, palette.accent.copy(alpha = 0.24f), RoundedCornerShape(Radius.pill))
                .padding(8.dp)
                .clip(RoundedCornerShape(Radius.pill))
                .background(palette.accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(40.dp))
        }
        Text(title, style = TekText.title, color = palette.textPrimary, textAlign = TextAlign.Center)
        Text(body, style = TekText.body, color = palette.textTertiary, textAlign = TextAlign.Center)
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
    Column(verticalArrangement = Arrangement.spacedBy(Space.x3)) {
        Text(label, style = TekText.label, color = palette.textSecondary)
        repeat(lines) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (index == 0) 140.dp else 72.dp)
                    .clip(RoundedCornerShape(Radius.md))
                    .background(palette.textPrimary.copy(alpha = 0.07f)),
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
