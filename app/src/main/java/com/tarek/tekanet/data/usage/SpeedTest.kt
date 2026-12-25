package com.tarek.tekanet.data.usage

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A real speed test, run only when someone taps the button.
 *
 * Nothing in this app measures speed on its own: the meter that used to tick every second
 * is gone, because a phone that is not being asked anything should not be doing anything.
 * This is the one place that moves data on purpose, and it says so on screen.
 *
 * The test uses Cloudflare's public speed endpoints: a download of a fixed size, then an
 * upload of a smaller one, each timed end to end. A failure is reported as a failure,
 * never as a zero.
 */
@Singleton
class SpeedTest @Inject constructor(@ApplicationContext private val context: Context) {

    data class Result(val downMbps: Double, val upMbps: Double)

    /**
     * What a tap produced.
     *
     * Off Wi-Fi is its own outcome, not a failure and not a zero: the screen's flag is
     * refreshed when it opens and on resume, so a child who walks out of range and taps
     * used to pull ten megabytes of the family's mobile data with the button still saying
     * the test would not run on the allowance.
     */
    sealed interface Outcome {
        data class Measured(val result: Result) : Outcome
        data object OffWifi : Outcome
        /**
         * The test ran and did not finish. The reason travels with it: a button that says
         * only "failed" tells the person nothing about whether to try again, check the
         * network, or stop trying.
         */
        data class Failed(val reason: Failure) : Outcome
    }

    /** Why the test did not produce a number. */
    enum class Failure { HTTP, TIMEOUT, NETWORK }

    /** Bytes pulled down, then pushed up. Small enough to be quick, big enough to mean something. */
    private val downloadBytes = 3_000_000
    private val uploadBytes = 800_000

    suspend fun run(): Outcome = withContext(Dispatchers.IO) {
        if (!onWifi()) return@withContext Outcome.OffWifi
        val down = download()
        if (down is Measurement.No) return@withContext Outcome.Failed(down.reason)
        // Checked again before the upload: the download alone can outlast the connection
        // the screen was told about.
        if (!onWifi()) return@withContext Outcome.OffWifi
        val up = upload()
        if (up is Measurement.No) return@withContext Outcome.Failed(up.reason)
        Outcome.Measured(Result((down as Measurement.Yes).mbps, (up as Measurement.Yes).mbps))
    }

    private fun onWifi(): Boolean = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = manager?.activeNetwork ?: return@runCatching false
        manager.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)

    /** A measurement, or the reason there is none. */
    private sealed interface Measurement {
        data class Yes(val mbps: Double) : Measurement
        data class No(val reason: Failure) : Measurement
    }

    private fun download(): Measurement = runCatching {
        val url = URL("$BASE_DOWNLOAD?bytes=$downloadBytes")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MILLIS
            readTimeout = TIMEOUT_MILLIS
            requestMethod = "GET"
        }
        try {
            if (connection.responseCode !in 200..299) return Measurement.No(Failure.HTTP)
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            val started = System.nanoTime()
            connection.inputStream.use { stream ->
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    total += read
                }
            }
            val seconds = (System.nanoTime() - started) / 1_000_000_000.0
            if (total <= 0L || seconds <= 0.0) {
                Measurement.No(Failure.NETWORK)
            } else {
                Measurement.Yes((total * 8.0 / 1_000_000.0) / seconds)
            }
        } finally {
            connection.disconnect()
        }
    }.getOrElse { error ->
        Measurement.No(if (error is java.net.SocketTimeoutException) Failure.TIMEOUT else Failure.NETWORK)
    }

    private fun upload(): Measurement = runCatching {
        val url = URL(BASE_UPLOAD)
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MILLIS
            readTimeout = TIMEOUT_MILLIS
            requestMethod = "POST"
            doOutput = true
            setFixedLengthStreamingMode(uploadBytes)
            setRequestProperty("Content-Type", "application/octet-stream")
        }
        try {
            val chunk = ByteArray(64 * 1024)
            var sent = 0
            val started = System.nanoTime()
            connection.outputStream.use { stream ->
                while (sent < uploadBytes) {
                    val size = minOf(chunk.size, uploadBytes - sent)
                    stream.write(chunk, 0, size)
                    sent += size
                }
                stream.flush()
            }
            if (connection.responseCode !in 200..299) return Measurement.No(Failure.HTTP)
            val seconds = (System.nanoTime() - started) / 1_000_000_000.0
            if (seconds <= 0.0) {
                Measurement.No(Failure.NETWORK)
            } else {
                Measurement.Yes((sent * 8.0 / 1_000_000.0) / seconds)
            }
        } finally {
            connection.disconnect()
        }
    }.getOrElse { error ->
        Measurement.No(if (error is java.net.SocketTimeoutException) Failure.TIMEOUT else Failure.NETWORK)
    }

    private companion object {
        const val BASE_DOWNLOAD = "https://speed.cloudflare.com/__down"
        const val BASE_UPLOAD = "https://speed.cloudflare.com/__up"
        const val TIMEOUT_MILLIS = 15_000
    }
}
