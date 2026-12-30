package com.seriee.app.feature.settings

import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.os.LocaleListCompat
import com.seriee.app.AppLockPolicy
import com.seriee.app.R
import com.seriee.app.StartTabRestorePolicy
import com.seriee.app.data.AppLanguage
import com.seriee.app.data.AppLockTimeout
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.CustomThemeExtras
import com.seriee.app.data.FabStyle
import com.seriee.app.data.LibraryViewMode
import com.seriee.app.data.MediaItem
import com.seriee.app.data.PosterLanguage
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.StartTab
import com.seriee.app.data.ThemePresetCodec
import com.seriee.app.reminder.ReminderScheduler
import com.seriee.app.reminder.StaleWatchingReminderScheduler
import com.seriee.app.tile.NextEpisodeTileService
import com.seriee.app.widget.SerieeWidgetProvider
import com.seriee.app.ui.CyberAccent
import com.seriee.app.ui.CyberColors
import com.seriee.app.ui.MetroAccent
import com.seriee.app.ui.MetroColors
import com.seriee.app.ui.NeoBrutalistColors
import com.seriee.app.ui.NeoTone
import com.seriee.app.ui.applyBackdropOrientation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings/theme preferences extracted from SerieeViewModel (tech-stack
 * Task 4): owns every persisted preference's in-memory state and setter.
 * Behavior is identical to the former ViewModel members; the ViewModel
 * delegates here and still owns library state, loading, and derived data.
 * [onThemeChanged] is the former `scheduleWidgetThemeRefresh()` hook.
 */
internal class SettingsStateHolder(
    private val repo: SerieeRepository,
    private val app: Application,
    private val scope: CoroutineScope,
    private val onThemeChanged: () -> Unit,
) {
    companion object {
        /** True while this process session is unlocked (tile L5). */
        @Volatile var sessionUnlocked: Boolean = false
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
    private val _staleWatchingReminderEnabled =
        mutableStateOf(repo.loadStaleWatchingReminderEnabled())
    val staleWatchingReminderEnabled: Boolean get() = _staleWatchingReminderEnabled.value
    private val _staleWatchingReminderDays =
        mutableStateOf(repo.loadStaleWatchingReminderDays())
    val staleWatchingReminderDays: Int get() = _staleWatchingReminderDays.value
    private val _appLockEnabled = mutableStateOf(repo.loadAppLock())
    val appLockEnabled: Boolean get() = _appLockEnabled.value

    private val _appLockTimeout = mutableStateOf(repo.loadAppLockTimeout())
    val appLockTimeout: AppLockTimeout get() = _appLockTimeout.value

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
        sessionUnlocked = value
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

    private val _libraryViewMode = mutableStateOf(repo.loadLibraryViewMode())
    val libraryViewMode: LibraryViewMode get() = _libraryViewMode.value
    /** Legacy grid/list view of [libraryViewMode] for older callers. */
    val gridView: Boolean get() = _libraryViewMode.value.isGrid
    private val _collectionView = mutableStateOf(repo.loadCollectionView())
    val collectionView: Boolean get() = _collectionView.value

    private val _startTab = mutableStateOf(repo.loadStartTab())
    val startTab: StartTab get() = _startTab.value

    private val _fabStyle = mutableStateOf(repo.loadFabStyle())
    val fabStyle: FabStyle get() = _fabStyle.value

    private val _hapticsEnabled = mutableStateOf(repo.loadHapticsEnabled())
    val hapticsEnabled: Boolean get() = _hapticsEnabled.value

    private val _reduceMotion = mutableStateOf(repo.loadReduceMotion())
    val reduceMotion: Boolean get() = _reduceMotion.value

    private val _posterAccent = mutableStateOf(repo.loadPosterAccent())
    val posterAccent: Boolean get() = _posterAccent.value

    private val _animatedPoster = mutableStateOf(repo.loadAnimatedPoster())
    val animatedPoster: Boolean get() = _animatedPoster.value

    private val _settingsTilesEnabled =
        mutableStateOf(repo.loadSettingsTilesEnabled())
    val settingsTilesEnabled: Boolean get() = _settingsTilesEnabled.value

    private val _hideTabsWhileScrolling =
        mutableStateOf(repo.loadHideTabsWhileScrolling())
    val hideTabsWhileScrolling: Boolean get() = _hideTabsWhileScrolling.value

    private val _dataSaver = mutableStateOf(repo.loadDataSaver())
    val dataSaver: Boolean get() = _dataSaver.value

    private val _comingSoonPeriodicCheck =
        mutableStateOf(repo.loadComingSoonPeriodicCheck())
    val comingSoonPeriodicCheck: Boolean get() = _comingSoonPeriodicCheck.value

    private val _updateWifiOnly = mutableStateOf(repo.loadUpdateWifiOnly())
    val updateWifiOnly: Boolean get() = _updateWifiOnly.value

    private val _updateAutoDownload = mutableStateOf(repo.loadUpdateAutoDownload())
    val updateAutoDownload: Boolean get() = _updateAutoDownload.value

    private val _chartGridColumns = mutableStateOf(repo.loadChartGridColumns())
    val chartGridColumns: Int get() = _chartGridColumns.value

    fun setChartGridColumns(value: Int) {
        // UI state must match the persisted coerced value (hunt10 L6).
        val coerced = com.seriee.app.data.chartGridColumns(value)
        _chartGridColumns.value = coerced
        repo.saveChartGridColumns(coerced)
    }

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
        _startTab.value = value
        repo.saveStartTab(value)
    }

    fun setFabStyle(value: FabStyle) {
        _fabStyle.value = value
        repo.saveFabStyle(value)
    }

    fun setHapticsEnabled(value: Boolean) {
        _hapticsEnabled.value = value
        repo.saveHapticsEnabled(value)
    }

    fun setReduceMotion(value: Boolean) {
        _reduceMotion.value = value
        repo.saveReduceMotion(value)
    }

    fun setPosterAccent(value: Boolean) {
        _posterAccent.value = value
        repo.savePosterAccent(value)
    }

    fun setAnimatedPoster(value: Boolean) {
        _animatedPoster.value = value
        repo.saveAnimatedPoster(value)
    }

    fun setSettingsTilesEnabled(value: Boolean) {
        _settingsTilesEnabled.value = value
        repo.saveSettingsTilesEnabled(value)
    }

    fun setHideTabsWhileScrolling(value: Boolean) {
        _hideTabsWhileScrolling.value = value
        repo.saveHideTabsWhileScrolling(value)
    }

    fun setDataSaver(value: Boolean) {
        _dataSaver.value = value
        repo.saveDataSaver(value)
    }

    fun setComingSoonPeriodicCheck(value: Boolean) {
        _comingSoonPeriodicCheck.value = value
        repo.saveComingSoonPeriodicCheck(value)
    }

    fun setUpdateWifiOnly(value: Boolean) {
        _updateWifiOnly.value = value
        repo.saveUpdateWifiOnly(value)
    }

    fun setUpdateAutoDownload(value: Boolean) {
        _updateAutoDownload.value = value
        repo.saveUpdateAutoDownload(value)
    }

    private val _language = mutableStateOf(repo.loadLanguage())
    val language: AppLanguage get() = _language.value

    private val _posterLanguage = mutableStateOf(repo.loadPosterLanguage())
    val posterLanguage: PosterLanguage get() = _posterLanguage.value

    fun setPosterLanguage(value: PosterLanguage) {
        _posterLanguage.value = value
        repo.savePosterLanguage(value)
    }

    private val _uiScalePercent = mutableStateOf(repo.loadUiScalePercent())
    val uiScalePercent: Int get() = _uiScalePercent.value
    /**
     * Applies a pasted theme code in ONE atomic snapshot (hunt10
     * H5). [preserveUnrelated] is the gallery path: presets carry
     * defaults for fields the gallery never shows, so Neo/Metro/
     * Cyber accents, Reduce Transparency and backdrop tuning keep
     * the user's current values instead of resetting. Sparse codes
     * otherwise leave unmentioned core fields at current values
     * (hunt9, via the decode base).
     * Returns false when the text is not a theme.
     */
    fun applyThemeCode(
        raw: String?,
        preserveUnrelated: Boolean = false,
    ): Boolean {
        val decoded = ThemePresetCodec.decode(raw) ?: return false
        val current = _customExtras.value
        val preset = if (preserveUnrelated) {
            decoded.copy(
                neoTone = _neoTone.value.name,
                metroAccent = _metroAccent.value.name,
                cyberAccent = _cyberAccent.value.name,
                reduceTransparency = _reduceTransparency.value,
                extras = decoded.extras.copy(
                    imageDim = current.imageDim,
                    imageBlur = current.imageBlur,
                    surfaceOpacity = current.surfaceOpacity,
                ),
            )
        } else {
            ThemePresetCodec.decode(raw, currentThemePreset()) ?: decoded
        }
        // A code never carries the image file, so keep the one
        // already on this device.
        val extras = preset.extras.copy(
            imagePath = current.imagePath,
            imageEnabled = current.imageEnabled
        )
        if (!repo.saveThemePresetAtomic(preset, extras)) return false
    val omdbKey: String get() = _omdbKey.value

    /** True when the encrypted secret store was unavailable and keys are
     *  kept unencrypted; the API-key settings warn about this. */
    val secretStorePlaintextFallback: Boolean
        get() = repo.secretStorePlaintextFallback()


    // F3: AniList sync token + outbound progress push.
    // Lazy (hunt10 L6): secrets load on first use, not in the
    // holder constructor blocking VM creation on Keystore/DataStore.
    private val _anilistTokenState by lazy { mutableStateOf(repo.loadAniListToken()) }
    private val _anilistToken get() = _anilistTokenState

    val anilistToken: String get() = _anilistToken.value

    fun setAniListToken(value: String) {
        _anilistToken.value = value.trim()
        repo.saveAniListToken(value.trim())
    }

    /** Fire-and-forget: push this item's progress to AniList when possible. */
    fun pushProgressToAniList(item: MediaItem) {
        val token = _anilistToken.value
        if (token.isBlank()) return
        scope.launch {
            withContext(Dispatchers.IO) {
                // pushItem owns the linkage/trust/stale-season guards.
                com.seriee.app.data.AniListSyncClient.pushItem(token, item)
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

    // Trakt/Simkl import credentials (issue #402), same secret store.
    // Lazy (hunt10 L6): secrets load on first use, not in the
    // holder constructor blocking VM creation on Keystore/DataStore.
    private val _traktClientIdState by lazy { mutableStateOf(repo.loadTraktClientId()) }
    private val _traktClientId get() = _traktClientIdState

    val traktClientId: String get() = _traktClientId.value

    fun setTraktClientId(value: String) {
        _traktClientId.value = value.trim()
        repo.saveTraktClientId(value.trim())
    }

    // Lazy (hunt10 L6): secrets load on first use, not in the
    // holder constructor blocking VM creation on Keystore/DataStore.
    private val _simklClientIdState by lazy { mutableStateOf(repo.loadSimklClientId()) }
    private val _simklClientId get() = _simklClientIdState

    val simklClientId: String get() = _simklClientId.value

    fun setSimklClientId(value: String) {
        _simklClientId.value = value.trim()
        repo.saveSimklClientId(value.trim())
    }

    // Lazy (hunt10 L6): secrets load on first use, not in the
    // holder constructor blocking VM creation on Keystore/DataStore.
    private val _simklTokenState by lazy { mutableStateOf(repo.loadSimklToken()) }
    private val _simklToken get() = _simklTokenState

    val simklToken: String get() = _simklToken.value

    fun setSimklToken(value: String) {
        _simklToken.value = value.trim()
        repo.saveSimklToken(value.trim())
    }

    init {
        // Secrets off the main thread (a11y/perf H1): SecretStore does a
        // Keystore lookup + blocking DataStore read + decrypt; paying it
        // in the holder constructor stalled cold start before first frame.
        scope.launch(Dispatchers.IO) {
            val tmdb = repo.loadTmdbKey(); val omdb = repo.loadOmdbKey()
            val anilist = repo.loadAniListToken(); val trakt = repo.loadTraktClientId()
            val simklId = repo.loadSimklClientId(); val simkl = repo.loadSimklToken()
            withContext(Dispatchers.Main) {
                if (_tmdbKey.value.isEmpty()) _tmdbKey.value = tmdb
                if (_omdbKey.value.isEmpty()) _omdbKey.value = omdb
                if (_anilistToken.value.isEmpty()) _anilistToken.value = anilist
                if (_traktClientId.value.isEmpty()) _traktClientId.value = trakt
                if (_simklClientId.value.isEmpty()) _simklClientId.value = simklId
                if (_simklToken.value.isEmpty()) _simklToken.value = simkl
            }
        }
    }

    fun setThemeMode(value: AppThemeMode) {
        _themeMode.value = value
        repo.saveTheme(_themeMode.value, _themeStyle.value)
        onThemeChanged()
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
        _posterAccent.value = repo.loadPosterAccent()
        _animatedPoster.value = repo.loadAnimatedPoster()
        _hideTabsWhileScrolling.value = repo.loadHideTabsWhileScrolling()
        _uiScalePercent.value = repo.loadUiScalePercent()
        com.seriee.app.ui.MetroColors.setPosterOverride(null)
        com.seriee.app.ui.CyberColors.setPosterOverride(null)
        _batterySaverAmoled.value = repo.loadBatterySaverAmoled()
        onThemeChanged()
        com.seriee.app.debug.AppLogger.dismissPendingCrash()
        val ctx = app
        Toast.makeText(ctx, ctx.getString(R.string.crash_theme_reset_done), Toast.LENGTH_SHORT).show()
    }

    fun setThemeStyle(value: AppThemeStyle) {
        _themeStyle.value = value
        repo.saveTheme(_themeMode.value, _themeStyle.value)
        onThemeChanged()
    }

    fun setMetroAccent(value: MetroAccent) {
        _metroAccent.value = value
        MetroColors.setAccent(value)
        repo.saveMetroAccent(value.name)
        onThemeChanged()
    }

    fun setCyberAccent(value: CyberAccent) {
        _cyberAccent.value = value
        CyberColors.setAccent(value)
        repo.saveCyberAccent(value.name)
        onThemeChanged()
    }

    fun setNeoTone(value: NeoTone) {
        _neoTone.value = value
        NeoBrutalistColors.setTone(value)
        repo.saveNeoTone(value.name)
        onThemeChanged()
    }

    fun setCustomAccent(value: Color) {
        _customAccent.value = value
        repo.saveCustomAccent(value.toArgb())
        ensureCustomStyle()
        onThemeChanged()
    }

    fun setCustomBackground(start: Color, end: Color) {
        _customBackgroundStart.value = start
        _customBackgroundEnd.value = end
        repo.saveCustomBackground(start.toArgb(), end.toArgb())
        ensureCustomStyle()
        onThemeChanged()
    }

    fun setCustomGradient(value: Boolean) {
        _customGradient.value = value
        repo.saveCustomGradient(value)
        ensureCustomStyle()
        onThemeChanged()
    }

    /** Glass and high contrast are two different surface treatments. */
    fun setCustomGlass(value: Boolean) {
        _customGlass.value = value
        if (value) _customHighContrast.value = false
        repo.saveCustomGlassContrast(value, _customHighContrast.value)
        ensureCustomStyle()
        onThemeChanged()
    }

    /** Neo-Brutalist treatment; mutually exclusive with glass surfaces. */
    fun setCustomHighContrast(value: Boolean) {
        _customHighContrast.value = value
        if (value) _customGlass.value = false
        repo.saveCustomGlassContrast(_customGlass.value, value)
        ensureCustomStyle()
        onThemeChanged()
    }

    /** Updates the fine-grained overrides (per-token colours, image tuning). */
    fun updateCustomExtras(
        switchToCustom: Boolean = true,
        transform: (CustomThemeExtras) -> CustomThemeExtras
    ) {
        val next = transform(_customExtras.value)
        _customExtras.value = next
        repo.saveCustomExtras(next)
        // Background-photo edits apply to every theme, so they must not
        // drag the user onto the Custom style; colour overrides do.
        if (switchToCustom) ensureCustomStyle()
        onThemeChanged()
    }

    /**
     * Copies the picked image into app storage (downscaled to the screen) so the
     * background keeps working after the original is moved or deleted.
     */
    // Backdrop import generation (#329): each pick/remove bumps the counter
    // and cancels the previous job, so a slower earlier import finishing
    // late is discarded (its file deleted) instead of overwriting the newer
    // pick or resurrecting a just-removed image.
    private var backgroundImportGeneration = 0
    private var backgroundImportJob: Job? = null

    /**
     * True while a picked background image is being decoded/re-encoded
     * (issue #536), so Settings and Theme Studio can show a spinner and
     * disable the pick chip instead of looking idle for seconds. Remove
     * stays available and cancels the import.
     */
    private val _backgroundImporting = mutableStateOf(false)
    val backgroundImporting: Boolean get() = _backgroundImporting.value

    fun setCustomBackgroundImage(context: Context, uri: Uri) {
        val app = app
        val generation = ++backgroundImportGeneration
        backgroundImportJob?.cancel()
        _backgroundImporting.value = true
        backgroundImportJob = scope.launch {
            // NonCancellable: cancelling this job (newer pick / remove) must
            // not strand the half-imported file; the generation check below
            // decides whether the result is applied or deleted.
            val saved = withContext(NonCancellable + Dispatchers.IO) {
                runCatching { importBackgroundImage(app, uri) }.getOrNull()
            }
            // Only the current generation clears the busy flag: a
            // superseded import finishing late must not hide the spinner
            // of the newer pick that replaced it.
            if (generation == backgroundImportGeneration) {
                _backgroundImporting.value = false
            }
            if (generation != backgroundImportGeneration) {
                // Superseded by a newer pick or a remove while importing.
                if (saved != null) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        java.io.File(saved).delete()
                    }
                }
                return@launch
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
            val next = _customExtras.value.copy(
                imagePath = saved, imageEnabled = true
            )
            _customExtras.value = next
            // Delete the old file only after the extras change is
            // durable (hunt10 L6).
            val committed = withContext(Dispatchers.IO) {
                repo.saveCustomExtrasCommit(next)
            }
            onThemeChanged()
            if (committed && old != null && old != saved) {
                withContext(Dispatchers.IO) { deleteBackdropFile(app, old) }
            }
        }
    }

    fun removeCustomBackgroundImage() {
        // Cancel/invalidate any in-flight import so it cannot undo the remove.
        backgroundImportGeneration++
        backgroundImportJob?.cancel()
        backgroundImportJob = null
        _backgroundImporting.value = false
        val old = _customExtras.value.imagePath
        val next = _customExtras.value.copy(
            imagePath = null, imageEnabled = false
        )
        _customExtras.value = next
        onThemeChanged()
        scope.launch(Dispatchers.IO) {
            if (repo.saveCustomExtrasCommit(next) && old != null) {
                deleteBackdropFile(app, old)
            }
        }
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

    /**
     * Deletes a replaced/removed backdrop only when it really is one of
     * ours (#337): the stored path comes from settings that a restore
     * or Auto Backup could have planted, so anything outside
     * `files/theme` is left alone.
     */
    private fun deleteBackdropFile(app: Application, path: String) {
        runCatching {
            val themeDir = java.io.File(app.filesDir, "theme").canonicalFile
            val target = java.io.File(path).canonicalFile
            if (target.parentFile == themeDir) target.delete()
        }
    }

    private fun importBackgroundImage(app: Application, uri: Uri): String {
        val resolver = app.contentResolver
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("decode failed")
        // Read EXIF orientation from the source stream now: re-encoding
        // strips the tag, so a portrait camera photo stored landscape
        // would otherwise be baked in sideways.
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                android.media.ExifInterface(stream).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: android.media.ExifInterface.ORIENTATION_NORMAL
        val metrics = app.resources.displayMetrics
        val target = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1080)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, opts)
        } ?: error("decode failed")
        val bitmap = applyBackdropOrientation(decoded, orientation)
        if (bitmap !== decoded) decoded.recycle()
        // Transparent PNG/WebP picks keep their alpha as PNG (the palette
        // background shows through) instead of flattening onto black in
        // JPEG; opaque photos stay compact JPEG.
        val transparent = bitmap.hasAlpha() && hasTransparentPixel(bitmap)
        val dir = java.io.File(app.filesDir, "theme").apply { mkdirs() }
        // UUID name: same-millisecond imports cannot collide.
        val file = java.io.File(
            dir,
            "background-${java.util.UUID.randomUUID()}." +
                if (transparent) "png" else "jpg"
        )
        val compressed = file.outputStream().use { out ->
            if (transparent) {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            } else {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
            }
        }
        if (!compressed || file.length() == 0L) {
            file.delete()
            bitmap.recycle()
            error("compress failed")
        }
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
        onThemeChanged()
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

    fun setStaleWatchingReminderEnabled(value: Boolean) {
        _staleWatchingReminderEnabled.value = value
        repo.saveStaleWatchingReminderEnabled(value)
    }

    fun setStaleWatchingReminderDays(days: Int) {
        val coerced = days.coerceIn(1, 90)
        _staleWatchingReminderDays.value = coerced
        repo.saveStaleWatchingReminderDays(coerced)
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
        if (value) {
            // The user is right here, inside the unlocked app, turning the
            // lock on: count this session as unlocked (and drop any stale
            // background stamp) instead of instantly engaging the gate,
            // which also disposed the settings menu before the timeout
            // row under the toggle could be reached. The lock then applies
            // from the next backgrounding / cold start as configured.
            _appUnlocked.value = true
            sessionUnlocked = true
            backgroundedAt = 0L
        }
        _appLockEnabled.value = value
        repo.saveAppLock(value)
        if (value) {
            // Notifications posted while the lock was off carry titles and
            // sit outside the gate; cancel the reminder ones now instead
            // of leaving them readable in the shade / on the lockscreen
            // until they are tapped or dismissed. New posts while locked
            // are already generic (issue #178).
            redactPostedReminderNotifications()
        }
        // The Quick Settings tile also lives outside the lock: refresh it
        // right away so enabling blanks its title subtitle (and disabling
        // restores it) instead of waiting for the next listening cycle.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                TileService.requestListeningState(
                    app,
                    ComponentName(app, NextEpisodeTileService::class.java)
                )
            }
        }
        // Widgets live outside the lock, so refresh them right away:
        // turning the lock on blanks their content (issue #102) instead of
        // waiting for the next data change or daily cycle, and turning it
        // off restores it.
        val app = app
        if (value) {
            // Blank synchronously-ish (hunt10 H3): run the render on IO
            // but block this toggle until it lands, so a kill right
            // after cannot leave titles on the home screen.
            runCatching {
                kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                    val done = java.util.concurrent.CountDownLatch(1)
                    SerieeWidgetProvider.notifyChanged(app) { done.countDown() }
                    done.await(5, java.util.concurrent.TimeUnit.SECONDS)
                }
            }
        } else {
            scope.launch(Dispatchers.IO) { SerieeWidgetProvider.notifyChanged(app) }
        }
    }

    /** Cancels already-posted reminder notifications (see [setAppLockEnabled]). */
    private fun redactPostedReminderNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        runCatching {
            val manager = app.getSystemService(NotificationManager::class.java) ?: return
            val reminderChannels = setOf(
                ReminderScheduler.CHANNEL_ID,
                StaleWatchingReminderScheduler.CHANNEL_ID
            )
            val posted = manager.activeNotifications
            // Channel ids exist from API 26; before that every active
            // notification of ours is a reminder one.
            val reminders = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                posted.filter { it.notification.channelId in reminderChannels }
            } else {
                posted.toList()
            }
            reminders.forEach { manager.cancel(it.tag, it.id) }
        }
    }

    fun setAppLockTimeout(value: AppLockTimeout) {
        _appLockTimeout.value = value
        repo.saveAppLockTimeout(value)
    }


    fun setExperimental120Hz(value: Boolean) {
        _experimental120Hz.value = value
        repo.saveExperimental120Hz(value)
    }

    /** Current theme as a preset (also the sparse-code base). */
    private fun currentThemePreset(): com.seriee.app.data.ThemePreset =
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
            extras = _customExtras.value.copy(imagePath = null, imageEnabled = false),
            posterAccent = _posterAccent.value,
            animatedPoster = _animatedPoster.value,
            dataSaver = _dataSaver.value,
            uiScalePercent = _uiScalePercent.value,
            reduceMotion = _reduceMotion.value
        )

    /** Portable text snapshot of the current theme, shared through the clipboard. */
    fun themeCode(): String = ThemePresetCodec.encode(
        currentThemePreset().copy(
            extras = _customExtras.value.copy(imagePath = null, imageEnabled = false)
        )
    )

    /**
     * Applies a pasted theme code in ONE atomic snapshot (hunt10
     * H5). [preserveUnrelated] is the gallery path: presets carry
     * defaults for fields the gallery never shows, so Neo/Metro/
     * Cyber accents, Reduce Transparency and backdrop tuning keep
     * the user's current values instead of resetting.
     * Returns false when the text is not a theme.
     */
    fun applyThemeCode(
        raw: String?,
        preserveUnrelated: Boolean = false,
    ): Boolean {
        val decoded = ThemePresetCodec.decode(raw) ?: return false
        val current = _customExtras.value
        val preset = if (preserveUnrelated) {
            decoded.copy(
                neoTone = _neoTone.value.name,
                metroAccent = _metroAccent.value.name,
                cyberAccent = _cyberAccent.value.name,
                reduceTransparency = _reduceTransparency.value,
                extras = decoded.extras.copy(
                    imageDim = current.imageDim,
                    imageBlur = current.imageBlur,
                    surfaceOpacity = current.surfaceOpacity,
                ),
            )
        } else {
            decoded
        }
        // A code never carries the image file, so keep the one
        // already on this device.
        val extras = preset.extras.copy(
            imagePath = current.imagePath,
            imageEnabled = current.imageEnabled
        )
        if (!repo.saveThemePresetAtomic(preset, extras)) return false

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
        }
        MetroAccent.fromName(preset.metroAccent).let { accent ->
            _metroAccent.value = accent
            MetroColors.setAccent(accent)
        }
        CyberAccent.fromName(preset.cyberAccent).let { accent ->
            _cyberAccent.value = accent
            CyberColors.setAccent(accent)
        }
        _customExtras.value = extras
        preset.posterAccent?.let { _posterAccent.value = it }
        preset.animatedPoster?.let { _animatedPoster.value = it }
        preset.dataSaver?.let { _dataSaver.value = it }
        preset.uiScalePercent?.let {
            _uiScalePercent.value = it.coerceIn(85, 125)
        }
        preset.reduceMotion?.let { _reduceMotion.value = it }
        onThemeChanged()
        return true
    }

    /**
     * Restore-only extras swap (backup restore). Persists as well as
     * assigning (issue #293): restore applies the bundled theme code first,
     * which persists preset extras merged with the pre-restore image path,
     * so an assignment-only swap here left storage holding the wrong
     * extras and the restored backdrop vanished on restart.
     */
    internal fun applyRestoredCustomExtras(extras: CustomThemeExtras) {
        _customExtras.value = extras
        repo.saveCustomExtras(extras)
    }

    fun setLibraryViewMode(mode: LibraryViewMode) {
        _libraryViewMode.value = mode
        repo.saveLibraryViewMode(mode)
    }

    fun setGridView(value: Boolean) {
        setLibraryViewMode(if (value) LibraryViewMode.Grid3 else LibraryViewMode.List)
    }

    fun setCollectionView(value: Boolean) {
        _collectionView.value = value
        repo.saveCollectionView(value)
    }

    fun setUiScalePercent(value: Int) {
        val coerced = value.coerceIn(85, 125)
        _uiScalePercent.value = coerced
        repo.saveUiScalePercent(coerced)
    }

    fun setLanguage(value: AppLanguage) {
        val unchanged = _language.value == value
        _language.value = value
        repo.saveLanguage(value)
        if (unchanged) return
        val locales = if (value.tag.isBlank()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(value.tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }
}

/** True when any pixel of [bitmap] is not fully opaque. */
internal fun hasTransparentPixel(bitmap: android.graphics.Bitmap): Boolean {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return hasTransparentPixel(pixels)
}

/** Pure seam for [hasTransparentPixel] over packed ARGB pixels. */
internal fun hasTransparentPixel(pixels: IntArray): Boolean =
    pixels.any { (it ushr 24) != 0xFF }
