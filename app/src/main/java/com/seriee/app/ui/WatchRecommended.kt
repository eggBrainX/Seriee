package com.seriee.app.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.RecommendationEmptyReason
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.UnfinishedDismissal
import com.seriee.app.data.UnfinishedReminderRules
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchRecommended
import com.seriee.app.data.WatchStatus
import kotlin.math.roundToInt

/**
 * Watch Recommended swipe card + unfinished reminder card (issue #600).
 *
 * Both cards are self-contained hooks: Discover already carries the
 * library, the candidate results and the add/remove callbacks, and
 * Progress already carries the library, history and open callback, so
 * neither screen (nor SerieeApp) needs new plumbing. Persistence goes
 * through [SerieeRepository]'s device-local feedback/dismissal stores.
 * Every surface routes through [themedSurface] so the cards follow the
 * active theme family like the rest of the app.
 */

private sealed interface LastRecommendationAction {
    val candidate: MetadataResult
    data class Skipped(override val candidate: MetadataResult) :
        LastRecommendationAction
    data class Added(
        override val candidate: MetadataResult,
        /** Library ids matching the candidate BEFORE the add. */
        val preExistingIds: Set<String>,
    ) : LastRecommendationAction
}

/**
 * One suggestion at a time from the current Discover [candidates],
 * scored against the user's high-rated titles (see [WatchRecommended]).
 * Swipe right / Add puts it in the library via the existing
 * add-from-metadata path; swipe left / Skip persists the skip and
 * demotes its genres/types; Undo reverses the last action where safe.
 */
@Composable
fun WatchRecommendedCard(
    list: List<MediaItem>,
    candidates: List<MetadataResult>,
    onAddFromMetadata: (MetadataResult) -> Unit,
    onRemoveFromMetadata: (MetadataResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val repo = remember(context) { SerieeRepository(context) }
    var feedback by remember {
        mutableStateOf(com.seriee.app.data.RecommendationFeedback())
    }
    LaunchedEffect(repo) {
        feedback = withContext(Dispatchers.IO) { repo.loadRecommendationFeedback() }
    }
    var lastAction by remember { mutableStateOf<LastRecommendationAction?>(null) }

    val result = remember(list, candidates, feedback) {
        WatchRecommended.recommend(list, candidates, feedback)
    }
    val current = result.recommendations.firstOrNull()

    fun skip(candidate: MetadataResult) {
        feedback = feedback.withSkip(candidate)
        repo.saveRecommendationFeedback(feedback)
        lastAction = LastRecommendationAction.Skipped(candidate)
    }

    fun add(candidate: MetadataResult) {
        // Hunt10 H2: remember what already matched before adding, so
        // Undo can never delete a pre-existing entry, and feedback
        // boost is recorded only when the add actually creates one.
        val preExisting = list.filter {
            it.source == candidate.source &&
                it.sourceId == candidate.sourceId &&
                it.type == candidate.type &&
                candidate.sourceId.isNotBlank()
        }.map { it.id }.toSet()
        onAddFromMetadata(candidate)
        if (preExisting.isEmpty()) {
            feedback = feedback.withAdd(candidate)
            repo.saveRecommendationFeedback(feedback)
            lastAction = LastRecommendationAction.Added(candidate, preExisting)
        } else {
            lastAction = null
        }
    }

    fun undo() {
        val action = lastAction ?: return
        when (action) {
            is LastRecommendationAction.Skipped -> {
                feedback = feedback.withoutSkip(action.candidate)
                repo.saveRecommendationFeedback(feedback)
            }
            is LastRecommendationAction.Added -> {
                // Only reverse an add that is still exactly the untouched
                // Plan-to-Watch/Coming-Soon entry we created; if the user
                // already started or moved it, deleting would lose data.
                val added = list.firstOrNull {
                    it.id !in action.preExistingIds &&
                        it.source == action.candidate.source &&
                        it.sourceId == action.candidate.sourceId &&
                        it.type == action.candidate.type &&
                        action.candidate.sourceId.isNotBlank()
                }
                // Untouched means NO user edits at all — rating, tags,
                // notes, lists, poster, reminder, pin (hunt10 H2).
                val untouched = added != null &&
                    added.watchedEpisodes == 0 &&
                    (added.status == WatchStatus.PlanToWatch ||
                        added.status == WatchStatus.ComingSoon) &&
                    added.rating == 0 &&
                    added.episodeRatings.isEmpty() &&
                    added.episodeNotes.isEmpty() &&
                    added.seasonRatings.isEmpty() &&
                    added.lists.isEmpty() &&
                    added.shareComment.isBlank() &&
                    !added.pinned &&
                    !added.reminderOptOut &&
                    added.tags.all { tag ->
                        action.candidate.tags.any {
                            it.equals(tag, ignoreCase = true)
                        }
                    } &&
                    (added.poster.isBlank() ||
                        added.poster == action.candidate.posterUrl)
                if (untouched) {
                    onRemoveFromMetadata(action.candidate)
                    feedback = feedback.withoutAdd(action.candidate)
                    repo.saveRecommendationFeedback(feedback)
                }
            }
        }
        lastAction = null
    }

    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .themedSurface(SerieeShape.card, p.card)
            .padding(16.dp)
    ) {
        Text(
            stringResource(R.string.watch_recommended_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = p.text,
        )
        Spacer(Modifier.height(12.dp))
        if (current == null) {
            val ratings = result.emptyReason ==
                RecommendationEmptyReason.InsufficientRatings
            Text(
                stringResource(
                    if (ratings) R.string.watch_recommended_empty_ratings_title
                    else R.string.watch_recommended_empty_candidates_title
                ),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = p.text,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(
                    if (ratings) R.string.watch_recommended_empty_ratings_hint
                    else R.string.watch_recommended_empty_candidates_hint
                ),
                style = MaterialTheme.typography.bodySmall,
                color = p.muted,
            )
        } else {
            val candidate = current.candidate
            var dragX by remember(candidate) { mutableFloatStateOf(0f) }
            val swipeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(dragX.roundToInt(), 0) }
                    .pointerInput(candidate) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                when {
                                    dragX > swipeThresholdPx -> add(candidate)
                                    dragX < -swipeThresholdPx -> skip(candidate)
                                }
                                dragX = 0f
                            },
                            onDragCancel = { dragX = 0f },
                        ) { change, dragAmount ->
                            change.consume()
                            dragX += dragAmount
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Poster(
                    candidate.posterUrl,
                    Modifier.size(width = 64.dp, height = 92.dp),
                    deferOnMetered = true,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        candidate.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = p.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(
                            R.string.watch_recommended_similar,
                            current.similarToTitle,
                            current.similarToRating,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = p.accentForeground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        candidate.year.takeIf { it.isNotBlank() },
                        candidate.tags.take(3).joinToString(", ")
                            .takeIf { it.isNotBlank() },
                    ).joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = p.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.watch_recommended_swipe_hint),
                style = MaterialTheme.typography.labelSmall,
                color = p.muted,
            )
        }
        lastAction?.let { action ->
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(
                    if (action is LastRecommendationAction.Added) {
                        R.string.watch_recommended_added
                    } else {
                        R.string.watch_recommended_skipped
                    },
                    action.candidate.title,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecommendationButton(
                label = stringResource(R.string.watch_recommended_skip),
                enabled = current != null,
                primary = false,
                modifier = Modifier.weight(1f),
            ) { current?.let { skip(it.candidate) } }
            RecommendationButton(
                label = stringResource(R.string.add),
                enabled = current != null,
                primary = true,
                modifier = Modifier.weight(1f),
            ) { current?.let { add(it.candidate) } }
            RecommendationButton(
                label = stringResource(R.string.undo),
                enabled = lastAction != null,
                primary = false,
                modifier = Modifier.weight(1f),
            ) { undo() }
        }
    }
}

@Composable
private fun RecommendationButton(
    label: String,
    enabled: Boolean,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .themedSurface(
                SerieeShape.pill,
                if (primary) p.primary else p.chip,
            )
            .clickable(enabled = enabled, role = Role.Button) { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (primary) p.onPrimary else p.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * In-app unfinished reminder (issue #600): the longest-paused Watching
 * title untouched for over 3 weeks. Gated by the existing
 * continue-watching reminder toggle; the notification side stays with
 * the stale-watching scheduler, so this card never duplicates it.
 * Later snoozes a week, Dismiss hides this stale period only —
 * watching again starts a fresh period that can surface again.
 */
@Composable
fun UnfinishedReminderCard(
    list: List<MediaItem>,
    history: List<WatchEvent>,
    now: Long,
    onOpen: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val repo = remember(context) { SerieeRepository(context) }
    // Re-read on library changes so toggling the setting in Settings is
    // honoured when the user comes back to Progress.
    var enabled by remember { mutableStateOf(false) }
    var dismissals by remember {
        mutableStateOf<Map<String, UnfinishedDismissal>>(emptyMap())
    }
    LaunchedEffect(repo, list) {
        val (e, d) = withContext(Dispatchers.IO) {
            repo.loadStaleWatchingReminderEnabled() to repo.loadUnfinishedDismissals()
        }
        enabled = e; dismissals = d
    }
    if (!enabled) return
    val unfinished = remember(list, history, now, dismissals) {
        UnfinishedReminderRules.unfinished(list, history, now, dismissals)
    }
    val first = unfinished.firstOrNull() ?: return
    val item = first.item

    fun persist(next: Map<String, UnfinishedDismissal>) {
        // Prune entries for deleted titles so the store stays bounded.
        val ids = list.mapTo(HashSet()) { it.id }
        dismissals = next.filterKeys { it in ids }
        repo.saveUnfinishedDismissals(dismissals)
    }

    Column(
        modifier
            .fillMaxWidth()
            .themedSurface(SerieeShape.card, p.accentSoft)
            .clickable(role = Role.Button) { onOpen(item) }
            .padding(16.dp)
    ) {
        Text(
            stringResource(R.string.unfinished_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = p.text,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(
                R.string.unfinished_body,
                item.title,
                item.watchedEpisodes,
                item.totalEpisodes,
                first.daysSinceActivity,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = p.text,
        )
        if (unfinished.size > 1) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.unfinished_more, unfinished.size - 1),
                style = MaterialTheme.typography.bodySmall,
                color = p.muted,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecommendationButton(
                label = stringResource(R.string.unfinished_continue),
                enabled = true,
                primary = true,
                modifier = Modifier.weight(1.4f),
            ) { onOpen(item) }
            RecommendationButton(
                label = stringResource(R.string.unfinished_later),
                enabled = true,
                primary = false,
                modifier = Modifier.weight(1f),
            ) {
                persist(
                    dismissals + (item.id to UnfinishedDismissal(
                        snoozedUntil = now +
                            UnfinishedReminderRules.SNOOZE_DAYS *
                            UnfinishedReminderRules.DAY_MS,
                        dismissedForActivityAt =
                            dismissals[item.id]?.dismissedForActivityAt ?: 0L,
                    ))
                )
            }
            RecommendationButton(
                label = stringResource(R.string.unfinished_dismiss),
                enabled = true,
                primary = false,
                modifier = Modifier.weight(1f),
            ) {
                persist(
                    dismissals + (item.id to UnfinishedDismissal(
                        snoozedUntil = dismissals[item.id]?.snoozedUntil ?: 0L,
                        dismissedForActivityAt = first.lastActivityAt,
                    ))
                )
            }
        }
    }
}
