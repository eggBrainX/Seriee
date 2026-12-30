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
            item("3", "Also in", lists = listOf("faves")).copy(poster = "https://s4.anilist.co/a.jpg"),
        )
        val payload = SharedList.payloadFor("Faves", items)
        assertEquals(listOf("In", "Also in"), payload.entries.map { it.title })
        assertEquals("", payload.entries[0].poster)
        assertEquals("https://s4.anilist.co/a.jpg", payload.entries[1].poster)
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

    @Test
    fun `chunks from different lists cannot be spliced`() {
        fun noisy(seed: String) = (1..60).map {
            SharedList.Entry(
                "$seed ${(it * 2654435761L % 1000000007L).toString(36)} " +
                    "${(it * 40503L % 999999937L).toString(36)} title $it",
                MediaType.Series
            )
        }
        val a = SharedList.encode(SharedList.Payload("A", noisy("Alpha")))
        val b = SharedList.encode(SharedList.Payload("B", noisy("Beta")))
        assertTrue(a.size > 1 && b.size > 1)
        val spliced = (listOf(a.first()) + b.drop(1)).joinToString("\n")
        assertTrue(SharedList.decode(spliced) is SharedList.DecodeResult.Invalid)
        // Tampering with one slice also fails the payload hash.
        val tampered = a.toMutableList()
        tampered[0] = tampered[0].dropLast(2) + "zz"
        assertTrue(
            SharedList.decode(tampered.joinToString("\n"))
                is SharedList.DecodeResult.Invalid
        )
    }

    @Test
    fun `legacy v1 chunks still decode`() {
        val payload = SharedList.Payload(
            "Old", listOf(SharedList.Entry("Frieren", MediaType.Series))
        )
        val v2 = SharedList.encode(payload).single()
        val slice = v2.substringAfterLast(':')
        val v1 = "seriee-list:1:1/1:$slice"
        val result = SharedList.decode(v1)
        assertTrue(result is SharedList.DecodeResult.Ok)
    }

    @Test
    fun `source id match requires same media type`() {
        val existing = listOf(
            item("m", "Same Id Movie", source = "TMDB", sourceId = "123",
                type = MediaType.Movie)
        )
        val payload = SharedList.Payload(
            "Picks",
            listOf(SharedList.Entry("Same Id Show", MediaType.Series, "TMDB", "123", 12))
        )
        val plan = SharedList.plan(payload, existing)
        assertEquals(1, plan.newTitles.size)
        assertEquals(0, plan.existingTitles.size)
    }

    @Test
    fun `encoded list never exceeds import cap and fitted count is honest`() {
        val payload = SharedList.Payload(
            "Huge",
            (1..500).map {
                // Incompressible-ish fields: repeated characters would
                // deflate away and never reach the cap.
                val noise = (0..90).joinToString("") { n ->
                    ((it * 2654435761L + n * 40503L) % 1000000007L).toString(36)
                }
                SharedList.Entry(
                    "Title $it $noise",
                    MediaType.Series, "TMDB", "$it", 12, 2024,
                    "https://image.tmdb.org/t/p/w500/$noise.jpg"
                )
            }
        )
        val fitted = SharedList.fittedPayload(payload)
        assertTrue(fitted.entries.size < 500)
        val chunks = SharedList.encode(payload)
        val result = SharedList.decode(chunks.joinToString("\n"))
        assertTrue(result is SharedList.DecodeResult.Ok)
        assertEquals(
            fitted.entries.size,
            (result as SharedList.DecodeResult.Ok).payload.entries.size
        )
    }

    @Test
    fun `imported series keeps aggregate total flat instead of season one`() {
        val payload = SharedList.Payload(
            "Picks",
            listOf(SharedList.Entry("Show", MediaType.Series, "TMDB", "9", 24))
        )
        val applied = SharedList.apply(payload, emptyList(), nowMs = 1_000L)
        assertEquals(24, applied.single().totalEp)
        assertTrue(applied.single().seasons.isEmpty())
    }


    @Test
    fun `privacy defaults share rating only, toggles add progress and notes`() {
        val items = listOf(
            item("1", "Glass Garden", lists = listOf("Faves")).copy(
                status = WatchStatus.Watching,
                currentEp = 5,
                totalEp = 12,
                rating = 4,
                shareComment = "Loved it",
            )
        )
        val defaults = SharedList.payloadFor("Faves", items).entries.single()
        assertEquals("", defaults.status)
        assertEquals(0, defaults.watchedEp)
        assertEquals(4, defaults.rating)
        assertEquals("", defaults.note)

        val all = SharedList.payloadFor(
            "Faves", items,
            SharedList.ShareOptions(
                includeProgress = true, includeRating = false, includeNotes = true
            )
        ).entries.single()
        assertEquals("Watching", all.status)
        assertEquals(5, all.watchedEp)
        assertEquals(0, all.rating)
        assertEquals("Loved it", all.note)
    }

    @Test
    fun `payloadForItems keeps caller order and dedupes`() {
        val items = listOf(item("1", "One"), item("2", "Two"), item("3", "Three"))
        val payload = SharedList.payloadForItems(
            "Current view", listOf(items[2], items[0], items[2])
        )
        assertEquals(listOf("Three", "One"), payload.entries.map { it.title })
        assertEquals(2, payload.totalCount)
    }

    @Test
    fun `payloadFor follows saved list order`() {
        val items = CustomLists.save(
            listOf(item("1", "One"), item("2", "Two")),
            "Faves", listOf("2", "1"), nowMs = 1L
        )
        val payload = SharedList.payloadFor("Faves", items)
        assertEquals(listOf("Two", "One"), payload.entries.map { it.title })
    }

    @Test
    fun `extras round trip and seed only new titles on import`() {
        val payload = SharedList.Payload(
            "Faves",
            listOf(
                SharedList.Entry(
                    "New Show", MediaType.Series, "TMDB", "7", 12, 2024, "",
                    status = "Watching", watchedEp = 5, rating = 4, note = "Great"
                ),
                SharedList.Entry(
                    "Mine", MediaType.Series, "TMDB", "8", 12, 2024, "",
                    status = "Completed", watchedEp = 12, rating = 1, note = "Meh"
                ),
            )
        )
        val decoded = (SharedList.decode(
            SharedList.encode(payload).joinToString("\n")
        ) as SharedList.DecodeResult.Ok).payload
        assertEquals(payload.entries, decoded.entries)

        val existing = listOf(
            item("x", "Mine", source = "TMDB", sourceId = "8").copy(
                status = WatchStatus.Watching, currentEp = 3, rating = 5
            )
        )
        val applied = SharedList.apply(decoded, existing, nowMs = 1_000L)
        val mine = applied.first { it.id == "x" }
        // Existing title: joins the list, owner's data untouched.
        assertEquals(listOf("Faves"), mine.lists)
        assertEquals(WatchStatus.Watching, mine.status)
        assertEquals(3, mine.currentEp)
        assertEquals(5, mine.rating)
        val added = applied.first { it.title == "New Show" }
        assertEquals(WatchStatus.Watching, added.status)
        assertEquals(5, added.currentEp)
        assertEquals(4, added.rating)
        assertEquals("Great", added.shareComment)
    }

    @Test
    fun `old payload without extras decodes with empty extras`() {
        // Seven-column document, as builds before the privacy toggles
        // produced: decode must default the optional fields.
        val payload = SharedList.Payload(
            "Old",
            listOf(SharedList.Entry("Show", MediaType.Series, "TMDB", "9", 24))
        )
        val decoded = (SharedList.decode(
            SharedList.encode(payload).joinToString("\n")
        ) as SharedList.DecodeResult.Ok).payload
        val entry = decoded.entries.single()
        assertEquals("", entry.status)
        assertEquals(0, entry.watchedEp)
        assertEquals(0, entry.rating)
        assertEquals("", entry.note)
    }

}
