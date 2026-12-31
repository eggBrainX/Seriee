package com.seriee.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.seriee.app.debug.AppLogger
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object PosterStore {
    private const val DEFAULT_EXTENSION = "jpg"

    /**
     * Posters copied for a form that has not been saved yet, path -> copy
     * time. [pruneUnused] must never delete these: the item referencing
     * the file does not exist until the form is saved, so the file looks
     * unreferenced to any commit that lands while the form is open (e.g.
     * a background airing refresh). Entries leave the registry once a
     * prune sees them referenced by the library, or after
     * [PENDING_POSTER_TTL_MS] if the form was abandoned.
     */
    private val pendingPosters = ConcurrentHashMap<String, Long>()
    private const val PENDING_POSTER_TTL_MS = 24L * 60 * 60 * 1000

    /**
     * A poster file younger than this is never pruned. Covers the gap the
     * pending registry cannot: process death while a form is open loses
     * the registry, and the first commit after relaunch must not delete
     * the just-copied file before the user can re-save.
     */
    internal const val PRUNE_MIN_AGE_MS = 10L * 60 * 1000

    internal fun registerPendingPoster(relativePath: String, nowMs: Long = System.currentTimeMillis()) {
        pendingPosters[normalizePosterPath(relativePath) ?: relativePath] = nowMs
    }

    /**
     * Ends pending protection early (the delete-Undo window expired,
     * issue #555) so the next prune can reclaim the file instead of
     * waiting out [PENDING_POSTER_TTL_MS]. A path another pending
     * delete/form still needs must not be released by the caller.
     */
    internal fun releasePendingPoster(relativePath: String) {
        pendingPosters.remove(normalizePosterPath(relativePath) ?: relativePath)
    }
    private val ALLOWED_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif"
    )

    /** Hard cap on a picked poster file; anything larger is refused. */
    internal const val MAX_COPY_BYTES = 25L * 1024 * 1024

    /**
     * Copies [input] to [output] refusing to write more than [maxBytes].
     * Returns false (having written a partial file the caller deletes)
     * when the source exceeds the cap.
     */
    internal fun copyBounded(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        maxBytes: Long,
    ): Boolean {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return true
            total += read
            if (total > maxBytes) return false
            output.write(buffer, 0, read)
        }
    }

    fun copyPosterToInternal(context: Context, uri: Uri, mediaId: String): String? {
        var tmp: File? = null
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
            // Copy into a temp file first, bounded: a huge picked file must
            // not fill internal storage, and a mid-copy failure must not
            // leave a partial orphan behind.
            val part = File(dir, dest.name + ".part")
            tmp = part
            val copied = resolver.openInputStream(uri)?.use { input ->
                part.outputStream().use { output ->
                    copyBounded(input, output, MAX_COPY_BYTES)
                }
            } ?: return null
            if (!copied || !part.renameTo(dest)) {
                part.delete()
                return null
            }
            tmp = dest
            // Strip embedded metadata (EXIF GPS, timestamps, XMP, comments)
            // before the poster is stored: full backups zip posters/
            // verbatim, so whatever survives import is shared with the
            // backup. Oversized gallery photos are also shrunk here, and
            // formats that cannot be rewritten in place are converted. If
            // the metadata cannot be removed, refuse the poster rather
            // than store it as-is.
            val stored = normalizePoster(dest)
            if (stored == null) {
                dest.delete()
                return null
            }
            val relativePath = "posters/${stored.name}"
            registerPendingPoster(relativePath)
            tmp = null
            relativePath
        } catch (_: Exception) {
            tmp?.delete()
            null
        }
    }

    /**
     * Decodes a non-jpg/png/webp poster (heic, gif, bmp, avif where the
     * platform supports it), shrinks it to [MAX_POSTER_EDGE], bakes EXIF
     * orientation, and re-encodes as jpg (png when it has alpha). Returns
     * the new file, or null when the source cannot be decoded — the caller
     * then keeps the bounded original.
     */
    private fun convertToStandardFormat(file: File): File? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / (sample * 2) >= MAX_POSTER_EDGE) sample *= 2
        val decoded = BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null
        val oriented = applyExifOrientation(file, decoded)
        val scale = MAX_POSTER_EDGE.toFloat() / maxOf(oriented.width, oriented.height)
        val result = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                oriented,
                (oriented.width * scale).toInt().coerceAtLeast(1),
                (oriented.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else oriented
        val format = if (result.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val ext = if (format == Bitmap.CompressFormat.PNG) "png" else "jpg"
        val converted = File(file.parentFile, file.nameWithoutExtension + "." + ext)
        var ok = false
        try {
            converted.outputStream().use { out -> ok = result.compress(format, 85, out) }
            ok = ok && converted.length() > 0
        } finally {
            if (result !== oriented) result.recycle()
            if (oriented !== decoded) oriented.recycle()
            decoded.recycle()
        }
        if (!ok) {
            converted.delete()
            return null
        }
        file.delete()
        return converted
    }

    /** Longest edge kept for a stored poster. A 2:3 grid card never needs more. */
    private const val MAX_POSTER_EDGE = 960
    private const val SKIP_IF_SMALLER_THAN_BYTES = 400_000L

    private fun compressFormatFor(extension: String): Bitmap.CompressFormat? =
        when (extension.lowercase()) {
            "jpg", "jpeg" -> Bitmap.CompressFormat.JPEG
            "png" -> Bitmap.CompressFormat.PNG
            "webp" -> Bitmap.CompressFormat.WEBP
            else -> null
        }

    /**
     * Makes a freshly copied poster safe to store and returns the file to
     * reference (the extension may change), or null when its metadata
     * cannot be removed. jpg/png/webp are sanitized in place; gif, bmp,
     * heic/heif and avif have no lossless metadata strip here, so they are
     * decoded and converted to jpg (png when the image has alpha) — which
     * also drops any EXIF they carried. Animated GIFs become static; the
     * app has no GIF decoder, so they already rendered as a still frame.
     */
    internal fun normalizePoster(file: File): File? =
        when (file.extension.lowercase()) {
            "jpg", "jpeg", "png", "webp" -> if (sanitizeInPlace(file)) file else null
            "gif", "bmp", "heic", "heif", "avif" -> convertToJpegOrPng(file)
            else -> null
        }

    /**
     * Removes embedded metadata from a jpg/png/webp poster in place,
     * keeping the file name. The common case is a lossless container
     * strip (JPEG APP1/APP13/COM segments, PNG text/eXIf chunks, WebP
     * EXIF/XMP chunks) so image quality is untouched; oversized posters
     * are then shrunk as before. A JPEG whose EXIF orientation is not
     * normal is re-encoded instead, baking the rotation into the pixels
     * (stripping the tag alone would leave it sideways), as is a file
     * whose container cannot be parsed. Returns true when the file on
     * disk is metadata-free.
     */
    internal fun sanitizeInPlace(file: File): Boolean {
        if (!file.isFile) return false
        val ext = file.extension.lowercase()
        val format = compressFormatFor(ext) ?: return false
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return false
        val rotated = (ext == "jpg" || ext == "jpeg") &&
            (jpegExifOrientation(bytes) ?: 1) != 1
        if (!rotated) {
            val stripped = when (ext) {
                "jpg", "jpeg" -> stripJpegMetadata(bytes)
                "png" -> stripPngMetadata(bytes)
                else -> stripWebpMetadata(bytes)
            }
            if (stripped != null) {
                if (!stripped.contentEquals(bytes) && !writeAtomically(file, stripped)) {
                    return false
                }
                // Metadata is gone; still shrink oversized posters.
                runCatching { downscaleInPlace(file) }
                return true
            }
            // Unparseable container: fall through to re-encode.
        }
        val quality = if (needsDownscale(file)) 85 else 92
        return reencodeInPlace(file, format, MAX_POSTER_EDGE, quality, replaceEvenIfLarger = true)
    }

    /** Decodes a gif/bmp/heic/heif/avif poster and stores it as jpg/png. */
    private fun convertToJpegOrPng(file: File): File? {
        val decoded = decodeSampled(file, MAX_POSTER_EDGE) ?: return null
        val oriented = applyExifOrientation(file, decoded)
        val scale = MAX_POSTER_EDGE.toFloat() / maxOf(oriented.width, oriented.height)
        val result = if (scale < 1f) {
            runCatching {
                Bitmap.createScaledBitmap(
                    oriented,
                    (oriented.width * scale).toInt().coerceAtLeast(1),
                    (oriented.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            }.getOrDefault(oriented)
        } else oriented
        val usePng = result.hasAlpha()
        val dest = File(
            file.parentFile,
            file.nameWithoutExtension + if (usePng) ".png" else ".jpg"
        )
        val tmp = File(file.parentFile, dest.name + ".tmp")
        var converted: File? = null
        try {
            tmp.outputStream().use { out ->
                result.compress(
                    if (usePng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                    90,
                    out
                )
            }
            if (tmp.length() > 0 && tmp.renameTo(dest)) {
                file.delete()
                converted = dest
            }
        } catch (_: Exception) {
            converted = null
        } finally {
            if (result !== oriented) result.recycle()
            if (oriented !== decoded) oriented.recycle()
            decoded.recycle()
            if (converted == null) tmp.delete()
        }
        return converted
    }

    private fun needsDownscale(file: File): Boolean {
        if (file.length() > SKIP_IF_SMALLER_THAN_BYTES) return true
        val bounds = runCatching {
            BitmapFactory.Options().apply { inJustDecodeBounds = true }
                .also { BitmapFactory.decodeFile(file.path, it) }
        }.getOrNull() ?: return false
        return maxOf(bounds.outWidth, bounds.outHeight) > MAX_POSTER_EDGE
    }

    private fun decodeSampled(file: File, maxEdge: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / (sample * 2) >= maxEdge) sample *= 2
        BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }.getOrNull()

    /**
     * Shrinks a stored jpg/png/webp poster so its longest edge is at most
     * [maxEdge] and re-encodes it. Other formats (heic, avif, gif, bmp) and
     * files that are already small are left untouched. Returns true when the
     * file was rewritten. The original is only replaced if the result is
     * smaller, and the swap goes through a temp file.
     */
    fun downscaleInPlace(file: File, maxEdge: Int = MAX_POSTER_EDGE): Boolean {
        if (!file.isFile) return false
        val format = compressFormatFor(file.extension) ?: return false
        val bounds = runCatching {
            BitmapFactory.Options().apply { inJustDecodeBounds = true }
                .also { BitmapFactory.decodeFile(file.path, it) }
        }.getOrNull() ?: return false
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return false
        if (longest <= maxEdge && file.length() <= SKIP_IF_SMALLER_THAN_BYTES) return false
        return reencodeInPlace(file, format, maxEdge, 85, replaceEvenIfLarger = false)
    }

    /**
     * Decodes, bakes EXIF orientation into the pixels, scales to [maxEdge]
     * and re-encodes in place — which also drops all embedded metadata.
     * The swap goes through a temp file; the original is replaced only
     * when the result is smaller, unless [replaceEvenIfLarger] (metadata
     * removal must not be skipped just because the result grew).
     */
    private fun reencodeInPlace(
        file: File,
        format: Bitmap.CompressFormat,
        maxEdge: Int,
        quality: Int,
        replaceEvenIfLarger: Boolean
    ): Boolean {
        val decoded = decodeSampled(file, maxEdge) ?: return false
        // BitmapFactory ignores the EXIF orientation tag and re-encoding
        // drops it, so bake any rotation/flip into the pixels here —
        // otherwise gallery JPEGs that rely on the tag (most phone photos)
        // would come back sideways after the rewrite.
        val oriented = applyExifOrientation(file, decoded)
        val scale = maxEdge.toFloat() / maxOf(oriented.width, oriented.height)
        val result = if (scale < 1f) {
            runCatching {
                Bitmap.createScaledBitmap(
                    oriented,
                    (oriented.width * scale).toInt().coerceAtLeast(1),
                    (oriented.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            }.getOrDefault(oriented)
        } else oriented
        val tmp = File(file.parentFile, file.name + ".tmp")
        var rewritten = false
        try {
            tmp.outputStream().use { out -> result.compress(format, quality, out) }
            if (tmp.length() > 0 && (replaceEvenIfLarger || tmp.length() < file.length())) {
                rewritten = tmp.renameTo(file)
            }
        } catch (_: Exception) {
            rewritten = false
        } finally {
            if (result !== oriented) result.recycle()
            if (oriented !== decoded) oriented.recycle()
            decoded.recycle()
            if (!rewritten) tmp.delete()
        }
        return rewritten
    }

    private fun writeAtomically(file: File, bytes: ByteArray): Boolean {
        val tmp = File(file.parentFile, file.name + ".tmp")
        return try {
            tmp.writeBytes(bytes)
            tmp.renameTo(file).also { if (!it) tmp.delete() }
        } catch (_: Exception) {
            tmp.delete()
            false
        }
    }

    private fun u8(bytes: ByteArray, i: Int): Int = bytes[i].toInt() and 0xFF

    /**
     * Losslessly removes JPEG metadata segments: APP1 (EXIF and XMP),
     * APP13 (Photoshop/IPTC) and COM. Everything else — JFIF header, ICC
     * profile, quantisation/Huffman tables, and the scan data from SOS
     * onward — is copied byte for byte. Returns null when the container
     * cannot be parsed safely. Note this also removes the EXIF
     * orientation tag; callers must only use it when orientation is
     * normal or absent (see [sanitizeInPlace]).
     */
    internal fun stripJpegMetadata(bytes: ByteArray): ByteArray? {
        if (bytes.size < 4 || u8(bytes, 0) != 0xFF || u8(bytes, 1) != 0xD8) return null
        val out = ByteArrayOutputStream(bytes.size)
        out.write(bytes, 0, 2)
        var i = 2
        while (true) {
            if (i + 1 >= bytes.size || u8(bytes, i) != 0xFF) return null
            var j = i + 1
            var marker = u8(bytes, j)
            while (marker == 0xFF) { // padding bytes before the marker
                j++
                if (j >= bytes.size) return null
                marker = u8(bytes, j)
            }
            when {
                marker == 0x00 || marker == 0xD9 -> return null // stuffed byte / EOI before SOS
                marker == 0xDA -> { // SOS: scan data follows, copy verbatim
                    out.write(bytes, i, bytes.size - i)
                    return out.toByteArray()
                }
                marker in 0xD0..0xD7 || marker == 0x01 -> { // standalone, no length
                    out.write(bytes, i, j - i + 1)
                    i = j + 1
                }
                else -> {
                    if (j + 2 >= bytes.size) return null
                    val len = (u8(bytes, j + 1) shl 8) or u8(bytes, j + 2)
                    if (len < 2 || j + 1 + len > bytes.size) return null
                    // Drop every APPn except a thumbnail-free JFIF
                    // APP0 (hunt9 L8): APP2 ICC, APP12, APP14 and
                    // vendor segments can all carry identifying text.
                    val drop = marker == 0xFE ||
                        (marker in 0xE0..0xEF && !(marker == 0xE0 && len == 16))
                    if (!drop) out.write(bytes, i, j + 1 + len - i)
                    i = j + 1 + len
                }
            }
        }
    }

    /**
     * Reads the EXIF orientation tag (0x0112) from a JPEG's APP1 segment,
     * or null when absent/unparseable. Pure byte parsing so the strip
     * decision does not need a decode.
     */
    internal fun jpegExifOrientation(bytes: ByteArray): Int? {
        if (bytes.size < 4 || u8(bytes, 0) != 0xFF || u8(bytes, 1) != 0xD8) return null
        var i = 2
        while (i + 3 < bytes.size && u8(bytes, i) == 0xFF) {
            val marker = u8(bytes, i + 1)
            if (marker == 0xDA || marker == 0xD9) return null
            if (marker in 0xD0..0xD7 || marker == 0x01) {
                i += 2
                continue
            }
            val len = (u8(bytes, i + 2) shl 8) or u8(bytes, i + 3)
            if (len < 2 || i + 2 + len > bytes.size) return null
            if (marker == 0xE1 && len >= 8 &&
                bytes.copyOfRange(i + 4, i + 10).contentEquals(EXIF_HEADER)
            ) {
                return parseTiffOrientation(bytes, i + 10, i + 2 + len)
            }
            i += 2 + len
        }
        return null
    }

    private val EXIF_HEADER = byteArrayOf(
        'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(),
        'f'.code.toByte(), 0, 0
    )

    private fun parseTiffOrientation(bytes: ByteArray, start: Int, end: Int): Int? {
        if (start + 8 > end) return null
        val littleEndian = when {
            bytes[start] == 'I'.code.toByte() && bytes[start + 1] == 'I'.code.toByte() -> true
            bytes[start] == 'M'.code.toByte() && bytes[start + 1] == 'M'.code.toByte() -> false
            else -> return null
        }
        fun u16(at: Int): Int = if (littleEndian) {
            u8(bytes, at) or (u8(bytes, at + 1) shl 8)
        } else {
            (u8(bytes, at) shl 8) or u8(bytes, at + 1)
        }
        fun u32(at: Int): Long = if (littleEndian) {
            u8(bytes, at).toLong() or (u8(bytes, at + 1).toLong() shl 8) or
                (u8(bytes, at + 2).toLong() shl 16) or (u8(bytes, at + 3).toLong() shl 24)
        } else {
            (u8(bytes, at).toLong() shl 24) or (u8(bytes, at + 1).toLong() shl 16) or
                (u8(bytes, at + 2).toLong() shl 8) or u8(bytes, at + 3).toLong()
        }
        if (u16(start + 2) != 42) return null
        val ifd = start + u32(start + 4).toInt()
        if (ifd < start || ifd + 2 > end) return null
        val entries = u16(ifd)
        for (e in 0 until entries) {
            val at = ifd + 2 + e * 12
            if (at + 12 > end) return null
            if (u16(at) == 0x0112) {
                // SHORT, count 1: value sits in the first two bytes of the
                // 4-byte value field, in file byte order.
                return u16(at + 8)
            }
        }
        return null
    }

    /**
     * Losslessly removes PNG metadata chunks: eXIf, tEXt, iTXt, zTXt and
     * tIME. Kept chunks are copied verbatim (their CRCs stay valid).
     * Returns null when the container cannot be parsed safely.
     */
    internal fun stripPngMetadata(bytes: ByteArray): ByteArray? {
        val signature = byteArrayOf(
            0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
            0x0D, 0x0A, 0x1A, 0x0A
        )
        if (bytes.size < signature.size + 12) return null
        if (!bytes.copyOfRange(0, 8).contentEquals(signature)) return null
        // Allowlist (hunt9 L8): iCCP and unknown/private chunks go.
        val keep = setOf(
            "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM",
            "sRGB", "sBIT", "bKGD", "pHYs", "sPLT", "hIST"
        )
        val out = ByteArrayOutputStream(bytes.size)
        out.write(bytes, 0, 8)
        var i = 8
        while (i + 8 <= bytes.size) {
            val len = (u8(bytes, i).toLong() shl 24) or (u8(bytes, i + 1).toLong() shl 16) or
                (u8(bytes, i + 2).toLong() shl 8) or u8(bytes, i + 3).toLong()
            if (len > bytes.size - i - 12) return null
            val type = String(bytes, i + 4, 4, Charsets.US_ASCII)
            if (type in keep) out.write(bytes, i, 12 + len.toInt())
            i += 12 + len.toInt()
            if (type == "IEND") return out.toByteArray()
        }
        return null
    }

    /**
     * Losslessly removes WebP EXIF and XMP chunks and clears their VP8X
     * feature flags. Returns null when the container cannot be parsed
     * safely.
     */
    internal fun stripWebpMetadata(bytes: ByteArray): ByteArray? {
        if (bytes.size < 20) return null
        if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF") return null
        if (String(bytes, 8, 4, Charsets.US_ASCII) != "WEBP") return null
        val out = ByteArrayOutputStream(bytes.size)
        out.write(bytes, 0, 12) // RIFF size patched at the end
        var i = 12
        while (i + 8 <= bytes.size) {
            val type = String(bytes, i, 4, Charsets.US_ASCII)
            val len = u8(bytes, i + 4) or (u8(bytes, i + 5) shl 8) or
                (u8(bytes, i + 6) shl 16) or (u8(bytes, i + 7) shl 24)
            if (len < 0 || i + 8 + len > bytes.size) return null
            val padded = len + (len % 2)
            if (i + 8 + padded > bytes.size && type != "EXIF" && type != "XMP ") return null
            when (type) {
                // ICCP and unknown chunks dropped too (hunt9 L8).
                "EXIF", "XMP ", "ICCP" -> Unit // dropped
                "VP8X" -> {
                    if (len < 1) return null
                    val chunk = bytes.copyOfRange(i, i + 8 + padded)
                    // Clear ICC (0x20), EXIF (0x08), XMP (0x04) flags.
                    chunk[8] = (chunk[8].toInt() and 0xD3).toByte()
                    out.write(chunk)
                }
                "VP8 ", "VP8L", "ANIM", "ANMF", "ALPH" ->
                    out.write(bytes, i, 8 + padded)
                else -> Unit // unknown chunk: dropped
            }
            i += 8 + padded
        }
        if (i != bytes.size && i != bytes.size + 1) return null
        val result = out.toByteArray()
        val riffSize = result.size - 8
        result[4] = (riffSize and 0xFF).toByte()
        result[5] = ((riffSize shr 8) and 0xFF).toByte()
        result[6] = ((riffSize shr 16) and 0xFF).toByte()
        result[7] = ((riffSize shr 24) and 0xFF).toByte()
        return result
    }

    /**
     * Returns [bitmap] transformed by the file's EXIF orientation tag, or
     * [bitmap] itself when the tag is absent or ORIENTATION_NORMAL. A
     * transformed result is a new bitmap the caller must recycle; the
     * longest edge is rotation-invariant, so callers may measure either.
     */
    internal fun applyExifOrientation(file: File, bitmap: Bitmap): Bitmap {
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

    /**
     * Runs the one-time downscale [pass] and calls [markDone] only when it
     * completes. A throwing pass leaves the done-flag unset so the caller
     * retries on the next launch instead of skipping oversized posters
     * forever. Returns true when the pass completed.
     */
    internal fun runDownscaleOnce(pass: () -> Int, markDone: () -> Unit): Boolean =
        runCatching(pass).onSuccess { markDone() }.isSuccess

    /**
     * One-time pass over posters imported by older versions: strips any
     * embedded metadata they still carry and shrinks oversized ones, in
     * place (file names must not change — the library references them).
     * gif/bmp/heic/heif/avif posters stored by older versions are left
     * alone for the same reason; new imports of those formats are
     * converted by [normalizePoster]. Run off the main thread.
     */
    fun downscaleExisting(context: Context): Int {
        val dir = File(context.filesDir, "posters")
        val files = dir.listFiles() ?: return 0
        var changed = 0
        for (f in files) {
            if (!f.isFile || compressFormatFor(f.extension) == null) continue
            val beforeLength = f.length()
            val beforeModified = f.lastModified()
            val ok = runCatching { sanitizeInPlace(f) }.getOrDefault(false)
            if (ok && (f.length() != beforeLength || f.lastModified() != beforeModified)) {
                changed++
            }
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
     * Normalizes a stored poster value to the canonical lowercase
     * `posters/<name>` form [pruneUnused] compares against, or null when
     * the value does not name a file directly inside `posters/`.
     *
     * Stored values can arrive via restored backups and need not be
     * spelled canonically: `posters//x.jpg`, `./posters/x.jpg`,
     * `posters/./x.jpg`, `posters/sub/../x.jpg`, backslash separators and
     * case variants (`Posters/X.JPG`) can all reference the same file
     * the prune scan sees as `posters/x.jpg`, and an exact-string match
     * would delete that still-referenced poster as an orphan (#279).
     * Comparison is case-insensitive on purpose: keeping a file is the
     * safe direction, even on a case-sensitive filesystem.
     *
     * Remote URLs and values that escape `posters/` (`posters/../x.jpg`,
     * `../posters/x.jpg`) normalize to null, so they neither protect a
     * poster file nor weaken the traversal containment [resolveLocalFile]
     * enforces — this is lexical comparison only and never resolves a
     * path on disk.
     */
    internal fun normalizePosterPath(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.contains("://")) return null
        val segments = mutableListOf<String>()
        for (segment in trimmed.replace('\\', '/').split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> {
                    if (segments.isEmpty()) return null
                    segments.removeAt(segments.lastIndex)
                }
                else -> segments.add(segment)
            }
        }
        if (segments.size != 2 || !segments[0].equals("posters", ignoreCase = true)) {
            return null
        }
        return "posters/${segments[1]}".lowercase()
    }

    private fun normalizedPosterSet(paths: Set<String>): Set<String> =
        paths.mapNotNullTo(mutableSetOf()) { normalizePosterPath(it) }

    /**
     * Whether one poster file may be deleted by [pruneUnused]. A file is
     * kept when any library (or quarantined) entry still references it —
     * the active set is the reference count, so a path shared by several
     * items survives until the last reference goes — when it is pending
     * (copied for an unsaved form), or when it is younger than
     * [PRUNE_MIN_AGE_MS]. An unknown mtime (0) is kept rather than guessed.
     * References are compared via [normalizePosterPath], so a
     * non-canonical spelling of the same file still protects it.
     */
    internal fun shouldPrune(
        relativePath: String,
        activePosters: Set<String>,
        pendingPosters: Set<String>,
        lastModifiedMs: Long,
        nowMs: Long
    ): Boolean {
        val normalized = normalizePosterPath(relativePath)
        if (normalized != null) {
            if (normalized in normalizedPosterSet(activePosters)) return false
            if (normalized in normalizedPosterSet(pendingPosters)) return false
        }
        if (lastModifiedMs <= 0L) return false
        return lastModifiedMs <= nowMs - PRUNE_MIN_AGE_MS
    }

    /**
     * Deletes cached poster files that no longer belong to a library item.
     * [activePosters] holds relative paths such as "posters/&lt;id&gt;_&lt;ts&gt;.jpg"
     * and must include posters referenced only by quarantined entries, so
     * recovery does not come back posterless. Pending (unsaved-form) and
     * freshly copied files are exempt; see [shouldPrune].
     */
    fun pruneUnused(
        context: Context,
        activePosters: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        runCatching {
            // Referenced paths are compared in normalized form (#279):
            // a restored `posters//x.jpg` must protect `posters/x.jpg`
            // exactly like the canonical spelling does.
            val active = normalizedPosterSet(activePosters)
            // Pending entries that made it into the library, or were
            // abandoned long ago, no longer need protection.
            pendingPosters.entries.removeAll { (path, copiedAt) ->
                normalizePosterPath(path) in active ||
                    nowMs - copiedAt > PENDING_POSTER_TTL_MS
            }
            val dir = File(context.filesDir, "posters")
            if (!dir.exists() || !dir.isDirectory) return
            val files = dir.listFiles() ?: return
            val pending = normalizedPosterSet(pendingPosters.keys.toSet())
            for (f in files) {
                if (f.isFile && shouldPrune(
                        "posters/${f.name}", active, pending, f.lastModified(), nowMs
                    )
                ) {
                    f.delete()
                }
            }
        }.onFailure { err ->
            AppLogger.w("PosterStore", "Failed to prune unused posters", err)
        }
    }
}
