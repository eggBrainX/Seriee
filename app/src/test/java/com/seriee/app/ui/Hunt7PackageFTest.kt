package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import com.seriee.app.runStartupLoad
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Hunt7 package F: Calendar jump/hero/stale-date seams, Library
 * toolbar label fitting, and the startup post-load failure contract.
 */
class Hunt7PackageFTest {

    private fun entry(at: Long): CalendarEntry {
        val item = MediaItem(
            id = "id-$at",
            title = "Moonlit Harbor",
            type = MediaType.Series,
            status = WatchStatus.Watching,
            poster = "",
            currentEp = 2,
            totalEp = 8
        )
        return CalendarEntry(LocalDate.of(2026, 12, 22), at, item, isRelease = false)
    }

    @Test
    fun heroSkipsEpisodesThatAlreadyAiredToday() {
        val morning = entry(at = 1_000L)
        val evening = entry(at = 9_000L)
        // Everything in the past: no hero, not a 0-minute countdown.
        assertNull(nextCalendarEntry(listOf(morning), now = 5_000L))
        assertNull(nextCalendarEntry(emptyList(), now = 5_000L))
        // First future entry wins; exactly-now still counts as next.
        assertEquals(evening, nextCalendarEntry(listOf(morning, evening), now = 5_000L))
        assertEquals(evening, nextCalendarEntry(listOf(morning, evening), now = 9_000L))
    }

    @Test
    fun fixedItemCountIncludesLoadingRow() {
        // header + controls + week strip
        assertEquals(3, calendarFixedItemCount(hasHero = false, loading = false))
        assertEquals(4, calendarFixedItemCount(hasHero = true, loading = false))
        // The loading row shifts every day section by one (D4).
        assertEquals(4, calendarFixedItemCount(hasHero = false, loading = true))
        assertEquals(5, calendarFixedItemCount(hasHero = true, loading = true))
    }

    @Test
    fun selectionFromAnotherDayIsStale() {
        val today = LocalDate.of(2026, 12, 22)
        assertFalse(calendarSelectionStale("2026-12-22", today))
        assertTrue(calendarSelectionStale("2026-12-21", today))
        assertTrue(calendarSelectionStale("2026-12-23", today))
        assertTrue(calendarSelectionStale("not-a-date", today))
        assertTrue(calendarSelectionStale("", today))
    }

    @Test
    fun toolbarLabelsDropOnlyWhenTheyCannotFit() {
        // Normal phone width, normal font: both labels (Egi's order).
        assertEquals(true to true, libraryToolbarLabels(360f, 1.0f))
        // 125% display size (~288dp logical): neither label fits.
        assertEquals(false to false, libraryToolbarLabels(288f, 1.0f))
        // Narrow but not tiny: Tools stays labelled, View drops.
        assertEquals(false to true, libraryToolbarLabels(320f, 1.0f))
        // Large font on a wide screen: View drops at 1.3, Tools at 1.6.
        assertEquals(false to true, libraryToolbarLabels(400f, 1.3f))
        assertEquals(false to false, libraryToolbarLabels(400f, 2.0f))
    }

    @Test
    fun startupPostLoadFailureLandsOnRetryState() = runBlocking {
        var failed = false
        var loaded: String? = null
        runStartupLoad(
            load = { "library" },
            onSuccess = {
                loaded = it
                throw IllegalStateException("prefs blew up after load")
            },
            onFailure = { failed = true }
        )
        assertEquals("library", loaded)
        assertTrue(failed)
    }

    @Test
    fun startupPostLoadCancellationStillPropagates() = runBlocking {
        var failed = false
        try {
            runStartupLoad(
                load = { "library" },
                onSuccess = { throw CancellationException("scope gone") },
                onFailure = { failed = true }
            )
            fail("cancellation must propagate")
        } catch (expected: CancellationException) {
            // expected
        }
        assertFalse(failed)
    }
}
