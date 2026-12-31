package com.seriee.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.MutablePreferences
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Synchronous [SharedPreferences] over an in-memory snapshot, persisted
 * through the given blocking callback. Reads come from the snapshot
 * (type-checked exactly like the framework implementation, so
 * wrong-typed values throw [ClassCastException] and the repository's
 * `safeGet*` helpers degrade to defaults). Writes update the snapshot
 * synchronously — read-your-writes like `apply()` — and persist
 * asynchronously, or synchronously for `commit()`. Change listeners are
 * not fired: nothing in the app registers one (verified by grep), and
 * the snapshot is only ever mutated through editors created here.
 *
 * Persists are strictly ordered by edit generation: every flush is
 * stamped under [lock] and handed to a single persist thread, and a
 * snapshot superseded by a newer edit — already durable or merely
 * queued behind it — is dropped instead of written (hunt8 D1: slider
 * bursts used to queue one whole-file rewrite per tick, so the newest
 * settings stayed non-durable behind the backlog and a `commit()`
 * blocked behind all of it). The newest queued snapshot always
 * persists, and it contains every earlier edit, so coalescing loses
 * nothing. An older `apply()` can therefore never roll back a newer
 * `apply()` or `commit()` on disk, however the calling threads race
 * to enqueue. `commit()` waits until a snapshot covering its edit is
 * durable: its own, or the newer one that superseded it while queued
 * (which it persists itself instead of returning early). A `commit()`
 * issued
 * from the persist thread itself runs inline instead of deadlocking,
 * and if that inline newer write lands while an older write is still in
 * flight, the older write re-persists the latest snapshot afterwards so
 * the disk never ends on the stale one.
 *
 * [onFlush] runs under [lock] on every flush with the editor's explicit
 * puts/removals/clear, in generation order. SecretStore uses it to drop
 * preserved unreadable ciphertext exactly when the user overwrites or
 * deletes that key.
 */
internal class SnapshotSharedPreferences(
    initial: Map<String, Any?>,
    private val persist: (Map<String, Any?>) -> Boolean,
    private val onFlush: (puts: Set<String>, removals: Set<String>, cleared: Boolean) -> Unit =
        { _, _, _ -> },
) : SharedPreferences {

    private val lock = Any()
    private val values: MutableMap<String, Any> =
        LinkedHashMap(initial.filterValues { it != null }.mapValues { it.value!! })

    /** Generation of the most recent flush; guarded by [lock]. */
    private var latestGeneration = 0L

    /** Newest generation known durable; guarded by [lock]. */
    private var highestPersistedGeneration = 0L

    @Volatile
    private var persistThread: Thread? = null

    private val persistExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "seriee-snapshot-persist").apply {
                isDaemon = true
                persistThread = this
            }
        }
    }

    /**
     * Writes [snapshot] unless a newer generation supersedes it.
     * Runs on the persist thread (or inline on it for a reentrant
     * commit), so writes never overlap except for that reentrant case,
     * which the rewrite loop at the end repairs. A superseded `apply()`
     * ([commit] false) drops out — the newer queued snapshot contains
     * its edit and persists next — while a superseded `commit()`
     * upgrades to that newer snapshot and persists it, so it only
     * returns once its edit is durable.
     */
    private fun runPersist(
        generation: Long,
        snapshot: Map<String, Any?>,
        commit: Boolean = false,
    ): Boolean {
        var gen = generation
        var snap = snapshot
        var force = false
        while (true) {
            synchronized(lock) {
                if (!force && gen <= highestPersistedGeneration) return true
                if (gen == latestGeneration && snap.isEmpty()) {
                    // Snapshot copied here on persist thread, not caller (M6).
                    snap = LinkedHashMap<String, Any?>(values)
                }
                if (!force && gen < latestGeneration) {
                    if (!commit) return true
                    gen = latestGeneration
                    snap = LinkedHashMap<String, Any?>(values)
                }
            }
            if (!runCatching { persist(snap) }.getOrDefault(false)) return false
            val rewrite = synchronized(lock) {
                if (gen > highestPersistedGeneration) highestPersistedGeneration = gen
                // A newer generation was persisted inline while this
                // older write was in flight, so this write landed last
                // and the disk is stale: rewrite the latest snapshot.
                if (latestGeneration > gen && highestPersistedGeneration >= latestGeneration) {
                    latestGeneration to LinkedHashMap<String, Any?>(values)
                } else {
                    null
                }
            }
            if (rewrite == null) return true
            gen = rewrite.first
            snap = rewrite.second
            force = true
        }
    }

    override fun getAll(): MutableMap<String, *> = synchronized(lock) { LinkedHashMap(values) }

    override fun getString(key: String, defValue: String?): String? = synchronized(lock) {
        val v = values[key] ?: return defValue
        v as? String ?: throw ClassCastException("Key $key expected String but was ${v.javaClass.name}")
    }

    override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = synchronized(lock) {
        val v = values[key] ?: return defValues
        @Suppress("UNCHECKED_CAST")
        val set = v as? Set<String> ?: throw ClassCastException("Key $key expected Set<String> but was ${v.javaClass.name}")
        HashSet(set)
    }

    override fun getInt(key: String, defValue: Int): Int = synchronized(lock) {
        val v = values[key] ?: return defValue
        v as? Int ?: throw ClassCastException("Key $key expected Int but was ${v.javaClass.name}")
    }

    override fun getLong(key: String, defValue: Long): Long = synchronized(lock) {
        val v = values[key] ?: return defValue
        v as? Long ?: throw ClassCastException("Key $key expected Long but was ${v.javaClass.name}")
    }

    override fun getFloat(key: String, defValue: Float): Float = synchronized(lock) {
        val v = values[key] ?: return defValue
        v as? Float ?: throw ClassCastException("Key $key expected Float but was ${v.javaClass.name}")
    }

    override fun getBoolean(key: String, defValue: Boolean): Boolean = synchronized(lock) {
        val v = values[key] ?: return defValue
        v as? Boolean ?: throw ClassCastException("Key $key expected Boolean but was ${v.javaClass.name}")
    }

    override fun contains(key: String): Boolean = synchronized(lock) { values.containsKey(key) }

    override fun edit(): SharedPreferences.Editor = EditorImpl()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) = Unit

    private inner class EditorImpl : SharedPreferences.Editor {
        private val puts = LinkedHashMap<String, Any>()
        private val removals = HashSet<String>()
        private var clearAll = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor =
            apply {
                if (value == null) { puts.remove(key); removals.add(key) }
                else { puts[key] = value; removals.remove(key) }
            }

        override fun putStringSet(key: String, values: Set<String>?): SharedPreferences.Editor =
            apply {
                if (values == null) { puts.remove(key); removals.add(key) }
                else { puts[key] = HashSet(values); removals.remove(key) }
            }

        override fun putInt(key: String, value: Int): SharedPreferences.Editor =
            apply { puts[key] = value; removals.remove(key) }

        override fun putLong(key: String, value: Long): SharedPreferences.Editor =
            apply { puts[key] = value; removals.remove(key) }

        override fun putFloat(key: String, value: Float): SharedPreferences.Editor =
            apply { puts[key] = value; removals.remove(key) }

        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor =
            apply { puts[key] = value; removals.remove(key) }

        override fun remove(key: String): SharedPreferences.Editor =
            apply { puts.remove(key); removals.add(key) }

        override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

        /** Applies the edit to memory and stamps it with the next generation, atomically. */
        private fun flushToMemory(): Pair<Long, Map<String, Any?>> = synchronized(lock) {
            if (clearAll) values.clear()
            values.keys.removeAll(removals)
            values.putAll(puts)
            onFlush(puts.keys.toSet(), removals.toSet(), clearAll)
            ++latestGeneration to LinkedHashMap<String, Any?>(values)
        }

        override fun apply() {
            val generation = synchronized(lock) {
                if (clearAll) values.clear()
                values.keys.removeAll(removals)
                values.putAll(puts)
                onFlush(puts.keys.toSet(), removals.toSet(), clearAll)
                ++latestGeneration
            }
            persistExecutor.execute { runPersist(generation, emptyMap()) }
        }

        override fun commit(): Boolean {
            val (generation, snapshot) = flushToMemory()
            // Already on the persist thread (reentrant edit from inside
            // a persist): queueing and waiting would deadlock.
            if (Thread.currentThread() === persistThread) {
                return runPersist(generation, snapshot, commit = true)
            }
            return try {
                persistExecutor.submit(
                    Callable { runPersist(generation, snapshot, commit = true) }
                ).get()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            } catch (_: Exception) {
                false
            }
        }
    }
}

/** Writes one snapshot entry into a Preferences edit, preserving its type. Unsupported types are dropped. */
internal fun MutablePreferences.putTyped(key: String, value: Any?) {
    @Suppress("UNCHECKED_CAST")
    when (value) {
        is Boolean -> this[booleanPreferencesKey(key)] = value
        is Int -> this[intPreferencesKey(key)] = value
        is Long -> this[longPreferencesKey(key)] = value
        is Float -> this[floatPreferencesKey(key)] = value
        is String -> this[stringPreferencesKey(key)] = value
        is Set<*> -> this[stringSetPreferencesKey(key)] = value as Set<String>
        else -> Unit
    }
}

/**
 * Keys that hold secrets (API keys / AniList token, mirroring
 * SerieeRepository's KEY_TMDB / KEY_OMDB / KEY_ANILIST_TOKEN). They may
 * pass through the in-memory snapshot — legacy values still have to be
 * readable so the repository can migrate them into the secret store —
 * but they are never written into the settings DataStore file, which
 * Auto Backup / device transfer may copy off the device (#333). Every
 * persist therefore strips them, and the repository's migration commit
 * (which rewrites the whole file) also scrubs any copy an older version
 * already persisted there.
 */
internal val SETTINGS_SECRET_KEYS = setOf(
    "tmdb_api_key", "omdb_api_key", "anilist_access_token",
    "trakt_client_id", "simkl_client_id", "simkl_access_token",
    "auto_backup_password", "ai_api_key"
)

private fun settingsFile(context: Context): File =
    File(context.filesDir, "datastore/settings.preferences_pb").apply { parentFile?.mkdirs() }

/**
 * Settings storage backed by Preferences DataStore (tech-stack Task 5),
 * exposed to the repository as a synchronous [SharedPreferences] snapshot
 * so every existing load/save signature keeps working unchanged (widgets
 * and the ViewModel read settings synchronously, as they did with the
 * framework prefs). One instance per DataStore file per process, keyed by
 * file path so fresh test sandboxes (new temp dirs) get a fresh store.
 *
 * One-time migration from the legacy `seriee` SharedPreferences file: all
 * entries (including the pre-Room library/history payloads the repository
 * still reads through the same facade) are copied into DataStore with a
 * migrated flag in the same edit, and only then is the legacy file
 * cleared — a crash mid-migration re-runs idempotently. A corrupted
 * DataStore file recovers to empty preferences instead of crash-looping.
 */
internal class SettingsStore private constructor(val prefs: SharedPreferences) {

    /**
     * Merges entries written directly to the legacy file (only possible
     * before migration, or by tests seeding it) into the snapshot and
     * persists synchronously. Legacy entries win: after a crash between
     * the DataStore write and the legacy clear they hold the same values
     * as the snapshot, so re-merging is idempotent.
     */
    /** True when the merged snapshot was persisted; false keeps the source for retry. */
    internal fun mergeExternalEntries(entries: Map<String, Any?>): Boolean {
        if (entries.isEmpty()) return true
        val editor = prefs.edit()
        for ((key, value) in entries) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                else -> Unit
            }
        }
        return editor.commit()
    }

    internal companion object {
        private const val MIGRATED_KEY = "__settings_migrated_v1"

        @Volatile
        private var instance: SettingsStore? = null

        @Volatile
        private var instancePath: String? = null

        /**
         * Stamp (lastModified, length) of the legacy prefs file as last
         * inspected, per settings path. get() is called on every
         * repository construction, and opening the legacy file to read
         * `.all` forces a full XML parse each time; a stat is enough to
         * prove nothing was written since the last check. Anything that
         * does write the file (a crash-interrupted migration is already
         * on disk at process start; tests seeding it) changes the stamp
         * and is merged exactly as before.
         */
        private var legacyStampPath: String? = null
        private var legacyStamp: Pair<Long, Long>? = null

        private fun legacyFile(context: Context): File =
            File(context.applicationInfo.dataDir, "shared_prefs/seriee.xml")

        private fun stampOf(file: File): Pair<Long, Long> =
            file.lastModified() to file.length()

        fun get(context: Context): SettingsStore {
            val appContext = context.applicationContext
            val path = settingsFile(appContext).absolutePath
            return synchronized(this) {
                instance?.let { existing ->
                    if (instancePath == path) {
                        // The legacy file is normally empty after the first
                        // migration. If anything is still there (crash
                        // between the DataStore write and the legacy clear,
                        // or a first migration that found nothing to copy),
                        // merge it in and clear it, exactly once per write.
                        val file = legacyFile(appContext)
                        val stampBefore = stampOf(file)
                        if (legacyStampPath != path || legacyStamp != stampBefore) {
                            val legacy = appContext.getSharedPreferences("seriee", Context.MODE_PRIVATE)
                            val pending = legacy.all.filterValues { it != null }
                            // Delete the legacy source only once the
                            // merged snapshot is durable: a failed commit
                            // keeps the entries (and the old stamp, so
                            // the next get() retries) instead of losing
                            // them between the two stores.
                            val merged = pending.isEmpty() ||
                                existing.mergeExternalEntries(pending)
                            if (merged && pending.isNotEmpty()) {
                                // Remove only what was merged: an entry
                                // written concurrently (the startup warm
                                // thread races nothing in production, but
                                // tests seed this file) must survive for
                                // the next check instead of being cleared.
                                val removal = legacy.edit()
                                pending.keys.forEach { removal.remove(it) }
                                removal.commit()
                            }
                            if (merged) {
                                // Record the pre-check stamp: if the file
                                // changed while we inspected it, the next
                                // get() sees a different stamp and re-checks.
                                legacyStampPath = path
                                legacyStamp = stampBefore
                            }
                        }
                        return existing
                    }
                }
                val dataStore = PreferenceDataStoreFactory.create(
                    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                ) { settingsFile(appContext) }
                val created = createInternal(
                    dataStore,
                    appContext.getSharedPreferences("seriee", Context.MODE_PRIVATE),
                )
                instance = created
                instancePath = path
                // Deliberately no legacy stamp yet: entries written to
                // the legacy file while this first load was running
                // (warm thread) are picked up by the next get() check.
                legacyStampPath = null
                legacyStamp = null
                created
            }
        }

        internal fun createForTest(
            dataStore: DataStore<Preferences>,
            legacy: SharedPreferences?,
        ): SettingsStore = createInternal(dataStore, legacy)

        private fun createInternal(
            dataStore: DataStore<Preferences>,
            legacy: SharedPreferences?,
        ): SettingsStore {
            val current = runBlocking { dataStore.data.first() }
            val snapshot: MutableMap<String, Any?>
            // Legacy entries present at creation merge over the snapshot
            // in both branches (legacy wins, as in mergeExternalEntries):
            // after a crash between the DataStore write and the legacy
            // removal they hold the same values, and anything written
            // since migration must not be silently dropped just because
            // this construction happened to be the process's first.
            val legacyPending = legacy?.all.orEmpty()
                .filterValues { it != null }
                .mapValues { it.value!! }
            // A missing/wrong-typed flag does not mean the DataStore is
            // empty: current entries are kept and merged under any legacy
            // entries (legacy wins), never wiped by the migration edit.
            val alreadyMigrated = runCatching {
                current[booleanPreferencesKey(MIGRATED_KEY)] == true
            }.getOrDefault(false)
            val currentEntries = current.asMap().entries
                .filter { it.key.name != MIGRATED_KEY }
                .associate { it.key.name to it.value }
            var migrationPersisted = alreadyMigrated
            if (alreadyMigrated) {
                snapshot = currentEntries.toMutableMap()
            } else {
                snapshot = (currentEntries + legacyPending).toMutableMap()
                // Durable copy first (with the flag), legacy entries
                // removed after — only the ones actually copied, so a
                // concurrent write survives for the next merge check.
                // A failed edit keeps the in-memory snapshot and the
                // legacy source; the flag stays absent so a later
                // process (or the next persist, which writes the flag)
                // retries instead of the source being deleted over a
                // copy that never landed.
                migrationPersisted = runCatching {
                    runBlocking {
                        dataStore.edit { edited ->
                            edited.clear()
                            snapshot.forEach { (key, value) ->
                                if (key !in SETTINGS_SECRET_KEYS) edited.putTyped(key, value)
                            }
                            edited[booleanPreferencesKey(MIGRATED_KEY)] = true
                        }
                    }
                    true
                }.getOrElse { e ->
                    Log.w(
                        "SettingsStore",
                        "Settings migration persist failed (${e.javaClass.simpleName}); legacy entries kept",
                    )
                    false
                }
            }
            if (!alreadyMigrated && migrationPersisted && legacyPending.isNotEmpty()) {
                // Already durable in DataStore via the edit above.
                val removal = legacy?.edit()
                legacyPending.keys.forEach { removal?.remove(it) }
                removal?.commit()
            }
            val prefs = SnapshotSharedPreferences(
                initial = snapshot,
                // Blocking whole-snapshot write; SnapshotSharedPreferences
                // runs it on its single persist thread in edit order.
                persist = { snap ->
                    runCatching {
                        runBlocking {
                            dataStore.edit { edited ->
                                edited.clear()
                                snap.forEach { (key, value) ->
                                    if (value != null && key !in SETTINGS_SECRET_KEYS) {
                                        edited.putTyped(key, value)
                                    }
                                }
                                edited[booleanPreferencesKey(MIGRATED_KEY)] = true
                            }
                        }
                        true
                    }.getOrDefault(false)
                },
            )
            val store = SettingsStore(prefs)
            if (alreadyMigrated && legacyPending.isNotEmpty()) {
                // Merge (persisted synchronously) first, then remove the
                // legacy entries — never the other way round, and not at
                // all when the merge commit failed.
                if (store.mergeExternalEntries(legacyPending)) {
                    val removal = legacy?.edit()
                    legacyPending.keys.forEach { removal?.remove(it) }
                    removal?.commit()
                }
            }
            return store
        }
    }
}
