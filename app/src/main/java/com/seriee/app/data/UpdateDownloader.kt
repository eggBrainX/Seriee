package com.seriee.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Fraction of the update downloaded, 0 when the server gave no length. */
internal fun downloadFraction(done: Long, total: Long): Float =
    if (total <= 0) 0f else (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)

/** `12.3 MB`, locale-independent. */
internal fun formatDownloadSize(bytes: Long): String =
    String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))

/** The server sent more than the size cap allows. */
internal class DownloadTooLargeException : IOException("download exceeds the size cap")

/** The received body did not match the server's declared Content-Length. */
internal class DownloadSizeMismatchException(done: Long, total: Long) :
    IOException("download size mismatch: got $done bytes, expected $total")

/** Leftover `.part` files older than this are swept before a new download. */
internal const val STALE_DOWNLOAD_AGE_MS = 7L * 24 * 60 * 60 * 1000

/** Completed APKs older than this are swept; shorter-lived ones may still be
 *  waiting for the installer handoff. */
internal const val STALE_APK_AGE_MS = 24L * 60 * 60 * 1000

/**
 * Removes stale update files in [dir]: `.part` files last touched before
 * [now] minus [STALE_DOWNLOAD_AGE_MS] and `.apk` files before [now] minus
 * [STALE_APK_AGE_MS]. Fresh part files are kept because a cancelled attempt
 * may still be finishing its cleanup, and a retry creates new part files
 * alongside them. Unrelated files are never touched.
 */
internal fun cleanStaleDownloads(dir: File, now: Long = System.currentTimeMillis()) {
    dir.listFiles()?.forEach { file ->
        val cutoff = when {
            file.name.endsWith(".part.meta") -> now - STALE_DOWNLOAD_AGE_MS
            file.name.endsWith(".part") -> now - STALE_DOWNLOAD_AGE_MS
            file.name.endsWith(".apk") -> now - STALE_APK_AGE_MS
            else -> return@forEach
        }
        if (file.lastModified() < cutoff) runCatching { file.delete() }
    }
}

/**
 * Resolves a redirect `Location` against [currentUrl], returning it only when
 * it is an HTTPS URL on a pinned GitHub host; null otherwise.
 */
/** Parses `bytes <start>-<end>/<total|*>`; null when malformed. */
internal fun parseContentRange(value: String?): Triple<Long, Long, Long?>? {
    val v = value?.trim() ?: return null
    if (!v.startsWith("bytes ", ignoreCase = true)) return null
    val rest = v.substring(6).trim()
    val dash = rest.indexOf('-'); val slash = rest.indexOf('/')
    if (dash <= 0 || slash <= dash) return null
    val start = rest.substring(0, dash).trim().toLongOrNull() ?: return null
    val end = rest.substring(dash + 1, slash).trim().toLongOrNull() ?: return null
    val totalText = rest.substring(slash + 1).trim()
    val total = if (totalText == "*") null else totalText.toLongOrNull() ?: return null
    if (start < 0 || end < start || (total != null && total <= end)) return null
    return Triple(start, end, total)
}

internal fun resolveTrustedRedirect(currentUrl: String, location: String?): String? {
    val target = location?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val resolved = runCatching { URL(URL(currentUrl), target).toString() }.getOrNull() ?: return null
    return resolved.takeIf { UpdateChecker.isTrustedUpdateUrl(it) }
}

/**
 * Copies [input] to [output], reporting progress and staying cancellable.
 * Throws [DownloadTooLargeException] once more than [maxBytes] arrived, and
 * [DownloadSizeMismatchException] when the body ends short of a known [total]
 * or overshoots it (a dropped or malformed transfer must never be handed to
 * the installer as an APK).
 */
internal suspend fun copyWithProgress(
    input: InputStream,
    output: OutputStream,
    total: Long,
    maxBytes: Long,
    initialDone: Long = 0L,
    onProgress: (done: Long, total: Long) -> Unit,
): Long {
    if (total > maxBytes) throw DownloadTooLargeException()
    var done = initialDone
    val buffer = ByteArray(64 * 1024)
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = input.read(buffer)
        if (read < 0) break
        done += read
        if (done > maxBytes) throw DownloadTooLargeException()
        if (total > 0 && done > total) throw DownloadSizeMismatchException(done, total)
        output.write(buffer, 0, read)
        onProgress(done, total)
    }
    if (total > 0 && done != total) throw DownloadSizeMismatchException(done, total)
    return done
}

/**
 * Seriee's own update downloader: streams the APK into the app's files
 * directory with progress and cancellation instead of delegating to the
 * system DownloadManager, so the update dialog can show a bar and Cancel.
 * Nothing is written to the shared Downloads folder.
 */
class UpdateDownloader(private val context: Context) {

    /**
     * Downloads [url] to `files/updates/[fileName]`, reporting bytes as they
     * arrive. Returns the finished file, or null on failure. A partial file
     * is kept and resumed with a Range request on the next attempt;
     * cancelling the calling coroutine aborts the transfer.
     */
    suspend fun download(
        url: String,
        fileName: String,
        expectedSizeBytes: Long? = null,
        onProgress: (done: Long, total: Long) -> Unit,
    ): File? = download(
        url, fileName, onProgress, UpdateChecker::isTrustedUpdateUrl, expectedSizeBytes
    )

    internal suspend fun download(
        url: String,
        fileName: String,
        onProgress: (done: Long, total: Long) -> Unit,
        isTrustedUrl: (String) -> Boolean,
        expectedSizeBytes: Long? = null,
    ): File? = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        // Defense in depth: the ViewModel already checks this, but the
        // downloader itself must never fetch an unpinned URL.
        if (!isTrustedUrl(url)) return@withContext null
        // Internal files dir (hunt9 L11): external-files is writable by
        // file managers / privileged apps, leaving a verify->install
        // swap window. FileProvider serves the internal dir the same.
        val dir = File(context.filesDir, DIR)
        dir.mkdirs()
        cleanStaleDownloads(dir)
        val target = File(dir, fileName)
        // Deterministic part name so a cancelled/interrupted download
        // resumes with a Range request instead of starting over
        // (issue #598). The ViewModel runs one download at a time, so
        // no second writer can share this file.
        val part = File(dir, "$fileName.part")
        // Sidecar binding the part to one asset identity (hunt9 M2):
        // URL + expected size + ETag. A republished asset, a different
        // ABI pick, or a changed ETag must never be spliced onto the
        // old head bytes.
        val meta = File(dir, "$fileName.part.meta")
        val expected = expectedSizeBytes?.takeIf { it > 0 }
        var resumeFrom = if (part.isFile) part.length() else 0L
        var storedEtag: String? = null
        if (resumeFrom > 0) {
            val lines = runCatching { meta.readLines() }.getOrDefault(emptyList())
            val metaUrl = lines.getOrNull(0)
            val metaSize = lines.getOrNull(1)?.toLongOrNull()
            storedEtag = lines.getOrNull(2)?.takeIf { it.isNotBlank() }
            if (metaUrl != url || (expected != null && metaSize != null && metaSize != expected)) {
                part.delete(); meta.delete(); resumeFrom = 0L; storedEtag = null
            }
        }
        if (resumeFrom > MAX_BYTES || (expected != null && resumeFrom > expected)) {
            part.delete(); meta.delete(); resumeFrom = 0L; storedEtag = null
        }
        if (expected != null && resumeFrom == expected && resumeFrom > 0) {
            // Complete part left by a crash before rename: it IS the
            // download (the verifier still checks checksum/signature).
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true); part.delete()
            }
            meta.delete()
            onProgress(expected, expected)
            return@withContext target
        }
        var connection: HttpURLConnection? = null
        try {
            var currentUrl = url
            var redirects = 0
            var restartedAfter416 = false
            var response: HttpURLConnection? = null
            while (response == null) {
                currentCoroutineContext().ensureActive()
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    // Redirects are followed below so every hop is checked
                    // against the pinned GitHub hosts.
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    // Explicit identity keeps the wire bytes equal to the
                    // Content-Length we compare against; otherwise Android can
                    // transparently gunzip and hide or mismatch the length.
                    setRequestProperty("Accept-Encoding", "identity")
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Seriee-Android")
                    if (resumeFrom > 0) {
                        setRequestProperty("Range", "bytes=$resumeFrom-")
                        // If the asset changed since the part was written,
                        // the server answers 200 and we restart cleanly
                        // instead of splicing two different APKs.
                        storedEtag?.let { setRequestProperty("If-Range", it) }
                    }
                }
                connection = conn
                val code = conn.responseCode
                if (code in 300..399) {
                    val next = resolveTrustedRedirect(currentUrl, conn.getHeaderField("Location"))
                    conn.disconnect()
                    connection = null
                    if (next == null || ++redirects > MAX_REDIRECTS) {
                        return@withContext null
                    }
                    currentUrl = next
                    continue
                }
                if (code == 416 && resumeFrom > 0) {
                    conn.disconnect()
                    connection = null
                    if (expected != null && resumeFrom == expected) {
                        if (!part.renameTo(target)) {
                            part.copyTo(target, overwrite = true); part.delete()
                        }
                        meta.delete()
                        return@withContext target
                    }
                    // Stale part: drop it and restart once in this same
                    // call instead of failing the whole attempt.
                    part.delete(); meta.delete()
                    resumeFrom = 0L; storedEtag = null
                    if (restartedAfter416) return@withContext null
                    restartedAfter416 = true
                    currentUrl = url; redirects = 0
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    conn.disconnect()
                    connection = null
                    return@withContext null
                }
                if (code == HttpURLConnection.HTTP_OK) {
                    // Server ignored the Range header (or If-Range said
                    // the asset changed): restart from zero.
                    resumeFrom = 0L
                }
                if (code == HttpURLConnection.HTTP_PARTIAL) {
                    // Validate Content-Range before appending a single
                    // byte (hunt9 M2): start must equal the part length
                    // and the declared total must match the expected
                    // asset size when known.
                    val range = parseContentRange(conn.getHeaderField("Content-Range"))
                    val rangeOk = range != null && range.first == resumeFrom &&
                        (expected == null || range.third == null || range.third == expected)
                    if (!rangeOk) {
                        conn.disconnect(); connection = null
                        part.delete(); meta.delete()
                        return@withContext null
                    }
                }
                response = conn
            }
            val active = response
            if (active == null) {
                return@withContext null
            }
            val encoding = active.contentEncoding
            if (!encoding.isNullOrBlank() && !encoding.equals("identity", ignoreCase = true)) {
                // A compressed body is not a raw APK and its declared length
                // does not describe the decompressed bytes.
                active.disconnect()
                connection = null
                return@withContext null
            }
            val remaining = active.contentLengthLong
            if (remaining == 0L) {
                active.disconnect()
                connection = null
                return@withContext null
            }
            // Record/refresh the asset identity sidecar before writing.
            runCatching {
                meta.writeText(
                    url + "\n" + (expected?.toString() ?: "") + "\n" +
                        (active.getHeaderField("ETag") ?: storedEtag ?: "")
                )
            }
            val total = if (remaining > 0) resumeFrom + remaining else -1L
            if (expected != null && total > 0 && total != expected) {
                // The asset on the server is not the asset the release
                // described (republished / wrong ABI): never splice.
                active.disconnect(); connection = null
                part.delete(); meta.delete()
                return@withContext null
            }
            currentCoroutineContext().ensureActive()
            if (resumeFrom > 0) onProgress(resumeFrom, total)
            val copied = java.io.FileOutputStream(part, resumeFrom > 0).buffered().use { out ->
                active.inputStream.use { input ->
                    copyWithProgress(input, out, total, MAX_BYTES, resumeFrom, onProgress)
                }
            }
            if (copied <= 0L) throw IOException("empty update download")
            if (expected != null && copied != expected) {
                part.delete(); meta.delete()
                return@withContext null
            }
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            meta.delete()
            target
        } catch (error: CancellationException) {
            // Keep the part file: the next attempt resumes from it.
            throw error
        } catch (error: Exception) {
            // Keep the part file for resume; an oversized/mismatched
            // body can never become valid, so drop those.
            if (error is DownloadTooLargeException ||
                error is DownloadSizeMismatchException ||
                (part.isFile && part.length() == 0L)
            ) {
                part.delete(); meta.delete()
            }
            null
        } finally {
            connection?.disconnect()
        }
    }

    /** Installer intent for a downloaded APK, or null when it is gone or no handler exists. */
    fun installIntent(file: File): Intent? {
        if (!file.exists()) return null
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return null
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null) return null
        return intent
    }

    companion object {
        /** Sub-directory of the app's external files dir holding update APKs. */
        const val DIR = "updates"

        /** Generous cap: release APKs are tens of MB. */
        const val MAX_BYTES = 200L * 1024 * 1024

        private const val MAX_REDIRECTS = 5

        private const val APK_MIME = "application/vnd.android.package-archive"
    }
}
