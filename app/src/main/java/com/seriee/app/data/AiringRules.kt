package com.seriee.app.data

import kotlin.math.abs

/**
 * Source-reported airing facts used for the derived **Ongoing** badge and the
 * stale-Coming-Soon repair. Mirrors the subset of [MetadataResult] that needs
 * to survive into storage and the UI.
 */
data class AiringInfo(
    val airing: Boolean,
    val airingStarted: Boolean,
    val nextEpisode: Int? = null,
    val nextEpisodeSeason: Int? = null,
    val nextAirAt: Long? = null,
    /** Number of the most recently *aired* episode, when known. */
    val lastAiredEpisode: Int? = null,
    /** Season the most recently aired episode belongs to. */
    val lastAiredEpisodeSeason: Int? = null,
    /** Epoch millis when the most recently aired episode aired. */
    val lastAiredAt: Long? = null,
)

/** Derived badge driven by airing data — never a [WatchStatus]. */
enum class AiringBadge { None, ComingSoon, Ongoing }

/**
 * Pure rule set for the Ongoing badge and the stale-[WatchStatus.ComingSoon]
 * repair (see `docs/specs/2026-11-21-airing-schedule-design.md`). No Android
 * dependencies: everything reads the persisted fields on the item.
 */
object AiringRules {

    fun isOngoing(item: MediaItem): Boolean = item.airing && item.airingStarted

    /**
     * Coming Soon needs *evidence* — `airing = true` or a future
     * [MediaItem.nextAirAt] from the source, or an already-started source with
     * no date recorded. A manual title with no metadata fields set must never
     * get it.
     */
    fun isComingSoon(item: MediaItem): Boolean =
        !item.airingStarted && (item.airing || item.nextAirAt != null)

    fun badge(item: MediaItem): AiringBadge = when {
        isOngoing(item) -> AiringBadge.Ongoing
        isComingSoon(item) -> AiringBadge.ComingSoon
        else -> AiringBadge.None
    }

    /**
     * Copies the six [MediaItem]-suffixed aired fields and stamps the refresh
     * time. Also reconstructs the most recently *aired* episode: a source
     * answer wins; otherwise, when the stored [MediaItem.nextAirAt] has just
     * become overdue at [checkedAt], that stored airing is the one that
     * aired; otherwise any previously recorded last-aired info is kept.
     */
    fun withAiring(item: MediaItem, info: AiringInfo, checkedAt: Long): MediaItem {
        val oldNextAirAt = item.nextAirAt
        // The stored "next" airing has just aired if it is now in the past.
        val justAired = oldNextAirAt != null && oldNextAirAt <= checkedAt && item.nextEpisode != null
        return item.copy(
            airing = info.airing,
            airingStarted = info.airingStarted,
            nextEpisode = info.nextEpisode,
            // AniList fetchAiring cannot know the local season number;
            // a null here must not erase the stored season (hunt9 #3),
            // or activeSeason falls back to S1 and S2 episode numbers
            // are applied to S1 totals. Only a source that actually
            // reports a season (TVMaze) replaces it.
            nextEpisodeSeason = info.nextEpisodeSeason ?: item.nextEpisodeSeason,
            nextAirAt = info.nextAirAt,
            lastAiredEpisode = info.lastAiredEpisode
                ?: (if (justAired) item.nextEpisode else null)
                ?: item.lastAiredEpisode,
            lastAiredEpisodeSeason = info.lastAiredEpisodeSeason
                ?: (if (justAired) item.nextEpisodeSeason else null)
                ?: item.lastAiredEpisodeSeason,
            lastAiredAt = info.lastAiredAt
                ?: (if (justAired) oldNextAirAt else null)
                ?: item.lastAiredAt,
            airingCheckedAt = checkedAt,
        )
    }
    /**
     * Repairs a stale [WatchStatus.ComingSoon] that the refreshed source now
     * reports as **currently airing**: the stored date is missing, past, or
     * equal (within 60 s) to the next-episode airtime. Returns the repaired
     * copy or null when the item is not a stale Coming Soon.
     *
     * Deliberate non-repair cases: a Finished/Cancelled/Hiatus source reports
     * `airing = false`, and a user-set future date that differs from the next
     * airtime stays untouched.
     */
    fun repairComingSoon(item: MediaItem, now: Long): MediaItem? {
        if (item.status != WatchStatus.ComingSoon) return null
        if (!item.airing || item.airingCheckedAt <= 0) return null
        // Hunt9 #2: airing=true alone is not evidence the premiere
        // happened — TVMaze "Running" / AniList RELEASING titles can
        // have episode 1 still in the future. Repair only once the
        // source says something aired, or the next airtime itself is
        // already past; otherwise the title flips to Watching before
        // its premiere and loses its premiere reminder.
        val premierePassed = item.airingStarted ||
            (item.nextAirAt != null && item.nextAirAt <= now) ||
            item.lastAiredAt != null ||
            (item.nextEpisode ?: 0) > 1 ||
            (ReleaseSchedules.exactReleaseDate(item)?.let { it <= now } == true)
        if (!premierePassed) return null
        // Month-year/TBA titles repair too: airing=true means the
        // source says it is releasing now, whatever precision the
        // stored schedule had. The stale check below reads a missing
        // exact date as stale, which is exactly this case.
        val releaseDate = ReleaseSchedules.exactReleaseDate(item)
        val stale = releaseDate == null ||
            releaseDate <= now ||
            (item.nextAirAt != null && releaseDate != null && abs(releaseDate - item.nextAirAt!!) <= 60_000)
        if (!stale) return null
        return item.copy(
            status = WatchStatus.Watching,
            releaseDate = null,
            schedulePrecision = SchedulePrecision.Exact,
            releaseYear = null,
            releaseMonth = null,
            reminderEnabled = false,
        )
    }
}

/**
 * Result of deciding how a metadata result should change the form's
 * schedule fields. All-null means "leave the user's state as is".
 */
data class FetchSchedule(
    val status: WatchStatus? = null,        // null = leave the user's status alone
    val releaseDate: Long? = null,
    val reminderEnabled: Boolean? = null,
    val precision: SchedulePrecision = SchedulePrecision.Exact,
    val releaseYear: Int? = null,
    val releaseMonth: Int? = null,
)

/**
 * Decides how a [MetadataResult] should rewrite the form's schedule fields.
 *
 * - `result.upcoming` → Coming Soon with the source's future flash date,
 *   reminder on when there is one.
 * - `result.airingStarted && currentStatus == ComingSoon` → back to Watching
 *   (the show has already aired: no premiere, no reminder).
 * - Anything else → all null (no change).
 */
object FetchScheduleRules {
    fun resolve(currentStatus: WatchStatus, result: MetadataResult, now: Long): FetchSchedule {
        if (result.upcoming) {
            // Keep the source's real precision: a month-year or TBA
            // answer tags Coming Soon without inventing a day, and
            // only an exact future date arms the reminder.
            val schedule = result.releaseSchedule()
            return FetchSchedule(
                status = WatchStatus.ComingSoon,
                releaseDate = schedule.releaseDate,
                reminderEnabled = schedule.precision == SchedulePrecision.Exact &&
                    (schedule.releaseDate ?: 0L) > now,
                precision = schedule.precision,
                releaseYear = schedule.year,
                releaseMonth = schedule.month,
            )
        }
        if (result.airingStarted && currentStatus == WatchStatus.ComingSoon) {
            return FetchSchedule(
                status = WatchStatus.Watching,
                releaseDate = null,
                reminderEnabled = false,
            )
        }
        return FetchSchedule()
    }
}
