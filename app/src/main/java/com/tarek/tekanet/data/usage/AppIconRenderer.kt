package com.tarek.tekanet.data.usage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Turns one app's icon into a small PNG the parent can hold.
 *
 * The parent phone has no way to read icons for apps installed somewhere else, so the
 * child renders its own and sends the bytes. 96x96 keeps a real icon recognisable; if
 * that is still over the budget the same icon is drawn smaller rather than dropped,
 * and an app whose icon cannot be shrunk under the budget is simply not sent, so the
 * parent falls back to a letter tile instead of a broken image.
 */
@Singleton
class AppIconRenderer @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /**
     * Base64 PNG, no line breaks, or null when this app has no icon worth drawing.
     *
     * [preferredSize] is the largest edge to try first; the icon is drawn smaller only
     * when the bigger one would not fit the budget.
     */
    suspend fun pngBase64(packageName: String, preferredSize: Int = 96): String? = withContext(Dispatchers.IO) {
        val drawable = runCatching { context.packageManager.getApplicationIcon(packageName) }
            .getOrNull() ?: return@withContext null

        for (size in sizesFor(preferredSize)) {
            val bitmap = runCatching {
                Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
                    val canvas = Canvas(bitmap)
                    drawable.setBounds(0, 0, size, size)
                    drawable.draw(canvas)
                }
            }.getOrNull() ?: continue

            val bytes = runCatching {
                ByteArrayOutputStream().use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    stream.toByteArray()
                }
            }.getOrNull()
            bitmap.recycle()

            if (bytes != null && bytes.isNotEmpty() && bytes.size <= MAX_BYTES) {
                return@withContext Base64.encodeToString(bytes, Base64.NO_WRAP)
            }
        }
        null
    }

    private companion object {
        /** Largest first: the biggest size that still fits the budget wins. */
        fun sizesFor(preferred: Int): IntArray = intArrayOf(
            preferred,
            preferred * 3 / 4,
            preferred / 2,
        ).filter { it >= 24 }.distinct().toIntArray()

        const val MAX_BYTES = 8 * 1024
    }
}
