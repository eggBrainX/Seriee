package com.seriee.app.data

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LoadingProgressTest {

    @Test
    fun `percent and fraction clamp and handle unknown totals`() {
        assertEquals(0, progressPercent(0, 0))
        assertEquals(0, progressPercent(5, -1))
        assertEquals(50, progressPercent(1, 2))
        assertEquals(100, progressPercent(9, 2))
        assertEquals(0, progressPercent(-3, 10))
        assertEquals(0f, progressFraction(3, 0), 0.001f)
        assertEquals(0.25f, progressFraction(1, 4), 0.001f)
        assertEquals(1f, progressFraction(8, 4), 0.001f)
    }

    @Test
    fun `transfer rate stays unknown until the window is measurable`() {
        val tracker = TransferRateTracker()
        val first = tracker.sample(doneBytes = 1_000, totalBytes = 10_000, nowMs = 0)
        assertNull(first.bytesPerSecond)
        assertNull(first.etaSeconds)
        assertEquals(10, first.percent)

        // 100 ms later is still too early to promise a rate.
        val early = tracker.sample(doneBytes = 2_000, totalBytes = 10_000, nowMs = 100)
        assertNull(early.bytesPerSecond)
        assertNull(early.etaSeconds)
    }

    @Test
    fun `transfer rate and eta come from the average since first sample`() {
        val tracker = TransferRateTracker()
        tracker.sample(doneBytes = 0, totalBytes = 10_000, nowMs = 0)
        // 5,000 bytes in 1 s -> 5,000 B/s, 5,000 left -> about 1 s.
        val sample = tracker.sample(doneBytes = 5_000, totalBytes = 10_000, nowMs = 1_000)
        assertEquals(5_000.0, sample.bytesPerSecond!!, 0.001)
        assertEquals(1L, sample.etaSeconds)
        assertEquals(50, sample.percent)
        assertEquals(0.5f, sample.fraction, 0.001f)

        val done = tracker.sample(doneBytes = 10_000, totalBytes = 10_000, nowMs = 2_000)
        assertEquals(0L, done.etaSeconds)
        assertEquals(100, done.percent)
    }

    @Test
    fun `pdf progress percent follows pages not titles`() {
        val progress = PdfExportProgress(
            pagesDone = 3, pagesTotal = 12, titlesDone = 40, titlesTotal = 100
        )
        assertEquals(25, progress.percent)
        assertEquals(0.25f, progress.fraction, 0.001f)
        assertEquals(0, PdfExportProgress(0, 0, 0, 0).percent)
    }

    private fun item(id: String) = MediaItem(
        id = id,
        title = id,
        type = MediaType.Series,
        status = WatchStatus.PlanToWatch,
        poster = "",
        source = "AniList",
        sourceId = id
    )

    @Test
    fun `merge and replace report entry progress to completion`() {
        val imported = listOf(item("a"), item("b"), item("c"))
        val mergeProgress = mutableListOf<Pair<Int, Int>>()
        ImportMapper.merge(imported, emptyList()) { done, total ->
            mergeProgress += done to total
        }
        assertEquals(listOf(0 to 3, 1 to 3, 2 to 3, 3 to 3), mergeProgress)

        val replaceProgress = mutableListOf<Pair<Int, Int>>()
        ImportMapper.replace(imported) { done, total ->
            replaceProgress += done to total
        }
        assertEquals(listOf(0 to 3, 1 to 3, 2 to 3, 3 to 3), replaceProgress)
    }

    @Test
    fun `loading theme kind follows the active theme family`() {
        fun kind(
            metro: Boolean = false, cyber: Boolean = false,
            neo: Boolean = false, glass: Boolean = false,
            liquid: Boolean = false
        ) = loadingThemeKind(metro, cyber, neo, glass, liquid)
        assertEquals(LoadingThemeKind.Metro, kind(metro = true))
        assertEquals(LoadingThemeKind.Cyber, kind(cyber = true))
        assertEquals(LoadingThemeKind.NeoBrutalist, kind(neo = true))
        assertEquals(
            LoadingThemeKind.Liquid, kind(glass = true, liquid = true)
        )
        // Frost is matte glass: glass without the liquid lens/drift.
        assertEquals(LoadingThemeKind.Frost, kind(glass = true))
        assertEquals(LoadingThemeKind.Glass, kind())
        // Structural themes win over glass flags if both ever appear.
        assertEquals(
            LoadingThemeKind.Metro, kind(metro = true, glass = true)
        )
        assertEquals(
            LoadingThemeKind.Cyber, kind(cyber = true, liquid = true)
        )
    }

    @Test
    fun `progress callback can cancel merge before any result exists`() {
        val imported = listOf(item("a"), item("b"), item("c"))
        try {
            ImportMapper.merge(imported, emptyList()) { done, _ ->
                if (done == 1) throw CancellationException("cancelled")
            }
            fail("expected CancellationException")
        } catch (expected: CancellationException) {
            assertTrue(expected.message!!.contains("cancelled"))
        }
    }
}
