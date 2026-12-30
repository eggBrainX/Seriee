package com.seriee.app.data

import kotlinx.coroutines.CancellationException

/** What one source answered for one title's release schedule. */
sealed interface ScheduleFetch {
    data class Found(val schedule: ReleaseSchedule, val source: String) : ScheduleFetch
    /** No usable source for this title (unlinked, MyDramaList, no key…). */
    data object NoSource : ScheduleFetch
    /** The source was asked and failed; retry later. */
    data object Failed : ScheduleFetch
}

enum class ScheduleRefetchKind {
    Updated,
    Unchanged,
    StillTba,
    NeedsConfirmation,
    NoSource,
    Failed,
}

/** Per-title result row of a batch refetch, shown in the results list. */
data class ScheduleRefetchEntry(
    val itemId: String,
    val title: String,
    val source: String,
    val kind: ScheduleRefetchKind,
    /** Schedule now stored (or proposed, for [ScheduleRefetchKind.NeedsConfirmation]). */
    val schedule: ReleaseSchedule?,
)

/**
 * Observable state of a batch/periodic schedule refetch: progress
 * `done/total`, one entry per finished title, and the manual-schedule
 * proposals waiting for the user's confirmation.
 */
data class ScheduleRefetchState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val entries: List<ScheduleRefetchEntry> = emptyList(),
    val pendingConfirmations: Map<String, ReleaseSchedule> = emptyMap(),
) {
    val finished: Boolean get() = !running && total > 0 && done >= total
}

data class ScheduleRefetchOutcome(
    /** Full library list with every applied update merged in. */
    val items: List<MediaItem>,
    val entries: List<ScheduleRefetchEntry>,
    val pendingConfirmations: Map<String, ReleaseSchedule>,
    /** Titles whose exact date was newly found (notify + reminder). */
    val newlyDated: List<MediaItem>,
)

/**
 * Batch refetch of every TBA/month-year Coming Soon title.
 *
 * Titles are checked one at a time so progress (`x/N`) and per-title
 * results are honest and AniList/TMDB rate limits are respected;
 * [onProgress] fires after each title. Each result is applied onto
 * the freshest copy of the title ([currentItems] is re-read per
 * title), so an edit made while the batch runs is not clobbered —
 * and a title the user meanwhile gave an exact date, or deleted, is
 * skipped. Manual schedules are never overwritten: they come back as
 * [ScheduleRefetchKind.NeedsConfirmation] proposals.
 */
internal class ComingSoonRefetcher(
    private val fetch: suspend (MediaItem) -> ScheduleFetch,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun refetch(
        candidates: List<MediaItem>,
        currentItems: () -> List<MediaItem>,
        onProgress: (done: Int, total: Int, entries: List<ScheduleRefetchEntry>) -> Unit =
            { _, _, _ -> },
    ): ScheduleRefetchOutcome {
        val entries = ArrayList<ScheduleRefetchEntry>()
        val pending = LinkedHashMap<String, ReleaseSchedule>()
        val newlyDated = ArrayList<MediaItem>()
        var working = currentItems()
        // Accumulated per-title applies, merged onto the freshest
        // library read at each iteration: a re-read alone would lose
        // earlier titles' updates (the caller only commits at the
        // end), while never re-reading would clobber edits made
        // while this (potentially long, sequential-network) batch runs.
        // Hunt9 #6: remember only the schedule fields this batch
        // applied, merged onto the freshest copy each iteration —
        // replacing the whole item clobbered edits (rating, reminder
        // toggle, title) made to an already-applied title while a
        // later title was fetching.
        val appliedById = mutableMapOf<String, MediaItem>()
        fun mergeApplied(fresh: MediaItem): MediaItem {
            val applied = appliedById[fresh.id] ?: return fresh
            return fresh.copy(
                schedulePrecision = applied.schedulePrecision,
                releaseDate = applied.releaseDate,
                releaseYear = applied.releaseYear,
                releaseMonth = applied.releaseMonth,
                scheduleManual = applied.scheduleManual,
                scheduleCheckedAt = maxOf(fresh.scheduleCheckedAt, applied.scheduleCheckedAt),
                // Reminder: batch may arm a newly dated title, but a
                // mid-batch explicit opt-out always wins.
                reminderEnabled = if (fresh.reminderOptOut) false
                    else fresh.reminderEnabled || applied.reminderEnabled,
            )
        }
        candidates.forEachIndexed { index, candidate ->
            working = currentItems().map { mergeApplied(it) }
            val current = working.firstOrNull { it.id == candidate.id }
            if (current == null || !ReleaseSchedules.needsRefetch(current)) {
                // Deleted, or given an exact date while the batch ran.
                entries += ScheduleRefetchEntry(
                    candidate.id, candidate.title, candidate.source,
                    ScheduleRefetchKind.Unchanged,
                    current?.let { ReleaseSchedules.of(it) },
                )
            } else {
                val result = try {
                    fetch(current)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ScheduleFetch.Failed
                }
                when (result) {
                    is ScheduleFetch.Found -> {
                        val applied = ReleaseSchedules.applyFetched(
                            current, result.schedule, now()
                        )
                        appliedById[current.id] = applied.item
                        working = working.map {
                            if (it.id == current.id) applied.item else it
                        }
                        val kind = when (applied.outcome) {
                            ScheduleApplyOutcome.Updated -> ScheduleRefetchKind.Updated
                            ScheduleApplyOutcome.Unchanged -> ScheduleRefetchKind.Unchanged
                            ScheduleApplyOutcome.StillImprecise -> ScheduleRefetchKind.StillTba
                            ScheduleApplyOutcome.NeedsConfirmation ->
                                ScheduleRefetchKind.NeedsConfirmation
                        }
                        if (applied.outcome == ScheduleApplyOutcome.NeedsConfirmation &&
                            applied.proposed != null
                        ) {
                            pending[current.id] = applied.proposed
                        }
                        if (applied.outcome == ScheduleApplyOutcome.Updated &&
                            ReleaseSchedules.of(applied.item).precision ==
                            SchedulePrecision.Exact
                        ) {
                            newlyDated += applied.item
                        }
                        entries += ScheduleRefetchEntry(
                            current.id, current.title, result.source, kind,
                            applied.proposed ?: ReleaseSchedules.of(applied.item),
                        )
                    }
                    ScheduleFetch.NoSource -> {
                        // Stamp the check so the periodic pass does not
                        // re-ask a source that cannot answer every day;
                        // a manual batch still retries on demand.
                        val stamped = current.copy(scheduleCheckedAt = now())
                        appliedById[current.id] = stamped
                        working = working.map {
                            if (it.id == current.id) stamped else it
                        }
                        entries += ScheduleRefetchEntry(
                            current.id, current.title, current.source,
                            ScheduleRefetchKind.NoSource,
                            ReleaseSchedules.of(current),
                        )
                    }
                    ScheduleFetch.Failed -> entries += ScheduleRefetchEntry(
                        current.id, current.title, current.source,
                        ScheduleRefetchKind.Failed,
                        ReleaseSchedules.of(current),
                    )
                }
            }
            onProgress(index + 1, candidates.size, entries.toList())
        }
        // Final merge onto the freshest library: titles deleted
        // mid-batch stay deleted and are not notified (hunt9 #6).
        val finalItems = currentItems().map { mergeApplied(it) }
        val finalIds = finalItems.mapTo(HashSet()) { it.id }
        return ScheduleRefetchOutcome(
            finalItems, entries, pending,
            newlyDated.filter { it.id in finalIds }
                .map { dated -> finalItems.first { it.id == dated.id } },
        )
    }
}

/**
 * Shared schedule fetch for the ViewModel batch and the daily
 * background receiver (hunt9 #16): linked source first, exact-title
 * search fallback. A fallback search where a source failed and no
 * match was found is [ScheduleFetch.Failed], never NoSource — the
 * old path stamped "no source" for 24h on a transient failure.
 */
internal object ScheduleFetcher {
    suspend fun fetch(
        item: MediaItem,
        metadataRepo: MetadataRepository,
        tmdbKey: String?,
        omdbKey: String?,
    ): ScheduleFetch {
        if (item.source.isNotBlank() && item.sourceId.isNotBlank()) {
            val linked = metadataRepo.fetchReleaseSchedule(
                item, tmdbKey = tmdbKey, omdbKey = omdbKey
            )
            if (linked !is ScheduleFetch.NoSource) return linked
        }
        val outcome = metadataRepo.searchWithOutcome(
            item.title, tmdbKey = tmdbKey, omdbKey = omdbKey
        )
        fun normalize(value: String) =
            value.trim().replace(Regex("\\s+"), " ")
                .lowercase(java.util.Locale.ROOT)
        val names = (listOf(item.title) + item.altTitles)
            .map { normalize(it) }.toSet()
        val match = outcome.results.firstOrNull { result ->
            result.type == item.type &&
                (normalize(result.title) in names ||
                    result.altTitles.any { normalize(it) in names }) &&
                (ReleaseSchedules.releaseYear(item) == null ||
                    result.releaseSchedule().year == null ||
                    result.releaseSchedule().year ==
                        ReleaseSchedules.releaseYear(item) ||
                    result.year.toIntOrNull() ==
                        ReleaseSchedules.releaseYear(item))
        }
        if (match == null) {
            return if (outcome.failedSources.isNotEmpty()) {
                ScheduleFetch.Failed
            } else {
                ScheduleFetch.NoSource
            }
        }
        return ScheduleFetch.Found(match.releaseSchedule(), match.source)
    }
}
