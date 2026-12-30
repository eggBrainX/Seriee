package com.seriee.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.MarathonMode
import com.seriee.app.data.MarathonPaceState
import com.seriee.app.data.MarathonPlan
import com.seriee.app.data.MediaItem
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Marathon focus card for the Progress header (issue #431). With no plan
 * it is a slim invitation; with a plan it counts down the remaining
 * episodes at the chosen pace, and flips to a completion state when the
 * title is finished. Tapping the card opens the setup dialog (pick a
 * title, adjust pace, end the marathon).
 */
@Composable
fun MarathonModeCard(
    items: List<MediaItem>,
    plan: MarathonPlan?,
    onStart: (MediaItem, Int) -> Unit,
    onPaceChange: (Int) -> Unit,
    onEnd: () -> Unit,
    onOpen: (MediaItem) -> Unit,
    now: Long
) {
    val p = LocalPalette.current
    var showSetup by rememberSaveable { mutableStateOf(false) }
    val item = plan?.let { current -> items.firstOrNull { it.id == current.itemId } }
    // A plan whose title was deleted simply reads as "no marathon" here;
    // the next start overwrites it. Nothing is auto-cleared so a restore
    // that brings the title back also revives the countdown.
    // Derive from the ticking `now`, not the wall clock at
    // recomposition, so timezone travel cannot show yesterday.
    val today = remember(now) {
        java.time.Instant.ofEpochMilli(now)
            .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    }
    val status = if (plan != null && item != null) {
        remember(plan, item, today) { MarathonMode.status(plan, item, today) }
    } else null

    Column(
        Modifier
            .fillMaxWidth()
            .liquidGlass(shape = RoundedCornerShape(22.dp), tint = p.card)
            .clickable(role = Role.Button) { showSetup = true }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Whatshot,
                contentDescription = null,
                tint = p.primaryForeground,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.marathon_title),
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = p.text,
                modifier = Modifier.weight(1f)
            )
            if (status != null && status.state != MarathonPaceState.Complete) {
                Text(
                    stringResource(R.string.marathon_days_left, status.daysLeft),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.primaryForeground
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        when {
            plan == null || item == null || status == null -> {
                Text(
                    stringResource(R.string.marathon_invite),
                    fontSize = 12.sp,
                    color = p.muted
                )
            }
            status.state == MarathonPaceState.Complete -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Poster(item.poster, Modifier.size(width = 36.dp, height = 52.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.marathon_complete, item.title),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            stringResource(
                                R.string.marathon_complete_sub,
                                status.watchedSinceStart
                            ),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = p.primaryForeground,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Poster(item.poster, Modifier.size(width = 36.dp, height = 52.dp))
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
                            stringResource(
                                R.string.marathon_remaining,
                                status.remaining,
                                status.targetToday
                            ),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                        Text(
                            stringResource(
                                R.string.marathon_finish_estimate,
                                status.finishDate.format(
                                    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                                        .withLocale(
                                            LocalConfiguration.current.locales[0]
                                        )
                                )
                            ),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            stringResource(
                                R.string.marathon_pace_value,
                                plan.pacePerDay
                            ),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text
                        )
                        Text(
                            when (status.state) {
                                MarathonPaceState.Ahead -> stringResource(
                                    R.string.marathon_ahead, status.paceDelta
                                )
                                MarathonPaceState.Behind -> stringResource(
                                    R.string.marathon_behind, -status.paceDelta
                                )
                                else -> stringResource(R.string.marathon_on_pace)
                            },
                            fontSize = 12.sp,
                            color = p.primaryForeground
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                GradientProgressBar(fraction = status.fraction, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (showSetup) {
        MarathonSetupDialog(
            items = items,
            plan = plan,
            currentItem = item,
            onDismiss = { showSetup = false },
            onStart = { picked, pace ->
                onStart(picked, pace)
                showSetup = false
            },
            onPaceChange = onPaceChange,
            onEnd = {
                onEnd()
                showSetup = false
            },
            onOpen = { picked ->
                showSetup = false
                onOpen(picked)
            }
        )
    }
}

@Composable
private fun MarathonSetupDialog(
    items: List<MediaItem>,
    plan: MarathonPlan?,
    currentItem: MediaItem?,
    onDismiss: () -> Unit,
    onStart: (MediaItem, Int) -> Unit,
    onPaceChange: (Int) -> Unit,
    onEnd: () -> Unit,
    onOpen: (MediaItem) -> Unit
) {
    val p = LocalPalette.current
    val candidates = remember(items) { MarathonMode.candidates(items) }
    // Saveable (keyed by the plan, so a new plan still re-seeds): rotation
    // used to drop the user's pick/pace back to the defaults.
    var pickedId by rememberSaveable(plan?.itemId) {
        mutableStateOf(plan?.itemId ?: candidates.firstOrNull()?.id)
    }
    var pace by rememberSaveable(plan?.pacePerDay) {
        mutableIntStateOf(plan?.pacePerDay ?: 3)
    }
    // Candidates can arrive late, or the picked title can be completed or
    // deleted while the dialog is open: fall back to the first candidate
    // instead of stranding Start disabled with no selection. The derived
    // id covers the frame before the effect syncs the stored pick; an
    // empty candidate list keeps the stored pick for when items load.
    val effectivePickedId = if (candidates.any { it.id == pickedId }) {
        pickedId
    } else {
        candidates.firstOrNull()?.id
    }
    LaunchedEffect(candidates) {
        if (candidates.isNotEmpty() && candidates.none { it.id == pickedId }) {
            pickedId = candidates.firstOrNull { it.id == plan?.itemId }?.id
                ?: candidates.first().id
        }
    }
    val picked = candidates.firstOrNull { it.id == effectivePickedId }
    val isCurrentPlan = plan != null && effectivePickedId == plan.itemId && currentItem != null

    AlertDialog(
        shape = themedMenuShape(p),
        containerColor = p.popupContainerColor(),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.marathon_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.marathon_setup_desc),
                    fontSize = 13.sp,
                    color = p.muted
                )
                Spacer(Modifier.height(10.dp))
                if (candidates.isEmpty()) {
                    Text(
                        stringResource(R.string.marathon_no_candidates),
                        fontSize = 13.sp,
                        color = p.text
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(candidates, key = { it.id }) { candidate ->
                            val selected = candidate.id == effectivePickedId
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    // Hunt4 H: merged semantics on the
                                    // clickable node, with selected state.
                                    .semantics(mergeDescendants = true) {
                                        this.selected = selected
                                        contentDescription = candidate.title
                                    }
                                    .clickable(role = Role.RadioButton) {
                                        pickedId = candidate.id
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Poster(
                                    candidate.poster,
                                    Modifier.size(width = 30.dp, height = 44.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        candidate.title,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.ExtraBold
                                        else FontWeight.SemiBold,
                                        color = p.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        stringResource(
                                            R.string.marathon_candidate_remaining,
                                            candidate.totalEpisodes - candidate.watchedEpisodes
                                        ),
                                        fontSize = 12.sp,
                                        color = p.muted
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = p.primaryForeground,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.marathon_pace_label),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.text,
                            modifier = Modifier.weight(1f)
                        )
                        PaceStepButton(
                            decrease = true,
                            enabled = pace > MarathonPlan.MIN_PACE,
                            description = stringResource(R.string.marathon_pace_decrease)
                        ) { pace = (pace - 1).coerceAtLeast(MarathonPlan.MIN_PACE) }
                        Text(
                            stringResource(R.string.marathon_pace_value, pace),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        PaceStepButton(
                            decrease = false,
                            enabled = pace < MarathonPlan.MAX_PACE,
                            description = stringResource(R.string.marathon_pace_increase)
                        ) { pace = (pace + 1).coerceAtMost(MarathonPlan.MAX_PACE) }
                    }
                    if (picked != null) {
                        val remaining = picked.totalEpisodes - picked.watchedEpisodes
                        val days = (remaining + pace - 1) / pace
                        Text(
                            stringResource(R.string.marathon_estimate, days),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }
                }
                if (plan != null) {
                    Spacer(Modifier.height(6.dp))
                    Row {
                        if (currentItem != null) {
                            TextButton(onClick = { onOpen(currentItem) }) {
                                Text(stringResource(R.string.marathon_open_title))
                            }
                        }
                        TextButton(onClick = onEnd) {
                            Text(stringResource(R.string.marathon_end))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = picked != null,
                onClick = {
                    val target = picked ?: return@TextButton
                    if (isCurrentPlan) {
                        onPaceChange(pace)
                        onDismiss()
                    } else {
                        onStart(target, pace)
                    }
                }
            ) {
                Text(
                    stringResource(
                        if (isCurrentPlan) R.string.marathon_save_pace
                        else R.string.marathon_start
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun PaceStepButton(
    decrease: Boolean,
    enabled: Boolean,
    description: String,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Box(
        Modifier
            .size(48.dp)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (decrease) Icons.Filled.Remove else Icons.Filled.Add,
            contentDescription = null,
            tint = if (enabled) p.text else p.muted.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp)
        )
    }
}
