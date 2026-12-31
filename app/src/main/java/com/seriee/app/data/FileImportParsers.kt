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
    private const val MAX_COLUMNS = 64

    // ------------------------------------------------------------------ CSV

    /**
     * Minimal RFC 4180 reader: quoted fields, embedded commas/newlines,
     * doubled quotes, CRLF and a leading BOM. Rows beyond [MAX_ENTRIES]
     * (plus header) are dropped so a crafted file cannot force unbounded
     * work; fields are truncated to [MAX_FIELD_CHARS].
     */
    fun parseCsv(text: String): List<List<String>> = parseCsvResult(text).entries

    /**
     * [parseCsv] plus whether rows/columns beyond the caps were dropped.
     * Column and field-builder caps are enforced while scanning, so a
     * comma flood cannot allocate millions of empty strings first.
     */
    fun parseCsvResult(text: String): ImportFetchResult<List<String>> {
        val src = text.removePrefix("\uFEFF")
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var truncated = false
        var i = 0
        fun append(c: Char) {
            if (field.length < MAX_FIELD_CHARS) field.append(c) else truncated = true
        }
        fun endField() {
            if (row.size < MAX_COLUMNS) row.add(field.toString()) else truncated = true
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (row.any { it.isNotBlank() }) {
                if (rows.size <= MAX_ENTRIES) rows.add(row) else truncated = true
            }
            row = ArrayList()
        }
        while (i < src.length) {
            val c = src[i]
            when {
                inQuotes -> when {
                    c == '"' && i + 1 < src.length && src[i + 1] == '"' -> {
                        append('"'); i++
                    }
                    c == '"' -> inQuotes = false
                    else -> append(c)
                }
                // Quote after leading spaces still opens a quoted
                // field (hunt9 L1); the spaces are not data.
                c == '"' && field.all { it == ' ' || it == '\t' } -> {
                    field.setLength(0); inQuotes = true
                }
                c == ',' -> endField()
                c == '\n' -> endRow()
                // CR-only line endings are row separators; CRLF is one.
                c == '\r' -> {
                    endRow()
                    if (i + 1 < src.length && src[i + 1] == '\n') i++
                }
                else -> append(c)
            }
            i++
            // Once past the row cap we only need to know more data exists;
            // stop scanning instead of walking a hostile multi-MB tail.
            if (rows.size > MAX_ENTRIES) {
                truncated = true
                break
            }
        }
        // A truncated field/column earlier in the file must not drop the
        // final row: endRow() itself enforces the row cap, so it is safe
        // to flush whatever partial row remains.
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return ImportFetchResult(rows, truncated)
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

    private fun stableId(
        prefix: String,
        key: String,
        title: String,
        discriminator: String = ""
    ): String {
        // Source keys are untrusted: cap + charset-limit them so a
        // crafted key cannot bloat ids or smuggle separators.
        val sanitized = key.trim().take(80)
            .takeIf { it.isNotEmpty() && it != "0" &&
                it.all { c -> c.isLetterOrDigit() || c in "._-" } }
        val k = sanitized ?: run {
            val seed = listOf(title.lowercase(), discriminator, key.trim())
                .joinToString("|")
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(seed.toByteArray(Charsets.UTF_8))
            "h" + digest.take(8).joinToString("") { "%02x".format(it) }
        }
        return "$prefix-$k"
    }

    /** NaN/Infinity parse as doubles but crash roundToInt (hunt10 L1). */
    private fun String.finiteDoubleOrZero(): Double =
        toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0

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
    fun parseLetterboxd(bytes: ByteArray, fileName: String): List<MediaItem> =
        parseLetterboxdResult(bytes, fileName).entries

    fun parseLetterboxdResult(
        bytes: ByteArray,
        fileName: String
    ): ImportFetchResult<MediaItem> {
        val csvs = LinkedHashMap<String, MutableList<String>>()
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
                    // Key by full path: a/watched.csv and b/watched.csv
                    // are different sheets, not overwrites of each other.
                    val name = entry.name.replace('\\', '/').lowercase()
                    if (!entry.isDirectory && name.endsWith(".csv")) {
                        val data = zip.readBounded(MAX_ZIP_ENTRY_BYTES)
                            ?: throw IllegalArgumentException("Archive entry too large: ${name.filter { !it.isISOControl() }.take(120)}")
                        totalBytes += data.size
                        if (totalBytes > MAX_TOTAL_DECOMPRESSED_BYTES) {
                            throw IllegalArgumentException("Archive decompressed size exceeds limit")
                        }
                        // Duplicate entry names: keep every sheet
                        // instead of overwriting the earlier one.
                        csvs.getOrPut(name) { mutableListOf() } +=
                            data.toString(Charsets.UTF_8)
                    }
                    zip.closeEntry()
                }
            }
        } else {
            csvs[fileName.replace('\\', '/').lowercase()] =
                mutableListOf(bytes.toString(Charsets.UTF_8))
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
        fun filmForKey(uri: String, title: String, year: Int): String =
            uri.ifBlank { "${norm(title)}-$year" }
        fun filmFor(uri: String, title: String, year: Int): Film =
            films.getOrPut(filmForKey(uri, title, year)) {
                Film(title = title, year = year, uri = uri)
            }
        var truncated = false
        // Diary first so rewatch counts land before watched marks the film.
        val sheets = csvs.entries.flatMap { (path, texts) -> texts.map { path to it } }
        for ((path, text) in sheets.sortedBy { if (it.first.contains("diary")) 0 else 1 }) {
            val name = path.substringAfterLast('/')
            val parsedCsv = parseCsvResult(text)
            if (parsedCsv.truncated) truncated = true
            val table = Table(parsedCsv.entries)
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
                name.contains("watched") -> "watched"
                // Unknown CSV: do not guess "watched" (a generic
                // Name/Year list would mark everything completed).
                else -> continue
            }
            for (row in table.body) {
                val title = row.at(nameCol)
                if (films.size >= MAX_ENTRIES &&
                    filmForKey(row.at(uriCol), title, row.at(yearCol).toIntOrNull() ?: 0) !in films
                ) {
                    if (title.isNotBlank()) truncated = true
                    continue
                }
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
                // Diary rows are chronological: the latest rating
                // wins, not the maximum ever given.
                val parsedRating = row.at(ratingCol).finiteDoubleOrZero()
                if (parsedRating > 0) {
                    if (kind == "diary" || film.rating == 0.0) {
                        film.rating = parsedRating.coerceIn(0.0, 5.0)
                    }
                }
                if (tagsCol >= 0) {
                    // Union tags across sheets instead of first-sheet-only.
                    val rowTags = row.at(tagsCol)
                        .split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    film.tags = (film.tags + rowTags)
                        .distinctBy { it.lowercase() }.take(8)
                }
            }
        }
        return ImportFetchResult(films.values.map { film ->
            val slug = film.uri.substringAfter("/film/").trim('/')
            MediaItem(
                id = stableId("letterboxd", slug, film.title, film.year.toString()),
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
        }, truncated)
    }

    // ------------------------------------------------------------------ IMDb

    /**
     * IMDb CSV export: the ratings file (Const, Your Rating, Date Rated,
     * Title, Title Type, Year, Genres…) or a watchlist/list file (same
     * plus Position/Created). Rated rows import as Completed; unrated
     * watchlist rows as Plan to Watch. TV episodes are skipped (the
     * parent series is the trackable unit).
     */
    fun parseImdb(bytes: ByteArray): List<MediaItem> = parseImdbResult(bytes).entries

    fun parseImdbResult(bytes: ByteArray): ImportFetchResult<MediaItem> {
        val parsedCsv = parseCsvResult(bytes.toString(Charsets.UTF_8))
        val table = Table(parsedCsv.entries)
        val titleCol = table.col("Title", "Original Title")
        if (titleCol < 0) return ImportFetchResult(emptyList(), parsedCsv.truncated)
        val constCol = table.col("Const", "IMDb ID", "ID")
        val typeCol = table.col("Title Type", "Type")
        val yearCol = table.col("Year")
        val ratingCol = table.col("Your Rating")
        val genresCol = table.col("Genres", "Genre")
        val runtimeCol = table.col("Runtime (mins)", "Runtime")
        val out = ArrayList<MediaItem>()
        var truncated = parsedCsv.truncated
        for (row in table.body) {
            val title = row.at(titleCol)
            if (title.isBlank()) continue
            if (out.size >= MAX_ENTRIES) { truncated = true; break }
            val typeRaw = row.at(typeCol).lowercase()
            if (typeRaw.contains("episode")) continue
            // IMDb Title Types: tvSeries/tvMiniSeries are series; tvMovie
            // is a movie despite containing "tv".
            val series = typeRaw.contains("series")
            val yourRating = row.at(ratingCol).finiteDoubleOrZero()
            // Only a rating proves watched (hunt9 L1): an unrated row
            // in an unrecognised list file is Plan to Watch, not
            // Completed.
            val completed = yourRating > 0
            val constId = row.at(constCol)
            out.add(
                MediaItem(
                    id = stableId("imdb", constId, title, "${row.at(yearCol)}:${row.at(typeCol)}"),
                    title = title,
                    type = if (series) MediaType.Series else MediaType.Movie,
                    status = if (completed) WatchStatus.Completed else WatchStatus.PlanToWatch,
                    poster = "",
                    season = 1,
                    // A rated series is not "1/1 episodes": episode
                    // counts are unknown from IMDb, so progress stays
                    // untracked under the Completed status.
                    currentEp = if (completed && !series) 1 else 0,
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
        return ImportFetchResult(out, truncated)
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
    fun parseMyDramaList(bytes: ByteArray, fileName: String): List<MediaItem> =
        parseMyDramaListResult(bytes, fileName).entries

    fun parseMyDramaListResult(
        bytes: ByteArray,
        fileName: String
    ): ImportFetchResult<MediaItem> {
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

    private fun parseMdlCsv(text: String): ImportFetchResult<MediaItem> {
        val parsedCsv = parseCsvResult(text)
        val table = Table(parsedCsv.entries)
        val titleCol = table.col("Title", "Name", "Drama", "Show")
        if (titleCol < 0) return ImportFetchResult(emptyList(), parsedCsv.truncated)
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
        var truncated = parsedCsv.truncated
        for (row in table.body) {
            val title = row.at(titleCol)
            if (title.isBlank()) continue
            if (out.size >= MAX_ENTRIES) { truncated = true; break }
            // Progress may arrive as "5/16" in a single column. Only a
            // leading count (or x/y pair) counts (hunt9 L1): gathering
            // every digit turned dates/text like "2024" into episodes.
            fun episodeCount(raw: String): Int {
                val match = Regex("""^\s*(\d{1,5})\s*(?:/|\z|eps?\b|episodes?\b)""")
                    .find(raw) ?: return 0
                return match.groupValues[1].toIntOrNull()
                    ?.takeIf { it in 0..2_000 } ?: 0
            }
            var watched = episodeCount(row.at(watchedCol))
            var total = episodeCount(row.at(totalCol))
            if (total == 0 && row.at(watchedCol).contains('/')) {
                total = episodeCount(row.at(watchedCol).substringAfter('/'))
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
            val rawScore = row.at(ratingCol).finiteDoubleOrZero()
            val rating = if (rawScore <= 0) 0
                else (rawScore / 2.0).roundToInt().coerceIn(0, 5)
            val mdlId = row.at(idCol)
            out.add(
                MediaItem(
                    id = stableId("mdl", mdlId, title, "${row.at(yearCol)}:${row.at(typeCol)}"),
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
        return ImportFetchResult(out, truncated)
    }

    private val MDL_PROGRESS = Regex("""(\d{1,4})\s*/\s*(\d{1,4})""")

    private data class MdlLink(
        val id: String, val titleHtml: String, val start: Int, val end: Int
    )

    /**
     * Linear scan for `<a href="/<id>-slug">title</a>` (absolute
     * mydramalist.com URLs too). Every step advances the cursor, and
     * each candidate's parts are length-bounded, so crafted input
     * cannot force rescans.
     */
    private fun scanMdlLinks(rawHtml: String): List<MdlLink> {
        // Cap scan input so lowercase() cannot copy an unbounded file.
        val html = if (rawHtml.length > 8 * 1024 * 1024) {
            rawHtml.substring(0, 8 * 1024 * 1024)
        } else rawHtml
        val out = ArrayList<MdlLink>()
        val lower = html.lowercase()
        var i = 0
        while (i < html.length && out.size <= MAX_ENTRIES * 2) {
            val hrefAt = lower.indexOf("href", i)
            if (hrefAt < 0) break
            i = hrefAt + 4
            var p = i
            while (p < html.length && html[p].isWhitespace()) p++
            if (p >= html.length || html[p] != '=') continue
            p++
            while (p < html.length && html[p].isWhitespace()) p++
            if (p >= html.length || (html[p] != '"' && html[p] != '\'')) continue
            val quote = html[p]
            val urlStart = p + 1
            val urlEnd = html.indexOf(quote, urlStart)
            if (urlEnd < 0 || urlEnd - urlStart > 512) continue
            val url = html.substring(urlStart, urlEnd)
            val path = when {
                url.startsWith("/") -> url
                url.startsWith("https://mydramalist.com/", true) ->
                    url.substring("https://mydramalist.com".length)
                url.startsWith("http://mydramalist.com/", true) ->
                    url.substring("http://mydramalist.com".length)
                url.startsWith("https://www.mydramalist.com/", true) ->
                    url.substring("https://www.mydramalist.com".length)
                url.startsWith("http://www.mydramalist.com/", true) ->
                    url.substring("http://www.mydramalist.com".length)
                else -> continue
            }
            val idEnd = path.indexOf('-', 1)
            if (idEnd <= 1) continue
            val id = path.substring(1, idEnd)
            if (!id.all { it.isDigit() } || id.length > 12) continue
            val tagEnd = html.indexOf('>', urlEnd)
            if (tagEnd < 0 || tagEnd - urlEnd > 1_024) continue
            val closeAt = lower.indexOf("</a>", tagEnd + 1)
            if (closeAt < 0 || closeAt - tagEnd > 2_048) continue
            out += MdlLink(
                id = id,
                titleHtml = html.substring(tagEnd + 1, closeAt),
                start = hrefAt,
                end = closeAt + 4
            )
            i = closeAt + 4
        }
        return out
    }

    private val MDL_SCORE = Regex(
        """(?i)(?:score|rating)[^0-9]{0,24}(\d{1,2}(?:\.\d)?)"""
    )
    private val MDL_STATUS = Regex(
        """(?i)currently watching|completed|on hold|dropped|plan to watch"""
    )

    private fun parseMdlHtml(html: String): ImportFetchResult<MediaItem> {
        // Row-scoped extraction with bounded windows only: searching the
        // whole document backwards/forwards per link was quadratic on a
        // saved page with many links and no table rows.
        val out = LinkedHashMap<String, MediaItem>()
        var truncated = false
        var scanned = 0
        // Linear href scanner (hunt10 M1): the old regex was quadratic
        // on crafted pages (unclosed quotes / missing </a>) and
        // cancellation could not interrupt its backtracking.
        for (match in scanMdlLinks(html)) {
            if (++scanned > MAX_ENTRIES * 2) { truncated = true; break }
            val mdlId = match.id
            if (mdlId in out) continue
            val title = ImportMapper.stripHtml(match.titleHtml)
                .replace(Regex("""\s+"""), " ").trim()
            if (title.isBlank() || title.length > 200) continue
            val windowStart = maxOf(0, match.start - 4_000)
            val before = html.substring(windowStart, match.start)
            val rowStartRel = before.lastIndexOf("<tr")
            val rowStart = if (rowStartRel >= 0) windowStart + rowStartRel else null
            val windowEnd = minOf(html.length, match.end + 4_000)
            val rowEndRel = html.substring(match.end, windowEnd).indexOf("</tr>")
            val rowEnd = if (rowEndRel >= 0) match.end + rowEndRel else null
            val inRow = rowStart != null && rowEnd != null
            val scope = if (inRow) {
                html.substring(rowStart, rowEnd)
            } else {
                html.substring(
                    match.end,
                    minOf(html.length, match.end + 600)
                )
            }
            val scopeText = ImportMapper.stripHtml(scope)
            // A date like 12/05 is not progress: watched cannot exceed
            // total, and episode totals are far below date-like values.
            val progress = MDL_PROGRESS.findAll(scopeText).firstOrNull { m ->
                val w = m.groupValues[1].toIntOrNull() ?: -1
                val t = m.groupValues[2].toIntOrNull() ?: -1
                t in 1..2_000 && w in 0..t
            }
            val statusText = MDL_STATUS.find(scopeText)?.value.orEmpty()
            val score = (MDL_SCORE.find(scopeText)?.groupValues?.get(1)
                ?: Regex(""">\s*(\d{1,2}\.\d)\s*<""").find(scope)
                    ?.groupValues?.get(1))
                ?.toDoubleOrNull()?.takeIf { it in 0.0..10.0 } ?: 0.0
            if (progress == null && !inRow && statusText.isBlank()) continue
            if (out.size >= MAX_ENTRIES) { truncated = true; break }
            val watched = progress?.groupValues?.get(1)?.toIntOrNull() ?: 0
            var total = progress?.groupValues?.get(2)?.toIntOrNull() ?: 0
            val movie = Regex("""(?i)>\s*movie\s*<""").containsMatchIn(scope)
            val status = if (total > 0 && watched >= total &&
                !statusText.contains("dropped", true) &&
                !statusText.contains("on hold", true)
            ) {
                WatchStatus.Completed
            } else {
                mdlStatus(statusText, watched, total)
            }
            if (movie) {
                total = 1
            } else if (total <= 0) {
                total = maxOf(watched, 1)
            }
            val current = when {
                movie -> if (status == WatchStatus.Completed || watched > 0) 1 else 0
                status == WatchStatus.Completed -> total
                else -> watched.coerceIn(0, total)
            }
            out[mdlId] = MediaItem(
                id = stableId("mdl", mdlId, title),
                title = title,
                type = if (movie) MediaType.Movie else MediaType.Series,
                status = status,
                poster = "",
                season = 1,
                currentEp = current,
                totalEp = total,
                rating = if (score <= 0) 0
                    else (score / 2.0).roundToInt().coerceIn(0, 5),
                source = SOURCE_MDL,
                sourceId = mdlId
            )
        }
        return ImportFetchResult(out.values.toList(), truncated)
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
