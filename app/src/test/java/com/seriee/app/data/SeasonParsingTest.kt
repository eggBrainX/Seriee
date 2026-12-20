package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeasonParsingTest {

    @Test
    fun `parses numeric season`() {
        assertEquals(4, parseSeasonNumberFromText("Re:Zero Season 4"))
        assertEquals(2, parseSeasonNumberFromText("Some Show Season-2"))
        assertEquals(3, parseSeasonNumberFromText("Some Show Season: 3"))
    }

    @Test
    fun `parses roman numeral season`() {
        assertEquals(4, parseSeasonNumberFromText("Some Show Season IV"))
        assertEquals(1, parseSeasonNumberFromText("Some Show Season I"))
    }

    @Test
    fun `parses ordinal season and split cour`() {
        assertEquals(2, parseSeasonNumberFromText("Some Show 2nd Season"))
        assertEquals(2, parseSeasonNumberFromText("Some Show Part 2"))
        assertEquals(2, parseSeasonNumberFromText("Some Show Cour 2"))
        assertEquals(2, parseSeasonNumberFromText("Some Show 2nd Cour"))
    }

    @Test
    fun `cour counts as part only without a named season`() {
        assertEquals(
            2,
            detectSeasonNumber("Though I Am an Inept Villainess Cour 2", emptyList(), null)
        )
        // A named season still wins over the cour number.
        assertEquals(3, detectSeasonNumber("Show Season 3 Cour 2", emptyList(), null))
        assertNull(parseSeasonNumberFromText("Some Show Court 2"))
    }

    @Test
    fun `explicit season wins over part and synonyms fill the gap`() {
        // Inside one title, "Season N" already beats "Part M".
        assertEquals(3, detectSeasonNumber("Show Season 3 Part 2", emptyList(), null))
        // AniList often names the season only in a synonym.
        assertEquals(
            3,
            detectSeasonNumber("BEASTARS Final Season Part 2", listOf("BEASTARS Season 3 Part 2"), null)
        )
        // A named season anywhere (here the query) beats a bare "Part 2":
        // Attack on Titan Final Season Part 2 really is season 4.
        assertEquals(
            4,
            detectSeasonNumber("Attack on Titan Final Season Part 2", listOf("SnK 4"), "Season 4")
        )
        // Without a named season the part is the best guess.
        assertEquals(
            2,
            detectSeasonNumber("Attack on Titan Final Season Part 2", listOf("SnK 4"), null)
        )
        // The query is the last resort only.
        assertEquals(4, detectSeasonNumber("Some Show", emptyList(), "Some Show Season 4"))
        assertNull(detectSeasonNumber("Arcane", emptyList(), null))
    }

    @Test
    fun `parses shorthand season code`() {
        assertEquals(4, parseSeasonNumberFromText("Some Show S4"))
        assertEquals(4, parseSeasonNumberFromText("Some Show S04"))
        assertEquals(4, parseSeasonNumberFromText("Some Show - S4 - Episode 1"))
    }

    @Test
    fun `rejects missing or out of range seasons`() {
        assertNull(parseSeasonNumberFromText(null))
        assertNull(parseSeasonNumberFromText(""))
        assertNull(parseSeasonNumberFromText("Arcane"))
        assertNull(parseSeasonNumberFromText("Season 0"))
        assertNull(parseSeasonNumberFromText("Season 99"))
    }

    @Test
    fun `does not confuse words containing s and digits`() {
        assertNull(parseSeasonNumberFromText("Se7en"))
        assertNull(parseSeasonNumberFromText("News4"))
    }
}
