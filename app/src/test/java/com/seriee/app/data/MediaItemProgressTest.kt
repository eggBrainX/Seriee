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
}
