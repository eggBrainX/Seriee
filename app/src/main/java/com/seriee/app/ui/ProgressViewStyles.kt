package com.seriee.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.ViewCompact
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.ViewStream
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.WatchStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The ten Progress view styles. The toolbar button is icon-only: tap
 * cycles, long-press opens the preview picker. The old Comfortable /
 * Compact density migrates to Card / Compact.
 */
enum class ProgressViewStyle {
    Hero, Focus, Card, Compact, Grid2, Grid3, Banner, Rail, Timeline, Queue;

    fun next(): ProgressViewStyle = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromStored(name: String?, legacyCompact: Boolean): ProgressViewStyle =
            entries.firstOrNull { it.name == name }
                ?: if (legacyCompact) Compact else Card
    }
}

fun ProgressViewStyle.icon(): ImageVector = when (this) {
    ProgressViewStyle.Hero -> Icons.Filled.ViewDay
    ProgressViewStyle.Focus -> Icons.Filled.Fullscreen
    ProgressViewStyle.Card -> Icons.Filled.ViewAgenda
    ProgressViewStyle.Compact -> Icons.Filled.ViewCompact
    ProgressViewStyle.Grid2 -> Icons.Filled.GridView
    ProgressViewStyle.Grid3 -> Icons.Filled.ViewModule
    ProgressViewStyle.Banner -> Icons.Filled.ViewStream
    ProgressViewStyle.Rail -> Icons.Filled.ViewCarousel
    ProgressViewStyle.Timeline -> Icons.Filled.Timeline
    ProgressViewStyle.Queue -> Icons.Filled.PlaylistPlay
}

fun ProgressViewStyle.labelRes(): Int = when (this) {
    ProgressViewStyle.Hero -> R.string.progress_view_hero
    ProgressViewStyle.Focus -> R.string.progress_view_focus
    ProgressViewStyle.Card -> R.string.progress_view_card
    ProgressViewStyle.Compact -> R.string.progress_view_compact
    ProgressViewStyle.Grid2 -> R.string.progress_view_grid2
    ProgressViewStyle.Grid3 -> R.string.progress_view_grid3
    ProgressViewStyle.Banner -> R.string.progress_view_banner
    ProgressViewStyle.Rail -> R.string.progress_view_rail
    ProgressViewStyle.Timeline -> R.string.progress_view_timeline
    ProgressViewStyle.Queue -> R.string.progress_view_queue
}

/** Stored section order: unknown/duplicate names drop out, missing
 *  sections append in default order, so a future section never vanishes. */
fun progressSectionOrderFromStored(stored: String?): List<ProgressSection> {
    val picked = stored.orEmpty().split(',')
        .mapNotNull { name -> ProgressSection.entries.firstOrNull { it.name == name.trim() } }
        .distinct()
    return picked + ProgressSection.entries.filter { it !in picked }
}

fun moveProgressSection(
    order: List<ProgressSection>, section: ProgressSection, delta: Int
): List<ProgressSection> {
    val from = order.indexOf(section)
    val to = from + delta
    if (from < 0 || to !in order.indices) return order
    return order.toMutableList().apply {
        removeAt(from); add(to, section)
    }
}

/**
 * Smart section for a mid-progress Watching title, or null to stay in
 * Watching. Finale beats Almost done beats Stale; Tonight is decided by
 * [progressSectionOf] first and never overridden here.
 */
fun smartProgressSection(
    item: MediaItem, now: Long, lastWatchedAt: Long?
): ProgressSection? {
    if (item.status != WatchStatus.Watching) return null
    if (item.watchedEpisodes <= 0 || item.watchedEpisodes >= item.totalEpisodes) return null
    val next = nextEpisodePosition(item, now)
    val finaleAired = next != null && next.aired && next.seasonTotal > 1 &&
        next.episode >= next.seasonTotal
    val finaleThisWeek = finaleAired ||
        (next != null && !next.aired && next.seasonTotal > 1 &&
            next.episode >= next.seasonTotal &&
            (item.nextAirAt ?: Long.MAX_VALUE) in (now + 1)..(now + 7 * 86_400_000L))
    if (finaleThisWeek) return ProgressSection.Finale
    if (item.matchesQuickFilter(ProgressQuickFilter.AlmostDone, now) ||
        remainingMinutes(item, now) in 1..30
    ) return ProgressSection.AlmostDone
    if (lastWatchedAt != null && now - lastWatchedAt >= 14 * 86_400_000L) {
        return ProgressSection.Stale
    }
    return null
}

/** Episode-queue order: soonest next air date first, undated last. */
fun progressQueueOrder(items: List<MediaItem>, now: Long): List<MediaItem> =
    items.sortedWith(
        compareBy<MediaItem> {
            val next = it.nextAirAt ?: 0L
            if (next > now) next else Long.MAX_VALUE
        }.thenBy { it.title.lowercase() }
    )

/** Aired episodes left in the current season — the Finish-season step count. */
fun finishSeasonSteps(item: MediaItem, now: Long): Int {
    val next = nextEpisodePosition(item, now) ?: return 0
    if (!next.aired) return 0
    // Only aired episodes may be marked; an ongoing season's unaired tail
    // stays untouched even though the season total is larger.
    val season = item.effectiveSeasons.firstOrNull { it.number == next.season }
    val aired = season?.let {
        com.seriee.app.data.OngoingSeasonRules.airedCount(item, it, now)
    } ?: next.seasonTotal
    return (minOf(aired, next.seasonTotal) - next.episode + 1).coerceAtLeast(0)
}

fun goalRingFraction(watched: Int, goal: Int): Float =
    if (goal <= 0) 0f else (watched.toFloat() / goal).coerceIn(0f, 1f)

/** Icon-only toolbar button: long-press names it (tooltip via callback). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProgressIconButton(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Box(
        Modifier.size(48.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics { contentDescription = label }
            .combinedClickable(
                role = Role.Button, enabled = enabled,
                onLongClick = onLongClick, onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(40.dp).clip(themeCardShape())
                .background(if (active) p.primary else p.chip),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon, null,
                tint = if (active) p.onPrimary else p.text,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Small goal/streak ring for the compact header chips. */
@Composable
fun ProgressStatRing(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Canvas(modifier.size(18.dp)) {
        val stroke = 3.dp.toPx()
        drawArc(
            color = p.muted.copy(alpha = 0.3f), startAngle = -90f, sweepAngle = 360f,
            useCenter = false, size = Size(size.width - stroke, size.height - stroke),
            topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawArc(
            color = color, startAngle = -90f,
            sweepAngle = 360f * fraction.coerceIn(0f, 1f),
            useCenter = false, size = Size(size.width - stroke, size.height - stroke),
            topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

/** +1 / snooze / finish-season icon actions, gated exactly like the card. */
@Composable
fun ProgressQuickActions(
    canMark: Boolean,
    canSnooze: Boolean,
    onMark: () -> Unit,
    onSnooze: () -> Unit,
    onFinishSeason: () -> Unit,
    onShowLabel: (String) -> Unit = {}
) {
    val markLabel = stringResource(R.string.progress_action_mark_next)
    val snoozeLabel = stringResource(R.string.progress_action_snooze)
    val finishLabel = stringResource(R.string.progress_action_finish_season)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        ProgressIconButton(
            Icons.Filled.Add, markLabel, active = canMark, enabled = canMark,
            onLongClick = { onShowLabel(markLabel) }, onClick = onMark
        )
        ProgressIconButton(
            Icons.Filled.Snooze, snoozeLabel, enabled = canSnooze,
            onLongClick = { onShowLabel(snoozeLabel) }, onClick = onSnooze
        )
        ProgressIconButton(
            Icons.Filled.DoneAll, finishLabel, enabled = canMark,
            onLongClick = { onShowLabel(finishLabel) }, onClick = onFinishSeason
        )
    }
}

@Composable
private fun ProgressBar(item: MediaItem, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val fraction = if (item.totalEpisodes > 0) {
        item.watchedEpisodes.toFloat() / item.totalEpisodes
    } else 0f
    Box(modifier.height(4.dp).clip(themeCardShape()).background(p.muted.copy(alpha = 0.3f))) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp)
                .background(p.primary)
        )
    }
}

/** Poster tile for Grid 2 / Grid 3 / Rail. */
@Composable
fun ProgressPosterTile(
    item: MediaItem,
    width: Dp,
    canMark: Boolean,
    onOpen: () -> Unit,
    onMark: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val shape = themeCardShape()
    Column(modifier.width(width)) {
        Box(
            Modifier.fillMaxWidth().height(width * 1.42f).clip(shape)
                .semantics { contentDescription = item.title }
                .clickable(role = Role.Button, onClick = onOpen)
        ) {
            Poster(item.poster, Modifier.fillMaxSize(), shape)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(4.dp)
            ) {
                ProgressIconButton(
                    Icons.Filled.Add,
                    stringResource(R.string.progress_action_mark_next),
                    active = canMark, enabled = canMark, onClick = onMark
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        ProgressBar(item, Modifier.fillMaxWidth())
        Text(
            item.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.text,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            "${item.watchedEpisodes}/${item.totalEpisodes}",
            fontSize = 11.sp, color = p.muted
        )
    }
}

/** Wide banner row. */
@Composable
fun ProgressBannerRow(
    item: MediaItem, now: Long, canMark: Boolean, canSnooze: Boolean,
    onOpen: () -> Unit, onMark: () -> Unit, onSnooze: () -> Unit,
    onFinishSeason: () -> Unit, onShowLabel: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val shape = themeCardShape()
    Box(
        modifier.fillMaxWidth().heightIn(min = 104.dp).clip(shape)
            .background(Brush.linearGradient(listOf(p.primaryGradientFill, p.accentGradientFill)))
            .semantics { contentDescription = item.title }
            .clickable(role = Role.Button, onClick = onOpen)
    ) {
        Poster(item.poster, Modifier.align(Alignment.CenterEnd).width(92.dp).height(104.dp), shape)
        Column(Modifier.padding(14.dp).fillMaxWidth(0.8f)) {
            Text(
                item.title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
                color = p.onPrimaryAccent, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val next = nextEpisodePosition(item, now)
            if (next != null) {
                Text(
                    stringResource(R.string.progress_queue_next, next.season, next.episode),
                    fontSize = 12.sp, color = p.onPrimaryAccent
                )
            }
            Spacer(Modifier.height(6.dp))
            ProgressBar(item, Modifier.fillMaxWidth(0.7f))
            ProgressQuickActions(canMark, canSnooze, onMark, onSnooze, onFinishSeason, onShowLabel)
        }
    }
}

/** Timeline row: air-date column, dot-and-line, title, quick actions. */
@Composable
fun ProgressTimelineRow(
    item: MediaItem, now: Long, canMark: Boolean, canSnooze: Boolean,
    onOpen: () -> Unit, onMark: () -> Unit, onSnooze: () -> Unit,
    onFinishSeason: () -> Unit, onShowLabel: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val at = item.nextAirAt?.takeIf { it > now } ?: item.lastAiredAt
    val dateLabel = at?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
    } ?: "—"
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.CalendarMonth, null, tint = p.muted, modifier = Modifier.size(16.dp))
            Text(dateLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(10.dp).clip(CircleShape).background(p.primary))
        Spacer(Modifier.width(10.dp))
        Column(
            Modifier.weight(1f).clip(themeCardShape()).background(p.card)
                .semantics { contentDescription = item.title }
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(12.dp)
        ) {
            Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${item.watchedEpisodes}/${item.totalEpisodes}",
                fontSize = 12.sp, color = p.muted)
            ProgressBar(item, Modifier.fillMaxWidth())
        }
        ProgressQuickActions(canMark, canSnooze, onMark, onSnooze, onFinishSeason, onShowLabel)
    }
}

/** Episode-queue row: next episode first, check it off in place. */
@Composable
fun ProgressQueueRow(
    item: MediaItem, now: Long, canMark: Boolean, canSnooze: Boolean,
    onOpen: () -> Unit, onMark: () -> Unit, onSnooze: () -> Unit,
    onFinishSeason: () -> Unit, onShowLabel: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val next = nextEpisodePosition(item, now)
    Row(
        modifier.fillMaxWidth().clip(themeCardShape()).background(p.card)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Poster(item.poster, Modifier.size(width = 44.dp, height = 62.dp), themeCardShape())
        Spacer(Modifier.width(12.dp))
        Column(
            Modifier.weight(1f)
                .semantics { contentDescription = item.title }
                .clickable(role = Role.Button, onClick = onOpen)
        ) {
            Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (next != null) {
                Text(
                    stringResource(R.string.progress_queue_next, next.season, next.episode),
                    fontSize = 12.sp, color = p.muted
                )
            }
            ProgressBar(item, Modifier.fillMaxWidth(0.8f))
        }
        ProgressQuickActions(canMark, canSnooze, onMark, onSnooze, onFinishSeason, onShowLabel)
    }
}

/** Focus style: one tall title at a time with the quick actions. */
@Composable
fun ProgressFocusCard(
    item: MediaItem, now: Long, canMark: Boolean, canSnooze: Boolean,
    onOpen: () -> Unit, onMark: () -> Unit, onSnooze: () -> Unit,
    onFinishSeason: () -> Unit, onShowLabel: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val shape = themeCardShape()
    Box(
        modifier.fillMaxWidth().height(420.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(p.primaryGradientFill, p.accentGradientFill)))
            .semantics { contentDescription = item.title }
            .clickable(role = Role.Button, onClick = onOpen)
    ) {
        Poster(item.poster, Modifier.align(Alignment.CenterEnd).width(190.dp).height(420.dp), shape)
        Column(Modifier.padding(20.dp).fillMaxWidth(0.72f)) {
            Text(
                stringResource(R.string.progress_continue_watching),
                fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = p.onPrimaryAccent
            )
            Spacer(Modifier.height(8.dp))
            Text(item.title, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                color = p.onPrimaryAccent, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val next = nextEpisodePosition(item, now)
            if (next != null) {
                Text(
                    stringResource(R.string.progress_hero_next, next.season, next.episode, next.seasonTotal),
                    fontSize = 14.sp, color = p.onPrimaryAccent
                )
            }
            Spacer(Modifier.height(10.dp))
            EpisodeDots(item, onDark = true)
            Spacer(Modifier.height(14.dp))
            ProgressQuickActions(canMark, canSnooze, onMark, onSnooze, onFinishSeason, onShowLabel)
        }
    }
}

/** Mini preview thumbnail drawn per style for the picker. */
@Composable
private fun ViewStylePreview(style: ProgressViewStyle) {
    val p = LocalPalette.current
    val shape = themeCardShape()
    Box(
        Modifier.fillMaxWidth().height(64.dp).clip(shape).background(p.chip).padding(6.dp)
    ) {
        when (style) {
            ProgressViewStyle.Grid2, ProgressViewStyle.Grid3, ProgressViewStyle.Rail -> {
                val cols = if (style == ProgressViewStyle.Grid2) 2 else 3
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(cols) {
                        Box(Modifier.weight(1f).height(52.dp).clip(shape).background(p.primary.copy(alpha = 0.55f)))
                    }
                }
            }
            ProgressViewStyle.Hero, ProgressViewStyle.Focus, ProgressViewStyle.Banner -> {
                Box(Modifier.fillMaxSize().clip(shape)
                    .background(Brush.linearGradient(listOf(p.primary, p.accent))))
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(if (style == ProgressViewStyle.Compact) 4 else 3) {
                    Box(Modifier.fillMaxWidth().height(if (style == ProgressViewStyle.Compact) 9.dp else 14.dp)
                        .clip(shape).background(p.primary.copy(alpha = 0.45f)))
                }
            }
        }
    }
}

fun ProgressSection.labelRes(): Int = when (this) {
    ProgressSection.Tonight -> R.string.progress_section_tonight
    ProgressSection.Finale -> R.string.progress_section_finale
    ProgressSection.AlmostDone -> R.string.progress_section_almost
    ProgressSection.Watching -> R.string.progress_section_watching
    ProgressSection.Stale -> R.string.progress_section_stale
    ProgressSection.NotStarted -> R.string.progress_section_not_started
    ProgressSection.FinishedPaused -> R.string.progress_section_finished_paused
}

/**
 * Long-press view picker: preview thumbnail + name per style, then the
 * section-order controls. Empty sections always hide, so there is no
 * toggle for that.
 */
@Composable
fun ProgressViewPickerDialog(
    current: ProgressViewStyle,
    sectionOrder: List<ProgressSection>,
    onPick: (ProgressViewStyle) -> Unit,
    onMoveSection: (ProgressSection, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(themeCardShape()).background(p.surface)
                .padding(18.dp).verticalScroll(rememberScrollState())
        ) {
            Text(
                stringResource(R.string.progress_view_picker_title),
                fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = p.text
            )
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.height(430.dp)
            ) {
                gridItems(ProgressViewStyle.entries) { style ->
                    Column(
                        Modifier.clip(themeCardShape())
                            .then(
                                if (style == current) Modifier.border(2.dp, p.primary, themeCardShape())
                                else Modifier
                            )
                            .clickable(role = Role.Button) { onPick(style) }
                            .padding(8.dp)
                    ) {
                        ViewStylePreview(style)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(style.icon(), null, tint = p.text, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(style.labelRes()),
                                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.progress_section_order),
                fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = p.text
            )
            sectionOrder.forEachIndexed { index, section ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(section.labelRes()),
                        fontSize = 13.sp, color = p.text, modifier = Modifier.weight(1f)
                    )
                    ProgressIconButton(
                        Icons.Filled.KeyboardArrowUp,
                        stringResource(R.string.progress_move_section_up),
                        enabled = index > 0,
                        onClick = { onMoveSection(section, -1) }
                    )
                    ProgressIconButton(
                        Icons.Filled.KeyboardArrowDown,
                        stringResource(R.string.progress_move_section_down),
                        enabled = index < sectionOrder.lastIndex,
                        onClick = { onMoveSection(section, 1) }
                    )
                }
            }
        }
    }
}
