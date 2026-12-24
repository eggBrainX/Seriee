package com.seriee.app

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import com.seriee.app.ui.ProgressSection
import com.seriee.app.ui.ProgressViewStyle
import com.seriee.app.ui.finishSeasonSteps
import com.seriee.app.ui.goalRingFraction
import com.seriee.app.ui.moveProgressSection
import com.seriee.app.ui.progressQueueOrder
import com.seriee.app.ui.progressSectionOrderFromStored
import com.seriee.app.ui.smartProgressSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressViewStylesTest {
    private fun item(
        current: Int = 0, total: Int = 8, id: String = "x",
        nextAirAt: Long? = null, lastAiredAt: Long? = null,
        status: WatchStatus = WatchStatus.Watching, duration: Int = 45
    ) = MediaItem(
        id = id, title = "Glass Garden", type = MediaType.Series, status = status,
        poster = "", currentEp = current, totalEp = total,
        nextAirAt = nextAirAt, lastAiredAt = lastAiredAt, episodeDurationMin = duration
    )
    private val now = 1_767_225_600_000L
    private val day = 86_400_000L

    @Test fun tenViewStylesCycleAndMigrate() {
        assertEquals(10, ProgressViewStyle.entries.size)
        assertEquals(ProgressViewStyle.Focus, ProgressViewStyle.Hero.next())
        assertEquals(ProgressViewStyle.Hero, ProgressViewStyle.Queue.next())
        assertEquals(ProgressViewStyle.Grid3, ProgressViewStyle.fromStored("Grid3", false))
        assertEquals(ProgressViewStyle.Compact, ProgressViewStyle.fromStored(null, true))
        assertEquals(ProgressViewStyle.Card, ProgressViewStyle.fromStored("bogus", false))
    }

    @Test fun sectionOrderParsesAndMoves() {
        val order = progressSectionOrderFromStored("Stale,Tonight,Stale,bogus")
        assertEquals(ProgressSection.entries.size, order.size)
        assertEquals(ProgressSection.Stale, order.first())
        assertEquals(order.toSet(), ProgressSection.entries.toSet())
        val moved = moveProgressSection(order, ProgressSection.Tonight, -1)
        assertEquals(ProgressSection.Tonight, moved.first())
        assertEquals(order, moveProgressSection(order, ProgressSection.Stale, -1))
    }

    @Test fun smartSectionsClassify() {
        // Finale: next aired episode is the season finale.
        assertEquals(ProgressSection.Finale, smartProgressSection(item(7, 8), now, now - day))
        // Almost done by remaining time (<=30 min of aired episodes).
        assertEquals(
            ProgressSection.AlmostDone,
            smartProgressSection(item(6, 8, duration = 12), now, now - day)
        )
        // Stale: mid-progress, last watched 14+ days ago.
        assertEquals(
            ProgressSection.Stale,
            smartProgressSection(item(2, 12), now, now - 15 * day)
        )
        assertNull(smartProgressSection(item(2, 12), now, now - 2 * day))
        assertNull(smartProgressSection(item(0, 12), now, now - 30 * day))
        assertNull(
            smartProgressSection(
                item(2, 12, status = WatchStatus.Completed), now, now - 30 * day
            )
        )
    }

    @Test fun queueOrdersByAirDateThenTitle() {
        val a = item(id = "a", nextAirAt = now + 2 * day)
        val b = item(id = "b", nextAirAt = now + day)
        val c = item(id = "c")
        assertEquals(listOf("b", "a", "c"), progressQueueOrder(listOf(a, c, b), now).map { it.id })
    }

    @Test fun finishSeasonStepsCountsAiredRemaining() {
        assertEquals(1, finishSeasonSteps(item(7, 8), now))
        assertEquals(0, finishSeasonSteps(item(8, 8), now))
    }

    @Test fun goalRingFractionClamps() {
        assertEquals(0.5f, goalRingFraction(6, 12), 0.001f)
        assertEquals(1f, goalRingFraction(20, 12), 0.001f)
        assertEquals(0f, goalRingFraction(3, 0), 0.001f)
    }
}
