package com.seriee.app.ui

import com.seriee.app.data.EpisodeFile
import org.junit.Assert.assertEquals
import org.junit.Test

/** Issue #281: orphan episode files must not be saved unreachable. */
class MediaFormOrphanEpisodesTest {

    private fun f(n: Int) = EpisodeFile(n, "content://$n", "ep$n.mkv")

    @Test
    fun `E0 and above-total entries are pruned, valid ones kept`() {
        val episodes = mapOf(0 to f(0), 1 to f(1), 12 to f(12), 13 to f(13))
        assertEquals(mapOf(1 to f(1), 12 to f(12)), pruneOrphanEpisodes(episodes, 12))
    }

    @Test
    fun `shrinking the total prunes the tail`() {
        val episodes = (1..24).associateWith { f(it) }
        assertEquals((1..12).toSet(), pruneOrphanEpisodes(episodes, 12).keys)
    }
}
