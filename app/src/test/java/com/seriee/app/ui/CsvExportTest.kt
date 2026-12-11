package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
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
}
