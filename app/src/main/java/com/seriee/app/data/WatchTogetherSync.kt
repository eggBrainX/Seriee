package com.seriee.app.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Watch-together sync packets (issue #448): two Seriee phones exchange
 * progress for shared titles by QR code, pasted text or file — no
 * account and no server. A packet is deliberately narrow: identity
 * (local id + source/sourceId), title/type, status, per-season
 * progress, ratings, rewatch count and timestamps. It never carries
 * posters, notes, episode files, reminders or credentials, and
 * importing one can only move progress forward and apply the latest
 * rating — every other local field is untouched.
 */
object WatchTogetherSync {

    const val PACKET_KIND = "seriee-watch-together"
    const val PACKET_VERSION = 1

    /** Hard caps for untrusted packets. */
    const val MAX_PACKET_CHARS = 512 * 1024
    const val MAX_TITLES = 200
    const val MAX_SEASONS_PER_TITLE = 100
    const val MAX_RATING_ENTRIES = 2_000

    data class SeasonProgress(val number: Int, val currentEp: Int, val totalEp: Int)

    data class TitleSync(
        val id: String,
        val source: String,
        val sourceId: String,
        val title: String,
        val type: MediaType,
        val status: WatchStatus,
        val rating: Int,
        val rewatchCount: Int,
        val updatedAt: Long,
        val seasons: List<SeasonProgress>,
        val episodeRatings: Map<String, Int>,
        val seasonRatings: Map<String, Int>,
        /** Release year for title-fallback disambiguation (remakes). */
        val year: Int = 0
    ) {
        val watchedEpisodes: Int get() = seasons.sumOf { it.currentEp }
    }

    data class Packet(val exportedAt: Long, val titles: List<TitleSync>)

    /** One preview row: what applying [incoming] would do to [local]. */
    data class PreviewRow(
        val incoming: TitleSync,
        val local: MediaItem?,
        /** Human-readable change keys, e.g. "progress", "rating", "status". */
        val changes: List<String>,
        /** Exact post-merge item, so preview shows real values (M4). */
        val merged: MediaItem? = null,
        /** Matched by title only (no shared source id). */
        val titleOnlyMatch: Boolean = false
    ) {
        val matched: Boolean get() = local != null
        val hasChanges: Boolean get() = changes.isNotEmpty()
    }

    data class Preview(val packet: Packet, val rows: List<PreviewRow>) {
        val matchedCount: Int get() = rows.count { it.matched }
        val changedCount: Int get() = rows.count { it.hasChanges }
        val unmatchedCount: Int get() = rows.count { !it.matched }
    }

    fun packetFrom(items: List<MediaItem>, exportedAt: Long): Packet = Packet(
        exportedAt = exportedAt,
        // Most recently changed first: when the packet cap truncates,
        // the titles the partner is actively watching survive instead
        // of whichever happened to sit at the head of the library.
        titles = items.sortedByDescending { it.updatedAt }
            .take(MAX_TITLES).map { item ->
            TitleSync(
                id = item.id,
                source = item.source,
                sourceId = item.sourceId,
                title = item.title,
                type = item.type,
                status = item.status,
                rating = item.rating.coerceIn(0, 5),
                rewatchCount = item.rewatchCount.coerceAtLeast(0),
                updatedAt = item.updatedAt,
                seasons = item.effectiveSeasons.map {
                    SeasonProgress(it.number, it.currentEp, it.totalEp)
                },
                episodeRatings = item.episodeRatings,
                seasonRatings = item.seasonRatings,
                year = ReleaseSchedules.releaseYear(item) ?: 0
            )
        }
    )

    /**
     * The packet trimmed to what [decode] will accept: at most
     * [MAX_TITLES] titles and at most [MAX_PACKET_CHARS] encoded chars.
     * Export used to be able to produce a packet its own importer
     * rejected (200 titles with full rating maps); titles are dropped
     * from the end until it fits, and the dialog warns when that
     * happens instead of truncating silently.
     */
    fun fittedPacket(packet: Packet): Packet {
        val titles = packet.titles.take(MAX_TITLES)
        fun fits(count: Int): Boolean =
            encodeRaw(Packet(packet.exportedAt, titles.take(count)))
                .length <= MAX_PACKET_CHARS
        if (fits(titles.size)) return Packet(packet.exportedAt, titles)
        var lo = 0
        var hi = titles.size
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (fits(mid)) lo = mid else hi = mid - 1
        }
        return Packet(packet.exportedAt, titles.take(lo))
    }

    fun encode(packet: Packet): String = encodeRaw(fittedPacket(packet))

    private fun encodeRaw(packet: Packet): String {
        val root = buildJsonObject {
            put("kind", PACKET_KIND)
            put("version", PACKET_VERSION)
            put("exportedAt", packet.exportedAt)
            putJsonArray("titles") {
                packet.titles.forEach { t ->
                    add(buildJsonObject {
                        put("id", t.id)
                        put("source", t.source)
                        put("sourceId", t.sourceId)
                        put("title", t.title)
                        put("type", t.type.name)
                        put("status", t.status.name)
                        put("rating", t.rating)
                        put("rewatchCount", t.rewatchCount)
                        put("updatedAt", t.updatedAt)
                        put("year", t.year)
                        putJsonArray("seasons") {
                            t.seasons.forEach { s ->
                                add(buildJsonObject {
                                    put("number", s.number)
                                    put("currentEp", s.currentEp)
                                    put("totalEp", s.totalEp)
                                })
                            }
                        }
                        putJsonObject("episodeRatings") {
                            t.episodeRatings.forEach { (k, v) -> put(k, v) }
                        }
                        putJsonObject("seasonRatings") {
                            t.seasonRatings.forEach { (k, v) -> put(k, v) }
                        }
                    })
                }
            }
        }
        return NetworkJson.instance.encodeToString(JsonObject.serializer(), root)
    }

    /** Parses an untrusted packet; null when it is not a valid packet. */
    fun decode(text: String): Packet? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_PACKET_CHARS) return null
        // Accept a packet embedded in shared text (e.g. a chat message).
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = trimmed.substring(start, end + 1)
        return runCatching {
            requireJsonDepthWithinCap(json)
            val root = NetworkJson.instance.parseToJsonElement(json).jsonObject
            if (root.string("kind") != PACKET_KIND) return null
            val version = root.int("version") ?: return null
            if (version != PACKET_VERSION) return null
            // Future stamps are clamped to now: an unbounded (or
            // week-ahead) exportedAt/updatedAt would make the packet
            // win every conflict and then poison the item's updatedAt,
            // so genuine local edits kept losing for days.
            val exportedAt = clampStamp(root.long("exportedAt") ?: 0L)
            val titles = root["titles"]?.jsonArray ?: return null
            if (titles.size > MAX_TITLES) return null
            val decoded = titles.mapNotNull { decodeTitle(it) }
            if (decoded.isEmpty()) return null // 0-title packet: invalid
            Packet(exportedAt, decoded)
        }.getOrNull()
    }

    private fun decodeTitle(element: JsonElement): TitleSync? {
        val obj = runCatching { element.jsonObject }.getOrNull() ?: return null
        val title = obj.string("title")?.trim()?.take(300).orEmpty()
        if (title.isEmpty()) return null
        val seasons = (obj["seasons"] as? JsonArray).orEmpty()
            .take(MAX_SEASONS_PER_TITLE)
            .mapNotNull { entry ->
                val s = runCatching { entry.jsonObject }.getOrNull() ?: return@mapNotNull null
                val number = (s.int("number") ?: return@mapNotNull null).coerceIn(1, 10_000)
                val total = (s.int("totalEp") ?: 1).coerceIn(0, 100_000)
                val current = (s.int("currentEp") ?: 0).coerceIn(0, 100_000)
                    .let { if (total > 0) it.coerceAtMost(total) else it }
                SeasonProgress(number, current, total)
            }
            .distinctBy { it.number }
            .sortedBy { it.number }
        return TitleSync(
            id = obj.string("id")?.take(128).orEmpty(),
            source = obj.string("source")?.trim()?.take(64).orEmpty(),
            sourceId = obj.string("sourceId")?.trim()?.take(128).orEmpty(),
            title = title,
            type = MediaType.entries.firstOrNull { it.name == obj.string("type") }
                ?: MediaType.Series,
            status = WatchStatus.entries.firstOrNull { it.name == obj.string("status") }
                ?: WatchStatus.Watching,
            rating = (obj.int("rating") ?: 0).coerceIn(0, 5),
            rewatchCount = (obj.int("rewatchCount") ?: 0).coerceIn(0, 10_000),
            updatedAt = clampStamp(obj.long("updatedAt") ?: 0L),
            seasons = seasons,
            episodeRatings = decodeRatings(obj["episodeRatings"], episode = true),
            seasonRatings = decodeRatings(obj["seasonRatings"], episode = false),
            year = (obj.int("year") ?: 0).coerceIn(0, 9999)
        )
    }

    private fun decodeRatings(element: JsonElement?, episode: Boolean): Map<String, Int> {
        val obj = (element as? JsonObject) ?: return emptyMap()
        return obj.entries.take(MAX_RATING_ENTRIES).mapNotNull { (key, value) ->
            val canonical = if (episode) {
                parseEpisodeKey(key)?.let { (s, e) -> episodeKey(s, e) }
            } else {
                parseSeasonKey(key)?.let { seasonKey(it) }
            } ?: return@mapNotNull null
            val rating = (value as? JsonPrimitive)?.intOrNull?.coerceIn(1, 5)
                ?: return@mapNotNull null
            canonical to rating
        }.toMap()
    }

    /**
     * Finds the local title an incoming sync entry refers to: exact
     * source+sourceId first (the cross-device identity), then the
     * local id (same-library packets), then a unique normalised
     * title+type match. Ambiguous title matches never guess.
     */
    private val NORMALIZE_REGEX = Regex("[^\\p{L}\\p{N}]+")

    /** Pre-normalised indexes (hunt10 H1): no per-title Regex compile
     *  or entries x library scan. */
    private class Index(local: List<MediaItem>) {
        val bySource: Map<String, List<MediaItem>> = local
            .filter { it.sourceId.isNotBlank() }
            .groupBy { "${it.type}:${it.source.trim().lowercase()}:${it.sourceId.trim()}" }
        val byId: Map<String, List<MediaItem>> = local.groupBy { it.id }
        val byTitle: Map<String, List<MediaItem>> = local
            .groupBy { "${it.type}:${normalizeTitle(it.title)}" }
    }

    fun match(local: List<MediaItem>, incoming: TitleSync): MediaItem? =
        match(Index(local), incoming)

    private fun match(index: Index, incoming: TitleSync): MediaItem? =
        matchWithKind(index, incoming).first

    /** Match + whether it was title-only (preview disclosure, M4). */
    private fun matchWithKind(
        index: Index,
        incoming: TitleSync
    ): Pair<MediaItem?, Boolean> {
        if (incoming.source.isNotBlank() && incoming.sourceId.isNotBlank()) {
            index.bySource[
                "${incoming.type}:${incoming.source.trim().lowercase()}:" +
                    incoming.sourceId.trim()
            ]?.singleOrNull()?.let { return it to false }
        }
        if (incoming.id.isNotBlank()) {
            index.byId[incoming.id]?.filter {
                it.type == incoming.type &&
                    normalizeTitle(it.title) == normalizeTitle(incoming.title)
            }?.singleOrNull()?.let { return it to false }
        }
        val needle = "${incoming.type}:${normalizeTitle(incoming.title)}"
        // Title fallback must agree on year when both sides know it
        // (hunt9 L3): a remake must not receive the original's sync.
        val byTitle = index.byTitle[needle]?.filter { item ->
            val localYear = ReleaseSchedules.releaseYear(item) ?: 0
            incoming.year <= 0 || localYear <= 0 || localYear == incoming.year
        }?.singleOrNull()
        return byTitle to (byTitle != null)
    }

    private fun normalizeTitle(title: String): String =
        title.lowercase().replace(NORMALIZE_REGEX, " ").trim()

    fun preview(local: List<MediaItem>, packet: Packet): Preview {
        val index = Index(local)
        val rows = packet.titles.map { incoming ->
            val (match, titleOnly) = matchWithKind(index, incoming)
            if (match == null) {
                PreviewRow(incoming, null, emptyList())
            } else {
                val merged = merge(match, incoming, packet.exportedAt)
                PreviewRow(
                    incoming, match,
                    changeKeys(match, merged), merged, titleOnly
                )
            }
        }
        return Preview(packet, rows)
    }

    private fun changeKeys(local: MediaItem, merged: MediaItem): List<String> {
        if (merged == local) return emptyList()
        val changes = mutableListOf<String>()
        if (merged.watchedEpisodes != local.watchedEpisodes ||
            merged.effectiveSeasons.map { it.currentEp } != local.effectiveSeasons.map { it.currentEp }
        ) changes += "progress"
        if (merged.rating != local.rating ||
            merged.episodeRatings != local.episodeRatings ||
            merged.seasonRatings != local.seasonRatings
        ) changes += "rating"
        if (merged.status != local.status) changes += "status"
        if (merged.rewatchCount != local.rewatchCount) changes += "rewatch"
        return changes
    }

    /**
     * Conflict rules: furthest progress per season wins; ratings come
     * from whichever copy was edited most recently (the incoming
     * item's own updatedAt vs the local one — never the packet export
     * time, which is almost always after the local edit and let a
     * partner's stale rating overwrite a newer one); status follows
     * the merged progress, with
     * an explicit Dropped/OnHold on either side respected when it is
     * the newer edit. Nothing else about the local title changes.
     */
    fun merge(local: MediaItem, incoming: TitleSync, exportedAt: Long): MediaItem {
        // exportedAt is deliberately not a conflict input (see above);
        // the stamp is also capped at now so a fast partner clock
        // cannot poison the merged updatedAt into the future.
        val incomingStamp = incoming.updatedAt.coerceIn(0L, System.currentTimeMillis())
        // Tie keeps local (hunt9 L3): same-millisecond partner data
        // must not overwrite rating/status.
        val incomingNewer = incomingStamp > local.updatedAt

        val localSeasons = local.effectiveSeasons
        // A known local total is authoritative: a packet cannot balloon
        // it (which would regress Completed and collapse percent).
        // Partner-only seasons are adopted below with decode-clamped
        // totals so their progress is not silently dropped.
        val mergedSeasons = if (local.seasons.isEmpty() && incoming.seasons.size > 1) {
            // Flat legacy item: effectiveSeasons synthesises one season
            // carrying the aggregate flat counters. Materialising that
            // next to the packet's real seasons double-counted progress
            // (flat 24/24 on "season 2" plus the packet's season 1).
            // Adopt the packet's season structure instead and treat the
            // flat current as an aggregate floor, distributed in order.
            var floor = local.currentEp.coerceAtLeast(0)
            incoming.seasons.sortedBy { it.number }.map { r ->
                val total = r.totalEp.coerceAtLeast(0)
                val fromFloor = if (total > 0) minOf(floor, total) else floor
                floor -= fromFloor
                Season(
                    number = r.number,
                    currentEp = maxOf(r.currentEp, fromFloor)
                        .let { if (total > 0) it.coerceAtMost(total) else it },
                    totalEp = total,
                )
            }
        } else {
            val known = localSeasons.map { l ->
                val r = incoming.seasons.firstOrNull { it.number == l.number }
                val total = if (l.totalEp > 0) l.totalEp else (r?.totalEp ?: 0)
                // A strictly newer partner copy may carry a deliberate
                // downward correction; it propagates instead of
                // max-wins resurrecting the old progress (hunt9 L3).
                val current = (if (incomingNewer && r != null) {
                    r.currentEp
                } else {
                    maxOf(l.currentEp, r?.currentEp ?: 0)
                }).let { if (total > 0) it.coerceAtMost(total) else it }
                Season(
                    number = l.number,
                    currentEp = current,
                    totalEp = total,
                    episodes = l.episodes
                )
            }
            // A season only the partner has (it aired after this copy
            // was added) carries real progress: adopt it instead of
            // dropping it and letting the local total call the title
            // Completed. Totals/currents were already clamped at decode.
            val knownNumbers = localSeasons.map { it.number }.toSet()
            // Partner-only seasons adopt only from a newer copy: an
            // older packet must not graft its season structure on.
            val adopted: List<Season> = if (!incomingNewer) emptyList() else incoming.seasons
                .filter { it.number !in knownNumbers && it.number > 0 }
                .map { r ->
                    Season(
                        number = r.number,
                        currentEp = r.currentEp
                            .let { if (r.totalEp > 0) it.coerceAtMost(r.totalEp) else it },
                        totalEp = r.totalEp
                    )
                }
            (known + adopted).sortedBy { it.number }
        }
        val activeSeason = mergedSeasons.firstOrNull { it.currentEp < it.totalEp }
            ?: mergedSeasons.lastOrNull()

        // The newer copy's ratings are authoritative, including a
        // deliberate clear (rating 0 / removed episode or season
        // ratings): unioning resurrected deletions on every sync.
        val rating = if (incomingNewer) incoming.rating else local.rating
        val episodeRatings = if (incomingNewer) {
            incoming.episodeRatings
        } else {
            local.episodeRatings
        }
        val seasonRatings = if (incomingNewer) {
            incoming.seasonRatings
        } else {
            local.seasonRatings
        }

        val watched = mergedSeasons.sumOf { it.currentEp }
        val total = mergedSeasons.sumOf { it.totalEp.coerceAtLeast(1) }
        val status = when {
            // An explicit pause/drop from the newer edit sticks.
            incomingNewer && incoming.status in PAUSED -> incoming.status
            !incomingNewer && local.status in PAUSED -> local.status
            total > 0 && watched >= total -> WatchStatus.Completed
            watched > 0 -> WatchStatus.Watching
            incomingNewer -> incoming.status
            else -> local.status
        }

        val merged = local.copy(
            seasons = mergedSeasons,
            // Flat fields follow the app-wide convention (active season
            // number, summed watched/total), not the first season's.
            season = activeSeason?.number ?: local.season,
            currentEp = watched,
            totalEp = total.coerceAtLeast(1),
            rating = rating,
            episodeRatings = episodeRatings,
            seasonRatings = seasonRatings,
            rewatchCount = if (incomingNewer) {
                incoming.rewatchCount
            } else {
                maxOf(local.rewatchCount, incoming.rewatchCount)
            },
            status = status
        ).pruneEpisodeData()
        return if (merged == local) local else merged.copy(
            updatedAt = maxOf(local.updatedAt, incomingStamp)
        )
    }

    private val PAUSED = setOf(WatchStatus.Dropped, WatchStatus.OnHold)

    /** Applies a previewed packet; unmatched titles are skipped. */
    fun apply(local: List<MediaItem>, packet: Packet): List<MediaItem> {
        var result = local
        val index = Index(local)
        for (incoming in packet.titles) {
            val match = match(index, incoming) ?: continue
            val merged = merge(match, incoming, packet.exportedAt)
            if (merged != match) {
                result = result.map { if (it.id == match.id) merged else it }
            }
        }
        return result
    }

    /** Clamps an untrusted packet stamp to [0, now]. */
    private fun clampStamp(value: Long): Long =
        value.coerceIn(0L, System.currentTimeMillis())

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }

    private fun JsonArray?.orEmpty(): JsonArray = this ?: JsonArray(emptyList())
}
