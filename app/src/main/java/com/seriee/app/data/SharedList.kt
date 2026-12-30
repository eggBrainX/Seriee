package com.seriee.app.data

import com.seriee.app.PosterHostPolicy
import java.io.ByteArrayOutputStream
import java.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Shared watchlist payload (issue #441): one custom list exported as a
 * compact code that fits QR codes, a shareable file, or the clipboard —
 * no server involved.
 *
 * Wire format: `seriee-list:2:<payload-id>:<index>/<total>:<base64url
 * slice>`, where payload-id is a short hash of the whole encoded
 * payload. Chunks from two different lists can therefore never be
 * spliced into a Frankenstein payload, and a tampered slice fails the
 * hash check on join. Version 1 chunks (no id) still decode for
 * backward compatibility. The
 * slices join into a deflate-compressed, tab-separated document (list
 * name on the first line, then one title per line: title, type,
 * source, source id, total episodes, release year, remote poster).
 * A list that does not fit one QR code is split into numbered chunks;
 * the importer accepts the chunks in any order, pasted together or
 * scanned one by one. Metadata identity always travels; progress,
 * rating, and the share note travel only when the sender turns them
 * on (extra trailing columns older builds simply ignore). Local
 * poster files and credentials never travel.
 */
object SharedList {

    const val MAX_ENTRIES = 500
    const val MAX_QR_CHUNKS = 16
    const val CHUNK_CHARS = 800
    private const val MAX_PAYLOAD_CHARS = 200_000
    private const val MAX_DECOMPRESSED_BYTES = 512 * 1024
    private const val PREFIX = "seriee-list:2:"
    private const val LEGACY_PREFIX = "seriee-list:1:"

    data class Entry(
        val title: String,
        val type: MediaType,
        val source: String = "",
        val sourceId: String = "",
        val totalEp: Int = 1,
        val year: Int = 0,
        val poster: String = "",
        // Optional sender-approved extras (trailing wire columns).
        // Empty/zero means "not shared", which is also what every
        // payload from before these columns existed decodes to.
        /** WatchStatus name, only when progress sharing is on. */
        val status: String = "",
        /** Episodes watched, only when progress sharing is on. */
        val watchedEp: Int = 0,
        /** Sender's 1..5 rating, only when rating sharing is on. */
        val rating: Int = 0,
        /** Sender's share note, only when note sharing is on. */
        val note: String = "",
    )

    /**
     * What personal data may ride along with a shared list. Defaults
     * match the share sheet: rating on, progress and notes off — the
     * sender opts in per share, nothing personal leaves by accident.
     */
    data class ShareOptions(
        val includeProgress: Boolean = false,
        val includeRating: Boolean = true,
        val includeNotes: Boolean = false,
    )

    /**
     * [totalCount] is how many titles the source list held before the
     * [MAX_ENTRIES] cap and size fitting trimmed [entries]; the dialog
     * compares the two so an over-cap list warns instead of silently
     * sharing a subset (issue #555). Defaults to the entry count for
     * decoded/imported payloads.
     */
    data class Payload(
        val name: String,
        val entries: List<Entry>,
        val totalCount: Int = entries.size
    )

    /** Builds the payload for [listName] from the titles that belong to it. */
    fun payloadFor(
        listName: String,
        items: List<MediaItem>,
        options: ShareOptions = ShareOptions(),
    ): Payload {
        val inList = CustomLists.members(listName, items)
        // Over the cap, keep the most recently changed titles (the ones
        // the sender is actively curating) instead of the list head;
        // the selected entries keep their saved list order.
        val selected = if (inList.size <= MAX_ENTRIES) {
            inList
        } else {
            val keepIds = inList.sortedByDescending { it.updatedAt }
                .take(MAX_ENTRIES).map { it.id }.toSet()
            inList.filter { it.id in keepIds }
        }
        return Payload(
            listName.take(80),
            selected.map { entryFor(it, options) },
            totalCount = inList.size
        )
    }

    /**
     * Payload for an explicit ordered selection (current Library
     * view, a tag/status/genre slice, a multi-select pick) that may
     * not be a saved list yet. Order is the caller's order.
     */
    fun payloadForItems(
        listName: String,
        orderedItems: List<MediaItem>,
        options: ShareOptions = ShareOptions(),
    ): Payload {
        val distinct = orderedItems.distinctBy { it.id }
        return Payload(
            listName.trim().take(80),
            distinct.take(MAX_ENTRIES).map { entryFor(it, options) },
            totalCount = distinct.size
        )
    }

    private fun entryFor(item: MediaItem, options: ShareOptions): Entry = Entry(
        title = item.title.take(200),
        type = item.type,
        source = item.source.take(40),
        sourceId = item.sourceId.take(80),
        totalEp = item.totalEpisodes.coerceIn(1, 100_000),
        year = ReleaseSchedules.releaseYear(item) ?: 0,
        // Only remote posters can travel; local files stay home.
        // https + allowlist only, matching import (hunt9 L3): an
        // http poster used to export and then vanish silently.
        poster = item.poster.takeIf { isAllowedPosterHost(it) }
            ?.take(500).orEmpty(),
        status = if (options.includeProgress) item.status.name else "",
        watchedEp = if (options.includeProgress) {
            item.watchedEpisodes.coerceIn(0, 100_000)
        } else 0,
        rating = if (options.includeRating) item.rating.coerceIn(0, 5) else 0,
        // The share note is the comment written for sharing; private
        // per-episode notes never leave the device.
        note = if (options.includeNotes) item.shareComment.trim().take(52) else "",
    )

    /**
     * The payload trimmed to what [decode] will accept: at most
     * [MAX_ENTRIES] entries and an encoded form within the import cap.
     * Export used to silently drop entries past 500 and could produce
     * a code its own importer rejected as too large; entries are now
     * dropped from the end until it fits and the dialog warns.
     */
    fun fittedPayload(payload: Payload): Payload {
        val entries = payload.entries.take(MAX_ENTRIES)
        fun fits(count: Int): Boolean =
            encodeRaw(Payload(payload.name, entries.take(count)))
                .sumOf { it.length } <= MAX_PAYLOAD_CHARS
        if (fits(entries.size)) {
            return Payload(payload.name, entries, totalCount = payload.totalCount)
        }
        // Binary search the largest fitting prefix: dropping one entry
        // at a time re-deflated the whole document hundreds of times.
        var lo = 0
        var hi = entries.size
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (fits(mid)) lo = mid else hi = mid - 1
        }
        // Encoded size is not strictly monotonic in entry count
        // (compression), so verify and shrink until it truly fits.
        while (lo > 0 && !fits(lo)) lo--
        return Payload(payload.name, entries.take(lo), totalCount = payload.totalCount)
    }

    /** The full code as one string (for file/clipboard), chunked lines. */
    fun encode(payload: Payload): List<String> = encodeRaw(fittedPayload(payload))

    private fun encodeRaw(payload: Payload): List<String> {
        val document = buildString {
            append(escape(payload.name))
            payload.entries.take(MAX_ENTRIES).forEach { e ->
                append('\n')
                append(escape(e.title)); append('\t')
                append(if (e.type == MediaType.Movie) 'M' else 'S'); append('\t')
                append(escape(e.source)); append('\t')
                append(escape(e.sourceId)); append('\t')
                append(e.totalEp.coerceIn(1, 100_000)); append('\t')
                append(e.year.coerceIn(0, 9999)); append('\t')
                append(escape(e.poster)); append('\t')
                // Trailing optional columns: older builds read the
                // first seven fields and ignore the rest.
                append(escape(e.status.take(20))); append('\t')
                append(e.watchedEp.coerceIn(0, 100_000)); append('\t')
                append(e.rating.coerceIn(0, 5)); append('\t')
                append(escape(e.note.take(52)))
            }
        }
        val compressed = deflate(document.toByteArray(Charsets.UTF_8))
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(compressed)
        val slices = encoded.chunked(CHUNK_CHARS).ifEmpty { listOf("") }
        val id = payloadId(encoded)
        return slices.mapIndexed { index, slice ->
            "$PREFIX$id:${index + 1}/${slices.size}:$slice"
        }
    }

    /** True when the list fits the QR chunk budget (else: use the file). */
    fun fitsQr(chunks: List<String>): Boolean = chunks.size in 1..MAX_QR_CHUNKS

    sealed interface DecodeResult {
        data class Ok(val payload: Payload) : DecodeResult
        /** Some chunks of a multi-QR list are still missing. */
        data class Incomplete(val have: Int, val total: Int) : DecodeResult
        data object Invalid : DecodeResult
    }

    /**
     * Parses any text that contains shared-list chunks (a pasted code, a
     * file's contents, one scanned QR, or several chunks pasted at once).
     * [alreadyHave] lets the scanner accumulate chunks across scans.
     */
    fun decode(text: String, alreadyHave: Map<Int, String> = emptyMap()): DecodeResult {
        // alreadyHave values carry their payload id ("<id>:<slice>", or
        // a bare slice for legacy chunks) so accumulation across scans
        // keeps the identity check.
        val found = HashMap<Int, String>()
        var payloadId: String? = null
        for ((index, value) in alreadyHave) {
            val id = value.substringBefore(':', "")
            val slice = value.substringAfter(':', value)
            if (id.isNotEmpty()) {
                if (payloadId == null) payloadId = id
                else if (payloadId != id) return DecodeResult.Invalid
            }
            found[index] = slice
        }
        var total: Int? = null
        for (chunk in parseChunks(text.take(MAX_PAYLOAD_CHARS * 2))) {
            if (chunk.id.isNotEmpty()) {
                if (payloadId == null) payloadId = chunk.id
                else if (payloadId != chunk.id) return DecodeResult.Invalid
            }
            if (total == null) total = chunk.total
            else if (total != chunk.total) return DecodeResult.Invalid
            found[chunk.index] = chunk.slice
        }
        val count = total ?: return DecodeResult.Invalid
        if (found.size < count) return DecodeResult.Incomplete(found.size, count)
        if ((1..count).any { it !in found }) return DecodeResult.Incomplete(found.size, count)
        val joined = (1..count).joinToString("") { found.getValue(it) }
        if (joined.length > MAX_PAYLOAD_CHARS) return DecodeResult.Invalid
        // Integrity: the id is a hash of the joined payload, so a
        // spliced or tampered slice is rejected instead of importing
        // garbled entries.
        if (payloadId != null && !payloadIdMatches(payloadId, joined)) {
            return DecodeResult.Invalid
        }
        val bytes = try {
            Base64.getUrlDecoder().decode(joined)
        } catch (_: IllegalArgumentException) {
            return DecodeResult.Invalid
        }
        val document = inflate(bytes) ?: return DecodeResult.Invalid
        return parseDocument(document)?.let { DecodeResult.Ok(it) } ?: DecodeResult.Invalid
    }

    /**
     * Extracts just the chunk map from [text] so scans can accumulate.
     * Values are "<payload-id>:<slice>" for v2 chunks (bare slice for
     * legacy v1), which is what [decode]'s alreadyHave expects.
     */
    fun chunksIn(text: String): Map<Int, String> =
        parseChunks(text).associate { chunk ->
            chunk.index to if (chunk.id.isEmpty()) chunk.slice
            else "${chunk.id}:${chunk.slice}"
        }

    private data class Chunk(val id: String, val index: Int, val total: Int, val slice: String)

    private fun parseChunks(text: String): List<Chunk> {
        // Chunk-count cap must cover a full-size payload:
        // MAX_PAYLOAD_CHARS / CHUNK_CHARS = 250 chunks. The old cap of
        // 64 silently rejected every legitimately large file code.
        val v2 = Regex("""seriee-list:2:([0-9a-f]{8,16}):(\d{1,3})/(\d{1,3}):([A-Za-z0-9_\-]+)""")
        val v1 = Regex("""seriee-list:1:(\d{1,3})/(\d{1,3}):([A-Za-z0-9_\-]+)""")
        val chunks = mutableListOf<Chunk>()
        for (match in v2.findAll(text)) {
            val index = match.groupValues[2].toIntOrNull() ?: continue
            val count = match.groupValues[3].toIntOrNull() ?: continue
            if (count !in 1..512 || index !in 1..count) continue
            chunks += Chunk(match.groupValues[1], index, count, match.groupValues[4])
        }
        for (match in v1.findAll(text)) {
            val index = match.groupValues[1].toIntOrNull() ?: continue
            val count = match.groupValues[2].toIntOrNull() ?: continue
            if (count !in 1..512 || index !in 1..count) continue
            chunks += Chunk("", index, count, match.groupValues[3])
        }
        return chunks
    }

    /** Short identity/integrity hash of the joined encoded payload. */
    private fun payloadId(encoded: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(encoded.toByteArray(Charsets.UTF_8))
        // 64-bit id (hunt9 L3); legacy 32-bit ids still verify below.
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun payloadIdMatches(id: String, encoded: String): Boolean {
        val full = payloadId(encoded)
        return id == full || id == full.take(8)
    }

    private fun parseDocument(document: String): Payload? {
        val lines = document.split('\n')
        if (lines.isEmpty()) return null
        val name = unescape(lines[0]).trim().take(80)
        if (name.isEmpty()) return null
        val entries = lines.drop(1).take(MAX_ENTRIES).mapNotNull { line ->
            val f = line.split('\t')
            if (f.size < 2) return@mapNotNull null
            val title = unescape(f[0]).trim().take(200)
            if (title.isEmpty()) return@mapNotNull null
            Entry(
                title = title,
                type = if (f.getOrNull(1) == "M") MediaType.Movie else MediaType.Series,
                source = unescape(f.getOrNull(2).orEmpty()).take(40),
                sourceId = unescape(f.getOrNull(3).orEmpty()).take(80),
                totalEp = f.getOrNull(4)?.toIntOrNull()?.coerceIn(1, 100_000) ?: 1,
                year = f.getOrNull(5)?.toIntOrNull()?.coerceIn(0, 9999) ?: 0,
                // Poster URLs are untrusted input: https + the app's
                // poster-host allowlist only, so a shared file cannot
                // plant a tracking-pixel host that fires on library render.
                poster = unescape(f.getOrNull(6).orEmpty())
                    .takeIf { isAllowedPosterHost(it) }
                    ?.take(500).orEmpty(),
                // Optional columns are untrusted like the rest:
                // status must name a real WatchStatus, numbers are
                // clamped, the note is capped at the share-note size.
                status = unescape(f.getOrNull(7).orEmpty()).take(20)
                    .takeIf { name -> WatchStatus.entries.any { it.name == name } }
                    .orEmpty(),
                watchedEp = f.getOrNull(8)?.toIntOrNull()
                    ?.coerceIn(0, 100_000) ?: 0,
                rating = f.getOrNull(9)?.toIntOrNull()?.coerceIn(0, 5) ?: 0,
                note = unescape(f.getOrNull(10).orEmpty()).trim().take(52),
            )
        }
        if (entries.isEmpty()) return null
        return Payload(name, entries)
    }

    // ---- Applying an imported list -------------------------------------

    data class Plan(
        val listName: String,
        val newTitles: List<Entry>,
        val existingTitles: List<Entry>,
        val alreadyInList: Int,
    ) {
        val total: Int get() = newTitles.size + existingTitles.size
    }

    private fun isAllowedPosterHost(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.isHttps && PosterHostPolicy.isAllowedHost(parsed.host)
    }

    private val NORMALIZE_REGEX = Regex("[^\\p{L}\\p{N}]+")

    private fun normalizeTitle(title: String): String =
        // Word boundaries survive as single spaces: "A B" and "AB" are
        // different titles and must not collapse onto one key.
        title.lowercase().replace(NORMALIZE_REGEX, " ").trim()

    /** Leading zeros stripped only for purely numeric ids (hunt9 L3):
     *  slug "0abc" must not match "abc". Case/space normalized too. */
    internal fun normalizeSourceId(raw: String): String {
        val trimmed = raw.trim().lowercase()
        return if (trimmed.isNotEmpty() && trimmed.all { it.isDigit() }) {
            trimmed.trimStart('0').ifEmpty { "0" }
        } else {
            trimmed
        }
    }

    private fun dedupeKey(entry: Entry): String =
        if (entry.sourceId.isNotBlank()) {
            "${entry.type}:${entry.source.trim().lowercase()}:" +
                normalizeSourceId(entry.sourceId)
        } else {
            "${entry.type}:${normalizeTitle(entry.title)}"
        }

    /**
     * Pre-normalised hash indexes over the library (hunt10 H1):
     * matching was entries x library with a fresh Regex compile per
     * title, on the main thread.
     */
    private class Index(existing: List<MediaItem>) {
        val bySource: Map<String, List<MediaItem>> = existing
            .filter { it.sourceId.isNotBlank() }
            .groupBy {
                "${it.type}:${it.source.trim().lowercase()}:" +
                    normalizeSourceId(it.sourceId)
            }
        val byTitle: Map<String, List<MediaItem>> = existing
            .groupBy { "${it.type}:${normalizeTitle(it.title)}" }
        val byAltTitle: Map<String, List<MediaItem>> = existing
            .flatMap { item -> item.altTitles.map { "${item.type}:${normalizeTitle(it)}" to item } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, v) -> v.distinctBy { it.id } }
    }

    private fun yearOf(item: MediaItem): Int =
        ReleaseSchedules.releaseYear(item) ?: 0

    private fun match(index: Index, entry: Entry): MediaItem? {
        if (entry.source.isNotBlank() && entry.sourceId.isNotBlank()) {
            // Type must agree: TMDB movie/TV share one numeric id
            // space. Duplicates are ambiguous and never guessed.
            index.bySource[dedupeKey(entry)]?.singleOrNull()?.let { return it }
        }
        val key = "${entry.type}:${normalizeTitle(entry.title)}"
        fun yearAgrees(item: MediaItem): Boolean =
            entry.year <= 0 || yearOf(item) <= 0 || yearOf(item) == entry.year
        return index.byTitle[key]?.filter { yearAgrees(it) }?.singleOrNull()
            ?: index.byAltTitle[key]?.filter { yearAgrees(it) }?.singleOrNull()
    }

    /** Preview: which entries are new, which already exist locally. */
    fun plan(payload: Payload, existing: List<MediaItem>): Plan {
        val index = Index(existing)
        val seen = HashSet<String>()
        val newTitles = mutableListOf<Entry>()
        val existingTitles = mutableListOf<Entry>()
        var already = 0
        for (entry in payload.entries) {
            if (!seen.add(dedupeKey(entry))) continue
            val local = match(index, entry)
            when {
                local == null -> newTitles += entry
                local.lists.any { it.equals(payload.name, ignoreCase = true) } -> already++
                else -> existingTitles += entry
            }
        }
        return Plan(payload.name, newTitles, existingTitles, already)
    }

    /**
     * Applies [payload] to [existing]: matched titles join the list,
     * new titles are added as Plan to Watch. Imported source linkage is
     * untrusted (it arrived in a file), so it never drives outbound
     * sync until re-confirmed in-app.
     */
    fun apply(
        payload: Payload,
        existing: List<MediaItem>,
        nowMs: Long = System.currentTimeMillis(),
        newId: () -> String = { UUID.randomUUID().toString() },
    ): List<MediaItem> {
        val result = existing.toMutableList()
        val index = Index(existing)
        val seen = HashSet<String>()
        for (entry in payload.entries) {
            if (!seen.add(dedupeKey(entry))) continue
            // Match once per entry: re-running match() per element made
            // apply() O(N²) with title normalization on the main thread.
            val found = match(index, entry)
            val index = if (found == null) -1 else result.indexOfFirst { it === found }
            if (index >= 0) {
                val local = result[index]
                if (local.lists.none { it.equals(payload.name, ignoreCase = true) }) {
                    result[index] = local.copy(
                        lists = local.lists + payload.name,
                        updatedAt = nowMs,
                    )
                }
            } else {
                // Sender-approved extras seed the NEW title only; a
                // title already in the library keeps the owner's own
                // progress/rating/note (handled above by just joining
                // the list).
                val sharedStatus = WatchStatus.entries
                    .firstOrNull { it.name == entry.status }
                result += MediaItem(
                    id = newId(),
                    title = entry.title,
                    type = entry.type,
                    status = sharedStatus ?: WatchStatus.PlanToWatch,
                    currentEp = if (sharedStatus != null) {
                        entry.watchedEp.coerceIn(0, entry.totalEp.coerceAtLeast(1))
                    } else 0,
                    rating = entry.rating.coerceIn(0, 5),
                    shareComment = entry.note.trim().take(52),
                    poster = entry.poster,
                    totalEp = entry.totalEp,
                    // entry.totalEp is the aggregate across seasons;
                    // materialising it as season 1's total double-counted
                    // once real seasons arrived. Keep it flat (legacy
                    // shape) until metadata supplies the season split.
                    seasons = emptyList(),
                    source = entry.source,
                    sourceId = entry.sourceId,
                    sourceTrusted = false,
                    lists = listOf(payload.name),
                    // A shared year is not a Jan 1 release date:
                    // keep it as TBA-with-year, no fake timestamp.
                    schedulePrecision = SchedulePrecision.Tba,
                    releaseYear = entry.year.takeIf { it.isValidScheduleYear() },
                    updatedAt = nowMs,
                )
            }
        }
        return result
    }

    // ---- Encoding helpers ----------------------------------------------

    private fun escape(value: String): String = value
        .replace("%", "%25").replace("\t", "%09")
        .replace("\n", "%0A").replace("\r", "%0D")

    private fun unescape(value: String): String = value
        .replace("%09", "\t").replace("%0A", "\n")
        .replace("%0D", "\r").replace("%25", "%")

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(bytes)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            out.write(buffer, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun inflate(bytes: ByteArray): String? {
        val inflater = Inflater()
        inflater.setInput(bytes)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        return try {
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) return null
                }
                out.write(buffer, 0, count)
                if (out.size() > MAX_DECOMPRESSED_BYTES) return null
            }
            out.toString(Charsets.UTF_8.name())
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }
}
