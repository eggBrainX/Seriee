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

}
