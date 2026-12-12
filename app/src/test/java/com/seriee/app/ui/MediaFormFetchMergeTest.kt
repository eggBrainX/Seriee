package com.seriee.app.ui

import com.seriee.app.data.EpisodeFile
import org.junit.Assert.assertEquals
import org.junit.Test

/** Issue #276: applying fetched seasons must not drop local seasons. */
class MediaFormFetchMergeTest {

    @Test
    fun `local season missing from fetch result is preserved with progress and files`() {
        val file = EpisodeFile(1, "content://a", "s3e1.mkv")
        val local = listOf(
            SeasonDraft(1, "12", "12"),
            SeasonDraft(2, "12", "5"),
            SeasonDraft(3, "10", "3", mapOf(1 to file)),
        )
        val fetched = listOf(
            SeasonDraft(1, "13", "0"),
            SeasonDraft(2, "12", "0"),
        )
        val merged = mergeFetchedSeasonDrafts(local, fetched)
        assertEquals(listOf(1, 2, 3), merged.map { it.number })
        assertEquals("13", merged[0].totalEpStr)
        assertEquals("12", merged[0].currentEpStr)
        assertEquals("5", merged[1].currentEpStr)
        assertEquals(mapOf(1 to file), merged[2].episodes)
        assertEquals("3", merged[2].currentEpStr)
    }

    @Test
    fun `fetched season not present locally is added`() {
        val merged = mergeFetchedSeasonDrafts(
            listOf(SeasonDraft(1, "12", "2")),
            listOf(SeasonDraft(2, "24", "0")),
        )
        assertEquals(listOf(1, 2), merged.map { it.number })
        assertEquals("24", merged[1].totalEpStr)
    }
}
