package com.seriee.app.feature.progress

import androidx.compose.runtime.mutableStateOf
import com.seriee.app.data.EpisodeDecrement
import com.seriee.app.data.EpisodeIncrement
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.MediaItem
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchHistoryRules
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.normalizeSeasons
import com.seriee.app.feature.settings.SettingsStateHolder

/**
 * Watching-progress operations extracted from SerieeViewModel (tech-stack
 * Task 4): episode steppers/jumps, season completion, watch-history
 * logging, and daily-streak recording. Library/history state stays in the
 * ViewModel core, reached through the provider/callback constructor
 * parameters at exactly the former mutation points.
 */
internal class ProgressHolder(
    private val repo: SerieeRepository,
    private val settings: SettingsStateHolder,
    private val itemsProvider: () -> List<MediaItem>,
    private val commitItems: (List<MediaItem>) -> Unit,
    private val historyProvider: () -> List<WatchEvent>,
    private val saveHistoryMerged: (List<WatchEvent>) -> Unit,
    private val applyStreak: (streakDays: Int, bestStreak: Int, watchDays: Set<String>) -> Unit,
) {

    private val _progressLocked = mutableStateOf(repo.loadProgressLocked())
    val progressLocked: Boolean get() = _progressLocked.value

    private val _smartOrder = mutableStateOf(repo.loadSmartOrder())
    val smartOrder: Boolean get() = _smartOrder.value

    fun incrementEpisode(id: String) {
        val target = itemsProvider().find { it.id == id } ?: return
        val before = target.watchedEpisodes
        var logged: EpisodeIncrement? = null
        commitItems(itemsProvider().map { m ->
            if (m.id != id) return@map m
            val increment = EpisodeProgressRules.increment(m)
            if (increment == null) m else {
                logged = increment
                increment.item
            }
        })
        val after = itemsProvider().find { it.id == id } ?: return
        if (after.watchedEpisodes > before) {
            logged?.let { logWatch(target, it.season, it.episode) }
            recordWatch()
            settings.pushProgressToAniList(after)
        }
    }

    /** Mirror of [incrementEpisode]: takes back one episode and its history entry. */
    fun decrementEpisode(id: String) {
        val target = itemsProvider().find { it.id == id } ?: return
        val before = target.watchedEpisodes
        var logged: EpisodeDecrement? = null
        commitItems(itemsProvider().map { m ->
            if (m.id != id) return@map m
            val decrement = EpisodeProgressRules.decrement(m)
            if (decrement == null) m else {
                logged = decrement
                decrement.item
            }
        })
        val after = itemsProvider().find { it.id == id } ?: return
        if (after.watchedEpisodes < before) {
            logged?.let { unlogWatch(id, it.season, it.episode) }
            settings.pushProgressToAniList(after)
        }
    }

    fun setCurrentEpisode(id: String, seasonNo: Int, epNo: Int) {
        val target = itemsProvider().find { it.id == id } ?: return
        val before = target.watchedEpisodes
        commitItems(itemsProvider().map { m ->
            if (m.id != id) return@map m
            if (m.seasons.isNotEmpty()) {
                // Normalize first (issue #193) so duplicate season numbers
                // cannot both be set and double-count watched episodes.
                val newSeasons = normalizeSeasons(m.seasons).map { s ->
                    if (s.number == seasonNo) s.copy(currentEp = epNo.coerceIn(0, s.totalEp.coerceAtLeast(1))) else s
                }
                val watched = newSeasons.sumOf { it.currentEp }
                val total = newSeasons.sumOf { it.totalEp }
                m.copy(
                    seasons = newSeasons,
                    season = seasonNo,
                    currentEp = watched,
                    totalEp = total.coerceAtLeast(1),
                    status = statusAfterProgress(m.status, watched, total),
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                val next = epNo.coerceIn(0, m.totalEp)
                m.copy(
                    currentEp = next,
                    status = statusAfterProgress(m.status, next, m.totalEp),
                    updatedAt = System.currentTimeMillis()
                )
            }
        })
        val after = itemsProvider().find { it.id == id } ?: return
        val delta = after.watchedEpisodes - before
        if (delta > 0) {
            val loggedEpisode = if (after.seasons.isNotEmpty()) {
                after.seasons.firstOrNull { it.number == seasonNo }?.currentEp ?: epNo
            } else {
                after.currentEp
            }
            logWatch(target, seasonNo, loggedEpisode, delta)
            recordWatch()
        } else if (delta < 0) {
            // Mirror of the forward jump: take back as many logged counts
            // as were given up, so jumping back and forward again does not
            // double-count the same episodes in history totals.
            unlogWatchJump(id, seasonNo, -delta)
        }
        // Jumps and mark-season-complete (which delegates here) push to
        // AniList exactly like the steppers do (issue #370).
        if (delta != 0) settings.pushProgressToAniList(after)
    }

    private fun statusAfterProgress(current: WatchStatus, watched: Int, total: Int): WatchStatus =
        EpisodeProgressRules.statusAfterProgress(current, watched, total)

    /** Marks every episode of [seasonNum] as watched in one step. */
    fun markSeasonComplete(id: String, seasonNum: Int) {
        val target = itemsProvider().firstOrNull { it.id == id } ?: return
        val sec = target.effectiveSeasons.firstOrNull { it.number == seasonNum } ?: return
        setCurrentEpisode(id, seasonNum, sec.totalEp)
    }

    private fun logWatch(item: MediaItem, season: Int, episode: Int, count: Int = 1) {
        if (count <= 0) return
        val event = WatchEvent(
            itemId = item.id,
            title = item.title,
            type = item.type,
            season = season,
            episode = episode,
            count = count,
            watchedAt = System.currentTimeMillis()
        )
        saveHistoryMerged(WatchHistoryRules.trim(historyProvider() + event))
    }

    /** Mirror of [logWatch]: removes one logged watch of the given episode. */
    private fun unlogWatch(itemId: String, season: Int, episode: Int) {
        saveHistoryMerged(
            WatchHistoryRules.removeForDecrement(historyProvider(), itemId, season, episode)
        )
        recomputeStreak()
    }

    /** Mirror of a forward jump in [setCurrentEpisode]: un-logs [count] watches. */
    private fun unlogWatchJump(itemId: String, season: Int, count: Int) {
        saveHistoryMerged(WatchHistoryRules.removeForJump(historyProvider(), itemId, season, count))
        recomputeStreak()
    }

    /** Undo/decrement must not leave a streak claiming a removed watch. */
    private fun recomputeStreak() {
        val next = repo.recomputeStreakFromHistory(historyProvider())
        applyStreak(next.streakDays, next.bestStreak, next.watchDays)
    }

    /**
     * Daily streak. Watch activity is bucketed by local calendar day:
     * same day = no change, yesterday = +1, gap = reset to 1.
     */
    private fun recordWatch() {
        // Advance from the stored state under the repository write lock and
        // adopt the result (#169): advancing our in-memory copy could
        // resurrect a stale streak over a widget-recorded watch.
        val next = repo.recordWatchToday()
        applyStreak(next.streakDays, next.bestStreak, next.watchDays)
        repo.saveStreak(next.streakDays, next.bestStreak, next.lastWatchDay, next.watchDays)
    }

    fun resetStreak() {
        applyStreak(0, 0, emptySet())
        repo.saveStreak(0, 0, "", emptySet())
    }

    fun setProgressLocked(value: Boolean) {
        _progressLocked.value = value
        repo.saveProgressLocked(value)
    }

    fun setSmartOrder(value: Boolean) {
        _smartOrder.value = value
        repo.saveSmartOrder(value)
    }
}
