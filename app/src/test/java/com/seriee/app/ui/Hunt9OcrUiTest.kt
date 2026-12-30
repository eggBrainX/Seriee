package com.seriee.app.ui

import com.seriee.app.data.MediaType
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.ScreenshotOcr
import com.seriee.app.data.ScreenshotTitles
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hunt 9 OCR/UI fixes: pure helpers behind H5, M4, M6, M13, M14, LOW. */
class Hunt9OcrUiTest {

    @Test
    fun ocrUpscaleCapsExtremeAspectBitmaps() {
        // H5 repro: a 140x1600 tap-crop scaled to 1600 wide used to
        // allocate 1600x18285 (~117MB).
        val (w, h) = ScreenshotOcr.cappedOcrSize(140, 1600, 1600)
        assertTrue("height $h over cap", h <= 2400)
        assertTrue("pixels ${w.toLong() * h} over cap", w.toLong() * h <= 4_100_000L)
        // Normal poster crop still upscales toward the target.
        val (pw, ph) = ScreenshotOcr.cappedOcrSize(800, 1200, 1600)
        assertEquals(1600, pw)
        assertEquals(2400, ph)
        // Degenerate input never returns zero/negative.
        assertEquals(1 to 1, ScreenshotOcr.cappedOcrSize(0, -5, 1600))
    }

    @Test
    fun ocrTapFractionAccountsForLetterbox() {
        // Tall image in a wide, short preview: Fit letterboxes left/right.
        val centre = ocrTapFraction(400, 200, 100, 400, 200f, 100f)
        assertEquals(0.5f, centre!!.first, 0.001f)
        assertEquals(0.5f, centre.second, 0.001f)
        // Top of the shown image maps to y=0, not the container fraction.
        val top = ocrTapFraction(400, 200, 100, 400, 200f, 0f)
        assertEquals(0f, top!!.second, 0.001f)
        // Taps in the letterbox bars are ignored.
        assertNull(ocrTapFraction(400, 200, 100, 400, 10f, 100f))
        assertNull(ocrTapFraction(0, 200, 100, 400, 10f, 100f))
    }

    @Test
    fun navSlotsKeepMinimumTouchWidths() {
        // 360dp phone: ~256dp inner bar after padding/reserve.
        val weights = floatArrayOf(1.55f, 1f, 1.45f, 1f, 1f)
        val mins = floatArrayOf(48f, 48f, 58f, 48f, 48f)
        val widths = navSlotWidthsPx(256f, weights, mins)
        assertEquals(256f, widths.sum(), 0.01f)
        widths.forEachIndexed { i, w ->
            assertTrue("slot $i width $w below minimum ${mins[i]}", w >= mins[i] - 0.01f)
        }
        // Wider bar: remainder follows the weights (active widest tab).
        val wide = navSlotWidthsPx(600f, weights, mins)
        assertTrue(wide[0] > wide[1])
        assertEquals(600f, wide.sum(), 0.01f)
        // Impossibly narrow: minimums scale down, total still fits.
        val narrow = navSlotWidthsPx(200f, weights, mins)
        assertEquals(200f, narrow.sum(), 0.01f)
    }

    @Test
    fun calendarMonthSelectionMovesWithMonth() {
        val today = LocalDate.of(2026, 12, 30)
        // Browsing to January keeps the day-of-month (clamped).
        assertEquals(
            LocalDate.of(2027, 1, 30),
            calendarMonthSelection(YearMonth.of(2027, 1), today, today),
        )
        assertEquals(
            LocalDate.of(2027, 2, 28),
            calendarMonthSelection(
                YearMonth.of(2027, 2), LocalDate.of(2027, 1, 31), today,
            ),
        )
        // Never before today.
        assertEquals(
            today,
            calendarMonthSelection(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 1), today),
        )
    }

    private fun hit(id: String, title: String, year: String) = MetadataResult(
        source = "AniList",
        sourceId = id,
        title = title,
        posterUrl = "",
        description = "",
        tags = emptyList(),
        seasonEpisodeCounts = listOf(12),
        streamCandidates = emptyList(),
        year = year,
        type = MediaType.Series,
    )

    @Test
    fun discoverIdentityDistinguishesBlankIds() {
        val a = hit("", "Moon Harbor", "2024")
        val b = hit("", "Star Ferry", "2024")
        assertTrue(discoverIdentityKey(a) != discoverIdentityKey(b))
        assertEquals(discoverIdentityKey(a), discoverIdentityKey(a.copy()))
    }

    @Test
    fun reviewKeepsSameTitleRemakesFromDifferentYears() {
        val ranked = ScreenshotTitles.rankCandidates(
            "Moon Harbor",
            listOf(
                hit("1", "Moon Harbor", "1998"),
                hit("2", "Moon Harbor", "2024"),
                hit("3", "Moon Harbor", "2024"),
            ),
        )
        assertEquals(listOf("1998", "2024"), ranked.map { it.hit.year }.sorted())
    }
}
