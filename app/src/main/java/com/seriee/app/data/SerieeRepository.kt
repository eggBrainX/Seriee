package com.seriee.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Parsed contents of an export file. [history] is null when the file has no history field. */
data class BackupPayload(
    val items: List<MediaItem>,
    val history: List<WatchEvent>?
)

/** Streak values carried by v3+ backups, kept separate so restore can apply them last. */
data class BackupStreak(
    val days: Int,
    val best: Int,
    val lastWatchDay: String,
    val watchDays: Set<String>
)

/** Newest backup format [SerieeRepository.parseBackupJson] understands. */
internal const val MAX_SUPPORTED_BACKUP_VERSION = 4

/**
 * The library/history changed after a restore computed its merge from a
 * snapshot; committing would overwrite that concurrent edit. The restore
 * must abort (files rolled back) and be retried from fresh data.
 */
internal class RestoreConcurrentModificationException :
    Exception("Library changed during restore")

data class ParsedBackup(
    val payload: BackupPayload,
    val streak: BackupStreak?,
    /** Item entries dropped while parsing because they were not parseable objects. */
    val skippedMalformedItems: Int = 0,
    /** Item entries dropped because an earlier entry already used the same id. */
    val skippedDuplicateItems: Int = 0,
    /** Nested season/episode entries dropped while salvaging otherwise usable items. */
    val skippedMalformedSeasonEntries: Int = 0,
    /** History entries dropped while parsing (malformed or duplicate tuples). */
    val skippedHistoryEntries: Int = 0
)

/**
 * Sanity caps for backup/stored data (issue #195). The 64 MB backup size
 * cap bounds the file, but inside it a crafted or corrupt payload could
 * still carry unbounded entry counts that restore into one giant prefs
 * string re-serialized on every save. Every cap sits far above a real
 * library (the MAL importer accepts 20,000 entries; the app itself keeps
 * at most [WatchHistoryRules.MAX_EVENTS] history events), so legitimate
 * backups never meet them. Top-level item/history counts refuse the whole
 * restore ([BackupDataTooLargeException]) rather than silently dropping
 * titles; per-item collections truncate, since one degenerate field should
 * not nuke an otherwise good restore.
 */
internal object BackupDataCaps {
    const val MAX_ITEMS = 20_000
    const val MAX_HISTORY_EVENTS = 5_000
    const val MAX_TAGS = 200
    const val MAX_ALT_TITLES = 200
    const val MAX_LISTS = 200
    const val MAX_SEASONS = 200
    const val MAX_EPISODE_FILES_PER_SEASON = 5_000
    const val MAX_EPISODE_RATINGS = 10_000
    const val MAX_EPISODE_NOTES = 10_000
    const val MAX_SEASON_RATINGS = 1_000
    const val MAX_DELETED_FIELDS = 2_000
    const val MAX_SEASON_NUMBER = 10_000
    const val MAX_EPISODE_NUMBER = 100_000
    const val MAX_EVENT_COUNT = 10_000
    const val MAX_REWATCH_COUNT = 10_000
    const val MAX_EPISODE_DURATION_MIN = 10_000

    // Per-field string caps: entry-count caps alone let one crafted field
    // (a multi-MB title/poster/description) persist and re-serialize on
    // every save. Values truncate at parse; every cap sits far above a
    // real title/URL/path, so legitimate backups never meet them.
    const val MAX_ID_CHARS = 200
    const val MAX_TITLE_CHARS = 1_000
    const val MAX_ALT_TITLE_CHARS = 1_000
    const val MAX_TAG_CHARS = 200
    const val MAX_LIST_CHARS = 200
    const val MAX_DESCRIPTION_CHARS = 10_000
    const val MAX_URL_CHARS = 4_096
    const val MAX_PATH_CHARS = 4_096
    const val MAX_SOURCE_CHARS = 200
    const val MAX_EPISODE_NAME_CHARS = 1_000

    /**
     * Longest legitimate deletion-tombstone key: the longest prefix
     * ("altTitle:") plus the longest value it can carry
     * ([MAX_ALT_TITLE_CHARS]). The old flat 200-char cap silently dropped
     * tombstones for long tags/alt-titles at parse, so a merge-restore
     * resurrected values the user had deleted. BackupMerge must generate
     * keys within this bound (see DeletedField) for the round-trip to hold.
     */
    const val MAX_DELETED_FIELD_KEY_CHARS = 1_100

    /** Release/airing dates may legitimately sit years ahead; 20 is generous. */
    const val MAX_FUTURE_DATE_MS = 20L * 366 * 86_400_000L
}

/** A backup whose entry counts exceed [BackupDataCaps]; restore is refused. */
class BackupDataTooLargeException(message: String) : Exception(message)

/**
 * A problem found while reading the stored library (issue #88): either the
 * payload could not be read at all ([unrecoverable]), or some entries were
 * skipped by the strict load decoder ([skippedEntries]). Whenever the stored
 * payload is damaged — a legacy payload, a corrupt Room row (#274), or a
 * superseded legacy library/history payload (#277) — the original text is
 * preserved in a quarantine slot ([quarantinePresent]) until the user
 * restores, exports or discards it.
 */
data class LibraryLoadIssue(
    val unrecoverable: Boolean,
    val skippedEntries: Int,
    val quarantinePresent: Boolean
)

/**
 * Typed preference reads that degrade to [default] instead of throwing
 * [ClassCastException] when a wrong-typed value sits under [key] (issue
 * #171). The app itself never writes a mismatched type, but corruption or a
 * prefs file restored from a version that stored the key differently must
 * not crash-loop every launch — the library payload already degrades this
 * way via `readDataRaw`, and history/settings now do the same. The next
 * save of the setting overwrites the bad value with the right type.
 */
internal fun SharedPreferences.safeGetString(key: String, default: String?): String? =
    try { getString(key, default) } catch (e: ClassCastException) { default }

internal fun SharedPreferences.safeGetInt(key: String, default: Int): Int =
    try { getInt(key, default) } catch (e: ClassCastException) { default }

internal fun SharedPreferences.safeGetBoolean(key: String, default: Boolean): Boolean =
    try { getBoolean(key, default) } catch (e: ClassCastException) { default }

internal fun SharedPreferences.safeGetLong(key: String, default: Long): Long =
    try { getLong(key, default) } catch (e: ClassCastException) { default }

class SerieeRepository(context: Context) {

    private val appContext = context.applicationContext

    // Settings live in DataStore behind this synchronous facade (Task 5);
    // the legacy "seriee" SharedPreferences file is migrated once, on
    // first construction, and still read through this same interface.
    private val prefs: SharedPreferences = SettingsStore.get(appContext).prefs

    /**
     * Device-local preferences that must never leave the device:
     * user-approved poster hosts (#335), the app-lock flag (#337) and
     * the widget launch token (#336). The file is excluded from Auto
     * Backup / device transfer in
     * res/xml/backup_rules.xml and data_extraction_rules.xml, unlike
     * the settings DataStore behind [prefs].
     */
    private val widgetTokenLock = Any()

    internal val deviceLocalPrefs: SharedPreferences =
        appContext.getSharedPreferences(DEVICE_LOCAL_PREFS, Context.MODE_PRIVATE)


    // API keys are kept in a separate DataStore file that is excluded from
    // Android Auto Backup and device-to-device transfer (see res/xml/backup_rules.xml
    // and res/xml/data_extraction_rules.xml). SecretStore encrypts the values at
    // rest (AES-GCM, Keystore-held key) and migrates any values written by
    // older versions (EncryptedSharedPreferences or plaintext) on first use.
    // Resolved lazily: opening it costs a Keystore lookup plus a blocking
    // DataStore read, and nothing on the startup path needs a secret — the
    // first API-key read/write (or the plaintext-fallback check in the
    // API-key settings) pays it instead of Application.onCreate.
    // migrateLegacyKeys() below only touches it when legacy keys are
    // actually pending in the settings file.
    private val secretPrefs: SharedPreferences by lazy {
        SecretStore.prefs(
            appContext,
            listOf(
                KEY_TMDB, KEY_OMDB, KEY_ANILIST_TOKEN,
                KEY_TRAKT_CLIENT_ID, KEY_SIMKL_CLIENT_ID, KEY_SIMKL_TOKEN,
                KEY_AUTO_BACKUP_PASSWORD, KEY_AI_API_KEY,
                // Per-provider AI keys (hunt9 H1).
                KEY_AI_API_KEY + "_gemini", KEY_AI_API_KEY + "_openai",
                KEY_AI_API_KEY + "_claude", KEY_AI_API_KEY + "_openrouter",
                KEY_AI_API_KEY + "_custom",
            )
        )
    }

    /**
     * Write-behind state, shared by every repository instance on the same
     * SharedPreferences (widgets and the ViewModel each build their own
     * instance). Keyed by the prefs object so tests, which create a fresh
     * application per test, never see each other's queued snapshots.
     */
    private class WriteState {
        var items: List<MediaItem>? = null
        var history: List<WatchEvent>? = null
        var loadIssue: LibraryLoadIssue? = null
        /** Last list known to be in Room (or queued); the diff base for writes. */
        var itemsCache: List<MediaItem>? = null
        var historyCache: List<WatchEvent>? = null
        /** The one-time SharedPreferences -> Room import runs at most once per process. */
        var legacyImported: Boolean = false

        /**
         * Ids of Room rows whose payload could not be parsed (or whose
         * payload id duplicates / does not match the row id), issue #274.
         * Such rows are never deleted by a library write; only an explicit
         * quarantine discard (or a restore resolution, which discards)
         * removes them. Null means "not scanned yet this process" — the
         * first write that could delete rows scans before deleting.
         */
        var protectedItemIds: MutableSet<String>? = null

        /**
         * Bumped on every items/history save, queued or synchronous (#169).
         * A writer holding a snapshot (the ViewModel) compares the version
         * it last saw against these to detect that another writer — the
         * widget — changed storage underneath it, and merges instead of
         * overwriting the external change with its stale list.
         */
        var itemsVersion: Long = 0
        var historyVersion: Long = 0

        /** Consecutive failed flushes / pending delayed retry, per store. */
        var itemsRetryAttempts: Int = 0
        var historyRetryAttempts: Int = 0
        var itemsRetryScheduled: Boolean = false
        var historyRetryScheduled: Boolean = false

        /**
         * Per-store "automatic retries exhausted" flags, surfaced as
         * one flow so the UI can offer a manual retry instead of the
         * failure staying silent after the last backoff. Cleared by
         * the next successful flush of that store.
         */
        var itemsWriteFailed: Boolean = false
        var historyWriteFailed: Boolean = false
        val writeFailureFlow = MutableStateFlow(false)
    }

    private val ws: WriteState = synchronized(writeStates) {
        writeStates.getOrPut(prefs) { WriteState() }
    }
    private val writeLock: Any get() = ws
    private var pendingItems: List<MediaItem>?
        get() = ws.items
        set(value) { ws.items = value }
    private var pendingHistory: List<WatchEvent>?
        get() = ws.history
        set(value) { ws.history = value }

    private val db = SerieeDatabase.get(context)
    private val dao = db.dao()

    init {
        migrateLegacyKeys()
        ensureSeeded()
    }

    /**
     * Runs the Application-registered seeding hook (accent singletons,
     * approved poster hosts) exactly once per storage path, on whichever
     * thread constructs the first repository. The startup warm thread
     * normally wins; if a widget receiver in a fresh process gets there
     * first, it seeds synchronously before resolving any palette, so
     * the old onCreate guarantee — seeded before anything renders —
     * still holds without blocking Application.onCreate on it.
     */
    private fun ensureSeeded() {
        val hook = onFirstRepository ?: return
        synchronized(SerieeRepository) {
            val path = appContext.filesDir.absolutePath
            if (seededPath == path) return
            // Mark seeded only after the hook succeeds: a throwing
            // hook must be retried by the next repository (hunt10 L9).
            val ok = runCatching { hook(this) }.isSuccess
            if (ok) seededPath = path
        }
    }

    /**
     * Moves keys saved by versions <= 0.2.7 out of the backed-up prefs file.
     *
     * Ordered like [SecretStore.migratePlaintextSecrets]: the copy into the
     * secret store is committed synchronously first, and only then are the
     * legacy entries removed (also synchronously), so a kill mid-migration
     * can never persist the removal without the copy. A value already in
     * the secret store wins — the legacy copy never overwrites a secret
     * that was migrated earlier or saved since; it is simply cleaned up.
     * If the secret commit fails, the legacy entries stay for a later retry.
     */
    private fun migrateLegacyKeys() {
        val pending = listOf(
            KEY_TMDB, KEY_OMDB, KEY_ANILIST_TOKEN,
            KEY_TRAKT_CLIENT_ID, KEY_SIMKL_CLIENT_ID, KEY_SIMKL_TOKEN,
            KEY_AUTO_BACKUP_PASSWORD, KEY_AI_API_KEY,
        ).mapNotNull { key ->
            prefs.safeGetString(key, null)?.let { key to it }
        }
        if (pending.isEmpty()) return
        // One-time migration: once it has completed, legacy entries that
        // reappear (a failed removal below, a restored prefs file) are
        // stale and must never resurrect a secret the user has since
        // deleted or replaced. Clean them up without copying.
        if (prefs.safeGetBoolean(KEY_LEGACY_SECRET_KEYS_MIGRATED, false)) {
            val stale = prefs.edit()
            for ((key, _) in pending) stale.remove(key)
            stale.commit()
            return
        }
        val editor = secretPrefs.edit()
        var wrote = false
        for ((key, value) in pending) {
            // Absent only: a present-but-empty value is a secret the user
            // deliberately cleared, and a present value is newer than the
            // legacy copy. Either wins over resurrection.
            if (value.isNotEmpty() && secretPrefs.safeGetString(key, null) == null) {
                editor.putString(key, value)
                wrote = true
            }
        }
        if (wrote && !editor.commit()) return
        // Record completion (with the removal, in the same commit) only
        // after the secret copy is durable; a failed commit leaves both
        // the legacy entries and the absent flag for a later retry.
        val removal = prefs.edit()
        for ((key, _) in pending) removal.remove(key)
        removal.putBoolean(KEY_LEGACY_SECRET_KEYS_MIGRATED, true)
        removal.commit()
    }

    /** The stored library payload as found on disk. */
    private sealed interface RawData {
        class Text(val value: String) : RawData
        object Missing : RawData

        /** A non-string value sits under the data key (never written by the app itself). */
        object WrongType : RawData
    }

    private fun readDataRaw(): RawData = try {
        prefs.getString(KEY_DATA, null)?.let { RawData.Text(it) } ?: RawData.Missing
    } catch (e: ClassCastException) {
        RawData.WrongType
    }

    fun loadItems(): List<MediaItem> {
        // Cold full parse must stay off main (a11y M5); cache hits are fine.
        if (ws.itemsCache == null &&
            android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
        ) {
            android.util.Log.w("Seriee", "Cold loadItems() on main thread")
        }
        ensureLegacyImported()
        // Read-your-writes: a snapshot queued by saveItemsAsync but not yet in
        // Room is newer than the stored rows, so it wins.
        synchronized(writeLock) { pendingItems }?.let { return it }
        return synchronized(writeLock) {
            ws.itemsCache?.let { return@synchronized it }
            val rows = dao.items()
            val scanned = scanItemRows(rows)
            ws.itemsCache = scanned.items
            ws.protectedItemIds = scanned.corruptRows.map { it.id }.toMutableSet()
            if (scanned.corruptRows.isNotEmpty()) {
                quarantineCorruptRows(scanned.corruptRows)
                noteStoredIssue(
                    issueFor(
                        unrecoverable = rows.isNotEmpty() && scanned.items.isEmpty(),
                        skippedEntries = scanned.corruptRows.size,
                    )
                )
            } else {
                refreshIssueFromQuarantine()
            }
            scanned.items
        }
    }

    /**
     * One title by id, or null. A queued snapshot / the in-process cache win
     * (read-your-writes, exactly like [loadItems]); on a cold process this
     * reads and parses a single row instead of the whole library — the
     * reminder receiver firing for one episode should not pay for every
     * payload in the collection.
     */
    fun loadItem(id: String): MediaItem? {
        ensureLegacyImported()
        synchronized(writeLock) {
            (pendingItems ?: ws.itemsCache)?.let { items ->
                return items.firstOrNull { it.id == id }
            }
            val row = dao.item(id) ?: return null
            val item = runCatching {
                requireJsonDepthWithinCap(row.payload)
                fromJsonOrNull(JSONObject(row.payload))
            }.getOrNull()
            if (item == null || item.id != row.id) {
                // A corrupt row must not vanish silently just because the
                // reminder path asked for one title (issue #274): preserve
                // the payload and surface the same issue loadItems would.
                // The row itself stays protected from write-time deletion.
                ws.protectedItemIds?.add(row.id)
                quarantineCorruptRows(listOf(row))
                // Never shrink a larger known issue to 1 (hunt9 L7).
                val known = ws.loadIssue
                if (known == null || (!known.unrecoverable && known.skippedEntries < 1)) {
                    noteStoredIssue(issueFor(unrecoverable = false, skippedEntries = 1))
                }
                return null
            }
            return item
        }
    }

    /**
     * Payload-free listing (id/title/type/status/pinned/updatedAt/position)
     * in library order. Reflects a queued snapshot or the cache when either
     * exists; otherwise it is a projection query — no payload is loaded or
     * parsed, and the full-item cache is left untouched.
     */
    fun loadItemSummaries(): List<MediaItemSummary> {
        ensureLegacyImported()
        return synchronized(writeLock) {
            val known = pendingItems ?: ws.itemsCache
            if (known != null) {
                known.distinctBy { it.id }.mapIndexed { i, item ->
                    MediaItemSummary(
                        id = item.id,
                        title = item.title,
                        type = item.type.name,
                        status = item.status.name,
                        pinned = item.pinned,
                        updatedAt = item.updatedAt,
                        position = i,
                    )
                }
            } else {
                dao.itemSummaries()
                    .sortedWith(compareBy({ it.position }, { it.id }))
            }
        }
    }

    /**
     * One-time migration from the pre-Room store (issue #92): the library and
     * history used to live as JSON array strings under [KEY_DATA] and
     * [KEY_HISTORY]. Import them into Room on the first repository instance of
     * the process, then remove the keys so the database is authoritative.
     *
     * A payload that does not decode cleanly keeps the #88 behaviour: the
     * original text is quarantined before anything else happens, the entries
     * that did parse are imported, and [loadIssue] tells the user.
     */
    /** Runs the one-time import on the first storage access, not in the constructor. */
    private fun ensureLegacyImported() {
        if (synchronized(writeLock) { ws.legacyImported }) return
        importLegacyStorage()
    }

    private fun importLegacyStorage() {
        synchronized(writeLock) {
            if (ws.legacyImported) return
            val hasItems = prefs.contains(KEY_DATA)
            val hasHistory = prefs.contains(KEY_HISTORY)
            if (!hasItems && !hasHistory) {
                ws.legacyImported = true
                return
            }
            try {
                storageFailureInjectorForTest?.invoke("legacyImport")
                // Each store is handled on its own so an interrupted import
                // of one does not block the other, and a legacy payload is
                // never let replace data that already lives in Room (for
                // example a backup file written by an old version): a
                // superseded payload is quarantined before its key is
                // removed, never deleted silently (issue #277). A key is
                // only removed once its payload is either imported or
                // safely quarantined; when the quarantine slot cannot take
                // it, the key is retained and retried next process.
                var removeItemsKey = false
                var removeHistoryKey = false
                var importedItems: List<MediaItem>? = null
                var importedHistory: List<WatchEvent>? = null
                var issue: LibraryLoadIssue? = null

                if (hasItems) {
                    when (val raw = readDataRaw()) {
                        RawData.Missing -> removeItemsKey = true
                        RawData.WrongType -> {
                            // Not readable as text, so there is nothing to
                            // put in the string quarantine; flag it so the
                            // user is told the old payload could not be
                            // imported, then remove the unreadable value.
                            issue = issueFor(unrecoverable = true, skippedEntries = 0)
                            removeItemsKey = true
                        }
                        is RawData.Text -> {
                            if (dao.itemCount() == 0) {
                                val parsed = parseStoredLibrary(raw.value)
                                // The key may only go once the payload is
                                // imported cleanly or safely quarantined
                                // (issue #461): a failed quarantine keeps
                                // the key so the unparsed remainder is
                                // retried next process instead of lost.
                                var preserved = true
                                if (parsed.unrecoverable || parsed.skippedEntries > 0) {
                                    preserved = quarantineCorruptData(raw.value)
                                    issue = issueFor(parsed.unrecoverable, parsed.skippedEntries)
                                }
                                importedItems = parsed.items
                                removeItemsKey = preserved
                            } else {
                                // Room already holds the library; preserve
                                // the superseded legacy payload for the
                                // recovery/export/discard flow instead of
                                // deleting it unseen.
                                if (quarantineCorruptData(raw.value)) {
                                    removeItemsKey = true
                                }
                                issue = issueFor(unrecoverable = false, skippedEntries = 0)
                            }
                        }
                    }
                }
                if (hasHistory) {
                    when (val legacy = readLegacyHistory()) {
                        LegacyHistory.Missing -> removeHistoryKey = true
                        LegacyHistory.WrongType -> {
                            if (issue == null) {
                                issue = issueFor(unrecoverable = true, skippedEntries = 0)
                            }
                            removeHistoryKey = true
                        }
                        is LegacyHistory.Text -> {
                            if (dao.historyCount() == 0) {
                                var preserved = true
                                if (legacy.corrupt || legacy.skippedEntries > 0) {
                                    preserved = quarantineHistoryData(legacy.raw)
                                    if (issue == null) {
                                        issue = issueFor(
                                            unrecoverable = legacy.corrupt,
                                            skippedEntries = legacy.skippedEntries,
                                        )
                                    }
                                }
                                importedHistory = legacy.events
                                removeHistoryKey = preserved
                            } else {
                                if (quarantineHistoryData(legacy.raw)) {
                                    removeHistoryKey = true
                                }
                                if (issue == null) {
                                    issue = issueFor(unrecoverable = false, skippedEntries = 0)
                                }
                            }
                        }
                    }
                }

                // Library and history land in ONE Room transaction. The
                // done flag is set only after it succeeds (issue #277):
                // a failure leaves the legacy keys in place and the import
                // is retried on the next storage access instead of being
                // marked done with the data stranded in prefs.
                if (importedItems != null || importedHistory != null) {
                    db.runInTransaction {
                        importedItems?.let { items ->
                            dao.replaceAllItems(items.mapIndexed { i, item -> toRow(item, i) })
                        }
                        importedHistory?.let { events ->
                            dao.replaceAllHistory(events.map(::toRow))
                        }
                    }
                    importedItems?.let {
                        ws.itemsCache = it
                        // Rows just written from parsed items: none corrupt.
                        ws.protectedItemIds = mutableSetOf()
                    }
                    importedHistory?.let { ws.historyCache = it }
                }
                val editor = prefs.edit()
                if (removeItemsKey) editor.remove(KEY_DATA)
                if (removeHistoryKey) editor.remove(KEY_HISTORY)
                editor.apply()
                // A successful (re)try also clears the issue an earlier
                // failed attempt surfaced, unless a quarantine or a
                // protected row still awaits the user's decision.
                noteStoredIssue(
                    issue ?: issueFor(
                        unrecoverable = false,
                        skippedEntries = ws.protectedItemIds?.size ?: 0,
                    )
                )
                ws.legacyImported = true
            } catch (e: Exception) {
                // Retryable: legacyImported stays false and the keys stay
                // put, so the next access (or process) tries again. The
                // failure is surfaced instead of crashing every load.
                Log.w(TAG, "Legacy storage import failed (${e.javaClass.simpleName}); will retry")
                noteStoredIssue(issueFor(unrecoverable = true, skippedEntries = 0))
            }
        }
    }

    /** Outcome of reading the pre-Room history payload. */
    private sealed interface LegacyHistory {
        object Missing : LegacyHistory
        object WrongType : LegacyHistory
        class Text(
            val raw: String,
            val events: List<WatchEvent>,
            val skippedEntries: Int,
            val corrupt: Boolean,
        ) : LegacyHistory
    }

    /** Lenient decoder for the pre-Room history payload. */
    private fun readLegacyHistory(): LegacyHistory {
        val raw = try {
            prefs.getString(KEY_HISTORY, null)
        } catch (e: ClassCastException) {
            return LegacyHistory.WrongType
        } ?: return LegacyHistory.Missing
        val arr = try {
            requireJsonDepthWithinCap(raw)
            JSONArray(raw)
        } catch (e: Exception) {
            // Corrupt history is quarantined and flagged by the caller,
            // never read as empty and silently dropped (issue #277).
            return LegacyHistory.Text(raw, emptyList(), skippedEntries = 0, corrupt = true)
        }
        var skipped = 0
        val limit = minOf(arr.length(), BackupDataCaps.MAX_HISTORY_EVENTS)
        if (arr.length() > limit) skipped += arr.length() - limit
        val parsed = (0 until limit).mapNotNull { i ->
            val event = runCatching { historyFromJson(arr.getJSONObject(i)) }.getOrNull()
            if (event == null) skipped++
            event
        }
        // Stored history bypasses trim(), so duplicates written by an
        // older version must be distinct-ed here: the tuple is the
        // history list's key (#199).
        val events = WatchHistoryRules.dedupe(parsed).sortedByDescending { it.watchedAt }
        return LegacyHistory.Text(
            raw = raw,
            events = events,
            skippedEntries = skipped,
            corrupt = arr.length() > 0 && events.isEmpty(),
        )
    }

    private fun refreshIssueFromQuarantine() {
        if (ws.loadIssue == null) noteStoredIssue(issueFor(unrecoverable = false, skippedEntries = 0))
    }

    /** Outcome of decoding the stored library payload with the strict decoder. */
    private data class StoredLibrary(
        val items: List<MediaItem>,
        val skippedEntries: Int,
        val unrecoverable: Boolean
    )

    private fun parseStoredLibrary(raw: String): StoredLibrary {
        val arr = try {
            // Stored payloads are normally ours, but Auto Backup / device
            // transfer can deliver a crafted one; cap nesting before the
            // recursive parser sees it (issue #176). The JSONException
            // lands in the unrecoverable path below, like any bad payload.
            requireJsonDepthWithinCap(raw)
            JSONArray(raw)
        } catch (e: Exception) {
            // Syntactically invalid payload: nothing can be recovered entry by
            // entry, so the whole payload counts as unrecoverable (and is
            // quarantined by the caller).
            return StoredLibrary(emptyList(), skippedEntries = 0, unrecoverable = true)
        }
        var skipped = 0
        val seenIds = HashSet<String>()
        // Stored data is never refused (that would crash-loop the load);
        // excess entries count as skipped so the payload is quarantined
        // and the user is told, exactly like malformed entries (#195).
        val limit = minOf(arr.length(), BackupDataCaps.MAX_ITEMS)
        if (arr.length() > limit) skipped += arr.length() - limit
        val items = ArrayList<MediaItem>(limit)
        for (i in 0 until limit) {
            val obj = arr.optJSONObject(i)
            val item = obj?.let { fromJsonOrNull(it) }
            when {
                item == null -> skipped++
                // Malformed entries are rejected before this duplicate check,
                // so an invalid entry can never shadow a later valid entry
                // carrying the same id. Valid duplicates are counted as
                // skipped (issue #193), triggering quarantine/banner instead
                // of vanishing silently before the next save.
                !seenIds.add(item.id) -> skipped++
                else -> items.add(item)
            }
        }
        return StoredLibrary(
            items = items,
            skippedEntries = skipped,
            unrecoverable = arr.length() > 0 && items.isEmpty()
        )
    }

    private fun issueFor(unrecoverable: Boolean, skippedEntries: Int): LibraryLoadIssue? {
        val quarantinePresent = quarantinedData() != null ||
            quarantinedHistoryData() != null ||
            !ws.protectedItemIds.isNullOrEmpty()
        return if (unrecoverable || skippedEntries > 0 || quarantinePresent) {
            LibraryLoadIssue(unrecoverable, skippedEntries, quarantinePresent)
        } else {
            null
        }
    }

    /** Parsed items plus the rows that could not be parsed, in row order. */
    private data class ScannedItemRows(
        val items: List<MediaItem>,
        val corruptRows: List<MediaItemRow>,
    )

    /**
     * Splits stored rows into usable items and corrupt rows (issue #274).
     * A row is corrupt when its payload does not parse strictly, when the
     * payload id does not match the row id (the row could otherwise never
     * be deleted by id and would resurrect after removal), or when its
     * payload id duplicates an earlier valid row. Malformed rows are
     * rejected before the duplicate check, so an invalid row can never
     * shadow a later valid row carrying the same id (#193).
     */
    private fun scanItemRows(rows: List<MediaItemRow>): ScannedItemRows {
        // Deterministic tiebreak: rows sharing a position (a protected
        // corrupt row renumbered around, or legacy damage) must load in
        // the same order every time, not SQLite's unspecified tie order.
        val ordered = rows.sortedWith(compareBy({ it.position }, { it.id }))
        val items = ArrayList<MediaItem>(ordered.size)
        val corrupt = ArrayList<MediaItemRow>()
        val seenIds = HashSet<String>()
        for (row in ordered) {
            val item = runCatching {
                requireJsonDepthWithinCap(row.payload)
                fromJsonOrNull(JSONObject(row.payload))
            }.getOrNull()
            when {
                item == null || item.id != row.id -> corrupt += row
                !seenIds.add(item.id) -> corrupt += row
                else -> items += item
            }
        }
        return ScannedItemRows(items, corrupt)
    }

    /**
     * The protected (unparseable) row ids, scanning Room first when this
     * process has not loaded the library yet. A write that could delete
     * rows must call this before deleting, so a first save before any
     * load can never classify a corrupt row as stale and destroy it.
     * Caller must hold [writeLock].
     */
    private fun ensureProtectedItemIds(): MutableSet<String> {
        ws.protectedItemIds?.let { return it }
        val scanned = scanItemRows(dao.items())
        val protectedIds = scanned.corruptRows.map { it.id }.toMutableSet()
        ws.protectedItemIds = protectedIds
        if (scanned.corruptRows.isNotEmpty()) {
            quarantineCorruptRows(scanned.corruptRows)
            noteStoredIssue(
                issueFor(
                    unrecoverable = scanned.items.isEmpty(),
                    skippedEntries = scanned.corruptRows.size,
                )
            )
        }
        return protectedIds
    }

    /** Chunked delete: stays under SQLite's bound-variable limit (#275). */
    private fun deleteItemsChunked(ids: Collection<String>) {
        for (chunk in ids.chunked(DELETE_CHUNK_SIZE)) {
            dao.deleteItems(chunk)
        }
    }

    private fun noteStoredIssue(issue: LibraryLoadIssue?) {
        synchronized(writeLock) { ws.loadIssue = issue }
    }

    /** The problem found by the most recent legacy import / storage read, if any. */
    fun loadIssue(): LibraryLoadIssue? = synchronized(writeLock) { ws.loadIssue }

    /**
     * Keeps an unreadable or superseded library payload aside for later
     * recovery. The slot is never replaced: the first damaged payload is
     * the most complete trace of the library, and a later write must never
     * overwrite it with a newer, emptier corruption. When both the slot
     * and the new payload are JSON arrays, the new entries are appended
     * (de-duplicated) so a second damaged payload is preserved too
     * instead of being dropped because the slot was taken; anything that
     * cannot be merged that way leaves the slot untouched. Returns true
     * when the payload is safely preserved (already present counts), so
     * callers know whether the source key may be removed. The copy is
     * cleared only by a successful restore or an explicit user discard.
     * Like every write in this class it uses apply(); that durability
     * trade-off is accepted.
     */
    private fun quarantineCorruptData(raw: String): Boolean =
        quarantinePayload(KEY_DATA_CORRUPT, raw)

    /** History twin of [quarantineCorruptData], in its own slot. */
    private fun quarantineHistoryData(raw: String): Boolean =
        quarantinePayload(KEY_HISTORY_CORRUPT, raw)

    private fun quarantinePayload(key: String, raw: String): Boolean {
        val existing = try {
            prefs.getString(key, null)
        } catch (e: ClassCastException) {
            // A non-string value under the quarantine key holds nothing
            // recoverable; treat the slot as empty so a real payload can
            // take it.
            null
        }
        if (existing == null) {
            prefs.edit().putString(key, raw).apply()
            return true
        }
        if (existing == raw) return true
        val merged = mergeQuarantineArrays(existing, raw) ?: return false
        if (merged != existing) {
            prefs.edit().putString(key, merged).apply()
        }
        return true
    }

    /**
     * Appends [incoming]'s entries to [existing] when both are JSON
     * arrays, skipping entries already present. Null when either side is
     * not an array or the result would exceed the stored-data cap — the
     * caller then retains the source instead of losing it.
     */
    private fun mergeQuarantineArrays(existing: String, incoming: String): String? {
        val existingArr = runCatching {
            requireJsonDepthWithinCap(existing)
            JSONArray(existing)
        }.getOrNull() ?: return null
        val incomingArr = runCatching {
            requireJsonDepthWithinCap(incoming)
            JSONArray(incoming)
        }.getOrNull() ?: return null
        if (existingArr.length() + incomingArr.length() > BackupDataCaps.MAX_ITEMS) {
            return null
        }
        val present = HashSet<String>(existingArr.length())
        for (i in 0 until existingArr.length()) present += existingArr.opt(i).toString()
        var changed = false
        for (i in 0 until incomingArr.length()) {
            val entry = incomingArr.opt(i)
            if (present.add(entry.toString())) {
                existingArr.put(entry)
                changed = true
            }
        }
        return if (changed) existingArr.toString() else existing
    }

    /**
     * Preserves corrupt Room rows in the library quarantine slot as a
     * JSON array (issue #274): payloads that are JSON objects stay
     * objects so the lenient recovery decoder can salvage them, and
     * payloads that are not even JSON are kept as raw strings so export
     * still carries the original text. The rows themselves also stay in
     * Room, protected from deletion, until the user resolves the issue.
     */
    /** Payload equality for quarantine matching: verbatim, or parsed-object equality. */
    private fun sameQuarantinePayload(stored: String, shown: String): Boolean {
        if (stored == shown) return true
        val a = runCatching { JSONObject(stored) }.getOrNull() ?: return false
        val b = runCatching { JSONObject(shown) }.getOrNull() ?: return false
        return a.toString() == b.toString()
    }

    private fun quarantineCorruptRows(rows: List<MediaItemRow>) {
        if (rows.isEmpty()) return
        val arr = JSONArray()
        for (row in rows) {
            val obj = runCatching { JSONObject(row.payload) }.getOrNull()
            if (obj != null) arr.put(obj) else arr.put(row.payload)
        }
        quarantineCorruptData(arr.toString())
    }

    /** The quarantined raw library payload, or null when there is none. */
    fun quarantinedData(): String? = try {
        prefs.getString(KEY_DATA_CORRUPT, null)
    } catch (e: ClassCastException) {
        // A non-string value under the quarantine key holds nothing
        // recoverable; treat the slot as empty so a real payload can take it.
        null
    }

    /** The quarantined raw history payload, or null when there is none. */
    private fun quarantinedHistoryData(): String? = try {
        prefs.getString(KEY_HISTORY_CORRUPT, null)
    } catch (e: ClassCastException) {
        null
    }

    /**
     * Parses the quarantined payload with the lenient decoder (the strict
     * load decoder may have rejected entries that are still salvageable) and
     * returns what could be recovered. The quarantine itself stays in place;
     * call [discardQuarantinedData] once the recovered entries are safely
     * merged into the library.
     */
    fun recoverQuarantinedItems(): List<MediaItem> {
        val raw = quarantinedData() ?: return emptyList()
        val arr = try {
            requireJsonDepthWithinCap(raw)
            JSONArray(raw)
        } catch (e: Exception) {
            return emptyList()
        }
        return (0 until minOf(arr.length(), BackupDataCaps.MAX_ITEMS))
            .mapNotNull { i -> runCatching { fromJson(arr.getJSONObject(i)) }.getOrNull() }
            .distinctBy { it.id }
    }

    /**
     * Every quarantined entry from both slots, described for the
     * recovery screen (issue #385). Library entries are recoverable
     * when the strict decoder accepts them and repairable when the
     * lenient decoder still salvages a title; history entries are
     * recoverable when they parse as a watch event.
     */
    fun quarantineEntries(): List<QuarantineEntry> =
        QuarantineRecovery.entries(
            QuarantineSlot.Library,
            quarantinedData(),
            strict = { fromJsonOrNull(it) != null },
            lenientTitle = { obj ->
                runCatching { fromJson(obj).title }.getOrNull()
                    ?.trim()?.takeIf { it.isNotEmpty() }
            }
        ) + QuarantineRecovery.entries(
            QuarantineSlot.History,
            quarantinedHistoryData(),
            strict = { historyFromJson(it) != null },
            lenientTitle = { null }
        )

    /**
     * Decodes one quarantined library entry with the lenient decoder
     * (the repair path: invalid fields are coerced/defaulted, a missing
     * id is re-synthesized). Null when nothing with a title survives.
     */
    fun recoverQuarantineItem(entry: QuarantineEntry): MediaItem? {
        if (entry.slot != QuarantineSlot.Library) return null
        val item = runCatching {
            requireJsonDepthWithinCap(entry.raw)
            fromJson(JSONObject(entry.raw))
        }.getOrNull() ?: return null
        return item.takeIf { it.title.isNotBlank() }
    }

    /** Decodes one quarantined history entry, or null when unreadable. */
    fun recoverQuarantineEvent(entry: QuarantineEntry): WatchEvent? {
        if (entry.slot != QuarantineSlot.History) return null
        return runCatching {
            requireJsonDepthWithinCap(entry.raw)
            historyFromJson(JSONObject(entry.raw))
        }.getOrNull()
    }

    /**
     * Removes one resolved entry from its quarantine slot (issue #385).
     * For a library entry this also deletes the protected corrupt Room
     * row carrying the same id — the entry was restored or explicitly
     * discarded, so the row must not resurrect it. When the last entry
     * goes, the whole quarantine resolution ([discardQuarantinedData])
     * runs so legacy keys and the load issue clear too; while entries
     * remain, the issue stays up with the remaining count. Returns
     * false when the stored slot no longer matches [entry] (stale UI),
     * in which case nothing is touched.
     */
    fun removeQuarantineEntry(entry: QuarantineEntry): Boolean {
        synchronized(writeLock) {
            val key = if (entry.slot == QuarantineSlot.Library) {
                KEY_DATA_CORRUPT
            } else {
                KEY_HISTORY_CORRUPT
            }
            val current = try {
                prefs.getString(key, null)
            } catch (e: ClassCastException) {
                null
            } ?: return false
            if (current.isBlank()) return false
            val updated = QuarantineRecovery.removeEntry(current, entry)
            if (updated == current) return false
            if (entry.slot == QuarantineSlot.Library) {
                val protectedIds = ensureProtectedItemIds()
                // Resolve the protected row by parsed id when possible,
                // else by payload match: raw-only entries (non-JSON
                // payloads) carry no id, and leaving their row behind
                // would re-quarantine the discarded text on the next load.
                val rowId = entry.idHint?.takeIf { it in protectedIds }
                    ?: dao.items().firstOrNull { row ->
                        row.id in protectedIds && sameQuarantinePayload(row.payload, entry.raw)
                    }?.id
                if (rowId != null && protectedIds.remove(rowId)) {
                    db.runInTransaction { deleteItemsChunked(listOf(rowId)) }
                }
            }
            if (updated == null) {
                prefs.edit().remove(key).apply()
            } else {
                prefs.edit().putString(key, updated).apply()
            }
            val remaining = quarantineEntries()
            if (remaining.isEmpty()) {
                discardQuarantinedData()
            } else {
                ws.loadIssue = LibraryLoadIssue(
                    unrecoverable = false,
                    skippedEntries = remaining.size,
                    quarantinePresent = true
                )
            }
            return true
        }
    }

    /**
     * Removes the quarantined payloads (successful restore or confirmed
     * discard) and clears the load issue, so the recovery banner cannot
     * come back from a slot or let an old payload be merged over a
     * restored library (#155).
     *
     * This is the explicit resolution point for damaged data, so it also
     * deletes the protected corrupt Room rows (#274) — normal writes and
     * backup restores preserve them, and only the user's confirmed
     * discard (or a restore, which discards after committing) removes
     * them — and any legacy keys still retained because their payload
     * could not be quarantined or imported (#277), which would otherwise
     * be re-flagged by a later import. Only call this once the user has
     * resolved the issue (restore succeeded, recovery merged, or discard
     * was confirmed).
     */
    fun discardQuarantinedData() {
        synchronized(writeLock) {
            val protectedIds = ensureProtectedItemIds()
            if (protectedIds.isNotEmpty()) {
                db.runInTransaction { deleteItemsChunked(protectedIds) }
                protectedIds.clear()
            }
            prefs.edit()
                .remove(KEY_DATA_CORRUPT)
                .remove(KEY_HISTORY_CORRUPT)
                .remove(KEY_DATA)
                .remove(KEY_HISTORY)
                .apply()
            ws.loadIssue = null
        }
    }

    /** Current items version; see [WriteState.itemsVersion]. */
    fun itemsVersion(): Long = synchronized(writeLock) { ws.itemsVersion }

    /** Current history version; see [WriteState.historyVersion]. */
    fun historyVersion(): Long = synchronized(writeLock) { ws.historyVersion }

    /** [loadItems] paired atomically with the version that snapshot belongs to. */
    fun loadItemsWithVersion(): Pair<List<MediaItem>, Long> =
        synchronized(writeLock) { loadItems() to ws.itemsVersion }

    /** [loadHistory] paired atomically with the version that snapshot belongs to. */
    fun loadHistoryWithVersion(): Pair<List<WatchEvent>, Long> =
        synchronized(writeLock) { loadHistory() to ws.historyVersion }

    /**
     * Synchronous save. Supersedes any queued async snapshot.
     * Returns the new items version.
     */
    fun saveItems(items: List<MediaItem>): Long {
        ensureLegacyImported()
        return synchronized(writeLock) {
            val stamped = stampAgainstCurrent(items)
            try {
                writeItems(stamped)
            } catch (e: Exception) {
                // A failed synchronous save must not discard the queued
                // snapshot it superseded (or itself): retain the newest
                // list as pending so read-your-writes keeps serving it
                // and the delayed retry / next flush can still land it.
                pendingItems = stamped
                ++ws.itemsVersion
                resetWriteFailureLocked(items = true)
                scheduleWriteRetry(items = true)
                throw e
            }
            pendingItems = null
            ws.itemsRetryAttempts = 0
            ws.itemsWriteFailed = false
            publishWriteFailure()
            ++ws.itemsVersion
        }
    }

    /**
     * Atomic load-modify-save for writers outside the ViewModel (the widget):
     * [transform] runs against the newest snapshot — a queued async save
     * included — under the write lock, so a ViewModel commit landing between
     * the widget's load and save can no longer be overwritten by the widget's
     * stale-based list (#169). Returning null leaves storage untouched.
     * Returns the resulting list and its version.
     */
    fun updateItems(
        transform: (List<MediaItem>) -> List<MediaItem>?,
    ): Pair<List<MediaItem>, Long> = synchronized(writeLock) {
        val current = loadItems()
        val next = transform(current)
            ?: return@synchronized current to ws.itemsVersion
        val stamped = stampAgainstCurrent(next)
        stamped to saveItems(stamped)
    }

    /**
     * Async twin of [updateItems]: the transform runs atomically against the
     * newest snapshot, then the result is queued for the writer thread.
     * Returns the resulting list and its version.
     */
    fun updateItemsAsync(
        transform: (List<MediaItem>) -> List<MediaItem>,
    ): Pair<List<MediaItem>, Long> {
        val result = synchronized(writeLock) {
            val stamped = stampAgainstCurrent(transform(loadItems()))
            pendingItems = stamped
            resetWriteFailureLocked(items = true)
            stamped to ++ws.itemsVersion
        }
        writer.execute { flushItems(); Unit }
        return result
    }

    /**
     * Saves without blocking the caller: the diff against the last known list
     * and the Room writes run on a single writer thread. Bursts coalesce,
     * because each task writes the newest snapshot and later tasks find
     * nothing left to do. [loadItems] returns the queued snapshot until it is
     * written, so every reader in this process stays consistent.
     */
    /** Returns the new items version. */
    fun saveItemsAsync(items: List<MediaItem>): Long {
        ensureLegacyImported()
        val version = synchronized(writeLock) {
            pendingItems = stampAgainstCurrent(items)
            resetWriteFailureLocked(items = true)
            ++ws.itemsVersion
        }
        writer.execute { flushItems(); Unit }
        return version
    }

    /**
     * Like [saveItemsAsync], but only if no other writer saved since
     * [expectedVersion] — the check and the queueing are one atomic step, so
     * a widget save cannot slip between them (#169). Returns the new version
     * and the stamped snapshot (so callers can show exactly what was
     * queued), or null when storage moved on and the caller must merge
     * instead.
     */
    fun saveItemsAsyncIfVersion(
        expectedVersion: Long,
        items: List<MediaItem>
    ): Pair<Long, List<MediaItem>>? {
        ensureLegacyImported()
        val queued = synchronized(writeLock) {
            if (ws.itemsVersion != expectedVersion) return@synchronized null
            val stamped = stampAgainstCurrent(items)
            pendingItems = stamped
            resetWriteFailureLocked(items = true)
            ++ws.itemsVersion to stamped
        } ?: return null
        writer.execute { flushItems(); Unit }
        return queued
    }

    /**
     * A brand-new snapshot gets a fresh retry budget and clears the
     * exhausted-failure banner while its own retries run (issue #555):
     * inheriting the old attempt count made the first failure of a new
     * edit instantly "exhausted". Caller must hold [writeLock].
     */
    private fun resetWriteFailureLocked(items: Boolean) {
        if (items) {
            ws.itemsRetryAttempts = 0
            ws.itemsWriteFailed = false
        } else {
            ws.historyRetryAttempts = 0
            ws.historyWriteFailed = false
        }
        publishWriteFailure()
    }

    /**
     * Schedules one delayed retry of a failed flush (exponential backoff,
     * capped attempts, coalesced). Caller must hold [writeLock]. A newer
     * save or an explicit flush can still land the snapshot sooner; the
     * retry then finds nothing pending and does nothing.
     */
    private fun scheduleWriteRetry(items: Boolean) {
        val attempts = if (items) ws.itemsRetryAttempts else ws.historyRetryAttempts
        val scheduled = if (items) ws.itemsRetryScheduled else ws.historyRetryScheduled
        if (scheduled) return
        if (attempts >= MAX_WRITE_RETRIES) {
            // Automatic retries are exhausted: surface it (banner +
            // manual retry) instead of going silent with the snapshot
            // still only in memory.
            if (items) ws.itemsWriteFailed = true else ws.historyWriteFailed = true
            publishWriteFailure()
            return
        }
        if (items) {
            ws.itemsRetryAttempts++
            ws.itemsRetryScheduled = true
        } else {
            ws.historyRetryAttempts++
            ws.historyRetryScheduled = true
        }
        val delayMs = writeRetryBaseDelayMsForTest?.let { it shl attempts } ?: (1_000L shl attempts)
        retryExecutor.schedule(
            {
                synchronized(writeLock) {
                    if (items) ws.itemsRetryScheduled = false
                    else ws.historyRetryScheduled = false
                }
                writer.execute { if (items) flushItems() else flushHistory(); Unit }
            },
            delayMs,
            java.util.concurrent.TimeUnit.MILLISECONDS,
        )
    }

    /** True when no items snapshot is left pending after this flush. */
    private fun flushItems(): Boolean {
        val snapshot = synchronized(writeLock) { pendingItems }
        if (snapshot == null) {
            // Nothing pending (a restore/clear superseded the failed
            // snapshot): the failure banner must not outlive it, and
            // the banner's Retry must be able to clear it (#555).
            synchronized(writeLock) { resetWriteFailureLocked(items = true) }
            return true
        }
        return synchronized(writeLock) {
            // A newer snapshot (or a sync save) arrived while waiting:
            // skip, the newer one has its own task — but it is not
            // durable yet, so this flush cannot report success for it.
            if (pendingItems !== snapshot) return@synchronized pendingItems == null
            try {
                writeItems(snapshot)
                pendingItems = null
                ws.itemsRetryAttempts = 0
                ws.itemsWriteFailed = false
                publishWriteFailure()
                true
            } catch (e: Exception) {
                // A failed queued write must not poison the flush chain
                // (issue #275): the snapshot stays queued, so
                // read-your-writes keeps serving it and a later flush or
                // a newer save can still land it, but the failure is
                // logged here instead of rethrown into every
                // backgrounding flush as a repeating crash.
                Log.w(TAG, "Queued library write failed (${e.javaClass.simpleName}); snapshot kept for retry")
                scheduleWriteRetry(items = true)
                false
            }
        }
    }

    /**
     * Stamps deletion tombstones (issue #387) against the freshest known
     * snapshot — the queued async snapshot when present, else the cache —
     * and returns the stamped list. Caller must hold [writeLock]. Stamping
     * at queue time (not only at flush in [writeItems]) keeps the
     * in-memory snapshot that exports/auto-backup read carrying the
     * tombstones; the flush-time stamp in [writeItems] stays as a
     * backstop and is idempotent for already-stamped input.
     */
    private fun stampAgainstCurrent(items: List<MediaItem>): List<MediaItem> {
        // First save of a process: stamp against the stored rows, not
        // nothing — otherwise a cleared rating gets no tombstone.
        val previous = pendingItems ?: ws.itemsCache
            ?: scanItemRows(dao.items()).items
        // Index by id: a firstOrNull scan per item made every save O(n²).
        val previousById = previous.distinctBy { it.id }.associateBy { it.id }
        return items.distinctBy { it.id }.map { item ->
            val before = previousById[item.id]
            if (before == null || before === item || before == item) item
            else stampDeletedFields(before, item)
        }
    }

    /**
     * Writes one row per changed title (issue #92). The first write of a
     * process has no diff base, so it only upserts the list (unseen rows
     * are never deleted until the library has been loaded); later writes
     * touch only the items whose data
     * actually changed. Protected corrupt rows (#274) are never removed
     * here, and bulk removals are chunked under SQLite's variable limit
     * (#275). Caller must hold [writeLock].
     */
    private fun writeItems(items: List<MediaItem>) {
        storageFailureInjectorForTest?.invoke("writeItems")
        val firstWrite = ws.itemsCache == null
        // Diff/stamp base is the stored library even on the first
        // write; only row deletion is suppressed then (partial caller
        // list), never the tombstone stamping or the cache fill.
        val previous = ws.itemsCache ?: scanItemRows(dao.items()).items
        // Stamp deletion tombstones (issue #387) against the last known
        // snapshot, so clearing a rating/tag/note is remembered and a
        // later merge-restore of an older backup cannot resurrect it.
        // The first write of a process has no diff base and stamps
        // nothing; tombstones already on the items pass through.
        // Indexed by id — a per-item scan made every save O(n²).
        val previousById = previous.distinctBy { it.id }.associateBy { it.id }
        val unique = items.distinctBy { it.id }.map { item ->
            val before = previousById?.get(item.id)
            if (before == null || before === item || before == item) item
            else stampDeletedFields(before, item)
        }
        val uniqueIds = unique.map { it.id }.toSet()
        val protectedIds = ensureProtectedItemIds()
        // Positions occupied by rows this write does not own: protected
        // corrupt rows always, plus — on the first write of a process,
        // before the library was ever loaded — every unseen row. Written
        // items renumber around them, so no two rows share a position
        // and ORDER BY position stays deterministic.
        val reservedPositions: Set<Int> =
            if (firstWrite || protectedIds.isNotEmpty()) {
                dao.itemSummaries()
                    .filter { it.id !in uniqueIds && (firstWrite || it.id in protectedIds) }
                    .map { it.position }
                    .toSet()
            } else {
                emptySet()
            }
        val positions = IntArray(unique.size)
        var nextPosition = 0
        for (i in unique.indices) {
            while (nextPosition in reservedPositions) nextPosition++
            positions[i] = nextPosition++
        }
        db.runInTransaction {
            if (firstWrite) {
                // First write before any load: the caller may hold only a
                // partial list (a widget, a single-title edit), so unseen
                // Room rows are NOT deleted — only a save based on a
                // loaded library (previous != null) may remove rows.
                // Unseen rows stay in Room and resurface on the next
                // process's load instead of being destroyed unseen.
                if (unique.isNotEmpty()) {
                    dao.upsertItems(unique.mapIndexed { i, item -> toRow(item, positions[i]) })
                }
            } else {
                val previousOrder = previous.distinctBy { it.id }
                    .mapIndexed { i, item -> item.id to i }.toMap()
                // Split the diff: a title whose data changed gets a full row
                // upsert (payload re-serialized), but a title that only moved
                // gets a position-column update. Inserting or dragging one
                // title near the top shifts every position below it; those
                // rows must not pay a payload rewrite for a reorder.
                val contentChanged = ArrayList<IndexedValue<MediaItem>>()
                val positionOnly = ArrayList<IndexedValue<MediaItem>>()
                for (indexed in unique.withIndex()) {
                    val (i, item) = indexed
                    when {
                        previousById[item.id] != item -> contentChanged += indexed
                        // With reserved (protected) positions in play the
                        // stored position may collide or sit on a reserved
                        // slot even when the index did not move, so every
                        // unchanged row gets its renumbered position.
                        reservedPositions.isNotEmpty() || previousOrder[item.id] != i ->
                            positionOnly += indexed
                    }
                }
                if (contentChanged.isNotEmpty()) {
                    dao.upsertItems(contentChanged.map { (i, item) -> toRow(item, positions[i]) })
                }
                // One CASE update per 200-row chunk instead of N+1.
                positionOnly.chunked(200).forEach { chunk ->
                    val args = mutableListOf<Any>()
                    val cases = chunk.joinToString(" ") { (i, item) ->
                        args += item.id; args += positions[i]
                        "WHEN ? THEN ?"
                    }
                    val ids = chunk.joinToString(",") { "?" }
                    chunk.forEach { args += it.value.id }
                    dao.updateItemPositions(
                        androidx.sqlite.db.SimpleSQLiteQuery(
                            "UPDATE media_items SET position = CASE id $cases END " +
                                "WHERE id IN ($ids)",
                            args.toTypedArray(),
                        )
                    )
                }
                val removed = (previousById.keys - uniqueIds)
                    .filterNot { it in protectedIds }
                if (removed.isNotEmpty()) deleteItemsChunked(removed)
            }
        }
        // Writing a parsed item over a corrupt row heals that row.
        protectedIds.removeAll(uniqueIds)
        // First write before any load: [unique] may be a partial
        // caller list, so it must NOT become the cache alone —
        // loadItems would serve the partial list as the whole library
        // (hunt9 L7). Cache the merged library instead: written items
        // plus every unseen stored row, in stored order.
        ws.itemsCache = if (firstWrite) {
            unique + previous.filter { it.id !in uniqueIds }
        } else {
            unique
        }
        // The library is healthy now; only a quarantined copy (or a
        // protected corrupt row) awaiting the user's decision still
        // counts as an issue.
        noteStoredIssue(issueFor(unrecoverable = false, skippedEntries = protectedIds.size))
    }

    private fun toRow(item: MediaItem, position: Int): MediaItemRow = MediaItemRow(
        id = item.id,
        title = item.title,
        type = item.type.name,
        status = item.status.name,
        pinned = item.pinned,
        updatedAt = item.updatedAt,
        position = position,
        payload = toJson(item).toString(),
    )

    /**
     * True once a queued items/history write has exhausted its
     * automatic retries. The snapshot is still retained
     * (read-your-writes keeps serving it); [retryPendingWrites]
     * re-queues it with a fresh retry budget.
     */
    val writeFailure: StateFlow<Boolean> get() = ws.writeFailureFlow.asStateFlow()

    /** Manual retry from the save-failure banner. */
    fun retryPendingWrites() {
        synchronized(writeLock) {
            ws.itemsRetryAttempts = 0
            ws.historyRetryAttempts = 0
        }
        writer.execute { flushItems(); flushHistory(); Unit }
    }

    /** Caller must hold [writeLock]. */
    private fun publishWriteFailure() {
        ws.writeFailureFlow.value = ws.itemsWriteFailed || ws.historyWriteFailed
    }

    /**
     * Blocks until queued writes reach Room. Call when the UI goes to the
     * background so a process kill cannot lose the last edit.
     *
     * The serialization itself runs on the writer thread, not the caller's:
     * the flush is enqueued behind any already-queued writes (so ordering is
     * preserved) and the caller only waits for it to finish. Called from the
     * writer thread itself it flushes inline instead of deadlocking.
     *
     * True only when both queued snapshots actually reached Room (or
     * nothing was pending). A failed flush keeps its snapshot queued
     * with a delayed retry scheduled and reports false here instead of
     * letting the caller believe the last edit is durable.
     */
    fun flushPendingWrites(): Boolean {
        if (Thread.currentThread().name == WRITER_THREAD_NAME) {
            val itemsOk = flushItems()
            val historyOk = flushHistory()
            return itemsOk && historyOk
        }
        return try {
            writer.submit(java.util.concurrent.Callable {
                val itemsOk = flushItems()
                val historyOk = flushHistory()
                itemsOk && historyOk
            }).get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        } catch (e: java.util.concurrent.ExecutionException) {
            // The flushes already log and keep their snapshots for a
            // later retry (#275); backgrounding must not crash on the
            // same failed write every time.
            Log.w(TAG, "Pending-write flush failed (${e.cause?.javaClass?.simpleName}); will retry on next flush")
            false
        }
    }

    /**
     * [flushPendingWrites] for the items store only: a history failure
     * must not block callers (automation acted records) whose durability
     * only depends on the library snapshot landing (issue #555).
     */
    fun flushPendingItems(): Boolean {
        if (Thread.currentThread().name == WRITER_THREAD_NAME) return flushItems()
        return try {
            writer.submit(java.util.concurrent.Callable { flushItems() }).get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        } catch (e: java.util.concurrent.ExecutionException) {
            Log.w(TAG, "Pending items flush failed (${e.cause?.javaClass?.simpleName}); will retry on next flush")
            false
        }
    }

    /** Watch events, newest first. */
    fun loadHistory(): List<WatchEvent> {
        ensureLegacyImported()
        synchronized(writeLock) { pendingHistory }?.let { return it }
        // Watch history now lives in Room (see the Room migration), so the
        // prefs type-safety wrapper no longer applies to this path.
        return synchronized(writeLock) {
            ws.historyCache?.let { return@synchronized it }
            val events = dao.history().map(::fromRow)
            ws.historyCache = events
            events
        }
    }

    /** Returns the new history version. */
    fun saveHistory(events: List<WatchEvent>): Long {
        ensureLegacyImported()
        return synchronized(writeLock) {
            try {
                writeHistory(events)
            } catch (e: Exception) {
                // Same retention contract as saveItems: a failed sync
                // save keeps the newest snapshot queued for retry
                // instead of discarding it and the queued snapshot.
                pendingHistory = events
                ++ws.historyVersion
                resetWriteFailureLocked(items = false)
                scheduleWriteRetry(items = false)
                throw e
            }
            pendingHistory = null
            ws.historyRetryAttempts = 0
            ws.historyWriteFailed = false
            publishWriteFailure()
            ++ws.historyVersion
        }
    }

    /** History twin of [updateItems]: atomic load-modify-save under the write lock. */
    fun updateHistory(
        transform: (List<WatchEvent>) -> List<WatchEvent>?,
    ): Pair<List<WatchEvent>, Long> = synchronized(writeLock) {
        val current = loadHistory()
        val next = transform(current)
            ?: return@synchronized current to ws.historyVersion
        next to saveHistory(next)
    }

    /**
     * Window into a consistent library+history repair: [transform] runs under
     * the write lock with the newest items and history together, so a repair
     * can never remap events using a stale library snapshot. Returning null
     * leaves history storage untouched; a non-null result is saved atomically
     * and its new version returned along with the same items snapshot.
     */
    fun repairHistory(
        transform: (List<WatchEvent>, List<MediaItem>) -> List<WatchEvent>?,
    ): HistoryRepairSnapshot = synchronized(writeLock) {
        // Both loads and both versions come from this one critical section:
        // the outer lock is reentrant, so no repository writer can slip
        // between the item/history reads and their version stamps.
        val (currentItems, itemsVersion) = loadItemsWithVersion()
        val (currentHistory, historyVersion) = loadHistoryWithVersion()
        val next = transform(currentHistory, currentItems)
        if (next == null) {
            HistoryRepairSnapshot(currentItems, itemsVersion, currentHistory, historyVersion)
        } else {
            HistoryRepairSnapshot(currentItems, itemsVersion, next, saveHistory(next))
        }
    }

    data class HistoryRepairSnapshot(
        val items: List<MediaItem>,
        val itemsVersion: Long,
        val history: List<WatchEvent>,
        val historyVersion: Long,
    )

    /** History twin of [updateItemsAsync]. */
    fun updateHistoryAsync(
        transform: (List<WatchEvent>) -> List<WatchEvent>,
    ): Pair<List<WatchEvent>, Long> {
        val result = synchronized(writeLock) {
            val next = transform(loadHistory())
            pendingHistory = next
            resetWriteFailureLocked(items = false)
            next to ++ws.historyVersion
        }
        writer.execute { flushHistory(); Unit }
        return result
    }

    /** Non-blocking twin of [saveHistory]; returns the new history version. */
    fun saveHistoryAsync(events: List<WatchEvent>): Long {
        ensureLegacyImported()
        val version = synchronized(writeLock) {
            pendingHistory = events
            resetWriteFailureLocked(items = false)
            ++ws.historyVersion
        }
        writer.execute { flushHistory(); Unit }
        return version
    }

    /** History twin of [saveItemsAsyncIfVersion]. */
    fun saveHistoryAsyncIfVersion(expectedVersion: Long, events: List<WatchEvent>): Long? {
        ensureLegacyImported()
        val version = synchronized(writeLock) {
            if (ws.historyVersion != expectedVersion) return@synchronized null
            pendingHistory = events
            resetWriteFailureLocked(items = false)
            ++ws.historyVersion
        } ?: return null
        writer.execute { flushHistory(); Unit }
        return version
    }

    /** True when no history snapshot is left pending after this flush. */
    private fun flushHistory(): Boolean {
        val snapshot = synchronized(writeLock) { pendingHistory }
        if (snapshot == null) {
            synchronized(writeLock) { resetWriteFailureLocked(items = false) }
            return true
        }
        return synchronized(writeLock) {
            if (pendingHistory !== snapshot) return@synchronized pendingHistory == null
            try {
                writeHistory(snapshot)
                pendingHistory = null
                ws.historyRetryAttempts = 0
                ws.historyWriteFailed = false
                publishWriteFailure()
                true
            } catch (e: Exception) {
                // Same non-poisoning contract as flushItems (#275).
                Log.w(TAG, "Queued history write failed (${e.javaClass.simpleName}); snapshot kept for retry")
                scheduleWriteRetry(items = false)
                false
            }
        }
    }

    /**
     * History is capped at [WatchHistoryRules.MAX_EVENTS], so replacing the
     * (small) table in one transaction is cheaper than diffing it.
     */
    private fun writeHistory(events: List<WatchEvent>) {
        storageFailureInjectorForTest?.invoke("writeHistory")
        val unique = events.distinctBy {
            it.itemId to (it.season to (it.episode to it.watchedAt))
        }.sortedByDescending { it.watchedAt }
        dao.replaceAllHistory(unique.map(::toRow))
        ws.historyCache = unique
    }

    private fun toRow(event: WatchEvent): WatchEventRow = WatchEventRow(
        itemId = event.itemId,
        title = event.title,
        type = event.type.name,
        season = event.season,
        episode = event.episode,
        count = event.count,
        watchedAt = event.watchedAt,
    )

    private fun fromRow(row: WatchEventRow): WatchEvent = WatchEvent(
        itemId = row.itemId,
        title = row.title,
        type = runCatching { MediaType.valueOf(row.type) }.getOrDefault(MediaType.Series),
        season = row.season,
        episode = row.episode,
        count = row.count,
        watchedAt = row.watchedAt,
    )

    /** Returns the new history version. */
    fun clearHistory(): Long {
        ensureLegacyImported()
        return synchronized(writeLock) {
            // Only supersede the queued snapshot once the clear landed;
            // a failed clear keeps serving the pre-clear history.
            dao.clearHistory()
            pendingHistory = null
            resetWriteFailureLocked(items = false)
            ws.historyCache = emptyList()
            ++ws.historyVersion
        }
    }

    /**
     * Persists a whole backup restore: items and history in ONE Room
     * transaction (the library and watch history live there since the Room
     * migration), then streak/theme extras in one synchronous
     * SharedPreferences commit (#170). A null [streak]/[extras] leaves the
     * stored values untouched, matching the previous per-key behaviour.
     *
     * Returns false when the preferences commit reports a disk failure. In
     * that case the previous library, history and preference values are
     * written back (best effort): `commit()` updates the in-memory
     * preferences even when the disk write fails, and without the write-back
     * this process would keep reading the restored data while the caller
     * reports the restore as failed. Queued async snapshots are only
     * superseded on success, so a failed restore leaves the pre-restore
     * write-behind state intact.
     */
    fun saveRestoredData(
        items: List<MediaItem>,
        history: List<WatchEvent>,
        streak: BackupStreak?,
        extras: CustomThemeExtras?,
        expectedItemsVersion: Long? = null,
        expectedHistoryVersion: Long? = null
    ): Boolean {
        // Settle any pending pre-Room legacy import first (issue #461):
        // restoring before the first load must not leave legacy keys
        // behind that a later import would resurrect over this restore.
        ensureLegacyImported()
        // Serialize before touching storage: a failure here changes nothing.
        val extrasJson = extras?.toJson()
        val restoredItems = items.distinctBy { it.id }
        // Same normalisation writeHistory applies, so the cache matches the rows.
        val restoredHistory = history
            .distinctBy { it.itemId to (it.season to (it.episode to it.watchedAt)) }
            .sortedByDescending { it.watchedAt }
        synchronized(writeLock) {
            // Concurrency guard: the caller computed [items]/[history]
            // from the snapshots belonging to these versions. Any save
            // since (UI edit, widget, automation) bumped a version, and
            // committing the snapshot would silently overwrite that edit.
            if ((expectedItemsVersion != null &&
                    expectedItemsVersion != ws.itemsVersion) ||
                (expectedHistoryVersion != null &&
                    expectedHistoryVersion != ws.historyVersion)
            ) {
                throw RestoreConcurrentModificationException()
            }
            // Snapshot what is being replaced, for the write-back below.
            // Library and history live in Room now; streak/extras in prefs.
            // Wrong-typed prefs values read as null; restoring then removes
            // the key, which the typed getters treat as their default.
            // Corrupt rows are preserved across the restore (issue
            // #274): replacing the library is not, by itself, the user's
            // decision to destroy an unparseable title. They are removed
            // only when the restore resolution discards the quarantine,
            // which the restore flow does after a successful commit. A
            // restored item with the same id wins over the corrupt row.
            val scannedOld = scanItemRows(dao.items())
            // Complete scanned set, never a possibly-partial cache (L7).
            val oldItems = scannedOld.items
            val corruptRows = scannedOld.corruptRows
            val restoredIds = restoredItems.map { it.id }.toSet()
            val preservedRows = corruptRows.filterNot { row -> row.id in restoredIds }
            val oldHistory = ws.historyCache ?: dao.history().map(::fromRow)
            val oldStreakDays = runCatching { prefs.getInt(KEY_STREAK_DAYS, 0) }.getOrNull()
            val oldBestStreak = runCatching { prefs.getInt(KEY_BEST_STREAK, 0) }.getOrNull()
            val oldLastWatchDay = runCatching { prefs.getString(KEY_LAST_WATCH_DAY, null) }.getOrNull()
            val oldWatchDays = runCatching { prefs.getString(KEY_WATCH_DAYS, null) }.getOrNull()
            val oldExtras = runCatching { prefs.getString(KEY_CUSTOM_EXTRAS, null) }.getOrNull()

            // Library and history land in ONE Room transaction: together or
            // not at all.
            db.runInTransaction {
                dao.replaceAllItems(restoredItems.mapIndexed { i, item -> toRow(item, i) })
                if (preservedRows.isNotEmpty()) {
                    dao.upsertItems(
                        preservedRows.mapIndexed { i, row ->
                            row.copy(position = restoredItems.size + i)
                        }
                    )
                }
                dao.replaceAllHistory(restoredHistory.map(::toRow))
            }

            val editor = prefs.edit()
            if (streak != null) {
                editor.putInt(KEY_STREAK_DAYS, streak.days)
                    .putInt(KEY_BEST_STREAK, streak.best)
                    .putString(KEY_LAST_WATCH_DAY, streak.lastWatchDay)
                    .putString(KEY_WATCH_DAYS, streak.watchDays.sorted().joinToString(","))
            }
            if (extrasJson != null) editor.putString(KEY_CUSTOM_EXTRAS, extrasJson)

            if (!editor.commit()) {
                // Put the previous library/history back so this process keeps
                // reading what the caller reports as unrestored.
                db.runInTransaction {
                    dao.replaceAllItems(oldItems.mapIndexed { i, item -> toRow(item, i) })
                    if (corruptRows.isNotEmpty()) {
                        dao.upsertItems(
                            corruptRows.mapIndexed { i, row ->
                                row.copy(position = oldItems.size + i)
                            }
                        )
                    }
                    dao.replaceAllHistory(oldHistory.map(::toRow))
                }
                ws.protectedItemIds = corruptRows.map { it.id }.toMutableSet()
                ws.itemsCache = oldItems
                ws.historyCache = oldHistory
                val restore = prefs.edit()
                if (streak != null) {
                    if (oldStreakDays == null) restore.remove(KEY_STREAK_DAYS)
                    else restore.putInt(KEY_STREAK_DAYS, oldStreakDays)
                    if (oldBestStreak == null) restore.remove(KEY_BEST_STREAK)
                    else restore.putInt(KEY_BEST_STREAK, oldBestStreak)
                    if (oldLastWatchDay == null) restore.remove(KEY_LAST_WATCH_DAY)
                    else restore.putString(KEY_LAST_WATCH_DAY, oldLastWatchDay)
                    if (oldWatchDays == null) restore.remove(KEY_WATCH_DAYS)
                    else restore.putString(KEY_WATCH_DAYS, oldWatchDays)
                }
                if (extrasJson != null) {
                    if (oldExtras == null) restore.remove(KEY_CUSTOM_EXTRAS)
                    else restore.putString(KEY_CUSTOM_EXTRAS, oldExtras)
                }
                restore.commit()
                return false
            }
            ws.protectedItemIds = preservedRows.map { it.id }.toMutableSet()
            if (preservedRows.isNotEmpty()) quarantineCorruptRows(preservedRows)
            ws.itemsCache = restoredItems
            ws.historyCache = restoredHistory
            pendingItems = null
            pendingHistory = null
            // The restore landed both stores, so any exhausted
            // write-behind failure it superseded is resolved (#555).
            resetWriteFailureLocked(items = true)
            resetWriteFailureLocked(items = false)
            // The whole library/history was replaced in one transaction, so
            // any snapshot a writer still holds is stale (#169).
            ++ws.itemsVersion
            ++ws.historyVersion
            noteStoredIssue(
                issueFor(unrecoverable = false, skippedEntries = preservedRows.size)
            )
            return true
        }
    }

    /**
     * Appearance (light/dark/system). Falls back to the legacy flat theme list so
     * users upgrading from 0.4.1 keep the look they picked.
     */
    fun loadThemeMode(): AppThemeMode {
        val stored = prefs.safeGetString(KEY_THEME_MODE, null)
        if (stored != null) return AppThemeMode.fromName(stored)
        // Partial restore (style stored, mode not): default mode,
        // not a legacy-derived half (hunt10 L9).
        if (prefs.contains(KEY_THEME_STYLE)) return AppThemeMode.System
        val legacy = prefs.safeGetString(KEY_THEME, null) ?: return AppThemeMode.System
        return LegacyThemeMap.migrate(legacy).first
    }

    /**
     * Visual style, migrated from the legacy flat theme list when needed.
     * With nothing stored at all (fresh install) the default style is Classic;
     * any style the user picked is stored and always wins.
     */
    fun loadThemeStyle(): AppThemeStyle {
        val stored = prefs.safeGetString(KEY_THEME_STYLE, null)
        if (stored != null) return AppThemeStyle.fromName(stored)
        if (prefs.contains(KEY_THEME_MODE)) return AppThemeStyle.Classic
        val legacy = prefs.safeGetString(KEY_THEME, null) ?: return AppThemeStyle.Classic
        return LegacyThemeMap.migrate(legacy).second
    }

    fun saveTheme(mode: AppThemeMode, style: AppThemeStyle) {
        prefs.edit()
            .putString(KEY_THEME_MODE, mode.name)
            .putString(KEY_THEME_STYLE, style.name)
            .apply()
    }

    /** Neo-Brutalism primary tone, stored by enum name. Null means the default yellow. */
    fun loadNeoTone(): String? = prefs.safeGetString(KEY_NEO_TONE, null)

    fun saveNeoTone(name: String) {
        prefs.edit().putString(KEY_NEO_TONE, name).apply()
    }

    /** Metro accent colour, stored by enum name. Null means the default cyan. */
    fun loadMetroAccent(): String? = prefs.safeGetString(KEY_METRO_ACCENT, null)

    fun saveMetroAccent(name: String) {
        prefs.edit().putString(KEY_METRO_ACCENT, name).apply()
    }

    /** Cyber neon accent, stored by enum name. Null means the default cyan. */
    fun loadCyberAccent(): String? = prefs.safeGetString(KEY_CYBER_ACCENT, null)

    fun saveCyberAccent(name: String) {
        prefs.edit().putString(KEY_CYBER_ACCENT, name).apply()
    }

    /**
     * Poster hosts the user approved by entering a poster URL in the
     * add/edit form (see PosterHostPolicy). Device-local on purpose:
     * never written into backups, so a crafted backup cannot
     * pre-approve its own poster host. Stored comma-joined; hostnames
     * contain no commas.
     */
    fun loadApprovedPosterHosts(): Set<String> = runCatching {
        // One-time move out of the backup-eligible settings store
        // (#335): a value still sitting there (written by an older
        // version, or restored by Auto Backup) is adopted once and
        // removed, so approvals stop travelling between devices.
        if (prefs.contains(KEY_APPROVED_POSTER_HOSTS)) {
            // Adopt ONLY on the genuine one-time move (hunt9 M4): no
            // migration marker and no device-local value yet. A legacy
            // value reappearing later (Auto Backup / transfer restore)
            // is dropped, never copied over this device's approvals.
            val alreadyMigrated =
                deviceLocalPrefs.contains(KEY_POSTER_HOSTS_MIGRATED) ||
                    deviceLocalPrefs.contains(KEY_APPROVED_POSTER_HOSTS)
            val legacy = prefs.safeGetString(KEY_APPROVED_POSTER_HOSTS, null)
            val editor = deviceLocalPrefs.edit()
                .putBoolean(KEY_POSTER_HOSTS_MIGRATED, true)
            if (!alreadyMigrated && !legacy.isNullOrBlank()) {
                editor.putString(KEY_APPROVED_POSTER_HOSTS, legacy)
            }
            editor.commit()
            prefs.edit().remove(KEY_APPROVED_POSTER_HOSTS).commit()
        }
        deviceLocalPrefs.getString(KEY_APPROVED_POSTER_HOSTS, null)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()
    }.getOrDefault(emptySet())

    fun saveApprovedPosterHosts(hosts: Set<String>) {
        deviceLocalPrefs.edit()
            .putString(KEY_APPROVED_POSTER_HOSTS, hosts.sorted().joinToString(","))
            .putBoolean(KEY_POSTER_HOSTS_MIGRATED, true)
            .commit()
    }

    /** Custom theme accent, stored as ARGB. Defaults to the blue primary. */
    fun loadCustomAccent(): Int =
        opaqueArgb(prefs.safeGetInt(KEY_CUSTOM_ACCENT, 0xFF3B82F6.toInt()))

    fun saveCustomAccent(argb: Int) {
        prefs.edit().putInt(KEY_CUSTOM_ACCENT, argb).apply()
    }

    /** Custom gradient stops, stored as ARGB. */
    fun loadCustomBackgroundStart(): Int =
        opaqueArgb(prefs.safeGetInt(KEY_CUSTOM_BG_START, 0xFF1D4ED8.toInt()))
    fun loadCustomBackgroundEnd(): Int =
        opaqueArgb(prefs.safeGetInt(KEY_CUSTOM_BG_END, 0xFF7C2A64.toInt()))

    /** Alpha-0 stored colours are invisible; clamp opaque (hunt10 L9). */
    private fun opaqueArgb(argb: Int): Int =
        if (argb ushr 24 == 0) argb or 0xFF000000.toInt() else argb

    fun saveCustomBackground(start: Int, end: Int) {
        prefs.edit()
            .putInt(KEY_CUSTOM_BG_START, start)
            .putInt(KEY_CUSTOM_BG_END, end)
            .apply()
    }

    /** Custom theme background: true = gradient, false = solid. */
    fun loadCustomGradient(): Boolean = prefs.safeGetBoolean(KEY_CUSTOM_GRADIENT, false)

    fun saveCustomGradient(gradient: Boolean) {
        prefs.edit().putBoolean(KEY_CUSTOM_GRADIENT, gradient).apply()
    }

    /** Custom theme surface treatment: translucent glass cards. */
    fun loadCustomGlass(): Boolean = prefs.safeGetBoolean(KEY_CUSTOM_GLASS, false)

    fun saveCustomGlass(glass: Boolean) {
        prefs.edit().putBoolean(KEY_CUSTOM_GLASS, glass).apply()
    }

    /** Custom theme surface treatment: Neo-Brutalist high contrast. */
    fun loadCustomHighContrast(): Boolean = prefs.safeGetBoolean(KEY_CUSTOM_HIGH_CONTRAST, false)

    fun saveCustomHighContrast(value: Boolean) {
        prefs.edit().putBoolean(KEY_CUSTOM_HIGH_CONTRAST, value).apply()
    }

    /** Per-token colour overrides, background image path, and image tuning. */
    fun loadCustomExtras(): CustomThemeExtras =
        CustomThemeExtras.fromJson(prefs.safeGetString(KEY_CUSTOM_EXTRAS, null))

    fun saveCustomExtras(extras: CustomThemeExtras) {
        prefs.edit().putString(KEY_CUSTOM_EXTRAS, extras.toJson()).apply()
    }

    /** Durable extras save; backdrop file deletion waits for this. */
    fun saveCustomExtrasCommit(extras: CustomThemeExtras): Boolean =
        prefs.edit().putString(KEY_CUSTOM_EXTRAS, extras.toJson()).commit()

    /** Glass/high-contrast mutual exclusion in ONE snapshot. */
    fun saveCustomGlassContrast(glass: Boolean, highContrast: Boolean) {
        prefs.edit()
            .putBoolean(KEY_CUSTOM_GLASS, glass)
            .putBoolean(KEY_CUSTOM_HIGH_CONTRAST, highContrast)
            .apply()
    }

    /**
     * Whole theme preset in ONE editor commit (hunt10 H5): a kill
     * mid-apply can no longer leave half the sender's theme durable.
     */
    fun saveThemePresetAtomic(
        preset: ThemePreset,
        extras: CustomThemeExtras,
    ): Boolean {
        val editor = prefs.edit()
            .putString(KEY_THEME_MODE, preset.mode.name)
            .putString(KEY_THEME_STYLE, preset.style.name)
            .putString(KEY_NEO_TONE, preset.neoTone)
            .putString(KEY_METRO_ACCENT, preset.metroAccent)
            .putString(KEY_CYBER_ACCENT, preset.cyberAccent)
            .putInt(KEY_CUSTOM_ACCENT, preset.accent.toInt())
            .putInt(KEY_CUSTOM_BG_START, preset.backgroundStart.toInt())
            .putInt(KEY_CUSTOM_BG_END, preset.backgroundEnd.toInt())
            .putBoolean(KEY_CUSTOM_GRADIENT, preset.gradient)
            .putBoolean(KEY_CUSTOM_GLASS, preset.glass)
            .putBoolean(KEY_CUSTOM_HIGH_CONTRAST, preset.highContrast)
            .putBoolean(KEY_REDUCE_TRANSPARENCY, preset.reduceTransparency)
            .putString(KEY_CUSTOM_EXTRAS, extras.toJson())
        preset.posterAccent?.let { editor.putBoolean(KEY_POSTER_ACCENT, it) }
        preset.animatedPoster?.let { editor.putBoolean(KEY_ANIMATED_POSTER, it) }
        preset.dataSaver?.let { editor.putBoolean(KEY_DATA_SAVER, it) }
        preset.uiScalePercent?.let {
            editor.putInt(KEY_UI_SCALE_PERCENT, it.coerceIn(85, 125))
        }
        preset.reduceMotion?.let { editor.putBoolean(KEY_REDUCE_MOTION, it) }
        return editor.commit()
    }

    /** Immersive mode: hide the system status bar while Seriee is open (on by default). */
    fun loadHideStatusBar(): Boolean = prefs.safeGetBoolean(KEY_HIDE_STATUS_BAR, true)

    fun saveHideStatusBar(value: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_STATUS_BAR, value).apply()
    }

    /**
     * Automation rules (#426): master switch + per-rule toggles, plus the
     * acted records that keep rules from redoing manually undone changes
     * across cold starts. Off by default.
     */
    fun loadAutomationConfig(): AutomationConfig = AutomationConfig(
        masterEnabled = prefs.safeGetBoolean(KEY_AUTOMATION_MASTER, false),
        enabledRules = AutomationConfig.decodeRules(
            prefs.safeGetString(KEY_AUTOMATION_RULES, null)
        ),
        acted = AutomationConfig.decodeActed(
            prefs.safeGetString(KEY_AUTOMATION_ACTED, null)
        ),
    )

    fun saveAutomationConfig(
        config: AutomationConfig,
        mergeActed: Boolean = false,
    ): Boolean {
        // Hunt9 #14: a widget automation pass saves acted records
        // behind the ViewModel's cached config; the next in-app save
        // overwrote them. Run saves merge acted records with disk
        // (newest per rule+item wins) under a lock. Toggle/restore
        // saves replace, so explicit clearing still works.
        synchronized(AUTOMATION_CONFIG_LOCK) {
            val effective = if (mergeActed) {
                val disk = loadAutomationConfig()
                val merged = (disk.acted + config.acted)
                    .groupBy { it.rule to it.itemId }
                    .values.map { records ->
                        records.maxByOrNull { it.actedAtMillis }!!
                    }.toSet()
                config.copy(
                    masterEnabled = disk.masterEnabled,
                    enabledRules = disk.enabledRules,
                    acted = merged,
                )
            } else config
            // Commit, not apply (hunt5 D-L7), and report the result
            // instead of ignoring it (hunt9 #21).
            return prefs.edit()
                .putBoolean(KEY_AUTOMATION_MASTER, effective.masterEnabled)
                .putString(KEY_AUTOMATION_RULES, effective.encodeRules())
                .putString(KEY_AUTOMATION_ACTED, effective.encodeActed())
                .commit()
        }
    }

    fun loadAutomationLog(): List<AutomationLogEntry> =
        AutomationLogEntry.decodeAll(prefs.safeGetString(KEY_AUTOMATION_LOG, null))

    fun saveAutomationLog(entries: List<AutomationLogEntry>) {
        prefs.edit()
            .putString(KEY_AUTOMATION_LOG, AutomationLogEntry.encodeAll(entries))
            .apply()
    }

    /**
     * Liquid Glass lens self-test verdict: -1 = never tested, 0 = the GPU
     * returned a black backdrop (lens broken on this device), 1 = passed.
     * Stored together with a key naming the app versionCode AND the OS
     * build fingerprint that produced it, so an app update or a ROM/driver
     * update (which changes the fingerprint) re-runs the test instead of
     * trusting a stale verdict.
     */
    fun loadLensProbeVerdict(): Int = prefs.safeGetInt(KEY_LENS_PROBE_VERDICT, -1)

    fun loadLensProbeKey(): String = prefs.safeGetString(KEY_LENS_PROBE_KEY, "") ?: ""

    fun saveLensProbe(verdict: Int, key: String) {
        prefs.edit()
            .putInt(KEY_LENS_PROBE_VERDICT, verdict)
            .putString(KEY_LENS_PROBE_KEY, key)
            .apply()
    }

    /**
     * Whether the POST_NOTIFICATIONS runtime permission has already been
     * requested once. Persisted (not just per-task state) so a denial is
     * never re-asked on the next cold start — the standing rule is to ask
     * only once, inside the app.
     */
    fun loadNotificationPermissionAsked(): Boolean =
        prefs.safeGetBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, false)

    fun saveNotificationPermissionAsked() {
        prefs.edit().putBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, true).apply()
    }

    /**
     * Gentle continue-watching reminder (issue #432): global switch and
     * stale threshold in days. On by default at 14 days; the per-title
     * opt-out is the existing notifications mute on the title itself.
     */
    fun loadStaleWatchingReminderEnabled(): Boolean =
        prefs.safeGetBoolean(KEY_STALE_REMINDER_ENABLED, true)

    fun saveStaleWatchingReminderEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_STALE_REMINDER_ENABLED, value).apply()
    }

    fun loadStaleWatchingReminderDays(): Int =
        prefs.safeGetInt(KEY_STALE_REMINDER_DAYS, 14).coerceIn(1, 90)

    fun saveStaleWatchingReminderDays(days: Int) {
        prefs.edit().putInt(KEY_STALE_REMINDER_DAYS, days.coerceIn(1, 90)).apply()
    }

    /**
     * Activity baselines already reminded about, per title id (issue
     * #432). Device-local: whether this phone already nudged about a
     * stale period must not travel through backup/transfer and suppress
     * (or duplicate) the reminder on another device. A corrupt value
     * degrades to "nothing sent yet" instead of crashing the receiver.
     */
    fun loadStaleWatchingReminderSent(): Map<String, Long> {
        val raw = deviceLocalPrefs.safeGetString(KEY_STALE_REMINDER_SENT, null)
            ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext() && size < 1000) {
                    val id = keys.next()
                    val activityAt = json.optLong(id, 0L)
                    if (id.isNotBlank() && activityAt > 0L) put(id, activityAt)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveStaleWatchingReminderSent(sent: Map<String, Long>) {
        // Hunt9 #11: two alarms firing concurrently read-modify-wrote
        // the whole map and one marker was lost. Merge under a lock,
        // keeping the newest marker per title (markers only move
        // forward for a stale period).
        synchronized(STALE_SENT_LOCK) {
        val merged = loadStaleWatchingReminderSent().toMutableMap()
        sent.forEach { (id, activityAt) ->
            if (id.isNotBlank() && activityAt > 0L) {
                merged[id] = maxOf(merged[id] ?: 0L, activityAt)
            }
        }
        val json = JSONObject()
        // Cap growth from markers of long-deleted titles (merge
        // semantics above mean pruning cannot remove them).
        merged.entries.sortedByDescending { it.value }.take(1000)
            .forEach { (id, activityAt) ->
                if (id.isNotBlank() && activityAt > 0L) json.put(id, activityAt)
            }
        // Commit: the marker is what stops a second reminder for the
        // same stale period, so it must survive an immediate swipe-kill.
        deviceLocalPrefs.edit()
            .putString(KEY_STALE_REMINDER_SENT, json.toString())
            .commit()
        }
    }

    /**
     * Watch Recommended swipe feedback (issue #600): skipped candidate
     * keys plus the tag/type counts the scoring learns from. Device-
     * local like the stale-reminder sent markers: taste learned from
     * swipes on this phone must not travel through backup/transfer and
     * silently hide suggestions on another device. A corrupt value
     * degrades to "no feedback yet" instead of crashing Discover.
     */
    fun loadRecommendationFeedback(): RecommendationFeedback {
        val raw = deviceLocalPrefs.safeGetString(KEY_RECOMMENDATION_FEEDBACK, null)
            ?: return RecommendationFeedback()
        return runCatching {
            val json = JSONObject(raw)
            fun counts(name: String): Map<String, Int> {
                val obj = json.optJSONObject(name) ?: return emptyMap()
                // Load caps (hunt10 M13): crafted files cannot load
                // unbounded keys/counts into memory.
                return buildMap {
                    val keys = obj.keys()
                    var taken = 0
                    while (keys.hasNext() && taken < MAX_FEEDBACK_SIGNALS) {
                        val key = keys.next()
                        val value = obj.optInt(key, 0)
                        if (key.isNotBlank() && value > 0) {
                            put(key, value.coerceAtMost(10_000))
                            taken++
                        }
                    }
                }
            }
            val skipped = json.optJSONArray("skipped")
            RecommendationFeedback(
                // Insertion-ordered, newest last; cap keeps newest.
                skippedKeys = buildSet {
                    if (skipped != null) {
                        val all = (0 until skipped.length()).mapNotNull {
                            skipped.optString(it).takeIf { k -> k.isNotBlank() }
                        }
                        addAll(all.takeLast(MAX_SKIPPED_KEYS))
                    }
                },
                skippedTagCounts = counts("skippedTags"),
                skippedTypeCounts = counts("skippedTypes"),
                addedTagCounts = counts("addedTags"),
                addedTypeCounts = counts("addedTypes"),
            )
        }.getOrDefault(RecommendationFeedback())
    }

    fun saveRecommendationFeedback(feedback: RecommendationFeedback) {
        fun countsJson(counts: Map<String, Int>): JSONObject {
            val obj = JSONObject()
            // Cap the learned maps so years of swipes cannot grow the
            // prefs file without bound; the strongest signals survive.
            counts.entries
                .filter { it.key.isNotBlank() && it.value > 0 }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { it.key })
                .take(MAX_FEEDBACK_SIGNALS)
                .forEach { obj.put(it.key, it.value) }
            return obj
        }
        val json = JSONObject()
            .put(
                "skipped",
                org.json.JSONArray(
                    // Recency eviction, not alphabetical (hunt10 M13):
                    // skippedKeys is insertion-ordered.
                    feedback.skippedKeys.filter { it.isNotBlank() }
                        .takeLast(MAX_SKIPPED_KEYS)
                )
            )
            .put("skippedTags", countsJson(feedback.skippedTagCounts))
            .put("skippedTypes", countsJson(feedback.skippedTypeCounts))
            .put("addedTags", countsJson(feedback.addedTagCounts))
            .put("addedTypes", countsJson(feedback.addedTypeCounts))
        deviceLocalPrefs.edit()
            .putString(KEY_RECOMMENDATION_FEEDBACK, json.toString())
            .apply()
    }

    /**
     * Unfinished-card snooze/dismiss per title (issue #600), device-
     * local for the same reason as the stale-reminder sent markers.
     * Values are "snoozedUntil|dismissedForActivityAt".
     */
    fun loadUnfinishedDismissals(): Map<String, UnfinishedDismissal> {
        val raw = deviceLocalPrefs.safeGetString(KEY_UNFINISHED_DISMISSALS, null)
            ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext() && size < MAX_DISMISSALS) {
                    val id = keys.next()
                    val parts = json.optString(id).split('|')
                    val snoozed = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                    val dismissed = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                    if (id.isNotBlank() && (snoozed > 0L || dismissed > 0L)) {
                        put(id, UnfinishedDismissal(snoozed, dismissed))
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveUnfinishedDismissals(dismissals: Map<String, UnfinishedDismissal>) {
        val json = JSONObject()
        dismissals.entries
            .sortedByDescending {
                maxOf(it.value.snoozedUntil, it.value.dismissedForActivityAt)
            }
            .take(MAX_DISMISSALS)
            .forEach { (id, dismissal) ->
            if (id.isNotBlank() &&
                (dismissal.snoozedUntil > 0L || dismissal.dismissedForActivityAt > 0L)
            ) {
                json.put(
                    id,
                    "${dismissal.snoozedUntil}|${dismissal.dismissedForActivityAt}"
                )
            }
        }
        deviceLocalPrefs.edit()
            .putString(KEY_UNFINISHED_DISMISSALS, json.toString())
            .apply()
    }

    /** Full immersive: also hide the system navigation bar (off by default). */
    fun loadHideNavigationBar(): Boolean = prefs.safeGetBoolean(KEY_HIDE_NAV_BAR, false)

    fun saveHideNavigationBar(value: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_NAV_BAR, value).apply()
    }

    /** Keep the screen awake while Seriee is open (off by default). */
    fun loadKeepScreenOn(): Boolean = prefs.safeGetBoolean(KEY_KEEP_SCREEN_ON, false)

    fun saveKeepScreenOn(value: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()
    }

    /** Accessibility: collapse translucent glass surfaces to opaque ones. */
    fun loadReduceTransparency(): Boolean = prefs.safeGetBoolean(KEY_REDUCE_TRANSPARENCY, false)

    fun saveReduceTransparency(value: Boolean) {
        prefs.edit().putBoolean(KEY_REDUCE_TRANSPARENCY, value).apply()
    }

    /** Smart theme: switch the dark Classic style to AMOLED while battery saver runs. */
    fun loadBatterySaverAmoled(): Boolean = prefs.safeGetBoolean(KEY_BATTERY_AMOLED, false)

    fun saveBatterySaverAmoled(value: Boolean) {
        prefs.edit().putBoolean(KEY_BATTERY_AMOLED, value).apply()
    }

    /**
     * Biometric app lock: require fingerprint / face / device PIN when
     * Seriee opens. The flag is device-local (#337): it used to live in
     * the backup-eligible settings store, so a fresh device could
     * inherit "lock on" with nothing enrolled and fail open. A value
     * still in settings (older version, or Auto Backup restore) is
     * adopted once and removed; a wrong-typed value degrades to off.
     */
    fun loadAppLock(): Boolean {
        if (prefs.contains(KEY_APP_LOCK)) {
            // One-time adoption only (hunt9 M4): a restored legacy
            // value must never switch this device's lock off (or on).
            val alreadyMigrated =
                deviceLocalPrefs.contains(KEY_APP_LOCK_MIGRATED) ||
                    deviceLocalPrefs.contains(KEY_APP_LOCK)
            val legacy = prefs.safeGetBoolean(KEY_APP_LOCK, false)
            val editor = deviceLocalPrefs.edit()
                .putBoolean(KEY_APP_LOCK_MIGRATED, true)
            if (!alreadyMigrated) editor.putBoolean(KEY_APP_LOCK, legacy)
            editor.commit()
            prefs.edit().remove(KEY_APP_LOCK).commit()
            if (!alreadyMigrated) return legacy
        }
        return deviceLocalPrefs.safeGetBoolean(KEY_APP_LOCK, false)
    }

    /**
     * Unguessable per-install token embedded in widget PendingIntents
     * (#336). MainActivity only honours `seriee://item/...` deep links
     * and `widget_dest` extras carrying it, so another app cannot
     * spoof widget navigation into the exported activity. Generated
     * lazily on first widget render; stored device-locally.
     */
    fun widgetLaunchToken(): String = synchronized(widgetTokenLock) {
        deviceLocalPrefs.safeGetString(KEY_WIDGET_LAUNCH_TOKEN, null)
            ?.takeIf { it.isNotBlank() }?.let { return@synchronized it }
        val token = java.util.UUID.randomUUID().toString()
        // Commit result honoured: on failure re-read (another process
        // may have won) instead of handing out an unstored token.
        if (!deviceLocalPrefs.edit().putString(KEY_WIDGET_LAUNCH_TOKEN, token).commit()) {
            deviceLocalPrefs.safeGetString(KEY_WIDGET_LAUNCH_TOKEN, null)
                ?.takeIf { it.isNotBlank() }?.let { return@synchronized it }
        }
        token
    }

    /** True when [token] matches the stored widget launch token (never generates one). */
    fun isWidgetLaunchToken(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val stored = deviceLocalPrefs.safeGetString(KEY_WIDGET_LAUNCH_TOKEN, null)
        return !stored.isNullOrBlank() && stored == token
    }

    fun loadAppLockTimeout(): AppLockTimeout =
        AppLockTimeout.fromName(prefs.safeGetString(KEY_APP_LOCK_TIMEOUT, ""))

    fun saveAppLockTimeout(timeout: AppLockTimeout) {
        prefs.edit().putString(KEY_APP_LOCK_TIMEOUT, timeout.name).apply()
    }

    fun saveAppLock(value: Boolean) {
        // Commit, not apply: the lock flag must survive an immediate
        // swipe-kill, and any stale settings copy is dropped so the
        // device-local value stays authoritative.
        deviceLocalPrefs.edit().putBoolean(KEY_APP_LOCK, value)
            .putBoolean(KEY_APP_LOCK_MIGRATED, true).commit()
        if (prefs.contains(KEY_APP_LOCK)) prefs.edit().remove(KEY_APP_LOCK).commit()
    }

    /** Progress screen lock: while on, the +/− episode steppers are disabled. */
    fun loadProgressLocked(): Boolean = prefs.safeGetBoolean(KEY_PROGRESS_LOCKED, false)

    fun saveProgressLocked(value: Boolean) {
        prefs.edit().putBoolean(KEY_PROGRESS_LOCKED, value).apply()
    }

    /** Smart Continue Watching order on Progress (issue #394). Opt-in. */
    fun loadSmartOrder(): Boolean = prefs.safeGetBoolean(KEY_SMART_ORDER, false)

    fun saveSmartOrder(value: Boolean) {
        prefs.edit().putBoolean(KEY_SMART_ORDER, value).apply()
    }

    /** Experimental: request 120 Hz refresh rate when the display supports it. */
    fun loadExperimental120Hz(): Boolean = prefs.safeGetBoolean(KEY_EXPERIMENTAL_120HZ, true)

    fun saveExperimental120Hz(value: Boolean) {
        prefs.edit().putBoolean(KEY_EXPERIMENTAL_120HZ, value).apply()
    }

    /**
     * Marathon focus mode plan (issue #431): a device-local preference,
     * deliberately not part of library data or backups.
     */
    fun loadMarathonPlan(): MarathonPlan? =
        MarathonPlan.decode(prefs.safeGetString(KEY_MARATHON_PLAN, null))

    fun saveMarathonPlan(plan: MarathonPlan?) {
        val editor = prefs.edit()
        if (plan == null) editor.remove(KEY_MARATHON_PLAN)
        else editor.putString(KEY_MARATHON_PLAN, plan.encode())
        editor.apply()
    }

    fun loadGridView(): Boolean = prefs.safeGetBoolean(KEY_GRID, true)

    fun saveGridView(grid: Boolean) {
        prefs.edit().putBoolean(KEY_GRID, grid).apply()
    }

    /**
     * Library view mode (#532). Stored by enum name; until the user
     * picks a mode the legacy grid/list boolean decides (see
     * [LibraryViewMode.resolve]). Saving also mirrors the legacy
     * boolean so a downgrade keeps a sensible grid/list choice.
     */
    fun loadLibraryViewMode(): LibraryViewMode =
        LibraryViewMode.resolve(prefs.safeGetString(KEY_LIBRARY_VIEW_MODE, null), loadGridView())

    fun saveLibraryViewMode(mode: LibraryViewMode) {
        prefs.edit()
            .putString(KEY_LIBRARY_VIEW_MODE, mode.name)
            .putBoolean(KEY_GRID, mode.isGrid)
            .apply()
    }

    /** Franchise/collection grouping in Library (issue #430); off by default. */
    fun loadCollectionView(): Boolean = prefs.safeGetBoolean(KEY_COLLECTION_VIEW, false)

    fun saveCollectionView(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_COLLECTION_VIEW, enabled).apply()
    }

    fun loadLanguage(): AppLanguage =
        AppLanguage.fromTag(prefs.safeGetString(KEY_LANG, ""))

    fun saveLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANG, language.tag).apply()
    }

    /** Global poster language preference (issue #439); Original = source default. */
    fun loadPosterLanguage(): PosterLanguage =
        PosterLanguage.fromName(prefs.safeGetString(KEY_POSTER_LANGUAGE, ""))

    fun savePosterLanguage(language: PosterLanguage) {
        prefs.edit().putString(KEY_POSTER_LANGUAGE, language.name).apply()
    }

    /**
     * Display size as a percentage (85–125, default 100), applied to the
     * whole interface through the composition's density. The first
     * display-size build stored one of four step tags instead; those are
     * migrated to their percentages on first read.
     */
    fun loadUiScalePercent(): Int {
        if (prefs.contains(KEY_UI_SCALE_PERCENT)) {
            return prefs.safeGetInt(KEY_UI_SCALE_PERCENT, 100).coerceIn(85, 125)
        }
        return when (prefs.safeGetString(KEY_UI_SIZE, "")) {
            "small" -> 90
            "large" -> 110
            "xlarge" -> 120
            else -> 100
        }
    }

    fun saveUiScalePercent(percent: Int) {
        prefs.edit().putInt(KEY_UI_SCALE_PERCENT, percent.coerceIn(85, 125)).apply()
    }

    fun loadStartTab(): StartTab = StartTab.fromName(prefs.safeGetString(KEY_START_TAB, ""))

    fun saveStartTab(tab: StartTab) {
        prefs.edit().putString(KEY_START_TAB, tab.name).apply()
    }

    fun loadFabStyle(): FabStyle = FabStyle.fromName(prefs.safeGetString(KEY_FAB_STYLE, ""))

    fun saveFabStyle(style: FabStyle) {
        prefs.edit().putString(KEY_FAB_STYLE, style.name).apply()
    }

    /**
     * Last tab the user actually visited; the StartTab.LastUsed target.
     * Stored under a v2 key since issue #601 (four pager pages): the old
     * key's indices (3 = Calendar, 4 = Discover) would be misread under
     * the new mapping, so LastUsed simply starts from Progress once
     * after upgrading instead of landing on the wrong tab.
     */
    fun loadLastTab(): Int = prefs.safeGetInt(KEY_LAST_TAB_V2, 0).coerceIn(0, 3)

    fun saveLastTab(index: Int) {
        prefs.edit().putInt(KEY_LAST_TAB_V2, index.coerceIn(0, 3)).apply()
    }

    fun loadHapticsEnabled(): Boolean = prefs.safeGetBoolean(KEY_HAPTICS_ENABLED, true)

    fun saveHapticsEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, value).apply()
    }

    fun loadReduceMotion(): Boolean = prefs.safeGetBoolean(KEY_REDUCE_MOTION, false)

    fun saveReduceMotion(value: Boolean) {
        prefs.edit().putBoolean(KEY_REDUCE_MOTION, value).apply()
    }

    /** Poster-following accent (#458), opt-in, off by default. */
    fun loadPosterAccent(): Boolean = prefs.safeGetBoolean(KEY_POSTER_ACCENT, false)

    fun savePosterAccent(value: Boolean) {
        prefs.edit().putBoolean(KEY_POSTER_ACCENT, value).apply()
    }

    /** Subtle ken-burns/parallax motion on the detail poster (#451). */
    /**
     * The poster-accent colour of the currently open detail (ARGB), or
     * null. Persisted only so home-screen widgets (separate process
     * entry points) can mirror the accent the app is showing; cleared
     * whenever the detail closes or the toggle goes off.
     */
    fun loadPosterAccentColor(): Int? =
        if (prefs.contains(KEY_POSTER_ACCENT_COLOR)) {
            prefs.safeGetInt(KEY_POSTER_ACCENT_COLOR, 0)
        } else {
            null
        }

    fun savePosterAccentColor(argb: Int?) {
        val editor = prefs.edit()
        if (argb == null) editor.remove(KEY_POSTER_ACCENT_COLOR)
        else editor.putInt(KEY_POSTER_ACCENT_COLOR, argb)
        editor.apply()
    }

    fun loadAnimatedPoster(): Boolean = prefs.safeGetBoolean(KEY_ANIMATED_POSTER, true)

    fun saveAnimatedPoster(value: Boolean) {
        prefs.edit().putBoolean(KEY_ANIMATED_POSTER, value).apply()
    }

    /** Hide the bottom tab bar while scrolling; it returns after 2s idle. */
    /** Settings as a theme-shaped tile grid (default) or the classic list. */
    fun loadSettingsTilesEnabled(): Boolean =
        prefs.safeGetBoolean(KEY_SETTINGS_TILES, true)

    fun saveSettingsTilesEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_SETTINGS_TILES, value).apply()
    }

    fun loadHideTabsWhileScrolling(): Boolean =
        prefs.safeGetBoolean(KEY_HIDE_TABS_WHILE_SCROLLING, true)

    fun saveHideTabsWhileScrolling(value: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_TABS_WHILE_SCROLLING, value).apply()
    }

    /** Data saver (#18): low-res posters, Wi-Fi-only background refresh. */
    /** Chart grid columns (2 or 3); a corrupt stored value falls back to 3. */
    fun loadChartGridColumns(): Int = chartGridColumns(prefs.safeGetInt(KEY_CHART_GRID_COLUMNS, 3))

    fun saveChartGridColumns(value: Int) {
        prefs.edit().putInt(KEY_CHART_GRID_COLUMNS, chartGridColumns(value)).apply()
    }

    fun loadDataSaver(): Boolean = prefs.safeGetBoolean(KEY_DATA_SAVER, false)

    fun saveDataSaver(value: Boolean) {
        prefs.edit().putBoolean(KEY_DATA_SAVER, value).apply()
    }

    /** Periodic Coming Soon schedule re-check (opt-in, off by default). */
    fun loadComingSoonPeriodicCheck(): Boolean =
        prefs.safeGetBoolean(KEY_COMING_SOON_PERIODIC, false)

    fun saveComingSoonPeriodicCheck(value: Boolean) {
        prefs.edit().putBoolean(KEY_COMING_SOON_PERIODIC, value).apply()
    }

    // F2: automatic daily backup to a user-picked folder (SAF tree URI).
    fun loadAutoBackupEnabled(): Boolean = prefs.safeGetBoolean(KEY_AUTO_BACKUP_ENABLED, false)

    fun loadAutoBackupInterval(): AutoBackupInterval =
        AutoBackupInterval.fromName(prefs.safeGetString(KEY_AUTO_BACKUP_INTERVAL, ""))

    fun saveAutoBackupInterval(interval: AutoBackupInterval) {
        prefs.edit().putString(KEY_AUTO_BACKUP_INTERVAL, interval.name).apply()
    }
    fun saveAutoBackupEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_BACKUP_ENABLED, value).apply()
    }

    // Episode folder scan (issue #408): the picked SAF tree URI is only
    // meaningful on this device, so it lives in the device-local file
    // that Auto Backup / device transfer exclude.
    fun loadEpisodeScanFolderUri(): String =
        deviceLocalPrefs.safeGetString(KEY_EPISODE_SCAN_URI, "") ?: ""

    fun saveEpisodeScanFolderUri(uri: String) {
        deviceLocalPrefs.edit().putString(KEY_EPISODE_SCAN_URI, uri).apply()
    }

    fun loadAutoBackupFolderUri(): String = prefs.safeGetString(KEY_AUTO_BACKUP_URI, "") ?: ""
    fun saveAutoBackupFolderUri(uri: String) {
        prefs.edit().putString(KEY_AUTO_BACKUP_URI, uri).apply()
    }

    fun loadLastAutoBackupAt(): Long = prefs.safeGetLong(KEY_LAST_AUTO_BACKUP_AT, 0L)
    fun saveLastAutoBackupAt(value: Long) {
        prefs.edit().putLong(KEY_LAST_AUTO_BACKUP_AT, value).apply()
    }

    /** Consecutive auto-backup failures; reset on success or a new folder. */
    fun loadAutoBackupFailureCount(): Int =
        prefs.safeGetInt(KEY_AUTO_BACKUP_FAILURES, 0).coerceAtLeast(0)

    fun saveAutoBackupFailureCount(value: Int) {
        prefs.edit().putInt(KEY_AUTO_BACKUP_FAILURES, value.coerceAtLeast(0)).apply()
    }

    // F3: AniList OAuth access token (stored with the other API secrets).
    fun loadAniListToken(): String = secretPrefs.safeGetString(KEY_ANILIST_TOKEN, "") ?: ""
    fun saveAniListToken(token: String) {
        secretPrefs.edit().putString(KEY_ANILIST_TOKEN, token.trim()).commit()
    }

    /**
     * Password for encrypted automatic backups (issue #405), or "" when
     * auto-backups are written plain. Unlike a manual export password —
     * which is never stored — unattended auto-backup runs need this on
     * device, so it lives in the SecretStore with the API keys:
     * Keystore-encrypted at rest and excluded from Android Auto Backup
     * and device transfer. It is never written into a backup file.
     */
    fun loadAutoBackupPassword(): String =
        secretPrefs.safeGetString(KEY_AUTO_BACKUP_PASSWORD, "") ?: ""

    /**
     * True when an auto-backup password is stored but currently
     * unreadable (Keystore invalid / decrypt failure). Callers must
     * fail closed (issue #461): [loadAutoBackupPassword] reads "" in
     * that state, which must never be mistaken for "encryption off".
     */
    fun autoBackupPasswordUnreadable(): Boolean =
        SecretStore.hasUnreadableEntry(secretPrefs, KEY_AUTO_BACKUP_PASSWORD)

    fun saveAutoBackupPassword(password: String) {
        if (password.isEmpty()) {
            secretPrefs.edit().remove(KEY_AUTO_BACKUP_PASSWORD).commit()
        } else {
            secretPrefs.edit().putString(KEY_AUTO_BACKUP_PASSWORD, password).commit()
        }
    }

    fun loadTmdbKey(): String = secretPrefs.safeGetString(KEY_TMDB, "") ?: ""
    fun saveTmdbKey(key: String) {
        secretPrefs.edit().putString(KEY_TMDB, key.trim()).commit()
    }

    fun loadOmdbKey(): String = secretPrefs.safeGetString(KEY_OMDB, "") ?: ""
    fun saveOmdbKey(key: String) {
        secretPrefs.edit().putString(KEY_OMDB, key.trim()).commit()
    }

    // Trakt/Simkl import credentials (user-supplied, issue #402). Stored
    // with the other API secrets: encrypted at rest, excluded from
    // backups, never hardcoded in the app.
    fun loadTraktClientId(): String = secretPrefs.safeGetString(KEY_TRAKT_CLIENT_ID, "") ?: ""
    fun saveTraktClientId(key: String) {
        secretPrefs.edit().putString(KEY_TRAKT_CLIENT_ID, key.trim()).commit()
    }

    fun loadSimklClientId(): String = secretPrefs.safeGetString(KEY_SIMKL_CLIENT_ID, "") ?: ""
    fun saveSimklClientId(key: String) {
        secretPrefs.edit().putString(KEY_SIMKL_CLIENT_ID, key.trim()).commit()
    }

    fun loadSimklToken(): String = secretPrefs.safeGetString(KEY_SIMKL_TOKEN, "") ?: ""
    fun saveSimklToken(token: String) {
        secretPrefs.edit().putString(KEY_SIMKL_TOKEN, token.trim()).commit()
    }

    // AI assistant (issue #611, hunt9 H1/M2/M12): keys are secrets
    // partitioned PER PROVIDER (a Gemini key is never sent to OpenAI
    // or a custom host); config/audit/memory/scheduled live in the
    // device-local prefs file that Auto Backup and device transfer
    // exclude, because audit snapshots are full library items. Older
    // values in the backup-eligible settings store are migrated once
    // and removed there.
    private fun aiKeyName(provider: AiProvider): String =
        KEY_AI_API_KEY + "_" + provider.name.lowercase()

    fun loadAiApiKey(provider: AiProvider): String {
        val own = secretPrefs.safeGetString(aiKeyName(provider), null)
        if (own != null) return own
        // One-time legacy migration: the old single global key is
        // assigned to the provider that was configured when it was
        // saved (the only owner we can know), then removed so it can
        // never be sent anywhere else.
        val legacy = secretPrefs.safeGetString(KEY_AI_API_KEY, null)
        if (!legacy.isNullOrBlank()) {
            val configured = loadAiConfig().provider
            val editor = secretPrefs.edit()
            if (secretPrefs.safeGetString(aiKeyName(configured), null) == null) {
                editor.putString(aiKeyName(configured), legacy)
            }
            editor.remove(KEY_AI_API_KEY)
            editor.commit()
            return if (provider == configured) legacy else ""
        }
        return ""
    }

    fun saveAiApiKey(provider: AiProvider, key: String) {
        if (key.isBlank()) {
            secretPrefs.edit().remove(aiKeyName(provider)).commit()
        } else {
            secretPrefs.edit().putString(aiKeyName(provider), key.trim()).commit()
        }
    }

    /** Device-local read with one-time migration out of settings. */
    private fun aiLocalString(key: String): String {
        val local = deviceLocalPrefs.safeGetString(key, null)
        if (local != null) return local
        val legacy = prefs.safeGetString(key, null)
        if (!legacy.isNullOrBlank()) {
            deviceLocalPrefs.edit().putString(key, legacy).commit()
            prefs.edit().remove(key).commit()
            return legacy
        }
        return ""
    }

    private fun saveAiLocalString(key: String, value: String) {
        deviceLocalPrefs.edit().putString(key, value).commit()
        // Never leave a backup-eligible copy behind.
        if (prefs.safeGetString(key, null) != null) {
            prefs.edit().remove(key).commit()
        }
    }

    fun loadAiConfig(): AiConfig {
        val raw = aiLocalString(KEY_AI_CONFIG)
        if (raw.isBlank()) return AiConfig()
        // Corrupt/partial config fails closed (hunt9 M2): no sharing,
        // no scopes, ReadOnly — never the most permissive defaults.
        val o = runCatching { JSONObject(raw) }.getOrNull()
            ?: return AiConfig(
                shareLibrary = false, allowAdd = false, allowEdit = false,
                allowTheme = false, allowAutomation = false,
                allowRemember = false, allowSchedule = false,
                safetyMode = AiSafetyMode.ReadOnly
            )
        val provider = AiProvider.fromName(o.optString("provider"))
        val models = mutableMapOf<String, String>()
        o.optJSONObject("modelsByProvider")?.let { map ->
            map.keys().forEach { name ->
                AiProvider.entries.firstOrNull { it.name == name }?.let {
                    models[name] = map.optString(name).take(200)
                }
            }
        }
        val acked = mutableSetOf<String>()
        o.optJSONArray("ackedProviders")?.let { arr ->
            for (i in 0 until arr.length()) {
                val name = arr.optString(i)
                if (AiProvider.entries.any { it.name == name }) acked += name
            }
        }
        // Legacy single ack belongs to the configured provider only.
        if (o.optBoolean("privacyAck", false)) acked += provider.name
        val model = o.optString("model").take(200)
        if (model.isNotBlank() && provider.name !in models) {
            models[provider.name] = model
        }
        return AiConfig(
            enabled = o.optBoolean("enabled", false),
            provider = provider,
            model = model,
            // A stored endpoint is Custom's alone; never carry it
            // into another provider (hunt9 H1).
            endpoint = if (provider == AiProvider.Custom) {
                o.optString("endpoint").take(500)
            } else {
                o.optString("customEndpoint").take(500)
            },
            shareLibrary = o.optBoolean("shareLibrary", false),
            allowAdd = o.optBoolean("allowAdd", false),
            allowEdit = o.optBoolean("allowEdit", false),
            allowDelete = o.optBoolean("allowDelete", false),
            allowTheme = o.optBoolean("allowTheme", false),
            allowAutomation = o.optBoolean("allowAutomation", false),
            allowRemember = o.optBoolean("allowRemember", false),
            allowSchedule = o.optBoolean("allowSchedule", false),
            privacyAck = provider.name in acked,
            safetyMode = AiSafetyMode.fromName(o.optString("safetyMode")),
            voiceReply = o.optBoolean("voiceReply", false),
            modelsByProvider = models,
            ackedProviders = acked
        )
    }

    fun saveAiConfig(config: AiConfig) {
        val models = config.modelsByProvider +
            (config.provider.name to config.model)
        val o = JSONObject().apply {
            put("enabled", config.enabled)
            put("provider", config.provider.name)
            put("model", config.model)
            put("endpoint", if (config.provider == AiProvider.Custom) {
                config.endpoint
            } else "")
            put("customEndpoint", config.endpoint)
            put("shareLibrary", config.shareLibrary)
            put("allowAdd", config.allowAdd)
            put("allowEdit", config.allowEdit)
            put("allowDelete", config.allowDelete)
            put("allowTheme", config.allowTheme)
            put("allowAutomation", config.allowAutomation)
            put("allowRemember", config.allowRemember)
            put("allowSchedule", config.allowSchedule)
            put("privacyAck", config.privacyAck)
            put("safetyMode", config.safetyMode.name)
            put("voiceReply", config.voiceReply)
            put("modelsByProvider", JSONObject().apply {
                models.forEach { (name, model) -> put(name, model) }
            })
            put("ackedProviders", JSONArray(config.ackedProviders.toList()))
        }
        saveAiLocalString(KEY_AI_CONFIG, o.toString())
    }

    /** Applied-plan audit history, newest first, capped, device-only. */
    fun loadAiAudit(): List<AiAuditEntry> {
        val raw = aiLocalString(KEY_AI_AUDIT)
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        fun itemsOf(o: JSONObject, key: String): List<MediaItem> {
            val a = o.optJSONArray(key) ?: return emptyList()
            return (0 until a.length()).mapNotNull { i ->
                a.optJSONObject(i)?.let { fromJsonOrNull(it) }
            }
        }
        fun boolMap(o: JSONObject, key: String): Map<String, Boolean> {
            val map = o.optJSONObject(key) ?: return emptyMap()
            return map.keys().asSequence()
                .filter { AutomationRule.fromName(it) != null }
                .associateWith { map.optBoolean(it, false) }
        }
        fun stringList(o: JSONObject, key: String): List<String> {
            val a = o.optJSONArray(key) ?: return emptyList()
            return (0 until a.length()).map { a.optString(it) }
                .filter { it.isNotBlank() }.distinct()
        }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").trim()
            if (id.isEmpty()) return@mapNotNull null
            val beforeArr = o.optJSONArray("before") ?: JSONArray()
            val before = (0 until beforeArr.length()).mapNotNull { j ->
                val entry = beforeArr.optJSONObject(j) ?: return@mapNotNull null
                val item = entry.optJSONObject("item")?.let { fromJsonOrNull(it) }
                    ?: return@mapNotNull null
                entry.optInt("index", 0) to item
            }
            AiAuditEntry(
                id = id,
                atMillis = o.optLong("atMillis"),
                summary = o.optString("summary"),
                addedIds = stringList(o, "addedIds"),
                before = before,
                after = itemsOf(o, "after"),
                themeBefore = o.optString("themeBefore"),
                themeAfter = o.optString("themeAfter"),
                automationMasterBefore = if (o.has("automationMasterBefore")) {
                    o.optBoolean("automationMasterBefore")
                } else null,
                automationMasterAfter = if (o.has("automationMasterAfter")) {
                    o.optBoolean("automationMasterAfter")
                } else null,
                automationBefore = boolMap(o, "automationBefore"),
                automationAfter = boolMap(o, "automationAfter"),
                memoryIds = stringList(o, "memoryIds"),
                scheduledIds = stringList(o, "scheduledIds"),
                undone = o.optBoolean("undone", false)
            )
        }.distinctBy { it.id }.take(MAX_AI_AUDIT_ENTRIES)
    }

    fun saveAiAudit(entries: List<AiAuditEntry>) {
        val arr = JSONArray()
        entries.distinctBy { it.id }.take(MAX_AI_AUDIT_ENTRIES).forEach { entry ->
            arr.put(JSONObject().apply {
                put("id", entry.id)
                put("atMillis", entry.atMillis)
                put("summary", entry.summary)
                put("addedIds", JSONArray(entry.addedIds))
                put("themeBefore", entry.themeBefore)
                put("themeAfter", entry.themeAfter)
                entry.automationMasterBefore?.let {
                    put("automationMasterBefore", it)
                }
                entry.automationMasterAfter?.let {
                    put("automationMasterAfter", it)
                }
                put("automationBefore", JSONObject().apply {
                    entry.automationBefore.forEach { (k, v) -> put(k, v) }
                })
                put("automationAfter", JSONObject().apply {
                    entry.automationAfter.forEach { (k, v) -> put(k, v) }
                })
                put("memoryIds", JSONArray(entry.memoryIds))
                put("scheduledIds", JSONArray(entry.scheduledIds))
                put("before", JSONArray().apply {
                    entry.before.forEach { (index, item) ->
                        put(JSONObject().apply {
                            put("index", index)
                            put("item", toJson(item))
                        })
                    }
                })
                put("after", JSONArray().apply {
                    entry.after.forEach { put(toJson(it)) }
                })
                put("undone", entry.undone)
            })
        }
        saveAiLocalString(KEY_AI_AUDIT, arr.toString())
    }

    fun clearAiAudit() = saveAiLocalString(KEY_AI_AUDIT, "")

    /** Preference memory: device-only, user-deletable, capped. */
    fun loadAiMemories(): List<AiMemoryEntry> {
        val raw = aiLocalString(KEY_AI_MEMORY)
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").trim()
            val text = o.optString("text").trim()
            if (id.isEmpty() || text.isEmpty()) null else AiMemoryEntry(
                id = id,
                text = text.take(500),
                atMillis = o.optLong("atMillis")
            )
        }.distinctBy { it.id }.take(MAX_AI_MEMORY_ENTRIES)
    }

    fun saveAiMemories(entries: List<AiMemoryEntry>) {
        val arr = JSONArray()
        entries.distinctBy { it.id }.take(MAX_AI_MEMORY_ENTRIES).forEach { entry ->
            arr.put(JSONObject().apply {
                put("id", entry.id)
                put("text", entry.text)
                put("atMillis", entry.atMillis)
            })
        }
        saveAiLocalString(KEY_AI_MEMORY, arr.toString())
    }

    /** Scheduled assistant checks: device-only, capped. */
    fun loadAiScheduledTasks(): List<AiScheduledTask> {
        val raw = aiLocalString(KEY_AI_SCHEDULED)
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").trim()
            val text = o.optString("text").trim()
            if (id.isEmpty() || text.isEmpty()) null else AiScheduledTask(
                id = id,
                text = text.take(500),
                intervalDays = o.optInt("intervalDays", 7).coerceIn(1, 90),
                lastRunMillis = o.optLong("lastRunMillis"),
                enabled = o.optBoolean("enabled", true),
                lastResult = o.optString("lastResult").take(4_000),
                createdAtMillis = o.optLong("createdAtMillis")
            )
        }.distinctBy { it.id }.take(MAX_AI_SCHEDULED_ENTRIES)
    }

    fun saveAiScheduledTasks(tasks: List<AiScheduledTask>) {
        val arr = JSONArray()
        tasks.distinctBy { it.id }.take(MAX_AI_SCHEDULED_ENTRIES).forEach { task ->
            arr.put(JSONObject().apply {
                put("id", task.id)
                put("text", task.text)
                put("intervalDays", task.intervalDays)
                put("lastRunMillis", task.lastRunMillis)
                put("enabled", task.enabled)
                put("lastResult", task.lastResult)
                put("createdAtMillis", task.createdAtMillis)
            })
        }
        saveAiLocalString(KEY_AI_SCHEDULED, arr.toString())
    }

    /** Raw reply of a background scheduled check awaiting review. */
    fun loadAiScheduledReply(): String = aiLocalString(KEY_AI_SCHEDULED_REPLY)

    fun saveAiScheduledReply(raw: String) =
        saveAiLocalString(KEY_AI_SCHEDULED_REPLY, raw.take(200_000))

    /** True when secrets are stored unencrypted (encrypted store unavailable). */
    fun secretStorePlaintextFallback(): Boolean {
        // Resolve the store first: the fallback outcome is only recorded
        // when it is created, and this check is what surfaces the warning
        // in the API-key settings (#179) — it must not read "not fallback"
        // merely because nothing has needed a secret yet.
        secretPrefs
        return SecretStore.isPlaintextFallback(appContext)
    }

    /** True once the first-run welcome slides were finished or skipped. */
    fun loadOnboardingDone(): Boolean = prefs.safeGetBoolean(KEY_ONBOARDING_DONE, false)
    fun saveOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
    }

    /**
     * True once posters from older versions were shrunk and stripped of
     * embedded metadata (see PosterStore.downscaleExisting). The v2 key
     * re-runs the pass once so posters imported before metadata stripping
     * existed are cleaned too.
     */
    fun loadPostersDownscaled(): Boolean = prefs.safeGetBoolean(KEY_POSTERS_DOWNSCALED, false)
    fun savePostersDownscaled(done: Boolean) {
        prefs.edit().putBoolean(KEY_POSTERS_DOWNSCALED, done).apply()
    }

    fun loadLastSeenVersionCode(): Int = prefs.safeGetInt(KEY_LAST_SEEN_VERSION, 0)
    fun saveLastSeenVersionCode(code: Int) {
        prefs.edit().putInt(KEY_LAST_SEEN_VERSION, code).apply()
    }

    // Daily streak. lastWatchDay is ISO yyyy-MM-dd; watchDays holds the last 7 activity days.
    fun loadStreakDays(): Int = StreakRules.currentStreak(
        StreakState(
            prefs.safeGetInt(KEY_STREAK_DAYS, 0),
            loadBestStreak(),
            loadLastWatchDay(),
            emptySet(),
        )
    )

    /** Raw stored streak without display expiry, for advance paths. */
    private fun loadStreakDaysRaw(): Int =
        prefs.safeGetInt(KEY_STREAK_DAYS, 0).coerceIn(0, StreakRules.MAX_STREAK_DAYS)

    /** Recomputes + persists streak from history (undo/clear). */
    fun recomputeStreakFromHistory(history: List<WatchEvent>): StreakState =
        synchronized(writeLock) {
            val next = StreakRules.fromHistory(history, loadBestStreak())
            saveStreakLocked(
                next.streakDays, next.bestStreak, next.lastWatchDay, next.watchDays
            )
            next
        }
    fun loadBestStreak(): Int =
        prefs.safeGetInt(KEY_BEST_STREAK, 0).coerceIn(0, StreakRules.MAX_STREAK_DAYS)
    fun loadLastWatchDay(): String = prefs.safeGetString(KEY_LAST_WATCH_DAY, "") ?: ""
    fun loadWatchDays(): Set<String> =
        StreakRules.sanitize(
            StreakState(0, 0, "", (prefs.safeGetString(KEY_WATCH_DAYS, "") ?: "")
                .split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet())
        ).watchDays

    fun saveStreak(streakDays: Int, bestStreak: Int, lastWatchDay: String, watchDays: Set<String>) {
        synchronized(writeLock) { saveStreakLocked(streakDays, bestStreak, lastWatchDay, watchDays) }
    }

    private fun saveStreakLocked(
        streakDays: Int,
        bestStreak: Int,
        lastWatchDay: String,
        watchDays: Set<String>,
    ) {
        // Single choke point for streak writes (ViewModel, widget, restore):
        // whatever the caller computed, only a sanitized streak is stored.
        val clean = StreakRules.sanitize(StreakState(streakDays, bestStreak, lastWatchDay, watchDays))
        prefs.edit()
            .putInt(KEY_STREAK_DAYS, clean.streakDays)
            .putInt(KEY_BEST_STREAK, clean.bestStreak)
            .putString(KEY_LAST_WATCH_DAY, clean.lastWatchDay)
            .putString(KEY_WATCH_DAYS, clean.watchDays.sorted().joinToString(","))
            .apply()
    }

    /**
     * Records one watch action for the daily streak and returns the new
     * state. The read-advance-save runs under the write lock (#169): the
     * widget and the ViewModel both record watches, and an unsynchronized
     * interleaving could resurrect a stale streak over the other's update.
     * Callers adopt the returned state instead of advancing their own copy.
     */
    fun recordWatchToday(now: java.time.LocalDate = java.time.LocalDate.now()): StreakState =
        synchronized(writeLock) {
            val next = StreakRules.advance(
                StreakState(
                    streakDays = loadStreakDaysRaw(),
                    bestStreak = loadBestStreak(),
                    lastWatchDay = loadLastWatchDay(),
                    watchDays = loadWatchDays(),
                ),
                now,
            )
            saveStreakLocked(next.streakDays, next.bestStreak, next.lastWatchDay, next.watchDays)
            next
        }

    /**
     * The title pinned to the Countdown widget, or null for automatic
     * (soonest upcoming). Device-local: which title sits on this phone's
     * home screen is not library data, so it stays out of backups and a
     * restore on another phone does not resurrect a stale pin.
     */
    fun loadCountdownWidgetItemId(): String? =
        deviceLocalPrefs.safeGetString(KEY_COUNTDOWN_WIDGET_ITEM, null)?.takeIf { it.isNotBlank() }

    fun saveCountdownWidgetItemId(itemId: String?) {
        deviceLocalPrefs.edit().apply {
            if (itemId.isNullOrBlank()) remove(KEY_COUNTDOWN_WIDGET_ITEM)
            else putString(KEY_COUNTDOWN_WIDGET_ITEM, itemId)
        }.apply()
    }

    /** Weekly episode goal shown by the Weekly Goal widget and the Progress screen. */
    fun loadWeeklyGoal(): Int =
        prefs.safeGetInt(KEY_WEEKLY_GOAL, DEFAULT_WEEKLY_GOAL).coerceIn(1, 99)

    fun saveWeeklyGoal(goal: Int) {
        prefs.edit().putInt(KEY_WEEKLY_GOAL, goal.coerceIn(1, 99)).apply()
    }

    /**
     * Restores the shipped appearance defaults: mode/style, every accent,
     * the whole Custom theme (colours, gradient, glass, high contrast,
     * extras and the background image file), Reduce Transparency, Reduce
     * Motion, poster accent, animated poster, display size and
     * battery-saver AMOLED. Used by the manual reset and by
     * crash safe-mode, so nothing appearance-related may survive it —
     * re-selecting Custom afterwards must not re-enter the state that was
     * just reset away.
     *
     * One synchronous commit: safe-mode runs from the uncaught-exception
     * handler right before the process is killed, where apply()'s async
     * flush could lose the reset. Removing keys (rather than writing
     * defaults) makes every loader fall back to its shipped default,
     * including the legacy theme key, which must not resurrect a
     * pre-migration theme on the next read.
     */
    fun resetAppearanceToDefaults() {
        val committed = prefs.edit()
            .putString(KEY_THEME_MODE, AppThemeMode.System.name)
            .putString(KEY_THEME_STYLE, AppThemeStyle.Classic.name)
            .remove(KEY_THEME)
            .putString(KEY_NEO_TONE, "Yellow")
            .putString(KEY_METRO_ACCENT, "Cyan")
            .putString(KEY_CYBER_ACCENT, "Cyan")
            .remove(KEY_CUSTOM_ACCENT)
            .remove(KEY_CUSTOM_BG_START)
            .remove(KEY_CUSTOM_BG_END)
            .remove(KEY_CUSTOM_GRADIENT)
            .remove(KEY_CUSTOM_GLASS)
            .remove(KEY_CUSTOM_HIGH_CONTRAST)
            .remove(KEY_CUSTOM_EXTRAS)
            .remove(KEY_REDUCE_TRANSPARENCY)
            .remove(KEY_REDUCE_MOTION)
            .remove(KEY_POSTER_ACCENT)
            .remove(KEY_POSTER_ACCENT_COLOR)
            .remove(KEY_ANIMATED_POSTER)
            .remove(KEY_HIDE_TABS_WHILE_SCROLLING)
            .remove(KEY_UI_SCALE_PERCENT)
            .remove(KEY_BATTERY_AMOLED)
            .commit()
        // Delete backdrop files only when the reset actually
        // persisted (hunt10 L9); otherwise stored extras would point
        // at deleted files. Recursive: nested files count too.
        if (!committed) return
        runCatching {
            java.io.File(appContext.filesDir, "theme")
                .walkBottomUp()
                .forEach { if (it.isFile) it.delete() }
        }
    }

    // Backup reminders: the last successful export and any pending prompt.
    fun loadLastBackupAt(): Long = prefs.safeGetLong(KEY_LAST_BACKUP_AT, 0L)
    fun saveLastBackupAt(ms: Long) = prefs.edit().putLong(KEY_LAST_BACKUP_AT, ms).apply()

    // Update check: when GitHub Releases was last asked, and which offered
    // version the user already waved away with "Later".
    fun loadLastUpdateCheckAt(): Long = prefs.safeGetLong(KEY_LAST_UPDATE_CHECK, 0L)
    fun saveLastUpdateCheckAt(ms: Long) =
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, ms).apply()
    fun loadSkippedUpdateVersion(): String = prefs.safeGetString(KEY_SKIPPED_UPDATE, "") ?: ""
    fun saveSkippedUpdateVersion(v: String) =
        prefs.edit().putString(KEY_SKIPPED_UPDATE, v).apply()
    // In-app update flow (#598): "Later" snooze plus the download options.
    fun loadUpdateLaterUntil(): Long = prefs.safeGetLong(KEY_UPDATE_LATER_UNTIL, 0L)
    fun saveUpdateLaterUntil(ms: Long) =
        prefs.edit().putLong(KEY_UPDATE_LATER_UNTIL, ms).apply()
    fun loadUpdateWifiOnly(): Boolean = prefs.safeGetBoolean(KEY_UPDATE_WIFI_ONLY, true)
    fun saveUpdateWifiOnly(value: Boolean) {
        prefs.edit().putBoolean(KEY_UPDATE_WIFI_ONLY, value).apply()
    }
    fun loadUpdateAutoDownload(): Boolean =
        prefs.safeGetBoolean(KEY_UPDATE_AUTO_DOWNLOAD, false)
    fun saveUpdateAutoDownload(value: Boolean) {
        prefs.edit().putBoolean(KEY_UPDATE_AUTO_DOWNLOAD, value).apply()
    }
    // Airing refresh backoff: when the last refresh pass was attempted, so
    // reopening the app repeatedly does not hammer AniList/TVmaze.
    fun loadLastAiringRefreshAt(): Long = prefs.safeGetLong(KEY_LAST_AIRING_REFRESH, 0L)
    fun saveLastAiringRefreshAt(ms: Long) =
        prefs.edit().putLong(KEY_LAST_AIRING_REFRESH, ms).apply()
    fun loadPendingBackupPrompt(): Boolean = prefs.safeGetBoolean(KEY_PENDING_BACKUP_PROMPT, false)
    fun savePendingBackupPrompt(v: Boolean) =
        prefs.edit().putBoolean(KEY_PENDING_BACKUP_PROMPT, v).apply()
    /** Library size when the banner was last shown, so it only re-appears after real growth. */
    fun loadBackupPromptedAtCount(): Int = prefs.safeGetInt(KEY_BACKUP_PROMPTED_AT_COUNT, 0)
    fun saveBackupPromptedAtCount(v: Int) =
        prefs.edit().putInt(KEY_BACKUP_PROMPTED_AT_COUNT, v).apply()

    /**
     * Rating maps from a backup: keys must be canonical episode/season
     * keys (junk keys used to persist and re-export forever) and values
     * 1..5. [canonicalKey] returns the normalised key or null to drop.
     */
    private fun parseIntMap(
        o: JSONObject?,
        cap: Int,
        canonicalKey: (String) -> String?
    ): Map<String, Int> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        val keys = o.keys()
        while (keys.hasNext() && out.size < cap) {
            val k = keys.next()
            val canonical = canonicalKey(k) ?: continue
            val v = o.optInt(k, 0)
            if (v in 1..5) out[canonical] = v
        }
        return out
    }

    /** Custom-list drag positions: lowercased list name -> 0-based index. */
    private fun parseListPositions(o: JSONObject?): Map<String, Int> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        val keys = o.keys()
        while (keys.hasNext() && out.size < BackupDataCaps.MAX_LISTS) {
            val k = keys.next()
            val canonical = k.trim().lowercase().take(80)
            if (canonical.isEmpty()) continue
            val v = o.optInt(k, -1)
            if (v in 0..100_000) out[canonical] = v
        }
        return out
    }

    private fun parseStringMap(o: JSONObject?, cap: Int): Map<String, String> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val keys = o.keys()
        while (keys.hasNext() && out.size < cap) {
            val k = keys.next()
            val (season, episode) = parseEpisodeKey(k) ?: continue
            // Preserve the note exactly as written (issue #370): trimming
            // here silently ate intentional leading/trailing whitespace on
            // every save/load round-trip. Blank-only notes still drop.
            val v = o.optString(k).take(MAX_EPISODE_NOTE_CHARS)
            if (v.isNotBlank()) out[episodeKey(season, episode)] = v
        }
        return out
    }

    private fun parseStringList(
        a: JSONArray?,
        cap: Int,
        maxChars: Int = BackupDataCaps.MAX_LIST_CHARS,
    ): List<String> {
        if (a == null) return emptyList()
        return (0 until minOf(a.length(), cap)).mapNotNull { i ->
            a.optString(i).trim().take(maxChars).takeIf { it.isNotEmpty() }
        }.distinct()
    }

    private fun toJson(m: MediaItem): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("title", m.title)
        put("type", m.type.name)
        put("status", m.status.name)
        put("poster", m.poster)
        put("season", m.season)
        put("currentEp", m.currentEp)
        put("totalEp", m.totalEp)
        put("pinned", m.pinned)
        put("streamUrl", m.streamUrl)
        put("videoPath", m.videoPath)
        put("videoUri", m.videoUri)
        // Normalized on write: month-year/TBA rows persist no
        // timestamp, so an older build reading this backup sees "no
        // date" instead of a fake 1st-of-month release.
        val schedule = ReleaseSchedules.of(m)
        put("releaseDate", schedule.releaseDate ?: -1L)
        put("schedulePrecision", schedule.precision.name)
        put("releaseYear", schedule.year ?: -1)
        put("releaseMonth", schedule.month ?: -1)
        put("scheduleManual", m.scheduleManual)
        put("scheduleCheckedAt", m.scheduleCheckedAt)
        put("reminderEnabled", m.reminderEnabled)
        put("reminderOptOut", m.reminderOptOut)
        val tagsArr = JSONArray()
        m.tags.forEach { tagsArr.put(it) }
        put("tags", tagsArr)
        put("rating", m.rating)
        put("updatedAt", m.updatedAt)
        put("description", m.description)
        put("source", m.source)
        put("sourceId", m.sourceId)
        put("sourceTrusted", m.sourceTrusted)
        put("linkedSeason", m.linkedSeason ?: -1)
        put("posterLanguage", m.posterLanguage?.name ?: "")
        put("collection", m.collection)
        put("reminderTiming", m.reminderTiming.name)
        put("reminderSeason", m.reminderSeason ?: -1)
        put("followNextSeason", m.followNextSeason)
        put("scheduleOverrideDay", m.scheduleOverrideDay ?: -1)
        put("scheduleOverrideMinute", m.scheduleOverrideMinute ?: -1)
        put("spoilerGuardUnaired", m.spoilerGuardUnaired)
        val altTitlesArr = JSONArray()
        m.altTitles.forEach { altTitlesArr.put(it) }
        put("altTitles", altTitlesArr)
        val seasonsArr = JSONArray()
        m.seasons.forEach { s ->
            val sj = JSONObject()
            sj.put("number", s.number)
            sj.put("currentEp", s.currentEp)
            sj.put("totalEp", s.totalEp)
            val eps = JSONArray()
            s.episodes.forEach { ep ->
                val ej = JSONObject()
                ej.put("number", ep.number)
                ej.put("uri", ep.uri)
                ej.put("displayName", ep.displayName)
                eps.put(ej)
            }
            sj.put("episodes", eps)
            seasonsArr.put(sj)
        }
        put("seasons", seasonsArr)
        put("airing", m.airing)
        put("airingStarted", m.airingStarted)
        put("nextEpisode", m.nextEpisode ?: -1)
        put("nextEpisodeSeason", m.nextEpisodeSeason ?: -1)
        put("nextAirAt", m.nextAirAt ?: -1L)
        put("lastAiredEpisode", m.lastAiredEpisode ?: -1)
        put("lastAiredEpisodeSeason", m.lastAiredEpisodeSeason ?: -1)
        put("lastAiredAt", m.lastAiredAt ?: -1L)
        put("airingCheckedAt", m.airingCheckedAt)
        val epRatings = JSONObject()
        m.episodeRatings.forEach { (k, v) -> epRatings.put(k, v) }
        put("episodeRatings", epRatings)
        val epNotes = JSONObject()
        m.episodeNotes.forEach { (k, v) -> epNotes.put(k, v) }
        put("episodeNotes", epNotes)
        put("rewatchCount", m.rewatchCount)
        val listsArr = JSONArray()
        m.lists.forEach { listsArr.put(it) }
        put("lists", listsArr)
        if (m.listPositions.isNotEmpty()) {
            val positions = JSONObject()
            m.listPositions.forEach { (k, v) -> positions.put(k, v) }
            put("listPositions", positions)
        }
        put("episodeDurationMin", m.episodeDurationMin)
        put("shareComment", m.shareComment)
        put("notificationsMuted", m.notificationsMuted)
        val seasonRatings = JSONObject()
        m.seasonRatings.forEach { (k, v) -> seasonRatings.put(k, v) }
        put("seasonRatings", seasonRatings)
        if (m.deletedFields.isNotEmpty()) {
            val deleted = JSONObject()
            m.deletedFields.forEach { (k, v) -> deleted.put(k, v) }
            put("deletedFields", deleted)
        }
    }

    /** Seasons salvaged from one item plus how many nested entries were dropped. */
    private data class ParsedSeasons(
        val seasons: List<Season>,
        val malformedEntries: Int
    )

    /**
     * Parses nested seasons/episodes entry by entry (issue #156). A
     * non-object season or episode, a non-array `seasons`/`episodes` value,
     * or a non-numeric season/episode counter drops only that nested entry;
     * every valid sibling survives. The result is normalized (sorted,
     * duplicates merged) for issue #193. Range damage that older data may
     * legitimately carry (negative progress/totals) is repaired by
     * [normalizeSeasons], not counted as malformed.
     */
    private fun parseSeasons(o: JSONObject): ParsedSeasons {
        if (!o.has("seasons") || o.isNull("seasons")) return ParsedSeasons(emptyList(), 0)
        val arr = o.optJSONArray("seasons") ?: return ParsedSeasons(emptyList(), 1)
        var malformed = 0
        // Crafted/corrupt payloads can carry unbounded season and episode
        // lists; cap them like the backup parser does (issue #195).
        val seasons = ArrayList<Season>(minOf(arr.length(), BackupDataCaps.MAX_SEASONS))
        for (i in 0 until minOf(arr.length(), BackupDataCaps.MAX_SEASONS)) {
            val sj = arr.optJSONObject(i)
            if (sj == null) {
                malformed++
                continue
            }
            if (listOf("number", "currentEp", "totalEp").any { sj.has(it) && sj.opt(it) !is Number }) {
                malformed++
                continue
            }
            val episodes = ArrayList<EpisodeFile>()
            if (sj.has("episodes") && !sj.isNull("episodes")) {
                val epsArr = sj.optJSONArray("episodes")
                if (epsArr == null) {
                    malformed++
                } else {
                    for (j in 0 until minOf(epsArr.length(), BackupDataCaps.MAX_EPISODE_FILES_PER_SEASON)) {
                        val ej = epsArr.optJSONObject(j)
                        if (ej == null || (ej.has("number") && ej.opt("number") !is Number)) {
                            malformed++
                        } else {
                            episodes.add(
                                EpisodeFile(
                                    number = ej.optInt("number", j + 1)
                                        .coerceIn(0, BackupDataCaps.MAX_EPISODE_NUMBER),
                                    // Imported data must not smuggle
                                    // non-content or own-FileProvider URIs
                                    // into the player intent.
                                    uri = sanitizeVideoUriString(
                                        ej.optString("uri").take(BackupDataCaps.MAX_URL_CHARS)
                                    ).orEmpty(),
                                    displayName = ej.optString("displayName")
                                        .take(BackupDataCaps.MAX_EPISODE_NAME_CHARS)
                                )
                            )
                        }
                    }
                }
            }
            seasons.add(
                Season(
                    number = sj.optInt("number", 1).coerceIn(1, BackupDataCaps.MAX_SEASON_NUMBER),
                    currentEp = sj.optInt("currentEp", 0)
                        .coerceIn(0, BackupDataCaps.MAX_EPISODE_NUMBER),
                    // Decoder repair (pre-existing): stored/restored totals
                    // keep at least one episode, unlike in-memory zero-total
                    // seasons that normalizeSeasons deliberately preserves.
                    totalEp = sj.optInt("totalEp", 1)
                        .coerceIn(1, BackupDataCaps.MAX_EPISODE_NUMBER),
                    episodes = episodes
                )
            )
        }
        return ParsedSeasons(normalizeSeasons(seasons), malformed)
    }

    /**
     * Strict decoder for the stored-library load path (issue #88, review
     * finding 3). Unlike [fromJson] — which stays lenient for backup/import
     * data — an entry whose required fields are invalid is rejected outright
     * instead of being coerced, defaulted or given a synthesized id:
     * - the id must be a non-blank string,
     * - type/status, when present, must name a real enum entry,
     * - the core counters (season, currentEp, totalEp), when present, must
     *   be JSON numbers in range.
     * Genuinely optional fields (everything the writer may omit for legacy
     * entries) keep the lenient defaults of [fromJson].
     */
    private fun fromJsonOrNull(o: JSONObject): MediaItem? {
        val id = (o.opt("id") as? String)?.trim().orEmpty()
        if (id.isEmpty()) return null
        if (o.has("type")) {
            val typeName = o.opt("type") as? String ?: return null
            if (MediaType.entries.none { it.name == typeName }) return null
        }
        if (o.has("status")) {
            val statusName = o.opt("status") as? String ?: return null
            if (WatchStatus.entries.none { it.name == statusName }) return null
        }
        for (key in listOf("season", "currentEp", "totalEp")) {
            if (o.has(key) && o.opt(key) !is Number) return null
        }
        val season = (o.opt("season") as? Number)?.toInt() ?: 1
        val currentEp = (o.opt("currentEp") as? Number)?.toInt() ?: 0
        val totalEp = (o.opt("totalEp") as? Number)?.toInt() ?: 1
        if (season < 1 || currentEp < 0 || totalEp < 1) return null
        // Nested season/episode damage rejects the stored entry (issue
        // #156): it is counted as skipped and the original payload is
        // quarantined, rather than loading the item with its whole season
        // list silently missing. The lenient decoder below salvages the
        // valid seasons for backup/import and quarantine recovery.
        if (parseSeasons(o).malformedEntries > 0) return null
        return fromJson(o)
    }

    /**
     * A stored/backup timestamp is only trusted inside a sane window
     * (issue #195): positive and no further ahead than [maxFutureMs].
     * Absurd values (e.g. [Long.MAX_VALUE], year 292278994) become null
     * instead of reaching date formatters and exports.
     */
    private fun saneTimestamp(value: Long, now: Long, maxFutureMs: Long): Long? =
        value.takeIf { it > 0L && it <= now + maxFutureMs }

    private fun fromJson(o: JSONObject): MediaItem {
        val now = System.currentTimeMillis()
        val rel = o.optLong("releaseDate", -1L)
        val tagsArr = o.optJSONArray("tags")
        val parsedTags = if (tagsArr != null) {
            (0 until minOf(tagsArr.length(), BackupDataCaps.MAX_TAGS)).mapNotNull { i ->
                tagsArr.optString(i).trim().take(BackupDataCaps.MAX_TAG_CHARS)
                    .takeIf { it.isNotEmpty() }
            }.distinctBy { it.lowercase() }
        } else {
            val tagsStr = o.optString("tags")
            if (tagsStr.isNotBlank()) {
                tagsStr.split(",").map { it.trim().take(BackupDataCaps.MAX_TAG_CHARS) }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase() }
                    .take(BackupDataCaps.MAX_TAGS)
            } else emptyList()
        }
        val parsedRating = o.optInt("rating", 0).coerceIn(0, 5)
        val altTitlesArr = o.optJSONArray("altTitles")
        val parsedAltTitles = if (altTitlesArr != null) {
            (0 until minOf(altTitlesArr.length(), BackupDataCaps.MAX_ALT_TITLES)).mapNotNull { i ->
                altTitlesArr.optString(i).trim().take(BackupDataCaps.MAX_ALT_TITLE_CHARS)
                    .takeIf { it.isNotEmpty() }
            }.distinctBy { it.lowercase() }
        } else emptyList()
        val parsedSeasons = parseSeasons(o).seasons

        val rawId = o.optString("id").trim().take(BackupDataCaps.MAX_ID_CHARS)
        val safeId = rawId.ifEmpty { UUID.randomUUID().toString() }
        val safeTotalEp = o.optInt("totalEp", 1)
            .coerceIn(1, BackupDataCaps.MAX_EPISODE_NUMBER)
        val safeCurrentEp = o.optInt("currentEp", 0)
            .coerceIn(0, BackupDataCaps.MAX_EPISODE_NUMBER)
            // Invariant (issue #370): flat watched never exceeds flat total.
            .coerceAtMost(safeTotalEp)

        // Release-schedule precision. Old backups carry none of these
        // keys: a stored date is exact, a Coming Soon title without
        // one is TBA. New backups are normalized so month-year/TBA
        // never resurrect a timestamp a crafted file planted.
        val parsedStatus = runCatching { WatchStatus.valueOf(o.optString("status")) }
            .getOrDefault(WatchStatus.Watching)
        val parsedReleaseDate = saneTimestamp(rel, now, BackupDataCaps.MAX_FUTURE_DATE_MS)
        val parsedPrecision = SchedulePrecision.fromNameOrNull(o.optString("schedulePrecision"))
        val parsedSchedule = when (parsedPrecision) {
            SchedulePrecision.MonthYear -> ReleaseSchedule.monthYear(
                o.optInt("releaseYear", -1).takeIf { it.isValidScheduleYear() },
                o.optInt("releaseMonth", -1).takeIf { it in 1..12 },
            )
            SchedulePrecision.Tba -> ReleaseSchedule.tba(
                o.optInt("releaseYear", -1).takeIf { it.isValidScheduleYear() }
            )
            SchedulePrecision.Exact -> ReleaseSchedule.exact(parsedReleaseDate)
            null -> if (parsedReleaseDate != null) {
                ReleaseSchedule.exact(parsedReleaseDate)
            } else if (parsedStatus == WatchStatus.ComingSoon) {
                ReleaseSchedule.tba(
                    o.optInt("releaseYear", -1).takeIf { it.isValidScheduleYear() }
                )
            } else {
                ReleaseSchedule.exact(null)
            }
        }

        return MediaItem(
            id = safeId,
            title = o.optString("title").take(BackupDataCaps.MAX_TITLE_CHARS),
            type = runCatching { MediaType.valueOf(o.optString("type")) }.getOrDefault(MediaType.Series),
            status = parsedStatus,
            poster = o.optString("poster").take(BackupDataCaps.MAX_URL_CHARS),
            season = o.optInt("season", 1).coerceIn(1, BackupDataCaps.MAX_SEASON_NUMBER),
            currentEp = safeCurrentEp,
            totalEp = safeTotalEp,
            pinned = o.optBoolean("pinned", false),
            streamUrl = o.optString("streamUrl").take(BackupDataCaps.MAX_URL_CHARS),
            videoPath = o.optString("videoPath").take(BackupDataCaps.MAX_PATH_CHARS),
            videoUri = sanitizeVideoUriString(
                o.optString("videoUri").take(BackupDataCaps.MAX_URL_CHARS)
            ).orEmpty(),
            releaseDate = parsedSchedule.releaseDate,
            schedulePrecision = parsedSchedule.precision,
            releaseYear = parsedSchedule.year,
            releaseMonth = parsedSchedule.month,
            scheduleManual = o.optBoolean("scheduleManual", false),
            scheduleCheckedAt = saneTimestamp(
                o.optLong("scheduleCheckedAt", 0L), now,
                WatchHistoryRules.MAX_FUTURE_SKEW_MS
            ) ?: 0L,
            // No instant to remind at for month-year/TBA (an ongoing
            // title's episode reminder is the exception).
            reminderEnabled = o.optBoolean("reminderEnabled", false) &&
                (parsedSchedule.precision == SchedulePrecision.Exact ||
                    o.optBoolean("airingStarted", false)),
            reminderOptOut = o.optBoolean("reminderOptOut", false),
            tags = parsedTags,
            rating = parsedRating,
            // Missing/invalid updatedAt must not read as "just edited":
            // defaulting to now let a crafted/legacy backup win every
            // merge against the local copy. Absent is oldest (0); a
            // future stamp is clamped to now, never trusted ahead.
            updatedAt = (o.opt("updatedAt") as? Number)?.toLong()
                ?.takeIf { it > 0L }?.coerceAtMost(now) ?: 0L,
            seasons = parsedSeasons,
            description = o.optString("description")
                .take(BackupDataCaps.MAX_DESCRIPTION_CHARS),
            source = o.optString("source").take(BackupDataCaps.MAX_SOURCE_CHARS),
            sourceId = o.optString("sourceId").take(BackupDataCaps.MAX_SOURCE_CHARS),
            sourceTrusted = o.optBoolean("sourceTrusted", true),
            linkedSeason = o.optInt("linkedSeason", -1)
                .takeIf { it in 1..BackupDataCaps.MAX_SEASON_NUMBER },
            posterLanguage = PosterLanguage.fromNameOrNull(o.optString("posterLanguage")),
            collection = o.optString("collection").trim().take(80),
            reminderTiming = runCatching { ReminderTiming.valueOf(o.optString("reminderTiming")) }.getOrDefault(ReminderTiming.AtRelease),
            reminderSeason = o.optInt("reminderSeason", -1).takeIf { it in 1..BackupDataCaps.MAX_SEASON_NUMBER },
            followNextSeason = o.optBoolean("followNextSeason", false),
            scheduleOverrideDay = o.optInt("scheduleOverrideDay", -1).takeIf { it in 1..7 },
            scheduleOverrideMinute = o.optInt("scheduleOverrideMinute", -1).takeIf { it in 0..1439 },
            spoilerGuardUnaired = o.optBoolean("spoilerGuardUnaired", true),
            altTitles = parsedAltTitles,
            airing = o.optBoolean("airing", false),
            airingStarted = o.optBoolean("airingStarted", false),
            nextEpisode = o.optInt("nextEpisode", -1)
                .takeIf { it in 1..BackupDataCaps.MAX_EPISODE_NUMBER },
            nextEpisodeSeason = o.optInt("nextEpisodeSeason", -1)
                .takeIf { it in 1..BackupDataCaps.MAX_SEASON_NUMBER },
            nextAirAt = saneTimestamp(
                o.optLong("nextAirAt", -1L), now, BackupDataCaps.MAX_FUTURE_DATE_MS
            ),
            lastAiredEpisode = o.optInt("lastAiredEpisode", -1)
                .takeIf { it in 1..BackupDataCaps.MAX_EPISODE_NUMBER },
            lastAiredEpisodeSeason = o.optInt("lastAiredEpisodeSeason", -1)
                .takeIf { it in 1..BackupDataCaps.MAX_SEASON_NUMBER },
            lastAiredAt = saneTimestamp(
                o.optLong("lastAiredAt", -1L), now, WatchHistoryRules.MAX_FUTURE_SKEW_MS
            ),
            airingCheckedAt = saneTimestamp(
                o.optLong("airingCheckedAt", 0L), now, WatchHistoryRules.MAX_FUTURE_SKEW_MS
            ) ?: 0L,
            episodeRatings = parseIntMap(
                o.optJSONObject("episodeRatings"), BackupDataCaps.MAX_EPISODE_RATINGS
            ) { key -> parseEpisodeKey(key)?.let { (s, e) -> episodeKey(s, e) } },
            episodeNotes = parseStringMap(
                o.optJSONObject("episodeNotes"), BackupDataCaps.MAX_EPISODE_NOTES
            ),
            rewatchCount = o.optInt("rewatchCount", 0)
                .coerceIn(0, BackupDataCaps.MAX_REWATCH_COUNT),
            lists = parseStringList(o.optJSONArray("lists"), BackupDataCaps.MAX_LISTS),
            // Drag order inside custom lists; absent in older backups.
            // Keys/values bounded like every other imported map.
            listPositions = parseListPositions(o.optJSONObject("listPositions")),
            episodeDurationMin = o.optInt("episodeDurationMin", 0)
                .coerceIn(0, BackupDataCaps.MAX_EPISODE_DURATION_MIN),
            shareComment = o.optString("shareComment").take(52),
            notificationsMuted = o.optBoolean("notificationsMuted", false),
            seasonRatings = parseIntMap(
                o.optJSONObject("seasonRatings"), BackupDataCaps.MAX_SEASON_RATINGS
            ) { key -> parseSeasonKey(key)?.let { seasonKey(it) } },
            // Deletion tombstones (issue #387); absent in older backups.
            // Keys and timestamps are bounded like every other imported
            // map, and a future timestamp is clamped to now so a crafted
            // backup cannot tombstone values forever.
            deletedFields = parseDeletedFields(o.optJSONObject("deletedFields"), now)
        )
    }

    private fun parseDeletedFields(obj: JSONObject?, now: Long): Map<String, Long> {
        if (obj == null) return emptyMap()
        val result = LinkedHashMap<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext() && result.size < BackupDataCaps.MAX_DELETED_FIELDS) {
            val key = keys.next()
            if (key.isBlank() || key.length > BackupDataCaps.MAX_DELETED_FIELD_KEY_CHARS) continue
            val at = obj.optLong(key, 0L)
            if (at <= 0L) continue
            // Clamp to now (not now+skew): a future tombstone must not
            // outrank edits made after the restore.
            result[key] = at.coerceAtMost(now)
        }
        return result
    }

    private fun historyToJson(event: WatchEvent): JSONObject = JSONObject().apply {
        put("itemId", event.itemId)
        put("title", event.title)
        put("type", event.type.name)
        put("season", event.season)
        put("episode", event.episode)
        put("count", event.count)
        put("watchedAt", event.watchedAt)
    }

    private fun historyFromJson(o: JSONObject): WatchEvent? {
        val itemId = o.optString("itemId").trim().take(BackupDataCaps.MAX_ID_CHARS)
        val watchedAt = o.optLong("watchedAt", 0L)
        // Future bound (issue #195): a giant watchedAt produces absurd
        // dates downstream, and merely-future events would occupy the
        // history cap ahead of real ones. Clock skew up to
        // WatchHistoryRules.MAX_FUTURE_SKEW_MS stays welcome.
        val latest = System.currentTimeMillis() + WatchHistoryRules.MAX_FUTURE_SKEW_MS
        if (itemId.isEmpty() || watchedAt <= 0L || watchedAt > latest) return null
        return WatchEvent(
            itemId = itemId,
            title = o.optString("title").take(BackupDataCaps.MAX_TITLE_CHARS),
            type = runCatching { MediaType.valueOf(o.optString("type")) }
                .getOrDefault(MediaType.Series),
            season = o.optInt("season", 1).coerceIn(0, BackupDataCaps.MAX_SEASON_NUMBER),
            episode = o.optInt("episode", 1).coerceIn(0, BackupDataCaps.MAX_EPISODE_NUMBER),
            count = o.optInt("count", 1).coerceIn(1, BackupDataCaps.MAX_EVENT_COUNT),
            watchedAt = watchedAt
        )
    }

    /** Streak state captured with the items/history snapshot, so a
     *  backup never mixes items from T0 with streak from T1 (M9). */
    data class StreakSnapshot(
        val streakDays: Int, val bestStreak: Int,
        val lastWatchDay: String, val watchDays: Set<String>
    )

    fun streakSnapshot(): StreakSnapshot = StreakSnapshot(
        loadStreakDays(), loadBestStreak(), loadLastWatchDay(), loadWatchDays()
    )

    fun exportBackupJson(
        items: List<MediaItem>,
        history: List<WatchEvent> = loadHistory(),
        streak: StreakSnapshot = streakSnapshot()
    ): String {
        val root = JSONObject()
        root.put("version", 4)
        root.put("appName", "Seriee")
        root.put("timestamp", System.currentTimeMillis())
        root.put("streakDays", streak.streakDays)
        root.put("bestStreak", streak.bestStreak)
        root.put("lastWatchDay", streak.lastWatchDay)
        val daysArr = JSONArray()
        streak.watchDays.forEach { daysArr.put(it) }
        root.put("watchDays", daysArr)
        val historyArr = JSONArray()
        history.forEach { historyArr.put(historyToJson(it)) }
        root.put("history", historyArr)
        val arr = JSONArray()
        items.forEach { arr.put(toJson(it)) }
        root.put("items", arr)
        return root.toString(2)
    }

    /** Item entries of one backup array, with the drops counted where they happen. */
    private class ItemEntries(
        val items: List<MediaItem>,
        val malformed: Int,
        val duplicates: Int,
        val malformedSeasonEntries: Int
    )

    /**
     * Parses item entries one by one — the same per-entry policy history uses —
     * counting every drop at the point it happens:
     * - an entry that is not a JSON object (or fails to parse) is *malformed*:
     *   skipped instead of failing the whole restore;
     * - an entry whose id an earlier entry already used is a *duplicate*:
     *   dropped, first occurrence wins.
     *
     * Object entries with individually invalid fields are NOT skipped:
     * [fromJson] repairs them with defaults (a fresh id when the id is missing
     * or blank, default type/status for unknown values, clamped numbers,
     * malformed nested seasons dropped while the item itself is kept), so they
     * restore normally; dropped nested entries are counted separately in
     * [ItemEntries.malformedSeasonEntries] instead of either item bucket.
     */
    private fun parseItemEntries(arr: JSONArray): ItemEntries {
        // Refuse rather than truncate (issue #195): silently dropping
        // titles past a cap would lose library data without a trace.
        if (arr.length() > BackupDataCaps.MAX_ITEMS) {
            throw BackupDataTooLargeException(
                "Backup has ${arr.length()} items, over the ${BackupDataCaps.MAX_ITEMS} limit"
            )
        }
        val seenIds = HashSet<String>()
        val items = ArrayList<MediaItem>()
        var malformed = 0
        var duplicates = 0
        var malformedSeasonEntries = 0
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
            val item = obj?.let {
                runCatching { fromJson(it).copy(airingCheckedAt = 0L) }.getOrNull()
            }
            when {
                item == null -> malformed++
                !seenIds.add(item.id) -> duplicates++
                else -> {
                    items.add(item)
                    malformedSeasonEntries += parseSeasons(obj).malformedEntries
                }
            }
        }
        return ItemEntries(items, malformed, duplicates, malformedSeasonEntries)
    }

    /**
     * A backup file is untrusted input: its AniList linkage must not drive
     * outbound progress writes until the user re-imports their list from
     * AniList (which re-confirms the IDs). Other sources only drive reads.
     */
    private fun markBackupLinkageUntrusted(items: List<MediaItem>): List<MediaItem> =
        items.map { item ->
            if (item.source.equals("AniList", ignoreCase = true) &&
                (item.sourceId.toIntOrNull() ?: 0) > 0
            ) item.copy(sourceTrusted = false) else item
        }

    /**
     * A non-empty items array with zero usable entries is damage, not an
     * empty library: fail the parse instead of handing restore an empty
     * list it could replace the collection with.
     */
    private fun requireUsableItems(arrayLength: Int, entries: ItemEntries) {
        if (arrayLength > 0 && entries.items.isEmpty()) {
            throw IllegalArgumentException(
                "Backup items are all malformed (${entries.malformed} skipped)"
            )
        }
    }

    /**
     * Parses a backup without touching any storage. Callers apply [ParsedBackup.streak]
     * only after the rest of the restore has been validated and committed.
     */
    fun parseBackupJson(rawJson: String): ParsedBackup {
        val json = rawJson.trim()
        // Reject absurd nesting up front: the org.json parser below is
        // recursive, so a payload of nested brackets could exhaust the
        // stack before it ever gets to fail as invalid JSON.
        requireJsonDepthWithinCap(json)
        if (!json.startsWith("{")) {
            val arr = JSONArray(json)
            val entries = parseItemEntries(arr)
            requireUsableItems(arr.length(), entries)
            return ParsedBackup(
                BackupPayload(items = markBackupLinkageUntrusted(entries.items), history = null),
                streak = null,
                skippedMalformedItems = entries.malformed,
                skippedDuplicateItems = entries.duplicates,
                skippedMalformedSeasonEntries = entries.malformedSeasonEntries
            )
        }
        val root = JSONObject(json)
        // Format gate: a backup written by a newer format (or another
        // app) must refuse loudly instead of parsing best-effort and
        // letting Replace silently drop fields this version cannot see.
        // Absent fields stay accepted: pre-versioning backups carry
        // neither, and the items array below is still required.
        if (root.has("appName") && root.optString("appName") != "Seriee") {
            throw IllegalArgumentException("Backup was not written by Seriee")
        }
        if (root.has("version")) {
            val version = (root.opt("version") as? Number)?.toInt()
                ?: throw IllegalArgumentException("Backup version is not a number")
            if (version < 1 || version > MAX_SUPPORTED_BACKUP_VERSION) {
                throw IllegalArgumentException(
                    "Unsupported backup version $version " +
                        "(this app understands up to $MAX_SUPPORTED_BACKUP_VERSION)"
                )
            }
        }
        // Restore streak when the backup carries it (v3+); older backups keep current streak.
        val streak = if (root.has("streakDays")) {
            val daysArr = root.optJSONArray("watchDays")
            val days = mutableSetOf<String>()
            if (daysArr != null) {
                for (i in 0 until minOf(daysArr.length(), 10_000)) {
                    days.add(daysArr.optString(i).take(32))
                }
            }
            // A backup is untrusted input: clamp negative/huge counts,
            // drop unparseable or far-future days, cap the watch-day set.
            val clean = StreakRules.sanitize(
                StreakState(
                    streakDays = root.optInt("streakDays", 0),
                    bestStreak = root.optInt("bestStreak", 0),
                    lastWatchDay = root.optString("lastWatchDay"),
                    watchDays = days,
                )
            )
            BackupStreak(
                days = clean.streakDays,
                best = clean.bestStreak,
                lastWatchDay = clean.lastWatchDay,
                watchDays = clean.watchDays
            )
        } else {
            null
        }
        var skippedHistoryEntries = 0
        val history = if (root.has("history")) {
            // Present but not an array is structural damage, not an
            // explicitly empty history: reading it as empty would let a
            // replace-restore wipe the current history. Fail the parse.
            val historyArr = root.optJSONArray("history")
                ?: throw IllegalArgumentException(
                    "Backup history is present but is not an array"
                )
            if (historyArr.length() > BackupDataCaps.MAX_HISTORY_EVENTS) {
                throw BackupDataTooLargeException(
                    "Backup has ${historyArr.length()} history events, " +
                        "over the ${BackupDataCaps.MAX_HISTORY_EVENTS} limit"
                )
            }
            var malformed = 0
            val parsedEvents = (0 until historyArr.length()).mapNotNull { i ->
                val event = historyArr.optJSONObject(i)?.let { obj ->
                    runCatching { historyFromJson(obj) }.getOrNull()
                }
                if (event == null) malformed++
                event
            }
            // Same duplicate-tuple guard as loadHistory (#199): an
            // edited backup must not plant crashing history keys.
            val deduped = WatchHistoryRules.dedupe(parsedEvents)
            skippedHistoryEntries = malformed + (parsedEvents.size - deduped.size)
            if (historyArr.length() > 0 && deduped.isEmpty()) {
                // Every entry was malformed: that is damage, not an
                // authoritative empty history. Treat history as absent
                // (current history is kept) and surface the skip count,
                // instead of replace-restoring over it with nothing.
                null
            } else {
                deduped
            }
        } else {
            null
        }
        // Missing/non-array items is structural damage: reading it as an
        // empty library would let a replace-restore wipe the collection.
        // An explicitly empty array stays valid (empty-library backup).
        val itemsArray = root.optJSONArray("items")
            ?: throw IllegalArgumentException(
                "Backup items are missing or are not an array"
            )
        // Skip malformed entries one by one (the same policy history above
        // already uses): a single bad entry must not fail the whole restore.
        val entries = parseItemEntries(itemsArray)
        requireUsableItems(itemsArray.length(), entries)
        return ParsedBackup(
            BackupPayload(items = markBackupLinkageUntrusted(entries.items), history = history),
            streak,
            skippedMalformedItems = entries.malformed,
            skippedDuplicateItems = entries.duplicates,
            skippedMalformedSeasonEntries = entries.malformedSeasonEntries,
            skippedHistoryEntries = skippedHistoryEntries
        )
    }

    /**
     * Convenience wrapper for callers that only need the payload. Like
     * [parseBackupJson] it touches no storage: the backup's streak is NOT
     * applied here (it is only available from [parseBackupJson], for the
     * caller to apply after the restore has been validated and committed),
     * and neither are items or history written.
     */
    fun importBackupJson(rawJson: String): BackupPayload = parseBackupJson(rawJson).payload

    internal companion object {
        private val STALE_SENT_LOCK = Any()
        private val AUTOMATION_CONFIG_LOCK = Any()
        /**
         * The one repository instance the startup path shares
         * (Application accent seeding, MainActivity window background /
         * refresh rate, the ViewModel). Construction opens the settings
         * snapshot and the Room database, so building it four times
         * before the first frame was pure waste; the instance itself is
         * stateless apart from the write-behind state, which was already
         * shared per prefs file. Keyed by filesDir path so a fresh test
         * sandbox never inherits another sandbox's instance. Widgets and
         * other callers may keep constructing their own — they share the
         * same underlying stores either way.
         */
        @Volatile
        private var sharedInstance: SerieeRepository? = null

        @Volatile
        private var sharedPath: String? = null

        /**
         * Seeding hook registered by SerieeApplication (accent
         * singletons, approved poster hosts), run once per storage
         * path from the first repository construction — see
         * ensureSeeded. Kept as a callback so the data layer does not
         * depend on the UI singletons it seeds.
         */
        @Volatile
        var onFirstRepository: ((SerieeRepository) -> Unit)? = null

        @Volatile
        private var seededPath: String? = null

        fun shared(context: Context): SerieeRepository {
            val appContext = context.applicationContext
            val path = appContext.filesDir.absolutePath
            sharedInstance?.let {
                if (sharedPath == path) {
                    // Construction used to re-run the legacy-settings
                    // merge check on every ViewModel creation; keep that
                    // semantics (it is stat-guarded and normally a no-op)
                    // so entries appearing in the legacy file after the
                    // shared instance was built are still picked up.
                    // Outside the companion lock: construction takes the
                    // settings lock before the seeding lock, and this
                    // must not invert that order.
                    SettingsStore.get(appContext)
                    return it
                }
            }
            return synchronized(this) {
                val existing = sharedInstance
                if (existing != null && sharedPath == path) {
                    existing
                } else {
                    SerieeRepository(appContext).also {
                        sharedInstance = it
                        sharedPath = path
                    }
                }
            }
        }

        private const val WRITER_THREAD_NAME = "seriee-writer"

        /** One daemon thread serializes and writes queued snapshots in order. */
        private val writer = Executors.newSingleThreadExecutor { r ->
            Thread(r, WRITER_THREAD_NAME).apply { isDaemon = true }
        }

        /** Delayed retries for failed queued writes; see scheduleWriteRetry. */
        private val retryExecutor = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "seriee-writer-retry").apply { isDaemon = true }
        }

        /** Consecutive delayed retries per store before giving up until the next save/flush. */
        private const val MAX_WRITE_RETRIES = 5
        private val writeStates = java.util.WeakHashMap<android.content.SharedPreferences, WriteState>()

        const val KEY_DATA = "seriee_data_v2"
        const val KEY_DATA_CORRUPT = "seriee_data_corrupt_backup"
        const val KEY_HISTORY_CORRUPT = "watch_history_corrupt_backup"

        private const val TAG = "SerieeRepository"

        /**
         * Ids per DELETE statement (issue #275): safely under the
         * 999 bound-variable limit of older SQLite builds.
         */
        private const val DELETE_CHUNK_SIZE = 500

        /**
         * Test-only failure seam: when set, invoked with the operation
         * name ("legacyImport", "writeItems", "writeHistory") at the
         * point where a storage failure would surface, so tests can
         * verify retry / non-poisoning behaviour. Always null in
         * production.
         */
        @Volatile
        internal var storageFailureInjectorForTest: ((String) -> Unit)? = null

        /** Test-only retry backoff base; null keeps the production 1 s base. */
        @Volatile
        internal var writeRetryBaseDelayMsForTest: Long? = null
        const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        const val KEY_AUTO_BACKUP_INTERVAL = "seriee_auto_backup_interval"
        const val KEY_AUTO_BACKUP_URI = "auto_backup_folder_uri"
        const val KEY_EPISODE_SCAN_URI = "episode_scan_folder_uri"
        const val KEY_LAST_AUTO_BACKUP_AT = "last_auto_backup_at"
        const val KEY_AUTO_BACKUP_FAILURES = "auto_backup_failure_count"
        const val KEY_THEME = "seriee_theme"
        const val KEY_THEME_MODE = "seriee_theme_mode"
        const val KEY_THEME_STYLE = "seriee_theme_style"
        const val KEY_NEO_TONE = "seriee_neo_tone"
        const val KEY_METRO_ACCENT = "seriee_metro_accent"
        const val KEY_CYBER_ACCENT = "seriee_cyber_accent"
        const val KEY_CUSTOM_ACCENT = "custom_accent"
        const val KEY_CUSTOM_BG_START = "custom_background_start"
        const val KEY_CUSTOM_BG_END = "custom_background_end"
        const val KEY_CUSTOM_GRADIENT = "custom_background_gradient"
        const val KEY_CUSTOM_EXTRAS = "custom_theme_extras"
        const val KEY_CUSTOM_GLASS = "custom_glass"
        const val KEY_CUSTOM_HIGH_CONTRAST = "custom_high_contrast"
        const val KEY_REDUCE_TRANSPARENCY = "seriee_reduce_transparency"
        const val KEY_BATTERY_AMOLED = "seriee_battery_amoled"
        const val KEY_APP_LOCK = "seriee_app_lock"
        const val KEY_APP_LOCK_MIGRATED = "seriee_app_lock_migrated_v1"
        const val KEY_POSTER_HOSTS_MIGRATED = "seriee_poster_hosts_migrated_v1"
        const val KEY_APP_LOCK_TIMEOUT = "seriee_app_lock_timeout"
        const val KEY_PROGRESS_LOCKED = "seriee_progress_locked"
        const val KEY_SMART_ORDER = "seriee_smart_order"
        const val KEY_EXPERIMENTAL_120HZ = "seriee_experimental_120hz"
        const val KEY_AUTOMATION_MASTER = "seriee_automation_master"
        const val KEY_AUTOMATION_RULES = "seriee_automation_rules"
        const val KEY_AUTOMATION_ACTED = "seriee_automation_acted"
        const val KEY_AUTOMATION_LOG = "seriee_automation_log"
        const val KEY_HIDE_STATUS_BAR = "seriee_hide_status_bar"
        const val KEY_HIDE_NAV_BAR = "seriee_hide_nav_bar"
        const val KEY_KEEP_SCREEN_ON = "seriee_keep_screen_on"
        const val KEY_LENS_PROBE_VERDICT = "seriee_lens_probe_verdict"
        const val KEY_LENS_PROBE_KEY = "seriee_lens_probe_key"
        const val KEY_NOTIFICATION_PERMISSION_ASKED = "seriee_notification_permission_asked"
        const val KEY_STALE_REMINDER_ENABLED = "seriee_stale_reminder_enabled"
        const val KEY_STALE_REMINDER_DAYS = "seriee_stale_reminder_days"
        const val KEY_STALE_REMINDER_SENT = "seriee_stale_reminder_sent"
        const val KEY_RECOMMENDATION_FEEDBACK = "seriee_recommendation_feedback"
        const val KEY_UNFINISHED_DISMISSALS = "seriee_unfinished_dismissals"
        const val MAX_SKIPPED_KEYS = 500
        const val MAX_DISMISSALS = 500
        const val MAX_FEEDBACK_SIGNALS = 200
        const val KEY_GRID = "seriee_grid"
        const val KEY_LIBRARY_VIEW_MODE = "seriee_library_view_mode"
        const val KEY_COLLECTION_VIEW = "seriee_collection_view"
        const val KEY_MARATHON_PLAN = "seriee_marathon_plan"
        const val KEY_LANG = "seriee_lang"
        const val KEY_POSTER_LANGUAGE = "seriee_poster_language"
        const val KEY_UI_SIZE = "seriee_ui_size"
        const val KEY_UI_SCALE_PERCENT = "seriee_ui_scale_percent"
        const val KEY_START_TAB = "seriee_start_tab"
        const val KEY_FAB_STYLE = "seriee_fab_style"
        const val KEY_LAST_TAB_V2 = "seriee_last_tab_v2"
        const val KEY_HAPTICS_ENABLED = "seriee_haptics_enabled"
        const val KEY_REDUCE_MOTION = "seriee_reduce_motion"
        const val KEY_POSTER_ACCENT = "seriee_poster_accent"
        const val KEY_POSTER_ACCENT_COLOR = "seriee_poster_accent_color"
        const val KEY_ANIMATED_POSTER = "seriee_animated_poster"
        const val KEY_HIDE_TABS_WHILE_SCROLLING = "seriee_hide_tabs_while_scrolling"
        const val KEY_SETTINGS_TILES = "seriee_settings_tiles"
        const val KEY_DATA_SAVER = "seriee_data_saver"
        const val KEY_COMING_SOON_PERIODIC = "seriee_coming_soon_periodic_check"
        const val KEY_CHART_GRID_COLUMNS = "seriee_chart_grid_columns"
        const val KEY_TMDB = "tmdb_api_key"
        const val KEY_ANILIST_TOKEN = "anilist_access_token"
        const val KEY_OMDB = "omdb_api_key"
        const val KEY_AI_API_KEY = "ai_api_key"
        const val KEY_AI_CONFIG = "seriee_ai_config"
        const val KEY_AI_AUDIT = "seriee_ai_audit"
        const val KEY_AI_MEMORY = "seriee_ai_memory"
        const val KEY_AI_SCHEDULED = "seriee_ai_scheduled"
        const val MAX_AI_AUDIT_ENTRIES = 30
        const val MAX_AI_MEMORY_ENTRIES = 100
        const val MAX_AI_SCHEDULED_ENTRIES = 50
        const val KEY_AI_SCHEDULED_REPLY = "seriee_ai_scheduled_reply"
        const val KEY_TRAKT_CLIENT_ID = "trakt_client_id"
        const val KEY_SIMKL_CLIENT_ID = "simkl_client_id"
        const val KEY_SIMKL_TOKEN = "simkl_access_token"
        const val KEY_AUTO_BACKUP_PASSWORD = "auto_backup_password"
        const val KEY_LAST_SEEN_VERSION = "last_seen_version_code"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_POSTERS_DOWNSCALED = "posters_downscaled_v2"
        const val KEY_LAST_BACKUP_AT = "last_backup_at"
        const val KEY_LAST_UPDATE_CHECK = "last_update_check_at"
        const val KEY_LAST_AIRING_REFRESH = "last_airing_refresh_at"
        const val KEY_SKIPPED_UPDATE = "skipped_update_version"
        const val KEY_UPDATE_LATER_UNTIL = "update_later_until"
        const val KEY_UPDATE_WIFI_ONLY = "update_wifi_only"
        const val KEY_UPDATE_AUTO_DOWNLOAD = "update_auto_download"
        const val KEY_PENDING_BACKUP_PROMPT = "pending_backup_prompt"
        const val KEY_BACKUP_PROMPTED_AT_COUNT = "backup_prompted_at_count"
        const val KEY_WEEKLY_GOAL = "weekly_goal_episodes"
        const val KEY_COUNTDOWN_WIDGET_ITEM = "countdown_widget_item_id"
        const val DEFAULT_WEEKLY_GOAL = 12
        const val KEY_STREAK_DAYS = "streak_days"
        const val KEY_BEST_STREAK = "best_streak"
        const val KEY_LAST_WATCH_DAY = "last_watch_day"
        const val KEY_WATCH_DAYS = "watch_days"
        const val KEY_HISTORY = "watch_history_v1"
        const val KEY_APPROVED_POSTER_HOSTS = "seriee_approved_poster_hosts"
        const val DEVICE_LOCAL_PREFS = "seriee_device_local"
        const val KEY_WIDGET_LAUNCH_TOKEN = "seriee_widget_launch_token"
        const val KEY_LEGACY_SECRET_KEYS_MIGRATED = "seriee_legacy_secret_keys_migrated_v1"
    }
}
