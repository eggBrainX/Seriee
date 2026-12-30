package com.seriee.app.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.seriee.app.BuildConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.security.KeyStore
import java.util.Collections
import java.util.WeakHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Backing store for the user's API keys and AniList token.
 *
 * Values live in a Preferences DataStore file (`datastore/secrets`),
 * encrypted at rest with AES256-GCM under a Keystore-held key (values in
 * memory are plaintext inside a synchronous [SnapshotSharedPreferences],
 * so the repository's synchronous accessors keep working unchanged). The
 * previous EncryptedSharedPreferences file (`seriee_secrets`) is excluded
 * from Auto Backup / device transfer by name in
 * res/xml/backup_rules.xml and res/xml/data_extraction_rules.xml; the
 * DataStore file keeps the same exclusions (see those files).
 *
 * One-time migration: on first use, values from the legacy encrypted
 * store (decrypted with the old MasterKey) and any plaintext entries are
 * copied into the new store — encrypted values win, matching the former
 * target-wins rule — with synchronous commits, and only then is the
 * legacy file deleted. A failed write keeps the legacy file untouched
 * for a later retry.
 *
 * If the Keystore is unavailable on this device, values are stored in
 * the same DataStore file unencrypted. That fallback is recorded
 * ([isPlaintextFallback]) and surfaced as a warning in the API-key
 * settings rather than happening silently. A DataStore file written in
 * encrypted mode is never misread as plaintext when the Keystore later
 * becomes unavailable: its values read as absent, but their ciphertext
 * is preserved verbatim across later saves (likewise any single entry
 * that fails to decrypt), so a transient Keystore/decrypt failure
 * cannot permanently erase secrets that might recover. Only an
 * explicit overwrite, removal, or clear of that same key drops the
 * preserved ciphertext. New values saved while preserved ciphertext
 * exists but no key is available are stored under a
 * [PLAIN_ENTRY_PREFIX] entry name — readable as plaintext, never
 * mistaken for ciphertext — and are re-encrypted under their real name
 * on the first persist after the key returns.
 */
internal object SecretStore {

    private const val PREFS_NAME = "seriee_secrets"
    private const val TAG = "SecretStore"
    private const val KEY_ALIAS = "seriee_secrets_aes256_v2"
    private const val MODE_KEY = "__secrets_mode_v2"
    private const val MODE_ENCRYPTED = "encrypted"
    private const val MODE_PLAIN = "plain"

    /**
     * Marker entry (in the new store) recording that the one-time legacy
     * migration completed. Once present, legacy entries that reappear
     * are stale — a failed file deletion, a restored prefs file — and
     * must never resurrect a secret the user deleted or replaced since.
     */
    private const val LEGACY_MIGRATED_KEY = "__secrets_legacy_migrated_v1"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12

    /** Prefix marking a value as AES-GCM ciphertext bound (AAD) to its
     *  entry name (hunt9 M6): such a value is never read as plaintext,
     *  whatever the mode marker says, and cannot be swapped between
     *  entries. Legacy unprefixed ciphertext still decrypts (no AAD)
     *  and is rewritten in this form on the next persist. */
    internal const val ENCRYPTED_ENTRY_PREFIX = "v2:"

    /** Entry-name prefix for plaintext values saved while ciphertext is preserved. */
    internal const val PLAIN_ENTRY_PREFIX = "__seriee_plain__:"

    /**
     * Resolved stores, keyed by the plaintext prefs object — the same
     * pattern as the repository's write-behind state, so tests that create
     * a fresh application never see each other's store.
     */
    private val resolved = WeakHashMap<SharedPreferences, SharedPreferences>()

    /**
     * Plaintext prefs objects whose encrypted store could not be created,
     * so secrets are being kept unencrypted. Tracked so the API-key
     * settings can warn the user instead of falling back silently.
     */
    private val plaintextFallback: MutableSet<SharedPreferences> =
        Collections.newSetFromMap(WeakHashMap())

    /**
     * Preserved-but-unreadable entries per resolved store, so callers
     * can tell "secret configured but unreadable" apart from "no
     * secret" and fail closed instead of silently downgrading
     * (issue #461).
     */
    private val unreadableByStore =
        WeakHashMap<SharedPreferences, UnreadableSecretEntries>()

    /** True when [key] is stored in [store] but cannot be decrypted. */
    internal fun hasUnreadableEntry(store: SharedPreferences, key: String): Boolean =
        synchronized(resolved) { unreadableByStore[store] }?.contains(key) == true

    /**
     * DataStores keyed by canonical file path — the same discipline
     * as the database/settings stores. A single process-wide instance
     * meant a second filesDir in the same process (tests, multi-user)
     * read and wrote the first location's secrets file.
     */
    private val secretsDataStores = HashMap<String, DataStore<Preferences>>()

    /** True when [plain] resolved to the unencrypted fallback store. */
    internal fun isPlaintextFallback(plain: SharedPreferences): Boolean =
        synchronized(resolved) { plain in plaintextFallback }

    internal fun markPlaintextFallback(plain: SharedPreferences) {
        synchronized(resolved) { plaintextFallback.add(plain) }
    }

    /**
     * True when this device's secret store is the plaintext fallback.
     * The store is resolved by the repository at construction, long
     * before the API-key settings can be opened, so this only reads the
     * recorded outcome.
     */
    fun isPlaintextFallback(context: Context): Boolean {
        val plain = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return isPlaintextFallback(plain)
    }

    fun prefs(context: Context, keys: List<String>): SharedPreferences {
        val appContext = context.applicationContext
        val plain = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return synchronized(resolved) {
            val existing = resolved[plain]
            if (existing != null) {
                // Plaintext entries reappearing here mean a crash
                // mid-migration — or stale entries after it completed.
                // migrateLegacy tells the two apart via its completion
                // marker: an incomplete migration retries (target wins),
                // a completed one never resurrects deleted/replaced
                // secrets from the stale legacy copy.
                val hasPlaintext = keys.any { plain.safeGetString(it, null) != null }
                if (hasPlaintext) migrateLegacy(appContext, plain, keys, existing)
                existing
            } else {
                resolved.getOrPut(plain) { create(appContext, plain, keys) }
            }
        }
    }

    private fun dataStore(context: Context): DataStore<Preferences> {
        val file = File(context.filesDir, "datastore/secrets.preferences_pb")
        val key = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        return synchronized(secretsDataStores) {
            secretsDataStores.getOrPut(key) {
                PreferenceDataStoreFactory.create(
                    corruptionHandler = ReplaceFileCorruptionHandler {
                        // Quarantine the corrupt file instead of silently
                        // replacing secrets with an empty store (M6).
                        runCatching {
                            if (file.isFile) {
                                file.copyTo(
                                    File(file.parentFile, file.name + ".corrupt-" +
                                        System.currentTimeMillis()),
                                    overwrite = false
                                )
                            }
                        }
                        emptyPreferences()
                    },
                ) {
                    file.apply { parentFile?.mkdirs() }
                }
            }
        }
    }

    private fun create(
        appContext: Context,
        plain: SharedPreferences,
        keys: List<String>
    ): SharedPreferences {
        val key = try {
            getOrCreateKey()
        } catch (e: Exception) {
            // Keystore unavailable on this device: keep secrets in the
            // DataStore file unencrypted rather than locking the user out
            // of their own keys. Debug builds note the fallback in logcat
            // (exception type only — never key names or values).
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "Keystore AES key unavailable (${e.javaClass.simpleName}); using plaintext store")
            }
            null
        }
        if (key == null) markPlaintextFallback(plain)

        val dataStore = dataStore(appContext)
        val stored = runBlocking { dataStore.data.first() }
        val loaded = loadSecrets(
            stored.asMap().entries.associate { it.key.name to it.value },
            key,
        )
        if (loaded.unreadable.isNotEmpty() && BuildConfig.DEBUG) {
            // Count only — never key names or values.
            Log.w(TAG, "${loaded.unreadable.size} stored secret entries unreadable; ciphertext preserved")
        }
        val unreadable = UnreadableSecretEntries(loaded.unreadable)

        val store = SnapshotSharedPreferences(
            initial = loaded.initial,
            // Blocking whole-snapshot write; SnapshotSharedPreferences
            // runs it on its single persist thread in edit order.
            persist = { snap ->
                runCatching {
                    runBlocking { persistSecrets(dataStore, snap, key, unreadable) }
                    true
                }.getOrDefault(false)
            },
            onFlush = unreadable::onFlush,
        )

        synchronized(resolved) { unreadableByStore[store] = unreadable }
        migrateLegacy(appContext, plain, keys, store)
        return store
    }

    /**
     * One-time migration from the legacy `seriee_secrets` file: values in
     * the old encrypted store win over plaintext entries (the former
     * target-wins rule), each source is copied with the shared
     * [migratePlaintextSecrets] commit discipline, and the legacy file is
     * deleted only once every migrated value is present in the new store.
     */
    private fun migrateLegacy(
        appContext: Context,
        plain: SharedPreferences,
        keys: List<String>,
        store: SharedPreferences,
    ) {
        if (store.safeGetString(LEGACY_MIGRATED_KEY, null) != null ||
            hasUnreadableEntry(store, LEGACY_MIGRATED_KEY)
        ) {
            // Marker present but unreadable (old encrypted marker, key
            // lost) still means migration completed (hunt10 L5): a
            // reappearing legacy file must not resurrect stale secrets
            // over the preserved ciphertext.
            // Migration already completed once: anything still in the
            // legacy file is stale. Delete it without copying, so a
            // secret deleted or replaced since can never come back.
            appContext.deleteSharedPreferences(PREFS_NAME)
            return
        }
        val legacyEncrypted = openLegacyEncrypted(appContext)
        val encryptedValues = legacyEncrypted?.let { legacy ->
            keys.mapNotNull { key ->
                try {
                    legacy.safeGetString(key, null)?.let { key to it }
                } catch (_: Exception) {
                    null
                }
            }.toMap()
        }
        val plainValues = keys.mapNotNull { key ->
            plain.safeGetString(key, null)?.let { key to it }
        }.toMap()
        if (encryptedValues.isNullOrEmpty() && plainValues.isEmpty()) {
            // Nothing to migrate, but record completion anyway when the
            // store already holds secrets: a legacy file appearing later
            // is then stale by construction. On a truly fresh store the
            // marker waits, so a first real migration still runs.
            if (keys.any { store.safeGetString(it, null) != null }) {
                store.edit().putString(LEGACY_MIGRATED_KEY, "1").commit()
            }
            return
        }

        // Target wins in both copies: a value already in the new store
        // (migrated earlier, replaced since, or deliberately cleared to
        // empty) is never overwritten by the legacy copy. There is no
        // "plaintext is newest" force-overwrite — that resurrected
        // deleted secrets and rolled back replaced ones.
        var ok = true
        legacyEncrypted?.let { legacy ->
            ok = migratePlaintextSecrets(legacy, store, keys) && ok
        }
        ok = migratePlaintextSecrets(plain, store, keys) && ok

        if (!ok) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "Legacy secret migration incomplete; legacy file kept for retry")
            }
            return
        }
        // Completion marker first (durable), legacy file deletion after:
        // if deletion fails, the marker makes the next run clean up
        // without copying. A failed marker commit keeps the file for a
        // retry, where target-wins still protects replaced secrets.
        if (store.edit().putString(LEGACY_MIGRATED_KEY, "1").commit()) {
            appContext.deleteSharedPreferences(PREFS_NAME)
        } else if (BuildConfig.DEBUG) {
            Log.w(TAG, "Legacy secret migration marker commit failed; legacy file kept for retry")
        }
    }

    private fun openLegacyEncrypted(appContext: Context): SharedPreferences? = try {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        if (BuildConfig.DEBUG) {
            Log.w(TAG, "Legacy encrypted store unavailable (${e.javaClass.simpleName})")
        }
        null
    }

    /** Result of reading the stored file: readable values plus preserved raw entries. */
    internal class LoadedSecrets(
        val initial: Map<String, Any?>,
        /** Stored entry name to raw value, kept verbatim across persists. */
        val unreadable: Map<String, Any>,
    )

    /**
     * Splits the stored file into readable values and unreadable raw
     * entries. Encrypted-mode entries are readable only when [key] is
     * present and decryption succeeds; a missing key, a decrypt failure,
     * or a non-string value makes the entry unreadable (preserved, not
     * dropped). [PLAIN_ENTRY_PREFIX] entries are plaintext by
     * construction and win over ciphertext for the same key, because
     * they were saved explicitly while the ciphertext was unreadable.
     */
    internal fun loadSecrets(stored: Map<String, Any?>, key: SecretKey?): LoadedSecrets {
        // Mode marker: legacy plain "encrypted", or the authenticated
        // form (AAD-bound ciphertext of the word). Anything that is not
        // plain mode with a key present is treated as encrypted —
        // fail closed, never read ciphertext as a secret value.
        val rawMode = stored[MODE_KEY]
        val modeEncrypted = rawMode == MODE_ENCRYPTED ||
            (rawMode is String && rawMode != MODE_PLAIN && key != null &&
                runCatching { decrypt(key, MODE_KEY, rawMode) }.getOrNull() == MODE_ENCRYPTED) ||
            (rawMode is String && rawMode != MODE_PLAIN && key == null)
        val initial = mutableMapOf<String, Any?>()
        val plainEntries = mutableMapOf<String, String>()
        val unreadable = mutableMapOf<String, Any>()
        for ((name, value) in stored) {
            if (name == MODE_KEY || value == null) continue
            if (name.startsWith(PLAIN_ENTRY_PREFIX)) {
                if (value is String) plainEntries[name.removePrefix(PLAIN_ENTRY_PREFIX)] = value
                else unreadable[name] = value
                continue
            }
            if (name == LEGACY_MIGRATED_KEY && value == "1") {
                // Plain metadata marker (hunt10 L5): readable even
                // when the Keystore key is gone.
                initial[name] = value
                continue
            }
            val decoded = when {
                value !is String -> null
                value.startsWith(ENCRYPTED_ENTRY_PREFIX) ->
                    if (key == null) null
                    else runCatching { decrypt(key, name, value) }.getOrNull()
                modeEncrypted && key == null -> null
                modeEncrypted -> runCatching { decrypt(key!!, name, value) }.getOrNull()
                else -> value
            }
            if (decoded != null) initial[name] = decoded else unreadable[name] = value
        }
        for ((name, value) in plainEntries) {
            initial[name] = value
            unreadable.remove(name)
        }
        return LoadedSecrets(initial, unreadable)
    }

    /**
     * Builds the full stored entry set for [snapshot]: preserved
     * [unreadable] entries verbatim (unless the snapshot now holds that
     * key, i.e. it was explicitly overwritten), snapshot values
     * encrypted when [key] is present, and the mode marker. Without a
     * key but with preserved ciphertext, the mode stays encrypted and
     * snapshot values go under [PLAIN_ENTRY_PREFIX] names so they are
     * never misread as ciphertext; with nothing preserved, the plain
     * fallback writes plain mode as before.
     */
    internal fun buildSecretEntries(
        snapshot: Map<String, Any?>,
        key: SecretKey?,
        unreadable: Map<String, Any>,
    ): Map<String, Any> {
        val entries = LinkedHashMap<String, Any>()
        val snapshotKeys = snapshot.filterValues { it is String }.keys
        val retained = unreadable.filterKeys { storedName ->
            storedName.removePrefix(PLAIN_ENTRY_PREFIX) !in snapshotKeys
        }
        entries.putAll(retained)
        val mixedPlain = key == null && retained.isNotEmpty()
        for ((entryKey, value) in snapshot) {
            val text = value as? String ?: continue
            if (entryKey == LEGACY_MIGRATED_KEY) {
                // Metadata, not a secret: stored plain so it stays
                // readable when the key is unavailable (hunt10 L5).
                entries[entryKey] = text
                continue
            }
            entries[if (mixedPlain) PLAIN_ENTRY_PREFIX + entryKey else entryKey] =
                if (key != null) encrypt(key, entryKey, text) else text
        }
        entries[MODE_KEY] = when {
            key != null -> encrypt(key, MODE_KEY, MODE_ENCRYPTED)
            mixedPlain -> MODE_ENCRYPTED
            else -> MODE_PLAIN
        }
        return entries
    }

    /**
     * Preserved unreadable entries, dropped only by an explicit
     * overwrite/removal/clear of the same key. [onFlush] is called by
     * SnapshotSharedPreferences in edit-generation order at flush time
     * (not persist time), so a queued older persist can never resurrect
     * an entry a newer edit already deleted, and vice versa.
     */
    internal class UnreadableSecretEntries(initial: Map<String, Any>) {
        private val lock = Any()
        private val entries = LinkedHashMap(initial)

        fun onFlush(puts: Set<String>, removals: Set<String>, cleared: Boolean) {
            synchronized(lock) {
                if (cleared) entries.clear()
                for (key in removals + puts) {
                    entries.remove(key)
                    entries.remove(PLAIN_ENTRY_PREFIX + key)
                }
            }
        }

        fun snapshot(): Map<String, Any> = synchronized(lock) { LinkedHashMap(entries) }

        fun contains(key: String): Boolean = synchronized(lock) {
            key in entries || (PLAIN_ENTRY_PREFIX + key) in entries
        }
    }

    private suspend fun persistSecrets(
        dataStore: DataStore<Preferences>,
        snapshot: Map<String, Any?>,
        key: SecretKey?,
        unreadable: UnreadableSecretEntries,
    ) {
        val entries = buildSecretEntries(snapshot, key, unreadable.snapshot())
        dataStore.edit { edited ->
            edited.clear()
            entries.forEach { (entryKey, value) -> edited.putTyped(entryKey, value) }
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        val existingEntry = keyStore.getEntry(KEY_ALIAS, null)
        (existingEntry as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        if (existingEntry != null) {
            // Alias occupied by a non-secret entry: generating a new
            // key over it would orphan every stored ciphertext (M6).
            // Fail into the recorded plaintext/mixed path instead,
            // preserving the ciphertext for recovery.
            throw IllegalStateException("secret key alias occupied by non-secret entry")
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(key: SecretKey, entryName: String, plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        // AAD binds the ciphertext to its entry name (hunt9 M6): a
        // swapped entry fails authentication instead of decrypting
        // one provider's secret as another's.
        cipher.updateAAD(entryName.toByteArray(Charsets.UTF_8))
        val combined = cipher.iv + cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return ENCRYPTED_ENTRY_PREFIX +
            Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(key: SecretKey, entryName: String, encoded: String): String {
        val prefixed = encoded.startsWith(ENCRYPTED_ENTRY_PREFIX)
        val body = if (prefixed) encoded.removePrefix(ENCRYPTED_ENTRY_PREFIX) else encoded
        val combined = Base64.decode(body, Base64.NO_WRAP)
        require(combined.size > GCM_IV_BYTES) { "ciphertext too short" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key,
            GCMParameterSpec(GCM_TAG_BITS, combined.copyOfRange(0, GCM_IV_BYTES)),
        )
        // Legacy entries have no AAD; they are rewritten bound on the
        // next persist. Prefixed entries must authenticate as theirs.
        if (prefixed) cipher.updateAAD(entryName.toByteArray(Charsets.UTF_8))
        val plain = cipher.doFinal(combined, GCM_IV_BYTES, combined.size - GCM_IV_BYTES)
        return plain.toString(Charsets.UTF_8)
    }

    /**
     * Copies any plaintext values for [keys] from [plain] into [target] and
     * removes the plaintext entries. Values already present in [target] win,
     * so a re-run after a partial migration never overwrites a secret that
     * was already migrated (or newly saved).
     *
     * Both writes use `commit()` rather than `apply()`: [plain] and
     * [target] are two editors over the same underlying file, and this
     * one-time migration must be strictly ordered — the encrypted copy is
     * durable first, only then are the plaintext entries removed. If the
     * encrypted commit fails, the plaintext entries are left untouched and
     * the migration is retried on a later launch.
     */
    /**
     * Returns true when every pending entry is resolved (copied, or
     * already present in [target]) and removed from [plain]; false when
     * a commit failed and the plaintext entries were kept for retry.
     */
    internal fun migratePlaintextSecrets(
        plain: SharedPreferences,
        target: SharedPreferences,
        keys: List<String>
    ): Boolean {
        val pending = keys.mapNotNull { key ->
            plain.safeGetString(key, null)?.let { key to it }
        }
        if (pending.isEmpty()) return true
        val editor = target.edit()
        var wrote = false
        for ((key, value) in pending) {
            // Absent only: present-but-empty is a deliberately cleared
            // secret, and a present value is newer than the legacy copy.
            if (value.isNotEmpty() && target.safeGetString(key, null) == null &&
                !hasUnreadableEntry(target, key)
            ) {
                // Preserved-but-unreadable ciphertext also wins over a
                // stale legacy copy (hunt10 L5).
                editor.putString(key, value)
                wrote = true
            }
        }
        if (wrote && !editor.commit()) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "Secret migration commit failed; plaintext entries kept for a later retry")
            }
            return false
        }
        val removal = plain.edit()
        for ((key, _) in pending) removal.remove(key)
        // A failed removal leaves stale plaintext behind; report it so
        // the caller does not mark migration complete over it.
        return removal.commit()
    }
}
