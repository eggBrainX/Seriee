package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shared watchlist codec + apply (issue #441). */
class SharedListTest {

    private fun item(
        id: String,
        title: String,
        lists: List<String> = emptyList(),
        source: String = "",
        sourceId: String = "",
        type: MediaType = MediaType.Series,
    ) = MediaItem(
        id = id,
        title = title,
        type = type,
        status = WatchStatus.Watching,
        poster = "",
        lists = lists,
        source = source,
        sourceId = sourceId,
    )

    @Test
    fun `round trip preserves name and entries`() {
        val payload = SharedList.Payload(
            "Weekend picks",
            listOf(
                SharedList.Entry("Frieren", MediaType.Series, "AniList", "154587", 28, 2023, "https://image.tmdb.org/t/p/w500/f.jpg"),
                SharedList.Entry("Dune: Part Two", MediaType.Movie, "TMDB", "693134", 1, 2024),
                SharedList.Entry("Tabs\tand\nnewlines %100", MediaType.Series),
            )
        )
        val chunks = SharedList.encode(payload)
        val result = SharedList.decode(chunks.joinToString("\n"))
        assertTrue(result is SharedList.DecodeResult.Ok)
        val decoded = (result as SharedList.DecodeResult.Ok).payload
        assertEquals("Weekend picks", decoded.name)
        assertEquals(payload.entries, decoded.entries)
    }

    @Test
    fun `payloadFor only takes list members and drops local posters`() {
        val items = listOf(
            item("1", "In", lists = listOf("Faves")).copy(poster = "posters/local.jpg"),
            item("2", "Out", lists = listOf("Other")),
            item("3", "Also in", lists = listOf("faves")).copy(poster = "https://img/a.jpg"),
        )
        val payload = SharedList.payloadFor("Faves", items)
        assertEquals(listOf("In", "Also in"), payload.entries.map { it.title })
        assertEquals("", payload.entries[0].poster)
        assertEquals("https://img/a.jpg", payload.entries[1].poster)
    }

    @Test
    fun `large list chunks and reassembles out of order`() {
        val payload = SharedList.Payload(
            "Big",
            (1..200).map { SharedList.Entry("Title number $it with a fairly long name", MediaType.Series, "AniList", "$it", 12, 2020) }
        )
        val chunks = SharedList.encode(payload)
        assertTrue("expected multiple chunks, got ${chunks.size}", chunks.size > 1)
        assertTrue(SharedList.fitsQr(chunks))

        val partial = SharedList.decode(chunks.first())
        assertTrue(partial is SharedList.DecodeResult.Incomplete)
        assertEquals(1, (partial as SharedList.DecodeResult.Incomplete).have)
        assertEquals(chunks.size, partial.total)

        val shuffled = chunks.shuffled(java.util.Random(42)).joinToString(" ")
        val result = SharedList.decode(shuffled)
        assertTrue(result is SharedList.DecodeResult.Ok)
        assertEquals(200, (result as SharedList.DecodeResult.Ok).payload.entries.size)
    }

    @Test
    fun `scanned chunks accumulate across scans`() {
        val payload = SharedList.Payload(
            "Big",
            (1..120).map { SharedList.Entry("Some title $it", MediaType.Series, "AniList", "$it", 24, 2021) }
        )
        val chunks = SharedList.encode(payload)
        var have = emptyMap<Int, String>()
        var result: SharedList.DecodeResult = SharedList.DecodeResult.Invalid
        for (chunk in chunks) {
            result = SharedList.decode(chunk, have)
            have = have + SharedList.chunksIn(chunk)
        }
        assertTrue(result is SharedList.DecodeResult.Ok)
    }

    @Test
    fun `garbage and tampered codes are invalid`() {
        assertEquals(SharedList.DecodeResult.Invalid, SharedList.decode("hello world"))
        assertEquals(SharedList.DecodeResult.Invalid, SharedList.decode("seriee-list:1:1/1:notbase64!!!"))
        val chunks = SharedList.encode(
            SharedList.Payload("X", listOf(SharedList.Entry("Y", MediaType.Series)))
        )
        val tampered = chunks.single().dropLast(4) + "AAAA"
        assertEquals(SharedList.DecodeResult.Invalid, SharedList.decode(tampered))
    }

    @Test
    fun `plan counts new existing and already-in-list`() {
        val existing = listOf(
            item("1", "Frieren", source = "AniList", sourceId = "154587"),
            item("2", "Dune", lists = listOf("Picks"), type = MediaType.Movie),
        )
        val payload = SharedList.Payload(
            "Picks",
            listOf(
                SharedList.Entry("Frieren", MediaType.Series, "AniList", "0154587", 28),
                SharedList.Entry("Dune", MediaType.Movie),
                SharedList.Entry("New Show", MediaType.Series),
                SharedList.Entry("New Show", MediaType.Series), // duplicate entry
            )
        )
        val plan = SharedList.plan(payload, existing)
        assertEquals(1, plan.newTitles.size)
        assertEquals(1, plan.existingTitles.size)
        assertEquals(1, plan.alreadyInList)
    }

    @Test
    fun `apply joins existing and adds new as plan to watch untrusted`() {
        val existing = listOf(
            item("1", "Frieren", source = "AniList", sourceId = "154587")
                .copy(currentEp = 10, status = WatchStatus.Watching)
        )
        val payload = SharedList.Payload(
            "Picks",
            listOf(
                SharedList.Entry("Frieren", MediaType.Series, "AniList", "154587", 28, 2023),
                SharedList.Entry("New Show", MediaType.Series, "TMDB", "42", 12, 2024, "https://img/n.jpg"),
            )
        )
        var nextId = 0
        val result = SharedList.apply(payload, existing, nowMs = 5_000L) { "new-${nextId++}" }
        assertEquals(2, result.size)
        val frieren = result.first { it.id == "1" }
        assertEquals(listOf("Picks"), frieren.lists)
        assertEquals(10, frieren.currentEp) // progress untouched
        assertEquals(WatchStatus.Watching, frieren.status)
        val added = result.first { it.title == "New Show" }
        assertEquals(WatchStatus.PlanToWatch, added.status)
        assertEquals(listOf("Picks"), added.lists)
        assertFalse(added.sourceTrusted)
        assertEquals(12, added.totalEp)
    }
}
