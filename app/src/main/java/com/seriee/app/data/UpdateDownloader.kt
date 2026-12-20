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

/** The server closed the stream before the declared length arrived. */
internal class DownloadIncompleteException(done: Long, total: Long) :
    IOException("incomplete download: got $done of $total bytes")

/**
 * Copies [input] to [output], reporting progress and staying cancellable.
 * Throws [DownloadTooLargeException] once more than [maxBytes] arrived, and
 * [DownloadIncompleteException] when a known [total] was not fully received
 * (a dropped connection must never be handed to the installer as an APK).
 */
internal suspend fun copyWithProgress(
    input: InputStream,
    output: OutputStream,
    total: Long,
    maxBytes: Long,
    onProgress: (done: Long, total: Long) -> Unit,
): Long {
    if (total > maxBytes) throw DownloadTooLargeException()
    var done = 0L
    val buffer = ByteArray(64 * 1024)
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = input.read(buffer)
        if (read < 0) break
        done += read
        if (done > maxBytes) throw DownloadTooLargeException()
        output.write(buffer, 0, read)
        onProgress(done, total)
    }
    if (total > 0 && done != total) throw DownloadIncompleteException(done, total)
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
     * arrive. Returns the finished file, or null on failure (the partial file
     * is deleted). Cancelling the calling coroutine aborts the transfer.
     */
    suspend fun download(
        url: String,
        fileName: String,
        onProgress: (done: Long, total: Long) -> Unit,
    ): File? = withContext(Dispatchers.IO) {
        val dir = context.getExternalFilesDir(DIR) ?: return@withContext null
        dir.mkdirs()
        cleanOldDownloads(dir)
        val target = File(dir, fileName)
        // Unique temp name: a cancelled download may still be blocked in a
        // read when the user retries, and its cleanup must not delete the
        // fresh attempt's part file.
        val part = runCatching { File.createTempFile("$fileName.", ".part", dir) }
            .getOrNull() ?: return@withContext null
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Seriee-Android")
            }
            if (connection.responseCode !in 200..299) return@withContext null
            val total = connection.contentLengthLong
            part.outputStream().buffered().use { out ->
                connection.inputStream.use { input ->
                    copyWithProgress(input, out, total, MAX_BYTES, onProgress)
                }
            }
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            target
        } catch (error: CancellationException) {
            part.delete()
            throw error
        } catch (error: Exception) {
            part.delete()
            null
        } finally {
            connection?.disconnect()
        }
    }

    /** Installer intent for a downloaded APK, or null when it is gone. */
    fun installIntent(file: File): Intent? {
        if (!file.exists()) return null
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return null
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    companion object {
        /** Sub-directory of the app's external files dir holding update APKs. */
        const val DIR = "updates"

        /** Generous cap: release APKs are tens of MB. */
        const val MAX_BYTES = 200L * 1024 * 1024

        private const val APK_MIME = "application/vnd.android.package-archive"

        private fun cleanOldDownloads(dir: File) {
            dir.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }
}
