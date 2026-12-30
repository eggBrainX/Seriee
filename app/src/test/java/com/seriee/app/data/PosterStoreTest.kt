package com.seriee.app.data

import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterStoreTest {

    @Test
    fun `keeps known image extensions`() {
        assertEquals("jpeg", PosterStore.sanitizeExtension("jpeg"))
        assertEquals("png", PosterStore.sanitizeExtension("PNG"))
        assertEquals("webp", PosterStore.sanitizeExtension(".webp"))
        assertEquals("heic", PosterStore.sanitizeExtension(" heic "))
    }

    @Test
    fun `falls back to jpg for unknown or unsafe extensions`() {
        assertEquals("jpg", PosterStore.sanitizeExtension(null))
        assertEquals("jpg", PosterStore.sanitizeExtension(""))
        assertEquals("jpg", PosterStore.sanitizeExtension("svg+xml"))
        assertEquals("jpg", PosterStore.sanitizeExtension("../../evil"))
        assertEquals("jpg", PosterStore.sanitizeExtension("php"))
    }

    @Test
    fun `downscale ignores unsupported formats and missing files`() {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "poster-test-${System.nanoTime()}").apply { mkdirs() }
        val heic = java.io.File(dir, "a.heic").apply { writeBytes(ByteArray(10)) }
        val missing = java.io.File(dir, "none.jpg")
        assertEquals(false, PosterStore.downscaleInPlace(heic))
        assertEquals(false, PosterStore.downscaleInPlace(missing))
        dir.deleteRecursively()
    }

    // Prune safety (issue #158): the active set is the reference count, so
    // a path shared by several items survives while any of them remains;
    // pending (unsaved-form) and freshly copied files are exempt.
    private val now = 1_000_000_000_000L
    private val old = now - PosterStore.PRUNE_MIN_AGE_MS - 1

    @Test
    fun `prune keeps a poster still referenced by another item`() {
        assertFalse(
            PosterStore.shouldPrune(
                "posters/shared.jpg", setOf("posters/shared.jpg"), emptySet(), old, now
            )
        )
    }

    @Test
    fun `prune keeps a pending unsaved-form poster however old`() {
        assertFalse(
            PosterStore.shouldPrune(
                "posters/pending.jpg", emptySet(), setOf("posters/pending.jpg"), old, now
            )
        )
    }

    @Test
    fun `prune keeps a freshly copied poster`() {
        assertFalse(
            PosterStore.shouldPrune("posters/new.jpg", emptySet(), emptySet(), now - 1_000, now)
        )
        assertFalse(
            PosterStore.shouldPrune(
                "posters/new.jpg", emptySet(), emptySet(),
                now - PosterStore.PRUNE_MIN_AGE_MS + 1, now
            )
        )
    }

    @Test
    fun `prune deletes an old unreferenced poster`() {
        assertTrue(
            PosterStore.shouldPrune("posters/orphan.jpg", emptySet(), emptySet(), old, now)
        )
        assertTrue(
            PosterStore.shouldPrune(
                "posters/orphan.jpg", setOf("posters/other.jpg"), emptySet(), old, now
            )
        )
    }

    @Test
    fun `prune keeps a poster with unknown modification time`() {
        assertFalse(
            PosterStore.shouldPrune("posters/mystery.jpg", emptySet(), emptySet(), 0L, now)
        )
    }

    // Path normalization (#279): a restored reference spelled
    // non-canonically still names the same file and must protect it.
    @Test
    fun `prune keeps a poster referenced by a non-canonical path variant`() {
        val variants = listOf(
            "posters//x.jpg",
            "./posters/x.jpg",
            "posters/./x.jpg",
            "posters/sub/../x.jpg",
            "/posters/x.jpg",
            "posters\\x.jpg",
            "Posters/X.JPG",
            "POSTERS/x.jpg",
            " posters/x.jpg ",
        )
        for (variant in variants) {
            assertFalse(
                "variant $variant must protect posters/x.jpg",
                PosterStore.shouldPrune("posters/x.jpg", setOf(variant), emptySet(), old, now)
            )
        }
        // The on-disk name's own case does not matter either.
        assertFalse(
            PosterStore.shouldPrune(
                "posters/X.JPG", setOf("posters/x.jpg"), emptySet(), old, now
            )
        )
    }

    @Test
    fun `prune keeps a pending poster registered under a path variant`() {
        assertFalse(
            PosterStore.shouldPrune(
                "posters/pending.jpg", emptySet(), setOf("./posters//Pending.JPG"), old, now
            )
        )
    }

    @Test
    fun `traversal and remote references do not protect a poster`() {
        val unprotecting = listOf(
            "posters/../x.jpg",
            "../posters/x.jpg",
            "posters/../../posters/x.jpg",
            "posters/sub/x.jpg",
            "https://example.com/posters/x.jpg",
            "http://example.com/x.jpg",
            "x.jpg",
            "",
        )
        for (reference in unprotecting) {
            assertTrue(
                "reference $reference must not protect posters/x.jpg",
                PosterStore.shouldPrune("posters/x.jpg", setOf(reference), emptySet(), old, now)
            )
        }
    }

    @Test
    fun `prune still deletes a true orphan beside variant references`() {
        assertTrue(
            PosterStore.shouldPrune(
                "posters/orphan.jpg",
                setOf("posters//kept.jpg", "./posters/also-kept.jpg", "https://example.com/a.jpg"),
                emptySet(), old, now
            )
        )
    }

    @Test
    fun `normalizePosterPath canonicalizes variants and rejects escapes`() {
        assertEquals("posters/x.jpg", PosterStore.normalizePosterPath("posters/x.jpg"))
        assertEquals("posters/x.jpg", PosterStore.normalizePosterPath("./posters//./x.jpg"))
        assertEquals("posters/x.jpg", PosterStore.normalizePosterPath("posters/sub/../x.jpg"))
        assertEquals("posters/x.jpg", PosterStore.normalizePosterPath("Posters\\X.JPG"))
        assertNull(PosterStore.normalizePosterPath("posters/../x.jpg"))
        assertNull(PosterStore.normalizePosterPath("../posters/x.jpg"))
        assertNull(PosterStore.normalizePosterPath("posters/sub/x.jpg"))
        assertNull(PosterStore.normalizePosterPath("posters/"))
        assertNull(PosterStore.normalizePosterPath("https://example.com/posters/x.jpg"))
        assertNull(PosterStore.normalizePosterPath(""))
    }

    // --- metadata stripping (#175) ---

    private fun segment(marker: Int, payload: ByteArray): ByteArray {
        val len = payload.size + 2
        return byteArrayOf(0xFF.toByte(), marker.toByte(), (len shr 8).toByte(), len.toByte()) + payload
    }

    /** Minimal EXIF APP1 payload: "Exif\0\0" + TIFF with one orientation entry. */
    private fun exifPayload(orientation: Int, littleEndian: Boolean = true): ByteArray {
        val tiff = ByteArrayOutputStream()
        fun u16(v: Int) {
            if (littleEndian) {
                tiff.write(v and 0xFF); tiff.write((v shr 8) and 0xFF)
            } else {
                tiff.write((v shr 8) and 0xFF); tiff.write(v and 0xFF)
            }
        }
        fun u32(v: Int) {
            if (littleEndian) {
                tiff.write(v and 0xFF); tiff.write((v shr 8) and 0xFF)
                tiff.write((v shr 16) and 0xFF); tiff.write((v shr 24) and 0xFF)
            } else {
                tiff.write((v shr 24) and 0xFF); tiff.write((v shr 16) and 0xFF)
                tiff.write((v shr 8) and 0xFF); tiff.write(v and 0xFF)
            }
        }
        tiff.write(if (littleEndian) "II".toByteArray() else "MM".toByteArray())
        u16(42); u32(8) // magic, IFD0 offset
        u16(1) // entry count
        u16(0x0112); u16(3); u32(1); u16(orientation); u16(0) // tag, SHORT, count, value
        u32(0) // next IFD
        // GPS-ish filler after the IFD, as a real camera file would carry.
        tiff.write("GPS-LAT-LONG-SECRET".toByteArray())
        return "Exif\u0000\u0000".toByteArray(Charsets.US_ASCII) + tiff.toByteArray()
    }

    private fun jpegWithMetadata(orientation: Int = 1, littleEndian: Boolean = true): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) // SOI
        out.write(segment(0xE0, "JFIF\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(9)))
        out.write(segment(0xE1, exifPayload(orientation, littleEndian)))
        out.write(segment(0xE1, "http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta/>".toByteArray(Charsets.US_ASCII)))
        out.write(segment(0xED, "Photoshop 3.0\u0000IPTC-SECRET".toByteArray(Charsets.US_ASCII)))
        out.write(segment(0xFE, "secret comment".toByteArray(Charsets.US_ASCII)))
        out.write(segment(0xDB, ByteArray(65))) // DQT
        out.write(segment(0xC0, ByteArray(15))) // SOF0
        out.write(segment(0xDA, ByteArray(10))) // SOS header
        // Entropy data with a stuffed FF and EOI; must survive verbatim.
        out.write(byteArrayOf(0x00, 0x11, 0xFF.toByte(), 0x00, 0x22, 0xFF.toByte(), 0xD9.toByte()))
        return out.toByteArray()
    }

    private fun ByteArray.containsAscii(s: String): Boolean {
        val needle = s.toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..size - needle.size) {
            for (j in needle.indices) if (this[i + j] != needle[j]) continue@outer
            return true
        }
        return false
    }

    @Test
    fun `jpeg strip removes EXIF XMP IPTC and comments losslessly`() {
        val stripped = PosterStore.stripJpegMetadata(jpegWithMetadata())!!
        assertFalse(stripped.containsAscii("Exif"))
        assertFalse(stripped.containsAscii("GPS-LAT-LONG-SECRET"))
        assertFalse(stripped.containsAscii("xmpmeta"))
        assertFalse(stripped.containsAscii("Photoshop"))
        assertFalse(stripped.containsAscii("secret comment"))
        // Kept segments and scan data survive byte for byte.
        assertTrue(stripped.containsAscii("JFIF"))
        assertEquals(0xFF.toByte(), stripped[stripped.size - 2])
        assertEquals(0xD9.toByte(), stripped[stripped.size - 1])
        // Entropy bytes (incl. the stuffed FF 00) are intact before EOI.
        val tail = stripped.copyOfRange(stripped.size - 7, stripped.size)
        assertTrue(
            tail.contentEquals(
                byteArrayOf(0x00, 0x11, 0xFF.toByte(), 0x00, 0x22, 0xFF.toByte(), 0xD9.toByte())
            )
        )
    }

    @Test
    fun `jpeg strip rejects malformed containers`() {
        assertNull(PosterStore.stripJpegMetadata(ByteArray(0)))
        assertNull(PosterStore.stripJpegMetadata("not a jpeg".toByteArray()))
        val truncated = jpegWithMetadata().copyOf(20) // cuts inside APP1
        assertNull(PosterStore.stripJpegMetadata(truncated))
        val noScan = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        assertNull(PosterStore.stripJpegMetadata(noScan))
    }

    @Test
    fun `jpeg orientation is read from EXIF in both byte orders`() {
        assertEquals(6, PosterStore.jpegExifOrientation(jpegWithMetadata(orientation = 6)))
        assertEquals(3, PosterStore.jpegExifOrientation(jpegWithMetadata(orientation = 3, littleEndian = false)))
        assertEquals(1, PosterStore.jpegExifOrientation(jpegWithMetadata(orientation = 1)))
        assertNull(PosterStore.jpegExifOrientation("not a jpeg".toByteArray()))
    }

    private fun pngChunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val len = data.size
        out.write(byteArrayOf((len shr 24).toByte(), (len shr 16).toByte(), (len shr 8).toByte(), len.toByte()))
        out.write(type.toByteArray(Charsets.US_ASCII))
        out.write(data)
        out.write(ByteArray(4)) // CRC placeholder; stripper copies kept chunks verbatim
        return out.toByteArray()
    }

    @Test
    fun `png strip removes text and EXIF chunks`() {
        val png = byteArrayOf(
            0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
            0x0D, 0x0A, 0x1A, 0x0A
        ) + pngChunk("IHDR", ByteArray(13)) +
            pngChunk("tEXt", "Comment\u0000GPS-SECRET".toByteArray(Charsets.US_ASCII)) +
            pngChunk("eXIf", "GPS-SECRET".toByteArray(Charsets.US_ASCII)) +
            pngChunk("iTXt", "XML:com.adobe.xmp\u0000".toByteArray(Charsets.US_ASCII)) +
            pngChunk("IDAT", ByteArray(8)) +
            pngChunk("IEND", ByteArray(0))
        val stripped = PosterStore.stripPngMetadata(png)!!
        assertFalse(stripped.containsAscii("GPS-SECRET"))
        assertFalse(stripped.containsAscii("tEXt"))
        assertTrue(stripped.containsAscii("IHDR"))
        assertTrue(stripped.containsAscii("IDAT"))
        assertTrue(stripped.containsAscii("IEND"))
        assertNull(PosterStore.stripPngMetadata("not a png".toByteArray()))
        assertNull(PosterStore.stripPngMetadata(png.copyOf(png.size - 5)))
    }

    private fun webpChunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(type.toByteArray(Charsets.US_ASCII))
        val len = data.size
        out.write(
            byteArrayOf(
                (len and 0xFF).toByte(), ((len shr 8) and 0xFF).toByte(),
                ((len shr 16) and 0xFF).toByte(), ((len shr 24) and 0xFF).toByte()
            )
        )
        out.write(data)
        if (len % 2 == 1) out.write(0)
        return out.toByteArray()
    }

    @Test
    fun `webp strip removes EXIF and XMP chunks and clears VP8X flags`() {
        val vp8xData = ByteArray(10).apply { this[0] = 0x2C } // ICC | EXIF | XMP flags
        val body = "WEBP".toByteArray(Charsets.US_ASCII) +
            webpChunk("VP8X", vp8xData) +
            webpChunk("EXIF", "GPS-SECRET!".toByteArray(Charsets.US_ASCII)) + // odd size
            webpChunk("XMP ", "<x:xmpmeta/>".toByteArray(Charsets.US_ASCII)) +
            webpChunk("VP8 ", ByteArray(6))
        val riffSize = body.size
        val webp = "RIFF".toByteArray(Charsets.US_ASCII) + byteArrayOf(
            (riffSize and 0xFF).toByte(), ((riffSize shr 8) and 0xFF).toByte(),
            ((riffSize shr 16) and 0xFF).toByte(), ((riffSize shr 24) and 0xFF).toByte()
        ) + body
        val stripped = PosterStore.stripWebpMetadata(webp)!!
        assertFalse(stripped.containsAscii("GPS-SECRET"))
        assertFalse(stripped.containsAscii("xmpmeta"))
        assertTrue(stripped.containsAscii("VP8X"))
        assertTrue(stripped.containsAscii("VP8 "))
        // VP8X flags: ICC/EXIF/XMP all cleared (hunt9 L8). Flags byte
        // is the first VP8X data byte: RIFF(12) + header(8) = offset 20.
        assertEquals(0x00, stripped[20].toInt() and 0xFF)
        // RIFF size matches the new file size.
        val declared = (stripped[4].toInt() and 0xFF) or ((stripped[5].toInt() and 0xFF) shl 8) or
            ((stripped[6].toInt() and 0xFF) shl 16) or ((stripped[7].toInt() and 0xFF) shl 24)
        assertEquals(stripped.size - 8, declared)
        assertNull(PosterStore.stripWebpMetadata("not a webp".toByteArray()))
    }

    @Test
    fun `sanitize strips a small jpeg in place and refuses garbage`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "poster-test-${System.nanoTime()}").apply { mkdirs() }
        try {
            val jpg = File(dir, "a.jpg").apply { writeBytes(jpegWithMetadata()) }
            assertTrue(PosterStore.sanitizeInPlace(jpg))
            assertFalse(jpg.readBytes().containsAscii("GPS-LAT-LONG-SECRET"))
            assertTrue(jpg.readBytes().containsAscii("JFIF"))

            val garbage = File(dir, "b.jpg").apply { writeBytes("not a jpeg".toByteArray()) }
            assertFalse(PosterStore.sanitizeInPlace(garbage))

            // Undecodable heic cannot be converted, so import must refuse it
            // rather than store its metadata.
            val heic = File(dir, "c.heic").apply { writeBytes(ByteArray(64)) }
            assertNull(PosterStore.normalizePoster(heic))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `downscale pass marks done only when it completes`() {
        var marked = false
        assertTrue(PosterStore.runDownscaleOnce(pass = { 3 }, markDone = { marked = true }))
        assertTrue(marked)

        marked = false
        assertFalse(
            PosterStore.runDownscaleOnce(
                pass = { throw IllegalStateException("disk gone") },
                markDone = { marked = true }
            )
        )
        assertFalse(marked)
    }

    @Test
    fun `bounded copy refuses oversized posters`() {
        val source = ByteArray(1000) { 7 }
        val okOut = java.io.ByteArrayOutputStream()
        assertTrue(PosterStore.copyBounded(source.inputStream(), okOut, 1000))
        assertEquals(1000, okOut.size())

        val cappedOut = java.io.ByteArrayOutputStream()
        assertFalse(PosterStore.copyBounded(source.inputStream(), cappedOut, 999))
        assertTrue(cappedOut.size() <= 999)
    }
}
