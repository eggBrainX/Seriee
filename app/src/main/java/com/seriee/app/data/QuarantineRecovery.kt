package com.seriee.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Which quarantine slot an entry came from (issue #385). */
enum class QuarantineSlot { Library, History }

/** How much of a quarantined entry can be brought back. */
enum class QuarantineEntryState {
    /** Strict decoder accepts it as-is. */
    Recoverable,

    /** Strict decoder rejects it, but the lenient decoder salvages a title. */
    Repairable,

    /** Nothing readable; only the raw payload can be exported or discarded. */
    RawOnly
}

/**
 * One quarantined payload entry (issue #385): a single damaged library
 * item or watch-history event preserved aside by the load path (#274,
 * #277), described well enough for the recovery screen to list it and
 * act on it individually instead of only whole-payload restore/discard.
 *
 * [index] is the position inside the slot's JSON array, or -1 when the
 * whole slot is one non-array payload. [raw] is the entry's original
 * text (for object entries, their JSON text) — removal re-reads the
 * slot and verifies the entry still matches before touching anything.
 */
data class QuarantineEntry(
    val slot: QuarantineSlot,
    val index: Int,
    val raw: String,
    val title: String?,
    val dateMs: Long?,
    val sizeBytes: Int,
    val state: QuarantineEntryState,
    /** Stored item id when one is readable; links to the protected Room row. */
    val idHint: String?
) {
    /** Stable list key: slot + position + content, so edits re-key rows. */
    val key: String get() = "$slot:$index:${raw.hashCode()}"
}

/**
 * Pure entry extraction/removal for the quarantine slots. The strict /
 * lenient decoders live in [SerieeRepository]; they are injected as
 * predicates so this stays unit-testable without a repository.
 */
object QuarantineRecovery {

    /**
     * Lists the entries of one slot payload. A JSON array yields one
     * entry per element (objects, raw strings from non-JSON Room rows,
     * anything else); a non-array payload is a single whole-slot entry.
     * [strict] decides [QuarantineEntryState.Recoverable], [lenientTitle]
     * returns a salvageable title for the repair path (null = none).
     */
    fun entries(
        slot: QuarantineSlot,
        raw: String?,
        strict: (JSONObject) -> Boolean,
        lenientTitle: (JSONObject) -> String?
    ): List<QuarantineEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = runCatching {
            requireJsonDepthWithinCap(raw)
            JSONArray(raw)
        }.getOrNull()
        if (arr == null) {
            return listOf(describe(slot, -1, raw, raw, strict, lenientTitle))
        }
        return (0 until minOf(arr.length(), BackupDataCaps.MAX_ITEMS)).map { i ->
            val element = arr.opt(i)
            val text = if (element is String) element else element.toString()
            describe(slot, i, text, text, strict, lenientTitle)
        }
    }

    private fun describe(
        slot: QuarantineSlot,
        index: Int,
        raw: String,
        parseText: String,
        strict: (JSONObject) -> Boolean,
        lenientTitle: (JSONObject) -> String?
    ): QuarantineEntry {
        val obj = runCatching {
            requireJsonDepthWithinCap(parseText)
            JSONObject(parseText)
        }.getOrNull()
        val title = obj?.optString("title")?.trim()?.takeIf { it.isNotEmpty() }
        val dateMs = obj?.let {
            listOf("updatedAt", "watchedAt", "releaseDate")
                .firstNotNullOfOrNull { key ->
                    (it.opt(key) as? Number)?.toLong()?.takeIf { v -> v > 0L }
                }
        }
        val state = when {
            obj != null && runCatching { strict(obj) }.getOrDefault(false) ->
                QuarantineEntryState.Recoverable
            obj != null && lenientTitle(obj) != null ->
                QuarantineEntryState.Repairable
            else -> QuarantineEntryState.RawOnly
        }
        return QuarantineEntry(
            slot = slot,
            index = index,
            raw = raw,
            title = title,
            dateMs = dateMs,
            sizeBytes = raw.toByteArray(Charsets.UTF_8).size,
            state = state,
            idHint = obj?.optString("id")?.trim()?.takeIf { it.isNotEmpty() }
                ?: obj?.optString("itemId")?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    /**
     * Removes [entry] from its slot payload, returning the new payload,
     * or null when the slot becomes empty. Returns [raw] unchanged when
     * the entry no longer matches what is stored (stale UI state must
     * never delete a different entry than the one shown).
     */
    fun removeEntry(raw: String?, entry: QuarantineEntry): String? {
        if (raw.isNullOrBlank()) return null
        if (entry.index < 0) {
            return if (raw == entry.raw) null else raw
        }
        val arr = runCatching {
            requireJsonDepthWithinCap(raw)
            JSONArray(raw)
        }.getOrNull() ?: return raw
        if (entry.index >= arr.length()) return raw
        val element = arr.opt(entry.index)
        val text = if (element is String) element else element.toString()
        if (!sameEntry(text, entry.raw)) return raw
        arr.remove(entry.index)
        return if (arr.length() == 0) null else arr.toString()
    }

    /** Object entries compare by parsed content; raw text compares verbatim. */
    private fun sameEntry(stored: String, shown: String): Boolean {
        if (stored == shown) return true
        val a = runCatching { JSONObject(stored) }.getOrNull() ?: return false
        val b = runCatching { JSONObject(shown) }.getOrNull() ?: return false
        return a.toString() == b.toString()
    }
}
