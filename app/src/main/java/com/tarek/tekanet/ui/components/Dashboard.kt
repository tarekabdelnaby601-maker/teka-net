package com.tarek.tekanet.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tarek.tekanet.ui.theme.Hairline
import com.tarek.tekanet.ui.theme.InkCardBottom
import com.tarek.tekanet.ui.theme.InkCardTop

/**
 * The dashboard pieces: a grid of solid tiles, section strips, and the cards under them.
 *
 * The shape he asked for, taken from the page he sent: every number is a block of one
 * colour with the figure large and flat and the label small beneath it, every group of
 * numbers sits under a full-width strip that names it, and everything lines up on one
 * grid. Nothing floats and no card is a different height from its neighbour, because the
 * complaint was that the screen was not organised, not that it was plain.
 */

// One colour per tile, and the same colour means the same thing everywhere in the app.
val TileGreen = Color(0xFF17A67F)
val TileBlue = Color(0xFF2E86DE)
val TileTeal = Color(0xFF0F7C86)
val TileViolet = Color(0xFF6C5CE7)
val TileAmber = Color(0xFFE8A33D)
val TileRose = Color(0xFFD9536F)
val TileSlate = Color(0xFF2A4341)
val TileDeep = Color(0xFF14312E)

/** Text on a tile: near-white, because every tile colour above is deep enough for it. */
val OnTile = Color(0xFFF4FFFC)

/** The height every tile in a row shares, so a row of them is one band and not a jumble. */
private val TileHeight = 92.dp
private val Gutter = 10.dp

/** One tile's content: a figure, what it counts, and a mark in the corner. */
data class Tile(
    val value: String,
    val label: String,
    val icon: ImageVector,
    val color: Color = TileGreen,
    val onClick: (() -> Unit)? = null,
)

/**
 * A row of tiles that share the width and the height.
 *
 * Equal weight per tile and a fixed height: this is what makes two rows read as a grid
 * rather than as a pile of boxes.
 */
@Composable
fun TileRow(
    tiles: List<Tile>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Gutter),
    ) {
        tiles.forEach { tile ->
            TileBlock(tile = tile, modifier = Modifier.weight(1f))
        }
    }
}

/** A single tile, for the places that want one full-width block. */
@Composable
fun TileBlock(
    tile: Tile,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .height(TileHeight)
            .clip(shape)
            .background(tile.color)
            .then(
                if (tile.onClick != null) Modifier.clickable(onClick = tile.onClick) else Modifier,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = tile.value,
                modifier = Modifier.weight(1f),
                // Numbers stay left-to-right even on an Arabic screen: a size with a unit
                // inside a right-to-left paragraph reorders its own digits otherwise.
                style = com.tarek.tekanet.ui.theme.TekText.display.copy(
                    letterSpacing = 0.sp,
                    textDirection = TextDirection.Ltr,
                ),
                color = OnTile,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = tile.icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = OnTile.copy(alpha = 0.75f),
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = tile.label,
            style = com.tarek.tekanet.ui.theme.TekText.label,
            color = OnTile.copy(alpha = 0.92f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A section header as a strip across the page, not a heading in the flow.
 *
 * The accent bar at the start edge is what makes the eye find the sections when scrolling,
 * and the same colour comes back in the tiles under it.
 */
@Composable
fun SectionStrip(
    title: String,
    accent: Color = TileGreen,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(30.dp)
                .background(accent),
        )
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = com.tarek.tekanet.ui.theme.TekText.label,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** A section: its strip, then its content on the same gutters as the tiles. */
@Composable
fun DashSection(
    title: String,
    accent: Color = TileGreen,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Gutter)) {
        SectionStrip(title = title, accent = accent)
        content()
    }
}

/**
 * A card under a strip: the same bordered surface the app already uses, so the charts and
 * the lists did not have to be redrawn to sit in the new grid.
 */
@Composable
fun DashCard(
    title: String,
    accent: Color = TileGreen,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(InkCardTop, InkCardBottom)))
            .border(1.dp, Hairline, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionStrip(title = title, accent = accent)
        content()
    }
}

/** A tappable block for the things that are actions rather than numbers. */
@Composable
fun ActionTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = TileSlate,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = OnTile.copy(alpha = 0.85f),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = com.tarek.tekanet.ui.theme.TekText.body,
            color = OnTile,
        )
    }
}

/** Two action tiles side by side on the same gutter as everything else. */
@Composable
fun ActionRow(
    start: @Composable RowScope.() -> Unit,
    end: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Gutter),
    ) {
        Box(Modifier.weight(1f)) { Row(content = start) }
        Box(Modifier.weight(1f)) { Row(content = end) }
    }
}
