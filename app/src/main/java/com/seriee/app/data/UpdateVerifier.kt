package com.seriee.app.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Result of verifying a downloaded update APK before install. */
enum class UpdateVerification {
    /** Checksum (when published) and signing certificate both match. */
    Verified,

    /** No SHA256SUMS asset on the release; signature still matched. */
    SignatureOnly,

    /** Checksum or signature/package mismatch — never install. */
    Failed,
}

/**
 * Parses a `sha256sum` output file and returns the expected digest for
 * [fileName], or null when the file is not listed. Lines look like
 * `<hex>  <name>` or `<hex> *<name>`; names may carry a `./` prefix.
 */
internal fun expectedSha256(sumsText: String, fileName: String): String? {
    for (raw in sumsText.lines()) {
        val line = raw.trim()
        if (line.length < 66) continue
        val digest = line.substring(0, 64)
        if (!digest.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) continue
        val name = line.substring(64).trim().removePrefix("*").removePrefix("./")
        if (name.equals(fileName, ignoreCase = true) ||
            name.substringAfterLast('/').equals(fileName, ignoreCase = true)
        ) {
            return digest.lowercase()
        }
    }
    return null
}

/** Lowercase hex SHA-256 of [file], streamed. */
internal fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * Fetches a small trusted text asset (the SHA256SUMS file), following
 * only pinned-host redirects like the APK downloader. Null on failure.
 */
internal fun fetchTrustedText(url: String, maxBytes: Int = 64 * 1024): String? {
    if (!UpdateChecker.isTrustedUpdateUrl(url)) return null
    var currentUrl = url
    repeat(6) {
        val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Seriee-Android")
        }
        try {
            when (conn.responseCode) {
                in 300..399 -> {
                    currentUrl = resolveTrustedRedirect(
                        currentUrl,
                        conn.getHeaderField("Location")
                    ) ?: return null
                }
                HttpURLConnection.HTTP_OK -> {
                    // Bounded read: never pull an unbounded body into
                    // memory before checking the size.
                    return conn.inputStream.use {
                        it.readBoundedText(maxBytes.toLong())
                    }
                }
                else -> return null
            }
        } catch (_: Exception) {
            return null
        } finally {
            conn.disconnect()
        }
    }
    return null
}

/**
 * Verifies a downloaded update APK (issue #598): when the release
 * publishes SHA256SUMS and lists this asset, the file digest must match;
 * the archive must be this app's package signed with the same
 * certificate as the installed build, so a swapped or foreign APK is
 * never handed to the installer. Runs on IO; never throws.
 */
object UpdateVerifier {

    fun verify(context: Context, file: File, info: UpdateInfo): UpdateVerification {
        return runCatching {
            val checksumUrl = info.checksumUrl
            val apkName = info.apkName
            var checksumChecked = false
            if (checksumUrl != null && apkName != null) {
                val sums = fetchTrustedText(checksumUrl)
                val expected = sums?.let { expectedSha256(it, apkName) }
                if (expected != null) {
                    if (!sha256Hex(file).equals(expected, ignoreCase = true)) {
                        return UpdateVerification.Failed
                    }
                    checksumChecked = true
                }
            }
            if (!signatureMatches(context, file)) return UpdateVerification.Failed
            if (checksumChecked) UpdateVerification.Verified
            else UpdateVerification.SignatureOnly
        }.getOrDefault(UpdateVerification.Failed)
    }

    private fun signatureMatches(context: Context, file: File): Boolean {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        if (archive.packageName != context.packageName) return false
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                @Suppress("DEPRECATION") pm.getPackageInfo(context.packageName, flags)
            }
        }.getOrNull() ?: return false
        val archiveCerts = certDigests(archive)
        val installedCerts = certDigests(installed)
        return archiveCerts.isNotEmpty() && archiveCerts == installedCerts
    }

    private fun certDigests(info: android.content.pm.PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.toList().orEmpty()
        } else {
            @Suppress("DEPRECATION") info.signatures?.toList().orEmpty()
        }
        return signatures.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}
