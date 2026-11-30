package com.seriee.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

        staged.commitFiles()
        assertEquals("poster", File(f.filesDir, "posters/p1.jpg").readText())
        assertEquals("background", File(f.filesDir, "theme/bg.jpg").readText())
        assertTrue(staged.isCommitted)
        staged.discard()
        assertFalse(f.stagingDir.exists())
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
            staged.commitFiles()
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
        assertFalse(staged.isCommitted)
    }

    private data class RawEntry(val nameBytes: ByteArray, val data: ByteArray = ByteArray(0), val directory: Boolean = false)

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
            val method = 0
            local.write(intLE(0x04034b50)); local.write(shortLE(20)); local.write(shortLE(0)); local.write(shortLE(method))
            local.write(shortLE(0)); local.write(shortLE(0)); local.write(intLE(crc)); local.write(intLE(entry.data.size)); local.write(intLE(entry.data.size))
            local.write(shortLE(entry.nameBytes.size)); local.write(shortLE(0)); local.write(entry.nameBytes); local.write(entry.data)

            central.write(intLE(0x02014b50)); central.write(shortLE(20)); central.write(shortLE(20)); central.write(shortLE(0)); central.write(shortLE(method))
            central.write(shortLE(0)); central.write(shortLE(0)); central.write(intLE(crc)); central.write(intLE(entry.data.size)); central.write(intLE(entry.data.size))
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
