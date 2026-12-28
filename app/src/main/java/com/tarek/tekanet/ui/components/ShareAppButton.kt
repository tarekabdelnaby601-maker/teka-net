package com.tarek.tekanet.ui.components

import android.content.ClipData
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.tarek.tekanet.BuildConfig
import com.tarek.tekanet.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hands the installed APK to any share target, so it can travel without internet. */
@Composable
fun ShareAppButton() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val chooser = stringResource(R.string.share_app)
    SecondaryButton(
        text = chooser,
        onClick = {
            if (busy) return@SecondaryButton
            busy = true
            scope.launch {
                runCatching {
                    val file = withContext(Dispatchers.IO) {
                        // Under the reports path, which the provider already shares.
                        val folder = File(context.cacheDir, "reports").apply { mkdirs() }
                        File(context.applicationInfo.sourceDir).copyTo(
                            File(folder, "TekaNet-${BuildConfig.VERSION_NAME}.apk"),
                            overwrite = true,
                        )
                    }
                    val uri = FileProvider.getUriForFile(
                        context, "${context.packageName}.fileprovider", file,
                    )
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("application/vnd.android.package-archive")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    send.clipData = ClipData.newRawUri(file.name, uri)
                    context.startActivity(Intent.createChooser(send, chooser))
                }.onFailure {
                    android.widget.Toast.makeText(
                        context, R.string.share_app_failed, android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
                busy = false
            }
        },
    )
}
