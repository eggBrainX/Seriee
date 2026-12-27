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
    /** Direct download of the APK asset for this device, when present. */
    val apkUrl: String?,
    /** Asset file name of [apkUrl] (for the SHA256SUMS lookup). */
    val apkName: String? = null,
    /** Asset size in bytes from the release payload, when reported. */
    val apkSizeBytes: Long? = null,
    /** Direct download of the release SHA256SUMS asset, when present. */
    val checksumUrl: String? = null,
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
    val size: Long? = null,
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

    /**
     * File name an update APK is stored under, inside the app's own updates
     * dir. The version comes from the release tag, so anything that is not a
     * plain file-name character (a slash above all, hunt5 D-L10) is replaced:
     * an unsanitized tag like `v1/2` would point the download at a subpath
     * that does not exist and fail silently.
     */
    internal fun updateFileName(version: String): String =
        "seriee-" + version.replace(Regex("[^A-Za-z0-9._-]"), "-") + ".apk"

    /**
     * Hosts an update URL may point at (#338): GitHub pages + release asset
     * CDNs. GitHub redirects asset downloads from github.com to
     * release-assets.githubusercontent.com (and older assets came from
     * objects.githubusercontent.com), so redirect targets must use the same
     * pinned HTTPS hosts.
     */
    private val TRUSTED_UPDATE_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    /**
     * True only for HTTPS URLs on a pinned GitHub host, on the default HTTPS
     * port (or no explicit port) and without userinfo. A URL like
     * `https://name@github.com/...` still reaches github.com, but the foreign
     * identity segment has no place in an update or release URL.
     */
    internal fun isTrustedUpdateUrl(url: String): Boolean = runCatching {
        val parsed = java.net.URI(url.trim())
        parsed.scheme.equals("https", ignoreCase = true) &&
            parsed.userInfo == null &&
            (parsed.port == -1 || parsed.port == 443) &&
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

    /** ABI suffixes a release asset name can carry, universal included. */
    private val KNOWN_ABI_SUFFIXES =
        listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86", "universal")

    /**
     * Picks the APK asset for this device: the first ABI in [deviceAbis]
     * with a matching asset wins, then the universal APK, then a generic
     * APK that carries no ABI suffix at all (the pre-split single-APK
     * naming). An APK built for a *different* ABI is never returned: when
     * neither the device ABI nor universal is on the release, null sends
     * the user to the release page instead of an installer rejection
     * (hunt5 D-L4). Within one ABI the exact `Seriee-v<version>-<abi>.apk`
     * name beats any other suffix match, so a stale asset left on a
     * re-published release cannot shadow the current one (hunt5 D-M7).
     * #338: only a pinned GitHub HTTPS download URL is ever handed to
     * ACTION_VIEW; #290: an asset without one is skipped, not blank.
     */
    internal fun pickApkUrl(
        assets: List<Pair<String, String?>>,
        deviceAbis: List<String>,
        version: String? = null,
    ): String? {
        fun trusted(url: String?): String? =
            url?.trim()?.takeIf { it.isNotEmpty() && isTrustedUpdateUrl(it) }
        val apks = assets.filter { it.first.endsWith(".apk", ignoreCase = true) }
        fun pickFor(abi: String): String? {
            val exactNames = version?.let {
                listOf("Seriee-v$it-$abi.apk", "Seriee-$it-$abi.apk")
            }.orEmpty()
            val ordered = apks.filter { apk ->
                exactNames.any { apk.first.equals(it, ignoreCase = true) }
            } + apks.filter { it.first.endsWith("-$abi.apk", ignoreCase = true) }
            return ordered.firstNotNullOfOrNull { trusted(it.second) }
        }
        for (abi in deviceAbis) {
            pickFor(abi)?.let { return it }
        }
        pickFor("universal")?.let { return it }
        val generic = apks.filter { apk ->
            KNOWN_ABI_SUFFIXES.none { apk.first.endsWith("-$it.apk", ignoreCase = true) }
        }
        return generic.firstNotNullOfOrNull { trusted(it.second) }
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
        val version = tag.removePrefix("v").removePrefix("V")
        val apk = pickApkUrl(
            root.assets.map { it.name.orEmpty() to it.browser_download_url },
            deviceAbis,
            version
        )
        val apkAsset = root.assets.firstOrNull {
            it.browser_download_url?.trim() == apk && apk != null
        }
        val checksumAsset = root.assets.firstOrNull {
            it.name.equals("SHA256SUMS.txt", ignoreCase = true) ||
                it.name.equals("SHA256SUMS", ignoreCase = true)
        }
        return UpdateInfo(
            version = version,
            notes = cleanNotesForDisplay(root.body.orEmpty()),
            pageUrl = root.html_url?.takeIf { isTrustedUpdateUrl(it) } ?: RELEASES_PAGE_URL,
            apkUrl = apk,
            apkName = apkAsset?.name,
            apkSizeBytes = apkAsset?.size?.takeIf { it > 0 },
            checksumUrl = checksumAsset?.browser_download_url?.trim()
                ?.takeIf { it.isNotEmpty() && isTrustedUpdateUrl(it) },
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
        // Numeric identifiers compare by (trimmed length, then lexically)
        // instead of toIntOrNull: a huge identifier must neither overflow
        // the subtraction nor collapse to 0 (hunt5 D-L10).
        fun compareNumeric(x: String, y: String): Int {
            val a = x.trimStart('0').ifEmpty { "0" }
            val b = y.trimStart('0').ifEmpty { "0" }
            return if (a.length != b.length) a.length - b.length else a.compareTo(b)
        }
        fun core(v: String): List<String> =
            v.substringBefore('-').substringBefore('+')
                .split('.').map { if (it.isNotEmpty() && it.all(Char::isDigit)) it else "0" }
        fun prerelease(v: String): List<String>? {
            val tail = v.substringAfter('-', "").substringBefore('+')
            return if (tail.isEmpty()) null else tail.split('.')
        }
        val a = core(candidate)
        val b = core(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = compareNumeric(a.getOrElse(i) { "0" }, b.getOrElse(i) { "0" })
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
            val xNumeric = x.isNotEmpty() && x.all(Char::isDigit)
            val yNumeric = y.isNotEmpty() && y.all(Char::isDigit)
            val d = when {
                xNumeric && yNumeric -> compareNumeric(x, y)
                xNumeric -> -1 // numeric < alphanumeric
                yNumeric -> 1
                else -> x.compareTo(y)
            }
            if (d != 0) return d
        }
        return 0
    }
}
