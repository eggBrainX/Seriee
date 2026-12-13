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
 *   behind OMDb poster URLs), matched by exact host (#335): a
 *   registrable-domain suffix would also allow every other tenant
 *   subdomain of those domains.
 * - Hosts the user explicitly entered a poster URL for in the
 *   add/edit form. Typing a URL is intent to fetch from that host,
 *   so saving the form approves it (see `SerieeViewModel.upsert`);
 *   imported or restored poster values never pass through that path
 *   with a changed value, so crafted data cannot pre-approve its
 *   own phone-home host. Approvals live in device-local preferences
 *   excluded from Auto Backup / device transfer (#335) and are never
 *   written into manual backups.
 *
 * A blocked poster simply fails its Coil load and renders as the
 * same placeholder tile as a missing poster — no crash, no prompt.
 */
internal object PosterHostPolicy {

    /**
     * Exact poster CDN hosts of the app's own sources. AniList also
     * serves covers from s4.anilist.co only in practice; TMDB poster
     * URLs are built on image.tmdb.org; TVMaze image URLs come back
     * on static.tvmaze.com; MAL import images on cdn.myanimelist.net
     * (legacy: myanimelist.cdn-dena.com); OMDb poster URLs point at
     * the IMDb CDN on m.media-amazon.com.
     */
    private val cdnExactHosts = setOf(
        "s4.anilist.co",
        "image.tmdb.org",
        "static.tvmaze.com",
        "cdn.myanimelist.net",
        "myanimelist.cdn-dena.com",
        "m.media-amazon.com",
        // Simkl import posters are built on simkl.in (issue #402).
        "simkl.in",
    )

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
        return normalized in cdnExactHosts || normalized in userApprovedHosts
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
