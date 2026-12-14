package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Watch-together sync packets (issue #448). */
class WatchTogetherSyncTest {

    private fun item(
        id: String = "a",
        title: String = "Frieren",
        ep: Int = 5,
        rating: Int = 4,
        updatedAt: Long = 1_000L,
        status: WatchStatus = WatchStatus.Watching,
        source: String = "AniList",
        sourceId: String = "154587"
    ) = MediaItem(
        id = id, title = title, type = MediaType.Series, status = status,
        poster = "posters/x.jpg", currentEp = ep, totalEp = 28,
        rating = rating, updatedAt = updatedAt,
        seasons = listOf(Season(1, ep, 28)),
        source = source, sourceId = sourceId,
        episodeNotes = mapOf("S1E1" to "private note")
    )

    @Test
    fun `packet round trips and carries no private fields`() {
        val packet = WatchTogetherSync.packetFrom(listOf(item()), exportedAt = 2_000L)
        val text = WatchTogetherSync.encode(packet)
        assertTrue(!text.contains("private note"))
        assertTrue(!text.contains("posters/x.jpg"))
        val decoded = WatchTogetherSync.decode(text)
        assertNotNull(decoded)
        assertEquals(2_000L, decoded!!.exportedAt)
        assertEquals("Frieren", decoded.titles.single().title)
        assertEquals(5, decoded.titles.single().watchedEpisodes)
    }

    @Test
    fun `decode rejects junk oversized and wrong kind`() {
        assertNull(WatchTogetherSync.decode("hello"))
        assertNull(WatchTogetherSync.decode("""{"kind":"other","version":1,"titles":[]}"""))
        assertNull(WatchTogetherSync.decode("x".repeat(WatchTogetherSync.MAX_PACKET_CHARS + 1)))
        assertNull(
            WatchTogetherSync.decode(
                """{"kind":"seriee-watch-together","version":99,"titles":[]}"""
            )
        )
    }

    @Test
    fun `decode clamps hostile values`() {
        val text = """
            {"kind":"seriee-watch-together","version":1,"exportedAt":5,"titles":[
              {"id":"x","title":"T","type":"Series","status":"Watching","rating":99,
               "rewatchCount":-3,"updatedAt":-1,
               "seasons":[{"number":1,"currentEp":500,"totalEp":12}],
               "episodeRatings":{"S1E2":9,"bogus":3}}]}
        """.trimIndent()
        val title = WatchTogetherSync.decode(text)!!.titles.single()
        assertEquals(5, title.rating)
        assertEquals(0, title.rewatchCount)
        assertEquals(12, title.seasons.single().currentEp)
        assertEquals(mapOf("S1E2" to 5), title.episodeRatings)
    }

    @Test
    fun `furthest progress and latest rating win`() {
        val local = item(ep = 5, rating = 4, updatedAt = 1_000L)
        val incoming = WatchTogetherSync.packetFrom(
            listOf(item(id = "other-phone", ep = 9, rating = 5, updatedAt = 3_000L)),
            exportedAt = 3_000L
        )
        val merged = WatchTogetherSync.apply(listOf(local), incoming).single()
        assertEquals(9, merged.watchedEpisodes)
        assertEquals(5, merged.rating)
        // Untouched local fields survive.
        assertEquals("posters/x.jpg", merged.poster)
        assertEquals("private note", merged.episodeNotes["S1E1"])
    }

    @Test
    fun `older packet never regresses progress or rating`() {
        val local = item(ep = 9, rating = 5, updatedAt = 9_000L)
        val incoming = WatchTogetherSync.packetFrom(
            listOf(item(id = "other", ep = 3, rating = 2, updatedAt = 1_000L)),
            exportedAt = 1_000L
        )
        val merged = WatchTogetherSync.apply(listOf(local), incoming).single()
        assertEquals(9, merged.watchedEpisodes)
        assertEquals(5, merged.rating)
    }

    @Test
    fun `preview reports matched changed and unmatched`() {
        val local = item(ep = 5)
        val packet = WatchTogetherSync.packetFrom(
            listOf(
                item(id = "other", ep = 8, updatedAt = 5_000L),
                item(
                    id = "z", title = "Unknown Show", source = "TMDB",
                    sourceId = "999", ep = 2
                )
            ),
            exportedAt = 5_000L
        )
        val preview = WatchTogetherSync.preview(listOf(local), packet)
        assertEquals(1, preview.matchedCount)
        assertEquals(1, preview.changedCount)
        assertEquals(1, preview.unmatchedCount)
        assertTrue(preview.rows.first().changes.contains("progress"))
    }

    @Test
    fun `title fallback matches unique normalised title only`() {
        val local = listOf(item(source = "", sourceId = ""))
        val incoming = WatchTogetherSync.packetFrom(
            listOf(item(id = "other", title = "Frieren!", source = "", sourceId = "", ep = 7)),
            exportedAt = 5_000L
        )
        assertEquals(7, WatchTogetherSync.apply(local, incoming).single().watchedEpisodes)

        val ambiguous = listOf(
            item(id = "1", source = "", sourceId = ""),
            item(id = "2", source = "", sourceId = "")
        )
        val result = WatchTogetherSync.apply(ambiguous, incoming)
        assertTrue(result.all { it.watchedEpisodes == 5 })
    }

    @Test
    fun `completed status follows merged progress`() {
        val local = item(ep = 27)
        val incoming = WatchTogetherSync.packetFrom(
            listOf(item(id = "other", ep = 28, status = WatchStatus.Completed, updatedAt = 5_000L)),
            exportedAt = 5_000L
        )
        val merged = WatchTogetherSync.apply(listOf(local), incoming).single()
        assertEquals(WatchStatus.Completed, merged.status)
    }

    @Test
    fun `export time does not override a newer local rating`() {
        val local = item(ep = 5, rating = 5, updatedAt = 5_000L)
        // Partner edited long ago but exported just now.
        val incoming = WatchTogetherSync.packetFrom(
            listOf(item(id = "other", ep = 5, rating = 2, updatedAt = 1_000L)),
            exportedAt = System.currentTimeMillis()
        )
        val merged = WatchTogetherSync.apply(listOf(local), incoming).single()
        assertEquals(5, merged.rating)
    }

    @Test
    fun `future stamp does not poison updatedAt`() {
        val now = System.currentTimeMillis()
        val local = item(ep = 5, rating = 4, updatedAt = now - 1_000L)
        val incoming = WatchTogetherSync.packetFrom(
            listOf(item(id = "other", ep = 9, rating = 5, updatedAt = now + 7L * 86_400_000L)),
            exportedAt = now + 7L * 86_400_000L
        )
        val merged = WatchTogetherSync.apply(listOf(local), incoming).single()
        assertTrue(merged.updatedAt <= System.currentTimeMillis())
    }

    @Test
    fun `source id match requires same media type`() {
        val localMovie = item(id = "m", source = "TMDB", sourceId = "123")
            .copy(type = MediaType.Movie)
        val incoming = WatchTogetherSync.packetFrom(
            listOf(item(id = "s", source = "TMDB", sourceId = "123")),
            exportedAt = 2_000L
        )
        val preview = WatchTogetherSync.preview(listOf(localMovie), incoming)
        assertEquals(0, preview.matchedCount)
    }

    @Test
    fun `flat legacy item does not double count against packet seasons`() {
        val local = item(ep = 24, updatedAt = 1_000L).copy(
            seasons = emptyList(), season = 2, currentEp = 24, totalEp = 24
        )
        val partner = item(id = "other", ep = 12, updatedAt = 2_000L).copy(
            seasons = listOf(Season(1, 12, 12), Season(2, 12, 12)),
            currentEp = 24, totalEp = 24
        )
        val merged = WatchTogetherSync.apply(
            listOf(local),
            WatchTogetherSync.packetFrom(listOf(partner), exportedAt = 2_000L)
        ).single()
        assertEquals(24, merged.watchedEpisodes)
        assertEquals(24, merged.totalEpisodes)
    }

    @Test
    fun `encoded packet never exceeds import cap`() {
        val many = (1..200).map { i ->
            item(id = "id$i", title = "Title $i").copy(
                episodeRatings = (1..500).associate { "S1E$it" to 5 }
            )
        }
        val packet = WatchTogetherSync.packetFrom(many, exportedAt = 2_000L)
        val text = WatchTogetherSync.encode(packet)
        assertTrue(text.length <= WatchTogetherSync.MAX_PACKET_CHARS)
        assertTrue(WatchTogetherSync.fittedPacket(packet).titles.size < 200)
        assertNotNull(WatchTogetherSync.decode(text))
    }

}
