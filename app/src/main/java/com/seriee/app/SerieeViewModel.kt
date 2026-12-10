package com.seriee.app

import android.app.Application
import android.content.Context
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
import com.seriee.app.data.AniListListClient
import com.seriee.app.data.AiringApply
import com.seriee.app.data.AiringRefresher
import com.seriee.app.data.RefreshPolicy
import com.seriee.app.data.AppLanguage
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppLockTimeout
import com.seriee.app.data.AutoBackupInterval
import com.seriee.app.data.AutoBackupRules
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.StartTab
import com.seriee.app.data.FabStyle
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
import com.seriee.app.data.BackupArchiveException
import com.seriee.app.data.BackupDataTooLargeException
import com.seriee.app.data.BackupExportException
import com.seriee.app.data.BackupExportRefusal
import com.seriee.app.data.planFullBackupExport
import com.seriee.app.data.validatePlainBackupExportSize
import com.seriee.app.data.writeFullBackupArchive
import com.seriee.app.data.ParsedBackup
import com.seriee.app.data.LibraryLoadIssue
import com.seriee.app.data.readPlainBackup
import com.seriee.app.data.MalXmlParser
import com.seriee.app.data.MediaItem
import com.seriee.app.data.normalizeSeasons
import com.seriee.app.data.episodeKey
import com.seriee.app.data.MetadataRepository
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.PosterStore
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.LibraryMerge
import com.seriee.app.data.ThemePresetCodec
import com.seriee.app.data.StagedBackup
import com.seriee.app.data.stageBackupArchive
import com.seriee.app.ui.CyberAccent
import com.seriee.app.ui.CyberColors
import com.seriee.app.ui.NeoBrutalistColors
import com.seriee.app.ui.MetroAccent
import com.seriee.app.ui.MetroColors
import com.seriee.app.ui.NeoTone
import com.seriee.app.data.UpdateChecker
import com.seriee.app.data.UpdateInfo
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

class SerieeViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SerieeRepository(app)

    /**
     * False until the library has been read from storage. Parsing the whole
     * JSON library used to run on the main thread inside this constructor; now
     * it happens on a background thread while the splash is showing.
     */
    var isLoaded by mutableStateOf(false)
        private set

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

    private val itemsState = mutableStateOf<List<MediaItem>>(emptyList())
    var items: List<MediaItem>
        get() = itemsState.value
        private set(value) {
            itemsState.value = value
            stateVersion++
        }
    private val _themeMode = mutableStateOf(repo.loadThemeMode())
    val themeMode: AppThemeMode get() = _themeMode.value
    private val _themeStyle = mutableStateOf(repo.loadThemeStyle())
    val themeStyle: AppThemeStyle get() = _themeStyle.value
    private val _neoTone = mutableStateOf(
        NeoTone.fromName(repo.loadNeoTone()).also { NeoBrutalistColors.setTone(it) }
    )
    val neoTone: NeoTone get() = _neoTone.value
    private val _metroAccent = mutableStateOf(
        MetroAccent.fromName(repo.loadMetroAccent()).also { MetroColors.setAccent(it) }
    )
    val metroAccent: MetroAccent get() = _metroAccent.value
    private val _cyberAccent = mutableStateOf(
        CyberAccent.fromName(repo.loadCyberAccent()).also { CyberColors.setAccent(it) }
    )
    val cyberAccent: CyberAccent get() = _cyberAccent.value
    private val _customAccent = mutableStateOf(Color(repo.loadCustomAccent()))
    val customAccent: Color get() = _customAccent.value
    private val _customBackgroundStart = mutableStateOf(Color(repo.loadCustomBackgroundStart()))
    val customBackgroundStart: Color get() = _customBackgroundStart.value
    private val _customBackgroundEnd = mutableStateOf(Color(repo.loadCustomBackgroundEnd()))
    val customBackgroundEnd: Color get() = _customBackgroundEnd.value
    private val _customGradient = mutableStateOf(repo.loadCustomGradient())
    val customGradient: Boolean get() = _customGradient.value
    private val _customGlass = mutableStateOf(repo.loadCustomGlass())
    val customGlass: Boolean get() = _customGlass.value
    private val _customHighContrast = mutableStateOf(repo.loadCustomHighContrast())
    val customHighContrast: Boolean get() = _customHighContrast.value
    private val _customExtras = mutableStateOf(repo.loadCustomExtras())
    val customExtras: CustomThemeExtras get() = _customExtras.value

    // In-app update check (GitHub Releases). Non-null [updateInfo] shows the dialog.
    private val _updateInfo = mutableStateOf<UpdateInfo?>(null)
    val updateInfo: UpdateInfo? get() = _updateInfo.value

    // Library load health (issue #88): non-null while a damaged stored
    // library awaits restore, export or discard; drives the recovery banner.
    private val _libraryLoadIssue = mutableStateOf<LibraryLoadIssue?>(null)
    val libraryLoadIssue: LibraryLoadIssue? get() = _libraryLoadIssue.value
    private var updateCheckRunning = false
    private val _reduceTransparency = mutableStateOf(repo.loadReduceTransparency())
    val reduceTransparency: Boolean get() = _reduceTransparency.value
    private val _batterySaverAmoled = mutableStateOf(repo.loadBatterySaverAmoled())
    val batterySaverAmoled: Boolean get() = _batterySaverAmoled.value
    private val _hideStatusBar = mutableStateOf(repo.loadHideStatusBar())
    val hideStatusBar: Boolean get() = _hideStatusBar.value
    private val _hideNavigationBar = mutableStateOf(repo.loadHideNavigationBar())
    val hideNavigationBar: Boolean get() = _hideNavigationBar.value
    private val _keepScreenOn = mutableStateOf(repo.loadKeepScreenOn())
    val keepScreenOn: Boolean get() = _keepScreenOn.value
    private val _lensProbeVerdict = mutableStateOf(repo.loadLensProbeVerdict())
    val lensProbeVerdict: Int get() = _lensProbeVerdict.value
    private val _lensProbeKey = mutableStateOf(repo.loadLensProbeKey())
    val lensProbeKey: String get() = _lensProbeKey.value
    private val _notificationPermissionAsked =
        mutableStateOf(repo.loadNotificationPermissionAsked())
    val notificationPermissionAsked: Boolean get() = _notificationPermissionAsked.value
    private val _appLockEnabled = mutableStateOf(repo.loadAppLock())
    val appLockEnabled: Boolean get() = _appLockEnabled.value

    private val _appLockTimeout = mutableStateOf(repo.loadAppLockTimeout())
    val appLockTimeout: AppLockTimeout get() = _appLockTimeout.value
    private val _progressLocked = mutableStateOf(repo.loadProgressLocked())
    val progressLocked: Boolean get() = _progressLocked.value
    private val _experimental120Hz = mutableStateOf(repo.loadExperimental120Hz())
    val experimental120Hz: Boolean get() = _experimental120Hz.value

    // Unlock state lives in the ViewModel: it survives configuration changes but not
    // process death, so a killed process always starts locked.
    private val _appUnlocked = mutableStateOf(false)
    val appUnlocked: Boolean get() = _appUnlocked.value

    /** Last ON_STOP time in uptime millis; 0 while the app is foregrounded. */
    private var backgroundedAt = 0L

    fun setAppUnlocked(value: Boolean) {
        _appUnlocked.value = value
    }

    fun markAppBackgrounded() {
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    /** Returns whether the app must re-lock, consuming the background marker. */
    fun shouldRelockOnResume(): Boolean {
        val started = backgroundedAt
        backgroundedAt = 0L
        return AppLockPolicy.shouldRelock(started, SystemClock.elapsedRealtime(), _appLockTimeout.value.millis)
    }

    private val _gridView = mutableStateOf(repo.loadGridView())
    val gridView: Boolean get() = _gridView.value

    private val _startTab = mutableStateOf(repo.loadStartTab())
    val startTab: StartTab get() = _startTab.value

    private val _fabStyle = mutableStateOf(repo.loadFabStyle())
    val fabStyle: FabStyle get() = _fabStyle.value

    private val _hapticsEnabled = mutableStateOf(repo.loadHapticsEnabled())
    val hapticsEnabled: Boolean get() = _hapticsEnabled.value

    private val _reduceMotion = mutableStateOf(repo.loadReduceMotion())
    val reduceMotion: Boolean get() = _reduceMotion.value

    /** Pager index the app should open on, resolving the LastUsed choice. */
    fun initialTabIndex(): Int = when (val start = _startTab.value) {
        StartTab.LastUsed -> repo.loadLastTab()
        else -> start.page
    }

    private var coldStartPageConsumed = false

    /**
     * One-shot cold-start page override (issue #110). SerieeApp calls this
     * once when its pager is first composed and jumps to the returned page
     * when it is non-null. The flag lives in the ViewModel — which survives
     * configuration changes but not process death — so the override fires
     * exactly once per process start: on a process-death restore the fixed
     * start tab wins over the page `rememberSaveable` revived, while
     * rotation restores and in-session navigation are never overridden.
     */
    fun consumeColdStartPage(restoredPage: Int): Int? {
        if (coldStartPageConsumed) return null
        coldStartPageConsumed = true
        return StartTabRestorePolicy.coldStartPage(_startTab.value, restoredPage)
    }

    /** Records the tab the user is on, for the StartTab LastUsed choice. */
    fun noteTabVisited(index: Int) {
        repo.saveLastTab(index)
    }

    fun setStartTab(value: StartTab) {
        if (_startTab.value == value) return
        _startTab.value = value
        repo.saveStartTab(value)
    }

    fun setFabStyle(value: FabStyle) {
        if (_fabStyle.value == value) return
        _fabStyle.value = value
        repo.saveFabStyle(value)
    }

    fun setHapticsEnabled(value: Boolean) {
        if (_hapticsEnabled.value == value) return
        _hapticsEnabled.value = value
        repo.saveHapticsEnabled(value)
    }

    fun setReduceMotion(value: Boolean) {
        if (_reduceMotion.value == value) return
        _reduceMotion.value = value
        repo.saveReduceMotion(value)
    }
    private val _language = mutableStateOf(repo.loadLanguage())
    val language: AppLanguage get() = _language.value

    private val _uiScalePercent = mutableStateOf(repo.loadUiScalePercent())
    val uiScalePercent: Int get() = _uiScalePercent.value
    private val _tmdbKey = mutableStateOf(repo.loadTmdbKey())
    val tmdbKey: String get() = _tmdbKey.value
    private val _omdbKey = mutableStateOf(repo.loadOmdbKey())
    val omdbKey: String get() = _omdbKey.value

    /** True when the encrypted secret store was unavailable and keys are
     *  kept unencrypted; the API-key settings warn about this. */
    val secretStorePlaintextFallback: Boolean
        get() = repo.secretStorePlaintextFallback()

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

    var showBackupReminder by mutableStateOf(repo.loadPendingBackupPrompt())
        private set

    private val aniListClient = AniListListClient()
    private val metadataRepo = MetadataRepository()

    // ---- Discover cache ---------------------------------------------------
    // Discover results live here, not in DiscoverScreen's remember state:
    // the pager disposes the Discover page on far tab jumps, which used to
    // throw the results away and refetch from AniList on every return.
    // Cached per mode; loadDiscover() is a no-op while a mode's cache is
    // fresh (see RefreshPolicy.DISCOVER_TTL_MS), refetches once it goes
    // stale — trending/seasonal must not freeze for the process lifetime —
    // and an explicit pull-to-refresh (force = true) always refetches.
    var discoverMode by mutableStateOf(0)
        private set
    var discoverTrending by mutableStateOf<List<MetadataResult>>(emptyList())
        private set
    var discoverSeasonal by mutableStateOf<List<MetadataResult>>(emptyList())
        private set
    var discoverLoading by mutableStateOf(false)
        private set
    var discoverFailed by mutableStateOf(false)
        private set
    private val discoverLoadedAt = mutableMapOf<Int, Long>()

    /**
     * Held here so each Discover mode keeps its own scroll position. One
     * shared state would carry Trending's position over to This season (and
     * vice versa), dropping the user halfway down a list they just opened.
     */
    private val discoverListStates = mapOf(0 to LazyListState(), 1 to LazyListState())

    fun discoverListState(mode: Int): LazyListState =
        discoverListStates[mode] ?: discoverListStates.getValue(0)

    fun discoverResults(): List<MetadataResult> = discoverResultsFor(discoverMode)

    private fun discoverResultsFor(mode: Int): List<MetadataResult> =
        if (mode == 0) discoverTrending else discoverSeasonal

    fun selectDiscoverMode(mode: Int) {
        if (mode == discoverMode) return
        discoverMode = mode
        discoverFailed = false
        loadDiscover()
    }

    fun loadDiscover(force: Boolean = false) {
        val mode = discoverMode
        if (discoverLoading) return
        if (!force && RefreshPolicy.isDiscoverCacheFresh(
                discoverLoadedAt[mode] ?: 0L, System.currentTimeMillis()
            )
        ) return
        discoverLoading = true
        discoverFailed = false
        viewModelScope.launch {
            val res = if (mode == 0) metadataRepo.discoverTrending() else metadataRepo.discoverSeasonal()
            res.onSuccess {
                if (mode == 0) discoverTrending = it else discoverSeasonal = it
                discoverLoadedAt[mode] = System.currentTimeMillis()
            }.onFailure {
                // Keep showing any cached list; only surface the failure
                // when this mode has nothing cached to show.
                if (discoverResultsFor(mode).isEmpty()) discoverFailed = true
            }
            discoverLoading = false
            // The user switched modes while this load was in flight and
            // that load was skipped by the guard above — run it now.
            if (discoverMode != mode) loadDiscover()
        }
    }
    private val refresher = AiringRefresher(metadataRepo::fetchAiring, metadataRepo::fetchTvmazeAiring)

    @Volatile
    private var airingRefreshStarted = false
    private var importJob: Job? = null
    private val _importState = mutableStateOf(ImportUiState())
    val importState: ImportUiState get() = _importState.value

    /** True while a .json/.zip backup restore is running. */
    var backupImportInProgress by mutableStateOf(false)
        private set
    private var backupImportJob: Job? = null

    // Single source of truth: versionCode/versionName in app/build.gradle.kts,
    // generated into BuildConfig. No hardcoded fallbacks here.
    val currentVersionCode: Int = BuildConfig.VERSION_CODE
    val currentVersionName: String = BuildConfig.VERSION_NAME

    @Volatile
    private var latestActivePosters: Set<String> = emptySet()
    private var maintenanceJob: Job? = null
    private var widgetThemeJob: Job? = null

    private fun commit(newItems: List<MediaItem>) {
        val base = items
        val local = newItems.distinctBy { it.id }
        // Fast path: nobody else saved since our snapshot, queue as before.
        // The version check and the queueing are atomic in the repository,
        // so a widget save cannot slip between them. On mismatch the widget
        // changed storage underneath us: merge our edit onto the newest
        // stored list so its increment survives (#169).
        val fastVersion = repo.saveItemsAsyncIfVersion(knownItemsVersion, local)
        val uniqueItems: List<MediaItem>
        if (fastVersion != null) {
            uniqueItems = local
            knownItemsVersion = fastVersion
        } else {
            val (merged, version) = repo.updateItemsAsync { remote ->
                LibraryMerge.mergeItems(base, local, remote)
            }
            uniqueItems = merged
            knownItemsVersion = version
        }
        items = uniqueItems
        latestActivePosters = uniqueItems
            .mapNotNull { it.poster.takeIf { p -> p.isNotBlank() } }
            .toSet()
        scheduleMaintenance()
    }

    /**
     * Poster pruning and widget refreshes touch the file system and RemoteViews,
     * so they run off the main thread. Debouncing coalesces bursts (imports,
     * mark-all-watched) and guarantees the prune sees the newest poster set.
     */
    private fun scheduleMaintenance() {
        maintenanceJob?.cancel()
        val app = getApplication<Application>()
        maintenanceJob = viewModelScope.launch(Dispatchers.IO) {
            delay(200)
            // Posters referenced only by quarantined entries stay: the
            // user may still recover those entries, and recovery must not
            // come back posterless. Parsing is skipped entirely when no
            // quarantine exists (the common case).
            val quarantinedPosters = if (repo.quarantinedData() != null) {
                repo.recoverQuarantinedItems()
                    .mapNotNull { it.poster.takeIf { p -> p.isNotBlank() } }
                    .toSet()
            } else {
                emptySet()
            }
            PosterStore.pruneUnused(app, latestActivePosters + quarantinedPosters)
            SerieeWidgetProvider.notifyChanged(app)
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

    fun dismissBackupReminder() {
        repo.savePendingBackupPrompt(false)
        showBackupReminder = false
    }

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
            scheduleMaintenance()
            _libraryLoadIssue.value = null
            onResult(missing.size)
        }
    }

    /** Throws the quarantined payload away; the UI asks for confirmation first. */
    fun discardQuarantinedData() {
        repo.discardQuarantinedData()
        _libraryLoadIssue.value = repo.loadIssue()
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
                val (storedItems, itemsVersion) = repo.loadItemsWithVersion()
                val (storedHistory, historyVersion) = repo.loadHistoryWithVersion()
                StorageSnapshot(
                    items = storedItems,
                    history = storedHistory,
                    itemsVersion = itemsVersion,
                    historyVersion = historyVersion,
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
        }
    }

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

    private fun maybeTriggerBackupReminder(itemCount: Int, importedDelta: Int = 0) {
        if (showBackupReminder || repo.loadPendingBackupPrompt()) return
        val sevenDaysMs = 7L * 86_400_000L
        val lastBackup = repo.loadLastBackupAt()
        val backupIsStale = lastBackup == 0L || (System.currentTimeMillis() - lastBackup) > sevenDaysMs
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
        private set
    var autoBackupFolderUri by mutableStateOf(repo.loadAutoBackupFolderUri())
        private set
    var autoBackupInterval by mutableStateOf(repo.loadAutoBackupInterval())
        private set

    /** Consecutive failed runs; the backup sheet warns once this repeats. */
    var autoBackupFailureCount by mutableStateOf(repo.loadAutoBackupFailureCount())
        private set

    private val autoBackupRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    init {
        com.seriee.app.reminder.ReminderScheduler.createNotificationChannel(app)
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                repo.loadItemsWithVersion() to repo.loadHistoryWithVersion()
            }
            val (storedItems, itemsVersion) = loaded.first
            val (storedHistory, historyVersion) = loaded.second
            knownItemsVersion = itemsVersion
            knownHistoryVersion = historyVersion
            itemsState.value = storedItems
            historyState.value = storedHistory
            _libraryLoadIssue.value = repo.loadIssue()
            isLoaded = true
            onDataLoaded(app, storedItems)
        }
    }

    /** Everything that used to run in `init` and needs the library to be present. */
    private fun onDataLoaded(app: Application, loaded: List<MediaItem>) {
        val lastSeen = repo.loadLastSeenVersionCode()
        // First run: show the welcome slides. People who already use the app
        // (existing library or a previously seen version) are not shown them.
        if (!repo.loadOnboardingDone()) {
            if (loaded.isNotEmpty() || lastSeen > 0) repo.saveOnboardingDone(true)
            else _showWelcome.value = true
        }
        // Show changelog once per version upgrade (never on top of the welcome)
        if (!_showWelcome.value && lastSeen < currentVersionCode) {
            _showChangelog.value = true
        }
        // Refresh alarms for any pending items (the scheduler picks the target)
        loaded.forEach { item ->
            if (item.reminderEnabled) {
                com.seriee.app.reminder.ReminderScheduler.scheduleReminder(app, item)
            }
        }
        startAiringRefresh()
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
    private fun startAiringRefresh() {
        if (airingRefreshStarted) return
        airingRefreshStarted = true
        if (items.isEmpty()) return
        // Backoff across app opens: AniList/TVmaze are rate-limited, and
        // reopening the app every few minutes must not re-hit every item.
        // An overdue or never-checked title still refreshes promptly.
        val now = System.currentTimeMillis()
        val urgent = items.any {
            (it.source.equals("AniList", ignoreCase = true) ||
                it.source.equals("TVMaze", ignoreCase = true)) &&
                (it.airingCheckedAt == 0L || (it.nextAirAt != null && it.nextAirAt <= now))
        }
        if (!RefreshPolicy.shouldRefreshAiring(now, repo.loadLastAiringRefreshAt(), urgent)) return
        repo.saveLastAiringRefreshAt(now)
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { refresher.refresh(items) }.getOrNull() ?: return@launch
            withContext(Dispatchers.Main) {
                val applied = AiringApply.apply(items, result)
                if (!applied.changed) return@withContext
                commit(applied.items)
                applied.items.forEach { item ->
                    if (item.reminderEnabled && result.updates.containsKey(item.id)) {
                        com.seriee.app.reminder.ReminderScheduler.scheduleReminder(app, item)
                    }
                }
                applied.repairedIds.forEach { com.seriee.app.reminder.ReminderScheduler.cancelReminder(app, it) }
            }
        }
    }

    fun incrementEpisode(id: String) {
        val target = items.find { it.id == id } ?: return
        val before = target.watchedEpisodes
        var logged: EpisodeIncrement? = null
        commit(items.map { m ->
            if (m.id != id) return@map m
            val increment = EpisodeProgressRules.increment(m)
            if (increment == null) m else {
                logged = increment
                increment.item
            }
        })
        val after = items.find { it.id == id } ?: return
        if (after.watchedEpisodes > before) {
            logged?.let { logWatch(target, it.season, it.episode) }
            recordWatch()
            pushProgressToAniList(after)
        }
    }

    /** Mirror of [incrementEpisode]: takes back one episode and its history entry. */
    fun decrementEpisode(id: String) {
        val target = items.find { it.id == id } ?: return
        val before = target.watchedEpisodes
        var logged: EpisodeDecrement? = null
        commit(items.map { m ->
            if (m.id != id) return@map m
            val decrement = EpisodeProgressRules.decrement(m)
            if (decrement == null) m else {
                logged = decrement
                decrement.item
            }
        })
        val after = items.find { it.id == id } ?: return
        if (after.watchedEpisodes < before) {
            logged?.let { unlogWatch(id, it.season, it.episode) }
            pushProgressToAniList(after)
        }
    }

    fun setCurrentEpisode(id: String, seasonNo: Int, epNo: Int) {
        val target = items.find { it.id == id } ?: return
        val before = target.watchedEpisodes
        commit(items.map { m ->
            if (m.id != id) return@map m
            if (m.seasons.isNotEmpty()) {
                // Normalize first (issue #193) so duplicate season numbers
                // cannot both be set and double-count watched episodes.
                val newSeasons = normalizeSeasons(m.seasons).map { s ->
                    if (s.number == seasonNo) s.copy(currentEp = epNo.coerceIn(0, s.totalEp.coerceAtLeast(1))) else s
                }
                val watched = newSeasons.sumOf { it.currentEp }
                val total = newSeasons.sumOf { it.totalEp }
                m.copy(
                    seasons = newSeasons,
                    season = seasonNo,
                    currentEp = watched,
                    totalEp = total.coerceAtLeast(1),
                    status = statusAfterProgress(m.status, watched, total),
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                val next = epNo.coerceIn(0, m.totalEp)
                m.copy(
                    currentEp = next,
                    status = statusAfterProgress(m.status, next, m.totalEp),
                    updatedAt = System.currentTimeMillis()
                )
            }
        })
        val after = items.find { it.id == id } ?: return
        val delta = after.watchedEpisodes - before
        if (delta > 0) {
            val loggedEpisode = if (after.seasons.isNotEmpty()) {
                after.seasons.firstOrNull { it.number == seasonNo }?.currentEp ?: epNo
            } else {
                after.currentEp
            }
            logWatch(target, seasonNo, loggedEpisode, delta)
            recordWatch()
        } else if (delta < 0) {
            // Mirror of the forward jump: take back as many logged counts
            // as were given up, so jumping back and forward again does not
            // double-count the same episodes in history totals.
            unlogWatchJump(id, seasonNo, -delta)
        }
    }

    /** Completed when everything is watched; a finished item moved backwards becomes active again. */
    private fun statusAfterProgress(current: WatchStatus, watched: Int, total: Int): WatchStatus = when {
        total > 0 && watched >= total -> WatchStatus.Completed
        current == WatchStatus.Completed -> WatchStatus.Watching
        else -> current
    }

    /** Marks every episode of [seasonNum] as watched in one step. */
    fun markSeasonComplete(id: String, seasonNum: Int) {
        val target = items.firstOrNull { it.id == id } ?: return
        val sec = target.effectiveSeasons.firstOrNull { it.number == seasonNum } ?: return
        setCurrentEpisode(id, seasonNum, sec.totalEp)
    }

    private fun logWatch(item: MediaItem, season: Int, episode: Int, count: Int = 1) {
        if (count <= 0) return
        val event = WatchEvent(
            itemId = item.id,
            title = item.title,
            type = item.type,
            season = season,
            episode = episode,
            count = count,
            watchedAt = System.currentTimeMillis()
        )
        saveHistoryMerged(WatchHistoryRules.trim(history + event))
    }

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
    }

    /** Mirror of [logWatch]: removes one logged watch of the given episode. */
    private fun unlogWatch(itemId: String, season: Int, episode: Int) {
        saveHistoryMerged(
            WatchHistoryRules.removeForDecrement(history, itemId, season, episode)
        )
    }

    /** Mirror of a forward jump in [setCurrentEpisode]: un-logs [count] watches. */
    private fun unlogWatchJump(itemId: String, season: Int, count: Int) {
        saveHistoryMerged(WatchHistoryRules.removeForJump(history, itemId, season, count))
    }

    fun togglePin(id: String) {
        commit(items.map {
            if (it.id == id) it.copy(pinned = !it.pinned, updatedAt = System.currentTimeMillis()) else it
        })
    }

    /** F5 (Discover): add a metadata result straight to the library as Plan to Watch / Coming Soon. */
    fun addFromMetadata(r: com.seriee.app.data.MetadataResult) {
        if (items.any { it.source == r.source && it.sourceId == r.sourceId && r.sourceId.isNotBlank() }) return
        val seasons = r.seasonEpisodeCounts.mapIndexed { idx, total ->
            com.seriee.app.data.Season(
                number = r.seasonNumbers.getOrNull(idx)?.takeIf { it > 0 } ?: (idx + 1),
                currentEp = 0,
                totalEp = total.coerceAtLeast(1)
            )
        }
        val item = MediaItem(
            id = java.util.UUID.randomUUID().toString(),
            title = r.title,
            type = r.type,
            status = if (r.upcoming) WatchStatus.ComingSoon else WatchStatus.PlanToWatch,
            poster = r.posterUrl,
            description = r.description,
            source = r.source,
            sourceId = r.sourceId,
            tags = r.tags,
            altTitles = r.altTitles,
            seasons = seasons,
            totalEp = seasons.sumOf { it.totalEp }.coerceAtLeast(1),
            releaseDate = r.releaseAt,
            airing = r.airing,
            airingStarted = r.airingStarted,
            nextEpisode = r.nextEpisode,
            nextEpisodeSeason = r.nextEpisodeSeason,
            nextAirAt = r.nextAirAt,
            episodeDurationMin = r.episodeDurationMin
        )
        commit(items + item)
    }

    /** F1: set (or clear, with 0) the star rating for one episode. */
    fun setEpisodeRating(id: String, season: Int, episode: Int, rating: Int) {
        val key = episodeKey(season, episode)
        commit(items.map { m ->
            if (m.id != id) m else {
                val next = if (rating in 1..5) m.episodeRatings + (key to rating) else m.episodeRatings - key
                if (next == m.episodeRatings) m
                else m.copy(episodeRatings = next, updatedAt = System.currentTimeMillis())
            }
        })
    }

    /** F1: set (or clear, with blank text) the note for one episode. */
    fun setEpisodeNote(id: String, season: Int, episode: Int, note: String) {
        val key = episodeKey(season, episode)
        val trimmed = note.trim()
        commit(items.map { m ->
            if (m.id != id) m else {
                val next = if (trimmed.isNotEmpty()) m.episodeNotes + (key to trimmed) else m.episodeNotes - key
                if (next == m.episodeNotes) m
                else m.copy(episodeNotes = next, updatedAt = System.currentTimeMillis())
            }
        })
    }

    /** Vetro P3c: set (or clear, with 0) the star rating for one whole season. */
    fun setSeasonRating(id: String, season: Int, rating: Int) {
        val key = com.seriee.app.data.seasonKey(season)
        commit(items.map { m ->
            if (m.id != id) m else {
                val next = if (rating in 1..5) m.seasonRatings + (key to rating) else m.seasonRatings - key
                if (next == m.seasonRatings) m
                else m.copy(seasonRatings = next, updatedAt = System.currentTimeMillis())
            }
        })
    }

    /** Quick status change from the detail chip / Library long-press menu. */
    fun updateStatus(id: String, status: WatchStatus) {
        commit(items.map { m ->
            if (m.id == id) m.copy(status = status, updatedAt = System.currentTimeMillis()) else m
        })
        // Keep the alarm in step with the new status (issue #153): the
        // scheduler cancels for Completed/Dropped and re-arms with the
        // correct target otherwise (e.g. ComingSoon -> Watching must not
        // keep the stale premiere time).
        items.firstOrNull { it.id == id }?.let { updated ->
            com.seriee.app.reminder.ReminderScheduler.scheduleReminder(getApplication(), updated)
        }
    }

    /** Vetro P1a: set the share-card thought-bubble comment (trimmed, max 52 chars). */
    fun setShareComment(id: String, comment: String) {
        val trimmed = comment.trim().take(52)
        commit(items.map { m ->
            if (m.id != id || m.shareComment == trimmed) m
            else m.copy(shareComment = trimmed, updatedAt = System.currentTimeMillis())
        })
    }

    /** Vetro P2a: mute/unmute a title's notifications; muting also cancels its alarm. */
    fun toggleNotificationsMuted(id: String) {
        commit(items.map { m ->
            if (m.id != id) m else {
                val updated = m.copy(
                    notificationsMuted = !m.notificationsMuted,
                    updatedAt = System.currentTimeMillis()
                )
                if (updated.notificationsMuted) {
                    com.seriee.app.reminder.ReminderScheduler.cancelReminder(getApplication(), id)
                } else if (updated.reminderEnabled) {
                    com.seriee.app.reminder.ReminderScheduler.scheduleReminder(getApplication(), updated)
                }
                updated
            }
        })
    }

    /** F1: count one more rewatch of a completed title. */
    fun addRewatch(id: String) {
        commit(items.map {
            if (it.id == id) {
                it.copy(rewatchCount = it.rewatchCount + 1, updatedAt = System.currentTimeMillis())
            } else it
        })
    }

    /** F6: add or remove a title from a user-defined custom list. */
    fun toggleCustomList(id: String, listName: String) {
        val name = listName.trim()
        if (name.isEmpty()) return
        commit(items.map { m ->
            if (m.id != id) m else {
                val next = if (m.lists.any { it.equals(name, ignoreCase = true) }) {
                    m.lists.filterNot { it.equals(name, ignoreCase = true) }
                } else {
                    (m.lists + name).distinctBy { it.lowercase() }
                }
                if (next == m.lists) m
                else m.copy(lists = next, updatedAt = System.currentTimeMillis())
            }
        })
    }

    /** F6: every custom list name in use, sorted. */
    fun customListNames(): List<String> =
        items.flatMap { it.lists }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    /**
     * Daily streak. Watch activity is bucketed by local calendar day:
     * same day = no change, yesterday = +1, gap = reset to 1.
     */
    private fun recordWatch() {
        // Advance from the stored state under the repository write lock and
        // adopt the result (#169): advancing our in-memory copy could
        // resurrect a stale streak over a widget-recorded watch.
        val next = repo.recordWatchToday()
        _streakDays.value = next.streakDays
        _bestStreak.value = next.bestStreak
        _watchDays.value = next.watchDays
        // A streak edit counts as a local change too: an in-flight
        // refreshFromStorage must not overwrite it with a stale read.
        stateVersion++
        repo.saveStreak(next.streakDays, next.bestStreak, next.lastWatchDay, next.watchDays)
    }

    fun resetStreak() {
        _streakDays.value = 0
        _bestStreak.value = 0
        _watchDays.value = emptySet()
        // See recordWatch: protect against a racing background refresh.
        stateVersion++
        repo.saveStreak(0, 0, "", emptySet())
    }

    /** Clearing history is separate from the streak and never touches progress. */
    fun clearHistory() {
        history = emptyList()
        knownHistoryVersion = repo.clearHistory()
    }

    fun toggleReminder(id: String) {
        commit(items.map { m ->
            if (m.id == id) {
                val newStatus = !m.reminderEnabled
                val updated = m.copy(reminderEnabled = newStatus)
                if (newStatus) {
                    com.seriee.app.reminder.ReminderScheduler.scheduleReminder(getApplication(), updated)
                } else {
                    com.seriee.app.reminder.ReminderScheduler.cancelReminder(getApplication(), id)
                }
                updated
            } else m
        })
    }

    fun testReminder(item: MediaItem) {
        val app = getApplication<Application>()
        com.seriee.app.reminder.ReminderScheduler.sendImmediateNotification(
            app,
            item.title,
            app.getString(
                R.string.reminder_test_message,
                app.getString(item.type.labelRes),
                item.title
            ),
            item.id
        )
    }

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

    fun delete(id: String) {
        com.seriee.app.reminder.ReminderScheduler.cancelReminder(getApplication(), id)
        // No immediate poster delete: another item may share the same
        // posters/… path (restore/import duplicates), and process death
        // between a file delete and the async save would leave the item
        // present but posterless. commit()'s prune deletes the file once
        // no remaining (or quarantined) entry references it.
        commit(items.filterNot { it.id == id })
    }

    // F3: AniList sync token + outbound progress push.
    private val _anilistToken = mutableStateOf(repo.loadAniListToken())
    val anilistToken: String get() = _anilistToken.value

    fun setAniListToken(value: String) {
        _anilistToken.value = value.trim()
        repo.saveAniListToken(value.trim())
    }

    /** Fire-and-forget: push this item's progress to AniList when possible. */
    fun pushProgressToAniList(item: MediaItem) {
        val token = _anilistToken.value
        if (token.isBlank()) return
        if (!item.source.equals("AniList", ignoreCase = true)) return
        // Linkage that arrived inside a backup file is untrusted: never let
        // it write to the user's AniList account until re-confirmed by an
        // in-app AniList list import.
        if (!item.sourceTrusted) return
        val mediaId = item.sourceId.toIntOrNull()?.takeIf { it > 0 } ?: return
        val progress = item.watchedEpisodes
        val status = item.status
        val score = item.rating
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                com.seriee.app.data.AniListSyncClient.pushProgress(token, mediaId, progress, status, score)
            }
        }
    }

    fun setTmdbKey(value: String) {
        _tmdbKey.value = value.trim()
        repo.saveTmdbKey(value.trim())
    }

    fun setOmdbKey(value: String) {
        _omdbKey.value = value.trim()
        repo.saveOmdbKey(value.trim())
    }

    /** Closes the welcome slides (finished or skipped) and never shows them again. */
    fun finishWelcome() {
        _showWelcome.value = false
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
        repo.saveLastSeenVersionCode(currentVersionCode)
    }

    fun setThemeMode(value: AppThemeMode) {
        if (_themeMode.value == value) return
        _themeMode.value = value
        repo.saveTheme(_themeMode.value, _themeStyle.value)
        scheduleWidgetThemeRefresh()
    }

    /** Falls back to the app defaults after repeated crashes and clears the crash streak. */
    fun resetThemeToDefault() {
        // Persisted side first (also deletes the background image file),
        // then every in-memory appearance state and accent singleton, so
        // nothing of the old theme survives in this process either.
        repo.resetAppearanceToDefaults()
        setThemeMode(AppThemeMode.System)
        setThemeStyle(AppThemeStyle.Classic)
        setNeoTone(NeoTone.Yellow)
        setMetroAccent(MetroAccent.Cyan)
        setCyberAccent(CyberAccent.Cyan)
        _customAccent.value = Color(repo.loadCustomAccent())
        _customBackgroundStart.value = Color(repo.loadCustomBackgroundStart())
        _customBackgroundEnd.value = Color(repo.loadCustomBackgroundEnd())
        _customGradient.value = repo.loadCustomGradient()
        _customGlass.value = repo.loadCustomGlass()
        _customHighContrast.value = repo.loadCustomHighContrast()
        _customExtras.value = repo.loadCustomExtras()
        _reduceTransparency.value = repo.loadReduceTransparency()
        _reduceMotion.value = repo.loadReduceMotion()
        _batterySaverAmoled.value = repo.loadBatterySaverAmoled()
        scheduleWidgetThemeRefresh()
        com.seriee.app.debug.AppLogger.dismissPendingCrash()
        val ctx = getApplication<Application>()
        Toast.makeText(ctx, ctx.getString(R.string.crash_theme_reset_done), Toast.LENGTH_SHORT).show()
    }

    fun setThemeStyle(value: AppThemeStyle) {
        if (_themeStyle.value == value) return
        _themeStyle.value = value
        repo.saveTheme(_themeMode.value, _themeStyle.value)
        scheduleWidgetThemeRefresh()
    }

    fun setMetroAccent(value: MetroAccent) {
        if (_metroAccent.value == value) return
        _metroAccent.value = value
        MetroColors.setAccent(value)
        repo.saveMetroAccent(value.name)
        scheduleWidgetThemeRefresh()
    }

    fun setCyberAccent(value: CyberAccent) {
        if (_cyberAccent.value == value) return
        _cyberAccent.value = value
        CyberColors.setAccent(value)
        repo.saveCyberAccent(value.name)
        scheduleWidgetThemeRefresh()
    }

    fun setNeoTone(value: NeoTone) {
        if (_neoTone.value == value) return
        _neoTone.value = value
        NeoBrutalistColors.setTone(value)
        repo.saveNeoTone(value.name)
        scheduleWidgetThemeRefresh()
    }

    fun setCustomAccent(value: Color) {
        _customAccent.value = value
        repo.saveCustomAccent(value.toArgb())
        ensureCustomStyle()
        scheduleWidgetThemeRefresh()
    }

    fun setCustomBackground(start: Color, end: Color) {
        _customBackgroundStart.value = start
        _customBackgroundEnd.value = end
        repo.saveCustomBackground(start.toArgb(), end.toArgb())
        ensureCustomStyle()
        scheduleWidgetThemeRefresh()
    }

    fun setCustomGradient(value: Boolean) {
        _customGradient.value = value
        repo.saveCustomGradient(value)
        ensureCustomStyle()
        scheduleWidgetThemeRefresh()
    }

    /** Glass and high contrast are two different surface treatments. */
    fun setCustomGlass(value: Boolean) {
        _customGlass.value = value
        repo.saveCustomGlass(value)
        if (value && _customHighContrast.value) {
            _customHighContrast.value = false
            repo.saveCustomHighContrast(false)
        }
        ensureCustomStyle()
        scheduleWidgetThemeRefresh()
    }

    /** Neo-Brutalist treatment; mutually exclusive with glass surfaces. */
    fun setCustomHighContrast(value: Boolean) {
        _customHighContrast.value = value
        repo.saveCustomHighContrast(value)
        if (value && _customGlass.value) {
            _customGlass.value = false
            repo.saveCustomGlass(false)
        }
        ensureCustomStyle()
        scheduleWidgetThemeRefresh()
    }

    /** Updates the fine-grained overrides (per-token colours, image tuning). */
    fun updateCustomExtras(transform: (CustomThemeExtras) -> CustomThemeExtras) {
        val next = transform(_customExtras.value)
        _customExtras.value = next
        repo.saveCustomExtras(next)
        ensureCustomStyle()
        scheduleWidgetThemeRefresh()
    }

    /**
     * Copies the picked image into app storage (downscaled to the screen) so the
     * background keeps working after the original is moved or deleted.
     */
    fun setCustomBackgroundImage(context: Context, uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { importBackgroundImage(app, uri) }.getOrNull()
            }
            if (saved == null) {
                Toast.makeText(
                    context,
                    context.getString(R.string.theme_image_failed),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            val old = _customExtras.value.imagePath
            updateCustomExtras { it.copy(imagePath = saved, imageEnabled = true) }
            if (old != null && old != saved) java.io.File(old).delete()
        }
    }

    fun removeCustomBackgroundImage() {
        val old = _customExtras.value.imagePath
        updateCustomExtras { it.copy(imagePath = null, imageEnabled = false) }
        if (old != null) viewModelScope.launch(Dispatchers.IO) { java.io.File(old).delete() }
    }

    /** Clears every per-token colour override but keeps the picked image. */
    fun resetCustomColorOverrides() {
        updateCustomExtras {
            it.copy(
                text = null, muted = null, card = null, surface = null, border = null,
                success = null, warning = null, danger = null, info = null,
                reminder = null, star = null
            )
        }
    }

    private fun importBackgroundImage(app: Application, uri: Uri): String {
        val resolver = app.contentResolver
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
        val metrics = app.resources.displayMetrics
        val target = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1080)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, opts)
        } ?: error("decode failed")
        val dir = java.io.File(app.filesDir, "theme").apply { mkdirs() }
        val file = java.io.File(dir, "background-${System.currentTimeMillis()}.jpg")
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        return file.absolutePath
    }

    /** Editing any custom colour moves the app onto the Custom style. */
    private fun ensureCustomStyle() {
        if (_themeStyle.value != AppThemeStyle.Custom) setThemeStyle(AppThemeStyle.Custom)
    }

    fun setReduceTransparency(value: Boolean) {
        _reduceTransparency.value = value
        repo.saveReduceTransparency(value)
        scheduleWidgetThemeRefresh()
    }

    fun setBatterySaverAmoled(value: Boolean) {
        _batterySaverAmoled.value = value
        repo.saveBatterySaverAmoled(value)
    }

    fun setHideStatusBar(value: Boolean) {
        _hideStatusBar.value = value
        repo.saveHideStatusBar(value)
    }

    /** Records the Liquid Glass lens self-test result for [key]. */
    fun setLensProbe(pass: Boolean, key: String) {
        val verdict = if (pass) 1 else 0
        _lensProbeVerdict.value = verdict
        _lensProbeKey.value = key
        repo.saveLensProbe(verdict, key)
    }

    /** Persists that the notification permission was requested once. */
    fun markNotificationPermissionAsked() {
        _notificationPermissionAsked.value = true
        repo.saveNotificationPermissionAsked()
    }

    fun setHideNavigationBar(value: Boolean) {
        _hideNavigationBar.value = value
        repo.saveHideNavigationBar(value)
    }

    fun setKeepScreenOn(value: Boolean) {
        _keepScreenOn.value = value
        repo.saveKeepScreenOn(value)
    }

    fun setAppLockEnabled(value: Boolean) {
        _appLockEnabled.value = value
        repo.saveAppLock(value)
        // Widgets live outside the lock, so refresh them right away:
        // turning the lock on blanks their content (issue #102) instead of
        // waiting for the next data change or daily cycle, and turning it
        // off restores it.
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) { SerieeWidgetProvider.notifyChanged(app) }
    }

    fun setAppLockTimeout(value: AppLockTimeout) {
        if (_appLockTimeout.value == value) return
        _appLockTimeout.value = value
        repo.saveAppLockTimeout(value)
    }

    fun setProgressLocked(value: Boolean) {
        _progressLocked.value = value
        repo.saveProgressLocked(value)
    }

    fun setExperimental120Hz(value: Boolean) {
        _experimental120Hz.value = value
        repo.saveExperimental120Hz(value)
    }

    /** Portable text snapshot of the current theme, shared through the clipboard. */
    fun themeCode(): String = ThemePresetCodec.encode(
        com.seriee.app.data.ThemePreset(
            mode = _themeMode.value,
            style = _themeStyle.value,
            accent = _customAccent.value.toArgb().toLong() and 0xFFFFFFFFL,
            backgroundStart = _customBackgroundStart.value.toArgb().toLong() and 0xFFFFFFFFL,
            backgroundEnd = _customBackgroundEnd.value.toArgb().toLong() and 0xFFFFFFFFL,
            gradient = _customGradient.value,
            glass = _customGlass.value,
            highContrast = _customHighContrast.value,
            reduceTransparency = _reduceTransparency.value,
            neoTone = _neoTone.value.name,
            metroAccent = _metroAccent.value.name,
            cyberAccent = _cyberAccent.value.name,
            extras = _customExtras.value.copy(imagePath = null, imageEnabled = false)
        )
    )

    /** Applies a pasted theme code. Returns false when the text is not a theme. */
    fun applyThemeCode(raw: String?): Boolean {
        val preset = ThemePresetCodec.decode(raw) ?: return false
        _themeMode.value = preset.mode
        _themeStyle.value = preset.style
        _customAccent.value = Color(preset.accent.toInt())
        _customBackgroundStart.value = Color(preset.backgroundStart.toInt())
        _customBackgroundEnd.value = Color(preset.backgroundEnd.toInt())
        _customGradient.value = preset.gradient
        _customGlass.value = preset.glass
        _customHighContrast.value = preset.highContrast
        _reduceTransparency.value = preset.reduceTransparency
        NeoTone.fromName(preset.neoTone).let { tone ->
            _neoTone.value = tone
            NeoBrutalistColors.setTone(tone)
            repo.saveNeoTone(tone.name)
        }
        MetroAccent.fromName(preset.metroAccent).let { accent ->
            _metroAccent.value = accent
            MetroColors.setAccent(accent)
            repo.saveMetroAccent(accent.name)
        }
        CyberAccent.fromName(preset.cyberAccent).let { accent ->
            _cyberAccent.value = accent
            CyberColors.setAccent(accent)
            repo.saveCyberAccent(accent.name)
        }
        repo.saveTheme(preset.mode, preset.style)
        repo.saveCustomAccent(_customAccent.value.toArgb())
        repo.saveCustomBackground(
            _customBackgroundStart.value.toArgb(),
            _customBackgroundEnd.value.toArgb()
        )
        repo.saveCustomGradient(preset.gradient)
        repo.saveCustomGlass(preset.glass)
        repo.saveCustomHighContrast(preset.highContrast)
        repo.saveReduceTransparency(preset.reduceTransparency)
        // A code never carries the image file, so keep the one already on this device.
        val current = _customExtras.value
        _customExtras.value = preset.extras.copy(
            imagePath = current.imagePath,
            imageEnabled = current.imageEnabled
        )
        repo.saveCustomExtras(_customExtras.value)
        scheduleWidgetThemeRefresh()
        return true
    }

    fun setGridView(value: Boolean) {
        _gridView.value = value
        repo.saveGridView(value)
    }

    fun setUiScalePercent(value: Int) {
        val coerced = value.coerceIn(85, 125)
        if (_uiScalePercent.value == coerced) return
        _uiScalePercent.value = coerced
        repo.saveUiScalePercent(coerced)
    }

    fun setLanguage(value: AppLanguage) {
        if (_language.value == value) return
        _language.value = value
        repo.saveLanguage(value)
        val locales = if (value.tag.isBlank()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(value.tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    // ------------------------------------------------------------- import UX

    fun beginImport() {
        importJob?.cancel()
        val current = _importState.value
        _importState.value = ImportUiState(source = current.source, mode = current.mode)
    }

    fun setImportSource(source: ImportSource) {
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
        _importState.value = _importState.value.copy(mode = mode)
    }

    fun fetchAniList(username: String) {
        importJob?.cancel()
        _importState.value = _importState.value.copy(
            phase = ImportPhase.Loading,
            preview = null,
            result = null,
            error = null
        )
        importJob = viewModelScope.launch {
            try {
                val rows = aniListClient.fetch(username)
                val mapped = ImportMapper.fromAniList(rows)
                if (mapped.isEmpty()) throw ImportException(ImportError.ListPrivateOrEmpty)
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.Preview,
                    preview = ImportMapper.preview(mapped, items)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = e.error)
            } catch (e: Exception) {
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = ImportError.Unknown)
            }
        }
    }

    fun loadMalFile(context: Context, uri: Uri, displayName: String) {
        importJob?.cancel()
        _importState.value = _importState.value.copy(
            phase = ImportPhase.Loading,
            fileName = displayName,
            preview = null,
            result = null,
            error = null
        )
        importJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use {
                        it.readPlainBackup(MalXmlParser.MAX_BYTES)
                    } ?: throw ImportException(ImportError.FileInvalid)
                    ImportMapper.fromMal(MalXmlParser.parseBytes(bytes))
                }
                if (result.isEmpty()) throw ImportException(ImportError.NoEntries)
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.Preview,
                    preview = ImportMapper.preview(result, items)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = e.error)
            } catch (e: Exception) {
                _importState.value = _importState.value.copy(phase = ImportPhase.Error, error = ImportError.FileInvalid)
            }
        }
    }

    fun applyImport() {
        val preview = _importState.value.preview ?: return
        val result = if (_importState.value.mode == ImportMode.Replace) {
            // Replace drops the old library, so clear its pending alarms first.
            items.forEach { old ->
                if (old.reminderEnabled) {
                    com.seriee.app.reminder.ReminderScheduler.cancelReminder(getApplication(), old.id)
                }
            }
            val (finalItems, result) = ImportMapper.replace(preview.entries)
            commit(finalItems)
            result
        } else {
            val (finalItems, result) = ImportMapper.merge(preview.entries, items)
            commit(finalItems)
            result
        }
        _importState.value = _importState.value.copy(
            phase = ImportPhase.Done,
            preview = null,
            result = result
        )
        items.forEach { item ->
            if (item.reminderEnabled) {
                com.seriee.app.reminder.ReminderScheduler.scheduleReminder(getApplication(), item)
            }
        }
        maybeTriggerBackupReminder(items.size, importedDelta = result.added)
    }

    fun dismissImport() {
        importJob?.cancel()
        _importState.value = ImportUiState(source = _importState.value.source, mode = _importState.value.mode)
    }

    // F2: automatic backup settings + runner (state declared above `init`).
    // The runner is triggered from onDataLoaded (never before the library
    // is in memory, #154) and again when the user switches it on, so
    // re-picking a folder after a permission loss retries immediately
    // instead of next start.
    fun updateAutoBackupEnabled(value: Boolean) {
        autoBackupEnabled = value
        repo.saveAutoBackupEnabled(value)
        if (value) maybeAutoBackup(getApplication())
    }

    fun setAutoBackupFolder(uriString: String) {
        autoBackupFolderUri = uriString
        repo.saveAutoBackupFolderUri(uriString)
        // A fresh folder grant is a fresh start for the failure warning.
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
    fun maybeAutoBackup(context: Context) {
        val nowMs = System.currentTimeMillis()
        val due = AutoBackupRules.shouldRun(
            enabled = autoBackupEnabled,
            folderUri = autoBackupFolderUri,
            isLoaded = isLoaded,
            hasLoadIssue = libraryLoadIssue != null,
            nowMs = nowMs,
            lastAutoBackupAtMs = repo.loadLastAutoBackupAt(),
            intervalMillis = autoBackupInterval.millis
        )
        if (!due) return
        if (!autoBackupRunning.compareAndSet(false, true)) return
        // Snapshot after the load guard so the export is one consistent
        // library even if the user edits while the write is in flight.
        val snapshotItems = items
        val snapshotHistory = history
        val folderUri = autoBackupFolderUri
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val treeUri = Uri.parse(folderUri)
                    val parentDoc = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri)
                        ?: error("folder")
                    val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.getDefault())
                        .format(java.util.Date(nowMs))
                    val jsonBytes = repo.exportBackupJson(snapshotItems, snapshotHistory)
                        .toByteArray(Charsets.UTF_8)
                    // Never leave behind an auto-backup restore would reject.
                    validatePlainBackupExportSize(jsonBytes.size.toLong())
                    val file = parentDoc.createFile("application/json", "seriee_autobackup_$stamp.json")
                        ?: error("file")
                    try {
                        context.contentResolver.openOutputStream(file.uri)?.use { out ->
                            out.write(jsonBytes)
                        } ?: error("stream")
                    } catch (e: Exception) {
                        // Don't leave a corrupt partial file behind to
                        // accumulate in the folder.
                        runCatching { file.delete() }
                        throw e
                    }
                    // Stamp only after the loaded library is fully written.
                    repo.saveLastAutoBackupAt(nowMs)
                    pruneAutoBackups(parentDoc)
                }
                autoBackupFailureCount = 0
                repo.saveAutoBackupFailureCount(0)
            } catch (e: Exception) {
                // Counted, not swallowed: a revoked folder permission used
                // to disable auto-backup silently forever. The backup
                // sheet surfaces the warning after repeated failures.
                val failures = repo.loadAutoBackupFailureCount() + 1
                autoBackupFailureCount = failures
                repo.saveAutoBackupFailureCount(failures)
            } finally {
                autoBackupRunning.set(false)
            }
        }
    }

    /** Best-effort: keep only the newest few auto-backups in the folder. */
    private fun pruneAutoBackups(
        parentDoc: androidx.documentfile.provider.DocumentFile
    ) {
        runCatching {
            val files = parentDoc.listFiles()
            val byName = files.mapNotNull { doc -> doc.name?.let { it to doc } }.toMap()
            AutoBackupRules.fileNamesToPrune(byName.keys.toList())
                .forEach { name -> runCatching { byName[name]?.delete() } }
        }
    }

    /** Localized refusal for an export restore would reject (issue #194). */
    private fun backupExportRefusalMessage(error: BackupExportException): String {
        val app = getApplication<Application>()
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
    suspend fun exportBackup(context: Context, uri: Uri): Result<Int> {
        val snapshotItems = items
        val snapshotHistory = history
        return withContext(Dispatchers.IO) {
            runCatching {
                val jsonBytes = repo.exportBackupJson(snapshotItems, snapshotHistory)
                    .toByteArray(Charsets.UTF_8)
                try {
                    validatePlainBackupExportSize(jsonBytes.size.toLong())
                } catch (error: BackupExportException) {
                    throw IllegalStateException(backupExportRefusalMessage(error), error)
                }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(jsonBytes)
                    out.flush()
                } ?: error(getApplication<Application>().getString(R.string.error_open_output))
                snapshotItems.size
            }
        }.onFailure { if (it is CancellationException) throw it }
            .onSuccess {
                markBackupExported()
            }
    }

    private fun markBackupExported() {
        repo.saveLastBackupAt(System.currentTimeMillis())
        repo.savePendingBackupPrompt(false)
        repo.saveBackupPromptedAtCount(items.size)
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
    suspend fun exportFullBackup(context: Context, uri: Uri): Result<Int> {
        val snapshotItems = items
        val snapshotHistory = history
        val snapshotExtras = _customExtras.value
        return withContext(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val backupJson = repo.exportBackupJson(snapshotItems, snapshotHistory)
                    .toByteArray(Charsets.UTF_8)
                val extrasJson = snapshotExtras.toJson().toByteArray(Charsets.UTF_8)
                val themePreset = themeCode().toByteArray(Charsets.UTF_8)
                try {
                    val planned = planFullBackupExport(
                        app.filesDir,
                        backupJson.size.toLong(),
                        extrasJson.size.toLong()
                    )
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: error(app.getString(R.string.error_open_output))
                    out.use {
                        writeFullBackupArchive(it, backupJson, extrasJson, themePreset, planned)
                    }
                } catch (error: BackupExportException) {
                    throw IllegalStateException(backupExportRefusalMessage(error), error)
                }
                snapshotItems.size
            }
        }.onFailure { if (it is CancellationException) throw it }
            .onSuccess {
                markBackupExported()
            }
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
        onResult: (Result<BackupImportResult>) -> Unit
    ) {
        if (backupImportInProgress) {
            onResult(Result.failure(IllegalStateException(
                getApplication<Application>().getString(R.string.error_import_in_progress)
            )))
            return
        }
        backupImportInProgress = true
        backupImportJob = viewModelScope.launch {
            val app = getApplication<Application>()
            // Staging lives in cacheDir: it is transient extraction scratch,
            // so Auto Backup / device transfer must never copy it and the
            // system may purge leftovers if the process dies mid-restore.
            val stagingDir = java.io.File(app.cacheDir, ".restore-staging")
            try {
                val payloadResult = withContext(Dispatchers.IO) {
                    val parsed = runCatching {
                        try {
                            stagingDir.deleteRecursively()
                            // Leftover staging from versions that staged under
                            // filesDir; excluded from backup, but reclaim disk.
                            java.io.File(app.filesDir, ".restore-staging").deleteRecursively()
                            val input = context.contentResolver.openInputStream(uri)
                                ?: error(app.getString(R.string.error_read_backup))
                            val staged = input.buffered().use { buffered ->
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
                                    java.io.SequenceInputStream(
                                        java.io.ByteArrayInputStream(signature, 0, read.coerceAtLeast(0)),
                                        buffered
                                    ).readPlainBackup(MAX_PLAIN_BACKUP_BYTES.toLong())
                                        .toString(Charsets.UTF_8)
                                        .let(StagedBackup::plain)
                                }
                            }
                            PreparedBackup(staged, repo.parseBackupJson(staged.backupJson))
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: BackupArchiveException) {
                            throw IllegalStateException(app.getString(R.string.error_read_backup), error)
                        } catch (error: BackupDataTooLargeException) {
                            throw IllegalStateException(
                                app.getString(R.string.error_backup_too_large), error
                            )
                        }
                    }
                    if (parsed.isFailure) stagingDir.deleteRecursively()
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
                        if (imported.isEmpty()) error(app.getString(R.string.error_empty_backup))

                        val previousItems = items
                        val finalItems = (if (replace) {
                            imported
                        } else {
                            val importedIds = imported.map { it.id }.toSet()
                            // Merging a backup over an item whose identical
                            // AniList linkage was already confirmed in-app
                            // keeps that trust; anything else stays
                            // untrusted until re-confirmed.
                            val localById = items.associateBy { it.id }
                            val mergedImported = imported.map { item ->
                                val local = localById[item.id]
                                if (!item.sourceTrusted && local != null && local.sourceTrusted &&
                                    local.source.equals(item.source, ignoreCase = true) &&
                                    local.sourceId == item.sourceId
                                ) item.copy(sourceTrusted = true) else item
                            }
                            mergedImported + items.filterNot { it.id in importedIds }
                        }).distinctBy { it.id }
                        // A backup without a history field (pre-history
                        // format) keeps the current history, like an absent
                        // streak; only an explicit history replaces or merges.
                        val restoredHistory = WatchHistoryRules.restore(
                            current = history,
                            imported = prepared.parsed.payload.history,
                            replace = replace
                        )

                        var dataCommitted = false
                        val extras = try {
                            withContext(Dispatchers.IO) {
                                try {
                                    staged.commitFiles()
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
                                val resolvedExtras = staged.extrasJson?.let { raw ->
                                    CustomThemeExtras.fromJson(raw)
                                        .withRestoredImagePath(java.io.File(app.filesDir, "theme"))
                                }
                                if (!repo.saveRestoredData(
                                        finalItems,
                                        restoredHistory,
                                        prepared.parsed.streak,
                                        resolvedExtras
                                    )
                                ) {
                                    throw IllegalStateException(
                                        app.getString(R.string.error_read_backup)
                                    )
                                }
                                dataCommitted = true
                                resolvedExtras
                            }
                        } catch (error: Throwable) {
                            if (!dataCommitted) {
                                runCatching { staged.rollbackFiles() }
                                    .exceptionOrNull()
                                    ?.let { error.addSuppressed(it) }
                            }
                            throw error
                        }

                        // The restore is durable; swap in-memory state to match.
                        items = finalItems
                        history = restoredHistory
                        // saveRestoredData replaced both stores, so adopt the
                        // versions it bumped (#169): the in-memory snapshot is
                        // now the stored one, not stale.
                        knownItemsVersion = repo.itemsVersion()
                        knownHistoryVersion = repo.historyVersion()
                        latestActivePosters = finalItems
                            .mapNotNull { it.poster.takeIf { p -> p.isNotBlank() } }
                            .toSet()
                        scheduleMaintenance()
                        // The restore succeeded, so any quarantined damaged
                        // payload is resolved: clear it and the recovery
                        // banner instead of leaving the old payload
                        // restorable over the restored library (#155). Room
                        // is authoritative now, so removing the quarantine
                        // slot is enough — no later write re-quarantines it.
                        repo.discardQuarantinedData()
                        _libraryLoadIssue.value = null
                        _streakDays.value = repo.loadStreakDays()
                        _bestStreak.value = repo.loadBestStreak()
                        _watchDays.value = repo.loadWatchDays()
                        // Apply the bundled theme snapshot (mode, style, Custom
                        // settings, accent singletons) before the extras, so
                        // theme_extras.json — which carries the restored
                        // background image path — wins for extras. Backups from
                        // older versions have no theme entry and keep the
                        // current theme; an invalid code is ignored rather
                        // than failing the whole restore.
                        staged.themePresetCode?.let { applyThemeCode(it) }
                        if (extras != null) _customExtras.value = extras

                        // Reminder re-arming and the backup nudge are side
                        // effects of a restore that already succeeded; their
                        // failure must not flip the reported result.
                        runCatching {
                            // No ghost alarms after restore (issue #153):
                            // cancel alarms of titles the restore removed,
                            // then run every final title through the
                            // scheduler — it cancels for disabled/muted/
                            // completed/dropped and arms the rest, so a
                            // restored reminderEnabled=false also clears
                            // any alarm the old copy had armed.
                            val finalIds = finalItems.map { it.id }.toSet()
                            previousItems.forEach { old ->
                                if (old.id !in finalIds && old.reminderEnabled) {
                                    com.seriee.app.reminder.ReminderScheduler
                                        .cancelReminder(app, old.id)
                                }
                            }
                            finalItems.forEach { item ->
                                com.seriee.app.reminder.ReminderScheduler
                                    .scheduleReminder(app, item)
                            }
                            maybeTriggerBackupReminder(
                                finalItems.size, importedDelta = imported.size
                            )
                        }

                        Result.success(
                            BackupImportResult(
                                restoredCount = imported.size,
                                // Nested season/episode entries dropped while
                                // salvaging an item are data the user lost
                                // in the restore, so report them too.
                                skippedMalformed = prepared.parsed.skippedMalformedItems +
                                    prepared.parsed.skippedMalformedSeasonEntries,
                                skippedDuplicates = prepared.parsed.skippedDuplicateItems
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
                withContext(Dispatchers.Main) { onResult(result) }
            } finally {
                backupImportInProgress = false
                backupImportJob = null
            }
        }
    }

    /**
     * Asks GitHub Releases whether a newer Seriee version exists. Automatic
     * checks run at most once a day, stay silent on failure, and do not re-offer
     * a version the user already dismissed with "Later"; manual checks always
     * run and report their outcome with a Toast.
     */
    fun checkForUpdates(context: Context, manual: Boolean) {
        if (updateCheckRunning) return
        val now = System.currentTimeMillis()
        if (!manual && now - repo.loadLastUpdateCheckAt() < 24L * 60 * 60 * 1000) return
        updateCheckRunning = true
        viewModelScope.launch {
            val latest = withContext(Dispatchers.IO) { UpdateChecker.fetchLatest() }
            updateCheckRunning = false
            // Only a successful fetch starts the 24 h quiet period: stamping
            // a failed (e.g. offline) attempt delayed the next real check by
            // a full day.
            if (latest != null) repo.saveLastUpdateCheckAt(System.currentTimeMillis())
            if (latest == null) {
                if (manual) {
                    Toast.makeText(context, context.getString(R.string.update_check_failed), Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            val newer = UpdateChecker.compareVersions(latest.version, currentVersionName) > 0
            if (newer) {
                if (manual || repo.loadSkippedUpdateVersion() != latest.version) {
                    _updateInfo.value = latest
                }
            } else if (manual) {
                Toast.makeText(context, context.getString(R.string.update_up_to_date), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Closes the update dialog and remembers the choice for automatic checks. */
    fun dismissUpdate() {
        _updateInfo.value?.let { repo.saveSkippedUpdateVersion(it.version) }
        _updateInfo.value = null
    }

    companion object {
        private const val MAX_PLAIN_BACKUP_BYTES = 64 * 1024 * 1024
    }
}

private data class PreparedBackup(
    val staged: StagedBackup,
    val parsed: ParsedBackup
)

/** A finished restore: how many items came in, plus the backup entries skipped while parsing. */
data class BackupImportResult(
    val restoredCount: Int,
    val skippedMalformed: Int,
    val skippedDuplicates: Int
) {
    val skippedTotal: Int get() = skippedMalformed + skippedDuplicates
}
