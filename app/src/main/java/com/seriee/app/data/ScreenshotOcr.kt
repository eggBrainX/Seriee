package com.seriee.app.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Expert on-device OCR for poster / screenshot title reading.
 *
 * Poster art is hostile to a single recognizer pass: small stylized
 * type, vertical CJK titles, text over busy art, several languages on
 * one sheet. So this runs a staged pipeline, all on-device with the
 * bundled ML Kit models (Latin covers English/Indonesian; Japanese,
 * Korean and Chinese script models cover CJK poster titles):
 *
 *  1. Preprocess — upscale small images, boost contrast, desaturate,
 *     sharpen; a binarized variant for text over art.
 *  2. Every script recognizer over the enhanced full image.
 *  3. Only when that yields few candidate titles: overlapping
 *     top/middle/bottom crops (small text reads better cropped and
 *     upscaled) and 90°/270° rotations for vertical titles.
 *
 * Lines from every pass are merged and deduped; [ScreenshotTitles]
 * turns them into candidate titles. The image never leaves the
 * device and is never uploaded.
 */
object ScreenshotOcr {

    /** Below this many candidates the extra crop/rotation passes run. */
    private const val SPARSE_CANDIDATES = 4

    /**
     * Recognizes [bitmap] (with its EXIF [rotationDegrees]) and returns
     * merged OCR lines. When [focusX]/[focusY] (0..1 fractions) are
     * given — the user tapped the title area — a crop around that point
     * is read first and weighted into the same merge.
     */
    suspend fun recognizeLines(
        bitmap: Bitmap,
        rotationDegrees: Int = 0,
        focusX: Float? = null,
        focusY: Float? = null,
    ): List<String> {
        val recognizers = listOf(
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS),
            TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()),
            TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()),
            TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()),
        )
        val variants = mutableListOf<Bitmap>()
        // ML Kit Tasks cannot be cancelled: if this coroutine is
        // cancelled mid-recognition the recognizers/bitmaps must stay
        // alive until the in-flight Task actually finishes, or its
        // listener races close()/recycle() (hunt9 H6). Cleanup is
        // deferred to the last Task completion in that case.
        val pendingTasks = AtomicInteger(0)
        val cleanupDeferred = AtomicBoolean(false)
        fun cleanup() {
            recognizers.forEach { runCatching { it.close() } }
            variants.forEach { if (it !== bitmap && !it.isRecycled) it.recycle() }
        }
        fun taskFinished() {
            if (pendingTasks.decrementAndGet() == 0 && cleanupDeferred.get()) cleanup()
        }
        suspend fun runRecognize(
            recognizer: TextRecognizer, bmp: Bitmap, rotation: Int,
        ): String {
            currentCoroutineContext().ensureActive()
            return recognize(recognizer, bmp, rotation, pendingTasks, ::taskFinished)
        }
        try {
            val lines = LinkedHashMap<String, String>()
            fun merge(text: String) {
                for (line in text.lines()) {
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    lines.putIfAbsent(ScreenshotTitles.normalize(trimmed), trimmed)
                }
            }
            fun candidateCount() = ScreenshotTitles.extract(lines.values.toList()).size

            val enhanced = enhance(bitmap).also { variants += it }

            // Tapped title area first: the user's finger is the best
            // region proposal there is.
            if (focusX != null && focusY != null) {
                val crop = cropAround(enhanced, focusX, focusY).also { variants += it }
                for (recognizer in recognizers) {
                    merge(runRecognize(recognizer, crop, rotationDegrees))
                }
            }

            // Stage 1: every script over the enhanced full image.
            for (recognizer in recognizers) {
                merge(runRecognize(recognizer, enhanced, rotationDegrees))
            }
            if (candidateCount() >= SPARSE_CANDIDATES) return lines.values.toList()

            // Stage 2: binarized variant (text over busy poster art)
            // plus overlapping horizontal crops, Latin + whichever CJK
            // script already produced text (or all of them when the
            // full pass found nothing at all).
            val binary = binarize(enhanced).also { variants += it }
            merge(runRecognize(recognizers[0], binary, rotationDegrees))
            val crops = horizontalCrops(enhanced).also { variants += it }
            val cjkIndexes = recognizers.indices.drop(1).filter { index ->
                lines.isEmpty() || lines.values.any { hasCjk(it) }
            }
            for (crop in crops) {
                merge(runRecognize(recognizers[0], crop, rotationDegrees))
                for (index in cjkIndexes) {
                    merge(runRecognize(recognizers[index], crop, rotationDegrees))
                }
                if (candidateCount() >= SPARSE_CANDIDATES) return lines.values.toList()
            }

            // Stage 3: vertical titles (common on JP/KR posters) read
            // when the sheet is turned sideways.
            if (candidateCount() < 2) {
                for (rotation in listOf(90, 270)) {
                    val turned = (rotationDegrees + rotation) % 360
                    for (recognizer in recognizers) {
                        merge(runRecognize(recognizer, enhanced, turned))
                    }
                    if (candidateCount() >= 2) break
                }
            }
            return lines.values.toList()
        } finally {
            if (pendingTasks.get() == 0) {
                cleanup()
            } else {
                // A cancelled caller leaves Tasks running; the last
                // completion listener performs the cleanup instead.
                cleanupDeferred.set(true)
                if (pendingTasks.get() == 0) cleanup()
            }
        }
    }

    private fun hasCjk(text: String): Boolean = text.any { ch ->
        ch in '぀'..'ヿ' || ch in '一'..'鿿' || ch in '가'..'힯'
    }

    private suspend fun recognize(
        recognizer: TextRecognizer,
        bitmap: Bitmap,
        rotationDegrees: Int,
        pendingTasks: AtomicInteger,
        onTaskFinished: () -> Unit,
    ): String = suspendCancellableCoroutine { cont ->
        pendingTasks.incrementAndGet()
        // No invokeOnCancellation cleanup here on purpose: the Task
        // keeps reading [bitmap] after cancellation, so resource
        // teardown is deferred until onTaskFinished (hunt9 H6).
        recognizer.process(InputImage.fromBitmap(bitmap, rotationDegrees))
            .addOnSuccessListener { result ->
                onTaskFinished()
                if (cont.isActive) cont.resume(result.text)
            }
            .addOnFailureListener { e ->
                onTaskFinished()
                // One script model failing must not sink the others.
                if (cont.isActive) cont.resume("")
            }
    }

    /**
     * Size for an OCR upscale of a [width]x[height] bitmap toward
     * [targetWidth], capped by height and total pixels so an
     * extreme-aspect strip cannot allocate a gigantic bitmap
     * (hunt9 H5: 140x1600 scaled to 1600 wide was ~117MB).
     */
    internal fun cappedOcrSize(
        width: Int,
        height: Int,
        targetWidth: Int,
        maxHeight: Int = 2400,
        maxPixels: Long = 4_000_000L,
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 1 to 1
        var scale = targetWidth.toFloat() / width
        scale = min(scale, maxHeight.toFloat() / height)
        val pixels = width.toLong() * height.toLong()
        if (pixels > 0) {
            val pixelScale = kotlin.math.sqrt(maxPixels.toDouble() / pixels.toDouble()).toFloat()
            scale = min(scale, pixelScale)
        }
        scale = scale.coerceAtLeast(0.01f)
        return max(1, (width * scale).roundToInt()) to
            max(1, (height * scale).roundToInt())
    }

    /**
     * Upscale (small poster text), contrast boost, desaturate and a
     * light sharpen. Returns a new bitmap; the caller recycles it.
     */
    internal fun enhance(source: Bitmap): Bitmap {
        val targetWidth = when {
            source.width < 900 -> min(2400, source.width * 2)
            source.width < 1600 -> 1600
            else -> source.width
        }
        val (width, height) = cappedOcrSize(source.width, source.height, targetWidth)
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val matrix = ColorMatrix().apply {
            // Desaturate towards gray, then stretch contrast around
            // mid-gray so faint poster type separates from the art.
            setSaturation(0.25f)
            val contrast = 1.35f
            val translate = (-0.5f * contrast + 0.5f) * 255f
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
            )
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        Canvas(out).drawBitmap(
            source, null,
            android.graphics.Rect(0, 0, width, height), paint,
        )
        return sharpen(out)
    }

    /** 3x3 unsharp-style convolution, in place on a copy. */
    private fun sharpen(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        if (width < 3 || height < 3) return source
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val out = pixels.copyOf()
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val i = y * width + x
                for (shift in intArrayOf(16, 8, 0)) {
                    val center = (pixels[i] shr shift) and 0xFF
                    val neighbours = ((pixels[i - 1] shr shift) and 0xFF) +
                        ((pixels[i + 1] shr shift) and 0xFF) +
                        ((pixels[i - width] shr shift) and 0xFF) +
                        ((pixels[i + width] shr shift) and 0xFF)
                    val value = (center * 2 - neighbours / 4).coerceIn(0, 255)
                    out[i] = (out[i] and (0xFF shl shift).inv()) or (value shl shift)
                }
            }
        }
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, width, 0, 0, width, height)
        source.recycle()
        return result
    }

    /** Grayscale threshold; inverts when the sheet is mostly dark. */
    internal fun binarize(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        var sum = 0L
        val grays = IntArray(pixels.size)
        for (i in pixels.indices) {
            val p = pixels[i]
            val gray = (0.299f * ((p shr 16) and 0xFF) +
                0.587f * ((p shr 8) and 0xFF) +
                0.114f * (p and 0xFF)).roundToInt()
            grays[i] = gray
            sum += gray
        }
        val darkSheet = pixels.isNotEmpty() && sum / pixels.size < 110
        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            var value = if (grays[i] >= 160) 255 else 0
            if (darkSheet) value = 255 - value
            out[i] = (0xFF shl 24) or (value shl 16) or (value shl 8) or value
        }
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, width, 0, 0, width, height)
        return result
    }

    /** Overlapping top/middle/bottom crops, upscaled for small type. */
    internal fun horizontalCrops(source: Bitmap): List<Bitmap> {
        val height = source.height
        if (height < 300) return emptyList()
        val cropHeight = (height * 0.45f).roundToInt()
        return listOf(0f, 0.28f, 0.55f).map { fraction ->
            val top = min(height - cropHeight, (height * fraction).roundToInt())
            val crop = Bitmap.createBitmap(source, 0, top, source.width, cropHeight)
            if (crop.width < 1600) {
                val (scaledW, scaledH) = cappedOcrSize(crop.width, crop.height, 1600)
                val scaled = Bitmap.createScaledBitmap(crop, scaledW, scaledH, true)
                if (scaled !== crop) crop.recycle()
                scaled
            } else {
                crop
            }
        }
    }

    /** Crop centred on a tapped point (fractions of the image size). */
    internal fun cropAround(source: Bitmap, focusX: Float, focusY: Float): Bitmap {
        val cropWidth = max(1, (source.width * 0.7f).roundToInt())
        val cropHeight = max(1, (source.height * 0.4f).roundToInt())
        val left = (focusX * source.width - cropWidth / 2f).roundToInt()
            .coerceIn(0, max(0, source.width - cropWidth))
        val top = (focusY * source.height - cropHeight / 2f).roundToInt()
            .coerceIn(0, max(0, source.height - cropHeight))
        val crop = Bitmap.createBitmap(source, left, top, cropWidth, cropHeight)
        return if (crop.width < 1600) {
            val (scaledW, scaledH) = cappedOcrSize(crop.width, crop.height, 1600)
            val scaled = Bitmap.createScaledBitmap(crop, scaledW, scaledH, true)
            if (scaled !== crop) crop.recycle()
            scaled
        } else {
            crop
        }
    }
}
