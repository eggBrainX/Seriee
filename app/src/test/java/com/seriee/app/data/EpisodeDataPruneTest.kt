package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeDataPruneTest {

    private fun item(
        type: MediaType = MediaType.Series,
        seasons: List<Season> = listOf(Season(1, 5, 12), Season(2, 3, 12))
    ) = MediaItem(
        id = "x", title = "X", type = type, status = WatchStatus.Watching,
        poster = "", seasons = seasons,
        episodeRatings = mapOf("S1E1" to 5, "S2E3" to 4, "S3E1" to 3, "S1E99" to 2, "junk" to 1),
        episodeNotes = mapOf("S1E2" to "great", "S9E9" to "orphan"),
        seasonRatings = mapOf("S1" to 5, "S3" to 4, "Sx" to 3)
    )

    @Test
    fun `prune drops ratings and notes for missing seasons and episodes`() {
        val pruned = item().pruneEpisodeData()
        assertEquals(mapOf("S1E1" to 5, "S2E3" to 4), pruned.episodeRatings)
        assertEquals(mapOf("S1E2" to "great"), pruned.episodeNotes)
        assertEquals(mapOf("S1" to 5), pruned.seasonRatings)
    }

    @Test
    fun `prune after season deletion removes that season data`() {
        val pruned = item(seasons = listOf(Season(1, 5, 12))).pruneEpisodeData()
        assertEquals(mapOf("S1E1" to 5), pruned.episodeRatings)
        assertEquals(mapOf("S1" to 5), pruned.seasonRatings)
    }

    @Test
    fun `movie keeps only S1E1 and S1`() {
        val movie = item(type = MediaType.Movie, seasons = emptyList()).copy(
            episodeRatings = mapOf("S1E1" to 5, "S1E2" to 4),
            seasonRatings = mapOf("S1" to 5, "S2" to 4)
        )
        val pruned = movie.pruneEpisodeData()
        assertEquals(mapOf("S1E1" to 5), pruned.episodeRatings)
        assertEquals(mapOf("S1" to 5), pruned.seasonRatings)
    }

    @Test
    fun `key parsing canonicalises and rejects junk`() {
        assertEquals(1 to 2, parseEpisodeKey("S01E02"))
        assertEquals(12 to 100, parseEpisodeKey("S12E100"))
        assertNull(parseEpisodeKey("S0E1"))
        assertNull(parseEpisodeKey("S1E0"))
        assertNull(parseEpisodeKey("episode-1"))
        assertNull(parseEpisodeKey("S1E2x"))
        assertEquals(3, parseSeasonKey("S03"))
        assertNull(parseSeasonKey("S3E1"))
        assertNull(parseSeasonKey("junk"))
    }
}
