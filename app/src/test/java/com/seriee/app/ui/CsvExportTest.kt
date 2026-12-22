package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchStatus
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExportTest {

    private fun series(
        title: String,
        status: WatchStatus = WatchStatus.Watching,
        seasons: List<Season> = listOf(Season(number = 1, currentEp = 3, totalEp = 12)),
        rating: Int = 0,
        tags: List<String> = emptyList(),
        releaseDate: Long? = null
    ) = MediaItem(
        id = title,
        title = title,
        type = MediaType.Series,
        status = status,
        poster = "",
        seasons = seasons,
        rating = rating,
        tags = tags,
        releaseDate = releaseDate
    )

    @Test
    fun `header row is the documented column set`() {
        val csv = buildCollectionCsv(emptyList())
        assertEquals(
            "Title,Type,Status,Seasons,Episodes Watched,Episodes Total,Progress %,Rating,Release Year,Tags\r\n",
            csv
        )
    }

    @Test
    fun `series row maps progress rating year and tags`() {
        val item = series(
            title = "Test Show",
            seasons = listOf(
                Season(number = 1, currentEp = 3, totalEp = 12),
                Season(number = 2, currentEp = 0, totalEp = 10)
            ),
            rating = 4,
            tags = listOf("anime", "drama"),
            releaseDate = 1686787200000L // 2023-06-15T00:00:00Z
        )
        val lines = buildCollectionCsv(listOf(item)).split("\r\n")
        assertEquals("Test Show,Series,Watching,2,3,22,14,4,2023,anime; drama", lines[1])
    }

    @Test
    fun `movie row leaves seasons blank and counts a watched movie as one episode`() {
        val movie = MediaItem(
            id = "m1",
            title = "Film",
            type = MediaType.Movie,
            status = WatchStatus.Completed,
            poster = "",
            currentEp = 1
        )
        val lines = buildCollectionCsv(listOf(movie)).split("\r\n")
        assertEquals("Film,Movie,Completed,,1,1,100,,,", lines[1])
    }

    @Test
    fun `unrated and undated items export blank rating and year`() {
        val item = series(title = "Plain")
        val lines = buildCollectionCsv(listOf(item)).split("\r\n")
        assertEquals("Plain,Series,Watching,1,3,12,25,,,", lines[1])
    }

    @Test
    fun `rows are sorted by status then title like the PDF export`() {
        val csv = buildCollectionCsv(
            listOf(
                series(title = "Beta", status = WatchStatus.Completed),
                series(title = "Charlie"),
                series(title = "alpha")
            )
        )
        val titles = csv.split("\r\n").drop(1).filter { it.isNotEmpty() }
            .map { it.substringBefore(',') }
        assertEquals(listOf("alpha", "Charlie", "Beta"), titles)
    }

    @Test
    fun `fields with commas quotes and newlines are quoted per RFC 4180`() {
        assertEquals("\"He said \"\"Hi\"\", twice\"", escapeCsvField("He said \"Hi\", twice"))
        assertEquals("\"Line1\nLine2\"", escapeCsvField("Line1\nLine2"))
        assertEquals("plain", escapeCsvField("plain"))
    }

    @Test
    fun `formula-like leading characters are neutralised`() {
        assertEquals("'=2+5", escapeCsvField("=2+5"))
        assertEquals("'@SUM(A1:A9)", escapeCsvField("@SUM(A1:A9)"))
        assertEquals("' -10", escapeCsvField(" -10"))
        assertEquals("'+62", escapeCsvField("+62"))
        // A leading minus inside a normal title is untouched.
        assertEquals("Spider-Man", escapeCsvField("Spider-Man"))
        // Guard applies through the full document, not just the helper.
        val csv = buildCollectionCsv(listOf(series(title = "=evil")))
        assertTrue(csv.contains("\r\n'=evil,"))
    }

    @Test
    fun `release year follows the local zone, not UTC`() {
        // 2026-01-01T00:30 in Asia/Jakarta is still 2025-12-31 in UTC; the
        // UI shows the local date, so the export must agree (issue #196).
        val item = series(title = "New Year", releaseDate = 1767202200000L)
        val jakarta = buildCollectionCsv(listOf(item), ZoneId.of("Asia/Jakarta"))
            .split("\r\n")[1]
        assertEquals("New Year,Series,Watching,1,3,12,25,,2026,", jakarta)
        val utc = buildCollectionCsv(listOf(item), ZoneId.of("UTC")).split("\r\n")[1]
        assertEquals("New Year,Series,Watching,1,3,12,25,,2025,", utc)
    }

    @Test
    fun `non-positive release dates export a blank year, never 1970`() {
        for (bad in listOf(0L, -1L, Long.MIN_VALUE)) {
            val line = buildCollectionCsv(
                listOf(series(title = "Undated", releaseDate = bad)),
                ZoneId.of("Asia/Jakarta")
            ).split("\r\n")[1]
            assertEquals("Undated,Series,Watching,1,3,12,25,,,", line)
        }
    }

    @Test
    fun `formula guard skips broad whitespace and control prefixes`() {
        // Excel/Sheets trim more than space/tab before evaluating (issue #196).
        assertEquals("\"'\r=2+5\"", escapeCsvField("\r=2+5"))
        assertEquals("\"'\n=2+5\"", escapeCsvField("\n=2+5"))
        assertEquals("'\u000B=2+5", escapeCsvField("\u000B=2+5")) // vertical tab
        assertEquals("'\u000C=2+5", escapeCsvField("\u000C=2+5")) // form feed
        assertEquals("'\u00A0=2+5", escapeCsvField("\u00A0=2+5")) // NBSP
        assertEquals("'\uFEFF=2+5", escapeCsvField("\uFEFF=2+5")) // BOM
        assertEquals("'\u0001@SUM(A1)", escapeCsvField("\u0001@SUM(A1)")) // control
        // Whitespace-only and ordinary titles stay untouched.
        assertEquals("   ", escapeCsvField("   "))
        assertEquals(" \u00A0Title", escapeCsvField(" \u00A0Title"))
    }

    @Test
    fun `formula guard covers DDE pipe and percent triggers`() {
        assertEquals("'|calc|!A0", escapeCsvField("|calc|!A0"))
        assertEquals("' |calc", escapeCsvField(" |calc"))
        assertEquals("'%2+5", escapeCsvField("%2+5"))
        // Pipe/percent inside a normal title are untouched.
        assertEquals("A | B", escapeCsvField("A | B"))
        assertEquals("100% Love", escapeCsvField("100% Love"))
    }

    @Test
    fun `document uses CRLF line endings throughout`() {
        val csv = buildCollectionCsv(listOf(series(title = "A"), series(title = "B")))
        assertEquals(3, csv.split("\r\n").size - 1) // header + 2 rows, trailing CRLF
        assertTrue(csv.endsWith("\r\n"))
    }

    @Test
    fun `giant release date exports a blank year instead of an absurd one`() {
        val csv = buildCollectionCsv(
            listOf(series(title = "Far Future", releaseDate = Long.MAX_VALUE))
        )
        val lines = csv.split("\r\n")
        assertEquals("Far Future,Series,Watching,1,3,12,25,,,", lines[1])
    }

    @Test
    fun `sort order does not depend on device locale`() {
        // Issue #372: under a Turkish locale, "I".lowercase() is the
        // dotless ı, which would sort after "z"; ROOT keeps I < Z.
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            val csv = buildCollectionCsv(
                listOf(series(title = "Zebra"), series(title = "Istanbul"))
            )
            val lines = csv.split("\r\n")
            assertTrue(lines[1].startsWith("Istanbul,"))
            assertTrue(lines[2].startsWith("Zebra,"))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `cancelled export only deletes a provably empty destination`() {
        // Hunt8 C1: a provider may return a pre-existing document
        // for the chosen name; cancel/failure must not delete it.
        assertTrue(shouldDeleteExportDocument(0L))
        assertFalse(shouldDeleteExportDocument(1L))
        assertFalse(shouldDeleteExportDocument(4096L))
        assertFalse(shouldDeleteExportDocument(null))
    }
}
