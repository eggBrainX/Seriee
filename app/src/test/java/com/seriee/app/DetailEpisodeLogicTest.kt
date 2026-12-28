package com.seriee.app

import com.seriee.app.data.EpisodeFile
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.attachEpisodeFile
import com.seriee.app.data.episodePageIndexFor
import com.seriee.app.data.episodeRangePages
import com.seriee.app.data.nextUnwatchedEpisode
import com.seriee.app.ui.detailEpisodeProgressFraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class DetailEpisodeLogicTest {

    private fun item(seasons: List<Season>) = MediaItem(
        id = "1",
        title = "Glass Garden",
        type = MediaType.Series,
        status = WatchStatus.Watching,
        poster = "",
        seasons = seasons
    )

    @Test
    fun nextUnwatchedIsCurrentPlusOne() {
        assertEquals(18, nextUnwatchedEpisode(Season(1, currentEp = 17, totalEp = 20)))
        assertEquals(1, nextUnwatchedEpisode(Season(1, currentEp = 0, totalEp = 20)))
    }

    @Test
    fun nextUnwatchedNullWhenSeasonFinishedOrEmpty() {
        assertNull(nextUnwatchedEpisode(Season(1, currentEp = 20, totalEp = 20)))
        assertNull(nextUnwatchedEpisode(Season(1, currentEp = 0, totalEp = 0)))
    }

    @Test
    fun rangePagesSplitEveryFifty() {
        assertEquals(listOf(1..20), episodeRangePages(20))
        assertEquals(listOf(1..50, 51..100, 101..120), episodeRangePages(120))
        assertEquals(emptyList<IntRange>(), episodeRangePages(0))
    }

    @Test
    fun pageIndexFindsContainingRange() {
        assertEquals(0, episodePageIndexFor(17, 120))
        assertEquals(1, episodePageIndexFor(51, 120))
        assertEquals(2, episodePageIndexFor(120, 120))
        assertEquals(2, episodePageIndexFor(999, 120))
        assertEquals(0, episodePageIndexFor(1, 0))
    }

    @Test
    fun detailProgressFractionClamps() {
        assertEquals(0f, detailEpisodeProgressFraction(0, 220), 0.001f)
        assertEquals(0.5f, detailEpisodeProgressFraction(110, 220), 0.001f)
        assertEquals(1f, detailEpisodeProgressFraction(999, 220), 0.001f)
        assertEquals(0f, detailEpisodeProgressFraction(5, 0), 0.001f)
    }

    @Test
    fun attachAddsFileToEpisodeOnly() {
        val base = item(
            listOf(
                Season(1, currentEp = 17, totalEp = 20),
                Season(2, currentEp = 0, totalEp = 10)
            )
        )
        val updated = attachEpisodeFile(base, 1, 18, "content://x/18", "ep18.mp4")
        assertEquals(
            listOf(EpisodeFile(18, "content://x/18", "ep18.mp4")),
            updated.seasons[0].episodes
        )
        assertEquals(emptyList<EpisodeFile>(), updated.seasons[1].episodes)
        assertEquals(17, updated.seasons[0].currentEp)
    }

    @Test
    fun attachReplacesExistingFileForSameEpisode() {
        val base = item(
            listOf(
                Season(
                    1, currentEp = 17, totalEp = 20,
                    episodes = listOf(EpisodeFile(18, "content://old", "old.mp4"))
                )
            )
        )
        val updated = attachEpisodeFile(base, 1, 18, "content://new", "new.mp4")
        assertEquals(
            listOf(EpisodeFile(18, "content://new", "new.mp4")),
            updated.seasons[0].episodes
        )
    }

    @Test
    fun attachUnknownSeasonOrBlankUriIsNoOp() {
        val base = item(listOf(Season(1, currentEp = 0, totalEp = 20)))
        assertSame(base, attachEpisodeFile(base, 9, 1, "content://x", "x.mp4"))
        assertSame(base, attachEpisodeFile(base, 1, 1, " ", "x.mp4"))
        assertSame(base, attachEpisodeFile(base, 1, 0, "content://x", "x.mp4"))
    }
}
