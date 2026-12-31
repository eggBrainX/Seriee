package com.seriee.app.data

/**
 * Pure decision rules for the automatic backup runner (issue #154).
 *
 * Kept free of Android types so the guard matrix — above all "never export
 * before the library has loaded" — is unit-testable on the JVM.
 */
object AutoBackupRules {

    /** How many auto-backup files are kept in the picked folder. */
    const val MAX_KEPT_FILES = 7

    /** Consecutive failures after which the problem is surfaced in the UI. */
    const val FAILURE_SURFACE_THRESHOLD = 3

    // Exact generated shape only (#339): the old `.*` tail also matched
    // user files that merely started with the auto-backup prefix, and
    // pruning could delete them. SAF clash copies append " (n)".
    // `.zip` is the current full archive (issue #384) and `.json` the
    // legacy JSON-only format (and oversized-archive fallback), so
    // pruning recognizes both and keeps the newest across the mix.
    // A trailing `.enc` marks a password-encrypted container (#405);
    // the inner extension stays visible so the payload kind is obvious.
    // ASCII digits only, spelled out: names are generated with Locale.US
    // (see BackupImportHolder), and a locale that formats Arabic-Indic or
    // other non-ASCII digits must never produce names pruning cannot see.
    private val FILE_NAME =
        Regex("""seriee_autobackup_[0-9]{8}_[0-9]{6}(_[0-9]{3})?( \([0-9]+\))?\.(zip|json)(\.enc)?""")

    /**
     * True only when an auto-backup may run right now. The load guards are
     * the point of #154: exporting before the async library load finishes
     * writes an empty (or salvaged-subset) backup and stamps the interval,
     * locking out the real backup. A present load issue likewise means the
     * in-memory library may be a salvaged subset, so the run is skipped
     * (without stamping) and retried on a later start.
     */
    fun shouldRun(
        enabled: Boolean,
        folderUri: String,
        isLoaded: Boolean,
        hasLoadIssue: Boolean,
        nowMs: Long,
        lastAutoBackupAtMs: Long,
        intervalMillis: Long,
        force: Boolean = false
    ): Boolean {
        if (!enabled || folderUri.isBlank()) return false
        if (!isLoaded || hasLoadIssue) return false
        // force = the user just (re)picked the folder: retry now instead of
        // waiting out the interval (issue #294). Load guards still apply.
        // A last-run stamp in the future (clock moved backwards, restored
        // prefs) must not suppress auto-backup silently until that date:
        // treat it as due so a fresh stamp replaces it.
        return force || lastAutoBackupAtMs > nowMs ||
            nowMs - lastAutoBackupAtMs >= intervalMillis
    }

    /** True for files this runner created (SAF may append " (1)" on clashes). */
    fun isAutoBackupFileName(name: String?): Boolean =
        name != null && FILE_NAME.matches(name)

    /**
     * Names to delete so only the [keep] newest auto-backups remain. The
     * embedded `yyyyMMdd_HHmmss` stamp sorts lexicographically, so plain
     * name order is chronological order. Non-auto-backup names are ignored.
     *
     * [protectName] (the file this run just wrote) is never pruned, even
     * when future-stamped files from a skewed clock sort ahead of it and
     * push it past [keep]: deleting the backup that was just made would
     * leave the folder with only stale future-dated copies.
     */
    fun fileNamesToPrune(
        names: List<String>,
        keep: Int = MAX_KEPT_FILES,
        protectName: String? = null
    ): List<String> {
        val sorted = names.filter { isAutoBackupFileName(it) }.sortedDescending()
        val kept = sorted.take(keep.coerceAtLeast(0)).toMutableSet()
        if (protectName != null && protectName in sorted) kept += protectName
        return sorted.filter { it !in kept }
    }

    private val PARTIAL_NAME =
        Regex("""seriee_autobackup_[0-9]{8}_[0-9]{6}(_[0-9]{3})?( \([0-9]+\))?\.(zip|json)(\.enc)?\.partial""")

    /** In-progress auto-backup (hunt9 M9 / hunt10 M6): never counted by
     *  retention; leftovers from process death are swept by prune. */
    fun isAutoBackupPartialName(name: String?): Boolean =
        name != null && PARTIAL_NAME.matches(name)

    /** True when repeated failures should be shown to the user. */
    fun shouldSurfaceFailure(consecutiveFailures: Int): Boolean =
        consecutiveFailures >= FAILURE_SURFACE_THRESHOLD
}
