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

/** Score-less twin: an unrated title must not send score at all, or a
 *  progress-only push would overwrite (0.0 = delete) the AniList score. */
@Serializable
private data class AniListSyncVariablesNoScore(
    val mediaId: Int,
    val progress: Int,
    val status: String,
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
     *  [MediaItem.linkedSeason] when set, else the active season
     *  (libraries from before the field existed). A stored season that
     *  is no longer tracked is stale and returns null — falling back
     *  to the active season would push that season's progress to the
     *  wrong AniList entry, so callers must skip the push instead. */
    fun linkedSeasonOf(item: MediaItem): Season? {
        val linked = item.linkedSeason
        if (linked != null) {
            return item.effectiveSeasons.firstOrNull { it.number == linked }
        }
        return item.effectiveSeasons.firstOrNull { it.number == item.season }
            ?: item.effectiveSeasons.firstOrNull()
    }

    /** Progress to push, or null when the linked season is stale and
     *  no push may happen. An unknown season total (0) keeps the raw
     *  progress instead of clamping it to 1. */
    fun progressFor(item: MediaItem): Int? {
        if (item.type == MediaType.Movie) return item.watchedEpisodes
        val season = linkedSeasonOf(item) ?: return null
        return if (season.totalEp > 0) {
            season.currentEp.coerceIn(0, season.totalEp)
        } else {
            season.currentEp.coerceAtLeast(0)
        }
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
            // An untouched linked season with no known total on a
            // Completed item whose known seasons are all complete
            // means the counters disagree, not that the entry went
            // back to planning: never downgrade Completed here. (A
            // known-total untouched linked season really is Planning
            // for that entry, even if earlier seasons are done.)
            item.status == WatchStatus.Completed && season.totalEp <= 0 &&
                item.watchedEpisodes > 0 &&
                item.effectiveSeasons.all { it.totalEp <= 0 || it.currentEp >= it.totalEp } ->
                WatchStatus.Completed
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

    /**
     * Score to send for a local 1..5 star rating, or null to leave the
     * AniList score untouched. Unrated (0) must never send 0.0, which
     * deletes the AniList score on a progress-only push. A rated title
     * maps stars onto AniList's 10-point scale (x2); the local rating
     * is coarser than AniList decimals, so rating in Seriee is the
     * user opting into that mapping.
     */
    fun scoreForPush(rating: Int): Double? =
        if (rating in 1..5) rating * 2.0 else null

    /** GraphQL request body for one push; score-less when unrated. */
    internal fun pushRequestBody(
        mediaId: Int,
        progress: Int,
        status: WatchStatus,
        rating: Int,
    ): String {
        val score = scoreForPush(rating)
        return if (score != null) {
            encodeGraphQlRequest(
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
                    score = score,
                ),
            )
        } else {
            encodeGraphQlRequest(
                """
                    mutation (${'$'}mediaId: Int, ${'$'}progress: Int, ${'$'}status: MediaListStatus) {
                      SaveMediaListEntry(mediaId: ${'$'}mediaId, progress: ${'$'}progress, status: ${'$'}status) {
                        id progress status
                      }
                    }
                    """.trimIndent(),
                AniListSyncVariablesNoScore(
                    mediaId = mediaId,
                    progress = progress.coerceAtLeast(0),
                    status = statusFor(status),
                ),
            )
        }
    }

    /**
     * Pushes [item] when it is AniList-linked and the linkage is
     * trusted. The single entry point for every progress-changing
     * path (in-app steppers, widget/QS-tile +1, automation rules,
     * watch-together merge) so none of them can silently skip sync
     * or bypass the trust/stale-season guards. Blocking; call off
     * the main thread. Returns true when AniList accepted the entry.
     */
    fun pushItem(token: String, item: MediaItem): Boolean {
        if (token.isBlank()) return false
        if (!item.source.equals("AniList", ignoreCase = true)) return false
        // Linkage that arrived inside a backup file is untrusted: never
        // let it write to the user's AniList account until re-confirmed
        // by an in-app AniList list import.
        if (!item.sourceTrusted) return false
        val mediaId = item.sourceId.toIntOrNull()?.takeIf { it > 0 } ?: return false
        val progress = progressFor(item) ?: return false
        return pushProgress(token, mediaId, progress, statusForItem(item), item.rating)
    }

    /** Returns true when AniList accepted the entry. */
    fun pushProgress(token: String, mediaId: Int, progress: Int, status: WatchStatus, score: Int): Boolean {
        if (token.isBlank() || mediaId <= 0) return false
        val body = pushRequestBody(mediaId, progress, status, score)
        return runCatching {
            val conn = (URL("https://graphql.anilist.co").openConnection() as HttpURLConnection)
                .disableRedirects()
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
