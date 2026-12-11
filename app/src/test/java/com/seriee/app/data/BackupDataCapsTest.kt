package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #195: entry-count caps and timestamp bounds at backup parse.
 * Top-level item/history counts refuse the restore; per-item collections
 * truncate; absurd timestamps degrade instead of crashing formatters.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupDataCapsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repo = SerieeRepository(context)

    private fun itemJson(id: String) =
        """{"id":"$id","title":"T$id","type":"Series","status":"Watching","poster":""}"""

    @Test
    fun `item count over the cap refuses the backup`() {
        val items = (0..BackupDataCaps.MAX_ITEMS).joinToString(",") { itemJson("$it") }
        assertThrows(BackupDataTooLargeException::class.java) {
            repo.parseBackupJson("""{"version":4,"items":[$items]}""")
        }
        // The legacy bare-array shape is refused the same way.
        assertThrows(BackupDataTooLargeException::class.java) {
            repo.parseBackupJson("[$items]")
        }
    }

    @Test
    fun `history count over the cap refuses the backup`() {
        val now = System.currentTimeMillis()
        val event =
            """{"itemId":"a","title":"T","type":"Series","season":1,"episode":1,"count":1,"watchedAt":$now}"""
        val history = List(BackupDataCaps.MAX_HISTORY_EVENTS + 1) { event }.joinToString(",")
        assertThrows(BackupDataTooLargeException::class.java) {
            repo.parseBackupJson("""{"version":4,"items":[${itemJson("1")}],"history":[$history]}""")
        }
    }

    @Test
    fun `per-item collections truncate at their caps`() {
        val item = JSONObject()
            .put("id", "1")
            .put("title", "T")
            .put("type", "Series")
            .put("status", "Watching")
            .put("poster", "")
            .put("tags", JSONArray(List(300) { "tag$it" }))
            .put("altTitles", JSONArray(List(300) { "alt$it" }))
            .put("lists", JSONArray(List(300) { "list$it" }))
            .put(
                "seasons",
                JSONArray(
                    List(250) { s ->
                        JSONObject()
                            .put("number", s + 1)
                            .put("currentEp", 0)
                            .put("totalEp", 1)
                            .put(
                                "episodes",
                                JSONArray(
                                    List(if (s == 0) 6_000 else 0) { e ->
                                        JSONObject()
                                            .put("number", e + 1)
                                            .put("uri", "content://x/$e")
                                            .put("displayName", "ep$e")
                                    }
                                )
                            )
                    }
                )
            )
            .put(
                "episodeRatings",
                JSONObject().apply { repeat(11_000) { put("S1E$it", 5) } }
            )
            .put(
                "episodeNotes",
                JSONObject().apply { repeat(11_000) { put("S1E$it", "note") } }
            )
            .put(
                "seasonRatings",
                JSONObject().apply { repeat(1_500) { put("S$it", 4) } }
            )
        val parsed = repo.parseBackupJson(
            JSONObject().put("version", 4).put("items", JSONArray().put(item)).toString()
        )
        val restored = parsed.payload.items.single()
        assertEquals(BackupDataCaps.MAX_TAGS, restored.tags.size)
        assertEquals(BackupDataCaps.MAX_ALT_TITLES, restored.altTitles.size)
        assertEquals(BackupDataCaps.MAX_LISTS, restored.lists.size)
        assertEquals(BackupDataCaps.MAX_SEASONS, restored.seasons.size)
        assertEquals(
            BackupDataCaps.MAX_EPISODE_FILES_PER_SEASON,
            restored.seasons.first().episodes.size
        )
        assertEquals(BackupDataCaps.MAX_EPISODE_RATINGS, restored.episodeRatings.size)
        assertEquals(BackupDataCaps.MAX_EPISODE_NOTES, restored.episodeNotes.size)
        assertEquals(BackupDataCaps.MAX_SEASON_RATINGS, restored.seasonRatings.size)
    }

    @Test
    fun `giant timestamps degrade instead of crashing`() {
        val json = """{"version":4,"items":[{"id":"1","title":"T","type":"Series",
            "status":"ComingSoon","poster":"","releaseDate":${Long.MAX_VALUE},
            "nextAirAt":${Long.MAX_VALUE},"lastAiredAt":${Long.MAX_VALUE},
            "airingCheckedAt":${Long.MAX_VALUE},"updatedAt":${Long.MAX_VALUE}}]}"""
        val item = repo.parseBackupJson(json).payload.items.single()
        assertNull(item.releaseDate)
        assertNull(item.nextAirAt)
        assertNull(item.lastAiredAt)
        assertEquals(0L, item.airingCheckedAt)
        val now = System.currentTimeMillis()
        assertTrue(item.updatedAt in 1..now + WatchHistoryRules.MAX_FUTURE_SKEW_MS)
    }

    @Test
    fun `future history events beyond clock skew are dropped, count is capped`() {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        fun event(watchedAt: Long, count: Int = 1) =
            """{"itemId":"a","title":"T","type":"Series","season":1,"episode":1,"count":$count,"watchedAt":$watchedAt}"""
        val json = """{"version":4,"items":[${itemJson("1")}],"history":[
            ${event(Long.MAX_VALUE)},
            ${event(now + 30 * day)},
            ${event(now + day, count = Int.MAX_VALUE)},
            ${event(now)}
        ]}"""
        val history = repo.parseBackupJson(json).payload.history!!
        assertEquals(2, history.size)
        assertEquals(BackupDataCaps.MAX_EVENT_COUNT, history.maxOf { it.count })
    }

    @Test
    fun `numeric fields are clamped to sane ranges`() {
        val json = """{"version":4,"items":[{"id":"1","title":"T","type":"Series",
            "status":"Watching","poster":"","season":${Int.MAX_VALUE},
            "currentEp":${Int.MAX_VALUE},"totalEp":${Int.MAX_VALUE},
            "rewatchCount":${Int.MAX_VALUE},"episodeDurationMin":${Int.MAX_VALUE},
            "nextEpisode":${Int.MAX_VALUE},"seasons":[{"number":${Int.MAX_VALUE},
            "currentEp":${Int.MAX_VALUE},"totalEp":${Int.MAX_VALUE},
            "episodes":[{"number":${Int.MAX_VALUE},"uri":"content://x","displayName":"e"}]}]}]}"""
        val item = repo.parseBackupJson(json).payload.items.single()
        assertEquals(BackupDataCaps.MAX_SEASON_NUMBER, item.season)
        assertEquals(BackupDataCaps.MAX_EPISODE_NUMBER, item.currentEp)
        assertEquals(BackupDataCaps.MAX_EPISODE_NUMBER, item.totalEp)
        assertEquals(BackupDataCaps.MAX_REWATCH_COUNT, item.rewatchCount)
        assertEquals(BackupDataCaps.MAX_EPISODE_DURATION_MIN, item.episodeDurationMin)
        assertNull(item.nextEpisode)
        val season = item.seasons.single()
        assertEquals(BackupDataCaps.MAX_SEASON_NUMBER, season.number)
        assertEquals(BackupDataCaps.MAX_EPISODE_NUMBER, season.totalEp)
        assertEquals(
            BackupDataCaps.MAX_EPISODE_NUMBER,
            season.episodes.single().number
        )
    }

    @Test
    fun `a normal backup parses unchanged`() {
        val release = 1_686_787_200_000L // 2023-06-15
        val json = """{"version":4,"items":[{"id":"1","title":"T","type":"Series",
            "status":"Watching","poster":"","season":2,"currentEp":3,"totalEp":12,
            "releaseDate":$release,"tags":["anime"],"lists":["faves"],
            "altTitles":["Alt"],"rewatchCount":2,"episodeDurationMin":24}]}"""
        val item = repo.parseBackupJson(json).payload.items.single()
        assertEquals(2, item.season)
        assertEquals(3, item.currentEp)
        assertEquals(12, item.totalEp)
        assertEquals(release, item.releaseDate)
        assertEquals(listOf("anime"), item.tags)
        assertEquals(listOf("faves"), item.lists)
        assertEquals(listOf("Alt"), item.altTitles)
        assertEquals(2, item.rewatchCount)
        assertEquals(24, item.episodeDurationMin)
    }
}
