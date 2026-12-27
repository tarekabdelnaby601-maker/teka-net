package com.tarek.tekanet.service.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Which connection a child's own block applies to. WIFI is any Wi-Fi and is the default,
 * so only MOBILE and BOTH are stored. The parent's rules never read this.
 */
enum class BlockNet {
    WIFI, MOBILE, BOTH;

    companion object {
        private fun prefs(context: Context) =
            context.getSharedPreferences("block_net", Context.MODE_PRIVATE)

        fun get(context: Context, packageName: String): BlockNet =
            prefs(context).getString(packageName, null)
                ?.let { runCatching { valueOf(it) }.getOrNull() } ?: WIFI

        fun set(context: Context, packageName: String, net: BlockNet) {
            prefs(context).edit().apply {
                if (net == WIFI) remove(packageName) else putString(packageName, net.name)
            }.apply()
        }

        /** Whether any stored choice reaches mobile data. */
        fun anyMobile(context: Context): Boolean = prefs(context).all.isNotEmpty()

        /** The child's blocks that should be holding now: on mobile data, or on Wi-Fi. */
        fun now(context: Context, blocks: Set<String>): Set<String> {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val caps = manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
            return if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            ) {
                away(context, blocks)
            } else {
                blocks.filter { get(context, it) != MOBILE }.toSet()
            }
        }

        /** The child's blocks that hold on the current connection, away from home. */
        fun away(context: Context, blocks: Set<String>): Set<String> {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val caps = manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
                ?: return emptySet()
            val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val mobile = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            return blocks.filter {
                val net = get(context, it)
                (wifi && net != MOBILE) || (mobile && net != WIFI)
            }.toSet()
        }
    }
}
