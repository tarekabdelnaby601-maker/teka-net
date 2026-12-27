package com.tarek.tekanet.ui.parent

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.tarek.tekanet.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Turns the weekly report into a PNG in the app's own cache and hands back a share intent.
 *
 * The file never touches shared storage: it lives in `cacheDir/reports` and goes out
 * through a FileProvider URI that only the app the parent picks can read.
 */
@Singleton
class ReportExporter @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    suspend fun export(
        familyName: String,
        rangeLabel: String,
        blocks: List<ReportBlock>,
        categories: List<Pair<String, Long>>,
    ): Intent = withContext(Dispatchers.IO) {
        val image = ReportImage(
            familyName = familyName,
            rangeLabel = rangeLabel,
            blocks = blocks,
            categories = categories,
            emptyTitle = context.getString(R.string.report_empty),
            emptySubtitle = context.getString(R.string.report_empty_sub),
        )

        val bitmap = ReportImageRenderer.render(
            image,
            androidx.core.content.res.ResourcesCompat.getFont(context, R.font.cairo_regular),
            androidx.core.content.res.ResourcesCompat.getFont(context, R.font.cairo_bold),
        )
        val directory = File(context.cacheDir, "reports").apply { mkdirs() }
        prune(directory)
        val file = File(directory, "tekanet-report-${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Keeps yesterday's images from piling up in the cache. */
    private fun prune(directory: File) {
        val cutoff = System.currentTimeMillis() - DAY_MILLIS
        runCatching {
            directory.listFiles().orEmpty()
                .filter { it.isFile && it.lastModified() < cutoff }
                .forEach { it.delete() }
        }
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}
