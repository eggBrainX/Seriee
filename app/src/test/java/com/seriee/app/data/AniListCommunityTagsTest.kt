package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Discover's community-tag source: high-rank, non-adult AniList tags only. */
class AniListCommunityTagsTest {

    @Test
    fun `community tags keep only high-rank non-adult tags`() {
        val json = """
            {"data":{"Page":{"media":[{"id":1,"title":{"romaji":"X"},"genres":["Action"],
              "tags":[{"name":"Isekai","rank":90,"isAdult":false},
                      {"name":"Low","rank":10,"isAdult":false},
                      {"name":"Adult","rank":95,"isAdult":true}]}]}}}
        """.trimIndent()
        val r = parseAniListPage(json, "").single()
        assertEquals(listOf("Action"), r.tags)
        assertEquals(listOf("Isekai"), r.communityTags)
    }

    @Test
    fun `community tags sort by rank and drop duplicates and blanks`() {
        val json = """
            {"data":{"Page":{"media":[{"id":2,"title":{"romaji":"Y"},
              "tags":[{"name":"Magic","rank":85,"isAdult":false},
                      {"name":"Top","rank":99,"isAdult":false},
                      {"name":"Magic","rank":90,"isAdult":false},
                      {"name":" ","rank":95,"isAdult":false}]}]}}}
        """.trimIndent()
        val r = parseAniListPage(json, "").single()
        assertEquals(listOf("Top", "Magic"), r.communityTags)
    }
}
