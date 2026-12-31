package com.seriee.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.CatchupPrediction
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.MarathonPlan
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.SmartContinueWatching
import com.seriee.app.data.SmartReason
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.reminder.ReminderScheduler
import kotlinx.coroutines.launch
import com.seriee.app.widget.SerieeWidgetProvider
import com.seriee.app.widget.WeeklyGoalWidgetProvider
import com.seriee.app.widget.WidgetData

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProgressScreen(
    list: List<MediaItem>,
    padding: PaddingValues,
    onOpen: (MediaItem) -> Unit,
    onIncrement: (String) -> Unit,
    onDecrement: (String) -> Unit = {},
    progressLocked: Boolean = false,
    onToggleProgressLock: (Boolean) -> Unit = {},
    smartOrder: Boolean = false,
    onToggleSmartOrder: (Boolean) -> Unit = {},
    streakDays: Int = 0,
    bestStreak: Int = 0,
    watchDays: Set<String> = emptySet(),
    history: List<WatchEvent> = emptyList(),
    onAdd: () -> Unit = {},
    // Manual drag reorder (#440): receives the new visible id order.
    onReorder: (List<String>) -> Unit = {},
    marathonPlan: MarathonPlan? = null,
    onStartMarathon: (MediaItem, Int) -> Unit = { _, _ -> },
    onMarathonPaceChange: (Int) -> Unit = {},
    onEndMarathon: () -> Unit = {},
    // Spin to watch lives here (and in the Library toolbar), not in
    // the gear menu: the moment is "what should I watch tonight?".
    onSpinWheel: () -> Unit = {},
    // Neighbour pages stay composed in the pager; only the current tab's
    // BackHandler may close transient UI (issue #349).
    isCurrentTab: Boolean = false
) {
    val p = LocalPalette.current
    // One clock for the whole screen. Each card used to own a produceState +
    // lifecycle observer, so a long list kept dozens of tickers alive and
    // every card recomposed independently on resume.
    val now = rememberNow()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.All) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var quickFilter by rememberSaveable { mutableStateOf(ProgressQuickFilter.All) }
    var showNotStarted by rememberSaveable { mutableStateOf(false) }
    var marathonOpen by rememberSaveable { mutableStateOf(false) }
    var marathonHidden by rememberSaveable { mutableStateOf(false) }
    var showFinishedPaused by rememberSaveable { mutableStateOf(false) }
    var confettiTrigger by remember { mutableIntStateOf(0) }
    val uiContext = LocalContext.current
    val uiPrefs = remember { uiContext.getSharedPreferences("seriee_progress_ui", 0) }
    var headerCollapsed by rememberSaveable { mutableStateOf(uiPrefs.getBoolean("collapsed", false)) }
    var viewStyle by rememberSaveable {
        mutableStateOf(
            ProgressViewStyle.fromStored(
                uiPrefs.getString("view_style", null), uiPrefs.getBoolean("compact", false)
            )
        )
    }
    val cardDensity = if (viewStyle == ProgressViewStyle.Compact) {
        ProgressDensity.Compact
    } else ProgressDensity.Comfortable
    var sectionOrder by remember {
        mutableStateOf(progressSectionOrderFromStored(uiPrefs.getString("section_order", null)))
    }
    var collapsedSections by remember {
        mutableStateOf(
            uiPrefs.getStringSet("collapsed_sections", emptySet()).orEmpty()
                .mapNotNull { name -> ProgressSection.entries.firstOrNull { it.name == name } }
                .toSet()
        )
    }
    var viewPickerOpen by rememberSaveable { mutableStateOf(false) }
    var filterMenuOpen by remember { mutableStateOf(false) }
    val setViewStyle: (ProgressViewStyle) -> Unit = { style ->
        viewStyle = style
        uiPrefs.edit().putString("view_style", style.name)
            .putBoolean("compact", style == ProgressViewStyle.Compact).apply()
    }
    var snoozedUntil by remember {
        mutableStateOf(uiPrefs.all.filterKeys { it.startsWith("snooze_") }
            .mapKeys { it.key.removePrefix("snooze_") }
            .mapValues { (it.value as? Long) ?: 0L })
    }

    // Light version of the Library filter collapse: while the list scrolls
    // down, the sticky control strip slims down (the search pill drops its
    // label, the dropdown goes dense, the pill's padding tightens) and it
    // expands again on the way back up. The controls themselves never
    // disappear — search, filter and the lock stay one tap away. While the
    // search field is open the strip never slims.
    var stripSlim by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    val stripScrollConnection = remember(density) {
        val slimThreshold = with(density) { 56.dp.toPx() }
        val expandThreshold = with(density) { 24.dp.toPx() }
        object : NestedScrollConnection {
            val accumulator = DirectionalScrollAccumulator()
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // Match the pager-level chrome connection: only react to
                // NestedScrollSource.UserInput; flings, animations and
                // layout adjustments (NestedScrollSource.SideEffect) must
                // not slim or restore the strip. Nothing is consumed either
                // way.
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                when {
                    consumed.y < 0f -> {
                        // A reversal restarts accumulation (see
                        // DirectionalScrollAccumulator) so partial movement
                        // can't count across an intervening opposite gesture.
                        if (accumulator.add(consumed.y) < -slimThreshold && !searchExpanded) {
                            stripSlim = true
                            accumulator.reset()
                        }
                    }
                    consumed.y > 0f -> {
                        if (accumulator.add(consumed.y) > expandThreshold) {
                            stripSlim = false
                            accumulator.reset()
                        }
                    }
                    else -> accumulator.reset()
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(searchExpanded) {
        if (searchExpanded) stripSlim = false
    }

    // Every +/− tap confirms with a snackbar whose Undo runs the opposite step.
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val progressUpdatedMessage = stringResource(R.string.progress_updated)
    val undoLabel = stringResource(R.string.undo)
    val snoozedMessage = stringResource(R.string.progress_snoozed)
    val snoozeActionLabel = stringResource(R.string.progress_snooze_action)
    val onStep: (MediaItem, Boolean) -> Unit = { item, isIncrement ->
        // Gate every step here, not only in each button (hunt8 H1/H2):
        // the hero and card swipe used to bypass the lock / aired-episode
        // gate, and a no-op increment still showed "Progress updated"
        // with an Undo that removed a real watched episode. Confetti
        // fires on season completion (hunt8 M9), still inside the gate.
        val stepAllowed = if (isIncrement) {
            canMarkNextEpisode(item, progressLocked, now)
        } else {
            !progressLocked && EpisodeProgressRules.canDecrement(item)
        }
        if (stepAllowed) {
            if (isIncrement) {
                onIncrement(item.id)
                if (completesSeasonOnIncrement(item, now)) confettiTrigger++
            } else onDecrement(item.id)
            snackbarScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(
                    message = progressUpdatedMessage,
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed && !progressLocked) {
                    // Undo honours a lock toggled after the step (M17).
                    if (isIncrement) onDecrement(item.id) else onIncrement(item.id)
                }
            }
        }
    }

    val showIconLabel: (String) -> Unit = { label ->
        snackbarScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(label, duration = SnackbarDuration.Short)
        }
    }
    val onSnoozeItem: (MediaItem) -> Unit = { item ->
        if (canSnoozeProgress(item, progressLocked)) {
            val until = snoozeUntilTomorrow(System.currentTimeMillis())
            snoozedUntil = snoozedUntil + (item.id to until)
            uiPrefs.edit().putLong("snooze_" + item.id, until).apply()
            snackbarScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(
                    message = snoozedMessage, actionLabel = undoLabel,
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed && !progressLocked) {
                    snoozedUntil = snoozedUntil - item.id
                    uiPrefs.edit().remove("snooze_" + item.id).apply()
                }
            }
        }
    }
    // Finish season marks only aired episodes of the current season,
    // through the same lock/unaired gate as +1.
    val onFinishSeason: (MediaItem) -> Unit = { item ->
        if (canMarkNextEpisode(item, progressLocked, now)) {
            repeat(finishSeasonSteps(item, now)) { onIncrement(item.id) }
            confettiTrigger++
        }
    }

    val filterOptions = libraryFilters.map { it to stringResource(it.labelRes) }
    val filterCounts = remember(list) {
        libraryFilters.associate { it to list.countMatching(it) }
    }

    val filtered by remember(list, query, filter) {
        derivedStateOf {
            list.filter { it.title.contains(query.trim(), ignoreCase = true) }
                .filter { filter.matches(it) }
        }
    }
    // Long-press drag reorder (#440): Progress order is the stored
    // manual order, so dragging is always available here. While a
    // drag runs, the live order renders; dropping commits it (hidden
    // titles keep their slots via applyVisibleOrder in the holder).
    val dragState = rememberDragReorderState()
    val moveUpLabel = stringResource(R.string.reorder_move_up)
    val moveDownLabel = stringResource(R.string.reorder_move_down)
    val reorderSpacingPx = with(LocalDensity.current) { 12.dp.toPx() }

    // Smart Continue Watching order (issue #394), opt-in only: when off
    // the stored/manual order above is shown untouched. Scoring is pure
    // (SmartContinueWatching); here we only feed it history + streak state.
    val smartRanked = remember(filtered, history, smartOrder, streakDays, now / 3_600_000L) {
        if (!smartOrder) {
            emptyList()
        } else {
            val lastWatchedAt = HashMap<String, Long>()
            var watchedToday = false
            val today = java.time.Instant.ofEpochMilli(now)
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            for (event in history) {
                // A future-dated event (clock skew) must not poison the
                // recency map: the scorer would discard the title's real
                // last-watch time along with it.
                if (event.watchedAt > now) continue
                val previous = lastWatchedAt[event.itemId]
                if (previous == null || event.watchedAt > previous) {
                    lastWatchedAt[event.itemId] = event.watchedAt
                }
                if (!watchedToday && event.watchedAt <= now &&
                    java.time.Instant.ofEpochMilli(event.watchedAt)
                        .atZone(java.time.ZoneId.systemDefault()).toLocalDate() == today
                ) {
                    watchedToday = true
                }
            }
            SmartContinueWatching.rank(
                items = filtered,
                lastWatchedAt = lastWatchedAt,
                streakAtRisk = streakDays > 0 && !watchedToday,
                now = now
            )
        }
    }
    val baseDisplayed = if (smartOrder) smartRanked.map { it.item } else filtered
    // Day-granularity key: sections/day groups only change at midnight,
    // so the minute tick must not regroup the whole list (hunt8 M10).
    val dayKey = remember(now / 3_600_000L) {
        java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
            .toLocalDate().toEpochDay()
    }
    // Drag order applies only to the manual order (#462): under Smart
    // Order reorder is disabled, because committing a drag there would
    // persist the smart ranking as the user's manual order.
    val quickDisplayed = remember(baseDisplayed, quickFilter, snoozedUntil, dayKey) {
        baseDisplayed.filter {
            it.matchesQuickFilter(quickFilter, now) && (snoozedUntil[it.id] ?: 0L) <= now
        }
    }
    val displayed = remember(quickDisplayed, smartOrder, dragState.order) {
        if (smartOrder) quickDisplayed else quickDisplayed.inDragOrder(dragState.order)
    }
    // Counts for the filter dropdown beside Search: quick-filter entries
    // count the whole (unsnoozed) library, like the status entries do,
    // because picking one resets the other dimension.
    val quickDropdownCounts = remember(list, snoozedUntil, dayKey) {
        val visible = list.filter { (snoozedUntil[it.id] ?: 0L) <= now }
        ProgressQuickFilter.entries.associateWith { f ->
            visible.count { it.matchesQuickFilter(f, now) }
        }
    }
    val snoozedCount = remember(list, snoozedUntil, dayKey) {
        val ids = list.mapTo(HashSet()) { it.id }
        snoozedUntil.count { (id, until) -> until > now && id in ids }
    }
    // Prune expired snoozes and entries for deleted titles (hunt8 M3).
    // Deleted-title pruning waits for a non-empty library so a loading
    // empty list cannot wipe valid snoozes.
    LaunchedEffect(list, dayKey) {
        val ids = list.mapTo(HashSet()) { it.id }
        val stale = snoozedUntil.filter { (id, until) ->
            until <= now || (list.isNotEmpty() && id !in ids)
        }.keys
        if (stale.isNotEmpty()) {
            snoozedUntil = snoozedUntil - stale
            uiPrefs.edit().apply { stale.forEach { remove("snooze_" + it) } }.apply()
        }
    }
    // Hero only in the default view: under search/filter it must not
    // swallow the searched title or change with the query (hunt8 M1).
    val heroItem = remember(displayed, history, query, filter, quickFilter, dayKey) {
        if (query.isNotBlank() || filter != LibraryFilter.All ||
            quickFilter != ProgressQuickFilter.All
        ) null else pickProgressHero(displayed, history, now)
    }
    // Focus shows one tall title; Hero keeps the continue-watching card.
    // Both exclude that title from the groups below.
    val focusItem = if (viewStyle == ProgressViewStyle.Focus) {
        heroItem ?: displayed.firstOrNull()
    } else null
    val headerItem = if (viewStyle == ProgressViewStyle.Hero) heroItem else focusItem
    // Smart sections move mid-progress titles out of Watching (no dupes);
    // Tonight keeps priority and is never overridden.
    val smartSections = remember(displayed, history, dayKey) {
        val lastWatched = HashMap<String, Long>()
        for (event in history) {
            if (event.watchedAt > now) continue
            val prev = lastWatched[event.itemId]
            if (prev == null || event.watchedAt > prev) lastWatched[event.itemId] = event.watchedAt
        }
        displayed.mapNotNull { item ->
            if (progressSectionOf(item, now) != ProgressSection.Watching) null
            else smartProgressSection(item, now, lastWatched[item.id])?.let { item.id to it }
        }.toMap()
    }
    // Rendered blocks (hunt8 H3 reconciled with M1/M2): Smart Order
    // stays flat/ranked, manual order is preserved inside each
    // section/day group, and drag or TalkBack reorder operates on one
    // group at a time. Watching day groups are dated (M2).
    val renderGroups = remember(
        displayed, headerItem?.id, headerItem, showNotStarted, showFinishedPaused,
        quickFilter, smartOrder, dayKey, sectionOrder, smartSections, collapsedSections
    ) {
        progressRenderGroups(
            displayed = displayed,
            heroId = headerItem?.id,
            heroSection = headerItem?.let {
                smartSections[it.id] ?: progressSectionOf(it, now)
            },
            now = now,
            showNotStarted = showNotStarted,
            showFinishedPaused = showFinishedPaused,
            quickFilter = quickFilter,
            smartOrder = smartOrder,
            sectionOrder = sectionOrder,
            smartSections = smartSections,
            collapsedSections = collapsedSections
        )
    }
    val newToday = remember(list, dayKey) { newTodayCount(list, now) }
    // One week definition for the whole screen (hunt8 H6): the Mon-Sun
    // calendar week summing event counts, same as the goal block below
    // and the widget — not a rolling 7x24h event count.
    val weeklyWatched = remember(history, now / 3_600_000L) {
        WidgetData.episodesThisWeekTotal(history, now)
    }
    // Weekly goal state hoisted here (hunt8 H6) so the header chip and
    // the goal stepper below share one value; re-reading the stored
    // goal each recomposition keeps external changes (widget, restore)
    // visible, and own updates save first so the re-read matches.
    // Repository + stored goal read once, not on every recomposition
    // (LOW); an hourly re-read keeps widget/restore changes visible.
    val weeklyGoalRepo = remember(uiContext) { SerieeRepository(uiContext) }
    var weeklyGoal by rememberSaveable {
        mutableIntStateOf(weeklyGoalRepo.loadWeeklyGoal())
    }
    LaunchedEffect(now / 3_600_000L) {
        val stored = weeklyGoalRepo.loadWeeklyGoal()
        if (stored != weeklyGoal) weeklyGoal = stored
    }
    val onWeeklyGoalChange: (Int) -> Unit = { next ->
        val clamped = next.coerceIn(1, 99)
        if (clamped != weeklyGoal) {
            weeklyGoalRepo.saveWeeklyGoal(clamped)
            weeklyGoal = clamped
            WeeklyGoalWidgetProvider().notifyChanged(uiContext)
        }
    }
    // "Clear filters" must clear every cause of an empty list (hunt8 H4):
    // search, status filter, quick filter and snoozes alike.
    val clearAllProgressFilters: () -> Unit = {
        query = ""
        filter = LibraryFilter.All
        quickFilter = ProgressQuickFilter.All
        if (snoozedUntil.isNotEmpty()) {
            val editor = uiPrefs.edit()
            snoozedUntil.keys.forEach { editor.remove("snooze_" + it) }
            editor.apply()
            snoozedUntil = emptyMap()
        }
    }
    val smartReasons = remember(smartRanked) {
        smartRanked.associate { it.item.id to it.reason }
    }

    // Catch-up estimates (issue #450): derived once per list/history/day,
    // not per card recomposition.
    val catchupPredictions = remember(list, history, now / 86_400_000L) {
        list.mapNotNull { item ->
            CatchupPrediction.predict(item, history, now)
                ?.takeIf { it.state != CatchupPrediction.State.InsufficientData }
                ?.let { item.id to it }
        }.toMap()
    }

    val topInset = padding.calculateTopPadding()
    val bottomInset = padding.calculateBottomPadding()

    // Hoisted so the floating controls pill below can watch the scroll
    // position and scroll back to the strip on tap.
    val listState = rememberLazyListState()
    val controlsScrolledAway by remember {
        derivedStateOf {
            // The header (title, subtitle, streak card) is item 0. The pill
            // takes over only once that header has fully scrolled past the
            // viewport start and the sticky controls strip is pinned under
            // the floating chrome.
            listState.firstVisibleItemIndex > 0
        }
    }
    // Same cutout-aware drop as the Library pill: centred at the top is
    // where a punch-hole front camera lives, and the page inset does not
    // include the display cutout. The trailing gap is 2dp (16dp in 0.8.0,
    // then 8dp, then 4dp): the pill sat low enough to cover the first card's title
    // while scrolling (0.8.0/0.8.1 screenshots); raising it keeps the
    // cutout term above, so the centred pill still clears a punch-hole
    // by the top chrome height plus the delta plus this gap.
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val pillTop = topInset + (cutoutTop - statusBarTop).coerceAtLeast(0.dp) + 2.dp

    // The floating pill works in place: its search button expands the pill
    // into a search field and its filter button opens the status menu,
    // both right where the pill floats — no scroll back to the top. When
    // the strip itself comes back into view the pill hands over to it.
    var pillSearchOpen by rememberSaveable { mutableStateOf(false) }
    var pillFilterOpen by remember { mutableStateOf(false) }
    val pillSearchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(controlsScrolledAway, pillSearchOpen) {
        // Only while the field is actually composed: the pill is removed as
        // soon as the strip returns, and requesting focus for a missing field
        // would throw.
        if (controlsScrolledAway && pillSearchOpen) pillSearchFocusRequester.requestFocus()
    }
    LaunchedEffect(controlsScrolledAway) {
        if (!controlsScrolledAway) {
            pillSearchOpen = false
            pillFilterOpen = false
        }
    }

    // Back closes one transient layer at a time (issue #349): the pill
    // filter menu, then the pill search field, then the strip search
    // field. The query is kept (the pill/strip still show it); only the
    // open UI closes. With nothing open this handler is disabled and the
    // shell ladder applies (Progress + nothing open exits).
    val focusManager = LocalFocusManager.current
    BackHandler(
        enabled = isCurrentTab && (pillFilterOpen || pillSearchOpen || searchExpanded)
    ) {
        when {
            pillFilterOpen -> pillFilterOpen = false
            pillSearchOpen -> {
                pillSearchOpen = false
                focusManager.clearFocus()
            }
            else -> {
                searchExpanded = false
                focusManager.clearFocus()
            }
        }
    }

    // One scroll container for the whole screen. On short/narrow devices the
    // header alone can be taller than the viewport; keeping it fixed would push
    // the empty state (and its CTA) off-screen and underneath the floating nav
    // bar. The bottom content padding reserves that chrome so the last element
    // can always be scrolled above it.
    Box(
        Modifier
            .fillMaxSize()
            .nestedScroll(stripScrollConnection)
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("progress_list"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topInset + 4.dp,
            bottom = bottomInset + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header pieces are separate Lazy items (hunt8 M7): one tall item
        // pushed the sticky controls below the fold in landscape / large
        // font and delayed the floating pill.
        item(key = "progress-header", contentType = "header") {
            val marathonShowing = (marathonOpen || marathonPlan != null) && !marathonHidden
            Column {
            ProgressGreetingHeader(
                now = now,
                newToday = newToday,
                streakDays = streakDays,
                weeklyWatched = weeklyWatched,
                weeklyGoal = weeklyGoal,
                collapsed = headerCollapsed,
                onToggleCollapsed = {
                    headerCollapsed = !headerCollapsed
                    uiPrefs.edit().putBoolean("collapsed", headerCollapsed).apply()
                },
                onSpin = onSpinWheel,
                onMarathon = {
                    // With an active plan the toggle must still hide/show
                    // the card instead of being a no-op (hunt8 M5).
                    if (marathonShowing) marathonHidden = true
                    else { marathonOpen = true; marathonHidden = false }
                },
                marathonExpanded = marathonShowing && !headerCollapsed,
                density = cardDensity,
                viewStyle = viewStyle,
                onCycleView = { setViewStyle(viewStyle.next()) },
                onLongPressView = { viewPickerOpen = true },
                onShowLabel = showIconLabel
            )
            // Unfinished reminder (issue #600): inside the header item so
            // a hidden card leaves no empty Lazy item gap behind.
            UnfinishedReminderCard(
                list = list,
                history = history,
                now = now,
                onOpen = onOpen,
                modifier = Modifier.padding(top = 12.dp)
            )
            }
        }
        if (!headerCollapsed) {
            item(key = "progress-streak", contentType = "header") {
                StreakCard(
                    streakDays = streakDays,
                    bestStreak = bestStreak,
                    watchDays = watchDays,
                    history = history,
                    now = now,
                    weeklyGoal = weeklyGoal,
                    onWeeklyGoalChange = onWeeklyGoalChange
                )
            }
            if ((marathonOpen || marathonPlan != null) && !marathonHidden) {
                item(key = "progress-marathon", contentType = "header") {
                    MarathonModeCard(
                        items = list,
                        plan = marathonPlan,
                        onStart = onStartMarathon,
                        onPaceChange = onMarathonPaceChange,
                        onEnd = onEndMarathon,
                        onOpen = onOpen,
                        now = now
                    )
                }
            }
        }
        headerItem?.let { hero ->
                item(key = "progress-hero", contentType = "header") {
                    if (viewStyle == ProgressViewStyle.Focus) {
                        ProgressFocusCard(
                            item = hero, now = now,
                            canMark = canMarkNextEpisode(hero, progressLocked, now),
                            canSnooze = canSnoozeProgress(hero, progressLocked),
                            onOpen = { onOpen(hero) },
                            onMark = { onStep(hero, true) },
                            onSnooze = { onSnoozeItem(hero) },
                            onFinishSeason = { onFinishSeason(hero) },
                            onShowLabel = showIconLabel
                        )
                    } else {
                        ProgressHeroCard(
                            item = hero,
                            onOpen = { onOpen(hero) },
                            onIncrement = { onStep(hero, true) },
                            canMarkNext = canMarkNextEpisode(hero, progressLocked, now),
                            now = now
                        )
                    }
                }
        }
        // Search, the status filter and the progress lock share one sticky
        // row so the controls stay reachable while the list scrolls. The
        // opaque background matches the screen, so cards slide cleanly
        // underneath instead of showing through.
        stickyHeader(key = "progress-controls", contentType = "controls") {
            val searchFocusRequester = remember { FocusRequester() }
            LaunchedEffect(searchExpanded) {
                if (searchExpanded) searchFocusRequester.requestFocus()
            }
            val pillVPad by animateDpAsState(
                targetValue = if (stripSlim) 3.dp else 6.dp,
                animationSpec = motionSpec(tween(220, easing = SerieeMotion.StandardEasing)),
                label = "progressStripPillPad"
            )
            val searchPad by animateDpAsState(
                targetValue = if (stripSlim) 7.dp else 10.dp,
                animationSpec = motionSpec(tween(220, easing = SerieeMotion.StandardEasing)),
                label = "progressStripSearchPad"
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    // Once scrolled away the floating pill replaces this
                    // strip; fade it out entirely instead of leaving a
                    // ghost sliver pinned under the top chrome (visible
                    // above the Seriee pill in 0.8.1 screenshots). Keep it
                    // drawn while its own search field is the active one.
                    .alpha(if (controlsScrolledAway && !searchExpanded) 0f else 1f)
                    // The sticky controls float as one rounded pill on
                    // every theme — the arrangement the glass themes got
                    // first (the real lens on Liquid, API 33+) — aligned
                    // with the page content like the floating top bar, no
                    // full-width band behind the buttons. liquidGlass
                    // renders the pill per theme: a lens/translucent
                    // surface on glass styles (still covering the content
                    // scrolling underneath), a solid surface with the
                    // theme border elsewhere, the offset-shadow box on
                    // Neo-Brutalism, square corners on Metro.
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .liquidGlass(
                        shape = RoundedCornerShape(24.dp),
                        tint = p.surface,
                        lens = true
                    )
                    .animateContentSize(motionSpec(tween(220, easing = SerieeMotion.StandardEasing)))
                    .padding(horizontal = 8.dp, vertical = pillVPad)
                    // Once scrolled away the floating pill is the visible
                    // control set; keeping this strip in semantics too
                    // duplicates search/filter/lock for TalkBack (#348).
                    .hiddenFromSemantics(
                        progressStripSemanticsHidden(
                            controlsScrolledAway, searchExpanded, pillSearchOpen
                        )
                    )
            ) {
                if (searchExpanded) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SField(
                            value = query,
                            onChange = { query = it },
                            placeholder = stringResource(R.string.search_progress_placeholder),
                            filled = true,
                            leading = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            trailing = if (query.isNotBlank()) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clickable(role = Role.Button) { query = "" },
                                                                                    contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.clear_search),
                                            modifier = Modifier.size(18.dp),
                                            tint = if (p.isNeoBrutalist) p.text else p.muted
                                        )
                                    }
                                }
                            } else null,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(searchFocusRequester)
                        )
                        IconButton(onClick = {
                            searchExpanded = false
                            query = ""
                        }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = p.muted
                            )
                        }
                    }
                } else {
                    // FlowRow: on narrow screens the trailing controls
                    // wrap to a second line instead of being squeezed
                    // off-screen (hunt9 M7).
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val pillShape = RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 50.dp)
                        val pillStyle = if (p.isNeoBrutalist) {
                            Modifier.neoBrutalist(
                                backgroundColor = p.card,
                                borderColor = p.border,
                                shadowColor = NeoBrutalistColors.Black,
                                borderWidth = 2.dp,
                                shadowOffset = 3.dp,
                                cornerRadius = 8.dp
                            )
                        } else {
                            Modifier
                                .themedSurface(pillShape, p.card)
                        }
                        val searchDescription = if (query.isNotBlank()) {
                            query
                        } else {
                            stringResource(R.string.progress_search_button)
                        }
                        Row(
                            Modifier
                                .align(Alignment.CenterVertically)
                                .then(pillStyle)
                                .clickable(role = Role.Button) { searchExpanded = true }
                                .semantics { contentDescription = searchDescription }
                                .padding(horizontal = 14.dp, vertical = searchPad),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                tint = p.muted,
                                modifier = Modifier.size(18.dp)
                            )
                            // In the slim state the label folds away and the
                            // pill is just the icon — unless a query is
                            // active, in which case the term stays visible
                            // as the active-filter indicator.
                            AnimatedVisibility(
                                visible = !stripSlim || query.isNotBlank(),
                                enter = expandHorizontally(motionSpec(tween(200, easing = SerieeMotion.StandardEasing))) +
                                    fadeIn(motionSpec(tween(160, easing = SerieeMotion.StandardEasing))),
                                exit = shrinkHorizontally(motionSpec(tween(180, easing = SerieeMotion.StandardEasing))) +
                                    fadeOut(motionSpec(tween(120, easing = SerieeMotion.StandardEasing)))
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (query.isNotBlank()) query else stringResource(R.string.progress_search_button),
                                        fontSize = 13.sp,
                                        color = p.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        // One dropdown beside Search for every filter:
                        // All / New episode / Almost done / Not started
                        // first, then the status filters. No chip row.
                        val quickLabels = mapOf(
                            ProgressQuickFilter.All to stringResource(R.string.filter_all),
                            ProgressQuickFilter.NewEpisode to stringResource(R.string.progress_filter_new),
                            ProgressQuickFilter.AlmostDone to stringResource(R.string.progress_filter_almost),
                            ProgressQuickFilter.NotStarted to stringResource(R.string.progress_filter_not_started)
                        )
                        val choiceLabel: (ProgressFilterChoice) -> String = { choice ->
                            if (choice.quick != ProgressQuickFilter.All) {
                                quickLabels.getValue(choice.quick)
                            } else {
                                filterOptions.firstOrNull { it.first == choice.status }?.second ?: ""
                            }
                        }
                        val choiceCount: (ProgressFilterChoice) -> Int = { choice ->
                            if (choice.quick != ProgressQuickFilter.All) {
                                quickDropdownCounts[choice.quick] ?: 0
                            } else {
                                filterCounts[choice.status] ?: 0
                            }
                        }
                        val selectedChoice = progressFilterChoiceFor(filter, quickFilter)
                        Box {
                            ProgressIconButton(
                                Icons.Filled.FilterList,
                                stringResource(R.string.progress_filter_label),
                                active = selectedChoice?.let {
                                    it.quick != ProgressQuickFilter.All ||
                                        it.status != LibraryFilter.All
                                } == true,
                                onLongClick = {
                                    showIconLabel(
                                        selectedChoice?.let(choiceLabel) ?: ""
                                    )
                                },
                                onClick = { filterMenuOpen = true }
                            )
                            val scaledDensity = LocalDensity.current
                            DropdownMenu(
                                expanded = filterMenuOpen,
                                onDismissRequest = { filterMenuOpen = false },
                                shape = themedMenuShape(p),
                                containerColor = p.popupContainerColor(),
                                tonalElevation = 0.dp,
                                shadowElevation = themedMenuShadow(p),
                                border = themedMenuBorder(p)
                            ) {
                                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                                    progressFilterChoices().forEach { choice ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "${choiceLabel(choice)} (${choiceCount(choice)})",
                                                    color = p.text
                                                )
                                            },
                                            onClick = {
                                                filter = choice.status
                                                quickFilter = choice.quick
                                                filterMenuOpen = false
                                            },
                                            leadingIcon = if (choice == selectedChoice) {
                                                {
                                                    Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = null,
                                                        tint = p.text,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            } else null
                                        )
                                    }
                                }
                            }
                        }
                        val smartDescription = stringResource(
                            if (smartOrder) R.string.smart_order_off else R.string.smart_order_on
                        )
                        Box(
                            Modifier
                                .size(48.dp)
                                .clickable(role = Role.Button) { onToggleSmartOrder(!smartOrder) }
                                .semantics { contentDescription = smartDescription }
                                .testTag("progress-smart-order"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .themedSurface(
                                        RoundedCornerShape(50),
                                        if (smartOrder) p.primary else p.chip
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (smartOrder) p.onPrimary else p.muted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        val lockDescription = stringResource(
                            if (progressLocked) R.string.unlock_progress else R.string.lock_progress
                        )
                        Box(
                            Modifier
                                .size(48.dp)
                                .clickable(role = Role.Button) { onToggleProgressLock(!progressLocked) }
                                .semantics { contentDescription = lockDescription },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .themedSurface(
                                        RoundedCornerShape(50),
                                        if (progressLocked) p.primary else p.chip
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (progressLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                    contentDescription = null,
                                    tint = if (progressLocked) p.onPrimary else p.muted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        ProgressIconButton(
                            viewStyle.icon(),
                            stringResource(R.string.progress_view_style),
                            onLongClick = { viewPickerOpen = true },
                            onClick = { setViewStyle(viewStyle.next()) }
                        )
                        val spinToolbarLabel = stringResource(R.string.spin_to_watch)
                        ProgressIconButton(
                            Icons.Filled.Casino, spinToolbarLabel,
                            onLongClick = { showIconLabel(spinToolbarLabel) },
                            onClick = onSpinWheel
                        )
                        val marathonToolbarLabel = stringResource(R.string.marathon_title)
                        ProgressIconButton(
                            Icons.Filled.Whatshot, marathonToolbarLabel,
                            onLongClick = { showIconLabel(marathonToolbarLabel) },
                            onClick = {
                                if ((marathonOpen || marathonPlan != null) && !marathonHidden) {
                                    marathonHidden = true
                                } else { marathonOpen = true; marathonHidden = false }
                            }
                        )
                    }
                }
                // Quick-filter / snooze state stays visible (and clearable)
                // in the sticky strip (hunt8 H4/M4): the header chips scroll
                // away, and a snoozed or quick-filtered list otherwise
                // looks mysteriously short with no escape.
                if (quickFilter != ProgressQuickFilter.All || snoozedCount > 0) {
                    val activeFilterParts = mutableListOf<String>()
                    if (quickFilter != ProgressQuickFilter.All) {
                        activeFilterParts += stringResource(
                            R.string.progress_quick_filter_active,
                            stringResource(
                                when (quickFilter) {
                                    ProgressQuickFilter.NewEpisode ->
                                        R.string.progress_filter_new
                                    ProgressQuickFilter.AlmostDone ->
                                        R.string.progress_filter_almost
                                    ProgressQuickFilter.NotStarted ->
                                        R.string.progress_filter_not_started
                                    ProgressQuickFilter.All -> R.string.filter_all
                                }
                            )
                        )
                    }
                    if (snoozedCount > 0) {
                        activeFilterParts +=
                            stringResource(R.string.progress_snoozed_count, snoozedCount)
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            activeFilterParts.joinToString(" \u00b7 "),
                            fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.text,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            stringResource(R.string.clear_filters),
                            fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            color = p.primaryForeground,
                            modifier = Modifier
                                .clickable(role = Role.Button) { clearAllProgressFilters() }
                                .padding(horizontal = 8.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }

        if (smartOrder && displayed.isNotEmpty()) {
            item(key = "progress-smart-hint", contentType = "hint") {
                Text(
                    stringResource(R.string.smart_order_reorder_hint),
                    fontSize = 12.sp,
                    color = p.muted,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }

        if (displayed.isEmpty()) {
            item(key = "progress-empty", contentType = "empty") {
                if (query.isBlank() && list.isEmpty()) {
                    EmptyState(
                        icon = Icons.Filled.LiveTv,
                        title = stringResource(R.string.empty_progress_title),
                        hint = stringResource(R.string.empty_progress_hint),
                        ctaLabel = stringResource(R.string.add_first_title),
                        onCta = onAdd,
                        mascot = true,
                        modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                    )
                } else {
                    EmptyState(
                        icon = Icons.Filled.SearchOff,
                        title = if (query.isNotBlank()) {
                            stringResource(R.string.no_search_results, query)
                        } else {
                            stringResource(R.string.no_shows)
                        },
                        hint = stringResource(R.string.empty_library_filters_hint),
                        ctaLabel = stringResource(R.string.clear_filters),
                        onCta = clearAllProgressFilters,
                        // Filtered-empty is also where a missing title is
                        // noticed (#362): offer Add beside Clear filters.
                        secondaryCtaLabel = stringResource(R.string.add),
                        onSecondaryCta = onAdd,
                        notFound = true,
                        modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                    )
                }
            }
        } else {
            // One content type for every card: the card structure is the
            // same whatever the media type, so a single reuse pool
            // recycles compositions instead of partitioning by type
            // (same as Library, PR #247).
            // Groups are exactly what renders (hunt8 H3): drag and
            // TalkBack Move up/down reorder inside one section/day group
            // only, so a swap is always visible and the hero or hidden
            // titles never take part.
            if (viewStyle == ProgressViewStyle.Queue) {
                items(
                    progressQueueOrder(displayed, now),
                    key = { "queue-" + it.id }, contentType = { "progress" }
                ) { item ->
                    ProgressQueueRow(
                        item, now,
                        canMarkNextEpisode(item, progressLocked, now),
                        canSnoozeProgress(item, progressLocked),
                        onOpen = { onOpen(item) },
                        onMark = { onStep(item, true) },
                        onSnooze = { onSnoozeItem(item) },
                        onFinishSeason = { onFinishSeason(item) },
                        onShowLabel = showIconLabel
                    )
                }
            }
            if (viewStyle != ProgressViewStyle.Queue) renderGroups.forEach { group ->
                val section = group.section
                if (group.showSectionHeader && section != null) {
                    item(key = "section-" + section.name, contentType = "section") {
                        val sectionCollapsed = group.items.isEmpty()
                        ProgressSectionHeader(
                            title = stringResource(section.labelRes()),
                            count = group.sectionCount,
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (group.items.isNotEmpty()) {
                                        val sectionSpinLabel =
                                            stringResource(R.string.progress_section_spin)
                                        ProgressIconButton(
                                            Icons.Filled.Casino, sectionSpinLabel,
                                            onLongClick = { showIconLabel(sectionSpinLabel) },
                                            onClick = {
                                                group.items.randomOrNull()?.let(onOpen)
                                            }
                                        )
                                    }
                                    ProgressIconButton(
                                        if (sectionCollapsed) Icons.Filled.ExpandMore
                                        else Icons.Filled.ExpandLess,
                                        stringResource(
                                            if (sectionCollapsed) {
                                                R.string.progress_expand_section
                                            } else R.string.progress_collapse_section
                                        ),
                                        onClick = {
                                            val next = if (section in collapsedSections) {
                                                collapsedSections - section
                                            } else collapsedSections + section
                                            collapsedSections = next
                                            uiPrefs.edit().putStringSet(
                                                "collapsed_sections",
                                                next.map { it.name }.toSet()
                                            ).apply()
                                            // Keep legacy toggles in sync so the
                                            // old default-collapse rules agree.
                                            if (section == ProgressSection.NotStarted) {
                                                showNotStarted = section !in next
                                            }
                                            if (section == ProgressSection.FinishedPaused) {
                                                showFinishedPaused = section !in next
                                            }
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
                if (group.showDayHeader && section == ProgressSection.Watching) {
                    item(
                        key = "day-" + section.name + (group.day?.toString() ?: "none"),
                        contentType = "day"
                    ) {
                        val locale = LocalConfiguration.current.primaryLocale()
                        Text(
                            if (group.day != null) {
                                group.day.format(
                                    java.time.format.DateTimeFormatter
                                        .ofPattern("EEEE, d MMM", locale)
                                )
                            } else {
                                stringResource(R.string.progress_day_no_upcoming)
                            },
                            fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = p.muted
                        )
                    }
                }
                when (viewStyle) {
                    ProgressViewStyle.Grid2, ProgressViewStyle.Grid3 -> {
                        val cols = if (viewStyle == ProgressViewStyle.Grid2) 2 else 3
                        items(
                            group.items.chunked(cols),
                            key = { row -> "grid-" + row.first().id },
                            contentType = { "progress-grid" }
                        ) { row ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                row.forEach { item ->
                                    ProgressPosterTile(
                                        item = item,
                                        width = if (cols == 2) 150.dp else 104.dp,
                                        canMark = canMarkNextEpisode(item, progressLocked, now),
                                        onOpen = { onOpen(item) },
                                        onMark = { onStep(item, true) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    ProgressViewStyle.Rail -> {
                        if (group.items.isNotEmpty()) {
                            item(
                                key = "rail-" + (section?.name ?: "smart"),
                                contentType = "progress-rail"
                            ) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(group.items, key = { it.id }) { item ->
                                        ProgressPosterTile(
                                            item = item, width = 120.dp,
                                            canMark = canMarkNextEpisode(item, progressLocked, now),
                                            onOpen = { onOpen(item) },
                                            onMark = { onStep(item, true) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    ProgressViewStyle.Banner, ProgressViewStyle.Timeline,
                    ProgressViewStyle.Queue -> {
                        items(group.items, key = { it.id }, contentType = { "progress" }) { item ->
                            val canMark = canMarkNextEpisode(item, progressLocked, now)
                            val canSnooze = canSnoozeProgress(item, progressLocked)
                            when (viewStyle) {
                                ProgressViewStyle.Banner -> ProgressBannerRow(
                                    item, now, canMark, canSnooze,
                                    onOpen = { onOpen(item) },
                                    onMark = { onStep(item, true) },
                                    onSnooze = { onSnoozeItem(item) },
                                    onFinishSeason = { onFinishSeason(item) },
                                    onShowLabel = showIconLabel
                                )
                                ProgressViewStyle.Timeline -> ProgressTimelineRow(
                                    item, now, canMark, canSnooze,
                                    onOpen = { onOpen(item) },
                                    onMark = { onStep(item, true) },
                                    onSnooze = { onSnoozeItem(item) },
                                    onFinishSeason = { onFinishSeason(item) },
                                    onShowLabel = showIconLabel
                                )
                                else -> ProgressQueueRow(
                                    item, now, canMark, canSnooze,
                                    onOpen = { onOpen(item) },
                                    onMark = { onStep(item, true) },
                                    onSnooze = { onSnoozeItem(item) },
                                    onFinishSeason = { onFinishSeason(item) },
                                    onShowLabel = showIconLabel
                                )
                            }
                        }
                    }
                    else -> {
                        items(group.items, key = { it.id }, contentType = { "progress" }) { item ->
                            ProgressCard(
                                item = item, now = now,
                                onClick = { onOpen(item) },
                                onIncrement = { onStep(item, true) },
                                onDecrement = { onStep(item, false) },
                                progressLocked = progressLocked,
                                catchup = catchupPredictions[item.id],
                                smartReason = if (smartOrder) {
                                    smartReasons[item.id] ?: SmartReason.None
                                } else SmartReason.None,
                                density = cardDensity,
                                snoozeLabel = snoozeActionLabel,
                                onSnooze = { onSnoozeItem(item) },
                                isReordering = { dragState.draggingId != null },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = null,
                                    placementSpec = motionSpec(SerieeMotion.PlacementSpring),
                                    fadeOutSpec = null
                                ).dragReorderItem(
                                    state = dragState, id = item.id,
                                    dragEnabled = !smartOrder, actionsEnabled = !smartOrder,
                                    listState = listState, spacingPx = reorderSpacingPx,
                                    moveUpLabel = moveUpLabel, moveDownLabel = moveDownLabel,
                                    currentOrder = { group.items.map { it.id } },
                                    onCommit = onReorder
                                )
                            )
                        }
                    }
                }
            }
        }
    }

        // Floating controls pill. The sticky strip sticks to the very top
        // edge of the list — underneath the floating chrome — so once the
        // header scrolls away the controls are effectively gone until the
        // user scrolls all the way back. Like the Library pill, this
        // overlay keeps search, filter and the lock one tap away while
        // scrolling, and it works in place: search expands the pill into
        // a search field, filter opens the status menu anchored to the
        // pill, and the lock toggles where it sits.
        AnimatedVisibility(
            visible = controlsScrolledAway && pillSearchOpen,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = pillTop),
            enter = fadeIn(motionSpec(tween(180, easing = SerieeMotion.StandardEasing))) +
                scaleIn(initialScale = 0.9f, animationSpec = motionSpec(tween(220, easing = SerieeMotion.StandardEasing))),
            exit = fadeOut(motionSpec(tween(140, easing = SerieeMotion.StandardEasing))) +
                scaleOut(targetScale = 0.9f, animationSpec = motionSpec(tween(160, easing = SerieeMotion.StandardEasing)))
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
                    .liquidGlass(
                        shape = RoundedCornerShape(24.dp),
                        tint = p.surface,
                        lens = true
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    // During the exit animation this form is no longer the
                    // visible set; keep it out of semantics (#348).
                    .hiddenFromSemantics(!(controlsScrolledAway && pillSearchOpen))
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SField(
                        value = query,
                        onChange = { query = it },
                        placeholder = stringResource(R.string.search_progress_placeholder),
                        filled = true,
                        leading = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailing = if (query.isNotBlank()) {
                            {
                                Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clickable(role = Role.Button) { query = "" },
                                                                                    contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.clear_search),
                                            modifier = Modifier.size(18.dp),
                                            tint = if (p.isNeoBrutalist) p.text else p.muted
                                        )
                                    }
                            }
                        } else null,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(pillSearchFocusRequester)
                    )
                    IconButton(onClick = {
                        pillSearchOpen = false
                        query = ""
                    }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = p.muted
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = controlsScrolledAway && !searchExpanded && !pillSearchOpen,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = pillTop),
            enter = fadeIn(motionSpec(tween(180, easing = SerieeMotion.StandardEasing))) +
                scaleIn(initialScale = 0.85f, animationSpec = motionSpec(tween(220, easing = SerieeMotion.StandardEasing))),
            exit = fadeOut(motionSpec(tween(140, easing = SerieeMotion.StandardEasing))) +
                scaleOut(targetScale = 0.85f, animationSpec = motionSpec(tween(160, easing = SerieeMotion.StandardEasing)))
        ) {
            Row(
                modifier = Modifier
                    .liquidGlass(
                        shape = RoundedCornerShape(50.dp),
                        tint = p.surface,
                        lens = true
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .hiddenFromSemantics(
                        progressPillSemanticsHidden(
                            controlsScrolledAway, searchExpanded, pillSearchOpen
                        )
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(onClick = { pillSearchOpen = true }) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = stringResource(R.string.progress_search_button),
                        tint = p.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box {
                    IconButton(onClick = { pillFilterOpen = true }) {
                        Icon(
                            Icons.Filled.FilterList,
                            contentDescription = stringResource(R.string.progress_filter_label),
                            tint = p.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    // Display size: re-provide the activity's scaled
                    // density inside the popup window (see ThemeMenu).
                    val scaledDensity = LocalDensity.current
                    DropdownMenu(
                        expanded = pillFilterOpen,
                        onDismissRequest = { pillFilterOpen = false },
                        shape = if (p.isNeoBrutalist) RoundedCornerShape(8.dp) else RoundedCornerShape(20.dp),
                        containerColor = p.popupContainerColor(),
                        tonalElevation = 0.dp,
                        shadowElevation = themedMenuShadow(p),
                        border = themedMenuBorder(p)
                    ) {
                        CompositionLocalProvider(LocalDensity provides scaledDensity) {
                        val pillQuickLabels = mapOf(
                            ProgressQuickFilter.All to stringResource(R.string.filter_all),
                            ProgressQuickFilter.NewEpisode to stringResource(R.string.progress_filter_new),
                            ProgressQuickFilter.AlmostDone to stringResource(R.string.progress_filter_almost),
                            ProgressQuickFilter.NotStarted to stringResource(R.string.progress_filter_not_started)
                        )
                        progressFilterChoices().forEach { choice ->
                            val label = if (choice.quick != ProgressQuickFilter.All) {
                                pillQuickLabels.getValue(choice.quick)
                            } else {
                                filterOptions.firstOrNull { it.first == choice.status }?.second ?: ""
                            }
                            val count = if (choice.quick != ProgressQuickFilter.All) {
                                quickDropdownCounts[choice.quick] ?: 0
                            } else {
                                filterCounts[choice.status] ?: 0
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "$label ($count)",
                                        color = p.text,
                                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    filter = choice.status
                                    quickFilter = choice.quick
                                    pillFilterOpen = false
                                },
                                leadingIcon = if (choice == progressFilterChoiceFor(filter, quickFilter)) {
                                    {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = p.text,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null
                            )
                        }
                        }
                    }
                }
                IconButton(onClick = { onToggleSmartOrder(!smartOrder) }) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = stringResource(
                            if (smartOrder) R.string.smart_order_off else R.string.smart_order_on
                        ),
                        tint = if (smartOrder) p.primaryForeground else p.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = { onToggleProgressLock(!progressLocked) }) {
                    Icon(
                        imageVector = if (progressLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = stringResource(
                            if (progressLocked) R.string.unlock_progress else R.string.lock_progress
                        ),
                        tint = if (progressLocked) p.primaryForeground else p.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = { setViewStyle(viewStyle.next()) }) {
                    Icon(
                        imageVector = viewStyle.icon(),
                        contentDescription = stringResource(R.string.progress_view_style),
                        tint = p.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
                // Spin/Marathon live in the floating pill too, so they
                // stay reachable while scrolled (hunt9 M7).
                IconButton(onClick = onSpinWheel) {
                    Icon(
                        imageVector = Icons.Filled.Casino,
                        contentDescription = stringResource(R.string.spin_to_watch),
                        tint = p.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = {
                    if ((marathonOpen || marathonPlan != null) && !marathonHidden) {
                        marathonHidden = true
                    } else { marathonOpen = true; marathonHidden = false }
                }) {
                    Icon(
                        imageVector = Icons.Filled.Whatshot,
                        contentDescription = stringResource(R.string.marathon_title),
                        tint = p.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (quickFilter != ProgressQuickFilter.All || snoozedCount > 0) {
                    IconButton(onClick = {
                        quickFilter = ProgressQuickFilter.All
                        val ids = snoozedUntil.keys
                        snoozedUntil = emptyMap()
                        uiPrefs.edit().apply {
                            ids.forEach { remove("snooze_" + it) }
                        }.apply()
                    }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.clear_filters),
                            tint = p.primaryForeground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (viewPickerOpen) {
            ProgressViewPickerDialog(
                current = viewStyle,
                sectionOrder = sectionOrder,
                onPick = { style -> setViewStyle(style); viewPickerOpen = false },
                onMoveSection = { section, delta ->
                    val next = moveProgressSection(sectionOrder, section, delta)
                    sectionOrder = next
                    uiPrefs.edit().putString(
                        "section_order", next.joinToString(",") { it.name }
                    ).apply()
                },
                onDismiss = { viewPickerOpen = false }
            )
        }
        ConfettiBurst(confettiTrigger)
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = bottomInset + 16.dp)
        ) { data ->
            // Same themed snackbar as the shell undo host.
            Box(Modifier.themedLoadingSurface(p)) {
                Snackbar(
                    snackbarData = data,
                    shape = themedLoadingShape(p),
                    containerColor = Color.Transparent,
                    contentColor = themedLoadingForeground(p),
                    actionColor = themedLoadingAccent(p),
                    actionContentColor = themedLoadingAccent(p)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgressCard(
    item: MediaItem,
    now: Long,
    onClick: () -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    progressLocked: Boolean = false,
    catchup: CatchupPrediction.Prediction? = null,
    smartReason: SmartReason = SmartReason.None,
    density: ProgressDensity = ProgressDensity.Comfortable,
    snoozeLabel: String = "",
    onSnooze: () -> Unit = {},
    isReordering: () -> Boolean = { false },
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val shape = themeCardShape()
    // Card swipe (hunt8 H2): density-based threshold (was raw 120px),
    // the same gates as the stepper/snooze rules, fresh callbacks via
    // rememberUpdatedState (was stale composition-time captures), a
    // small visual follow, cancel handling, and no firing while a
    // long-press reorder drag is running or the gesture turns vertical.
    val latestOnIncrement by rememberUpdatedState(onIncrement)
    val latestOnSnooze by rememberUpdatedState(onSnooze)
    val latestCanMark by rememberUpdatedState(canMarkNextEpisode(item, progressLocked, now))
    val latestCanSnooze by rememberUpdatedState(canSnoozeProgress(item, progressLocked))
    val latestIsReordering by rememberUpdatedState(isReordering)
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current ==
        androidx.compose.ui.unit.LayoutDirection.Rtl
    var swipeOffset by remember(item.id) { mutableFloatStateOf(0f) }
    val swipeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    val swipeFollowPx = with(LocalDensity.current) { 28.dp.toPx() }
    val swipeModifier = Modifier
        .graphicsLayer { translationX = swipeOffset.coerceIn(-swipeFollowPx, swipeFollowPx) }
        .pointerInput(item.id, swipeThresholdPx) {
            var totalX = 0f
            var totalY = 0f
            detectHorizontalDragGestures(
                onDragStart = {
                    totalX = 0f
                    totalY = 0f
                    swipeOffset = 0f
                },
                onHorizontalDrag = { change, drag ->
                    totalX += drag
                    totalY += change.position.y - change.previousPosition.y
                    swipeOffset = totalX
                },
                onDragEnd = {
                    val action = if (latestIsReordering() ||
                        kotlin.math.abs(totalY) > kotlin.math.abs(totalX)
                    ) {
                        ProgressSwipeAction.None
                    } else {
                        progressSwipeAction(
                            totalPx = totalX,
                            thresholdPx = swipeThresholdPx,
                            canMarkNext = latestCanMark,
                            canSnooze = latestCanSnooze,
                            rtl = isRtl
                        )
                    }
                    swipeOffset = 0f
                    when (action) {
                        ProgressSwipeAction.MarkNext -> latestOnIncrement()
                        ProgressSwipeAction.Snooze -> latestOnSnooze()
                        ProgressSwipeAction.None -> Unit
                    }
                },
                onDragCancel = { swipeOffset = 0f }
            )
        }
    // Memoize date-derived strings (they call SimpleDateFormat etc.)
    // Month-year/TBA premieres show their month/TBA label; only an
    // exact date gets a countdown.
    val exactRelease = com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item)
    val scheduleLabel = remember(item, now) {
        ReminderScheduler.formatScheduleLabel(context, item)
    }
    val badgeText = remember(item, now) {
        when {
            item.status != WatchStatus.ComingSoon -> ""
            exactRelease != null ->
                ReminderScheduler.countdownShortBadge(context, exactRelease, now)
            else -> scheduleLabel
        }
    }
    val badgeLong = remember(item, now) {
        when {
            item.status != WatchStatus.ComingSoon -> ""
            exactRelease != null ->
                ReminderScheduler.countdownBadgeText(context, exactRelease, now)
            else -> scheduleLabel
        }
    }
    val detailedText = remember(item, now) {
        when {
            item.status != WatchStatus.ComingSoon -> ""
            exactRelease != null ->
                ReminderScheduler.countdownDetailedText(context, exactRelease, now)
            else -> scheduleLabel
        }
    }
    // Airing episodes get the short pill; premieres keep their countdown badge.
    val airingBadge = remember(item, now) { progressBadgeLabel(context, item, now) }
    val premiereBadge = badgeText.takeIf { it.isNotBlank() }
    // Keyed on the minute tick too (issue #363): `now` comes from the
    // screen's rememberNow(), which already parks while off-screen /
    // animations are inactive, so the label cannot go stale on screen.
    val relTime = remember(item.updatedAt, now / 60_000L) { relativeTime(context, item.updatedAt, now) }
    val visualProgress = remember(item, now) {
        val daysLeft = ReminderScheduler.daysUntilRelease(exactRelease, now)
        ((30 - daysLeft).coerceIn(1, 30) / 30f)
    }

    val cardContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(
                width = if (density == ProgressDensity.Compact) 56.dp else 76.dp,
                height = if (density == ProgressDensity.Compact) 72.dp else 104.dp
            )) {
                Poster(item.poster, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                    )
                ))
                // A premiere's countdown is more informative than the
                // generic Coming Soon label, so it wins for Coming Soon
                // titles; airing episodes keep their badge (issue #354).
                val badgeLabel = if (item.status == WatchStatus.ComingSoon) {
                    premiereBadge ?: airingBadge
                } else {
                    airingBadge ?: premiereBadge
                }
                if (badgeLabel != null) {
                    val isAiring = badgeLabel == airingBadge
                    val badgeShape = RoundedCornerShape(if (p.isNeoBrutalist) 6.dp else 4.dp)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(3.dp)
                            .clip(badgeShape)
                            .background(
                                when {
                                    isAiring -> Color.Black.copy(alpha = 0.55f)
                                    p.isNeoBrutalist -> NeoBrutalistColors.Yellow
                                    else -> p.reminder
                                }
                            )
                            .then(
                                if (p.isNeoBrutalist && !isAiring) Modifier.border(1.5.dp, NeoBrutalistColors.Black, badgeShape)
                                else Modifier
                            )
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            badgeLabel,
                            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = when {
                                isAiring -> Color.White
                                p.isNeoBrutalist -> NeoBrutalistColors.Black
                                else -> contrastOn(p.reminder)
                            }
                        )
                    }
                }
                if (item.rating > 0) {
                    StarRatingBadge(
                        rating = item.rating,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))

            Column(Modifier.weight(1f)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (p.isNeoBrutalist) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(statusColor(item.status))
                                .border(1.5.dp, NeoBrutalistColors.Black, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                (if (item.type == MediaType.Series) stringResource(R.string.season_format, item.season)
                                else stringResource(R.string.movie)).uppercase(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeoBrutalistColors.Black
                            )
                        }
                    } else {
                        Text(
                            if (item.type == MediaType.Series) stringResource(R.string.season_format, item.season)
                            else stringResource(R.string.movie),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = statusForegroundColor(item.status)
                        )
                    }
                    Text(
                        relTime,
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 10.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                        color = p.muted
                    )
                }

                Spacer(Modifier.height(3.dp))
                Text(
                    item.title,
                    fontSize = 14.sp,
                    fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                if (smartReason != SmartReason.None &&
                    density == ProgressDensity.Comfortable) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = if (p.isNeoBrutalist) p.text else p.primaryForeground,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(
                                when (smartReason) {
                                    SmartReason.NewEpisode -> R.string.smart_reason_new_episode
                                    SmartReason.WatchedToday -> R.string.smart_reason_watched_today
                                    SmartReason.WatchedYesterday -> R.string.smart_reason_watched_yesterday
                                    SmartReason.KeepStreak -> R.string.smart_reason_keep_streak
                                    SmartReason.Pinned -> R.string.smart_reason_pinned
                                    SmartReason.AlmostDone -> R.string.smart_reason_almost_done
                                    SmartReason.RecentlyWatched -> R.string.smart_reason_recently_watched
                                    SmartReason.None -> R.string.smart_reason_recently_watched
                                }
                            ),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (p.isNeoBrutalist) p.text else p.primaryForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (item.tags.isNotEmpty() && density == ProgressDensity.Comfortable) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item.tags.take(3).forEach { tag ->
                            GenreTagBadge(tag)
                        }
                    }
                }
                if (item.status == WatchStatus.ComingSoon) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.HourglassTop,
                                contentDescription = null,
                                tint = if (p.isNeoBrutalist) p.text else p.reminderForeground,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                badgeLong,
                                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (p.isNeoBrutalist) p.text else p.reminderForeground
                            )
                        }
                        Box(
                            modifier = Modifier
                                .themedSurface(RoundedCornerShape(6.dp), if (p.isNeoBrutalist) NeoBrutalistColors.Yellow else p.reminder.copy(alpha = 0.2f))
                                .then(
                                    if (p.isNeoBrutalist) Modifier.border(1.5.dp, NeoBrutalistColors.Black, RoundedCornerShape(6.dp))
                                    else Modifier
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                badgeText,
                                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.reminderForeground
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    GradientProgressBar(
                        fraction = visualProgress,
                        modifier = Modifier.fillMaxWidth(),
                        colors = if (p.isNeoBrutalist) listOf(p.reminder) else listOf(p.reminder, p.star),
                        track = if (p.isNeoBrutalist) p.chip else p.reminder.copy(alpha = 0.15f),
                        height = if (p.isNeoBrutalist) 12.dp else 6.dp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        detailedText,
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 11.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                        color = p.muted
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            if (item.type == MediaType.Movie) {
                                stringResource(if (item.watchedEpisodes > 0) R.string.movie_watched else R.string.movie_not_watched)
                            } else {
                                stringResource(R.string.episode_progress, item.watchedEpisodes, item.totalEpisodes)
                            },
                            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                            fontSize = 12.sp,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                            color = p.muted
                        )
                        Text(
                            "${item.percent}%",
                            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.text
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    GradientProgressBar(
                        fraction = item.fraction,
                        modifier = Modifier.fillMaxWidth(),
                        height = if (p.isNeoBrutalist) 12.dp else 6.dp
                    )
                    if (density == ProgressDensity.Comfortable) {
                        Spacer(Modifier.height(6.dp))
                        EpisodeDots(item)
                    }
                    val badgeKind = progressBadgeKind(item, now)
                    val countdownDays = item.nextAirAt?.let { calendarDaysUntil(it, now) }
                    val remaining = remainingMinutes(item, now)
                    if (badgeKind != null || countdownDays != null || remaining > 0) {
                        Spacer(Modifier.height(4.dp))
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (badgeKind != null) {
                                Text(
                                    stringResource(when (badgeKind) {
                                        ProgressBadgeKind.NewEpisode -> R.string.progress_badge_new
                                        ProgressBadgeKind.Finale -> R.string.progress_badge_finale
                                        ProgressBadgeKind.Hiatus -> R.string.progress_badge_hiatus
                                        ProgressBadgeKind.AlmostDone -> R.string.progress_badge_almost
                                    }),
                                    fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                                    color = when (badgeKind) {
                                        ProgressBadgeKind.NewEpisode -> p.successForeground
                                        ProgressBadgeKind.Finale -> p.warningForeground
                                        ProgressBadgeKind.Hiatus -> p.reminderForeground
                                        ProgressBadgeKind.AlmostDone -> p.primaryForeground
                                    },
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (countdownDays != null) {
                                Text(
                                    when (countdownDays) {
                                        0 -> stringResource(R.string.progress_countdown_today)
                                        1 -> stringResource(R.string.progress_countdown_tomorrow)
                                        else -> pluralStringResource(
                                            R.plurals.progress_countdown_days,
                                            countdownDays, countdownDays
                                        )
                                    },
                                    fontSize = 11.sp, color = p.muted,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (remaining > 0) {
                                Text(
                                    when {
                                        remaining < 60 -> stringResource(
                                            R.string.progress_remaining, remaining
                                        )
                                        remaining % 60 == 0 -> stringResource(
                                            R.string.progress_remaining_hours, remaining / 60
                                        )
                                        else -> stringResource(
                                            R.string.progress_remaining_hours_minutes,
                                            remaining / 60, remaining % 60
                                        )
                                    },
                                    fontSize = 11.sp, color = p.muted,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (catchup != null &&
                        density == ProgressDensity.Comfortable) {
                        Spacer(Modifier.height(4.dp))
                        val locale = LocalConfiguration.current.primaryLocale()
                        val paceText = String.format(locale, "%.1f", catchup.pacePerDay)
                        Text(
                            if (catchup.state == CatchupPrediction.State.Predicted &&
                                catchup.predictedAt != null
                            ) {
                                val dateText = java.time.Instant.ofEpochMilli(catchup.predictedAt)
                                    .atZone(java.time.ZoneId.systemDefault())
                                    .format(
                                        java.time.format.DateTimeFormatter
                                            .ofPattern("d MMM", locale)
                                    )
                                stringResource(
                                    R.string.catchup_estimate,
                                    dateText,
                                    catchup.behindEpisodes,
                                    paceText
                                )
                            } else {
                                stringResource(
                                    R.string.catchup_never,
                                    paceText,
                                    catchup.behindEpisodes
                                )
                            },
                            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                            fontSize = 11.sp,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                            color = p.muted,
                            // Two lines: the catch-up estimate was cut to
                            // "… at y…" on a phone-width card.
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            if (item.status != WatchStatus.ComingSoon && EpisodeProgressRules.canDecrement(item)) {
                StepperMinusButton(
                    onClick = onDecrement,
                    enabled = !progressLocked,
                    neoBrutalist = p.isNeoBrutalist
                )
                Spacer(Modifier.width(8.dp))
            }

            if (p.isNeoBrutalist) {
                when {
                    item.status == WatchStatus.ComingSoon -> {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .themedSurface(RoundedCornerShape(6.dp), if (item.reminderEnabled) NeoBrutalistColors.Pink else p.chip)
                                .border(2.dp, p.border, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (item.reminderEnabled) Icons.Filled.NotificationsActive else Icons.Filled.Alarm,
                                contentDescription = stringResource(R.string.reminder),
                                tint = if (item.reminderEnabled) NeoBrutalistColors.Black else p.text,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    item.watchedEpisodes < item.totalEpisodes -> {
                      Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(
                                role = Role.Button,
                                enabled = !progressLocked && EpisodeProgressRules.canIncrement(item),
                                onClick = onIncrement
                            ),
                        contentAlignment = Alignment.Center
                      ) {
                        NeoBrutalistBox(
                            modifier = Modifier.size(44.dp),
                            backgroundColor = NeoBrutalistColors.Yellow,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 3.dp,
                            cornerRadius = 6.dp,
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = stringResource(R.string.add_one_episode),
                                tint = NeoBrutalistColors.Black,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                      }
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(NeoBrutalistColors.Mint)
                                .border(2.dp, p.border, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = stringResource(R.string.completed),
                                tint = NeoBrutalistColors.Black,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else {
                if (item.status == WatchStatus.ComingSoon) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .themedSurface(RoundedCornerShape(12.dp), p.chip),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (item.reminderEnabled) Icons.Filled.NotificationsActive else Icons.Filled.Alarm,
                            contentDescription = stringResource(R.string.reminder),
                            tint = if (item.reminderEnabled) p.warningForeground else p.muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else if (item.watchedEpisodes < item.totalEpisodes) {
                    val incInteraction = remember { MutableInteractionSource() }
                    val incPressed by incInteraction.collectIsPressedAsState()
                    val incScale by animateFloatAsState(
                        targetValue = if (incPressed) 0.88f else 1f,
                        animationSpec = motionSpec(SerieeMotion.PressSpring),
                        label = "incBtnScale"
                    )
                    val incEnabled = !progressLocked && EpisodeProgressRules.canIncrement(item)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(
                                interactionSource = incInteraction,
                                indication = null,
                                role = Role.Button,
                                enabled = incEnabled,
                                onClick = onIncrement
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                      Box(
                        modifier = Modifier
                            .size(36.dp)
                            .graphicsLayer {
                                scaleX = incScale
                                scaleY = incScale
                            }
                            .themedSurface(RoundedCornerShape(12.dp), if (incEnabled) p.primary.copy(alpha = 0.2f) else p.chip),
                        contentAlignment = Alignment.Center
                      ) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_one_episode), tint = if (incEnabled) p.primaryForeground else p.muted, modifier = Modifier.size(18.dp))
                      }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .themedSurface(RoundedCornerShape(12.dp), p.success.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.completed), tint = p.successForeground, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    val snoozeAction = if (snoozeLabel.isNotBlank() && !progressLocked) {
        Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(snoozeLabel) { onSnooze(); true }
            )
        }
    } else Modifier
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = modifier.fillMaxWidth().then(swipeModifier).then(snoozeAction),
            onClick = onClick,
            role = Role.Button,
            backgroundColor = p.card,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp,
            contentPadding = PaddingValues(14.dp)
        ) {
            cardContent()
        }
    } else {
        val cardInteraction = remember { MutableInteractionSource() }
        val cardPressed by cardInteraction.collectIsPressedAsState()
        val cardScale by animateFloatAsState(
            targetValue = if (cardPressed) 0.985f else 1f,
            animationSpec = motionSpec(SerieeMotion.PressSpring),
            label = "progressCardScale"
        )
        Box(
            modifier = modifier
                .fillMaxWidth()
                .then(swipeModifier)
                .then(snoozeAction)
                .graphicsLayer {
                    scaleX = cardScale
                    scaleY = cardScale
                }
                .then(if (p.isMetro) Modifier.metroTilt(cardInteraction) else Modifier)
                .liquidGlass(
                    shape = shape,
                    tint = p.card,
                    blurRadius = 12.dp,
                    refractionHeight = 10.dp,
                    refractionAmount = 16.dp,
                    chromaticAberration = false
                )
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(14.dp)
        ) {
            cardContent()
        }
    }
}

/**
 * The "−" half of the episode stepper, styled to match each theme's "+" half:
 * a NeoBrutalistBox on the Neo theme, the same press-animated chip elsewhere.
 */
@Composable
private fun StepperMinusButton(
    onClick: () -> Unit,
    enabled: Boolean,
    neoBrutalist: Boolean
) {
    val p = LocalPalette.current
    if (neoBrutalist) {
      Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(role = Role.Button, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
      ) {
        NeoBrutalistBox(
            modifier = Modifier.size(44.dp),
            backgroundColor = p.chip,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
            cornerRadius = 6.dp,
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Remove,
                contentDescription = stringResource(R.string.remove_one_episode),
                tint = p.text,
                modifier = Modifier.size(20.dp)
            )
        }
      }
    } else {
        val decInteraction = remember { MutableInteractionSource() }
        val decPressed by decInteraction.collectIsPressedAsState()
        val decScale by animateFloatAsState(
            targetValue = if (decPressed) 0.88f else 1f,
            animationSpec = motionSpec(SerieeMotion.PressSpring),
            label = "decBtnScale"
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .clickable(
                    interactionSource = decInteraction,
                    indication = null,
                    role = Role.Button,
                    enabled = enabled,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
          Box(
            modifier = Modifier
                .size(36.dp)
                .graphicsLayer {
                    scaleX = decScale
                    scaleY = decScale
                }
                .themedSurface(RoundedCornerShape(12.dp), if (enabled) p.primary.copy(alpha = 0.2f) else p.chip),
            contentAlignment = Alignment.Center
          ) {
            Icon(
                Icons.Filled.Remove,
                contentDescription = stringResource(R.string.remove_one_episode),
                tint = if (enabled) p.primaryForeground else p.muted,
                modifier = Modifier.size(18.dp)
            )
          }
        }
    }
}

@Composable
private fun StreakCard(
    streakDays: Int,
    bestStreak: Int,
    watchDays: Set<String>,
    history: List<WatchEvent>,
    now: Long,
    weeklyGoal: Int,
    onWeeklyGoalChange: (Int) -> Unit
) {
    val p = LocalPalette.current
    val configuration = LocalConfiguration.current
    val shape = RoundedCornerShape(22.dp)
    // The seven day circles take ~192dp of fixed width; below ~400dp (or with
    // enlarged fonts) the text column is squeezed to ~60dp and wraps mid-word.
    val stacked = configuration.screenWidthDp < 400 || configuration.fontScale > 1.15f
    val cardModifier = if (p.isNeoBrutalist) {
        Modifier
            .fillMaxWidth()
            .neoBrutalist(
                backgroundColor = p.card,
                borderColor = p.border,
                shadowColor = NeoBrutalistColors.Black,
                borderWidth = 2.5.dp,
                shadowOffset = 4.dp,
                cornerRadius = 8.dp
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = shape,
                tint = p.card,
                blurRadius = 12.dp,
                refractionHeight = 10.dp,
                refractionAmount = 16.dp,
                chromaticAberration = false
            )
            .padding(horizontal = 14.dp, vertical = 11.dp)
    }

    Column(cardModifier) {
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StreakSummary(
                    streakDays = streakDays,
                    bestStreak = bestStreak,
                    modifier = Modifier.fillMaxWidth()
                )
                StreakDays(watchDays = watchDays, now = now)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StreakSummary(
                    streakDays = streakDays,
                    bestStreak = bestStreak,
                    modifier = Modifier.weight(1f)
                )
                StreakDays(watchDays = watchDays, now = now)
            }
        }

        // The weekly goal lives inside the streak card now; its old
        // standalone card cost the list a full row of height.
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(p.border)
        )
        Spacer(Modifier.height(12.dp))

        WeeklyGoalBlock(history = history, now = now, goal = weeklyGoal, onGoalChange = onWeeklyGoalChange)
    }
}

/**
 * The weekly episode goal block inside the streak card: the stepper plus a
 * caption and slim bar tracking this week's logged episodes against the
 * goal. The value lives in [SerieeRepository] so the Weekly Goal
 * home-screen widget reads the same number; changing it refreshes the
 * placed widgets.
 */
@Composable
private fun WeeklyGoalBlock(
    history: List<WatchEvent>,
    now: Long,
    goal: Int,
    onGoalChange: (Int) -> Unit
) {
    val p = LocalPalette.current
    // Goal state lives in ProgressScreen (hunt8 H6) so this stepper and
    // the header goal chip always show the same value; saving and the
    // widget refresh happen in the hoisted change handler.
    fun update(next: Int) = onGoalChange(next)
    // Read the in-memory history passed down from the ViewModel, not
    // SerieeRepository.loadHistory(): that parsed the persisted JSON on the
    // main thread during composition. vm.history is a snapshot state, so
    // logging an episode recomposes this block and the caption/bar update at
    // once.
    // O(history) scan: memoize it instead of rerunning on every recomposition
    // of the surrounding streak card (which animates while chrome changes).
    val watched = remember(history, now) {
        WidgetData.episodesThisWeek(history, now).sum()
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.weekly_goal_label),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.text,
                modifier = Modifier.weight(1f)
            )
            GoalStepButton(label = "−", description = stringResource(R.string.weekly_goal_decrease), enabled = goal > 1) { update(goal - 1) }
            Text(
                stringResource(R.string.weekly_goal_value, goal),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = p.text,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            GoalStepButton(label = "+", description = stringResource(R.string.weekly_goal_increase), enabled = goal < 99) { update(goal + 1) }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.weekly_goal_progress, watched, goal),
            fontSize = 11.sp,
            color = p.muted
        )
        Spacer(Modifier.height(4.dp))
        GradientProgressBar(
            fraction = if (goal > 0) (watched.toFloat() / goal).coerceIn(0f, 1f) else 0f,
            modifier = Modifier.fillMaxWidth(),
            colors = listOf(p.primary),
            track = p.primary.copy(alpha = 0.15f),
            height = 6.dp
        )
    }
}

@Composable
private fun GoalStepButton(label: String, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(if (p.isNeoBrutalist) 6.dp else 12.dp)
    Box(
        modifier = Modifier
            .size(48.dp)
            // Merged semantics: the "−"/"+" glyph stays out of the tree
            // so TalkBack announces the button once, by its description
            // (issue #354, same pattern as #185).
            // Disabled at the 1/99 bounds instead of silently doing
            // nothing (#367); clickable(enabled=false) also reports the
            // disabled state to TalkBack.
            .semantics(mergeDescendants = true) { contentDescription = description }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        // Under Liquid the steppers join the floating glass chrome around
        // them: the same liquidGlass() lens treatment as the Progress pill, tinted with the accent so they still read
        // as the primary action (a real AGSL lens on API 33+, sheened
        // translucent glass below that). Every other style keeps the solid
        // fill — and so does Liquid with Reduce transparency, which clears
        // isLiquidGlass when the palette is flattened. The 48dp hit area
        // above is untouched either way.
        val face = if (p.isLiquidGlass) {
            Modifier.liquidGlass(
                shape = shape,
                tint = p.primaryForeground,
                blurRadius = 10.dp,
                refractionHeight = 8.dp,
                refractionAmount = 12.dp,
                chromaticAberration = false,
                lens = true
            )
        } else {
            Modifier.clip(shape).background(p.primary)
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .then(if (enabled) Modifier else Modifier.alpha(0.4f))
                .then(face),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = p.onPrimary
            )
        }
    }
}

@Composable
private fun StreakSummary(streakDays: Int, bestStreak: Int, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        val boxShape = RoundedCornerShape(if (p.isNeoBrutalist) 6.dp else 12.dp)
        Box(
            modifier = Modifier
                .size(38.dp)
                .themedSurface(boxShape, if (p.isNeoBrutalist) NeoBrutalistColors.Yellow else p.reminder.copy(alpha = 0.15f))
                .then(
                    if (p.isNeoBrutalist) Modifier.border(2.dp, NeoBrutalistColors.Black, boxShape)
                    else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Whatshot,
                // Decorative: the "Daily streak" text beside it already
                // carries the label (#367).
                contentDescription = null,
                tint = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.reminderForeground,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                stringResource(R.string.streak_label).let { if (p.isNeoBrutalist) it.uppercase() else it },
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontSize = 11.sp,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (streakDays > 0) stringResource(R.string.streak_days, streakDays) else "—",
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = p.text,
                maxLines = 1
            )
            Text(
                stringResource(R.string.best_streak, bestStreak),
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontSize = 11.sp,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StreakDays(watchDays: Set<String>, now: Long) {
    val p = LocalPalette.current
    val configuration = LocalConfiguration.current
    // Derive from the screen's ticking clock (zone re-read each tick) so
    // the highlighted day rolls over at midnight / follows timezone
    // changes instead of freezing at first composition (issue #188).
    val today = remember(now) { todayAt(now, java.time.ZoneId.systemDefault()) }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (offset in 6 downTo 0) {
            val date = today.minusDays(offset.toLong())
            val active = watchDays.contains(date.toString())
            val letter = date.dayOfWeek.getDisplayName(
                java.time.format.TextStyle.NARROW,
                configuration.primaryLocale()
            ).uppercase().take(1)
            // Day state was colour-only; name the day and whether it was
            // active for TalkBack (#367).
            val dayName = date.dayOfWeek.getDisplayName(
                java.time.format.TextStyle.FULL,
                configuration.primaryLocale()
            )
            val dayDescription = stringResource(
                if (active) R.string.streak_day_done else R.string.streak_day_not_done,
                dayName
            )
            val dayShape = if (p.isNeoBrutalist) RoundedCornerShape(6.dp) else RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .semantics { contentDescription = dayDescription }
                    .clip(dayShape)
                    .background(
                        when {
                            p.isNeoBrutalist && active -> NeoBrutalistColors.Mint
                            p.isNeoBrutalist && date == today -> NeoBrutalistColors.Yellow
                            p.isNeoBrutalist -> p.chip
                            active -> p.reminder
                            else -> p.chip
                        }
                    )
                    .border(
                        width = if (p.isNeoBrutalist) (if (date == today) 2.5.dp else 2.dp) else 1.dp,
                        color = when {
                            p.isNeoBrutalist -> p.border
                            date == today -> p.reminderForeground
                            else -> Color.Transparent
                        },
                        shape = dayShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    letter,
                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = when {
                        p.isNeoBrutalist && (active || date == today) -> NeoBrutalistColors.Black
                        p.isNeoBrutalist -> p.text
                        active -> contrastOn(p.reminder)
                        else -> p.muted
                    }
                )
            }
        }
    }
}

