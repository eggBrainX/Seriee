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

    /** ZipOutputStream refuses duplicate names, so patch a same-length alias. */
    private fun zipWithDuplicate(alias: String, name: String, vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = zip(*entries)
        val from = alias.toByteArray()
        val to = name.toByteArray()
        require(from.size == to.size)
        var replacements = 0
        for (i in 0..bytes.size - from.size) {
            if (bytes.copyOfRange(i, i + from.size).contentEquals(from)) {
                to.copyInto(bytes, i)
                replacements++
            }
        }
        require(replacements == 2) { "Expected the alias in the local and central headers" }
        return bytes
    }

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
        val archive = zipWithDuplicate(
            "backupXjson", "backup.json",
            "backup.json" to "{}".toByteArray(),
            "theme_extras.json" to "{}".toByteArray(),
            "backupXjson" to "{}".toByteArray()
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
        val archive = zipWithDuplicate(
            "p1Xjpg", "p1.jpg",
            "backup.json" to "{}".toByteArray(),
            "files/posters/p1.jpg" to "first".toByteArray(),
            "files/posters/p1Xjpg" to "second".toByteArray()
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
    fun `plain json backup has no staged files`() {
        val staged = StagedBackup.plain("{}")
        staged.commitFiles()
        staged.discard()
        assertNotNull(staged.backupJson)
        assertEquals("{}", staged.backupJson)
        assertFalse(staged.isCommitted)
    }
}
