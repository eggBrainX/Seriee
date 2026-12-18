package com.seriee.app.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.seriee.app.MainActivity
import com.seriee.app.R
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.MediaItem
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchStatus
import com.seriee.app.widget.SerieeWidgetProvider
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure selection logic for the Quick Settings tile (issue #420), split
 * out so it is JVM-testable: the tile advances the most recently watched
 * title that can still advance.
 */
object NextEpisodeTileLogic {

    /**
     * The title a tile tap would advance: walk watch history newest-first
     * and take the first event whose title still exists, is Watching, and
     * has a next episode. A just-finished or deleted last title therefore
     * falls through to the one before it instead of dead-ending the tile.
     */
    fun candidate(items: List<MediaItem>, history: List<WatchEvent>): MediaItem? {
        val byId = items.associateBy { it.id }
        return history
            .sortedByDescending { it.watchedAt }
            .firstNotNullOfOrNull { event ->
                val item = byId[event.itemId] ?: return@firstNotNullOfOrNull null
                item.takeIf {
                    it.status == WatchStatus.Watching &&
                        EpisodeProgressRules.increment(it) != null
                }
            }
    }

    /** What the tile may show/do given the two locks (issue #462). */
    enum class TileMode {
        /** App lock or device lock on: generic label only, tap unlocks. */
        Locked,

        /** Unlocked but nothing to continue: generic label, tap opens app. */
        NothingToContinue,

        /** Unlocked with a candidate: title subtitle, tap advances. */
        Ready,
    }

    fun tileMode(appLocked: Boolean, deviceLocked: Boolean, hasCandidate: Boolean): TileMode =
        when {
            appLocked || deviceLocked -> TileMode.Locked
            !hasCandidate -> TileMode.NothingToContinue
            else -> TileMode.Ready
        }

    /** (season, episode) a tap would mark watched, without mutating [item]. */
    fun nextEpisode(item: MediaItem): Pair<Int, Int>? =
        EpisodeProgressRules.increment(item)?.let { it.season to it.episode }

    /**
     * Hunt5 D-M9: which title a tap advances. The subtitle the user
     * read names [displayedId], so the tap must advance exactly that
     * title (revalidated by the increment path) — never a recomputed
     * candidate that changed while the QS panel was open. Only when
     * the tile was showing the locked state (no title displayed, tap
     * went through unlock) may the candidate be computed fresh.
     * Returns null when the tap should just open the app.
     */
    fun tapTargetId(
        displayedId: String?,
        displayedLocked: Boolean,
        recomputedId: String?,
    ): String? = when {
        displayedId != null -> displayedId
        displayedLocked -> recomputedId
        else -> null
    }
}

/**
 * Quick Settings tile: one tap marks the next episode of the most
 * recently watched title as watched (issue #420).
 *
 * Lock-aware like the widgets (#102/#172) and the device lockscreen
 * (#462): while the app lock OR the device lock is on the tile shows
 * only a generic label — never a title — and a tap goes through
 * [unlockAndRun] (device) / opens Seriee for unlock (app) instead of
 * mutating progress from the lockscreen. The increment itself reuses
 * the widget path, which re-checks the app lock and writes atomically.
 * An in-flight guard makes a double-tap advance one episode, not two.
 */
class NextEpisodeTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        // Device locked: never mutate (or name a title) from the
        // lockscreen. unlockAndRun prompts for the device credential
        // and only then runs the tap; cancelling does nothing.
        if (isLocked) {
            unlockAndRun { advance() }
        } else {
            advance()
        }
    }

    private fun advance() {
        if (!tapInFlight.compareAndSet(false, true)) return
        executor.execute {
            try {
                val repo = SerieeRepository(this)
                if (repo.loadAppLock()) {
                    openAppForUnlock()
                    return@execute
                }
                // Hunt5 D-M9: advance the title the subtitle named,
                // not whatever history points at now. A displayed
                // title that no longer advances (finished/deleted via
                // widget meanwhile) opens the app instead of silently
                // advancing a different title.
                val targetId = NextEpisodeTileLogic.tapTargetId(
                    displayedId = displayedCandidateId,
                    displayedLocked = displayedLocked,
                    recomputedId = if (displayedCandidateId == null && displayedLocked) {
                        NextEpisodeTileLogic.candidate(
                            repo.loadItems(), repo.loadHistory(),
                        )?.id
                    } else {
                        null
                    },
                )
                if (targetId == null) {
                    openAppForUnlock()
                    return@execute
                }
                val result = SerieeWidgetProvider.incrementFromWidget(this, targetId)
                if (result == null) {
                    // Displayed title no longer advanceable; refresh
                    // the subtitle rather than guessing another title.
                    requestListeningState(
                        this, ComponentName(this, NextEpisodeTileService::class.java),
                    )
                    return@execute
                }
                SerieeWidgetProvider.notifyChanged(this)
                if (result != null) {
                    // The device may have re-locked while the write ran;
                    // never toast a title onto the lockscreen.
                    val message = if (isLocked) {
                        getString(R.string.tile_locked)
                    } else when {
                        result.finished -> getString(R.string.widget_finished, result.title)
                        result.movie -> getString(R.string.widget_movie_watched, result.title)
                        else -> getString(
                            R.string.widget_episode_watched,
                            result.title,
                            result.season,
                            result.episode,
                        )
                    }
                    mainHandler.post {
                        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                    }
                }
                requestListeningState(this, ComponentName(this, NextEpisodeTileService::class.java))
            } finally {
                tapInFlight.set(false)
            }
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        executor.execute {
            val repo = SerieeRepository(this)
            // Device lock redacts exactly like the app lock (#462): QS
            // is reachable from the lockscreen, so the subtitle must
            // not name the next episode there.
            val locked = repo.loadAppLock() || isLocked
            val candidate = if (locked) {
                null
            } else {
                NextEpisodeTileLogic.candidate(repo.loadItems(), repo.loadHistory())
            }
            mainHandler.post {
                // Remember exactly what the subtitle is about to name
                // so a tap advances that title (hunt5 D-M9).
                displayedCandidateId = candidate?.id
                displayedLocked = locked
                tile.label = getString(R.string.tile_next_episode)
                when {
                    locked -> {
                        tile.state = Tile.STATE_INACTIVE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            tile.subtitle = getString(R.string.tile_locked)
                        }
                    }
                    candidate == null -> {
                        tile.state = Tile.STATE_INACTIVE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            tile.subtitle = getString(R.string.tile_nothing_to_continue)
                        }
                    }
                    else -> {
                        tile.state = Tile.STATE_ACTIVE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val next = NextEpisodeTileLogic.nextEpisode(candidate)
                            tile.subtitle = if (next != null) {
                                getString(
                                    R.string.tile_next_episode_subtitle,
                                    candidate.title,
                                    next.first,
                                    next.second,
                                )
                            } else {
                                candidate.title
                            }
                        }
                    }
                }
                tile.updateTile()
            }
        }
    }

    // The Intent overload is the only route before Android 14; the
    // PendingIntent overload is used on 34+ above the deprecation.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openAppForUnlock() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        mainHandler.post {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    private companion object {
        /** One tap at a time: a double-tap advances one episode (#462). */
        val tapInFlight = AtomicBoolean(false)

        /** Title the subtitle currently names (hunt5 D-M9). */
        @Volatile
        var displayedCandidateId: String? = null

        /** True while the subtitle shows the locked state. */
        @Volatile
        var displayedLocked: Boolean = true
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "seriee-tile").apply { isDaemon = true }
        }
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    }
}
