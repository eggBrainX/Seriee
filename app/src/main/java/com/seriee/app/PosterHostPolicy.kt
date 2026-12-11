package com.seriee.app

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Which remote hosts Coil may auto-fetch posters from.
 *
 * Poster values can arrive from data the user did not author — a
 * restored backup, a MAL/AniList import — and every library render
 * hands them to Coil. Without a host policy, a crafted backup could
 * plant a unique-token tracking URL (or an `https://192.168.x.x/…`
 * LAN address) and merely opening the app would phone home,
 * confirming restore/open time, IP and user agent to the backup's
 * author. [HttpsOnlyInterceptor] therefore also checks the host
 * against this policy on every network hop, redirects included.
 *
 * Two kinds of host are allowed:
 * - The poster CDNs of the metadata sources the app itself queries
 *   (AniList, TMDB, TVMaze, MyAnimeList, and the IMDb image CDN
 *   behind OMDb poster URLs), matched by registrable-domain suffix
 *   so CDN subdomain changes keep working.
 * - Hosts the user explicitly entered a poster URL for in the
 *   add/edit form. Typing a URL is intent to fetch from that host,
 *   so saving the form approves it (see `SerieeViewModel.upsert`);
 *   imported or restored poster values never pass through that path
 *   with a changed value, so crafted data cannot pre-approve its
 *   own phone-home host. Approvals live in device-local preferences
 *   and are never written into backups.
 *
 * A blocked poster simply fails its Coil load and renders as the
 * same placeholder tile as a missing poster — no crash, no prompt.
 */
internal object PosterHostPolicy {

    /** Registrable domains of the poster CDNs the app's own sources use. */
    private val cdnSuffixes = listOf(
        "anilist.co", // AniList covers (s4.anilist.co)
        "tmdb.org", // TMDB posters (image.tmdb.org)
        "tvmaze.com", // TVMaze images (static.tvmaze.com)
        "myanimelist.net", // MAL import images (cdn.myanimelist.net)
        "media-amazon.com", // IMDb posters behind OMDb URLs (m.media-amazon.com)
    )

    /**
     * Exact hosts outside those domains. The legacy MAL CDN is a
     * single tenant host on a shared CDN domain, so it is matched
     * exactly rather than by suffix.
     */
    private val cdnExactHosts = setOf("myanimelist.cdn-dena.com")

    /** Hosts approved by the user entering a poster URL in the form. */
    @Volatile
    var userApprovedHosts: Set<String> = emptySet()
        private set

    /** Replaces the approved set, e.g. from preferences at app start. */
    fun seedUserApprovedHosts(hosts: Set<String>) {
        userApprovedHosts = hosts.map { it.lowercase() }.toSet()
    }

    /** Approves [host]; returns true when it was not already approved. */
    fun approveUserHost(host: String): Boolean {
        val normalized = host.lowercase()
        if (normalized in userApprovedHosts) return false
        userApprovedHosts = userApprovedHosts + normalized
        return true
    }

    fun isAllowedHost(host: String): Boolean {
        val normalized = host.lowercase()
        if (normalized in cdnExactHosts || normalized in userApprovedHosts) return true
        // Suffix match on a label boundary only, so lookalikes such as
        // "anilist.co.evil.com" or "evilanilist.co" stay blocked.
        return cdnSuffixes.any { normalized == it || normalized.endsWith(".$it") }
    }

    /**
     * The host to approve for a poster value the user entered, or null
     * when it is not an HTTPS URL (local `posters/…` paths, cleartext
     * URLs — which stay blocked — and non-URL text approve nothing).
     */
    fun approvableHostOf(poster: String): String? {
        val url = poster.trim().toHttpUrlOrNull() ?: return null
        if (!url.isHttps) return null
        return url.host
    }
}

/** Throws [IOException] unless [url]'s host may auto-fetch posters. */
internal fun checkPosterHostAllowed(url: HttpUrl) {
    if (!PosterHostPolicy.isAllowedHost(url.host)) {
        throw IOException("Poster host is not allowlisted (host: ${url.host})")
    }
}
