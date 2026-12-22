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
    fun `stale guard recovers only when its job is dead`() {
        val guard = ProcessGuard()
        guard.tryAcquire()
        // A live job keeps its guard however long it runs.
        assertFalse(guard.releaseIfStale(jobActive = true))
        assertTrue(guard.isHeld)
        // A dead job's guard is orphaned and clears for the retry.
        assertTrue(guard.releaseIfStale(jobActive = false))
        assertFalse(guard.isHeld)
        assertTrue(guard.tryAcquire() != null)
        // Idle guard: nothing to recover.
        val idle = ProcessGuard()
        assertFalse(idle.releaseIfStale(jobActive = false))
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
}
