package com.seriee.app.data

import androidx.annotation.StringRes
import com.seriee.app.R
import java.time.LocalDate
import java.time.ZoneId

/**
 * How precisely a title's release moment is known.
 *
 * [Exact] is the only precision that may carry a timestamp: calendar
 * entries, .ics events, reminders and countdowns are derived from it
 * alone. [MonthYear] knows a month but no day, and [Tba] knows at most
 * a year — neither stores a [MediaItem.releaseDate], so no surface can
 * invent a fake day (the 1st of the month, Jan 1st, …) for them.
 */
enum class SchedulePrecision(@StringRes val labelRes: Int) {
    Exact(R.string.schedule_precision_exact),
    MonthYear(R.string.schedule_precision_month_year),
    Tba(R.string.schedule_precision_tba);

    companion object {
        fun fromNameOrNull(name: String?): SchedulePrecision? =
            entries.firstOrNull { it.name == name }
    }
}

/**
 * One release schedule at one precision. Always pass through
 * [normalized] before storing: it enforces the no-fake-date invariant
 * (non-exact schedules carry no timestamp, month-year needs a real
 * month, TBA keeps at most a year).
 */
data class ReleaseSchedule(
    val precision: SchedulePrecision,
    val releaseDate: Long? = null,
    val year: Int? = null,
    val month: Int? = null,
) {
    fun normalized(): ReleaseSchedule = when (precision) {
        SchedulePrecision.Exact ->
            ReleaseSchedule(SchedulePrecision.Exact, releaseDate?.takeIf { it > 0L })
        SchedulePrecision.MonthYear ->
            if (year.isValidScheduleYear() && month != null && month in 1..12) {
                ReleaseSchedule(SchedulePrecision.MonthYear, null, year, month)
            } else {
                ReleaseSchedule(SchedulePrecision.Tba, null, year?.takeIf { it.isValidScheduleYear() })
            }
        SchedulePrecision.Tba ->
            ReleaseSchedule(SchedulePrecision.Tba, null, year?.takeIf { it.isValidScheduleYear() })
    }

    /** Exact > month-year > TBA-with-year > TBA. */
    val rank: Int
        get() = when (precision) {
            SchedulePrecision.Exact -> if (releaseDate != null) 3 else 0
            SchedulePrecision.MonthYear -> 2
            SchedulePrecision.Tba -> if (year != null) 1 else 0
        }

    companion object {
        val TBA = ReleaseSchedule(SchedulePrecision.Tba)

        fun exact(releaseDate: Long?): ReleaseSchedule =
            ReleaseSchedule(SchedulePrecision.Exact, releaseDate).normalized()

        fun monthYear(year: Int?, month: Int?): ReleaseSchedule =
            ReleaseSchedule(SchedulePrecision.MonthYear, null, year, month).normalized()

        fun tba(year: Int? = null): ReleaseSchedule =
            ReleaseSchedule(SchedulePrecision.Tba, null, year).normalized()

        /**
         * Schedule from source date parts (AniList `startDate`): a full
         * date is exact at local start-of-day, year+month is
         * month-year, a lone year is TBA-with-year, nothing is TBA.
         * [exactMillis] wins when the source also gave an airtime.
         */
        fun fromDateParts(
            year: Int?,
            month: Int?,
            day: Int?,
            exactMillis: Long? = null,
            zone: ZoneId = ZoneId.systemDefault(),
        ): ReleaseSchedule {
            if (exactMillis != null && exactMillis > 0L) return exact(exactMillis)
            if (year.isValidScheduleYear() && month != null && month in 1..12 &&
                day != null && day in 1..31
            ) {
                val millis = runCatching {
                    LocalDate.of(year!!, month, day).atStartOfDay(zone)
                        .toInstant().toEpochMilli()
                }.getOrNull()
                if (millis != null) return exact(millis)
            }
            return monthYear(year, month)
        }

        /**
         * Schedule from an ISO-ish date string as TMDB returns it:
         * `2027-03-15` exact, `2027-03` month-year, `2027` TBA-with-
         * year, anything else TBA. Never pads a partial date into a
         * fake exact one.
         */
        fun fromIsoDate(text: String?, zone: ZoneId = ZoneId.systemDefault()): ReleaseSchedule {
            val raw = text?.trim().orEmpty()
            if (raw.isEmpty()) return TBA
            val parts = raw.split('-')
            val year = parts.getOrNull(0)?.takeIf { it.length == 4 }?.toIntOrNull()
            val month = parts.getOrNull(1)?.toIntOrNull()
            val day = parts.getOrNull(2)?.substringBefore('T')?.toIntOrNull()
            return fromDateParts(year, month, day, zone = zone)
        }
    }
}

internal fun Int?.isValidScheduleYear(): Boolean = this != null && this in 1900..2200

/** Outcome of applying a fetched schedule to a stored title. */
enum class ScheduleApplyOutcome {
    /** The stored schedule changed to the fetched one. */
    Updated,
    /** The source confirmed what was already stored. */
    Unchanged,
    /** The source knows no more than before (still TBA / coarser). */
    StillImprecise,
    /** A manual schedule differs; nothing was overwritten. */
    NeedsConfirmation,
}

data class ScheduleApplyResult(
    val item: MediaItem,
    val outcome: ScheduleApplyOutcome,
    /** The fetched schedule awaiting confirmation, when [outcome] asks. */
    val proposed: ReleaseSchedule? = null,
)

/** Pure rules for release-schedule precision. No Android dependencies. */
object ReleaseSchedules {

    /**
     * The schedule a title effectively has. Legacy rows (written
     * before precision existed) store the default [SchedulePrecision
     * .Exact]: with a date that is exact, and a Coming Soon title
     * without one is TBA — never a fake date.
     */
    fun of(item: MediaItem): ReleaseSchedule = when (item.schedulePrecision) {
        SchedulePrecision.MonthYear ->
            ReleaseSchedule.monthYear(item.releaseYear, item.releaseMonth)
        SchedulePrecision.Tba -> ReleaseSchedule.tba(item.releaseYear)
        SchedulePrecision.Exact -> when {
            // Legacy 0 / negative dates are "no date", not an exact
            // schedule stuck dateless forever (hunt9 #15).
            (item.releaseDate ?: 0L) > 0L -> ReleaseSchedule.exact(item.releaseDate)
            item.status == WatchStatus.ComingSoon ->
                ReleaseSchedule.tba(item.releaseYear)
            else -> ReleaseSchedule.exact(null)
        }
    }

    fun precisionOf(item: MediaItem): SchedulePrecision = of(item).precision

    /** The only timestamp calendar/reminder/countdown code may use. */
    fun exactReleaseDate(item: MediaItem): Long? = of(item).releaseDate

    /** Year for filters/exports: exact date's year, else the stored year. */
    fun releaseYear(item: MediaItem, zone: ZoneId = ZoneId.systemDefault()): Int? {
        val schedule = of(item)
        schedule.year?.let { return it }
        return schedule.releaseDate?.let {
            java.time.Instant.ofEpochMilli(it).atZone(zone).year
        }
    }

    /**
     * Whether a source schedule still lies ahead: exact in the
     * future, month-year not before the current month, TBA only when
     * its known year has not passed. A dateless TBA is not evidence
     * of an upcoming title by itself.
     */
    fun isUpcoming(schedule: ReleaseSchedule, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val normalized = schedule.normalized()
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (normalized.precision) {
            SchedulePrecision.Exact -> (normalized.releaseDate ?: 0L) > now
            SchedulePrecision.MonthYear ->
                (normalized.year ?: 0) > today.year ||
                    ((normalized.year ?: 0) == today.year &&
                        (normalized.month ?: 0) >= today.monthValue)
            SchedulePrecision.Tba -> (normalized.year ?: 0) >= today.year &&
                normalized.year != null
        }
    }

    /** Coming Soon titles whose date is not exact yet: batch candidates. */
    fun needsRefetch(item: MediaItem): Boolean =
        item.status == WatchStatus.ComingSoon &&
            of(item).precision != SchedulePrecision.Exact

    /** Periodic re-check cadence for one title. */
    const val PERIODIC_INTERVAL_MS = 24L * 60 * 60 * 1000

    fun periodicDue(item: MediaItem, now: Long): Boolean =
        needsRefetch(item) &&
            (item.scheduleCheckedAt <= 0L ||
                now - item.scheduleCheckedAt >= PERIODIC_INTERVAL_MS)

    /**
     * The Coming Soon list: exact dates soonest first, then
     * month-year chronologically, then TBA (known year first).
     */
    fun comingSoon(items: List<MediaItem>): List<MediaItem> =
        items.filter { it.status == WatchStatus.ComingSoon }
            .sortedWith(
                compareBy<MediaItem> { sortGroup(of(it)) }
                    .thenBy { sortKey(of(it)) }
                    .thenBy { it.title.lowercase() }
            )

    private fun sortGroup(schedule: ReleaseSchedule): Int = when (schedule.precision) {
        SchedulePrecision.Exact -> 0
        SchedulePrecision.MonthYear -> 1
        SchedulePrecision.Tba -> 2
    }

    private fun sortKey(schedule: ReleaseSchedule): Long = when (schedule.precision) {
        SchedulePrecision.Exact -> schedule.releaseDate ?: Long.MAX_VALUE
        SchedulePrecision.MonthYear ->
            ((schedule.year ?: 9999) * 12L + (schedule.month ?: 12))
        SchedulePrecision.Tba -> (schedule.year ?: 9999).toLong()
    }

    /**
     * Applies a source-fetched [fetched] schedule to [item].
     *
     * - A coarser answer never replaces a more precise stored one.
     * - A manual schedule ([MediaItem.scheduleManual]) is never
     *   overwritten silently: a differing, at-least-as-precise answer
     *   returns [ScheduleApplyOutcome.NeedsConfirmation] with the
     *   proposal, and only [manualConfirmed] applies it.
     * - An exact future date arms the reminder; month-year/TBA never
     *   do (there is no instant to remind at).
     * - [MediaItem.scheduleCheckedAt] is always stamped so periodic
     *   checks do not re-hit the source; [MediaItem.updatedAt] only
     *   moves when the schedule itself changes.
     */
    fun applyFetched(
        item: MediaItem,
        fetched: ReleaseSchedule,
        now: Long,
        manualConfirmed: Boolean = false,
    ): ScheduleApplyResult {
        val current = of(item)
        val incoming = fetched.normalized()
        val stamped = item.copy(scheduleCheckedAt = now)
        if (incoming == current) {
            return ScheduleApplyResult(stamped, ScheduleApplyOutcome.Unchanged)
        }
        if (incoming.rank < current.rank) {
            return ScheduleApplyResult(stamped, ScheduleApplyOutcome.StillImprecise)
        }
        // Equal-rank corrections (TBA year 2027 -> 2028, month-year
        // moved) are real updates, not StillImprecise (hunt9 #15);
        // only a coarser answer is rejected above.
        if (item.scheduleManual && !manualConfirmed) {
            return ScheduleApplyResult(
                stamped, ScheduleApplyOutcome.NeedsConfirmation, proposed = incoming
            )
        }
        val updated = stamped.copy(
            schedulePrecision = incoming.precision,
            releaseDate = incoming.releaseDate,
            releaseYear = incoming.year,
            releaseMonth = incoming.month,
            // Source-provided (or user-confirmed source) date: later
            // refetches may move it without asking again.
            scheduleManual = false,
            // Arm only when the user has not explicitly opted out
            // (hunt9 #5); an exact past date must not permanently
            // clear a reminder the user wants for later episodes.
            reminderEnabled = when {
                item.reminderOptOut -> false
                incoming.precision == SchedulePrecision.Exact &&
                    (incoming.releaseDate ?: 0L) > now -> true
                // Exact-but-past or still-imprecise: keep the user's
                // existing choice instead of clearing it for good.
                else -> item.reminderEnabled
            },
            updatedAt = now,
        )
        return ScheduleApplyResult(updated, ScheduleApplyOutcome.Updated)
    }

    /** Copy of [item] carrying [schedule] as a manual user choice. */
    fun withManualSchedule(item: MediaItem, schedule: ReleaseSchedule): MediaItem {
        val normalized = schedule.normalized()
        return item.copy(
            schedulePrecision = normalized.precision,
            releaseDate = normalized.releaseDate,
            releaseYear = normalized.year,
            releaseMonth = normalized.month,
            scheduleManual = true,
            reminderEnabled = item.reminderEnabled &&
                normalized.precision == SchedulePrecision.Exact &&
                normalized.releaseDate != null,
        )
    }
}
