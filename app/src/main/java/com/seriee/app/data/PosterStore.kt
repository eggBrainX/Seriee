package com.seriee.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.seriee.app.debug.AppLogger
import java.io.File

object PosterStore {
    private const val DEFAULT_EXTENSION = "jpg"
    private val ALLOWED_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif"
    )

    fun copyPosterToInternal(context: Context, uri: Uri, mediaId: String): String? {
        return try {
            val resolver = context.contentResolver
            val ext = sanitizeExtension(
                resolver.getType(uri)?.substringAfterLast('/')
                    ?: uri.lastPathSegment?.substringAfterLast('.', "")
            )
            val dir = File(context.filesDir, "posters")
            if (!dir.exists()) dir.mkdirs()
            val safeId = mediaId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                .take(64)
                .ifEmpty { "poster" }
            val dest = File(dir, "${safeId}_${System.currentTimeMillis()}.$ext")
            resolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            // Gallery photos are often several MB; shrink them once at import
            // so scrolling the library never has to decode a huge file.
            runCatching { downscaleInPlace(dest) }
            "posters/${dest.name}"
        } catch (_: Exception) {
            null
        }
    }

    /** Longest edge kept for a stored poster. A 2:3 grid card never needs more. */
    private const val MAX_POSTER_EDGE = 960
    private const val SKIP_IF_SMALLER_THAN_BYTES = 400_000L

    /**
     * Shrinks a stored jpg/png/webp poster so its longest edge is at most
     * [maxEdge] and re-encodes it. Other formats (heic, avif, gif, bmp) and
     * files that are already small are left untouched. Returns true when the
     * file was rewritten. The original is only replaced if the result is
     * smaller, and the swap goes through a temp file.
     */
    fun downscaleInPlace(file: File, maxEdge: Int = MAX_POSTER_EDGE): Boolean {
        if (!file.isFile) return false
        val format = when (file.extension.lowercase()) {
            "jpg", "jpeg" -> Bitmap.CompressFormat.JPEG
            "png" -> Bitmap.CompressFormat.PNG
            "webp" -> Bitmap.CompressFormat.WEBP
            else -> return false
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return false
        val longest = maxOf(width, height)
        if (longest <= maxEdge && file.length() <= SKIP_IF_SMALLER_THAN_BYTES) return false

        var sample = 1
        while (longest / (sample * 2) >= maxEdge) sample *= 2
        val decoded = BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return false
        val scale = maxEdge.toFloat() / maxOf(decoded.width, decoded.height)
        val result = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else decoded
        val tmp = File(file.parentFile, file.name + ".tmp")
        var rewritten = false
        try {
            tmp.outputStream().use { out -> result.compress(format, 85, out) }
            if (tmp.length() in 1 until file.length()) {
                rewritten = tmp.renameTo(file)
            }
        } finally {
            if (result !== decoded) result.recycle()
            decoded.recycle()
            if (!rewritten) tmp.delete()
        }
        return rewritten
    }

    /** One-time pass over posters imported by older versions. Run off the main thread. */
    fun downscaleExisting(context: Context): Int {
        val dir = File(context.filesDir, "posters")
        val files = dir.listFiles() ?: return 0
        var changed = 0
        for (f in files) {
            if (runCatching { downscaleInPlace(f) }.getOrDefault(false)) changed++
        }
        return changed
    }

    /**
     * Restricts the file extension to known image types. MIME types and path
     * segments come from the picked document's provider, so they must not be
     * trusted as a file-name suffix.
     */
    internal fun sanitizeExtension(raw: String?): String {
        val ext = raw?.trim()?.lowercase()?.removePrefix(".").orEmpty()
        return if (ext in ALLOWED_EXTENSIONS) ext else DEFAULT_EXTENSION
    }

    fun fileFor(context: Context, relativePath: String): File? {
        if (relativePath.startsWith("posters/")) {
            val f = File(context.filesDir, relativePath)
            return if (f.exists()) f else null
        }
        return null
    }

    fun deleteIfLocal(context: Context, poster: String) {
        if (poster.startsWith("posters/")) {
            try {
                val f = File(context.filesDir, poster)
                if (f.exists()) f.delete()
            } catch (_: Exception) { }
        }
    }

    fun isLocalPath(poster: String): Boolean = poster.startsWith("posters/")
    fun isRemoteUrl(poster: String): Boolean = poster.startsWith("http://") || poster.startsWith("https://")

    /**
     * Deletes cached poster files that no longer belong to a library item.
     * [activePosters] holds relative paths such as "posters/&lt;id&gt;_&lt;ts&gt;.jpg".
     */
    fun pruneUnused(context: Context, activePosters: Set<String>) {
        runCatching {
            val dir = File(context.filesDir, "posters")
            if (!dir.exists() || !dir.isDirectory) return
            val files = dir.listFiles() ?: return
            for (f in files) {
                if (f.isFile && "posters/${f.name}" !in activePosters) {
                    f.delete()
                }
            }
        }.onFailure { err ->
            AppLogger.w("PosterStore", "Failed to prune unused posters", err)
        }
    }
}
