package com.seriee.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.net.HttpURLConnection
import java.net.URL

/**
 * F3: Two-way sync (outbound) to AniList. Pushes the local progress of a
 * title whose source is AniList back to the user's AniList list, using the
 * AniList GraphQL `SaveMediaListEntry` mutation.
 *
 * AniList has no personal API tokens: the user pastes an OAuth access token
 * (from the AniList OAuth flow) in API-key settings. Failures are silent
 * no-ops for callers that fire-and-forget; the token is only ever sent to
 * graphql.anilist.co.
 */
@Serializable
private data class AniListSyncVariables(
    val mediaId: Int,
    val progress: Int,
    val status: String,
    val score: Double,
)

/** Only the presence of `errors` matters: AniList success responses omit the key. */
@Serializable
private data class AniListSyncResponseDto(val errors: List<JsonElement>? = null)

object AniListSyncClient {

    /**
     * Progress to push for [item]. AniList entries are per-season, so a
     * multi-season item must send its active season's progress (capped
     * at that season's total), not the all-seasons total — that could
     * overflow the linked entry or mark it completed incorrectly.
     */
    /** The season the linked AniList entry represents: the stored
     *  [MediaItem.linkedSeason] when set and still tracked, else the
     *  active season (libraries from before the field existed). */
    fun linkedSeasonOf(item: MediaItem): Season? =
        item.linkedSeason?.let { n -> item.effectiveSeasons.firstOrNull { it.number == n } }
            ?: item.effectiveSeasons.firstOrNull { it.number == item.season }
            ?: item.effectiveSeasons.firstOrNull()

    fun progressFor(item: MediaItem): Int {
        if (item.type == MediaType.Movie) return item.watchedEpisodes
        val season = linkedSeasonOf(item) ?: return item.watchedEpisodes
        return season.currentEp.coerceIn(0, season.totalEp.coerceAtLeast(1))
    }

    /**
     * Status to push, derived from the linked season so finishing a
     * later season never marks the linked entry completed (and vice
     * versa). Explicit Dropped/OnHold always win; movies and items
     * without a stored linked season keep the item status.
     */
    fun statusForItem(item: MediaItem): WatchStatus {
        val linked = item.linkedSeason
        if (item.type == MediaType.Movie || linked == null) return item.status
        if (item.status == WatchStatus.Dropped || item.status == WatchStatus.OnHold) {
            return item.status
        }
        // Derive only from the stored season itself: a stale value
        // (season deleted since) must not fall through to the active
        // season, whose completion would be pushed to the wrong entry.
        val season = item.effectiveSeasons.firstOrNull { it.number == linked }
            ?: return item.status
        return when {
            season.totalEp > 0 && season.currentEp >= season.totalEp -> WatchStatus.Completed
            season.currentEp > 0 -> WatchStatus.Watching
            else -> WatchStatus.PlanToWatch
        }
    }

    fun statusFor(status: WatchStatus): String = when (status) {
        WatchStatus.Watching -> "CURRENT"
        WatchStatus.Completed -> "COMPLETED"
        WatchStatus.PlanToWatch -> "PLANNING"
        WatchStatus.ComingSoon -> "PLANNING"
        WatchStatus.OnHold -> "PAUSED"
        WatchStatus.Dropped -> "DROPPED"
    }

    /** Returns true when AniList accepted the entry. */
    fun pushProgress(token: String, mediaId: Int, progress: Int, status: WatchStatus, score: Int): Boolean {
        if (token.isBlank() || mediaId <= 0) return false
        val body = encodeGraphQlRequest(
            """
                mutation (${'$'}mediaId: Int, ${'$'}progress: Int, ${'$'}status: MediaListStatus, ${'$'}score: Float) {
                  SaveMediaListEntry(mediaId: ${'$'}mediaId, progress: ${'$'}progress, status: ${'$'}status, score: ${'$'}score) {
                    id progress status
                  }
                }
                """.trimIndent(),
            AniListSyncVariables(
                mediaId = mediaId,
                progress = progress.coerceAtLeast(0),
                status = statusFor(status),
                score = if (score in 1..5) score * 2.0 else 0.0,
            ),
        )
        return runCatching {
            val conn = URL("https://graphql.anilist.co").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBoundedText() }.orEmpty()
            conn.disconnect()
            code in 200..299 && decodeNetworkJson<AniListSyncResponseDto>(text).errors == null
        }.getOrDefault(false)
    }
}
