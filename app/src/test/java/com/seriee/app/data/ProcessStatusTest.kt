package com.seriee.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Issue #535: shared process status — honest percent, safe cancel. */
class ProcessStatusTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `percent only when a real total is known`() {
        val indeterminate = ProcessStatusState.restore()
        assertNull(indeterminate.fraction)
        assertNull(indeterminate.percent)

        val determinate = indeterminate.advanceTo(
            ProcessStep.COPY, doneBytes = 62, totalBytes = 100,
        )
        assertEquals(62, determinate.percent)

        // Unknown/zero totals never fabricate a percent.
        assertNull(determinate.withProgress(10, null).percent)
        assertNull(determinate.withProgress(10, 0).percent)
        // Over-reporting clamps instead of exceeding 100%.
        assertEquals(100, determinate.withProgress(250, 100).percent)
    }

    @Test
    fun `restore steps and plain file drops decrypt`() {
        val restore = ProcessStatusState.restore()
        assertEquals(
            listOf(
                ProcessStep.READ,
                ProcessStep.DECRYPT,
                ProcessStep.CHECK,
                ProcessStep.COPY,
                ProcessStep.APPLY,
            ),
            restore.steps,
        )
        val plain = restore.withSteps(
            restore.steps - ProcessStep.DECRYPT, ProcessStep.CHECK,
        )
        assertFalse(ProcessStep.DECRYPT in plain.steps)
        assertTrue(plain.isDone(ProcessStep.READ))
        assertFalse(plain.isDone(ProcessStep.CHECK))
    }

    @Test
    fun `apply is not cancellable, earlier steps are`() {
        val restore = ProcessStatusState.restore()
        assertTrue(restore.cancellable)
        val applying = restore.advanceTo(ProcessStep.APPLY, cancellable = false)
        assertFalse(applying.cancellable)
    }

    @Test
    fun `export steps match the actual work`() {
        assertEquals(
            listOf(ProcessStep.PREPARE, ProcessStep.WRITE),
            ProcessStatusState.exportBackup(full = false, encrypted = false).steps,
        )
        assertEquals(
            listOf(
                ProcessStep.PREPARE,
                ProcessStep.ARCHIVE,
                ProcessStep.ENCRYPT,
                ProcessStep.WRITE,
            ),
            ProcessStatusState.exportBackup(full = true, encrypted = true).steps,
        )
        assertEquals(
            listOf(ProcessStep.PREPARE, ProcessStep.ENCRYPT, ProcessStep.WRITE),
            ProcessStatusState.exportBackup(full = false, encrypted = true).steps,
        )
    }

    @Test
    fun `throttle reports percent changes and completion, not every chunk`() {
        var now = 0L
        val throttle = ProcessProgressThrottle(minIntervalMs = 120) { now }
        assertTrue(throttle.shouldReport(1, 1000)) // 0% first report
        assertFalse(throttle.shouldReport(2, 1000)) // same percent, too soon
        now = 200
        assertTrue(throttle.shouldReport(3, 1000)) // interval elapsed
        assertTrue(throttle.shouldReport(500, 1000)) // percent changed
        assertTrue(throttle.shouldReport(1000, 1000)) // completion
        assertFalse(throttle.shouldReport(10, null)) // indeterminate
    }

    @Test
    fun `guard releases before callback so next process can start`() {
        // Regression: the encrypted check's callback synchronously
        // starts the restore; releasing after the callback rejected
        // that restore with "another restore is still running".
        val guard = ProcessGuard()
        val check = guard.tryAcquire()!!
        assertNull(guard.tryAcquire())
        assertTrue(guard.release(check))
        val restore = guard.tryAcquire()
        assertTrue(restore != null && restore != check)
    }

    @Test
    fun `finishing process cannot release the next process guard`() {
        val guard = ProcessGuard()
        val first = guard.tryAcquire()!!
        assertTrue(guard.release(first))
        val second = guard.tryAcquire()!!
        // The first process's finally runs late: must not clear second.
        assertFalse(guard.release(first))
        assertTrue(guard.isHeld)
        assertEquals(second, guard.activeGeneration)
        assertTrue(guard.release(second))
        assertFalse(guard.isHeld)
    }

    @Test
    fun `stale guard recovers only when its job completed`() {
        val guard = ProcessGuard()
        guard.tryAcquire()
        // A live job keeps its guard however long it runs.
        assertFalse(guard.releaseIfStale(jobCompleted = false))
        assertTrue(guard.isHeld)
        // A cancelled-but-unwinding job is not completed: its cleanup
        // may still delete staging, so the guard must stay held.
        assertFalse(guard.releaseIfStale(jobCompleted = false))
        assertTrue(guard.isHeld)
        // A completed job's guard is orphaned and clears for the retry.
        assertTrue(guard.releaseIfStale(jobCompleted = true))
        assertFalse(guard.isHeld)
        assertTrue(guard.tryAcquire() != null)
        // Idle guard: nothing to recover.
        val idle = ProcessGuard()
        assertFalse(idle.releaseIfStale(jobCompleted = true))
    }

    @Test
    fun `progress detail never exceeds its total`() {
        val state = ProcessStatusState.restore()
            .advanceTo(ProcessStep.DECRYPT, doneBytes = 250, totalBytes = 100)
        assertEquals(100L, state.doneBytes)
        assertEquals(100, state.percent)
        val progressed = state.withProgress(10_000, 100)
        assertEquals(100L, progressed.doneBytes)
        // No total: done is reported as-is, percent stays unknown.
        val indeterminate = state.withProgress(10_000, null)
        assertEquals(10_000L, indeterminate.doneBytes)
        assertNull(indeterminate.percent)
    }

    @Test
    fun `cancelling state offers no further cancel`() {
        val cancelling = ProcessStatusState.restore().withCancelling()
        assertTrue(cancelling.cancelling)
        assertFalse(cancelling.cancellable)
    }

    @Test
    fun `throttle reset lets the next step report immediately`() {
        var now = 0L
        val throttle = ProcessProgressThrottle(minIntervalMs = 120) { now }
        assertTrue(throttle.shouldReport(500, 1000)) // 50% of step one
        // Same percent in the next step would be throttled away...
        assertFalse(throttle.shouldReport(500, 1000))
        // ...until the step change resets the throttle.
        throttle.reset()
        assertTrue(throttle.shouldReport(500, 1000))
    }

    @Test
    fun `archive write reports done against the planned total`() {
        val root = temporaryFolder.newFolder()
        val files = File(root, "files").apply { mkdirs() }
        File(files, "posters").mkdirs()
        File(files, "posters/a.jpg").writeBytes(ByteArray(300) { 7 })
        val backupJson = ByteArray(100) { 1 }
        val extrasJson = ByteArray(50) { 2 }
        val themePreset = ByteArray(10) { 3 }
        val planned = planFullBackupExport(
            files, backupJson.size.toLong(), extrasJson.size.toLong(),
        )
        val reports = mutableListOf<Pair<Long, Long>>()
        writeFullBackupArchive(
            ByteArrayOutputStream(), backupJson, extrasJson, themePreset, planned,
            onProgress = { done, total -> reports += done to total },
        )
        assertTrue(reports.isNotEmpty())
        val expectedTotal = 100L + 50L + 10L + 300L
        assertTrue(reports.all { it.second == expectedTotal })
        assertEquals(expectedTotal, reports.last().first)
        assertTrue(reports.zipWithNext().all { (a, b) -> b.first >= a.first })
    }

    @Test
    fun `archive completion reports the planned total when a file shrank`() {
        val root = temporaryFolder.newFolder()
        val files = File(root, "files").apply { mkdirs() }
        File(files, "posters").mkdirs()
        val poster = File(files, "posters/a.jpg").apply { writeBytes(ByteArray(300) { 7 }) }
        val backupJson = ByteArray(100) { 1 }
        val extrasJson = ByteArray(50) { 2 }
        val themePreset = ByteArray(10) { 3 }
        val planned = planFullBackupExport(
            files, backupJson.size.toLong(), extrasJson.size.toLong(),
        )
        // File shrinks between planning and writing.
        poster.writeBytes(ByteArray(10) { 7 })
        val reports = mutableListOf<Pair<Long, Long>>()
        writeFullBackupArchive(
            ByteArrayOutputStream(), backupJson, extrasJson, themePreset, planned,
            onProgress = { done, total -> reports += done to total },
        )
        val expectedTotal = 100L + 50L + 10L + 300L
        assertEquals(expectedTotal to expectedTotal, reports.last())
        assertTrue(reports.all { it.first <= it.second })
    }

    @Test
    fun `crypto streams report processed bytes and can stop via callback`() {
        val plain = ByteArray(200_000) { (it % 251).toByte() }
        val password = "correct horse".toCharArray()
        val encrypted = ByteArrayOutputStream()
        val encryptReports = mutableListOf<Long>()
        BackupCrypto.encrypt(
            ByteArrayInputStream(plain), encrypted, password.copyOf(),
            iterations = BackupCrypto.MIN_ITERATIONS,
            onProgress = { encryptReports += it },
        )
        assertEquals(plain.size.toLong(), encryptReports.last())

        val decrypted = ByteArrayOutputStream()
        val decryptReports = mutableListOf<Long>()
        BackupCrypto.decrypt(
            ByteArrayInputStream(encrypted.toByteArray()), decrypted,
            password.copyOf(),
            onProgress = { decryptReports += it },
        )
        assertTrue(decrypted.toByteArray().contentEquals(plain))
        assertTrue(decryptReports.isNotEmpty())
        assertTrue(decryptReports.zipWithNext().all { (a, b) -> b > a })

        // The callback is the cancellation checkpoint.
        var stopped = false
        try {
            BackupCrypto.encrypt(
                ByteArrayInputStream(plain), ByteArrayOutputStream(),
                password.copyOf(),
                iterations = BackupCrypto.MIN_ITERATIONS,
                onProgress = { throw IllegalStateException("cancel") },
            )
        } catch (error: IllegalStateException) {
            stopped = error.message == "cancel"
        }
        assertTrue(stopped)
        password.fill('\u0000')
    }

    @Test
    fun `pdf and csv exports are guarded processes with a write step`() {
        // Hunt7 B: catalog exports share the restore/backup guard,
        // card and banner instead of living in sheet composition.
        val pdf = ProcessStatusState.exportPdf()
        assertEquals(ProcessKind.EXPORT_PDF, pdf.kind)
        assertEquals(
            listOf(ProcessStep.RENDER, ProcessStep.WRITE),
            pdf.steps,
        )
        assertEquals(ProcessProgressUnit.PAGES, pdf.progressUnit)
        assertTrue(pdf.cancellable)
        val writing = pdf.advanceTo(ProcessStep.WRITE, cancellable = false)
        assertFalse(writing.cancellable)
        // Page progress is a real percent, never fabricated.
        assertEquals(
            50,
            pdf.copy(doneBytes = 3, totalBytes = 6).percent,
        )
        assertNull(pdf.percent)

        val csv = ProcessStatusState.exportCsv()
        assertEquals(ProcessKind.EXPORT_CSV, csv.kind)
        assertEquals(
            listOf(ProcessStep.PREPARE, ProcessStep.WRITE),
            csv.steps,
        )
    }

    @Test
    fun `commit gate lets exactly one of cancel and write win`() {
        // Cancel accepted first: Write must refuse to start, so the
        // destination is never touched.
        val cancelFirst = ProcessCommitGate()
        assertTrue(cancelFirst.requestCancel())
        assertFalse(cancelFirst.tryCommit())
        assertTrue(cancelFirst.isCancelRequested)
        assertFalse(cancelFirst.isCommitted)

        // Write entered first: a later cancel is refused, so the
        // completed file is reported as success, never "cancelled".
        val writeFirst = ProcessCommitGate()
        assertTrue(writeFirst.tryCommit())
        assertFalse(writeFirst.requestCancel())
        assertTrue(writeFirst.isCommitted)
        assertFalse(writeFirst.isCancelRequested)
        // Re-entering the commit point stays committed.
        assertTrue(writeFirst.tryCommit())
    }

    @Test
    fun `catalog share notice only opens a sheet for a finished share file`() {
        // Hunt8 D6: share sheets launch from the notice while unlocked.
        val share = ProcessNotice(
            kind = ProcessKind.EXPORT_PDF,
            success = true,
            sharePath = "/cache/shared/seriee-collection.pdf",
        )
        assertTrue(share.isCatalogShare)
        assertTrue(
            share.copy(kind = ProcessKind.EXPORT_CSV).isCatalogShare
        )
        // Cancelled, failed, path-less and non-catalog notices toast.
        assertFalse(share.copy(cancelled = true).isCatalogShare)
        assertFalse(share.copy(success = false).isCatalogShare)
        assertFalse(share.copy(sharePath = null).isCatalogShare)
        assertFalse(share.copy(kind = ProcessKind.EXPORT_BACKUP).isCatalogShare)
        assertFalse(share.copy(kind = ProcessKind.RESTORE).isCatalogShare)
    }

}
