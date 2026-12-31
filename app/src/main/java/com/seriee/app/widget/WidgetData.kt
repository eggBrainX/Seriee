package com.seriee.app.widget

import com.seriee.app.data.AiringRules
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.InsightsCalculator
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Pure view-data rules for the home-screen widgets.
 *
 * Mirrors the repo's "Rules" style (see AiringRules / WatchHistoryRules):
 * everything is derived from the persisted [MediaItem] list and the
 * [WatchEvent] history, with `now` and `zone` injected so the logic is
 * JVM-testable. No Android types beyond the data models. The one exception
 * is the streak: it is passed in as the persisted value
 * (SerieeRepository.loadStreakDays), because history is capped and can be
 * cleared while the streak must survive both.
 */
object WidgetData {

    // ------------------------------------------------------------------
    // 1. Airing today
    // ------------------------------------------------------------------

    /** One row of the Airing Today widget. */
    data class AiringRow(
        val item: MediaItem,
        val season: Int,
        val episode: Int,
        val airAt: Long,
    )

    /**
     * Episodes airing today: active items whose [MediaItem.nextAirAt]
     * falls on the current local day. Completed/dropped/planned titles
     * and episodes already watched never surface (issue #288). Sorted
     * by air time so the next one up comes first.
     */
    fun airingToday(items: List<MediaItem>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<AiringRow> {
        val today = dateOf(now, zone)
        return items.mapNotNull { item ->
            if (item.status != WatchStatus.Watching &&
                item.status != WatchStatus.OnHold &&
                item.status != WatchStatus.ComingSoon
            ) return@mapNotNull null
            // Next-air, weekly projection, schedule override and exact
            // release/premiere all count (hunt10 M7), like Calendar/ICS.
            val candidates = listOfNotNull(
                item.nextAirAt,
                com.seriee.app.data.OngoingSeasonRules.projectedNextAir(item, now, zone),
                com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item),
            ).filter { dateOf(it, zone) == today }
            val airAt = candidates.minOrNull() ?: return@mapNotNull null
            // Already watched this episode: not "airing today" anymore.
            val nextEp = item.nextEpisode
            if (nextEp != null) {
                val seasonNo = item.nextEpisodeSeason ?: item.season
                val watchedInSeason = item.effectiveSeasons
                    .firstOrNull { it.number == seasonNo }?.currentEp ?: item.currentEp
                if (watchedInSeason >= nextEp) return@mapNotNull null
            }
            AiringRow(
                item = item,
                season = item.nextEpisodeSeason ?: item.season,
                episode = item.nextEpisode ?: (item.watchedEpisodes + 1),
                airAt = airAt,
            )
        }.sortedBy { it.airAt }
    }

    // ------------------------------------------------------------------
    // Tonight
    // ------------------------------------------------------------------

    /** One row of the Tonight widget. */
    data class TonightRow(
        val item: MediaItem,
        val season: Int,
        val episode: Int,
        val airAt: Long,
        /** True once the episode's air time has passed: watchable now. */
        val aired: Boolean,
        /**
         * True when the row may offer the one-tap +1: the episode has
         * aired and progress can still advance. Upcoming episodes never
         * offer it — there is nothing to mark watched yet.
         */
        val canMarkWatched: Boolean,
    )

    /**
     * Tonight's unwatched episodes: the [airingToday] set plus episodes
     * that aired today but whose next airing has already rolled over to
     * a future episode (see [airedEpisodeOf]), ordered for an evening
     * watch session — already-aired episodes first (oldest first, they
     * have waited longest), then upcoming ones by air time. Watching
     * and OnHold titles offer the one-tap +1 (OnHold resumes), matching
     * the shared widget increment receiver.
     */
    fun tonight(items: List<MediaItem>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<TonightRow> {
        val fromSchedule = airingToday(items, now, zone).map { row ->
            val aired = row.airAt <= now
            TonightRow(
                item = row.item,
                season = row.season,
                episode = row.episode,
                airAt = row.airAt,
                aired = aired,
                canMarkWatched = aired && canOfferIncrement(row.item),
            )
        }
        val scheduledIds = fromSchedule.mapTo(HashSet()) { it.item.id }
        val today = dateOf(now, zone)
        val refreshed = items
            .filter { it.id !in scheduledIds }
            .filter {
                it.status == WatchStatus.Watching ||
                    it.status == WatchStatus.OnHold ||
                    it.status == WatchStatus.ComingSoon
            }
            .mapNotNull { item -> airedEpisodeOf(item, now)?.let { item to it } }
            .filter { (_, aired) -> dateOf(aired.airAt, zone) == today }
            .filter { (item, aired) ->
                val watchedInSeason = item.effectiveSeasons
                    .firstOrNull { it.number == aired.season }?.currentEp ?: item.currentEp
                watchedInSeason < aired.episode
            }
            .map { (item, aired) ->
                TonightRow(
                    item = item,
                    season = aired.season,
                    episode = aired.episode,
                    airAt = aired.airAt,
                    aired = true,
                    canMarkWatched = canOfferIncrement(item),
                )
            }
        return (fromSchedule + refreshed)
            .sortedWith(compareBy({ !it.aired }, { it.airAt }))
    }

    /** The shared widget +1 advances Watching titles and resumes OnHold ones. */
    private fun canOfferIncrement(item: MediaItem): Boolean =
        (item.status == WatchStatus.Watching || item.status == WatchStatus.OnHold) &&
            EpisodeProgressRules.canIncrement(item)

    // ------------------------------------------------------------------
    // 2. Countdown
    // ------------------------------------------------------------------

    data class Countdown(
        val item: MediaItem,
        val targetAt: Long,
        /** Whole 24h periods remaining (0 = later today). */
        val daysLeft: Long,
        /** Whole hours remaining after [daysLeft] whole days (0..23). */
        val hoursLeft: Long = 0,
        /** True when this is the title the user pinned in the picker. */
        val pinned: Boolean = false,
    )

    /** The earlier future release/air date of [item], or null when none. */
    private fun countdownTarget(item: MediaItem, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        // Month-year/TBA Coming Soon titles have no instant to count
        // down to; only exact schedules (or a real next-episode
        // airtime on an ongoing title) qualify.
        if (item.status == com.seriee.app.data.WatchStatus.ComingSoon &&
            com.seriee.app.data.ReleaseSchedules.of(item).precision !=
            com.seriee.app.data.SchedulePrecision.Exact
        ) {
            return null
        }
        // Active-season projected next air (weekly chain survives a
        // missed episode), falling back to a future premiere date.
        return com.seriee.app.data.OngoingSeasonRules
            .projectedNextAir(item, now, zone)
            ?: com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item)
                ?.takeIf { it > now }
    }

    private fun countdownOf(item: MediaItem, target: Long, now: Long, zone: ZoneId, pinned: Boolean): Countdown {
        // Decompose the actual elapsed span: mixing calendar-date diffs
        // with 24h-period remainders clamped hours to 0 whenever the
        // target's time-of-day was earlier than now's (e.g. 23:00 -> 01:00).
        val span = java.time.Duration.ofMillis((target - now).coerceAtLeast(0L))
        val days = span.toDays()
        // toHoursPart is API 31+; derive from total hours instead.
        val hours = span.toHours() - days * 24
        return Countdown(item, target, days, hours, pinned)
    }

    /**
     * The countdown the widget shows. When [pinnedId] names a title that
     * still exists with a future release/air date, that title wins whatever
     * its status — pinning is the user saying "this is the one I am waiting
     * for" (a Plan to Watch film counts). A deleted or already-released pin
     * falls back to the soonest upcoming release: an [AiringRules.isComingSoon]
     * item (or one filed under [WatchStatus.ComingSoon]) with a future
     * [MediaItem.releaseDate] or [MediaItem.nextAirAt], earlier date first.
     */
    fun countdown(
        items: List<MediaItem>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        pinnedId: String? = null,
    ): Countdown? {
        if (pinnedId != null) {
            val pinned = items.firstOrNull { it.id == pinnedId }
            // Same exclusion as the picker: a pin since completed/dropped
            // falls back to the automatic pick instead of counting down a
            // finished title (its stored nextAirAt can outlive the status).
            val target = pinned?.takeIf {
                it.status != WatchStatus.Completed && it.status != WatchStatus.Dropped
            }?.let { countdownTarget(it, now, zone) }
            if (pinned != null && target != null) return countdownOf(pinned, target, now, zone, pinned = true)
        }
        return items.asSequence()
            .filter {
                it.status != WatchStatus.Completed && it.status != WatchStatus.Dropped &&
                    (AiringRules.isComingSoon(it) || it.status == WatchStatus.ComingSoon || AiringRules.isOngoing(it))
            }
            .mapNotNull { item -> countdownTarget(item, now, zone)?.let { item to it } }
            .minByOrNull { it.second }
            ?.let { (item, target) -> countdownOf(item, target, now, zone, pinned = false) }
    }

    /**
     * Titles the in-app picker offers to pin: anything not finished/dropped
     * with a future release/air date, soonest first. Wider than the automatic
     * pick on purpose — a Watching title's next season and a Plan to Watch
     * film are both things people count down to.
     */
    fun countdownCandidates(items: List<MediaItem>, now: Long): List<Countdown> =
        items.asSequence()
            .filter { it.status != WatchStatus.Completed && it.status != WatchStatus.Dropped }
            .mapNotNull { item -> countdownTarget(item, now)?.let { item to it } }
            .sortedBy { it.second }
            .map { (item, target) -> countdownOf(item, target, now, ZoneId.systemDefault(), pinned = false) }
            .toList()

    // ------------------------------------------------------------------
    // 3. Weekly stats
    // ------------------------------------------------------------------

    data class WeeklyStats(
        val totalEpisodes: Int,
        val estimatedMinutes: Int,
        /** The persisted streak, exactly as the app shows it. Never derived
         *  from history: history is capped (500 events / 365 days) and can be
         *  cleared without touching the streak. */
        val streakDays: Int,
        /** Episode counts for the current week, index 0 = Monday .. 6 = Sunday. */
        val dailyCounts: List<Int>,
    )

    fun weeklyStats(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        now: Long,
        streakDays: Int,
        zone: ZoneId = ZoneId.systemDefault(),
        firstDay: DayOfWeek = java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek,
    ): WeeklyStats {
        val byId = items.associateBy { it.id }
        val counts = episodesThisWeek(history, now, zone, firstDay)
        val minutes = history
            .filter { it.watchedAt in weekRange(now, zone, firstDay) && it.watchedAt <= now }
            .sumOf { event ->
                // Movies use the movie default, not 24 min; corrupt
                // counts drop; Long math saturates (hunt10 M7).
                val duration = byId[event.itemId]?.episodeDurationMin?.takeIf { it > 0 }
                    ?: if (event.type == MediaType.Movie) {
                        InsightsCalculator.MINUTES_PER_MOVIE
                    } else InsightsCalculator.MINUTES_PER_EPISODE
                (event.count.takeIf { it > 0 } ?: 0).toLong() * duration
            }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return WeeklyStats(
            totalEpisodes = counts.sumOf { it.toLong() }
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            estimatedMinutes = minutes,
            streakDays = streakDays,
            dailyCounts = counts,
        )
    }

    /** Episodes logged per weekday (Mon..Sun) of the week containing [now]. */
    fun episodesThisWeek(
        history: List<WatchEvent>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        firstDay: DayOfWeek = java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek,
    ): List<Int> {
        val today = dateOf(now, zone)
        val monday = today.minusDays(((today.dayOfWeek.value - firstDay.value + 7) % 7).toLong())
        val counts = MutableList(7) { 0L }
        history.forEach { event ->
            // Episodes only, never future days, corrupt counts drop.
            if (event.type != MediaType.Series) return@forEach
            if (event.watchedAt !in 1..now) return@forEach
            val day = dateOf(event.watchedAt, zone)
            val index = ChronoUnit.DAYS.between(monday, day).toInt()
            if (index in 0..6) {
                counts[index] += (event.count.takeIf { it > 0 } ?: 0).toLong()
            }
        }
        return counts.map { it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() }
    }

    /** Total episodes logged in the current week (Mon..Sun). */
    fun episodesThisWeekTotal(
        history: List<WatchEvent>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Int = episodesThisWeek(history, now, zone)
        .sumOf { it.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    // ------------------------------------------------------------------
    // 4. Random pick
    // ------------------------------------------------------------------

    /**
     * A random Plan to Watch title, or null when the plan list is empty.
     * [excludeId], when set, removes that title so a re-roll can pick a
     * *different* one when possible; [random] is used once (no re-seeding).
     */
    fun randomPick(items: List<MediaItem>, random: Random = Random.Default, excludeId: String? = null): MediaItem? =
        items.filter { it.status == WatchStatus.PlanToWatch && it.id != excludeId }.randomOrNull(random)

    fun planToWatch(items: List<MediaItem>): List<MediaItem> =
        items.filter { it.status == WatchStatus.PlanToWatch }

    // ------------------------------------------------------------------
    // 5. Continue watching
    // ------------------------------------------------------------------

    /**
     * The most recently active Watching title: candidates must have some
     * progress (watched episodes or a history event) and are ranked by the
     * later of [MediaItem.updatedAt] and their latest history event.
     */
    fun continueWatching(items: List<MediaItem>, history: List<WatchEvent>): MediaItem? {
        val lastEventAt = history
            .groupBy { it.itemId }
            .mapValues { (_, events) -> events.maxOf { it.watchedAt } }
        return items
            .filter { it.status == WatchStatus.Watching }
            .filter { it.watchedEpisodes > 0 || lastEventAt.containsKey(it.id) }
            .maxByOrNull { maxOf(it.updatedAt, lastEventAt[it.id] ?: Long.MIN_VALUE) }
    }

    /**
     * The (season, episode) Continue Watching should point at next.
     * At a season boundary (current season finished, a later season
     * exists) that is the next season's next episode, not the finished
     * season's last episode replayed (issue #290).
     */
    fun nextEpisodeLabel(item: MediaItem): Pair<Int, Int> {
        val seasons = item.effectiveSeasons.sortedBy { it.number }
        val current = seasons.firstOrNull { it.number == item.season } ?: seasons.lastOrNull()
            ?: return item.season to (item.currentEp + 1).coerceAtMost(item.totalEp.coerceAtLeast(1))
        if (current.totalEp > 0 && current.currentEp >= current.totalEp) {
            val next = seasons.firstOrNull { it.number > current.number }
            if (next != null) {
                return next.number to (next.currentEp + 1)
                    .coerceAtMost(next.totalEp.coerceAtLeast(1))
            }
        }
        return current.number to (current.currentEp + 1)
            .coerceAtMost(current.totalEp.coerceAtLeast(1))
    }

    /** Epoch millis of the latest history event for [itemId], if any. */
    fun lastWatchedAt(history: List<WatchEvent>, itemId: String): Long? =
        history.filter { it.itemId == itemId }.maxOfOrNull { it.watchedAt }

    // ------------------------------------------------------------------
    // 7. Catch-up
    // ------------------------------------------------------------------

    /**
     * Watching titles with an episode that **aired within the last 7 days**
     * and is still unwatched, and the title can still advance via +1.
     * Most recent first.
     *
     * The aired episode is the *previously aired* one, not the next scheduled
     * one: [MediaItem.nextAirAt] is the **smallest future** airtime, so after
     * an airing it points at the following episode (or is null). We use
     * [MediaItem.lastAiredAt]/[MediaItem.lastAiredEpisode], reconstructed when
     * airing data refreshes, and fall back to a stale stored `nextAirAt`
     * (already in the past) for items not yet re-fetched. A *future*
     * `nextAirAt` is never treated as evidence an episode already aired.
     */
    fun catchUp(items: List<MediaItem>, now: Long): List<MediaItem> {
        val weekAgo = now - 7L * 86_400_000L
        return items
            .filter { it.status == WatchStatus.Watching }
            .mapNotNull { item -> airedEpisodeOf(item, now)?.let { item to it } }
            .filter { (_, aired) -> aired.airAt in weekAgo..now }
            .filter { (item, aired) ->
                if (!EpisodeProgressRules.canIncrement(item)) return@filter false
                val season = item.effectiveSeasons.firstOrNull { it.number == aired.season }
                val watchedInSeason = season?.currentEp ?: item.currentEp
                watchedInSeason < aired.episode
            }
            .sortedByDescending { it.second.airAt }
            .map { it.first }
    }

    /** One already-aired episode: which season/number, and when it aired. */
    data class AiredEpisode(val season: Int, val episode: Int, val airAt: Long)

    /**
     * The most recently aired episode for [item], or null when none is known.
     * Prefers reconstructed [MediaItem.lastAiredAt]; otherwise a legacy
     * stale `nextAirAt`/`nextEpisode` pair that is already in the past.
     */
    fun airedEpisodeOf(item: MediaItem, now: Long): AiredEpisode? {
        val lastAiredAt = item.lastAiredAt
        val lastAiredEpisode = item.lastAiredEpisode
        if (lastAiredEpisode != null && lastAiredAt != null && lastAiredAt <= now) {
            return AiredEpisode(item.lastAiredEpisodeSeason ?: item.season, lastAiredEpisode, lastAiredAt)
        }
        val nextAirAt = item.nextAirAt
        val nextEpisode = item.nextEpisode
        if (nextEpisode != null && nextAirAt != null && nextAirAt < now) {
            return AiredEpisode(item.nextEpisodeSeason ?: item.season, nextEpisode, nextAirAt)
        }
        return null
    }

    // ------------------------------------------------------------------
    // 8. Mini calendar
    // ------------------------------------------------------------------

    data class CalendarMonth(
        val year: Int,
        val month: Int,
        val daysInMonth: Int,
        /** Column of the 1st in a Monday-first grid (0 = Monday .. 6 = Sunday). */
        val startOffset: Int,
        /** Day-of-month of today, or -1 when [now] is in another month. */
        val todayDay: Int,
        /** Days of this month with a known next airing. */
        val airingDays: Set<Int>,
    )

    /**
     * The month containing [now]. Only [MediaItem.nextAirAt] dates are known,
     * so [CalendarMonth.airingDays] reflects each title's next airing only.
     */
    fun calendarMonth(
        items: List<MediaItem>, now: Long, zone: ZoneId = ZoneId.systemDefault(),
        firstDay: DayOfWeek = java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek,
    ): CalendarMonth {
        val today = dateOf(now, zone)
        val first = today.withDayOfMonth(1)
        val airingDays = items
            .filter {
                it.status != WatchStatus.Completed && it.status != WatchStatus.Dropped &&
                    !it.notificationsMuted
            }
            .flatMap {
                listOfNotNull(
                    it.nextAirAt,
                    com.seriee.app.data.OngoingSeasonRules.projectedNextAir(it, now, zone),
                    com.seriee.app.data.ReleaseSchedules.exactReleaseDate(it),
                )
            }
            .map { dateOf(it, zone) }
            .filter { it.year == today.year && it.monthValue == today.monthValue }
            .map { it.dayOfMonth }
            .toSet()
        return CalendarMonth(
            year = today.year,
            month = today.monthValue,
            daysInMonth = today.lengthOfMonth(),
            startOffset = (first.dayOfWeek.value - firstDay.value + 7) % 7,
            todayDay = today.dayOfMonth,
            airingDays = airingDays,
        )
    }

    // ------------------------------------------------------------------
    // 9. Backlog
    // ------------------------------------------------------------------

    data class Backlog(
        val titles: Int,
        val unwatchedEpisodes: Int,
        val estimatedMinutes: Int,
        /** estimatedMinutes expressed in whole hours, rounded. */
        val estimatedHours: Int,
        /** Evenings of watching at ~8 hours each, rounded. */
        val evenings: Int,
    )

    /** Plan to Watch totals: titles, episodes left, and the time they represent. */
    fun backlog(items: List<MediaItem>): Backlog {
        val plan = planToWatch(items)
        var episodes = 0L
        var minutes = 0L
        plan.forEach { item ->
            val left = (item.totalEpisodes - item.watchedEpisodes).coerceAtLeast(0)
            episodes += left
            val duration = item.episodeDurationMin.takeIf { it > 0 }
                ?: InsightsCalculator.MINUTES_PER_EPISODE
            minutes += left.toLong() * duration
        }
        val cappedMinutes = minutes.coerceAtMost(Int.MAX_VALUE.toLong())
        val hours = (cappedMinutes / 60.0).roundToInt()
        return Backlog(
            titles = plan.size,
            unwatchedEpisodes = episodes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            estimatedMinutes = cappedMinutes.toInt(),
            estimatedHours = hours,
            evenings = (cappedMinutes / 60.0 / 8.0).roundToInt(),
        )
    }

    // ------------------------------------------------------------------
    // 10. Weekly goal
    // ------------------------------------------------------------------

    data class GoalProgress(
        val done: Int,
        val goal: Int,
        /** 0..100, capped. */
        val percent: Int,
        val remaining: Int,
    )

    fun goalProgress(
        history: List<WatchEvent>,
        goal: Int,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): GoalProgress {
        val done = episodesThisWeekTotal(history, now, zone)
        val safeGoal = goal.coerceAtLeast(1)
        return GoalProgress(
            done = done,
            goal = safeGoal,
            percent = (done.toLong() * 100 / safeGoal).toInt().coerceIn(0, 100),
            remaining = (safeGoal - done).coerceAtLeast(0),
        )
    }

    // ------------------------------------------------------------------
    // 11. On this day
    // ------------------------------------------------------------------

    data class OnThisDay(
        val event: WatchEvent,
        /** The library item, when it still exists (the event keeps a title snapshot). */
        val item: MediaItem?,
        /** Whole years between the event and today; 0 for the first-watch fallback. */
        val yearsAgo: Int,
        /** True when this is the "first logged watch" fallback, not an anniversary. */
        val isFirstWatch: Boolean,
    )

    /**
     * A watch event from a previous year on today's month/day — the oldest
     * year wins, and events whose title still exists in the library are
     * preferred. Falls back to the oldest event in history; null when the
     * history is empty.
     */
    fun onThisDay(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): OnThisDay? {
        if (history.isEmpty()) return null
        val byId = items.associateBy { it.id }
        val today = dateOf(now, zone)
        val anniversaries = history.filter { event ->
            if (!byId.containsKey(event.itemId)) return@filter false
            if (event.watchedAt > now) return@filter false
            val day = dateOf(event.watchedAt, zone)
            if (day.year >= today.year) return@filter false
            val sameDay = day.monthValue == today.monthValue && day.dayOfMonth == today.dayOfMonth
            // A Feb 29 watch is observed on Feb 28 in non-leap years
            // instead of only surfacing every four years (issue #290).
            val leapObserved = day.monthValue == 2 && day.dayOfMonth == 29 &&
                today.monthValue == 2 && today.dayOfMonth == 28 && !today.isLeapYear
            sameDay || leapObserved
        }
        if (anniversaries.isNotEmpty()) {
            val best = anniversaries.sortedWith(
                compareByDescending<WatchEvent> { byId.containsKey(it.itemId) }
                    .thenBy { it.watchedAt }
            ).first()
            return OnThisDay(
                event = best,
                item = byId[best.itemId],
                yearsAgo = today.year - dateOf(best.watchedAt, zone).year,
                isFirstWatch = false,
            )
        }
        val first = history.filter { it.watchedAt <= now && byId.containsKey(it.itemId) }
            .minByOrNull { it.watchedAt } ?: return null
        return OnThisDay(first, byId[first.itemId], yearsAgo = 0, isFirstWatch = true)
    }

    // ------------------------------------------------------------------
    // 12. Poster wall
    // ------------------------------------------------------------------

    /** Up to [limit] distinct, still-existing titles in latest-watch order. */
    fun posterWall(items: List<MediaItem>, history: List<WatchEvent>, limit: Int = 5): List<MediaItem> {
        val byId = items.associateBy { it.id }
        val seen = HashSet<String>()
        val result = ArrayList<MediaItem>(limit)
        history.sortedByDescending { it.watchedAt }.forEach { event ->
            if (result.size >= limit) return result
            if (!seen.add(event.itemId)) return@forEach
            byId[event.itemId]?.let { result.add(it) }
        }
        return result
    }

    // ------------------------------------------------------------------
    // 13. App lock
    // ------------------------------------------------------------------

    /**
     * The library items a widget may render. Widgets live on the home
     * screen, outside the app lock, so while the lock is enabled they are
     * handed an empty library: no titles, no posters and no per-item
     * progress can leak, and every widget falls back to its neutral empty
     * state. With the lock off the list passes through untouched.
     */
    fun visibleItems(items: List<MediaItem>, appLockEnabled: Boolean): List<MediaItem> =
        if (appLockEnabled) emptyList() else items

    /**
     * History twin of [visibleItems]. Watch events carry title snapshots,
     * and every aggregate (weekly stats, streak, goal progress) is derived
     * from this list, so emptying it keeps locked widgets at zero instead
     * of leaking real counts.
     */
    fun visibleHistory(history: List<WatchEvent>, appLockEnabled: Boolean): List<WatchEvent> =
        if (appLockEnabled) emptyList() else history

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Progress fraction (0f..1f) of the item's current season, for progress bars. */
    fun seasonFraction(item: MediaItem): Float {
        if (item.type == MediaType.Movie) return if (item.currentEp > 0) 1f else 0f
        val season = item.effectiveSeasons.firstOrNull { it.number == item.season }
            ?: item.effectiveSeasons.lastOrNull()
            ?: return item.fraction
        if (season.totalEp <= 0) return 0f
        return (season.currentEp.toFloat() / season.totalEp).coerceIn(0f, 1f)
    }

    private fun dateOf(epochMillis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

    /** [start of Monday, start of next Monday) in epoch millis for the week containing [now]. */
    private fun weekRange(now: Long, zone: ZoneId, firstDay: DayOfWeek): LongRange {
        val today = dateOf(now, zone)
        val monday = today.minusDays(((today.dayOfWeek.value - firstDay.value + 7) % 7).toLong())
        val start = monday.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = monday.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
        return start until end
    }
}
