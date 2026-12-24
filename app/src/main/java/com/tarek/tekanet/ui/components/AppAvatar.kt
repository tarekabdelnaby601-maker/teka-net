package com.tarek.tekanet.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tarek.tekanet.ui.theme.Azure
import com.tarek.tekanet.ui.theme.Mint
import com.tarek.tekanet.ui.theme.MintDeep

/**
 * An app's face: its real icon when the device sent one, and a letter tile when it did
 * not. Never a guessed icon, because a wrong icon in a list of blocked apps is worse
 * than a plain letter.
 */
@Composable
fun AppAvatar(
    packageName: String,
    label: String,
    png: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val shape = RoundedCornerShape(size / 4)
    val bitmap = remember(png) { decode(png) }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(paletteFor(packageName))),
            )
            Text(
                text = initial(label, packageName),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontSize = (size.value * 0.40f).sp,
            )
        }
    }
}

private fun decode(png: String?): ImageBitmap? {
    if (png.isNullOrBlank()) return null
    return runCatching {
        val bytes = Base64.decode(png, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

private fun initial(label: String, packageName: String): String {
    val source = label.trim().ifBlank { packageName.substringAfterLast('.') }
    val first = source.firstOrNull()?.toString().orEmpty()
    return first.uppercase()
}

/** Same package, same colour: the tile is a stable landmark, not a random one. */
private fun paletteFor(packageName: String): List<Color> {
    val palettes = listOf(
        listOf(Mint, MintDeep),
        listOf(Azure, Color(0xFF2C5AA0)),
        listOf(Color(0xFF7C6CF0), Color(0xFF4636A8)),
        listOf(Color(0xFFFF8A5B), Color(0xFFC24E23)),
        listOf(Color(0xFF35B6A0), Color(0xFF16695C)),
        listOf(Color(0xFFE05C7B), Color(0xFF8E2340)),
    )
    val index = ((packageName.hashCode() % palettes.size) + palettes.size) % palettes.size
    return palettes[index]
}
