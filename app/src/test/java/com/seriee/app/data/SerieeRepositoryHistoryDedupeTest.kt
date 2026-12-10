package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #199: stored watch history that never passed through
 * [WatchHistoryRules.trim] (written by an older version, or restored from an
 * edited backup) can carry duplicate (item, season, episode, watchedAt)
 * tuples. The tuple doubles as the full-history LazyColumn key, so opening
 * history crashed with IllegalArgumentException. Both entry points —
 * [SerieeRepository.loadHistory] and backup parsing — now distinct it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryHistoryDedupeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)

    private fun historyEntry(episode: Int, watchedAt: Long) = JSONObject()
        .put("itemId", "a")
        .put("title", "Title")
        .put("type", "Series")
        .put("season", 1)
        .put("episode", episode)
        .put("count", 1)
        .put("watchedAt", watchedAt)

    @Test
    fun `loadHistory distincts duplicate tuples from storage`() {
        val stored = JSONArray()
            .put(historyEntry(episode = 5, watchedAt = 1_800_000_000_000L))
            .put(historyEntry(episode = 5, watchedAt = 1_800_000_000_000L))
            .put(historyEntry(episode = 6, watchedAt = 1_800_000_000_000L))
        prefs.edit().putString("watch_history_v1", stored.toString()).commit()

        val history = SerieeRepository(context).loadHistory()

        assertEquals(listOf(5, 6), history.map { it.episode })
    }

    @Test
    fun `backup history distincts duplicate tuples`() {
        val backup = JSONObject()
            .put("version", 4)
            .put("items", JSONArray())
            .put(
                "history",
                JSONArray()
                    .put(historyEntry(episode = 5, watchedAt = 1_800_000_000_000L))
                    .put(historyEntry(episode = 5, watchedAt = 1_800_000_000_000L))
            )

        val parsed = SerieeRepository(context).parseBackupJson(backup.toString())

        assertEquals(1, parsed.payload.history?.size)
    }
}
