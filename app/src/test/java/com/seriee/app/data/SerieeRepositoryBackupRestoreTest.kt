package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Issue #89: one malformed item entry in a backup must not fail the whole
 * restore — items get the same per-entry skip policy history already had.
 * The parse also counts every dropped entry (malformed / duplicate) where it
 * is dropped, so the restore result can report it instead of staying silent.
 *
 * Boundary: only entries that are not JSON objects count as malformed.
 * Object entries with individually invalid fields are repaired by
 * [SerieeRepository.fromJson] (fresh id when missing/blank, default
 * type/status, clamped numbers, malformed seasons dropped) and restore
 * normally — they are not counted as skipped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryBackupRestoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repo = SerieeRepository(context)

    private fun itemJson(id: String) =
        """{"id":"$id","title":"T$id","type":"Series","status":"Watching","poster":""}"""

    @Test
    fun `one malformed item entry does not fail the restore`() {
        val json = """{"version":4,"items":[${itemJson("1")},"oops",${itemJson("2")}]}"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(listOf("1", "2"), parsed.payload.items.map { it.id })
        assertEquals(1, parsed.skippedMalformedItems)
        assertEquals(0, parsed.skippedDuplicateItems)
    }

    @Test
    fun `malformed entry first is counted and skipped`() {
        val json = """{"version":4,"items":["oops",${itemJson("1")},${itemJson("2")}]}"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(listOf("1", "2"), parsed.payload.items.map { it.id })
        assertEquals(1, parsed.skippedMalformedItems)
        assertEquals(0, parsed.skippedDuplicateItems)
    }

    @Test
    fun `malformed entry last is counted and skipped`() {
        val json = """{"version":4,"items":[${itemJson("1")},${itemJson("2")},"oops"]}"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(listOf("1", "2"), parsed.payload.items.map { it.id })
        assertEquals(1, parsed.skippedMalformedItems)
        assertEquals(0, parsed.skippedDuplicateItems)
    }

    @Test
    fun `multiple malformed entries are all counted`() {
        // null, a nested array and a bare number are all "not a JSON object".
        val json = """{"version":4,"items":[null,${itemJson("1")},[1,2],42,${itemJson("2")}]}"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(listOf("1", "2"), parsed.payload.items.map { it.id })
        assertEquals(3, parsed.skippedMalformedItems)
        assertEquals(0, parsed.skippedDuplicateItems)
    }

    @Test
    fun `duplicate ids are counted and the first entry wins`() {
        val dupe = """{"id":"1","title":"Second copy","type":"Series","status":"Watching","poster":""}"""
        val json = """{"version":4,"items":[${itemJson("1")},$dupe,${itemJson("2")}]}"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(listOf("1", "2"), parsed.payload.items.map { it.id })
        assertEquals("T1", parsed.payload.items.first { it.id == "1" }.title)
        assertEquals(0, parsed.skippedMalformedItems)
        assertEquals(1, parsed.skippedDuplicateItems)
    }

    @Test
    fun `legacy array backup skips malformed item entries`() {
        val json = """[${itemJson("1")},42,${itemJson("2")}]"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(listOf("1", "2"), parsed.payload.items.map { it.id })
        assertNull(parsed.payload.history)
        assertEquals(1, parsed.skippedMalformedItems)
        assertEquals(0, parsed.skippedDuplicateItems)
    }

    @Test
    fun `legacy array backup counts duplicates`() {
        val json = """[${itemJson("1")},${itemJson("1")},${itemJson("2")}]"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(listOf("1", "2"), parsed.payload.items.map { it.id })
        assertEquals(0, parsed.skippedMalformedItems)
        assertEquals(1, parsed.skippedDuplicateItems)
    }

    @Test
    fun `all valid backup restores everything`() {
        val json = """{"version":4,"items":[${itemJson("1")},${itemJson("2")}],""" +
            """"history":[{"itemId":"1","title":"T1","type":"Series","season":1,"episode":3,"count":1,"watchedAt":1000}]}"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(listOf("1", "2"), parsed.payload.items.map { it.id })
        assertEquals(1, parsed.payload.history?.size)
        assertEquals(3, parsed.payload.history?.single()?.episode)
        assertEquals(0, parsed.skippedMalformedItems)
        assertEquals(0, parsed.skippedDuplicateItems)
    }

    @Test
    fun `history still skips malformed entries`() {
        val json = """{"version":4,"items":[${itemJson("1")}],""" +
            """"history":["oops",{"itemId":"1","title":"T1","type":"Series","season":1,"episode":3,"count":1,"watchedAt":1000}]}"""
        val payload = repo.parseBackupJson(json).payload
        assertEquals(listOf("1"), payload.items.map { it.id })
        assertEquals(1, payload.history?.size)
    }

    @Test
    fun `backup without history field parses history as absent`() {
        // Issue #157: absent must stay distinguishable from explicitly
        // empty so restore can keep the current history (like streak).
        val json = """{"version":2,"items":[${itemJson("1")}]}"""
        assertNull(repo.parseBackupJson(json).payload.history)
    }

    @Test
    fun `backup with explicit empty history parses as empty not absent`() {
        val json = """{"version":4,"items":[${itemJson("1")}],"history":[]}"""
        val history = repo.parseBackupJson(json).payload.history
        assertTrue(history != null && history.isEmpty())
    }

    @Test
    fun `object entry with invalid fields is repaired not skipped`() {
        // Missing id, unknown type/status, out-of-range totalEp, malformed
        // nested seasons: fromJson repairs all of these, so the entry
        // restores and neither skip counter moves.
        val broken = """{"title":"Broken","type":"Bogus","status":"Nope","poster":"","totalEp":-5,"seasons":[42]}"""
        val json = """{"version":4,"items":[$broken,${itemJson("2")}]}"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(2, parsed.payload.items.size)
        val repaired = parsed.payload.items.first { it.title == "Broken" }
        assertTrue(repaired.id.isNotBlank())
        assertEquals(MediaType.Series, repaired.type)
        assertEquals(WatchStatus.Watching, repaired.status)
        assertEquals(1, repaired.totalEp)
        assertTrue(repaired.seasons.isEmpty())
        assertEquals(0, parsed.skippedMalformedItems)
        assertEquals(0, parsed.skippedDuplicateItems)
    }

    @Test
    fun `missing or non-array items fails the parse instead of reading as empty`() {
        // Structural damage must not hand replace-restore an empty library.
        assertThrows(IllegalArgumentException::class.java) {
            repo.parseBackupJson("{\"version\":4}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            repo.parseBackupJson("{\"version\":4,\"items\":{}}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            repo.parseBackupJson("{\"version\":4,\"items\":null}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            repo.parseBackupJson("{\"version\":4,\"items\":[42,\"oops\"]}")
        }
        // An explicitly empty array is a legitimate empty-library backup.
        assertTrue(repo.parseBackupJson("{\"version\":4,\"items\":[]}")
            .payload.items.isEmpty())
    }

    @Test
    fun `non-array history fails and malformed history entries are counted`() {
        assertThrows(IllegalArgumentException::class.java) {
            repo.parseBackupJson(
                "{\"version\":4,\"items\":[${itemJson("1")}],\"history\":{}}"
            )
        }
        val now = System.currentTimeMillis()
        val parsed = repo.parseBackupJson(
            "{\"version\":4,\"items\":[${itemJson("1")}],\"history\":[" +
                "\"oops\"," +
                "{\"itemId\":\"1\",\"title\":\"T\",\"watchedAt\":$now}," +
                "{\"itemId\":\"1\",\"title\":\"T\",\"watchedAt\":$now}," +
                "{\"itemId\":\"\",\"watchedAt\":$now}]}"
        )
        assertEquals(1, parsed.payload.history?.size)
        // One non-object, one duplicate tuple, one blank itemId.
        assertEquals(3, parsed.skippedHistoryEntries)
    }

    @Test
    fun `all-malformed history is absent not authoritative empty`() {
        val parsed = repo.parseBackupJson(
            "{\"version\":4,\"items\":[${itemJson("1")}],\"history\":[\"oops\",42]}"
        )
        assertNull(parsed.payload.history)
        assertEquals(2, parsed.skippedHistoryEntries)
    }

    @Test
    fun `field strings are capped and updatedAt is not trusted from the future`() {
        val long = "x".repeat(20_000)
        val future = System.currentTimeMillis() + 86_400_000L
        val item = repo.parseBackupJson(
            "{\"version\":4,\"items\":[{\"id\":\"1\",\"title\":\"$long\"," +
                "\"poster\":\"$long\",\"description\":\"$long\"," +
                "\"streamUrl\":\"$long\",\"videoPath\":\"$long\"," +
                "\"source\":\"$long\",\"tags\":[\"$long\"]," +
                "\"lists\":[\"$long\"],\"altTitles\":[\"$long\"]," +
                "\"updatedAt\":$future," +
                "\"seasons\":[{\"number\":1,\"episodes\":[" +
                "{\"number\":1,\"displayName\":\"$long\"}]}]}]}"
        ).payload.items.single()
        assertEquals(BackupDataCaps.MAX_TITLE_CHARS, item.title.length)
        assertEquals(BackupDataCaps.MAX_URL_CHARS, item.poster.length)
        assertEquals(BackupDataCaps.MAX_DESCRIPTION_CHARS, item.description.length)
        assertEquals(BackupDataCaps.MAX_URL_CHARS, item.streamUrl.length)
        assertEquals(BackupDataCaps.MAX_PATH_CHARS, item.videoPath.length)
        assertEquals(BackupDataCaps.MAX_SOURCE_CHARS, item.source.length)
        assertEquals(BackupDataCaps.MAX_TAG_CHARS, item.tags.single().length)
        assertEquals(BackupDataCaps.MAX_LIST_CHARS, item.lists.single().length)
        assertEquals(BackupDataCaps.MAX_ALT_TITLE_CHARS, item.altTitles.single().length)
        assertEquals(
            BackupDataCaps.MAX_EPISODE_NAME_CHARS,
            item.seasons.single().episodes.single().displayName.length
        )
        assertTrue(item.updatedAt <= System.currentTimeMillis())
        // Missing updatedAt is oldest, so it cannot win a merge as "newest".
        val missing = repo.parseBackupJson(
            "{\"version\":4,\"items\":[${itemJson("2")}]}"
        ).payload.items.single()
        assertEquals(0L, missing.updatedAt)
    }

    @Test
    fun `long tombstone keys survive parse within the raised cap`() {
        val altTitle = "a".repeat(500)
        val item = repo.parseBackupJson(
            "{\"version\":4,\"items\":[{\"id\":\"1\",\"title\":\"T\"," +
                "\"deletedFields\":{\"altTitle:$altTitle\":1000}}]}"
        ).payload.items.single()
        assertEquals(setOf("altTitle:$altTitle"), item.deletedFields.keys)
    }

    @Test
    fun `importBackupJson does not apply the backup streak`() {
        // The streak travels in ParsedBackup for the caller to apply after
        // the restore commits; parsing alone must not touch stored streak.
        val json = """{"version":4,"streakDays":9,"bestStreak":12,"lastWatchDay":"2026-12-01",""" +
            """"watchDays":["2026-12-01"],"items":[${itemJson("1")}]}"""
        assertEquals(9, repo.parseBackupJson(json).streak?.days)
        val payload = repo.importBackupJson(json)
        assertEquals(listOf("1"), payload.items.map { it.id })
        assertEquals(0, repo.loadStreakDays())
    }

    @Test
    fun `restored streak is sanitized`() {
        // Negative/huge counts, a far-future last day and junk watch days in
        // a crafted backup must not reach storage as-is.
        val today = java.time.LocalDate.now()
        val json = """{"version":4,"streakDays":-5,"bestStreak":2147483647,""" +
            """"lastWatchDay":"${today.plusDays(365)}",""" +
            """"watchDays":["${today.minusDays(1)}","${today.plusDays(365)}","2026-13-45","junk"],""" +
            """"items":[${itemJson("1")}]}"""
        val streak = repo.parseBackupJson(json).streak
        assertEquals(0, streak?.days)
        assertEquals(StreakRules.MAX_STREAK_DAYS, streak?.best)
        assertEquals(today.toString(), streak?.lastWatchDay)
        assertEquals(setOf(today.minusDays(1).toString()), streak?.watchDays)
    }

    @Test
    fun `saveStreak sanitizes before storing`() {
        repo.saveStreak(-3, Int.MAX_VALUE, "not-a-date", setOf("junk", "2026-13-45"))
        assertEquals(0, repo.loadStreakDays())
        assertEquals(StreakRules.MAX_STREAK_DAYS, repo.loadBestStreak())
        assertEquals("", repo.loadLastWatchDay())
        assertTrue(repo.loadWatchDays().isEmpty())
    }

    // ---- Issue #170: a restore persists as one synchronous commit ----

    private fun mediaItem(id: String, ep: Int) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = ep, totalEp = 20,
    )

    @Test
    fun `linkedSeason restores from backup json`() {
        fun parse(extra: String) = repo.parseBackupJson(
            """{"version":4,"items":[{"id":"a","title":"A","type":"Series",""" +
                """"status":"Watching","poster":""$extra}]}"""
        ).payload.items.single()

        assertEquals(2, parse(""","linkedSeason":2""").linkedSeason)
        // Old backups without the key, and out-of-range values, read as unset.
        assertNull(parse("").linkedSeason)
        assertNull(parse(""","linkedSeason":-1""").linkedSeason)
        assertNull(parse(""","linkedSeason":0""").linkedSeason)
        assertNull(parse(""","linkedSeason":99999""").linkedSeason)
    }

    @Test
    fun `saveRestoredData lands items history streak and extras together`() {
        val items = listOf(mediaItem("1", 3), mediaItem("2", 5))
        val history = listOf(WatchEvent("1", "T1", MediaType.Series, 1, 3, 1, 1_000L))
        // Relative to today: sanitize() drops watch days older than the
        // 7-day heat-map window, so hardcoded dates expire (2026-12-08
        // fell out of the window on 2026-12-15 and failed this test).
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        val streak = BackupStreak(4, 9, today.toString(), setOf(yesterday.toString(), today.toString()))
        val extras = CustomThemeExtras(text = 0xFF112233L)

        assertTrue(repo.saveRestoredData(items, history, streak, extras))

        // A fresh instance reads what actually reached storage.
        val fresh = SerieeRepository(context)
        assertEquals(items.map { it.id }, fresh.loadItems().map { it.id })
        assertEquals(history, fresh.loadHistory())
        assertEquals(4, fresh.loadStreakDays())
        assertEquals(9, fresh.loadBestStreak())
        assertEquals(today.toString(), fresh.loadLastWatchDay())
        assertEquals(setOf(yesterday.toString(), today.toString()), fresh.loadWatchDays())
        assertEquals(0xFF112233L, fresh.loadCustomExtras().text)
    }

    @Test
    fun `saveRestoredData with null streak and extras leaves stored values`() {
        val streakDay = java.time.LocalDate.now().toString()
        repo.saveStreak(7, 11, streakDay, setOf(streakDay))
        repo.saveCustomExtras(CustomThemeExtras(text = 0xFF445566L))

        assertTrue(
            repo.saveRestoredData(
                listOf(mediaItem("1", 1)), emptyList(), streak = null, extras = null
            )
        )

        val fresh = SerieeRepository(context)
        assertEquals(listOf("1"), fresh.loadItems().map { it.id })
        assertEquals(emptyList<WatchEvent>(), fresh.loadHistory())
        assertEquals(7, fresh.loadStreakDays())
        assertEquals(11, fresh.loadBestStreak())
        assertEquals(0xFF445566L, fresh.loadCustomExtras().text)
    }

    @Test
    fun `saveRestoredData supersedes queued async snapshots`() {
        // A pre-restore edit still sitting in the write-behind queue must not
        // land after the restore and overwrite it (#170).
        repo.saveItemsAsync(listOf(mediaItem("old", 1)))
        repo.saveHistoryAsync(
            listOf(WatchEvent("old", "Old", MediaType.Series, 1, 1, 1, 500L))
        )

        assertTrue(
            repo.saveRestoredData(
                listOf(mediaItem("new", 2)),
                listOf(WatchEvent("new", "New", MediaType.Series, 1, 2, 1, 2_000L)),
                streak = null,
                extras = null,
            )
        )
        repo.flushPendingWrites()

        val fresh = SerieeRepository(context)
        assertEquals(listOf("new"), fresh.loadItems().map { it.id })
        assertEquals(listOf("new"), fresh.loadHistory().map { it.itemId })
    }

    @Test
    fun `future backup version and foreign appName are refused`() {
        assertThrows(IllegalArgumentException::class.java) {
            repo.parseBackupJson("""{"version":99,"appName":"Seriee","items":[]}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            repo.parseBackupJson("""{"version":4,"appName":"OtherApp","items":[]}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            repo.parseBackupJson("""{"version":"4","items":[]}""")
        }
        // Legacy backups without either field still parse, and an
        // explicitly empty items array is a valid empty library.
        assertEquals(0, repo.parseBackupJson("""{"items":[]}""").payload.items.size)
    }

    @Test
    fun `saveRestoredData refuses when library changed since snapshot`() {
        val (_, itemsVersion) = repo.loadItemsWithVersion()
        val (_, historyVersion) = repo.loadHistoryWithVersion()
        // A concurrent edit lands after the restore snapshot was taken.
        repo.saveItemsAsync(listOf(mediaItem("concurrent", 1)))
        assertThrows(RestoreConcurrentModificationException::class.java) {
            repo.saveRestoredData(
                listOf(mediaItem("restored", 1)),
                emptyList(),
                streak = null,
                extras = null,
                expectedItemsVersion = itemsVersion,
                expectedHistoryVersion = historyVersion,
            )
        }
        // The concurrent edit survives; the stale restore did not land.
        assertEquals(listOf("concurrent"), repo.loadItems().map { it.id })
    }
}
