package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotTitlesTest {

    @Test
    fun extractsTitlesAndDropsUiChrome() {
        val lines = listOf(
            "Continue Watching",
            "Frieren: Beyond Journey's End",
            "Ep 12",
            "12:45",
            "86%",
            "The Apothecary Diaries",
            "Search",
            "★ 8.7",
            "https://example.com/list",
        )
        assertEquals(
            listOf("Frieren: Beyond Journey's End", "The Apothecary Diaries"),
            ScreenshotTitles.extract(lines),
        )
    }

    @Test
    fun stripsNumberingEpisodeMarkersAndYears() {
        val lines = listOf(
            "1. My Idol, My Debut (2026)",
            "2) Solo Leveling S2E5",
            "- Dandadan - Episode 9",
            "• Kaiju No. 8 (2024) 7/12",
        )
        assertEquals(
            listOf("My Idol, My Debut", "Solo Leveling", "Dandadan", "Kaiju No. 8"),
            ScreenshotTitles.extract(lines),
        )
    }

    @Test
    fun dedupesCaseAndPunctuationVariants() {
        val lines = listOf("One Piece", "one piece!", "ONE  PIECE", "Naruto")
        assertEquals(listOf("One Piece", "Naruto"), ScreenshotTitles.extract(lines))
    }

    @Test
    fun dropsIndonesianChromeAndStatRows() {
        val lines = listOf("Sedang Ditonton", "Lanjut Nonton", "2024", "12 / 24", "Vinland Saga")
        assertEquals(listOf("Vinland Saga"), ScreenshotTitles.extract(lines))
    }

    @Test
    fun capsCandidateCount() {
        val lines = (1..50).map { "Title Number $it" }
        assertEquals(ScreenshotTitles.MAX_CANDIDATES, ScreenshotTitles.extract(lines).size)
    }

    @Test
    fun similarityScoresExactContainmentAndUnrelated() {
        assertEquals(1.0, ScreenshotTitles.similarity("One Piece", "one piece!"), 0.001)
        assertTrue(ScreenshotTitles.similarity("Frieren", "Frieren: Beyond Journey's End") < ScreenshotTitles.MATCH_THRESHOLD)
        assertTrue(ScreenshotTitles.similarity("Naruto", "One Piece") < ScreenshotTitles.MATCH_THRESHOLD)
        assertTrue(
            ScreenshotTitles.similarity("The Apothecary Diaries", "Apothecary Diaries") >=
                ScreenshotTitles.MATCH_THRESHOLD
        )
    }

    @Test
    fun nonLatinTitlesSurviveExtractionAndSimilarity() {
        val extracted = ScreenshotTitles.extract(listOf("進撃の巨人", "나의 아저씨"))
        assertEquals(listOf("進撃の巨人", "나의 아저씨"), extracted)
        assertEquals(1.0, ScreenshotTitles.similarity("進撃の巨人", "進撃の巨人"), 0.001)
    }

    @Test
    fun prefixTitlesDoNotAutoMatch() {
        assertTrue(
            ScreenshotTitles.similarity("Star", "Stargate") <
                ScreenshotTitles.MATCH_THRESHOLD
        )
        assertTrue(
            ScreenshotTitles.similarity("Naruto", "Naruto Shippuden") <
                ScreenshotTitles.MATCH_THRESHOLD
        )
        assertTrue(!ScreenshotTitles.isConfidentMatch(1.0, 1.0))
        assertTrue(ScreenshotTitles.isConfidentMatch(1.0, 0.5))
    }

    private fun hit(
        source: String,
        id: String,
        title: String,
        year: String = "2024",
        type: MediaType = MediaType.Series,
        poster: String = "https://cdn.example/p.jpg",
        altTitles: List<String> = emptyList()
    ) = MetadataResult(
        source = source,
        sourceId = id,
        title = title,
        posterUrl = poster,
        description = "",
        tags = emptyList(),
        seasonEpisodeCounts = listOf(12),
        streamCandidates = emptyList(),
        year = year,
        type = type,
        altTitles = altTitles
    )

    @Test
    fun exactMatchFromTwoSourcesIsConfident() {
        // AniList and TMDB both return the exact title: corroboration,
        // not a zero-margin ambiguity.
        val hits = listOf(
            hit("AniList", "1", "Moonlit Harbor"),
            hit("TMDB", "2", "Moonlit Harbor")
        )
        val best = ScreenshotTitles.confidentMatch("Moonlit Harbor", hits)
        assertEquals("AniList", best?.source)
        // A poster-bearing corroborating hit wins over a posterless one.
        val posterlessFirst = listOf(
            hit("AniList", "1", "Moonlit Harbor", poster = ""),
            hit("TMDB", "2", "Moonlit Harbor")
        )
        assertEquals(
            "TMDB",
            ScreenshotTitles.confidentMatch("Moonlit Harbor", posterlessFirst)?.source
        )
    }

    @Test
    fun sameTitleRemakeFromDifferentYearStillBlocksAutoAdd() {
        val hits = listOf(
            hit("AniList", "1", "Moonlit Harbor", year = "2024"),
            hit("TMDB", "2", "Moonlit Harbor", year = "1998")
        )
        assertEquals(null, ScreenshotTitles.confidentMatch("Moonlit Harbor", hits))
        // A different work at the same score also blocks.
        val rivals = listOf(
            hit("AniList", "1", "Moonlit Harbor"),
            hit("TMDB", "2", "Moonlit Harbor Nights")
        )
        // "Moonlit Harbor Nights" scores 2/3 against the candidate,
        // inside the margin of an exact 1.0? No: 1.0 - 0.667 >= 0.08,
        // so the exact hit still wins.
        assertEquals(
            "AniList",
            ScreenshotTitles.confidentMatch("Moonlit Harbor", rivals)?.source
        )
    }

    @Test
    fun sampleSizeIsOverflowSafeForExtremeDimensions() {
        assertEquals(2, ScreenshotTitles.sampleSize(1080, 2400))
        assertEquals(1, ScreenshotTitles.sampleSize(1080, 1920))
        assertEquals(2, ScreenshotTitles.sampleSize(4096, 4096))
        assertEquals(1, ScreenshotTitles.sampleSize(0, 0))
        assertEquals(1, ScreenshotTitles.sampleSize(-5, 100))
        // Crafted header: must terminate with a bounded power of two.
        val sample = ScreenshotTitles.sampleSize(Int.MAX_VALUE, Int.MAX_VALUE)
        assertTrue(sample > 0)
        assertTrue(Int.MAX_VALUE / sample <= 2048 || sample == (1 shl 20))
        val wide = ScreenshotTitles.sampleSize(Int.MAX_VALUE, 10)
        assertTrue(wide > 0 && Int.MAX_VALUE / wide <= 2048)
    }

    @Test
    fun fuzzySimilarityForgivesOcrTyposButNotPrefixes() {
        // One wrong glyph on a poster read still clears the bar...
        assertTrue(ScreenshotTitles.similarity("Moon Harb0r", "Moon Harbor") >= 0.6)
        assertTrue(ScreenshotTitles.similarity("Clockwork Gardem", "Clockwork Garden") >= 0.6)
        // ...while a short prefix of a longer title does not.
        assertTrue(ScreenshotTitles.similarity("Star", "Stargate") < 0.6)
        assertTrue(ScreenshotTitles.similarity("Dark", "Dark Matter") < 0.6)
    }

    @Test
    fun cjkTitlesSurviveAndFuzzyMatch() {
        val lines = listOf("紫のダリア", "달빛 항구", "月光港湾")
        assertEquals(lines, ScreenshotTitles.extract(lines))
        // One misread glyph in a CJK title still scores high.
        assertTrue(ScreenshotTitles.similarity("紫のダリヤ", "紫のダリア") >= 0.6)
        assertTrue(ScreenshotTitles.similarity("달빛 항구", "달빛 항구") == 1.0)
    }

    @Test
    fun rankCandidatesScoresAndMarksConfident() {
        val hits = listOf(
            hit("TMDB", "2", "Moon Harbor Nights"),
            hit("AniList", "1", "Moon Harbor"),
            hit("TVMaze", "3", "Paper Moon Cafe"),
        )
        val ranked = ScreenshotTitles.rankCandidates("Moon Harb0r", hits)
        assertEquals("Moon Harbor", ranked.first().hit.title)
        assertTrue(ranked.first().confidence >= 0.85)
        assertTrue(ranked.first().confident)
        assertTrue(ranked.drop(1).none { it.confident })
        // Same work from two sources collapses to one review row.
        val dupes = ScreenshotTitles.rankCandidates(
            "Moon Harbor",
            listOf(hit("AniList", "1", "Moon Harbor"), hit("TMDB", "2", "Moon Harbor")),
        )
        assertEquals(1, dupes.size)
    }

    @Test
    fun levenshteinRatioBasics() {
        assertEquals(1.0, ScreenshotTitles.levenshteinRatio("abc", "abc"), 0.0)
        assertEquals(0.0, ScreenshotTitles.levenshteinRatio("", "abc"), 0.0)
        assertTrue(ScreenshotTitles.levenshteinRatio("harbor", "harb0r") > 0.8)
    }
}
