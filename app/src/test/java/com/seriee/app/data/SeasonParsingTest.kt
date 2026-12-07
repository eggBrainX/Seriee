package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

/**
 * Issue #103: season sub-objects in stored/imported JSON were parsed raw, so a
 * negative season totalEp survived into [MediaItem.watchedEpisodes], whose
 * coerceIn(0, totalEp) then threw on every progress display - a crash loop.
 * Parsing must clamp the season counters the same way it clamps the
 * item-level ones.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeasonFieldSanitizeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun parseItemWithSeason(seasonJson: String): MediaItem {
        val json = """[{"id":"s1","title":"Show","type":"Series","status":"Watching","currentEp":0,"totalEp":12,"seasons":[$seasonJson]}]"""
        return SerieeRepository(context).parseBackupJson(json).payload.items.single()
    }

    @Test
    fun `negative season totalEp is coerced to 1`() {
        val item = parseItemWithSeason("""{"number":1,"currentEp":0,"totalEp":-5}""")
        assertEquals(1, item.seasons.single().totalEp)
    }

    @Test
    fun `season currentEp above totalEp is clamped`() {
        val item = parseItemWithSeason("""{"number":1,"currentEp":30,"totalEp":12}""")
        assertEquals(12, item.seasons.single().currentEp)
    }

    @Test
    fun `negative season currentEp is coerced to 0`() {
        val item = parseItemWithSeason("""{"number":1,"currentEp":-3,"totalEp":12}""")
        assertEquals(0, item.seasons.single().currentEp)
    }

    @Test
    fun `watchedEpisodes does not throw for a negative season totalEp`() {
        val item = parseItemWithSeason("""{"number":1,"currentEp":3,"totalEp":-5}""")
        // totalEp coerces to 1 and currentEp clamps into 0..1.
        assertEquals(1, item.watchedEpisodes)
    }
}
