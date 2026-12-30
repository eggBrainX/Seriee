package com.seriee.app

import android.app.Application
import android.content.Context
import java.io.File
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.seriee.app.data.AiApplyResult
import com.seriee.app.data.AiAuditEntry
import com.seriee.app.data.AiConfig
import com.seriee.app.data.AiPlan
import com.seriee.app.data.applyAiPlan as applyAiPlanPure
import com.seriee.app.data.undoAiPlanChecked
import com.seriee.app.data.AiAction
import com.seriee.app.data.AiAttachment
import com.seriee.app.data.AiProvider
import com.seriee.app.data.AiSafetyMode
import androidx.compose.runtime.mutableStateListOf
import com.seriee.app.data.AniListListClient
import com.seriee.app.data.AiringApply
import com.seriee.app.data.AiringRefresher
import com.seriee.app.data.DataSaverPolicy
import com.seriee.app.data.RefreshPolicy
import com.seriee.app.data.UnmeteredNetwork
import com.seriee.app.data.AppLanguage
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppLockTimeout
import com.seriee.app.data.AutoBackupInterval
import com.seriee.app.data.AutoBackupRules
import com.seriee.app.data.AutomationAction
import com.seriee.app.data.AutomationConfig
import com.seriee.app.data.AutomationLogEntry
import com.seriee.app.data.AutomationRule
import com.seriee.app.data.AutomationRules
import com.seriee.app.data.AutomationRunResult
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.StartTab
import com.seriee.app.data.FabStyle
import com.seriee.app.data.LibraryViewMode
import com.seriee.app.data.CustomThemeExtras
import com.seriee.app.data.EpisodeDecrement
import com.seriee.app.data.EpisodeIncrement
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.ImportError
import com.seriee.app.data.ImportException
import com.seriee.app.data.ImportMapper
import com.seriee.app.data.ImportMode
import com.seriee.app.data.ImportPhase
import com.seriee.app.data.ImportSource
import com.seriee.app.data.ImportUiState
import com.seriee.app.data.WatchTogetherSync
import com.seriee.app.data.BackupArchiveException
import com.seriee.app.data.BackupDataTooLargeException
import com.seriee.app.data.BackupExportException
import com.seriee.app.data.BackupExportRefusal
import com.seriee.app.data.planFullBackupExport
import com.seriee.app.data.validatePlainBackupExportSize
import com.seriee.app.data.writeFullBackupArchive
import com.seriee.app.data.ParsedBackup
import com.seriee.app.data.HealthIssue
import com.seriee.app.data.HealthIssueKind
import com.seriee.app.data.LibraryLoadIssue
import com.seriee.app.data.analyzeLibraryHealth
import com.seriee.app.data.mergeDuplicateGroup
import com.seriee.app.data.repairHealthIssue
import com.seriee.app.data.healthIssueStillApplies
import com.seriee.app.data.readPlainBackup
import com.seriee.app.data.MalXmlParser
import com.seriee.app.data.MarathonPlan
import com.seriee.app.data.MediaItem
import com.seriee.app.data.normalizeSeasons
import com.seriee.app.data.episodeKey
import com.seriee.app.data.ComingSoonRefetcher
import com.seriee.app.data.MetadataRepository
import com.seriee.app.data.ReleaseSchedules
import com.seriee.app.data.ScheduleFetch
import com.seriee.app.data.ScheduleRefetchState
import com.seriee.app.feature.discover.DiscoverStateHolder
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.PosterStore
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.LibraryMerge
import com.seriee.app.data.ThemePresetCodec
import com.seriee.app.feature.settings.SettingsStateHolder
import com.seriee.app.feature.backup.BackupImportHolder
import com.seriee.app.feature.detail.DetailHolder
import com.seriee.app.feature.library.LibraryHolder
import com.seriee.app.feature.progress.ProgressHolder
import com.seriee.app.data.StagedBackup
import com.seriee.app.data.stageBackupArchive
import com.seriee.app.ui.CyberAccent
import com.seriee.app.ui.CyberColors
import com.seriee.app.ui.NeoBrutalistColors
import com.seriee.app.ui.MetroAccent
import com.seriee.app.ui.MetroColors
import com.seriee.app.data.PdfCatalogScope
import com.seriee.app.data.PdfExportProgress
import com.seriee.app.data.ProcessProgressUnit
import com.seriee.app.data.ProcessStatusState
import com.seriee.app.data.ProcessStep
import com.seriee.app.ui.MigrationUiState
import com.seriee.app.ui.renderCollectionCsvShareFile
import com.seriee.app.ui.renderCollectionPdfShareFile
import com.seriee.app.ui.writeCollectionCsv
import com.seriee.app.ui.writeCollectionPdf
import com.seriee.app.ui.NeoTone
import com.seriee.app.data.UpdateChecker
import com.seriee.app.data.UpdateDownloader
import com.seriee.app.data.UpdateInfo
import com.seriee.app.data.UpdateNotification
import com.seriee.app.data.UpdatePolicy
import com.seriee.app.data.UpdateVerification
import com.seriee.app.data.UpdateVerifier
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchHistoryRules
import com.seriee.app.data.WatchStatus
import com.seriee.app.widget.SerieeWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Composition root over the feature state holders (tech-stack Task 4):
 * SettingsStateHolder, BackupImportHolder, DiscoverStateHolder,
 * ProgressHolder, DetailHolder, and LibraryHolder own their feature
 * state and operations; this class owns the shared library core
 * (items/history snapshots, load lifecycle, commit/merge saves, streak
 * fields, maintenance, quarantine recovery, update check) and delegates
 * every feature member to its holder with the original signatures, so
 * screens keep taking a single SerieeViewModel. It stays a delegating
 * facade by design — deleting it would only churn screen signatures.
 */
class SerieeViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SerieeRepository.shared(app)

    // Settings/theme preferences live in SettingsStateHolder (Task 4);
    // the delegated properties/setters below keep the existing API.
    private val settings = SettingsStateHolder(
        repo = repo,
        app = getApplication(),
        scope = viewModelScope,
        onThemeChanged = { scheduleWidgetThemeRefresh() },
    )
    private val backupHolder = BackupImportHolder(
        repo = repo,
        app = getApplication(),
        scope = viewModelScope,
        settings = settings,
        itemsProvider = { items },
        historyProvider = { history },
        isLoadedProvider = { isLoaded },
        loadIssueProvider = { libraryLoadIssue },
        commitItems = { commit(it) },
        commitReplaceItems = { commitReplaceImport(it) },
        onRestored = { finalItems, restoredHistory -> applyRestoredLibrary(finalItems, restoredHistory) },
        clearHistory = { clearHistory() },
        // Read at call time: both states are declared below this
        // holder, but no holder process can start during construction.
        migrationBusyProvider = { migrationBusy },
        automationBusyProvider = { automationBusy != null },
        // A Replace restore writes the carried automation master/rules
        // straight to the repository (hunt8 A3); reload the cache or
        // the UI/next pass keeps — and writes back — the pre-restore
        // config until process restart.
        onSettingsRestored = {
            _automationConfig.value = repo.loadAutomationConfig()
        },
    )
    private val progressHolder = ProgressHolder(
        repo = repo,
        settings = settings,
        itemsProvider = { items },
        commitItems = { commit(it) },
        historyProvider = { history },
        saveHistoryMerged = { saveHistoryMerged(it) },
        applyStreak = { days, best, watchDays -> applyStreak(days, best, watchDays) },
    )
    private val detailHolder = DetailHolder(
        app = getApplication(),
        itemsProvider = { items },
        commitItems = { commit(it) },
    )
    private val libraryHolder = LibraryHolder(
        itemsProvider = { items },
        commitItems = { commit(it) },
    )

    /**
     * False until the library has been read from storage. Parsing the whole
     * JSON library used to run on the main thread inside this constructor; now
     * it happens on a background thread while the splash is showing.
     */
    var isLoaded by mutableStateOf(false)
        private set

    /**
     * True when the initial library read threw. The UI swaps the
     * splash for an error state with Retry instead of holding the
     * splash forever; [retryStartupLoad] re-runs the same load.
     */
    var startupLoadFailed by mutableStateOf(false)
        private set

    private var startupLoadRunning = false

    /**
     * True when a write-behind save exhausted its automatic retries.
     * The in-memory library is intact; the banner offers a manual
     * retry that re-queues the retained snapshot.
     */
    var writeSaveFailed by mutableStateOf(false)
        private set

    fun retryPendingWrites() = repo.retryPendingWrites()

    /**
     * Bumped on every local change to [items] or [history]. A background
     * [refreshFromStorage] compares it before applying, so a slow read can
     * never overwrite an edit the user made in the meantime.
     */
    @Volatile
    private var stateVersion = 0

    /**
     * Repository versions this ViewModel's [items]/[history] snapshots belong
     * to (#169). A mismatch at save time means another writer (the widget)
     * changed storage underneath the in-memory snapshot, so the save merges
     * three-way instead of overwriting the external change. -1 = not loaded
     * yet, which never matches and therefore always merges.
     */
    @Volatile
    private var knownItemsVersion = -1L
    @Volatile
    private var knownHistoryVersion = -1L

    /**
     * Title id with a Library-health fix/refetch in flight, owned by
     * the view model so it survives rotation: dialog-local `remember`
     * forgot a running fix on rotate and let a second fix start on
     * the same title, with the older one committing last.
     */
    var healthFixBusyId by mutableStateOf<String?>(null)
        private set

    private val itemsState = mutableStateOf<List<MediaItem>>(emptyList())
    var items: List<MediaItem>
        get() = itemsState.value
        private set(value) {
            itemsState.value = value
            stateVersion++
        }
    val themeMode: AppThemeMode get() = settings.themeMode
    val themeStyle: AppThemeStyle get() = settings.themeStyle
    val neoTone: NeoTone get() = settings.neoTone
    val metroAccent: MetroAccent get() = settings.metroAccent
    val cyberAccent: CyberAccent get() = settings.cyberAccent
    val customAccent: Color get() = settings.customAccent
    val customBackgroundStart: Color get() = settings.customBackgroundStart
    val customBackgroundEnd: Color get() = settings.customBackgroundEnd
    val customGradient: Boolean get() = settings.customGradient
    val customGlass: Boolean get() = settings.customGlass
    val customHighContrast: Boolean get() = settings.customHighContrast
    val customExtras: CustomThemeExtras get() = settings.customExtras

    // In-app update check (GitHub Releases). Non-null [updateInfo] shows the dialog.
    private val _updateInfo = mutableStateOf<UpdateInfo?>(null)
    val updateInfo: UpdateInfo? get() = _updateInfo.value

    // In-app update download (own downloader): progress for the dialog's bar
    // and Cancel, plus the finished file the UI hands to the installer.
    var updateDownload by mutableStateOf(UpdateDownloadState())
        private set
    var pendingUpdateInstall by mutableStateOf<File?>(null)
        private set
    private var updateDownloadJob: Job? = null
    private var updateDownloadGeneration = 0

    /**
     * Guards every update-download state transition (hunt7 B): the
     * progress callback runs on an IO thread while Cancel runs on the
     * main thread, and their check-then-assign race could resurrect
     * `running=true` on a cancelled download, locking the dialog.
     */
    private val updateDownloadLock = Any()

    fun startUpdateDownload(context: Context, automatic: Boolean = false) {
        val info = _updateInfo.value ?: return
        val url = info.apkUrl ?: return
        if (!UpdateChecker.isTrustedUpdateUrl(url)) return
        // Wi-Fi-only / Data Saver gate (#598): an automatic download
        // waits for an unmetered network; a manual tap explains itself
        // in the dialog instead of silently doing nothing.
        if (!UpdatePolicy.downloadAllowed(
                wifiOnly = settings.updateWifiOnly,
                dataSaver = settings.dataSaver,
                unmetered = UnmeteredNetwork.unmetered.value,
                automatic = automatic,
            )
        ) {
            if (!automatic) {
                synchronized(updateDownloadLock) {
                    if (!updateDownload.running) {
                        updateDownload = updateDownload.copy(wifiBlocked = true)
                    }
                }
            }
            return
        }
        val generation = synchronized(updateDownloadLock) {
            if (updateDownload.running) return
            updateDownloadJob?.cancel()
            updateDownload = UpdateDownloadState(
                running = true,
                phase = UpdateDownloadPhase.Downloading,
                total = info.apkSizeBytes ?: 0L,
                startedAtMs = System.currentTimeMillis(),
            )
            ++updateDownloadGeneration
        }
        val appContext = context.applicationContext
        var lastNotifiedPercent = -1
        val job = viewModelScope.launch {
            val file = UpdateDownloader(appContext).download(
                url,
                // Asset name in the file name: an ABI switch for the same
                // version must not resume the other ABI's part file.
                UpdateChecker.updateFileName(
                    info.apkName?.removeSuffix(".apk") ?: info.version
                ),
                expectedSizeBytes = info.apkSizeBytes,
            ) { done, total ->
                synchronized(updateDownloadLock) {
                    if (updateDownloadGeneration == generation &&
                        updateDownload.running
                    ) {
                        updateDownload =
                            updateDownload.copy(done = done, total = total)
                    }
                }
                val percent = if (total > 0) ((done * 100) / total).toInt() else -1
                if (percent != lastNotifiedPercent) {
                    lastNotifiedPercent = percent
                    UpdateNotification.showProgress(
                        appContext, info.version, done, total
                    )
                }
            }
            if (file == null) {
                synchronized(updateDownloadLock) {
                    if (updateDownloadGeneration == generation) {
                        updateDownload = updateDownload.copy(
                            running = false,
                            failed = true,
                            phase = UpdateDownloadPhase.Failed,
                        )
                    }
                }
                UpdateNotification.cancel(appContext)
                return@launch
            }
            // Verify before anything is offered for install: SHA-256
            // from the release sums (when published) plus the signing
            // certificate/package match against the installed build.
            synchronized(updateDownloadLock) {
                if (updateDownloadGeneration == generation) {
                    updateDownload = updateDownload.copy(
                        phase = UpdateDownloadPhase.Verifying
                    )
                }
            }
            val verification = withContext(Dispatchers.IO) {
                UpdateVerifier.verify(appContext, file, info)
            }
            if (verification == UpdateVerification.Failed) {
                withContext(Dispatchers.IO) { runCatching { file.delete() } }
                synchronized(updateDownloadLock) {
                    if (updateDownloadGeneration == generation) {
                        updateDownload = updateDownload.copy(
                            running = false,
                            failed = true,
                            phase = UpdateDownloadPhase.Failed,
                            verificationFailed = true,
                        )
                    }
                }
                UpdateNotification.cancel(appContext)
                return@launch
            }
            // Automatic backup before update: a full backup in the
            // app's updates dir (restorable from Backup & Restore),
            // plus the user's auto-backup folder when configured.
            synchronized(updateDownloadLock) {
                if (updateDownloadGeneration == generation) {
                    updateDownload = updateDownload.copy(
                        phase = UpdateDownloadPhase.BackingUp,
                        verified = true,
                        checksumVerified =
                            verification == UpdateVerification.Verified,
                    )
                }
            }
            val backupOk = runCatching {
                val dir = java.io.File(appContext.filesDir, "updates").apply { mkdirs() }
                // Sanitized + timestamped (hunt9 M3): a slash in the tag
                // must not break the path, and a rerun must not overwrite
                // the previous good pre-update backup.
                val safeVersion = info.version.replace(Regex("[^A-Za-z0-9._-]"), "-")
                val backupFile = java.io.File(
                    dir,
                    "pre-update-backup-$safeVersion-${System.currentTimeMillis()}.zip"
                )
                backupHolder.exportFullBackup(
                    appContext, Uri.fromFile(backupFile), null,
                    markAsUserBackup = false
                ).isSuccess
            }.getOrDefault(false)
            backupHolder.maybeAutoBackup(appContext, force = true)
            synchronized(updateDownloadLock) {
                if (updateDownloadGeneration == generation) {
                    updateDownload = updateDownload.copy(
                        running = false,
                        phase = if (backupOk) {
                            UpdateDownloadPhase.Ready
                        } else {
                            UpdateDownloadPhase.BackupFailed
                        },
                        backupDone = backupOk,
                    )
                    pendingUpdateInstall = file
                }
            }
            UpdateNotification.showReady(appContext, info.version)
        }
        synchronized(updateDownloadLock) {
            if (updateDownloadGeneration == generation) {
                updateDownloadJob = job
            } else {
                job.cancel()
            }
        }
    }

    /** "Later": snooze the automatic offer until tomorrow. */
    fun laterUpdate() {
        repo.saveUpdateLaterUntil(UpdatePolicy.laterUntilMs(System.currentTimeMillis()))
        dismissUpdate()
    }

    /** "Skip this version": never auto-offer it again (manual still can). */
    fun skipUpdateVersion() {
        _updateInfo.value?.let { repo.saveSkippedUpdateVersion(it.version) }
        dismissUpdate()
    }

    /** Proceed to the ready state after a failed pre-update backup. */
    fun continueUpdateWithoutBackup() {
        synchronized(updateDownloadLock) {
            if (updateDownload.phase == UpdateDownloadPhase.BackupFailed) {
                updateDownload = updateDownload.copy(
                    phase = UpdateDownloadPhase.Ready
                )
            }
        }
    }

    fun cancelUpdateDownload() {
        val job = synchronized(updateDownloadLock) {
            updateDownloadGeneration++
            updateDownload = UpdateDownloadState()
            updateDownloadJob.also { updateDownloadJob = null }
        }
        job?.cancel()
    }

    fun consumePendingUpdateInstall() {
        pendingUpdateInstall = null
    }

    // Library load health (issue #88): non-null while a damaged stored
    // library awaits restore, export or discard; drives the recovery banner.
    private val _libraryLoadIssue = mutableStateOf<LibraryLoadIssue?>(null)
    val libraryLoadIssue: LibraryLoadIssue? get() = _libraryLoadIssue.value
    // Observable so Settings can show an inline spinner/status for a
    // manual check until the result lands (issue #536); the automatic
    // check stays silent in the UI unless Settings happens to be open.
    private val _updateCheckRunning = mutableStateOf(false)
    val updateCheckRunning: Boolean get() = _updateCheckRunning.value
    // A manual tap that arrives while the automatic check is already
    // running still earns the result Toast.
    private var updateCheckManualPending = false
    val reduceTransparency: Boolean get() = settings.reduceTransparency
    val batterySaverAmoled: Boolean get() = settings.batterySaverAmoled
    val hideStatusBar: Boolean get() = settings.hideStatusBar
    val hideNavigationBar: Boolean get() = settings.hideNavigationBar
    val keepScreenOn: Boolean get() = settings.keepScreenOn
    val lensProbeVerdict: Int get() = settings.lensProbeVerdict
    val lensProbeKey: String get() = settings.lensProbeKey
    val notificationPermissionAsked: Boolean get() = settings.notificationPermissionAsked
    val staleWatchingReminderEnabled: Boolean
        get() = settings.staleWatchingReminderEnabled
    val staleWatchingReminderDays: Int get() = settings.staleWatchingReminderDays
    val appLockEnabled: Boolean get() = settings.appLockEnabled
    val appLockTimeout: AppLockTimeout get() = settings.appLockTimeout
    val progressLocked: Boolean get() = progressHolder.progressLocked
    val smartOrder: Boolean get() = progressHolder.smartOrder
    val experimental120Hz: Boolean get() = settings.experimental120Hz

    // Automation rules (#426): master switch + per-rule toggles, persisted
    // in the repository. Loaded lazily on first read so construction stays
    // off the settings files until the UI (or the load-time run) asks.
    private val _automationConfig = mutableStateOf<AutomationConfig?>(null)
    val automationConfig: AutomationConfig
        get() = _automationConfig.value
            ?: repo.loadAutomationConfig().also { _automationConfig.value = it }
    private val _automationLog = mutableStateOf<List<AutomationLogEntry>?>(null)
    val automationLog: List<AutomationLogEntry>
        get() = _automationLog.value
            ?: repo.loadAutomationLog().also { _automationLog.value = it }

    /**
     * Which automation pass is running off the main thread, if any
     * (issue #536). The dialog disables Preview / Run now and the rule
     * switches while this is non-null, so a second tap cannot queue a
     * second run behind the first.
     */
    private val _automationBusy = mutableStateOf<AutomationBusyKind?>(null)
    val automationBusy: AutomationBusyKind? get() = _automationBusy.value

    /**
     * Last preview / run result, owned here instead of the dialog's
     * `remember` (hunt8 D8): rotating or closing/reopening the dialog
     * mid-pass used to land the result in a disposed composition, so
     * the spinner finished and nothing was ever shown. The preview is
     * keyed to the exact library/config snapshots it described — a
     * background refresh or a toggle change under the open dialog
     * invalidates it instead of leaving a stale action list on screen.
     */
    private val _automationPreview = mutableStateOf<AutomationPreviewState?>(null)
    val automationPreview: List<AutomationAction>?
        get() = _automationPreview.value?.takeIf {
            it.itemsSnapshot === items && it.configSnapshot === automationConfig
        }?.actions
    private val _automationLastRunCount = mutableStateOf<Int?>(null)
    val automationLastRunCount: Int? get() = _automationLastRunCount.value

    fun setAutomationMasterEnabled(enabled: Boolean) {
        // A toggle during a restore/migration would be overwritten by
        // the carried settings snapshot (or overwrite it from the
        // pre-restore cache): refuse it; the switch snaps back and
        // the dialog disables the controls meanwhile (hunt8 A3/A11).
        if (guardedProcessRunning || migrationBusy) return
        _automationPreview.value = null
        // Reload first: widget passes write acted records behind
        // this cache (hunt9 #14).
        _automationConfig.value = repo.loadAutomationConfig()
        val updated = automationConfig.copy(masterEnabled = enabled)
        _automationConfig.value = updated
        repo.saveAutomationConfig(updated)
    }

    fun setAutomationRuleEnabled(
        rule: AutomationRule,
        enabled: Boolean,
        preserveActed: Boolean = false
    ) {
        if (guardedProcessRunning || migrationBusy) return
        _automationPreview.value = null
        _automationConfig.value = repo.loadAutomationConfig()
        val current = automationConfig
        val rules = if (enabled) current.enabledRules + rule
        else current.enabledRules - rule
        // Explicitly (re-)enabling a rule re-arms it: forget what it
        // acted on before, so the next run/preview applies it afresh
        // instead of honouring overrides from before it was switched
        // off. Toggling the master switch alone does not clear this.
        val acted = if (!preserveActed && enabled &&
            rule !in current.enabledRules
        ) {
            current.acted.filterNot { it.rule == rule }.toSet()
        } else {
            current.acted
        }
        val updated = current.copy(enabledRules = rules, acted = acted)
        _automationConfig.value = updated
        repo.saveAutomationConfig(updated)
    }

    /**
     * What the enabled rules would change right now, without changing it.
     * Computed on [Dispatchers.Default] over the whole library (issue
     * #536): a large library must not freeze the dialog on the main
     * thread. The result lands in [automationPreview] (hunt8 D8), so it
     * survives rotation and dialog dismiss/reopen; a no-op while a pass
     * is already running (the dialog disables the buttons then).
     */
    fun previewAutomation() {
        if (_automationBusy.value != null) return
        // Never compute against a library mid-restore/migration
        // (hunt8 A11); the holder likewise refuses restore work
        // while a pass is busy, so the two cannot overlap.
        if (guardedProcessRunning || migrationBusy) {
            _automationPreview.value = null
            return
        }
        _automationPreview.value = null
        _automationBusy.value = AutomationBusyKind.Preview
        viewModelScope.launch {
            try {
                var actions: List<AutomationAction> = emptyList()
                var snapshotItems: List<MediaItem> = items
                var snapshotConfig: AutomationConfig = automationConfig
                var snapshotCurrent = false
                // Recompute if the library/config moved under the pass
                // (background refresh), so the preview never describes a
                // snapshot that is already gone. If it keeps moving past
                // the cap, report nothing rather than a stale preview
                // (issue #555).
                for (attempt in 0 until AUTOMATION_SNAPSHOT_ATTEMPTS) {
                    snapshotItems = items
                    snapshotConfig = automationConfig
                    actions = withContext(Dispatchers.Default) {
                        AutomationRules.preview(
                            snapshotItems, snapshotConfig, System.currentTimeMillis()
                        )
                    }
                    snapshotCurrent =
                        items === snapshotItems && automationConfig === snapshotConfig
                    if (snapshotCurrent) break
                }
                // A snapshot that never settled shows no preview at
                // all rather than a stale one (issue #555); the user
                // can tap Preview again once the library is quiet.
                _automationPreview.value = if (snapshotCurrent) {
                    AutomationPreviewState(actions, snapshotItems, snapshotConfig)
                } else {
                    null
                }
            } finally {
                _automationBusy.value = null
            }
        }
    }

    /**
     * Runs the enabled rules once, commits any changes through the normal
     * commit path, and records the run in the log. A no-op (master off /
     * nothing to do) still logs only when it actually changed something,
     * so the log stays meaningful.
     *
     * The rule pass and the pending-writes flush run off the main thread
     * (issue #536): both scale with the library / write queue and used to
     * freeze the dialog, with a second tap queuing a second run. Only the
     * commit and state swaps stay on Main. If the library or config moves
     * while the pass computes (background refresh, widget edit), the pass
     * recomputes on the fresh snapshot instead of committing over the
     * newer edit.
     *
     * [recordResult] is set only for the dialog's Run-now button: its
     * count lands in [automationLastRunCount] (hunt8 D8) so rotation or
     * dismiss/reopen cannot lose it, while cold-start passes never
     * greet the dialog with a stale count.
     */
    fun runAutomationNow(recordResult: Boolean = false) {
        if (_automationBusy.value != null) return
        if (guardedProcessRunning || migrationBusy) {
            if (recordResult) {
                _automationPreview.value = null
                _automationLastRunCount.value = 0
            }
            return
        }
        if (recordResult) {
            _automationPreview.value = null
            _automationLastRunCount.value = null
        }
        _automationBusy.value = AutomationBusyKind.Run
        viewModelScope.launch {
            try {
                val count = runAutomationPass()
                if (recordResult) _automationLastRunCount.value = count
            } finally {
                _automationBusy.value = null
            }
        }
    }

    private suspend fun runAutomationPass(): Int {
        var result: AutomationRunResult? = null
        var currentConfig = automationConfig
        var now = System.currentTimeMillis()
        var snapshotCurrent = false
        // If the library keeps moving under us, abort instead of
        // committing the stale pass: commit() merges against storage
        // only when the storage version moved, and a user edit that
        // already committed leaves the version matching, so the stale
        // list would overwrite that edit wholesale (issue #555). The
        // next run (or cold start) redoes the pass on fresh data.
        for (attempt in 0 until AUTOMATION_SNAPSHOT_ATTEMPTS) {
            val snapshotItems = items
            currentConfig = automationConfig
            now = System.currentTimeMillis()
            result = withContext(Dispatchers.Default) {
                AutomationRules.applyTracked(snapshotItems, currentConfig, now)
            }
            snapshotCurrent =
                items === snapshotItems && automationConfig === currentConfig
            if (snapshotCurrent) break
        }
        if (!snapshotCurrent) return 0
        val pass = result ?: return 0
        val actions = pass.actions
        var flushed = true
        if (actions.isNotEmpty()) {
            commit(pass.items)
            // Hunt5 D-L7: commit() only queues the items write. Flush
            // it to Room BEFORE persisting the acted records, so a
            // process death cannot leave acted records for changes
            // that never landed (which would block the rule from ever
            // redoing them). The reverse window — items landed, acted
            // lost — only re-offers the change once. The flush blocks
            // on the writer thread, so it waits on IO, not Main.
            // Items only: a history-store failure must not block the
            // acted records for library changes that did land.
            flushed = withContext(Dispatchers.IO) { repo.flushPendingItems() }
        }
        // Persist the acted records even on an action-free run: pruning
        // records whose trigger lapsed is what lets a later re-trigger
        // act, and losing the new records would let the next cold start
        // redo changes the user manually undid. After a failed flush the
        // queued write stays pending for retry, so the old records are
        // kept rather than recording acts for changes that never landed.
        if (pass.config != currentConfig && flushed) {
            _automationConfig.value = pass.config
            repo.saveAutomationConfig(pass.config, mergeActed = true)
        } else if (pass.config != currentConfig && actions.isNotEmpty()) {
            // The items write is still queued for write-behind retry.
            // Persist the acted records once it lands instead of never
            // (a later run would redo changes the user undid), but only
            // while the changed titles still hold the pass values: a
            // user edit/restore in between wins and the rule may act
            // afresh (issue #555).
            val pendingConfig = pass.config
            val changed = pass.items.filter { it.id in actions.map { a -> a.itemId }.toSet() }
            viewModelScope.launch {
                repeat(AUTOMATION_ACTED_RETRY_ATTEMPTS) {
                    delay(AUTOMATION_ACTED_RETRY_DELAY_MS)
                    if (withContext(Dispatchers.IO) { repo.flushPendingItems() }) {
                        if (!guardedProcessRunning && !migrationBusy &&
                            automationActedStillApplies(items, changed) &&
                            automationConfig == currentConfig
                        ) {
                            _automationConfig.value = pendingConfig
                            repo.saveAutomationConfig(pendingConfig, mergeActed = true)
                        }
                        return@launch
                    }
                }
            }
        }
        if (actions.isEmpty()) return 0
        // Status changes from rules (e.g. finale -> On Hold) sync to
        // AniList like manual edits do.
        val changedIds = actions.map { it.itemId }.toSet()
        pass.items.filter { it.id in changedIds }
            .forEach { settings.pushProgressToAniList(it) }
        val entry = AutomationLogEntry(
            atMillis = now,
            actionCount = actions.size,
            perRule = actions.groupingBy { it.rule }.eachCount(),
        )
        val log = (listOf(entry) + automationLog)
            .take(AutomationLogEntry.MAX_LOG_ENTRIES)
        _automationLog.value = log
        repo.saveAutomationLog(log)
        return actions.size
    }

    val appUnlocked: Boolean get() = settings.appUnlocked
    val gridView: Boolean get() = settings.gridView
    val libraryViewMode get() = settings.libraryViewMode
    val collectionView: Boolean get() = settings.collectionView
    val startTab: StartTab get() = settings.startTab

    /** Title pinned to the Countdown widget; null = automatic (soonest). */
    private val _countdownWidgetItemId = mutableStateOf(repo.loadCountdownWidgetItemId())
    val countdownWidgetItemId: String? get() = _countdownWidgetItemId.value

    fun setCountdownWidgetItemId(itemId: String?) {
        _countdownWidgetItemId.value = itemId
        repo.saveCountdownWidgetItemId(itemId)
        scheduleWidgetThemeRefresh()
    }
    val fabStyle: FabStyle get() = settings.fabStyle
    val hapticsEnabled: Boolean get() = settings.hapticsEnabled
    val reduceMotion: Boolean get() = settings.reduceMotion
    val animatedPoster: Boolean get() = settings.animatedPoster
    val hideTabsWhileScrolling: Boolean get() = settings.hideTabsWhileScrolling
    val settingsTilesEnabled: Boolean get() = settings.settingsTilesEnabled
    val dataSaver: Boolean get() = settings.dataSaver
    val posterAccentEnabled: Boolean get() = settings.posterAccent

    // Poster-following accent (#458): the extracted colour of the open
    // detail's poster, or null whenever the toggle is off, no detail is
    // open, or the poster yields no usable hue. MainActivity hands it to
    // SerieeTheme; the palette derivation itself is applyPosterAccent().
    private val _posterAccentColor = mutableStateOf<Color?>(null)
    val posterAccentColor: Color? get() = _posterAccentColor.value
    private var posterAccentJob: Job? = null
    private var posterAccentSource: String? = null

    /**
     * SerieeApp reports the open detail's poster (null when closed).
     * Extraction reuses accentFromPoster()'s poster-form policy, so a
     * crafted poster value never reaches Coil; results are cached per
     * poster string and a stale extraction can never land after the
     * detail moved on (the job is cancelled and the source re-checked).
     */
    fun updatePosterAccent(poster: String?) {
        if (!posterAccentEnabled || poster.isNullOrBlank()) {
            posterAccentJob?.cancel()
            posterAccentSource = null
            if (_posterAccentColor.value != null) {
                _posterAccentColor.value = null
                repo.savePosterAccentColor(null)
                scheduleWidgetThemeRefresh()
            }
            return
        }
        if (poster == posterAccentSource) return
        posterAccentSource = poster
        posterAccentJob?.cancel()
        posterAccentJob = viewModelScope.launch {
            val color = com.seriee.app.ui.accentFromPoster(getApplication(), poster)
            if (posterAccentSource == poster && posterAccentEnabled) {
                _posterAccentColor.value = color
                repo.savePosterAccentColor(
                    color?.toArgb()
                )
                scheduleWidgetThemeRefresh()
            }
        }
    }
    fun setAppUnlocked(value: Boolean) = settings.setAppUnlocked(value)
    fun markAppBackgrounded() = settings.markAppBackgrounded()
    fun shouldRelockOnResume(): Boolean = settings.shouldRelockOnResume()
    fun initialTabIndex(): Int = settings.initialTabIndex()
    fun consumeColdStartPage(restoredPage: Int): Int? = settings.consumeColdStartPage(restoredPage)
    fun noteTabVisited(index: Int) = settings.noteTabVisited(index)
    fun setStartTab(value: StartTab) = settings.setStartTab(value)
    fun setFabStyle(value: FabStyle) = settings.setFabStyle(value)
    fun setHapticsEnabled(value: Boolean) = settings.setHapticsEnabled(value)
    fun setReduceMotion(value: Boolean) = settings.setReduceMotion(value)
    fun setPosterAccent(value: Boolean) {
        settings.setPosterAccent(value)
        // Turning it off mid-detail restores the theme accent at once;
        // turning it on lets SerieeApp's effect re-report the poster.
        if (!value) updatePosterAccent(null)
    }
    fun setAnimatedPoster(value: Boolean) = settings.setAnimatedPoster(value)
    fun setHideTabsWhileScrolling(value: Boolean) =
        settings.setHideTabsWhileScrolling(value)
    fun setSettingsTilesEnabled(value: Boolean) =
        settings.setSettingsTilesEnabled(value)
    fun setDataSaver(value: Boolean) = settings.setDataSaver(value)
    val comingSoonPeriodicCheck: Boolean get() = settings.comingSoonPeriodicCheck
    val updateWifiOnly: Boolean get() = settings.updateWifiOnly
    fun setUpdateWifiOnly(value: Boolean) = settings.setUpdateWifiOnly(value)
    val updateAutoDownload: Boolean get() = settings.updateAutoDownload
    fun setUpdateAutoDownload(value: Boolean) = settings.setUpdateAutoDownload(value)
    fun setComingSoonPeriodicCheck(value: Boolean) {
        settings.setComingSoonPeriodicCheck(value)
        com.seriee.app.reminder.ComingSoonPeriodicScheduler
            .sync(getApplication<Application>())
        if (value) maybePeriodicScheduleCheck()
    }
    val language: AppLanguage get() = settings.language
    val posterLanguage: com.seriee.app.data.PosterLanguage get() = settings.posterLanguage
    fun setPosterLanguage(value: com.seriee.app.data.PosterLanguage) = settings.setPosterLanguage(value)

    /** Per-title poster language override (issue #439); refetches the poster in the new effective language. */
    fun setItemPosterLanguage(id: String, language: com.seriee.app.data.PosterLanguage?) {
        val item = items.find { it.id == id } ?: return
        if (item.posterLanguage == language) return
        upsert(item.copy(posterLanguage = language))
        refetchPoster(id)
    }

    /**
     * Refetches the title's poster from its source in the effective
     * language (per-title override, else global). Keeps the current
     * poster when the source has no variant.
     */
    // Per-title refetch generations (main-thread accessed): a slower
    // earlier fetch must never overwrite a later language choice.
    private val posterRefetchGenerations = HashMap<String, Int>()

    fun refetchPoster(id: String) {
        val item = items.find { it.id == id } ?: return
        if (item.source.isBlank() || item.sourceId.isBlank()) return
        val language = item.posterLanguage ?: settings.posterLanguage
        val generation = (posterRefetchGenerations[id] ?: 0) + 1
        posterRefetchGenerations[id] = generation
        viewModelScope.launch {
            val url = metadataRepo.fetchPoster(
                source = item.source,
                sourceId = item.sourceId,
                type = item.type,
                language = language,
                tmdbKey = settings.tmdbKey,
                omdbKey = settings.omdbKey,
            )
            if (posterRefetchGenerations[id] != generation) return@launch
            val context = getApplication<Application>()
            val current = items.find { it.id == id }
            // The language may have changed while the fetch was in flight.
            if (current != null &&
                (current.posterLanguage ?: settings.posterLanguage) != language
            ) {
                return@launch
            }
            if (current != null && current.poster != item.poster) {
                // The poster was changed by hand while the fetch ran —
                // never overwrite the newer manual choice with this
                // older fetch, and do not claim none was found.
                return@launch
            }
            if (url.isNullOrBlank() || current == null) {
                Toast.makeText(context, context.getString(R.string.poster_refetch_none), Toast.LENGTH_SHORT).show()
            } else {
                if (url != current.poster) upsert(current.copy(poster = url))
                Toast.makeText(context, context.getString(R.string.poster_refetch_done), Toast.LENGTH_SHORT).show()
            }
        }
    }
    val uiScalePercent: Int get() = settings.uiScalePercent
    val tmdbKey: String get() = settings.tmdbKey
    val omdbKey: String get() = settings.omdbKey
    val secretStorePlaintextFallback: Boolean get() = settings.secretStorePlaintextFallback
    // Marathon focus mode (issue #431): one active plan, persisted as a
    // device-local preference. Starting a new marathon replaces the old.
    private val _marathonPlan = mutableStateOf(repo.loadMarathonPlan())
    val marathonPlan: MarathonPlan? get() = _marathonPlan.value

    fun startMarathon(item: MediaItem, pacePerDay: Int) {
        val plan = MarathonPlan(
            itemId = item.id,
            pacePerDay = pacePerDay.coerceIn(MarathonPlan.MIN_PACE, MarathonPlan.MAX_PACE),
            startedOn = java.time.LocalDate.now().toString(),
            startWatched = item.watchedEpisodes
        )
        _marathonPlan.value = plan
        repo.saveMarathonPlan(plan)
    }

    /**
     * Pace changes keep the start snapshot and anchor the pace line
     * at today, so elapsed days are never re-priced (hunt10 M3).
     */
    fun setMarathonPace(pacePerDay: Int) {
        val current = _marathonPlan.value ?: return
        val item = items.firstOrNull { it.id == current.itemId }
        val today = java.time.LocalDate.now()
        val expectedNow = if (item != null) {
            val status = com.seriee.app.data.MarathonMode.status(current, item, today)
            (status.watchedSinceStart - status.paceDelta).coerceAtLeast(0)
        } else current.paceAnchorExpected
        val plan = current.copy(
            pacePerDay = pacePerDay.coerceIn(MarathonPlan.MIN_PACE, MarathonPlan.MAX_PACE),
            paceAnchorOn = today.toString(),
            paceAnchorExpected = expectedNow
        )
        _marathonPlan.value = plan
        repo.saveMarathonPlan(plan)
    }

    fun endMarathon() {
        _marathonPlan.value = null
        repo.saveMarathonPlan(null)
    }

    private val _streakDays = mutableStateOf(repo.loadStreakDays())
    val streakDays: Int get() = _streakDays.value
    private val _bestStreak = mutableStateOf(repo.loadBestStreak())
    val bestStreak: Int get() = _bestStreak.value
    private val _watchDays = mutableStateOf(repo.loadWatchDays())
    val watchDays: Set<String> get() = _watchDays.value

    private val historyState = mutableStateOf<List<WatchEvent>>(emptyList())
    var history: List<WatchEvent>
        get() = historyState.value
        private set(value) {
            historyState.value = value
            stateVersion++
        }

    private val _showWelcome = mutableStateOf(false)
    val showWelcome: Boolean get() = _showWelcome.value
    private val _showChangelog = mutableStateOf(false)
    val showChangelog: Boolean get() = _showChangelog.value
    // True while this version's What's New is unread, so the menu badge
    // only shows until it has been seen (#362).
    private val _changelogUnread = mutableStateOf(false)
    val changelogUnread: Boolean get() = _changelogUnread.value

    var showBackupReminder: Boolean
        get() = backupHolder.showBackupReminder
        private set(value) { backupHolder.showBackupReminder = value }

    private val metadataRepo = MetadataRepository()
    private val discoverHolder = DiscoverStateHolder(metadataRepo, viewModelScope) {
        // Data saver (#18): automatic Discover loads wait for Wi-Fi;
        // pull-to-refresh (force) is an explicit user action and runs.
        DataSaverPolicy.backgroundRefreshAllowed(
            settings.dataSaver,
            UnmeteredNetwork.unmetered.value
        )
    }

    val discoverMode: Int get() = discoverHolder.discoverMode
    val discoverTrending: List<MetadataResult> get() = discoverHolder.discoverTrending
    val discoverSeasonal: List<MetadataResult> get() = discoverHolder.discoverSeasonal
    val discoverLoading: Boolean get() = discoverHolder.discoverLoading
    val discoverFailed: Boolean get() = discoverHolder.discoverFailed
    val discoverPartialFailed: Boolean get() = discoverHolder.discoverPartialFailed
    val discoverDeferred: Boolean get() = discoverHolder.discoverDeferred
    val discoverProgress get() = discoverHolder.discoverProgress

    fun discoverListState(mode: Int): LazyListState = discoverHolder.discoverListState(mode)

    fun discoverResults(): List<MetadataResult> = discoverHolder.discoverResults()

    fun selectDiscoverMode(mode: Int) = discoverHolder.selectDiscoverMode(mode)

    fun loadDiscover(force: Boolean = false) = discoverHolder.loadDiscover(force)

    // Seasonal chart (issue #425)
    val chartSelection get() = discoverHolder.chartSelection
    val chartSort get() = discoverHolder.chartSort
    val chartTypeFilter get() = discoverHolder.chartTypeFilter
    val chartTagFilter get() = discoverHolder.chartTagFilter
    val chartLoading: Boolean get() = discoverHolder.chartLoading
    val chartFailed: Boolean get() = discoverHolder.chartFailed
    val chartPartialFailed: Boolean get() = discoverHolder.chartPartialFailed
    val chartDeferred: Boolean get() = discoverHolder.chartDeferred
    val chartProgress get() = discoverHolder.chartProgress
    fun chartDisplayResults() = discoverHolder.chartDisplayResults()
    fun chartTagOptions() = discoverHolder.chartTagOptions()
    val chartTotalCount: Int get() = discoverHolder.chartTotalCount
    fun selectChartSeason(season: com.seriee.app.data.AnimeSeason) = discoverHolder.selectChartSeason(season)
    fun shiftChartYear(delta: Int) = discoverHolder.shiftChartYear(delta)
    fun shiftChartSeason(steps: Int) = discoverHolder.shiftChartSeason(steps)
    fun selectChartYear(year: Int) = discoverHolder.selectChartYear(year)
    fun selectChartSort(sort: com.seriee.app.data.SeasonalSort) = discoverHolder.selectChartSort(sort)
    fun selectChartTypeFilter(type: com.seriee.app.data.ChartTypeFilter) = discoverHolder.selectChartTypeFilter(type)
    val chartGridColumns: Int get() = settings.chartGridColumns
    fun toggleChartGridColumns() =
        settings.setChartGridColumns(if (settings.chartGridColumns == 3) 2 else 3)
    fun selectChartTagFilter(tag: String?) = discoverHolder.selectChartTagFilter(tag)
    private val refresher = AiringRefresher(metadataRepo::fetchAiring, metadataRepo::fetchTvmazeAiring)

    @Volatile
    private var airingRefreshStarted = false
    val importState: ImportUiState get() = backupHolder.importState

    var backupImportInProgress: Boolean
        get() = backupHolder.backupImportInProgress
        private set(value) { backupHolder.backupImportInProgress = value }

    /** Shared restore/export process status (issue #535); null when idle. */
    val processStatus: com.seriee.app.data.ProcessStatusState?
        get() = backupHolder.processStatus

    val pendingReplacePreview: com.seriee.app.data.PendingReplacePreview?
        get() = backupHolder.pendingReplacePreview

    /**
     * Confirms the pending Replace preview in the holder (hunt8
     * A1/A2/A7): busy keeps it for a retry, expired/changed drops it.
     */
    fun confirmPendingReplacePreview(context: Context) =
        backupHolder.confirmPendingReplacePreview(context)

    fun cancelPendingReplacePreview() =
        backupHolder.cancelPendingReplacePreview()

    /** Encrypted-check result waiting for the sheet's password prompt. */
    val pendingEncryptedCheck: com.seriee.app.data.PendingEncryptedCheck?
        get() = backupHolder.pendingEncryptedCheck

    fun confirmPendingEncryptedCheck(context: Context, password: CharArray) =
        backupHolder.confirmPendingEncryptedCheck(context, password)

    fun cancelPendingEncryptedCheck() =
        backupHolder.cancelPendingEncryptedCheck()

    /** Terminal process result waiting to be shown while unlocked. */
    val pendingProcessNotice: com.seriee.app.data.ProcessNotice?
        get() = backupHolder.pendingProcessNotice

    fun consumePendingProcessNotice() =
        backupHolder.consumePendingProcessNotice()

    fun cancelProcess(): Boolean = backupHolder.cancelProcess()

    /**
     * QR-migration session state (hunt7 B): owned here, not by the
     * dialog composition, so rotation and the app-lock gate neither
     * cancel a transfer nor drop a committed apply's result. Jobs run
     * in [viewModelScope] via the holder's scope.
     */
    internal val migrationState = MigrationUiState(viewModelScope)

    /** True while a migration transfer/apply owns the library/files. */
    val migrationBusy: Boolean get() = migrationState.busy

    /** True while any guarded process (restore/export/PDF/CSV) runs. */
    val guardedProcessRunning: Boolean get() = backupHolder.isProcessRunning

    /**
     * PDF/CSV catalog export as guarded holder processes (hunt7 B):
     * same card/banner/cancel as backup export, so closing the sheet
     * or rotating never kills a render, and a catalog export can
     * never overlap a restore (or vice versa).
     *
     * Terminal results go through the holder's [ProcessNotice] path
     * (hunt8 D6), exactly like backup/restore: the shell shows them
     * only while unlocked, so a long render finishing after sheet
     * close, rotation or re-lock never toasts from a destroyed
     * composition or over the app-lock gate. Share variants render to
     * the cache and hand the file to the notice; the shell opens the
     * share sheet when it consumes it unlocked. Work runs against the
     * application context, never a captured activity.
     */
    fun startPdfCatalogExport(
        uri: Uri,
        scope: PdfCatalogScope,
    ) {
        val snapshot = items
        val app = getApplication<Application>()
        launchCatalogProcess(
            state = ProcessStatusState.exportPdf(),
            noticeFor = { result ->
                result.fold(
                    onSuccess = { count ->
                        com.seriee.app.data.ProcessNotice(
                            kind = com.seriee.app.data.ProcessKind.EXPORT_PDF,
                            success = true,
                            count = count,
                        )
                    },
                    onFailure = { err -> catalogFailureNotice(
                        com.seriee.app.data.ProcessKind.EXPORT_PDF, err
                    ) },
                )
            },
        ) { reportPages, onWriting ->
            writeCollectionPdf(app, uri, snapshot, scope, reportPages, onWriting)
        }
    }

    fun startPdfCatalogShare(scope: PdfCatalogScope) {
        val snapshot = items
        val app = getApplication<Application>()
        launchCatalogProcess(
            state = ProcessStatusState.exportPdf(),
            noticeFor = { result ->
                result.fold(
                    onSuccess = { file ->
                        com.seriee.app.data.ProcessNotice(
                            kind = com.seriee.app.data.ProcessKind.EXPORT_PDF,
                            success = true,
                            sharePath = file.absolutePath,
                        )
                    },
                    onFailure = { err -> catalogFailureNotice(
                        com.seriee.app.data.ProcessKind.EXPORT_PDF, err
                    ) },
                )
            },
        ) { reportPages, onWriting ->
            renderCollectionPdfShareFile(app, snapshot, scope, reportPages, onWriting)
        }
    }

    fun startCsvCatalogExport(uri: Uri) {
        val snapshot = items
        val app = getApplication<Application>()
        launchCatalogProcess(
            state = ProcessStatusState.exportCsv(),
            noticeFor = { result ->
                result.fold(
                    onSuccess = { count ->
                        com.seriee.app.data.ProcessNotice(
                            kind = com.seriee.app.data.ProcessKind.EXPORT_CSV,
                            success = true,
                            count = count,
                        )
                    },
                    onFailure = { err -> catalogFailureNotice(
                        com.seriee.app.data.ProcessKind.EXPORT_CSV, err
                    ) },
                )
            },
        ) { _, onWriting ->
            writeCollectionCsv(app, uri, snapshot, onWriting)
        }
    }

    fun startCsvCatalogShare() {
        val snapshot = items
        val app = getApplication<Application>()
        launchCatalogProcess(
            state = ProcessStatusState.exportCsv(),
            noticeFor = { result ->
                result.fold(
                    onSuccess = { file ->
                        com.seriee.app.data.ProcessNotice(
                            kind = com.seriee.app.data.ProcessKind.EXPORT_CSV,
                            success = true,
                            sharePath = file.absolutePath,
                        )
                    },
                    onFailure = { err -> catalogFailureNotice(
                        com.seriee.app.data.ProcessKind.EXPORT_CSV, err
                    ) },
                )
            },
        ) { _, onWriting ->
            renderCollectionCsvShareFile(app, snapshot, onWriting)
        }
    }

    private fun catalogFailureNotice(
        kind: com.seriee.app.data.ProcessKind,
        err: Throwable,
    ) = com.seriee.app.data.ProcessNotice(
        kind = kind,
        success = false,
        message = err.localizedMessage ?: "",
    )

    private fun <T> launchCatalogProcess(
        state: ProcessStatusState,
        noticeFor: (Result<T>) -> com.seriee.app.data.ProcessNotice,
        block: suspend (
            reportPages: (PdfExportProgress) -> Unit,
            onWriting: () -> Unit,
        ) -> Result<T>,
    ) {
        val generation = backupHolder.tryBeginExternalProcess(state)
        if (generation == null) {
            backupHolder.postProcessNotice(
                catalogFailureNotice(
                    state.kind,
                    IllegalStateException(
                        getApplication<Application>()
                            .getString(R.string.process_busy)
                    ),
                )
            )
            return
        }
        val job = viewModelScope.launch {
            var result: Result<T>? = null
            var cancelled = false
            try {
                result = block(
                    { progress ->
                        backupHolder.updateExternalProcess(generation) {
                            it.copy(
                                doneBytes = progress.pagesDone.toLong(),
                                totalBytes = progress.pagesTotal
                                    .takeIf { total -> total > 0 }?.toLong(),
                                progressUnit = ProcessProgressUnit.PAGES,
                            )
                        }
                    },
                    {
                        backupHolder.enterExternalProcessCommitStep(
                            generation, ProcessStep.WRITE
                        )
                    },
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                cancelled = true
            } finally {
                backupHolder.endExternalProcess(generation)
            }
            // Posted to the holder, not a sheet callback (hunt8 D6):
            // the shell consumes it only while unlocked, whenever
            // that is, and a share file in the notice opens its sheet
            // then — never over the lock gate.
            backupHolder.postProcessNotice(
                if (cancelled) {
                    com.seriee.app.data.ProcessNotice(
                        kind = state.kind,
                        success = false,
                        cancelled = true,
                    )
                } else {
                    noticeFor(
                        result ?: Result.failure(
                            IllegalStateException("catalog export produced no result")
                        )
                    )
                }
            )
        }
        backupHolder.registerExternalProcessJob(generation, job)
    }

    // Single source of truth: versionCode/versionName in app/build.gradle.kts,
    // generated into BuildConfig. No hardcoded fallbacks here.
    val currentVersionCode: Int = BuildConfig.VERSION_CODE
    val currentVersionName: String = BuildConfig.VERSION_NAME

    @Volatile
    private var latestActivePosters: Set<String> = emptySet()

    /**
     * Poster set the last completed prune ran against; null until the
     * first prune of this process. Pruning scans the poster directory, so
     * edit bursts that do not change which posters are referenced (the
     * common progress/rating edit) skip it entirely.
     */
    @Volatile
    private var lastPrunedPosters: Set<String>? = null

    // Maintenance work accumulated across the debounce window: a burst
    // coalesces into one run, but a prune/refresh requested by any edit
    // in the burst must not be lost when a later edit reschedules it.
    @Volatile
    private var pendingPosterPrune = false

    @Volatile
    private var pendingWidgetRefresh = false
    private var maintenanceJob: Job? = null
    private var staleReminderJob: Job? = null
    private var widgetThemeJob: Job? = null

    /**
     * Reconciles stale continue-watching alarms (#432) off the main
     * thread, debounced so an edit burst (import, mark-all) sweeps once
     * with the newest items/history instead of once per commit. The
     * scheduler itself skips unchanged alarms.
     */
    private fun scheduleStaleWatchingReminders() {
        staleReminderJob?.cancel()
        val app = getApplication<Application>()
        staleReminderJob = viewModelScope.launch(Dispatchers.IO) {
            delay(300)
            // A failed sweep must never crash the app or leak into the
            // next test; the next commit/open reconciles again.
            runCatching {
                com.seriee.app.reminder.StaleWatchingReminderScheduler.scheduleAll(
                    app, items, history,
                    enabled = settings.staleWatchingReminderEnabled,
                    days = settings.staleWatchingReminderDays,
                    sent = repo.loadStaleWatchingReminderSent(),
                    saveSent = repo::saveStaleWatchingReminderSent,
                )
            }
        }
    }

    /**
     * Replace-import commit (hunt9 M7): new library + cleared history
     * in ONE repository transaction, version-guarded, instead of
     * commit-then-clear with a crash window between them.
     */
    private fun commitReplaceImport(newItems: List<MediaItem>) {
        val ok = repo.saveRestoredData(
            newItems.distinctBy { it.id },
            emptyList(),
            null,
            null,
            // Holder already version-checked the merge window; guard
            // against the current stored version for the commit itself.
            expectedItemsVersion = repo.itemsVersion(),
        )
        check(ok) { "replace import commit failed" }
        items = newItems.distinctBy { it.id }
        history = emptyList()
        knownItemsVersion = repo.itemsVersion()
        knownHistoryVersion = repo.historyVersion()
        latestActivePosters = items
            .mapNotNull { it.poster.takeIf { p -> p.isNotBlank() } }
            .toSet()
        scheduleMaintenance(prunePosters = true, refreshWidgets = true)
        scheduleStaleWatchingReminders()
    }

    private fun commit(newItems: List<MediaItem>) {
        val base = items
        val local = newItems.distinctBy { it.id }
        // Fast path: nobody else saved since our snapshot, queue as before.
        // The version check and the queueing are atomic in the repository,
        // so a widget save cannot slip between them. On mismatch the widget
        // changed storage underneath us: merge our edit onto the newest
        // stored list so its increment survives (#169).
        val fastSave = repo.saveItemsAsyncIfVersion(knownItemsVersion, local)
        val uniqueItems: List<MediaItem>
        if (fastSave != null) {
            // Show the repository-stamped snapshot (deletion tombstones
            // included), not the unstamped local edit: exports read this
            // state, and an unstamped copy would lose the deletions (#387).
            uniqueItems = fastSave.second
            knownItemsVersion = fastSave.first
        } else {
            val (merged, version) = repo.updateItemsAsync { remote ->
                LibraryMerge.mergeItems(base, local, remote)
            }
            uniqueItems = merged
            knownItemsVersion = version
        }
        items = uniqueItems
        val posters = uniqueItems
            .mapNotNull { it.poster.takeIf { p -> p.isNotBlank() } }
            .toSet()
        latestActivePosters = posters
        // A no-op commit (same list) needs neither a poster-directory scan
        // nor a widget re-render; a poster-unchanged edit still refreshes
        // widgets but skips the prune.
        val changed = uniqueItems.size != base.size ||
            uniqueItems.indices.any { uniqueItems[it] !== base[it] && uniqueItems[it] != base[it] }
        if (changed) {
            scheduleMaintenance(
                prunePosters = posters != lastPrunedPosters,
                refreshWidgets = true,
            )
            scheduleStaleWatchingReminders()
        }
    }

    /**
     * Poster pruning and widget refreshes touch the file system and RemoteViews,
     * so they run off the main thread. Debouncing coalesces bursts (imports,
     * mark-all-watched) and guarantees the prune sees the newest poster set.
     */
    /**
     * Applies a completed backup restore to the in-memory state (called by
     * BackupImportHolder once the data commit is durable): the restore is
     * staged so the reported result can never contradict what landed
     * (#170) — files commit first, then items/history/streak/extras persist
     * in ONE synchronous commit, and only then is in-memory state swapped.
     */
    private fun applyRestoredLibrary(finalItems: List<MediaItem>, restoredHistory: List<WatchEvent>) {
        items = finalItems
        history = WatchHistoryRules.reconcile(restoredHistory, finalItems)
        // saveRestoredData replaced both stores, so adopt the versions it
        // bumped (#169): the in-memory snapshot is now the stored one.
        knownItemsVersion = repo.itemsVersion()
        knownHistoryVersion = repo.historyVersion()
        latestActivePosters = finalItems
            .mapNotNull { it.poster.takeIf { p -> p.isNotBlank() } }
            .toSet()
        // Restore writes poster files outside commit(), so prune even if
        // the referenced set happens to match the last prune.
        scheduleMaintenance(prunePosters = true, refreshWidgets = true)
        // The restore succeeded, so any quarantined damaged payload is
        // resolved: clear it and the recovery banner instead of leaving
        // the old payload restorable over the restored library (#155).
        repo.discardQuarantinedData()
        _libraryLoadIssue.value = null
        _streakDays.value = repo.loadStreakDays()
        _bestStreak.value = repo.loadBestStreak()
        _watchDays.value = repo.loadWatchDays()
        scheduleStaleWatchingReminders()
    }

    private fun scheduleMaintenance(prunePosters: Boolean, refreshWidgets: Boolean) {
        if (prunePosters) pendingPosterPrune = true
        if (refreshWidgets) pendingWidgetRefresh = true
        maintenanceJob?.cancel()
        val app = getApplication<Application>()
        maintenanceJob = viewModelScope.launch(Dispatchers.IO) {
            delay(200)
            if (pendingPosterPrune) {
                pendingPosterPrune = false
                // Posters referenced only by quarantined entries stay: the
                // user may still recover those entries, and recovery must
                // not come back posterless. Parsing is skipped entirely
                // when no quarantine exists (the common case).
                val quarantinedPosters = if (repo.quarantinedData() != null) {
                    repo.recoverQuarantinedItems()
                        .mapNotNull { it.poster.takeIf { p -> p.isNotBlank() } }
                        .toSet()
                } else {
                    emptySet()
                }
                val active = latestActivePosters
                PosterStore.pruneUnused(app, active + quarantinedPosters)
                lastPrunedPosters = active
            }
            if (pendingWidgetRefresh) {
                pendingWidgetRefresh = false
                SerieeWidgetProvider.notifyChanged(app)
            }
        }
    }

    /**
     * The launcher widget mirrors the resolved palette. Theme edits arrive on
     * every slider or picker move, so debounce the burst into a single rebuild;
     * [SerieeWidgetProvider.notifyChanged] is a no-op when no widget is placed.
     */
    private fun scheduleWidgetThemeRefresh() {
        widgetThemeJob?.cancel()
        val app = getApplication<Application>()
        widgetThemeJob = viewModelScope.launch(Dispatchers.IO) {
            delay(250)
            SerieeWidgetProvider.notifyChanged(app)
        }
    }

    fun dismissBackupReminder() = backupHolder.dismissBackupReminder()

    /**
     * Recovery for a damaged stored library (issue #88): re-reads the
     * quarantined payload with the lenient decoder and merges whatever could
     * be salvaged back into the library. Entries already in the library win
     * (they are newer); the quarantine is cleared only when at least one
     * entry came back. [onResult] receives how many entries were restored.
     */
    fun restoreFromQuarantine(onResult: (Int) -> Unit) {
        viewModelScope.launch {
            val recovered = withContext(Dispatchers.IO) { repo.recoverQuarantinedItems() }
            val missing = recovered.filter { entry -> items.none { it.id == entry.id } }
            if (missing.isEmpty()) {
                onResult(0)
                return@launch
            }
            val base = items
            val localMerged = (items + missing).distinctBy { it.id }
            val merged = withContext(Dispatchers.IO) {
                // Save synchronously BEFORE clearing the quarantine: the
                // save's overwrite boundary re-reads the still-damaged stored
                // payload, and it must find the quarantine slot occupied
                // (first copy wins) instead of re-quarantining it after the
                // slot clears. An async save here races the discard below:
                // the writer thread's overwrite boundary runs after the slot
                // is empty and resurrects the quarantine — the banner and the
                // backup come back even though the library is clean now.
                // Merge onto the newest stored list so a widget increment
                // landed in the meantime is not overwritten (#169); the save
                // itself is still synchronous, before the discard below.
                val (saved, savedVersion) = repo.updateItems { remote ->
                    LibraryMerge.mergeItems(base, localMerged, remote)
                }
                knownItemsVersion = savedVersion
                repo.discardQuarantinedData()
                saved
            }
            // The state updates commit() performs, minus the async save that
            // has already landed above.
            items = merged
            latestActivePosters = merged
                .mapNotNull { it.poster.takeIf { p -> p.isNotBlank() } }
                .toSet()
            scheduleMaintenance(prunePosters = true, refreshWidgets = true)
            _libraryLoadIssue.value = null
            onResult(missing.size)
        }
    }

    /** Quarantined entries for the recovery screen (issue #385). */
    fun quarantineEntries(): List<com.seriee.app.data.QuarantineEntry> =
        repo.quarantineEntries()

    /**
     * Restores one quarantined entry (issue #385): a library entry is
     * lenient-decoded (repairing invalid fields) and merged back unless
     * the title already exists; a history entry rejoins the watch
     * history. The entry leaves quarantine only after the save lands,
     * mirroring [restoreFromQuarantine]'s ordering. [onResult] receives
     * whether the entry was resolved.
     */
    fun restoreQuarantineEntry(
        entry: com.seriee.app.data.QuarantineEntry,
        onResult: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                when (entry.slot) {
                    com.seriee.app.data.QuarantineSlot.Library -> {
                        val item = repo.recoverQuarantineItem(entry)
                            ?: return@withContext false
                        if (items.none { it.id == item.id }) {
                            val base = items
                            val localMerged = items + item
                            val (saved, savedVersion) = repo.updateItems { remote ->
                                LibraryMerge.mergeItems(base, localMerged, remote)
                            }
                            knownItemsVersion = savedVersion
                            withContext(Dispatchers.Main) { items = saved }
                        }
                        repo.removeQuarantineEntry(entry)
                    }
                    com.seriee.app.data.QuarantineSlot.History -> {
                        val event = repo.recoverQuarantineEvent(entry)
                            ?: return@withContext false
                        if (event !in history) {
                            // Atomic merge like every other history write
                            // (#169): a concurrent append (widget +1) that
                            // landed while the dialog was open must survive.
                            val base = history
                            val localMerged = (history + event)
                                .sortedByDescending { it.watchedAt }
                            val (saved, savedVersion) = repo.updateHistory { remote ->
                                com.seriee.app.data.LibraryMerge.mergeHistory(
                                    base, localMerged, remote,
                                )
                            }
                            knownHistoryVersion = savedVersion
                            withContext(Dispatchers.Main) { history = saved }
                        }
                        repo.removeQuarantineEntry(entry)
                    }
                }
            }
            if (resolved) {
                _libraryLoadIssue.value = repo.loadIssue()
                scheduleMaintenance(prunePosters = true, refreshWidgets = true)
            }
            onResult(resolved)
        }
    }

    /** Discards one quarantined entry; the UI confirms first (issue #385). */
    suspend fun discardQuarantineEntry(entry: com.seriee.app.data.QuarantineEntry): Boolean =
        withContext(Dispatchers.IO) {
            val removed = repo.removeQuarantineEntry(entry)
            if (removed) _libraryLoadIssue.value = repo.loadIssue()
            removed
        }

    /** Writes one entry's raw payload to [uri] (issue #385). */
    suspend fun exportQuarantineEntry(
        context: Context,
        uri: Uri,
        entry: com.seriee.app.data.QuarantineEntry
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(entry.raw.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error(getApplication<Application>().getString(R.string.error_open_output))
        }.onFailure { if (it is CancellationException) throw it }
    }

    /** Throws the quarantined payload away; the UI asks for confirmation first. */
    fun discardQuarantinedData() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.discardQuarantinedData() }
            _libraryLoadIssue.value = repo.loadIssue()
        }
    }

    /** Writes the raw quarantined payload to [uri] so the user keeps a copy. */
    suspend fun exportQuarantinedData(context: Context, uri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = repo.quarantinedData()
                    ?: error(getApplication<Application>().getString(R.string.error_open_output))
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(raw.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error(getApplication<Application>().getString(R.string.error_open_output))
            }.onFailure { if (it is CancellationException) throw it }
        }

    /**
     * Re-reads storage after the widget changed it. Runs on a background
     * thread (it used to parse the whole library on the main thread on every
     * resume) and is dropped if the user edited anything while it was reading.
     */
    fun refreshFromStorage() {
        if (!isLoaded) return
        val startedAt = stateVersion
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                // Repair under the repository lock so the transform sees the
                // newest history and library together, and persist the repair
                // atomically.
                val repair = repo.repairHistory { latest, latestItems ->
                    WatchHistoryRules.reconcile(latest, latestItems).takeIf { it != latest }
                }
                StorageSnapshot(
                    items = repair.items,
                    history = repair.history,
                    itemsVersion = repair.itemsVersion,
                    historyVersion = repair.historyVersion,
                    streakDays = repo.loadStreakDays(),
                    bestStreak = repo.loadBestStreak(),
                    watchDays = repo.loadWatchDays(),
                    loadIssue = repo.loadIssue()
                )
            }
            if (startedAt != stateVersion) return@launch
            // Adopting the snapshot also adopts its versions; when the
            // refresh is dropped above, the known versions stay stale so the
            // next save merges instead of overwriting the widget's change.
            knownItemsVersion = snapshot.itemsVersion
            knownHistoryVersion = snapshot.historyVersion
            if (snapshot.items != items) items = snapshot.items
            if (snapshot.loadIssue != _libraryLoadIssue.value) {
                _libraryLoadIssue.value = snapshot.loadIssue
            }
            if (snapshot.history != history) history = snapshot.history
            if (snapshot.streakDays != _streakDays.value) _streakDays.value = snapshot.streakDays
            if (snapshot.bestStreak != _bestStreak.value) _bestStreak.value = snapshot.bestStreak
            if (snapshot.watchDays != _watchDays.value) _watchDays.value = snapshot.watchDays
            // A widget increment may have moved a title's activity
            // baseline; re-arm its stale reminder from the new one.
            scheduleStaleWatchingReminders()
        }
    }

    private class LoadedData(
        val items: List<MediaItem>,
        val itemsVersion: Long,
        val history: List<WatchEvent>,
        val historyVersion: Long
    )

    private class StorageSnapshot(
        val items: List<MediaItem>,
        val history: List<WatchEvent>,
        val itemsVersion: Long,
        val historyVersion: Long,
        val streakDays: Int,
        val bestStreak: Int,
        val watchDays: Set<String>,
        val loadIssue: LibraryLoadIssue?
    )

    /** Forces queued writes to storage; call when the app leaves the foreground. */
    fun flushPendingWrites() {
        repo.flushPendingWrites()
    }

    private fun maybeTriggerBackupReminder(itemCount: Int, importedDelta: Int = 0) =
        backupHolder.maybeTriggerBackupReminder(itemCount, importedDelta)

    val autoBackupEnabled get() = backupHolder.autoBackupEnabled
    val autoBackupFolderUri get() = backupHolder.autoBackupFolderUri
    val autoBackupInterval get() = backupHolder.autoBackupInterval
    val autoBackupFailureCount get() = backupHolder.autoBackupFailureCount
    val autoBackupJsonOnlyFallback get() = backupHolder.autoBackupJsonOnlyFallback
    val backupSkippedFileCount get() = backupHolder.backupSkippedFileCount
    val restorePostCommitWarning get() = backupHolder.restorePostCommitWarning
    val autoBackupPasswordSet get() = backupHolder.autoBackupPasswordSet
    val autoBackupRunning get() = backupHolder.autoBackupRunningState

    fun refreshAutoBackupPasswordState() = backupHolder.refreshAutoBackupPasswordState()

    fun setAutoBackupPassword(password: String?) =
        backupHolder.setAutoBackupPassword(password)
    val restoreReplaceMode get() = backupHolder.restoreReplaceMode

    init {
        com.seriee.app.reminder.ReminderScheduler.createNotificationChannel(app)
        // Data saver (#18): when unmetered connectivity is regained,
        // re-run the background work deferred while metered. Airing
        // refresh left its started flag unset in that case, so the same
        // entry point runs it now; the update check and Discover auto
        // load self-gate on their usual intervals/policies.
        viewModelScope.launch {
            var wasUnmetered = UnmeteredNetwork.unmetered.value
            UnmeteredNetwork.unmetered.collect { nowUnmetered ->
                if (nowUnmetered && !wasUnmetered && isLoaded && settings.dataSaver) {
                    startAiringRefresh()
                    maybePeriodicScheduleCheck()
                    checkForUpdates(app, manual = false)
                    discoverHolder.loadDiscover(force = false)
                }
                wasUnmetered = nowUnmetered
            }
        }
        viewModelScope.launch {
            repo.writeFailure.collect { writeSaveFailed = it }
        }
        loadLibraryAtStartup(app)
    }

    /**
     * Initial library read, factored out of `init` so a failure can be
     * retried from the startup error state. A throw from the repair /
     * read path sets [startupLoadFailed] instead of leaving
     * [isLoaded] false (and the splash up) forever; cancellation is
     * never converted into a failure.
     */
    private fun loadLibraryAtStartup(app: Application) {
        if (startupLoadRunning || isLoaded) return
        startupLoadRunning = true
        startupLoadFailed = false
        viewModelScope.launch {
            try {
                runStartupLoad(
                    load = {
                        withContext(Dispatchers.IO) {
                            // Re-point events whose item id vanished (delete + re-add
                            // gives the title a new UUID) at the current item and persist
                            // the repair atomically. repairHistory reads the newest items
                            // inside its write lock, so a concurrent library edit cannot
                            // mis-remap events against a stale snapshot.
                            val repair = repo.repairHistory { latest, latestItems ->
                                WatchHistoryRules.reconcile(latest, latestItems)
                                    .takeIf { it != latest }
                            }
                            LoadedData(
                                repair.items,
                                repair.itemsVersion,
                                repair.history,
                                repair.historyVersion
                            )
                        }
                    },
                    onSuccess = { loaded ->
                        knownItemsVersion = loaded.itemsVersion
                        knownHistoryVersion = loaded.historyVersion
                        itemsState.value = loaded.items
                        historyState.value = loaded.history
                        _libraryLoadIssue.value = repo.loadIssue()
                        // isLoaded flips last: if the post-load step
                        // throws, runStartupLoad routes to the error
                        // state and Retry can run again (its guard
                        // keys on isLoaded) instead of crashing with
                        // the library half-announced (hunt7 C10).
                        onDataLoaded(app, loaded.items)
                        isLoaded = true
                    },
                    onFailure = { startupLoadFailed = true }
                )
            } finally {
                startupLoadRunning = false
            }
        }
    }

    /** Retry from the startup error state; no-op once loaded. */
    fun retryStartupLoad() = loadLibraryAtStartup(getApplication())

    /** Everything that used to run in `init` and needs the library to be present. */
    private fun onDataLoaded(app: Application, loaded: List<MediaItem>) {
        val lastSeen = repo.loadLastSeenVersionCode()
        // First run: show the welcome slides. People who already use the app
        // (existing library or a previously seen version) are not shown them.
        if (!repo.loadOnboardingDone()) {
            if (loaded.isNotEmpty() || lastSeen > 0) repo.saveOnboardingDone(true)
            else _showWelcome.value = true
        }
        _changelogUnread.value = lastSeen < currentVersionCode
        // Show changelog once per version upgrade (never on top of the welcome)
        if (!_showWelcome.value && lastSeen < currentVersionCode) {
            _showChangelog.value = true
        }
        // Refresh alarms for any pending items (the scheduler picks the
        // target). AlarmManager calls are binder IPC per title, so the
        // sweep runs off the main thread; unchanged alarms are skipped
        // inside the scheduler.
        viewModelScope.launch(Dispatchers.IO) {
            loaded.forEach { item ->
                if (item.reminderEnabled) {
                    com.seriee.app.reminder.ReminderScheduler.scheduleReminder(app, item)
                }
            }
            runCatching {
                com.seriee.app.reminder.StaleWatchingReminderScheduler.scheduleAll(
                    app, loaded, history,
                    enabled = settings.staleWatchingReminderEnabled,
                    days = settings.staleWatchingReminderDays,
                    sent = repo.loadStaleWatchingReminderSent(),
                    saveSent = repo::saveStaleWatchingReminderSent,
                )
            }
        }
        startAiringRefresh()
        maybePeriodicScheduleCheck()
        // Automation rules (#426) run once per cold start AFTER the
        // airing refresh settles (chained in startAiringRefresh): rules
        // read airing fields, and firing them on the pre-refresh snapshot
        // could act on episodes that aired while the app was closed.
        // When data saver defers the refresh, startAiringRefresh still
        // runs automation locally on the stored snapshot — the rules are
        // not network work — and the post-refresh run still happens once
        // unmetered connectivity lets the refresh through.
        downscaleOldPostersOnce(app)
        // Auto-backup runs only once the library is actually in memory
        // (#154): firing at first composition raced this async load and
        // could export an empty library, then stamp the interval.
        maybeAutoBackup(app)
    }

    /** Shrinks oversized posters imported by older versions, once, in the background. */
    private fun downscaleOldPostersOnce(app: Application) {
        if (repo.loadPostersDownscaled()) return
        viewModelScope.launch(Dispatchers.IO) {
            // Only mark the pass done when it actually completed: a failure
            // (I/O error, OOM while decoding) leaves the flag unset so the
            // pass is retried on the next launch instead of being skipped
            // forever with oversized posters still on disk.
            com.seriee.app.data.PosterStore.runDownscaleOnce(
                pass = { com.seriee.app.data.PosterStore.downscaleExisting(app) },
                markDone = { repo.savePostersDownscaled(true) }
            )
        }
    }

    /**
     * One airing refresh per app open, batched across sources (AniList
     * `id_in`, TVmaze on stale items). Merges updates onto the latest list;
     * repaired items get their pending alarms cancelled.
     */
    private var automationRanThisStart = false
    private var automationRanWhileRefreshDeferred = false

    /** Runs automation once per cold start, after the airing refresh settles. */
    private fun runAutomationOnceAfterRefresh() {
        if (automationRanThisStart) return
        automationRanThisStart = true
        runAutomationNow()
    }

    private fun startAiringRefresh() {
        if (airingRefreshStarted) return
        // Data saver (#18): background airing refresh waits for an
        // unmetered network. Not marked started and no backoff stamp
        // is consumed, so a later app open on Wi-Fi still refreshes.
        if (!DataSaverPolicy.backgroundRefreshAllowed(
                settings.dataSaver,
                UnmeteredNetwork.unmetered.value
            )
        ) {
            // Automation is local housekeeping, not network work, so a
            // deferred refresh must not defer it too: run it once on
            // the stored snapshot. This deliberately does not consume
            // the once-per-start post-refresh run — when unmetered
            // connectivity returns and the refresh lands, automation
            // runs again on the fresh airing fields (acted records keep
            // that second pass from redoing anything, including manual
            // overrides made in between).
            if (!automationRanThisStart && !automationRanWhileRefreshDeferred) {
                automationRanWhileRefreshDeferred = true
                runAutomationNow()
            }
            return
        }
        airingRefreshStarted = true
        if (items.isEmpty()) {
            runAutomationOnceAfterRefresh()
            return
        }
        // Backoff across app opens: AniList/TVmaze are rate-limited, and
        // reopening the app every few minutes must not re-hit every item.
        // An overdue or never-checked title still refreshes promptly.
        val now = System.currentTimeMillis()
        val urgent = items.any {
            (it.source.equals("AniList", ignoreCase = true) ||
                it.source.equals("TVMaze", ignoreCase = true)) &&
                (it.airingCheckedAt == 0L || (it.nextAirAt != null && it.nextAirAt <= now))
        }
        if (!RefreshPolicy.shouldRefreshAiring(now, repo.loadLastAiringRefreshAt(), urgent)) {
            // Data is fresh enough by policy; automation need not wait.
            runAutomationOnceAfterRefresh()
            return
        }
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { refresher.refresh(items) }.getOrNull()
            // Stamp after the fetch, and only a pass that actually got
            // answers earns the full backoff; a failed/empty pass retries
            // sooner instead of consuming it (issue #287).
            repo.saveLastAiringRefreshAt(
                if (result != null && result.updates.isNotEmpty()) now
                else RefreshPolicy.airingFailureStamp(now)
            )
            if (result == null) {
                withContext(Dispatchers.Main) { runAutomationOnceAfterRefresh() }
                return@launch
            }
            withContext(Dispatchers.Main) {
                val applied = AiringApply.apply(items, result)
                if (applied.changed) {
                    commit(applied.items)
                    applied.items.forEach { item ->
                        if (item.reminderEnabled && result.updates.containsKey(item.id)) {
                            com.seriee.app.reminder.ReminderScheduler.scheduleReminder(app, item)
                        }
                    }
                    applied.repairedIds.forEach { com.seriee.app.reminder.ReminderScheduler.cancelReminder(app, it) }
                }
                runAutomationOnceAfterRefresh()
            }
        }
    }

    // ---- Coming Soon schedule refetch (TBA / month-year) ----

    private val _scheduleRefetchState = mutableStateOf(ScheduleRefetchState())
    val scheduleRefetchState: ScheduleRefetchState get() = _scheduleRefetchState.value
    private var scheduleRefetchJob: Job? = null
    // Generation guard (hunt9 #6): a cancelled run must not flip a
    // newer run's running state or overwrite its results.
    private var scheduleRefetchGeneration = 0

    /** TBA/month-year Coming Soon titles a batch refetch would check. */
    fun scheduleRefetchCandidates(): List<MediaItem> =
        ReleaseSchedules.comingSoon(items).filter { ReleaseSchedules.needsRefetch(it) }

    /**
     * Manual batch refetch of every TBA/month-year Coming Soon title.
     * Explicit user action, so Data Saver does not block it (same
     * policy as metadata search); progress and per-title results land
     * in [scheduleRefetchState].
     */
    fun refetchComingSoonSchedules() {
        if (_scheduleRefetchState.value.running) return
        val candidates = scheduleRefetchCandidates()
        if (candidates.isEmpty()) {
            _scheduleRefetchState.value = ScheduleRefetchState()
            return
        }
        runScheduleRefetch(candidates)
    }

    /**
     * Optional periodic re-check (Settings toggle, off by default):
     * runs on app open / unmetered regain for titles not checked in
     * [ReleaseSchedules.PERIODIC_INTERVAL_MS], and respects Data
     * Saver exactly like the airing refresh.
     */
    private fun maybePeriodicScheduleCheck() {
        if (!settings.comingSoonPeriodicCheck) return
        if (_scheduleRefetchState.value.running) return
        if (!DataSaverPolicy.backgroundRefreshAllowed(
                settings.dataSaver,
                UnmeteredNetwork.unmetered.value
            )
        ) return
        val now = System.currentTimeMillis()
        val due = scheduleRefetchCandidates()
            .filter { ReleaseSchedules.periodicDue(it, now) }
        if (due.isEmpty()) return
        runScheduleRefetch(due)
    }

    fun cancelScheduleRefetch() {
        scheduleRefetchGeneration++
        scheduleRefetchJob?.cancel()
        scheduleRefetchJob = null
        _scheduleRefetchState.value =
            _scheduleRefetchState.value.copy(running = false)
    }

    /** Applies a manual-schedule proposal the user confirmed. */
    fun confirmScheduleProposal(itemId: String) {
        val proposed = _scheduleRefetchState.value.pendingConfirmations[itemId]
            ?: return
        val item = items.firstOrNull { it.id == itemId } ?: return
        val applied = ReleaseSchedules.applyFetched(
            item, proposed, System.currentTimeMillis(), manualConfirmed = true
        )
        // Only an actual update commits/notifies (hunt9 #6): a
        // StillImprecise confirmation must not report Updated, kill
        // the existing reminder, or notify a date that did not land.
        val updated = applied.outcome ==
            com.seriee.app.data.ScheduleApplyOutcome.Updated
        if (updated) {
            commit(items.map { if (it.id == itemId) applied.item else it })
            val app = getApplication<Application>()
            if (applied.item.reminderEnabled &&
                !applied.item.notificationsMuted
            ) {
                com.seriee.app.reminder.ReminderScheduler
                    .scheduleReminder(app, applied.item)
                com.seriee.app.reminder.ReminderScheduler
                    .notifyScheduleFound(app, applied.item)
            } else if (!applied.item.reminderEnabled) {
                com.seriee.app.reminder.ReminderScheduler
                    .cancelReminder(app, itemId)
            }
        }
        _scheduleRefetchState.value = _scheduleRefetchState.value.copy(
            pendingConfirmations =
                _scheduleRefetchState.value.pendingConfirmations - itemId,
            entries = _scheduleRefetchState.value.entries.map { entry ->
                if (entry.itemId == itemId) {
                    entry.copy(
                        kind = if (updated) {
                            com.seriee.app.data.ScheduleRefetchKind.Updated
                        } else {
                            com.seriee.app.data.ScheduleRefetchKind.StillTba
                        },
                        schedule = ReleaseSchedules.of(
                            if (updated) applied.item else item
                        ),
                    )
                } else {
                    entry
                }
            },
        )
    }

    /** Keeps the manual schedule; the proposal is dropped. */
    fun dismissScheduleProposal(itemId: String) {
        _scheduleRefetchState.value = _scheduleRefetchState.value.copy(
            pendingConfirmations =
                _scheduleRefetchState.value.pendingConfirmations - itemId
        )
    }

    fun clearScheduleRefetchResults() {
        if (_scheduleRefetchState.value.running) return
        _scheduleRefetchState.value = ScheduleRefetchState(
            pendingConfirmations = _scheduleRefetchState.value.pendingConfirmations
        )
    }

    private fun runScheduleRefetch(candidates: List<MediaItem>) {
        _scheduleRefetchState.value = ScheduleRefetchState(
            running = true,
            total = candidates.size,
            pendingConfirmations = _scheduleRefetchState.value.pendingConfirmations,
        )
        val refetcher = ComingSoonRefetcher(fetch = { item -> fetchScheduleFor(item) })
        val generation = ++scheduleRefetchGeneration
        scheduleRefetchJob = viewModelScope.launch {
            try {
                val outcome = refetcher.refetch(
                    candidates = candidates,
                    currentItems = { items },
                    onProgress = { done, total, entries ->
                        if (generation != scheduleRefetchGeneration) {
                            return@refetch
                        }
                        _scheduleRefetchState.value =
                            _scheduleRefetchState.value.copy(
                                running = true, done = done, total = total,
                                entries = entries,
                            )
                    },
                )
                // Merge schedule fields only, onto the freshest items:
                // committing the batch snapshot wholesale would clobber
                // edits/additions/deletions made while the batch ran
                // (the periodic pass runs in the background).
                val outcomeById = outcome.items.associateBy { it.id }
                val merged = items.map { cur ->
                    val updated = outcomeById[cur.id]
                    if (updated == null || updated == cur) {
                        cur
                    } else {
                        val scheduleChanged =
                            cur.schedulePrecision != updated.schedulePrecision ||
                                cur.releaseDate != updated.releaseDate ||
                                cur.releaseYear != updated.releaseYear ||
                                cur.releaseMonth != updated.releaseMonth
                        cur.copy(
                            schedulePrecision = updated.schedulePrecision,
                            releaseDate = updated.releaseDate,
                            releaseYear = updated.releaseYear,
                            releaseMonth = updated.releaseMonth,
                            scheduleManual = updated.scheduleManual,
                            scheduleCheckedAt = maxOf(
                                cur.scheduleCheckedAt, updated.scheduleCheckedAt
                            ),
                            reminderEnabled = !cur.reminderOptOut &&
                                (cur.reminderEnabled || updated.reminderEnabled),
                            updatedAt = if (scheduleChanged) {
                                maxOf(cur.updatedAt, updated.updatedAt)
                            } else {
                                cur.updatedAt
                            },
                        )
                    }
                }
                if (merged != items) commit(merged)
                val app = getApplication<Application>()
                // Newly exact dates: install the reminder and notify.
                outcome.newlyDated.forEach { dated ->
                    // Deleted mid-batch: stay deleted, no notify.
                    val current = items.firstOrNull { it.id == dated.id }
                        ?: return@forEach
                    if (current.notificationsMuted || current.reminderOptOut) {
                        return@forEach
                    }
                    if (current.reminderEnabled) {
                        com.seriee.app.reminder.ReminderScheduler
                            .scheduleReminder(app, current)
                        com.seriee.app.reminder.ReminderScheduler
                            .notifyScheduleFound(app, current)
                    }
                }
                _scheduleRefetchState.value = ScheduleRefetchState(
                    running = false,
                    done = candidates.size,
                    total = candidates.size,
                    entries = outcome.entries,
                    pendingConfirmations =
                        _scheduleRefetchState.value.pendingConfirmations +
                            outcome.pendingConfirmations,
                )
            } catch (e: CancellationException) {
                if (generation == scheduleRefetchGeneration) {
                    _scheduleRefetchState.value =
                        _scheduleRefetchState.value.copy(running = false)
                }
                throw e
            }
        }
    }

    /**
     * One title's schedule from its linked source; unlinked titles
     * fall back to an exact-title metadata search (AniList/TVMaze/
     * TMDB/OMDb as configured) so a hand-added TBA title can still be
     * dated. A search hit must match the title (or an alt title) and
     * type exactly — a fuzzy match must never date the wrong title.
     * MyDramaList-linked titles have no fetch source and answer
     * [ScheduleFetch.NoSource].
     */
    private suspend fun fetchScheduleFor(item: MediaItem): ScheduleFetch =
        com.seriee.app.data.ScheduleFetcher.fetch(
            item, metadataRepo,
            tmdbKey = settings.tmdbKey, omdbKey = settings.omdbKey,
        )

    fun incrementEpisode(id: String) = progressHolder.incrementEpisode(id)

    fun decrementEpisode(id: String) = progressHolder.decrementEpisode(id)

    fun setCurrentEpisode(id: String, seasonNo: Int, epNo: Int) =
        progressHolder.setCurrentEpisode(id, seasonNo, epNo)

    fun markSeasonComplete(id: String, seasonNum: Int) =
        progressHolder.markSeasonComplete(id, seasonNum)

    /**
     * Saves a locally edited history, merging in events the widget appended
     * since our snapshot instead of overwriting them (#169). Same
     * version-checked fast path as [commit].
     */
    private fun saveHistoryMerged(local: List<WatchEvent>) {
        val base = history
        val fastVersion = repo.saveHistoryAsyncIfVersion(knownHistoryVersion, local)
        if (fastVersion != null) {
            knownHistoryVersion = fastVersion
            history = local
        } else {
            val (merged, version) = repo.updateHistoryAsync { remote ->
                LibraryMerge.mergeHistory(base, local, remote)
            }
            knownHistoryVersion = version
            history = merged
        }
        scheduleStaleWatchingReminders()
    }


    fun togglePin(id: String) = libraryHolder.togglePin(id)

    fun reorderVisible(visibleOrderedIds: List<String>) =
        libraryHolder.reorderVisible(visibleOrderedIds)

    fun addFromMetadata(r: com.seriee.app.data.MetadataResult) = libraryHolder.addFromMetadata(r)

    /** Metadata search for the screenshot import matcher (issue #446). */
    suspend fun searchMetadata(query: String) =
        metadataRepo.search(
            query, tmdbKey, omdbKey,
            posterLanguage = settings.posterLanguage,
        )

    /** Unified search: outcome distinguishes no-match from failures. */
    suspend fun searchMetadataOutcome(query: String) =
        metadataRepo.searchWithOutcome(
            query, tmdbKey, omdbKey,
            posterLanguage = settings.posterLanguage,
        )

    fun setEpisodeRating(id: String, season: Int, episode: Int, rating: Int) =
        detailHolder.setEpisodeRating(id, season, episode, rating)

    fun setEpisodeNote(id: String, season: Int, episode: Int, note: String) =
        detailHolder.setEpisodeNote(id, season, episode, note)

    fun setSeasonRating(id: String, season: Int, rating: Int) =
        detailHolder.setSeasonRating(id, season, rating)

    fun updateStatus(id: String, status: WatchStatus) = detailHolder.updateStatus(id, status)

    fun setLinkedSeason(id: String, season: Int?) = detailHolder.setLinkedSeason(id, season)

    fun setShareComment(id: String, comment: String) = detailHolder.setShareComment(id, comment)

    fun toggleNotificationsMuted(id: String) = detailHolder.toggleNotificationsMuted(id)

    fun addRewatch(id: String) = detailHolder.addRewatch(id)

    fun removeRewatch(id: String) = detailHolder.removeRewatch(id)

    fun toggleCustomList(id: String, listName: String) = detailHolder.toggleCustomList(id, listName)

    fun customListNames(): List<String> = detailHolder.customListNames()

    /** Applies a friend's shared list (issue #441): matched titles join
     *  the list, new titles are added as Plan to Watch. */
    fun importSharedList(payload: com.seriee.app.data.SharedList.Payload) {
        // Apply off the main thread (hunt10 H1); commit back on Main.
        val snapshot = items
        viewModelScope.launch {
            val applied = withContext(Dispatchers.Default) {
                com.seriee.app.data.SharedList.apply(payload, snapshot)
            }
            commit(applied)
        }
    }

    /**
     * Easy share-list editor: create a custom list from a multi-select
     * pick, or replace an existing list's membership/order (rename
     * when [originalName] differs). No detail-page editing needed.
     */
    fun saveCustomList(name: String, orderedIds: List<String>, originalName: String? = null) {
        commit(com.seriee.app.data.CustomLists.save(items, name, orderedIds, originalName))
    }

    /** Duplicates a custom list under a free "… copy" name; returns it. */
    fun duplicateCustomList(name: String, copySuffix: String): String? {
        val target = com.seriee.app.data.CustomLists.copyName(items, name, copySuffix)
        val next = com.seriee.app.data.CustomLists.duplicate(items, name, target)
        if (next === items) return null
        commit(next)
        return target
    }

    /** Applies streak fields plus the local-change version bump (called by ProgressHolder). */
    private fun applyStreak(streakDays: Int, bestStreak: Int, watchDays: Set<String>) {
        _streakDays.value = streakDays
        _bestStreak.value = bestStreak
        _watchDays.value = watchDays
        stateVersion++
    }

    fun resetStreak() = progressHolder.resetStreak()

    /** Clearing history never touches progress, but the streak and
     *  heatmap seed must not claim watches that no longer exist. */
    fun clearHistory() {
        history = emptyList()
        knownHistoryVersion = repo.clearHistory()
        val next = repo.recomputeStreakFromHistory(emptyList())
        applyStreak(next.streakDays, next.bestStreak, next.watchDays)
        scheduleStaleWatchingReminders()
    }

    fun toggleReminder(id: String) = detailHolder.toggleReminder(id)

    fun testReminder(item: MediaItem) = detailHolder.testReminder(item)

    fun upsert(item: MediaItem) {
        val synced = if (item.seasons.isNotEmpty()) {
            val watched = item.seasons.sumOf { it.currentEp.coerceIn(0, it.totalEp.coerceAtLeast(1)) }
            val total = item.seasons.sumOf { it.totalEp.coerceAtLeast(1) }
            val active = item.seasons.firstOrNull { it.currentEp < it.totalEp } ?: item.seasons.lastOrNull()
            item.copy(season = active?.number ?: item.season, currentEp = watched, totalEp = total.coerceAtLeast(1))
        } else item
        // A poster URL changed through the add/edit form is explicit
        // intent to fetch from that host, so approve it for the Coil
        // host allowlist (PosterHostPolicy). Rating/reminder upserts
        // keep the poster unchanged, and imports/restores never come
        // through here, so planted poster URLs cannot approve their
        // own host.
        val previousPoster = items.find { it.id == synced.id }?.poster
        if (synced.poster != previousPoster) {
            PosterHostPolicy.approvableHostOf(synced.poster)?.let { host ->
                if (PosterHostPolicy.approveUserHost(host)) {
                    repo.saveApprovedPosterHosts(PosterHostPolicy.userApprovedHosts)
                }
            }
        }
        val exists = items.any { it.id == synced.id }
        commit(if (exists) items.map { if (it.id == synced.id) synced else it } else listOf(synced) + items)

        if (!exists) {
            maybeTriggerBackupReminder(items.size)
        }

        if (synced.reminderEnabled) {
            com.seriee.app.reminder.ReminderScheduler.scheduleReminder(getApplication(), synced)
        } else {
            com.seriee.app.reminder.ReminderScheduler.cancelReminder(getApplication(), synced.id)
        }
    }

    // AI assistant (issue #611, hunt9). Config/key/audit live in the
    // repository (keys per provider, audit device-only); chat session
    // state lives here so rotation or closing the dialog cannot lose
    // messages, a pending plan, an attachment or an in-flight request
    // (M9). Plan application goes through commit() plus the same
    // reminder/history/streak/AniList side effects as a manual edit
    // (M5), and only actions that actually happened are reported or
    // audited (M16).
    private val _aiAssistantEnabled = mutableStateOf(repo.loadAiConfig().enabled)
    val aiAssistantEnabled: Boolean get() = _aiAssistantEnabled.value

    /** One chat bubble; session state, never persisted. */
    data class AiChatMessage(
        val fromUser: Boolean,
        val text: String,
        val id: Long = nextAiMessageId(),
    )

    private companion object AiMessageIds {
        val counter = java.util.concurrent.atomic.AtomicLong(0)
        fun nextAiMessageId(): Long = counter.incrementAndGet()
    }

    val aiMessages = mutableStateListOf<AiChatMessage>()
    private val _aiBusy = mutableStateOf(false)
    val aiBusy: Boolean get() = _aiBusy.value
    private val _aiPendingPlan = mutableStateOf<AiPlan?>(null)
    val aiPendingPlan: AiPlan? get() = _aiPendingPlan.value
    private val _aiQueuedPlan = mutableStateOf<AiPlan?>(null)
    val aiQueuedPlan: AiPlan? get() = _aiQueuedPlan.value
    private val _aiAttachment = mutableStateOf<AiAttachment?>(null)
    val aiAttachment: AiAttachment? get() = _aiAttachment.value
    private val _aiAttachmentLoading = mutableStateOf(false)
    val aiAttachmentLoading: Boolean get() = _aiAttachmentLoading.value
    private val _aiConfirmArmed = mutableStateOf(false)
    val aiConfirmArmed: Boolean get() = _aiConfirmArmed.value
    private val _aiDraft = mutableStateOf("")
    val aiDraft: String get() = _aiDraft.value
    private val _aiFetchedModels = mutableStateOf<List<String>>(emptyList())
    val aiFetchedModels: List<String> get() = _aiFetchedModels.value
    private val _aiConnectionStatus = mutableStateOf<String?>(null)
    val aiConnectionStatus: String? get() = _aiConnectionStatus.value
    private val _aiKeyDraft = mutableStateOf("")
    val aiKeyDraft: String get() = _aiKeyDraft.value

    fun setAiBusy(value: Boolean) { _aiBusy.value = value }
    fun setAiAttachment(value: AiAttachment?) { _aiAttachment.value = value }
    fun setAiAttachmentLoading(value: Boolean) {
        _aiAttachmentLoading.value = value
    }
    fun setAiConfirmArmed(value: Boolean) { _aiConfirmArmed.value = value }
    fun setAiDraft(value: String) { _aiDraft.value = value.take(4_000) }
    fun setAiFetchedModels(value: List<String>) { _aiFetchedModels.value = value }
    fun setAiConnectionStatus(value: String?) { _aiConnectionStatus.value = value }
    fun setAiKeyDraft(value: String) { _aiKeyDraft.value = value }

    /**
     * A new plan never silently replaces one under review (M9): it
     * queues behind it and is promoted when the current plan is
     * approved or rejected. Returns true when it queued.
     */
    fun offerAiPlan(plan: AiPlan): Boolean {
        return if (_aiPendingPlan.value == null) {
            _aiPendingPlan.value = plan
            _aiConfirmArmed.value = false
            false
        } else {
            _aiQueuedPlan.value = plan
            true
        }
    }

    /** Clears the pending plan, promoting any queued one. */
    fun consumeAiPendingPlan() {
        _aiPendingPlan.value = _aiQueuedPlan.value
        _aiQueuedPlan.value = null
        _aiConfirmArmed.value = false
    }

    fun loadAiConfig(): AiConfig = repo.loadAiConfig()
    fun saveAiConfig(config: AiConfig) {
        repo.saveAiConfig(config)
        _aiAssistantEnabled.value = config.enabled
    }
    fun setAiAssistantEnabled(enabled: Boolean) {
        saveAiConfig(repo.loadAiConfig().copy(enabled = enabled))
    }
    fun loadAiApiKey(provider: AiProvider): String = repo.loadAiApiKey(provider)
    fun saveAiApiKey(provider: AiProvider, key: String) =
        repo.saveAiApiKey(provider, key)
    fun loadAiAudit(): List<AiAuditEntry> = repo.loadAiAudit()
    fun clearAiAudit() {
        repo.clearAiAudit()
        clearAiPosterBackups()
    }
    fun loadAiMemories() = repo.loadAiMemories()
    fun saveAiMemories(entries: List<com.seriee.app.data.AiMemoryEntry>) =
        repo.saveAiMemories(entries)
    fun loadAiScheduledTasks() = repo.loadAiScheduledTasks()
    fun saveAiScheduledTasks(tasks: List<com.seriee.app.data.AiScheduledTask>) {
        repo.saveAiScheduledTasks(tasks)
        com.seriee.app.reminder.AiScheduledAlarm.scheduleAll(
            getApplication(), tasks
        )
    }
    fun loadAiScheduledReply(): String = repo.loadAiScheduledReply()
    fun clearAiScheduledReply() = repo.saveAiScheduledReply("")
    fun loadLastBackupAt(): Long = repo.loadLastBackupAt()

    // -- poster protection for AI delete/undo (hunt9 H6) -------------
    // A local poster of a title an AI plan removes is copied aside
    // (device-only) before commit's prune can delete it, and copied
    // back on Undo. Clearing History deletes the copies.
    private fun aiPosterBackupDir(): java.io.File =
        java.io.File(getApplication<Application>().filesDir, "ai-audit-posters")

    private fun backupAiPoster(item: MediaItem) {
        if (!com.seriee.app.data.PosterStore.isLocalPath(item.poster)) return
        com.seriee.app.data.PosterStore.registerPendingPoster(item.poster)
        runCatching {
            val source = java.io.File(
                getApplication<Application>().filesDir, item.poster
            )
            if (!source.isFile) return
            val dir = aiPosterBackupDir().apply { mkdirs() }
            val name = item.id.replace(Regex("[^A-Za-z0-9_-]"), "_") +
                "-" + source.name
            source.copyTo(java.io.File(dir, name), overwrite = true)
        }
    }

    private fun restoreAiPoster(item: MediaItem) {
        if (!com.seriee.app.data.PosterStore.isLocalPath(item.poster)) return
        runCatching {
            val target = java.io.File(
                getApplication<Application>().filesDir, item.poster
            )
            if (target.isFile) return
            val dir = aiPosterBackupDir()
            val prefix = item.id.replace(Regex("[^A-Za-z0-9_-]"), "_") + "-"
            val backup = dir.listFiles()
                ?.firstOrNull { it.name.startsWith(prefix) } ?: return
            target.parentFile?.mkdirs()
            backup.copyTo(target, overwrite = true)
        }
    }

    private fun clearAiPosterBackups() {
        runCatching { aiPosterBackupDir().deleteRecursively() }
    }

    /**
     * Reminder/history/streak/AniList side effects for a library
     * change, mirroring a manual edit (hunt9 M5). [before]/[after]
     * are the full item lists around the change.
     */
    private fun applyAiSideEffects(
        before: List<MediaItem>,
        after: List<MediaItem>
    ) {
        val beforeById = before.associateBy { it.id }
        val afterById = after.associateBy { it.id }
        var watchedMore = false
        for (item in after) {
            val old = beforeById[item.id]
            if (old == null) {
                if (item.reminderEnabled) {
                    com.seriee.app.reminder.ReminderScheduler
                        .scheduleReminder(getApplication(), item)
                }
                continue
            }
            if (old == item) continue
            if (item.reminderEnabled) {
                com.seriee.app.reminder.ReminderScheduler
                    .scheduleReminder(getApplication(), item)
            } else if (old.reminderEnabled) {
                com.seriee.app.reminder.ReminderScheduler
                    .cancelReminder(getApplication(), item.id)
            }
            val delta = item.watchedEpisodes - old.watchedEpisodes
            if (delta > 0) {
                watchedMore = true
                val season = item.effectiveSeasons.firstOrNull {
                    it.currentEp > 0
                }
                val event = WatchEvent(
                    itemId = item.id,
                    title = item.title,
                    type = item.type,
                    season = season?.number ?: 1,
                    episode = season?.currentEp ?: item.watchedEpisodes,
                    count = delta,
                    watchedAt = System.currentTimeMillis()
                )
                saveHistoryMerged(
                    WatchHistoryRules.trim(history + event)
                )
            } else if (delta < 0) {
                saveHistoryMerged(
                    WatchHistoryRules.removeForJump(
                        history, item.id,
                        item.effectiveSeasons.firstOrNull()?.number ?: 1,
                        -delta
                    )
                )
            }
            if (delta != 0 || old.status != item.status ||
                old.rating != item.rating
            ) {
                settings.pushProgressToAniList(item)
            }
        }
        for (item in before) {
            if (item.id !in afterById) {
                com.seriee.app.reminder.ReminderScheduler
                    .cancelReminder(getApplication(), item.id)
            }
        }
        if (watchedMore) {
            val next = repo.recordWatchToday()
            applyStreak(next.streakDays, next.bestStreak, next.watchDays)
            repo.saveStreak(
                next.streakDays, next.bestStreak, next.lastWatchDay,
                next.watchDays
            )
        }
    }

    /**
     * Applies a user-approved AI plan. Side actions execute here and
     * are reported only when they actually happened; a plan with no
     * applied mutation writes no audit entry (hunt9 M16). The audit
     * entry captures pre-plan theme/automation (first values, H7)
     * and created memory/schedule ids so Undo covers the whole plan.
     */
    fun applyAiPlan(plan: AiPlan, config: AiConfig): AiApplyResult {
        val beforeItems = items
        val result = applyAiPlanPure(
            items = beforeItems,
            plan = plan,
            config = config,
            nowMillis = System.currentTimeMillis(),
            newId = { java.util.UUID.randomUUID().toString() }
        )
        val applied = result.applied.toMutableList()
        val skipped = result.skipped.toMutableList()
        var audit = result.audit

        val removed = beforeItems.filter { old ->
            result.items.none { it.id == old.id }
        }
        removed.forEach { backupAiPoster(it) }
        if (result.items != beforeItems) {
            commit(result.items)
            applyAiSideEffects(beforeItems, items)
        }

        var automationTouched = false
        for (action in result.sideActions) {
            when (action) {
                is AiAction.Theme -> {
                    val before = themeCode()
                    if (audit.themeBefore.isBlank()) {
                        audit = audit.copy(themeBefore = before)
                    }
                    if (applyThemeCode(action.code)) {
                        audit = audit.copy(themeAfter = themeCode())
                        applied += action.describe(beforeItems)
                    } else {
                        skipped += "${action.describe(beforeItems)} " +
                            "(theme code rejected)"
                    }
                }
                is AiAction.Automation -> {
                    val rule = AutomationRule.fromName(action.rule)
                    when {
                        rule == null -> skipped +=
                            "${action.describe(beforeItems)} (unknown rule)"
                        guardedProcessRunning || migrationBusy -> skipped +=
                            "${action.describe(beforeItems)} " +
                            "(restore/migration in progress)"
                        else -> {
                            val configBefore = automationConfig
                            if (audit.automationMasterBefore == null) {
                                audit = audit.copy(
                                    automationMasterBefore =
                                        configBefore.masterEnabled
                                )
                            }
                            if (rule.name !in audit.automationBefore) {
                                audit = audit.copy(
                                    automationBefore = audit.automationBefore +
                                        (rule.name to
                                            (rule in configBefore.enabledRules))
                                )
                            }
                            if (action.enabled &&
                                !automationConfig.masterEnabled
                            ) {
                                setAutomationMasterEnabled(true)
                            }
                            // Preserve acted records: an AI enable must
                            // not re-arm manual overrides (M3).
                            setAutomationRuleEnabled(
                                rule, action.enabled, preserveActed = true
                            )
                            val configAfter = automationConfig
                            val tookEffect =
                                (rule in configAfter.enabledRules) ==
                                    action.enabled &&
                                    (!action.enabled ||
                                        configAfter.masterEnabled)
                            if (tookEffect) {
                                automationTouched = true
                                audit = audit.copy(
                                    automationMasterAfter =
                                        configAfter.masterEnabled,
                                    automationAfter = audit.automationAfter +
                                        (rule.name to
                                            (rule in configAfter.enabledRules))
                                )
                                applied += action.describe(beforeItems)
                            } else {
                                skipped += "${action.describe(beforeItems)} " +
                                    "(could not be applied)"
                            }
                        }
                    }
                }
                is AiAction.Remember -> {
                    val existing = repo.loadAiMemories()
                    if (existing.size >= 100) {
                        skipped += "${action.describe(beforeItems)} " +
                            "(memory is full: 100 entries)"
                    } else {
                        val entry = com.seriee.app.data.AiMemoryEntry(
                            id = java.util.UUID.randomUUID().toString(),
                            text = action.text,
                            atMillis = System.currentTimeMillis()
                        )
                        repo.saveAiMemories(listOf(entry) + existing)
                        audit = audit.copy(
                            memoryIds = audit.memoryIds + entry.id
                        )
                        applied += action.describe(beforeItems)
                    }
                }
                is AiAction.Schedule -> {
                    val existing = repo.loadAiScheduledTasks()
                    if (existing.size >= 50) {
                        skipped += "${action.describe(beforeItems)} " +
                            "(scheduled checks are full: 50)"
                    } else {
                        val now = System.currentTimeMillis()
                        val task = com.seriee.app.data.AiScheduledTask(
                            id = java.util.UUID.randomUUID().toString(),
                            text = action.text,
                            intervalDays = action.intervalDays,
                            lastRunMillis = now,
                            createdAtMillis = now
                        )
                        saveAiScheduledTasks(listOf(task) + existing)
                        audit = audit.copy(
                            scheduledIds = audit.scheduledIds + task.id
                        )
                        applied += action.describe(beforeItems)
                    }
                }
                else -> Unit
            }
        }
        if (automationTouched) runAutomationNow()

        audit = audit.copy(
            summary = applied.joinToString("; ").ifBlank { "No changes" }
        )
        if (applied.isNotEmpty()) {
            repo.saveAiAudit(listOf(audit) + repo.loadAiAudit())
        }
        return result.copy(
            audit = audit, applied = applied, skipped = skipped
        )
    }

    /**
     * Undoes one applied AI plan: library (stale-checked), theme and
     * automation (only when still at the plan's post state), and
     * created memories/scheduled checks. Returns human-readable
     * notes for anything it refused to clobber (hunt9 H7).
     */
    fun undoAiAudit(entry: AiAuditEntry): List<String> {
        if (entry.undone) return emptyList()
        val notes = mutableListOf<String>()
        val beforeItems = items
        // Added titles about to be removed keep their poster aside.
        beforeItems.filter { it.id in entry.addedIds }
            .forEach { backupAiPoster(it) }
        val undo = undoAiPlanChecked(beforeItems, entry)
        undo.skippedTitles.forEach {
            notes += "\"$it\" changed after the plan, so it was left as-is"
        }
        entry.before.forEach { (_, snapshot) -> restoreAiPoster(snapshot) }
        if (undo.items != beforeItems) {
            commit(undo.items)
            applyAiSideEffects(beforeItems, items)
        }
        if (entry.themeBefore.isNotBlank()) {
            if (entry.themeAfter.isBlank() || themeCode() == entry.themeAfter) {
                if (!applyThemeCode(entry.themeBefore)) {
                    notes += "The previous theme could not be restored"
                }
            } else {
                notes += "Theme changed after the plan, so it was left as-is"
            }
        }
        if (entry.automationBefore.isNotEmpty() ||
            entry.automationMasterBefore != null
        ) {
            val current = automationConfig
            val stillAfter = entry.automationAfter.all { (name, enabled) ->
                val rule = AutomationRule.fromName(name)
                rule != null && (rule in current.enabledRules) == enabled
            } && (entry.automationMasterAfter == null ||
                current.masterEnabled == entry.automationMasterAfter)
            if (stillAfter && !guardedProcessRunning && !migrationBusy) {
                entry.automationBefore.forEach { (name, enabled) ->
                    AutomationRule.fromName(name)?.let { rule ->
                        setAutomationRuleEnabled(
                            rule, enabled, preserveActed = true
                        )
                    }
                }
                entry.automationMasterBefore?.let {
                    setAutomationMasterEnabled(it)
                }
            } else {
                notes += "Automation changed after the plan, " +
                    "so it was left as-is"
            }
        }
        if (entry.memoryIds.isNotEmpty()) {
            repo.saveAiMemories(
                repo.loadAiMemories().filterNot { it.id in entry.memoryIds }
            )
        }
        if (entry.scheduledIds.isNotEmpty()) {
            saveAiScheduledTasks(
                repo.loadAiScheduledTasks()
                    .filterNot { it.id in entry.scheduledIds }
            )
        }
        repo.saveAiAudit(
            repo.loadAiAudit().map {
                if (it.id == entry.id) it.copy(undone = true) else it
            }
        )
        return notes
    }

    /** Persisted SAF tree for the offline episode folder scan (#408). */
    val episodeScanFolderUri: String get() = repo.loadEpisodeScanFolderUri()

    fun setEpisodeScanFolderUri(uri: String) = repo.saveEpisodeScanFolderUri(uri)

    /**
     * Applies user-confirmed folder-scan matches: assigns the episode
     * files (Seriee's offline-available marker) in one commit.
     * Returns how many episode files were assigned.
     */
    fun applyScannedEpisodeFiles(
        proposals: List<com.seriee.app.data.EpisodeFolderMatcher.Proposal>
    ): Int {
        if (proposals.isEmpty()) return 0
        val (updated, changed) =
            com.seriee.app.data.EpisodeFolderMatcher.apply(items, proposals)
        if (changed > 0) commit(updated)
        return changed
    }

    /**
     * Deletes waiting out their Undo window, oldest first. Sequential
     * deletes stack here instead of the newest snackbar silently
     * dropping the previous title's only way back (issue #555).
     */
    private val pendingDeletes = mutableListOf<Pair<MediaItem, Int>>()

    /**
     * Undo-window expiry timer, owned here — not by the snackbar
     * coroutine (hunt8 D2). Rotation recreates the activity and
     * cancels the composition scope, so a snackbar-owned expiry never
     * ran: poster protection leaked and the stale delete resurfaced
     * in the next delete's Undo count, restorable long past its
     * window. Each delete (re)starts the window, matching the
     * replaced snackbar; Undo/expire cancels it. The generation
     * guard keeps a superseded timer from expiring a newer window.
     */
    private var pendingDeleteExpiryJob: Job? = null
    private var pendingDeleteGeneration = 0L

    private fun restartPendingDeleteExpiry() {
        val generation = ++pendingDeleteGeneration
        pendingDeleteExpiryJob?.cancel()
        pendingDeleteExpiryJob = viewModelScope.launch {
            delay(PENDING_DELETE_UNDO_WINDOW_MS)
            if (generation == pendingDeleteGeneration) expirePendingDeletes()
        }
    }

    private fun cancelPendingDeleteExpiry() {
        pendingDeleteGeneration++
        pendingDeleteExpiryJob?.cancel()
        pendingDeleteExpiryJob = null
    }

    /** How many deletes the current Undo offer covers. */
    val pendingDeleteCount: Int get() = pendingDeletes.size

    /**
     * Deletes a title and returns it with its former index so the UI
     * can offer Undo (null when the id is already gone). The title
     * joins [pendingDeletes]; its local poster is registered pending
     * so commit()'s prune (~200 ms later) cannot delete the file out
     * from under a later Undo.
     */
    fun delete(id: String): Pair<MediaItem, Int>? {
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return null
        val deleted = items[index]
        com.seriee.app.reminder.ReminderScheduler.cancelReminder(getApplication(), id)
        if (deleted.poster.isNotBlank()) {
            com.seriee.app.data.PosterStore.registerPendingPoster(deleted.poster)
        }
        pendingDeletes.removeAll { it.first.id == id }
        pendingDeletes += deleted to index
        // No immediate poster delete: another item may share the same
        // posters/… path (restore/import duplicates), and process death
        // between a file delete and the async save would leave the item
        // present but posterless. commit()'s prune deletes the file once
        // no remaining (or quarantined) entry references it and the
        // Undo window has expired.
        commit(items.filterNot { it.id == id })
        restartPendingDeleteExpiry()
        return deleted to index
    }

    /** Restores a title deleted via [delete] at its former position. */
    fun undoDelete(item: MediaItem, index: Int) {
        pendingDeletes.removeAll { it.first.id == item.id }
        if (pendingDeletes.isEmpty()) cancelPendingDeleteExpiry()
        releaseDeletedPoster(item)
        if (items.any { it.id == item.id }) return
        commit(restoreDeletedItem(items, item, index))
        com.seriee.app.reminder.ReminderScheduler.scheduleReminder(getApplication(), item)
    }

    /** Restores every delete still in its Undo window, in order. */
    fun undoPendingDeletes() {
        cancelPendingDeleteExpiry()
        if (pendingDeletes.isEmpty()) return
        val restoring = pendingDeletes.toList()
        pendingDeletes.clear()
        restoring.forEach { releaseDeletedPoster(it.first) }
        commit(restoreDeletedItems(items, restoring))
        restoring.forEach {
            com.seriee.app.reminder.ReminderScheduler.scheduleReminder(
                getApplication(), it.first
            )
        }
    }

    /**
     * The Undo window closed without an Undo: drop the stack, release
     * poster protection, and prune so the files are actually reclaimed.
     */
    fun expirePendingDeletes() {
        cancelPendingDeleteExpiry()
        if (pendingDeletes.isEmpty()) return
        val expired = pendingDeletes.toList()
        pendingDeletes.clear()
        expired.forEach { releaseDeletedPoster(it.first) }
        scheduleMaintenance(prunePosters = true, refreshWidgets = false)
    }

    private fun releaseDeletedPoster(item: MediaItem) {
        if (item.poster.isBlank()) return
        // Another pending delete may share the path; keep protecting it.
        if (pendingDeletes.any { it.first.poster == item.poster }) return
        com.seriee.app.data.PosterStore.releasePendingPoster(item.poster)
    }

    // --- Library health check (issue #407) -------------------------------
    // Detection is pure (data/LibraryHealth.kt); the file predicates live
    // here because they need the app context / content resolver. A SAF
    // URI is only reported broken when the grant is gone or the provider
    // definitively says the document is missing — transient provider
    // errors return null (unknown) and are never flagged.

    private fun episodeFileReadable(uriString: String): Boolean? {
        val uri = try {
            Uri.parse(uriString)
        } catch (_: Exception) {
            return false
        }
        if (uri.scheme != "content") return false
        val resolver = getApplication<Application>().contentResolver
        // No equality check against persistedUriPermissions: episode
        // files picked via a folder grant are descendants of a persisted
        // TREE uri and never equal it, yet they open fine. A successful
        // open is itself proof of access; SecurityException (grant gone)
        // and FileNotFound (document deleted) are the definitive negatives.
        return try {
            resolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: java.io.FileNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            null
        }
    }

    suspend fun libraryHealthIssues(): List<HealthIssue> {
        val snapshot = items
        val app = getApplication<Application>()
        return withContext(Dispatchers.IO) {
            analyzeLibraryHealth(
                items = snapshot,
                localPosterExists = { PosterStore.fileFor(app, it) != null },
                episodeFileReadable = { episodeFileReadable(it) }
            )
        }
    }

    /**
     * Applies the confirmed one-tap repair for [issue]. [onResult]
     * runs on the main thread AFTER the repair has been committed
     * (true), or with false when nothing was committed (title gone,
     * repair turned out to be a no-op, the finding went stale, or it
     * failed) — callers must not toast "fixed" or rescan before this
     * fires, or the rescan races the repair and briefly re-lists the
     * same issue.
     *
     * One health fix at a time ([healthFixBusyId], view-model owned
     * so rotation cannot unlock it), and a repair never commits a
     * stale snapshot over newer edits: if the title changed while
     * the repair ran, the repair is recomputed from the current
     * title once, and abandoned (false, rescan shows the finding
     * again) if it keeps changing.
     */
    fun applyHealthFix(issue: HealthIssue, onResult: (Boolean) -> Unit = {}) {
        if (healthFixBusyId != null) {
            onResult(false)
            return
        }
        when (issue.kind) {
            HealthIssueKind.DuplicateTitle -> {
                // Revalidate against the current library: the group
                // must still be reported as one duplicate finding.
                // A stale confirmation (group already merged, a copy
                // deleted, seasons edited apart) commits nothing and
                // reports false instead of a false "fixed".
                val stillDuplicate = analyzeLibraryHealth(items).any {
                    it.kind == HealthIssueKind.DuplicateTitle &&
                        it.itemIds.toSet() == issue.itemIds.toSet()
                }
                val merged = if (stillDuplicate) {
                    mergeDuplicateGroup(items, issue.itemIds)
                } else {
                    items
                }
                if (!stillDuplicate || merged == items) {
                    onResult(false)
                    return
                }
                healthFixBusyId = issue.primaryId
                try {
                    issue.itemIds.drop(1).forEach {
                        com.seriee.app.reminder.ReminderScheduler
                            .cancelReminder(getApplication(), it)
                    }
                    commit(merged)
                } finally {
                    healthFixBusyId = null
                }
                onResult(true)
            }
            else -> {
                if (items.none { it.id == issue.primaryId }) {
                    onResult(false)
                    return
                }
                healthFixBusyId = issue.primaryId
                viewModelScope.launch {
                    var committed = false
                    try {
                        // The broken-file repair re-opens every episode
                        // file — binder I/O that must not run on the
                        // click (main) thread.
                        for (attempt in 0 until 2) {
                            val snapshot = items.firstOrNull { it.id == issue.primaryId }
                                ?: break
                            // Revalidate before repairing (hunt8 C3):
                            // if the title changed during an earlier
                            // attempt — or since the finding — and the
                            // issue no longer applies (good poster set,
                            // source relinked, airing refreshed), the
                            // recomputed repair must not undo that fix.
                            // The predicates do file I/O, so this runs
                            // with the repair on IO.
                            val app = getApplication<Application>()
                            val repaired = withContext(Dispatchers.IO) {
                                val stillApplies = healthIssueStillApplies(
                                    item = snapshot,
                                    kind = issue.kind,
                                    localPosterExists = {
                                        PosterStore.fileFor(app, it) != null
                                    },
                                    episodeFileReadable = {
                                        episodeFileReadable(it)
                                    }
                                )
                                if (!stillApplies) {
                                    null
                                } else {
                                    repairHealthIssue(snapshot, issue.kind) {
                                        episodeFileReadable(it)
                                    }
                                }
                            } ?: break
                            val current = items.firstOrNull { it.id == issue.primaryId }
                            when {
                                current == null -> break
                                // Edited while repairing: recompute
                                // from the newer title instead of
                                // overwriting the edit.
                                current != snapshot -> continue
                                repaired == snapshot -> break
                                else -> {
                                    commit(items.map {
                                        if (it.id == snapshot.id) repaired else it
                                    })
                                    committed = true
                                    break
                                }
                            }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        healthFixBusyId = null
                        throw e
                    } catch (_: Exception) {
                        committed = false
                    }
                    healthFixBusyId = null
                    onResult(committed)
                }
            }
        }
    }

    /**
     * Refetches a missing/broken poster from the metadata sources.
     * Prefers an exact source+id match, then same title + type; only a
     * result with a poster URL is applied. [onResult] runs on the main
     * thread with true when a poster was set. A poster (or title /
     * linkage) changed while the search ran is never overwritten by
     * the older search: the refetch reports false and the rescan
     * shows the current state.
     */
    fun refetchPoster(id: String, onResult: (Boolean) -> Unit) {
        val item = items.firstOrNull { it.id == id } ?: run {
            onResult(false)
            return
        }
        if (healthFixBusyId != null) {
            onResult(false)
            return
        }
        healthFixBusyId = id
        viewModelScope.launch {
            var applied = false
            try {
                val results = metadataRepo.search(item.title, tmdbKey, omdbKey)
                    .getOrNull().orEmpty()
                val match = results.firstOrNull {
                    it.posterUrl.isNotBlank() &&
                        item.sourceId.isNotBlank() &&
                        it.source.equals(item.source, ignoreCase = true) &&
                        it.sourceId == item.sourceId
                } ?: results.firstOrNull {
                    // Exact title (or a known alternate title) + type only:
                    // a same-type first hit is usually the wrong poster.
                    it.posterUrl.isNotBlank() && it.type == item.type &&
                        (it.title.equals(item.title, ignoreCase = true) ||
                            item.altTitles.any { alt -> alt.equals(it.title, ignoreCase = true) })
                }
                val current = items.firstOrNull { it.id == id }
                if (match != null && current != null &&
                    current.poster == item.poster &&
                    current.title == item.title &&
                    current.type == item.type &&
                    current.source == item.source &&
                    current.sourceId == item.sourceId
                ) {
                    if (current.poster != match.posterUrl) {
                        commit(items.map {
                            if (it.id == id) current.copy(poster = match.posterUrl) else it
                        })
                    }
                    applied = true
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                healthFixBusyId = null
                throw e
            } catch (_: Exception) {
                applied = false
            }
            healthFixBusyId = null
            onResult(applied)
        }
    }

    val anilistToken: String get() = settings.anilistToken
    fun setAniListToken(value: String) = settings.setAniListToken(value)
    fun pushProgressToAniList(item: MediaItem) = settings.pushProgressToAniList(item)
    fun setTmdbKey(value: String) = settings.setTmdbKey(value)
    fun setOmdbKey(value: String) = settings.setOmdbKey(value)

    val traktClientId: String get() = settings.traktClientId
    fun setTraktClientId(value: String) = settings.setTraktClientId(value)

    val simklClientId: String get() = settings.simklClientId
    fun setSimklClientId(value: String) = settings.setSimklClientId(value)

    val simklToken: String get() = settings.simklToken
    fun setSimklToken(value: String) = settings.setSimklToken(value)

    /** Closes the welcome slides (finished or skipped) and never shows them again. */
    fun finishWelcome() {
        _showWelcome.value = false
        _changelogUnread.value = false
        repo.saveOnboardingDone(true)
        repo.saveLastSeenVersionCode(currentVersionCode)
    }

    /** Replays the welcome slides on demand. */
    fun openWelcome() {
        _showWelcome.value = true
    }

    fun openChangelog() {
        _showChangelog.value = true
    }

    fun dismissChangelog() {
        _showChangelog.value = false
        _changelogUnread.value = false
        repo.saveLastSeenVersionCode(currentVersionCode)
    }

    fun setThemeMode(value: AppThemeMode) = settings.setThemeMode(value)
    fun resetThemeToDefault() = settings.resetThemeToDefault()
    fun setThemeStyle(value: AppThemeStyle) = settings.setThemeStyle(value)
    fun setMetroAccent(value: MetroAccent) = settings.setMetroAccent(value)
    fun setCyberAccent(value: CyberAccent) = settings.setCyberAccent(value)
    fun setNeoTone(value: NeoTone) = settings.setNeoTone(value)
    fun setCustomAccent(value: Color) = settings.setCustomAccent(value)
    fun setCustomBackground(start: Color, end: Color) = settings.setCustomBackground(start, end)
    fun setCustomGradient(value: Boolean) = settings.setCustomGradient(value)
    fun setCustomGlass(value: Boolean) = settings.setCustomGlass(value)
    fun setCustomHighContrast(value: Boolean) = settings.setCustomHighContrast(value)
    fun updateCustomExtras(
        switchToCustom: Boolean = true,
        transform: (CustomThemeExtras) -> CustomThemeExtras
    ) = settings.updateCustomExtras(switchToCustom, transform)
    val backgroundImporting: Boolean get() = settings.backgroundImporting
    fun setCustomBackgroundImage(context: Context, uri: Uri) = settings.setCustomBackgroundImage(context, uri)
    fun removeCustomBackgroundImage() = settings.removeCustomBackgroundImage()
    fun resetCustomColorOverrides() = settings.resetCustomColorOverrides()
    fun setReduceTransparency(value: Boolean) = settings.setReduceTransparency(value)
    fun setBatterySaverAmoled(value: Boolean) = settings.setBatterySaverAmoled(value)
    fun setHideStatusBar(value: Boolean) = settings.setHideStatusBar(value)
    fun setLensProbe(pass: Boolean, key: String) = settings.setLensProbe(pass, key)
    fun markNotificationPermissionAsked() = settings.markNotificationPermissionAsked()
    fun setStaleWatchingReminderEnabled(value: Boolean) {
        settings.setStaleWatchingReminderEnabled(value)
        scheduleStaleWatchingReminders()
    }

    fun setStaleWatchingReminderDays(days: Int) {
        settings.setStaleWatchingReminderDays(days)
        scheduleStaleWatchingReminders()
    }
    fun setHideNavigationBar(value: Boolean) = settings.setHideNavigationBar(value)
    fun setKeepScreenOn(value: Boolean) = settings.setKeepScreenOn(value)
    fun setAppLockEnabled(value: Boolean) = settings.setAppLockEnabled(value)
    fun setAppLockTimeout(value: AppLockTimeout) = settings.setAppLockTimeout(value)
    fun setProgressLocked(value: Boolean) = progressHolder.setProgressLocked(value)
    fun setSmartOrder(value: Boolean) = progressHolder.setSmartOrder(value)

    fun setExperimental120Hz(value: Boolean) = settings.setExperimental120Hz(value)
    fun themeCode(): String = settings.themeCode()
    fun applyThemeCode(
        raw: String?,
        preserveUnrelated: Boolean = false,
    ): Boolean = settings.applyThemeCode(raw, preserveUnrelated)
    fun setGridView(value: Boolean) = settings.setGridView(value)
    fun setLibraryViewMode(mode: LibraryViewMode) =
        settings.setLibraryViewMode(mode)
    fun setCollectionView(value: Boolean) = settings.setCollectionView(value)
    fun setCollection(id: String, name: String) = detailHolder.setCollection(id, name)
    fun collectionNames(): List<String> = detailHolder.collectionNames()
    fun setUiScalePercent(value: Int) = settings.setUiScalePercent(value)
    fun setLanguage(value: AppLanguage) = settings.setLanguage(value)

    // ------------------------------------------------------------- import UX

    fun beginImport() = backupHolder.beginImport()

    fun setImportSource(source: ImportSource) = backupHolder.setImportSource(source)

    fun setImportMode(mode: ImportMode) = backupHolder.setImportMode(mode)

    fun fetchAniList(username: String) = backupHolder.fetchAniList(username)

    fun fetchTrakt(username: String) = backupHolder.fetchTrakt(username)

    fun fetchSimkl() = backupHolder.fetchSimkl()

    fun loadMalFile(context: Context, uri: Uri, displayName: String) =
        backupHolder.loadMalFile(context, uri, displayName)

    fun loadImportFile(context: Context, uri: Uri, displayName: String) =
        backupHolder.loadImportFile(context, uri, displayName)

    fun applyImport() = backupHolder.applyImport()

    fun cancelImportApply() = backupHolder.cancelImportApply()

    /**
     * Applies a previewed watch-together sync packet (issue #448).
     * Returns how many titles actually changed.
     */
    fun applyWatchTogether(
        packet: WatchTogetherSync.Packet,
        onDone: (Int) -> Unit = {}
    ) {
        val snapshot = items
        viewModelScope.launch {
            val (merged, changedItems) = withContext(Dispatchers.Default) {
                val applied = WatchTogetherSync.apply(snapshot, packet)
                applied to applied.zip(snapshot)
                    .filter { (new, old) -> new != old }
                    .map { it.first }
            }
            if (changedItems.isNotEmpty()) {
                commit(merged)
                // Merged progress syncs to AniList like a manual edit.
                changedItems.forEach { settings.pushProgressToAniList(it) }
            }
            onDone(changedItems.size)
        }
    }

    fun dismissImport() = backupHolder.dismissImport()

    fun updateAutoBackupEnabled(value: Boolean) = backupHolder.updateAutoBackupEnabled(value)

    fun setAutoBackupFolder(uriString: String) = backupHolder.setAutoBackupFolder(uriString)

    fun clearAutoBackupFolder() = backupHolder.clearAutoBackupFolder()

    fun setRestoreReplaceMode(value: Boolean) = backupHolder.setRestoreReplaceMode(value)

    fun resetRestoreMode() = backupHolder.resetRestoreMode()

    suspend fun previewBackupTitleCount(
        context: Context,
        uri: Uri,
        password: CharArray? = null
    ): Result<Int> = backupHolder.previewBackupTitleCount(context, uri, password)

    suspend fun isEncryptedBackup(context: Context, uri: Uri): Boolean =
        backupHolder.isEncryptedBackup(context, uri)

    fun updateAutoBackupInterval(value: AutoBackupInterval) =
        backupHolder.updateAutoBackupInterval(value)

    fun maybeAutoBackup(context: Context) = backupHolder.maybeAutoBackup(context)

    suspend fun exportBackup(
        context: Context,
        uri: Uri,
        password: CharArray? = null
    ): Result<Int> = backupHolder.exportBackup(context, uri, password)

    suspend fun exportFullBackup(
        context: Context,
        uri: Uri,
        password: CharArray? = null,
        markAsUserBackup: Boolean = true,
        onPhase: ((com.seriee.app.data.MigrationSendPhase) -> Unit)? = null
    ): Result<Int> = backupHolder.exportFullBackup(
        context, uri, password, onPhase = onPhase, markAsUserBackup = markAsUserBackup
    )

    fun importBackup(
        context: Context,
        uri: Uri,
        replace: Boolean,
        password: CharArray? = null,
        reportNotice: Boolean = true,
        fromMigration: Boolean = false,
        onResult: (Result<BackupImportResult>) -> Unit = {},
    ) = backupHolder.importBackup(
        context = context,
        uri = uri,
        replace = replace,
        password = password,
        reportNotice = reportNotice,
        fromMigration = fromMigration,
        onResult = onResult,
    )

    fun startBackupExport(
        context: Context,
        uri: Uri,
        full: Boolean,
        password: CharArray?,
        onResult: (Result<Int>) -> Unit = {},
    ) = backupHolder.startBackupExport(context, uri, full, password, onResult)

    fun startEncryptedCheck(
        context: Context,
        uri: Uri,
        replace: Boolean,
        onResult: (Boolean?) -> Unit = {},
    ) = backupHolder.startEncryptedCheck(context, uri, replace, onResult)

    fun startPreviewBackupTitleCount(
        context: Context,
        uri: Uri,
        password: CharArray?,
        onFailure: (Throwable) -> Unit = {},
    ) = backupHolder.startPreviewBackupTitleCount(context, uri, password, onFailure)

    /**
     * Asks GitHub Releases whether a newer Seriee version exists.
     * Automatic checks run at most once per local day on first open
     * (#598), stay silent on failure, and honour the Later snooze and
     * Skip-this-version choices; manual checks always run, bypass every
     * gate, and report their outcome with a Toast.
     */
    fun checkForUpdates(context: Context, manual: Boolean) {
        if (_updateCheckRunning.value) {
            if (manual) updateCheckManualPending = true
            return
        }
        if (!manual && !UpdatePolicy.autoCheckDue(
                repo.loadLastUpdateCheckAt(), System.currentTimeMillis()
            )
        ) return
        // Data saver (#18): the automatic check waits for Wi-Fi; a
        // manual check is an explicit user action and always runs.
        if (!manual && !DataSaverPolicy.backgroundRefreshAllowed(
                settings.dataSaver,
                UnmeteredNetwork.unmetered.value
            )
        ) return
        _updateCheckRunning.value = true
        if (manual) updateCheckManualPending = true
        viewModelScope.launch {
            val latest = withContext(Dispatchers.IO) { UpdateChecker.fetchLatest() }
            _updateCheckRunning.value = false
            val reportManual = updateCheckManualPending
            updateCheckManualPending = false
            // Stamp successful checks: the once-per-day automatic gate
            // reads this. A failed check does not stamp, so the next
            // open retries instead of waiting a day.
            if (latest != null) repo.saveLastUpdateCheckAt(System.currentTimeMillis())
            if (latest == null) {
                if (reportManual) {
                    Toast.makeText(context, context.getString(R.string.update_check_failed), Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            val newer = UpdateChecker.compareVersions(latest.version, currentVersionName) > 0
            val offerAllowed = reportManual || UpdatePolicy.autoOfferAllowed(
                version = latest.version,
                skippedVersion = repo.loadSkippedUpdateVersion(),
                laterUntilMs = repo.loadUpdateLaterUntil(),
                nowMs = System.currentTimeMillis(),
            )
            if (newer && offerAllowed) {
                _updateInfo.value = latest
                // Background auto-download (opt-in): fetch now, install
                // still waits for the user's consent in the dialog.
                if (!reportManual && settings.updateAutoDownload &&
                    latest.apkUrl != null
                ) {
                    startUpdateDownload(context, automatic = true)
                }
            } else if (reportManual) {
                Toast.makeText(context, context.getString(R.string.update_up_to_date), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Closes the update dialog for this session without snoozing or skipping. */
    fun dismissUpdate() {
        _updateInfo.value = null
        if (!updateDownload.running) pendingUpdateInstall = null
        // A stale failure must not greet the next manual check in the
        // same session before any new download runs (hunt7 B).
        synchronized(updateDownloadLock) {
            if (!updateDownload.running) {
                updateDownload = UpdateDownloadState()
            }
        }
    }
}

/** A finished restore: how many items came in, plus the backup entries skipped while parsing. */
/** Which automation pass is running off the main thread (issue #536). */
enum class AutomationBusyKind { Preview, Run }

/** A preview plus the snapshots it described (hunt8 D8 invalidation). */
private data class AutomationPreviewState(
    val actions: List<AutomationAction>,
    val itemsSnapshot: List<MediaItem>,
    val configSnapshot: AutomationConfig,
)

/** Snapshot recomputes before an automation pass commits as-is. */
private const val AUTOMATION_SNAPSHOT_ATTEMPTS = 4

/** Acted-record persistence retries while the items write is queued. */
private const val AUTOMATION_ACTED_RETRY_ATTEMPTS = 120
private const val AUTOMATION_ACTED_RETRY_DELAY_MS = 5_000L

/** Phase of the in-app update flow (#598). */
enum class UpdateDownloadPhase {
    Idle, Downloading, Verifying, BackingUp, Ready, BackupFailed, Failed
}

/** In-app update download progress: bytes so far, total when known, phase. */
data class UpdateDownloadState(
    val running: Boolean = false,
    val done: Long = 0,
    val total: Long = 0,
    val failed: Boolean = false,
    val phase: UpdateDownloadPhase = UpdateDownloadPhase.Idle,
    val startedAtMs: Long = 0,
    val verified: Boolean = false,
    val checksumVerified: Boolean = false,
    val verificationFailed: Boolean = false,
    val backupDone: Boolean = false,
    val wifiBlocked: Boolean = false,
)

data class BackupImportResult(
    val restoredCount: Int,
    val skippedMalformed: Int,
    val skippedDuplicates: Int,
    /** Merge-restore conflicts (#387): deletions a tombstone kept deleted. */
    val deletionsKept: Int = 0,
    /** Values kept from a backup too old to prove they were deleted. */
    val ambiguousKept: Int = 0
) {
    val skippedTotal: Int get() = skippedMalformed + skippedDuplicates
}

/**
 * Runs one startup load attempt: [onSuccess] with the loaded data, or
 * [onFailure] when the load — or the post-load step inside
 * [onSuccess] — throws, so a prefs/auto-backup/scheduler failure
 * lands on the same Retry state instead of crashing startup
 * (hunt7 C10). Cancellation propagates — a cancelled scope is not a
 * load failure and must not flash the error state. Pure seam so the
 * failure/retry contract is unit-testable without a device or a
 * real database.
 */
internal suspend fun <T> runStartupLoad(
    load: suspend () -> T,
    onSuccess: (T) -> Unit,
    onFailure: () -> Unit
) {
    val loaded = try {
        load()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        onFailure()
        return
    }
    try {
        onSuccess(loaded)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        onFailure()
    }
}

/**
 * How long a delete stays undoable: the Undo snackbar's Long duration.
 * The ViewModel expiry timer (hunt8 D2) uses the same window, so the
 * offer ends on time even when rotation kills the snackbar first.
 */
internal const val PENDING_DELETE_UNDO_WINDOW_MS = 10_000L

/** [items] with [item] re-inserted at [index], clamped to the list. */
internal fun restoreDeletedItem(
    items: List<MediaItem>,
    item: MediaItem,
    index: Int
): List<MediaItem> {
    if (items.any { it.id == item.id }) return items
    val at = index.coerceIn(0, items.size)
    return items.toMutableList().apply { add(at, item) }
}

/**
 * [items] with every pending delete restored at its former index.
 * Indices were recorded against the shrinking list at each delete, so
 * restoring in reverse delete order lands sequential deletes back in
 * their original relative order. Titles already present are skipped
 * (issue #555).
 */
internal fun restoreDeletedItems(
    items: List<MediaItem>,
    deleted: List<Pair<MediaItem, Int>>
): List<MediaItem> {
    var result = items
    for ((item, index) in deleted.asReversed()) {
        result = restoreDeletedItem(result, item, index)
    }
    return result
}

/**
 * True while every title an automation pass changed still holds the
 * pass value in [current] — the guard for persisting acted records
 * after a delayed items flush (issue #555).
 */
internal fun automationActedStillApplies(
    current: List<MediaItem>,
    changedByPass: List<MediaItem>
): Boolean {
    val byId = current.associateBy { it.id }
    return changedByPass.all { byId[it.id] == it }
}
