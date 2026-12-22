package com.seriee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import java.time.Instant
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.sin

enum class ProgressQuickFilter { All, NewEpisode, AlmostDone, NotStarted }
enum class ProgressSection { Tonight, Watching, NotStarted }
enum class ProgressDensity { Comfortable, Compact }

private fun sameDay(a: Long, b: Long): Boolean {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(a).atZone(zone).toLocalDate() ==
        Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
}

fun progressSectionOf(item: MediaItem, now: Long): ProgressSection = when {
    (item.lastAiredAt?.let { sameDay(it, now) } == true) ||
        (item.nextAirAt?.let { sameDay(it, now) } == true) -> ProgressSection.Tonight
    item.watchedEpisodes > 0 -> ProgressSection.Watching
    else -> ProgressSection.NotStarted
}

fun MediaItem.matchesQuickFilter(filter: ProgressQuickFilter, now: Long): Boolean =
    when (filter) {
        ProgressQuickFilter.All -> true
        ProgressQuickFilter.NewEpisode ->
            lastAiredAt?.let { now - it in 0..(7L * 86_400_000) } == true &&
                watchedEpisodes < totalEpisodes
        ProgressQuickFilter.AlmostDone ->
            watchedEpisodes > 0 && totalEpisodes > 1 &&
                watchedEpisodes in (totalEpisodes - 2) until totalEpisodes
        ProgressQuickFilter.NotStarted -> watchedEpisodes == 0
    }

/** Remaining watch time; falls back to a 24-minute episode estimate. */
fun remainingMinutes(item: MediaItem): Int {
    val left = (item.totalEpisodes - item.watchedEpisodes).coerceAtLeast(0)
    val per = if (item.episodeDurationMin > 0) item.episodeDurationMin else 24
    return left * per
}

fun newTodayCount(items: List<MediaItem>, now: Long): Int =
    items.count { it.lastAiredAt?.let { at -> sameDay(at, now) } == true }

@Composable
fun themeCardShape() = RoundedCornerShape(
    when {
        LocalPalette.current.isMetro -> 0.dp
        LocalPalette.current.isNeoBrutalist -> 8.dp
        LocalPalette.current.isCyber -> 4.dp
        else -> 22.dp
    }
)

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
                        when (hour) {
                            in 4..10 -> R.string.progress_greeting_morning
                            in 11..17 -> R.string.progress_greeting_afternoon
                            else -> R.string.progress_greeting_evening
                        }
                    ),
                    fontSize = if (p.isMetro) 34.sp else 26.sp,
                    fontWeight = if (p.isMetro) FontWeight.Light else FontWeight.ExtraBold,
                    color = p.text
                )
                Text(
                    if (newToday > 0) stringResource(R.string.progress_new_today, newToday)
                    else stringResource(R.string.active_progress_subtitle),
                    fontSize = 12.sp, color = p.muted
                )
            }
            HeaderIcon(Icons.Filled.Casino, stringResource(R.string.spin_to_watch), onSpin)
            HeaderIcon(Icons.Filled.Whatshot, stringResource(R.string.marathon_title), onMarathon)
            HeaderIcon(
                if (density == ProgressDensity.Compact) Icons.Filled.ViewAgenda else Icons.Filled.ViewCompact,
                stringResource(R.string.progress_density), onToggleDensity
            )
            HeaderIcon(
                if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                stringResource(R.string.progress_collapse_header), onToggleCollapsed
            )
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatChip(stringResource(R.string.progress_streak_chip, streakDays), p.warning)
            StatChip(stringResource(R.string.progress_goal_chip, weeklyWatched, weeklyGoal), p.success)
        }
    }
}

@Composable
private fun HeaderIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Box(
        Modifier.size(48.dp).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(40.dp).clip(themeCardShape()).background(p.chip)
                .border(1.dp, p.border, themeCardShape()),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = p.text, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun StatChip(text: String, accent: Color) {
    val p = LocalPalette.current
    Row(
        Modifier.clip(themeCardShape()).background(p.chip)
            .border(1.dp, p.border, themeCardShape())
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.LocalFireDepartment, null, tint = accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.text)
    }
}

@Composable
fun ProgressHeroCard(item: MediaItem, onOpen: () -> Unit, onIncrement: () -> Unit) {
    val p = LocalPalette.current
    val shape = themeCardShape()
    Box(
        Modifier.fillMaxWidth().height(190.dp).clip(shape)
            .background(Brush.linearGradient(listOf(p.primary, p.accent)))
            .clickable(role = Role.Button, onClick = onOpen)
    ) {
        Poster(item.poster, Modifier.align(Alignment.CenterEnd).width(130.dp).height(190.dp), shape)
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(listOf(p.primary, p.primary.copy(alpha = 0.55f), Color.Transparent))
            )
        )
        Column(Modifier.padding(18.dp).fillMaxWidth(0.78f)) {
            Text(stringResource(R.string.progress_continue_watching), fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold, color = p.onPrimary)
            Spacer(Modifier.height(6.dp))
            Text(item.title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                color = p.onPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.progress_hero_next, item.season,
                    (item.watchedEpisodes + 1).coerceAtMost(item.totalEpisodes), item.totalEpisodes),
                fontSize = 13.sp, color = p.onPrimary
            )
            Spacer(Modifier.height(8.dp))
            EpisodeDots(item, onDark = true)
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.clip(shape).background(p.surface)
                    .clickable(role = Role.Button, onClick = onIncrement)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = p.text, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.progress_mark_next), fontWeight = FontWeight.Bold, color = p.text)
            }
        }
    }
}

@Composable
fun EpisodeDots(item: MediaItem, onDark: Boolean = false) {
    val p = LocalPalette.current
    val total = item.totalEpisodes.coerceIn(1, 24)
    val watched = (item.watchedEpisodes * total / item.totalEpisodes.coerceAtLeast(1))
        .coerceIn(0, total)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { i ->
            Box(
                Modifier.size(if (i == watched) 9.dp else 7.dp).clip(CircleShape)
                    .background(
                        when {
                            i < watched -> if (onDark) p.onPrimary else p.primary
                            i == watched -> p.warning
                            else -> (if (onDark) p.onPrimary else p.muted).copy(alpha = 0.35f)
                        }
                    )
            )
        }
    }
}

@Composable
fun ProgressQuickFilterRow(selected: ProgressQuickFilter, onSelect: (ProgressQuickFilter) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ProgressQuickFilter.entries.forEach { filter ->
            val active = filter == selected
            Box(
                Modifier.clip(themeCardShape())
                    .background(if (active) p.primary else p.chip)
                    .border(1.dp, p.border, themeCardShape())
                    .clickable(role = Role.Button) { onSelect(filter) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    stringResource(
                        when (filter) {
                            ProgressQuickFilter.All -> R.string.filter_all
                            ProgressQuickFilter.NewEpisode -> R.string.progress_filter_new
                            ProgressQuickFilter.AlmostDone -> R.string.progress_filter_almost
                            ProgressQuickFilter.NotStarted -> R.string.progress_filter_not_started
                        }
                    ),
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
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = p.text)
        Spacer(Modifier.width(8.dp))
        Text("$count", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.muted)
        Spacer(Modifier.weight(1f))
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
    Canvas(Modifier.fillMaxSize()) {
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
