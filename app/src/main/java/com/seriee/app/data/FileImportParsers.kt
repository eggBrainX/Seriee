package com.seriee.app.data

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure, on-device parsers for file-based collection imports (issue #406):
 * Letterboxd (official export .zip or a single CSV), IMDb (ratings /
 * watchlist CSV) and MyDramaList (CSV with flexible headers, or a saved
 * dramalist HTML page — MDL has no official export, so that route is
 * best-effort and documented as such in the UI help text).
 *
 * No network, no scraping, no credentials: the user picks a file they
 * exported or saved themselves, exactly like the MyAnimeList XML route.
 * Everything here is Android-free so fixtures can cover it on the JVM.
 */
object FileImportParsers {

    const val SOURCE_LETTERBOXD = "Letterboxd"
    const val SOURCE_IMDB = "IMDb"
    const val SOURCE_MDL = "MyDramaList"

    /** Same entry ceiling as the MAL parser. */
    const val MAX_ENTRIES = 20_000

    /** Per-CSV cap inside a Letterboxd zip (the outer file is already
     *  bounded by the caller's read cap). */
    private const val MAX_ZIP_ENTRY_BYTES = 32L * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 64

    /**
     * Total decompressed budget across all zip entries: without it, a
     * small crafted archive of repetitive CSVs expands past the outer
     * file cap into gigabytes of retained strings (zip bomb).
     */
    private const val MAX_TOTAL_DECOMPRESSED_BYTES = 64L * 1024 * 1024
    private const val MAX_FIELD_CHARS = 4_000

    // ------------------------------------------------------------------ CSV

    /**
     * Minimal RFC 4180 reader: quoted fields, embedded commas/newlines,
     * doubled quotes, CRLF and a leading BOM. Rows beyond [MAX_ENTRIES]
     * (plus header) are dropped so a crafted file cannot force unbounded
     * work; fields are truncated to [MAX_FIELD_CHARS].
     */
    fun parseCsv(text: String): List<List<String>> {
        val src = text.removePrefix("\uFEFF")
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endField() {
            row.add(field.toString().take(MAX_FIELD_CHARS))
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = ArrayList()
        }
        while (i < src.length && rows.size <= MAX_ENTRIES) {
            val c = src[i]
            when {
                inQuotes -> when {
                    c == '"' && i + 1 < src.length && src[i + 1] == '"' -> {
                        field.append('"'); i++
                    }
                    c == '"' -> inQuotes = false
                    else -> field.append(c)
                }
                c == '"' && field.isEmpty() -> inQuotes = true
                c == ',' -> endField()
                c == '\n' -> endRow()
                c == '\r' -> Unit // CRLF: the \n ends the row
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** Header lookup by normalised name (lowercase, alphanumerics only). */
    private class Table(rows: List<List<String>>) {
        val headers: List<String> =
            rows.firstOrNull()?.map { norm(it) } ?: emptyList()
        val body: List<List<String>> = rows.drop(1)

        fun col(vararg names: String): Int {
            for (name in names) {
                val idx = headers.indexOf(norm(name))
                if (idx >= 0) return idx
            }
            return -1
        }

        fun has(vararg names: String): Boolean = col(*names) >= 0
    }

    private fun norm(s: String): String =
        s.lowercase().filter { it.isLetterOrDigit() }

    private fun List<String>.at(idx: Int): String =
        if (idx in indices) this[idx].trim() else ""

    private fun stableId(prefix: String, key: String, title: String): String {
        val k = key.trim().ifBlank {
            abs(title.lowercase().hashCode().toLong()).toString()
        }
        return "$prefix-$k"
    }

    private fun yearMillis(year: Int): Long? =
        if (year in 1900..2100) {
            java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                set(year, 0, 1, 0, 0, 0); set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis
        } else null

    // ------------------------------------------------------------ Letterboxd

    /**
     * Letterboxd export. Accepts the official `.zip` (watched.csv,
     * ratings.csv, watchlist.csv, diary.csv merged by film URI; diary
     * rewatch flags become [MediaItem.rewatchCount]) or any single one of
     * those CSVs (kind inferred from the file name, then the headers).
     */
    fun parseLetterboxd(bytes: ByteArray, fileName: String): List<MediaItem> {
        val csvs = LinkedHashMap<String, String>()
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var count = 0
                var totalBytes = 0L
                while (true) {
                    val entry = zip.nextEntry ?: break
                    // Oversized archives are refused outright (callers map
                    // this to an invalid-file error) instead of silently
                    // importing a partial subset as if it were complete.
                    if (++count > MAX_ZIP_ENTRIES) {
                        throw IllegalArgumentException("Too many entries in archive")
                    }
                    val name = entry.name.substringAfterLast('/').lowercase()
                    if (!entry.isDirectory && name.endsWith(".csv")) {
                        val data = zip.readBounded(MAX_ZIP_ENTRY_BYTES)
                            ?: throw IllegalArgumentException("Archive entry too large: $name")
                        totalBytes += data.size
                        if (totalBytes > MAX_TOTAL_DECOMPRESSED_BYTES) {
                            throw IllegalArgumentException("Archive decompressed size exceeds limit")
                        }
                        csvs[name] = data.toString(Charsets.UTF_8)
                    }
                    zip.closeEntry()
                }
            }
        } else {
            csvs[fileName.substringAfterLast('/').lowercase()] =
                bytes.toString(Charsets.UTF_8)
        }

        // Merge every known sheet into one record per film.
        data class Film(
            var title: String = "",
            var year: Int = 0,
            var uri: String = "",
            var watched: Boolean = false,
            var watchlisted: Boolean = false,
            var rating: Double = 0.0,
            var rewatches: Int = 0,
            var tags: List<String> = emptyList()
        )
        val films = LinkedHashMap<String, Film>()
        fun filmFor(uri: String, title: String, year: Int): Film {
            val key = uri.ifBlank { "${norm(title)}-$year" }
            return films.getOrPut(key) { Film(title = title, year = year, uri = uri) }
        }
        // Diary first so rewatch counts land before watched marks the film.
        for ((name, text) in csvs.entries.sortedBy { if (it.key.contains("diary")) 0 else 1 }) {
            val table = Table(parseCsv(text))
            val nameCol = table.col("Name", "Title")
            if (nameCol < 0) continue
            val yearCol = table.col("Year")
            val uriCol = table.col("Letterboxd URI", "URI")
            val ratingCol = table.col("Rating")
            val rewatchCol = table.col("Rewatch")
            val tagsCol = table.col("Tags")
            val kind = when {
                name.contains("watchlist") -> "watchlist"
                name.contains("diary") || table.has("Watched Date") -> "diary"
                name.contains("rating") || ratingCol >= 0 -> "ratings"
                else -> "watched"
            }
            for (row in table.body) {
                if (films.size >= MAX_ENTRIES) break
                val title = row.at(nameCol)
                if (title.isBlank()) continue
                val year = row.at(yearCol).toIntOrNull() ?: 0
                val film = filmFor(row.at(uriCol), title, year)
                if (film.title.isBlank()) film.title = title
                if (film.year == 0) film.year = year
                when (kind) {
                    "watchlist" -> film.watchlisted = true
                    "diary" -> {
                        film.watched = true
                        if (row.at(rewatchCol).equals("Yes", ignoreCase = true)) {
                            film.rewatches++
                        }
                    }
                    else -> film.watched = true
                }
                row.at(ratingCol).toDoubleOrNull()?.let {
                    if (it > film.rating) film.rating = it.coerceIn(0.0, 5.0)
                }
                if (tagsCol >= 0 && film.tags.isEmpty()) {
                    film.tags = row.at(tagsCol)
                        .split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        .take(8)
                }
            }
        }
        return films.values.map { film ->
            val slug = film.uri.substringAfter("/film/").trim('/')
            MediaItem(
                id = stableId("letterboxd", slug, film.title),
                title = film.title,
                type = MediaType.Movie,
                status = if (film.watched) WatchStatus.Completed else WatchStatus.PlanToWatch,
                poster = "",
                currentEp = if (film.watched) 1 else 0,
                totalEp = 1,
                releaseDate = yearMillis(film.year),
                tags = film.tags,
                rating = film.rating.roundToInt().coerceIn(0, 5),
                rewatchCount = film.rewatches,
                source = SOURCE_LETTERBOXD,
                sourceId = slug
            )
        }
    }

    // ------------------------------------------------------------------ IMDb

    /**
     * IMDb CSV export: the ratings file (Const, Your Rating, Date Rated,
     * Title, Title Type, Year, Genres…) or a watchlist/list file (same
     * plus Position/Created). Rated rows import as Completed; unrated
     * watchlist rows as Plan to Watch. TV episodes are skipped (the
     * parent series is the trackable unit).
     */
    fun parseImdb(bytes: ByteArray): List<MediaItem> {
        val table = Table(parseCsv(bytes.toString(Charsets.UTF_8)))
        val titleCol = table.col("Title", "Original Title")
        if (titleCol < 0) return emptyList()
        val constCol = table.col("Const", "IMDb ID", "ID")
        val typeCol = table.col("Title Type", "Type")
        val yearCol = table.col("Year")
        val ratingCol = table.col("Your Rating")
        val genresCol = table.col("Genres", "Genre")
        val runtimeCol = table.col("Runtime (mins)", "Runtime")
        val isWatchlist = table.has("Position") || table.has("Created")
        val out = ArrayList<MediaItem>()
        for (row in table.body) {
            if (out.size >= MAX_ENTRIES) break
            val title = row.at(titleCol)
            if (title.isBlank()) continue
            val typeRaw = row.at(typeCol).lowercase()
            if (typeRaw.contains("episode")) continue
            // IMDb Title Types: tvSeries/tvMiniSeries are series; tvMovie
            // is a movie despite containing "tv".
            val series = typeRaw.contains("series")
            val yourRating = row.at(ratingCol).toDoubleOrNull() ?: 0.0
            val completed = yourRating > 0 || !isWatchlist
            val constId = row.at(constCol)
            out.add(
                MediaItem(
                    id = stableId("imdb", constId, title),
                    title = title,
                    type = if (series) MediaType.Series else MediaType.Movie,
                    status = if (completed) WatchStatus.Completed else WatchStatus.PlanToWatch,
                    poster = "",
                    season = 1,
                    currentEp = if (completed) 1 else 0,
                    totalEp = 1,
                    releaseDate = yearMillis(row.at(yearCol).toIntOrNull() ?: 0),
                    tags = row.at(genresCol)
                        .split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        .take(8),
                    rating = (yourRating / 2.0).roundToInt().coerceIn(0, 5),
                    episodeDurationMin = if (series) {
                        row.at(runtimeCol).toIntOrNull()?.coerceIn(0, 600) ?: 0
                    } else 0,
                    source = SOURCE_IMDB,
                    sourceId = constId
                )
            )
        }
        return out
    }

    // ----------------------------------------------------------- MyDramaList

    /**
     * MyDramaList has no official export. Two user-supplied file shapes:
     *  - CSV with title/status/progress/rating columns (header aliases,
     *    e.g. from a spreadsheet or a third-party exporter), or
     *  - a saved dramalist HTML page, parsed best-effort for title links
     *    (`/<id>-<slug>`), "watched/total" progress and score.
     * Nothing is fetched from MDL and no credentials are involved.
     */
    fun parseMyDramaList(bytes: ByteArray, fileName: String): List<MediaItem> {
        val text = bytes.toString(Charsets.UTF_8)
        val looksHtml = fileName.lowercase().endsWith(".html") ||
            fileName.lowercase().endsWith(".htm") ||
            text.trimStart().startsWith("<")
        return if (looksHtml) parseMdlHtml(text) else parseMdlCsv(text)
    }

    private fun mdlStatus(raw: String, watched: Int, total: Int): WatchStatus {
        val key = norm(raw)
        return when {
            key.contains("complet") || key == "finished" -> WatchStatus.Completed
            key.contains("watching") || key.contains("current") -> WatchStatus.Watching
            key.contains("hold") -> WatchStatus.OnHold
            key.contains("drop") -> WatchStatus.Dropped
            key.contains("plan") || key.contains("want") -> WatchStatus.PlanToWatch
            total > 0 && watched >= total -> WatchStatus.Completed
            watched > 0 -> WatchStatus.Watching
            else -> WatchStatus.PlanToWatch
        }
    }

    private fun parseMdlCsv(text: String): List<MediaItem> {
        val table = Table(parseCsv(text))
        val titleCol = table.col("Title", "Name", "Drama", "Show")
        if (titleCol < 0) return emptyList()
        val statusCol = table.col("Status", "List", "Watch Status")
        val watchedCol = table.col(
            "Episodes Watched", "Watched", "Progress", "Episode", "Current Episode"
        )
        val totalCol = table.col("Total Episodes", "Episodes", "Total")
        val ratingCol = table.col("Rating", "Score", "My Score", "Your Rating")
        val typeCol = table.col("Type")
        val yearCol = table.col("Year")
        val idCol = table.col("MDL ID", "ID", "MyDramaList ID")
        val out = ArrayList<MediaItem>()
        for (row in table.body) {
            if (out.size >= MAX_ENTRIES) break
            val title = row.at(titleCol)
            if (title.isBlank()) continue
            // Progress may arrive as "5/16" in a single column.
            var watched = row.at(watchedCol).substringBefore('/')
                .filter { it.isDigit() }.toIntOrNull() ?: 0
            var total = row.at(totalCol).filter { it.isDigit() }.toIntOrNull() ?: 0
            if (total == 0 && row.at(watchedCol).contains('/')) {
                total = row.at(watchedCol).substringAfter('/')
                    .filter { it.isDigit() }.toIntOrNull() ?: 0
            }
            val movie = row.at(typeCol).contains("movie", ignoreCase = true)
            val status = mdlStatus(row.at(statusCol), watched, total)
            if (movie) {
                total = 1
                watched = if (status == WatchStatus.Completed || watched > 0) 1 else 0
            } else {
                if (total <= 0) total = maxOf(watched, 1)
                watched = watched.coerceIn(0, total)
                if (status == WatchStatus.Completed) watched = total
            }
            // MDL scores are 1–10 (halves allowed).
            val rawScore = row.at(ratingCol).toDoubleOrNull() ?: 0.0
            val rating = if (rawScore <= 0) 0
                else (rawScore / 2.0).roundToInt().coerceIn(0, 5)
            val mdlId = row.at(idCol)
            out.add(
                MediaItem(
                    id = stableId("mdl", mdlId, title),
                    title = title,
                    type = if (movie) MediaType.Movie else MediaType.Series,
                    status = status,
                    poster = "",
                    season = 1,
                    currentEp = watched,
                    totalEp = total,
                    releaseDate = yearMillis(row.at(yearCol).toIntOrNull() ?: 0),
                    rating = rating,
                    source = SOURCE_MDL,
                    sourceId = mdlId
                )
            )
        }
        return out
    }

    private val MDL_LINK = Regex(
        """href=["'](?:https?://(?:www\.)?mydramalist\.com)?/(\d+)-[^"']*["'][^>]*>(.*?)</a>""",
        RegexOption.IGNORE_CASE
    )
    private val MDL_PROGRESS = Regex("""(\d{1,4})\s*/\s*(\d{1,4})""")
    private val TAG = Regex("""<[^>]+>""")

    private fun parseMdlHtml(html: String): List<MediaItem> {
        // Row-scoped extraction: progress/score are read from the same
        // <tr> as the title link when the saved page has table rows,
        // otherwise from a small window after the link.
        val out = LinkedHashMap<String, MediaItem>()
        for (match in MDL_LINK.findAll(html)) {
            if (out.size >= MAX_ENTRIES) break
            val mdlId = match.groupValues[1]
            val title = ImportMapper.stripHtml(match.groupValues[2])
                .replace(Regex("""\s+"""), " ").trim()
            // Navigation/genre links also match /<id>-<slug>; drama rows
            // carry a progress or score nearby, chrome links do not.
            if (title.isBlank() || title.length > 200) continue
            val rowStart = html.lastIndexOf("<tr", match.range.first)
                .takeIf { it >= 0 && match.range.first - it < 4_000 }
            val rowEnd = html.indexOf("</tr>", match.range.last)
                .takeIf { it >= 0 && it - match.range.last < 4_000 }
            val inRow = rowStart != null && rowEnd != null
            val scope = if (inRow) {
                html.substring(rowStart, rowEnd)
            } else {
                html.substring(
                    match.range.last,
                    minOf(html.length, match.range.last + 600)
                )
            }
            val scopeText = TAG.replace(scope, " ")
            val progress = MDL_PROGRESS.find(scopeText)
            val watched = progress?.groupValues?.get(1)?.toIntOrNull() ?: 0
            var total = progress?.groupValues?.get(2)?.toIntOrNull() ?: 0
            if (progress == null && !inRow) continue
            if (total <= 0) total = maxOf(watched, 1)
            val status = mdlStatus("", watched, total)
            out.putIfAbsent(
                mdlId,
                MediaItem(
                    id = stableId("mdl", mdlId, title),
                    title = title,
                    type = MediaType.Series,
                    status = status,
                    poster = "",
                    season = 1,
                    currentEp = watched.coerceIn(0, total),
                    totalEp = total,
                    source = SOURCE_MDL,
                    sourceId = mdlId
                )
            )
        }
        return out.values.toList()
    }

    private fun ZipInputStream.readBounded(maxBytes: Long): ByteArray? {
        val buffer = ByteArray(64 * 1024)
        val out = java.io.ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
