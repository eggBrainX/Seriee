package com.seriee.app.data

import java.net.HttpURLConnection
import java.net.URL

/** A newer release found on the project's GitHub Releases page. */
data class UpdateInfo(
    /** Release tag without the leading "v" (e.g. "0.5.6"). */
    val version: String,
    /** Release body text — the changelog shown to the user. */
    val notes: String,
    /** Web page of the release, used when there is no APK asset. */
    val pageUrl: String,
    /** Direct download of the first .apk asset, when the release carries one. */
    val apkUrl: String?
)

/**
 * In-app update check against GitHub Releases. The repository is public, so
 * the latest-release endpoint needs no token; failures simply return null and
 * the app carries on silently.
 */
object UpdateChecker {

    private const val LATEST_URL =
        "https://api.github.com/repos/eggBrainX/Seriee/releases/latest"

    fun fetchLatest(): UpdateInfo? = runCatching {
        val conn = URL(LATEST_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "Seriee-Android")
        if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
        val text = conn.inputStream.use { it.readBoundedText() }
        val root = parseUntrustedJsonObject(text)
        val tag = root.optString("tag_name").trim()
        if (tag.isBlank()) return null
        var apk: String? = null
        val assets = root.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apk = asset.optString("browser_download_url")
                    break
                }
            }
        }
        UpdateInfo(
            version = tag.removePrefix("v").removePrefix("V"),
            notes = root.optString("body").trim(),
            pageUrl = root.optString("html_url"),
            apkUrl = apk
        )
    }.getOrNull()

    /** Positive when [candidate] is newer than [current], 0 when equal, negative when older. */
    fun compareVersions(candidate: String, current: String): Int {
        fun parts(v: String): List<Int> =
            v.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }
}
