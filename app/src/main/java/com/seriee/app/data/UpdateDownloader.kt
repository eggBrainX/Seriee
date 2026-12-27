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
        onProgress: (done: Long, total: Long) -> Unit,
    ): File? = download(url, fileName, onProgress, UpdateChecker::isTrustedUpdateUrl)

    internal suspend fun download(
        url: String,
        fileName: String,
        onProgress: (done: Long, total: Long) -> Unit,
        isTrustedUrl: (String) -> Boolean,
    ): File? = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        // Defense in depth: the ViewModel already checks this, but the
        // downloader itself must never fetch an unpinned URL.
        if (!isTrustedUrl(url)) return@withContext null
        val dir = context.getExternalFilesDir(DIR) ?: return@withContext null
        dir.mkdirs()
        cleanStaleDownloads(dir)
        val target = File(dir, fileName)
        // Deterministic part name so a cancelled/interrupted download
        // resumes with a Range request instead of starting over
        // (issue #598). The ViewModel runs one download at a time, so
        // no second writer can share this file.
        val part = File(dir, "$fileName.part")
        var resumeFrom = if (part.isFile) part.length() else 0L
        if (resumeFrom > MAX_BYTES) {
            part.delete()
            resumeFrom = 0L
        }
        var connection: HttpURLConnection? = null
        try {
            var currentUrl = url
            var redirects = 0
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
                    // Range not satisfiable: the part file no longer
                    // matches the asset; drop it and fail so the retry
                    // starts clean.
                    conn.disconnect()
                    connection = null
                    part.delete()
                    return@withContext null
                }
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    conn.disconnect()
                    connection = null
                    return@withContext null
                }
                if (code == HttpURLConnection.HTTP_OK) {
                    // Server ignored the Range header: restart from zero.
                    resumeFrom = 0L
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
            val total = if (remaining > 0) resumeFrom + remaining else -1L
            currentCoroutineContext().ensureActive()
            if (resumeFrom > 0) onProgress(resumeFrom, total)
            val copied = java.io.FileOutputStream(part, resumeFrom > 0).buffered().use { out ->
                active.inputStream.use { input ->
                    copyWithProgress(input, out, total, MAX_BYTES, resumeFrom, onProgress)
                }
            }
            if (copied <= 0L) throw IOException("empty update download")
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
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
                part.delete()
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
