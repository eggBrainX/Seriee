package com.seriee.app.data

/**
 * Turns raw OCR lines from a screenshot of another app's watch list into
 * candidate titles for the screenshot import (issue #446).
 *
 * Pure and deterministic so it can be unit-tested without ML Kit: the
 * dialog feeds it the recognizer's lines, the user confirms/edits the
 * result, and only then does metadata matching run. The image itself
 * never leaves the device; only the confirmed title strings are sent to
 * the usual metadata sources.
 */
object ScreenshotTitles {

    /** Hard cap so a dense screenshot cannot queue hundreds of searches. */
    const val MAX_CANDIDATES = 30

    // UI chrome / status words screenshots of list apps are full of, in
    // English and Indonesian. Compared after normalization, whole-line.
    private val NOISE_LINES = setOf(
        "watching", "completed", "plan to watch", "on hold", "dropped",
        "watchlist", "my list", "library", "home", "search", "profile",
        "settings", "discover", "calendar", "progress", "insights",
        "episode", "episodes", "season", "movie", "movies", "series",
        "anime", "drama", "tv show", "tv shows", "trending", "popular",
        "continue watching", "recently watched", "up next", "see all",
        "sedang ditonton", "selesai", "rencana", "ditunda", "beranda",
        "cari", "profil", "pengaturan", "daftar saya", "lanjut nonton",
        "terbaru", "populer", "semua", "tonton", "detail", "more",
        "add", "edit", "delete", "share", "back", "next", "done",
    )

    private val LEADING_MARKER = Regex("""^\s*(?:[-•·*▪◦+]|\d{1,3}[.)])\s+""")
    private val TRAILING_EPISODE = Regex(
        """(?i)[\s\-–—|·•]*(?:s\d{1,2}\s*e\d{1,3}|ep(?:isode)?\.?\s*\d{1,4}|\d{1,4}\s*/\s*\d{1,4})\s*$"""
    )
    private val TRAILING_YEAR = Regex("""[\s\-–—|·•]*\((?:19|20)\d{2}\)\s*$""")
    // Only a starred, decimal, or x/5|x/10 tail counts as a rating — a
    // bare trailing number is part of titles like "Kaiju No. 8".
    private val TRAILING_RATING = Regex(
        """[\s\-–—|·•]*(?:[★☆]\s*\d(?:[.,]\d)?|\d[.,]\d|\d(?:[.,]\d)?\s*/\s*(?:5|10))\s*$"""
    )
    private val TIME_OR_PERCENT = Regex("""^\d{1,2}[:.]\d{2}(?:\s*[ap]m)?$|^\d{1,3}\s*%$""", RegexOption.IGNORE_CASE)
    private val URL = Regex("""(?i)(https?://|www\.)\S+""")

    /** Normalized form used for dedupe and library duplicate checks. */
    fun normalize(title: String): String =
        title.lowercase()
            // Unicode letters/marks/numbers: Japanese/Chinese/Korean
            // titles must survive normalization instead of collapsing
            // to "" (which deduped them away / read as already-owned).
            .replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ")
            .trim()
            .replace(Regex("""\s+"""), " ")

    /**
     * Extracts candidate titles from OCR [lines], preserving order.
     * Lines that look like UI chrome, timestamps, percentages, ratings,
     * URLs or pure numbers are dropped; list numbering, episode markers
     * and trailing years are stripped from the rest.
     */
    fun extract(lines: List<String>): List<String> {
        val seen = mutableSetOf<String>()
        val out = mutableListOf<String>()
        for (raw in lines) {
            if (out.size >= MAX_CANDIDATES) break
            val candidate = clean(raw) ?: continue
            if (!seen.add(normalize(candidate))) continue
            out += candidate
        }
        return out
    }

    private fun clean(raw: String): String? {
        var line = raw.replace(URL, " ").trim()
        if (line.isEmpty()) return null
        if (TIME_OR_PERCENT.matches(line)) return null
        line = line.replace(LEADING_MARKER, "")
        // Strip decorations repeatedly: "Title (2024) - Ep 12" needs two passes.
        repeat(3) {
            val before = line
            line = line.replace(TRAILING_EPISODE, "")
                .replace(TRAILING_YEAR, "")
                .replace(TRAILING_RATING, "")
                .trim().trim('-', '–', '—', '|', '·', '•', ':', ' ')
            if (line == before) return@repeat
        }
        if (line.length < 2 || line.length > 90) return null
        val letters = line.count { it.isLetter() }
        if (letters < 2) return null
        // Mostly digits/punctuation is a stat row, not a title.
        if (letters * 2 < line.count { !it.isWhitespace() }) return null
        if (normalize(line) in NOISE_LINES) return null
        return line.replace(Regex("""\s+"""), " ")
    }

    /**
     * Similarity in 0.0..1.0 between an OCR candidate and a metadata
     * title (or alt title), used to pick the best search hit. Exact
     * normalized equality wins; otherwise token overlap (Jaccard) with a
     * containment bonus for subtitle differences.
     */
    fun similarity(candidate: String, title: String): Double {
        val a = normalize(candidate)
        val b = normalize(title)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val aTokens = a.split(' ').toSet()
        val bTokens = b.split(' ').toSet()
        val overlap = aTokens.intersect(bTokens).size.toDouble()
        // Coverage of the larger token set: "Naruto" vs "Naruto
        // Shippuden" and "Dark" vs "Dark Matter" score 0.5, below the
        // match threshold — a shared prefix word is not the same show.
        // No raw string-prefix bonus ("Star" must not match "Stargate").
        val tokenScore = if (overlap == 0.0) 0.0
            else overlap / maxOf(aTokens.size, bTokens.size)
        // OCR typos ("Moon Harb0r", one wrong CJK glyph) share few
        // whole tokens, so a character-level score backs the token
        // score up — discounted, and still length-aware, so a short
        // prefix of a longer title stays below the threshold.
        val charScore = levenshteinRatio(a.replace(" ", ""), b.replace(" ", "")) * 0.97
        return maxOf(tokenScore, charScore)
    }

    /** Minimum [similarity] for a metadata hit to count as a match. */
    const val MATCH_THRESHOLD = 0.6

    /**
     * A hit is only auto-added when it clears [MATCH_THRESHOLD] and
     * beats the runner-up clearly; two equally good hits (remake vs
     * original, same title different year) are left unmatched for the
     * user instead of guessed.
     */
    fun isConfidentMatch(best: Double, runnerUp: Double): Boolean =
        best >= MATCH_THRESHOLD && best - runnerUp >= 0.08

    /**
     * Picks the one hit a candidate may auto-add, or null when no hit
     * is confident. Hits that describe the SAME work — the same
     * source+id repeated, or the same matched title and type from
     * different sources with agreeing years or exact main titles
     * (AniList and TMDB both returning the exact title) —
     * corroborate each other and do not
     * count as each other's runner-up: requiring a margin between
     * them left exact matches unmatched precisely because two
     * sources agreed. A genuinely different work (another title, a
     * different type, or the same title from a different known year —
     * a remake) still has to be beaten by the margin.
     */
    fun confidentMatch(candidate: String, hits: List<MetadataResult>): MetadataResult? {
        if (hits.isEmpty()) return null
        data class Scored(
            val hit: MetadataResult,
            val score: Double,
            val matchedTitle: String,
            val exactMainTitle: Boolean,
            val index: Int
        )
        val scored = hits.mapIndexed { index, hit ->
            val titles = listOf(hit.title) + hit.altTitles
            val bestTitle = titles.maxByOrNull { similarity(candidate, it) } ?: hit.title
            Scored(
                hit = hit,
                score = similarity(candidate, bestTitle),
                matchedTitle = normalize(bestTitle),
                exactMainTitle = normalize(hit.title) == normalize(candidate),
                index = index
            )
        }
        // Deterministic winner among corroborating hits: best score,
        // an exact main-title match over an alt-title one, a hit with
        // a poster over one without, then the search's own order.
        val best = scored.minWithOrNull(
            compareByDescending<Scored> { it.score }
                .thenByDescending { it.exactMainTitle }
                .thenByDescending { it.hit.posterUrl.isNotBlank() }
                .thenBy { it.index }
        ) ?: return null
        fun sameWork(other: Scored): Boolean {
            val a = best.hit
            val b = other.hit
            if (a.sourceId.isNotBlank() &&
                a.source.equals(b.source, ignoreCase = true) &&
                a.sourceId == b.sourceId
            ) {
                return true
            }
            // Corroboration needs positive agreement (hunt8 C4): a
            // missing year is absence of evidence, not agreement —
            // a same-title remake with no year on one source must
            // not corroborate. Either both years are known and
            // equal, or both hits match the candidate by their
            // exact main title (not a shared alt title).
            val yearsAgree = a.year.isNotBlank() && a.year == b.year
            val yearsDiffer = a.year.isNotBlank() && b.year.isNotBlank() &&
                a.year != b.year
            val exactMainTitles = best.exactMainTitle && other.exactMainTitle
            return other.matchedTitle == best.matchedTitle &&
                b.type == a.type &&
                (yearsAgree || (exactMainTitles && !yearsDiffer))
        }
        val runnerUp = scored
            .filter { it !== best && !sameWork(it) }
            .maxOfOrNull { it.score } ?: 0.0
        return if (isConfidentMatch(best.score, runnerUp)) best.hit else null
    }

    /** One metadata hit scored against an OCR candidate, for review UI. */
    data class ScoredCandidate(
        val hit: MetadataResult,
        /** 0.0..1.0 fuzzy confidence against title + alt titles. */
        val confidence: Double,
        /** Clears the auto-add bar (threshold + margin, see [confidentMatch]). */
        val confident: Boolean,
    )

    /**
     * Ranks [hits] for [candidate] best-first with a confidence each,
     * so the review step can show "Moon Harbor — 92%" and let the user
     * pick an alternative instead of silently auto-adding or dropping.
     * Duplicate works from several sources collapse to their best hit.
     */
    fun rankCandidates(
        candidate: String,
        hits: List<MetadataResult>,
        limit: Int = 3,
    ): List<ScoredCandidate> {
        val confident = confidentMatch(candidate, hits)
        val scored = hits.map { hit ->
            val confidence = (listOf(hit.title) + hit.altTitles)
                .maxOfOrNull { similarity(candidate, it) } ?: 0.0
            ScoredCandidate(
                hit = hit,
                confidence = confidence,
                // Mark the retained row even when dedupe collapsed
                // the exact confident object into a same-work row
                // (same title/type, compatible year) — hunt9 LOW.
                confident = confident != null &&
                    normalize(hit.title) == normalize(confident.title) &&
                    hit.type == confident.type &&
                    (hit.year.isBlank() || confident.year.isBlank() ||
                        hit.year == confident.year),
            )
        }.sortedByDescending { it.confidence }
        val seen = mutableSetOf<String>()
        return scored.filter { entry ->
            // Year is part of the identity: same-title remakes from
            // different years are different works and both deserve a
            // review row (hunt9 LOW).
            val key = normalize(entry.hit.title) + "|" + entry.hit.type +
                "|" + entry.hit.year
            seen.add(key)
        }.take(limit)
    }

    /** 1.0 for identical strings, falling with edit distance. */
    fun levenshteinRatio(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
            }
            val tmp = prev; prev = curr; curr = tmp
        }
        val distance = prev[b.length]
        return 1.0 - distance.toDouble() / maxOf(a.length, b.length)
    }

    /**
     * Power-of-two decode sample bringing both sides to at most
     * [maxSide] px. Computed in [Long] with a hard cap: the naive
     * `while (width / sample > max) sample *= 2` overflows [Int] for
     * crafted/extreme header dimensions and then never terminates
     * (or samples by a negative size). Non-positive dimensions (a
     * corrupt header) sample by 1; the caller rejects those first.
     */
    fun sampleSize(width: Int, height: Int, maxSide: Int = 2048): Int {
        if (width <= 0 || height <= 0 || maxSide <= 0) return 1
        var sample = 1L
        val maxSample = 1L shl 20
        while (sample < maxSample &&
            (width / sample > maxSide || height / sample > maxSide)
        ) {
            sample *= 2
        }
        return sample.toInt()
    }
}
