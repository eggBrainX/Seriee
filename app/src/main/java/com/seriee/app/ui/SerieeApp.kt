package com.seriee.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.ShareFiles
import com.seriee.app.data.LibraryLoadIssue
import com.seriee.app.data.findLibraryItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.QuarantineEntry
import com.seriee.app.data.QuarantineEntryState
import com.seriee.app.data.QuarantineSlot
import com.seriee.app.data.ShareQuickAdd
import com.seriee.app.data.ShareQuickAddRequest
import com.seriee.app.UpdateDownloadPhase
import com.seriee.app.data.UpdateChecker
import com.seriee.app.data.UpdateDownloader
import com.seriee.app.data.UpdateNoteGroup
import com.seriee.app.data.UpdateNotification
import com.seriee.app.data.UpdatePolicy
import com.seriee.app.data.downloadFraction
import com.seriee.app.data.formatDownloadSize
import java.text.DateFormat
import java.util.Date
import com.seriee.app.ui.lens.LocalLensBackdrop
import com.seriee.app.ui.lens.lensBackdropSource
import com.seriee.app.debug.AppLogger
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Tab state while the pager reports [currentPage] mid-scroll, as
 * (tab, tapTargetPage). An in-flight tap target wins: a far tap teleports
 * beside its target before animating, so currentPage briefly passes
 * through a page the user did not pick, and following it would flash
 * tab-gated UI (FAB visibility) on/off for the intermediate page.
 * Reaching the target clears it; with no tap in flight the tab simply
 * follows the pager (genuine user swipe).
 */
internal fun pagerTabOnPageChanged(tapTargetPage: Int?, currentPage: Int): Pair<Int, Int?> =
    if (tapTargetPage == null) {
        currentPage to null
    } else {
        tapTargetPage to tapTargetPage.takeIf { it != currentPage }
    }

/**
 * Tab state once scrolling fully stops, as (tab, tapTargetPage): wherever
 * the pager actually settled, with any tap target dropped. If the user
 * grabbed the pager mid tap-animation and settled on a different page,
 * [pagerTabOnPageChanged] kept `tab` pinned to the tap target the whole
 * way; resyncing here keeps tab-gated UI (FAB visibility) on the visible
 * page instead of the abandoned target.
 */
internal fun pagerTabOnScrollStopped(settledPage: Int): Pair<Int, Int?> =
    settledPage to null

/**
 * Whether perpetual animations/tickers on pager [page] may run: only the
 * page the pager is on and the page it is heading to are (partly)
 * visible. Neighbour pages stay composed for swipe feel
 * (beyondViewportPageCount = 1) but rest — their cats, indeterminate
 * bars and minute tickers pause until the page becomes current/target.
 */
internal fun pagerPageAnimationsActive(page: Int, currentPage: Int, targetPage: Int): Boolean =
    page == currentPage || page == targetPage

/**
 * Removes a subtree from the semantics tree while [hidden] (issue #348).
 * Chrome that hides with translation/alpha only (the top bar) and control
 * sets duplicated by a floating pill (Progress) otherwise stay focusable
 * and activatable by TalkBack while invisible. The visuals and touch
 * handling are untouched; only accessibility semantics are cleared.
 */
internal fun Modifier.hiddenFromSemantics(hidden: Boolean): Modifier =
    if (hidden) clearAndSetSemantics { } else this

/** What one Back press should do in the shell (issue #349). */
internal enum class ShellBackAction { CloseTransient, GoToProgress, Exit }

/**
 * Back ladder: close open transient tab UI (search/filter/history) first,
 * then return from a non-first tab to Progress, and only exit from
 * Progress with nothing open. The transient layer itself is handled by
 * the screens' own BackHandlers (composed inside the pager, so they win
 * over the shell handler); this decides the shell-level step.
 */
internal fun shellBackAction(tab: Int, transientOpen: Boolean): ShellBackAction = when {
    transientOpen -> ShellBackAction.CloseTransient
    tab != 0 -> ShellBackAction.GoToProgress
    else -> ShellBackAction.Exit
}

/**
 * Whether the Progress sticky strip must leave the semantics tree
 * (issue #348): once scrolled away, the floating pill is the visible
 * control set — unless the strip's own search field is the open one and
 * the pill search is not, in which case the strip stays the only set.
 */
internal fun progressStripSemanticsHidden(
    controlsScrolledAway: Boolean,
    searchExpanded: Boolean,
    pillSearchOpen: Boolean
): Boolean = controlsScrolledAway && (pillSearchOpen || !searchExpanded)

/**
 * Whether the floating Progress pill row must leave the semantics tree:
 * it is the visible set only while scrolled away with neither search
 * field open (the pill search form and the strip field are separate).
 */
internal fun progressPillSemanticsHidden(
    controlsScrolledAway: Boolean,
    searchExpanded: Boolean,
    pillSearchOpen: Boolean
): Boolean = !(controlsScrolledAway && !searchExpanded && !pillSearchOpen)

/**
 * Random-shortcut pick (issue #420): a random title that still has
 * something to watch — Watching / On Hold / Plan to Watch with unwatched
 * episodes (or an unwatched movie). Pure with an injectable [random] so
 * eligibility is unit-testable.
 */
internal fun randomShortcutPick(
    items: List<com.seriee.app.data.MediaItem>,
    random: kotlin.random.Random = kotlin.random.Random.Default,
): com.seriee.app.data.MediaItem? {
    val eligible = items.filter { item ->
        item.status in setOf(
            com.seriee.app.data.WatchStatus.Watching,
            com.seriee.app.data.WatchStatus.OnHold,
            com.seriee.app.data.WatchStatus.PlanToWatch,
        ) && item.watchedEpisodes < item.totalEpisodes
    }
    return eligible.randomOrNull(random)
}

@Composable
fun SerieeApp(
    vm: SerieeViewModel,
    openItemId: String? = null,
    onOpenItemHandled: () -> Unit = {},
    widgetDest: String? = null,
    onWidgetDestHandled: () -> Unit = {},
    quickAdd: ShareQuickAddRequest? = null,
    onQuickAddHandled: () -> Unit = {},
    ocrImages: List<android.net.Uri> = emptyList(),
    onOcrImagesHandled: () -> Unit = {},
    // False while the splash is still up: the lock gate's automatic
    // biometric prompt waits for it instead of firing over the splash.
    lockAutoPromptReady: Boolean = true
) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    val nextTabLabel = stringResource(R.string.nav_next_tab)
    val previousTabLabel = stringResource(R.string.nav_previous_tab)

    val pagerState = rememberPagerState(initialPage = vm.initialTabIndex()) { NavMapping.PAGE_COUNT }
    val scope = rememberCoroutineScope()
    // Delete is the one destructive optimistic action that had no way
    // back; it now confirms with an Undo snackbar like progress +/−.
    val deleteSnackbarHostState = remember { SnackbarHostState() }
    val deletedTemplate = stringResource(R.string.title_deleted)
    val deletedCountTemplate = stringResource(R.string.titles_deleted_count)
    val undoLabel = stringResource(R.string.undo)
    // Generation guard: a sequential delete replaces the snackbar, and
    // the replaced snackbar's dismissal must not expire the whole
    // pending-delete stack (issue #555) — only the latest snackbar's
    // own timeout/dismissal closes the Undo window.
    var deleteSnackbarGeneration by remember { mutableIntStateOf(0) }
    fun deleteWithUndo(id: String) {
        val deleted = vm.delete(id) ?: return
        val generation = ++deleteSnackbarGeneration
        val count = vm.pendingDeleteCount
        scope.launch {
            deleteSnackbarHostState.currentSnackbarData?.dismiss()
            val result = deleteSnackbarHostState.showSnackbar(
                message = if (count > 1) {
                    String.format(deletedCountTemplate, count)
                } else {
                    String.format(deletedTemplate, deleted.first.title)
                },
                actionLabel = undoLabel,
                duration = SnackbarDuration.Long
            )
            if (generation != deleteSnackbarGeneration) return@launch
            if (result == SnackbarResult.ActionPerformed) {
                vm.undoPendingDeletes()
            } else {
                vm.expirePendingDeletes()
            }
        }
    }
    val uiExceptionHandler = remember { AppLogger.coroutineExceptionHandler("UI") }
    val shell = rememberSaveable(
        saver = remember(pagerState, scope, uiExceptionHandler) {
            SerieeShellCoordinator.saver(pagerState, scope, uiExceptionHandler)
        },
    ) { SerieeShellCoordinator(pagerState, scope, uiExceptionHandler, vm.initialTabIndex()) }

    // A widget row tap deep-links straight to that title's detail sheet.
    // While locked the request stays pending (not consumed) so it lands
    // after unlock instead of opening state behind the gate (issue #172).
    // Keyed on isLoaded/items as well: on a cold start the request can
    // arrive before the async library load lands, and consuming it
    // against the still-empty list lost the deep link (issue #286).
    LaunchedEffect(openItemId, vm.appLockEnabled, vm.appUnlocked, vm.isLoaded, vm.items) {
        if (vm.appLockEnabled && !vm.appUnlocked) return@LaunchedEffect
        if (!vm.isLoaded) return@LaunchedEffect
        val id = openItemId ?: return@LaunchedEffect
        if (vm.items.any { it.id == id }) shell.detailId = id
        onOpenItemHandled()
    }

    val context = LocalContext.current
    var showFolderScan by rememberSaveable { mutableStateOf(false) }
    // Not saveable: process death must not reopen an empty assistant
    // (hunt9 M9); session state itself lives in the ViewModel.
    var showAiAssistant by remember { mutableStateOf(false) }
    // Last detail the user opened, so recap/translate context works
    // after the modal detail closes (hunt9 M8).
    var lastDetailId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(shell.detailId) {
        shell.detailId?.let { lastDetailId = it }
    }
    var showCountdownWidget by rememberSaveable { mutableStateOf(false) }
    // Share-list dialog seeds: current Library view ids, plus a
    // long-press multi-select pick that opens straight in the editor.
    var sharedListViewIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var sharedListPickIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var sharedListStartInEditor by rememberSaveable { mutableStateOf(false) }
    var showContinueReminder by rememberSaveable { mutableStateOf(false) }
    // Biometric app lock: starts locked, re-locks after the configured AppLockTimeout in the background.
    // The state lives in the ViewModel so it survives rotation but not process death.
    val appLocked = vm.appLockEnabled && !vm.appUnlocked
    val lockActivity = remember(context) { context.findActivity() }
    val lockLifecycleOwner = lockActivity as? androidx.lifecycle.LifecycleOwner
    // Perpetual animations/tickers pause while backgrounded (the frame
    // clock mostly stops anyway; this also parks the minute tickers).
    var appResumed by remember { mutableStateOf(true) }
    DisposableEffect(lockLifecycleOwner, vm.appLockEnabled) {
        val owner = lockLifecycleOwner ?: return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // A configuration-change recreate (rotation, locale, font
                // scale) also passes through ON_STOP, but the user never
                // left: don't stamp it as backgrounding, or the
                // Immediately timeout re-locks on every rotation. A real
                // backgrounding stamps here and the timeout applies on
                // the next ON_START, recreate or not.
                Lifecycle.Event.ON_STOP ->
                    if (lockActivity?.isChangingConfigurations != true) {
                        vm.markAppBackgrounded()
                    }
                Lifecycle.Event.ON_START -> if (vm.shouldRelockOnResume()) vm.setAppUnlocked(false)
                Lifecycle.Event.ON_RESUME -> appResumed = true
                Lifecycle.Event.ON_PAUSE -> appResumed = false
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    // Dialogs are separate windows and would draw above the in-content lock gate.
    // Clear transient UI state whenever the gate is (re)engaged.
    LaunchedEffect(appLocked) {
        if (appLocked) {
            shell.showForm = false
            shell.detailId = null
            shell.showBackupRestore = false
            // QR migration is NOT cleared on lock (hunt7 B): its state
            // and jobs live in the ViewModel, the sheet is not composed
            // while locked, and it must reappear over the same live
            // session after unlock instead of cancelling the transfer.
            shell.showApiKeys = false
            shell.showAbout = false
            shell.showThemeStudio = false
            shell.showImport = false
            shell.showWatchTogether = false
            shell.showNotifications = false
            shell.showLibraryRecovery = false
            shell.showAutomation = false
            shell.showSpinWheel = false
            shell.showLibraryHealth = false
            shell.showSharedList = false
            shell.showDebugOverlay = false
            shell.showCalendar = false
            shell.showUnifiedSearch = false
            showFolderScan = false
            showAiAssistant = false
            showCountdownWidget = false
            showContinueReminder = false
        }
    }
    // F2: the automatic backup check runs from the ViewModel's
    // onDataLoaded, not here — at first composition the library may not
    // have loaded yet, and exporting then wrote an empty backup (#154).
    // In-app update check: automatic on every app open, silent unless newer.
    LaunchedEffect(Unit) { vm.checkForUpdates(context, manual = false) }
    val pendingCrash by AppLogger.pendingCrash.collectAsState()
    val crashBackupScope = rememberCoroutineScope()
    val crashBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            crashBackupScope.launch {
                val msg = vm.exportBackup(context, uri).fold(
                    onSuccess = { count -> context.getString(R.string.backup_success, count) },
                    onFailure = { err ->
                        context.getString(R.string.backup_failed, err.localizedMessage ?: "error")
                    }
                )
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }
    // Issue #88 recovery: export of the raw quarantined library payload.
    val corruptExportScope = rememberCoroutineScope()
    val corruptExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            corruptExportScope.launch {
                val msg = vm.exportQuarantinedData(context, uri).fold(
                    onSuccess = { context.getString(R.string.library_recovery_exported) },
                    onFailure = { context.getString(R.string.library_recovery_export_failed) }
                )
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    // Quick-action triggers handed down to the active screen.

    // Issue #110: after process death, rememberSaveable revives `shell.tab` (and
    // the pager's own saved page) from the moment the process died, so the
    // vm.initialTabIndex() initializer above never runs and a configured
    // fixed start shell.tab loses to the restored page. The ViewModel survives
    // configuration changes but not process death, so its one-shot override
    // fires exactly here — once per process start — and jumps the pager to
    // the fixed start shell.tab before the restored page settles. LastUsed consumes
    // the shot too and keeps the restored page, as before.
    LaunchedEffect(Unit) {
        vm.consumeColdStartPage(shell.tab)?.let { page ->
            shell.tab = page
            pagerState.scrollToPage(page)
        }
    }
    // Keep the "last used" start-shell.tab target current.
    LaunchedEffect(shell.tab) { vm.noteTabVisited(shell.tab) }

    // The pager keeps only the neighbouring pages composed
    // (beyondViewportPageCount = 1 below). It used to widen to all five
    // tabs seconds after start so a swipe never composed mid-gesture,
    // but that kept five screens' tickers, perpetual animations and
    // recomposition work alive permanently. Adjacent swipes are still
    // pre-composed; far tab taps teleport beside the target first
    // (goToTab), so the only newly composed page is the target itself,
    // composed during the teleport frame rather than mid-spring.

    // Tab haptics: exactly ONE light tick per shell.tab change, fired at the moment
    // of interaction — never after the pager settles.
    //
    // Root cause of the previous double tick: the old dedupe only remembered
    // the LAST ticked page, but LaunchedEffect(currentPage) fires for EVERY
    // page an animated scroll passes through. Tapping a non-adjacent shell.tab
    // ticked at press time (target page), ticked again for the intermediate
    // page the spring crossed (overwriting shell.lastTickPage), and then ticked
    // AGAIN when the target page finally became current — a late buzz at the
    // end of the animation. The fix: a tap records its target in
    // shell.tapTargetPage, and while a tap-initiated scroll is in flight the
    // currentPage effect never ticks at all. The effect only ticks for
    // genuine user swipes (no tap target), at the moment the incoming page
    // first becomes current mid-gesture.
    val tickForPage: (Int) -> Unit = { page ->
        if (shell.lastTickPage.intValue != page) {
            shell.lastTickPage.intValue = page
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Tab bar hide-on-scroll (redo of closed #481): the bar hides
    // completely while scrolling down and returns on scroll up, at the
    // top of a list, on tab switch, or after 2s without scrolling.
    val tabHide = remember { TabHideController() }
    val tabBarVisibleState = remember { mutableStateOf(true) }
    tabHide.hideThresholdPx = with(LocalDensity.current) { 48.dp.toPx() }
    tabHide.showThresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    LaunchedEffect(vm.hideTabsWhileScrolling) {
        tabHide.setEnabled(vm.hideTabsWhileScrolling)
        tabBarVisibleState.value = tabHide.visible
        // Enabling tab-hide promises the FAB stays visible (#516); a
        // FAB hidden by the old scroll behaviour must come back now,
        // not on the next scroll up.
        if (vm.hideTabsWhileScrolling) shell.fabVisible = true
    }

    LaunchedEffect(pagerState.currentPage) {
        tabHide.onTabSwitch()
        tabBarVisibleState.value = tabHide.visible
        // Swipe tab switches reset the chrome like taps do (#516):
        // goToTab restored FAB/top bar, but a swipe left them hidden
        // on the new tab until the next scroll up.
        shell.fabVisible = true
        shell.topBarVisible = true
        // A far tap teleports beside the target before animating, so
        // currentPage briefly passes through a page the user did not pick.
        // Follow the tap target instead; otherwise `shell.tab` (which gates FAB
        // visibility) would flash on/off for the intermediate page — e.g.
        // jumping to Insights from Discover would pop the FAB in and out.
        val wasSwipe = shell.tapTargetPage == null
        val (newTab, newTarget) =
            pagerTabOnPageChanged(shell.tapTargetPage, pagerState.currentPage)
        shell.tab = newTab
        shell.tapTargetPage = newTarget
        if (wasSwipe) tickForPage(pagerState.currentPage)
    }

    // When scrolling fully stops, any tap target is stale (arrived, or the
    // user grabbed the pager mid-flight); clear it so later swipes tick
    // normally again, and resync `shell.tab` to the settled page — after an
    // interrupted tap it still holds the abandoned target, which would
    // leave FAB visibility gated on a page that is not on screen. This
    // effect never ticks itself.
    LaunchedEffect(pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress) {
            val (newTab, newTarget) =
                pagerTabOnScrollStopped(pagerState.settledPage)
            shell.tab = newTab
            shell.tapTargetPage = newTarget
        }
    }

    val goToTab: (Int) -> Unit = { index -> shell.goToTab(index, reduceMotion) }

    // Quick Actions widget destinations: search opens unified search
    // (issue #601), stats is the Insights page, calendar/tonight open
    // the Calendar overlay.
    LaunchedEffect(widgetDest, appLocked, vm.isLoaded) {
        // Defer Quick Actions destinations until after unlock (issue #172):
        // consuming "add" while locked would arm the form behind the gate.
        if (appLocked) return@LaunchedEffect
        val dest = widgetDest ?: return@LaunchedEffect
        // "random" picks from the library, so on a cold start it must wait
        // for the load instead of consuming against an empty list (#420).
        if (dest == "random" && !vm.isLoaded) return@LaunchedEffect
        when (dest) {
            "search" -> shell.showUnifiedSearch = true
            "add" -> {
                shell.editingId = null
                shell.showForm = true
            }
            "stats" -> goToTab(NavMapping.PAGE_INSIGHTS)
            "calendar" -> shell.showCalendar = true
            // Tonight shortcut (#420): Calendar is the airing surface;
            // it opens on today.
            "tonight" -> shell.showCalendar = true
            // Random shortcut (#420): open a random title that still has
            // something to watch; an empty pick just lands on Progress.
            "random" -> {
                val pick = randomShortcutPick(vm.items)
                if (pick != null) shell.detailId = pick.id else goToTab(0)
            }
        }
        onWidgetDestHandled()
    }

    // Quick add from a share intent (issue #404): deferred while locked
    // and until the library has loaded, like widget destinations. An
    // exact source-id match opens the existing title instead of
    // creating a duplicate; anything else opens the add form prefilled.
    // Saveable like shell.showForm: with a plain remember, rotation
    // (or process death) revived the open form but dropped the shared
    // title/link, leaving an empty add form. The request is four
    // strings plus a MediaType, so it persists as a string list.
    var quickAddPrefill by rememberSaveable(
        stateSaver = listSaver<ShareQuickAddRequest?, String>(
            save = { request ->
                request?.let {
                    listOf(
                        it.source,
                        it.sourceId,
                        it.titleHint,
                        it.typeHint?.name ?: "",
                        it.url
                    )
                } ?: emptyList()
            },
            restore = { saved ->
                if (saved.size == 5) {
                    ShareQuickAddRequest(
                        source = saved[0],
                        sourceId = saved[1],
                        titleHint = saved[2],
                        typeHint = MediaType.entries.firstOrNull { it.name == saved[3] },
                        url = saved[4]
                    )
                } else {
                    null
                }
            }
        )
    ) { mutableStateOf<ShareQuickAddRequest?>(null) }
    val quickAddDuplicateMsg = stringResource(R.string.quick_add_already_in_library)
    LaunchedEffect(quickAdd, appLocked, vm.isLoaded) {
        if (appLocked || !vm.isLoaded) return@LaunchedEffect
        val request = quickAdd ?: return@LaunchedEffect
        val duplicate = ShareQuickAdd.findDuplicate(request, vm.items)
        if (duplicate != null) {
            shell.detailId = duplicate.id
            Toast.makeText(context, quickAddDuplicateMsg, Toast.LENGTH_SHORT).show()
        } else {
            quickAddPrefill = request
            shell.editingId = null
            shell.showForm = true
        }
        onQuickAddHandled()
    }

    // Images shared for poster OCR: deferred while locked and until
    // the library has loaded, like quick add. The dialog copies them
    // into its private cache queue immediately (share grants expire).
    var showOcrImport by rememberSaveable { mutableStateOf(false) }
    var ocrImportUris by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(ocrImages, appLocked, vm.isLoaded) {
        if (appLocked || !vm.isLoaded || ocrImages.isEmpty()) return@LaunchedEffect
        // Append, never replace: a second share while the dialog is
        // open joins the queue instead of being lost (hunt9 H4).
        ocrImportUris = ocrImportUris + ocrImages.map { it.toString() }
        showOcrImport = true
        onOcrImagesHandled()
    }
    // Gated on the lock like every other dialog (hunt9 H1): the
    // AlertDialog window would otherwise sit above AppLockGate,
    // usable while locked. State is saveable, so the batch resumes
    // after unlock instead of being cancelled.
    if (showOcrImport && !appLocked) {
        ScreenshotImportDialog(
            vm = vm,
            onDismiss = {
                showOcrImport = false
                ocrImportUris = emptyList()
            },
            initialUris = ocrImportUris.map { android.net.Uri.parse(it) },
            onInitialUrisConsumed = { ocrImportUris = emptyList() },
        )
    }

    // Hide the FAB while the user scrolls down, reveal it on the way back
    // up — unless tab-hide is on, where the FAB stays and lowers into
    // the freed bottom space instead.
    // The same connection drives the scroll-aware chrome: any vertical user
    // scroll marks the chrome as scrolling (the bottom bar shrinks), and
    // ~24dp of accumulated downward scroll hides the top bar, while any
    // upward scroll brings it straight back.
    val topBarHideThresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    // Keyed on the threshold (#516): a plain remember captured the
    // density at first composition, so a UI-scale change left a stale
    // top-bar threshold until recreation.
    val scrollConnection = remember(topBarHideThresholdPx) {
        object : NestedScrollConnection {
            var downAccumPx = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Fling momentum arrives as SideEffect (#516): it is
                // still scrolling, so it feeds tab-hide/chrome and
                // restarts the idle timer via scrollPulse — the bar
                // no longer reappears mid-fling, and an upward fling
                // reveals it without waiting for idle.
                if (source == NestedScrollSource.UserInput ||
                    source == NestedScrollSource.SideEffect
                ) {
                    if (source == NestedScrollSource.SideEffect) {
                        tabHide.onFlingDelta(available.y)
                    } else {
                        tabHide.onScrollDelta(available.y)
                    }
                    tabBarVisibleState.value = tabHide.visible
                    if (tabHide.enabled) {
                        shell.fabVisible = true
                    } else if (available.y < -6f) shell.fabVisible = false
                    else if (available.y > 6f) shell.fabVisible = true
                    if (available.y != 0f) {
                        shell.scrollPulse.tryEmit(Unit)
                        if (available.y < 0f) {
                            downAccumPx += -available.y
                            if (downAccumPx >= topBarHideThresholdPx) shell.topBarVisible = false
                        } else {
                            downAccumPx = 0f
                            shell.topBarVisible = true
                        }
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // Unconsumed upward scroll means the list is at its top.
                if (available.y > 0f &&
                    (source == NestedScrollSource.UserInput ||
                        source == NestedScrollSource.SideEffect)
                ) {
                    tabHide.onReachedTop()
                    tabBarVisibleState.value = tabHide.visible
                }
                return Offset.Zero
            }
        }
    }

    // The tab bar returns after 2 seconds without scrolling. Every
    // scroll delta re-emits on scrollPulse, so collectLatest restarts
    // the countdown; scroll-up/top/tab-switch show it sooner above.
    LaunchedEffect(Unit) {
        shell.scrollPulse.collectLatest {
            delay(TabHideController.IDLE_SHOW_DELAY_MS)
            tabHide.onIdleTimeout()
            tabBarVisibleState.value = tabHide.visible
        }
    }

    // The bottom chrome counts as "at rest" 300 ms after the last delta.
    // collectLatest cancels the pending delay on every new delta, so this
    // debounces without being restarted or read during composition.
    LaunchedEffect(Unit) {
        shell.scrollPulse.collectLatest {
            shell.chromeScrolling = true
            delay(300)
            shell.chromeScrolling = false
        }
    }

    // The floating chrome must clear the front camera as well as the
    // status bar: with the status bar hidden its inset is 0 and the top
    // bar could slide up into the punch-hole zone and sit under the
    // camera (seen on a Redmi Note 15, where it covered the top-bar
    // buttons). The cutout's top inset is the floor on every device.
    val statusBarTop = cutoutAwareTopPadding()
    // Landscape punch-holes sit on a side edge: the floating chrome and
    // page content inset horizontally by the cutout so nothing slides
    // under the camera when rotated (issue #189). Zero in portrait.
    val cutoutStart = displayCutoutStartPadding()
    val cutoutEnd = displayCutoutEndPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // One progress value drives the whole top-chrome hide: the bar slides
    // up and fades while the pages slide up by the same amount, so content
    // glides into the freed space instead of jumping or leaving an empty
    // band behind.
    val topBarHideProgress by animateFloatAsState(
        targetValue = if (shell.topBarVisible) 0f else 1f,
        animationSpec = motionSpec(MotionTokens.standard<Float>()),
        label = "topBarHide"
    )
    // Bottom chrome shrink: full size at rest, ~88% while scrolling.
    val chromeScale by animateFloatAsState(
        targetValue = if (shell.chromeScrolling) 0.88f else 1f,
        animationSpec = motionSpec(MotionTokens.standard<Float>()),
        label = "chromeScale"
    )
    // The page inset is constant. Folding topBarHideProgress into it made
    // every animation frame recreate the PaddingValues, recomposing and
    // re-measuring all composed pages (each a LazyColumn) — the main cause
    // of the scroll jank. The same visual shift is applied below in the
    // draw phase, which never recomposes.
    val topChromeHeight = if (p.isNeoBrutalist) 78.dp else 74.dp
    val topChromePx = with(LocalDensity.current) { topChromeHeight.toPx() }
    // The library-issue / backup-reminder banner lives in its own slot
    // below the top bar (issue #189). Its measured height is reserved in
    // the page inset so it never covers the first content rows; the
    // height changes only when the banner appears, swaps or is
    // dismissed, so this does not reintroduce per-frame recomposition.
    val bannerVisible = vm.libraryLoadIssue != null || vm.writeSaveFailed || vm.showBackupReminder
    val bannerReserve = bannerReserveHeight(
        visible = bannerVisible,
        measuredHeight = with(LocalDensity.current) { shell.bannerHeightPx.toDp() }
    )
    val contentInsets = PaddingValues(
        top = statusBarTop + topChromeHeight + bannerReserve,
        bottom = navBarBottom + if (p.isNeoBrutalist) 90.dp else 86.dp,
        start = cutoutStart,
        end = cutoutEnd
    )

    // Issue #172: while locked, compose ONLY the gate. Composing the main
    // UI underneath an overlay left screen-internal Dialog/Popup windows
    // (Look & Feel menu, rating/clear-history dialogs, sort and dropdown
    // menus) alive above the gate and the whole content semantics tree
    // traversable by TalkBack. Returning here disposes every screen (and
    // its popups/semantics) on re-lock; hoisted state above survives, and
    // rememberSaveable screen state is restored on unlock.
    if (appLocked) {
        AppLockGate(
            onUnlocked = { vm.setAppUnlocked(true) },
            autoPromptReady = lockAutoPromptReady
        )
        return
    }

    // Holder process results (hunt7 A10): consumed here, only while
    // unlocked (the lock gate returns above), so a restore/export
    // finishing behind the gate is reported after unlock instead of
    // toasting title counts over it — and reporting never dismisses
    // the backup sheet, reopened or not.
    val pendingProcessNotice = vm.pendingProcessNotice
    // Configuration-aware resources for the toast below (lint
    // LocalContextGetResourceValueCall).
    val processNoticeResources =
        androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(pendingProcessNotice) {
        val notice = pendingProcessNotice ?: return@LaunchedEffect
        vm.consumePendingProcessNotice()
        // Catalog share (hunt8 D6): the render job only produced the
        // file; the chooser opens here, while unlocked and composed,
        // never over the app-lock gate or from a destroyed activity.
        if (notice.isCatalogShare) {
            val file = File(notice.sharePath!!)
            val isPdf = notice.kind == com.seriee.app.data.ProcessKind.EXPORT_PDF
            val uri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = if (isPdf) "application/pdf" else "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(
                    Intent.EXTRA_TEXT,
                    processNoticeResources.getString(
                        if (isPdf) R.string.pdf_share_text else R.string.csv_share_text
                    )
                )
                clipData = ClipData.newUri(context.contentResolver, file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(
                    com.seriee.app.shareChooser(
                        intent,
                        processNoticeResources.getString(
                            if (isPdf) R.string.share_pdf_button
                            else R.string.share_csv_button
                        )
                    )
                )
            }.onFailure {
                Toast.makeText(
                    context,
                    processNoticeResources.getString(
                        if (isPdf) R.string.pdf_export_failed
                        else R.string.csv_export_failed,
                        it.localizedMessage ?: "",
                    ),
                    Toast.LENGTH_LONG,
                ).show()
            }
            return@LaunchedEffect
        }
        val message = when {
            // PDF/CSV catalog results (hunt8 D6) get their own wording
            // instead of falling through to the restore strings.
            notice.kind == com.seriee.app.data.ProcessKind.EXPORT_PDF &&
                notice.cancelled ->
                processNoticeResources.getString(R.string.pdf_export_cancelled)
            notice.kind == com.seriee.app.data.ProcessKind.EXPORT_CSV &&
                notice.cancelled ->
                processNoticeResources.getString(R.string.csv_export_cancelled)
            notice.kind == com.seriee.app.data.ProcessKind.EXPORT_PDF &&
                notice.success -> processNoticeResources.getString(
                R.string.pdf_export_success, notice.count,
            )
            notice.kind == com.seriee.app.data.ProcessKind.EXPORT_CSV &&
                notice.success -> processNoticeResources.getString(
                R.string.csv_export_success, notice.count,
            )
            notice.kind == com.seriee.app.data.ProcessKind.EXPORT_PDF ->
                processNoticeResources.getString(
                    R.string.pdf_export_failed, notice.message ?: "",
                )
            notice.kind == com.seriee.app.data.ProcessKind.EXPORT_CSV ->
                processNoticeResources.getString(
                    R.string.csv_export_failed, notice.message ?: "",
                )
            notice.kind == com.seriee.app.data.ProcessKind.EXPORT_BACKUP &&
                notice.success -> processNoticeResources.getString(
                if (notice.fullBackup) {
                    R.string.backup_success_zip
                } else {
                    R.string.backup_success
                },
                notice.count,
            )
            notice.kind == com.seriee.app.data.ProcessKind.EXPORT_BACKUP ->
                processNoticeResources.getString(R.string.backup_failed, notice.message ?: "")
            notice.success -> {
                val base = if (notice.skipped > 0) {
                    processNoticeResources.getString(
                        R.string.restore_success_with_skipped,
                        notice.count,
                        notice.skipped,
                    )
                } else {
                    processNoticeResources.getString(R.string.restore_success, notice.count)
                }
                val withConflicts =
                    if (notice.deletionsKept > 0 || notice.ambiguousKept > 0) {
                        base + " " + processNoticeResources.getString(
                            R.string.restore_merge_conflict_summary,
                            notice.deletionsKept,
                            notice.ambiguousKept,
                        )
                    } else {
                        base
                    }
                if (notice.warning) {
                    withConflicts + " " +
                        processNoticeResources.getString(R.string.restore_success_with_warning)
                } else {
                    withConflicts
                }
            }
            else -> processNoticeResources.getString(
                R.string.restore_failed, notice.message ?: "",
            )
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    // While a dialog covers the shell (or the app is backgrounded),
    // perpetual animations and tickers underneath pause. Dialogs are
    // composed outside this provider, so their own content still
    // animates; the FAB picker preview lives in the top-bar menu, which
    // does not set a dialog flag, so previews keep animating too.
    // Every dialog/sheet hosted below must be listed (hunt5): the six
    // missing flags (automation, shared list, folder scan, changelog,
    // update, debug overlay — plus the crash dialog) left the shell back
    // ladder armed under their windows and kept animations/tickers
    // running underneath them.
    val shellDialogOpen = shell.showForm || shell.detailId != null ||
        shell.showBackupRestore || shell.showQrMigration || shell.showApiKeys || shell.showAbout ||
        shell.showThemeStudio || shell.showImport || shell.showWatchTogether ||
        shell.showNotifications ||
        shell.showLibraryRecovery || shell.showSpinWheel || shell.showLibraryHealth ||
        shell.showAutomation || shell.showSharedList || showFolderScan || showCountdownWidget ||
        showContinueReminder ||
        vm.showChangelog || vm.updateInfo != null || shell.showDebugOverlay ||
        shell.showCalendar || shell.showUnifiedSearch ||
        showOcrImport || showAiAssistant ||
        pendingCrash != null
    // Back ladder (issue #349): screens' own BackHandlers (Progress/Library
    // search & filter, Insights history) are composed inside the pager
    // after this one, so they close transient UI first; this handler then
    // returns a non-first tab to Progress. On Progress with nothing open
    // no handler is enabled and Back exits as usual. Dialogs/sheets are
    // separate windows that consume Back themselves (and disable this
    // handler via shellDialogOpen); the app lock returns above, before
    // this handler is composed; Welcome replaces SerieeApp entirely.
    BackHandler(
        enabled = !shellDialogOpen &&
            shellBackAction(shell.tab, transientOpen = false) == ShellBackAction.GoToProgress
    ) { goToTab(0) }
    Box(Modifier.fillMaxSize()) {
      CompositionLocalProvider(
        LocalAnimationsActive provides (appResumed && !shellDialogOpen)
      ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // The background doubles as the liquid-glass lens source: it is
            // recorded into a layer that liquidGlass surfaces refract. Only
            // record when the Liquid Glass style is active — other themes
            // never use the lens, so skipping the layer record avoids a
            // per-frame cost on Classic/Frost/Neo/Metro/AMOLED.
            val lensBackdrop = LocalLensBackdrop.current
            SerieeBackground(
                p,
                modifier = if (lensBackdrop != null && p.isLiquidGlass) {
                    Modifier.lensBackdropSource(lensBackdrop)
                } else {
                    Modifier
                }
            )

            Box(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollConnection)
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier
                        .fillMaxSize()
                        // Sliding up `topChromePx` would otherwise pull the
                        // pager's bottom edge up and reveal a black bar; make
                        // the pager taller by that amount so it still covers
                        // the full screen. Measured once, not per frame.
                        .tallerBy(topChromePx)
                        // Read in the draw phase: the pages slide up with the
                        // top bar without invalidating composition.
                        .graphicsLayer {
                            translationY = -topChromePx * topBarHideProgress
                        }
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction(nextTabLabel) {
                                    goToTab(NavMapping.nextPage(pagerState.currentPage))
                                    true
                                },
                                CustomAccessibilityAction(previousTabLabel) {
                                    goToTab(NavMapping.previousPage(pagerState.currentPage))
                                    true
                                }
                            )
                        }
                ) { page ->
                    // Frozen neighbour snapshot (a11y M8): off-target pages
                    // keep their last items/history so a commit on the
                    // current tab doesn't recompose the neighbour whole.
                    val pageActive = page == pagerState.currentPage ||
                        page == pagerState.targetPage
                    var frozenItems by remember(page) { mutableStateOf(vm.items) }
                    var frozenHistory by remember(page) { mutableStateOf(vm.history) }
                    SideEffect {
                        if (pageActive) {
                            frozenItems = vm.items
                            frozenHistory = vm.history
                        }
                    }
                    val pageItems = if (pageActive) vm.items else frozenItems
                    val pageHistory = if (pageActive) vm.history else frozenHistory
                    Box(
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (p.isMetro) {
                                    Modifier.metroTurnstile(
                                        pagerState, page, LocalLayoutDirection.current
                                    )
                                } else Modifier
                            )
                    ) {
                      CompositionLocalProvider(
                        LocalAnimationsActive provides (
                            LocalAnimationsActive.current &&
                                pagerPageAnimationsActive(
                                    page, pagerState.currentPage, pagerState.targetPage
                                )
                            )
                      ) {
                        when (page) {
                            0 -> ProgressScreen(
                                list = pageItems,
                                padding = contentInsets,
                                onOpen = { shell.detailId = it.id },
                                onIncrement = vm::incrementEpisode,
                                onDecrement = vm::decrementEpisode,
                                progressLocked = vm.progressLocked,
                                onToggleProgressLock = vm::setProgressLocked,
                                smartOrder = vm.smartOrder,
                                onToggleSmartOrder = vm::setSmartOrder,
                                streakDays = vm.streakDays,
                                bestStreak = vm.bestStreak,
                                watchDays = vm.watchDays,
                                history = pageHistory,
                                onAdd = {
                                    shell.editingId = null
                                    shell.showForm = true
                                },
                                onReorder = vm::reorderVisible,
                                marathonPlan = vm.marathonPlan,
                                onStartMarathon = vm::startMarathon,
                                onMarathonPaceChange = vm::setMarathonPace,
                                onEndMarathon = vm::endMarathon,
                                onSpinWheel = { shell.showSpinWheel = true },
                                isCurrentTab = shell.tab == 0
                            )
                            1 -> LibraryScreen(
                                list = pageItems,
                                viewMode = vm.libraryViewMode,
                                padding = contentInsets,
                                onSetViewMode = vm::setLibraryViewMode,
                                onOpen = { shell.detailId = it.id },
                                onPin = vm::togglePin,
                                onUpdateRating = { item, rating ->
                                    vm.upsert(item.copy(rating = rating))
                                },
                                onQuickStatus = { item, status ->
                                    vm.updateStatus(item.id, status)
                                },
                                onReorder = vm::reorderVisible,
                                isCurrentTab = shell.tab == 1,
                                collectionView = vm.collectionView,
                                onSetCollectionView = vm::setCollectionView,
                                onAdd = {
                                    shell.editingId = null
                                    shell.showForm = true
                                },
                                onSpinWheel = { shell.showSpinWheel = true },
                                // Tools moved from Settings (#532).
                                onCountdownWidget = { showCountdownWidget = true },
                                onImportCollection = {
                                    vm.beginImport()
                                    shell.showImport = true
                                },
                                onScanEpisodeFolder = { showFolderScan = true },
                                onWatchTogether = { shell.showWatchTogether = true },
                                onShareList = { viewIds ->
                                    sharedListViewIds = viewIds
                                    sharedListPickIds = emptyList()
                                    sharedListStartInEditor = false
                                    shell.showSharedList = true
                                },
                                onCreateListFromSelection = { pickIds ->
                                    sharedListPickIds = pickIds
                                    sharedListStartInEditor = true
                                    shell.showSharedList = true
                                },
                                onLibraryHealth = { shell.showLibraryHealth = true },
                                continueReminderEnabled = vm.staleWatchingReminderEnabled,
                                continueReminderDays = vm.staleWatchingReminderDays,
                                onContinueReminder = { showContinueReminder = true }
                            )
                            2 -> InsightsScreen(
                                list = pageItems,
                                history = pageHistory,
                                watchDays = vm.watchDays,
                                padding = contentInsets,
                                onOpen = { shell.detailId = it.id },
                                onAdd = {
                                    shell.editingId = null
                                    shell.showForm = true
                                },
                                onClearHistory = vm::clearHistory,
                                isCurrentTab = shell.tab == 2
                            )
                            else -> DiscoverScreen(
                                list = pageItems,
                                padding = contentInsets,
                                onAddFromMetadata = vm::addFromMetadata,
                                onRemoveFromMetadata = { r ->
                                    findLibraryItem(vm.items, r)?.let { deleteWithUndo(it.id) }
                                },
                                mode = vm.discoverMode,
                                onModeChange = vm::selectDiscoverMode,
                                results = vm.discoverResults(),
                                loading = vm.discoverLoading,
                                failed = vm.discoverFailed,
                                onLoad = { vm.loadDiscover() },
                                onRefresh = { vm.loadDiscover(force = true) },
                                listState = vm.discoverListState(vm.discoverMode),
                                chartSelection = vm.chartSelection,
                                chartSort = vm.chartSort,
                                chartResults = vm.chartDisplayResults(),
                                chartLoading = vm.chartLoading,
                                chartFailed = vm.chartFailed,
                                chartPartialFailed = vm.chartPartialFailed,
                                discoverPartialFailed = vm.discoverPartialFailed,
                                onChartSeasonShift = vm::shiftChartSeason,
                                onChartYear = vm::selectChartYear,
                                onChartSort = vm::selectChartSort,
                                chartTypeFilter = vm.chartTypeFilter,
                                chartTagFilter = vm.chartTagFilter,
                                onChartTypeFilter = vm::selectChartTypeFilter,
                                onChartTagFilter = vm::selectChartTagFilter,
                                chartTagOptions = vm.chartTagOptions(),
                                chartTotalCount = vm.chartTotalCount,
                                discoverDeferred = vm.discoverDeferred,
                                discoverProgress = vm.discoverProgress,
                                chartDeferred = vm.chartDeferred,
                                chartProgress = vm.chartProgress,
                                chartGridColumns = vm.chartGridColumns,
                                onToggleChartGridColumns = vm::toggleChartGridColumns
                            )
                        }
                      }
                    }
                }
            }
        }

        // Floating Chrome
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = -size.height * topBarHideProgress
                    alpha = 1f - topBarHideProgress
                }
                // Hidden with translation/alpha only, the bar would stay
                // in the semantics tree: TalkBack could focus and activate
                // invisible controls (issue #348).
                .hiddenFromSemantics(!shell.topBarVisible)
        ) {
            // Pages scroll under the floating chrome, so fade them out before
            // they reach the clock instead of showing card rows in the status bar.
            // Over a custom background picture the fade uses the readability
            // scrim colour so it does not paint a solid band across the photo.
            val fadeBase = if (LocalThemeBackdrop.current != null) {
                if (p.isLight) Color.White else Color.Black
            } else p.bg
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusBarTop + 24.dp)
                    .then(
                        if (p.isNeoBrutalist && LocalThemeBackdrop.current == null) {
                            Modifier.background(p.bg)
                        } else {
                            Modifier.background(
                                Brush.verticalGradient(
                                    0f to fadeBase.copy(alpha = 0.94f),
                                    0.55f to fadeBase.copy(alpha = 0.72f),
                                    1f to Color.Transparent
                                )
                            )
                        }
                    )
            )
            SerieeTopBar(
                vm = vm,
                onOpenCalendar = { shell.showCalendar = true },
                onOpenNotifications = { shell.showNotifications = true },
                onOpenAiAssistant = { showAiAssistant = true },
                onOpenBackupRestore = { vm.resetRestoreMode(); shell.showBackupRestore = true },
                onOpenQrMigration = { shell.showQrMigration = true },
                onOpenLibraryHealth = {
                    goToTab(1)
                    shell.showLibraryHealth = true
                },
                onOpenApiKeys = { shell.showApiKeys = true },
                // Moved Library tools (#532): Settings search routes
                // here, so land on the Library tab and open the flow.
                onOpenCountdownWidget = {
                    goToTab(1)
                    showCountdownWidget = true
                },
                onOpenImport = {
                    goToTab(1)
                    vm.beginImport()
                    shell.showImport = true
                },
                onOpenWatchTogether = {
                    goToTab(1)
                    shell.showWatchTogether = true
                },
                onOpenSharedList = {
                    goToTab(1)
                    sharedListViewIds = emptyList()
                    sharedListPickIds = emptyList()
                    sharedListStartInEditor = false
                    shell.showSharedList = true
                },
                onOpenContinueReminder = {
                    goToTab(1)
                    showContinueReminder = true
                },
                onOpenChangelog = { vm.openChangelog() },
                onOpenAbout = { shell.showAbout = true },
                onCheckUpdates = { vm.checkForUpdates(context, manual = true) },
                onOpenThemeStudio = { shell.showThemeStudio = true },
                onOpenAutomation = { shell.showAutomation = true },
                onOpenFolderScan = {
                    goToTab(1)
                    showFolderScan = true
                }
            )
        }

        // Banner slot (issue #189): outside the hiding chrome, so the
        // persistent library warning stays visible while scrolling
        // instead of fading away with the top bar. It slides up by the
        // top-chrome height as the bar hides — the same draw-phase shift
        // the pager gets — and contentInsets reserves its height.
        if (bannerVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = -topChromePx * topBarHideProgress
                    }
                    .padding(
                        top = statusBarTop + topChromeHeight + 2.dp,
                        start = 16.dp + cutoutStart,
                        end = 16.dp + cutoutEnd
                    )
            ) {
                // Library-issue and write-failure banners stack
                // (hunt8 D14): a write-behind failure (newest changes
                // only in memory) must not hide behind a quarantine
                // issue. The backup reminder stays lowest priority.
                val loadIssue = vm.libraryLoadIssue
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.onSizeChanged {
                        shell.bannerHeightPx = it.height
                    }
                ) {
                if (loadIssue != null) {
                    LibraryIssueBanner(
                        issue = loadIssue,
                        onRecover = { shell.showLibraryRecovery = true }
                    )
                }
                if (vm.writeSaveFailed) {
                    WriteFailureBanner(
                        onRetry = vm::retryPendingWrites
                    )
                }
                if (loadIssue == null && !vm.writeSaveFailed &&
                    vm.showBackupReminder
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .themedSurface(
                                RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp),
                                p.card
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Backup,
                            contentDescription = null,
                            tint = p.accentForeground,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.backup_reminder_title),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = p.text
                            )
                            Text(
                                stringResource(R.string.backup_reminder_desc),
                                fontSize = 11.sp,
                                color = p.muted,
                                lineHeight = 14.sp
                            )
                        }
                        Button(
                            onClick = {
                                vm.dismissBackupReminder()
                                vm.resetRestoreMode()
                                shell.showBackupRestore = true
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.accent,
                                contentColor = p.onAccent
                            )
                        ) {
                            Text(
                                stringResource(R.string.backup_now),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        IconButton(
                            onClick = { vm.dismissBackupReminder() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = p.muted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                }
            }
        }

        // Global process banner (issue #535): a restore/export/preview
        // keeps running when its sheet is closed, so it stays visible
        // here above the tab bar; tapping reopens the backup sheet.
        val runningProcess = vm.processStatus
        if (runningProcess != null && !shell.showBackupRestore) {
            ProcessStatusBanner(
                state = runningProcess,
                onOpen = { vm.resetRestoreMode(); shell.showBackupRestore = true },
                onCancel = { vm.cancelProcess() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 16.dp + cutoutStart,
                        end = 16.dp + cutoutEnd,
                        // Clear the delete-Undo snackbar when both
                        // are up (hunt8 D14): same slot overlapped
                        // and covered the banner's cancel/open.
                        bottom = navBarBottom + if (
                            deleteSnackbarHostState.currentSnackbarData != null
                        ) 164.dp else 92.dp,
                    ),
            )
        }

        // Reserve the FAB slot only while the FAB is actually on screen:
        // scroll-hiding it used to leave a dead 72dp gap beside the bar
        // (#386). The search FAB (issue #601) shows on every page.
        val navBarEndReserve by animateDpAsState(
            targetValue = if (shell.fabVisible) 68.dp else 0.dp,
            animationSpec = motionSpec(
                tween(
                    durationMillis = SerieeMotion.standard,
                    easing = SerieeMotion.EaseOutExpo
                )
            ),
            label = "navBarEndReserve"
        )
        val tabsStateDesc = stringResource(
            if (tabBarVisibleState.value) R.string.tabs_shown
            else R.string.tabs_hidden
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    stateDescription = tabsStateDesc
                }
                .padding(
                    // 12dp sides + 68dp search reserve leave room for
                    // five >=48dp nav slots on a 360dp phone (M6).
                    start = 12.dp + cutoutStart,
                    end = 12.dp + cutoutEnd,
                    top = 10.dp,
                    bottom = 10.dp
                )
                .graphicsLayer {
                    scaleX = chromeScale
                    scaleY = chromeScale
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
        ) {
            AnimatedVisibility(
                visible = tabBarVisibleState.value,
                modifier = Modifier.align(Alignment.CenterStart),
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = motionSpec(MotionTokens.sheetPresent())
                ) + fadeIn(motionSpec(MotionTokens.standard())),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = motionSpec(MotionTokens.standard())
                ) + fadeOut(motionSpec(MotionTokens.standard()))
            ) {
                SerieeNavBar(
                    pagerPositionProvider = {
                        NavMapping.slotPosition(
                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                        )
                    },
                    onSelect = goToTab,
                    onTabPressed = { page ->
                        shell.tapTargetPage = page
                        tickForPage(page)
                    },
                    fabStyle = vm.fabStyle,
                    onAdd = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        quickAddPrefill = null
                        shell.editingId = null
                        shell.showForm = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = navBarEndReserve)
                )
            }

            AnimatedVisibility(
                visible = shell.fabVisible,
                modifier = Modifier.align(Alignment.CenterEnd),
                enter = scaleIn(
                    initialScale = 0.78f,
                    animationSpec = motionSpec(MotionTokens.DialogPop)
                ) + slideInVertically(
                    initialOffsetY = { it / 3 },
                    animationSpec = motionSpec(MotionTokens.sheetPresent())
                ) + fadeIn(motionSpec(MotionTokens.DialogPop)),
                exit = scaleOut(
                    targetScale = 0.78f,
                    animationSpec = motionSpec(MotionTokens.standard())
                ) + slideOutVertically(
                    targetOffsetY = { it / 3 },
                    animationSpec = motionSpec(MotionTokens.standard())
                ) + fadeOut(motionSpec(MotionTokens.standard()))
            ) {
                // Search magnifier at the old + position (issue #601):
                // Add moved into the center nav slot, this FAB opens
                // unified search. Themed surface, so Neo gets its thick
                // border/shadow, Metro/Cyber stay flat, glass stays glass.
                val searchLabel = stringResource(R.string.unified_search_title)
                Box(
                    modifier = Modifier
                        .testTag("fab_search_button")
                        .size(64.dp)
                        .themedSurface(CircleShape, p.primary, elevated = true)
                        .semantics {
                            contentDescription = searchLabel
                            role = Role.Button
                        }
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            shell.showUnifiedSearch = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = p.onPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = shell.showDebugOverlay,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = statusBarTop, start = cutoutStart, end = cutoutEnd)
                .padding(horizontal = 12.dp, vertical = 58.dp),
            enter = fadeIn(motionSpec(MotionTokens.DialogPop)) + scaleIn(
                initialScale = 0.94f,
                animationSpec = motionSpec(MotionTokens.DialogPop)
            ),
            exit = fadeOut(motionSpec(MotionTokens.standard()))
        ) {
            DebugOverlay(onDismiss = { shell.showDebugOverlay = false })
        }
        SnackbarHost(
            hostState = deleteSnackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = navBarBottom + 96.dp)
        ) { data ->
            // Undo snackbar follows the theme like the loading rows:
            // Metro square accent, Cyber chamfer, glass rounded,
            // Neo thick border (via the themed surface behind it).
            Box(Modifier.themedLoadingSurface(p)) {
                Snackbar(
                    snackbarData = data,
                    shape = themedLoadingShape(p),
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    contentColor = themedLoadingForeground(p),
                    actionColor = themedLoadingAccent(p),
                    actionContentColor = themedLoadingAccent(p)
                )
            }
        }
        // Cyber: one full-screen CRT pass (scanlines, vignette, boot sweep).
        // Draw-only, so it never intercepts a touch; it composes nothing in other styles.
        CyberOverlay(p)
      }
    }

    // Calendar overlay (issue #601): Calendar left the tab bar; the
    // top-bar icon (and the calendar/tonight deep links) open it
    // full-screen over the shell, reusing CalendarScreen as-is. Back
    // (dialog dismiss) or the back button closes it; opening a title
    // or Discover closes it first so the destination is not buried.
    if (shell.showCalendar && !appLocked) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { shell.showCalendar = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false
            )
        ) {
            ProvideUiScaleDensity {
                LiquidSheetHost(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                start = 8.dp + cutoutStart,
                                end = 8.dp + cutoutEnd,
                                top = 4.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconPillButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                                onClick = { shell.showCalendar = false }
                            )
                        }
                        CalendarScreen(
                            list = vm.items,
                            padding = PaddingValues(
                                bottom = 24.dp,
                                start = cutoutStart,
                                end = cutoutEnd
                            ),
                            onOpen = { item ->
                                shell.showCalendar = false
                                shell.detailId = item.id
                            },
                            onAdd = {
                                shell.editingId = null
                                shell.showForm = true
                            },
                            onDiscover = {
                                shell.showCalendar = false
                                goToTab(NavMapping.PAGE_DISCOVER)
                            },
                            scheduleRefetchState = vm.scheduleRefetchState,
                            comingSoonPeriodicCheck = vm.comingSoonPeriodicCheck,
                            onToggleComingSoonPeriodic =
                                vm::setComingSoonPeriodicCheck,
                            onRefetchComingSoon = vm::refetchComingSoonSchedules,
                            onCancelScheduleRefetch = vm::cancelScheduleRefetch,
                            onConfirmScheduleProposal =
                                vm::confirmScheduleProposal,
                            onDismissScheduleProposal =
                                vm::dismissScheduleProposal,
                            onClearScheduleRefetchResults =
                                vm::clearScheduleRefetchResults
                        )
                    }
                }
            }
        }
    }

    // Unified search (issue #601), opened by the magnifier FAB and the
    // search shortcut/widget. Library rows open the title; external +
    // adds through the same add-from-metadata flow as Discover.
    if (shell.showUnifiedSearch && !appLocked) {
        UnifiedSearchDialog(
            libraryItems = vm.items,
            onSearchExternal = { query -> vm.searchMetadataOutcome(query) },
            onOpenLibraryItem = { item ->
                shell.showUnifiedSearch = false
                shell.detailId = item.id
            },
            onAddExternal = { result -> vm.addFromMetadata(result) },
            onDismiss = { shell.showUnifiedSearch = false }
        )
    }

    // AI assistant (issue #611): full-screen Chat / Plan / History,
    // opened from the sparkle button right of the bell.
    // Once opened, the dialog stays even if the user switches the
    // assistant off inside it (hunt9 M9); the sparkle that opens it
    // is still gated on aiAssistantEnabled.
    if (showAiAssistant && !appLocked) {
        val contextDetailId = shell.detailId ?: lastDetailId
        AiAssistantDialog(
            vm = vm,
            onDismiss = { showAiAssistant = false },
            screenContext = com.seriee.app.data.AiScreenContext(
                tab = listOf("Progress", "Library", "Insights", "Discover")
                    .getOrElse(shell.tab) { "" },
                detailTitle = vm.items.firstOrNull { it.id == contextDetailId }
                    ?.title.orEmpty(),
                detailId = contextDetailId.orEmpty()
            )
        )
    }

    if (shell.showForm && !appLocked) {
        // Keyed on the opened identity: a share arriving while the form
        // is already open must start a fresh prefilled form, not fall
        // into stale rememberSaveable fields from the previous opening.
        key(
            shell.editingId,
            quickAddPrefill?.let { "${it.source}:${it.sourceId}:${it.titleHint}:${it.url.hashCode()}" },
        ) {
            MediaFormDialog(
                initial = shell.editingId?.let { id -> vm.items.find { it.id == id } },
                existing = vm.items,
                prefill = if (shell.editingId == null) quickAddPrefill else null,
                vm = vm,
                onDismiss = {
                    shell.showForm = false
                    quickAddPrefill = null
                },
                onSave = {
                    vm.upsert(it)
                    shell.showForm = false
                    quickAddPrefill = null
                }
            )
        }
    }

    // Poster-following accent (#458): report the open detail's poster to
    // the ViewModel (null when closed or locked, so the accent never
    // follows a title hidden behind the lock gate). Keyed on the poster
    // string itself, so progress edits inside the detail do not
    // re-extract; the ViewModel also caches per poster.
    val posterAccentPoster = if (appLocked) {
        null
    } else {
        shell.detailId?.let { id -> vm.items.find { it.id == id }?.poster }
    }
    LaunchedEffect(posterAccentPoster, vm.posterAccentEnabled) {
        vm.updatePosterAccent(posterAccentPoster)
    }

    shell.detailId?.let { id ->
        val item = vm.items.find { it.id == id }
        if (item != null && !appLocked) {
            DetailDialog(
                item = item,
                onDismiss = { shell.detailId = null },
                onEdit = {
                    shell.detailId = null
                    shell.editingId = item.id
                    shell.showForm = true
                },
                onDelete = {
                    shell.detailId = null
                    deleteWithUndo(item.id)
                },
                onToggleReminder = { vm.toggleReminder(item.id) },
                onTestReminder = { vm.testReminder(item) },
                onUpdateReleaseDate = { newDate ->
                    vm.upsert(
                        com.seriee.app.data.ReleaseSchedules.withManualSchedule(
                            item,
                            com.seriee.app.data.ReleaseSchedule.exact(newDate)
                        ).copy(reminderEnabled = true, reminderOptOut = false)
                    )
                },
                onUpdateRating = { newRating ->
                    vm.upsert(item.copy(rating = newRating))
                },
                onSelectEpisode = { seasonNo, epNo ->
                    vm.setCurrentEpisode(item.id, seasonNo, epNo)
                },
                onEpisodeRating = { seasonNo, epNo, rating ->
                    vm.setEpisodeRating(item.id, seasonNo, epNo, rating)
                },
                onEpisodeNote = { seasonNo, epNo, note ->
                    vm.setEpisodeNote(item.id, seasonNo, epNo, note)
                },
                onAddRewatch = { vm.addRewatch(item.id) },
                onRemoveRewatch = { vm.removeRewatch(item.id) },
                onToggleList = { name -> vm.toggleCustomList(item.id, name) },
                onSetCollection = { name -> vm.setCollection(item.id, name) },
                allCollectionNames = vm.collectionNames(),
                allListNames = vm.customListNames(),
                onToggleNotificationsMuted = { vm.toggleNotificationsMuted(item.id) },
                onSeasonRating = { seasonNo, rating ->
                    vm.setSeasonRating(item.id, seasonNo, rating)
                },
                onUpdateShareComment = { comment -> vm.setShareComment(item.id, comment) },
                onUpdateStatus = { status -> vm.updateStatus(item.id, status) },
                onUpdateLinkedSeason = { season -> vm.setLinkedSeason(item.id, season) },
                animatedPoster = vm.animatedPoster,
                globalPosterLanguage = vm.posterLanguage,
                onUpdatePosterLanguage = { language -> vm.setItemPosterLanguage(item.id, language) },
                onRefetchPoster = { vm.refetchPoster(item.id) },
                onUpdateOngoing = { updated -> vm.upsert(updated) },
                watchHistory = vm.history,
                onAttachEpisodeFile = { seasonNo, epNo, uri, displayName ->
                    vm.upsert(
                        com.seriee.app.data.attachEpisodeFile(
                            item, seasonNo, epNo, uri, displayName
                        )
                    )
                },
                onScanEpisodeFolder = { showFolderScan = true }
            )
        }
    }

    if (shell.showNotifications && !appLocked) {
        NotificationCentreDialog(
            items = vm.items,
            history = vm.history,
            onDismiss = { shell.showNotifications = false },
            onOpen = { id ->
                shell.showNotifications = false
                shell.detailId = id
            }
        )
    }

    if (shell.showBackupRestore && !appLocked) {
        BackupRestoreDialog(
            vm = vm,
            onDismiss = { shell.showBackupRestore = false }
        )
    }

    if (shell.showQrMigration && !appLocked) {
        QrMigrationDialog(
            vm = vm,
            onDismiss = { shell.showQrMigration = false }
        )
    }

    if (shell.showLibraryRecovery && !appLocked) {
        LibraryRecoveryDialog(
            vm = vm,
            onDismiss = { shell.showLibraryRecovery = false },
            onExport = { corruptExportLauncher.launch("seriee-damaged-library.json") }
        )
    }

    if (shell.showAutomation && !appLocked) {
        AutomationRulesDialog(
            vm = vm,
            onDismiss = { shell.showAutomation = false }
        )
    }

    if (shell.showLibraryHealth && !appLocked) {
        LibraryHealthDialog(
            vm = vm,
            onDismiss = { shell.showLibraryHealth = false },
            onOpenTitle = { id ->
                shell.showLibraryHealth = false
                shell.detailId = id
            }
        )
    }

    if (shell.showApiKeys && !appLocked) {
        ApiKeysDialog(
            vm = vm,
            onDismiss = { shell.showApiKeys = false }
        )
    }

    if (shell.showSharedList && !appLocked) {
        SharedListDialog(
            vm = vm,
            onDismiss = { shell.showSharedList = false },
            currentViewIds = sharedListViewIds,
            initialSelectionIds = sharedListPickIds,
            startInEditor = sharedListStartInEditor
        )
    }

    if (showCountdownWidget && !appLocked) {
        CountdownWidgetDialog(
            vm = vm,
            onDismiss = { showCountdownWidget = false }
        )
    }

    if (showContinueReminder && !appLocked) {
        ContinueWatchingReminderDialog(
            vm = vm,
            onDismiss = { showContinueReminder = false }
        )
    }

    if (showFolderScan && !appLocked) {
        EpisodeFolderScanDialog(
            vm = vm,
            onDismiss = { showFolderScan = false }
        )
    }

    if (shell.showImport && !appLocked) {
        ImportSheet(
            vm = vm,
            onDismiss = { shell.showImport = false },
            onViewLibrary = {
                shell.showImport = false
                goToTab(1)
            }
        )
    }

    if (shell.showWatchTogether && !appLocked) {
        WatchTogetherDialog(
            vm = vm,
            onDismiss = { shell.showWatchTogether = false }
        )
    }

    if (vm.showChangelog && !appLocked) {
        ChangelogDialog(
            versionName = vm.currentVersionName,
            onDismiss = { vm.dismissChangelog() }
        )
    }

    if (shell.showThemeStudio && !appLocked) {
        ThemeStudioDialog(
            vm = vm,
            artworkPoster = vm.items.firstOrNull { !it.poster.isNullOrBlank() }?.poster,
            onDismiss = { shell.showThemeStudio = false }
        )
    }

    if (shell.showSpinWheel && !appLocked) {
        // Spin skips snoozed titles (hunt8 area-B low): snooze is
        // "not now", and the wheel reading vm.items ignored it.
        val spinNow = System.currentTimeMillis()
        val spinPrefs = remember {
            context.getSharedPreferences("seriee_progress_ui", 0)
        }
        SpinWheelDialog(
            items = vm.items.filter { item ->
                spinPrefs.getLong("snooze_" + item.id, 0L) <= spinNow
            },
            onDismiss = { shell.showSpinWheel = false },
            onOpen = { id ->
                shell.showSpinWheel = false
                shell.detailId = id
            }
        )
    }

    if (shell.showAbout && !appLocked) {
        AboutDialog(
            versionName = vm.currentVersionName,
            onDismiss = { shell.showAbout = false }
        )
    }

    if (vm.updateInfo != null) {
        if (!appLocked) UpdateAvailableDialog(vm)
    }

    if (!appLocked) {
        pendingCrash?.let { report ->
            CrashErrorDialog(
                report = report,
                onDismiss = { AppLogger.dismissPendingCrash() },
                onOpenOverlay = {
                    AppLogger.dismissPendingCrash()
                    shell.showDebugOverlay = true
                },
                onResetTheme = { vm.resetThemeToDefault() },
                onExportBackup = {
                    crashBackupLauncher.launch(
                        "seriee-safe-backup-${System.currentTimeMillis() / 1000}.json"
                    )
                }
            )
        }
    }
}

/** Issue #88: description line shared by the recovery banner and dialog. */
@Composable
private fun libraryIssueDescription(issue: LibraryLoadIssue?): String = when {
    issue?.unrecoverable == true && issue.quarantinePresent ->
        stringResource(R.string.library_issue_desc_unrecoverable)
    issue?.unrecoverable == true ->
        stringResource(R.string.library_issue_desc_unrecoverable_no_copy)
    (issue?.skippedEntries ?: 0) > 0 ->
        stringResource(R.string.library_issue_desc_partial, issue?.skippedEntries ?: 0)
    else -> stringResource(R.string.library_issue_desc_kept)
}

/**
 * Write-behind failure banner: a queued save exhausted its automatic
 * retries, so the newest changes exist only in memory. Non-blocking
 * and persistent until a retry (manual here, or the next save) lands;
 * announced politely to TalkBack.
 */
@Composable
private fun WriteFailureBanner(
    modifier: Modifier = Modifier,
    onRetry: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .themedLoadingSurface(p)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(
            Icons.Filled.WarningAmber,
            contentDescription = null,
            tint = if (p.isMetro) p.onAccent else p.dangerForeground,
            modifier = Modifier.size(20.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.write_save_failed_title),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = themedLoadingForeground(p)
            )
            Text(
                stringResource(R.string.write_save_failed_desc),
                fontSize = 11.sp,
                color = themedLoadingMuted(p),
                lineHeight = 14.sp
            )
        }
        Button(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = 48.dp),
            shape = themedLoadingShape(p),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (p.isMetro) p.bg else p.accent,
                contentColor = if (p.isMetro) p.text else p.onAccent
            )
        ) {
            Text(
                stringResource(R.string.retry),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

/**
 * Issue #88: persistent warning shown while a damaged stored library awaits
 * recovery. It has no dismiss button on purpose — it clears only when the
 * quarantined payload is restored, or discarded after confirmation.
 */
@Composable
private fun LibraryIssueBanner(
    issue: LibraryLoadIssue,
    modifier: Modifier = Modifier,
    onRecover: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .themedSurface(
                RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp),
                p.card
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(
            Icons.Filled.WarningAmber,
            contentDescription = null,
            tint = p.accentForeground,
            modifier = Modifier.size(20.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.library_issue_title),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = p.text
            )
            Text(
                libraryIssueDescription(issue),
                fontSize = 11.sp,
                color = p.muted,
                lineHeight = 14.sp
            )
        }
        Button(
            onClick = onRecover,
            modifier = Modifier.heightIn(min = 48.dp),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = p.accent,
                contentColor = p.onAccent
            )
        ) {
            Text(
                stringResource(R.string.library_issue_action),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

/**
 * Quarantine recovery screen (issues #88, #385): every quarantined
 * entry listed with title/date/size/recoverability and per-entry
 * restore, export/share and discard, plus the whole-payload bulk
 * actions. The banner clears only when nothing remains quarantined.
 */
@Composable
private fun LibraryRecoveryDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit,
    onExport: () -> Unit
) {
    val context = LocalContext.current
    val p = LocalPalette.current
    // Captured via stringResource so callbacks stay configuration-aware
    // (LocalContextGetResourceValueCall lint).
    val exportedMsg = stringResource(R.string.library_recovery_exported)
    val exportFailedMsg = stringResource(R.string.library_recovery_export_failed)
    val entryRestoredMsg = stringResource(R.string.library_recovery_entry_restored)
    val restoreFailedMsg = stringResource(R.string.library_recovery_restore_failed)
    val shareTitle = stringResource(R.string.library_recovery_entry_share)
    val shareSubject = stringResource(R.string.library_recovery_entry_share_subject)
    val shareFailedMsg = stringResource(R.string.library_recovery_entry_share_failed)
    var confirmDiscard by remember { mutableStateOf(false) }
    var discardEntry by remember { mutableStateOf<QuarantineEntry?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    // Parsing every quarantined payload runs strict+lenient decoders per
    // entry — IO work, loaded into state instead of during composition.
    var entries by remember { mutableStateOf(emptyList<QuarantineEntry>()) }
    LaunchedEffect(refreshTick, vm.libraryLoadIssue) {
        entries = withContext(Dispatchers.IO) { vm.quarantineEntries() }
    }
    val exportScope = rememberCoroutineScope()
    var exportEntry by remember { mutableStateOf<QuarantineEntry?>(null) }
    val entryExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val entry = exportEntry
        exportEntry = null
        if (uri != null && entry != null) {
            exportScope.launch {
                val msg = vm.exportQuarantineEntry(context, uri, entry).fold(
                    onSuccess = { exportedMsg },
                    onFailure = { exportFailedMsg }
                )
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    discardEntry?.let { entry ->
        AlertDialog(
            shape = themedMenuShape(p),
            containerColor = p.popupContainerColor(),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { discardEntry = null },
            title = { Text(stringResource(R.string.library_recovery_discard_entry_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.library_recovery_discard_entry_desc,
                        entry.title ?: stringResource(R.string.library_recovery_untitled)
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    exportScope.launch {
                        vm.discardQuarantineEntry(entry)
                        discardEntry = null
                        refreshTick++
                        if (vm.libraryLoadIssue == null) onDismiss()
                    }
                }) { Text(stringResource(R.string.discard)) }
            },
            dismissButton = {
                TextButton(onClick = { discardEntry = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
        return
    }
    if (confirmDiscard) {
        AlertDialog(
            shape = themedMenuShape(p),
            containerColor = p.popupContainerColor(),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.library_recovery_discard_confirm_title)) },
            text = { Text(stringResource(R.string.library_recovery_discard_confirm_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.discardQuarantinedData()
                    confirmDiscard = false
                    onDismiss()
                }) {
                    Text(stringResource(R.string.discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
        return
    }
    AlertDialog(
        shape = themedMenuShape(p),
        containerColor = p.popupContainerColor(),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_recovery_title)) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 460.dp)) {
                item {
                    Text(
                        libraryIssueDescription(vm.libraryLoadIssue),
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
                if (entries.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.library_recovery_entries, entries.size),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.text
                        )
                    }
                    items(entries, key = { it.key }) { entry ->
                        Spacer(Modifier.height(8.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .themedSurface(RoundedCornerShape(12.dp), p.card)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                entry.title
                                    ?: stringResource(R.string.library_recovery_untitled),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val slotLabel = stringResource(
                                if (entry.slot == QuarantineSlot.Library) {
                                    R.string.library_recovery_slot_library
                                } else {
                                    R.string.library_recovery_slot_history
                                }
                            )
                            val stateLabel = stringResource(
                                when (entry.state) {
                                    QuarantineEntryState.Recoverable ->
                                        R.string.library_recovery_state_recoverable
                                    QuarantineEntryState.Repairable ->
                                        R.string.library_recovery_state_repairable
                                    QuarantineEntryState.RawOnly ->
                                        R.string.library_recovery_state_raw
                                }
                            )
                            val dateLabel = entry.dateMs?.let {
                                DateFormat.getDateInstance(DateFormat.MEDIUM)
                                    .format(Date(it))
                            }
                            Text(
                                listOfNotNull(
                                    slotLabel,
                                    stateLabel,
                                    dateLabel,
                                    stringResource(
                                        R.string.library_recovery_size,
                                        entry.sizeBytes
                                    )
                                ).joinToString(" · "),
                                fontSize = 11.sp,
                                color = p.muted,
                                lineHeight = 15.sp
                            )
                            Row {
                                if (entry.state != QuarantineEntryState.RawOnly) {
                                    TextButton(onClick = {
                                        vm.restoreQuarantineEntry(entry) { ok ->
                                            val msg = if (ok) {
                                                entryRestoredMsg
                                            } else {
                                                restoreFailedMsg
                                            }
                                            Toast.makeText(
                                                context, msg, Toast.LENGTH_LONG
                                            ).show()
                                            refreshTick++
                                            if (vm.libraryLoadIssue == null) onDismiss()
                                        }
                                    }) {
                                        Text(
                                            stringResource(
                                                R.string.library_recovery_entry_restore
                                            )
                                        )
                                    }
                                }
                                TextButton(onClick = {
                                    exportEntry = entry
                                    entryExportLauncher.launch(
                                        "seriee-quarantine-entry.json"
                                    )
                                }) {
                                    Text(stringResource(R.string.library_recovery_entry_export))
                                }
                                TextButton(onClick = {
                                    // Share a file, not EXTRA_TEXT: whole-slot
                                    // payloads can exceed the Binder limit and
                                    // the chooser would fail silently.
                                    exportScope.launch {
                                        val file = withContext(Dispatchers.IO) {
                                            runCatching {
                                                ShareFiles.uniqueFile(
                                                    File(context.cacheDir, "shared"),
                                                    "seriee-quarantine-entry",
                                                    "json",
                                                ).apply { writeText(entry.raw) }
                                            }.getOrNull()
                                        }
                                        if (file == null) {
                                            Toast.makeText(
                                                context, shareFailedMsg, Toast.LENGTH_LONG,
                                            ).show()
                                        } else {
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                file,
                                            )
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/json"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                putExtra(Intent.EXTRA_SUBJECT, shareSubject)
                                                clipData = ClipData.newUri(context.contentResolver, file.name, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            runCatching {
                                                context.startActivity(
                                                    com.seriee.app.shareChooser(send, shareTitle)
                                                )
                                            }.onFailure {
                                                Toast.makeText(
                                                    context, shareFailedMsg, Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    }
                                }) {
                                    Text(stringResource(R.string.library_recovery_entry_share))
                                }
                                TextButton(onClick = { discardEntry = entry }) {
                                    Text(stringResource(R.string.discard))
                                }
                            }
                        }
                    }
                }
                if (vm.libraryLoadIssue?.quarantinePresent == true) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = onExport) {
                            Text(stringResource(R.string.library_recovery_export))
                        }
                    }
                }
                item {
                    TextButton(onClick = { confirmDiscard = true }) {
                        Text(stringResource(R.string.library_recovery_discard))
                    }
                }
            }
        },
        confirmButton = {
            if (vm.libraryLoadIssue?.quarantinePresent == true) {
                TextButton(onClick = {
                    vm.restoreFromQuarantine { restored ->
                        val msg = if (restored > 0) {
                            context.getString(R.string.library_recovery_restored, restored)
                        } else {
                            context.getString(R.string.library_recovery_restore_failed)
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        refreshTick++
                        if (restored > 0 && vm.libraryLoadIssue == null) onDismiss()
                    }
                }) {
                    Text(stringResource(R.string.library_recovery_restore))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

/**
 * In-app update flow (#598): offer with summarized changelog, themed
 * download screen, verified ready-to-install state. Every component
 * routes through the themed surface/hero tokens and PrimaryButton, so
 * shape, border, shadow and glass/flat/neon follow the active theme
 * family (standing design rule).
 */
@Composable
private fun UpdateAvailableDialog(vm: SerieeViewModel) {
    val info = vm.updateInfo ?: return
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val p = LocalPalette.current
    val download = vm.updateDownload
    val phase = download.phase
    val busy = download.running
    val ready = phase == UpdateDownloadPhase.Ready ||
        phase == UpdateDownloadPhase.BackupFailed

    fun installNow() {
        val file = vm.pendingUpdateInstall ?: return
        val install = UpdateDownloader(context.applicationContext).installIntent(file)
        val started = install != null &&
            runCatching { context.startActivity(install) }.isSuccess
        if (!started && UpdateChecker.isTrustedUpdateUrl(info.pageUrl)) {
            runCatching { uriHandler.openUri(info.pageUrl) }
        }
        vm.consumePendingUpdateInstall()
        UpdateNotification.cancel(context.applicationContext)
        vm.dismissUpdate()
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (!busy) vm.dismissUpdate() }
    ) {
        ProvideUiScaleDensity {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .themedSurface(SerieeShape.sheet, p.popupContainerColor(), elevated = true)
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Logo badge: hero surface so Neo/Metro/Cyber stay flat
                // with their border/shadow/chamfer, Glass/Classic keep
                // the gradient.
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .then(
                            if (ready) {
                                Modifier.themedSurface(
                                    SerieeShape.pill, p.success, elevated = true
                                )
                            } else {
                                Modifier.themedHeroSurface(SerieeShape.pill)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (ready) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = p.onPrimary,
                            modifier = Modifier.size(40.dp)
                        )
                    } else {
                        Text(
                            "S",
                            fontSize = 38.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.onPrimaryAccent
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(
                        when {
                            ready -> R.string.update_ready_title
                            busy -> R.string.update_downloading_title
                            else -> R.string.update_dialog_title
                        }
                    ),
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(
                        R.string.update_version_arrow,
                        vm.currentVersionName,
                        info.version
                    ),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.accentForeground,
                    textAlign = TextAlign.Center
                )
                if (!ready && !busy) {
                    info.apkSizeBytes?.let { size ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(
                                if (vm.updateWifiOnly) {
                                    R.string.update_size_wifi
                                } else {
                                    R.string.update_size_only
                                },
                                formatDownloadSize(size)
                            ),
                            fontSize = 13.sp,
                            color = p.muted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))

                when {
                    busy -> {
                        val fraction = downloadFraction(download.done, download.total)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                stringResource(
                                    when (phase) {
                                        UpdateDownloadPhase.Verifying ->
                                            R.string.update_verifying
                                        UpdateDownloadPhase.BackingUp ->
                                            R.string.update_backing_up
                                        else -> R.string.update_in_progress
                                    }
                                ),
                                fontSize = 13.sp,
                                color = p.muted
                            )
                            if (phase == UpdateDownloadPhase.Downloading &&
                                download.total > 0
                            ) {
                                Text(
                                    "${(fraction * 100).roundToInt()}%",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.text
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        // Themed progress track/fill instead of the stock
                        // Material indicator, which ignores the theme.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .themedSurface(SerieeShape.pill, p.chip)
                        ) {
                            if (download.total > 0 &&
                                phase == UpdateDownloadPhase.Downloading
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                                        .height(10.dp)
                                        .themedSurface(SerieeShape.pill, p.primary)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        val eta = UpdatePolicy.etaSeconds(
                            download.done,
                            download.total,
                            System.currentTimeMillis() - download.startedAtMs
                        )
                        Text(
                            buildString {
                                append(
                                    stringResource(
                                        R.string.update_download_progress,
                                        formatDownloadSize(download.done),
                                        if (download.total > 0) {
                                            formatDownloadSize(download.total)
                                        } else {
                                            "…"
                                        }
                                    )
                                )
                                if (eta != null) {
                                    append(" · ")
                                    append(
                                        if (eta < 60) {
                                            stringResource(
                                                R.string.update_eta_seconds, eta.toInt()
                                            )
                                        } else {
                                            stringResource(
                                                R.string.update_eta_minutes,
                                                (eta / 60).toInt().coerceAtLeast(1)
                                            )
                                        }
                                    )
                                }
                            },
                            fontSize = 13.sp,
                            color = p.muted,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.update_leave_note),
                            fontSize = 12.sp,
                            color = p.muted,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(18.dp))
                        TextButton(onClick = {
                            vm.cancelUpdateDownload()
                            UpdateNotification.cancel(context.applicationContext)
                        }) {
                            Text(
                                stringResource(R.string.cancel),
                                color = p.accentForeground
                            )
                        }
                    }
                    ready -> {
                        Text(
                            stringResource(
                                if (download.checksumVerified) {
                                    R.string.update_ready_verified
                                } else {
                                    R.string.update_ready_signature_only
                                }
                            ),
                            fontSize = 14.sp,
                            color = p.muted,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        if (download.backupDone) {
                            Text(
                                stringResource(R.string.update_backup_done),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.successForeground,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Text(
                                stringResource(R.string.update_backup_failed),
                                fontSize = 13.sp,
                                color = p.warningForeground,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        val canInstall = android.os.Build.VERSION.SDK_INT <
                            android.os.Build.VERSION_CODES.O ||
                            context.packageManager.canRequestPackageInstalls()
                        if (!canInstall) {
                            Text(
                                stringResource(R.string.update_install_permission),
                                fontSize = 13.sp,
                                color = p.muted,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            PrimaryButton(
                                text = stringResource(
                                    R.string.update_install_permission_button
                                ),
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                android.provider.Settings
                                                    .ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                android.net.Uri.parse(
                                                    "package:${context.packageName}"
                                                )
                                            )
                                        )
                                    }
                                }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        PrimaryButton(
                            text = stringResource(
                                if (download.backupDone) {
                                    R.string.update_install_now
                                } else {
                                    R.string.update_install_anyway
                                }
                            ),
                            onClick = { installNow() }
                        )
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { vm.dismissUpdate() }) {
                            Text(
                                stringResource(R.string.update_later),
                                color = p.accentForeground
                            )
                        }
                    }
                    else -> {
                        if (download.wifiBlocked) {
                            Text(
                                stringResource(R.string.update_wifi_blocked),
                                fontSize = 13.sp,
                                color = p.warningForeground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                        } else if (download.verificationFailed) {
                            Text(
                                stringResource(R.string.update_verification_failed),
                                fontSize = 13.sp,
                                color = p.dangerForeground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                        } else if (download.failed) {
                            Text(
                                stringResource(R.string.update_download_failed),
                                fontSize = 13.sp,
                                color = p.dangerForeground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        val groups = remember(info.notes) {
                            UpdatePolicy.summarizeNotes(info.notes)
                        }
                        if (groups.isEmpty()) {
                            Text(
                                stringResource(R.string.update_notes_empty),
                                fontSize = 14.sp,
                                color = p.muted,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                groups.forEach { group ->
                                    Text(
                                        stringResource(
                                            when (group.kind) {
                                                UpdateNoteGroup.Kind.New ->
                                                    R.string.update_notes_new
                                                UpdateNoteGroup.Kind.Fixes ->
                                                    R.string.update_notes_fixes
                                                UpdateNoteGroup.Kind.Other ->
                                                    R.string.update_notes_other
                                            }
                                        ),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.accentForeground
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    group.items.forEach { item ->
                                        Text(
                                            "• $item",
                                            fontSize = 14.sp,
                                            lineHeight = 20.sp,
                                            color = p.text,
                                            modifier = Modifier.padding(bottom = 4.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(
                            text = stringResource(R.string.update_download_install),
                            onClick = {
                                if (info.apkUrl == null) {
                                    if (UpdateChecker.isTrustedUpdateUrl(info.pageUrl)) {
                                        runCatching { uriHandler.openUri(info.pageUrl) }
                                    }
                                    vm.dismissUpdate()
                                } else {
                                    vm.startUpdateDownload(context)
                                }
                            }
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = { vm.laterUpdate() }) {
                                Text(
                                    stringResource(R.string.update_later),
                                    color = p.accentForeground
                                )
                            }
                            TextButton(onClick = { vm.skipUpdateVersion() }) {
                                Text(
                                    stringResource(R.string.update_skip_version),
                                    color = p.muted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Top inset clearing both the status bar and a taller punch-hole cutout
 * (issue #189). Pure so the max() contract is unit-testable.
 */
internal fun cutoutAwareTop(statusBar: Dp, cutout: Dp): Dp = maxOf(statusBar, cutout)

@Composable
internal fun cutoutAwareTopPadding(): Dp = cutoutAwareTop(
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
    WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
)

/** Landscape side-cutout insets (punch-hole on the left/right edge). */
@Composable
internal fun displayCutoutStartPadding(): Dp =
    WindowInsets.displayCutout.asPaddingValues()
        .calculateStartPadding(LocalLayoutDirection.current)

@Composable
internal fun displayCutoutEndPadding(): Dp =
    WindowInsets.displayCutout.asPaddingValues()
        .calculateEndPadding(LocalLayoutDirection.current)

/**
 * Height the page inset reserves for the banner slot (issue #189): the
 * 2.dp gap under the top bar, the banner itself, and an 8.dp gap above
 * the first content row. Before the first measurement lands an estimate
 * is reserved so content does not jump under the banner for a frame.
 */
internal fun bannerReserveHeight(visible: Boolean, measuredHeight: Dp): Dp =
    if (!visible) 0.dp
    else (if (measuredHeight > 0.dp) measuredHeight else 64.dp) + 10.dp

@Composable
private fun SerieeTopBar(
    vm: SerieeViewModel,
    onOpenCalendar: () -> Unit = {},
    onOpenNotifications: () -> Unit,
    onOpenAiAssistant: () -> Unit = {},
    onOpenBackupRestore: () -> Unit,
    onOpenQrMigration: () -> Unit,
    onOpenLibraryHealth: () -> Unit,
    onOpenApiKeys: () -> Unit,
    onOpenCountdownWidget: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenWatchTogether: () -> Unit,
    onOpenSharedList: () -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenAbout: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenAutomation: () -> Unit,
    onOpenFolderScan: () -> Unit,
    onOpenContinueReminder: () -> Unit = {},
) {
    val p = LocalPalette.current
    // Saveable (hunt5): plain remember closed Settings/Look & Feel on
    // every rotation; the menus now reopen where the user left them.
    var optionsMenu by rememberSaveable { mutableStateOf(false) }
    var themeMenu by rememberSaveable { mutableStateOf(false) }

    // Narrow widths (#166, e.g. 125% display size on a 360dp phone =
    // ~288dp logical): tighten padding/gaps and let the wordmark
    // ellipsize so the three action buttons never clip. Button hit
    // areas themselves are unchanged.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 340.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Cutout-aware (issue #189): with the status bar hidden its
            // inset is 0, but a taller punch-hole must still clear the
            // bar; in landscape the side cutout insets it horizontally.
            // Narrow widths keep the tightened horizontal padding (#166).
            .padding(
                top = cutoutAwareTopPadding(),
                start = (if (compact) 8.dp else 14.dp) + displayCutoutStartPadding(),
                end = (if (compact) 8.dp else 14.dp) + displayCutoutEndPadding()
            )
            .padding(vertical = 6.dp)
            // Metro has no chrome: the header sits straight on the canvas.
            .then(if (p.isMetro) Modifier else Modifier.glassChrome(p, RoundedCornerShape(28.dp)))
            .height(if (p.isMetro) 60.dp else 58.dp)
            .padding(horizontal = if (p.isMetro) 4.dp else if (compact) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val logoShape = if (p.isNeoBrutalist) RoundedCornerShape(6.dp) else RoundedCornerShape(13.dp)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(logoShape)
                    .then(
                        if (p.isNeoBrutalist) {
                            Modifier
                                .background(NeoBrutalistColors.Yellow)
                                .border(2.dp, p.border, logoShape)
                        } else if (p.isCyber) {
                            Modifier
                                .background(p.chip)
                                .border(1.5.dp, p.accentForeground, logoShape)
                        } else if (p.isMetro) {
                            // Metro is flat: solid accent tile, no gradient.
                            Modifier.background(p.accent)
                        } else {
                            Modifier
                                .background(Brush.linearGradient(listOf(p.primaryGradientFill, p.accentGradientFill)))
                                .then(
                                    if (p.isGlass) Modifier.border(0.75.dp, Color.White.copy(alpha = 0.5f), logoShape)
                                    else Modifier
                                )
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_seriee_mark),
                    contentDescription = null,
                    tint = when {
                        p.isNeoBrutalist -> NeoBrutalistColors.Black
                        p.isCyber -> p.accent
                        p.isMetro -> p.onAccent
                        else -> p.onPrimaryAccent
                    },
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(if (compact) 6.dp else 10.dp))
            if (p.isCyber) {
                // Terminal prompt wordmark: SERIEE with a block cursor that blinks a few times, then rests.
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "SERIEE",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        style = TextStyle(
                            color = p.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.sp
                        )
                    )
                    Spacer(Modifier.width(4.dp))
                    CyberCursor(color = p.accentForeground, width = 8.dp, height = 16.dp)
                }
            } else {
            Text(
                "Seriee",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
                style = if (p.isMetro) {
                    TextStyle(
                        color = p.text,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Light
                    )
                } else if (p.isNeoBrutalist) {
                    TextStyle(
                        color = p.text,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                } else {
                    TextStyle(
                        brush = Brush.horizontalGradient(listOf(p.text, p.accent)),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
        ) {
            IconPillButton(
                icon = Icons.Filled.Notifications,
                contentDescription = stringResource(R.string.notification_centre_title),
                onClick = onOpenNotifications
            )
            // AI assistant (issue #611): right of the bell, per Egi.
            // Hidden by default; only appears while Settings ->
            // Automation -> Use assistant is on (Egi, 2026-12-30).
            if (vm.aiAssistantEnabled) {
                IconPillButton(
                    icon = Icons.Filled.AutoAwesome,
                    contentDescription = stringResource(R.string.ai_assistant_title),
                    onClick = onOpenAiAssistant
                )
            }
            // Calendar (issue #601): left of Look & Feel, since Calendar
            // is no longer a bottom tab.
            IconPillButton(
                icon = Icons.Filled.CalendarMonth,
                contentDescription = stringResource(R.string.nav_calendar),
                onClick = onOpenCalendar
            )
            Box {
                IconPillButton(
                    icon = Icons.Filled.Palette,
                    contentDescription = stringResource(R.string.theme),
                    onClick = { themeMenu = true }
                )
                SerieeThemeMenu(
                    vm = vm,
                    expanded = themeMenu,
                    onDismiss = { themeMenu = false },
                    onOpenStudio = onOpenThemeStudio
                )
            }
            Box {
                IconPillButton(
                    icon = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.more_options),
                    onClick = { optionsMenu = true }
                )
                SerieeOverflowMenu(
                    vm = vm,
                    expanded = optionsMenu,
                    onDismiss = { optionsMenu = false },
                    onBackupRestore = onOpenBackupRestore,
                    onQrMigration = onOpenQrMigration,
                    onLibraryHealth = onOpenLibraryHealth,
                    onApiKeys = onOpenApiKeys,
                    onCountdownWidget = onOpenCountdownWidget,
                    onImport = onOpenImport,
                    onWatchTogether = onOpenWatchTogether,
                    onSharedList = onOpenSharedList,
                    onFolderScan = onOpenFolderScan,
                    onChangelog = onOpenChangelog,
                    onAbout = onOpenAbout,
                    onCheckUpdates = onCheckUpdates,
                    onAutomation = onOpenAutomation,
                    onContinueReminder = onOpenContinueReminder,
                    onOpenLookAndFeel = {
                        optionsMenu = false
                        themeMenu = true
                    }
                )
            }
        }
    }
    }
}

/**
 * Reports only the fraction of the content's natural width (measured
 * unbounded) that fits in the incoming constraints, so a label can be
 * revealed progressively without re-measuring its text. [fraction] is read in
 * the layout phase, so the reveal can follow a gesture without recomposing.
 * Pair with clipToBounds + a graphicsLayer alpha for a smooth reveal.
 */
private fun Modifier.revealWidth(fraction: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxWidth = Constraints.Infinity))
    val available = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
    val width = (placeable.width * fraction().coerceIn(0f, 1f)).roundToInt()
        .coerceAtMost(available)
    layout(width, placeable.height) {
        placeable.placeRelative(0, 0)
    }
}

/**
 * Measures [extraPx] taller than the incoming constraints while still
 * reporting the original height, so the extra strip hangs off the bottom.
 * Used to keep a pager covering the screen when it is translated up.
 */
private fun Modifier.tallerBy(extraPx: Float): Modifier = layout { measurable, constraints ->
    val extra = extraPx.roundToInt().coerceAtLeast(0)
    val maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + extra else constraints.maxHeight
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = maxHeight))
    layout(placeable.width, if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height) {
        placeable.placeRelative(0, 0)
    }
}

/** Slot weight per tab: 1 at rest, 2 on the page the pager is sitting on. */
private fun navSlotWeights(position: Float, count: Int): FloatArray =
    // Active expansion is capped at 0.55 (was 1.0) so inactive slots get
    // closer to the 48dp touch target (#186). The center Add slot
    // (issue #601) is not a page: it keeps a fixed wider weight for the
    // raised add tile and never expands. Library <-> Insights
    // crosses it, so those two slots trade expansion at half slope
    // across the crossing — the total weight (and thus every slot
    // width) stays constant instead of breathing mid-swipe.
    FloatArray(count) { i ->
        if (i == NavMapping.SLOT_ADD) {
            1.45f
        } else {
            val crossing = (i == 1 || i == 3) && position in 1f..3f
            val distance = abs(position - i) / if (crossing) 2f else 1f
            1f + 0.55f * (1f - distance).coerceIn(0f, 1f)
        }
    }

/** How far a single tab label is revealed, 0..1. */
private fun navLabelReveal(position: Float, index: Int): Float =
    (1f - abs(position - index)).coerceIn(0f, 1f)

/**
 * Slot widths for the nav bar: every slot first gets its minimum
 * touch width (48dp tabs, 58dp Add tile — hunt9 M6), the remaining
 * width is distributed by [weights]. When even the minimums do not
 * fit they scale down proportionally. Shared by the layout and the
 * indicator drawing so the pill can never drift from the slots.
 */
internal fun navSlotWidthsPx(
    totalWidthPx: Float,
    weights: FloatArray,
    minWidthsPx: FloatArray,
): FloatArray {
    if (weights.isEmpty() || totalWidthPx <= 0f) return FloatArray(weights.size)
    val minTotal = minWidthsPx.sum()
    if (minTotal >= totalWidthPx) {
        val scale = totalWidthPx / minTotal.coerceAtLeast(1f)
        return FloatArray(weights.size) { minWidthsPx[it] * scale }
    }
    val remaining = totalWidthPx - minTotal
    val totalWeight = weights.sum().coerceAtLeast(1f)
    return FloatArray(weights.size) { i ->
        minWidthsPx[i] + remaining * weights[i] / totalWeight
    }
}

/** Minimum slot widths in px: 48dp per tab, 58dp for the Add tile. */
private fun navMinSlotWidthsPx(count: Int, density: androidx.compose.ui.unit.Density): FloatArray =
    FloatArray(count) { i ->
        with(density) {
            (if (i == NavMapping.SLOT_ADD) NAV_ADD_BUTTON_SIZE_DP else 48f).dp.toPx()
        }
    }

/**
 * Places the tabs in slots whose widths follow the pager position. The
 * position is read in the measure pass: a swipe re-lays the bar out without
 * recomposing it or re-measuring any label text.
 */
@Composable
private fun NavSlots(
    count: Int,
    position: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val pos = position().coerceIn(0f, (count - 1).toFloat())
        val weights = navSlotWeights(pos, count)
        val widthsPx = navSlotWidthsPx(
            width.toFloat(), weights, navMinSlotWidthsPx(count, density)
        )
        val widths = IntArray(count) { i -> widthsPx[i].roundToInt().coerceAtLeast(0) }
        var remainder = width - widths.sum()
        var i = count - 1
        while (remainder != 0 && i >= 0) {
            val next = (widths[i] + remainder).coerceAtLeast(0)
            remainder -= (next - widths[i])
            widths[i] = next
            i--
        }
        val placeables = measurables.mapIndexed { i, measurable ->
            measurable.measure(
                constraints.copy(
                    minWidth = widths[i].coerceAtLeast(0),
                    maxWidth = widths[i].coerceAtLeast(0)
                )
            )
        }
        layout(width, constraints.maxHeight) {
            var x = 0
            placeables.forEachIndexed { i, placeable ->
                placeable.placeRelative(x, 0)
                x += widths[i]
            }
        }
    }
}

/**
 * Center Add button geometry (owner request): no visible "Add" label,
 * the tile is larger than the other tab buttons (58dp vs the 52dp bar
 * content / 48dp active pill) and raised so its top edge protrudes
 * above the tab bar container. TalkBack still announces it via the
 * add-button styles' own content description.
 */
internal const val NAV_ADD_BUTTON_SIZE_DP = 58f
internal const val NAV_ADD_BUTTON_RAISE_DP = 11f
internal const val NAV_BAR_CONTENT_HEIGHT_DP = 52f
internal const val NAV_BAR_VERTICAL_PADDING_DP = 5f

/** How far the raised Add tile sticks out above the bar's top edge. */
internal fun navAddButtonProtrusionDp(): Float =
    NAV_ADD_BUTTON_SIZE_DP / 2f + NAV_ADD_BUTTON_RAISE_DP -
        (NAV_BAR_CONTENT_HEIGHT_DP / 2f + NAV_BAR_VERTICAL_PADDING_DP)

@Composable
private fun SerieeNavBar(
    // Position in nav-slot space (NavMapping.slotPosition), not pager
    // pages: the Add slot sits between Library and Insights.
    pagerPositionProvider: () -> Float,
    onSelect: (Int) -> Unit,
    onTabPressed: (Int) -> Unit,
    fabStyle: com.seriee.app.data.FabStyle,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    // Slot order (issue #601): Progress, Library, Add, Insights,
    // Discover. The Add entry's icon/label are only placeholders for
    // the slot list — it renders the chosen add-button style instead.
    val items = listOf(
        Icons.Filled.Timeline to stringResource(R.string.nav_progress),
        Icons.Filled.VideoLibrary to stringResource(R.string.nav_library),
        Icons.Filled.Add to stringResource(R.string.add),
        Icons.Filled.Insights to stringResource(R.string.nav_insights),
        Icons.Filled.Explore to stringResource(R.string.nav_discover)
    )
    val maxPosition = (items.size - 1).toFloat()
    // Cap the active label's effective size past font scale 1.3: at font
    // 2.0 / 125% display size the revealed label hard-clipped inside its
    // slot instead of fitting (#386).
    val navFontScale = LocalDensity.current.fontScale
    val navLabelScale = cappedLabelScale(navFontScale)
    val activeIndex by remember(items.size) {
        derivedStateOf {
            val rounded = pagerPositionProvider().roundToInt()
                .coerceIn(0, items.lastIndex)
            // The Add slot is never the active tab: mid-crossing the
            // rounded position can land on it, so fall to the nearer
            // page slot instead of tinting Add as selected.
            if (rounded == NavMapping.SLOT_ADD) {
                if (pagerPositionProvider() < NavMapping.SLOT_ADD) 1 else 3
            } else rounded
        }
    }

    Box(modifier = modifier) {
        // Bar surface as its own layer: glassChrome clips to the bar
        // shape, and the raised center Add tile must protrude above
        // that shape instead of being cut off by it.
        Box(
            Modifier
                .matchParentSize()
                .glassChrome(p, if (p.isCyber) RoundedCornerShape(22.dp) else CircleShape)
        )
        Box(
            Modifier
                .padding(horizontal = 6.dp, vertical = NAV_BAR_VERTICAL_PADDING_DP.dp)
                .fillMaxWidth()
                .height(NAV_BAR_CONTENT_HEIGHT_DP.dp)
        ) {
            // Single source of motion: the pager position itself. Slot widths,
            // the pill and the label reveals are all pure functions of it, so
            // nothing can drift out of sync. The position is read in the
            // measure/draw phases below, so a swipe never recomposes this bar
            // or re-measures its label text.
            val navDensity = LocalDensity.current
            val navRtl = LocalLayoutDirection.current ==
                androidx.compose.ui.unit.LayoutDirection.Rtl
            val indicatorShape = when {
                p.isNeoBrutalist -> RoundedCornerShape(6.dp)
                p.isCyber -> RoundedCornerShape(10.dp)
                else -> CircleShape
            }
            // The pill is drawn, never scaled: its capsule corners stay perfectly
            // round at any width, filled with the theme's primary colour.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .drawBehind {
                        val padPx = 2.dp.toPx()
                        val pos = pagerPositionProvider().coerceIn(0f, maxPosition)
                        val weights = navSlotWeights(pos, items.size)
                        // Same minimum-width geometry as NavSlots,
                        // mirrored in RTL where placeRelative flips
                        // the slots (hunt9 M5/M6).
                        val slotWidths = navSlotWidthsPx(
                            size.width, weights,
                            navMinSlotWidthsPx(items.size, navDensity)
                        )
                        fun leftEdgePx(k: Int): Float {
                            var s = 0f
                            for (j in 0 until k) s += slotWidths[j]
                            return s
                        }
                        val i0 = pos.toInt().coerceIn(0, items.lastIndex)
                        val i1 = (i0 + 1).coerceAtMost(items.lastIndex)
                        val frac = (pos - i0).coerceIn(0f, 1f)
                        val slotPx = (lerp(slotWidths[i0], slotWidths[i1], frac) - 2 * padPx).coerceAtLeast(0f)
                        val logicalLeftPx = lerp(leftEdgePx(i0), leftEdgePx(i1), frac) + padPx
                        val leftPx = if (navRtl) {
                            size.width - logicalLeftPx - slotPx
                        } else {
                            logicalLeftPx
                        }
                        val heightPx = (size.height - 2 * padPx).coerceAtLeast(0f)
                        val radius = when {
                            p.isMetro -> 0f
                            p.isNeoBrutalist -> 6.dp.toPx()
                            else -> heightPx / 2f
                        }
                        val rectSize = Size(slotPx, heightPx)
                        val topLeft = Offset(leftPx, padPx)
                        val corner = CornerRadius(radius, radius)
                        if (p.isCyber) {
                            // A chamfered neon slab: top-start and bottom-end corners cut.
                            val cut = minOf(heightPx * 0.38f, slotPx / 3f)
                            val right = leftPx + slotPx
                            val bottom = padPx + heightPx
                            val slab = Path().apply {
                                if (navRtl) {
                                    // Chamfers stay at top-start /
                                    // bottom-end in RTL too.
                                    moveTo(leftPx, padPx)
                                    lineTo(right - cut, padPx)
                                    lineTo(right, padPx + cut)
                                    lineTo(right, bottom)
                                    lineTo(leftPx + cut, bottom)
                                    lineTo(leftPx, bottom - cut)
                                } else {
                                    moveTo(leftPx + cut, padPx)
                                    lineTo(right, padPx)
                                    lineTo(right, bottom - cut)
                                    lineTo(right - cut, bottom)
                                    lineTo(leftPx, bottom)
                                    lineTo(leftPx, padPx + cut)
                                }
                                close()
                            }
                            if (p.cyberEffects && !p.isLight) {
                                drawPath(
                                    path = slab,
                                    color = p.accent.copy(alpha = 0.28f),
                                    style = Stroke(width = 6.dp.toPx())
                                )
                            }
                            drawPath(path = slab, color = p.primary)
                        } else if (p.isNeoBrutalist) {
                            drawRoundRect(
                                color = NeoBrutalistColors.Yellow,
                                topLeft = topLeft,
                                size = rectSize,
                                cornerRadius = corner
                            )
                            drawRoundRect(
                                color = p.border,
                                topLeft = topLeft,
                                size = rectSize,
                                cornerRadius = corner,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        } else {
                            drawRoundRect(
                                color = when {
                                    // Liquid light: the active pill is a
                                    // soft light-slate glass chip with dark
                                    // content (owner's reference design),
                                    // not a solid primary block.
                                    p.isLiquidGlass && p.isLight -> Color(0xFFDCE6F2)
                                    p.isGlass -> p.primary.copy(alpha = 0.85f)
                                    else -> p.primary
                                },
                                topLeft = topLeft,
                                size = rectSize,
                                cornerRadius = corner
                            )
                            if (p.isGlass) {
                                drawRoundRect(
                                    brush = Brush.linearGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.75f),
                                            Color.White.copy(alpha = 0.12f),
                                            Color.White.copy(alpha = 0.40f)
                                        )
                                    ),
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = corner,
                                    style = Stroke(width = 0.75.dp.toPx())
                                )
                            }
                        }
                    }
            )
            NavSlots(
                count = items.size,
                position = pagerPositionProvider,
                modifier = Modifier.fillMaxSize()
            ) {
                items.forEachIndexed { index, (icon, label) ->
                    val selected = activeIndex == index
                    // Read in the layout/draw phase: the label reveal follows
                    // the pager without recomposing this tab.
                    val reveal: () -> Float = {
                        navLabelReveal(
                            pagerPositionProvider().coerceIn(0f, maxPosition),
                            index
                        )
                    }
                    val tag = when (index) {
                        0 -> "nav_tab_progress"
                        1 -> "nav_tab_library"
                        NavMapping.SLOT_ADD -> "nav_tab_add"
                        3 -> "nav_tab_insights"
                        else -> "nav_tab_discover"
                    }
                    if (index == NavMapping.SLOT_ADD) {
                        // Center Add (issue #601): an action, not a tab —
                        // Role.Button via the add button itself, no
                        // selected state, opens the existing add form.
                        // The user's chosen add-button style (cat etc.)
                        // moves here from the old FAB. No visible label:
                        // the tile is larger than the other tab buttons
                        // and raised so it protrudes above the bar
                        // (requiredSize + offset overflow the 52dp slot
                        // instead of being coerced into it). TalkBack
                        // still reads the style's "Add" description.
                        Box(
                            modifier = Modifier.fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            SerieeAddButton(
                                style = fabStyle,
                                modifier = Modifier
                                    .testTag(tag)
                                    .offset(y = (-NAV_ADD_BUTTON_RAISE_DP).dp)
                                    .requiredSize(NAV_ADD_BUTTON_SIZE_DP.dp),
                                onClick = onAdd
                            )
                        }
                        return@forEachIndexed
                    }
                    val itemTint = when {
                        p.isNeoBrutalist && selected -> NeoBrutalistColors.Black
                        p.isNeoBrutalist -> p.text
                        p.isLiquidGlass && p.isLight && selected -> p.text
                        selected -> p.onPrimary
                        else -> p.text.copy(alpha = 0.78f)
                    }
                    // Seriee.2 nav delight: the active tab's icon pops to
                    // 1.15x on a bouncy spring. Keyed on the same rounded
                    // pager position as the pill and tint, so it can never
                    // drift out of sync with them.
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.15f else 1f,
                        animationSpec = motionSpec(
                            spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        ),
                        label = "navIconScale"
                    )
                    Row(
                        modifier = Modifier
                            .testTag(tag)
                            .fillMaxHeight()
                            .clip(indicatorShape)
                            .semantics(mergeDescendants = true) {
                                contentDescription = label
                            }
                            .selectable(
                                selected = selected,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab
                            ) {
                                // Slot -> pager page (Add never reaches
                                // here; it rendered as a button above).
                                NavMapping.pageForSlot(index)?.let { page ->
                                    onTabPressed(page)
                                    onSelect(page)
                                }
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = itemTint,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                        )
                        // The label is always composed at natural size; only its
                        // revealed width + alpha follow the slot's expansion, so
                        // the text itself is never re-measured mid-transition.
                        Box(
                            modifier = Modifier
                                .revealWidth(reveal)
                                .clipToBounds()
                                .graphicsLayer { alpha = reveal() }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (p.isMetro) label.lowercase() else label,
                                    maxLines = 1,
                                    softWrap = false,
                                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                    fontSize = ((if (p.isNeoBrutalist || p.isCyber) 11f else 12f) * navLabelScale).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = itemTint
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


/** Full-screen biometric lock gate drawn over the whole app while locked. */
@Composable
private fun AppLockGate(onUnlocked: () -> Unit, autoPromptReady: Boolean = true) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val promptTitle = stringResource(R.string.biometric_prompt_title)
    val promptSubtitle = stringResource(R.string.biometric_prompt_subtitle)
    val negativeButtonText = stringResource(R.string.cancel)
    // Saveable so rotating while locked does not re-fire the automatic
    // prompt after the user cancelled it (issue #346). Reset on unlock
    // below, so the next lock engagement auto-prompts again; the Unlock
    // button always allows a manual retry.
    var promptShown by rememberSaveable { mutableStateOf(false) }
    var promptInFlight by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val temporarilyUnavailableText = stringResource(R.string.app_lock_temporarily_unavailable)
    val permanentlyUnavailableText = stringResource(R.string.app_lock_unavailable_notice)
    val activityUnavailableText = stringResource(R.string.app_lock_activity_unavailable)

    fun unlock() {
        promptShown = false
        promptInFlight = false
        onUnlocked()
    }

    fun authenticate() {
        if (promptInFlight) return
        val activity = context.findActivity() as? FragmentActivity
        if (activity == null) {
            // Never a dead Unlock button: say why nothing happened.
            errorText = activityUnavailableText
            return
        }
        // Fail open only when no credential can ever be presented (no
        // hardware / nothing enrolled) so the user is never trapped.
        // Transient failures stay locked; the Unlock button retries.
        when (AppLock.availability(context)) {
            AppLock.Availability.PermanentlyUnavailable -> {
                // Fail-open is deliberate (never trap the owner), but
                // never silent (hunt9 L10): say the lock could not be
                // enforced because no credential is enrolled.
                Toast.makeText(
                    context, permanentlyUnavailableText, Toast.LENGTH_LONG
                ).show()
                unlock()
                return
            }
            AppLock.Availability.TemporarilyUnavailable -> {
                errorText = temporarilyUnavailableText
                return
            }
            AppLock.Availability.Available -> Unit
        }
        errorText = null
        promptInFlight = true
        val started = AppLock.authenticate(
            activity = activity,
            title = promptTitle,
            subtitle = promptSubtitle,
            negativeButtonText = negativeButtonText,
            onSuccess = { unlock() },
            onError = { message ->
                promptInFlight = false
                errorText = message?.toString()
            }
        )
        // A prompt is already showing (e.g. it survived rotation while this
        // state reset): AppLock dropped the call, so don't stay disabled.
        if (!started) promptInFlight = false
    }

    // Auto-prompt once, but only once the splash is gone: on a cold start
    // this gate composes underneath the splash overlay, and firing here
    // put the system prompt on top of it. The short delay lets the splash
    // fade-out land; promptShown is set after it so a rotation during the
    // wait re-runs the effect instead of losing the prompt.
    LaunchedEffect(autoPromptReady) {
        if (autoPromptReady && !promptShown) {
            delay(300)
            if (!promptShown) {
                promptShown = true
                authenticate()
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { },
        contentAlignment = Alignment.Center
    ) {
        // Landscape, or 125% font/display size, leaves far less height
        // than the full-size gate needs (~350 dp before error text), so
        // the mascot compacts on short viewports and the whole column
        // scrolls: the Unlock button — the only retry path after a
        // dismissed prompt — must always be reachable (#340).
        val viewportHeight = maxHeight
        val compact = viewportHeight < 480.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = viewportHeight)
                .padding(horizontal = 32.dp, vertical = 24.dp)
        ) {
            LockedCat(Modifier.size(appLockCatSizeDp(viewportHeight.value.toInt()).dp))
            Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
            Text(
                "Seriee",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = p.text
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.locked_message),
                color = p.muted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(if (compact) 16.dp else 28.dp))
            Button(onClick = { authenticate() }, enabled = !promptInFlight) {
                Text(stringResource(R.string.unlock))
            }
            errorText?.let { message ->
                Spacer(Modifier.height(16.dp))
                Text(
                    message,
                    color = p.muted,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        }
    }
}

/**
 * Locked-cat size for the app-lock gate at a given viewport height (#340).
 * The full 190 dp mascot only fits tall (portrait) viewports; landscape and
 * large font/display sizes get a smaller cat so title, message and the
 * Unlock button stay on screen (the gate column also scrolls as a backstop).
 */
internal fun appLockCatSizeDp(viewportHeightDp: Int): Int = when {
    viewportHeightDp < 360 -> 80
    viewportHeightDp < 480 -> 120
    else -> 190
}
