package com.seriee.app.data

/**
 * Quick add from a share intent (issue #404): another app shares a title
 * link (AniList / TMDB / TVMaze / MyAnimeList / MyDramaList / IMDb /
 * YouTube trailer)
 * and Seriee opens the add form prefilled.
 *
 * Shared text is untrusted input from any app. It is only ever parsed
 * into a metadata *hint* (source + id and/or a title to search for) —
 * never treated as navigation authority, so the widget launch-token
 * guard (#336) is untouched. Pure logic, JVM-testable.
 */
data class ShareQuickAddRequest(
    /** Metadata source name as stored on [MediaItem.source], "" if unknown. */
    val source: String = "",
    /** Source-native id as stored on [MediaItem.sourceId], "" if unknown. */
    val sourceId: String = "",
    /** Human title hint for the form + metadata search. */
    val titleHint: String = "",
    val typeHint: MediaType? = null,
    /** The link that was shared, kept for the stream URL on YouTube shares. */
    val url: String = "",
)

object ShareQuickAdd {

    private val URL_REGEX = Regex("""https?://[^\s<>"']+""")
    private val TRAILING_PUNCT = charArrayOf(')', ']', '}', '.', ',', ';', '!', '?', '"', '\'')

    /**
     * Parses shared [text] (EXTRA_TEXT) plus the optional share [subject]
     * (EXTRA_SUBJECT, where YouTube puts the video title). Returns null
     * when there is nothing usable: no recognised link and no plausible
     * plain-text title.
     */
    fun parse(text: String?, subject: String? = null): ShareQuickAddRequest? {
        // Cap before regex work (a11y M7): a near-Binder-limit blob must
        // not jank startup; title hints are capped everywhere.
        val cappedSubject = subject?.take(200)
        val body = text.orEmpty().take(10_000).trim()
        val urls = URL_REGEX.findAll(body).map { it.value.trimEnd(*TRAILING_PUNCT) }.toList()
        for (url in urls) {
            parseUrl(url, cappedSubject)?.let { return it }
        }
        // No recognised link: a short plain-text share ("Frieren") is a
        // title hint; a long blob or an unrecognised URL alone is not.
        val plain = body.replace(URL_REGEX, " ").replace(Regex("""\s+"""), " ").trim()
        val hint = cappedSubject?.trim()?.takeIf { it.isNotEmpty() } ?: plain
        if (hint.isEmpty() || hint.length > 120 || hint.contains("://")) return null
        return ShareQuickAddRequest(titleHint = cleanTitle(hint))
    }

    /** Parses one URL; null when the host/path is not a known title link. */
    fun parseUrl(url: String, subject: String? = null): ShareQuickAddRequest? {
        val match = Regex("""^https?://([^/?#]+)([^?#]*)""").find(url.trim()) ?: return null
        val host = match.groupValues[1].lowercase().removePrefix("www.").removePrefix("m.")
        val segments = match.groupValues[2].split('/').filter { it.isNotEmpty() }
        fun seg(i: Int) = segments.getOrNull(i).orEmpty()
        fun numericId(s: String) = s.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
        return when (host) {
            "anilist.co" -> {
                val kind = seg(0).lowercase()
                val id = numericId(seg(1)) ?: return null
                if (kind != "anime" && kind != "manga") return null
                if (kind == "manga") {
                    // Manga ids live in a different namespace from anime
                    // ids; storing one as a Series linkage would point
                    // sync/refresh at an unrelated anime. Keep only the
                    // title hint so the user can search manually.
                    return ShareQuickAddRequest(
                        titleHint = deslug(seg(2)).ifEmpty { cleanTitle(subject.orEmpty()) },
                        url = url,
                    )
                }
                ShareQuickAddRequest(
                    source = ImportMapper.SOURCE_ANILIST, sourceId = id,
                    titleHint = deslug(seg(2)).ifEmpty { cleanTitle(subject.orEmpty()) },
                    typeHint = MediaType.Series, url = url,
                )
            }
            "myanimelist.net" -> {
                val kind = seg(0).lowercase()
                val id = numericId(seg(1)) ?: return null
                if (kind != "anime" && kind != "manga") return null
                if (kind == "manga") {
                    // Same namespace guard as AniList above.
                    return ShareQuickAddRequest(
                        titleHint = deslug(seg(2)).ifEmpty { cleanTitle(subject.orEmpty()) },
                        url = url,
                    )
                }
                ShareQuickAddRequest(
                    source = ImportMapper.SOURCE_MAL, sourceId = id,
                    titleHint = deslug(seg(2)).ifEmpty { cleanTitle(subject.orEmpty()) },
                    typeHint = MediaType.Series, url = url,
                )
            }
            "themoviedb.org" -> {
                val kind = seg(0).lowercase()
                if (kind != "movie" && kind != "tv") return null
                // Slug is "12345-title-words"; the id leads.
                val slug = seg(1)
                val id = numericId(slug.substringBefore('-')) ?: return null
                ShareQuickAddRequest(
                    source = "TMDB", sourceId = id,
                    titleHint = deslug(slug.substringAfter('-', ""))
                        .ifEmpty { cleanTitle(subject.orEmpty()) },
                    typeHint = if (kind == "movie") MediaType.Movie else MediaType.Series,
                    url = url,
                )
            }
            "tvmaze.com" -> {
                if (seg(0).lowercase() != "shows") return null
                val id = numericId(seg(1)) ?: return null
                ShareQuickAddRequest(
                    source = "TVMaze", sourceId = id,
                    titleHint = deslug(seg(2)).ifEmpty { cleanTitle(subject.orEmpty()) },
                    typeHint = MediaType.Series, url = url,
                )
            }
            "mydramalist.com" -> {
                // Title pages are "/808230-choeae-debwi-...": id leads
                // the slug. The browser share subject ("My Idol, My
                // Debut (2026) - MyDramaList") carries the real title,
                // which beats the romanised slug for metadata search.
                val slug = seg(0)
                val id = numericId(slug.substringBefore('-')) ?: return null
                val fromSubject = cleanTitle(
                    subject.orEmpty().replace(
                        Regex("""\s*[-|–—]\s*MyDramaList\s*$""", RegexOption.IGNORE_CASE),
                        "",
                    ),
                )
                ShareQuickAddRequest(
                    source = "MyDramaList", sourceId = id,
                    titleHint = fromSubject.ifEmpty {
                        deslug(slug.substringAfter('-', ""))
                    },
                    typeHint = MediaType.Series, url = url,
                )
            }
            "imdb.com" -> {
                if (seg(0).lowercase() != "title") return null
                val id = seg(1).takeIf { Regex("""tt\d{5,}""").matches(it) } ?: return null
                // OMDb is the IMDb-id source Seriee already searches.
                ShareQuickAddRequest(
                    source = "OMDb", sourceId = id,
                    titleHint = cleanTitle(subject.orEmpty()), url = url,
                )
            }
            "youtube.com", "youtu.be", "music.youtube.com" -> {
                // Trailer share: the video title is the hint. Strip the
                // usual trailer suffixes so the metadata search matches.
                val hint = cleanTitle(subject.orEmpty())
                if (hint.isEmpty()) return null
                ShareQuickAddRequest(titleHint = hint, url = url)
            }
            else -> null
        }
    }

    /**
     * Whether the [source]/[sourceId] linkage about to be saved may be
     * stored as trusted ([MediaItem.sourceTrusted]).
     *
     * A quick-add prefill is untrusted input from another app: a shared
     * AniList link with no title hint never triggers the form's metadata
     * fetch, and even with a hint the fetch can fail, return no exact
     * source-id match, or be skipped because the user edited the form.
     * Saving that linkage as trusted would let an arbitrary shared id
     * drive outbound AniList progress writes. So AniList linkage is
     * trusted only when an in-app metadata fetch confirmed exactly this
     * source+id ([confirmedSource]/[confirmedSourceId], set when a fetch
     * result is applied), or when it is unchanged from the item being
     * edited, whose stored trust flag carries over either way. It
     * becomes trusted later the same way other untrusted linkage does:
     * applying a fetched match in the form, or re-importing the AniList
     * list. Non-AniList sources only drive reads and keep the existing
     * trusted-by-default behaviour, as with backup restore.
     */
    fun isLinkageTrusted(
        source: String,
        sourceId: String,
        confirmedSource: String?,
        confirmedSourceId: String?,
        unchangedFromInitial: Boolean,
        initialTrusted: Boolean,
    ): Boolean = when {
        source.isBlank() || sourceId.isBlank() -> true
        confirmedSource != null && confirmedSourceId != null &&
            source.equals(confirmedSource, ignoreCase = true) &&
            sourceId == confirmedSourceId -> true
        unchangedFromInitial -> initialTrusted
        !source.equals(ImportMapper.SOURCE_ANILIST, ignoreCase = true) -> true
        else -> false
    }

    /** Exact source-id duplicate already in the library, if any. */
    fun findDuplicate(request: ShareQuickAddRequest, items: List<MediaItem>): MediaItem? {
        if (request.source.isBlank() || request.sourceId.isBlank()) return null
        return items.firstOrNull {
            it.source.equals(request.source, ignoreCase = true) &&
                it.sourceId == request.sourceId &&
                // Sources like TMDB share one numeric id space across
                // movies and series; type must agree when known.
                (request.typeHint == null || it.type == request.typeHint)
        }
    }

    private fun deslug(slug: String): String =
        cleanTitle(slug.replace('-', ' ').replace('_', ' '))

    /** Trims share boilerplate: trailer suffixes, bracketed tags, quotes. */
    internal fun cleanTitle(raw: String): String {
        var t = raw.trim().trim('"', '\'', '“', '”')
        t = t.replace(Regex("""\s*[\[\(][^\]\)]*[\]\)]\s*$"""), "")
        t = t.replace(
            Regex(
                """\s*[-|–—:]\s*(official\s+)?(trailer|teaser|pv|cm|op|ed|opening|ending).*$""",
                RegexOption.IGNORE_CASE,
            ),
            "",
        )
        t = t.replace(Regex("""\s+(official\s+)?(trailer|teaser)\s*$""", RegexOption.IGNORE_CASE), "")
        return t.replace(Regex("""\s+"""), " ").trim()
    }
}
