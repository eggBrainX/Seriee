package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Fixture tests for Letterboxd / IMDb / MyDramaList file import (#406). */
class FileImportParsersTest {

    private fun zipOf(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun letterboxdZipRejectsEntryOverPerEntryCap() {
        // A repetitive 33MB entry compresses tiny but expands past the
        // 32MB per-entry cap: it must be refused, not silently skipped.
        val bytes = zipOf("watched.csv" to "a".repeat(33 * 1024 * 1024))
        assertThrows(IllegalArgumentException::class.java) {
            FileImportParsers.parseLetterboxd(bytes, "letterboxd-export.zip")
        }
    }

    @Test
    fun letterboxdZipRejectsTotalDecompressedOverBudget() {
        // Three individually-legal 22MB entries blow the total budget.
        val chunk = "a".repeat(22 * 1024 * 1024)
        val bytes = zipOf("a.csv" to chunk, "b.csv" to chunk, "c.csv" to chunk)
        assertThrows(IllegalArgumentException::class.java) {
            FileImportParsers.parseLetterboxd(bytes, "letterboxd-export.zip")
        }
    }

    @Test
    fun imdbTvMovieIsAMovieNotASeries() {
        val csv = """
            Const,Your Rating,Date Rated,Title,URL,Title Type,IMDb Rating,Runtime (mins),Year,Genres,Num Votes,Release Date,Directors
            tt0000001,5,2024-01-01,Some Film,https://www.imdb.com/title/tt0000001/,tvMovie,7.0,90,2020,Drama,100,2020-01-01,Dir
        """.trimIndent()
        val items = FileImportParsers.parseImdb(csv.toByteArray(Charsets.UTF_8))
        assertEquals(MediaType.Movie, items.single().type)
    }

    @Test
    fun csvReaderHandlesQuotesCommasAndNewlines() {
        val rows = FileImportParsers.parseCsv(
            "\uFEFFName,Note\r\n\"Film, The\",\"line one\nline \"\"two\"\"\"\r\nPlain,x"
        )
        assertEquals(3, rows.size)
        assertEquals("Film, The", rows[1][0])
        assertEquals("line one\nline \"two\"", rows[1][1])
        assertEquals("Plain", rows[2][0])
    }

    @Test
    fun letterboxdZipMergesWatchedRatingsWatchlistAndDiary() {
        val bytes = zipOf(
            "watched.csv" to """
                Date,Name,Year,Letterboxd URI
                2026-01-01,Parasite,2019,https://boxd.it/film/parasite-2019/
                2026-01-02,Oldboy,2003,https://boxd.it/film/oldboy/
            """.trimIndent(),
            "ratings.csv" to """
                Date,Name,Year,Letterboxd URI,Rating
                2026-01-01,Parasite,2019,https://boxd.it/film/parasite-2019/,4.5
            """.trimIndent(),
            "watchlist.csv" to """
                Date,Name,Year,Letterboxd URI
                2026-01-03,Decision to Leave,2022,https://boxd.it/film/decision-to-leave/
            """.trimIndent(),
            "diary.csv" to """
                Date,Name,Year,Letterboxd URI,Rating,Rewatch,Tags,Watched Date
                2026-01-01,Parasite,2019,https://boxd.it/film/parasite-2019/,4.5,,favourite,2026-01-01
                2026-02-01,Parasite,2019,https://boxd.it/film/parasite-2019/,5,Yes,favourite,2026-02-01
            """.trimIndent(),
            "profile.csv" to "Username\negi"
        )
        val items = FileImportParsers.parseLetterboxd(bytes, "letterboxd-export.zip")
        assertEquals(3, items.size)
        val parasite = items.first { it.title == "Parasite" }
        assertEquals(WatchStatus.Completed, parasite.status)
        assertEquals(MediaType.Movie, parasite.type)
        assertEquals(5, parasite.rating) // last diary rating wins, 5 stars
        assertEquals(1, parasite.rewatchCount)
        assertEquals("letterboxd-parasite-2019", parasite.id)
        assertEquals(listOf("favourite"), parasite.tags)
        val planned = items.first { it.title == "Decision to Leave" }
        assertEquals(WatchStatus.PlanToWatch, planned.status)
        assertEquals(0, planned.currentEp)
    }

    @Test
    fun letterboxdSingleWatchlistCsv() {
        val csv = """
            Date,Name,Year,Letterboxd URI
            2026-01-03,"Film, With Comma",2020,https://boxd.it/film/film-with-comma/
        """.trimIndent()
        val items = FileImportParsers.parseLetterboxd(
            csv.toByteArray(Charsets.UTF_8), "watchlist.csv"
        )
        assertEquals(1, items.size)
        assertEquals("Film, With Comma", items[0].title)
        assertEquals(WatchStatus.PlanToWatch, items[0].status)
    }

    @Test
    fun imdbRatingsCsvMapsTypeRatingAndGenres() {
        val csv = """
            Const,Your Rating,Date Rated,Title,URL,Title Type,IMDb Rating,Runtime (mins),Year,Genres,Num Votes,Release Date,Directors
            tt6751668,9,2026-01-01,Parasite,https://www.imdb.com/title/tt6751668/,movie,8.5,132,2019,"Drama, Thriller",900000,2019-05-30,Bong Joon Ho
            tt0903747,10,2026-01-02,Breaking Bad,https://www.imdb.com/title/tt0903747/,tvSeries,9.5,49,2008,"Crime, Drama",2000000,2008-01-20,Vince Gilligan
            tt1234567,8,2026-01-03,Some Episode,https://www.imdb.com/title/tt1234567/,tvEpisode,8.0,45,2009,Drama,1000,2009-01-01,X
        """.trimIndent()
        val items = FileImportParsers.parseImdb(csv.toByteArray(Charsets.UTF_8))
        assertEquals(2, items.size) // episode skipped
        val parasite = items.first { it.title == "Parasite" }
        assertEquals(MediaType.Movie, parasite.type)
        assertEquals(WatchStatus.Completed, parasite.status)
        assertEquals(5, parasite.rating) // 9/2 rounds to 5
        assertEquals(listOf("Drama", "Thriller"), parasite.tags)
        assertEquals("imdb-tt6751668", parasite.id)
        val bb = items.first { it.title == "Breaking Bad" }
        assertEquals(MediaType.Series, bb.type)
        assertEquals(49, bb.episodeDurationMin)
    }

    @Test
    fun imdbWatchlistUnratedIsPlanToWatch() {
        val csv = """
            Position,Const,Created,Modified,Description,Title,URL,Title Type,IMDb Rating,Runtime (mins),Year,Genres,Num Votes,Release Date,Directors,Your Rating,Date Rated
            1,tt7462410,2026-01-01,2026-01-01,,Decision to Leave,https://www.imdb.com/title/tt7462410/,movie,7.3,139,2022,"Drama, Mystery",50000,2022-05-23,Park Chan-wook,,
            2,tt6751668,2026-01-01,2026-01-01,,Parasite,https://www.imdb.com/title/tt6751668/,movie,8.5,132,2019,Drama,900000,2019-05-30,Bong Joon Ho,9,2026-01-02
        """.trimIndent()
        val items = FileImportParsers.parseImdb(csv.toByteArray(Charsets.UTF_8))
        assertEquals(WatchStatus.PlanToWatch, items[0].status)
        assertEquals(WatchStatus.Completed, items[1].status)
        assertEquals(5, items[1].rating)
    }

    @Test
    fun mdlCsvFlexibleHeadersProgressAndScore() {
        val csv = """
            Title,Status,Episodes Watched,Total Episodes,Score,Type,Year
            Crash Landing on You,Completed,16,16,9.0,Drama,2019
            My Mister,Watching,5/16,,8.5,Drama,2018
            Oldboy,Plan to Watch,0,1,,Movie,2003
            Dropped Show,Dropped,3,16,4.0,Drama,2020
        """.trimIndent()
        val items = FileImportParsers.parseMyDramaList(
            csv.toByteArray(Charsets.UTF_8), "mydramalist.csv"
        )
        assertEquals(4, items.size)
        val cloy = items.first { it.title == "Crash Landing on You" }
        assertEquals(cloy.toString(), WatchStatus.Completed, cloy.status)
        assertEquals(16, cloy.currentEp)
        assertEquals(5, cloy.rating) // 9/2 -> 5
        val mister = items.first { it.title == "My Mister" }
        assertEquals(WatchStatus.Watching, mister.status)
        assertEquals(5, mister.currentEp)
        assertEquals(16, mister.totalEp)
        val oldboy = items.first { it.title == "Oldboy" }
        assertEquals(MediaType.Movie, oldboy.type)
        assertEquals(WatchStatus.PlanToWatch, oldboy.status)
        assertEquals(WatchStatus.Dropped, items[3].status)
        assertEquals(2, items[3].rating) // 4/2
    }

    @Test
    fun mdlSavedHtmlBestEffortRows() {
        val html = """
            <html><body>
            <a href="/shows/top">Top Shows</a>
            <table>
            <tr><td><a href="/35729-crash-landing-on-you" class="text-primary"><b>Crash Landing on You</b></a></td>
            <td>16/16</td><td>9.0</td></tr>
            <tr><td><a href="/12345-my-mister"><b>My Mister</b></a></td>
            <td>5/16</td><td>8.5</td></tr>
            </table>
            <a href="/99999-genre-romance">Romance</a>
            </body></html>
        """.trimIndent()
        val items = FileImportParsers.parseMyDramaList(
            html.toByteArray(Charsets.UTF_8), "dramalist.html"
        )
        assertEquals(2, items.size)
        val cloy = items.first { it.title == "Crash Landing on You" }
        assertEquals("mdl-35729", cloy.id)
        assertEquals(WatchStatus.Completed, cloy.status)
        assertEquals(16, cloy.currentEp)
        val mister = items.first { it.title == "My Mister" }
        assertEquals(WatchStatus.Watching, mister.status)
        assertEquals(5, mister.currentEp)
        assertEquals(16, mister.totalEp)
    }

    @Test
    fun unknownFilesYieldNoEntries() {
        assertTrue(
            FileImportParsers.parseImdb("a,b\n1,2".toByteArray()).isEmpty()
        )
        assertTrue(
            FileImportParsers.parseMyDramaList(
                "a,b\n1,2".toByteArray(), "x.csv"
            ).isEmpty()
        )
        assertTrue(
            FileImportParsers.parseLetterboxd(
                "a,b\n1,2".toByteArray(), "watched.csv"
            ).isEmpty()
        )
    }

    @Test
    fun csvColumnFloodIsCappedAndFlaggedTruncated() {
        val result = FileImportParsers.parseCsvResult(
            "Title" + ",".repeat(200_000) + "\nFilm" + ",".repeat(200_000)
        )
        assertTrue(result.truncated)
        assertTrue(result.entries.all { it.size <= 64 })
    }

    @Test
    fun letterboxdZipSameBasenameInDifferentFoldersBothImport() {
        val header = "Date,Name,Year,Letterboxd URI\n"
        val bytes = zipOf(
            "a/watched.csv" to header + "2024-01-01,Film A,2000,https://boxd.it/film/a/\n",
            "b/watched.csv" to header + "2024-01-01,Film B,2001,https://boxd.it/film/b/\n"
        )
        val titles = FileImportParsers.parseLetterboxd(bytes, "export.zip")
            .map { it.title }.toSet()
        assertEquals(setOf("Film A", "Film B"), titles)
    }

    @Test
    fun letterboxdUnknownCsvIsNotGuessedAsWatched() {
        val csv = "Name,Year\nSome Film,2000\n"
        assertTrue(
            FileImportParsers.parseLetterboxd(csv.toByteArray(), "mystery.csv").isEmpty()
        )
    }

    @Test
    fun mdlHtmlStatusScoreAndDateAreNotProgress() {
        val html = """
            <table>
            <tr><td><a href="/111-dropped-show">Dropped Show</a></td>
            <td>Dropped</td><td>12/05</td><td>Score 7.5</td></tr>
            <tr><td><a href="/222-held-show">Held Show</a></td>
            <td>On Hold</td><td>3/16</td><td>8.0</td></tr>
            </table>
        """.trimIndent()
        val items = FileImportParsers.parseMyDramaList(
            html.toByteArray(Charsets.UTF_8), "dramalist.html"
        )
        val dropped = items.first { it.title == "Dropped Show" }
        assertEquals(WatchStatus.Dropped, dropped.status)
        assertEquals(4, dropped.rating)
        val held = items.first { it.title == "Held Show" }
        assertEquals(WatchStatus.OnHold, held.status)
        assertEquals(3, held.currentEp)
        assertEquals(4, held.rating)
    }

    @Test
    fun imdbOverCapIsFlaggedTruncated() {
        val rows = (1..20_005).joinToString("\n") {
            "tt$it,8,2024-01-01,Film $it,https://x,movie,7,90,2020,Drama,1,2020,D"
        }
        val csv = "Const,Your Rating,Date Rated,Title,URL,Title Type,IMDb Rating," +
            "Runtime (mins),Year,Genres,Num Votes,Release Date,Directors\n" + rows
        val result = FileImportParsers.parseImdbResult(csv.toByteArray(Charsets.UTF_8))
        assertTrue(result.truncated)
        assertEquals(20_000, result.entries.size)
    }

}
