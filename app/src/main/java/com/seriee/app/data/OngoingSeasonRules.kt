package com.seriee.app.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Per-season ongoing rules: which season is airing, how many of its
 * episodes have actually aired (progressive reveal), the weekly
 * schedule, and when a reminder should fire. Pure and clock-injected
 * so the schedule/aired math is unit-testable without a device.
 *
 * Aired knowledge comes from the source fields already stored on the
 * item ([MediaItem.lastAiredEpisode], [MediaItem.nextEpisode],
 * [MediaItem.nextAirAt]); when the source knows nothing, every episode
 * counts as aired so manual titles behave exactly as before.
 */
object OngoingSeasonRules {

    const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
    const val HIATUS_GAP_MS = 14L * 24 * 60 * 60 * 1000
    const val NEWLY_AIRED_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

    /** Season currently airing: next-episode season, else last-aired, else first unfinished. */
    fun activeSeason(item: MediaItem): Season? {
        val seasons = item.effectiveSeasons
        if (seasons.isEmpty()) return null
        item.nextEpisodeSeason?.let { n -> seasons.firstOrNull { it.number == n }?.let { return it } }
        item.lastAiredEpisodeSeason?.let { n -> seasons.firstOrNull { it.number == n }?.let { return it } }
        return seasons.firstOrNull { it.currentEp < it.totalEp.coerceAtLeast(1) } ?: seasons.last()
    }

    /** Season reminders follow: explicit choice, else the active season. */
    fun reminderSeason(item: MediaItem): Season? =
        item.reminderSeason?.let { n -> item.effectiveSeasons.firstOrNull { it.number == n } }
            ?: activeSeason(item)

    /**
     * Episodes of [season] that have aired by [now]. Seasons before the
     * airing season are fully aired; seasons after it have none. Inside
     * the airing season the count is nextEpisode-1 once its air time is
     * still ahead, or nextEpisode once that time has passed (the stored
     * "next" just aired and no refresh has run yet — boot/catch-up).
     */
    fun airedCount(item: MediaItem, season: Season, now: Long): Int {
        val total = season.totalEp.coerceAtLeast(0)
        if (!item.airing && item.nextAirAt == null && item.lastAiredEpisode == null) return total
        val airingSeasonNo = item.nextEpisodeSeason ?: item.lastAiredEpisodeSeason
            ?: activeSeason(item)?.number ?: return total
        // A next-episode season that does not exist locally (stale
        // source data / season rows deleted) must not mark every
        // earlier season fully aired (hunt9 #17).
        if (item.effectiveSeasons.none { it.number == airingSeasonNo }) return total
        return when {
            season.number < airingSeasonNo -> total
            season.number > airingSeasonNo -> 0
            else -> {
                val next = item.nextEpisode
                val aired = when {
                    next != null && item.nextAirAt != null ->
                        if (item.nextAirAt <= now) next else next - 1
                    item.lastAiredEpisode != null &&
                        (item.lastAiredEpisodeSeason == null || item.lastAiredEpisodeSeason == season.number) ->
                        item.lastAiredEpisode
                    next != null -> next - 1
                    else -> total
                }
                aired.coerceIn(0, total)
            }
        }
    }

    fun isEpisodeAired(item: MediaItem, season: Season, episode: Int, now: Long): Boolean =
        episode in 1..airedCount(item, season, now)

    /** Unwatched episodes that have already aired in [season] (catch-up backlog). */
    fun catchUpCount(item: MediaItem, season: Season, now: Long): Int =
        (airedCount(item, season, now) - season.currentEp).coerceAtLeast(0)

    fun isFinale(item: MediaItem, season: Season): Boolean =
        item.nextEpisodeSeason == season.number &&
            item.nextEpisode != null && item.nextEpisode >= season.totalEp.coerceAtLeast(1)

    /** Gap between last aired and next air exceeds two weeks: hiatus. */
    fun isHiatus(item: MediaItem, now: Long): Boolean {
        val next = item.nextAirAt ?: return false
        val last = item.lastAiredAt ?: return next - now > HIATUS_GAP_MS
        return next - last > HIATUS_GAP_MS
    }

    /** Aired within the last week and not yet watched: "newly aired". */
    fun isNewlyAired(item: MediaItem, now: Long): Boolean {
        val season = activeSeason(item) ?: return false
        val aired = airedCount(item, season, now)
        if (aired <= season.currentEp) return false
        val at = item.lastAiredAt ?: item.nextAirAt?.takeIf { it <= now } ?: return false
        return now - at in 0..NEWLY_AIRED_WINDOW_MS
    }

    data class WeeklySchedule(val dayOfWeek: DayOfWeek, val time: LocalTime, val manual: Boolean)

    /** Detected weekly slot from the next/last air time, manual override wins. */
    fun weeklySchedule(item: MediaItem, zone: ZoneId): WeeklySchedule? {
        val overrideDay = item.scheduleOverrideDay
        val overrideMinute = item.scheduleOverrideMinute
        if (overrideDay != null && overrideMinute != null) {
            // Coerce the whole minute-of-day: a negative or over-range
            // override from import/backup crashed LocalTime.of /
            // withMinute (hour was coerced, minute was not).
            val minuteOfDay = overrideMinute.coerceIn(0, 1439)
            return WeeklySchedule(
                DayOfWeek.of(overrideDay.coerceIn(1, 7)),
                LocalTime.of(minuteOfDay / 60, minuteOfDay % 60),

                manual = true,
            )
        }
        val at = item.nextAirAt ?: item.lastAiredAt ?: return null
        val dt = Instant.ofEpochMilli(at).atZone(zone)
        return WeeklySchedule(dt.dayOfWeek, dt.toLocalTime().withSecond(0).withNano(0), manual = false)
    }

    /**
     * Next air instant at/after [now]: the stored nextAirAt when it is
     * still ahead; otherwise projected weekly (+7d steps, or the manual
     * slot) so a missed episode / reboot never breaks the chain while
     * unaired episodes remain in the reminder season.
     */
    fun projectedNextAir(item: MediaItem, now: Long, zone: ZoneId): Long? {
        val season = reminderSeason(item) ?: return null
        val aired = airedCount(item, season, now)
        // Hunt9 #4: never project phantom weekly episodes. When the
        // season is finished (aired >= known total) the only real
        // future instant is a source-reported nextAirAt — even when
        // following the next season, whose premiere date is unknown
        // until the source reports it. An unknown total (0) likewise
        // cannot justify projecting past a stale airtime forever.
        if (season.totalEp > 0 && aired >= season.totalEp) {
            return item.nextAirAt?.takeIf { it > now }
        }
        if (season.totalEp <= 0 && item.nextAirAt == null) {
            // Unknown total and no source airtime: only a future
            // exact release date (handled by reminderTarget's
            // fallback) is real; a past lastAiredAt is not a chain.
            return null
        }
        item.nextAirAt?.takeIf { it > now }?.let { stored ->
            return applyOverride(item, stored, zone)
        }
        val base = item.nextAirAt ?: item.lastAiredAt
            ?: ReleaseSchedules.exactReleaseDate(item) ?: return null
        var next = applyOverride(item, base, zone)
        var guard = 0
        // Calendar weeks, not absolute 168h: across DST the local slot
        // (weekday + wall time) must stay put (hunt10 M10).
        while (next <= now && guard++ < 260) {
            next = Instant.ofEpochMilli(next).atZone(zone).plusWeeks(1)
                .toInstant().toEpochMilli()
        }
        return next.takeIf { it > now }
    }

    private fun applyOverride(item: MediaItem, at: Long, zone: ZoneId): Long {
        val day = item.scheduleOverrideDay ?: return at
        val minute = item.scheduleOverrideMinute ?: return at
        val dt = Instant.ofEpochMilli(at).atZone(zone)
        val targetDay = DayOfWeek.of(day.coerceIn(1, 7))
        // Nearest slot in the same week, not always forward: an
        // override day earlier in the week used to shift +6 days,
        // possibly past the real airing (hunt9 #17).
        var shift = (targetDay.value - dt.dayOfWeek.value + 7) % 7
        if (shift > 3) shift -= 7
        val minuteOfDay = minute.coerceIn(0, 1439)
        return dt.plusDays(shift.toLong())
            .withHour(minuteOfDay / 60).withMinute(minuteOfDay % 60)

            .withSecond(0).withNano(0).toInstant().toEpochMilli()
    }

    /** Reminder instant for an air time under the chosen timing. */
    fun reminderMoment(timing: ReminderTiming, airAt: Long, zone: ZoneId): Long = when (timing) {
        ReminderTiming.AtRelease -> airAt
        ReminderTiming.OneHourBefore -> airAt - 60L * 60 * 1000
        // Calendar day before at the same local time (DST-safe), not -24h.
        ReminderTiming.DayBefore -> Instant.ofEpochMilli(airAt).atZone(zone)
            .minusDays(1).toInstant().toEpochMilli()
        ReminderTiming.MorningOf -> {
            val morning = Instant.ofEpochMilli(airAt).atZone(zone)
                .toLocalDate().atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
            // Early-morning airing: 08:00 would be after the episode.
            // Clamp to one hour before air so it still precedes it.
            if (morning < airAt) morning else airAt - 60L * 60 * 1000
        }
    }

    /**
     * The alarm instant for [item]: projected next air of the reminder
     * season shifted by the timing choice. A shifted moment already
     * past (e.g. "day before" armed late) falls back to the air time
     * itself so the reminder still fires once.
     */
    fun reminderTarget(item: MediaItem, now: Long, zone: ZoneId): Long? {
        val air = projectedNextAir(item, now, zone)
            ?: ReleaseSchedules.exactReleaseDate(item)?.takeIf { it > now }
            ?: return null
        val moment = reminderMoment(item.reminderTiming, air, zone)
        return if (moment > now) moment else air.takeIf { it > now }
    }

    /** True when the stored next episode already aired unwatched (missed alarm/boot). */
    fun missedEpisode(item: MediaItem, now: Long): Boolean {
        val season = reminderSeason(item) ?: return false
        return catchUpCount(item, season, now) > 0 &&
            (item.nextAirAt?.let { it <= now } == true ||
                item.lastAiredAt?.let { now - it in 0..NEWLY_AIRED_WINDOW_MS } == true)
    }

    data class OngoingStats(val dayHPercent: Int, val weeklyStreak: Int, val sampled: Int)

    /**
     * Day-H watching share + consecutive-week streak from retained
     * history. Day-H is approximated against the weekly slot's weekday
     * (history stores no air dates); sampled=0 means no data, UI hides it.
     */
    fun stats(item: MediaItem, history: List<WatchEvent>, now: Long, zone: ZoneId): OngoingStats {
        val events = history.filter { it.itemId == item.id && it.count > 0 }
        if (events.isEmpty()) return OngoingStats(0, 0, 0)
        val slotDay = weeklySchedule(item, zone)?.dayOfWeek
        val dayH = if (slotDay == null) 0 else events.count {
            Instant.ofEpochMilli(it.watchedAt).atZone(zone).dayOfWeek == slotDay
        }
        val weeks = events.map {
            val d = Instant.ofEpochMilli(it.watchedAt).atZone(zone).toLocalDate()
            d.minusDays((d.dayOfWeek.value - 1).toLong()).toEpochDay() / 7
        }.toSet()
        val thisWeek = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            .let { it.minusDays((it.dayOfWeek.value - 1).toLong()).toEpochDay() / 7 }
        var streak = 0
        var cursor = if (thisWeek in weeks) thisWeek else thisWeek - 1
        while (cursor in weeks) { streak++; cursor-- }
        return OngoingStats(
            dayHPercent = if (slotDay == null) 0 else dayH * 100 / events.size,
            weeklyStreak = streak,
            sampled = events.size,
        )
    }
}
