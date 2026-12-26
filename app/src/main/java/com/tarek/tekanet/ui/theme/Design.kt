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
    val sm = 9.dp
    val md = 16.dp
    val lg = 22.dp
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
val DarkPalette = Palette(
    base = Color(0xFF050E0D),
    raised = Color(0x1AFFFFFF),      // rgba(255,255,255,.10)
    raisedHigh = Color(0x1FFFFFFF),  // one step brighter, for a pressed row
    sunken = Color(0xFF0A1514),
    hairline = Color(0x13FFFFFF),    // rgba(255,255,255,.075)
    textPrimary = Color(0xFFEAFBF6),
    textSecondary = Color(0xFF7FA8A1),
    textTertiary = Color(0xFF6C8F89),
    accent = Color(0xFF2AE3C2),
    onAccent = Color(0xFF04211D),
    accentAlt = Color(0xFF5CF2D6),
    positive = Color(0xFF3AF0D0),
    warning = Color(0xFFFFB27A),
    danger = Color(0xFFFF8A6B),
    tileData = Color(0xFF2AE3C2),
    tilePackage = Color(0xFF5CF3D8),
    tileDevices = Color(0xFF0FAE96),
    tileAlerts = Color(0xFFFFB27A),
    tileChart = Color(0xFF3AF0D0),
    tileTools = Color(0x14FFFFFF),
    tileLock = Color(0xFFFF8A6B),
    onTile = Color(0xFF04211D),
    shadow = Color(0xFF000000),
    glowTop = Color(0x332AE3C2),      // rgba(42,227,194,.20)
    glowBottom = Color(0x4D0B7869),   // rgba(11,120,105,.30)
    track = Color(0x12FFFFFF),        // rgba(255,255,255,.07)
)

val LightPalette = Palette(
    base = Color(0xFFEEF4F2),
    raised = Color(0xE0FFFFFF),      // rgba(255,255,255,.88), the glass surface
    raisedHigh = Color(0xFFFFFFFF),
    sunken = Color(0xFFE6EFEC),
    hairline = Color(0x160A3C36),    // rgba(10,60,54,.085)
    textPrimary = Color(0xFF08211E),
    textSecondary = Color(0xFF5B7A75),
    textTertiary = Color(0xFF8FA5A0),
    accent = Color(0xFF0FA98F),
    onAccent = Color(0xFFFFFFFF),
    accentAlt = Color(0xFF0B8A76),
    positive = Color(0xFF12B48F),
    warning = Color(0xFFC98A2E),
    danger = Color(0xFFC0563A),
    tileData = Color(0xFF0FA98F),
    tilePackage = Color(0xFF1CC0A4),
    tileDevices = Color(0xFF0B8F7B),
    tileAlerts = Color(0xFFC98A2E),
    tileChart = Color(0xFF12B48F),
    tileTools = Color(0xFFF2F7F6),
    tileLock = Color(0xFFC0563A),
    onTile = Color(0xFFFFFFFF),
    shadow = Color(0x140A3C36),
    glowTop = Color(0x3317BEA7),      // rgba(23,190,167,.20)
    glowBottom = Color(0x1A0B7869),   // rgba(11,120,105,.10)
    track = Color(0x170A3C36),        // rgba(10,60,54,.09)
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
        // The sheet asks for a blurred glass surface with a solid fill where the phone
        // cannot do it. A translucent surface over the gradient is what glass looks like
        // here; on a phone that cannot composite it cleanly the same colour is flattened
        // onto the background, so the text keeps its contrast instead of picking up the
        // gradient underneath.
        val fill = if (android.os.Build.VERSION.SDK_INT >= 31) {
            top
        } else {
            androidx.compose.ui.graphics.lerp(palette.base, top, top.alpha)
        }
        drawRect(
            Brush.verticalGradient(
                colors = listOf(fill, palette.base),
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
