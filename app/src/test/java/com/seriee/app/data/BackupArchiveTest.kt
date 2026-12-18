package com.seriee.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupArchiveTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private data class Fixture(val filesDir: File, val stagingDir: File)

    private fun fixture(): Fixture {
        val root = temporaryFolder.newFolder()
        val filesDir = File(root, "files").apply { mkdirs() }
        return Fixture(filesDir, File(root, "staging"))
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            entries.forEach { (name, data) ->
                out.putNextEntry(ZipEntry(name))
                out.write(data)
                out.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    /** Produces a raw DEFLATE stream that expands to [totalSize] without holding it in memory. */
    private fun deflatedRepeating(value: Byte, totalSize: Long): ByteArray {
        val compressed = ByteArrayOutputStream()
        val deflater = java.util.zip.Deflater(java.util.zip.Deflater.BEST_COMPRESSION, true)
        val out = java.util.zip.DeflaterOutputStream(compressed, deflater)
        val chunk = ByteArray(64 * 1024) { value }
        var remaining = totalSize
        while (remaining > 0L) {
            val n = minOf(chunk.size.toLong(), remaining).toInt()
            out.write(chunk, 0, n)
            remaining -= n
        }
        out.finish()
        out.close()
        deflater.end()
        return compressed.toByteArray()
    }

    /** Real DEFLATE-compressed entries (not raw stored ZIP) for zip-bomb coverage. */
    private fun deflateZip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            out.setMethod(java.util.zip.Deflater.DEFLATED)
            entries.forEach { (name, data) ->
                out.putNextEntry(ZipEntry(name))
                out.write(data)
                out.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun stage(
        fixture: Fixture,
        archive: ByteArray,
        limits: BackupArchiveLimits = BackupArchiveLimits()
    ): StagedBackup = stageBackupArchive(
        ByteArrayInputStream(archive), fixture.filesDir, fixture.stagingDir, limits
    )

    private fun validBackup(vararg extra: Pair<String, ByteArray>): ByteArray = zip(
        "backup.json" to """{"version":4,"items":[]}""".toByteArray(),
        *extra
    )

    @Test
    fun `archive is fully staged before any app file is written`() {
        val f = fixture()
        val staged = stage(
            f,
            validBackup(
                "theme_extras.json" to "{}".toByteArray(),
                "files/posters/p1.jpg" to "poster".toByteArray(),
                "files/theme/bg.jpg" to "background".toByteArray()
            )
        )

        assertFalse(File(f.filesDir, "posters/p1.jpg").exists())
        assertFalse(File(f.filesDir, "theme/bg.jpg").exists())
        assertEquals(2, f.stagingDir.listFiles()?.size)

        // Replace commits every bundled file, theme included.
        staged.commitFiles(replace = true)
        assertEquals("poster", File(f.filesDir, "posters/p1.jpg").readText())
        assertEquals("background", File(f.filesDir, "theme/bg.jpg").readText())
        assertTrue(staged.isCommitted)
        staged.discard()
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `merge commit keeps local theme files and commits posters`() {
        val f = fixture()
        val theme = File(f.filesDir, "theme").apply { mkdirs() }
        File(theme, "bg.jpg").writeText("local background")
        val staged = stage(
            f,
            validBackup(
                "files/posters/p1.jpg" to "poster".toByteArray(),
                "files/theme/bg.jpg" to "backup background".toByteArray()
            )
        )
        staged.commitFiles(replace = false)
        assertEquals("poster", File(f.filesDir, "posters/p1.jpg").readText())
        assertEquals("local background", File(theme, "bg.jpg").readText())
        staged.discard()
    }

    @Test
    fun `invalid late entry leaves previously staged files and originals untouched`() {
        val f = fixture()
        val posters = File(f.filesDir, "posters").apply { mkdirs() }
        val original = File(posters, "p1.jpg").apply { writeText("original") }
        val archive = zip(
            "backup.json" to """{"version":4,"items":[]}""".toByteArray(),
            "files/posters/p1.jpg" to "replacement".toByteArray(),
            "notes.txt" to "x".repeat(200).toByteArray()
        )
        val limits = BackupArchiveLimits(maxUnknownEntryBytes = 100)

        try {
            stage(f, archive, limits)
            fail("Expected the oversized unknown entry to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertEquals("original", original.readText())
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `global budget counts unknown entries`() {
        val f = fixture()
        val archive = zip(
            "backup.json" to "{}".toByteArray(),
            "a.bin" to "x".repeat(40).toByteArray(),
            "b.bin" to "x".repeat(40).toByteArray(),
            "c.bin" to "x".repeat(40).toByteArray()
        )

        try {
            stage(f, archive, BackupArchiveLimits(maxTotalBytes = 100))
            fail("Expected the aggregate decompressed budget to be enforced")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `default total cap is poster-library shaped`() {
        assertEquals(200L * 1024 * 1024, BackupArchiveLimits().maxTotalBytes)
    }

    @Test
    fun `staging refuses to eat into the free-space headroom`() {
        val f = fixture()
        val archive = validBackup("files/posters/p1.jpg" to "poster".toByteArray())

        try {
            stageBackupArchive(
                ByteArrayInputStream(archive), f.filesDir, f.stagingDir,
                availableBytes = { 0L }
            )
            fail("Expected staging to refuse when no free space remains")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
        assertFalse(File(f.filesDir, "posters/p1.jpg").exists())
    }

    @Test
    fun `free space is rechecked while staging a file`() {
        val f = fixture()
        val archive = validBackup("files/posters/p1.jpg" to "poster".toByteArray())
        // Entry sizes are unknown while streaming (data descriptor), so the
        // pre-write check passes; free space then drops below the headroom
        // as bytes land, which the in-copy re-check must catch.
        var calls = 0
        val shrinkingFreeSpace = {
            calls++
            if (calls == 1) MIN_FREE_BYTES_AFTER_STAGING + 3L
            else MIN_FREE_BYTES_AFTER_STAGING - 1L
        }

        try {
            stageBackupArchive(
                ByteArrayInputStream(archive), f.filesDir, f.stagingDir,
                availableBytes = shrinkingFreeSpace
            )
            fail("Expected staging to abort when free space drops below the headroom")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
        assertFalse(File(f.filesDir, "posters/p1.jpg").exists())
    }

    @Test
    fun `oversized unknown entry is rejected even when the global budget allows it`() {
        val f = fixture()
        val archive = validBackup("bad.bin" to "x".repeat(200).toByteArray())

        try {
            stage(f, archive, BackupArchiveLimits(maxUnknownEntryBytes = 100))
            fail("Expected the per-entry limit to be enforced")
        } catch (_: BackupArchiveException) {
            // expected
        }
    }

    @Test
    fun `duplicate json entries are rejected`() {
        val f = fixture()
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), "{}".toByteArray()),
                RawEntry(THEME_EXTRAS_ENTRY_NAME.toByteArray(), "{}".toByteArray()),
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), "{}".toByteArray())
            )
        )

        try {
            stage(f, archive)
            fail("Expected duplicate backup.json to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
    }

    @Test
    fun `duplicate destinations are rejected`() {
        val f = fixture()
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), "{}".toByteArray()),
                RawEntry("files/posters/p1.jpg".toByteArray(), "first".toByteArray()),
                RawEntry("files/posters/p1.jpg".toByteArray(), "second".toByteArray())
            )
        )

        try {
            stage(f, archive)
            fail("Expected duplicate destinations to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
    }

    @Test
    fun `entry count is capped independently of byte limits`() {
        val f = fixture()
        val archive = zip(
            "backup.json" to "{}".toByteArray(),
            "a.bin" to ByteArray(0),
            "b.bin" to ByteArray(0)
        )

        try {
            stage(f, archive, BackupArchiveLimits(maxEntries = 2))
            fail("Expected the entry-count cap to be enforced")
        } catch (_: BackupArchiveException) {
            // expected
        }
    }

    @Test
    fun `backslash entry names are rejected`() {
        val f = fixture()
        val archive = validBackup("files\\posters\\p1.jpg" to "x".toByteArray())

        try {
            stage(f, archive)
            fail("Expected backslash entry names to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
    }

    @Test
    fun `traversal entry is never written outside its directory`() {
        val f = fixture()
        val outside = File(f.filesDir.parentFile, "files-escape")
        val staged = stage(f, validBackup("files/../files-escape/probe" to "x".toByteArray()))

        staged.commitFiles()
        assertFalse(outside.exists())
        staged.discard()
    }

    @Test
    fun `failed commit rolls back files already moved`() {
        val f = fixture()
        val theme = File(f.filesDir, "theme").apply { mkdirs() }
        // A directory at the second destination makes that move fail.
        File(theme, "bg.jpg").mkdirs()
        val staged = stage(
            f,
            validBackup(
                "files/posters/p1.jpg" to "poster".toByteArray(),
                "files/theme/bg.jpg" to "background".toByteArray()
            )
        )

        try {
            staged.commitFiles(replace = true)
            fail("Expected the second destination to fail validation")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(File(f.filesDir, "posters/p1.jpg").exists())
        assertFalse(staged.isCommitted)
        staged.discard()
    }

    @Test
    fun `rollback restores originals overwritten by a committed restore`() {
        val f = fixture()
        val posters = File(f.filesDir, "posters").apply { mkdirs() }
        val original = File(posters, "p1.jpg").apply { writeText("original") }
        val staged = stage(f, validBackup("files/posters/p1.jpg" to "restored".toByteArray()))

        staged.commitFiles()
        assertEquals("restored", original.readText())
        staged.rollbackFiles()
        assertEquals("original", original.readText())
        staged.discard()
    }

    @Test
    fun `interrupted commit is rolled back from the journal`() {
        // Issue #296: process death after commitFiles but before the data
        // commit/discard. The next restore recovers from the journal.
        val f = fixture()
        val posters = File(f.filesDir, "posters").apply { mkdirs() }
        File(posters, "p1.jpg").writeText("original")
        val staged = stage(
            f,
            validBackup(
                "files/posters/p1.jpg" to "restored".toByteArray(),
                "files/posters/p2.jpg" to "new".toByteArray()
            )
        )
        staged.commitFiles()
        assertEquals("restored", File(posters, "p1.jpg").readText())
        assertTrue(File(posters, "p2.jpg").exists())
        // Simulate death: no discard, no data-committed marker.
        assertTrue(recoverInterruptedRestore(f.filesDir, f.stagingDir))
        assertEquals("original", File(posters, "p1.jpg").readText())
        assertFalse(File(posters, "p2.jpg").exists())
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `recovery keeps committed files when the data commit landed`() {
        val f = fixture()
        val posters = File(f.filesDir, "posters").apply { mkdirs() }
        File(posters, "p1.jpg").writeText("original")
        val staged = stage(f, validBackup("files/posters/p1.jpg" to "restored".toByteArray()))
        staged.commitFiles()
        staged.markDataCommitted()
        assertTrue(recoverInterruptedRestore(f.filesDir, f.stagingDir))
        assertEquals("restored", File(posters, "p1.jpg").readText())
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `recovery without a journal is a no-op`() {
        val f = fixture()
        f.stagingDir.mkdirs()
        assertFalse(recoverInterruptedRestore(f.filesDir, f.stagingDir))
        assertTrue(f.stagingDir.exists())
    }

    @Test
    fun `failed rollback preserves staging with the original`() {
        // Issue #296: rollback used to clear its bookkeeping even on
        // failure, and discard then deleted the unrestored original.
        val f = fixture()
        val posters = File(f.filesDir, "posters").apply { mkdirs() }
        File(posters, "p1.jpg").writeText("original")
        val staged = stage(f, validBackup("files/posters/p1.jpg" to "restored".toByteArray()))
        staged.commitFiles()
        // Replace the restored file with a non-empty directory so the
        // rollback delete fails.
        val destination = File(posters, "p1.jpg")
        destination.delete()
        destination.mkdirs()
        File(destination, "child").writeText("x")
        try {
            staged.rollbackFiles()
            fail("Expected rollback to fail")
        } catch (_: BackupArchiveException) {
            // expected
        }
        staged.discard()
        assertTrue(f.stagingDir.exists())
        assertEquals("original", File(f.stagingDir, "original_0").readText())
    }

    @Test
    fun `declared oversized entry is rejected before streaming`() {
        val f = fixture()
        val archive = validBackup("files/posters/p1.jpg" to "x".repeat(200).toByteArray())

        try {
            stage(f, archive, BackupArchiveLimits(maxRestoredFileBytes = 100))
            fail("Expected the declared size to be checked")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(File(f.filesDir, "posters/p1.jpg").exists())
    }

    @Test
    fun `unsafe files entry decompressed bytes count towards global budget`() {
        val f = fixture()
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), """{"version":4,"items":[]}""".toByteArray()),
                RawEntry("files/../escape.bin".toByteArray(), "x".repeat(200).toByteArray())
            )
        )

        try {
            stage(f, archive, BackupArchiveLimits(maxTotalBytes = 100))
            fail("Expected unsafe entry bytes to count towards the global budget")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `oversized unsafe files entry is rejected`() {
        val f = fixture()
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), """{"version":4,"items":[]}""".toByteArray()),
                RawEntry("files/../escape.bin".toByteArray(), "x".repeat(200).toByteArray())
            )
        )

        try {
            stage(f, archive, BackupArchiveLimits(maxUnknownEntryBytes = 100))
            fail("Expected oversized unsafe entry to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(File(f.filesDir.parentFile, "escape.bin").exists())
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `nul in raw zip header entry name is rejected`() {
        val f = fixture()
        val nameBytes = byteArrayOf(0x66, 0x69, 0x6c, 0x65, 0x73, 0x2f, 0x70, 0x6f, 0x73, 0x74, 0x65, 0x72, 0x73, 0x2f, 0x00, 0x70, 0x31, 0x2e, 0x6a, 0x70, 0x67)
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), """{"version":4,"items":[]}""".toByteArray()),
                RawEntry(nameBytes, "x".toByteArray())
            )
        )

        try {
            stage(f, archive)
            fail("Expected NUL in entry name to be rejected")
        } catch (_: BackupArchiveException) {
            // rejected by backup validation; never restored
        } catch (_: java.util.zip.ZipException) {
            // rejected by the ZIP layer; never restored
        }
        assertFalse(File(f.filesDir, "posters/p1.jpg").exists())
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `duplicate theme_extras json entries are rejected`() {
        val f = fixture()
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), """{"version":4,"items":[]}""".toByteArray()),
                RawEntry(THEME_EXTRAS_ENTRY_NAME.toByteArray(), "{}".toByteArray()),
                RawEntry(THEME_EXTRAS_ENTRY_NAME.toByteArray(), "{}".toByteArray())
            )
        )

        try {
            stage(f, archive)
            fail("Expected duplicate theme_extras.json to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `duplicate directory entries are rejected`() {
        val f = fixture()
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), """{"version":4,"items":[]}""".toByteArray()),
                RawEntry("files/posters/".toByteArray(), ByteArray(0), directory = true),
                RawEntry("files/posters/.".toByteArray(), ByteArray(0), directory = true)
            )
        )

        try {
            stage(f, archive)
            fail("Expected duplicate directory entries to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `duplicate normalized destinations are rejected`() {
        val f = fixture()
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), """{"version":4,"items":[]}""".toByteArray()),
                RawEntry("files/posters/p1.jpg".toByteArray(), "first".toByteArray()),
                RawEntry("files/posters/P1.jpg".toByteArray(), "second".toByteArray())
            )
        )

        try {
            stage(f, archive)
            fail("Expected duplicate normalized destinations to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(File(f.filesDir, "posters/p1.jpg").exists())
        assertFalse(File(f.filesDir, "posters/P1.jpg").exists())
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `raw deflate bomb beyond global budget with mismatched declared size`() {
        val f = fixture()
        val limits = BackupArchiveLimits()
        val totalUncompressed = limits.maxTotalBytes + 1L
        val compressed = deflatedRepeating('x'.code.toByte(), totalUncompressed)
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), """{"version":4,"items":[]}""".toByteArray()),
                RawEntry(
                    "bomb.bin".toByteArray(),
                    ByteArray(0),
                    method = 8,
                    compressedData = compressed,
                    declaredUncompressedSize = 1L,
                    declaredCompressedSize = compressed.size.toLong()
                )
            )
        )

        try {
            stage(f, archive, limits)
            fail("Expected raw DEFLATE bomb to exceed global budget")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `real deflate bomb is rejected by decompressed limits`() {
        val f = fixture()
        val archive = deflateZip(
            BACKUP_ENTRY_NAME to """{"version":4,"items":[]}""".toByteArray(),
            "bomb.bin" to "x".repeat(1_000_000).toByteArray()
        )

        try {
            stage(
                f, archive,
                BackupArchiveLimits(maxUnknownEntryBytes = 100_000, maxTotalBytes = 200_000)
            )
            fail("Expected a deflate bomb to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `plain json backup has no staged files`() {
        val staged = StagedBackup.plain("{}")
        staged.commitFiles()
        staged.discard()
        assertNotNull(staged.backupJson)
        assertEquals("{}", staged.backupJson)
        assertNull(staged.themePresetCode)
        assertFalse(staged.isCommitted)
    }

    @Test
    fun `theme preset entry is staged and decodes to the exported theme`() {
        val f = fixture()
        val code = ThemePresetCodec.encode(
            ThemePreset(
                mode = AppThemeMode.Dark,
                style = AppThemeStyle.Cyber,
                reduceTransparency = true,
                neoTone = "Pink",
                metroAccent = "Crimson",
                cyberAccent = "Magenta"
            )
        )
        val staged = stage(
            f,
            validBackup(
                THEME_EXTRAS_ENTRY_NAME to "{}".toByteArray(),
                THEME_PRESET_ENTRY_NAME to code.toByteArray()
            )
        )

        assertEquals(code, staged.themePresetCode)
        val preset = ThemePresetCodec.decode(staged.themePresetCode)
        assertNotNull(preset)
        assertEquals(AppThemeMode.Dark, preset!!.mode)
        assertEquals(AppThemeStyle.Cyber, preset.style)
        assertTrue(preset.reduceTransparency)
        assertEquals("Pink", preset.neoTone)
        assertEquals("Crimson", preset.metroAccent)
        assertEquals("Magenta", preset.cyberAccent)
        staged.discard()
    }

    @Test
    fun `backup without a theme preset entry stages a null theme`() {
        // Backups written before theme_preset.txt existed (and plain .json
        // backups) must keep restoring, just without changing the theme.
        val f = fixture()
        val staged = stage(f, validBackup(THEME_EXTRAS_ENTRY_NAME to "{}".toByteArray()))

        assertNull(staged.themePresetCode)
        staged.discard()
    }

    @Test
    fun `duplicate theme preset entries are rejected`() {
        val f = fixture()
        val archive = rawZip(
            listOf(
                RawEntry(BACKUP_ENTRY_NAME.toByteArray(), """{"version":4,"items":[]}""".toByteArray()),
                RawEntry(THEME_PRESET_ENTRY_NAME.toByteArray(), "seriee-theme:1".toByteArray()),
                RawEntry(THEME_PRESET_ENTRY_NAME.toByteArray(), "seriee-theme:1".toByteArray())
            )
        )

        try {
            stage(f, archive)
            fail("Expected duplicate theme_preset.txt to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `oversized theme preset entry is rejected`() {
        val f = fixture()
        val archive = validBackup(
            THEME_PRESET_ENTRY_NAME to "seriee-theme:1;mode=Dark".toByteArray()
        )

        try {
            stage(f, archive, BackupArchiveLimits(maxThemePresetBytes = 8))
            fail("Expected oversized theme_preset.txt to be rejected")
        } catch (_: BackupArchiveException) {
            // expected
        }
        assertFalse(f.stagingDir.exists())
    }


    @Test
    fun `preview scan enforces restore caps and duplicate backup json`() {
        val json = """{"version":4,"items":[]}"""
        // Happy path: skipped bundled entries are counted, not staged.
        assertEquals(
            json,
            readBackupJsonForPreview(
                ByteArrayInputStream(
                    validBackup("files/posters/p1.jpg" to ByteArray(64))
                )
            )
        )
        fun previewFails(archive: ByteArray, limits: BackupArchiveLimits) {
            try {
                readBackupJsonForPreview(ByteArrayInputStream(archive), limits)
                fail("Expected preview scan to reject the archive")
            } catch (_: BackupArchiveException) {
                // expected
            }
        }
        // Duplicate backup.json after the first copy: restore rejects it,
        // so the preview must too instead of stopping at the first.
        previewFails(
            rawZip(
                listOf(
                    RawEntry(BACKUP_ENTRY_NAME.toByteArray(), json.toByteArray()),
                    RawEntry(BACKUP_ENTRY_NAME.toByteArray(), json.toByteArray())
                )
            ),
            BackupArchiveLimits()
        )
        // Entry-count cap.
        previewFails(
            validBackup("a.bin" to ByteArray(0), "b.bin" to ByteArray(0)),
            BackupArchiveLimits(maxEntries = 2)
        )
        // Per-entry cap on a skipped unknown entry.
        previewFails(
            validBackup("big.bin" to ByteArray(101)),
            BackupArchiveLimits(maxUnknownEntryBytes = 100)
        )
        // Total decompressed budget across skipped entries.
        previewFails(
            validBackup(
                "files/posters/a.jpg" to ByteArray(60),
                "files/posters/b.jpg" to ByteArray(60)
            ),
            BackupArchiveLimits(maxTotalBytes = 100)
        )
        // Missing backup.json.
        previewFails(
            zip("files/posters/a.jpg" to ByteArray(1)),
            BackupArchiveLimits()
        )
    }

    @Test
    fun `replace commit quarantines stale local files merge keeps them`() {
        val f = fixture()
        val posters = File(f.filesDir, "posters").apply { mkdirs() }
        val theme = File(f.filesDir, "theme").apply { mkdirs() }
        File(posters, "stale.jpg").writeText("stale poster")
        File(theme, "old-bg.png").writeText("stale theme")
        File(posters, "p1.jpg").writeText("original")

        val staged = stage(
            f, validBackup("files/posters/p1.jpg" to "restored".toByteArray())
        )
        staged.commitFiles(replace = true)
        assertEquals("restored", File(posters, "p1.jpg").readText())
        assertFalse(File(posters, "stale.jpg").exists())
        assertFalse(File(theme, "old-bg.png").exists())
        // Rollback puts every quarantined/overwritten file back.
        staged.rollbackFiles()
        assertEquals("original", File(posters, "p1.jpg").readText())
        assertEquals("stale poster", File(posters, "stale.jpg").readText())
        assertEquals("stale theme", File(theme, "old-bg.png").readText())
        staged.discard()

        // Merge mode leaves local files alone.
        val merged = stage(
            f, validBackup("files/posters/p1.jpg" to "restored".toByteArray())
        )
        merged.commitFiles(replace = false)
        assertTrue(File(posters, "stale.jpg").exists())
        assertTrue(File(theme, "old-bg.png").exists())
        merged.discard()
    }

    @Test
    fun `plain replace quarantines all local poster and theme files`() {
        val f = fixture()
        val posters = File(f.filesDir, "posters").apply { mkdirs() }
        File(posters, "stale.jpg").writeText("stale")
        val staged = StagedBackup.plainForReplace("{}", f.stagingDir, f.filesDir)
        staged.commitFiles(replace = true)
        assertFalse(File(posters, "stale.jpg").exists())
        staged.markDataCommitted()
        staged.discard()
        assertFalse(f.stagingDir.exists())
        assertFalse(File(posters, "stale.jpg").exists())
    }

    @Test
    fun `stale journal long after commit does not delete current files`() {
        val f = fixture()
        val posters = File(f.filesDir, "posters").apply { mkdirs() }
        File(posters, "p1.jpg").writeText("original")
        val staged = stage(
            f, validBackup("files/posters/p1.jpg" to "restored".toByteArray())
        )
        staged.commitFiles()
        // The restore landed but the marker/discard were lost; weeks
        // later the user has been living with the restored file.
        val journal = File(f.stagingDir, COMMIT_JOURNAL_NAME)
        val longAgo = System.currentTimeMillis() - MAX_RESTORE_JOURNAL_AGE_MS - 1
        assertTrue(journal.setLastModified(longAgo))
        assertTrue(recoverInterruptedRestore(f.filesDir, f.stagingDir))
        assertEquals("restored", File(posters, "p1.jpg").readText())
        assertFalse(f.stagingDir.exists())
    }

    @Test
    fun `bundled file name cap is 255 bytes`() {
        val f = fixture()
        assertTrue(isSafeBackupFileName("a".repeat(251) + ".jpg"))
        assertFalse(isSafeBackupFileName("a".repeat(252) + ".jpg"))
        assertNotNull(
            resolveBackupDestination(
                f.filesDir, "files/posters/" + "a".repeat(251) + ".jpg"
            )
        )
        assertNull(
            resolveBackupDestination(
                f.filesDir, "files/posters/" + "a".repeat(252) + ".jpg"
            )
        )
    }

    @Test
    fun `settings snapshot round-trips and ignores malformed fields`() {
        val snapshot = BackupSettingsSnapshot(
            automationMasterEnabled = true,
            automationRules = "RuleA,RuleB",
            dataSaver = true,
            collectionView = false,
            posterLanguage = "English"
        )
        assertEquals(snapshot, BackupSettingsSnapshot.decode(snapshot.encode()))
        assertEquals(
            BackupSettingsSnapshot(),
            BackupSettingsSnapshot.decode(null)
        )
        assertEquals(
            BackupSettingsSnapshot(dataSaver = true),
            BackupSettingsSnapshot.decode(
                "dataSaver=1;unknown=x;posterLanguage=bad name!;automationMaster=yes"
            )
        )
    }

    private data class RawEntry(
        val nameBytes: ByteArray,
        val data: ByteArray = ByteArray(0),
        val directory: Boolean = false,
        val method: Int = 0,
        val compressedData: ByteArray? = null,
        val declaredUncompressedSize: Long? = null,
        val declaredCompressedSize: Long? = null
    )

    /** Builds a raw ZIP without ZipOutputStream's duplicate-name and name validation. */
    private fun rawZip(entries: List<RawEntry>): ByteArray {
        fun intLE(value: Int): ByteArray = byteArrayOf(
            (value and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte(),
            ((value ushr 16) and 0xFF).toByte(),
            ((value ushr 24) and 0xFF).toByte()
        )
        fun shortLE(value: Int): ByteArray = byteArrayOf(
            (value and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte()
        )

        val local = ByteArrayOutputStream()
        val central = ByteArrayOutputStream()
        for (entry in entries) {
            val crc = java.util.zip.CRC32().apply { update(entry.data) }.value.toInt()
            val localOffset = local.size()
            val method = entry.method
            val outputData = entry.compressedData ?: entry.data
            val uncompressedSize = (entry.declaredUncompressedSize ?: entry.data.size.toLong()).toInt()
            val compressedSize = (entry.declaredCompressedSize ?: outputData.size.toLong()).toInt()
            local.write(intLE(0x04034b50)); local.write(shortLE(20)); local.write(shortLE(0)); local.write(shortLE(method))
            local.write(shortLE(0)); local.write(shortLE(0)); local.write(intLE(crc)); local.write(intLE(compressedSize)); local.write(intLE(uncompressedSize))
            local.write(shortLE(entry.nameBytes.size)); local.write(shortLE(0)); local.write(entry.nameBytes); local.write(outputData)

            central.write(intLE(0x02014b50)); central.write(shortLE(20)); central.write(shortLE(20)); central.write(shortLE(0)); central.write(shortLE(method))
            central.write(shortLE(0)); central.write(shortLE(0)); central.write(intLE(crc)); central.write(intLE(compressedSize)); central.write(intLE(uncompressedSize))
            central.write(shortLE(entry.nameBytes.size)); central.write(shortLE(0)); central.write(shortLE(0)); central.write(shortLE(0)); central.write(shortLE(0))
            central.write(intLE(if (entry.directory) 0x10 shl 16 else 0)); central.write(intLE(localOffset)); central.write(entry.nameBytes)
        }

        val out = ByteArrayOutputStream()
        out.write(local.toByteArray())
        val cdOffset = out.size()
        out.write(central.toByteArray())
        val cdSize = central.size()
        out.write(intLE(0x06054b50)); out.write(shortLE(0)); out.write(shortLE(0)); out.write(shortLE(entries.size)); out.write(shortLE(entries.size))
        out.write(intLE(cdSize)); out.write(intLE(cdOffset)); out.write(shortLE(0))
        return out.toByteArray()
    }
}
