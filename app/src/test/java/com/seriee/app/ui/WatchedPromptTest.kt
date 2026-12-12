package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Offline-player "Finished watching?" prompt targeting (issue #353). */
class WatchedPromptTest {

    @Test
    fun `chip prompt marks the played episode when it is unwatched`() {
        assertEquals(2 to 5, chipWatchedPromptTarget(seasonNo = 2, currentEp = 3, ep = 5))
    }

    @Test
    fun `chip prompt still offered for the unwatched final episode`() {
        assertEquals(1 to 12, chipWatchedPromptTarget(seasonNo = 1, currentEp = 11, ep = 12))
    }

    @Test
    fun `no chip prompt when rewatching an already-watched episode`() {
        assertNull(chipWatchedPromptTarget(seasonNo = 1, currentEp = 5, ep = 5))
        assertNull(chipWatchedPromptTarget(seasonNo = 1, currentEp = 5, ep = 2))
    }

    @Test
    fun `player prompt targets the next episode`() {
        assertEquals(
            2 to 4,
            playerWatchedPromptTarget(isMovie = false, seasonNo = 2, currentEp = 3, totalEp = 12)
        )
    }

    @Test
    fun `no player prompt at the last episode`() {
        assertNull(
            playerWatchedPromptTarget(isMovie = false, seasonNo = 1, currentEp = 12, totalEp = 12)
        )
    }

    @Test
    fun `unwatched movie prompts, watched movie does not`() {
        assertEquals(
            1 to 1,
            playerWatchedPromptTarget(isMovie = true, seasonNo = 1, currentEp = 0, totalEp = 1)
        )
        assertNull(
            playerWatchedPromptTarget(isMovie = true, seasonNo = 1, currentEp = 1, totalEp = 1)
        )
    }
}
