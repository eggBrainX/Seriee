package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EpisodeFolderMatcherTest {

    private fun item(
        id: String,
        title: String,
        altTitles: List<String> = emptyList(),
        seasons: List<Season> = listOf(Season(number = 1, currentEp = 0, totalEp = 12))
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = WatchStatus.Watching,
        poster = "",
        seasons = seasons,
        altTitles = altTitles
    )

    private fun file(name: String, path: String = name) =
        EpisodeFolderMatcher.ScannedEpisodeFile(
            uri = "content://tree/$path",
            displayName = name,
            relativePath = path
        )

    @Test
    fun `parses SxxEyy, 1x02 and EP patterns`() {
        val items = listOf(item("1", "Frieren"))
        val result = EpisodeFolderMatcher.match(
            listOf(
                file("Frieren.S01E05.1080p.mkv"),
                file("Frieren 1x06.mkv"),
                file("Frieren.EP07.mkv"),
                file("Frieren - Episode 8.mkv")
            ),
            items
        )
        assertEquals(listOf(5, 6, 7, 8), result.proposals.map { it.episode })
        assertTrue(result.proposals.all { it.season == 1 && it.itemId == "1" })
        assertTrue(result.unmatched.isEmpty())
    }

    @Test
    fun `season folder supplies the season`() {
        val items = listOf(item("1", "Frieren"))
        val result = EpisodeFolderMatcher.match(
            listOf(file("EP03.mkv", "Frieren/Season 2/EP03.mkv")),
            items
        )
        assertEquals(1, result.proposals.size)
        assertEquals(2, result.proposals[0].season)
        assertEquals(3, result.proposals[0].episode)
    }

    @Test
    fun `matches alternate titles`() {
        val items = listOf(item("1", "Demon Slayer", altTitles = listOf("Kimetsu no Yaiba")))
        val result = EpisodeFolderMatcher.match(
            listOf(file("[SubsPlease] Kimetsu no Yaiba - 05 [1080p].mkv")),
            items
        )
        assertEquals(1, result.proposals.size)
        assertEquals(5, result.proposals[0].episode)
    }

    @Test
    fun `fuzzy title with extra words still matches`() {
        val items = listOf(item("1", "The Apothecary Diaries"))
        val result = EpisodeFolderMatcher.match(
            listOf(file("Apothecary.Diaries.S02E03.WEBRip.x265.mkv")),
            items
        )
        assertEquals(1, result.proposals.size)
        assertEquals(2, result.proposals[0].season)
    }

    @Test
    fun `unmatched reasons are reported`() {
        val items = listOf(item("1", "Frieren"))
        val result = EpisodeFolderMatcher.match(
            listOf(
                file("Frieren.Special.mkv"),
                file("Unknown Show S01E01.mkv")
            ),
            items
        )
        assertTrue(result.proposals.isEmpty())
        assertEquals(
            listOf(
                EpisodeFolderMatcher.UnmatchedReason.NoEpisodeNumber,
                EpisodeFolderMatcher.UnmatchedReason.NoTitleMatch
            ),
            result.unmatched.map { it.reason }
        )
    }

    @Test
    fun `ambiguous titles are not guessed`() {
        val items = listOf(
            item("1", "Star Wars"),
            item("2", "Star Trek")
        )
        val result = EpisodeFolderMatcher.match(
            listOf(file("Star.S01E01.mkv")),
            items
        )
        // "Star" alone covers half of either title: below the score floor.
        assertTrue(result.proposals.isEmpty())
        assertEquals(1, result.unmatched.size)
    }

    @Test
    fun `conflict and already assigned states`() {
        val assigned = file("Frieren.S01E01.mkv")
        val items = listOf(
            item(
                "1", "Frieren",
                seasons = listOf(
                    Season(
                        number = 1, currentEp = 1, totalEp = 12,
                        episodes = listOf(
                            EpisodeFile(1, assigned.uri, assigned.displayName),
                            EpisodeFile(2, "content://old/2", "old.mkv")
                        )
                    )
                )
            )
        )
        val result = EpisodeFolderMatcher.match(
            listOf(assigned, file("Frieren.S01E02.mkv"), file("Frieren.S01E03.mkv")),
            items
        )
        assertEquals(
            listOf(
                EpisodeFolderMatcher.ProposalState.AlreadyAssigned,
                EpisodeFolderMatcher.ProposalState.Conflict,
                EpisodeFolderMatcher.ProposalState.New
            ),
            result.proposals.map { it.state }
        )
    }

    @Test
    fun `apply assigns files, creates seasons and grows totals`() {
        val items = listOf(item("1", "Frieren"))
        val matched = EpisodeFolderMatcher.match(
            listOf(
                file("Frieren.S01E05.mkv"),
                file("Frieren.S02E14.mkv")
            ),
            items
        )
        val (updated, changed) = EpisodeFolderMatcher.apply(items, matched.proposals)
        assertEquals(2, changed)
        val seasons = updated[0].seasons
        assertEquals(listOf(1, 2), seasons.map { it.number })
        assertEquals(5, seasons[0].episodes.single().number)
        assertEquals(14, seasons[1].totalEp)
        assertEquals(14, seasons[1].episodes.single().number)
    }

    @Test
    fun `movies are not matched`() {
        val movie = item("m", "Frieren").copy(type = MediaType.Movie)
        val result = EpisodeFolderMatcher.match(listOf(file("Frieren.S01E01.mkv")), listOf(movie))
        assertTrue(result.proposals.isEmpty())
    }

    @Test
    fun `season word and multi episode patterns parse`() {
        val items = listOf(item("1", "Frieren"))
        val result = EpisodeFolderMatcher.match(
            listOf(
                file("Frieren Season 2 Episode 7.mkv"),
                file("Frieren S02 - 08.mkv"),
                file("Frieren.S01E05E06.mkv")
            ),
            items
        )
        assertEquals(
            listOf(2 to 7, 2 to 8, 1 to 5, 1 to 6).sortedBy { it.second },
            result.proposals.map { it.season to it.episode }.sortedBy { it.second }
        )
    }

    @Test
    fun `one word title does not claim longer show and sequel numbers differ`() {
        val dark = EpisodeFolderMatcher.match(
            listOf(file("Dark.Matter.S01E01.mkv")),
            listOf(item("1", "Dark"))
        )
        assertTrue(dark.proposals.isEmpty())
        val sequel = EpisodeFolderMatcher.match(
            listOf(file("Show 2 - 07.mkv")),
            listOf(item("1", "Show 3"), item("2", "Show 2"))
        )
        assertEquals(listOf("2"), sequel.proposals.map { it.itemId })
    }

    @Test
    fun `apply on flat item does not double count progress`() {
        val flat = item("1", "Frieren", seasons = emptyList()).copy(
            season = 2, currentEp = 24, totalEp = 24
        )
        val matched = EpisodeFolderMatcher.match(
            listOf(file("Frieren.S01E01.mkv")), listOf(flat)
        )
        val (updated, _) = EpisodeFolderMatcher.apply(listOf(flat), matched.proposals)
        assertEquals(24, updated[0].currentEp)
        assertEquals(24, updated[0].totalEp)
    }

    @Test
    fun `punctuated title matches separated filename`() {
        val result = EpisodeFolderMatcher.match(
            listOf(file("Angel.Beats.06.720p.mkv")),
            listOf(item("1", "Angel Beats!"))
        )
        assertEquals(listOf(6), result.proposals.map { it.episode })
        assertTrue(result.unmatched.isEmpty())
    }

    @Test
    fun `joined title token matches`() {
        val result = EpisodeFolderMatcher.match(
            listOf(file("AngelBeats-06.mkv")),
            listOf(item("1", "Angel Beats"))
        )
        assertEquals(listOf(6), result.proposals.map { it.episode })
        assertTrue(result.unmatched.isEmpty())
    }

    @Test
    fun `joined title with one-letter typo matches`() {
        // 0.8.1 screenshot regression: release-group typo "AnglBeats"
        // against library title "Angel Beats!" matched nothing.
        val result = EpisodeFolderMatcher.match(
            listOf(file("Otakudesu_AnglBeats-06_720p.mp4")),
            listOf(item("1", "Angel Beats!"))
        )
        assertEquals(listOf(6), result.proposals.map { it.episode })
        assertTrue(result.proposals.all { it.itemId == "1" && it.season == 1 })
        assertTrue(result.unmatched.isEmpty())
    }

    @Test
    fun `ova files map to season zero specials`() {
        // 0.8.1 screenshot: both files were "No episode number in the
        // name" although the library holds Angel Beats!.
        val items = listOf(item("1", "Angel Beats!"))
        val result = EpisodeFolderMatcher.match(
            listOf(
                file("Otakudesu_AnglBeats-OVA01_720p.mp4"),
                file("Otakudesu_AnglBeats-OVA02_720p.mp4")
            ),
            items
        )
        assertEquals(
            listOf(0 to 1, 0 to 2),
            result.proposals.map { it.season to it.episode }.sortedBy { it.second }
        )
        assertTrue(result.proposals.all { it.itemId == "1" })
        assertTrue(result.unmatched.isEmpty())
        // apply() creates the specials season when the item has none.
        val (updated, changed) = EpisodeFolderMatcher.apply(items, result.proposals)
        assertEquals(2, changed)
        assertTrue(updated[0].seasons.any { it.number == 0 && it.episodes.size == 2 })
    }

    @Test
    fun `ona oad and sp files map to season zero specials`() {
        val items = listOf(item("1", "Angel Beats!"))
        for ((name, ep) in listOf(
            "AngelBeats.ONA01.mkv" to 1,
            "AngelBeats.OAD01.mkv" to 1,
            "AngelBeats.SP02.mkv" to 2
        )) {
            val result = EpisodeFolderMatcher.match(listOf(file(name)), items)
            assertEquals(listOf(0 to ep), result.proposals.map { it.season to it.episode })
            assertTrue(result.unmatched.isEmpty())
        }
    }

    @Test
    fun `explicit S00 numbering parses as specials`() {
        val items = listOf(item("1", "Angel Beats!"))
        val result = EpisodeFolderMatcher.match(
            listOf(
                file("AngelBeats.S00E01.mkv"),
                file("AngelBeats - 18.5 - S00E05.mkv")
            ),
            items
        )
        assertEquals(
            listOf(0 to 1, 0 to 5),
            result.proposals.map { it.season to it.episode }.sortedBy { it.second }
        )
        assertTrue(result.unmatched.isEmpty())
    }

    @Test
    fun `specials folder supplies season zero`() {
        val items = listOf(item("1", "Angel Beats!"))
        val result = EpisodeFolderMatcher.match(
            listOf(
                file("EP01.mkv", "Angel Beats!/Specials/EP01.mkv"),
                file("EP02.mkv", "Angel Beats!/Season 00/EP02.mkv")
            ),
            items
        )
        assertEquals(
            listOf(0 to 1, 0 to 2),
            result.proposals.map { it.season to it.episode }.sortedBy { it.second }
        )
        assertTrue(result.unmatched.isEmpty())
    }

    @Test
    fun `decimal recap episodes do not propose the integer episode`() {
        val items = listOf(item("1", "Angel Beats!"))
        val result = EpisodeFolderMatcher.match(
            listOf(
                file("AngelBeats.E13.5.mkv"),
                file("AngelBeats.S01E13.5.mkv"),
                file("AngelBeats - 18.5.mkv")
            ),
            items
        )
        assertTrue(result.proposals.isEmpty())
        assertEquals(3, result.unmatched.size)
        assertTrue(
            result.unmatched.all {
                it.reason == EpisodeFolderMatcher.UnmatchedReason.NoEpisodeNumber
            }
        )
    }

    @Test
    fun `match reports progress for every file including unmatched`() {
        val items = listOf(item("1", "Moonlit Harbor"))
        val progress = mutableListOf<Pair<Int, Int>>()
        val result = EpisodeFolderMatcher.match(
            listOf(
                file("Moonlit Harbor S01E01.mkv"),
                file("notes.txt"),
                file("Unknown Title S01E02.mkv"),
                file("Moonlit Harbor S01E02.mkv")
            ),
            items
        ) { done, total -> progress += done to total }
        assertEquals(
            listOf(0 to 4, 1 to 4, 2 to 4, 3 to 4, 4 to 4),
            progress
        )
        assertEquals(2, result.proposals.size)
        assertEquals(2, result.unmatched.size)
    }

    @Test
    fun `match progress callback can abort matching`() {
        val items = listOf(item("1", "Moonlit Harbor"))
        try {
            EpisodeFolderMatcher.match(
                listOf(
                    file("Moonlit Harbor S01E01.mkv"),
                    file("Moonlit Harbor S01E02.mkv")
                ),
                items
            ) { done, _ ->
                if (done == 1) throw IllegalStateException("stop")
            }
            fail("expected the abort exception to propagate")
        } catch (expected: IllegalStateException) {
            assertEquals("stop", expected.message)
        }
    }

}
