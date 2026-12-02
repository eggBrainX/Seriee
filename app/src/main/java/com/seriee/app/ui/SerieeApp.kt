package com.seriee.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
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
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.debug.AppLogger
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SerieeApp(
    vm: SerieeViewModel,
    openItemId: String? = null,
    onOpenItemHandled: () -> Unit = {},
    widgetDest: String? = null,
    onWidgetDestHandled: () -> Unit = {}
) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val nextTabLabel = stringResource(R.string.nav_next_tab)
    val previousTabLabel = stringResource(R.string.nav_previous_tab)

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showForm by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    // Phase 4: true while an overlay Detail dismissal is animating out;
    // hands the card poster's shared-element visibility back early.
    var heroDismissing by remember { mutableStateOf(false) }
    var heroSurface by remember { mutableStateOf<String?>(null) }
    var showBackupRestore by rememberSaveable { mutableStateOf(false) }
    var showApiKeys by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showThemeStudio by rememberSaveable { mutableStateOf(false) }
    var showImport by rememberSaveable { mutableStateOf(false) }
    var showNotifications by rememberSaveable { mutableStateOf(false) }
    var showDebugOverlay by rememberSaveable { mutableStateOf(false) }
    var fabVisible by remember { mutableStateOf(true) }

    // A widget row tap deep-links straight to that title's detail sheet.
    LaunchedEffect(openItemId) {
        val id = openItemId ?: return@LaunchedEffect
        if (vm.items.any { it.id == id }) { heroSurface = null; detailId = id }
        onOpenItemHandled()
    }

    val context = LocalContext.current
    // Biometric app lock: starts locked, re-locks after >30 s in the background.
    // The state lives in the ViewModel so it survives rotation but not process death.
    val appLocked = vm.appLockEnabled && !vm.appUnlocked
    val lockLifecycleOwner = remember(context) { context.findActivity() as? androidx.lifecycle.LifecycleOwner }
    DisposableEffect(lockLifecycleOwner, vm.appLockEnabled) {
        val owner = lockLifecycleOwner ?: return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> vm.markAppBackgrounded()
                Lifecycle.Event.ON_START -> if (vm.shouldRelockOnResume()) vm.setAppUnlocked(false)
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
            showForm = false
            detailId = null
            showBackupRestore = false
            showApiKeys = false
            showAbout = false
            showThemeStudio = false
            showImport = false
            showNotifications = false
        }
    }
    // F2: run the daily automatic backup check once per app start.
    LaunchedEffect(Unit) { vm.maybeAutoBackup(context) }
    // In-app update check: automatic, at most once a day, silent unless newer.
    LaunchedEffect(Unit) { vm.checkForUpdates(context, manual = false) }
    val pendingCrash by AppLogger.pendingCrash.collectAsState()
    val crashBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val msg = vm.exportBackup(context, uri).fold(
                onSuccess = { count -> context.getString(R.string.backup_success, count) },
                onFailure = { err ->
                    context.getString(R.string.backup_failed, err.localizedMessage ?: "error")
                }
            )
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    // Quick-action triggers handed down to the active screen.
    var comingSoonTick by remember { mutableIntStateOf(0) }

    val pagerState = rememberPagerState(initialPage = tab) { 5 }
    // iOS-motion phase 2: the pager's non-Metro parallax is off when the
    // user asked for reduced transparency or turned system animations off.
    // (Metro never uses it — the turnstile is Metro's page effect.)
    val pagerParallaxEnabled = rememberMotionEnabled() && !vm.reduceTransparency
    val scope = rememberCoroutineScope()
    val uiExceptionHandler = remember { AppLogger.coroutineExceptionHandler("UI") }

    // Tab haptics: exactly ONE light tick per tab change, fired at the moment
    // of interaction — never after the pager settles.
    //
    // Root cause of the previous double tick: the old dedupe only remembered
    // the LAST ticked page, but LaunchedEffect(currentPage) fires for EVERY
    // page an animated scroll passes through. Tapping a non-adjacent tab
    // ticked at press time (target page), ticked again for the intermediate
    // page the spring crossed (overwriting lastTickPage), and then ticked
    // AGAIN when the target page finally became current — a late buzz at the
    // end of the animation. The fix: a tap records its target in
    // tapTargetPage, and while a tap-initiated scroll is in flight the
    // currentPage effect never ticks at all. The effect only ticks for
    // genuine user swipes (no tap target), at the moment the incoming page
    // first becomes current mid-gesture.
    val lastTickPage = remember { mutableIntStateOf(tab) }
    var tapTargetPage by remember { mutableStateOf<Int?>(null) }
    val tickForPage: (Int) -> Unit = { page ->
        if (lastTickPage.intValue != page) {
            lastTickPage.intValue = page
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        tab = pagerState.currentPage
        if (tapTargetPage == null) {
            tickForPage(pagerState.currentPage)
        } else if (pagerState.currentPage == tapTargetPage) {
            tapTargetPage = null
        }
    }

    // When scrolling fully stops, any tap target is stale (arrived, or the
    // user grabbed the pager mid-flight); clear it so later swipes tick
    // normally again. This effect never ticks itself.
    LaunchedEffect(pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress) tapTargetPage = null
    }

    val goToTab: (Int) -> Unit = { index ->
        tab = index
        tapTargetPage = index
        fabVisible = true
        scope.launch(uiExceptionHandler) {
            pagerState.animateScrollToPage(
                page = index,
                animationSpec = MotionTokens.standard()
            )
        }
    }

    // Quick Actions widget destinations: search lands on the Library tab
    // (which hosts the library search field), stats is the Insights tab.
    LaunchedEffect(widgetDest) {
        val dest = widgetDest ?: return@LaunchedEffect
        when (dest) {
            "search" -> goToTab(1)
            "add" -> {
                editingId = null
                showForm = true
            }
            "stats" -> goToTab(2)
            "calendar" -> goToTab(3)
        }
        onWidgetDestHandled()
    }

    // Hide the FAB while the user scrolls down, reveal it on the way back up.
    val scrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (available.y < -6f) fabVisible = false
                    else if (available.y > 6f) fabVisible = true
                }
                return Offset.Zero
            }
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentInsets = PaddingValues(
        top = statusBarTop + if (p.isNeoBrutalist) 78.dp else 74.dp,
        bottom = navBarBottom + if (p.isNeoBrutalist) 90.dp else 86.dp
    )

    // Phase 3.1 (Option A): iOS card presentation — while the Detail or
    // the media Form sheet is up, the whole app content recedes behind it
    // (scale toward 0.94, corner radius rising), read from this progress
    // inside the root graphicsLayer below. Driven purely by the sheets'
    // open state; specs go through motion(), so with system animations
    // off the backdrop snaps instead of animating.
    val detailPresented = detailId?.let { id -> vm.items.any { it.id == id } } ?: false
    // Phase 4: in hero mode the Detail overlay must not also trigger
    // the sheet backdrop shrink — the pager has to stay at layout scale
    // while a poster is flying, or the shared bounds would skew.
    val sheetPresented = !appLocked &&
        (showForm || (detailPresented && !HeroDetailExperiment.enabled))
    val sheetBackdropProgress by animateFloatAsState(
        targetValue = if (sheetPresented) 1f else 0f,
        animationSpec = motion(
            if (sheetPresented) MotionTokens.sheetPresent() else MotionTokens.exit()
        ),
        label = "sheetBackdropProgress"
    )

    // Phase 4 EXPERIMENT (hero transitions): SharedTransitionLayout roots
    // the poster shared-element scope around the app content and the
    // in-tree Detail overlay, and provides the scope and the open-detail
    // id to the card posters. While HeroDetailExperiment is disabled this
    // is inert: nothing registers a shared element, Detail keeps its
    // ModalBottomSheet host, and the layout is a plain container.
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalSharedTransitionScope provides this,
            LocalOpenDetailId provides if (HeroDetailExperiment.enabled && !heroDismissing) detailId else null,
            LocalHeroSurface provides if (HeroDetailExperiment.enabled) heroSurface else null
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val progress = sheetBackdropProgress
                        if (progress > 0f) {
                            val scale = 1f - 0.06f * progress
                            scaleX = scale
                            scaleY = scale
                            clip = true
                            shape = RoundedCornerShape(24.dp * progress)
                        }
                    }
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    SerieeBackground(p)

                    Box(
                        Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollConnection)
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            flingBehavior = PagerDefaults.flingBehavior(
                                state = pagerState,
                                snapAnimationSpec = MotionTokens.standard()
                            ),
                            beyondViewportPageCount = 1,
                            modifier = Modifier
                                .fillMaxSize()
                                .semantics {
                                    customActions = listOf(
                                        CustomAccessibilityAction(nextTabLabel) {
                                            goToTab((pagerState.currentPage + 1).coerceAtMost(4))
                                            true
                                        },
                                        CustomAccessibilityAction(previousTabLabel) {
                                            goToTab((pagerState.currentPage - 1).coerceAtLeast(0))
                                            true
                                        }
                                    )
                                }
                        ) { page ->
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (p.isMetro) Modifier.metroTurnstile(pagerState, page)
                                        else Modifier.pagerParallax(pagerState, page, pagerParallaxEnabled)
                                    )
                            ) {
                                when (page) {
                                    0 -> ProgressScreen(
                                        list = vm.items,
                                        padding = contentInsets,
                                        onOpen = { heroSurface = "progress"; detailId = it.id },
                                        onIncrement = vm::incrementEpisode,
                                        onDecrement = vm::decrementEpisode,
                                        progressLocked = vm.progressLocked,
                                        onToggleProgressLock = vm::setProgressLocked,
                                        streakDays = vm.streakDays,
                                        bestStreak = vm.bestStreak,
                                        watchDays = vm.watchDays,
                                        onAdd = {
                                            editingId = null
                                            showForm = true
                                        },
                                        comingSoonTick = comingSoonTick,
                                        onComingSoonHandled = { comingSoonTick = 0 }
                                    )
                                    1 -> LibraryScreen(
                                        list = vm.items,
                                        gridView = vm.gridView,
                                        padding = contentInsets,
                                        onSetGrid = vm::setGridView,
                                        onOpen = { heroSurface = "library"; detailId = it.id },
                                        onPin = vm::togglePin,
                                        onUpdateRating = { item, rating ->
                                            vm.upsert(item.copy(rating = rating))
                                        },
                                        onQuickStatus = { item, status ->
                                            vm.updateStatus(item.id, status)
                                        },
                                        onAdd = {
                                            editingId = null
                                            showForm = true
                                        }
                                    )
                                    2 -> InsightsScreen(
                                        list = vm.items,
                                        history = vm.history,
                                        watchDays = vm.watchDays,
                                        padding = contentInsets,
                                        onOpen = { heroSurface = null; detailId = it.id },
                                        onAdd = {
                                            editingId = null
                                            showForm = true
                                        },
                                        onClearHistory = vm::clearHistory
                                    )
                                    3 -> CalendarScreen(
                                        list = vm.items,
                                        padding = contentInsets,
                                        onOpen = { heroSurface = null; detailId = it.id }
                                    )
                                    else -> DiscoverScreen(
                                        list = vm.items,
                                        padding = contentInsets,
                                        onAddFromMetadata = vm::addFromMetadata
                                    )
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
                        onOpenNotifications = { showNotifications = true },
                        onOpenBackupRestore = { showBackupRestore = true },
                        onOpenApiKeys = { showApiKeys = true },
                        onOpenImport = {
                            vm.beginImport()
                            showImport = true
                        },
                        onOpenChangelog = { vm.openChangelog() },
                        onOpenAbout = { showAbout = true },
                        onCheckUpdates = { vm.checkForUpdates(context, manual = true) },
                        onOpenThemeStudio = { showThemeStudio = true },
                        onSchedule = {
                            goToTab(0)
                            comingSoonTick++
                        }
                    )

                    if (vm.showBackupReminder) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = statusBarTop + 76.dp, start = 16.dp, end = 16.dp)
                                .clip(RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp))
                                .background(p.card)
                                .then(
                                    if (p.isNeoBrutalist) {
                                        Modifier.border(2.dp, p.border, RoundedCornerShape(8.dp))
                                    } else Modifier
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Backup,
                                contentDescription = null,
                                tint = p.accent,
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
                                    showBackupRestore = true
                                },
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
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.close),
                                    tint = p.muted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                val navBarEndReserve by animateDpAsState(
                    targetValue = if (tab != 2) 72.dp else 0.dp,
                    animationSpec = tween(
                        durationMillis = SerieeMotion.standard,
                        easing = SerieeMotion.EaseOutExpo
                    ),
                    label = "navBarEndReserve"
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    SerieeNavBar(
                        pagerPositionProvider = {
                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                        },
                        onSelect = goToTab,
                        onTabPressed = { page ->
                            tapTargetPage = page
                            tickForPage(page)
                        },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth()
                            .padding(end = navBarEndReserve)
                    )

                    AnimatedVisibility(
                        visible = fabVisible && tab != 2,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        enter = scaleIn(
                            initialScale = 0.78f,
                            animationSpec = MotionTokens.DialogPop
                        ) + slideInVertically(
                            initialOffsetY = { it / 3 },
                            animationSpec = MotionTokens.sheetPresent()
                        ) + fadeIn(MotionTokens.DialogPop),
                        exit = scaleOut(
                            targetScale = 0.78f,
                            animationSpec = MotionTokens.standard()
                        ) + slideOutVertically(
                            targetOffsetY = { it / 3 },
                            animationSpec = MotionTokens.standard()
                        ) + fadeOut(MotionTokens.standard())
                    ) {
                        LiquidAddOrb(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                editingId = null
                                showForm = true
                            }
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showDebugOverlay,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 58.dp),
                    enter = fadeIn(MotionTokens.DialogPop) + scaleIn(
                        initialScale = 0.94f,
                        animationSpec = MotionTokens.DialogPop
                    ),
                    exit = fadeOut(MotionTokens.standard())
                ) {
                    DebugOverlay(onDismiss = { showDebugOverlay = false })
                }
                if (appLocked) {
                    AppLockGate(onUnlocked = { vm.setAppUnlocked(true) })
                }
            }
            detailId?.let { id ->
                val item = vm.items.find { it.id == id }
                if (item != null && !appLocked) {
                    DetailDialog(
                        item = item,
                        onDismiss = { detailId = null; heroDismissing = false; heroSurface = null },
                        onEdit = {
                            detailId = null
                            editingId = item.id
                            showForm = true
                        },
                        onDelete = {
                            detailId = null
                            vm.delete(item.id)
                        },
                        onToggleReminder = { vm.toggleReminder(item.id) },
                        onTestReminder = { vm.testReminder(item) },
                        onUpdateReleaseDate = { newDate ->
                            vm.upsert(item.copy(releaseDate = newDate, reminderEnabled = true))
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
                        onToggleList = { name -> vm.toggleCustomList(item.id, name) },
                        allListNames = vm.customListNames(),
                        onToggleNotificationsMuted = { vm.toggleNotificationsMuted(item.id) },
                        onSeasonRating = { seasonNo, rating ->
                            vm.setSeasonRating(item.id, seasonNo, rating)
                        },
                        onUpdateShareComment = { comment -> vm.setShareComment(item.id, comment) },
                        onUpdateStatus = { status -> vm.updateStatus(item.id, status) },
                        hostInTree = HeroDetailExperiment.enabled,
                        heroSurface = heroSurface,
                        onDismissStarted = { heroDismissing = true }
                    )
                }
            }
        }
    }

    if (showForm && !appLocked) {
        MediaFormDialog(
            initial = editingId?.let { id -> vm.items.find { it.id == id } },
            existing = vm.items,
            onDismiss = { showForm = false },
            onSave = {
                vm.upsert(it)
                showForm = false
            }
        )
    }


    if (showNotifications && !appLocked) {
        NotificationCentreDialog(
            items = vm.items,
            onDismiss = { showNotifications = false },
            onOpen = { id ->
                showNotifications = false
                heroSurface = null
                detailId = id
            }
        )
    }

    if (showBackupRestore && !appLocked) {
        BackupRestoreDialog(
            vm = vm,
            onDismiss = { showBackupRestore = false }
        )
    }

    if (showApiKeys && !appLocked) {
        ApiKeysDialog(
            vm = vm,
            onDismiss = { showApiKeys = false }
        )
    }

    if (showImport && !appLocked) {
        ImportSheet(
            vm = vm,
            onDismiss = { showImport = false },
            onViewLibrary = {
                showImport = false
                goToTab(1)
            }
        )
    }

    if (vm.showChangelog && !appLocked) {
        ChangelogDialog(
            versionName = vm.currentVersionName,
            onDismiss = { vm.dismissChangelog() }
        )
    }

    if (showThemeStudio && !appLocked) {
        ThemeStudioDialog(
            vm = vm,
            artworkPoster = vm.items.firstOrNull { !it.poster.isNullOrBlank() }?.poster,
            onDismiss = { showThemeStudio = false }
        )
    }

    if (showAbout && !appLocked) {
        AboutDialog(
            versionName = vm.currentVersionName,
            onDismiss = { showAbout = false }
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
                    showDebugOverlay = true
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

@Composable
private fun LiquidAddOrb(
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = Modifier
                .testTag("fab_add_button")
                .size(60.dp),
            onClick = onClick,
            role = Role.Button,
            backgroundColor = NeoBrutalistColors.Yellow,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp,
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = stringResource(R.string.add),
                tint = NeoBrutalistColors.Black,
                modifier = Modifier.size(28.dp)
            )
        }
        return
    }
    if (p.isMetro) {
        // A solid accent tile that tips away from the finger.
        val metroInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .testTag("fab_add_button")
                .size(60.dp)
                .shadow(12.dp, RectangleShape)
                .metroTilt(metroInteraction)
                .background(p.accent)
                .border(3.dp, p.bg, RectangleShape)
                .clickable(
                    interactionSource = metroInteraction,
                    indication = null,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = stringResource(R.string.add),
                tint = p.onAccent,
                modifier = Modifier.size(28.dp)
            )
        }
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Phase 3.3: press-scale tightened to 0.9 and paired with a soft glow
    // while pressed. Both are draw-phase only (state read inside the
    // graphicsLayer / drawBehind lambdas) and routed through motion().
    val orbSpec = motion(spring<Float>(dampingRatio = 0.72f, stiffness = 460f))
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = orbSpec,
        label = "fabScale"
    )
    val glow by animateFloatAsState(
        targetValue = if (pressed) 0.38f else 0f,
        animationSpec = orbSpec,
        label = "fabGlow"
    )
    Box(
        modifier = Modifier
            .testTag("fab_add_button")
            .size(60.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                if (glow > 0f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                p.primary.copy(alpha = glow),
                                Color.Transparent
                            )
                        ),
                        radius = size.minDimension * 0.95f,
                        center = center
                    )
                }
            }
            .shadow(16.dp, CircleShape)
            .liquidGlass(
                shape = CircleShape,
                tint = p.primary.copy(alpha = if (p.isGlass) 0.92f else 1f),
                blurRadius = 20.dp,
                refractionHeight = 16.dp,
                refractionAmount = 32.dp,
                chromaticAberration = true,
                elevated = true,
                withHighlight = true,
                withBorder = true
            )
            .background(
                Brush.linearGradient(
                    listOf(
                        p.primary.copy(alpha = if (p.isGlass) 0.6f else 1f),
                        p.accent.copy(alpha = if (p.isGlass) 0.6f else 1f)
                    )
                ),
                CircleShape
            )
            .border(2.dp, p.bg.copy(alpha = 0.85f), CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.Add,
            contentDescription = stringResource(R.string.add),
            tint = p.onAccent,
            modifier = Modifier.size(26.dp)
        )
    }
}

/** Update offer: the GitHub release notes (changelog) with a download action. */
@Composable
private fun UpdateAvailableDialog(vm: SerieeViewModel) {
    val info = vm.updateInfo ?: return
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = { vm.dismissUpdate() },
        title = { Text(stringResource(R.string.update_available_title, info.version)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    if (info.notes.isBlank()) stringResource(R.string.update_notes_empty) else info.notes,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val target = info.apkUrl ?: info.pageUrl
                if (target.isNotBlank()) runCatching { uriHandler.openUri(target) }
                vm.dismissUpdate()
            }) {
                Text(stringResource(R.string.update_download))
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissUpdate() }) {
                Text(stringResource(R.string.update_later))
            }
        }
    )
}

@Composable
private fun SerieeTopBar(
    vm: SerieeViewModel,
    onOpenNotifications: () -> Unit,
    onOpenBackupRestore: () -> Unit,
    onOpenApiKeys: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenAbout: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onSchedule: () -> Unit
) {
    val p = LocalPalette.current
    var optionsMenu by remember { mutableStateOf(false) }
    var themeMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            // Metro has no chrome: the header sits straight on the canvas.
            .then(if (p.isMetro) Modifier else Modifier.glassChrome(p, RoundedCornerShape(28.dp)))
            .height(if (p.isMetro) 60.dp else 58.dp)
            .padding(horizontal = if (p.isMetro) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
                        } else {
                            Modifier
                                .background(Brush.linearGradient(listOf(p.primary, p.accent)))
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
                    tint = if (p.isNeoBrutalist) NeoBrutalistColors.Black else Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "Seriee",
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

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconPillButton(
                icon = Icons.Filled.Notifications,
                contentDescription = stringResource(R.string.notification_centre_title),
                onClick = onOpenNotifications
            )
            IconPillButton(
                icon = Icons.Filled.CalendarMonth,
                contentDescription = stringResource(R.string.schedule),
                onClick = onSchedule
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
                    icon = Icons.Filled.Key,
                    contentDescription = stringResource(R.string.more_options),
                    onClick = { optionsMenu = true }
                )
                SerieeOverflowMenu(
                    vm = vm,
                    expanded = optionsMenu,
                    onDismiss = { optionsMenu = false },
                    onBackupRestore = onOpenBackupRestore,
                    onApiKeys = onOpenApiKeys,
                    onImport = onOpenImport,
                    onChangelog = onOpenChangelog,
                    onAbout = onOpenAbout,
                    onCheckUpdates = onCheckUpdates
                )
            }
        }
    }
}

/**
 * iOS-motion phase 2: subtle parallax for pager pages in non-Metro themes.
 * While the pager moves, the page being left (the settled page) lags behind
 * the swipe — it drifts up to 18% of its width against the travel direction
 * and fades down to 0.85 — while the incoming page is left completely
 * untouched, so it feels like it slides over the old one. No rotation.
 * Draw-phase only: all pager state is read inside the graphicsLayer lambda,
 * the same pattern as [metroTurnstile]. When [enabled] is false (reduced
 * transparency requested, or system animations off) this is a no-op.
 */
private fun Modifier.pagerParallax(
    pagerState: PagerState,
    page: Int,
    enabled: Boolean
): Modifier {
    if (!enabled) return this
    return graphicsLayer {
        // Only the outgoing (settled) page gets the effect; the incoming
        // page and every other page render normally.
        if (page == pagerState.settledPage) {
            // 0 while this page is settled, ±1 once it has fully left.
            val offset = ((pagerState.currentPage - page) +
                pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
            translationX = offset * size.width * 0.18f
            alpha = 1f - abs(offset) * 0.15f
        }
    }
}

/**
 * Reports only [fraction] of the content's natural width (measured unbounded),
 * so a label can be revealed progressively without re-measuring its text.
 * Pair with clipToBounds + a graphicsLayer alpha for a smooth reveal.
 */
private fun Modifier.revealWidth(fraction: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxWidth = Constraints.Infinity))
    val width = (placeable.width * fraction.coerceIn(0f, 1f)).roundToInt()
    layout(width, placeable.height) {
        placeable.placeRelative(0, 0)
    }
}

@Composable
private fun SerieeNavBar(
    pagerPositionProvider: () -> Float,
    onSelect: (Int) -> Unit,
    onTabPressed: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val items = listOf(
        Icons.Filled.Timeline to stringResource(R.string.nav_progress),
        Icons.Filled.VideoLibrary to stringResource(R.string.nav_library),
        Icons.Filled.Insights to stringResource(R.string.nav_insights),
        Icons.Filled.CalendarMonth to stringResource(R.string.nav_calendar),
        Icons.Filled.Explore to stringResource(R.string.nav_discover)
    )
    val maxPosition = (items.size - 1).toFloat()
    val activeIndex by remember(items.size) {
        derivedStateOf {
            pagerPositionProvider().roundToInt().coerceIn(0, items.lastIndex)
        }
    }

    Box(
        modifier = modifier
            .glassChrome(p, CircleShape)
            .padding(horizontal = 6.dp, vertical = 5.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            // Single source of motion: the pager position itself. Slot widths,
            // the pill and the label reveals are all pure functions of it, so
            // nothing can drift out of sync (the previous version animated the
            // widths on a separate tween/spring clock, which juddered against
            // the pager's own motion, and re-measured labels every frame).
            val pos by remember(maxPosition) {
                derivedStateOf { pagerPositionProvider().coerceIn(0f, maxPosition) }
            }
            val itemWeights = items.indices.map { i ->
                1f + (1f - abs(pos - i)).coerceIn(0f, 1f)
            }
            val indicatorShape = if (p.isNeoBrutalist) RoundedCornerShape(6.dp) else CircleShape
            // The pill is drawn, never scaled: its capsule corners stay perfectly
            // round at any width, filled with the theme's primary colour.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .drawBehind {
                        val padPx = 2.dp.toPx()
                        val totalWeight = itemWeights.sum().coerceAtLeast(1f)
                        val unitPx = size.width / totalWeight
                        fun leftEdgePx(k: Int): Float {
                            var s = 0f
                            for (j in 0 until k) s += itemWeights[j]
                            return s * unitPx
                        }
                        val i0 = pos.toInt().coerceIn(0, items.lastIndex)
                        val i1 = (i0 + 1).coerceAtMost(items.lastIndex)
                        val frac = (pos - i0).coerceIn(0f, 1f)
                        val leftPx = lerp(leftEdgePx(i0), leftEdgePx(i1), frac) + padPx
                        val slotPx = (lerp(itemWeights[i0] * unitPx, itemWeights[i1] * unitPx, frac) - 2 * padPx).coerceAtLeast(0f)
                        val heightPx = (size.height - 2 * padPx).coerceAtLeast(0f)
                        val radius = when {
                            p.isMetro -> 0f
                            p.isNeoBrutalist -> 6.dp.toPx()
                            else -> heightPx / 2f
                        }
                        val rectSize = Size(slotPx, heightPx)
                        val topLeft = Offset(leftPx, padPx)
                        val corner = CornerRadius(radius, radius)
                        if (p.isNeoBrutalist) {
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
                                color = p.primary.copy(alpha = if (p.isGlass) 0.85f else 1f),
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
            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { index, (icon, label) ->
                    val selected = activeIndex == index
                    val labelReveal = (itemWeights[index] - 1f).coerceIn(0f, 1f)
                    val tag = when (index) {
                        0 -> "nav_tab_progress"
                        1 -> "nav_tab_library"
                        2 -> "nav_tab_insights"
                        3 -> "nav_tab_calendar"
                        else -> "nav_tab_discover"
                    }
                    val itemTint = when {
                        p.isNeoBrutalist && selected -> NeoBrutalistColors.Black
                        p.isNeoBrutalist -> p.text
                        selected -> p.onAccent
                        else -> p.text.copy(alpha = 0.78f)
                    }
                    Row(
                        modifier = Modifier
                            .testTag(tag)
                            .weight(itemWeights[index])
                            .fillMaxHeight()
                            .clip(indicatorShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab
                            ) {
                                onTabPressed(index)
                                onSelect(index)
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            icon,
                            contentDescription = label,
                            tint = itemTint,
                            modifier = Modifier.size(18.dp)
                        )
                        // The label is always composed at natural size; only its
                        // revealed width + alpha follow the slot's expansion, so
                        // the text itself is never re-measured mid-transition.
                        Box(
                            modifier = Modifier
                                .revealWidth(labelReveal)
                                .clipToBounds()
                                .graphicsLayer { alpha = labelReveal }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (p.isMetro) label.lowercase() else label,
                                    maxLines = 1,
                                    softWrap = false,
                                    fontFamily = if (p.isNeoBrutalist) FontFamily.Monospace else FontFamily.Default,
                                    fontSize = if (p.isNeoBrutalist) 11.sp else 12.sp,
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
private fun AppLockGate(onUnlocked: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val promptTitle = stringResource(R.string.biometric_prompt_title)
    val promptSubtitle = stringResource(R.string.biometric_prompt_subtitle)
    val negativeButtonText = stringResource(R.string.cancel)
    var promptShown by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun authenticate() {
        val activity = context.findActivity() as? FragmentActivity ?: return
        errorText = null
        AppLock.authenticate(
            activity = activity,
            title = promptTitle,
            subtitle = promptSubtitle,
            negativeButtonText = negativeButtonText,
            onSuccess = onUnlocked,
            onError = { message -> errorText = message?.toString() }
        )
    }

    LaunchedEffect(Unit) {
        // Fail open if the device no longer has any biometric/PIN: never trap the user.
        if (!AppLock.isAvailable(context)) {
            onUnlocked()
        } else if (!promptShown) {
            promptShown = true
            authenticate()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 32.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_seriee_mark),
                contentDescription = null,
                tint = p.text,
                modifier = Modifier.size(84.dp)
            )
            Spacer(Modifier.height(16.dp))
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
            Spacer(Modifier.height(28.dp))
            Button(onClick = { authenticate() }) {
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
