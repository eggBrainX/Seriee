package com.seriee.app.data

import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchJournalTest {

    private val day = 86_400_000L
    private val base = 1_767_225_600_000L // 2026-01-01T00:00:00Z

    private fun item(
        id: String = "a",
        title: String = "Alpha",
        updatedAt: Long = base,
        notes: Map<String, String> = emptyMap(),
        ratings: Map<String, Int> = emptyMap(),
        seasonRatings: Map<String, Int> = emptyMap()
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = WatchStatus.Watching,
        poster = "",
        updatedAt = updatedAt,
        episodeNotes = notes,
        episodeRatings = ratings,
        seasonRatings = seasonRatings
    )

    private fun event(
        itemId: String = "a",
        season: Int = 1,
        episode: Int = 1,
        count: Int = 1,
        at: Long
    ) = WatchEvent(itemId, "Alpha", MediaType.Series, season, episode, count, at)

    @Test
    fun noteAndRatingFoldIntoMatchingWatchEvent() {
        val entries = WatchJournal.build(
            listOf(
                item(
                    notes = mapOf("S1E2" to "Great twist"),
                    ratings = mapOf("S1E2" to 5)
                )
            ),
            listOf(event(episode = 2, at = base + day), event(episode = 1, at = base))
        )
        assertEquals(2, entries.size)
        val folded = entries.first()
        assertEquals("Great twist", folded.note)
        assertEquals(5, folded.rating)
        assertEquals(1, folded.watchedCount)
        assertEquals(base + day, folded.at)
    }

    @Test
    fun undatedNoteFallsBackToItemUpdatedAtAndSeasonRatingUsesSeasonEvent() {
        val entries = WatchJournal.build(
            listOf(
                item(
                    updatedAt = base + 3 * day,
                    notes = mapOf("S2E1" to "New arc"),
                    seasonRatings = mapOf("S1" to 4)
                )
            ),
            listOf(event(season = 1, episode = 8, at = base + day))
        )
        val note = entries.first { it.hasNote }
        assertEquals(base + 3 * day, note.at)
        val season = entries.first { it.episode == null }
        assertEquals(4, season.rating)
        assertEquals(base + day, season.at)
        // The season event itself still appears as a watched entry.
        assertTrue(entries.any { it.isWatched && it.episode == 8 })
    }

    @Test
    fun blankNotesAndInvalidRatingsAreSkipped() {
        val entries = WatchJournal.build(
            listOf(
                item(
                    notes = mapOf("S1E1" to "  ", "bogus" to "x"),
                    ratings = mapOf("S1E1" to 9),
                    seasonRatings = mapOf("S1" to 0)
                )
            ),
            emptyList()
        )
        assertTrue(entries.isEmpty())
    }

    @Test
    fun filterByKindAndSearchTitleOrNote() {
        val entries = WatchJournal.build(
            listOf(
                item(notes = mapOf("S1E1" to "Cried at the ending")),
                item(id = "b", title = "Beta", ratings = mapOf("S1E1" to 3))
            ),
            listOf(event(itemId = "b", at = base))
        )
        assertEquals(
            1,
            WatchJournal.filter(entries, "cried", JournalFilter.All).size
        )
        assertEquals(
            1,
            WatchJournal.filter(entries, "beta", JournalFilter.Ratings).size
        )
        assertEquals(
            0,
            WatchJournal.filter(entries, "", JournalFilter.Notes)
                .count { it.title == "Beta" }
        )
        assertTrue(
            WatchJournal.filter(entries, "", JournalFilter.Watched)
                .all { it.isWatched }
        )
    }

    @Test
    fun groupByDayNewestFirstInZone() {
        val entries = WatchJournal.build(
            listOf(item(notes = mapOf("S1E1" to "n"))),
            listOf(event(episode = 3, at = base + 2 * day))
        )
        val groups = WatchJournal.groupByDay(entries, ZoneId.of("UTC"))
        assertEquals(2, groups.size)
        assertTrue(groups[0].date.isAfter(groups[1].date))
    }

    @Test
    fun markdownExportGroupsEscapesAndQuotesNotes() {
        val entries = WatchJournal.build(
            listOf(
                item(
                    title = "Alpha *Star*",
                    notes = mapOf("S1E2" to "Line one\nLine [two]"),
                    ratings = mapOf("S1E2" to 4),
                    seasonRatings = mapOf("S1" to 5)
                )
            ),
            listOf(event(episode = 2, at = base))
        )
        val md = WatchJournal.toMarkdown(
            entries,
            zone = ZoneId.of("UTC"),
            locale = Locale.ENGLISH
        )
        assertTrue(md.startsWith("# Seriee Watch Journal"))
        assertTrue(md.contains("## Thursday, 1 January 2026"))
        assertTrue(md.contains("**Alpha \\*Star\\*** · S1E2 · ★★★★☆"))
        assertTrue(md.contains("  > Line one"))
        assertTrue(md.contains("  > Line \\[two\\]"))
        assertTrue(md.contains("Season 1 · ★★★★★"))
    }

    @Test
    fun deletedTitleWatchEventKeepsSnapshotTitle() {
        val entries = WatchJournal.build(
            emptyList(),
            listOf(event(itemId = "gone", at = base))
        )
        assertEquals(1, entries.size)
        assertEquals("Alpha", entries[0].title)
        assertEquals("", entries[0].poster)
    }
}
