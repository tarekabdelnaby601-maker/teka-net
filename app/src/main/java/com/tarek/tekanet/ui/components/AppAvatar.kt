package com.tarek.tekanet.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.runtime.getValue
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
import com.tarek.tekanet.ui.theme.LocalPalette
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
    val context = androidx.compose.ui.platform.LocalContext.current
    val bitmap by androidx.compose.runtime.produceState(iconCache.get(packageName), png, packageName) {
        if (value == null || png != null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                decode(png) ?: installedIcon(context, packageName)
            }?.also { iconCache.put(packageName, it) }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        val icon = bitmap
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        paletteFor(packageName).first().let { base ->
                            Brush.verticalGradient(
                                listOf(
                                    androidx.compose.ui.graphics.lerp(base, Color.White, 0.15f),
                                    base,
                                    androidx.compose.ui.graphics.lerp(base, Color.Black, 0.22f),
                                ),
                            )
                        },
                    ),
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

private val iconCache = android.util.LruCache<String, ImageBitmap>(200)

private fun installedIcon(context: android.content.Context, packageName: String): ImageBitmap? =
    runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        val bitmap = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, 96, 96)
        drawable.draw(android.graphics.Canvas(bitmap))
        bitmap.asImageBitmap()
    }.getOrNull()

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
/**
 * The letter tile's two colours, drawn from the app's own palette.
 *
 * Six bright hues picked by package name made a list of apps look like a bag of sweets and
 * fought the one accent everywhere else. These are the tile colours of the design system,
 * so a column of letter tiles reads as part of the app instead of over it.
 */
@Composable
private fun paletteFor(packageName: String): List<Color> {
    val palette = LocalPalette.current
    val palettes = listOf(
        listOf(palette.tileData, palette.tileTools),
        listOf(palette.tilePackage, palette.tileTools),
        listOf(palette.tileDevices, palette.tileTools),
        listOf(palette.tileChart, palette.tileTools),
        listOf(palette.accent, palette.tileTools),
        listOf(palette.tileLock, palette.tileTools),
    )
    val index = ((packageName.hashCode() % palettes.size) + palettes.size) % palettes.size
    return palettes[index]
}

/** The app page's hero, in the app's own colour fading to night blue. */
@Composable
fun AppHero(title: String, packageName: String, png: String?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val brand by androidx.compose.runtime.produceState(paletteFor(packageName).first(), png, packageName) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            (decode(png) ?: installedIcon(context, packageName))?.let { brandColor(it) }
        } ?: value
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        androidx.compose.ui.graphics.lerp(brand, Color.Black, 0.2f),
                        Color(0xFF111A2E),
                    ),
                ),
            )
            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Transparent)))
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, style = com.tarek.tekanet.ui.theme.TekText.title, color = Color.White)
    }
}

/** The average of the icon's coloured pixels; null when it is all grey or clear. */
private fun brandColor(icon: ImageBitmap): Color? = runCatching {
    val bitmap = icon.asAndroidBitmap()
    var r = 0L
    var g = 0L
    var b = 0L
    var n = 0
    val hsv = FloatArray(3)
    for (x in 0 until bitmap.width step 4) {
        for (y in 0 until bitmap.height step 4) {
            val pixel = bitmap.getPixel(x, y)
            android.graphics.Color.colorToHSV(pixel, hsv)
            if (android.graphics.Color.alpha(pixel) < 200 || hsv[1] < 0.3f || hsv[2] < 0.2f) continue
            r += android.graphics.Color.red(pixel)
            g += android.graphics.Color.green(pixel)
            b += android.graphics.Color.blue(pixel)
            n++
        }
    }
    if (n == 0) null else Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
}.getOrNull()
