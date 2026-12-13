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
            .replace(Regex("""[^a-z0-9]+"""), " ")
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
        val union = aTokens.union(bTokens).size.toDouble()
        var score = if (union == 0.0) 0.0 else overlap / union
        if (b.startsWith(a) || a.startsWith(b)) score = maxOf(score, 0.85)
        return score
    }

    /** Minimum [similarity] for a metadata hit to count as a match. */
    const val MATCH_THRESHOLD = 0.5
}
