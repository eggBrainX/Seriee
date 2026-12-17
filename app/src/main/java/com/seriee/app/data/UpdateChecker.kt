package com.seriee.app.data

import android.os.Build
import kotlinx.serialization.Serializable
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

@Serializable
private data class GithubReleaseDto(
    val tag_name: String? = null,
    val body: String? = null,
    val html_url: String? = null,
    @Serializable(with = LenientListSerializer::class)
    val assets: List<GithubAssetDto> = emptyList(),
)

@Serializable
private data class GithubAssetDto(
    val name: String? = null,
    val browser_download_url: String? = null,
)

/**
 * In-app update check against GitHub Releases. The repository is public, so
 * the latest-release endpoint needs no token; failures simply return null and
 * the app carries on silently.
 */
object UpdateChecker {

    private const val LATEST_URL =
        "https://api.github.com/repos/eggBrainX/Seriee/releases/latest"

    const val RELEASES_PAGE_URL = "https://github.com/eggBrainX/Seriee/releases"

    /** File name an update APK is stored under, inside the app's own updates dir. */
    internal fun updateFileName(version: String): String = "seriee-$version.apk"

    /** Hosts an update URL may point at (#338): GitHub pages + release asset CDN. */
    private val TRUSTED_UPDATE_HOSTS = setOf("github.com", "objects.githubusercontent.com")

    /** True only for HTTPS URLs on a pinned GitHub host. */
    internal fun isTrustedUpdateUrl(url: String): Boolean = runCatching {
        val parsed = java.net.URI(url.trim())
        parsed.scheme.equals("https", ignoreCase = true) &&
            parsed.host?.lowercase() in TRUSTED_UPDATE_HOSTS
    }.getOrDefault(false)

    fun fetchLatest(): UpdateInfo? = runCatching {
        val conn = (URL(LATEST_URL).openConnection() as HttpURLConnection)
            .disableRedirects()
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "Seriee-Android")
        if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
        parseRelease(conn.inputStream.use { it.readBoundedText() }, Build.SUPPORTED_ABIS.toList())
    }.getOrNull()

    /**
     * Release-body text prepared for the in-app update dialog: only the
     * generated "What's new" section when present (the verify/install/
     * contributors/signing-certificate sections are GitHub-page noise in
     * a dialog), with markdown markers stripped. Code-fence lines are
     * dropped but their content stays. Pure so the contract is testable.
     */
    internal fun cleanNotesForDisplay(body: String): String {
        val lines = body.replace("\r\n", "\n").split("\n")
        fun headingOf(line: String): String? {
            val t = line.trim()
            return when {
                t.startsWith("#") -> t.trimStart('#').trim()
                t.startsWith("**") && t.endsWith("**") && t.length > 4 -> t.trim('*').trim()
                else -> null
            }
        }
        val whatsNew = lines.indexOfFirst {
            headingOf(it)?.contains("What's new", ignoreCase = true) == true
        }
        // Keep the release header (version + signed-release line) down to
        // the What's new items; verify/install/contributors/signing sections
        // below are GitHub-page noise in a dialog.
        val section = if (whatsNew >= 0) {
            lines.take(whatsNew + 1) + lines.drop(whatsNew + 1).takeWhile { headingOf(it) == null }
        } else {
            lines
        }
        val cleaned = section.mapNotNull { raw ->
            val t = raw.trim()
            if (t.startsWith("```")) {
                null
            } else {
                val noLinks = Regex("""\[([^\]]+)\]\([^)]*\)""").replace(t, "$1")
                headingOf(noLinks)?.let { heading ->
                    heading.replace("**", "").replace("`", "")
                } ?: noLinks.replace("**", "").replace("`", "")
            }
        }
        val out = mutableListOf<String>()
        for (line in cleaned) {
            if (line.isEmpty() && (out.isEmpty() || out.last().isEmpty())) continue
            out += line
        }
        while (out.lastOrNull()?.isEmpty() == true) out.removeAt(out.lastIndex)
        return out.joinToString("\n")
    }

    /**
     * Picks the APK asset for this device: the first ABI in [deviceAbis]
     * with a matching `-<abi>.apk` asset wins, then the universal APK, then
     * the first APK with a trusted URL. #338: only a pinned GitHub HTTPS
     * download URL is ever handed to ACTION_VIEW; #290: an asset without
     * one is skipped, not returned blank.
     */
    internal fun pickApkUrl(assets: List<Pair<String, String?>>, deviceAbis: List<String>): String? {
        fun trusted(url: String?): String? =
            url?.trim()?.takeIf { it.isNotEmpty() && isTrustedUpdateUrl(it) }
        val apks = assets.filter { it.first.endsWith(".apk", ignoreCase = true) }
        for (abi in deviceAbis) {
            val match = apks.firstOrNull { it.first.endsWith("-$abi.apk", ignoreCase = true) } ?: continue
            trusted(match.second)?.let { return it }
        }
        val universal = apks.firstOrNull { it.first.contains("universal", ignoreCase = true) }
        trusted(universal?.second)?.let { return it }
        return apks.firstNotNullOfOrNull { trusted(it.second) }
    }

    /**
     * Parses a GitHub latest-release payload. An APK asset without a
     * download URL yields `apkUrl = null` (not `""`), so the release
     * page fallback in the update dialog still applies (issue #290);
     * a later APK asset with a URL wins over an earlier URL-less one.
     */
    internal fun parseRelease(text: String, deviceAbis: List<String> = emptyList()): UpdateInfo? {
        val root = decodeNetworkJson<GithubReleaseDto>(text)
        val tag = root.tag_name.orEmpty().trim()
        if (tag.isBlank()) return null
        val apk = pickApkUrl(
            root.assets.map { it.name.orEmpty() to it.browser_download_url },
            deviceAbis
        )
        return UpdateInfo(
            version = tag.removePrefix("v").removePrefix("V"),
            notes = cleanNotesForDisplay(root.body.orEmpty()),
            pageUrl = root.html_url?.takeIf { isTrustedUpdateUrl(it) } ?: RELEASES_PAGE_URL,
            apkUrl = apk
        )
    }

    /**
     * Positive when [candidate] is newer than [current], 0 when equal,
     * negative when older. Semver-shaped: build metadata (`+…`) is ignored,
     * and a prerelease (`0.6.1-beta`) is older than the release with the
     * same core (`0.6.1`) — the old split-and-compare treated them equal.
     * Prerelease identifiers compare dot by dot, numeric ones numerically
     * and before alphanumeric ones; a shorter list is older when it is a
     * prefix of the longer.
     */
    fun compareVersions(candidate: String, current: String): Int {
        fun core(v: String): List<Int> =
            v.substringBefore('-').substringBefore('+')
                .split('.').map { it.toIntOrNull() ?: 0 }
        fun prerelease(v: String): List<String>? {
            val tail = v.substringAfter('-', "").substringBefore('+')
            return if (tail.isEmpty()) null else tail.split('.')
        }
        val a = core(candidate)
        val b = core(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        val preA = prerelease(candidate)
        val preB = prerelease(current)
        if (preA == null && preB == null) return 0
        if (preA == null) return 1 // release > prerelease
        if (preB == null) return -1
        for (i in 0 until maxOf(preA.size, preB.size)) {
            val x = preA.getOrNull(i) ?: return -1
            val y = preB.getOrNull(i) ?: return 1
            val xn = x.toIntOrNull()
            val yn = y.toIntOrNull()
            val d = when {
                xn != null && yn != null -> xn - yn
                xn != null -> -1 // numeric < alphanumeric
                yn != null -> 1
                else -> x.compareTo(y)
            }
            if (d != 0) return d
        }
        return 0
    }
}
