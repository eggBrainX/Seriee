package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Schedule precision in storage/backup JSON: month-year/TBA rows
 * persist no timestamp, old backups read a dateless Coming Soon
 * title as TBA, and a planted timestamp on a month-year row is
 * dropped instead of becoming a fake exact date. Fictional titles.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryScheduleTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun repo() = SerieeRepository(context)

    @Test
    fun `month-year and TBA schedules round-trip without a date`() {
        val month = MediaItem(
            id = "1", title = "Moonlit Harbor", type = MediaType.Series,
            status = WatchStatus.ComingSoon, poster = "",
            schedulePrecision = SchedulePrecision.MonthYear,
            releaseYear = 2027, releaseMonth = 9,
            scheduleManual = true, scheduleCheckedAt = 1_795_700_000_000,
        )
        val tba = MediaItem(
            id = "2", title = "Paper Comet", type = MediaType.Movie,
            status = WatchStatus.ComingSoon, poster = "",
            schedulePrecision = SchedulePrecision.Tba, releaseYear = 2028,
        )
        val repo = repo()
        repo.saveItems(listOf(month, tba))
        assertEquals(listOf(month, tba), repo.loadItems())
    }

    @Test
    fun `old backup coming soon without a date reads as TBA`() {
        val json = """{"version":4,"items":[{"id":"1","title":"Moonlit Harbor","type":"Series","status":"ComingSoon","poster":"","releaseDate":-1,"reminderEnabled":true,"updatedAt":1}]}"""
        val item = repo().importBackupJson(json).items.single()
        assertEquals(SchedulePrecision.Tba, item.schedulePrecision)
        assertNull(item.releaseDate)
        // No instant to remind at.
        assertFalse(item.reminderEnabled)
    }

    @Test
    fun `old backup exact date stays exact`() {
        val json = """{"version":4,"items":[{"id":"1","title":"Moonlit Harbor","type":"Series","status":"ComingSoon","poster":"","releaseDate":1795788000000,"reminderEnabled":true,"updatedAt":1}]}"""
        val item = repo().importBackupJson(json).items.single()
        assertEquals(SchedulePrecision.Exact, item.schedulePrecision)
        assertEquals(1_795_788_000_000L, item.releaseDate)
        assertTrue(item.reminderEnabled)
    }

    @Test
    fun `planted timestamp on a month-year row is dropped`() {
        val json = """{"version":4,"items":[{"id":"1","title":"Moonlit Harbor","type":"Series","status":"ComingSoon","poster":"","releaseDate":1795788000000,"schedulePrecision":"MonthYear","releaseYear":2027,"releaseMonth":9,"scheduleManual":true,"reminderEnabled":true,"updatedAt":1}]}"""
        val item = repo().importBackupJson(json).items.single()
        assertEquals(SchedulePrecision.MonthYear, item.schedulePrecision)
        assertNull(item.releaseDate)
        assertEquals(2027, item.releaseYear)
        assertEquals(9, item.releaseMonth)
        assertTrue(item.scheduleManual)
        assertFalse(item.reminderEnabled)
    }

    @Test
    fun `exported month-year row carries no fake date for older builds`() {
        val month = MediaItem(
            id = "1", title = "Moonlit Harbor", type = MediaType.Series,
            status = WatchStatus.ComingSoon, poster = "",
            // In-memory inconsistency must not reach the file.
            releaseDate = 1_795_788_000_000,
            schedulePrecision = SchedulePrecision.MonthYear,
            releaseYear = 2027, releaseMonth = 9,
        )
        val json = repo().exportBackupJson(listOf(month), emptyList())
        assertTrue(json.contains("\"schedulePrecision\": \"MonthYear\""))
        assertTrue(json.contains("\"releaseDate\": -1"))
        val restored = repo().importBackupJson(json).items.single()
        assertNull(restored.releaseDate)
        assertEquals(SchedulePrecision.MonthYear, restored.schedulePrecision)
    }
}
