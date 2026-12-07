package com.seriee.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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
        // BitmapFactory ignores the EXIF orientation tag and re-encoding
        // drops it, so bake any rotation/flip into the pixels here —
        // otherwise gallery JPEGs that rely on the tag (most phone photos)
        // would come back sideways after the rewrite.
        val oriented = applyExifOrientation(file, decoded)
        val scale = maxEdge.toFloat() / maxOf(oriented.width, oriented.height)
        val result = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                oriented,
                (oriented.width * scale).toInt().coerceAtLeast(1),
                (oriented.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else oriented
        val tmp = File(file.parentFile, file.name + ".tmp")
        var rewritten = false
        try {
            tmp.outputStream().use { out -> result.compress(format, 85, out) }
            if (tmp.length() in 1 until file.length()) {
                rewritten = tmp.renameTo(file)
            }
        } finally {
            if (result !== oriented) result.recycle()
            if (oriented !== decoded) oriented.recycle()
            decoded.recycle()
            if (!rewritten) tmp.delete()
        }
        return rewritten
    }

    /**
     * Returns [bitmap] transformed by the file's EXIF orientation tag, or
     * [bitmap] itself when the tag is absent or ORIENTATION_NORMAL. A
     * transformed result is a new bitmap the caller must recycle; the
     * longest edge is rotation-invariant, so callers may measure either.
     */
    private fun applyExifOrientation(file: File, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(file.path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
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

    /**
     * Resolves a stored poster value to a file inside the posters
     * directory, or null when the value does not name a file under it.
     * Stored values can arrive via restored backups, so they are never
     * trusted: the canonical path must stay inside the canonical posters
     * directory — the same containment rule [resolveBackupDestination]
     * applies to restored files. A value that escapes is treated as
     * "no poster" by every caller.
     */
    private fun resolveLocalFile(context: Context, relativePath: String): File? {
        if (!relativePath.startsWith("posters/")) return null
        return try {
            val postersDir = File(context.filesDir, "posters").canonicalFile
            val resolved = File(context.filesDir, relativePath).canonicalFile
            if (resolved.path.startsWith(postersDir.path + File.separator)) resolved else null
        } catch (_: Exception) {
            null
        }
    }

    fun fileFor(context: Context, relativePath: String): File? {
        val f = resolveLocalFile(context, relativePath) ?: return null
        return if (f.exists()) f else null
    }

    fun deleteIfLocal(context: Context, poster: String) {
        val f = resolveLocalFile(context, poster) ?: return
        try {
            if (f.exists()) f.delete()
        } catch (_: Exception) { }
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
