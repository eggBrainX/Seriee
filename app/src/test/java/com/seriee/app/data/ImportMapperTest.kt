package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportMapperTest {

    @Test
    fun `maps an AniList series`() {
        val item = ImportMapper.fromAniList(
            listOf(
                AniListEntry(
                    id = 21L,
                    title = "One Piece",
                    format = "TV",
                    totalEpisodes = 1000,
                    progress = 42,
                    score10 = 8.0,
                    status = "CURRENT",
                    poster = "https://img/op.jpg",
                    genres = listOf("Action", "Comedy"),
                    description = "<p>Hi<br>there</p>",
                    notes = ""
                )
            )
        ).single()

        assertEquals("anilist-21", item.id)
        assertEquals("One Piece", item.title)
        assertEquals(MediaType.Series, item.type)
        assertEquals(WatchStatus.Watching, item.status)
        assertEquals(42, item.currentEp)
        assertEquals(1000, item.totalEp)
        assertEquals(4, item.rating)
        assertEquals(listOf("Action", "Comedy"), item.tags)
        assertEquals("Hi\nthere", item.description)
        assertEquals("AniList", item.source)
        assertEquals("21", item.sourceId)
    }

    @Test
    fun `maps an AniList movie with one episode`() {
        val item = ImportMapper.fromAniList(
            listOf(
                AniListEntry(
                    id = 100L,
                    title = "A Silent Voice",
                    format = "MOVIE",
                    totalEpisodes = 0,
                    progress = 1,
                    score10 = 9.0,
                    status = "COMPLETED",
                    poster = "",
                    genres = emptyList(),
                    description = "",
                    notes = ""
                )
            )
        ).single()

        assertEquals(MediaType.Movie, item.type)
        assertEquals(1, item.totalEp)
        assertEquals(1, item.currentEp)
        assertEquals(WatchStatus.Completed, item.status)
        assertEquals(5, item.rating)
    }

    @Test
    fun `planning with zero episodes falls back to one`() {
        val item = ImportMapper.fromAniList(
            listOf(
                AniListEntry(
                    id = 3L,
                    title = "Unknown Show",
                    format = "TV",
                    totalEpisodes = 0,
                    progress = 0,
                    score10 = 0.0,
                    status = "PLANNING",
                    poster = "",
                    genres = emptyList(),
                    description = "",
                    notes = ""
                )
            )
        ).single()

        assertEquals(WatchStatus.PlanToWatch, item.status)
        assertEquals(0, item.currentEp)
        assertEquals(1, item.totalEp)
        assertEquals(0, item.rating)
    }

    @Test
    fun `maps every AniList status`() {
        val pairs = listOf(
            "CURRENT" to WatchStatus.Watching,
            "REPEATING" to WatchStatus.Watching,
            "COMPLETED" to WatchStatus.Completed,
            "PLANNING" to WatchStatus.PlanToWatch,
            "PAUSED" to WatchStatus.OnHold,
            "DROPPED" to WatchStatus.Dropped
        )
        pairs.forEach { (raw, expected) ->
            assertEquals(expected, ImportMapper.anilistStatus(raw))
        }
    }

    @Test
    fun `maps every MyAnimeList status`() {
        val pairs = listOf(
            "Watching" to WatchStatus.Watching,
            "Completed" to WatchStatus.Completed,
            "Plan to Watch" to WatchStatus.PlanToWatch,
            "On-Hold" to WatchStatus.OnHold,
            "Dropped" to WatchStatus.Dropped
        )
        pairs.forEach { (raw, expected) ->
            assertEquals(expected, ImportMapper.malStatus(raw))
        }
    }

    @Test
    fun `maps a MyAnimeList series`() {
        val item = ImportMapper.fromMal(
            listOf(
                MalEntry(
                    id = "5",
                    title = "Cowboy Bebop",
                    type = "TV",
                    totalEpisodes = 26,
                    watchedEpisodes = 13,
                    score = 9,
                    status = "On-Hold",
                    image = "https://img/cb.jpg",
                    tags = listOf("Space", "Action"),
                    comments = "Halfway through"
                )
            )
        ).single()

        assertEquals("mal-5", item.id)
        assertEquals(WatchStatus.OnHold, item.status)
        assertEquals(13, item.currentEp)
        assertEquals(26, item.totalEp)
        assertEquals(5, item.rating)
        assertEquals(MediaType.Series, item.type)
        assertEquals(listOf("Space", "Action"), item.tags)
        assertEquals("MyAnimeList", item.source)
    }

    @Test
    fun `maps a MyAnimeList movie`() {
        val item = ImportMapper.fromMal(
            listOf(
                MalEntry(
                    id = "9",
                    title = "Your Name",
                    type = "Movie",
                    totalEpisodes = 0,
                    watchedEpisodes = 0,
                    score = 0,
                    status = "Plan to Watch",
                    image = "",
                    tags = emptyList(),
                    comments = ""
                )
            )
        ).single()

        assertEquals(MediaType.Movie, item.type)
        assertEquals(1, item.totalEp)
        assertEquals(0, item.currentEp)
        assertEquals(0, item.rating)
    }

    @Test
    fun `parse season from imported title`() {
        val item = ImportMapper.fromAniList(
            listOf(
                AniListEntry(
                    id = 42L,
                    title = "Some Show Season 3",
                    format = "TV",
                    totalEpisodes = 12,
                    progress = 1,
                    score10 = 0.0,
                    status = "WATCHING",
                    poster = "",
                    genres = emptyList(),
                    description = "",
                    notes = ""
                )
            )
        ).single()
        assertEquals(3, item.season)
    }

    @Test
    fun `strips HTML and decodes entities`() {
        assertEquals(
            "A & B\nnext line",
            ImportMapper.stripHtml("<b>A &amp; B</b><br/>next line")
        )
        // Adjacent tags must not fuse neighbouring text (MDL HTML rows).
        assertEquals(
            "16/16 9.0",
            ImportMapper.stripHtml("<td>16/16</td><td>9.0</td>")
        )
        assertEquals("", ImportMapper.stripHtml(null))
        assertTrue(ImportMapper.normalize("Some: Show!!").startsWith("some show"))
    }

    @Test
    fun `normalization preserves non-Latin letters`() {
        assertEquals("進撃の巨人", ImportMapper.normalize("進撃の巨人"))
        assertEquals("鋼の錬金術師", ImportMapper.normalize("鋼の錬金術師"))
        assertEquals("العربية", ImportMapper.normalize("العربية"))
        assertEquals("café", ImportMapper.normalize("Café!!"))
    }

    @Test
    fun `synthesised id stays positive when the title hash is Int MIN_VALUE`() {
        // "polygenelubricants".hashCode() == Int.MIN_VALUE; abs() of that is
        // still negative, which used to produce an id like "mal--2147483648".
        val item = ImportMapper.fromMal(
            listOf(
                MalEntry(
                    id = "",
                    title = "Polygenelubricants",
                    type = "TV",
                    totalEpisodes = 12,
                    watchedEpisodes = 0,
                    score = 0,
                    status = "Plan to Watch",
                    image = "",
                    tags = emptyList(),
                    comments = ""
                )
            )
        ).single()

        // SHA-256 fallback id (hunt9 L1): mal-h + 16 hex chars.
        assertTrue(item.id.matches(Regex("mal-h[0-9a-f]{16}")))
    }

    private fun sourcedItem(
        id: String,
        title: String,
        source: String = "AniList",
        sourceId: String = "21",
        currentEp: Int = 1
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = WatchStatus.Watching,
        poster = "",
        currentEp = currentEp,
        totalEp = 12,
        source = source,
        sourceId = sourceId
    )

    @Test
    fun `duplicate source ids are ambiguous and never last-win`() {
        val existing = listOf(
            sourcedItem("a", "Show A", currentEp = 1),
            sourcedItem("b", "Show B", currentEp = 2)
        )
        // Title matches neither duplicate, so nothing may receive the merge.
        val imported = listOf(sourcedItem("anilist-21", "Other Show", currentEp = 10))

        val (items, result) = ImportMapper.merge(imported, existing)

        assertEquals(1, result.added)
        assertEquals(0, result.updated)
        assertEquals(1, items.single { it.id == "a" }.currentEp)
        assertEquals(2, items.single { it.id == "b" }.currentEp)
    }

    @Test
    fun `title lookup disambiguates duplicate source ids`() {
        val existing = listOf(
            sourcedItem("a", "Show A", currentEp = 1),
            sourcedItem("b", "Show B", currentEp = 2)
        )
        val imported = listOf(sourcedItem("anilist-21", "Show B", currentEp = 10))

        val (items, result) = ImportMapper.merge(imported, existing)

        assertEquals(0, result.added)
        assertEquals(1, items.single { it.id == "a" }.currentEp)
        assertEquals(10, items.single { it.id == "b" }.currentEp)
    }

    @Test
    fun `unique source id still merges and ignores surrounding whitespace`() {
        val existing = listOf(
            sourcedItem("a", "Show A", source = " AniList ", sourceId = " 21 ", currentEp = 1)
        )
        val imported = listOf(
            sourcedItem("anilist-21", "Renamed Show", source = "anilist", sourceId = "21", currentEp = 7)
        )

        val (items, result) = ImportMapper.merge(imported, existing)

        assertEquals(0, result.added)
        assertEquals(7, items.single().currentEp)
    }

    @Test
    fun `anilist repeat maps to rewatch count`() {
        val item = ImportMapper.fromAniList(
            listOf(
                AniListEntry(
                    id = 21L, title = "One Piece", format = "TV",
                    totalEpisodes = 1000, progress = 42, score10 = 8.0,
                    status = "CURRENT", poster = "", genres = emptyList(),
                    description = "", notes = "", repeatCount = 3
                )
            )
        ).single()
        assertEquals(3, item.rewatchCount)
    }

    @Test
    fun `half-empty linkage does not become trusted through merge`() {
        // Local copy claims AniList but has no id; a MAL row matched by
        // title must not fill the id half and mint a trusted identity.
        val local = MediaItem(
            id = "local", title = "Frieren", type = MediaType.Series,
            status = WatchStatus.Watching, poster = "",
            source = "AniList", sourceId = "", sourceTrusted = false
        )
        val imported = ImportMapper.fromMal(
            listOf(
                MalEntry(
                    id = "52991", title = "Frieren", type = "TV",
                    totalEpisodes = 28, watchedEpisodes = 5, score = 9,
                    status = "Watching", image = "", tags = emptyList(),
                    comments = ""
                )
            )
        )
        val merged = ImportMapper.merge(imported, listOf(local)).first.single()
        assertFalse(merged.sourceTrusted)
    }

    @Test
    fun `confirmed linkage re-establishes trust through merge`() {
        val local = MediaItem(
            id = "local", title = "Frieren", type = MediaType.Series,
            status = WatchStatus.Watching, poster = "",
            source = "AniList", sourceId = "154587", sourceTrusted = false
        )
        val imported = ImportMapper.fromAniList(
            listOf(
                AniListEntry(
                    id = 154587L, title = "Frieren", format = "TV",
                    totalEpisodes = 28, progress = 5, score10 = 9.0,
                    status = "CURRENT", poster = "", genres = emptyList(),
                    description = "", notes = ""
                )
            )
        )
        val merged = ImportMapper.merge(imported, listOf(local)).first.single()
        assertTrue(merged.sourceTrusted)
    }
    fun `merge copies rewatch release date and duration`() {
        val local = sourcedItem("a", "Show A")
        val imported = sourcedItem("anilist-21", "Show A").copy(
            rewatchCount = 3,
            releaseDate = 1_700_000_000_000L,
            episodeDurationMin = 24
        )
        val (items, _) = ImportMapper.merge(listOf(imported), listOf(local))
        assertEquals(3, items.single().rewatchCount)
        assertEquals(1_700_000_000_000L, items.single().releaseDate)
        assertEquals(24, items.single().episodeDurationMin)
    }

    @Test
    fun `distinct titles sharing fallback id are both kept`() {
        val a = sourcedItem("trakt-0", "Remake", source = "Trakt", sourceId = "")
        val b = sourcedItem("trakt-0", "Other Film", source = "Trakt", sourceId = "")
            .copy(type = MediaType.Movie)
        val (items, result) = ImportMapper.replace(listOf(a, b, a))
        assertEquals(2, result.added)
        assertEquals(2, items.map { it.id }.toSet().size)
    }

    @Test
    fun `imported poster must be https on allowlisted host`() {
        assertEquals("", ImportMapper.safePoster("http://cdn.myanimelist.net/x.jpg"))
        assertEquals("", ImportMapper.safePoster("https://192.168.1.10/x.jpg"))
        assertEquals(
            "https://cdn.myanimelist.net/x.jpg",
            ImportMapper.safePoster("https://cdn.myanimelist.net/x.jpg")
        )
    }

    @Test
    fun `hostile progress cannot overflow the total`() {
        val item = ImportMapper.fromAniList(
            listOf(
                AniListEntry(
                    id = 99L, title = "Crafted", format = "TV",
                    totalEpisodes = 0, progress = Int.MAX_VALUE,
                    score10 = 0.0, status = "CURRENT", poster = "",
                    genres = emptyList(), description = "", notes = ""
                )
            )
        ).single()
        assertTrue(item.totalEp in 1..ImportMapper.MAX_PROGRESS)
        assertTrue(item.currentEp in 0..item.totalEp)
    }

}
