package com.seriee.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

@Serializable
private data class AniListListResponseDto(
    val data: AniListListDataDto? = null,
    @Serializable(with = LenientListSerializer::class)
    val errors: List<AniListErrorDto>? = null,
)

@Serializable
private data class AniListListDataDto(val Page: AniListListPageDto? = null)

@Serializable
private data class AniListListPageDto(
    val pageInfo: AniListPageInfoDto? = null,
    @Serializable(with = LenientListSerializer::class)
    val mediaList: List<AniListListRowDto> = emptyList(),
)

@Serializable
private data class AniListPageInfoDto(val hasNextPage: Boolean? = null)

@Serializable
private data class AniListListRowDto(
    val status: String? = null,
    @Serializable(with = LenientIntSerializer::class)
    val progress: Int? = null,
    @Serializable(with = LenientIntSerializer::class)
    val repeat: Int? = null,
    val score: Double? = null,
    val notes: String? = null,
    val media: AniListListMediaDto? = null,
)

@Serializable
private data class AniListListMediaDto(
    @Serializable(with = LenientLongSerializer::class)
    val id: Long? = null,
    @Serializable(with = LenientIntSerializer::class)
    val episodes: Int? = null,
    val format: String? = null,
    @Serializable(with = LenientListSerializer::class)
    val genres: List<String> = emptyList(),
    val description: String? = null,
    val title: AniListTitleDto? = null,
    val coverImage: AniListCoverDto? = null,
)

@Serializable
private data class AniListErrorDto(val message: String? = null)

@Serializable
private data class AniListListVariables(val userName: String, val page: Int)

/**
 * Reads a public AniList anime list without authentication.
 *
 * `Page.mediaList` is used instead of `MediaListCollection` so large lists can
 * be streamed in pages of 50. No username or token is persisted.
 */
class AniListListClient(
    private val endpoint: String = "https://graphql.anilist.co"
) {

    companion object {
        const val PAGE_SIZE = 50

        /**
         * Page cap: 200 pages = 10,000 entries (the library cap is
         * 20,000). The old 40-page cap silently truncated lists over
         * 2,000 entries; hitting this cap now reports
         * [AniListFetchResult.truncated] so the preview can warn.
         */
        const val MAX_PAGES = 200
    }

    suspend fun fetch(userName: String): List<AniListEntry> = fetchResult(userName).entries

    suspend fun fetchResult(userName: String): AniListFetchResult = withContext(Dispatchers.IO) {
        val user = userName.trim()
        if (user.isBlank()) throw ImportException(ImportError.UserNotFound)

        val entries = ArrayList<AniListEntry>()
        // Sort is UPDATED_TIME_DESC, so a list edited mid-pagination can
        // serve the same media twice (and skip another); dedupe by id,
        // keeping the first (most recently updated) copy.
        val seenIds = HashSet<Long>()
        val seenNoId = HashSet<String>()
        var truncated = false
        var page = 1
        var hasNext = true

        while (hasNext && page <= MAX_PAGES) {
            currentCoroutineContext().ensureActive()
            // One rate-limit retry per page: a long import can hit 429
            // on several pages, and a single whole-import retry made
            // the second one fail everything already fetched.
            var retried = false
            val payload = requestBody(user, page)
            val json = try {
                post(payload)
            } catch (e: ImportException) {
                when {
                    e.error == ImportError.RateLimited && !retried -> {
                        retried = true
                        // Cancellable delay, not Thread.sleep (L2).
                        delay(1200)
                        post(payload)
                    }
                    // A later-page failure keeps fetched pages as a
                    // truncated result instead of discarding them.
                    entries.isNotEmpty() -> {
                        truncated = true
                        break
                    }
                    else -> throw e
                }
            }

            val pageObj = json.data?.Page
                ?: throw ImportException(ImportError.Parse)
            // Per-page + aggregate caps and field caps (hunt10 M2):
            // a page returning far more than perPage, or fat fields,
            // must not retain unbounded data across 200 pages.
            if (pageObj.mediaList.size > PAGE_SIZE) truncated = true
            for (row in pageObj.mediaList.take(PAGE_SIZE)) {
                if (entries.size >= MAX_PAGES * PAGE_SIZE) {
                    truncated = true
                    break
                }
                val media = row.media ?: continue
                val title = media.title?.english.trimmed()
                    .ifBlank { media.title?.romaji.trimmed() }
                    .ifBlank { media.title?.native.trimmed() }
                if (title.isBlank()) continue
                val mediaId = media.id ?: 0L
                if (mediaId > 0 && !seenIds.add(mediaId)) continue
                if (mediaId <= 0 &&
                    !seenNoId.add(title.lowercase() + "|" + media.format.trimmed().lowercase())
                ) continue
                entries.add(
                    AniListEntry(
                        id = media.id ?: 0L,
                        title = title.take(500),
                        format = media.format.trimmed().take(40),
                        totalEpisodes = media.episodes ?: 0,
                        progress = row.progress ?: 0,
                        score10 = row.score ?: 0.0,
                        status = row.status.trimmed(),
                        poster = media.coverImage?.large.trimmed().take(2_048),
                        genres = media.genres.map { it.trim().take(100) }
                            .filter { it.isNotEmpty() }.take(8),
                        description = media.description.trimmed().take(8_000),
                        notes = row.notes.trimmed().take(4_000),
                        repeatCount = (row.repeat ?: 0).coerceAtLeast(0)
                    )
                )
            }

            hasNext = pageObj.pageInfo?.hasNextPage ?: false
            page++
        }

        if (entries.isEmpty()) throw ImportException(ImportError.ListPrivateOrEmpty)
        AniListFetchResult(entries = entries, truncated = truncated || hasNext)
    }

    private fun requestBody(userName: String, page: Int): String {
        val query = """
            query (${'$'}userName: String, ${'$'}page: Int) {
              Page(page: ${'$'}page, perPage: 50) {
                pageInfo { hasNextPage }
                mediaList(userName: ${'$'}userName, type: ANIME, sort: [UPDATED_TIME_DESC]) {
                  status progress repeat notes
                  score(format: POINT_10)
                  media {
                    id episodes format genres description
                    title { english romaji native }
                    coverImage { large }
                  }
                }
              }
            }
        """.trimIndent()
        return encodeGraphQlRequest(query, AniListListVariables(userName, page))
    }

    private fun post(body: String): AniListListResponseDto {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection)
            .disableRedirects().apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }

        val text = try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use { it.readBoundedText() }.orEmpty()
            when {
                code == 429 -> throw ImportException(ImportError.RateLimited)
                code == 404 -> throw ImportException(ImportError.UserNotFound)
                code !in 200..299 -> throw ImportException(
                    if (response.contains("private", ignoreCase = true)) {
                        ImportError.ListPrivateOrEmpty
                    } else {
                        ImportError.Network
                    }
                )
            }
            response
        } catch (e: ImportException) {
            throw e
        } catch (e: ResponseTooLargeException) {
            // An oversized body is a malformed response, not a network fault.
            throw ImportException(ImportError.Parse, e)
        } catch (e: IOException) {
            throw ImportException(ImportError.Network, e)
        } finally {
            connection.disconnect()
        }

        val json = try {
            decodeNetworkJson<AniListListResponseDto>(text)
        } catch (e: Exception) {
            throw ImportException(ImportError.Parse, e)
        }

        val errors = json.errors
        if (!errors.isNullOrEmpty()) {
            val message = errors.first().message.orEmpty()
            throw ImportException(
                when {
                    message.contains("not found", ignoreCase = true) -> ImportError.UserNotFound
                    message.contains("private", ignoreCase = true) -> ImportError.ListPrivateOrEmpty
                    else -> ImportError.Parse
                }
            )
        }
        return json
    }

    /** DTO twin of the old `str(obj, key)`: null becomes "", everything else is trimmed. */
    private fun String?.trimmed(): String = this?.trim().orEmpty()
}
