package com.seriee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewCompact
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.OngoingSeasonRules
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ProgressQuickFilter { All, NewEpisode, AlmostDone, NotStarted }
enum class ProgressSection { Tonight, Watching, NotStarted, FinishedPaused }
enum class ProgressDensity { Comfortable, Compact }
enum class ProgressBadgeKind { NewEpisode, Finale, AlmostDone, Hiatus }

private fun localDate(at: Long, zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

/**
 * Status-aware section (hunt8 M1): Completed/Dropped/OnHold titles never
 * pose as Tonight/Watching, a finished-by-progress title leaves Watching,
 * and Tonight requires an episode that is actually still to watch today.
 */
fun progressSectionOf(item: MediaItem, now: Long, zone: ZoneId = ZoneId.systemDefault()): ProgressSection {
    if (item.status == WatchStatus.Completed || item.status == WatchStatus.Dropped ||
        item.status == WatchStatus.OnHold
    ) return ProgressSection.FinishedPaused
    if (item.watchedEpisodes >= item.totalEpisodes && item.watchedEpisodes > 0) {
        return ProgressSection.FinishedPaused
    }
    val today = localDate(now, zone)
    val airedTodayUnwatched = item.lastAiredAt?.let { localDate(it, zone) == today } == true &&
        OngoingSeasonRules.isNewlyAired(item, now)
    val airsToday = item.nextAirAt?.let { it > now && localDate(it, zone) == today } == true
    return when {
        (airedTodayUnwatched || airsToday) &&
            (item.status == WatchStatus.Watching || item.status == WatchStatus.PlanToWatch) ->
            ProgressSection.Tonight
        item.watchedEpisodes > 0 -> ProgressSection.Watching
        else -> ProgressSection.NotStarted
    }
}

fun MediaItem.matchesQuickFilter(filter: ProgressQuickFilter, now: Long): Boolean =
    when (filter) {
        ProgressQuickFilter.All -> true
        // Only an aired, still-unwatched episode of a title the user is
        // actually following counts as "new" (hunt8 M4).
        ProgressQuickFilter.NewEpisode ->
            (status == WatchStatus.Watching || status == WatchStatus.PlanToWatch) &&
                OngoingSeasonRules.isNewlyAired(this, now)
        // At least halfway through with 1–2 episodes left: 1-of-3 is not
        // "almost done", 22-of-24 is.
        ProgressQuickFilter.AlmostDone -> {
            val remaining = totalEpisodes - watchedEpisodes
            status == WatchStatus.Watching && totalEpisodes > 1 && watchedEpisodes > 0 &&
                remaining in 1..2 && watchedEpisodes >= remaining
        }
        ProgressQuickFilter.NotStarted ->
            watchedEpisodes == 0 &&
                (status == WatchStatus.PlanToWatch || status == WatchStatus.Watching)
    }

/** Episodes that have aired and are still unwatched — what can be watched now. */
fun airedRemainingEpisodes(item: MediaItem, now: Long): Int {
    if (item.type == MediaType.Movie) return if (item.currentEp > 0) 0 else 1
    return item.effectiveSeasons.sumOf { season ->
        (OngoingSeasonRules.airedCount(item, season, now) - season.currentEp).coerceAtLeast(0)
    }
}

/**
 * Remaining watch time for aired, unwatched episodes only (hunt8 M8).
 * Unaired episodes are not "left to watch" yet, a completed title is 0
 * (hidden by the caller), and an unwatched movie with unknown runtime
 * reports 0 instead of inventing a 24-minute film.
 */
fun remainingMinutes(item: MediaItem, now: Long = System.currentTimeMillis()): Int {
    val left = airedRemainingEpisodes(item, now)
    if (left == 0) return 0
    val per = when {
        item.episodeDurationMin > 0 -> item.episodeDurationMin
        item.type == MediaType.Movie -> return 0
        else -> 24
    }

    return left * per
}

/**
 * Whether "mark next episode" may run for [item] right now (hunt8 H1/H2).
 * Every entry point — hero button, card stepper, card swipe — must agree
 * with this gate, otherwise a locked or caught-up (next episode unaired)
 * title can still be advanced, or a no-op tap offers an Undo that removes
 * a real watched episode.
 */
fun canMarkNextEpisode(item: MediaItem, progressLocked: Boolean, now: Long): Boolean =
    !progressLocked && item.status != WatchStatus.ComingSoon &&
        EpisodeProgressRules.canIncrement(item, now)

/** Whether a card may be snoozed (hunt8 H2): never while locked, and never
 * for a finished or not-yet-released title. */
fun canSnoozeProgress(item: MediaItem, progressLocked: Boolean): Boolean =
    !progressLocked && item.status != WatchStatus.Completed &&
        item.status != WatchStatus.ComingSoon &&
        item.watchedEpisodes < item.totalEpisodes

enum class ProgressSwipeAction { MarkNext, Snooze, None }

/**
 * Which action a finished card swipe triggers (hunt8 H2). [thresholdPx] is
 * density-converted by the caller (the old raw 120px was ~40dp on a
 * high-density phone and ~120dp on mdpi), and each direction is gated by
 * the same rules as its button equivalent.
 */
fun progressSwipeAction(
    totalPx: Float,
    thresholdPx: Float,
    canMarkNext: Boolean,
    canSnooze: Boolean
): ProgressSwipeAction = when {
    totalPx > thresholdPx && canMarkNext -> ProgressSwipeAction.MarkNext
    totalPx < -thresholdPx && canSnooze -> ProgressSwipeAction.Snooze
    else -> ProgressSwipeAction.None
}

/**
 * How many episode dots fit [availableWidthDp] (hunt8 H5): 7dp dots with
 * 4dp gaps, capped at 24 and at the episode total, so a long season
 * scales its dots down instead of overflowing the card column.
 */
fun progressDotCount(totalEpisodes: Int, availableWidthDp: Int): Int {
    val fits = ((availableWidthDp + 4) / 11).coerceAtLeast(1)
    return minOf(totalEpisodes.coerceAtLeast(1), 24, fits)
}

/**
 * One rendered block of the Progress list (hunt8 H3 + M1/M2): a section,
 * or one dated day sub-group of Watching, or the flat Smart Order list
 * ([section] == null). [items] is exactly what renders, in render order,
 * so drag/TalkBack reorder can operate on this group alone — swapping
 * across a section/day boundary could never show, because section and
 * day are derived from the title, not from its position.
 */
data class ProgressRenderGroup(
    val section: ProgressSection?,
    val day: LocalDate?,
    val items: List<MediaItem>,
    val showSectionHeader: Boolean,
    val showDayHeader: Boolean,
    /** Titles in the whole section (for its header), even when hidden
     *  or rendered as the hero. */
    val sectionCount: Int = items.size
)

/**
 * Builds the rendered groups from the already-ordered [displayed] list,
 * preserving that order inside every group (hunt8 H3, reconciled with
 * the hunt8 M1/M2 sections):
 * - Smart Order renders flat, so the ranked order is the shown order.
 * - Watching sub-groups by actual next-air date ([orderedDayGroups]),
 *   chronological with undated titles last under their own header.
 * - Not started / Finished & paused are collapsible; hidden ones yield
 *   a header-only group so their Show toggle stays reachable.
 * The hero is excluded from items (it renders in the header) but counts
 * toward its section's header count.
 */
fun progressRenderGroups(
    displayed: List<MediaItem>,
    heroId: String?,
    heroSection: ProgressSection?,
    now: Long,
    showNotStarted: Boolean,
    showFinishedPaused: Boolean,
    quickFilter: ProgressQuickFilter,
    smartOrder: Boolean
): List<ProgressRenderGroup> {
    val visible = displayed.filter { it.id != heroId }
    if (smartOrder) {
        return if (visible.isEmpty()) emptyList() else listOf(
            ProgressRenderGroup(null, null, visible, showSectionHeader = false, showDayHeader = false)
        )
    }
    val sectioned = visible.groupBy { progressSectionOf(it, now) }
    fun sectionCount(section: ProgressSection, items: List<MediaItem>): Int =
        items.size + if (heroSection == section) 1 else 0
    fun expanded(section: ProgressSection): Boolean = when (section) {
        ProgressSection.NotStarted -> showNotStarted ||
            quickFilter == ProgressQuickFilter.NotStarted ||
            (sectioned[ProgressSection.Watching].isNullOrEmpty() &&
                sectioned[ProgressSection.Tonight].isNullOrEmpty() &&
                sectioned[ProgressSection.FinishedPaused].isNullOrEmpty())
        ProgressSection.FinishedPaused -> showFinishedPaused ||
            (sectioned[ProgressSection.Watching].isNullOrEmpty() &&
                sectioned[ProgressSection.Tonight].isNullOrEmpty() &&
                sectioned[ProgressSection.NotStarted].isNullOrEmpty())
        else -> true
    }
    val groups = mutableListOf<ProgressRenderGroup>()
    for (section in ProgressSection.entries) {
        val sectionItems = sectioned[section].orEmpty()
        if (sectionItems.isEmpty()) continue
        val count = sectionCount(section, sectionItems)
        if (!expanded(section)) {
            groups += ProgressRenderGroup(section, null, emptyList(), true, false, count)
            continue
        }
        if (section != ProgressSection.Watching) {
            groups += ProgressRenderGroup(section, null, sectionItems, true, false, count)
            continue
        }
        orderedDayGroups(sectionItems, now).forEachIndexed { index, (day, dayItems) ->
            groups += ProgressRenderGroup(
                section = section,
                day = day,
                items = dayItems,
                showSectionHeader = index == 0,
                showDayHeader = true,
                sectionCount = count
            )
        }
    }
    return groups
}

fun newTodayCount(items: List<MediaItem>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Int {
    val today = localDate(now, zone)
    return items.count { item ->
        (item.status == WatchStatus.Watching || item.status == WatchStatus.PlanToWatch) &&
            OngoingSeasonRules.isNewlyAired(item, now) &&
            (item.lastAiredAt?.let { localDate(it, zone) == today } == true ||
                item.nextAirAt?.let { it <= now && localDate(it, zone) == today } == true)
    }
}

/** The next episode in its own season's numbering (hunt8 M1 hero label). */
data class NextEpisodePosition(
    val season: Int,
    val episode: Int,
    val seasonTotal: Int,
    val aired: Boolean
)

fun nextEpisodePosition(item: MediaItem, now: Long): NextEpisodePosition? {
    if (item.type == MediaType.Movie) {
        return if (item.currentEp > 0) null
        else NextEpisodePosition(item.season.coerceAtLeast(1), 1, 1, aired = true)
    }
    val seasons = item.effectiveSeasons.sortedBy { it.number }
    seasons.firstOrNull { it.currentEp < OngoingSeasonRules.airedCount(item, it, now) }?.let {
        return NextEpisodePosition(it.number, it.currentEp + 1, it.totalEp.coerceAtLeast(1), aired = true)
    }
    seasons.firstOrNull { it.currentEp < it.totalEp }?.let {
        return NextEpisodePosition(it.number, it.currentEp + 1, it.totalEp.coerceAtLeast(1), aired = false)
    }
    return null
}

/** True when marking the next episode finishes its season (hunt8 M9). */
fun completesSeasonOnIncrement(item: MediaItem, now: Long): Boolean {
    val next = nextEpisodePosition(item, now) ?: return false
    return next.aired && next.episode >= next.seasonTotal
}

/**
 * Hero pick (hunt8 M1): only a Watching title mid-progress, preferring one
 * whose next episode has aired; future-dated history never wins.
 */
fun pickProgressHero(items: List<MediaItem>, history: List<WatchEvent>, now: Long): MediaItem? {
    val candidates = items.filter {
        it.status == WatchStatus.Watching && it.watchedEpisodes in 1 until it.totalEpisodes
    }
    if (candidates.isEmpty()) return null
    val ready = candidates.filter { EpisodeProgressRules.canIncrement(it, now) }
    val pool = ready.ifEmpty { candidates }
    val lastId = history.filter { it.watchedAt <= now }.maxByOrNull { it.watchedAt }?.itemId
    return pool.firstOrNull { it.id == lastId } ?: pool.first()
}

/** Start of tomorrow local time — what "snoozed until tomorrow" promises (M3). */
fun snoozeUntilTomorrow(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    localDate(now, zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

/** Calendar days until [at] (0 = later today, 1 = tomorrow); null if past (M8). */
fun calendarDaysUntil(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Int? {
    if (at <= now) return null
    return ChronoUnit.DAYS.between(localDate(now, zone), localDate(at, zone)).toInt()
}

/**
 * Day sub-groups in chronological order with real dates; titles with no
 * future air date form one trailing group instead of interleaving under
 * the previous day's header (hunt8 M2).
 */
fun orderedDayGroups(
    items: List<MediaItem>,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault()
): List<Pair<LocalDate?, List<MediaItem>>> {
    val dated = items.filter { (it.nextAirAt ?: 0L) > now }
        .groupBy { localDate(it.nextAirAt!!, zone) }
        .toSortedMap()
    val undated = items.filter { (it.nextAirAt ?: 0L) <= now }
    return dated.entries.map { it.key to it.value } +
        if (undated.isEmpty()) emptyList() else listOf(null to undated)
}

/** Card badge with honest guards and urgency order (hunt8 M8). */
fun progressBadgeKind(item: MediaItem, now: Long): ProgressBadgeKind? {
    if (item.status != WatchStatus.Watching || item.watchedEpisodes >= item.totalEpisodes) return null
    val next = nextEpisodePosition(item, now)
    return when {
        OngoingSeasonRules.isNewlyAired(item, now) -> ProgressBadgeKind.NewEpisode
        item.watchedEpisodes > 0 && next != null && next.aired &&
            next.seasonTotal > 1 && next.episode >= next.seasonTotal ->
            ProgressBadgeKind.Finale
        item.matchesQuickFilter(ProgressQuickFilter.AlmostDone, now) ->
            ProgressBadgeKind.AlmostDone
        item.watchedEpisodes > 0 && (item.nextAirAt ?: 0L) > now &&
            OngoingSeasonRules.isHiatus(item, now) -> ProgressBadgeKind.Hiatus
        else -> null
    }
}

enum class ProgressGreeting { Morning, Afternoon, Evening, Night }

/** Greeting by hour; late night gets its own variant (area-B low). */
fun progressGreetingForHour(hour: Int): ProgressGreeting = when (hour) {
    in 4..10 -> ProgressGreeting.Morning
    in 11..17 -> ProgressGreeting.Afternoon
    in 18..22 -> ProgressGreeting.Evening
    else -> ProgressGreeting.Night
}

/**
 * Episode-dot scaling (area-B low): [displayTotal] dots (capped),
 * [filled] watched dots and the [current] index (-1 when complete).
 * 1/100 shows a filled dot; 99/100 does not show all filled.
 */
data class EpisodeDotsState(
    val displayTotal: Int,
    val filled: Int,
    val current: Int,
)

fun episodeDotsState(totalEpisodes: Int, watchedEpisodes: Int): EpisodeDotsState {
    val total = totalEpisodes.coerceAtLeast(1)
    val watched = watchedEpisodes.coerceIn(0, total)
    val displayTotal = total.coerceAtMost(24)
    if (watched >= total) {
        return EpisodeDotsState(displayTotal, displayTotal, -1)
    }
    var filled = kotlin.math.round(
        watched.toDouble() * displayTotal / total
    ).toInt()
    if (watched > 0 && filled == 0) filled = 1
    // Never all-filled before completion; current needs a dot.
    filled = filled.coerceAtMost(displayTotal - 1)
    return EpisodeDotsState(displayTotal, filled, filled)
}

@Composable
fun themeCardShape() = RoundedCornerShape(
    when {
        LocalPalette.current.isMetro -> 0.dp
        LocalPalette.current.isNeoBrutalist -> 8.dp
        LocalPalette.current.isCyber -> 4.dp
        else -> 22.dp
    }
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressGreetingHeader(
    now: Long,
    newToday: Int,
    streakDays: Int,
    weeklyWatched: Int,
    weeklyGoal: Int,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    onSpin: () -> Unit,
    onMarathon: () -> Unit,
    marathonExpanded: Boolean = false,
    density: ProgressDensity,
    onToggleDensity: () -> Unit
) {
    val p = LocalPalette.current
    val hour = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).hour
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(
                        when (progressGreetingForHour(hour)) {
                            ProgressGreeting.Morning ->
                                R.string.progress_greeting_morning
                            ProgressGreeting.Afternoon ->
                                R.string.progress_greeting_afternoon
                            ProgressGreeting.Evening ->
                                R.string.progress_greeting_evening
                            ProgressGreeting.Night ->
                                R.string.progress_greeting_night
                        }
                    ),
                    fontSize = if (p.isMetro) 34.sp else 26.sp,
                    fontWeight = if (p.isMetro) FontWeight.Light else FontWeight.ExtraBold,
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (newToday > 0) pluralStringResource(R.plurals.progress_new_today, newToday, newToday)
                    else stringResource(R.string.active_progress_subtitle),
                    fontSize = 12.sp, color = p.muted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            HeaderIcon(
                if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                stringResource(
                    if (collapsed) R.string.progress_expand_header
                    else R.string.progress_collapse_header
                ),
                onToggleCollapsed,
                state = stringResource(
                    if (collapsed) R.string.progress_state_collapsed
                    else R.string.progress_state_expanded
                )
            )
        }
        if (!collapsed) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChip(
                    Icons.Filled.LocalFireDepartment,
                    stringResource(R.string.progress_streak_chip, streakDays), p.warning
                )
                StatChip(
                    Icons.Filled.Flag,
                    stringResource(R.string.progress_goal_chip, weeklyWatched, weeklyGoal), p.success
                )
            }
            // Labelled actions, not icon-only mystery buttons (hunt8 M5):
            // spin/marathon/density say what they do and what state they hold.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionChip(Icons.Filled.Casino, stringResource(R.string.spin_to_watch), onSpin)
                ActionChip(
                    Icons.Filled.Whatshot, stringResource(R.string.marathon_title), onMarathon,
                    state = stringResource(
                        if (marathonExpanded) R.string.progress_state_expanded
                        else R.string.progress_state_collapsed
                    )
                )
                ActionChip(
                    if (density == ProgressDensity.Compact) Icons.Filled.ViewAgenda
                    else Icons.Filled.ViewCompact,
                    stringResource(
                        R.string.progress_density_value,
                        stringResource(
                            if (density == ProgressDensity.Compact) R.string.progress_density_compact
                            else R.string.progress_density_comfortable
                        )
                    ),
                    onToggleDensity
                )
            }
        }
    }
}

@Composable
private fun HeaderIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    state: String? = null
) {
    val p = LocalPalette.current
    Box(
        Modifier.size(48.dp)
            .semantics {
                contentDescription = label
                if (state != null) stateDescription = state
            }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(40.dp).liquidGlass(shape = themeCardShape(), tint = p.chip),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = p.text, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun ActionChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    state: String? = null
) {
    val p = LocalPalette.current
    Row(
        Modifier.heightIn(min = 48.dp)
            .liquidGlass(shape = themeCardShape(), tint = p.chip)
            .semantics { if (state != null) stateDescription = state }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = p.text, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
    }
}

@Composable
private fun StatChip(icon: ImageVector, text: String, accent: Color) {
    val p = LocalPalette.current
    Row(
        Modifier.liquidGlass(shape = themeCardShape(), tint = p.chip)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.text)
    }
}

@Composable
fun ProgressHeroCard(
    item: MediaItem,
    onOpen: () -> Unit,
    onIncrement: () -> Unit,
    canMarkNext: Boolean = true,
    now: Long = System.currentTimeMillis()
) {
    val p = LocalPalette.current
    val shape = themeCardShape()
    val next = remember(item, now / 60_000L) { nextEpisodePosition(item, now) }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 190.dp).clip(shape)
            .background(
                Brush.linearGradient(listOf(p.primaryGradientFill, p.accentGradientFill))
            )
            .semantics(mergeDescendants = false) { contentDescription = item.title }
            .clickable(role = Role.Button, onClick = onOpen)
    ) {
        Poster(
            item.poster,
            Modifier.align(Alignment.CenterEnd).width(130.dp).fillMaxHeight(),
            shape
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(
                    listOf(
                        p.primaryGradientFill,
                        p.primaryGradientFill.copy(alpha = 0.72f),
                        Color.Transparent
                    )
                )
            )
        )
        Column(Modifier.padding(18.dp).fillMaxWidth(0.78f)) {
            Text(
                stringResource(R.string.progress_continue_watching), fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold, color = p.onPrimaryAccent
            )
            Spacer(Modifier.height(6.dp))
            Text(
                item.title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                color = p.onPrimaryAccent, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (next != null) {
                Text(
                    stringResource(
                        R.string.progress_hero_next, next.season, next.episode, next.seasonTotal
                    ),
                    fontSize = 13.sp, color = p.onPrimaryAccent
                )
            }
            Spacer(Modifier.height(8.dp))
            EpisodeDots(item, onDark = true)
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.heightIn(min = 48.dp)
                    .alpha(if (canMarkNext) 1f else 0.55f)
                    .liquidGlass(shape = shape, tint = p.surface)
                    .clickable(role = Role.Button, enabled = canMarkNext, onClick = onIncrement)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = p.text, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.progress_mark_next),
                    fontWeight = FontWeight.Bold, color = p.text
                )
            }
        }
    }
}

/**
 * Episode dots that fit the width they are given (hunt8 M7/M10): the dot
 * count scales down instead of overflowing the card column, shapes follow
 * the theme via the package's own [CircleShape], and TalkBack hears the
 * episode count once instead of colour-only dots.
 */
@Composable
fun EpisodeDots(item: MediaItem, onDark: Boolean = false) {
    val p = LocalPalette.current
    val description = stringResource(
        R.string.episode_progress, item.watchedEpisodes, item.totalEpisodes
    )
    BoxWithConstraints(
        Modifier.clearAndSetSemantics { contentDescription = description }
    ) {
        val total = progressDotCount(item.totalEpisodes, maxWidth.value.toInt())
        var watched = (item.watchedEpisodes.toFloat() * total /
            item.totalEpisodes.coerceAtLeast(1)).roundToInt().coerceIn(0, total)
        if (item.watchedEpisodes > 0 && watched == 0 && total > 1) watched = 1
        if (item.watchedEpisodes < item.totalEpisodes && watched >= total && total > 1) {
            watched = total - 1
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(total) { i ->
                Box(
                    Modifier.size(if (i == watched && watched < total) 9.dp else 7.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                i < watched -> if (onDark) p.onPrimaryAccent else p.primary
                                i == watched -> p.warning
                                else -> (if (onDark) p.onPrimaryAccent else p.muted)
                                    .copy(alpha = 0.35f)
                            }
                        )
                )
            }
        }
    }
}

@Composable
fun ProgressQuickFilterRow(
    selected: ProgressQuickFilter,
    counts: Map<ProgressQuickFilter, Int> = emptyMap(),
    onSelect: (ProgressQuickFilter) -> Unit
) {
    val p = LocalPalette.current
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ProgressQuickFilter.entries.forEach { filter ->
            val active = filter == selected
            val label = stringResource(
                when (filter) {
                    ProgressQuickFilter.All -> R.string.filter_all
                    ProgressQuickFilter.NewEpisode -> R.string.progress_filter_new
                    ProgressQuickFilter.AlmostDone -> R.string.progress_filter_almost
                    ProgressQuickFilter.NotStarted -> R.string.progress_filter_not_started
                }
            )
            val count = counts[filter]
            Box(
                Modifier.heightIn(min = 48.dp)
                    .liquidGlass(
                        shape = themeCardShape(),
                        tint = if (active) p.primary else p.chip
                    )
                    .selectable(selected = active, role = Role.RadioButton) { onSelect(filter) }
                    .semantics { this.selected = active }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (count != null) "$label ($count)" else label,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = if (active) p.onPrimary else p.text
                )
            }
        }
    }
}

@Composable
fun ProgressSectionHeader(title: String, count: Int, trailing: (@Composable () -> Unit)? = null) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = p.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(8.dp))
            Text("$count", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.muted)
        }
        trailing?.invoke()
    }
}

/** Small season-complete burst; frozen entirely under Reduce Motion. */
@Composable
fun ConfettiBurst(trigger: Int) {
    if (trigger == 0 || LocalReduceMotion.current) return
    val p = LocalPalette.current
    val progress = remember(trigger) { Animatable(0f) }
    LaunchedEffect(trigger) { progress.animateTo(1f, tween(900)) }
    if (progress.value >= 1f) return
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val colors = listOf(p.primary, p.accent, p.warning, p.success)
        repeat(36) { i ->
            val angle = i * 2.39996
            val dist = progress.value * size.minDimension * 0.42f
            drawCircle(
                colors[i % colors.size],
                radius = 5f * (1f - progress.value * 0.5f),
                center = Offset(
                    size.width / 2 + (cos(angle) * dist).toFloat(),
                    size.height / 2 + (sin(angle) * dist).toFloat() +
                        progress.value * progress.value * 120f
                )
            )
        }
    }
}
