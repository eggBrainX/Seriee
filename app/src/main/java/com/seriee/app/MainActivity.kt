package com.seriee.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.ShareQuickAdd
import com.seriee.app.data.MediaType
import com.seriee.app.data.ShareQuickAddRequest
import com.seriee.app.data.safeGetString
import com.seriee.app.ui.CustomThemeColors
import com.seriee.app.ui.LocalReduceMotion
import com.seriee.app.ui.motionSpec
import com.seriee.app.ui.SerieeApp
import com.seriee.app.ui.UiScaleDensity
import com.seriee.app.ui.effectiveThemeStyle
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import android.os.PowerManager
import android.content.Context
import androidx.compose.runtime.SideEffect
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.ui.SerieeSplash
import com.seriee.app.ui.StartupLoadError
import com.seriee.app.ui.SerieeTheme
import com.seriee.app.ui.applyPreferredRefreshRate
import com.seriee.app.ui.WelcomeScreen
import com.seriee.app.ui.lens.LensSelfTest
import com.seriee.app.ui.lens.LocalLensBackdrop
import com.seriee.app.ui.lens.rememberLensBackdrop
import com.seriee.app.ui.resolvePalette
import kotlinx.coroutines.delay

internal fun systemReduceMotion(context: Context): Boolean {
    val scale = runCatching {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        )
    }.getOrDefault(1f)
    return scale == 0f ||
        !android.animation.ValueAnimator.areAnimatorsEnabled()
}

class MainActivity : AppCompatActivity() {

    /** Item the widget asked us to open, consumed once by [SerieeApp]. */
    private val pendingWidgetItem = mutableStateOf<String?>(null)

    /** Destination a Quick Actions widget asked us to open, consumed once by [SerieeApp]. */
    private val pendingWidgetDest = mutableStateOf<String?>(null)

    /** Title link shared to Seriee (issue #404), consumed once by [SerieeApp]. */
    private val pendingQuickAdd = mutableStateOf<ShareQuickAddRequest?>(null)

    /** Images shared for poster OCR, consumed once by [SerieeApp]. */
    private val pendingOcrImages = mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        val savedTag = com.seriee.app.data.SettingsStore.get(this).prefs.safeGetString("seriee_lang", "") ?: ""
        val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (savedTag.isNotBlank() && currentTags != savedTag) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(savedTag))
        }
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            // Fresh launch: read the launch intent once. A later
            // recreation (rotation, fold, locale) must not replay the
            // widget/share request and reopen the detail or add form
            // (#462), so recreation restores the still-pending values
            // from saved state instead (see onSaveInstanceState) and
            // never re-reads the intent.
            pendingWidgetItem.value = widgetItemFrom(intent)
            pendingWidgetDest.value = widgetDestFrom(intent)
            pendingQuickAdd.value = quickAddFrom(intent)
            pendingOcrImages.value = ocrImagesFrom(intent)
        } else {
            pendingWidgetItem.value = savedInstanceState.getString(STATE_PENDING_WIDGET_ITEM)
            pendingWidgetDest.value = savedInstanceState.getString(STATE_PENDING_WIDGET_DEST)
            pendingQuickAdd.value = savedInstanceState
                .getStringArray(STATE_PENDING_QUICK_ADD)
                ?.takeIf { it.size == 5 }
                ?.let { fields ->
                    ShareQuickAddRequest(
                        source = fields[0],
                        sourceId = fields[1],
                        titleHint = fields[2].take(200),
                        typeHint = fields[3].takeIf { it.isNotEmpty() }
                            ?.let { runCatching { MediaType.valueOf(it) }.getOrNull() },
                        url = fields[4],
                    )
                }
            pendingOcrImages.value = savedInstanceState
                .getStringArray(STATE_PENDING_OCR_IMAGES)
                ?.map { Uri.parse(it) } ?: emptyList()
        }
        // Launcher shortcuts carry the launch token, so they are
        // (re)published from here where the token is available (#420).
        runCatching { com.seriee.app.shortcut.AppShortcuts.publish(this) }
        runCatching { applyWindowBackground() }
        enableEdgeToEdge()
        runCatching { applyPreferredRefreshRate(enabled = SerieeRepository.shared(this).loadExperimental120Hz()) }
        setContent {
            val vm: SerieeViewModel = viewModel()

            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { _ -> }

            // The notification permission is asked later, once the user is
            // actually in the app — see the effect next to splashDone below.
            // (Asking here fired the system dialog over the splash screen,
            // because showWelcome is already false before the data load —
            // and the welcome flow — has finished.)

            LaunchedEffect(vm.experimental120Hz) {
                runCatching { this@MainActivity.applyPreferredRefreshRate(enabled = vm.experimental120Hz) }
            }

            // Immersive mode (user settings): hide the status bar (on by
            // default) and optionally the navigation bar while Seriee is
            // open; a swipe from the screen edge brings a hidden bar back
            // temporarily. The layout reads the system-bar insets, so the
            // floating chrome moves to fill the space on its own.
            LaunchedEffect(vm.hideStatusBar, vm.hideNavigationBar) {
                val controller = WindowInsetsControllerCompat(
                    this@MainActivity.window,
                    this@MainActivity.window.decorView
                )
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (vm.hideStatusBar) {
                    controller.hide(WindowInsetsCompat.Type.statusBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.statusBars())
                }
                if (vm.hideNavigationBar) {
                    controller.hide(WindowInsetsCompat.Type.navigationBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.navigationBars())
                }
            }

            // Keep screen on (user setting, off by default): hold
            // FLAG_KEEP_SCREEN_ON while the switch is on.
            LaunchedEffect(vm.keepScreenOn) {
                if (vm.keepScreenOn) {
                    this@MainActivity.window.addFlags(
                        android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    )
                } else {
                    this@MainActivity.window.clearFlags(
                        android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    )
                }
            }

            // App lock privacy: while the biometric app lock is on, hold
            // FLAG_SECURE so the recents thumbnail is blanked and
            // screenshots / screen recording are blocked — the lock gate
            // is only an in-window overlay, and without this flag the
            // snapshot Android captures for recents still shows the
            // library. The flag follows the lock switch itself (no
            // separate setting) and updates live when it is toggled.
            LaunchedEffect(vm.appLockEnabled) {
                if (vm.appLockEnabled) {
                    this@MainActivity.window.addFlags(
                        android.view.WindowManager.LayoutParams.FLAG_SECURE
                    )
                } else {
                    this@MainActivity.window.clearFlags(
                        android.view.WindowManager.LayoutParams.FLAG_SECURE
                    )
                }
            }

            SerieeTheme(
                mode = vm.themeMode,
                style = vm.themeStyle,
                customAccent = vm.customAccent,
                customBackgroundStart = vm.customBackgroundStart,
                customBackgroundEnd = vm.customBackgroundEnd,
                customGradient = vm.customGradient,
                customGlass = vm.customGlass,
                customHighContrast = vm.customHighContrast,
                customExtras = vm.customExtras,
                reduceTransparency = vm.reduceTransparency,
                reduceMotion = vm.reduceMotion || systemReduceMotion(this@MainActivity),
                dataSaver = vm.dataSaver,
                batterySaverAmoled = vm.batterySaverAmoled,
                posterAccent = vm.posterAccentColor,
                // No snapshot cross-fade before the library loads or while
                // the app lock gate is up: a frozen frame must never show
                // library content above the gate.
                themeTransitionEnabled = vm.isLoaded &&
                    !(vm.appLockEnabled && !vm.appUnlocked)
            ) {
                // One lens backdrop for the whole window: SerieeBackground
                // records into it and Liquid-style surfaces refract it.
                // The backdrop is only provided once the GPU has passed the
                // lens self-test for this app version: some old GPUs return
                // a black backdrop texture, and without a backdrop every
                // glass surface falls back to the classic translucent
                // rendering instead of turning black.
                val lensBackdrop = rememberLensBackdrop()
                val appVersion = remember {
                    runCatching {
                        val info = packageManager.getPackageInfo(packageName, 0)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            info.longVersionCode.toInt()
                        } else {
                            @Suppress("DEPRECATION") info.versionCode
                        }
                    }.getOrDefault(0)
                }
                // Keyed by app version AND OS build fingerprint: a ROM or
                // GPU-driver update changes the fingerprint, so a verdict
                // cached under the old system is re-tested instead of
                // trusted until the next app update.
                val lensProbeKey = remember(appVersion) {
                    "$appVersion|${Build.FINGERPRINT.orEmpty()}"
                }
                val lensTested = vm.lensProbeKey == lensProbeKey
                val lensAllowed = lensTested && vm.lensProbeVerdict == 1
                // Display size (user setting): scale the density for the
                // whole composition, so every dp/sp in the app — icons,
                // buttons, cards, text — grows or shrinks by the chosen
                // percentage in one place. Window insets convert through
                // the same density, so their physical size is unchanged.
                // Because this wraps the whole UI, the theme settings
                // slider previews the change live while it is dragged.
                val baseDensity = LocalDensity.current
                val uiDensity = remember(baseDensity, vm.uiScalePercent) {
                    Density(
                        density = baseDensity.density * vm.uiScalePercent / 100f,
                        fontScale = baseDensity.fontScale
                    )
                }
                // Haptics setting: when off, every LocalHapticFeedback
                // consumer in the app gets a no-op in one place.
                val realHaptic = LocalHapticFeedback.current
                val gatedHaptic = remember(realHaptic, vm.hapticsEnabled) {
                    if (vm.hapticsEnabled) {
                        realHaptic
                    } else {
                        object : HapticFeedback {
                            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
                        }
                    }
                }
                // Publish for dialog/sheet windows, whose own density
                // would otherwise ignore the display-size setting (hunt5).
                SideEffect { UiScaleDensity.current = uiDensity }
                CompositionLocalProvider(
                    LocalLensBackdrop provides if (lensAllowed) lensBackdrop else null,
                    LocalDensity provides uiDensity,
                    LocalHapticFeedback provides gatedHaptic,
                    LocalReduceMotion provides (vm.reduceMotion || systemReduceMotion(this@MainActivity))
                ) {
                    var splashDone by rememberSaveable { mutableStateOf(false) }
                        // Startup failure ends the splash (hunt8 D10):
                        // a successful Retry must not replay the full
                        // splash minimum + letter animation.
                        LaunchedEffect(vm.startupLoadFailed) {
                            if (vm.startupLoadFailed) splashDone = true
                        }
                    // Ask only once, ever: the asked flag is persisted, so a
                    // denial is not re-asked on the next cold start (the
                    // per-task rememberSaveable alone re-asked every launch
                    // until Android stopped showing the dialog). Seeded from
                    // the persisted value; rotation keeps the same state.
                    var notificationAsked by rememberSaveable {
                        mutableStateOf(vm.notificationPermissionAsked)
                    }
                    // Ask for the notification permission only once the user
                    // is actually in the app: splash finished, data loaded and
                    // the welcome/changelog flows done — never over a modal.
                    // The short delay lets the splash fade-out land first.
                    LaunchedEffect(
                        splashDone,
                        vm.isLoaded,
                        vm.showWelcome,
                        vm.showChangelog,
                        vm.appLockEnabled,
                        vm.appUnlocked,
                        notificationAsked
                    ) {
                        // Never over the lock gate either (#345): the
                        // effect re-runs when the user unlocks.
                        if (notificationAsked || !splashDone || !vm.isLoaded ||
                            vm.showWelcome || vm.showChangelog ||
                            (vm.appLockEnabled && !vm.appUnlocked)
                        ) {
                            return@LaunchedEffect
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            delay(400)
                            // Recheck after the delay: a modal or the
                            // lock gate may have appeared meanwhile.
                            if (vm.showWelcome || vm.showChangelog ||
                                (vm.appLockEnabled && !vm.appUnlocked)
                            ) {
                                return@LaunchedEffect
                            }
                            notificationAsked = true
                            vm.markNotificationPermissionAsked()
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    Box(Modifier.fillMaxSize()) {
                        // The self-test scene renders underneath everything
                        // (splash / first screen covers it) and removes
                        // itself once the verdict is stored.
                        if (!lensTested && vm.themeStyle == AppThemeStyle.Liquid) {
                            LensSelfTest { pass -> vm.setLensProbe(pass, lensProbeKey) }
                        }
                        Box(
                            Modifier.fillMaxSize()
                                .then(
                                    if (!splashDone || !vm.isLoaded) {
                                        Modifier.clearAndSetSemantics { }
                                    } else Modifier
                                )
                        ) {
                        Crossfade(targetState = vm.showWelcome, animationSpec = motionSpec(tween(300)), label = "welcome") { welcome ->
                            if (!vm.isLoaded) {
                                // Library is still being read off the main thread;
                                // the splash covers this (usually a few ms).
                                Box(Modifier.fillMaxSize())
                            } else if (welcome) {
                                WelcomeScreen(onFinish = vm::finishWelcome)
                            } else {
                                SerieeApp(
                                    vm = vm,
                                    openItemId = pendingWidgetItem.value,
                                    onOpenItemHandled = { pendingWidgetItem.value = null },
                                    widgetDest = pendingWidgetDest.value,
                                    onWidgetDestHandled = { pendingWidgetDest.value = null },
                                    quickAdd = pendingQuickAdd.value,
                                    onQuickAddHandled = { pendingQuickAdd.value = null },
                                    ocrImages = pendingOcrImages.value,
                                    onOcrImagesHandled = { pendingOcrImages.value = emptyList() },
                                    // The lock gate must not auto-prompt over
                                    // the splash (still up while loading).
                                    lockAutoPromptReady = splashDone && vm.isLoaded,
                                )
                            }
                        }
                        }
                        AnimatedVisibility(
                            // Never reveal the UI before the data is in.
                            // A failed startup load swaps the splash for
                            // the error/retry state below instead of
                            // holding the splash forever.
                            visible = !vm.startupLoadFailed &&
                                (!splashDone || !vm.isLoaded),
                            enter = EnterTransition.None,
                            exit = fadeOut(motionSpec(tween(240)))
                        ) {
                            SerieeSplash(
                                onFinished = { splashDone = true },
                                dataLoaded = vm.isLoaded
                            )
                        }
                        if (vm.startupLoadFailed && !vm.isLoaded) {
                            StartupLoadError(onRetry = vm::retryStartupLoad)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A new intent without widget extras must not clear an already-pending
        // widget destination/item before SerieeApp has consumed it; only set
        // values that are actually present (consumption clears them).
        widgetItemFrom(intent)?.let { pendingWidgetItem.value = it }
        widgetDestFrom(intent)?.let { pendingWidgetDest.value = it }
        quickAddFrom(intent)?.let { pendingQuickAdd.value = it }
        ocrImagesFrom(intent).takeIf { it.isNotEmpty() }
            ?.let { pendingOcrImages.value = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Only still-unconsumed launch requests survive recreation;
        // consumed ones are null here and stay consumed (#462).
        outState.putString(STATE_PENDING_WIDGET_ITEM, pendingWidgetItem.value)
        outState.putString(STATE_PENDING_WIDGET_DEST, pendingWidgetDest.value)
        if (pendingOcrImages.value.isNotEmpty()) {
            outState.putStringArray(
                STATE_PENDING_OCR_IMAGES,
                pendingOcrImages.value.map { it.toString() }.toTypedArray()
            )
        }
        pendingQuickAdd.value?.let { request ->
            outState.putStringArray(
                STATE_PENDING_QUICK_ADD,
                arrayOf(
                    request.source,
                    request.sourceId,
                    request.titleHint,
                    request.typeHint?.name ?: "",
                    request.url,
                )
            )
        }
    }

    /**
     * True only for intents our own widget PendingIntents created
     * (#336): MainActivity is exported, so any app could otherwise
     * spoof `seriee://item/<id>` / `widget_dest` navigation. Widget
     * intents carry the per-install launch token; everything else is
     * treated as a plain app open.
     */
    private fun isTrustedWidgetIntent(intent: Intent?): Boolean =
        SerieeRepository.shared(this)
            .isWidgetLaunchToken(intent?.getStringExtra(EXTRA_LAUNCH_TOKEN))

    /**
     * Reads the title a tap asked to open: a trusted `seriee://item/<id>`
     * widget deep link, or the `open_media_id` extra a reminder
     * notification carries (issue #286 — the extra was written by both
     * notification paths but never read, so taps only opened the app).
     * Both require the per-install launch token: MainActivity is exported,
     * so an unauthenticated extra from any other app is ignored (treated
     * as a plain app open) exactly like a spoofed widget link.
     */
    private fun widgetItemFrom(intent: Intent?): String? {
        if (!isTrustedWidgetIntent(intent)) return null
        val data = intent?.data
        if (data != null && data.scheme == "seriee" && data.host == "item") {
            data.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return intent?.getStringExtra(EXTRA_OPEN_MEDIA_ID)?.takeIf { it.isNotBlank() }
    }

    /**
     * Reads a quick-add request from a share intent (ACTION_SEND
     * text/plain) or a `seriee://quick-add?url=…` deep link (issue
     * #404). The payload is untrusted — any app can send it — so it is
     * only parsed into a metadata hint for the add form. It can never
     * navigate to an existing title or bypass the app lock: SerieeApp
     * defers it until unlocked, exactly like widget destinations.
     */
    private fun quickAddFrom(intent: Intent?): ShareQuickAddRequest? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val type = intent.type
                if (type != null && !type.startsWith("text/")) return null
                val clipText = intent.clipData?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(this)?.toString()
                ShareQuickAdd.parse(
                    (intent.getStringExtra(Intent.EXTRA_TEXT) ?: clipText)?.take(10_000),
                    intent.getStringExtra(Intent.EXTRA_SUBJECT)?.take(200),
                )
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return null
                if (data.scheme != "seriee" || data.host != "quick-add") return null
                // Exact path only (a11y L8): /anything must not trigger.
                if (!data.path.isNullOrEmpty() && data.path != "/") return null
                val url = data.getQueryParameter("url")?.take(2_000) ?: return null
                ShareQuickAdd.parse(url, data.getQueryParameter("title")?.take(200))
            }
            else -> null
        }
    }

    /**
     * Reads images shared for poster OCR (ACTION_SEND /
     * ACTION_SEND_MULTIPLE with an image type). Untrusted like the text share:
     * the URIs are only decoded bounds-sampled and OCR'd on-device
     * after unlock; a batch is capped so a hostile share cannot
     * queue unbounded work.
     */
    private fun ocrImagesFrom(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val type = intent.type
        if (type != null && !type.startsWith("image/") &&
            type != "application/octet-stream"
        ) return emptyList()
        val clipUris = intent.clipData?.let { clip ->
            (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        }.orEmpty()
        return when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            ).ifEmpty { clipUris.take(1) }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                @Suppress("DEPRECATION")
                val shared = intent
                    .getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                    ?.filterNotNull() ?: emptyList()
                if (shared.size > 30) {
                    // Never drop shared images silently (hunt9 M3).
                    android.widget.Toast.makeText(
                        this,
                        getString(
                            R.string.screenshot_import_dropped,
                            shared.size - 30,
                        ),
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
                shared.take(30).ifEmpty { clipUris.take(30) }
            }
            else -> emptyList()
        }
    }

    /** Reads a Quick Actions destination, allowlisted, from a trusted widget intent. */
    private fun widgetDestFrom(intent: Intent?): String? {
        if (!isTrustedWidgetIntent(intent)) return null
        return intent?.getStringExtra(EXTRA_WIDGET_DEST)
            ?.takeIf { it in WIDGET_DESTINATIONS }
            ?.also { com.seriee.app.shortcut.AppShortcuts.reportUsed(this, it) }
    }

    override fun onResume() {
        super.onResume()
        // The widget writes straight to storage, so re-read it on return.
        val vm = runCatching { ViewModelProvider(this)[SerieeViewModel::class.java] }.getOrNull()
        runCatching { vm?.refreshFromStorage() }
        runCatching { applyPreferredRefreshRate(enabled = vm?.experimental120Hz ?: SerieeRepository.shared(this).loadExperimental120Hz()) }
    }

    override fun onStop() {
        super.onStop()
        // Queued background writes are handed to storage before we can be killed.
        runCatching { ViewModelProvider(this)[SerieeViewModel::class.java].flushPendingWrites() }
    }

    /**
     * Paints the persisted background before the first Compose frame so light
     * themes no longer flash the dark window colour from themes.xml.
     */
    private fun applyWindowBackground() {
        val repo = SerieeRepository.shared(this)
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        // Mirror the app's effective style (hunt5): MaterialYou needs its
        // dynamic scheme and battery-saver AMOLED its switch, or the
        // pre-first-frame window flashed the Classic background.
        val mode = repo.loadThemeMode()
        val dark = when (mode) {
            AppThemeMode.System -> systemDark
            AppThemeMode.Light -> false
            AppThemeMode.Dark -> true
        }
        val powerSave = (getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.isPowerSaveMode == true
        val effectiveStyle = effectiveThemeStyle(
            style = repo.loadThemeStyle(),
            dark = dark,
            batterySaverAmoled = repo.loadBatterySaverAmoled(),
            powerSave = powerSave,
        )
        val dynamicScheme = if (
            effectiveStyle == AppThemeStyle.MaterialYou &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {
            if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
        } else {
            null
        }
        val palette = resolvePalette(
            mode = mode,
            style = effectiveStyle,
            systemDark = systemDark,
            dynamicScheme = dynamicScheme,
            custom = CustomThemeColors(
                accent = Color(repo.loadCustomAccent()),
                backgroundStart = Color(repo.loadCustomBackgroundStart()),
                backgroundEnd = Color(repo.loadCustomBackgroundEnd()),
                gradient = repo.loadCustomGradient(),
                glass = repo.loadCustomGlass(),
                highContrast = repo.loadCustomHighContrast(),
                extras = repo.loadCustomExtras()
            ),
            reduceTransparency = repo.loadReduceTransparency()
        )
        window.setBackgroundDrawable(ColorDrawable(palette.bg.toArgb()))
    }

    companion object {
        /** Intent extra carrying a Quick Actions widget destination (search/add/calendar/stats). */
        const val EXTRA_WIDGET_DEST = "widget_dest"

        /** Per-install token proving a widget intent is ours (#336). */
        const val EXTRA_LAUNCH_TOKEN = "seriee_launch_token"

        private val WIDGET_DESTINATIONS = setOf("search", "add", "calendar", "stats", "tonight", "random")

        /** Intent extra carrying the title a reminder notification tap opens. */
        const val EXTRA_OPEN_MEDIA_ID = "open_media_id"

        // Saved-state keys for launch requests not yet consumed (#462).
        private const val STATE_PENDING_WIDGET_ITEM = "pending_widget_item"
        private const val STATE_PENDING_WIDGET_DEST = "pending_widget_dest"
        private const val STATE_PENDING_QUICK_ADD = "pending_quick_add"
        private const val STATE_PENDING_OCR_IMAGES = "pending_ocr_images"
    }

}
