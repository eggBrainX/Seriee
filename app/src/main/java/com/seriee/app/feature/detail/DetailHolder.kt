package com.seriee.app.feature.detail

import android.app.Application
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.episodeKey

/**
 * Per-title detail operations extracted from SerieeViewModel (tech-stack
 * Task 4): episode/season ratings and notes, quick status, share comment,
 * notification muting, rewatch counts, custom lists, and reminder toggles.
 * Library state stays in the ViewModel core via the provider/commit
 * callbacks, at exactly the former mutation points.
 */
internal class DetailHolder(
    private val app: Application,
    private val itemsProvider: () -> List<MediaItem>,
    private val commitItems: (List<MediaItem>) -> Unit,
) {

    /** F1: set (or clear, with 0) the star rating for one episode. */
    fun setEpisodeRating(id: String, season: Int, episode: Int, rating: Int) {
        val key = episodeKey(season, episode)
        commitItems(itemsProvider().map { m ->
            if (m.id != id) m else {
                val next = if (rating in 1..5) m.episodeRatings + (key to rating) else m.episodeRatings - key
                if (next == m.episodeRatings) m
                else m.copy(episodeRatings = next, updatedAt = System.currentTimeMillis())
            }
        })
    }

    /** F1: set (or clear, with blank text) the note for one episode. */
    fun setEpisodeNote(id: String, season: Int, episode: Int, note: String) {
        val key = episodeKey(season, episode)
        val trimmed = note.trim().take(com.seriee.app.data.MAX_EPISODE_NOTE_CHARS)
        commitItems(itemsProvider().map { m ->
            if (m.id != id) m else {
                val next = if (trimmed.isNotEmpty()) m.episodeNotes + (key to trimmed) else m.episodeNotes - key
                if (next == m.episodeNotes) m
                else m.copy(episodeNotes = next, updatedAt = System.currentTimeMillis())
            }
        })
    }

    /** Vetro P3c: set (or clear, with 0) the star rating for one whole season. */
    fun setSeasonRating(id: String, season: Int, rating: Int) {
        val key = com.seriee.app.data.seasonKey(season)
        commitItems(itemsProvider().map { m ->
            if (m.id != id) m else {
                val next = if (rating in 1..5) m.seasonRatings + (key to rating) else m.seasonRatings - key
                if (next == m.seasonRatings) m
                else m.copy(seasonRatings = next, updatedAt = System.currentTimeMillis())
            }
        })
    }

    /** Quick status change from the detail chip / Library long-press menu. */
    fun updateStatus(id: String, status: WatchStatus) {
        commitItems(itemsProvider().map { m ->
            if (m.id == id) m.copy(status = status, updatedAt = System.currentTimeMillis()) else m
        })
        // Keep the alarm in step with the new status (issue #153): the
        // scheduler cancels for Completed/Dropped and re-arms with the
        // correct target otherwise (e.g. ComingSoon -> Watching must not
        // keep the stale premiere time).
        itemsProvider().firstOrNull { it.id == id }?.let { updated ->
            com.seriee.app.reminder.ReminderScheduler.scheduleReminder(app, updated)
        }
    }

    /** Set/clear which season the linked AniList entry represents (#388). */
    fun setLinkedSeason(id: String, season: Int?) {
        val requested = season?.takeIf { it >= 1 }
        commitItems(itemsProvider().map { m ->
            // A season the item no longer tracks can never be the
            // linked entry's season; treat it as cleared.
            val value = requested?.takeIf { n -> m.effectiveSeasons.any { it.number == n } }
            if (m.id != id || m.linkedSeason == value) m
            else m.copy(linkedSeason = value, updatedAt = System.currentTimeMillis())
        })
    }

    /** Vetro P1a: set the share-card thought-bubble comment (trimmed, max 52 chars). */
    fun setShareComment(id: String, comment: String) {
        val trimmed = comment.trim().take(52)
        commitItems(itemsProvider().map { m ->
            if (m.id != id || m.shareComment == trimmed) m
            else m.copy(shareComment = trimmed, updatedAt = System.currentTimeMillis())
        })
    }

    /** Vetro P2a: mute/unmute a title's notifications; muting also cancels its alarm. */
    fun toggleNotificationsMuted(id: String) {
        commitItems(itemsProvider().map { m ->
            if (m.id != id) m else {
                val updated = m.copy(
                    notificationsMuted = !m.notificationsMuted,
                    updatedAt = System.currentTimeMillis()
                )
                if (updated.notificationsMuted) {
                    com.seriee.app.reminder.ReminderScheduler.cancelReminder(app, id)
                } else if (updated.reminderEnabled) {
                    com.seriee.app.reminder.ReminderScheduler.scheduleReminder(app, updated)
                }
                updated
            }
        })
    }

    /** F1: count one more rewatch of a completed title. */
    fun addRewatch(id: String) {
        commitItems(itemsProvider().map {
            if (it.id == id) {
                it.copy(rewatchCount = it.rewatchCount + 1, updatedAt = System.currentTimeMillis())
            } else it
        })
    }

    /** Correction for an accidental "+ Rewatch" tap; never below zero (issue #353). */
    fun removeRewatch(id: String) {
        commitItems(itemsProvider().map {
            if (it.id == id && it.rewatchCount > 0) {
                it.copy(rewatchCount = it.rewatchCount - 1, updatedAt = System.currentTimeMillis())
            } else it
        })
    }

    /** F6: add or remove a title from a user-defined custom list. */
    fun toggleCustomList(id: String, listName: String) {
        val name = listName.trim()
        if (name.isEmpty()) return
        commitItems(itemsProvider().map { m ->
            if (m.id != id) m else {
                val next = if (m.lists.any { it.equals(name, ignoreCase = true) }) {
                    m.lists.filterNot { it.equals(name, ignoreCase = true) }
                } else {
                    (m.lists + name).distinctBy { it.lowercase() }
                }
                if (next == m.lists) m
                else m.copy(lists = next, updatedAt = System.currentTimeMillis())
            }
        })
    }

    /** Manual franchise/collection assignment (issue #430); blank clears. */
    fun setCollection(id: String, name: String) {
        val trimmed = name.trim().take(80)
        commitItems(itemsProvider().map { m ->
            if (m.id != id || m.collection == trimmed) m
            else m.copy(collection = trimmed, updatedAt = System.currentTimeMillis())
        })
    }

    /** Every manual collection name in use, sorted. */
    fun collectionNames(): List<String> =
        itemsProvider().map { it.collection.trim() }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    /** F6: every custom list name in use, sorted. */
    fun customListNames(): List<String> =
        itemsProvider().flatMap { it.lists }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    fun toggleReminder(id: String) {
        commitItems(itemsProvider().map { m ->
            if (m.id == id) {
                // Month-year/TBA has no instant to remind at: the
                // toggle stays off until an exact date exists (the
                // batch refetch arms it when one is found).
                val canRemind = com.seriee.app.data.ReleaseSchedules
                    .exactReleaseDate(m) != null ||
                    com.seriee.app.data.AiringRules.isOngoing(m)
                val newStatus = !m.reminderEnabled && canRemind
                // Explicit toggle-off is an opt-out; inability to arm
                // (TBA) is not (hunt9 #5).
                val updated = m.copy(
                    reminderEnabled = newStatus,
                    reminderOptOut = when {
                        newStatus -> false
                        m.reminderEnabled -> true
                        else -> m.reminderOptOut
                    }
                )
                if (newStatus) {
                    com.seriee.app.reminder.ReminderScheduler.scheduleReminder(app, updated)
                } else {
                    com.seriee.app.reminder.ReminderScheduler.cancelReminder(app, id)
                }
                updated
            } else m
        })
    }

    fun testReminder(item: MediaItem): Boolean =
        com.seriee.app.reminder.ReminderScheduler.sendImmediateNotification(
            app,
            item.title,
            app.getString(
                R.string.reminder_test_message,
                app.getString(item.type.labelRes),
                item.title
            ),
            item.id
        )
}
