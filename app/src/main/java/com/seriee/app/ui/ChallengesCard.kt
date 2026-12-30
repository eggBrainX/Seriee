package com.seriee.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.ChallengeId
import com.seriee.app.data.Challenges
import com.seriee.app.data.EarnedBadge
import com.seriee.app.data.MediaItem
import com.seriee.app.data.WatchEvent
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/**
 * Monthly challenges + badge collection (issue #416). Progress resets
 * each calendar month because it is computed from that month's watch
 * events only; badges are derived from retained history, newest
 * first. The retention limit is stated on the card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChallengesCard(list: List<MediaItem>, history: List<WatchEvent>) {
    val p = LocalPalette.current
    val locale = LocalConfiguration.current.primaryLocale()
    // Follow the now-ticker so an app left open across midnight rolls
    // over to the new month instead of showing stale progress.
    val now = rememberNow()
    val month = remember(now) {
        YearMonth.from(todayAt(now, java.time.ZoneId.systemDefault()))
    }
    val (challengesOrNull, _) = rememberBackgroundComputed(
        "challenges", listOf(list, history, month)
    ) {
        Challenges.progressForMonth(list, history, month) to
            Challenges.earnedBadges(list, history, month)
    }
    val progress = challengesOrNull?.first.orEmpty()
    val badges = challengesOrNull?.second.orEmpty()
    val monthLabel = remember(month, locale) {
        month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    SerieeSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The month label goes through SectionHeader's trailing slot:
            // its root Row is fillMaxWidth, so as a sibling in this Row it
            // was measured into ~0dp and wrapped one letter per line.
            SectionHeader(
                title = stringResource(R.string.challenges_title),
                trailing = { Text(monthLabel, fontSize = 12.sp, color = p.muted) }
            )
            Text(
                stringResource(R.string.challenges_subtitle),
                fontSize = 12.sp,
                color = p.muted
            )

            progress.forEach { entry ->
                val title = stringResource(challengeTitleRes(entry.id))
                val description = stringResource(
                    R.string.challenges_progress_a11y,
                    title, entry.current, entry.target
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        // Hunt4 H: merge so TalkBack reads the summary
                        // once instead of summary + every child text.
                        .semantics(mergeDescendants = true) {
                            contentDescription = description
                        },
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (entry.done) {
                                Icons.Filled.CheckCircle
                            } else {
                                challengeIcon(entry.id)
                            },
                            contentDescription = null,
                            tint = if (entry.done) p.primaryForeground else p.muted,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.text
                            )
                            Text(
                                stringResource(challengeDescRes(entry.id)),
                                fontSize = 11.sp,
                                color = p.muted
                            )
                        }
                        Text(
                            "${entry.current.coerceAtMost(entry.target)}/${entry.target}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (entry.done) p.primaryForeground else p.muted
                        )
                    }
                    GradientProgressBar(
                        fraction = entry.fraction,
                        modifier = Modifier.fillMaxWidth(),
                        colors = if (p.isNeoBrutalist) listOf(p.primary) else null,
                        height = if (p.isNeoBrutalist) 12.dp else 6.dp
                    )
                }
            }

            SectionHeader(stringResource(R.string.challenges_badges_title))
            if (badges.isEmpty()) {
                Text(
                    stringResource(R.string.challenges_badges_empty),
                    fontSize = 12.sp,
                    color = p.muted
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    badges.take(MAX_BADGES_SHOWN).forEach { badge ->
                        BadgeChip(badge)
                    }
                }
                if (badges.size > MAX_BADGES_SHOWN) {
                    Text(
                        stringResource(
                            R.string.challenges_badges_more,
                            badges.size - MAX_BADGES_SHOWN
                        ),
                        fontSize = 11.sp,
                        color = p.muted
                    )
                }
                TextButton(
                    onClick = { scope.launch { shareBadgeCard(context, badges) } },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.challenges_share_badges), fontSize = 13.sp)
                }
            }

            Text(
                stringResource(R.string.challenges_retention_note),
                fontSize = 11.sp,
                color = p.muted
            )
        }
    }
}

private const val MAX_BADGES_SHOWN = 12

@Composable
private fun BadgeChip(badge: EarnedBadge) {
    val p = LocalPalette.current
    val locale = LocalConfiguration.current.primaryLocale()
    val title = stringResource(challengeTitleRes(badge.id))
    val monthLabel = remember(badge.month, locale) {
        badge.month.format(DateTimeFormatter.ofPattern("MMM yyyy", locale))
    }
    val shape = RoundedCornerShape(if (p.isNeoBrutalist) 6.dp else 50.dp)
    Row(
        Modifier
            .themedSurface(shape, if (p.isGlass) p.chip.copy(alpha = 0.55f) else p.chip)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, $monthLabel"
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.EmojiEvents,
            contentDescription = null,
            tint = p.primaryForeground,
            modifier = Modifier.size(16.dp)
        )
        Column {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.text)
            Text(monthLabel, fontSize = 10.sp, color = p.muted)
        }
    }
}

private fun challengeIcon(id: ChallengeId): ImageVector = when (id) {
    ChallengeId.FinishSeason -> Icons.Filled.DoneAll
    ChallengeId.NewGenre -> Icons.Filled.Explore
    ChallengeId.Streak7 -> Icons.Filled.Whatshot
    ChallengeId.Rate5 -> Icons.Filled.Star
    ChallengeId.MovieNight -> Icons.Filled.Movie
    ChallengeId.Episodes30 -> Icons.Filled.PlayCircleFilled
    ChallengeId.ActiveDays10 -> Icons.Filled.DateRange
}

private fun challengeTitleRes(id: ChallengeId): Int = when (id) {
    ChallengeId.FinishSeason -> R.string.challenge_finish_season
    ChallengeId.NewGenre -> R.string.challenge_new_genre
    ChallengeId.Streak7 -> R.string.challenge_streak7
    ChallengeId.Rate5 -> R.string.challenge_rate5
    ChallengeId.MovieNight -> R.string.challenge_movie_night
    ChallengeId.Episodes30 -> R.string.challenge_episodes30
    ChallengeId.ActiveDays10 -> R.string.challenge_active_days10
}

private fun challengeDescRes(id: ChallengeId): Int = when (id) {
    ChallengeId.FinishSeason -> R.string.challenge_finish_season_desc
    ChallengeId.NewGenre -> R.string.challenge_new_genre_desc
    ChallengeId.Streak7 -> R.string.challenge_streak7_desc
    ChallengeId.Rate5 -> R.string.challenge_rate5_desc
    ChallengeId.MovieNight -> R.string.challenge_movie_night_desc
    ChallengeId.Episodes30 -> R.string.challenge_episodes30_desc
    ChallengeId.ActiveDays10 -> R.string.challenge_active_days10_desc
}
