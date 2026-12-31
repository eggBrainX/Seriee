package com.seriee.app.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/**
 * Marathon focus mode (issue #431): one title, a daily pace, and a
 * countdown on the Progress tab.
 *
 * The plan is a device-local preference, not library data: it never enters
 * backups and replacing it never touches the title itself. [startWatched]
 * snapshots progress when the marathon starts so "watched during the
 * marathon" and the pace status stay honest even if the title was already
 * partly watched. [startedOn] is an ISO local date (yyyy-MM-dd).
 */
data class MarathonPlan(
    val itemId: String,
    val pacePerDay: Int,
    val startedOn: String,
    val startWatched: Int,
    /**
     * Pace-change anchor (hunt10 M3): the date the current pace took
     * effect and the expected-by-then count under the old pace, so
     * changing pace never retroactively rewrites elapsed days.
     * Empty/0 = anchor is the start.
     */
    val paceAnchorOn: String = "",
    val paceAnchorExpected: Int = 0
) {
    /** Single-preference encoding; the id is percent-escaped (hunt10 L8). */
    fun encode(): String = listOf(
        escape(itemId), pacePerDay.toString(), startedOn,
        startWatched.toString(), paceAnchorOn, paceAnchorExpected.toString(),
    ).joinToString("|")

    companion object {
        const val MIN_PACE = 1
        const val MAX_PACE = 50

        private fun escape(value: String): String = value
            .replace("%", "%25").replace("|", "%7C")
            .replace("\n", "%0A").replace("\r", "%0D")

        private fun unescape(value: String): String = value
            .replace("%7C", "|").replace("%0A", "\n")
            .replace("%0D", "\r").replace("%25", "%")

        fun decode(raw: String?): MarathonPlan? {
            val parts = raw?.split("|") ?: return null
            if (parts.size != 4 && parts.size != 6) return null
            val itemId = unescape(parts[0].trim())
            if (itemId.isEmpty()) return null
            val pace = parts[1].toIntOrNull()?.coerceIn(MIN_PACE, MAX_PACE) ?: return null
            val startedOn = runCatching { LocalDate.parse(parts[2].trim()) }.getOrNull()
                ?: return null
            val startWatched = parts[3].toIntOrNull()?.coerceAtLeast(0) ?: return null
            val anchorOn = parts.getOrNull(4)?.trim().orEmpty()
            if (anchorOn.isNotEmpty() &&
                runCatching { LocalDate.parse(anchorOn) }.isFailure
            ) return null
            val anchorExpected = parts.getOrNull(5)?.toIntOrNull()
                ?.coerceAtLeast(0) ?: 0
            return MarathonPlan(
                itemId, pace, startedOn.toString(), startWatched,
                anchorOn, anchorExpected,
            )
        }
    }
}

enum class MarathonPaceState { OnPace, Ahead, Behind, Complete }

/**
 * Everything the Progress card renders, derived purely from the plan, the
 * title's current progress and today's date so it is unit-testable without
 * a clock.
 */
data class MarathonStatus(
    val remaining: Int,
    /** Whole days still needed at the current pace, counting today. */
    val daysLeft: Int,
    /** Estimated finish date; today when already complete. */
    val finishDate: LocalDate,
    /** Episodes to watch today to stay on pace (capped at [remaining]). */
    val targetToday: Int,
    /** Episodes watched since the marathon started. */
    val watchedSinceStart: Int,
    /**
     * Signed episode delta against the pace line: positive = ahead,
     * negative = behind. The pace line expects [MarathonPlan.pacePerDay]
     * episodes per elapsed day including today, so on day one watching
     * nothing yet is exactly on pace (today is not over).
     */
    val paceDelta: Int,
    val state: MarathonPaceState,
    /** Fraction of the marathon's own span already watched, 0f..1f. */
    val fraction: Float
)

object MarathonMode {

    fun status(plan: MarathonPlan, item: MediaItem, today: LocalDate): MarathonStatus {
        // Hunt10 M3: unknown total (0) is not Complete. Use the raw
        // known total; totalEpisodes coerces unknown seasons to 1.
        val knownTotal = if (item.seasons.isNotEmpty()) {
            item.seasons.sumOf { it.totalEp.coerceAtLeast(0) }
        } else item.totalEp.coerceAtLeast(0)
        val pace0 = plan.pacePerDay.coerceIn(MarathonPlan.MIN_PACE, MarathonPlan.MAX_PACE)
        if (knownTotal <= 0) {
            return MarathonStatus(
                remaining = 0,
                daysLeft = 0,
                finishDate = today,
                targetToday = pace0,
                watchedSinceStart = (item.watchedEpisodes - plan.startWatched)
                    .coerceAtLeast(0),
                paceDelta = 0,
                state = MarathonPaceState.OnPace,
                fraction = 0f
            )
        }
        val total = knownTotal
        val watched = item.watchedEpisodes.coerceIn(0, total)
        val remaining = (total - watched).coerceAtLeast(0)
        val pace = plan.pacePerDay.coerceIn(MarathonPlan.MIN_PACE, MarathonPlan.MAX_PACE)
        val span = (total - plan.startWatched).coerceAtLeast(0)
        val watchedSinceStart = (watched - plan.startWatched).coerceAtLeast(0)
        if (remaining == 0) {
            return MarathonStatus(
                remaining = 0,
                daysLeft = 0,
                finishDate = today,
                targetToday = 0,
                watchedSinceStart = watchedSinceStart,
                paceDelta = 0,
                state = MarathonPaceState.Complete,
                fraction = 1f
            )
        }
        val daysLeft = ceil(remaining.toDouble() / pace).toInt().coerceAtLeast(1)
        // Today counts as the first of those days: finishing 3 episodes at
        // 3/day finishes today, not tomorrow.
        val finishDate = today.plusDays((daysLeft - 1).toLong())
        val startedOn = runCatching { LocalDate.parse(plan.startedOn) }.getOrNull() ?: today
        // Pace anchor: expected grows from the anchor's expected
        // count at the CURRENT pace only since the anchor date.
        val anchorOn = runCatching { LocalDate.parse(plan.paceAnchorOn) }
            .getOrNull()?.takeIf { !it.isBefore(startedOn) } ?: startedOn
        val anchorExpected = if (anchorOn == startedOn) 0
            else plan.paceAnchorExpected.coerceAtLeast(0)
        val elapsedDays = ChronoUnit.DAYS.between(anchorOn, today).coerceAtLeast(0)
        val expectedByNow = (anchorExpected + elapsedDays * pace)
            .coerceAtMost(span.toLong()).toInt()
        val paceDelta = watchedSinceStart - expectedByNow
        val state = when {
            paceDelta > 0 -> MarathonPaceState.Ahead
            paceDelta < 0 -> MarathonPaceState.Behind
            else -> MarathonPaceState.OnPace
        }
        return MarathonStatus(
            remaining = remaining,
            daysLeft = daysLeft,
            finishDate = finishDate,
            // To be back on the pace line by tonight: today's pace plus
            // any deficit (a negative paceDelta raises the target; being
            // ahead lowers it, to zero once covered).
            targetToday = (pace - paceDelta).coerceIn(0, remaining),
            watchedSinceStart = watchedSinceStart,
            paceDelta = paceDelta,
            state = state,
            // Span 0 with episodes remaining (total shrank below the
            // start snapshot) is not a full bar.
            fraction = if (span <= 0) 0f
            else (watchedSinceStart.toFloat() / span).coerceIn(0f, 1f)
        )
    }

    /**
     * Watchable series with something left, most-progressed first.
     * ComingSoon (unaired), Completed, Dropped and PlanToWatch
     * titles are not marathon candidates (hunt10 M3).
     */
    fun candidates(items: List<MediaItem>): List<MediaItem> =
        items.filter {
            it.type == MediaType.Series &&
                (it.status == WatchStatus.Watching ||
                    it.status == WatchStatus.OnHold) &&
                it.watchedEpisodes < it.totalEpisodes
        }.sortedWith(
            compareByDescending<MediaItem> { it.fraction }
                .thenBy { it.title.lowercase(java.util.Locale.ROOT) }
        )
}
