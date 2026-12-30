package com.seriee.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One "refresh one library's airing state" pass per app open.
 *
 * Selection (both sources): items where `airingCheckedAt == 0` (never
 * checked), the stored next airtime is overdue, or the check is older
 * than 12 h — AniList is rate-limited, so freshly checked titles are not
 * re-hit on every app open.
 * - AniList: selected items whose `sourceId` is numeric, chunked by 50.
 * - TVmaze: at most 10, soonest `nextAirAt` first (nulls last).
 *
 * The result's updates are keyed by `MediaItem.id` and contain **only ids the
 * source answered with** — a failed or partial fetch is silent and retries
 * next open, so a missing key is not a signal to clear anything.
 */
internal class AiringRefresher(
    private val fetchAniList: suspend (List<String>) -> Map<String, AiringInfo>,
    private val fetchTvmaze: suspend (String) -> AiringInfo?,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private companion object {
        private const val ANILIST_CHUNK = 50
        private const val STALE_MS = 12 * 60 * 60 * 1000L
        private const val TVMAZE_CAP = 10
        private const val ANILIST_CHUNK_CAP = 4
        private const val TVMAZE_PARALLEL = 4
    }

    suspend fun refresh(items: List<MediaItem>): AiringRefreshResult = withContext(Dispatchers.IO) {
        val checkedAt = now()
        val updates = LinkedHashMap<String, AiringInfo>()

        fun isStale(item: MediaItem): Boolean =
            item.airingCheckedAt == 0L ||
                checkedAt - item.airingCheckedAt > STALE_MS ||
                (item.nextAirAt != null && item.nextAirAt <= checkedAt)

        // Oldest-checked first + per-pass chunk cap (hunt10 L6): a
        // 429 or huge library rotates through the backlog over opens
        // instead of restarting at chunk 1 every time.
        val aniListIds = items.asSequence()
            .filter { it.source.equals("AniList", ignoreCase = true) && isStale(it) }
            .sortedBy { it.airingCheckedAt }
            .mapNotNull { it.sourceId.toIntOrNull()?.toString() }
            .distinct()
            .take(ANILIST_CHUNK * ANILIST_CHUNK_CAP)
            .toList()
        // Normalised sourceId -> every matching item id, built once
        // instead of rescanning the whole library per id. Normalising
        // both sides matters: ids are fetched as "123" even when stored
        // as "0123" (the exact-string map silently dropped those
        // updates), and duplicate items sharing one AniList id all
        // receive the update instead of only the first.
        val itemIdsBySourceId = HashMap<String, MutableList<String>>()
        for (item in items) {
            if (!item.source.equals("AniList", ignoreCase = true)) continue
            val normalized = item.sourceId.toIntOrNull()?.toString() ?: continue
            itemIdsBySourceId.getOrPut(normalized) { ArrayList() }.add(item.id)
        }
        aniListIds.chunked(ANILIST_CHUNK).forEach { chunk ->
            fetchAniList(chunk).forEach { (id, info) ->
                itemIdsBySourceId[id]?.forEach { itemId -> updates[itemId] = info }
            }
        }

        val tvmaze = items.asSequence()
            .filter { it.source.equals("TVMaze", ignoreCase = true) && it.sourceId.isNotBlank() }
            .filter { isStale(it) }
            .sortedWith(compareBy({ it.nextAirAt ?: Long.MAX_VALUE }, { it.id }))
            .take(TVMAZE_CAP)
            .toList()
        // Bounded parallelism: up to TVMAZE_PARALLEL shows in flight instead
        // of 10 sequential round trips (each is two HTTP calls).
        tvmaze.mapBoundedParallel(TVMAZE_PARALLEL) { item ->
            fetchTvmaze(item.sourceId)?.let { item.id to it }
        }.filterNotNull().forEach { (itemId, info) -> updates[itemId] = info }

        AiringRefreshResult(updates, checkedAt)
    }
}

internal data class AiringRefreshResult(
    /** Source-reported updates keyed by the stored item's `MediaItem.id`. */
    val updates: Map<String, AiringInfo>,
    /** When the fetch pass ran; applied to the new airing fields. */
    val checkedAt: Long,
)

/**
 * Merges [AiringRefreshResult] onto a freshly-read list. Runs on the newest
 * data (edits during the refresh win); repairs only items that received an
 * update this run. `changed` is true when any item differs from the input.
 */
internal object AiringApply {
    data class Applied(
        val items: List<MediaItem>,
        val repairedIds: Set<String>,
        val changed: Boolean,
    )

    fun apply(items: List<MediaItem>, result: AiringRefreshResult): Applied {
        val merged = items.map { item ->
            val info = result.updates[item.id] ?: return@map item
            val updated = AiringRules.withAiring(item, info, result.checkedAt)
            AiringRules.repairComingSoon(updated, result.checkedAt) ?: updated
        }
        val repairedIds = items.mapIndexedNotNull { i, item ->
            if (merged[i] != item && result.updates[item.id] != null) item.id else null
        }.toSet()
        return Applied(merged, repairedIds, merged != items)
    }
}
