package com.seriee.app.data

/**
 * Shared long-running-process status (loading package A, issue #535).
 *
 * One model for every heavy data process that used to be a bare boolean
 * (restore, backup export, restore preview): an ordered step list, the
 * step currently running, and — only when a real total is known — byte
 * progress for that step. Percent is never fabricated: with no known
 * total the UI shows an indeterminate bar and no number.
 *
 * The state lives in the holder/ViewModel, not in `remember`, so it
 * survives the sheet closing and rotation; the global banner reads the
 * same state while the sheet is closed.
 */
enum class ProcessKind {
    RESTORE,
    RESTORE_PREVIEW,
    EXPORT_BACKUP,
    EXPORT_PDF,
    EXPORT_CSV,
}

/** Steps shared across processes; each process lists only its own. */
enum class ProcessProgressUnit { BYTES, FILES, PAGES }

enum class ProcessStep {
    READ,
    DECRYPT,
    CHECK,
    COPY,
    APPLY,
    PREPARE,
    ARCHIVE,
    ENCRYPT,
    RENDER,
    WRITE,
}

data class ProcessStatusState(
    val kind: ProcessKind,
    val steps: List<ProcessStep>,
    val currentStep: ProcessStep,
    /** Bytes done in [currentStep]; meaningful only with [totalBytes]. */
    val doneBytes: Long = 0L,
    /** Known byte total for [currentStep], or null = indeterminate. */
    val totalBytes: Long? = null,
    /**
     * True only while cancelling is safe (before any commit point).
     * Restore flips this off when Apply starts; export stays cancellable
     * because the destination is only touched by the final copy, and a
     * cancelled copy reports instead of pretending success.
     */
    val cancellable: Boolean = true,
    /** Unit of [doneBytes]/[totalBytes] (Copy counts files, not bytes). */
    val progressUnit: ProcessProgressUnit = ProcessProgressUnit.BYTES,
    /**
     * A cancel was accepted and the job is unwinding. A blocking
     * provider/SAF call cannot be force-killed safely, so the card
     * says "cancelling" instead of pretending the tap did nothing —
     * and the guard stays held until the job actually completes.
     */
    val cancelling: Boolean = false,
) {
    init {
        require(steps.isNotEmpty()) { "a process needs at least one step" }
        require(currentStep in steps) { "current step must be one of the steps" }
    }

    val currentIndex: Int get() = steps.indexOf(currentStep)

    /** 0f..1f when a real total is known, null = indeterminate. */
    val fraction: Float?
        get() {
            val total = totalBytes ?: return null
            if (total <= 0L) return null
            return (doneBytes.coerceIn(0L, total).toFloat() / total.toFloat())
                .coerceIn(0f, 1f)
        }

    /** Whole percent when determinate, null otherwise. Never faked. */
    val percent: Int? get() = fraction?.let { (it * 100).toInt().coerceIn(0, 100) }

    fun isDone(step: ProcessStep): Boolean = steps.indexOf(step) < currentIndex

    /**
     * Moves to [step], resetting byte progress. Steps may be replaced
     * wholesale (e.g. Decrypt drops out once a restore file turns out to
     * be plain) via [withSteps].
     */
    fun advanceTo(
        step: ProcessStep,
        doneBytes: Long = 0L,
        totalBytes: Long? = null,
        cancellable: Boolean = this.cancellable,
        progressUnit: ProcessProgressUnit = ProcessProgressUnit.BYTES,
    ): ProcessStatusState = copy(
        currentStep = step,
        // Detail text must never claim more done than the total
        // (decrypt/archive reporters can over-count by a header or a
        // file that grew after planning).
        doneBytes = doneBytes.coerceIn(0L, totalBytes ?: Long.MAX_VALUE),
        totalBytes = totalBytes,
        cancellable = cancellable,
        progressUnit = progressUnit,
    )

    fun withProgress(doneBytes: Long, totalBytes: Long?): ProcessStatusState =
        copy(
            doneBytes = doneBytes.coerceIn(0L, totalBytes ?: Long.MAX_VALUE),
            totalBytes = totalBytes,
        )

    /** Cancel accepted: no further cancel offered, unwinding shown. */
    fun withCancelling(): ProcessStatusState =
        copy(cancellable = false, cancelling = true)

    fun withSteps(newSteps: List<ProcessStep>, current: ProcessStep): ProcessStatusState =
        copy(steps = newSteps, currentStep = current, doneBytes = 0L, totalBytes = null)

    companion object {
        /** Restore: Decrypt is present until the file proves plain. */
        fun restore(): ProcessStatusState = ProcessStatusState(
            kind = ProcessKind.RESTORE,
            steps = listOf(
                ProcessStep.READ,
                ProcessStep.DECRYPT,
                ProcessStep.CHECK,
                ProcessStep.COPY,
                ProcessStep.APPLY,
            ),
            currentStep = ProcessStep.READ,
        )

        /** Replace-preview / encrypted check: read, maybe decrypt, check. */
        fun restorePreview(): ProcessStatusState = ProcessStatusState(
            kind = ProcessKind.RESTORE_PREVIEW,
            steps = listOf(ProcessStep.READ, ProcessStep.DECRYPT, ProcessStep.CHECK),
            currentStep = ProcessStep.READ,
        )

        /**
         * Backup export. Archive only for the full ZIP, Encrypt only with
         * a password, so the step list always matches the work that will
         * actually happen.
         */
        /**
         * PDF catalog export (hunt7 B): Render reports real page
         * progress and is cancellable; Write flips cancellable off
         * atomically before the destination is touched, so a cancel
         * can never be reported for a file that was fully written.
         */
        fun exportPdf(): ProcessStatusState = ProcessStatusState(
            kind = ProcessKind.EXPORT_PDF,
            steps = listOf(ProcessStep.RENDER, ProcessStep.WRITE),
            currentStep = ProcessStep.RENDER,
            progressUnit = ProcessProgressUnit.PAGES,
        )

        /** CSV export (hunt7 B): same guard/banner as PDF and backup. */
        fun exportCsv(): ProcessStatusState = ProcessStatusState(
            kind = ProcessKind.EXPORT_CSV,
            steps = listOf(ProcessStep.PREPARE, ProcessStep.WRITE),
            currentStep = ProcessStep.PREPARE,
        )

        fun exportBackup(full: Boolean, encrypted: Boolean): ProcessStatusState {
            val steps = buildList {
                add(ProcessStep.PREPARE)
                if (full) add(ProcessStep.ARCHIVE)
                if (encrypted) add(ProcessStep.ENCRYPT)
                add(ProcessStep.WRITE)
            }
            return ProcessStatusState(
                kind = ProcessKind.EXPORT_BACKUP,
                steps = steps,
                currentStep = ProcessStep.PREPARE,
            )
        }
    }
}

/**
 * Throttles byte-progress callbacks so a 200 MB copy does not recompose
 * the status card per 8 KB chunk: reports at most every [minIntervalMs]
 * or when the whole percent changes, and always at completion.
 */
class ProcessProgressThrottle(
    private val minIntervalMs: Long = 120L,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private var lastReportMs = Long.MIN_VALUE
    private var lastPercent = -1

    /**
     * A new step starts a fresh percent scale: without a reset the
     * first report of the next step can be throttled away by the
     * previous step's percent/timestamp, leaving the card at 0%.
     */
    fun reset() {
        lastReportMs = Long.MIN_VALUE
        lastPercent = -1
    }

    fun shouldReport(doneBytes: Long, totalBytes: Long?): Boolean {
        if (totalBytes == null || totalBytes <= 0L) return false
        val percent = ((doneBytes.coerceIn(0L, totalBytes) * 100) / totalBytes).toInt()
        val now = nowMs()
        val due = percent != lastPercent ||
            doneBytes >= totalBytes ||
            now - lastReportMs >= minIntervalMs
        if (due) {
            lastPercent = percent
            lastReportMs = now
        }
        return due
    }
}

/**
 * Single-owner guard for holder-reported processes.
 *
 * The generation token is the fix for the stuck-restore bug: a process
 * releases the guard BEFORE its result callback runs, because that
 * callback may synchronously start the next process (the encrypted
 * check hands straight over to the restore). Releasing by generation
 * means the finishing process's `finally` can never clear the guard
 * (or status) of the process its callback just started, and a guard
 * whose owning job is already dead can be recovered instead of
 * blocking every later restore with "another restore is running".
 */
class ProcessGuard {
    private var nextGeneration = 0L

    var activeGeneration: Long? = null
        private set

    val isHeld: Boolean get() = activeGeneration != null

    /** Acquires the guard, returning its generation, or null if held. */
    fun tryAcquire(): Long? {
        if (activeGeneration != null) return null
        val generation = ++nextGeneration
        activeGeneration = generation
        return generation
    }

    /** Releases only if [generation] still owns the guard. */
    fun release(generation: Long): Boolean {
        if (activeGeneration != generation) return false
        activeGeneration = null
        return true
    }

    /**
     * Recovery for a guard orphaned by a dead job (cancelled scope,
     * process recreation, a terminal path that never ran): only a
     * *completed* job's guard is stale. A cancelled job is not
     * completed while it unwinds — its cleanup/rollback is still
     * running on IO, and releasing here would let the next process
     * start into staging the old cleanup then deletes. A live job
     * always keeps its guard, however long it runs — a 200 MB
     * restore must never be timed out from under the user.
     */
    fun releaseIfStale(jobCompleted: Boolean): Boolean {
        if (activeGeneration == null || !jobCompleted) return false
        activeGeneration = null
        return true
    }
}

/**
 * Atomic cancel-vs-commit gate (hunt7 B, A5/A8): a cancel is either
 * accepted before the commit point (Write/Apply) is entered — and the
 * commit then refuses to start — or the commit point is entered first
 * and cancel is refused from then on. Without one lock around both
 * decisions, a cancel accepted in the window before the UI flipped
 * `cancellable` off still let the write run to completion while the
 * result was suppressed as "cancelled": a complete file the user was
 * told did not happen.
 */
class ProcessCommitGate {
    private val lock = Any()
    private var cancelRequested = false
    private var committed = false

    /** True when the cancel was accepted (commit not yet entered). */
    fun requestCancel(): Boolean = synchronized(lock) {
        if (committed) {
            false
        } else {
            cancelRequested = true
            true
        }
    }

    /**
     * Enters the commit point. True when the caller may proceed (no
     * accepted cancel); false when a cancel already won and the
     * caller must abort before touching the destination.
     */
    fun tryCommit(): Boolean = synchronized(lock) {
        if (cancelRequested) {
            false
        } else {
            committed = true
            true
        }
    }

    val isCancelRequested: Boolean get() = synchronized(lock) { cancelRequested }
    val isCommitted: Boolean get() = synchronized(lock) { committed }
}

/**
 * Expiry + file-identity policy for the pending restore hand-offs
 * (hunt8 A2). A confirmation that survives sheet close/rotation must
 * not survive for hours, and must not silently describe a different
 * file than the one that was previewed/checked: the holder stamps
 * each pending state with its creation time and the picked document's
 * size/mtime fingerprint, expires it after [TTL_MS], and revalidates
 * the fingerprint at confirm time. Providers that report neither
 * size nor mtime cannot prove a change, so an unknown side never
 * mismatches — the TTL still bounds those confirmations.
 */
object PendingRestorePolicy {
    /** How long a pending confirmation/prompt stays valid. */
    const val TTL_MS: Long = 30L * 60L * 1000L

    fun isExpired(createdAtMs: Long, nowMs: Long): Boolean {
        val age = nowMs - createdAtMs
        // A clock moved far backwards makes the stamp untrustworthy too.
        return age >= TTL_MS || age <= -TTL_MS
    }

    fun fingerprintMatches(
        expectedSizeBytes: Long?,
        expectedModifiedMs: Long?,
        actualSizeBytes: Long?,
        actualModifiedMs: Long?,
        expectedContentHash: String? = null,
        actualContentHash: String? = null,
    ): Boolean {
        // Content hash is the strong identity (hunt9 L12): same-size/
        // same-mtime swaps are caught, and once a hash was recorded a
        // confirm that cannot re-hash fails closed.
        if (expectedContentHash != null) {
            return actualContentHash != null &&
                expectedContentHash == actualContentHash
        }
        if (expectedSizeBytes != null && actualSizeBytes != null &&
            expectedSizeBytes != actualSizeBytes
        ) return false
        if (expectedModifiedMs != null && actualModifiedMs != null &&
            expectedModifiedMs != actualModifiedMs
        ) return false
        return true
    }
}

/**
 * Replace-preview result waiting for the backup sheet: the picked
 * file's uri + incoming title count, stamped for
 * [PendingRestorePolicy] expiry/fingerprint revalidation (hunt8 A2).
 * Held in the holder, not in sheet composition, so closing the sheet
 * or rotating during the preview cannot lose the confirmation.
 */
data class PendingReplacePreview(
    val uri: String,
    val count: Int,
    val createdAtMs: Long,
    val sizeBytes: Long? = null,
    val modifiedMs: Long? = null,
    val contentHash: String? = null,
)

/**
 * Encrypted-check result waiting for the backup sheet: the picked
 * file proved encrypted, so the sheet must prompt for its password
 * (in the mode frozen at pick time) when it is next composed. Held
 * in the holder, not in sheet composition, so closing the sheet or
 * rotating during the check cannot lose the prompt. Stamped for
 * [PendingRestorePolicy] expiry/fingerprint revalidation (hunt8 A2):
 * confirming the password must restore the file that was checked,
 * not whatever the uri contains hours later.
 */
data class PendingEncryptedCheck(
    val uri: String,
    val replace: Boolean,
    val createdAtMs: Long = 0L,
    val sizeBytes: Long? = null,
    val modifiedMs: Long? = null,
    val contentHash: String? = null,
)

/**
 * Terminal result of a holder process, held until the shell can show
 * it unlocked. Replaces result callbacks bound to the sheet
 * composition that started the process: those closed whichever sheet
 * was open at completion (including one reopened from the banner)
 * and toasted over the app-lock gate. The shell consumes this once,
 * only while unlocked, and never dismisses the sheet for it.
 */
data class ProcessNotice(
    val kind: ProcessKind,
    val success: Boolean,
    /** Titles exported/restored on success. */
    val count: Int = 0,
    /** Restore entries skipped while parsing. */
    val skipped: Int = 0,
    val deletionsKept: Int = 0,
    val ambiguousKept: Int = 0,
    /** Data landed but a post-commit step failed. */
    val warning: Boolean = false,
    /** Export was the full ZIP variant (success wording). */
    val fullBackup: Boolean = false,
    /** Failure detail, already localized where the holder knows how. */
    val message: String? = null,
    /** A cancel accepted before the commit point (hunt8 D6). */
    val cancelled: Boolean = false,
    /**
     * Rendered catalog file waiting for its share sheet (hunt8 D6):
     * the shell launches the chooser only while unlocked/foreground,
     * instead of the render job popping it over the app-lock gate.
     */
    val sharePath: String? = null,
) {
    /** True when this notice should open a catalog share sheet. */
    val isCatalogShare: Boolean
        get() = success && !cancelled && sharePath != null &&
            (kind == ProcessKind.EXPORT_PDF || kind == ProcessKind.EXPORT_CSV)
}
