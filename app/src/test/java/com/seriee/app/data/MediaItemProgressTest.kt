package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaItemProgressTest {

    @Test
    fun negativeSeasonTotalEp_doesNotCrashProgressDisplays() {
        val item = MediaItem(
            id = "corrupt-season",
            title = "Corrupt season",
            type = MediaType.Series,
            status = WatchStatus.Watching,
            poster = "",
            seasons = listOf(Season(number = 1, currentEp = 0, totalEp = -1)),
        )

        assertEquals(0, item.watchedEpisodes)
        assertEquals(1, item.totalEpisodes)
        assertEquals(0, item.percent)
        assertEquals(0f, item.fraction, 0f)
    }

    @Test
    fun percent_neverExceeds100() {
        // Issue #372: crafted/merged progress past the total clamps.
        val item = MediaItem(
            id = "over",
            title = "Over",
            type = MediaType.Series,
            status = WatchStatus.Watching,
            poster = "",
            currentEp = 30,
            totalEp = 12,
            seasons = listOf(Season(number = 1, currentEp = 30, totalEp = 12)),
        )
        assertEquals(100, item.percent)
    }
}
