package com.seriee.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Issue #194: export must refuse anything restore would reject, before any
 * bytes reach the destination, and a planned archive must round-trip through
 * the restore staging validation.
 */
class BackupExportTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun filesDir(): File {
        val root = temporaryFolder.newFolder()
        return File(root, "files").apply { mkdirs() }
    }

    private fun write(dir: File, name: String, size: Int): File {
        val parent = File(dir, name.substringBeforeLast('/', "")).apply { mkdirs() }
        return File(parent, name.substringAfterLast('/')).apply {
            writeBytes(ByteArray(size) { 7 })
        }
    }

    private fun refusalOf(block: () -> Unit): BackupExportException {
        try {
            block()
        } catch (error: BackupExportException) {
            return error
        }
        fail("Expected BackupExportException")
        throw AssertionError("unreachable")
    }

    @Test
    fun `planned archive round-trips through restore staging`() {
        val files = filesDir()
        write(files, "posters/poster_a.jpg", 128)
        write(files, "theme/background.png", 256)
        val backupJson = """{"version":4,"items":[]}""".toByteArray()
        val extrasJson = "{}".toByteArray()
        val themePreset = "theme:dark".toByteArray()

        val planned = planFullBackupExport(
            files, backupJson.size.toLong(), extrasJson.size.toLong()
        )
        assertEquals(
            listOf("files/posters/poster_a.jpg", "files/theme/background.png"),
            planned.map { it.entryName }
        )

        val archive = ByteArrayOutputStream()
        writeFullBackupArchive(archive, backupJson, extrasJson, themePreset, planned)
        val staging = File(temporaryFolder.newFolder(), "staging")
        val staged = stageBackupArchive(
            ByteArrayInputStream(archive.toByteArray()), files, staging
        )
        assertEquals(backupJson.toString(Charsets.UTF_8), staged.backupJson)
        assertEquals("{}", staged.extrasJson)
        assertEquals(themePreset.toString(Charsets.UTF_8), staged.themePresetCode)
        staged.discard()
    }

    @Test
    fun `oversized bundled file is refused at plan time`() {
        val files = filesDir()
        write(files, "theme/huge.png", 101)
        val error = refusalOf {
            planFullBackupExport(
                files, 10, 2,
                BackupArchiveLimits(maxRestoredFileBytes = 100)
            )
        }
        assertEquals(BackupExportRefusal.FILE_TOO_LARGE, error.refusal)
        assertEquals("huge.png", error.detail)
    }

    @Test
    fun `total budget includes the json payloads`() {
        val files = filesDir()
        write(files, "posters/a.jpg", 60)
        write(files, "posters/b.jpg", 60)
        val error = refusalOf {
            planFullBackupExport(
                files, backupJsonBytes = 30, extrasJsonBytes = 2,
                BackupArchiveLimits(maxTotalBytes = 100)
            )
        }
        assertEquals(BackupExportRefusal.TOTAL_TOO_LARGE, error.refusal)
    }

    @Test
    fun `entry count reserves slots for the json payloads`() {
        val files = filesDir()
        repeat(3) { write(files, "posters/p$it.jpg", 1) }
        // maxEntries 5 minus 3 reserved entries leaves room for 2 files.
        val error = refusalOf {
            planFullBackupExport(
                files, 10, 2,
                BackupArchiveLimits(maxEntries = 5)
            )
        }
        assertEquals(BackupExportRefusal.TOO_MANY_FILES, error.refusal)
        assertEquals("2", error.detail)
    }

    @Test
    fun `unsafe and duplicate-normalized names are skipped and reported`() {
        // hunt9 M8: one bad file no longer refuses the whole export.
        val files = filesDir()
        write(files, "posters/my poster!.jpg", 1)
        write(files, "posters/good.jpg", 1)
        val plan = planFullBackupExportDetailed(files, 10, 2)
        assertEquals(listOf("files/posters/good.jpg"), plan.files.map { it.entryName })
        assertEquals(listOf("my poster!.jpg"), plan.skippedFileNames)

        val other = filesDir()
        write(other, "posters/Poster.jpg", 1)
        write(other, "posters/poster.jpg", 1)
        val names = File(other, "posters").listFiles()?.map { it.name } ?: emptyList()
        if (names.size == 2) {
            val duplicatePlan = planFullBackupExportDetailed(other, 10, 2)
            assertEquals(1, duplicatePlan.files.size)
            assertEquals(1, duplicatePlan.skippedFileNames.size)
        }
    }

    @Test
    fun `nested poster and theme files are planned`() {
        val files = filesDir()
        write(files, "posters/sub/deep.jpg", 1)
        write(files, "theme/nested/bg.png", 1)
        val plan = planFullBackupExportDetailed(files, 10, 2)
        assertEquals(
            listOf("files/posters/sub/deep.jpg", "files/theme/nested/bg.png"),
            plan.files.map { it.entryName }
        )
        assertTrue(plan.skippedFileNames.isEmpty())
    }

    @Test
    fun `symlinked bundled file is skipped and reported`() {
        val files = filesDir()
        val posters = File(files, "posters").apply { mkdirs() }
        val outside = write(temporaryFolder.newFolder(), "secret.jpg", 1)
        val link = File(posters, "linked.jpg")
        val created = runCatching {
            Files.createSymbolicLink(link.toPath(), outside.toPath())
        }.isSuccess
        if (created) {
            val plan = planFullBackupExportDetailed(files, 10, 2)
            assertTrue(plan.files.isEmpty())
            assertEquals(listOf("linked.jpg"), plan.skippedFileNames)
        }
    }

    @Test
    fun `oversized json payloads are refused`() {
        val files = filesDir()
        val limits = BackupArchiveLimits(
            maxBackupJsonBytes = 10,
            maxExtrasJsonBytes = 5
        )
        assertEquals(
            BackupExportRefusal.BACKUP_JSON_TOO_LARGE,
            refusalOf { planFullBackupExport(files, 11, 2, limits) }.refusal
        )
        assertEquals(
            BackupExportRefusal.EXTRAS_TOO_LARGE,
            refusalOf { planFullBackupExport(files, 10, 6, limits) }.refusal
        )
        assertEquals(
            BackupExportRefusal.BACKUP_JSON_TOO_LARGE,
            refusalOf { validatePlainBackupExportSize(11, limits) }.refusal
        )
        validatePlainBackupExportSize(10, limits)
    }

    @Test
    fun `file growing after planning is stopped while writing`() {
        val files = filesDir()
        val poster = write(files, "posters/a.jpg", 10)
        val limits = BackupArchiveLimits(maxRestoredFileBytes = 50)
        val planned = planFullBackupExport(files, 10, 2, limits)
        poster.writeBytes(ByteArray(51) { 7 })

        val error = refusalOf {
            writeFullBackupArchive(
                ByteArrayOutputStream(),
                ByteArray(10), ByteArray(2), ByteArray(0), planned, limits
            )
        }
        assertEquals(BackupExportRefusal.FILE_TOO_LARGE, error.refusal)
        assertTrue(error.detail.contains("a.jpg"))
    }

    @Test
    fun `default total cap matches the restore staging budget`() {
        assertEquals(200L * 1024 * 1024, BackupArchiveLimits().maxTotalBytes)
    }

    @Test
    fun `bundled file name cap is 255 bytes not 256 chars`() {
        // Asserted on the predicate directly: some CI filesystems cap a
        // path component below 255 bytes, so creating the file is not
        // portable. 251 + ".jpg" = 255 bytes; one more char is refused.
        assertTrue(isSafeBackupFileName("a".repeat(251) + ".jpg"))
        assertTrue(!isSafeBackupFileName("a".repeat(252) + ".jpg"))
    }
}
