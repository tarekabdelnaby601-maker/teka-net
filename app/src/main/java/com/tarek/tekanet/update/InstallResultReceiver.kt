package com.tarek.tekanet.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * The result of an in-app install, as the system reports it.
 *
 * The install goes through a [PackageInstaller] session instead of an ACTION_VIEW intent:
 * an intent can be answered by any app that claims the APK type, which is how a phone ends
 * up handing its update to something that is not the installer. The system reports the
 * outcome here, and nothing in this receiver can be reached from outside the app.
 */
class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_RESULT) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        // An app without INSTALL_PACKAGES is answered with this status and an Intent it is
        // required to launch: that is the confirmation dialog, not a failure. Recorded as
        // one, the install never happened and every forced publish became a download, an
        // "install failed" and an escape, for ever.
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = androidx.core.content.IntentCompat.getParcelableExtra(
                intent,
                // Intent.EXTRA_INTENT ("android.intent.extra.INTENT"): PackageInstaller
                // has no such constant on android-34, which the compile agent checked.
                Intent.EXTRA_INTENT,
                Intent::class.java,
            )
            if (confirm != null) {
                runCatching {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            return
        }
        // A success restarts the app into the new build by itself; a failure is recorded so
        // the gate can offer its way out rather than waiting on a download that already
        // happened.
        InstallState.failed(context, status != PackageInstaller.STATUS_SUCCESS, message)
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.tarek.tekanet.INSTALL_RESULT"
    }
}
