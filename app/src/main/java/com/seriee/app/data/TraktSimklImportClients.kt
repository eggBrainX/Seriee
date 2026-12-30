package com.seriee.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * One-time list import from Trakt and Simkl (issue #402).
 *
 * Neither service lets Seriee ship a shared credential, so both clients
 * take user-supplied credentials stored in SecretStore (like the
 * TMDB/OMDb keys and the AniList token) and never hardcode one:
 *
 * - Trakt public profile reads (`/users/{id}/watched|watchlist|ratings`)
 *   need only an application Client ID in the `trakt-api-key` header;
 *   no OAuth for public profiles. A private profile answers 403/404.
 * - Simkl has no public-username list read; `/sync/all-items` needs a
 *   `client_id` plus a Bearer access token. This is a user-triggered
 *   one-time import, not continuous sync, so no activities polling.
 *
 * Responses are size-bounded ([readBoundedText]) and depth-capped
 * ([decodeNetworkJsonList] / [decodeNetworkJson]) like every other
 * network read, and entry counts are capped at [MAX_ENTRIES].
 */

private const val MAX_ENTRIES = 10_000

/** Trakt page size: its list endpoints paginate (max limit 1000). */
private const val TRAKT_PAGE_SIZE = 1000

/** Hard page ceiling per endpoint: a server claiming a huge page count
 *  (or returning 1 row/page despite limit=1000) cannot force thousands
 *  of authenticated requests. 20 pages x 1000 = 2x MAX_ENTRIES. */
private const val TRAKT_MAX_PAGES = 20

private fun String?.trimmed(): String = this?.trim().orEmpty()

/** Shared bounded GET with import error mapping. */
private fun importGet(
    url: String,
    headers: Map<String, String>,
    notFound: ImportError = ImportError.UserNotFound
): String = importGetWithHeaders(url, headers, notFound).first

/**
 * Bounded GET that also surfaces Trakt's `X-Pagination-Page-Count`
 * header (null when the server sends none), for paged list reads.
 */
private fun importGetWithHeaders(
    url: String,
    headers: Map<String, String>,
    notFound: ImportError = ImportError.UserNotFound
): Pair<String, Int?> {
    // Headers carry the Trakt client id / Simkl Bearer token: a 3xx
    // must surface as an error, never replay them at a redirect target.
    val connection = (URL(url).openConnection() as HttpURLConnection)
        .disableRedirects().apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Seriee/0.7.0")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
    try {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.use { it.readBoundedText() }.orEmpty()
        when {
            code in 200..299 -> return response to
                connection.getHeaderField("X-Pagination-Page-Count")?.toIntOrNull()
            code == 401 || code == 403 -> throw ImportException(ImportError.InvalidCredentials)
            code == 404 -> throw ImportException(notFound)
            code == 429 -> throw ImportException(ImportError.RateLimited)
            else -> throw ImportException(ImportError.Network)
        }
    } catch (e: ImportException) {
        throw e
    } catch (e: ResponseTooLargeException) {
        throw ImportException(ImportError.Parse, e)
    } catch (e: IOException) {
        throw ImportException(ImportError.Network, e)
    } finally {
        connection.disconnect()
    }
}

// --------------------------------------------------------------------- Trakt

@Serializable
private data class TraktIdsDto(
    @Serializable(with = LenientLongSerializer::class)
    val trakt: Long? = null
)

@Serializable
private data class TraktMediaDto(
    val title: String? = null,
    @Serializable(with = LenientIntSerializer::class)
    val year: Int? = null,
    val ids: TraktIdsDto? = null,
    val overview: String? = null,
    @Serializable(with = LenientListSerializer::class)
    val genres: List<String> = emptyList(),
    /** Show lifecycle: returning series / ended / canceled / in production. */
    val status: String? = null,
    @Serializable(with = LenientIntSerializer::class)
    val aired_episodes: Int? = null
)

@Serializable
private data class TraktEpisodeDto(
    @Serializable(with = LenientIntSerializer::class)
    val number: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val plays: Int? = null
)

@Serializable
private data class TraktSeasonDto(
    @Serializable(with = LenientIntSerializer::class)
    val number: Int? = null,
    @Serializable(with = LenientListSerializer::class)
    val episodes: List<TraktEpisodeDto> = emptyList()
)

@Serializable
private data class TraktWatchedShowDto(
    @Serializable(with = LenientIntSerializer::class)
    val plays: Int? = null,
    val show: TraktMediaDto? = null,
    @Serializable(with = LenientListSerializer::class)
    val seasons: List<TraktSeasonDto> = emptyList()
)

@Serializable
private data class TraktWatchedMovieDto(
    @Serializable(with = LenientIntSerializer::class)
    val plays: Int? = null,
    val movie: TraktMediaDto? = null
)

@Serializable
private data class TraktWatchlistDto(
    val type: String? = null,
    val show: TraktMediaDto? = null,
    val movie: TraktMediaDto? = null
)

@Serializable
private data class TraktRatingDto(
    @Serializable(with = LenientIntSerializer::class)
    val rating: Int? = null,
    val show: TraktMediaDto? = null,
    val movie: TraktMediaDto? = null
)

/**
 * Reads a public Trakt profile with the user's own Client ID.
 * Watched titles carry progress; watchlist-only titles become
 * Plan to Watch; ratings are merged onto both, and rated-but-unwatched
 * titles are kept as Plan to Watch so the rating is not lost.
 */
class TraktImportClient(
    private val baseUrl: String = "https://api.trakt.tv"
) {
    suspend fun fetch(username: String, clientId: String): List<TraktEntry> =
        fetchResult(username, clientId).entries

    suspend fun fetchResult(
        username: String,
        clientId: String
    ): ImportFetchResult<TraktEntry> =
        withContext(Dispatchers.IO) {
            val user = username.trim()
            val key = clientId.trim()
            if (user.isBlank()) throw ImportException(ImportError.UserNotFound)
            if (key.isBlank()) throw ImportException(ImportError.MissingCredentials)
            val headers = mapOf(
                "trakt-api-key" to key,
                "trakt-api-version" to "2"
            )
            val encodedUser = URLEncoder.encode(user, "UTF-8").replace("+", "%20")

            // Trakt list endpoints paginate: follow every page (bounded
            // by MAX_ENTRIES) so large libraries are not silently cut to
            // the first page — fatal in Replace mode. Enrichment reads
            // keep the pages already fetched when a later page fails.
            var truncated = false
            fun <T> getList(
                path: String,
                keepPartial: Boolean = false,
                decode: (String) -> List<T>
            ): List<T> {
                val result = mutableListOf<T>()
                var page = 1
                while (true) {
                    val (rows, pageCount) = try {
                        val (text, count) = importGetWithHeaders(
                            "$baseUrl/users/$encodedUser/$path" +
                                "?extended=full&limit=$TRAKT_PAGE_SIZE&page=$page",
                            headers,
                        )
                        val decoded = try {
                            decode(text)
                        } catch (e: Exception) {
                            throw ImportException(ImportError.Parse, e)
                        }
                        decoded to count
                    } catch (e: ImportException) {
                        if (keepPartial && result.isNotEmpty()) {
                            // Partial enrichment must not look complete,
                            // especially before a Replace.
                            truncated = true
                            return result
                        }
                        throw e
                    }
                    // Cap retained rows per page and in aggregate
                    // before adding (hunt10 M2).
                    if (rows.size > TRAKT_PAGE_SIZE) truncated = true
                    val room = (MAX_ENTRIES - result.size).coerceAtLeast(0)
                    if (rows.size > room) truncated = true
                    result += rows.take(minOf(TRAKT_PAGE_SIZE, room))
                    if (rows.isEmpty()) break
                    if (pageCount != null && page >= pageCount) break
                    if (pageCount == null && rows.size < TRAKT_PAGE_SIZE) break
                    if (result.size >= MAX_ENTRIES) { truncated = true; break }
                    if (page >= TRAKT_MAX_PAGES) { truncated = true; break }
                    page++
                }
                return result
            }

            val watchedShows = getList("watched/shows") {
                decodeNetworkJsonList<TraktWatchedShowDto>(it)
            }
            val watchedMovies = getList("watched/movies") {
                decodeNetworkJsonList<TraktWatchedMovieDto>(it)
            }
            // Watchlist/ratings are enrichment: a profile can hide them
            // while watched stays public, so failure there is not fatal.
            fun <T> enrichment(block: () -> List<T>): List<T> =
                try {
                    block()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e // never swallow cancellation as partial data
                } catch (e: Exception) {
                    truncated = true
                    emptyList()
                }
            val watchlist = enrichment {
                getList("watchlist/shows,movies", keepPartial = true) {
                    decodeNetworkJsonList<TraktWatchlistDto>(it)
                }
            }
            val showRatings = enrichment {
                getList("ratings/shows", keepPartial = true) {
                    decodeNetworkJsonList<TraktRatingDto>(it)
                }
            }
            val movieRatings = enrichment {
                getList("ratings/movies", keepPartial = true) {
                    decodeNetworkJsonList<TraktRatingDto>(it)
                }
            }

            val entries = LinkedHashMap<String, TraktEntry>()
            fun entryKey(movie: Boolean, id: Long, title: String, year: Int): String =
                // Identity is the Trakt id when present (hunt9 L2): a
                // changed title/year must not duplicate the entry.
                if (id > 0) "$movie:id:$id"
                else "$movie:title:${title.lowercase()}:$year"
            fun put(entry: TraktEntry) {
                if (entry.title.isBlank()) return
                val key = entryKey(entry.movie, entry.id, entry.title, entry.year)
                if (key !in entries && entries.size >= MAX_ENTRIES) {
                    truncated = true
                    return
                }
                entries.putIfAbsent(key, entry)
            }

            for (row in watchedShows) {
                val show = row.show ?: continue
                // Specials (season 0) are not regular progress.
                val progress = row.seasons
                    .filter { (it.number ?: 0) > 0 }
                    .sumOf { season ->
                        season.episodes.mapNotNull { it.number }
                            .filter { it > 0 }.distinct().size
                    }
                val rewatches = maxOf(
                    ((row.plays ?: 1) - 1).coerceAtLeast(0),
                    row.seasons.flatMap { it.episodes }
                        .maxOfOrNull { ((it.plays ?: 1) - 1).coerceAtLeast(0) } ?: 0
                )
                val aired = show.aired_episodes ?: 0
                val ended = show.status.trimmed().lowercase() in setOf("ended", "canceled", "cancelled")
                put(
                    TraktEntry(
                        id = show.ids?.trakt ?: 0L,
                        title = show.title.trimmed().take(500),
                        movie = false,
                        year = show.year ?: 0,
                        progress = progress,
                        totalEpisodes = aired,
                        score10 = 0.0,
                        status = if (ended && aired > 0 && progress >= aired) "completed" else "watching",
                        rewatchCount = rewatches,
                        genres = show.genres.map { it.trim().take(100) }.filter { it.isNotEmpty() }.take(8),
                        description = show.overview.trimmed().take(8_000)
                    )
                )
            }
            for (row in watchedMovies) {
                val movie = row.movie ?: continue
                put(
                    TraktEntry(
                        id = movie.ids?.trakt ?: 0L,
                        title = movie.title.trimmed().take(500),
                        movie = true,
                        year = movie.year ?: 0,
                        progress = 1,
                        totalEpisodes = 1,
                        score10 = 0.0,
                        status = "completed",
                        genres = movie.genres.map { it.trim().take(100) }.filter { it.isNotEmpty() }.take(8),
                        description = movie.overview.trimmed().take(8_000),
                        rewatchCount = ((row.plays ?: 1) - 1).coerceAtLeast(0)
                    )
                )
            }
            for (row in watchlist) {
                val movie = row.type.equals("movie", ignoreCase = true)
                val media = if (movie) row.movie else row.show
                media ?: continue
                put(
                    TraktEntry(
                        id = media.ids?.trakt ?: 0L,
                        title = media.title.trimmed().take(500),
                        movie = movie,
                        year = media.year ?: 0,
                        progress = 0,
                        totalEpisodes = if (movie) 1 else (media.aired_episodes ?: 0),
                        score10 = 0.0,
                        status = "plantowatch",
                        genres = media.genres.map { it.trim().take(100) }.filter { it.isNotEmpty() }.take(8),
                        description = media.overview.trimmed().take(8_000)
                    )
                )
            }
            fun applyRatings(rows: List<TraktRatingDto>, movie: Boolean) {
                for (row in rows) {
                    val media = if (movie) row.movie else row.show
                    media ?: continue
                    val rating = (row.rating ?: 0).coerceIn(0, 10).toDouble()
                    if (rating <= 0.0) continue
                    val key = entryKey(
                        movie, media.ids?.trakt ?: 0L,
                        media.title.trimmed(), media.year ?: 0
                    )
                    val existingKey = key.takeIf { it in entries }
                    val existing = existingKey?.let { entries[it] }
                    if (existing != null && existingKey != null) {
                        entries[existingKey] = existing.copy(score10 = rating)
                    } else {
                        put(
                            TraktEntry(
                                id = media.ids?.trakt ?: 0L,
                                title = media.title.trimmed().take(500),
                                movie = movie,
                                year = media.year ?: 0,
                                progress = 0,
                                totalEpisodes = if (movie) 1 else (media.aired_episodes ?: 0),
                                score10 = rating,
                                status = "plantowatch",
                                genres = media.genres.map { it.trim().take(100) }.filter { it.isNotEmpty() }.take(8),
                                description = media.overview.trimmed().take(8_000)
                            )
                        )
                    }
                }
            }
            applyRatings(showRatings, movie = false)
            applyRatings(movieRatings, movie = true)

            if (entries.isEmpty()) throw ImportException(ImportError.ListPrivateOrEmpty)
            ImportFetchResult(entries.values.toList(), truncated)
        }
}

// --------------------------------------------------------------------- Simkl

@Serializable
private data class SimklIdsDto(
    @Serializable(with = LenientLongSerializer::class)
    val simkl: Long? = null
)

@Serializable
private data class SimklMediaDto(
    val title: String? = null,
    val poster: String? = null,
    @Serializable(with = LenientIntSerializer::class)
    val year: Int? = null,
    val ids: SimklIdsDto? = null
)

@Serializable
private data class SimklRowDto(
    val status: String? = null,
    @Serializable(with = LenientIntSerializer::class)
    val user_rating: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val watched_episodes_count: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val total_episodes_count: Int? = null,
    val anime_type: String? = null,
    val show: SimklMediaDto? = null,
    val movie: SimklMediaDto? = null
)

@Serializable
private data class SimklAllItemsDto(
    @Serializable(with = LenientListSerializer::class)
    val shows: List<SimklRowDto> = emptyList(),
    @Serializable(with = LenientListSerializer::class)
    val movies: List<SimklRowDto> = emptyList(),
    @Serializable(with = LenientListSerializer::class)
    val anime: List<SimklRowDto> = emptyList()
)

/**
 * Reads the user's Simkl library with their own client ID + access
 * token. One user-triggered full read of `/sync/all-items`; Seriee
 * never polls it, per Simkl's sync guidance.
 */
class SimklImportClient(
    private val baseUrl: String = "https://api.simkl.com"
) {
    suspend fun fetch(clientId: String, accessToken: String): List<SimklEntry> =
        fetchResult(clientId, accessToken).entries

    suspend fun fetchResult(
        clientId: String,
        accessToken: String
    ): ImportFetchResult<SimklEntry> =
        withContext(Dispatchers.IO) {
            val key = clientId.trim()
            val token = accessToken.trim()
            if (key.isBlank() || token.isBlank()) {
                throw ImportException(ImportError.MissingCredentials)
            }
            // client_id travels in the simkl-api-key header (documented
            // alternative) instead of the URL, so it stays out of
            // server/proxy request logs.
            val url = "$baseUrl/sync/all-items?app-name=seriee&app-version=0.7.0"
            val text = importGet(
                url,
                mapOf(
                    "Authorization" to "Bearer $token",
                    "simkl-api-key" to key
                ),
                notFound = ImportError.ListPrivateOrEmpty
            )
            val parsed = try {
                decodeNetworkJson<SimklAllItemsDto>(text)
            } catch (e: Exception) {
                throw ImportException(ImportError.Parse, e)
            }

            val entries = ArrayList<SimklEntry>()
            var truncated = false
            val seenKeys = HashSet<String>()
            fun add(rows: List<SimklRowDto>, anime: Boolean) {
                for (row in rows) {
                    if (entries.size >= MAX_ENTRIES) { truncated = true; return }
                    val media = row.movie ?: row.show ?: continue
                    val title = media.title.trimmed().take(500)
                    if (title.isBlank()) continue
                    val movie = row.movie != null ||
                        (anime && row.anime_type.equals("movie", ignoreCase = true))
                    // Dedupe across shows/anime/movies (hunt9 L2).
                    val simklId = media.ids?.simkl ?: 0L
                    val dedupeKey = if (simklId > 0) "$movie:id:$simklId"
                        else "$movie:title:${title.lowercase()}:${media.year ?: 0}"
                    if (!seenKeys.add(dedupeKey)) continue
                    entries.add(
                        SimklEntry(
                            id = media.ids?.simkl ?: 0L,
                            title = title,
                            movie = movie,
                            year = media.year ?: 0,
                            progress = if (movie) {
                                if (row.status.equals("completed", ignoreCase = true)) 1 else 0
                            } else {
                                (row.watched_episodes_count ?: 0).coerceAtLeast(0)
                            },
                            totalEpisodes = if (movie) 1 else (row.total_episodes_count ?: 0),
                            score10 = (row.user_rating ?: 0).coerceIn(0, 10).toDouble(),
                            status = row.status.trimmed().lowercase()
                                .ifBlank { "plantowatch" },
                            poster = simklPosterUrl(media.poster)
                        )
                    )
                }
            }
            add(parsed.shows, anime = false)
            add(parsed.anime, anime = true)
            add(parsed.movies, anime = false)

            if (entries.isEmpty()) throw ImportException(ImportError.ListPrivateOrEmpty)
            ImportFetchResult(entries, truncated)
        }

    companion object {
        /**
         * Simkl returns poster path fragments; the documented direct
         * form is `https://simkl.in/posters/{path}_m.webp` (the wsrv.nl
         * proxy form is avoided so the poster host stays exact).
         * Anything that is not a plain relative fragment is dropped.
         */
        fun simklPosterUrl(poster: String?): String {
            val path = poster.trimmed().trim('/')
            if (path.isBlank() || path.contains("..") || path.contains("://") ||
                path.any { it.isWhitespace() || it in "?#\\" }
            ) {
                return ""
            }
            val encoded = path.split('/').joinToString("/") { segment ->
                URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }
            return "https://simkl.in/posters/${encoded}_m.webp"
        }
    }
}
