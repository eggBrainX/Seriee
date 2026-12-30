package com.seriee.app.feature.backup

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.seriee.app.BackupImportResult
import com.seriee.app.R
import com.seriee.app.data.AniListListClient
import com.seriee.app.data.AutomationConfig
import com.seriee.app.data.AutoBackupInterval
import com.seriee.app.data.AutoBackupRules
import com.seriee.app.data.BackupArchiveException
import com.seriee.app.data.BackupSettingsSnapshot
import com.seriee.app.data.BackupCrypto
import com.seriee.app.data.BackupCryptoFormatException
import com.seriee.app.data.BackupPasswordException
import com.seriee.app.data.BackupTooLargeException
import com.seriee.app.data.BackupDataTooLargeException
import com.seriee.app.data.BackupMergeOutcome
import com.seriee.app.data.BackupExportException
import com.seriee.app.data.BackupExportRefusal
import com.seriee.app.data.CustomThemeExtras
import com.seriee.app.data.FileImportParsers
import com.seriee.app.data.ImportError
import com.seriee.app.data.ImportException
import com.seriee.app.data.ImportMapper
import com.seriee.app.data.ImportMode
import com.seriee.app.data.ImportPhase
import com.seriee.app.data.ImportSource
import com.seriee.app.data.ImportUiState
import com.seriee.app.data.LibraryLoadIssue
import com.seriee.app.data.MalXmlParser
import com.seriee.app.data.SimklImportClient
import com.seriee.app.data.TraktImportClient
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MigrationSendPhase
import com.seriee.app.data.ParsedBackup
import com.seriee.app.data.PendingEncryptedCheck
import com.seriee.app.data.PendingReplacePreview
import com.seriee.app.data.PendingRestorePolicy
import com.seriee.app.data.ProcessCommitGate
import com.seriee.app.data.ProcessGuard
import com.seriee.app.data.ProcessNotice
import com.seriee.app.data.ProcessKind
import com.seriee.app.data.ProcessProgressUnit
import com.seriee.app.data.ProcessProgressThrottle
import com.seriee.app.data.ProcessStatusState
import com.seriee.app.data.ProcessStep
import com.seriee.app.data.PosterLanguage
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.StagedBackup
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchHistoryRules
import com.seriee.app.data.mergeBackupItemsWithSummary
import com.seriee.app.data.planFullBackupExportDetailed
import com.seriee.app.data.recoverInterruptedRestore
import com.seriee.app.data.readBackupJsonForPreview
import com.seriee.app.data.RestoreConcurrentModificationException
import com.seriee.app.data.readPlainBackup
import com.seriee.app.data.stageBackupArchive
import com.seriee.app.data.validatePlainBackupExportSize
import com.seriee.app.data.writeFullBackupArchive
import com.seriee.app.feature.settings.SettingsStateHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Backup/export/import and auto-backup extracted from SerieeViewModel
 * (tech-stack Task 4). Owns import UI state, auto-backup preferences and
 * runner, plain/full backup export, and the staged all-or-nothing restore.
 * Core library state stays in the ViewModel: it is read through the
 * providers and replaced through [onRestored] / [commitItems] callbacks
 * at exactly the points the former inline code mutated it.
 */
internal class BackupImportHolder(
    private val repo: SerieeRepository,
    private val app: Application,
    private val scope: CoroutineScope,
    private val settings: SettingsStateHolder,
    private val itemsProvider: () -> List<MediaItem>,
    private val historyProvider: () -> List<WatchEvent>,
    private val isLoadedProvider: () -> Boolean,
    private val loadIssueProvider: () -> LibraryLoadIssue?,
    private val commitItems: (List<MediaItem>) -> Unit,
    private val onRestored: (finalItems: List<MediaItem>, restoredHistory: List<WatchEvent>) -> Unit,
    private val clearHistory: () -> Unit = {},
    /** Replace-import commit: items + history clear in ONE store
     *  transaction (hunt9 M7), so a crash cannot leave the new library
     *  with the old history. Null falls back to the two-step path. */
    private val commitReplaceItems: ((List<MediaItem>) -> Unit)? = null,
    /**
     * Work owned outside this holder that also owns the library/files
     * (hunt8 A1/A11): a QR-migration transfer/apply archiving or
     * replacing poster/theme files, and an automation pass committing
     * library edits. Holder processes refuse to start against either;
     * the migration apply itself passes `fromMigration` to
     * [importBackup] so it is not refused by its own busy state.
     * Providers (not values) because the ViewModel builds this holder
     * before the migration/automation state they read.
     */
    private val migrationBusyProvider: () -> Boolean = { false },
    private val automationBusyProvider: () -> Boolean = { false },
    /**
     * Runs after a Replace restore applied the carried settings
     * snapshot (hunt8 A3), so the ViewModel can refresh caches the
     * snapshot writes behind its back (automation config).
     */
    private val onSettingsRestored: () -> Unit = {},
) {
    private val aniListClient = AniListListClient()
    private val traktClient = TraktImportClient()
    private val simklClient = SimklImportClient()

    var showBackupReminder by mutableStateOf(repo.loadPendingBackupPrompt())
        internal set

    private var importJob: Job? = null

    /**
     * Bumped whenever a new import fetch/session supersedes the old one.
     * The fetch clients block on HttpURLConnection and do not cooperate
     * with cancellation, so a cancelled fetch can still finish later;
     * its result is dropped unless its generation is still current.
     */
    private val importGeneration = java.util.concurrent.atomic.AtomicInteger(0)
    private val _importState = mutableStateOf(ImportUiState())
    val importState: ImportUiState get() = _importState.value

    /** True while a .json/.zip backup restore is running. */
    var backupImportInProgress by mutableStateOf(false)
        internal set
    private var backupImportJob: Job? = null

    /**
     * Generation owning [backupImportInProgress]/[backupImportJob], so
     * a finishing restore's `finally` can never clear the flags of
     * the next process (hunt7 A18).
     */
    private var backupImportGeneration = -1L

    /**
     * Shared process status (issue #535): restore, restore preview/check
     * and manual backup export publish their steps/percent here, in the
     * holder, so the state survives the backup sheet closing (the
     * global banner reads it) and rotation. Null when idle. Only one
     * reported process runs at a time; auto-backup and QR migration keep
     * their own reporting and never touch this.
     */
    var processStatus by mutableStateOf<ProcessStatusState?>(null)
        internal set
    private var processJob: Job? = null

    /**
     * Generation-token guard behind [processStatus]. Every terminal
     * path releases by generation BEFORE invoking its result callback:
     * the encrypted check's callback synchronously starts the restore,
     * and releasing after the callback made that restore fail with
     * "another restore is still running" against its own check.
     */
    private val processGuard = ProcessGuard()

    /**
     * Serializes guard ownership changes (begin/end/stale-clear)
     * against an external process entering its commit step (hunt8
     * C13): the generation check and the gate commit must be atomic
     * with respect to a new process replacing the gate, or a stale
     * catalog export could flip the next process to non-cancellable
     * Write. Monitor is reentrant; no path blocks inside it.
     */
    private val processOwnershipLock = Any()

    @Volatile
    private var processCancelRequested = false

    /**
     * Atomic cancel-vs-commit gate for the running process (hunt7 B):
     * recreated at every [beginProcess]; cancel and Write-entry both
     * decide through it, so they can never both win.
     */
    @Volatile
    private var processGate = ProcessCommitGate()

    @Volatile
    private var restoreDataCommitted = false

    private var progressThrottle = ProcessProgressThrottle()

    /**
     * Replace-preview result waiting for the sheet: uri + incoming title
     * count, stamped for expiry/fingerprint revalidation (hunt8 A2).
     * Held here so closing the sheet during the preview does not lose
     * the confirmation; it expires after [PendingRestorePolicy.TTL_MS]
     * (held password wiped with it) instead of describing a possibly
     * changed file for hours.
     */
    var pendingReplacePreview by mutableStateOf<PendingReplacePreview?>(null)
        internal set

    private var pendingReplaceExpiryJob: Job? = null
    private var pendingEncryptedExpiryJob: Job? = null

    /** One pending-confirm fingerprint revalidation at a time. */
    private var pendingConfirmInFlight = false

    private fun setPendingReplacePreview(pending: PendingReplacePreview) {
        pendingReplacePreview = pending
        pendingReplaceExpiryJob?.cancel()
        pendingReplaceExpiryJob = scope.launch {
            delay(PendingRestorePolicy.TTL_MS)
            if (pendingReplacePreview === pending) {
                pendingReplacePreview = null
                clearPendingReplacePassword()
            }
        }
    }

    /** Drops the pending Replace confirmation and its held password. */
    fun cancelPendingReplacePreview() {
        pendingReplaceExpiryJob?.cancel()
        pendingReplaceExpiryJob = null
        pendingReplacePreview = null
        clearPendingReplacePassword()
    }

    /**
     * Password for the pending Replace preview/confirmation, kept in
     * the holder (memory only, wiped on consume/cancel/failure) so
     * confirming Replace still has it after the preview — the sheet
     * used to wipe its copy right after starting the preview, which
     * made every encrypted Replace fail with "password required"
     * (hunt7 A2). Survives sheet close/rotation like the preview.
     */
    private var pendingReplacePassword: CharArray? = null

    /** Takes the held Replace password (caller owns wiping it). */
    fun consumePendingReplacePassword(): CharArray? =
        pendingReplacePassword.also { pendingReplacePassword = null }

    /** Drops and wipes the held Replace password (cancel/failure). */
    fun clearPendingReplacePassword() {
        pendingReplacePassword?.fill('\u0000')
        pendingReplacePassword = null
    }

    /**
     * Encrypted-check result waiting for the sheet to prompt for the
     * password (hunt7 A3): held here so closing the sheet or rotating
     * during the check does not lose it.
     */
    var pendingEncryptedCheck by mutableStateOf<PendingEncryptedCheck?>(null)
        internal set

    private fun setPendingEncryptedCheck(pending: PendingEncryptedCheck) {
        pendingEncryptedCheck = pending
        pendingEncryptedExpiryJob?.cancel()
        pendingEncryptedExpiryJob = scope.launch {
            delay(PendingRestorePolicy.TTL_MS)
            if (pendingEncryptedCheck === pending) {
                pendingEncryptedCheck = null
            }
        }
    }

    /** Drops the pending encrypted-check password prompt. */
    fun cancelPendingEncryptedCheck() {
        pendingEncryptedExpiryJob?.cancel()
        pendingEncryptedExpiryJob = null
        pendingEncryptedCheck = null
    }

    /**
     * Terminal process result waiting for the shell to show it while
     * unlocked (hunt7 A10): replaces sheet-bound result callbacks, so
     * a result never closes a reopened sheet or toasts over the
     * app-lock gate.
     */
    // A queue, not a single slot (hunt8 A10): a terminal result
    // produced behind the app-lock gate must not be overwritten by a
    // later busy rejection/result before unlock. The shell consumes
    // the head one at a time while unlocked.
    private var processNoticeQueue by mutableStateOf<List<ProcessNotice>>(emptyList())

    val pendingProcessNotice: ProcessNotice?
        get() = processNoticeQueue.firstOrNull()

    private fun enqueueProcessNotice(notice: ProcessNotice) {
        processNoticeQueue = processNoticeQueue + notice
    }

    fun consumePendingProcessNotice(): ProcessNotice? =
        processNoticeQueue.firstOrNull().also {
            if (it != null) processNoticeQueue = processNoticeQueue.drop(1)
        }

    /**
     * Posts a terminal notice for a process owned outside this holder
     * (PDF/CSV catalog export in the ViewModel, hunt8 D6), so its result
     * is shown by the shell while unlocked — never toasted from a sheet
     * composition that rotation, sheet close or re-lock already took.
     */
    internal fun postProcessNotice(notice: ProcessNotice) {
        enqueueProcessNotice(notice)
    }

    /** Acquires the guard and publishes [state]; returns the generation. */
    private fun beginProcess(state: ProcessStatusState): Long =
        synchronized(processOwnershipLock) {
            val generation = processGuard.tryAcquire()
                ?: error("process guard already held")
            processCancelRequested = false
            processGate = ProcessCommitGate()
            restoreDataCommitted = false
            progressThrottle = ProcessProgressThrottle()
            processStatus = state
            generation
        }

    /**
     * Releases the guard/status only if [generation] still owns them,
     * so a finishing process never clears the next process its result
     * callback already started.
     */
    private fun endProcess(generation: Long) {
        synchronized(processOwnershipLock) {
            if (!processGuard.release(generation)) return
            processStatus = null
            processJob = null
            processCancelRequested = false
        }
    }

    /**
     * Stale-guard recovery, run at every process entry point: if the
     * status is set but its owning job is gone or finished (cancelled
     * scope, recreation, a terminal path that never ran), the guard is
     * orphaned and clears instead of blocking restore/export forever.
     * A live job is never timed out, however long it runs.
     */
    private fun clearStaleProcess() {
        synchronized(processOwnershipLock) { clearStaleProcessLocked() }
    }

    private fun clearStaleProcessLocked() {
        // Only a completed job's guard is stale (hunt7 A18): a
        // cancelled job is inactive while it unwinds, and releasing
        // then would let the next process start into staging the old
        // cleanup/rollback is still deleting. No job at all while a
        // status is published is orphaned by definition.
        val job = processJob ?: backupImportJob
        if (processStatus != null &&
            processGuard.releaseIfStale(jobCompleted = job == null || job.isCompleted)
        ) {
            processStatus = null
            processJob = null
            processCancelRequested = false
        }
        if (backupImportInProgress && backupImportJob?.isCompleted == true) {
            backupImportInProgress = false
            backupImportJob = null
        }
    }

    /**
     * True while another library-owning operation blocks a new holder
     * process (hunt7 A4, hunt8 A1/A11): an import apply
     * committing/merging, an auto-backup archiving the library and its
     * files, a QR-migration transfer/apply reading or replacing those
     * files, or an automation pass committing edits. Starting a
     * restore/export against any of them could overwrite or archive a
     * mixed state. [excludeMigration] is only for the migration apply
     * itself, which is the migration busy state.
     */
    private fun libraryBusyWithOtherWork(
        excludeMigration: Boolean = false,
    ): Boolean =
        _importState.value.phase == ImportPhase.Applying ||
            autoBackupRunning.get() ||
            automationBusyProvider() ||
            (!excludeMigration && migrationBusyProvider())

    /** Localized busy wording for a refused holder process. */
    private fun busyMessage(): String = app.getString(
        when {
            autoBackupRunning.get() -> R.string.error_auto_backup_in_progress
            migrationBusyProvider() || automationBusyProvider() ->
                R.string.process_busy
            else -> R.string.error_import_in_progress
        }
    )

    /**
     * Size/mtime + content-hash fingerprint of a picked document
     * (hunt9 L12). The hash streams the whole file (capped); a file
     * too large to hash fully hashes head+tail+size. Nulls when the
     * provider cannot answer.
     */
    private fun queryUriFingerprint(
        context: Context,
        uri: Uri,
    ): Triple<Long?, Long?, String?> {
        fun query(columns: Array<String>): Pair<Long?, Long?>? =
            runCatching {
                context.contentResolver.query(uri, columns, null, null, null)
                    ?.use { cursor ->
                        if (!cursor.moveToFirst()) return@use null
                        fun longColumn(name: String): Long? {
                            val index = cursor.getColumnIndex(name)
                            return if (index >= 0 && !cursor.isNull(index)) {
                                cursor.getLong(index)
                            } else {
                                null
                            }
                        }
                        longColumn(android.provider.OpenableColumns.SIZE) to
                            longColumn("last_modified")
                    }
            }.getOrNull()
        // Some providers reject the last_modified column outright;
        // fall back to size alone rather than no fingerprint.
        val sizeModified = query(
            arrayOf(android.provider.OpenableColumns.SIZE, "last_modified")
        ) ?: query(arrayOf(android.provider.OpenableColumns.SIZE))
            ?: (null to null)
        val hash = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                var tail = ByteArray(0)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total <= MAX_FINGERPRINT_HASH_BYTES) {
                        digest.update(buffer, 0, read)
                    } else {
                        // Beyond the cap: keep only the tail window so
                        // the hash still binds size + head + tail.
                        tail = (tail + buffer.copyOf(read)).takeLast(64 * 1024)
                            .toByteArray()
                    }
                }
                if (total > MAX_FINGERPRINT_HASH_BYTES) {
                    digest.update(tail)
                    digest.update(total.toString().toByteArray(Charsets.US_ASCII))
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        }.getOrNull()
        return Triple(sizeModified.first, sizeModified.second, hash)
    }

    private fun pendingStaleNotice(kind: ProcessKind) {
        enqueueProcessNotice(ProcessNotice(
            kind = kind,
            success = false,
            message = app.getString(R.string.error_restore_preview_stale),
        ))
    }

    /**
     * Confirms the pending Replace preview (hunt8 A1/A2/A7). Busy
     * (migration/automation/auto-backup/import-apply/process) refuses
     * WITHOUT consuming the confirmation or its held password, so the
     * user can confirm again when the other work finishes; an expired
     * or fingerprint-changed file drops the confirmation with a
     * stale notice instead of replacing from a file the dialog never
     * described. The fingerprint query runs on IO; consumption and
     * the restore start happen in one main-thread block after it, so
     * no busy work can slip between the check and the start.
     */
    fun confirmPendingReplacePreview(context: Context): PendingConfirmResult {
        val pending = pendingReplacePreview
            ?: return PendingConfirmResult.Stale
        if (pendingConfirmInFlight) return PendingConfirmResult.Busy
        if (PendingRestorePolicy.isExpired(
                pending.createdAtMs, System.currentTimeMillis()
            )
        ) {
            cancelPendingReplacePreview()
            pendingStaleNotice(ProcessKind.RESTORE_PREVIEW)
            return PendingConfirmResult.Stale
        }
        clearStaleProcess()
        if (processStatus != null || libraryBusyWithOtherWork()) {
            enqueueProcessNotice(ProcessNotice(
                kind = ProcessKind.RESTORE,
                success = false,
                message = busyMessage(),
            ))
            return PendingConfirmResult.Busy
        }
        pendingConfirmInFlight = true
        scope.launch {
            try {
                val (size, modified, hash) = withContext(Dispatchers.IO) {
                    queryUriFingerprint(context, Uri.parse(pending.uri))
                }
                if (pendingReplacePreview !== pending) return@launch
                when {
                    PendingRestorePolicy.isExpired(
                        pending.createdAtMs, System.currentTimeMillis()
                    ) || !PendingRestorePolicy.fingerprintMatches(
                        pending.sizeBytes, pending.modifiedMs, size, modified,
                        pending.contentHash, hash
                    ) -> {
                        cancelPendingReplacePreview()
                        pendingStaleNotice(ProcessKind.RESTORE_PREVIEW)
                    }
                    processStatus != null || libraryBusyWithOtherWork() -> {
                        // Keep the confirmation + password for a retry.
                        enqueueProcessNotice(ProcessNotice(
                            kind = ProcessKind.RESTORE,
                            success = false,
                            message = busyMessage(),
                        ))
                    }
                    else -> {
                        pendingReplaceExpiryJob?.cancel()
                        pendingReplacePreview = null
                        importBackup(
                            context,
                            Uri.parse(pending.uri),
                            replace = true,
                            password = consumePendingReplacePassword(),
                        )
                    }
                }
            } finally {
                pendingConfirmInFlight = false
            }
        }
        return PendingConfirmResult.Accepted
    }

    /**
     * Confirms the pending encrypted-check prompt with the typed
     * [password] (hunt8 A1/A2/A7): same busy-keeps-pending and
     * expiry/fingerprint rules as [confirmPendingReplacePreview].
     * On [PendingConfirmResult.Busy] the caller keeps the typed
     * password; this function wipes its copy in every outcome except
     * handing it to the preview/restore it starts.
     */
    fun confirmPendingEncryptedCheck(
        context: Context,
        password: CharArray,
    ): PendingConfirmResult {
        val pending = pendingEncryptedCheck
        if (pending == null) {
            password.fill('\u0000')
            return PendingConfirmResult.Stale
        }
        if (pendingConfirmInFlight) {
            password.fill('\u0000')
            return PendingConfirmResult.Busy
        }
        if (PendingRestorePolicy.isExpired(
                pending.createdAtMs, System.currentTimeMillis()
            )
        ) {
            password.fill('\u0000')
            cancelPendingEncryptedCheck()
            pendingStaleNotice(ProcessKind.RESTORE_PREVIEW)
            return PendingConfirmResult.Stale
        }
        clearStaleProcess()
        if (processStatus != null || libraryBusyWithOtherWork()) {
            password.fill('\u0000')
            enqueueProcessNotice(ProcessNotice(
                kind = ProcessKind.RESTORE,
                success = false,
                message = busyMessage(),
            ))
            return PendingConfirmResult.Busy
        }
        pendingConfirmInFlight = true
        scope.launch {
            try {
                val (size, modified, hash) = withContext(Dispatchers.IO) {
                    queryUriFingerprint(context, Uri.parse(pending.uri))
                }
                if (pendingEncryptedCheck !== pending) {
                    password.fill('\u0000')
                    return@launch
                }
                when {
                    PendingRestorePolicy.isExpired(
                        pending.createdAtMs, System.currentTimeMillis()
                    ) || !PendingRestorePolicy.fingerprintMatches(
                        pending.sizeBytes, pending.modifiedMs, size, modified,
                        pending.contentHash, hash
                    ) -> {
                        password.fill('\u0000')
                        cancelPendingEncryptedCheck()
                        pendingStaleNotice(ProcessKind.RESTORE_PREVIEW)
                    }
                    processStatus != null || libraryBusyWithOtherWork() -> {
                        password.fill('\u0000')
                        enqueueProcessNotice(ProcessNotice(
                            kind = ProcessKind.RESTORE,
                            success = false,
                            message = busyMessage(),
                        ))
                    }
                    else -> {
                        pendingEncryptedExpiryJob?.cancel()
                        pendingEncryptedCheck = null
                        if (pending.replace) {
                            startPreviewBackupTitleCount(
                                context, Uri.parse(pending.uri), password
                            )
                        } else {
                            importBackup(
                                context,
                                Uri.parse(pending.uri),
                                replace = false,
                                password = password,
                            )
                        }
                    }
                }
            } finally {
                pendingConfirmInFlight = false
            }
        }
        return PendingConfirmResult.Accepted
    }

    private fun updateProcess(transform: (ProcessStatusState) -> ProcessStatusState) {
        val before = processStatus ?: return
        val after = transform(before)
        // A step change starts a fresh percent scale (hunt7 A14).
        if (after.currentStep != before.currentStep) progressThrottle.reset()
        processStatus = after
    }

    /** Cancellation checkpoint for blocking IO loops. */
    private fun processCheckpoint() {
        if (processCancelRequested) throw CancellationException("process cancelled")
    }

    /**
     * Byte-progress report from IO loops: throttled, and doubles as the
     * cancellation checkpoint so a cancel stops a long copy/decrypt
     * promptly instead of at the next coroutine suspension point.
     */
    private fun reportProcessBytes(doneBytes: Long, totalBytes: Long?) {
        processCheckpoint()
        if (progressThrottle.shouldReport(doneBytes, totalBytes)) {
            updateProcess { it.withProgress(doneBytes, totalBytes) }
        }
    }

    /**
     * Explicit safe cancel: only while the current step allows it
     * (restore Apply and export Write flip cancellable off first).
     * Returns true when a cancel was actually requested.
     */
    fun cancelProcess(): Boolean {
        // A banner whose job already died must still be dismissible:
        // cancelling it clears the stale guard (recovery path). A job
        // still unwinding keeps its guard (hunt7 A18): repeated taps
        // only re-report the cancelling state.
        val hadStatus = processStatus != null
        clearStaleProcess()
        val state = processStatus ?: return hadStatus
        if (state.cancelling) return true
        if (!state.cancellable) return false
        // Atomic against Write-entry (hunt7 B): if the write already
        // committed, this cancel loses even if the card had not yet
        // recomposed with cancellable=false.
        if (!processGate.requestCancel()) return false
        processCancelRequested = true
        // Visible cancelling state (hunt7 A16): a blocking provider
        // call cannot be force-killed, so the card/banner must show
        // the cancel was accepted while the job unwinds.
        updateProcess { it.withCancelling() }
        (processJob ?: backupImportJob)?.cancel()
        return true
    }

    /**
     * Enters the non-cancellable commit point (export/PDF/CSV Write)
     * atomically against [cancelProcess] (hunt7 B): throws
     * [CancellationException] when a cancel was already accepted, so
     * the destination is never touched; otherwise flips the card to
     * [step] with cancel off and later cancels are refused.
     */
    internal fun enterProcessCommitStep(
        step: ProcessStep,
        totalBytes: Long? = null,
    ) {
        if (!processGate.tryCommit()) {
            throw CancellationException("process cancelled before write")
        }
        updateProcess {
            it.advanceTo(step, totalBytes = totalBytes, cancellable = false)
        }
    }

    /**
     * Guarded-process entry for work owned outside this holder
     * (PDF/CSV catalog export in the ViewModel, hunt7 B): acquires the
     * same guard + status card/banner as restore/backup export, so a
     * catalog export can never overlap a restore and closing the sheet
     * or rotating never kills it invisibly. Returns the generation,
     * or null when another process is already running.
     */
    internal fun tryBeginExternalProcess(state: ProcessStatusState): Long? {
        clearStaleProcess()
        // Catalog exports share the guard (hunt7 B) and the busy rules
        // (hunt8 A1/A11): never render/share against a migration,
        // automation pass, auto-backup or import apply either.
        if (processStatus != null || libraryBusyWithOtherWork()) return null
        return beginProcess(state)
    }

    /**
     * Commit point for an external (catalog) process, generation-
     * checked (hunt8 C13): if this process's guard was stale-cleared
     * before its job registered and another process has since begun,
     * entering Write must abort this export — never flip the other
     * process to non-cancellable Write or throw from its gate. The
     * check + commit are atomic against begin/end/stale-clear.
     */
    internal fun enterExternalProcessCommitStep(
        generation: Long,
        step: ProcessStep,
    ) {
        synchronized(processOwnershipLock) {
            if (processGuard.activeGeneration != generation) {
                throw CancellationException(
                    "external process superseded before write"
                )
            }
            enterProcessCommitStep(step)
        }
    }

    internal fun registerExternalProcessJob(generation: Long, job: Job) {
        synchronized(processOwnershipLock) {
            if (processGuard.activeGeneration == generation) {
                processJob = job
            } else {
                // Guard already stale-cleared (job was not yet
                // registered when recovery ran): this export no
                // longer owns the process slot, so stop it before
                // it can reach Write (hunt8 C13).
                job.cancel()
            }
        }
    }

    internal fun updateExternalProcess(
        generation: Long,
        transform: (ProcessStatusState) -> ProcessStatusState,
    ) {
        if (processGuard.activeGeneration == generation) updateProcess(transform)
    }

    internal fun endExternalProcess(generation: Long) = endProcess(generation)

    /** True while any guarded process (incl. PDF/CSV) is running. */
    internal val isProcessRunning: Boolean
        get() {
            clearStaleProcess()
            return processStatus != null
        }

    /** Source size via SAF, for honest determinate percent; null if unknown. */
    /** Raw document size including 0 (queryUriSize hides 0 as null). */
    private fun queryUriSizeRaw(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(
            uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
        }
    }.getOrNull()

    /**
     * Removes a picker-created empty export destination after a
     * cancel/failure (hunt8 A8): a 0-byte file must not look like a
     * real backup. Only deletes when the document is still empty
     * AND was not a non-empty pre-existing file the user picked to
     * overwrite (that file is already the user's; deleting it would
     * compound the failure).
     */
    private fun deleteEmptyExportDestination(
        context: Context,
        uri: Uri,
        initialSize: Long?,
    ) {
        if (initialSize != null && initialSize > 0L) return
        if (queryUriSizeRaw(context, uri) != 0L) return
        runCatching {
            android.provider.DocumentsContract.deleteDocument(
                context.contentResolver, uri
            )
        }
    }

    private fun queryUriSize(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(
            uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) {
                cursor.getLong(0).takeIf { it > 0 }
            } else {
                null
            }
        }
    }.getOrNull()

    /** Counting wrapper so staging/preview reads report source bytes. */
    private inner class CountingInputStream(
        private val delegate: java.io.InputStream,
        private val totalBytes: Long?,
    ) : java.io.InputStream() {
        private var done = 0L
        override fun read(): Int {
            val value = delegate.read()
            if (value >= 0) reportProcessBytes(++done, totalBytes)
            return value
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val count = delegate.read(buffer, offset, length)
            if (count > 0) {
                done += count
                reportProcessBytes(done, totalBytes)
            }
            return count
        }
        override fun close() = delegate.close()
    }

    fun dismissBackupReminder() {
        repo.savePendingBackupPrompt(false)
        showBackupReminder = false
    }

    internal fun maybeTriggerBackupReminder(itemCount: Int, importedDelta: Int = 0) {
        if (showBackupReminder || repo.loadPendingBackupPrompt()) return
        val sevenDaysMs = 7L * 86_400_000L
        val lastBackup = repo.loadLastBackupAt()
        val nowMs = System.currentTimeMillis()
        // A future stamp (clock moved backwards) must not silence the
        // reminder until that date either.
        val backupIsStale = lastBackup == 0L || lastBackup > nowMs ||
            (nowMs - lastBackup) > sevenDaysMs
        if (!backupIsStale) return
        val sinceLastPrompt = itemCount - repo.loadBackupPromptedAtCount()
        val enoughNewItems = itemCount >= 10 && sinceLastPrompt >= 10
        if (importedDelta >= 3 || enoughNewItems) {
            repo.savePendingBackupPrompt(true)
            repo.saveBackupPromptedAtCount(itemCount)
            showBackupReminder = true
        }
    }

    // F2: automatic backup state. Declared before `init` on purpose: the
    // load coroutine below can complete and reach onDataLoaded ->
    // maybeAutoBackup before the constructor has run initializers that
    // sit after the init block, and reading a not-yet-initialized
    // delegate there crashes the process (#154 follow-up).
    var autoBackupEnabled by mutableStateOf(repo.loadAutoBackupEnabled())
        internal set
    var autoBackupFolderUri by mutableStateOf(repo.loadAutoBackupFolderUri())
        internal set
    var autoBackupInterval by mutableStateOf(repo.loadAutoBackupInterval())
        internal set

    /** Consecutive failed runs; the backup sheet warns once this repeats. */
    var autoBackupFailureCount by mutableStateOf(repo.loadAutoBackupFailureCount())
        internal set

    /**
     * True when the latest auto-backup run could only write the JSON-only
     * fallback (the full archive exceeded the restore limits, so posters/
     * theme/settings were left out). Surfaced in the backup sheet instead
     * of silently downgrading protection; cleared by a full-archive run.
     */
    var autoBackupJsonOnlyFallback by mutableStateOf(false)
        internal set

    /** Files the latest full/auto backup skipped (unsafe name/symlink/
     *  duplicate) instead of failing the whole export (hunt9 M8);
     *  surfaced in the backup sheet so "full" is never silently partial. */
    var backupSkippedFileCount by mutableStateOf(0)
        internal set

    /**
     * True when the latest restore landed but a post-commit step (theme,
     * extras, settings, in-memory swap) failed. The restore still reports
     * success — the data is in — with this warning beside it.
     */
    var restorePostCommitWarning by mutableStateOf(false)
        internal set

    /**
     * Whether automatic backups are password-encrypted (issue #405).
     * Starts false and is refreshed when the backup sheet opens:
     * reading it resolves the SecretStore (Keystore + blocking read),
     * which must stay off the startup path.
     */
    var autoBackupPasswordSet by mutableStateOf(false)
        internal set

    // Password reads/writes run strictly in call order: an unsequenced
    // set-then-remove (or a slow refresh landing after a set) could
    // otherwise leave the UI state disagreeing with what is stored.
    private var autoBackupPasswordJob: Job? = null

    private fun launchAutoBackupPasswordOp(block: suspend () -> Unit) {
        val previous = autoBackupPasswordJob
        autoBackupPasswordJob = scope.launch {
            previous?.join()
            block()
        }
    }

    fun refreshAutoBackupPasswordState() {
        launchAutoBackupPasswordOp {
            val set = withContext(Dispatchers.IO) {
                repo.loadAutoBackupPassword().isNotEmpty() ||
                    repo.autoBackupPasswordUnreadable()
            }
            autoBackupPasswordSet = set
        }
    }

    /** Sets (or with null/empty, removes) the auto-backup password. */
    fun setAutoBackupPassword(password: String?) {
        launchAutoBackupPasswordOp {
            withContext(Dispatchers.IO) {
                // Rotation waits out an in-flight run (hunt10 L8): the
                // run encrypts with the password it started with, and
                // the UI state flips only once the new one is stored,
                // so a backup never silently lands under a password
                // the UI already claims was replaced.
                while (autoBackupRunning.get()) delay(200)
                repo.saveAutoBackupPassword(password.orEmpty())
            }
            autoBackupPasswordSet = !password.isNullOrEmpty()
        }
    }

    private val autoBackupRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    /** UI mirror of [autoBackupRunning]: auto-backup controls lock while it runs. */
    var autoBackupRunningState by mutableStateOf(false)
        internal set

    private val constructedAtMs = System.currentTimeMillis()

    init {
        // Sweep temp files left behind by a process death: decrypted
        // backups mid-restore (issue #461), the plain archive/export
        // temps an encrypted full export builds before encrypting, and
        // encrypted QR-migration receive/send temps (hunt7 B).
        // Only files older than this
        // holder are touched, so a temp created by a restore started
        // after construction can never be swept from under it.
        scope.launch(Dispatchers.IO) {
            listOf(app.filesDir.resolve(".decrypted-backup"), app.cacheDir)
                .forEach { dir ->
                    runCatching {
                        dir.listFiles()?.forEach { file ->
                            if ((file.name.startsWith("seriee-decrypted-") ||
                                    file.name.startsWith("seriee-backup-") ||
                                    file.name.startsWith("seriee-migration-") ||
                                    file.name.startsWith("seriee-export-")) &&
                                file.lastModified() < constructedAtMs
                            ) {
                                file.delete()
                            }
                        }
                    }
                }
        }
    }

    /**
     * Restore method chosen in the backup sheet. Lives here, not in
     * rememberSaveable: it survives rotation with the ViewModel (#187) but
     * is reset every time the sheet is opened, so Replace can never stay
     * silently selected from a previous session (issue #291).
     */
    var restoreReplaceMode by mutableStateOf(false)
        internal set

    fun setRestoreReplaceMode(value: Boolean) {
        restoreReplaceMode = value
    }

    fun resetRestoreMode() {
        restoreReplaceMode = false
    }

    fun beginImport() {
        // A committing apply owns the library until it lands; a new
        // session must not reset its state from underneath it.
        if (_importState.value.applyCommitting) return
        importGeneration.incrementAndGet()
        importJob?.cancel()
        // Replace never persists across import sessions (same rule as the
        // backup-restore sheet, issue #291): every session starts on Merge.
        _importState.value = ImportUiState(source = _importState.value.source)
    }

    fun setImportSource(source: ImportSource) {
        if (_importState.value.phase == ImportPhase.Applying) return
        importGeneration.incrementAndGet()
        importJob?.cancel()
        _importState.value = _importState.value.copy(
            source = source,
            phase = ImportPhase.Idle,
            fileName = "",
            preview = null,
            result = null,
            error = null
        )
    }

    fun setImportMode(mode: ImportMode) {
        if (_importState.value.phase == ImportPhase.Applying) return
        _importState.value = _importState.value.copy(mode = mode)
    }

    fun fetchAniList(username: String) {
        val generation = importGeneration.incrementAndGet()
        importJob?.cancel()
        _importState.value = _importState.value.copy(
            phase = ImportPhase.Loading,
            preview = null,
            result = null,
            error = null
        )
        importJob = scope.launch {
            try {
                val fetched = aniListClient.fetchResult(username)
                val mapped = ImportMapper.fromAniList(fetched.entries)
                if (generation != importGeneration.get()) return@launch
                if (mapped.isEmpty()) throw ImportException(ImportError.ListPrivateOrEmpty)
                val preview = withContext(Dispatchers.Default) {
                    ImportMapper.preview(
                        mapped, itemsProvider(), truncated = fetched.truncated
                    )
                }
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.Preview,
                    preview = preview
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = e.error)
            } catch (e: Exception) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = ImportError.Unknown)
            }
        }
    }

    fun fetchTrakt(username: String) {
        val generation = importGeneration.incrementAndGet()
        importJob?.cancel()
        _importState.value = _importState.value.copy(
            phase = ImportPhase.Loading,
            preview = null,
            result = null,
            error = null
        )
        importJob = scope.launch {
            try {
                val fetched = traktClient.fetchResult(username, repo.loadTraktClientId())
                val mapped = ImportMapper.fromTrakt(fetched.entries)
                if (generation != importGeneration.get()) return@launch
                if (mapped.isEmpty()) throw ImportException(ImportError.ListPrivateOrEmpty)
                val preview = withContext(Dispatchers.Default) {
                    ImportMapper.preview(
                        mapped, itemsProvider(), truncated = fetched.truncated
                    )
                }
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.Preview,
                    preview = preview
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = e.error)
            } catch (e: Exception) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = ImportError.Unknown)
            }
        }
    }

    fun fetchSimkl() {
        val generation = importGeneration.incrementAndGet()
        importJob?.cancel()
        _importState.value = _importState.value.copy(
            phase = ImportPhase.Loading,
            preview = null,
            result = null,
            error = null
        )
        importJob = scope.launch {
            try {
                val fetched = simklClient.fetchResult(
                    repo.loadSimklClientId(), repo.loadSimklToken()
                )
                val mapped = ImportMapper.fromSimkl(fetched.entries)
                if (generation != importGeneration.get()) return@launch
                if (mapped.isEmpty()) throw ImportException(ImportError.ListPrivateOrEmpty)
                val preview = withContext(Dispatchers.Default) {
                    ImportMapper.preview(
                        mapped, itemsProvider(), truncated = fetched.truncated
                    )
                }
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.Preview,
                    preview = preview
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = e.error)
            } catch (e: Exception) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = ImportError.Unknown)
            }
        }
    }

    fun loadMalFile(context: Context, uri: Uri, displayName: String) {
        val generation = importGeneration.incrementAndGet()
        importJob?.cancel()
        _importState.value = _importState.value.copy(
            phase = ImportPhase.Loading,
            fileName = displayName,
            preview = null,
            result = null,
            error = null
        )
        importJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use {
                        it.readPlainBackup(MalXmlParser.MAX_BYTES)
                    } ?: throw ImportException(ImportError.FileInvalid)
                    ImportMapper.fromMal(MalXmlParser.parseBytes(bytes))
                }
                if (generation != importGeneration.get()) return@launch
                if (result.isEmpty()) throw ImportException(ImportError.NoEntries)
                val preview = withContext(Dispatchers.Default) {
                    ImportMapper.preview(result, itemsProvider())
                }
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.Preview,
                    preview = preview
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = e.error)
            } catch (e: Exception) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = ImportError.FileInvalid)
            }
        }
    }

    /**
     * File-based sources (#406): Letterboxd export zip/CSV, IMDb CSV and
     * MyDramaList CSV/saved HTML, plus the existing MAL XML route. All
     * parsing is on-device with the same size bound; the preview/merge/
     * replace flow afterwards is shared.
     */
    fun loadImportFile(context: Context, uri: Uri, displayName: String) {
        val generation = importGeneration.incrementAndGet()
        val source = _importState.value.source
        importJob?.cancel()
        _importState.value = _importState.value.copy(
            phase = ImportPhase.Loading,
            fileName = displayName,
            preview = null,
            result = null,
            error = null
        )
        importJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use {
                        it.readPlainBackup(MalXmlParser.MAX_BYTES)
                    } ?: throw ImportException(ImportError.FileInvalid)
                    when (source) {
                        ImportSource.MyAnimeList ->
                            com.seriee.app.data.ImportFetchResult(
                                ImportMapper.fromMal(MalXmlParser.parseBytes(bytes))
                            )
                        ImportSource.Letterboxd ->
                            FileImportParsers.parseLetterboxdResult(bytes, displayName)
                        ImportSource.IMDb ->
                            FileImportParsers.parseImdbResult(bytes)
                        ImportSource.MyDramaList ->
                            FileImportParsers.parseMyDramaListResult(bytes, displayName)
                        ImportSource.AniList, ImportSource.Trakt, ImportSource.Simkl ->
                            throw ImportException(ImportError.FileInvalid)
                    }
                }
                if (generation != importGeneration.get()) return@launch
                if (result.entries.isEmpty()) throw ImportException(ImportError.NoEntries)
                val preview = withContext(Dispatchers.Default) {
                    ImportMapper.preview(
                        result.entries, itemsProvider(), truncated = result.truncated
                    )
                }
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.Preview,
                    preview = preview
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = e.error)
            } catch (e: Exception) {
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = ImportError.FileInvalid)
            }
        }
    }

    /**
     * Applies the previewed import off the main thread (loading audit
     * A6): merge/replace computation and reminder work run on IO with
     * entry progress, and only the library commit itself hops back to
     * Main. Cancelling before the commit point leaves the library and
     * its reminders untouched and returns to the preview; once
     * committing starts the apply runs to completion under
     * [NonCancellable] and cancel is no longer offered.
     */
    fun applyImport() {
        val state = _importState.value
        val preview = state.preview ?: return
        if (state.phase == ImportPhase.Applying) return
        // Guard coverage (hunt7 A4): applying against a library/files
        // mid-restore (or mid auto-backup archive) could commit a
        // pre-restore snapshot over the restored library. Refuse and
        // keep the preview so the user can retry when it finishes.
        clearStaleProcess()
        if (processStatus != null || libraryBusyWithOtherWork()) {
            _importState.value = state.copy(error = ImportError.ProcessBusy)
            return
        }
        val mode = state.mode
        val existing = itemsProvider()
        val generation = importGeneration.incrementAndGet()
        importJob?.cancel()
        _importState.value = state.copy(
            phase = ImportPhase.Applying,
            error = null,
            applyDone = 0,
            applyTotal = preview.entries.size,
            applyCommitting = false
        )
        importJob = scope.launch {
            var lastReported = -1
            fun report(done: Int, total: Int) {
                // Throttle state writes (and TalkBack live-region
                // announcements) to whole-percent steps.
                val percent = if (total <= 0) 100 else done * 100 / total
                if (percent == lastReported && done < total) return
                lastReported = percent
                if (generation == importGeneration.get()) {
                    _importState.value = _importState.value.copy(
                        applyDone = done,
                        applyTotal = total
                    )
                }
            }
            try {
                // Version-guarded apply (hunt9 M7): merge against the
                // newest stored snapshot; if the library changed while
                // merging, re-merge against the fresh snapshot (Merge)
                // or abort back to the preview (Replace) instead of
                // silently overwriting the concurrent edit.
                var attempt = 0
                var computed: Pair<List<MediaItem>, com.seriee.app.data.ImportResult>? = null
                while (computed == null) {
                    attempt++
                    val (snapshot, snapshotVersion) =
                        withContext(Dispatchers.IO) { repo.loadItemsWithVersion() }
                    val candidate = withContext(Dispatchers.IO) {
                        val job = currentCoroutineContext()
                        val progress: (Int, Int) -> Unit = { done, total ->
                            job.ensureActive()
                            report(done, total)
                        }
                        if (mode == ImportMode.Replace) {
                            ImportMapper.replace(preview.entries, progress)
                        } else {
                            ImportMapper.merge(preview.entries, snapshot, progress)
                        }
                    }
                    if (repo.itemsVersion() == snapshotVersion) {
                        computed = candidate
                    } else if (mode == ImportMode.Replace || attempt >= 3) {
                        throw ImportException(ImportError.LibraryChanged)
                    }
                    // Merge + changed: loop and re-merge fresh.
                }
                val (finalItems, result) = computed!!
                // Commit point. Reminder cancels for a replaced library
                // deliberately happen only now, after the commit: a
                // pre-commit cancel must not strip alarms from a
                // library that is still current.
                val reminderCancels = if (mode == ImportMode.Replace) {
                    existing.filter { it.reminderEnabled }
                } else {
                    emptyList()
                }
                val reminderSchedules = finalItems.filter { it.reminderEnabled }
                val reminderTotal = reminderCancels.size + reminderSchedules.size
                withContext(NonCancellable) {
                    if (generation == importGeneration.get()) {
                        _importState.value = _importState.value.copy(
                            applyCommitting = true,
                            applyDone = preview.entries.size,
                            applyTotal = preview.entries.size + reminderTotal
                        )
                    }
                    if (mode == ImportMode.Replace && commitReplaceItems != null) {
                        // Items + cleared history land together.
                        commitReplaceItems.invoke(finalItems)
                    } else {
                        commitItems(finalItems)
                        if (mode == ImportMode.Replace) {
                            // History entries snapshot the replaced
                            // library's titles; keeping them would point
                            // the timeline at a library that no longer
                            // exists. Theme/settings/streak are not
                            // carried by an import and stay untouched.
                            clearHistory()
                        }
                    }
                    withContext(Dispatchers.IO) {
                        var done = preview.entries.size
                        val total = preview.entries.size + reminderTotal
                        reminderCancels.forEach { old ->
                            com.seriee.app.reminder.ReminderScheduler
                                .cancelReminder(app, old.id)
                            report(++done, total)
                        }
                        reminderSchedules.forEach { item ->
                            com.seriee.app.reminder.ReminderScheduler
                                .scheduleReminder(app, item)
                            report(++done, total)
                        }
                    }
                }
                if (generation != importGeneration.get()) return@launch
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.Done,
                    preview = null,
                    result = result,
                    applyDone = 0,
                    applyTotal = 0,
                    applyCommitting = false
                )
                maybeTriggerBackupReminder(
                    itemsProvider().size, importedDelta = result.added
                )
            } catch (error: CancellationException) {
                // Pre-commit cancel: nothing was committed, so the
                // preview is still valid and the user can retry.
                if (generation == importGeneration.get() &&
                    !_importState.value.applyCommitting
                ) {
                    _importState.value = _importState.value.copy(
                        phase = ImportPhase.Preview,
                        error = ImportError.Cancelled,
                        applyDone = 0,
                        applyTotal = 0,
                        applyCommitting = false
                    )
                }
                throw error
            } catch (error: Exception) {
                if (generation == importGeneration.get()) {
                    _importState.value = _importState.value.copy(
                        phase = if (_importState.value.applyCommitting) {
                            ImportPhase.Error
                        } else {
                            ImportPhase.Preview
                        },
                        error = (error as? ImportException)?.error
                            ?: ImportError.Unknown,
                        applyDone = 0,
                        applyTotal = 0,
                        applyCommitting = false
                    )
                }
            }
        }
    }

    /** Cancels an in-flight apply, but only before its commit point. */
    fun cancelImportApply() {
        val state = _importState.value
        if (state.phase != ImportPhase.Applying || state.applyCommitting) return
        importJob?.cancel()
    }

    fun dismissImport() {
        // A committing apply cannot be dismissed out from under its
        // commit; the sheet blocks dismissal too, this is the guard
        // for every other caller.
        if (_importState.value.applyCommitting) return
        importGeneration.incrementAndGet()
        importJob?.cancel()
        _importState.value = ImportUiState(source = _importState.value.source)
    }

    // F2: automatic backup settings + runner (state declared above `init`).
    // The runner is triggered from onDataLoaded (never before the library
    // is in memory, #154) and again when the user switches it on, so
    // re-picking a folder after a permission loss retries immediately
    // instead of next start.
    fun updateAutoBackupEnabled(value: Boolean) {
        // Never "enabled" without a folder: nothing would ever run and the
        // sheet would claim protection that does not exist (issue #294).
        val effective = value && autoBackupFolderUri.isNotBlank()
        autoBackupEnabled = effective
        repo.saveAutoBackupEnabled(effective)
        if (effective) maybeAutoBackup(app)
    }

    fun setAutoBackupFolder(uriString: String) {
        autoBackupFolderUri = uriString
        repo.saveAutoBackupFolderUri(uriString)
        // A fresh folder grant is a fresh start for the failure warning.
        autoBackupFailureCount = 0
        repo.saveAutoBackupFailureCount(0)
        // Re-picking after a permission loss retries immediately, as the
        // runner comment always claimed (issue #294).
        if (autoBackupEnabled) maybeAutoBackup(app, force = true)
    }

    /** Detaches the auto-backup folder and switches auto-backup off. */
    fun clearAutoBackupFolder() {
        autoBackupFolderUri = ""
        repo.saveAutoBackupFolderUri("")
        autoBackupEnabled = false
        repo.saveAutoBackupEnabled(false)
        autoBackupFailureCount = 0
        repo.saveAutoBackupFailureCount(0)
    }

    fun updateAutoBackupInterval(value: AutoBackupInterval) {
        if (autoBackupInterval == value) return
        autoBackupInterval = value
        repo.saveAutoBackupInterval(value)
    }

    /**
     * Writes a backup into the picked folder when the last one is older
     * than the chosen interval. Never runs before the library has loaded
     * or while a load issue is present (#154): the in-memory library could
     * be empty or a salvaged subset, and stamping the interval would lock
     * out the real backup. Skipped runs do not stamp, so the next start
     * retries.
     */
    fun maybeAutoBackup(context: Context, force: Boolean = false) {
        val nowMs = System.currentTimeMillis()
        val due = AutoBackupRules.shouldRun(
            enabled = autoBackupEnabled,
            folderUri = autoBackupFolderUri,
            isLoaded = isLoadedProvider(),
            hasLoadIssue = loadIssueProvider() != null,
            nowMs = nowMs,
            lastAutoBackupAtMs = repo.loadLastAutoBackupAt(),
            intervalMillis = autoBackupInterval.millis,
            force = force
        )
        if (!due) return
        // Guard coverage (hunt7 A4): never archive a library/files
        // mid-restore or mid import-apply — the result would be a
        // mixed snapshot stamped as a healthy backup. Skipped runs do
        // not stamp, so the next trigger retries.
        clearStaleProcess()
        if (processStatus != null || libraryBusyWithOtherWork()) {
            return
        }
        if (!autoBackupRunning.compareAndSet(false, true)) return
        autoBackupRunningState = true
        // Snapshot after the load guard so the export is one consistent
        // library even if the user edits while the write is in flight.
        val snapshotItems = itemsProvider()
        val snapshotHistory = historyProvider()
        val snapshotExtras = settings.customExtras
        val snapshotThemeCode = settings.themeCode()
        // Settings snapshot + streak captured NOW, with the items
        // (hunt9 M9): reading them at write time mixed T0 items with
        // T1 settings/streak into a state that never coexisted.
        val snapshotExtrasJson = extrasJsonWithSettings(snapshotExtras)
        val snapshotStreak = repo.streakSnapshot()
        val folderUri = autoBackupFolderUri
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val treeUri = Uri.parse(folderUri)
                    val parentDoc = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri)
                        ?: error("folder")
                    val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS", java.util.Locale.US)
                        .format(java.util.Date(nowMs))
                    val jsonBytes = repo.exportBackupJson(
                        snapshotItems, snapshotHistory, snapshotStreak
                    ).toByteArray(Charsets.UTF_8)
                    val extrasJson = snapshotExtrasJson.toByteArray(Charsets.UTF_8)
                    // Full archive (posters + theme) like the manual .zip
                    // backup (issue #384), planned against the restore
                    // limits before the destination file exists so an
                    // unrestorable archive is never left behind. When the
                    // archive cannot fit those limits (e.g. a huge poster
                    // library), fall back to the JSON-only backup for this
                    // run instead of losing periodic protection entirely;
                    // a too-large backup.json still fails via the plain
                    // size validation below. Optional password encryption
                    // (issue #405) then wraps whichever payload was chosen:
                    // the password lives in the SecretStore because these
                    // runs are unattended; empty means plain, as before.
                    val plan = try {
                        planFullBackupExportDetailed(
                            app.filesDir,
                            jsonBytes.size.toLong(),
                            extrasJson.size.toLong(),
                            themePresetBytes =
                                snapshotThemeCode.toByteArray(Charsets.UTF_8).size.toLong()
                        )
                    } catch (error: BackupExportException) {
                        null
                    }
                    val planned = plan?.files
                    if (plan != null) backupSkippedFileCount = plan.skippedFileNames.size
                    if (planned == null) {
                        // Never leave behind an auto-backup restore would reject.
                        validatePlainBackupExportSize(jsonBytes.size.toLong())
                    }
                    val autoPassword = repo.loadAutoBackupPassword()
                    // Fail closed (issue #461): a stored password that
                    // cannot be read must never downgrade this run to a
                    // plaintext backup; the throw is counted as an
                    // auto-backup failure by the catch below.
                    if (autoPassword.isEmpty() && repo.autoBackupPasswordUnreadable()) {
                        error("auto-backup password unreadable")
                    }
                    val encrypted = autoPassword.isNotEmpty()
                    val baseName = if (planned != null) {
                        "seriee_autobackup_$stamp.zip"
                    } else {
                        "seriee_autobackup_$stamp.json"
                    }
                    val finalName = if (encrypted) "$baseName.enc" else baseName
                    // Write under a .partial name and rename only when
                    // complete (hunt9 M9 / hunt10 M6): process death or
                    // a producer failure inside encryptStreaming can
                    // then never leave a file that looks like a good
                    // backup and eats a retention slot.
                    val file = parentDoc.createFile(
                        when {
                            encrypted -> "application/octet-stream"
                            planned != null -> "application/zip"
                            else -> "application/json"
                        },
                        "$finalName.partial"
                    ) ?: error("file")
                    try {
                        context.contentResolver.openOutputStream(file.uri)?.use { out ->
                            if (encrypted) {
                                // Stream archive -> encrypt -> file so a
                                // full poster archive never sits in memory
                                // as payload + ciphertext copies (#461).
                                val chars = autoPassword.toCharArray()
                                try {
                                    encryptStreaming(out, chars) { sink ->
                                        if (planned != null) {
                                            writeFullBackupArchive(
                                                sink,
                                                jsonBytes,
                                                extrasJson,
                                                snapshotThemeCode.toByteArray(Charsets.UTF_8),
                                                planned
                                            )
                                        } else {
                                            sink.write(jsonBytes)
                                        }
                                    }
                                } finally {
                                    chars.fill('\u0000')
                                }
                            } else if (planned != null) {
                                writeFullBackupArchive(
                                    out,
                                    jsonBytes,
                                    extrasJson,
                                    snapshotThemeCode.toByteArray(Charsets.UTF_8),
                                    planned
                                )
                            } else {
                                out.write(jsonBytes)
                            }
                        } ?: error("stream")
                    } catch (e: Exception) {
                        // Don't leave a corrupt partial file behind to
                        // accumulate in the folder.
                        runCatching { file.delete() }
                        throw e
                    }
                    if (!runCatching { file.renameTo(finalName) }.getOrDefault(false)) {
                        runCatching { file.delete() }
                        error("rename")
                    }
                    // Stamp only after the loaded library is fully written.
                    repo.saveLastAutoBackupAt(nowMs)
                    autoBackupJsonOnlyFallback = planned == null
                    pruneAutoBackups(parentDoc, file.name ?: finalName)
                }
                autoBackupFailureCount = 0
                repo.saveAutoBackupFailureCount(0)
            } catch (e: CancellationException) {
                // A cancelled run is not a folder failure; do not count it.
                throw e
            } catch (e: Exception) {
                // Counted, not swallowed: a revoked folder permission used
                // to disable auto-backup silently forever. The backup
                // sheet surfaces the warning after repeated failures.
                val failures = repo.loadAutoBackupFailureCount() + 1
                autoBackupFailureCount = failures
                repo.saveAutoBackupFailureCount(failures)
            } finally {
                autoBackupRunning.set(false)
                autoBackupRunningState = false
            }
        }
    }

    /**
     * Encrypts whatever [produce] writes, streaming through a pipe on a
     * producer thread so the plaintext archive is never buffered whole
     * in memory (issue #461). A producer failure is rethrown here after
     * the encrypt side drains.
     */
    private fun encryptStreaming(
        out: java.io.OutputStream,
        password: CharArray,
        produce: (java.io.OutputStream) -> Unit,
    ) {
        val pipeIn = java.io.PipedInputStream(64 * 1024)
        val pipeOut = java.io.PipedOutputStream(pipeIn)
        var producerError: Throwable? = null
        val producer = Thread {
            try {
                pipeOut.use { produce(it) }
            } catch (error: Throwable) {
                producerError = error
            }
        }.apply { isDaemon = true; start() }
        try {
            BackupCrypto.encrypt(pipeIn, out, password)
        } finally {
            runCatching { pipeIn.close() }
            producer.join()
        }
        producerError?.let { throw it }
    }

    /** Best-effort: keep only the newest few auto-backups in the folder. */
    private fun pruneAutoBackups(
        parentDoc: androidx.documentfile.provider.DocumentFile,
        justWrittenName: String? = null
    ) {
        runCatching {
            val files = parentDoc.listFiles()
            val byName = files.mapNotNull { doc -> doc.name?.let { it to doc } }.toMap()
            // Never prune the file this run just wrote, even when
            // future-stamped files sort ahead of it (skewed clock).
            AutoBackupRules.fileNamesToPrune(
                byName.keys.toList(), protectName = justWrittenName
            ).forEach { name -> runCatching { byName[name]?.delete() } }
            // Sweep .partial leftovers from process death; they never
            // counted toward retention (hunt9 M9).
            byName.keys.filter { AutoBackupRules.isAutoBackupPartialName(it) }
                .forEach { name -> runCatching { byName[name]?.delete() } }
        }
    }

    /**
     * Theme extras JSON plus the app-settings snapshot (automation,
     * data saver, collection view, poster language) a full backup
     * carries. Stored as one string value older versions ignore.
     */
    private fun extrasJsonWithSettings(extras: CustomThemeExtras): String {
        val automation = repo.loadAutomationConfig()
        val snapshot = BackupSettingsSnapshot(
            automationMasterEnabled = automation.masterEnabled,
            automationRules = automation.encodeRules(),
            dataSaver = settings.dataSaver,
            collectionView = settings.collectionView,
            posterLanguage = settings.posterLanguage.name
        )
        return org.json.JSONObject(extras.toJson())
            .put(SETTINGS_SNAPSHOT_KEY, snapshot.encode())
            .toString()
    }

    /** Applies a carried settings snapshot; absent fields stay untouched. */
    private fun applySettingsSnapshot(extrasJson: String?) {
        val raw = extrasJson?.let {
            runCatching {
                org.json.JSONObject(it).optString(SETTINGS_SNAPSHOT_KEY, "")
            }.getOrDefault("")
        }
        val snapshot = BackupSettingsSnapshot.decode(raw)
        if (snapshot.automationMasterEnabled != null || snapshot.automationRules != null) {
            val current = repo.loadAutomationConfig()
            repo.saveAutomationConfig(
                AutomationConfig(
                    masterEnabled = snapshot.automationMasterEnabled
                        ?: current.masterEnabled,
                    enabledRules = snapshot.automationRules
                        ?.let { AutomationConfig.decodeRules(it) }
                        ?: current.enabledRules,
                    // The snapshot carries master+rules only (hunt8
                    // A3): keep this phone's acted records explicitly
                    // instead of silently wiping them. A record only
                    // suppresses a rule while the title still matches
                    // its fingerprint, so restored titles that differ
                    // are acted on afresh.
                    acted = current.acted
                )
            )
        }
        snapshot.dataSaver?.let { settings.setDataSaver(it) }
        snapshot.collectionView?.let { settings.setCollectionView(it) }
        snapshot.posterLanguage?.let {
            settings.setPosterLanguage(PosterLanguage.fromName(it))
        }
    }

    /**
     * Writes a manual export without truncating the destination first:
     * [build] fills a temp file, and only a complete payload is copied
     * over the picked document. A failed copy leaves the partial
     * document in place and reports the error: deleting it would also
     * destroy a pre-existing file the user deliberately picked to
     * overwrite, and SAF offers no atomic rename to do better.
     */
    private fun writeExportToDestination(
        context: Context,
        uri: Uri,
        reportProcess: Boolean = false,
        build: (java.io.OutputStream) -> Unit
    ) {
        val temp = java.io.File.createTempFile("seriee-export-", ".bin", app.cacheDir)
        try {
            temp.outputStream().use(build)
            // Final-window checkpoint (hunt7 A5): a cancel accepted
            // while the payload was building must stop here, before
            // the destination is opened/truncated — after this point
            // Write is non-cancellable and the file will land.
            if (reportProcess) processCheckpoint()
            if (reportProcess) {
                // Write step: the destination is touched from here, so
                // cancel turns off (a cancelled copy would leave a
                // partial file) and percent is temp bytes copied. The
                // flip is atomic against cancel (hunt7 B): a cancel
                // accepted before this point aborts here, before the
                // destination is opened, instead of copying the whole
                // file and then reporting "cancelled".
                enterProcessCommitStep(
                    ProcessStep.WRITE,
                    totalBytes = temp.length().takeIf { size -> size > 0 },
                )
            }
            // Preserve the destination's current bytes before the
            // truncating open (hunt9 L12): SAF has no atomic rename,
            // so a failed copy restores the previous file from this
            // snapshot instead of leaving a partial one. Bounded;
            // an unreadable/oversized destination exports as before.
            val previous = runCatching {
                val snapshot = java.io.File.createTempFile(
                    "seriee-export-prev-", ".bin", app.cacheDir
                )
                val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                    snapshot.outputStream().use { sink ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_DECRYPTED_BACKUP_BYTES) {
                                throw IllegalStateException("destination too large to snapshot")
                            }
                            sink.write(buffer, 0, read)
                        }
                        total
                    }
                } ?: throw IllegalStateException("destination unreadable")
                if (copied == 0L) { snapshot.delete(); null } else snapshot
            }.getOrNull()
            try {
            val out = context.contentResolver.openOutputStream(uri, "wt")
                ?: error(app.getString(R.string.error_open_output))
            out.use { destination ->
                temp.inputStream().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var done = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        destination.write(buffer, 0, count)
                        done += count
                        if (reportProcess) {
                            // No checkpoint: Write is not cancellable.
                            if (progressThrottle.shouldReport(done, temp.length())) {
                                updateProcess { it.withProgress(done, temp.length()) }
                            }
                        }
                    }
                }
                destination.flush()
            }
            } catch (error: Throwable) {
                // Copy failed after truncation: put the previous
                // destination bytes back (best effort), then report.
                if (previous != null) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri, "wt")?.use { dest ->
                            previous.inputStream().use { it.copyTo(dest) }
                            dest.flush()
                        }
                    }
                }
                throw error
            } finally {
                previous?.delete()
            }
        } finally {
            temp.delete()
        }
    }

    /** Localized refusal for an export restore would reject (issue #194). */
    private fun backupExportRefusalMessage(error: BackupExportException): String {
        return when (error.refusal) {
            BackupExportRefusal.BACKUP_JSON_TOO_LARGE,
            BackupExportRefusal.EXTRAS_TOO_LARGE,
            BackupExportRefusal.FILE_TOO_LARGE ->
                app.getString(R.string.backup_export_file_too_large, error.detail)
            BackupExportRefusal.TOTAL_TOO_LARGE ->
                app.getString(R.string.backup_export_total_too_large)
            BackupExportRefusal.TOO_MANY_FILES ->
                app.getString(
                    R.string.backup_export_too_many_files,
                    error.detail.toIntOrNull() ?: 0
                )
            BackupExportRefusal.UNSAFE_FILE_NAME ->
                app.getString(R.string.backup_export_unsafe_name, error.detail)
        }
    }

    /**
     * Plain JSON backup, serialized and written on IO. Refused up front when
     * the payload exceeds what restore reads back, so the file left behind is
     * never an unrestorable backup.
     */
    suspend fun exportBackup(
        context: Context,
        uri: Uri,
        password: CharArray? = null,
        reportProcess: Boolean = false,
        // Internal/temp exports (pre-update, QR migration) are not a
        // durable user backup and must not silence the reminder (M3).
        markAsUserBackup: Boolean = true
    ): Result<Int> {
        // Direct (unguarded) callers — crash-recovery export, migration
        // send — must not archive against a running restore/export
        // process (hunt8 A1); the guarded path already owns it.
        if (!reportProcess && processStatus != null) {
            password?.fill('\u0000')
            return Result.failure(
                IllegalStateException(app.getString(R.string.process_busy))
            )
        }
        val snapshotItems = itemsProvider()
        val snapshotHistory = historyProvider()
        return withContext(Dispatchers.IO) {
            runCatching {
                if (reportProcess) processCheckpoint()
                val jsonBytes = repo.exportBackupJson(snapshotItems, snapshotHistory)
                    .toByteArray(Charsets.UTF_8)
                try {
                    validatePlainBackupExportSize(jsonBytes.size.toLong())
                } catch (error: BackupExportException) {
                    throw IllegalStateException(backupExportRefusalMessage(error), error)
                }
                // Optional password (issue #405): never stored, wiped
                // after this one export.
                val payload = if (password == null || password.isEmpty()) {
                    jsonBytes
                } else {
                    if (reportProcess) {
                        // Payload size is known, so Encrypt is
                        // determinate like the full-backup path
                        // (hunt7 A14), and its progress callback is
                        // the cancellation checkpoint.
                        updateProcess {
                            it.advanceTo(
                                ProcessStep.ENCRYPT,
                                totalBytes = jsonBytes.size.toLong()
                                    .takeIf { size -> size > 0 },
                            )
                        }
                        processCheckpoint()
                    }
                    try {
                        val out = java.io.ByteArrayOutputStream()
                        BackupCrypto.encrypt(
                            java.io.ByteArrayInputStream(jsonBytes),
                            out,
                            password,
                            onProgress = if (reportProcess) {
                                { done ->
                                    reportProcessBytes(
                                        done, jsonBytes.size.toLong(),
                                    )
                                }
                            } else {
                                null
                            },
                        )
                        out.toByteArray()
                    } finally {
                        password.fill('\u0000')
                    }
                }
                if (reportProcess) processCheckpoint()
                writeExportToDestination(context, uri, reportProcess) { out ->
                    out.write(payload)
                }
                snapshotItems.size
            }
        }.onFailure {
            password?.fill('\u0000')
            if (it is CancellationException) throw it
        }
            .onSuccess {
                if (markAsUserBackup) markBackupExported()
            }
    }

    private fun markBackupExported() {
        repo.saveLastBackupAt(System.currentTimeMillis())
        repo.savePendingBackupPrompt(false)
        repo.saveBackupPromptedAtCount(itemsProvider().size)
        showBackupReminder = false
    }

    /**
     * Full backup: the same backup.json as [exportBackup], plus the custom theme
     * extras and every app-owned image file (custom posters, theme background),
     * packed into one .zip so a restore on a fresh install brings images back too.
     *
     * The theme code (mode, style, Custom settings and accent choices) is written
     * as theme_preset.txt: it never carries the background image file, so
     * theme_extras.json (with the bundled files/theme/ image) stays authoritative
     * for that. Older app versions skip this unknown entry on restore.
     *
     * The archive is planned against the restore limits before the destination
     * is opened (issue #194): an oversized file, too many files, an unsafe file
     * name or an over-budget total refuses the export with a localized message
     * instead of producing a backup restore would reject wholesale. All
     * serialization and SAF writing runs on IO.
     */
    suspend fun exportFullBackup(
        context: Context,
        uri: Uri,
        password: CharArray? = null,
        reportProcess: Boolean = false,
        markAsUserBackup: Boolean = true,
        onPhase: ((MigrationSendPhase) -> Unit)? = null
    ): Result<Int> {
        if (!reportProcess && processStatus != null) {
            password?.fill('\u0000')
            return Result.failure(
                IllegalStateException(app.getString(R.string.process_busy))
            )
        }
        val snapshotItems = itemsProvider()
        val snapshotHistory = historyProvider()
        val snapshotExtras = settings.customExtras
        val snapshotExtrasJson = extrasJsonWithSettings(snapshotExtras)
        val snapshotThemeCode = settings.themeCode()
        val snapshotStreak = repo.streakSnapshot()
        return withContext(Dispatchers.IO) {
            // Phase labels for the migration sender (loading audit
            // A8); other callers pass no callback and see no change.
            // Cooperative cancellation is checked at phase boundaries
            // so a cancelled send stops before encrypting/connecting.
            val exportJob = currentCoroutineContext()
            onPhase?.invoke(MigrationSendPhase.Exporting)
            runCatching {
                if (reportProcess) processCheckpoint()
                val backupJson = repo.exportBackupJson(
                    snapshotItems, snapshotHistory, snapshotStreak
                ).toByteArray(Charsets.UTF_8)
                val extrasJson = snapshotExtrasJson.toByteArray(Charsets.UTF_8)
                val themePreset = snapshotThemeCode.toByteArray(Charsets.UTF_8)
                try {
                    val plan = planFullBackupExportDetailed(
                        app.filesDir,
                        backupJson.size.toLong(),
                        extrasJson.size.toLong(),
                        themePresetBytes = themePreset.size.toLong()
                    )
                    val planned = plan.files
                    backupSkippedFileCount = plan.skippedFileNames.size
                    // Build the complete archive in a temp file first:
                    // opening the destination truncates it, so a failure
                    // while planning/writing/encrypting must happen
                    // before that, never leaving a partial backup where
                    // the user's previous file was.
                    if (reportProcess) {
                        updateProcess { it.advanceTo(ProcessStep.ARCHIVE) }
                    }
                    // Always checkpoint: a migration send cancelled
                    // during Exporting must stop archiving promptly
                    // (hunt7 B), not run to completion behind a
                    // "cancelled" UI while a retry exports again.
                    val archiveProgress: (Long, Long) -> Unit =
                        { done, total ->
                            exportJob.ensureActive()
                            if (reportProcess) reportProcessBytes(done, total)
                        }
                    writeExportToDestination(context, uri, reportProcess) { out ->
                        if (password == null || password.isEmpty()) {
                            writeFullBackupArchive(
                                out, backupJson, extrasJson, themePreset, planned,
                                onProgress = archiveProgress,
                            )
                        } else {
                            // Encrypt streaming from a temp file so a large
                            // archive never sits in memory; the plain temp
                            // copy is deleted whatever happens. The password
                            // is never stored and is wiped after use.
                            val temp = java.io.File.createTempFile(
                                "seriee-backup-", ".zip", app.cacheDir
                            )
                            try {
                                temp.outputStream().use {
                                    writeFullBackupArchive(
                                        it, backupJson, extrasJson, themePreset, planned,
                                        onProgress = archiveProgress,
                                    )
                                }
                                if (reportProcess) {
                                    updateProcess {
                                        it.advanceTo(
                                            ProcessStep.ENCRYPT,
                                            totalBytes = temp.length()
                                                .takeIf { size -> size > 0 },
                                        )
                                    }
                                    processCheckpoint()
                                }
                                exportJob.ensureActive()
                                onPhase?.invoke(MigrationSendPhase.Encrypting)
                                temp.inputStream().use { plain ->
                                    BackupCrypto.encrypt(
                                        plain, out, password,
                                        onProgress = { done ->
                                            exportJob.ensureActive()
                                            if (reportProcess) {
                                                reportProcessBytes(done, temp.length())
                                            }
                                        },
                                    )
                                }
                            } finally {
                                password.fill('\u0000')
                                temp.delete()
                            }
                        }
                    }
                } catch (error: BackupExportException) {
                    throw IllegalStateException(backupExportRefusalMessage(error), error)
                }
                snapshotItems.size
            }
        }.onFailure {
            password?.fill('\u0000')
            if (it is CancellationException) throw it
        }
            .onSuccess {
                if (markAsUserBackup) markBackupExported()
            }
    }


    /**
     * Manual backup export as a holder-owned process (issue #535): the
     * job lives in the ViewModel scope, so closing the sheet neither
     * cancels it nor hides it (global banner), unlike the old
     * `rememberCoroutineScope` export. [onResult] runs on the main
     * thread; an explicit cancel suppresses it (no failure toast for a
     * cancel the user asked for).
     */
    fun startBackupExport(
        context: Context,
        uri: Uri,
        full: Boolean,
        password: CharArray?,
        onResult: (Result<Int>) -> Unit = {},
    ) {
        clearStaleProcess()
        if (processStatus != null || libraryBusyWithOtherWork()) {
            password?.fill('\u0000')
            val message = busyMessage()
            enqueueProcessNotice(ProcessNotice(
                kind = ProcessKind.EXPORT_BACKUP,
                success = false,
                fullBackup = full,
                message = message,
            ))
            onResult(Result.failure(IllegalStateException(message)))
            return
        }
        val generation = beginProcess(
            ProcessStatusState.exportBackup(
                full = full,
                encrypted = password != null && password.isNotEmpty(),
            )
        )
        val initialDestinationSize = queryUriSizeRaw(context, uri)
        processJob = scope.launch {
            var result: Result<Int>? = null
            try {
                result = if (full) {
                    exportFullBackup(context, uri, password, reportProcess = true)
                } else {
                    exportBackup(context, uri, password, reportProcess = true)
                }
            } catch (error: CancellationException) {
                // Explicit cancel: destination untouched (cancel turns
                // off at Write), nothing to report — but remove the
                // picker-created empty file (hunt8 A8).
                password?.fill('\u0000')
                deleteEmptyExportDestination(context, uri, initialDestinationSize)
                result = null
            } finally {
                endProcess(generation)
            }
            // Result lands in the holder notice (hunt7 A10), shown by
            // the shell while unlocked; it never dismisses a sheet.
            // A cancelled export (destination untouched) reports
            // nothing, as before.
            if (result?.isFailure == true) {
                deleteEmptyExportDestination(context, uri, initialDestinationSize)
            }
            result?.let { outcome ->
                enqueueProcessNotice(outcome.fold(
                    onSuccess = { count ->
                        ProcessNotice(
                            kind = ProcessKind.EXPORT_BACKUP,
                            success = true,
                            count = count,
                            fullBackup = full,
                        )
                    },
                    onFailure = { error ->
                        ProcessNotice(
                            kind = ProcessKind.EXPORT_BACKUP,
                            success = false,
                            fullBackup = full,
                            message = error.localizedMessage ?: "",
                        )
                    },
                ))
                onResult(outcome)
            }
        }
    }

    /**
     * Encrypted check + Replace title-count preview as holder-owned
     * processes (audit A2): busy status with cancel instead of the old
     * silent coroutine, buttons disabled by the sheet while
     * [processStatus] is set. Preview success lands in
     * [pendingReplacePreview] so it survives the sheet closing.
     */
    /**
     * [onResult] always runs exactly once (hunt8 A7): true/false for
     * the check outcome, null when busy-refused or cancelled — the
     * shape that bit migration apply before hunt7 B was a callback
     * that simply never fired.
     */
    fun startEncryptedCheck(
        context: Context,
        uri: Uri,
        replace: Boolean,
        onResult: (Boolean?) -> Unit = {},
    ) {
        clearStaleProcess()
        if (processStatus != null || libraryBusyWithOtherWork()) {
            enqueueProcessNotice(ProcessNotice(
                kind = ProcessKind.RESTORE_PREVIEW,
                success = false,
                message = busyMessage(),
            ))
            onResult(null)
            return
        }
        // Picking a new file supersedes any older pending prompt.
        cancelPendingEncryptedCheck()
        val generation = beginProcess(
            ProcessStatusState(
                kind = ProcessKind.RESTORE_PREVIEW,
                steps = listOf(ProcessStep.READ, ProcessStep.CHECK),
                currentStep = ProcessStep.READ,
            )
        )
        processJob = scope.launch {
            var encrypted: Boolean? = null
            var cancelled = false
            // Fingerprint before reading, so a file swapped during the
            // check mismatches at confirm time (hunt8 A2).
            var fingerprint: Triple<Long?, Long?, String?> = Triple(null, null, null)
            var checkFailure: Throwable? = null
            try {
                fingerprint = withContext(Dispatchers.IO) {
                    queryUriFingerprint(context, uri)
                }
                encrypted = isEncryptedBackup(context, uri)
                processCheckpoint()
            } catch (error: CancellationException) {
                cancelled = true
                encrypted = null
            } catch (error: Throwable) {
                // Unreadable file (hunt8 A6): name the failure instead
                // of treating it as a plain backup.
                checkFailure = error
            } finally {
                endProcess(generation)
            }
            if (cancelled) onResult(null)
            // The hand-off runs after the guard is released —
            // releasing in a finally AFTER it made every restore fail
            // against its own check. Plain files go straight to the
            // restore here in the holder (mode frozen at pick time),
            // so closing the sheet/rotating during the check cannot
            // lose it; encrypted files wait in
            // [pendingEncryptedCheck] for the sheet to prompt for the
            // password on (re)open (hunt7 A3/A13).
            checkFailure?.let { error ->
                enqueueProcessNotice(ProcessNotice(
                    kind = ProcessKind.RESTORE_PREVIEW,
                    success = false,
                    message = error.localizedMessage
                        ?: app.getString(R.string.error_read_backup),
                ))
                // Exactly one callback per check (hunt8 A7).
                onResult(null)
            }
            encrypted?.let { isEncrypted ->
                if (isEncrypted) {
                    setPendingEncryptedCheck(
                        PendingEncryptedCheck(
                            uri = uri.toString(),
                            replace = replace,
                            createdAtMs = System.currentTimeMillis(),
                            sizeBytes = fingerprint.first,
                            modifiedMs = fingerprint.second,
                            contentHash = fingerprint.third,
                        )
                    )
                } else if (replace) {
                    startPreviewBackupTitleCount(context, uri, null)
                } else {
                    importBackup(context, uri, replace = false)
                }
                onResult(isEncrypted)
            }
        }
    }

    fun startPreviewBackupTitleCount(
        context: Context,
        uri: Uri,
        password: CharArray?,
        onFailure: (Throwable) -> Unit = {},
    ) {
        clearStaleProcess()
        if (processStatus != null || libraryBusyWithOtherWork()) {
            // Busy refusal keeps any existing pending confirmation and
            // its held password (hunt8 A7); only this attempt's
            // password is wiped, and [onFailure] always runs.
            password?.fill('\u0000')
            val message = busyMessage()
            enqueueProcessNotice(ProcessNotice(
                kind = ProcessKind.RESTORE_PREVIEW,
                success = false,
                message = message,
            ))
            onFailure(IllegalStateException(message))
            return
        }
        // A new preview supersedes an older pending confirmation.
        cancelPendingReplacePreview()
        // Keep a copy for the Replace confirmation (hunt7 A2): the
        // preview consumes [password] itself, and confirming must not
        // need the user to type it again. Wiped on confirm/cancel/
        // failure.
        clearPendingReplacePassword()
        pendingReplacePassword = password?.copyOf()
        val generation = beginProcess(ProcessStatusState.restorePreview())
        processJob = scope.launch {
            var failure: Throwable? = null
            var cancelled = false
            try {
                // Fingerprint before reading the count, so a file
                // swapped during the preview mismatches at confirm
                // time instead of replacing under the old count (A2).
                val fingerprint = withContext(Dispatchers.IO) {
                    queryUriFingerprint(context, uri)
                }
                previewBackupTitleCount(context, uri, password, reportProcess = true)
                    .onSuccess { count ->
                        setPendingReplacePreview(
                            PendingReplacePreview(
                                uri = uri.toString(),
                                count = count,
                                createdAtMs = System.currentTimeMillis(),
                                sizeBytes = fingerprint.first,
                                modifiedMs = fingerprint.second,
                                contentHash = fingerprint.third,
                            )
                        )
                    }
                    .onFailure { error -> failure = error }
            } catch (error: CancellationException) {
                password?.fill('\u0000')
                clearPendingReplacePassword()
                cancelled = true
                failure = null
            } finally {
                endProcess(generation)
            }
            if (cancelled) {
                // [onFailure] always runs exactly once (hunt8 A7);
                // CancellationException lets callers tell a user
                // cancel from a real failure. No notice for a cancel.
                onFailure(CancellationException("preview cancelled"))
            }
            failure?.let { error ->
                clearPendingReplacePassword()
                enqueueProcessNotice(ProcessNotice(
                    kind = ProcessKind.RESTORE_PREVIEW,
                    success = false,
                    message = error.localizedMessage ?: "",
                ))
                onFailure(error)
            }
        }
    }

    /**
     * True when the picked file is a password-encrypted backup (#405).
     * A read failure throws (hunt8 A6): reporting an unreadable .enc
     * as "plain" skipped the password prompt and failed later with a
     * generic error, looping on retry while the provider was flaky.
     */
    suspend fun isEncryptedBackup(context: Context, uri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException(
                    app.getString(R.string.error_read_backup)
                )
            input.use { stream ->
                val prefix = ByteArray(BackupCrypto.MAGIC.size)
                var offset = 0
                while (offset < prefix.size) {
                    val read = stream.read(prefix, offset, prefix.size - offset)
                    if (read < 0) break
                    offset += read
                }
                BackupCrypto.isEncrypted(prefix.copyOf(offset))
            }
        }

    /**
     * Opens [uri], transparently decrypting a password-encrypted backup
     * (#405) into a temp file under [tempDir] first — GCM plaintext is
     * only trustworthy once the tag verifies at end of stream, so it
     * must never feed the restore staging directly. Returns the stream
     * to read plus the temp file to delete afterwards (null for plain
     * backups, whose path is unchanged). The password is wiped after
     * use and never stored.
     */
    private fun openBackupStream(
        context: Context,
        uri: Uri,
        password: CharArray?,
        tempDir: java.io.File,
        reportProcess: Boolean = false,
    ): Triple<java.io.InputStream, java.io.File?, Long?> {
        val input = try {
            context.contentResolver.openInputStream(uri)?.buffered()
        } catch (error: Throwable) {
            password?.fill('\u0000')
            throw error
        } ?: run {
            password?.fill('\u0000')
            error(app.getString(R.string.error_read_backup))
        }
        val prefix = ByteArray(BackupCrypto.MAGIC.size)
        var offset = 0
        while (offset < prefix.size) {
            val read = input.read(prefix, offset, prefix.size - offset)
            if (read < 0) break
            offset += read
        }
        val sourceSize = if (reportProcess) queryUriSize(context, uri) else null
        if (!BackupCrypto.isEncrypted(prefix.copyOf(offset))) {
            // The file turned out plain (hunt8 A9): a held password
            // copy must not linger unwiped just because decrypt
            // never ran.
            password?.fill('\u0000')
            if (reportProcess) {
                // Plain file: Decrypt never happens, so it leaves the
                // step list instead of showing as done.
                updateProcess { state ->
                    state.withSteps(
                        state.steps - ProcessStep.DECRYPT,
                        ProcessStep.CHECK,
                    )
                }
                processCheckpoint()
            }
            return Triple(
                java.io.SequenceInputStream(
                    java.io.ByteArrayInputStream(prefix, 0, offset), input
                ),
                null,
                sourceSize,
            )
        }
        if (password == null || password.isEmpty()) {
            input.close()
            throw IllegalStateException(
                app.getString(R.string.error_backup_password_required)
            )
        }
        tempDir.mkdirs()
        val temp = java.io.File.createTempFile("seriee-decrypted-", ".bin", tempDir)
        try {
            val full = java.io.SequenceInputStream(
                java.io.ByteArrayInputStream(prefix, 0, offset), input
            )
            // Cap plaintext at the restore total while streaming, and
            // never write past the free space actually available, so a
            // crafted .enc cannot fill internal storage (issue #461).
            val usable = tempDir.usableSpace
            val maxPlain = minOf(
                MAX_DECRYPTED_BACKUP_BYTES,
                (usable - DECRYPT_SPACE_MARGIN_BYTES).coerceAtLeast(0L)
            )
            if (reportProcess) {
                updateProcess {
                    it.advanceTo(ProcessStep.DECRYPT, totalBytes = sourceSize)
                }
            }
            full.use { encrypted ->
                temp.outputStream().use { plain ->
                    BackupCrypto.decrypt(
                        encrypted, plain, password, maxPlain,
                        onProgress = if (reportProcess) {
                            // done counts ciphertext after the header;
                            // withProgress coerces it to the source
                            // total, and completion below reports the
                            // full total (hunt7 A14).
                            { done -> reportProcessBytes(done, sourceSize) }
                        } else {
                            null
                        },
                    )
                }
            }
        } catch (error: BackupTooLargeException) {
            temp.delete()
            throw IllegalStateException(
                app.getString(R.string.error_backup_file_too_large), error
            )
        } catch (error: BackupPasswordException) {
            temp.delete()
            throw IllegalStateException(
                app.getString(R.string.error_backup_wrong_password), error
            )
        } catch (error: BackupCryptoFormatException) {
            temp.delete()
            throw IllegalStateException(
                app.getString(R.string.error_read_backup), error
            )
        } catch (error: Throwable) {
            temp.delete()
            throw error
        } finally {
            password.fill('\u0000')
        }
        if (reportProcess) {
            // Decrypt is complete: its step reaches 100% before
            // Check starts instead of stalling at the header/tag gap.
            sourceSize?.let { total ->
                updateProcess { it.withProgress(total, total) }
            }
            updateProcess {
                it.advanceTo(
                    ProcessStep.CHECK,
                    totalBytes = temp.length().takeIf { size -> size > 0 },
                )
            }
        }
        return Triple(
            temp.inputStream().buffered(),
            temp,
            temp.length().takeIf { size -> size > 0 },
        )
    }

    /**
     * Counts the titles in a picked backup file without restoring anything,
     * so the replace confirmation can show current vs incoming counts
     * (issue #291). Reads under the same size caps as restore; a .zip is
     * scanned for its backup.json entry only, nothing is staged or written.
     */
    suspend fun previewBackupTitleCount(
        context: Context,
        uri: Uri,
        password: CharArray? = null,
        reportProcess: Boolean = false,
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (rawInput, decryptedTemp, totalBytes) =
                    openBackupStream(context, uri, password, app.cacheDir, reportProcess)
                val input = if (reportProcess) {
                    CountingInputStream(rawInput, totalBytes)
                } else {
                    rawInput
                }
                try {
                val json = input.use { buffered ->
                    val signature = ByteArray(2)
                    val read = buffered.read(signature)
                    val isZip = read == 2 &&
                        signature[0] == 0x50.toByte() &&
                        signature[1] == 0x4B.toByte()
                    val stream = java.io.SequenceInputStream(
                        java.io.ByteArrayInputStream(signature, 0, read.coerceAtLeast(0)),
                        buffered
                    )
                    if (!isZip) {
                        stream.readPlainBackup(MAX_PLAIN_BACKUP_BYTES.toLong())
                            .toString(Charsets.UTF_8)
                    } else {
                        // Same decompression caps and duplicate-backup.json
                        // rejection as restore: the preview must never
                        // bless a file restore would refuse, and scanning
                        // must not decompress unbounded skipped entries.
                        try {
                            readBackupJsonForPreview(stream)
                        } catch (error: BackupArchiveException) {
                            throw IllegalStateException(
                                app.getString(R.string.error_read_backup), error
                            )
                        }
                    }
                }
                repo.parseBackupJson(json).payload.items.size
                } finally {
                    decryptedTemp?.delete()
                }
            }.onFailure { if (it is CancellationException) throw it }
        }

    /**
     * Restores a plain .json or full .zip backup. Only one restore may run at a
     * time: concurrent imports could otherwise commit out of order or reuse the
     * same staging directory. The result callback always runs on the main thread.
     */
    fun importBackup(
        context: Context,
        uri: Uri,
        replace: Boolean,
        password: CharArray? = null,
        // QR migration reports through its own Done/error UI; the
        // shell notice would duplicate it. Its apply is also the
        // migration busy state itself (hunt8 A1), so only that one
        // caller excludes migration from the busy check — automation,
        // auto-backup and import-apply still refuse it.
        reportNotice: Boolean = true,
        fromMigration: Boolean = false,
        onResult: (Result<BackupImportResult>) -> Unit = {},
    ) {
        clearStaleProcess()
        if (backupImportInProgress || processStatus != null ||
            libraryBusyWithOtherWork(excludeMigration = fromMigration)
        ) {
            password?.fill('\u0000')
            val message = busyMessage()
            if (reportNotice) {
                enqueueProcessNotice(ProcessNotice(
                    kind = ProcessKind.RESTORE,
                    success = false,
                    message = message,
                ))
            }
            onResult(Result.failure(IllegalStateException(message)))
            return
        }
        backupImportInProgress = true
        restorePostCommitWarning = false
        val generation = beginProcess(ProcessStatusState.restore())
        backupImportGeneration = generation
        backupImportJob = scope.launch {
            var importResult: Result<BackupImportResult>? = null
            // Staging lives in filesDir/.restore-staging (excluded from
            // Auto Backup): the commit journal and moved-aside originals
            // must survive process death so an interrupted restore can be
            // rolled back, which purgeable cacheDir could not guarantee
            // (issue #296).
            val stagingDir = java.io.File(app.filesDir, ".restore-staging")
            try {
                // H1: if recovery of an interrupted restore fails, the
                // journal + originals in staging are the only copy and
                // must survive this restore's cleanup untouched.
                var recoveryFailed = false
                val payloadResult = withContext(Dispatchers.IO) {
                    val parsed = runCatching {
                        try {
                            // Roll back a restore that died mid-commit
                            // before touching staging (issue #296); a
                            // recovery failure aborts this restore rather
                            // than deleting unrestored originals.
                            try {
                                recoverInterruptedRestore(app.filesDir, stagingDir)
                            } catch (error: Throwable) {
                                recoveryFailed = true
                                throw error
                            }
                            stagingDir.deleteRecursively()
                            // Leftover staging from versions that staged
                            // under cacheDir; reclaim the disk.
                            java.io.File(app.cacheDir, ".restore-staging").deleteRecursively()
                            val (rawInput, decryptedTemp, totalBytes) = openBackupStream(
                                context, uri, password,
                                // Not stagingDir: stageBackupArchive wipes
                                // it recursively before staging.
                                java.io.File(app.filesDir, ".decrypted-backup"),
                                reportProcess = true,
                            )
                            // Check step: staging + validating the
                            // archive, percent = source bytes read.
                            val input = CountingInputStream(rawInput, totalBytes)
                            val staged = try {
                                input.use { buffered ->
                                val signature = ByteArray(2)
                                val read = buffered.read(signature)
                                val isZip = read == 2 &&
                                    signature[0] == 0x50.toByte() &&
                                    signature[1] == 0x4B.toByte()
                                if (isZip) {
                                    stageBackupArchive(
                                        java.io.SequenceInputStream(
                                            java.io.ByteArrayInputStream(signature),
                                            buffered
                                        ),
                                        app.filesDir,
                                        stagingDir
                                    )
                                } else {
                                    val json = java.io.SequenceInputStream(
                                        java.io.ByteArrayInputStream(signature, 0, read.coerceAtLeast(0)),
                                        buffered
                                    ).readPlainBackup(MAX_PLAIN_BACKUP_BYTES.toLong())
                                        .toString(Charsets.UTF_8)
                                    // Replace with a plain backup still
                                    // quarantines stale local poster/theme
                                    // files the backup does not carry.
                                    if (replace) {
                                        StagedBackup.plainForReplace(
                                            json, stagingDir, app.filesDir
                                        )
                                    } else {
                                        StagedBackup.plain(json)
                                    }
                                }
                                }
                            } finally {
                                decryptedTemp?.delete()
                            }
                            processCheckpoint()
                            PreparedBackup(staged, repo.parseBackupJson(staged.backupJson))
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: BackupArchiveException) {
                            throw IllegalStateException(app.getString(R.string.error_read_backup), error)
                        } catch (error: BackupDataTooLargeException) {
                            throw IllegalStateException(
                                app.getString(R.string.error_backup_file_too_large), error
                            )
                        }
                    }
                    if (parsed.isFailure && !recoveryFailed &&
                        !stagingHoldsJournalOrOriginals(stagingDir)
                    ) {
                        stagingDir.deleteRecursively()
                    }
                    parsed
                }

                // Restore is staged so the reported result can never contradict
                // what actually landed (#170): bundled files commit first
                // (rollback-able), then items/history/streak/extras persist in
                // ONE synchronous commit, and only then is in-memory state
                // swapped. Any failure before the data commit rolls the files
                // back with data and UI state untouched; once the data commit
                // has landed, nothing rolls back and the restore reports
                // success.
                val result: Result<BackupImportResult> = try {
                    val prepared = payloadResult.getOrThrow()
                    val staged = prepared.staged
                    try {
                        val imported = prepared.parsed.payload.items
                        // An explicitly empty backup is a valid empty
                        // library in Replace mode; in Merge mode it
                        // carries nothing and stays an error.
                        if (imported.isEmpty() && !replace) {
                            error(app.getString(R.string.error_empty_backup))
                        }

                        // Merge from the newest stored snapshot, paired
                        // with its versions: the in-memory provider can
                        // lag a widget/automation save, and the version
                        // check at data commit is what stops this
                        // restore overwriting an edit made meanwhile.
                        // Check is complete (staging + parse done):
                        // reach 100% before moving on, even when the
                        // ZIP reader never consumed the central
                        // directory at the file tail (hunt7 A14).
                        processStatus?.totalBytes?.let { total ->
                            updateProcess { it.withProgress(total, total) }
                        }
                        // Merge/history computation on IO (hunt7
                        // A12): a large library must not freeze the
                        // UI (and the cancel tap) on Main.
                        val mergeData = withContext(Dispatchers.IO) {
                            processCheckpoint()
                            val (storedItems, itemsVersion) =
                                repo.loadItemsWithVersion()
                            val (storedHistory, historyVersion) =
                                repo.loadHistoryWithVersion()
                            val mergeOutcome = if (replace) null else
                                mergeBackupItemsWithSummary(
                                    storedItems, imported,
                                    checkpoint = { processCheckpoint() }
                                )
                            val finalItems = (mergeOutcome?.items ?: imported)
                                .distinctBy { it.id }
                            val historyOutcome = WatchHistoryRules.restoreOutcome(
                                current = storedHistory,
                                imported = prepared.parsed.payload.history,
                                replace = replace
                            )
                            RestoreMergeData(
                                previousItems = storedItems,
                                itemsVersion = itemsVersion,
                                historyVersion = historyVersion,
                                mergeOutcome = mergeOutcome,
                                finalItems = finalItems,
                                historyOutcome = historyOutcome,
                            )
                        }
                        val previousItems = mergeData.previousItems
                        val itemsVersion = mergeData.itemsVersion
                        val historyVersion = mergeData.historyVersion
                        // Field-wise merge (issue #292) ran on IO
                        // above: a same-ID local title is merged with
                        // the backup copy instead of being overwritten
                        // wholesale, so newer local progress/notes
                        // never regress. Deletion tombstones (#387)
                        // keep deliberate deletions deleted; the
                        // conflict counts ride along to the result
                        // summary. Replace stays exact. A backup
                        // without a history field keeps the current
                        // history, like an absent streak.
                        val mergeOutcome = mergeData.mergeOutcome
                        val finalItems = mergeData.finalItems
                        val historyOutcome = mergeData.historyOutcome
                        val restoredHistory = historyOutcome.events

                        var dataCommitted = false
                        val extras = try {
                            withContext(Dispatchers.IO) {
                                // Copy step: staged files move into
                                // place, percent = files done. Still
                                // cancellable: the journal rollback
                                // undoes a cancelled copy.
                                updateProcess {
                                    it.advanceTo(
                                        ProcessStep.COPY,
                                        progressUnit = ProcessProgressUnit.FILES,
                                    )
                                }
                                processCheckpoint()
                                try {
                                    staged.commitFiles(replace = replace) { done, total ->
                                        processCheckpoint()
                                        updateProcess { state ->
                                            state.withProgress(
                                                done.toLong(),
                                                total.takeIf { it > 0 }?.toLong(),
                                            )
                                        }
                                    }
                                } catch (error: BackupArchiveException) {
                                    throw IllegalStateException(
                                        app.getString(R.string.error_read_backup), error
                                    )
                                }
                                // The bundled files are in place only now, so the
                                // theme extras' background image is resolved here:
                                // withRestoredImagePath keeps it only when the
                                // backup actually restored the bundled file, and
                                // drops the making device's absolute path otherwise.
                                // Merge restores the library only:
                                // streak, theme extras and settings stay
                                // exactly as they are on this phone, so
                                // merging an old backup cannot silently
                                // regress them. Replace applies the
                                // backup's copies, as its label promises.
                                // Final-window checkpoint (hunt7 A5):
                                // a cancel accepted during Copy must
                                // stop here and roll back, never commit
                                // silently after the user cancelled.
                                processCheckpoint()
                                // Apply step: data commit point. Entered
                                // atomically against cancel through the
                                // commit gate (hunt7 B), so a cancel
                                // accepted after the checkpoint above
                                // still aborts (and rolls back) instead
                                // of racing the cancellable flip and
                                // committing; once entered, no cancel
                                // is offered and the card/banner switch
                                // to "don't close Seriee".
                                enterProcessCommitStep(ProcessStep.APPLY)
                                val resolvedExtras = if (!replace) null else
                                    staged.extrasJson?.let { raw ->
                                        CustomThemeExtras.fromJson(raw)
                                            .withRestoredImagePath(java.io.File(app.filesDir, "theme"))
                                    }
                                if (!repo.saveRestoredData(
                                        finalItems,
                                        restoredHistory,
                                        if (replace) prepared.parsed.streak else null,
                                        resolvedExtras,
                                        expectedItemsVersion = itemsVersion,
                                        expectedHistoryVersion = historyVersion
                                    )
                                ) {
                                    throw IllegalStateException(
                                        app.getString(R.string.error_read_backup)
                                    )
                                }
                                dataCommitted = true
                                restoreDataCommitted = true
                                staged.markDataCommitted()
                                resolvedExtras
                            }
                        } catch (error: Throwable) {
                            if (!dataCommitted) {
                                runCatching { staged.rollbackFiles() }
                                    .exceptionOrNull()
                                    ?.let { error.addSuppressed(it) }
                            }
                            if (error is RestoreConcurrentModificationException) {
                                throw IllegalStateException(
                                    app.getString(R.string.error_restore_library_changed),
                                    error
                                )
                            }
                            throw error
                        }

                        // Everything below is post-commit: the data has
                        // landed, so a failure here (in-memory swap, theme,
                        // extras, carried settings) must not flip the
                        // restore to "failed" — it reports success with a
                        // warning instead. Each step is wrapped on its own
                        // so one failure does not skip the rest.
                        var postCommitFailed = false
                        fun postCommit(step: () -> Unit) {
                            try {
                                step()
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Throwable) {
                                postCommitFailed = true
                            }
                        }
                        postCommit { onRestored(finalItems, restoredHistory) }
                        // Apply the bundled theme snapshot (mode, style, Custom
                        // settings, accent singletons) before the extras, so
                        // theme_extras.json — which carries the restored
                        // background image path — wins for extras. Backups from
                        // older versions have no theme entry and keep the
                        // current theme; an invalid code is ignored rather
                        // than failing the whole restore.
                        postCommit {
                            if (replace) {
                                staged.themePresetCode?.let { settings.applyThemeCode(it) }
                            }
                        }
                        postCommit {
                            if (!replace) {
                                // Merge keeps this phone's theme extras.
                            } else if (extras != null) {
                                settings.applyRestoredCustomExtras(extras)
                            } else if (replace) {
                                // No extras in the backup: the local theme
                                // image was quarantined with the other
                                // stale files, so drop the now-dangling
                                // path instead of adopting it.
                                settings.applyRestoredCustomExtras(
                                    settings.customExtras.copy(
                                        imagePath = null, imageEnabled = false
                                    )
                                )
                            }
                        }
                        postCommit {
                            if (replace) {
                                try {
                                    applySettingsSnapshot(staged.extrasJson)
                                } finally {
                                    // Refresh ViewModel caches the
                                    // snapshot wrote behind their back
                                    // (automation config, hunt8 A3),
                                    // even if a later field failed.
                                    onSettingsRestored()
                                }
                            }
                        }
                        restorePostCommitWarning = postCommitFailed

                        // Reminder re-arming and the backup nudge are side
                        // effects of a restore that already succeeded; their
                        // failure must not flip the reported result.
                        try {
                            // No ghost alarms after restore (issue #153):
                            // cancel alarms of titles the restore removed,
                            // then run every final title through the
                            // scheduler — it cancels for disabled/muted/
                            // completed/dropped and arms the rest, so a
                            // restored reminderEnabled=false also clears
                            // any alarm the old copy had armed. On IO
                            // with Apply progress (hunt7 A12): thousands
                            // of alarm calls must not freeze Main or sit
                            // indeterminate.
                            val finalIds = finalItems.map { it.id }.toSet()
                            val reminderCancels = previousItems.filter { old ->
                                old.id !in finalIds && old.reminderEnabled
                            }
                            val reminderTotal =
                                reminderCancels.size + finalItems.size
                            withContext(Dispatchers.IO) {
                                var done = 0
                                fun reportReminder() {
                                    if (reminderTotal > 0) {
                                        updateProcess { state ->
                                            state.advanceTo(
                                                ProcessStep.APPLY,
                                                doneBytes = done.toLong(),
                                                totalBytes = reminderTotal.toLong(),
                                                cancellable = false,
                                                progressUnit =
                                                    ProcessProgressUnit.FILES,
                                            )
                                        }
                                    }
                                }
                                reportReminder()
                                reminderCancels.forEach { old ->
                                    com.seriee.app.reminder.ReminderScheduler
                                        .cancelReminder(app, old.id)
                                    done++
                                    reportReminder()
                                }
                                finalItems.forEach { item ->
                                    com.seriee.app.reminder.ReminderScheduler
                                        .scheduleReminder(app, item)
                                    done++
                                    reportReminder()
                                }
                            }
                            maybeTriggerBackupReminder(
                                finalItems.size, importedDelta = imported.size
                            )
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Throwable) {
                            restorePostCommitWarning = true
                        }

                        Result.success(
                            BackupImportResult(
                                restoredCount = imported.size,
                                // Nested season/episode entries dropped while
                                // salvaging an item are data the user lost
                                // in the restore, so report them too.
                                skippedMalformed = prepared.parsed.skippedMalformedItems +
                                    prepared.parsed.skippedMalformedSeasonEntries +
                                    prepared.parsed.skippedHistoryEntries +
                                    historyOutcome.skipped,
                                skippedDuplicates = prepared.parsed.skippedDuplicateItems,
                                deletionsKept = mergeOutcome?.deletionsKept ?: 0,
                                ambiguousKept = mergeOutcome?.ambiguousKept ?: 0
                            )
                        )
                    } finally {
                        staged.discard()
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    Result.failure(error)
                }
                importResult = result
            } catch (error: CancellationException) {
                // Explicit cancel before Apply: no result callback, and
                // staging is reclaimed unless data already committed
                // (cancel is disabled then, so this is belt-and-braces).
                if (!restoreDataCommitted) {
                    withContext(Dispatchers.IO) {
                        // Never delete a journal/originals a failed or
                        // half-finished recovery still needs (H1).
                        if (!stagingHoldsJournalOrOriginals(stagingDir)) {
                            stagingDir.deleteRecursively()
                        }
                    }
                }
                throw error
            } finally {
                // Generation-aware (hunt7 A18): only the owning
                // restore clears its flags; a late finally must never
                // clear the next process's.
                if (backupImportGeneration == generation) {
                    backupImportInProgress = false
                    backupImportJob = null
                }
                endProcess(generation)
            }
            // Result lands in the holder notice after every guard is
            // released (hunt7 A10): the shell shows it while unlocked
            // and never dismisses a sheet for it. On a pre-commit
            // cancellation the rethrow above skips this, as before —
            // and the final-window checkpoint means an accepted
            // cancel can no longer have committed silently (A5).
            importResult?.let { outcome ->
                if (reportNotice) enqueueProcessNotice(outcome.fold(
                    onSuccess = { result ->
                        ProcessNotice(
                            kind = ProcessKind.RESTORE,
                            success = true,
                            count = result.restoredCount,
                            skipped = result.skippedTotal,
                            deletionsKept = result.deletionsKept,
                            ambiguousKept = result.ambiguousKept,
                            warning = restorePostCommitWarning,
                        )
                    },
                    onFailure = { error ->
                        ProcessNotice(
                            kind = ProcessKind.RESTORE,
                            success = false,
                            message = error.localizedMessage ?: "",
                        )
                    },
                ))
                onResult(outcome)
            }
        }
        processJob = backupImportJob
    }
}

/** True when staging still holds a commit journal or moved-aside
 *  originals that recovery may need — such staging is never deleted
 *  by generic cleanup (hunt9 H1). */
internal fun stagingHoldsJournalOrOriginals(stagingDir: java.io.File): Boolean =
    java.io.File(stagingDir, com.seriee.app.data.COMMIT_JOURNAL_NAME).isFile ||
        stagingDir.listFiles().orEmpty().any { it.name.startsWith("original_") }

internal const val MAX_FINGERPRINT_HASH_BYTES: Long = 256L * 1024 * 1024

internal const val MAX_PLAIN_BACKUP_BYTES = 64 * 1024 * 1024

/** Restore total cap (200 MB); decrypted plaintext may never exceed it. */
internal const val MAX_DECRYPTED_BACKUP_BYTES = 200L * 1024 * 1024

/** Free-space headroom kept while decrypting a backup to a temp file. */
internal const val DECRYPT_SPACE_MARGIN_BYTES = 1024L * 1024
/** theme_extras.json key carrying the BackupSettingsSnapshot string. */
internal const val SETTINGS_SNAPSHOT_KEY = "serieeSettings"

internal data class PreparedBackup(
    val staged: StagedBackup,
    val parsed: ParsedBackup
)

/** Restore merge/history computed on IO before the Copy/Apply steps. */
internal data class RestoreMergeData(
    val previousItems: List<MediaItem>,
    val itemsVersion: Long,
    val historyVersion: Long,
    val mergeOutcome: BackupMergeOutcome?,
    val finalItems: List<MediaItem>,
    val historyOutcome: WatchHistoryRules.TrimOutcome,
)

/**
 * Outcome of confirming a pending restore hand-off (hunt8 A7):
 * [Busy] keeps the pending confirmation/prompt (and, in the sheet,
 * the typed password) for a retry; [Stale] dropped it because it
 * expired or the file changed; [Accepted] handed it to the
 * preview/restore.
 */
enum class PendingConfirmResult { Accepted, Busy, Stale }
