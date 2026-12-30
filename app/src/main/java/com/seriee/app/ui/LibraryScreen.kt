package com.seriee.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.LibraryEntry
import com.seriee.app.data.LibraryViewMode
import com.seriee.app.data.MediaItem
import com.seriee.app.data.TitleCollection
import com.seriee.app.data.groupIntoCollections
import com.seriee.app.data.movedCollectionOrder
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import com.seriee.app.reminder.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Effective value for the Library year RangeSlider. The stored filter keeps
 * 0f as an "unbounded" sentinel per side; resolve each side against the
 * current data [bounds], then clamp into them. The stored values survive in
 * `rememberSaveable` while [bounds] shrink with the library (titles deleted),
 * and RangeSlider requires its value inside valueRange — an unclamped stale
 * value (e.g. 2010..2015 against data bounds 2018..2024) throws (#111).
 * The end is clamped against the clamped start so start <= end always holds.
 */
/**
 * Effective rating RangeSlider value (hunt8 D15): a restored/corrupt
 * inverted or out-of-range pair is clamped into 0..5 with
 * start <= end, like the year range — RangeSlider throws otherwise.
 */
internal fun clampedRatingRange(
    ratingMin: Float,
    ratingMax: Float,
): ClosedFloatingPointRange<Float> {
    val start = ratingMin.coerceIn(0f, 5f)
    val end = ratingMax.coerceIn(start, 5f)
    return start..end
}

internal fun clampedYearRange(
    yearMin: Float,
    yearMax: Float,
    bounds: Pair<Int, Int>
): ClosedFloatingPointRange<Float> {
    val lo = bounds.first.toFloat()
    val hi = bounds.second.toFloat()
    val start = (if (yearMin == 0f) lo else yearMin).coerceIn(lo, hi)
    val end = (if (yearMax == 0f) hi else yearMax).coerceIn(start, hi)
    return start..end
}

/** Effective tag/list filter selection, or null when it went stale.
 *
 * The selected tag/list lives in `rememberSaveable`, so it can outlive the
 * value itself: delete (or edit away) the last title carrying the selected
 * tag/list and the filter keeps hiding everything, with no chip left in the
 * filter block to deselect (#162). Keep the selection only while some title
 * still carries it (case-insensitive, matching the filter predicate).
 */
internal fun prunedNameFilter(selected: String?, available: List<String>): String? =
    selected?.trim()?.takeIf { sel ->
        sel.isNotEmpty() &&
            available.any { it.trim().equals(sel, ignoreCase = true) }
    }

/**
 * Shelf view sections (#532): titles grouped by watch status in
 * [WatchStatus] declaration order, empty statuses omitted, the
 * incoming (filtered/sorted) order preserved inside each section.
 */
internal fun <T> shelfGroups(
    items: List<T>,
    statusOf: (T) -> WatchStatus
): List<Pair<WatchStatus, List<T>>> =
    WatchStatus.entries.mapNotNull { status ->
        items.filter { statusOf(it) == status }
            .takeIf { it.isNotEmpty() }
            ?.let { status to it }
    }

/**
 * Flattened shelf order (hunt8 D7): the ids in the exact order Shelf
 * view renders them — status sections in [WatchStatus] order, incoming
 * order inside each. Shelf Move up/down must swap within this order,
 * not the collection-row order: Shelf ignores collection grouping, so
 * the row order can name non-neighbours or hide members inside a
 * collapsed collection that Shelf is showing.
 */
internal fun <T> shelfMoveOrder(
    items: List<T>,
    statusOf: (T) -> WatchStatus,
    idOf: (T) -> String
): List<String> = shelfGroups(items, statusOf).flatMap { (_, section) -> section.map(idOf) }

/**
 * Display label for a stored year filter, or null when no year filter is
 * active. 0f is the unbounded sentinel per side. Used when the data bounds
 * collapse to a single year (or vanish), where no RangeSlider can be shown
 * but the stored filter can still hide dated titles (#200).
 */
internal fun yearFilterLabel(yearMin: Float, yearMax: Float): String? = when {
    yearMin == 0f && yearMax == 0f -> null
    yearMin != 0f && yearMax != 0f -> "${yearMin.toInt()} – ${yearMax.toInt()}"
    yearMin != 0f -> "${yearMin.toInt()} –"
    else -> "– ${yearMax.toInt()}"
}

/**
 * Height cap for the Library filter block at a given viewport height (#341).
 * The block (search, dropdowns, chip rows, sliders) is taller than a
 * landscape viewport, and the results only get the leftover weight(1f), so
 * uncapped it can squeeze results — and the empty-state Clear-filters CTA —
 * to a sliver. Capping at 55% of the viewport (and scrolling the block
 * internally) always leaves the results a usable share; on tall portrait
 * screens the cap is above the block's natural height, so nothing changes.
 */
internal fun libraryFilterMaxHeightDp(viewportHeightDp: Int): Int =
    (viewportHeightDp * 55 / 100).coerceIn(160, 560)

/**
 * Identity of one filtered-list computation: every input the pass
 * reads. The async result is stored next to the inputs that produced
 * it, so composition can tell a current result from the previous
 * filter's leftovers while the background pass runs, instead of
 * presenting the stale list (or its empty state) as the answer to
 * the filter now on screen. Equality is structural; [list] is the
 * ViewModel's snapshot list, replaced wholesale on change, so the
 * common unchanged case short-circuits on identity inside
 * [List.equals]. Never use as a hash key — [hashCode] would walk
 * the whole library.
 */
private data class LibraryFilterInputs(
    val list: List<MediaItem>,
    val query: String,
    val typeFilter: Int,
    val statusFilter: LibraryFilter,
    val tagFilter: String?,
    val listFilter: String?,
    val sortBy: LibrarySort,
    val ratingMin: Float,
    val ratingMax: Float,
    val yearMin: Float,
    val yearMax: Float,
    val statusSet: Set<WatchStatus>,
    val genreSet: Set<String>,
    val epMin: Float,
    val epMax: Float
)

/** Same idea for the status counts, which ignore status and sort. */
private data class LibraryCountsInputs(
    val list: List<MediaItem>,
    val query: String,
    val typeFilter: Int,
    val tagFilter: String?,
    val listFilter: String?,
    val ratingMin: Float,
    val ratingMax: Float,
    val yearMin: Float,
    val yearMax: Float,
    val genreSet: Set<String>,
    val epMin: Float,
    val epMax: Float
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    list: List<MediaItem>,
    viewMode: LibraryViewMode,
    padding: PaddingValues,
    onSetViewMode: (LibraryViewMode) -> Unit,
    onOpen: (MediaItem) -> Unit,
    onPin: (String) -> Unit,
    onUpdateRating: (MediaItem, Int) -> Unit,
    onAdd: () -> Unit,
    onQuickStatus: ((MediaItem, WatchStatus) -> Unit)? = null,
    // Manual drag reorder (#440): receives the new visible id order.
    onReorder: (List<String>) -> Unit = {},
    // Neighbour pages stay composed in the pager; only the current tab's
    // BackHandler may close transient UI (issue #349).
    isCurrentTab: Boolean = false,
    // Franchise/collection grouping (issue #430); off = plain cards.
    collectionView: Boolean = false,
    onSetCollectionView: (Boolean) -> Unit = {},
    // Spin to watch dice button next to Share (relocated from the
    // gear menu, Egi 2026-12-14).
    onSpinWheel: () -> Unit = {},
    // Library tools moved from Settings into the toolbar (#532).
    onCountdownWidget: () -> Unit = {},
    onImportCollection: () -> Unit = {},
    onScanEpisodeFolder: () -> Unit = {},
    onWatchTogether: () -> Unit = {},
    // Share a list merged into the Share button; Library health
    // moved to the toolbar (#532). Receives the current filtered
    // view's ids so the dialog can offer "share current view".
    onShareList: (List<String>) -> Unit = {},
    // Long-press multi-select -> create/edit a list from the picks.
    onCreateListFromSelection: (List<String>) -> Unit = {},
    onLibraryHealth: () -> Unit = {},
    // Continue-watching reminder in the Tools dropdown, labelled with
    // its current value (e.g. "Pengingat lanjut nonton — 14 hari").
    continueReminderEnabled: Boolean = true,
    continueReminderDays: Int = 14,
    onContinueReminder: () -> Unit = {}
) {
    val p = LocalPalette.current
    // One clock for the whole library; per-item tickers kept a coroutine and
    // lifecycle observer alive for every visible card.
    val now = rememberNow()
    var typeFilter by rememberSaveable { mutableIntStateOf(0) }
    var statusFilter by rememberSaveable { mutableStateOf(LibraryFilter.All) }
    var tagFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var listFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var sortBy by rememberSaveable { mutableStateOf(LibrarySort.RECENT) }
    // Vetro P3a: rating / release-year range filters (year 0f = unbounded).
    var ratingMin by rememberSaveable { mutableFloatStateOf(0f) }
    var ratingMax by rememberSaveable { mutableFloatStateOf(5f) }
    var yearMin by rememberSaveable { mutableFloatStateOf(0f) }
    var yearMax by rememberSaveable { mutableFloatStateOf(0f) }
    // Full filter sheet: multi-select status/genre sets and an
    // episode-count range (0f = unbounded per side). Stored as plain
    // name lists so rememberSaveable survives process death; the sets
    // the engine reads are derived below.
    var statusMultiNames by rememberSaveable {
        mutableStateOf<List<String>>(emptyList())
    }
    var genreMulti by rememberSaveable {
        mutableStateOf<List<String>>(emptyList())
    }
    var epMin by rememberSaveable { mutableFloatStateOf(0f) }
    var epMax by rememberSaveable { mutableFloatStateOf(0f) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    // Session key (hunt9 M9): a cancelled filter draft must not
    // resurrect on reopen via the saved-state registry.
    var filterSheetSession by rememberSaveable { mutableIntStateOf(0) }
    val statusSet = remember(statusMultiNames) {
        statusMultiNames.mapNotNull { name ->
            WatchStatus.entries.firstOrNull { it.name == name }
        }.toSet()
    }
    val genreSet = remember(genreMulti) { genreMulti.toSet() }
    // Vetro P3c: title whose rating is being edited in place from its card.
    // Saveable by id (not the captured item) so rotation keeps the dialog
    // and saving always applies to the current copy of the title (#365).
    var ratingEditId by rememberSaveable { mutableStateOf<String?>(null) }
    // Session key (hunt8 D9): a cancelled draft must not resurrect
    // on reopen via the saved-state registry; rotation keeps it.
    var ratingEditSession by rememberSaveable { mutableIntStateOf(0) }
    var showListExport by rememberSaveable { mutableStateOf(false) }
    // Multi-select for list building: entered from a card's long-press
    // menu, taps toggle instead of opening the detail.
    var selectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable {
        mutableStateOf<List<String>>(emptyList())
    }
    fun handleOpen(item: MediaItem) {
        if (selectionMode) {
            selectedIds = if (item.id in selectedIds) {
                selectedIds - item.id
            } else selectedIds + item.id
        } else {
            onOpen(item)
        }
    }
    fun enterSelection(item: MediaItem) {
        selectionMode = true
        if (item.id !in selectedIds) selectedIds = selectedIds + item.id
    }
    // Prune dead ids: a deleted/filtered-out title must not stay in
    // the count or be passed to Add-to-list (hunt9 M8). Skipped
    // while the library is empty (not-yet-loaded state).
    LaunchedEffect(list) {
        if (list.isNotEmpty() && selectedIds.isNotEmpty()) {
            val liveIds = list.map { it.id }.toSet()
            val pruned = selectedIds.filter { it in liveIds }
            if (pruned.size != selectedIds.size) selectedIds = pruned
        }
    }
    // Scroll positions hoisted above the view-mode AnimatedContent so
    // grid<->list switches and filter-to-empty-and-back keep them; the
    // rememberLazy*State holders are saveable, so rotation, process
    // death and pager disposal restore them too (issue #187).
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    val episodeMaxBound = remember(list) {
        list.maxOfOrNull { it.totalEpisodes } ?: 1
    }

    val yearDataBounds = remember(list) {
        val years = list.mapNotNull {
            com.seriee.app.data.ReleaseSchedules.releaseYear(it)
        }
        if (years.isEmpty()) null else (years.min() to years.max())
    }

    // 0 All, 1 Series, 2 Movie, 3 Anime — the header chips and the
    // Type dropdown write the same state, so they can never disagree.
    val typeLabels = listOf(
        stringResource(R.string.all_types),
        stringResource(R.string.type_series),
        stringResource(R.string.type_movie),
        stringResource(R.string.type_anime)
    )

    val statusOptions = libraryFilters.map { it to stringResource(it.labelRes) }
    val statusValueLabel = statusOptions.firstOrNull { it.first == statusFilter }?.second ?: ""

    val sortOptions = LibrarySort.entries.map { it to stringResource(it.labelRes) }

    val availableTags = remember(list) {
        list.flatMap { it.tags }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
    }

    // F6: custom lists present in the library.
    val availableLists = remember(list) {
        list.flatMap { it.lists }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
    }

    // Drop a tag/list selection whose value vanished from the library
    // (#162). Skipped while the library is empty: that is also the
    // not-yet-loaded state, and a restored selection must survive it.
    LaunchedEffect(availableTags, availableLists) {
        if (list.isNotEmpty()) {
            tagFilter = prunedNameFilter(tagFilter, availableTags)
            listFilter = prunedNameFilter(listFilter, availableLists)
            // Same stale-selection guard for the sheet's genre set:
            // keep only genres some title still carries.
            genreMulti = genreMulti.filter { genre ->
                prunedNameFilter(genre, availableTags) != null
            }
        }
    }

    // No search field here since issue #601: unified search (magnifier
    // FAB) replaced it, so the filter/count passes below always run
    // with an empty query. The engine keeps its query parameter.
    // Status counts honour every other active filter/search (but not the
    // status selection itself) so the menu numbers match what selecting
    // each status would show (#364). Keyed on the debounced query, like
    // the filtered list itself. Both passes run on a background
    // dispatcher: the counts used to be a synchronous remember, so
    // every keystroke and slider tick still paid a full filter pass on
    // the main thread during composition, defeating the async list.
    // Each result is tagged with the inputs that produced it; while
    // the tag differs from the inputs now on screen the previous
    // result is only a placeholder (dimmed grid, counts hidden, no
    // empty-state claim), never presented as current. The first
    // result of each is still computed synchronously once so restored
    // filters never flash the unfiltered library.
    val countsInputs = LibraryCountsInputs(
        list, "", typeFilter, tagFilter, listFilter,
        ratingMin, ratingMax, yearMin, yearMax, genreSet, epMin, epMax
    )
    var countsResult by remember {
        mutableStateOf(
            countsInputs to libraryStatusCounts(
                list, "", typeFilter, tagFilter, listFilter,
                ratingMin, ratingMax, yearMin, yearMax,
                genreSet = genreSet, epMin = epMin, epMax = epMax
            )
        )
    }
    LaunchedEffect(countsInputs) {
        if (countsResult.first != countsInputs) {
            val counts = withContext(Dispatchers.Default) {
                libraryStatusCounts(
                    countsInputs.list, countsInputs.query, countsInputs.typeFilter,
                    countsInputs.tagFilter, countsInputs.listFilter,
                    countsInputs.ratingMin, countsInputs.ratingMax,
                    countsInputs.yearMin, countsInputs.yearMax,
                    genreSet = countsInputs.genreSet,
                    epMin = countsInputs.epMin, epMax = countsInputs.epMax
                )
            }
            countsResult = countsInputs to counts
        }
    }
    val statusCounts = countsResult.second
    val countsPending = countsResult.first != countsInputs

    val filterInputs = LibraryFilterInputs(
        list, "", typeFilter, statusFilter, tagFilter, listFilter,
        sortBy, ratingMin, ratingMax, yearMin, yearMax,
        statusSet, genreSet, epMin, epMax
    )
    var filteredResult by remember {
        mutableStateOf(
            filterInputs to filterLibraryItems(
                list, "", typeFilter, statusFilter, tagFilter, listFilter,
                sortBy, ratingMin, ratingMax, yearMin, yearMax,
                statusSet = statusSet, genreSet = genreSet,
                epMin = epMin, epMax = epMax
            )
        )
    }
    LaunchedEffect(filterInputs) {
        // MANUAL order is computed synchronously below (derivedStateOf):
        // the async path left a frame where a dropped card snapped back
        // to its old slot before the recompute landed.
        if (filterInputs.sortBy != LibrarySort.MANUAL &&
            filteredResult.first != filterInputs
        ) {
            val items = withContext(Dispatchers.Default) {
                filterLibraryItems(
                    filterInputs.list, filterInputs.query, filterInputs.typeFilter,
                    filterInputs.statusFilter, filterInputs.tagFilter,
                    filterInputs.listFilter, filterInputs.sortBy,
                    filterInputs.ratingMin, filterInputs.ratingMax,
                    filterInputs.yearMin, filterInputs.yearMax,
                    statusSet = filterInputs.statusSet,
                    genreSet = filterInputs.genreSet,
                    epMin = filterInputs.epMin, epMax = filterInputs.epMax
                )
            }
            filteredResult = filterInputs to items
        }
    }
    // Pending while the background pass for the on-screen inputs has
    // not landed, or while typed text is still inside its debounce
    // window (the list then answers the previous query, so e.g. the
    // empty state must not name the new one).
    val filterPending =
        sortBy != LibrarySort.MANUAL && filteredResult.first != filterInputs
    val filtered by remember(filterInputs) {
        derivedStateOf {
            if (filterInputs.sortBy == LibrarySort.MANUAL) {
                filterLibraryItems(
                    filterInputs.list, filterInputs.query, filterInputs.typeFilter,
                    filterInputs.statusFilter, filterInputs.tagFilter,
                    filterInputs.listFilter, filterInputs.sortBy,
                    filterInputs.ratingMin, filterInputs.ratingMax,
                    filterInputs.yearMin, filterInputs.yearMax,
                    statusSet = filterInputs.statusSet,
                    genreSet = filterInputs.genreSet,
                    epMin = filterInputs.epMin, epMax = filterInputs.epMax
                )
            } else {
                filteredResult.second
            }
        }
    }

    // Manual sort (#440): long-press drag in list view, accessibility
    // move actions in both views. While dragging, the live order
    // renders; dropping commits it.
    val manualSort = sortBy == LibrarySort.MANUAL
    val dragState = rememberDragReorderState()
    val displayed = filtered.inDragOrder(dragState.order)
    val moveUpLabel = stringResource(R.string.reorder_move_up)
    val moveDownLabel = stringResource(R.string.reorder_move_down)
    val reorderSpacingPx = with(LocalDensity.current) { 12.dp.toPx() }

    // Collection grouping (issue #430) runs over the already-filtered,
    // already-sorted list, so search/filters/sort keep their meaning and
    // a collection appears at its first matching member's position.
    // It must run over [displayed], not [filtered] (#462): during a
    // manual drag the live order is what renders, otherwise the dragged
    // card floats over static neighbours and jumps on drop.
    // Grouping is a regex pass over every displayed title, so it runs
    // on a background dispatcher, cached per displayed snapshot; the
    // previous entries (or plain singles on the first pass) stay
    // visible, dimmed, while it runs. A manual drag is the exception:
    // the live order must group synchronously or the dragged card
    // floats over static neighbours and jumps on drop (#462).
    val (groupedEntries, groupingPending) = rememberBackgroundComputed(
        slot = "collections",
        keyParts = listOf(displayed, collectionView)
    ) {
        if (collectionView) groupIntoCollections(displayed)
        else displayed.map { LibraryEntry.Single(it) }
    }
    val dragEntries = remember(displayed, collectionView, dragState.order) {
        if (dragState.order == null) null
        else if (collectionView) groupIntoCollections(displayed)
        else displayed.map { LibraryEntry.Single(it) }
    }
    val singleEntries = remember(displayed) { displayed.map { LibraryEntry.Single(it) } }
    val entries = dragEntries ?: groupedEntries ?: singleEntries
    val collectionsPending = groupingPending && dragState.order == null
    // Saveable so rotation / pager disposal does not collapse every
    // collection the user opened (#462).
    var expandedCollectionKeys by rememberSaveable {
        mutableStateOf<List<String>>(emptyList())
    }
    val expandedCollections = expandedCollectionKeys.toSet()
    fun toggleCollection(key: String) {
        expandedCollectionKeys = if (key in expandedCollections) {
            expandedCollectionKeys - key
        } else {
            expandedCollectionKeys + key
        }
    }
    // Flattened rows: collection card, then its members when expanded.
    val rows = remember(entries, expandedCollections) {
        buildList {
            for (entry in entries) {
                add(entry)
                if (entry is LibraryEntry.Group &&
                    entry.collection.key in expandedCollections
                ) {
                    entry.collection.items.forEach { add(LibraryEntry.Single(it)) }
                }
            }
        }
    }
    // Ids of the single-title rows actually rendered, in row order.
    // Accessibility Move up/down operate on this list (#462) so a move
    // always swaps with a visible neighbour, never with a member hidden
    // inside a collapsed collection; hidden titles keep their slots via
    // applyVisibleOrder in the holder.
    val visibleRowOrder = remember(rows) {
        rows.filterIsInstance<LibraryEntry.Single>().map { it.item.id }
    }
    // Shelf renders status sections ignoring collections (hunt8 D7), so
    // its accessibility moves follow the flattened shelf order instead.
    val shelfOrder = remember(displayed) {
        shelfMoveOrder(displayed, { it.status }, { it.id })
    }

    val topInset = padding.calculateTopPadding()
    val bottomInset = padding.calculateBottomPadding()
    // The floating pill hangs below the (possibly hidden) top bar, centred —
    // exactly where a punch-hole front camera sits. The page inset includes
    // the status bar but not the display cutout, and with the status bar
    // hidden the inset loses that height entirely while the camera stays.
    // So the pill's drop adds whatever cutout height reaches past the
    // status bar, plus a little extra air (2dp; 16dp in 0.8.0, then 8dp,
    // then 4dp — raised with the Progress pill so both floating controls sit a
    // little higher while still clearing a centred punch-hole cutout).
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val pillTop = topInset + (cutoutTop - statusBarTop).coerceAtLeast(0.dp) + 2.dp

    // The filter block is tall, so on scroll it collapses into a small
    // floating pill and the posters get the screen.
    // Scroll-driven filter collapse (0.8.1 screenshot jump fix): the filter
    // block collapses 1:1 with the scroll delta consumed in onPreScroll
    // below, before the grid scrolls — posters stay put while the block
    // shrinks, instead of a timed shrink animation surging them upward on
    // top of the fling. filterCollapsePx is the collapsed distance in px
    // (0 = fully expanded); programmatic toggles (pill tap, Back, widget
    // search) animate it. While the search field has focus the block never
    // collapses — the user is typing in it.
    var filterCollapsePx by rememberSaveable { mutableFloatStateOf(0f) }
    // Fraction of the block height that is collapsed, saveable alongside
    // the px value: px alone is meaningless after rotation to a
    // different density/viewport (issue #555).
    var filterCollapseFraction by rememberSaveable { mutableFloatStateOf(0f) }
    var filterHeightPx by remember { mutableIntStateOf(0) }
    // Keep the fraction mirror current whenever either side moves, so a
    // recreation can rebuild the px distance from the new height.
    LaunchedEffect(filterCollapsePx, filterHeightPx) {
        if (filterHeightPx > 0) {
            filterCollapseFraction =
                (filterCollapsePx / filterHeightPx.toFloat()).coerceIn(0f, 1f)
        }
    }
    val filtersCollapsed = filterHeightPx > 0 && filterCollapsePx >= filterHeightPx.toFloat()
    val collapseScope = rememberCoroutineScope()
    // Captured here: motionSpec() is @Composable (reads Reduce Motion),
    // so the launch below uses the pure motionSpecOrSnap form.
    val collapseReduceMotion = LocalReduceMotion.current
    var collapseAnimJob by remember { mutableStateOf<Job?>(null) }
    fun animateFilterCollapseTo(targetPx: Float) {
        collapseAnimJob?.cancel()
        val from = filterCollapsePx
        if (from == targetPx) return
        collapseAnimJob = collapseScope.launch {
            animate(
                from,
                targetPx,
                animationSpec = motionSpecOrSnap(
                    collapseReduceMotion,
                    tween(260, easing = SerieeMotion.StandardEasing)
                )
            ) { value, _ -> filterCollapsePx = value }
        }
    }
    val focusManager = LocalFocusManager.current
    // Back closes the expanded filter block first (issue #349);
    // the next Back is the shell's return-to-Progress step. Filter
    // selections are kept — the pill badge still shows them.
    BackHandler(enabled = isCurrentTab && !filtersCollapsed && !selectionMode) {
        animateFilterCollapseTo(filterHeightPx.toFloat())
        focusManager.clearFocus()
    }
    // Back exits selection mode first (registered last, so it wins
    // over the filter-collapse handler) — hunt9 M8.
    BackHandler(enabled = isCurrentTab && selectionMode) {
        selectionMode = false
        selectedIds = emptyList()
    }
    val activeFilterCount = libraryActiveFilterCount(
        "", typeFilter, statusFilter, statusSet, tagFilter, genreSet,
        listFilter, ratingMin, ratingMax, yearMin, yearMax, epMin, epMax
    )
    // One reset for the header, the sheet and the empty state, so no
    // surface can forget a group and leave titles hidden.
    fun clearAllFilters() {
        typeFilter = 0
        statusFilter = LibraryFilter.All
        statusMultiNames = emptyList()
        tagFilter = null
        genreMulti = emptyList()
        listFilter = null
        ratingMin = 0f
        ratingMax = 5f
        yearMin = 0f
        yearMax = 0f
        epMin = 0f
        epMax = 0f
    }
    val density = LocalDensity.current
    val currentGridView by rememberUpdatedState(viewMode.isGrid)
    val filterScrollState = rememberScrollState()
    val filterScrollConnection = remember(density) {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // Scrolling inside the (height-capped) filter block must not
                // collapse it out from under the user's finger (#341).
                if (filterScrollState.isScrollInProgress) return Offset.Zero
                val heightPx = filterHeightPx.toFloat()
                if (heightPx <= 0f) return Offset.Zero
                return when {
                    available.y < 0f -> {
                        // Down-scroll: collapse 1:1 before the list scrolls.
                        val consume = available.y.coerceAtLeast(-(heightPx - filterCollapsePx))
                        if (consume != 0f) {
                            collapseAnimJob?.cancel()
                            filterCollapsePx -= consume
                        }
                        Offset(0f, consume)
                    }
                    available.y > 0f -> {
                        // Up-scroll: restore only once the list is at its top.
                        val atTop = if (currentGridView) {
                            gridState.firstVisibleItemIndex == 0 &&
                                gridState.firstVisibleItemScrollOffset == 0
                        } else {
                            listState.firstVisibleItemIndex == 0 &&
                                listState.firstVisibleItemScrollOffset == 0
                        }
                        if (!atTop || filterCollapsePx <= 0f) {
                            Offset.Zero
                        } else {
                            val consume = available.y.coerceAtMost(filterCollapsePx)
                            collapseAnimJob?.cancel()
                            filterCollapsePx -= consume
                            Offset(0f, consume)
                        }
                    }
                    else -> Offset.Zero
                }
            }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .nestedScroll(filterScrollConnection)
    ) {
        val viewportHeightDp = maxHeight.value.toInt()
        Column(
            Modifier.fillMaxSize()
        ) {
            if (filterHeightPx == 0 || filterCollapsePx < filterHeightPx.toFloat()) {
                Column(
                    Modifier
                        .then(
                            if (filterHeightPx > 0) {
                                // heightIn, not height (hunt8 D15):
                                // if the content shrinks while
                                // partially collapsed, the measured
                                // height drops below the slice and
                                // onSizeChanged can re-derive the
                                // natural height instead of keeping
                                // a stale collapse distance.
                                Modifier.heightIn(
                                    max = with(density) {
                                        (filterHeightPx - filterCollapsePx).coerceAtLeast(0f).toDp()
                                    }
                                )
                            } else {
                                Modifier
                            }
                        )
                        .onSizeChanged {
                            // First measure after a recreation: the block
                            // is unconstrained (height unknown), so this
                            // is its natural height even when a collapsed
                            // state was restored. The old guard required
                            // collapse == 0, so a collapsed restore never
                            // measured and collapse stayed dead (#555).
                            // Later measures only count while expanded:
                            // collapsed, the size is the remaining slice.
                            if (it.height > 0 && filterHeightPx > 0 &&
                                filterCollapsePx > 0f &&
                                it.height < filterHeightPx - filterCollapsePx
                            ) {
                                // Content shrank under the slice:
                                // natural height is measured +
                                // collapsed distance.
                                filterHeightPx =
                                    (it.height + filterCollapsePx).toInt()
                            } else if (it.height > 0 &&
                                (filterHeightPx == 0 || filterCollapsePx == 0f)
                            ) {
                                val firstMeasure = filterHeightPx == 0
                                filterHeightPx = it.height
                                if (firstMeasure) {
                                    filterCollapsePx = restoredFilterCollapsePx(
                                        filterCollapsePx,
                                        filterCollapseFraction,
                                        it.height
                                    )
                                } else if (filterCollapsePx > it.height) {
                                    filterCollapsePx = it.height.toFloat()
                                }
                            }
                        }
                        .heightIn(max = libraryFilterMaxHeightDp(viewportHeightDp).dp)
                        .verticalScroll(filterScrollState)
                        .padding(start = 16.dp, end = 16.dp, top = topInset + 4.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
            // Two rows (0.8.0 screenshot bug): sharing one row with the
            // view toggle, Spin dice, and Share squeezed each dropdown to
            // ~45dp on phone widths, ellipsizing its label to nothing.
            // Dropdowns get a full-width row; actions align end below.
            LibraryFilterDropdownsRow(
                typeValueLabel = typeLabels.getOrElse(typeFilter) { typeLabels.first() },
                typeOptions = typeLabels.mapIndexed { i, s -> i to s },
                typeFilter = typeFilter,
                onTypeSelect = { typeFilter = it },
                typeAccessibleLabel = stringResource(R.string.type_label),
                statusValueLabel = statusValueLabel,
                statusOptions = statusOptions.map { (filter, label) ->
                    // No count while the background pass runs: the
                    // stored numbers belong to the previous filter.
                    filter to if (countsPending) label
                    else "$label (${statusCounts[filter] ?: 0})"
                },
                statusFilter = statusFilter,
                onStatusSelect = { statusFilter = it },
                statusAccessibleLabel = stringResource(R.string.filter_status_label),
                sortValueLabel = stringResource(sortBy.labelRes),
                sortOptions = sortOptions,
                sortBy = sortBy,
                onSortSelect = { sortBy = it },
                sortAccessibleLabel = stringResource(R.string.sort_label),
                tagValueLabel = tagFilter?.let { "#$it" } ?: stringResource(R.string.all_tags),
                tagOptions = listOf(null to stringResource(R.string.all_tags)) +
                    availableTags.map { it to "#$it" },
                tagFilter = tagFilter,
                onTagSelect = { tagFilter = it },
                tagAccessibleLabel = stringResource(R.string.filter_tags_label),
                showTagFilter = availableTags.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            )
            LibraryToolbarRow(
                viewMode = viewMode,
                onSetViewMode = onSetViewMode,
                onSpinWheel = onSpinWheel,
                onShare = { showListExport = true },
                onCountdownWidget = onCountdownWidget,
                onImportCollection = onImportCollection,
                onScanEpisodeFolder = onScanEpisodeFolder,
                onWatchTogether = onWatchTogether,
                onShareList = { onShareList(displayed.map { it.id }) },
                onLibraryHealth = onLibraryHealth,
                continueReminderEnabled = continueReminderEnabled,
                continueReminderDays = continueReminderDays,
                onContinueReminder = onContinueReminder,
                modifier = Modifier.fillMaxWidth()
            )

            // Collection header: library size at a glance, the type
            // chips (All / Anime / Movie / Series) and the full filter
            // sheet entry with its active-group count. Counts describe
            // the whole library, not the filtered view, so they stay
            // put while filtering.
            run {
                val (totalTitles, airingNow) = remember(list) {
                    libraryHeaderCounts(list)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.library_header_title),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = p.text
                            )
                            Text(
                                stringResource(
                                    R.string.library_header_counts,
                                    totalTitles, airingNow
                                ),
                                fontSize = 12.sp,
                                color = p.muted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .themedSurface(
                                    RoundedCornerShape(50),
                                    if (activeFilterCount > 0) p.primary else p.chip
                                )
                                .clickable(role = Role.Button) {
                                    filterSheetSession++
                                    showFilterSheet = true
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.FilterList,
                                    contentDescription = null,
                                    tint = if (activeFilterCount > 0) {
                                        p.onPrimary
                                    } else p.text,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    if (activeFilterCount > 0) {
                                        stringResource(
                                            R.string.library_filters_active,
                                            activeFilterCount
                                        )
                                    } else {
                                        stringResource(R.string.library_filters)
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (activeFilterCount > 0) {
                                        p.onPrimary
                                    } else p.text
                                )
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup()
                    ) {
                        // Chip order follows the mockup; values are the
                        // shared typeFilter codes (Anime = 3).
                        listOf(
                            0 to stringResource(R.string.filter_all),
                            3 to stringResource(R.string.type_anime),
                            2 to stringResource(R.string.type_movie),
                            1 to stringResource(R.string.type_series)
                        ).forEach { (value, label) ->
                            FilterChip(
                                label = label,
                                selected = typeFilter == value,
                                onClick = { typeFilter = value }
                            )
                        }
                    }
                }
            }

            if (manualSort) {
                Text(
                    stringResource(R.string.manual_sort_hint),
                    fontSize = 12.sp,
                    color = p.muted
                )
            }

            if (selectionMode) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(
                            R.string.library_selected_count, selectedIds.size
                        ),
                        color = p.text, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            selectionMode = false
                            selectedIds = emptyList()
                        }
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = {
                            val liveIds = list.map { it.id }.toSet()
                            val picks = selectedIds.filter { it in liveIds }
                            selectionMode = false
                            selectedIds = emptyList()
                            onCreateListFromSelection(picks)
                        },
                        enabled = selectedIds.isNotEmpty()
                    ) {
                        Text(stringResource(R.string.library_add_to_list))
                    }
                }
            }

            // Tag filter lives in the dropdowns row (after Recent) now:
            // same DropdownField control as Type/Status/Sort instead of
            // a horizontally scrolling chips row.

            // F6: custom-list filter, only when at least one list exists
            if (availableLists.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().selectableGroup()
                ) {
                    item(key = "all-lists") {
                        FilterChip(
                            label = stringResource(R.string.all_lists),
                            selected = listFilter == null,
                            onClick = { listFilter = null }
                        )
                    }
                    items(availableLists, key = { "list-${it.lowercase()}" }) { name ->
                        FilterChip(
                            label = name,
                            selected = listFilter.equals(name, ignoreCase = true),
                            onClick = {
                                listFilter = if (listFilter.equals(name, ignoreCase = true)) null else name
                            }
                        )
                    }
                }
            }

            // Collection view toggle (issue #430): group franchise titles
            // into one expandable card. Persisted; off keeps plain cards.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = collectionView,
                        role = Role.Switch
                    ) { onSetCollectionView(it) }
                    .padding(horizontal = 4.dp)
            ) {
                Icon(
                    Icons.Filled.Collections,
                    contentDescription = null,
                    tint = p.text,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.collection_view),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.text
                    )
                    Text(
                        stringResource(R.string.collection_view_hint),
                        fontSize = 11.sp,
                        color = p.muted
                    )
                }
                SerieeSwitch(
                    checked = collectionView,
                    onCheckedChange = null
                )
            }

            // Vetro P3a: rating & release-year range sliders.
            if (list.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.filter_rating_range),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.text,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${clampedRatingRange(ratingMin, ratingMax).start.toInt()} – " +
                                "${clampedRatingRange(ratingMin, ratingMax).endInclusive.toInt()} ★",
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }
                    SerieeRangeSlider(
                        value = clampedRatingRange(ratingMin, ratingMax),
                        onValueChange = { range ->
                            ratingMin = range.start
                            ratingMax = range.endInclusive
                        },
                        valueRange = 0f..5f,
                        steps = 4,
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = "Rating range"
                            stateDescription =
                                "${clampedRatingRange(ratingMin, ratingMax).start.toInt()} to " +
                                    "${clampedRatingRange(ratingMin, ratingMax).endInclusive.toInt()}"
                        }
                    )
                    val bounds = yearDataBounds
                    if (bounds != null && bounds.first < bounds.second) {
                        // Stored year values can sit outside the current data
                        // bounds after the library shrinks; clamp before the
                        // slider (and its label) ever sees them (#111).
                        val yearRange = clampedYearRange(yearMin, yearMax, bounds)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.filter_year_range),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.text,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${yearRange.start.toInt()} – ${yearRange.endInclusive.toInt()}",
                                fontSize = 12.sp,
                                color = p.muted
                            )
                        }
                        SerieeRangeSlider(
                            value = yearRange,
                            onValueChange = { range ->
                                yearMin = range.start
                                yearMax = range.endInclusive
                            },
                            valueRange = bounds.first.toFloat()..bounds.second.toFloat(),
                            steps = (bounds.second - bounds.first - 1).coerceAtLeast(0),
                            modifier = Modifier.fillMaxWidth().semantics {
                                contentDescription = "Year range"
                                stateDescription = "${yearRange.start.toInt()} to ${yearRange.endInclusive.toInt()}"
                            }
                        )
                    } else {
                        // Bounds collapsed to one year (or no dated titles):
                        // no slider can render, but a stored year filter can
                        // still hide dated titles. Keep the filter visible
                        // and clearable instead of trapping the user (#200).
                        val activeYearLabel = yearFilterLabel(yearMin, yearMax)
                        if (activeYearLabel != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.filter_year_range),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.text,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    activeYearLabel,
                                    fontSize = 12.sp,
                                    color = p.muted
                                )
                                TextButton(onClick = {
                                    yearMin = 0f
                                    yearMax = 0f
                                }) {
                                    Text(stringResource(R.string.clear))
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        val animatedViewMode = when {
            // An empty placeholder is not a result: while the pass for
            // the on-screen filter runs, show loading instead of
            // claiming nothing matches.
            filtered.isEmpty() && filterPending -> 3
            filtered.isEmpty() -> 0
            else -> 10 + viewMode.ordinal
        }
        val reduceMotion = LocalReduceMotion.current
        val collectionsLoadingText = stringResource(R.string.collections_loading)
        if (collectionsPending && filtered.isNotEmpty()) {
            SerieeLoadingRow(
                text = collectionsLoadingText,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        AnimatedContent(
            targetState = animatedViewMode,
            // A non-empty placeholder stays on screen while the new
            // filter computes, dimmed so it does not read as the
            // current filter's result.
            modifier = Modifier
                .weight(1f)
                .semantics {
                    if (collectionsPending) stateDescription = collectionsLoadingText
                }
                .graphicsLayer {
                    alpha = if ((filterPending || collectionsPending) && filtered.isNotEmpty()) 0.55f else 1f
                },
            label = "libraryViewMode",
            transitionSpec = {
                (fadeIn(motionSpecOrSnap(reduceMotion, tween(200, easing = SerieeMotion.StandardEasing))) +
                    scaleIn(
                        initialScale = 0.97f,
                        animationSpec = motionSpecOrSnap(
                            reduceMotion,
                            tween(220, easing = SerieeMotion.EaseOutExpo)
                        )
                    )) togetherWith
                    fadeOut(motionSpecOrSnap(reduceMotion, tween(140, easing = SerieeMotion.StandardEasing)))
            }
        ) { mode ->
            when (mode) {
                0 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (list.isEmpty()) {
                        EmptyState(
                            icon = Icons.Filled.VideoLibrary,
                            title = stringResource(R.string.empty_library_title),
                            hint = stringResource(R.string.empty_library_hint),
                            ctaLabel = stringResource(R.string.add_first_title),
                            onCta = onAdd,
                            mascot = true
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Filled.SearchOff,
                            title = stringResource(R.string.no_library_items),
                            notFound = true,
                            hint = if (list.isEmpty()) {
                                stringResource(R.string.empty_library_hint)
                            } else {
                                // Titles exist; they are only hidden by the
                                // active search/type/status/tag/list filters.
                                stringResource(R.string.empty_library_filters_hint)
                            },
                            ctaLabel = stringResource(R.string.clear_filters),
                            onCta = { clearAllFilters() }
                        )
                    }
                }
                3 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SerieeCircularProgress()
                }
                10, 11 -> LazyVerticalGrid(
                    state = gridState,
                    // Grid 3 / Grid 2 are literal column counts (#532);
                    // the old adaptive grid mapped to Grid 3.
                    columns = GridCells.Fixed(if (mode == 10) 3 else 2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // One content type for every card: the card structure is
                    // the same whatever the status, so a single reuse pool
                    // recycles compositions instead of partitioning by status.
                    items(
                        rows,
                        key = { row ->
                            when (row) {
                                is LibraryEntry.Single -> "item-${row.item.id}"
                                is LibraryEntry.Group -> "collection-${row.collection.key}"
                            }
                        },
                        contentType = { row ->
                            if (row is LibraryEntry.Group) "collection" else "grid"
                        }
                    ) { row ->
                        if (row is LibraryEntry.Group) {
                            CollectionGridCard(
                                collection = row.collection,
                                expanded = row.collection.key in expandedCollections,
                                onToggle = { toggleCollection(row.collection.key) },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = null,
                                    placementSpec = motionSpec(SerieeMotion.PlacementSpring),
                                    fadeOutSpec = null
                                ).collectionMoveActions(
                                    enabled = manualSort,
                                    moveUpLabel = moveUpLabel,
                                    moveDownLabel = moveDownLabel,
                                    onMove = { direction ->
                                        movedCollectionOrder(entries, row.collection.key, direction)
                                            ?.let(onReorder) != null
                                    }
                                )
                            )
                        } else {
                        val item = (row as LibraryEntry.Single).item
                        GridItem(
                            item = item,
                            now = now,
                            onClick = { handleOpen(item) },
                            onPin = { onPin(item.id) },
                            onRate = { ratingEditSession++; ratingEditId = item.id },
                            // Manual mode: long-press belongs to reorder.
                            onQuickStatus = if (manualSort) null else onQuickStatus,
                            onSelectTitles = if (manualSort) null else ({ enterSelection(it) }),
                            selectionChecked = if (selectionMode) item.id in selectedIds else null,
                            // Placement only: a fade-in spec runs for every
                            // card a fling composes, putting an alpha layer
                            // animation on each entering row. Placement still
                            // animates genuine data changes (pin/filter/sort).
                            modifier = Modifier.animateItem(
                                fadeInSpec = null,
                                placementSpec = motionSpec(SerieeMotion.PlacementSpring),
                                fadeOutSpec = null
                            ).dragReorderItem(
                                state = dragState,
                                id = item.id,
                                // Grid is 2-D: no drag, move actions only.
                                dragEnabled = false,
                                actionsEnabled = manualSort,
                                listState = listState,
                                spacingPx = reorderSpacingPx,
                                moveUpLabel = moveUpLabel,
                                moveDownLabel = moveDownLabel,
                                currentOrder = { displayed.map { it.id } },
                                onCommit = onReorder,
                                moveOrder = { visibleRowOrder }
                            )
                        )
                        }
                    }
                }
                15 -> LazyColumn(
                    // Shelf (#532): one horizontal poster shelf per
                    // watch status. Collection grouping is ignored
                    // here — a collection spans statuses, so Shelf
                    // groups the plain filtered titles instead.
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(
                        shelfGroups(displayed) { it.status },
                        key = { (status, _) -> "shelf-${status.name}" },
                        contentType = { "shelf" }
                    ) { (status, sectionItems) ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(
                                    R.string.library_shelf_section,
                                    stringResource(status.labelRes),
                                    sectionItems.size
                                ),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = p.text
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(
                                    sectionItems,
                                    key = { item -> "shelf-item-${item.id}" },
                                    contentType = { "grid" }
                                ) { item ->
                                    GridItem(
                                        item = item,
                                        now = now,
                                        onClick = { handleOpen(item) },
                                        onPin = { onPin(item.id) },
                                        onRate = { ratingEditSession++; ratingEditId = item.id },
                                        onQuickStatus = if (manualSort) null else onQuickStatus,
                            onSelectTitles = if (manualSort) null else ({ enterSelection(it) }),
                            selectionChecked = if (selectionMode) item.id in selectedIds else null,
                                        modifier = Modifier
                                            .width(112.dp)
                                            .dragReorderItem(
                                                state = dragState,
                                                id = item.id,
                                                // Shelves are horizontal:
                                                // move actions only.
                                                dragEnabled = false,
                                                actionsEnabled = manualSort,
                                                listState = listState,
                                                spacingPx = reorderSpacingPx,
                                                moveUpLabel = moveUpLabel,
                                                moveDownLabel = moveDownLabel,
                                                currentOrder = { displayed.map { it.id } },
                                                onCommit = onReorder,
                                                moveOrder = { shelfOrder }
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomInset + 20.dp),
                    // Compact packs rows tighter than List/Banner.
                    verticalArrangement = Arrangement.spacedBy(if (mode == 13) 6.dp else 12.dp)
                ) {
                    items(
                        rows,
                        key = { row ->
                            when (row) {
                                is LibraryEntry.Single -> "item-${row.item.id}"
                                is LibraryEntry.Group -> "collection-${row.collection.key}"
                            }
                        },
                        contentType = { row ->
                            if (row is LibraryEntry.Group) "collection" else "list-$mode"
                        }
                    ) { row ->
                        if (row is LibraryEntry.Group) {
                            CollectionListCard(
                                collection = row.collection,
                                expanded = row.collection.key in expandedCollections,
                                onToggle = { toggleCollection(row.collection.key) },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = null,
                                    placementSpec = motionSpec(SerieeMotion.PlacementSpring),
                                    fadeOutSpec = null
                                ).collectionMoveActions(
                                    enabled = manualSort,
                                    moveUpLabel = moveUpLabel,
                                    moveDownLabel = moveDownLabel,
                                    onMove = { direction ->
                                        movedCollectionOrder(entries, row.collection.key, direction)
                                            ?.let(onReorder) != null
                                    }
                                )
                            )
                        } else {
                        val item = (row as LibraryEntry.Single).item
                        val itemModifier = Modifier.animateItem(
                                fadeInSpec = null,
                                placementSpec = motionSpec(SerieeMotion.PlacementSpring),
                                fadeOutSpec = null
                            ).dragReorderItem(
                                state = dragState,
                                id = item.id,
                                dragEnabled = manualSort,
                                actionsEnabled = manualSort,
                                listState = listState,
                                spacingPx = reorderSpacingPx,
                                moveUpLabel = moveUpLabel,
                                moveDownLabel = moveDownLabel,
                                currentOrder = { displayed.map { it.id } },
                                onCommit = onReorder,
                                moveOrder = { visibleRowOrder }
                            )
                        when (mode) {
                            // Compact: dense single-line rows.
                            13 -> CompactItem(
                                item = item,
                                onClick = { handleOpen(item) },
                                onQuickStatus = if (manualSort) null else onQuickStatus,
                            onSelectTitles = if (manualSort) null else ({ enterSelection(it) }),
                            selectionChecked = if (selectionMode) item.id in selectedIds else null,
                                modifier = itemModifier
                            )
                            // Banner: wide cards.
                            14 -> BannerItem(
                                item = item,
                                now = now,
                                onClick = { handleOpen(item) },
                                onPin = { onPin(item.id) },
                                onRate = { ratingEditSession++; ratingEditId = item.id },
                                onQuickStatus = if (manualSort) null else onQuickStatus,
                            onSelectTitles = if (manualSort) null else ({ enterSelection(it) }),
                            selectionChecked = if (selectionMode) item.id in selectedIds else null,
                                modifier = itemModifier
                            )
                            else -> ListItem(
                                item = item,
                                now = now,
                                onClick = { handleOpen(item) },
                                onPin = { onPin(item.id) },
                                onRate = { ratingEditSession++; ratingEditId = item.id },
                                // Manual mode: long-press drag wins
                                // over the quick-status menu.
                                onQuickStatus = if (manualSort) null else onQuickStatus,
                            onSelectTitles = if (manualSort) null else ({ enterSelection(it) }),
                            selectionChecked = if (selectionMode) item.id in selectedIds else null,
                                modifier = itemModifier
                            )
                        }
                        }
                    }
                }
            }
        }
        }

        // Floating pill: the collapsed state of the filter block. Tap to
        // bring the filters back.
        AnimatedVisibility(
            visible = filtersCollapsed && !selectionMode,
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
                        tint = p.surface
                    )
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { animateFilterCollapseTo(0f) }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Filled.FilterList,
                    contentDescription = stringResource(R.string.library_show_filters),
                    tint = p.text,
                    modifier = Modifier.size(19.dp)
                )
                if (activeFilterCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .themedSurface(CircleShape, p.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            activeFilterCount.toString(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.onPrimary
                        )
                    }
                }
            }
        }

        // Floating selection bar (hunt9 M8): while the filter block
        // is collapsed the count/Cancel/Add-to-list controls stay
        // reachable instead of collapsing away with it.
        AnimatedVisibility(
            visible = filtersCollapsed && selectionMode,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = pillTop, start = 16.dp, end = 16.dp),
            enter = fadeIn(motionSpec(tween(180, easing = SerieeMotion.StandardEasing))),
            exit = fadeOut(motionSpec(tween(140, easing = SerieeMotion.StandardEasing)))
        ) {
            Row(
                modifier = Modifier
                    .liquidGlass(
                        shape = RoundedCornerShape(50.dp),
                        tint = p.surface
                    )
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    stringResource(
                        R.string.library_selected_count, selectedIds.size
                    ),
                    color = p.text, fontWeight = FontWeight.Bold
                )
                TextButton(onClick = {
                    selectionMode = false
                    selectedIds = emptyList()
                }) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        val liveIds = list.map { it.id }.toSet()
                        val picks = selectedIds.filter { it in liveIds }
                        selectionMode = false
                        selectedIds = emptyList()
                        onCreateListFromSelection(picks)
                    },
                    enabled = selectedIds.isNotEmpty()
                ) {
                    Text(stringResource(R.string.library_add_to_list))
                }
            }
        }
    }

    if (showListExport) {
        ListPosterExportDialog(items = list, onDismiss = { showListExport = false })
    }

    if (showFilterSheet) {
        LibraryFilterSheet(
            session = filterSheetSession,
            initialStatusNames = statusMultiNames,
            initialGenres = genreMulti,
            initialRatingMin = ratingMin,
            initialRatingMax = ratingMax,
            initialYearMin = yearMin,
            initialYearMax = yearMax,
            initialEpMin = epMin,
            initialEpMax = epMax,
            initialSort = sortBy,
            availableGenres = availableTags,
            yearBounds = yearDataBounds,
            episodeMaxBound = episodeMaxBound,
            activeFilterCount = activeFilterCount,
            onDismiss = { showFilterSheet = false },
            onClearAll = {
                clearAllFilters()
                showFilterSheet = false
            },
            onApply = { statuses, genres, rMin, rMax, yMin, yMax, eMin, eMax, sort ->
                statusMultiNames = statuses
                // The sheet set replaces the single-select dropdowns,
                // never intersects with them into an empty trap.
                if (statuses.isNotEmpty()) statusFilter = LibraryFilter.All
                genreMulti = genres
                if (genres.isNotEmpty()) tagFilter = null
                ratingMin = rMin
                ratingMax = rMax
                yearMin = yMin
                yearMax = yMax
                epMin = eMin
                epMax = eMax
                sortBy = sort
                showFilterSheet = false
            }
        )
    }

    // Vetro P3c: in-place rating dialog opened from a card's score badge.
    list.firstOrNull { it.id == ratingEditId }?.let { target ->
        var draft by rememberSaveable(target.id, ratingEditSession) { mutableIntStateOf(target.rating) }
        // Display size: the dialog is a separate window at window
        // density, so MainActivity's scaled LocalDensity is captured
        // here and re-provided inside each dialog slot.
        val scaledDensity = LocalDensity.current
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { ratingEditId = null },
            containerColor = p.popupContainerColor(),
            title = {
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                Text(
                    stringResource(R.string.rating_edit_title),
                    fontWeight = FontWeight.Bold,
                    color = p.text
                )
                }
            },
            text = {
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                Column {
                    Text(target.title, fontSize = 13.sp, color = p.muted, maxLines = 1)
                    Spacer(Modifier.height(8.dp))
                    StarRatingBar(
                        rating = draft,
                        onRatingChange = { draft = it },
                        starSize = 32.dp,
                        showLabel = true
                    )
                }
                }
            },
            confirmButton = {
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                TextButton(onClick = {
                    onUpdateRating(target, draft)
                    ratingEditId = null
                }) {
                    Text(stringResource(R.string.save))
                }
                }
            },
            dismissButton = {
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                TextButton(onClick = { ratingEditId = null }) {
                    Text(stringResource(R.string.cancel))
                }
                }
            }
        )
    }
}


@Composable
private fun LibraryFilterDropdownsRow(
    typeValueLabel: String,
    typeOptions: List<Pair<Int, String>>,
    typeFilter: Int,
    onTypeSelect: (Int) -> Unit,
    typeAccessibleLabel: String,
    statusValueLabel: String,
    statusOptions: List<Pair<LibraryFilter, String>>,
    statusFilter: LibraryFilter,
    onStatusSelect: (LibraryFilter) -> Unit,
    statusAccessibleLabel: String,
    sortValueLabel: String,
    sortOptions: List<Pair<LibrarySort, String>>,
    sortBy: LibrarySort,
    onSortSelect: (LibrarySort) -> Unit,
    sortAccessibleLabel: String,
    tagValueLabel: String,
    tagOptions: List<Pair<String?, String>>,
    tagFilter: String?,
    onTagSelect: (String?) -> Unit,
    tagAccessibleLabel: String,
    showTagFilter: Boolean,
    modifier: Modifier = Modifier
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        DropdownField(
            label = "",
            valueLabel = typeValueLabel,
            options = typeOptions,
            onSelect = onTypeSelect,
            selectedValue = typeFilter,
            accessibleLabel = typeAccessibleLabel,
            dense = true,
            modifier = Modifier
                .weight(1f)
                .testTag("library-filter-type")
        )
        Spacer(Modifier.width(10.dp))
        DropdownField(
            label = "",
            valueLabel = statusValueLabel,
            options = statusOptions,
            onSelect = onStatusSelect,
            selectedValue = statusFilter,
            accessibleLabel = statusAccessibleLabel,
            dense = true,
            modifier = Modifier
                .weight(1f)
                .testTag("library-filter-status")
        )
        Spacer(Modifier.width(10.dp))
        DropdownField(
            label = "",
            valueLabel = sortValueLabel,
            options = sortOptions,
            onSelect = onSortSelect,
            selectedValue = sortBy,
            accessibleLabel = sortAccessibleLabel,
            dense = true,
            modifier = Modifier
                .weight(1f)
                .testTag("library-filter-sort")
        )
        if (showTagFilter) {
            Spacer(Modifier.width(10.dp))
            DropdownField(
                label = "",
                valueLabel = tagValueLabel,
                options = tagOptions,
                onSelect = onTagSelect,
                selectedValue = tagFilter,
                accessibleLabel = tagAccessibleLabel,
                dense = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("library-filter-tag")
            )
        }
    }
}

/**
 * Library toolbar (#532): View left, then a gap, then Dice | Tools |
 * Share right-aligned (Egi's order). The tools moved out of Settings (Countdown widget, Import collection, Scan
 * episode folder, Watch together, Library health) live in the Tools
 * dropdown with icon, name and a short description each, so the row
 * stays short at any display size.
 *
 * The single view button shows the current mode: tap cycles
 * Grid 3 -> Grid 2 -> List -> Compact -> Banner -> Shelf, long-press
 * opens a picker. It replaces the old Grid/List quick buttons, which
 * Egi removed after device testing — the cycle/picker covers them.
 */
/**
 * Which toolbar labels fit: (view label, tools label). At 125%
 * display size (~288dp logical) or large font, the labelled View +
 * Tools buttons overflow the row and push Share off-screen
 * (hunt7 P1). The View label drops first (its mode stays in the
 * TalkBack description); the Tools label — the one Egi asked to
 * keep labelled — drops only when even that cannot fit. Icons and
 * 48dp targets never shrink.
 */
internal fun libraryToolbarLabels(maxWidthDp: Float, fontScale: Float): Pair<Boolean, Boolean> {
    val showView = maxWidthDp >= 340f && fontScale < 1.3f
    val showTools = maxWidthDp >= 300f && fontScale < 1.6f
    return showView to showTools
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryToolbarRow(
    viewMode: LibraryViewMode,
    onSetViewMode: (LibraryViewMode) -> Unit,
    onSpinWheel: () -> Unit,
    onShare: () -> Unit,
    onCountdownWidget: () -> Unit,
    onImportCollection: () -> Unit,
    onScanEpisodeFolder: () -> Unit,
    onWatchTogether: () -> Unit,
    onShareList: () -> Unit,
    onLibraryHealth: () -> Unit,
    continueReminderEnabled: Boolean,
    continueReminderDays: Int,
    onContinueReminder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    var pickerOpen by remember { mutableStateOf(false) }
    var shareMenuOpen by remember { mutableStateOf(false) }
    var toolsMenuOpen by remember { mutableStateOf(false) }
    // Captured outside the popup: popup content renders at window
    // density, so the picker re-provides this scaled density.
    val scaledDensity = LocalDensity.current
    val viewLabel = stringResource(viewMode.labelRes)
    BoxWithConstraints(modifier) {
        val (showViewLabel, showToolsLabel) = libraryToolbarLabels(
            maxWidthDp = maxWidth.value,
            fontScale = LocalDensity.current.fontScale
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
        // Left: view controls.
        Box {
            LibraryToolbarButton(
                icon = libraryViewModeIcon(viewMode),
                label = if (showViewLabel) viewLabel else null,
                contentDescription = stringResource(
                    R.string.library_view_button_desc, viewLabel
                ),
                selected = true,
                onClick = { onSetViewMode(viewMode.next()) },
                onLongClick = { pickerOpen = true },
                testTag = "library-view-cycle"
            )
            DropdownMenu(
                expanded = pickerOpen,
                onDismissRequest = { pickerOpen = false },
                shape = themedMenuShape(p),
                containerColor = p.popupContainerColor(),
                tonalElevation = 0.dp,
                shadowElevation = themedMenuShadow(p),
                border = themedMenuBorder(p)
            ) {
                // Popup windows render at window density; re-provide
                // the activity's scaled density (display size).
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                    Text(
                        stringResource(R.string.library_view_picker_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.muted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    LibraryViewMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {
                                    selected = mode == viewMode
                                }
                                .testTag("library-view-${mode.name}"),
                            text = { Text(stringResource(mode.labelRes)) },
                            leadingIcon = {
                                Icon(
                                    libraryViewModeIcon(mode),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = if (mode == viewMode) {
                                {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                onSetViewMode(mode)
                                pickerOpen = false
                            }
                        )
                    }
                }
            }
        }
        // Gap: View stays left, Dice/Tools/Share hug the right edge.
        Spacer(Modifier.weight(1f))
        // Right, Egi's order: Dice, Tools, Share.
        LibraryToolbarButton(
            icon = Icons.Filled.Casino,
            contentDescription = stringResource(R.string.spin_title),
            selected = false,
            onClick = onSpinWheel,
            testTag = "library-spin"
        )
        Box {
            LibraryToolbarButton(
                icon = Icons.Filled.Build,
                label = if (showToolsLabel) {
                    stringResource(R.string.library_tools)
                } else {
                    null
                },
                contentDescription = stringResource(R.string.library_tools_title),
                selected = false,
                onClick = { toolsMenuOpen = true },
                testTag = "library-tools"
            )
            DropdownMenu(
                expanded = toolsMenuOpen,
                onDismissRequest = { toolsMenuOpen = false },
                shape = themedMenuShape(p),
                containerColor = p.popupContainerColor(),
                tonalElevation = 0.dp,
                shadowElevation = themedMenuShadow(p),
                border = themedMenuBorder(p)
            ) {
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                    Text(
                        stringResource(R.string.library_tools_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.muted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    LibraryToolMenuItem(
                        icon = Icons.Filled.HourglassTop,
                        titleRes = R.string.countdown_widget_title,
                        descRes = R.string.library_tool_countdown_desc,
                        testTag = "library-countdown-widget"
                    ) { toolsMenuOpen = false; onCountdownWidget() }
                    LibraryToolMenuItem(
                        icon = Icons.Filled.CloudDownload,
                        titleRes = R.string.import_collection,
                        descRes = R.string.library_tool_import_desc,
                        testTag = "library-import-collection"
                    ) { toolsMenuOpen = false; onImportCollection() }
                    LibraryToolMenuItem(
                        icon = Icons.Filled.FolderOpen,
                        titleRes = R.string.folder_scan_title,
                        descRes = R.string.library_tool_scan_desc,
                        testTag = "library-scan-folder"
                    ) { toolsMenuOpen = false; onScanEpisodeFolder() }
                    LibraryToolMenuItem(
                        icon = Icons.Filled.Groups,
                        titleRes = R.string.watch_together_title,
                        descRes = R.string.library_tool_watch_desc,
                        testTag = "library-watch-together"
                    ) { toolsMenuOpen = false; onWatchTogether() }
                    LibraryToolMenuItem(
                        icon = Icons.Filled.CheckCircle,
                        titleRes = R.string.health_title,
                        descRes = R.string.library_tool_health_desc,
                        testTag = "library-health"
                    ) { toolsMenuOpen = false; onLibraryHealth() }
                    LibraryToolMenuItem(
                        icon = Icons.Filled.NotificationsActive,
                        title = stringResource(R.string.settings_stale_reminder) +
                            " — " + if (continueReminderEnabled) {
                                stringResource(
                                    R.string.settings_stale_reminder_day_option,
                                    continueReminderDays
                                )
                            } else {
                                stringResource(R.string.continue_reminder_off)
                            },
                        desc = stringResource(
                            R.string.library_tool_continue_reminder_desc,
                            continueReminderDays
                        ),
                        testTag = "library-continue-reminder"
                    ) { toolsMenuOpen = false; onContinueReminder() }
                }
            }
        }
        Box {
            LibraryToolbarButton(
                icon = Icons.Filled.Share,
                contentDescription = stringResource(R.string.library_share),
                selected = false,
                onClick = { shareMenuOpen = true },
                testTag = "library-share"
            )
            DropdownMenu(
                expanded = shareMenuOpen,
                onDismissRequest = { shareMenuOpen = false },
                shape = themedMenuShape(p),
                containerColor = p.popupContainerColor(),
                tonalElevation = 0.dp,
                shadowElevation = themedMenuShadow(p),
                border = themedMenuBorder(p)
            ) {
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                    DropdownMenuItem(
                        modifier = Modifier.testTag("library-list-export"),
                        text = { Text(stringResource(R.string.list_export_button)) },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            shareMenuOpen = false
                            onShare()
                        }
                    )
                    DropdownMenuItem(
                        modifier = Modifier.testTag("library-share-list"),
                        text = { Text(stringResource(R.string.shared_list_title)) },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.QrCode2,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            shareMenuOpen = false
                            onShareList()
                        }
                    )
                }
            }
        }
        }
    }
}

/** One labelled entry in the Library Tools dropdown: icon, name and a
 *  short description, merged for TalkBack. */
@Composable
private fun LibraryToolMenuItem(
    icon: ImageVector,
    titleRes: Int,
    descRes: Int,
    testTag: String,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    DropdownMenuItem(
        modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .testTag(testTag),
        text = {
            Column {
                Text(stringResource(titleRes))
                Text(
                    stringResource(descRes),
                    fontSize = 12.sp,
                    color = p.muted
                )
            }
        },
        leadingIcon = {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        },
        onClick = onClick
    )
}

/** Dynamic-label variant (continue-watching reminder shows its days). */
@Composable
private fun LibraryToolMenuItem(
    icon: ImageVector,
    title: String,
    desc: String,
    testTag: String,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    DropdownMenuItem(
        modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .testTag(testTag),
        text = {
            Column {
                Text(title)
                Text(desc, fontSize = 12.sp, color = p.muted)
            }
        },
        leadingIcon = {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        },
        onClick = onClick
    )
}

private fun libraryViewModeIcon(mode: LibraryViewMode): ImageVector = when (mode) {
    LibraryViewMode.Grid3, LibraryViewMode.Grid2 -> Icons.Filled.GridView
    LibraryViewMode.List, LibraryViewMode.Compact -> Icons.AutoMirrored.Filled.ViewList
    LibraryViewMode.Banner -> Icons.Filled.VideoLibrary
    LibraryViewMode.Shelf -> Icons.Filled.Collections
}

/** Toolbar button shape per theme: Metro sharp, Cyber chamfer, Neo
 *  small radius + thick border, Glass/Classic rounded. */
@Composable
private fun libraryToolbarShape(): Shape {
    val p = LocalPalette.current
    return when {
        p.isMetro -> RectangleShape
        p.isCyber -> CutCornerShape(8.dp)
        p.isNeoBrutalist -> RoundedCornerShape(6.dp)
        else -> RoundedCornerShape(16.dp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryToolbarButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    onLongClick: (() -> Unit)? = null,
    testTag: String? = null
) {
    val p = LocalPalette.current
    val shape = libraryToolbarShape()
    val background = when {
        selected && p.isNeoBrutalist -> NeoBrutalistColors.Yellow
        selected -> p.primary
        else -> p.card
    }
    val foreground = when {
        selected && p.isNeoBrutalist -> NeoBrutalistColors.Black
        selected -> p.onPrimary
        else -> p.text
    }
    val surfaceModifier = when {
        p.isNeoBrutalist -> Modifier.neoBrutalist(
            backgroundColor = background,
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = 2.5.dp,
            shadowOffset = 3.dp,
            cornerRadius = 6.dp
        )
        p.isGlass && !selected -> Modifier.liquidGlass(
            shape = shape,
            tint = p.card,
            blurRadius = 12.dp,
            refractionHeight = 8.dp,
            refractionAmount = 12.dp,
            chromaticAberration = false
        )
        else -> Modifier
            .clip(shape)
            .background(background)
            .then(
                when {
                    p.isCyber -> Modifier.border(1.5.dp, p.accentForeground, shape)
                    p.isGlass -> Modifier.border(
                        0.75.dp, Color.White.copy(alpha = 0.5f), shape
                    )
                    else -> Modifier
                }
            )
    }
    Row(
        modifier = modifier
            .then(surfaceModifier)
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                this.selected = selected
            }
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = if (onLongClick != null) {
                    stringResource(R.string.library_view_picker_title)
                } else {
                    null
                }
            )
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = if (label != null) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = foreground
        )
        if (label != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Compact view (#532): dense single-line rows, small poster. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactItem(
    item: MediaItem,
    onClick: () -> Unit,
    onQuickStatus: ((MediaItem, WatchStatus) -> Unit)? = null,
    onSelectTitles: ((MediaItem) -> Unit)? = null,
    selectionChecked: Boolean? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val shape = libraryToolbarShape()
    var statusMenuOpen by remember { mutableStateOf(false) }
    val statusLongClick: (() -> Unit)? =
        if (onQuickStatus != null || onSelectTitles != null) ({ statusMenuOpen = true }) else null
    val changeStatusLabel = stringResource(R.string.change_status)
    val progressLabel = if (item.type == MediaType.Movie) {
        stringResource(if (item.watchedEpisodes > 0) R.string.movie_watched else R.string.movie_not_watched)
    } else {
        stringResource(R.string.episode_progress, item.watchedEpisodes, item.totalEpisodes)
    }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(
                    if (p.isNeoBrutalist) {
                        Modifier.neoBrutalist(
                            backgroundColor = p.card,
                            borderColor = p.border,
                            shadowColor = p.border,
                            borderWidth = 2.dp,
                            shadowOffset = 3.dp,
                            cornerRadius = 6.dp
                        )
                    } else {
                        Modifier.clip(shape).background(p.card)
                    }
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = statusLongClick,
                    onLongClickLabel = if (statusLongClick != null) changeStatusLabel else null,
                    role = Role.Button
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Poster(item.poster, Modifier.size(width = 28.dp, height = 42.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${stringResource(item.status.labelRes)} · $progressLabel",
                    fontSize = 11.sp,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            SourceBadge(item)
            if (item.rating > 0) {
                Spacer(Modifier.width(8.dp))
                StarRatingBadge(rating = item.rating)
            }
            if (item.pinned) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Filled.PushPin,
                    contentDescription = stringResource(R.string.pin),
                    tint = if (p.isNeoBrutalist) p.text else p.starForeground,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        SelectionBadge(selectionChecked, Modifier.align(Alignment.TopEnd))
    QuickStatusMenu(item, statusMenuOpen, onQuickStatus, { statusMenuOpen = false }, onSelectTitles)
    }
}

/** Banner view (#532): wide cards with a large poster. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BannerItem(
    item: MediaItem,
    now: Long,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onRate: () -> Unit,
    onQuickStatus: ((MediaItem, WatchStatus) -> Unit)? = null,
    onSelectTitles: ((MediaItem) -> Unit)? = null,
    selectionChecked: Boolean? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val shape = if (p.isMetro) RectangleShape
    else if (p.isCyber) CutCornerShape(12.dp)
    else RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 22.dp)
    val airLabel = remember(item, now) { libraryBadgeLabel(context, item, now) }
    var statusMenuOpen by remember { mutableStateOf(false) }
    val statusLongClick: (() -> Unit)? =
        if (onQuickStatus != null || onSelectTitles != null) ({ statusMenuOpen = true }) else null
    val changeStatusLabel = stringResource(R.string.change_status)
    val progressLabel = if (item.type == MediaType.Movie) {
        stringResource(if (item.watchedEpisodes > 0) R.string.movie_watched else R.string.movie_not_watched)
    } else {
        stringResource(R.string.episode_progress, item.watchedEpisodes, item.totalEpisodes)
    }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 132.dp)
                .then(
                    if (p.isNeoBrutalist) {
                        Modifier.neoBrutalist(
                            backgroundColor = p.card,
                            borderColor = p.border,
                            shadowColor = p.border,
                            borderWidth = 2.5.dp,
                            shadowOffset = 4.dp,
                            cornerRadius = 8.dp
                        )
                    } else if (p.isGlass) {
                        Modifier.liquidGlass(
                            shape = shape,
                            tint = p.card,
                            blurRadius = 12.dp,
                            refractionHeight = 10.dp,
                            refractionAmount = 16.dp,
                            chromaticAberration = false
                        )
                    } else {
                        Modifier
                            .themedSurface(shape, p.card)
                            .then(
                                if (p.isCyber) {
                                    Modifier.border(1.5.dp, p.accentForeground, shape)
                                } else {
                                    Modifier
                                }
                            )
                    }
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = statusLongClick,
                    onLongClickLabel = if (statusLongClick != null) changeStatusLabel else null,
                    role = Role.Button
                )
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Poster(item.poster, Modifier.size(width = 76.dp, height = 114.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${stringResource(item.type.labelRes)} · " +
                        "${stringResource(item.status.labelRes)} · $progressLabel" +
                        (airLabel?.let { " · $it" } ?: ""),
                    fontSize = 12.sp,
                    color = p.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SourceBadge(item)
                    item.tags.take(2).forEach { tag ->
                        GenreTagBadge(tag, modifier = Modifier.weight(1f, fill = false))
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (item.rating > 0) {
                    StarRatingBadge(
                        rating = item.rating,
                        modifier = Modifier.clickable { onRate() }
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onPin),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = stringResource(
                            if (item.pinned) R.string.unpin else R.string.pin
                        ),
                        tint = if (item.pinned) p.starForeground else p.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        SelectionBadge(selectionChecked, Modifier.align(Alignment.TopEnd))
    QuickStatusMenu(item, statusMenuOpen, onQuickStatus, { statusMenuOpen = false }, onSelectTitles)
    }
}

/** Check badge shown on cards while multi-selecting for a list. */
@Composable
private fun SelectionBadge(checked: Boolean?, modifier: Modifier = Modifier) {
    if (checked == null) return
    val p = LocalPalette.current
    Icon(
        if (checked) Icons.Filled.CheckCircle
        else Icons.Filled.RadioButtonUnchecked,
        contentDescription = null,
        tint = if (checked) p.primaryForeground else p.muted,
        modifier = modifier.padding(6.dp).size(26.dp)
    )
}

/** Long-press menu on a library card: switch status without opening the detail. */
@Composable
private fun QuickStatusMenu(
    item: MediaItem,
    expanded: Boolean,
    onQuickStatus: ((MediaItem, WatchStatus) -> Unit)?,
    onDismiss: () -> Unit,
    onSelectTitles: ((MediaItem) -> Unit)? = null
) {
    if (onQuickStatus == null && onSelectTitles == null) return
    // Display size: re-provide the activity's scaled density inside
    // the popup window (see ThemeMenu).
    val scaledDensity = LocalDensity.current
    val p = LocalPalette.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = themedMenuShape(p),
        containerColor = p.popupContainerColor(),
        tonalElevation = 0.dp,
        shadowElevation = themedMenuShadow(p),
        border = themedMenuBorder(p)
    ) {
        CompositionLocalProvider(LocalDensity provides scaledDensity) {
        if (onSelectTitles != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_select_titles)) },
                leadingIcon = {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onSelectTitles(item)
                    onDismiss()
                }
            )
        }
        if (onQuickStatus != null) WatchStatus.entries.forEach { status ->
            DropdownMenuItem(
                modifier = Modifier.semantics(mergeDescendants = true) {
                    selected = status == item.status
                },
                text = { Text(stringResource(status.labelRes)) },
                onClick = {
                    onQuickStatus(item, status)
                    onDismiss()
                },
                leadingIcon = if (status == item.status) {
                    {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    null
                }
            )
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridItem(
    item: MediaItem,
    now: Long,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onRate: () -> Unit,
    onQuickStatus: ((MediaItem, WatchStatus) -> Unit)? = null,
    onSelectTitles: ((MediaItem) -> Unit)? = null,
    selectionChecked: Boolean? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val gradientBrush = remember {
        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))
    }
    val badgeText = remember(item, now) {
        val exact = com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item)
        if (exact != null) {
            ReminderScheduler.countdownBadgeText(context, exact, now)
        } else {
            ReminderScheduler.formatScheduleLabel(context, item)
        }
    }
    val airLabel = remember(item, now) { libraryBadgeLabel(context, item, now) }
    val badgeLine = remember(item, now) { libraryBadgeLine(context, item, now) }.orEmpty()
    val showTopBadge = badgeLine.isNotEmpty()
    val badgeColor = if (airLabel != null) p.info else p.reminder
    var statusMenuOpen by remember { mutableStateOf(false) }
    val statusLongClick: (() -> Unit)? =
        if (onQuickStatus != null || onSelectTitles != null) ({ statusMenuOpen = true }) else null
    val changeStatusLabel = stringResource(R.string.change_status)

    val posterOverlay: @Composable () -> Unit = {
        val posterShape = RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 18.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .then(
                    if (p.isGlass) Modifier.border(0.75.dp, Color.White.copy(alpha = if (p.isLight) 0.7f else 0.25f), posterShape)
                    else Modifier
                )
        ) {
            Poster(item.poster, Modifier.fillMaxSize(), posterShape)
            if (showTopBadge) {
                val isAiring = airLabel != null
                val badgeShape = RoundedCornerShape(if (isAiring) 4.dp else 6.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        // Leave room for the TopEnd pin button so a full airing
                        // label can never run underneath it.
                        .padding(start = 6.dp, top = 6.dp, end = 44.dp)
                        .themedSurface(badgeShape, if (p.isNeoBrutalist && item.status == WatchStatus.ComingSoon) NeoBrutalistColors.Yellow else badgeColor)
                        .then(
                            if (p.isNeoBrutalist) {
                                Modifier.border(if (isAiring) 1.dp else 1.5.dp, NeoBrutalistColors.Black, badgeShape)
                            } else Modifier
                        )
                        .padding(
                            horizontal = if (isAiring) 4.dp else 6.dp,
                            vertical = if (isAiring) 1.dp else 2.dp
                        )
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.reminderEnabled) {
                            Icon(
                                Icons.Filled.NotificationsActive,
                                null,
                                tint = if (p.isNeoBrutalist) NeoBrutalistColors.Black else contrastOn(badgeColor),
                                modifier = Modifier.size(if (isAiring) 8.dp else 10.dp)
                            )
                            Spacer(Modifier.width(2.dp))
                        }
                        Text(
                            badgeLine,
                            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                            fontSize = if (isAiring) 8.sp else 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else contrastOn(badgeColor)
                        )
                    }
                }

                if (showCountdownStrip(item)) {
                // Bottom Countdown Overlay Strip
                if (p.isNeoBrutalist) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(NeoBrutalistColors.Pink)
                            .border(1.5.dp, NeoBrutalistColors.Black, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Filled.HourglassTop,
                                contentDescription = null,
                                tint = NeoBrutalistColors.Black,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                badgeText,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeoBrutalistColors.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
                            .background(gradientBrush)
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Filled.HourglassTop,
                                contentDescription = null,
                                tint = p.reminderForeground,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                badgeText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                }
            }
            if (item.rating > 0) {
                StarRatingBadge(
                    item.rating,
                    modifier = Modifier
                        .align(if (item.status == WatchStatus.ComingSoon) Alignment.BottomEnd else Alignment.BottomStart)
                        .padding(4.dp)
                        // Vetro P3c: tap the score to change it in place.
                        .clickable(role = Role.Button) { onRate() }
                )
            }
            if (p.isNeoBrutalist) {
              Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clickable(role = Role.Button, onClick = onPin),
                contentAlignment = Alignment.Center
              ) {
                NeoBrutalistBox(
                    modifier = Modifier.size(32.dp),
                    backgroundColor = if (item.pinned) NeoBrutalistColors.Yellow else NeoBrutalistColors.PureWhite,
                    borderColor = NeoBrutalistColors.Black,
                    shadowColor = p.border,
                    borderWidth = 2.dp,
                    shadowOffset = 2.dp,
                    cornerRadius = 6.dp,
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = stringResource(if (item.pinned) R.string.unpin else R.string.pin),
                        tint = NeoBrutalistColors.Black,
                        modifier = Modifier.size(14.dp)
                    )
                }
              }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(48.dp)
                        .clickable(role = Role.Button, onClick = onPin),
                    contentAlignment = Alignment.Center
                ) {
                  Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = if (p.isGlass) 0.45f else 0.5f))
                        .then(
                            if (p.isGlass) Modifier.border(0.75.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                            else Modifier
                        ),
                    contentAlignment = Alignment.Center
                  ) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = stringResource(if (item.pinned) R.string.unpin else R.string.pin),
                        tint = if (item.pinned) p.star else Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(14.dp)
                    )
                  }
                }
            }
        }
    }

    if (p.isNeoBrutalist) {
        Box(modifier = modifier) {
        // NeoBrutalistBox applies its own clickable, so when the quick-status
        // menu is wired the click/long-click pair moves to a combinedClickable
        // in its modifier instead (its own onClick stays null then).
        NeoBrutalistBox(
            modifier = if (onQuickStatus != null) {
                Modifier.combinedClickable(
                    onClick = onClick,
                    onLongClick = statusLongClick,
                    onLongClickLabel = if (statusLongClick != null) changeStatusLabel else null,
                    role = Role.Button
                )
            } else {
                Modifier
            },
            onClick = if (onQuickStatus != null) null else onClick,
            backgroundColor = p.card,
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp,
            contentPadding = PaddingValues(8.dp)
        ) {
            Column {
                posterOverlay()
                Spacer(Modifier.size(8.dp))
                // No marquee on grid titles: at cell width most titles
                // overflow, so nearly every visible card ran a perpetual
                // marquee (extra measure pass + layer) while scrolling.
                // Ellipsis keeps the row static; full title is in detail.
                Text(
                    item.title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                ) {
                    SourceBadge(item)
                    item.tags.take(1).forEach { tag ->
                        GenreTagBadge(tag, modifier = Modifier.weight(1f, fill = false))
                    }
                    if (item.tags.size > 1) {
                        GenreTagBadge("+${item.tags.size - 1}", color = NeoBrutalistColors.Yellow)
                    }
                }
            }
        }
        SelectionBadge(selectionChecked, Modifier.align(Alignment.TopEnd))
    QuickStatusMenu(item, statusMenuOpen, onQuickStatus, { statusMenuOpen = false }, onSelectTitles)
        }
        return
    }

    val gridInteraction = remember { MutableInteractionSource() }
    val gridPressed by gridInteraction.collectIsPressedAsState()
    val gridScale by animateFloatAsState(
        targetValue = if (gridPressed) 0.96f else 1f,
        animationSpec = motionSpec(SerieeMotion.PressSpring),
        label = "gridCardScale"
    )
    Box(modifier = modifier) {
    Column(
        modifier = Modifier
            .graphicsLayer {
                scaleX = gridScale
                scaleY = gridScale
            }
            .then(if (p.isMetro) Modifier.metroTilt(gridInteraction) else Modifier)
            .combinedClickable(
                interactionSource = gridInteraction,
                indication = null,
                onClick = onClick,
                onLongClick = statusLongClick,
                onLongClickLabel = if (statusLongClick != null) changeStatusLabel else null,
                role = Role.Button
            )
    ) {
        posterOverlay()
        Spacer(Modifier.size(6.dp))
        Text(
            item.title,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = p.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)
        )
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
        ) {
            SourceBadge(item)
            item.tags.take(1).forEach { tag ->
                GenreTagBadge(tag, modifier = Modifier.weight(1f, fill = false))
            }
            if (item.tags.size > 1) {
                GenreTagBadge("+${item.tags.size - 1}")
            }
        }
    }
    SelectionBadge(selectionChecked, Modifier.align(Alignment.TopEnd))
    QuickStatusMenu(item, statusMenuOpen, onQuickStatus, { statusMenuOpen = false }, onSelectTitles)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListItem(
    item: MediaItem,
    now: Long,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onRate: () -> Unit,
    onQuickStatus: ((MediaItem, WatchStatus) -> Unit)? = null,
    onSelectTitles: ((MediaItem) -> Unit)? = null,
    selectionChecked: Boolean? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val shape = RoundedCornerShape(22.dp)
    // Month-year/TBA shows its label; only exact dates count down.
    val detailedCountdown = remember(item, now) {
        val exact = com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item)
        if (exact != null) {
            ReminderScheduler.countdownDetailedText(context, exact, now)
        } else {
            ReminderScheduler.formatScheduleLabel(context, item)
        }
    }
    val shortBadge = remember(item, now) {
        val exact = com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item)
        if (exact != null) {
            ReminderScheduler.countdownShortBadge(context, exact, now)
        } else {
            ReminderScheduler.formatScheduleLabel(context, item)
        }
    }
    val airLabel = remember(item, now) { libraryBadgeLabel(context, item, now) }
    var statusMenuOpen by remember { mutableStateOf(false) }
    val statusLongClick: (() -> Unit)? =
        if (onQuickStatus != null || onSelectTitles != null) ({ statusMenuOpen = true }) else null
    val changeStatusLabel = stringResource(R.string.change_status)

    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Poster(item.poster, Modifier.size(width = 48.dp, height = 72.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        if (item.pinned) {
                            Icon(
                                Icons.Filled.PushPin, contentDescription = null,
                                tint = if (p.isNeoBrutalist) p.text else p.starForeground,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            item.title,
                            fontSize = 14.sp,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                            color = p.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.rating > 0) {
                        Spacer(Modifier.width(6.dp))
                        StarRatingBadge(
                            rating = item.rating,
                            // Vetro P3c: tap the score to change it in place.
                            modifier = Modifier.clickable { onRate() }
                        )
                    }
                }
                if (item.status == WatchStatus.ComingSoon) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Icon(
                            Icons.Filled.HourglassTop,
                            contentDescription = null,
                            tint = if (p.isNeoBrutalist) p.text else p.reminderForeground,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "${stringResource(item.type.labelRes)} • $detailedCountdown",
                            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                            fontSize = 12.sp,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
                            color = if (p.isNeoBrutalist) p.text else p.reminderForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    val progressLabel = if (item.type == MediaType.Movie) {
                        stringResource(if (item.watchedEpisodes > 0) R.string.movie_watched else R.string.movie_not_watched)
                    } else {
                        stringResource(R.string.episode_progress, item.watchedEpisodes, item.totalEpisodes)
                    }
                    Text(
                        "${stringResource(item.type.labelRes)} • $progressLabel${airLabel?.let { " · $it" } ?: ""}",
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontSize = 12.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                        color = p.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SourceBadge(item)
                    item.tags.take(2).forEach { tag ->
                        GenreTagBadge(tag, modifier = Modifier.weight(1f, fill = false))
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            val badgeColor = statusColor(item.status)
            if (p.isNeoBrutalist) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor)
                        .border(2.dp, NeoBrutalistColors.Black, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.status == WatchStatus.ComingSoon && item.reminderEnabled) {
                            Icon(Icons.Filled.NotificationsActive, null, tint = NeoBrutalistColors.Black, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            (if (item.status == WatchStatus.ComingSoon) shortBadge
                            else stringResource(item.status.labelRes)).uppercase(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NeoBrutalistColors.Black
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
              Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(role = Role.Button, onClick = onPin),
                contentAlignment = Alignment.Center
              ) {
                NeoBrutalistBox(
                    modifier = Modifier.size(40.dp),
                    backgroundColor = if (item.pinned) NeoBrutalistColors.Yellow else p.chip,
                    borderColor = p.border,
                    shadowColor = p.border,
                    borderWidth = 2.dp,
                    shadowOffset = 2.dp,
                    cornerRadius = 6.dp,
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = stringResource(if (item.pinned) R.string.unpin else R.string.pin),
                        tint = if (item.pinned) NeoBrutalistColors.Black else p.text,
                        modifier = Modifier.size(16.dp)
                    )
                }
              }
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeColor.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.status == WatchStatus.ComingSoon && item.reminderEnabled) {
                            Icon(Icons.Filled.NotificationsActive, null, tint = p.foregroundOnTint(badgeColor, 0.14f), modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            if (item.status == WatchStatus.ComingSoon) shortBadge
                            else stringResource(item.status.labelRes),
                            fontSize = 11.sp,
                            fontWeight = if (item.status == WatchStatus.ComingSoon) FontWeight.Bold else FontWeight.Medium,
                            color = p.foregroundOnTint(badgeColor, 0.14f)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onPin),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PushPin, contentDescription = stringResource(if (item.pinned) R.string.unpin else R.string.pin),
                        tint = if (item.pinned) p.starForeground else p.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (p.isNeoBrutalist) {
        Box(modifier = modifier.fillMaxWidth()) {
        // See GridItem: the click/long-click pair moves to a combinedClickable
        // in the modifier when the quick-status menu is wired.
        NeoBrutalistBox(
            modifier = if (onQuickStatus != null) {
                Modifier.fillMaxWidth()
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = statusLongClick,
                        onLongClickLabel = if (statusLongClick != null) changeStatusLabel else null,
                        role = Role.Button
                    )
            } else {
                Modifier.fillMaxWidth()
            },
            onClick = if (onQuickStatus != null) null else onClick,
            backgroundColor = p.card,
            borderColor = p.border,
            shadowColor = p.border,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp,
            contentPadding = PaddingValues(12.dp)
        ) {
            rowContent()
        }
        SelectionBadge(selectionChecked, Modifier.align(Alignment.TopEnd))
    QuickStatusMenu(item, statusMenuOpen, onQuickStatus, { statusMenuOpen = false }, onSelectTitles)
        }
    } else {
        val listInteraction = remember { MutableInteractionSource() }
        val listPressed by listInteraction.collectIsPressedAsState()
        val listScale by animateFloatAsState(
            targetValue = if (listPressed) 0.985f else 1f,
            animationSpec = motionSpec(SerieeMotion.PressSpring),
            label = "listCardScale"
        )
        Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = listScale
                    scaleY = listScale
                }
                .then(if (p.isMetro) Modifier.metroTilt(listInteraction) else Modifier)
                .liquidGlass(
                    shape = shape,
                    tint = p.card,
                    blurRadius = 12.dp,
                    refractionHeight = 10.dp,
                    refractionAmount = 16.dp,
                    chromaticAberration = false
                )
                .combinedClickable(
                    interactionSource = listInteraction,
                    indication = null,
                    onClick = onClick,
                    onLongClick = statusLongClick,
                    onLongClickLabel = if (statusLongClick != null) changeStatusLabel else null,
                    role = Role.Button
                )
                .padding(12.dp)
        ) {
            rowContent()
        }
        SelectionBadge(selectionChecked, Modifier.align(Alignment.TopEnd))
    QuickStatusMenu(item, statusMenuOpen, onQuickStatus, { statusMenuOpen = false }, onSelectTitles)
        }
    }
}

/**
 * Move up/down accessibility actions for a whole collection (#462):
 * in Manual sort the group travels as one block among the entries,
 * matching what the user sees. [onMove] returns false at either end.
 */
private fun Modifier.collectionMoveActions(
    enabled: Boolean,
    moveUpLabel: String,
    moveDownLabel: String,
    onMove: (Int) -> Boolean
): Modifier = if (!enabled) this else semantics {
    customActions = listOf(
        CustomAccessibilityAction(moveUpLabel) { onMove(-1) },
        CustomAccessibilityAction(moveDownLabel) { onMove(1) }
    )
}

/**
 * Collection card (issue #430): stacked member posters, franchise name,
 * title count and aggregate progress. Tap expands/collapses the members
 * inline in the grid/list.
 */
@Composable
private fun CollectionGridCard(
    collection: TitleCollection,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 18.dp)
    val toggleLabel = stringResource(
        if (expanded) R.string.collection_collapse else R.string.collection_expand,
        collection.name
    )
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .themedSurface(shape, p.card)
                .clickable(role = Role.Button) { onToggle() }
                .semantics { contentDescription = toggleLabel }
        ) {
            // Stacked posters: up to three members, fanned with offsets.
            val posters = collection.items.take(3)
            posters.forEachIndexed { index, member ->
                Poster(
                    member.poster,
                    Modifier
                        .fillMaxSize()
                        .padding(start = (index * 10).dp, top = (index * 6).dp)
                        .graphicsLayer { alpha = 1f - index * 0.18f },
                    shape
                )
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .themedSurface(RoundedCornerShape(50.dp), p.primary)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    stringResource(R.string.collection_titles_count, collection.items.size),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.onPrimary
                )
            }
            Box(Modifier.matchParentSize().themedBorder(p, shape))
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = p.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .themedSurface(RoundedCornerShape(50.dp), p.primary)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            collection.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = p.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            stringResource(
                R.string.collection_progress,
                collection.watchedEpisodes,
                collection.totalEpisodes,
                collection.percent
            ),
            fontSize = 11.sp,
            color = p.muted
        )
        CollectionProgressBar(collection.fraction)
    }
}

@Composable
private fun CollectionListCard(
    collection: TitleCollection,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp)
    val toggleLabel = stringResource(
        if (expanded) R.string.collection_collapse else R.string.collection_expand,
        collection.name
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .themedSurface(shape, p.card)
            .clickable(role = Role.Button) { onToggle() }
            .semantics { contentDescription = toggleLabel }
            .padding(10.dp)
    ) {
        Box(Modifier.size(width = 64.dp, height = 72.dp)) {
            collection.items.take(3).forEachIndexed { index, member ->
                Poster(
                    member.poster,
                    Modifier
                        .size(width = 48.dp, height = 72.dp)
                        .padding(start = (index * 8).dp)
                        .graphicsLayer { alpha = 1f - index * 0.18f },
                    RoundedCornerShape(8.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                collection.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                stringResource(R.string.collection_titles_count, collection.items.size) +
                    " · " + stringResource(
                        R.string.collection_progress,
                        collection.watchedEpisodes,
                        collection.totalEpisodes,
                        collection.percent
                    ),
                fontSize = 12.sp,
                color = p.muted
            )
            Spacer(Modifier.height(6.dp))
            CollectionProgressBar(collection.fraction)
        }
        Icon(
            if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = null,
            tint = p.muted,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun CollectionProgressBar(fraction: Float) {
    val p = LocalPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(5.dp)
            .themedSurface(RoundedCornerShape(50.dp), p.surface)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(5.dp)
                .themedSurface(RoundedCornerShape(50.dp), p.primary)
        )
    }
}

/**
 * Small source badge for Library cards (AniList, TMDB, TVMaze, OMDb,
 * MyDramaList, Manual, …). Themed surface + palette text so it follows
 * every theme family; the TalkBack label names it as the data source
 * instead of leaving a bare brand word floating on the card.
 */
@Composable
private fun SourceBadge(item: MediaItem, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val label = sourceBadgeLabel(item.source)
    val description = stringResource(R.string.library_source_badge_desc, label)
    Box(
        modifier = modifier
            .themedSurface(RoundedCornerShape(50), p.chip)
            .semantics { contentDescription = description }
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = p.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Section heading inside the full filter sheet. */
@Composable
private fun FilterSheetSection(title: String, valueLabel: String? = null) {
    val p = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) { heading() },
    ) {
        Text(
            title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = p.text,
            modifier = Modifier.weight(1f)
        )
        if (valueLabel != null) {
            Text(valueLabel, fontSize = 12.sp, color = p.muted)
        }
    }
}

/**
 * Full Library filter sheet: multi-select status and genre, year /
 * rating / episode-count ranges, and sort. Edits a draft; nothing
 * changes until Apply, Reset returns the draft to no filters, and
 * Clear all wipes the applied filters immediately. Applying a status
 * or genre set clears the matching single-select dropdown in the
 * caller, so the two controls can never intersect into an empty trap.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LibraryFilterSheet(
    session: Int = 0,
    initialStatusNames: List<String>,
    initialGenres: List<String>,
    initialRatingMin: Float,
    initialRatingMax: Float,
    initialYearMin: Float,
    initialYearMax: Float,
    initialEpMin: Float,
    initialEpMax: Float,
    initialSort: LibrarySort,
    availableGenres: List<String>,
    yearBounds: Pair<Int, Int>?,
    episodeMaxBound: Int,
    activeFilterCount: Int,
    onDismiss: () -> Unit,
    onClearAll: () -> Unit,
    onApply: (
        statusNames: List<String>,
        genres: List<String>,
        ratingMin: Float,
        ratingMax: Float,
        yearMin: Float,
        yearMax: Float,
        epMin: Float,
        epMax: Float,
        sort: LibrarySort
    ) -> Unit
) {
    val p = LocalPalette.current
    var draftStatus by rememberSaveable(session, initialStatusNames) {
        mutableStateOf(initialStatusNames)
    }
    var draftGenres by rememberSaveable(session, initialGenres) {
        mutableStateOf(initialGenres)
    }
    var draftRatingMin by rememberSaveable(session, initialRatingMin) {
        mutableFloatStateOf(initialRatingMin)
    }
    var draftRatingMax by rememberSaveable(session, initialRatingMax) {
        mutableFloatStateOf(initialRatingMax)
    }
    var draftYearMin by rememberSaveable(session, initialYearMin) {
        mutableFloatStateOf(initialYearMin)
    }
    var draftYearMax by rememberSaveable(session, initialYearMax) {
        mutableFloatStateOf(initialYearMax)
    }
    var draftEpMin by rememberSaveable(session, initialEpMin) {
        mutableFloatStateOf(initialEpMin)
    }
    var draftEpMax by rememberSaveable(session, initialEpMax) {
        mutableFloatStateOf(initialEpMax)
    }
    var draftSortName by rememberSaveable(session, initialSort) {
        mutableStateOf(initialSort.name)
    }
    val draftSort = LibrarySort.entries.firstOrNull { it.name == draftSortName }
        ?: LibrarySort.RECENT
    val draftActiveCount = libraryActiveFilterCount(
        query = "",
        typeFilter = 0,
        statusFilter = LibraryFilter.All,
        statusSet = draftStatus.mapNotNull { name ->
            WatchStatus.entries.firstOrNull { it.name == name }
        }.toSet(),
        tagFilter = null,
        genreSet = draftGenres.toSet(),
        listFilter = null,
        ratingMin = draftRatingMin,
        ratingMax = draftRatingMax,
        yearMin = draftYearMin,
        yearMax = draftYearMax,
        epMin = draftEpMin,
        epMax = draftEpMax
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(
            topStart = if (p.isNeoBrutalist) 8.dp else 28.dp,
            topEnd = if (p.isNeoBrutalist) 8.dp else 28.dp
        ),
        containerColor = if (p.isGlass) {
            p.surface.copy(alpha = if (p.isLight) 0.90f else 0.84f)
        } else p.surface,
        tonalElevation = if (p.isNeoBrutalist) 0.dp else BottomSheetDefaults.Elevation,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = { ProvideUiScaleDensity { SheetDragHandle() } }
    ) {
        ProvideUiScaleDensity {
            LiquidSheetHost {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.FilterList,
                            contentDescription = null,
                            tint = p.primaryForeground,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.library_filter_sheet_title),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.text,
                            modifier = Modifier.weight(1f)
                        )
                        if (activeFilterCount > 0) {
                            Text(
                                stringResource(
                                    R.string.library_filters_active,
                                    activeFilterCount
                                ),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.muted
                            )
                        }
                    }

                    FilterSheetSection(stringResource(R.string.filter_status_label))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        WatchStatus.entries.forEach { status ->
                            FilterChip(
                                label = stringResource(status.labelRes),
                                selected = status.name in draftStatus,
                                onClick = {
                                    draftStatus = if (status.name in draftStatus) {
                                        draftStatus - status.name
                                    } else draftStatus + status.name
                                }
                            )
                        }
                    }

                    FilterSheetSection(stringResource(R.string.library_filter_genre))
                    if (availableGenres.isEmpty()) {
                        Text(
                            stringResource(R.string.library_filter_no_genres),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            availableGenres.forEach { genre ->
                                FilterChip(
                                    label = genre,
                                    selected = draftGenres.any {
                                        it.equals(genre, ignoreCase = true)
                                    },
                                    onClick = {
                                        draftGenres = if (draftGenres.any {
                                                it.equals(genre, ignoreCase = true)
                                            }
                                        ) {
                                            draftGenres.filterNot {
                                                it.equals(genre, ignoreCase = true)
                                            }
                                        } else draftGenres + genre
                                    }
                                )
                            }
                        }
                    }

                    val bounds = yearBounds
                    if (bounds != null && bounds.first < bounds.second) {
                        val yearRange = clampedYearRange(
                            draftYearMin, draftYearMax, bounds
                        )
                        FilterSheetSection(
                            stringResource(R.string.filter_year_range),
                            "${yearRange.start.toInt()} – ${yearRange.endInclusive.toInt()}"
                        )
                        val yearLabel = stringResource(R.string.filter_year_range)
                        SerieeRangeSlider(
                            value = yearRange,
                            onValueChange = { range ->
                                draftYearMin = range.start
                                draftYearMax = range.endInclusive
                            },
                            valueRange = bounds.first.toFloat()..bounds.second.toFloat(),
                            steps = (bounds.second - bounds.first - 1).coerceAtLeast(0),
                            modifier = Modifier.fillMaxWidth().semantics {
                                contentDescription = yearLabel
                                stateDescription = "${yearRange.start.toInt()} to ${yearRange.endInclusive.toInt()}"
                            }
                        )
                    } else if (yearFilterLabel(draftYearMin, draftYearMax) != null) {
                        FilterSheetSection(
                            stringResource(R.string.filter_year_range),
                            yearFilterLabel(draftYearMin, draftYearMax)
                        )
                    }

                    val ratingRange = clampedRatingRange(draftRatingMin, draftRatingMax)
                    FilterSheetSection(
                        stringResource(R.string.filter_rating_range),
                        "${ratingRange.start.toInt()} – ${ratingRange.endInclusive.toInt()} ★"
                    )
                        val ratingLabel = stringResource(R.string.filter_rating_range)
                        SerieeRangeSlider(
                        value = ratingRange,
                        onValueChange = { range ->
                            draftRatingMin = range.start
                            draftRatingMax = range.endInclusive
                        },
                        valueRange = 0f..5f,
                        steps = 4,
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = ratingLabel
                            stateDescription = "${ratingRange.start.toInt()} to ${ratingRange.endInclusive.toInt()}"
                        }
                    )

                    if (episodeMaxBound > 1) {
                        val epLo = (if (draftEpMin == 0f) 1f else draftEpMin)
                            .coerceIn(1f, episodeMaxBound.toFloat())
                        val epHi = (if (draftEpMax == 0f) {
                            episodeMaxBound.toFloat()
                        } else draftEpMax).coerceIn(epLo, episodeMaxBound.toFloat())
                        FilterSheetSection(
                            stringResource(R.string.library_filter_episodes),
                            "${epLo.toInt()} – ${epHi.toInt()}"
                        )
                        val episodesLabel = stringResource(R.string.library_filter_episodes)
                        SerieeRangeSlider(
                            value = epLo..epHi,
                            onValueChange = { range ->
                                draftEpMin = range.start
                                draftEpMax = range.endInclusive
                            },
                            valueRange = 1f..episodeMaxBound.toFloat(),
                            modifier = Modifier.fillMaxWidth().semantics {
                                contentDescription = episodesLabel
                                stateDescription = "${epLo.toInt()} to ${epHi.toInt()}"
                            }
                        )
                    }

                    FilterSheetSection(stringResource(R.string.sort_label))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.selectableGroup()
                    ) {
                        LibrarySort.entries.forEach { sort ->
                            FilterChip(
                                label = stringResource(sort.labelRes),
                                selected = draftSort == sort,
                                onClick = { draftSortName = sort.name }
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(onClick = onClearAll) {
                            Text(
                                stringResource(R.string.clear_filters),
                                color = p.primaryForeground,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            draftStatus = emptyList()
                            draftGenres = emptyList()
                            draftRatingMin = 0f
                            draftRatingMax = 5f
                            draftYearMin = 0f
                            draftYearMax = 0f
                            draftEpMin = 0f
                            draftEpMax = 0f
                            draftSortName = LibrarySort.RECENT.name
                        }) {
                            Text(
                                stringResource(R.string.library_filter_reset),
                                color = p.primaryForeground,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Button(onClick = {
                            // A full-span slider means "no range":
                            // store the unbounded sentinel so undated
                            // or long titles are not excluded by a
                            // range the user never narrowed.
                            // Per-side sentinels (LOW): choosing
                            // the earliest year / 1-episode bound
                            // explicitly means "no bound on that
                            // side", so titles added later outside
                            // today's range are not hidden.
                            val yearMinOut = if (bounds != null &&
                                draftYearMin != 0f &&
                                draftYearMin <= bounds.first.toFloat()
                            ) 0f else draftYearMin
                            val yearMaxOut = if (bounds != null &&
                                draftYearMax != 0f &&
                                draftYearMax >= bounds.second.toFloat()
                            ) 0f else draftYearMax
                            val epMinOut = if (draftEpMin <= 1f) 0f
                                else draftEpMin
                            val epMaxOut = if (draftEpMax == 0f ||
                                draftEpMax >= episodeMaxBound.toFloat()
                            ) 0f else draftEpMax
                            onApply(
                                draftStatus,
                                draftGenres,
                                draftRatingMin,
                                draftRatingMax,
                                yearMinOut,
                                yearMaxOut,
                                epMinOut,
                                epMaxOut,
                                draftSort
                            )
                        }) {
                            Text(
                                if (draftActiveCount > 0) {
                                    stringResource(
                                        R.string.library_filter_apply_count,
                                        draftActiveCount
                                    )
                                } else {
                                    stringResource(R.string.library_filter_apply)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
