package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
}
