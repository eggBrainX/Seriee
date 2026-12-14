package com.seriee.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Data saver decisions (enhancement #18), kept pure where possible so
 * the boundaries are unit-testable without a device.
 *
 * When the toggle is on:
 * - posters are requested at a smaller CDN variant / decode size,
 * - background refreshes (airing metadata, automatic update check,
 *   automatic Discover load) only run on an unmetered network,
 * - Discover posters on a metered network are served from Coil's
 *   caches only — the network fetch is deferred, never the cached
 *   image.
 *
 * Explicit user actions (metadata search, pull-to-refresh, manual
 * update check) are never blocked: the user asked, so the data is
 * spent knowingly.
 */
object DataSaverPolicy {

    /** Coil decode cap (px) for posters while data saver is on. */
    const val POSTER_MAX_WIDTH_PX = 342
    const val POSTER_MAX_HEIGHT_PX = 513

    /** Background refresh may run: always when off, unmetered-only when on. */
    fun backgroundRefreshAllowed(dataSaver: Boolean, unmetered: Boolean): Boolean =
        !dataSaver || unmetered

    /** Discover poster network fetches are deferred on metered data. */
    fun discoverImagesDeferred(dataSaver: Boolean, unmetered: Boolean): Boolean =
        dataSaver && !unmetered

    /**
     * Smaller CDN variant of a known poster URL, or the URL unchanged
     * when no smaller variant is known. Only the size segment of
     * well-known poster CDNs is rewritten; host, path and query are
     * preserved, so the poster-host allowlist still applies as before.
     */
    fun posterUrl(url: String, dataSaver: Boolean): String {
        if (!dataSaver || url.isBlank()) return url
        return when {
            // TMDB: .../t/p/w500/<file> (also w780/original) -> w185.
            url.contains("image.tmdb.org/t/p/") ->
                url.replace(Regex("/t/p/(w\\d+|original)/"), "/t/p/w185/")
            // AniList covers only: s4.anilist.co/.../cover/large/<file>
            // -> medium. Banner/extraLarge and other anilist.co paths
            // have no guaranteed medium variant, so rewriting them
            // would 404 into a placeholder (hunt4-I).
            url.contains("s4.anilist.co/") && url.contains("/cover/large/") ->
                url.replace("/cover/large/", "/cover/medium/")
            // TVMaze: original_untouched -> medium_portrait.
            url.contains("static.tvmaze.com") && url.contains("original_untouched") ->
                url.replace("original_untouched", "medium_portrait")
            else -> url
        }
    }
}

/**
 * True when the active network is unmetered (Wi-Fi / ethernet, or a
 * mobile plan the user marked unmetered) AND actually usable: a captive
 * portal is unmetered but offline, and treating it as ready would burn
 * refresh backoff on a guaranteed failure. No active network counts as
 * metered: a background refresh would fail anyway, and deferring it
 * keeps the failure from consuming refresh backoff.
 */
fun Context.isUnmeteredNetwork(): Boolean {
    val cm = getSystemService(ConnectivityManager::class.java) ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}

/**
 * Observable unmetered-network state. Registered once at process start;
 * Compose reads it (so deferred posters re-evaluate when connectivity
 * changes instead of being sampled once at composition) and the
 * ViewModel re-runs deferred background refreshes when unmetered
 * connectivity is regained.
 */
object UnmeteredNetwork {

    private val _unmetered = MutableStateFlow(false)
    val unmetered: StateFlow<Boolean> = _unmetered.asStateFlow()

    @Volatile
    private var registered = false

    fun ensureRegistered(context: Context) {
        if (registered) return
        synchronized(this) {
            if (registered) return
            val appContext = context.applicationContext
            _unmetered.value = appContext.isUnmeteredNetwork()
            // Not marked registered until registration actually
            // succeeds: a missing service or a failed registration
            // (e.g. callback limit) must not disable updates for the
            // rest of the process — the next call retries.
            val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            runCatching {
                cm.registerNetworkCallback(
                    request,
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            // Judge the callback's own network, not
                            // whatever happens to be active right now.
                            _unmetered.value = cm.isUnmetered(network)
                        }

                        override fun onLost(network: Network) {
                            // The lost network is gone; fall back to
                            // the (possibly different) active network.
                            _unmetered.value = appContext.isUnmeteredNetwork()
                        }

                        override fun onCapabilitiesChanged(
                            network: Network,
                            capabilities: NetworkCapabilities,
                        ) {
                            _unmetered.value = if (network == cm.activeNetwork) {
                                capabilities.isUnmetered()
                            } else {
                                appContext.isUnmeteredNetwork()
                            }
                        }
                    },
                )
            }.onSuccess { registered = true }
        }
    }

    private fun ConnectivityManager.isUnmetered(network: Network): Boolean =
        getNetworkCapabilities(network)?.isUnmetered() ?: false

    private fun NetworkCapabilities.isUnmetered(): Boolean =
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}
