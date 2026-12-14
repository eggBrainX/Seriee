package com.seriee.app.ui

/**
 * Pure matching for the categorized Settings search field.
 *
 * A blank query matches everything. Otherwise every whitespace-separated
 * token of the query must appear (case-insensitively) in at least one of
 * the supplied texts — the row title, its group header, or extra keywords —
 * so "backup api" can find rows across groups while "data backup" finds
 * the whole Data & Backup group via its header.
 */
internal fun settingsRowMatches(query: String, vararg texts: String): Boolean {
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return true
    val haystacks = texts.map { it.lowercase() }
    return tokens.all { token -> haystacks.any { it.contains(token) } }
}
