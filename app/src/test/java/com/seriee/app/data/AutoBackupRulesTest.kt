package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupRulesTest {

    private val dayMs = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    private fun shouldRun(
        enabled: Boolean = true,
        folderUri: String = "content://tree/backup",
        isLoaded: Boolean = true,
        hasLoadIssue: Boolean = false,
        lastAutoBackupAtMs: Long = 0L,
        intervalMillis: Long = dayMs
    ) = AutoBackupRules.shouldRun(
        enabled = enabled,
        folderUri = folderUri,
        isLoaded = isLoaded,
        hasLoadIssue = hasLoadIssue,
        nowMs = now,
        lastAutoBackupAtMs = lastAutoBackupAtMs,
        intervalMillis = intervalMillis
    )

    @Test
    fun runsWhenDueAndLibraryLoaded() {
        assertTrue(shouldRun())
        assertTrue(shouldRun(lastAutoBackupAtMs = now - dayMs))
    }

    @Test
    fun neverRunsBeforeLibraryLoads() {
        // Issue #154: exporting pre-load wrote an empty backup and stamped
        // the interval, locking out the real one.
        assertFalse(shouldRun(isLoaded = false))
    }

    @Test
    fun neverRunsWithALoadIssue() {
        // In-memory library may be a salvaged subset; skip without stamping.
        assertFalse(shouldRun(hasLoadIssue = true))
    }

    @Test
    fun respectsEnabledFolderAndInterval() {
        assertFalse(shouldRun(enabled = false))
        assertFalse(shouldRun(folderUri = ""))
        assertFalse(shouldRun(folderUri = "   "))
        assertFalse(shouldRun(lastAutoBackupAtMs = now - dayMs + 1))
        assertFalse(shouldRun(lastAutoBackupAtMs = now))
    }

    @Test
    fun forceRetriesImmediatelyButKeepsLoadGuards() {
        // Re-picking the folder retries now (issue #294)…
        assertTrue(
            AutoBackupRules.shouldRun(
                enabled = true,
                folderUri = "content://tree/backup",
                isLoaded = true,
                hasLoadIssue = false,
                nowMs = now,
                lastAutoBackupAtMs = now,
                intervalMillis = dayMs,
                force = true
            )
        )
        // …but never before the library loads or without a folder.
        assertFalse(
            AutoBackupRules.shouldRun(
                enabled = true,
                folderUri = "content://tree/backup",
                isLoaded = false,
                hasLoadIssue = false,
                nowMs = now,
                lastAutoBackupAtMs = now,
                intervalMillis = dayMs,
                force = true
            )
        )
        assertFalse(
            AutoBackupRules.shouldRun(
                enabled = true,
                folderUri = "",
                isLoaded = true,
                hasLoadIssue = false,
                nowMs = now,
                lastAutoBackupAtMs = now,
                intervalMillis = dayMs,
                force = true
            )
        )
    }

    @Test
    fun recognizesOnlyOwnFileNames() {
        assertTrue(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000.json"))
        assertTrue(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000 (1).json"))
        // Full archive format (issue #384), incl. SAF clash copies.
        assertTrue(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000.zip"))
        assertTrue(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000 (2).zip"))
        assertFalse(AutoBackupRules.isAutoBackupFileName("seriee_backup.json"))
        assertFalse(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210.json"))
        // Password-encrypted auto-backups (#405).
        assertTrue(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000.json.enc"))
        assertTrue(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000.zip.enc"))
        assertTrue(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000 (1).json.enc"))
        assertFalse(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000.enc"))
        assertFalse(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000.json.enc.bak"))
        assertFalse(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000.zip.bak"))
        // #339: user files that merely share the prefix are not ours
        // and must never be pruned.
        assertFalse(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000-notes.json"))
        assertFalse(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000 (final).json"))
        assertFalse(AutoBackupRules.isAutoBackupFileName("seriee_autobackup_20261210_213000.json.bak"))
        assertFalse(AutoBackupRules.isAutoBackupFileName(null))
    }

    @Test
    fun pruneKeepsNewestAndIgnoresForeignFiles() {
        val names = (1..10).map { day ->
            "seriee_autobackup_202612%02d_120000.json".format(day)
        } + listOf("notes.txt", "seriee_backup.json")
        val pruned = AutoBackupRules.fileNamesToPrune(names)
        assertEquals(
            listOf(
                "seriee_autobackup_20261203_120000.json",
                "seriee_autobackup_20261202_120000.json",
                "seriee_autobackup_20261201_120000.json"
            ),
            pruned
        )
    }

    @Test
    fun pruneKeepsNewestAcrossZipAndLegacyJson() {
        // Transition folders hold legacy .json beside new .zip archives;
        // the newest 7 across both survive (issue #384).
        val names = listOf(
            "seriee_autobackup_20261201_120000.json",
            "seriee_autobackup_20261202_120000.json",
            "seriee_autobackup_20261203_120000.zip",
            "seriee_autobackup_20261204_120000.zip",
            "seriee_autobackup_20261205_120000.zip",
            "seriee_autobackup_20261206_120000.zip",
            "seriee_autobackup_20261207_120000.zip",
            "seriee_autobackup_20261208_120000.zip",
            "seriee_autobackup_20261209_120000.zip",
            "seriee_autobackup_20261210_120000.zip"
        )
        assertEquals(
            listOf(
                "seriee_autobackup_20261203_120000.zip",
                "seriee_autobackup_20261202_120000.json",
                "seriee_autobackup_20261201_120000.json"
            ),
            AutoBackupRules.fileNamesToPrune(names)
        )
    }

    @Test
    fun pruneIsEmptyAtOrBelowTheLimit() {
        val names = (1..AutoBackupRules.MAX_KEPT_FILES).map { day ->
            "seriee_autobackup_202612%02d_120000.json".format(day)
        }
        assertTrue(AutoBackupRules.fileNamesToPrune(names).isEmpty())
        assertTrue(AutoBackupRules.fileNamesToPrune(emptyList()).isEmpty())
    }

    @Test
    fun failureSurfacesOnlyAfterRepeatedFailures() {
        assertFalse(AutoBackupRules.shouldSurfaceFailure(0))
        assertFalse(AutoBackupRules.shouldSurfaceFailure(1))
        assertFalse(AutoBackupRules.shouldSurfaceFailure(2))
        assertTrue(AutoBackupRules.shouldSurfaceFailure(3))
        assertTrue(AutoBackupRules.shouldSurfaceFailure(10))
    }

    @Test
    fun futureLastBackupStampIsDueNotSilentlySuppressed() {
        // Clock moved backwards / restored prefs: a stamp ahead of now
        // must not lock auto-backup out until that date.
        assertTrue(shouldRun(lastAutoBackupAtMs = now + 30 * dayMs))
        assertFalse(shouldRun(lastAutoBackupAtMs = now + 30 * dayMs, isLoaded = false))
    }

    @Test
    fun nonAsciiDigitNamesAreNotAutoBackups() {
        // Arabic-Indic digits from a non-US locale format must never be
        // treated as (or needed for) pruneable auto-backup names.
        assertFalse(
            AutoBackupRules.isAutoBackupFileName(
                "seriee_autobackup_٢٠٢٦١٢١٠_٢١٣٠٠٠.zip"
            )
        )
    }

    @Test
    fun pruneNeverDeletesTheJustWrittenFile() {
        // Future-stamped files sort ahead of the file this run wrote;
        // pruning must keep the new backup anyway.
        val future = (1..7).map { "seriee_autobackup_2099010${it}_120000.zip" }
        val justWritten = "seriee_autobackup_20261210_120000.zip"
        val pruned = AutoBackupRules.fileNamesToPrune(
            future + justWritten, protectName = justWritten
        )
        assertFalse(justWritten in pruned)
        assertTrue(pruned.isEmpty())
        // Without protection the just-written file would be the victim.
        assertEquals(
            listOf(justWritten),
            AutoBackupRules.fileNamesToPrune(future + justWritten)
        )
    }
}
