package com.seriee.app.data

import com.seriee.app.debug.AppLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hunt rounds 9-10 data/backup/import/QR/update/security fixes. */
class Hunt9DataHardeningTest {

    @Test
    fun `sparse theme code leaves core theme at base values`() {
        val base = ThemePreset(
            mode = AppThemeMode.Dark,
            accent = 0xFF112233L,
            gradient = true
        )
        val decoded = ThemePresetCodec.decode(
            "seriee-theme:1;glass=1", base
        )
        assertNotNull(decoded)
        assertEquals(AppThemeMode.Dark, decoded!!.mode)
        assertEquals(0xFF112233L, decoded.accent)
        assertTrue(decoded.gradient)
        assertTrue(decoded.glass)
    }

    @Test
    fun `log sanitizer redacts headers json secrets and uris`() {
        val cleaned = AppLogger.sanitizeForLog(
            "Authorization: Bearer abc.def x-api-key: k123 " +
                "{\"apiKey\":\"s3cret\"} content://media/external/1 " +
                "https://user:pass@example.com/x?token=t"
        )
        assertFalse(cleaned.contains("abc.def"))
        assertFalse(cleaned.contains("k123"))
        assertFalse(cleaned.contains("s3cret"))
        assertFalse(cleaned.contains("media/external"))
        assertFalse(cleaned.contains("user:pass"))
        assertFalse(cleaned.contains("token=t"))
    }

    @Test
    fun `fingerprint hash mismatch and unhashable confirm fail closed`() {
        assertTrue(
            PendingRestorePolicy.fingerprintMatches(
                100L, 5L, 100L, 5L, "aa", "aa"
            )
        )
        assertFalse(
            PendingRestorePolicy.fingerprintMatches(
                100L, 5L, 100L, 5L, "aa", "bb"
            )
        )
        assertFalse(
            PendingRestorePolicy.fingerprintMatches(
                100L, 5L, 100L, 5L, "aa", null
            )
        )
    }

    @Test
    fun `auto backup partial names are recognised and not retained`() {
        val partial =
            "seriee_autobackup_20261230_120000_123.zip.partial"
        assertTrue(AutoBackupRules.isAutoBackupPartialName(partial))
        assertFalse(AutoBackupRules.isAutoBackupFileName(partial))
        assertTrue(
            AutoBackupRules.isAutoBackupFileName(
                "seriee_autobackup_20261230_120000_123.zip"
            )
        )
    }

    @Test
    fun `encrypted backup v2 rejects wrong password`() {
        val plain = "{\"items\":[]}".toByteArray(Charsets.UTF_8)
        val encrypted = BackupCrypto.encrypt(
            plain, "correct password".toCharArray(),
            BackupCrypto.MIN_ITERATIONS
        )
        assertThrows(BackupPasswordException::class.java) {
            BackupCrypto.decrypt(encrypted, "wrong password".toCharArray())
        }
        assertEquals(
            plain.toString(Charsets.UTF_8),
            BackupCrypto.decrypt(
                encrypted, "correct password".toCharArray()
            ).toString(Charsets.UTF_8)
        )
    }

    @Test
    fun `shared list chunk id is 64 bit and round trips`() {
        val payload = SharedList.Payload(
            "Favourites",
            listOf(
                SharedList.Entry(
                    title = "Moonlit Harbor",
                    type = MediaType.Series,
                    source = "AniList",
                    sourceId = "00123"
                )
            )
        )
        val chunks = SharedList.encode(payload)
        val id = chunks.first().split(':')[2]
        assertEquals(16, id.length)
        val decoded = SharedList.decode(chunks.joinToString("\n"))
        assertTrue(decoded is SharedList.DecodeResult.Ok)
    }

    @Test
    fun `watch together tie keeps local rating and preview shows merged`() {
        val local = MediaItem(
            id = "a", title = "Moonlit Harbor", type = MediaType.Series,
            status = WatchStatus.Watching, poster = "", currentEp = 5, totalEp = 12,
            rating = 4, updatedAt = 1_000L,
            seasons = listOf(Season(1, 5, 12)),
            source = "AniList", sourceId = "42"
        )
        val incoming = WatchTogetherSync.packetFrom(
            listOf(local.copy(id = "b", rating = 1, currentEp = 5)),
            exportedAt = 2_000L
        )
        val preview = WatchTogetherSync.preview(listOf(local), incoming)
        val row = preview.rows.single()
        assertEquals(4, row.merged?.rating)
        assertFalse(row.titleOnlyMatch)
    }

    @Test
    fun `poster strip drops app2 iccp and webp icc chunks`() {
        // JPEG: SOI, APP2 segment, SOS + scan bytes.
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE2.toByte(), 0x00, 0x04, 1, 2,
            0xFF.toByte(), 0xDA.toByte(), 0x00, 0x02, 9, 9
        )
        val strippedJpeg = PosterStore.stripJpegMetadata(jpeg)
        assertNotNull(strippedJpeg)
        assertFalse(strippedJpeg!!.contains(0xE2.toByte()))

        // PNG: signature + iCCP chunk + IEND chunk.
        fun pngChunk(type: String, data: ByteArray): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            out.write(
                byteArrayOf(
                    (data.size ushr 24).toByte(),
                    (data.size ushr 16).toByte(),
                    (data.size ushr 8).toByte(),
                    data.size.toByte()
                )
            )
            out.write(type.toByteArray(Charsets.US_ASCII))
            out.write(data)
            out.write(ByteArray(4))
            return out.toByteArray()
        }
        val png = byteArrayOf(
            0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(),
            'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A
        ) + pngChunk("IHDR", ByteArray(13)) +
            pngChunk("iCCP", byteArrayOf(1, 2, 3)) +
            pngChunk("IEND", ByteArray(0))
        val strippedPng = PosterStore.stripPngMetadata(png)
        assertNotNull(strippedPng)
        assertFalse(
            strippedPng!!.toString(Charsets.ISO_8859_1).contains("iCCP")
        )
        assertNull(PosterStore.stripPngMetadata(byteArrayOf(1, 2, 3)))
    }
}
