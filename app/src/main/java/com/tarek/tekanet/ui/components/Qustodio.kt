package com.tarek.tekanet.ui.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Palette
import com.tarek.tekanet.ui.theme.Panel
import com.tarek.tekanet.ui.theme.Radius
import com.tarek.tekanet.ui.theme.Space
import com.tarek.tekanet.ui.theme.Surface
import com.tarek.tekanet.ui.theme.TekText

/**
 * The row-and-sheet kit the whole app uses from here on.
 *
 * One row shape: a 40dp icon tile, a title, a small meta line under it, and a state pill at
 * the end. One sheet shape: the same options, one save. Depth is spent on the status card,
 * the ring and the bar; rows stay flat, because flat rows are what keep a list of Arabic
 * text readable.
 */

/** What a row's pill says about the thing it describes. */
enum class PillTone { Allowed, Blocked, Limit, Neutral, Warning }

@Composable
fun StatePill(text: String, tone: PillTone, palette: Palette = LocalPalette.current) {
    val (bg, fg) = when (tone) {
        PillTone.Allowed -> palette.positive.copy(alpha = 0.16f) to palette.positive
        PillTone.Blocked -> palette.danger.copy(alpha = 0.16f) to palette.danger
        PillTone.Limit -> palette.accentAlt.copy(alpha = 0.16f) to palette.accentAlt
        PillTone.Warning -> palette.warning.copy(alpha = 0.16f) to palette.warning
        PillTone.Neutral -> palette.textSecondary.copy(alpha = 0.12f) to palette.textSecondary
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            // The pill is a label, not a box that squeezes: it takes the width the word
            // needs and never truncates, whatever the name beside it is.
            .padding(horizontal = Space.x3, vertical = 5.dp),
    ) {
        Text(
            text = text,
            // Named explicitly: a pill that falls back to a system Arabic font shapes
            // ح-ي differently from Cairo and reads as a different word at this size.
            style = TekText.label.copy(
                fontFamily = com.tarek.tekanet.ui.theme.CairoFamily,
                letterSpacing = 0.2.sp,
            ),
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
        )
    }
}

/**
 * One row of a list.
 *
 * Flat by design: a list of raised cards is what made the old screens look assembled. The
 * press state is a wash of the accent, not a shadow.
 */
@Composable
fun ListRow(
    icon: ImageVector,
    title: String,
    meta: String? = null,
    pill: Pair<String, PillTone>? = null,
    iconTint: Color? = null,
    onClick: (() -> Unit)? = null,
    palette: Palette = LocalPalette.current,
    trailing: @Composable (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val wash by animateColorAsState(
        targetValue = if (pressed) palette.accent.copy(alpha = 0.08f) else Color.Transparent,
        animationSpec = tween(120),
        label = "rowWash",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.sm))
            .background(wash)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = Space.x1, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon = icon, tint = iconTint ?: palette.accent)
        Spacer(Modifier.width(Space.x3))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = TekText.title, color = palette.textPrimary, maxLines = 1)
            if (meta != null) {
                Text(meta, style = TekText.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = palette.textTertiary, maxLines = 2)
            }
        }
        if (pill != null) {
            StatePill(text = pill.first, tone = pill.second, palette = palette)
            Spacer(Modifier.width(Space.x1))
        }
        trailing?.invoke()
        if (onClick != null && trailing == null) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowLeft,
                contentDescription = null,
                tint = palette.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** The 40dp square an icon sits in on a row, a rule card and a child card. */
@Composable
fun IconTile(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Int = 32,
) {
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(RoundedCornerShape(Radius.sm))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((size / 2).dp))
    }
}

/**
 * A rule card: what it is, one line of what it does, and a green check when it is set.
 *
 * The check is the whole point - a parent reads the grid and knows what is configured
 * without opening anything.
 */
@Composable
fun RuleCard(
    icon: ImageVector,
    title: String,
    body: String,
    configured: Boolean,
    onClick: () -> Unit,
    palette: Palette = LocalPalette.current,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateFloatAsState(if (pressed) 0.98f else 1f, tween(120), label = "ruleSink")
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.md))
            .background(palette.raised)
            .border(1.dp, palette.hairline, RoundedCornerShape(Radius.md))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(Space.x3),
        verticalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            IconTile(icon = icon, tint = if (configured) palette.accent else palette.textSecondary)
            Spacer(Modifier.weight(1f))
            if (configured) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(palette.positive.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = palette.positive,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Text(title, style = TekText.title, color = palette.textPrimary, maxLines = 1)
        Text(body, style = TekText.micro, color = palette.textTertiary, maxLines = 2)
        Spacer(Modifier.height(0.dp))
        if (sink < 1f) Spacer(Modifier.height(0.dp))
    }
}

/**
 * One child, as a card on the family screen: who they are, what they used today, and
 * whether they are protected right now.
 */
@Composable
fun ChildCard(
    initial: String,
    name: String,
    today: String,
    state: String,
    stateTone: PillTone,
    online: Boolean,
    accent: Color,
    onClick: () -> Unit,
    /** What tells two phones with the same name apart: the tail of the device id. */
    tag: String? = null,
    /** What is wrong with this phone, in the parent's words, or null when nothing is. */
    detail: String? = null,
    palette: Palette = LocalPalette.current,
    cut: Boolean = false,
    /** Present: a round button that cuts or restores this phone's internet. */
    onToggleCut: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    val press = Modifier
        .clip(RoundedCornerShape(Radius.md))
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    Panel(palette = palette, modifier = press) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.22f))
                    .border(1.dp, accent.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(initial, style = TekText.title, color = accent)
            }
            Spacer(Modifier.width(Space.x3))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = TekText.title, color = palette.textPrimary, maxLines = 1)
                    Spacer(Modifier.width(Space.x2))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (online) palette.positive else palette.textTertiary),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(today, style = TekText.micro, color = palette.textSecondary)
                    if (tag != null) {
                        Spacer(Modifier.width(Space.x2))
                        Text(tag, style = TekText.micro, color = palette.textTertiary)
                    }
                }
                // The pill says something is wrong; this says what. Three phones called
                // 2510ERA8BG with "مش بيتصل" on each left the parent nothing to act on.
                if (detail != null) {
                    Text(detail, style = TekText.micro, color = palette.warning)
                }
            }
            StatePill(text = state, tone = stateTone, palette = palette)
            if (onToggleCut != null) {
                Spacer(Modifier.width(Space.x3))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (cut) palette.danger else palette.positive)
                        .clickable(onClick = onToggleCut),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (cut) Icons.Filled.WifiOff else Icons.Filled.Wifi,
                        contentDescription = androidx.compose.ui.res.stringResource(
                            if (cut) com.tarek.tekanet.R.string.ds_restore else com.tarek.tekanet.R.string.ds_cut,
                        ),
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

/**
 * The one card a parent opens the app for: is protection running, what is missing, and
 * when each phone was last heard from.
 */
@Composable
fun LiveStatusCard(
    title: String,
    body: String,
    missing: List<String>,
    lastSeen: String?,
    running: Boolean,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    palette: Palette = LocalPalette.current,
) {
    Panel(palette = palette, level = Surface.Floating) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (running) palette.accent.copy(alpha = 0.18f)
                        else palette.danger.copy(alpha = 0.18f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (running) Icons.Filled.Check else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = if (running) palette.accent else palette.danger,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(Space.x3))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = TekText.title, color = palette.textPrimary)
                Text(body, style = TekText.micro, color = palette.textSecondary)
            }
            if (actionLabel != null && onAction != null) {
                StatePill(text = actionLabel, tone = PillTone.Neutral, palette = palette)
            }
        }
        if (lastSeen != null) {
            Text(lastSeen, style = TekText.micro, color = palette.textTertiary)
        }
        if (missing.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.x1)) {
                missing.forEach { line ->
                    Text(line, style = TekText.micro, color = palette.warning)
                }
            }
        }
    }
}

/** The period switcher: Today, then days, then a month. One selection, no menus. */
@Composable
fun PeriodSwitcher(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    palette: Palette = LocalPalette.current,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(palette.sunken)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (active) palette.accent.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = TekText.label,
                    color = if (active) palette.accent else palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** One destination in the bottom bar. */
data class BarItem(val label: String, val icon: ImageVector)

/**
 * The bar itself: four destinations at most, the selected one lit and lifted.
 *
 * It is the one piece of chrome on every screen, so it is also the one place the accent
 * colour appears at full strength.
 */
@Composable
fun BottomBar(
    items: List<BarItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    palette: Palette = LocalPalette.current,
    /** The item drawn as a round raised button, or -1 for none. */
    center: Int = -1,
) {
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
    // The pill is a layer of its own: a border on the Row is painted over its children,
    // which drew the line across the raised button.
    Box(
        modifier = Modifier
            .matchParentSize()
            .shadow(8.dp, RoundedCornerShape(28.dp), clip = false)
            .background(palette.raised, RoundedCornerShape(28.dp))
            .border(1.dp, palette.hairline, RoundedCornerShape(28.dp)),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Space.x2),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val active = index == selected
            if (index == center) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .offset(y = (-24).dp)
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(
                                androidx.compose.ui.graphics.Brush.linearGradient(
                                    listOf(Color(0xFF0E5F52), Color(0xFF1546B0)),
                                ),
                            )
                            .border(
                                if (active) 3.dp else 0.dp,
                                if (active) palette.accent.copy(alpha = 0.35f) else Color.Transparent,
                                CircleShape,
                            )
                            .clickable { onSelect(index) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(item.icon, item.label, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
                return@forEachIndexed
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(index) }
                    .padding(vertical = Space.x1),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = if (active) palette.accent else palette.textTertiary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = item.label,
                    style = TekText.label,
                    color = if (active) palette.accent else palette.textTertiary,
                    maxLines = 1,
                )
            }
        }
    }
    }
}
