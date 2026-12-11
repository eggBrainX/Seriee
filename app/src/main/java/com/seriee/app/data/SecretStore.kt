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
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.seriee.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
 * becomes unavailable: its values are treated as absent, exactly as the
 * old EncryptedSharedPreferences fallback lost access to encrypted
 * entries.
 */
internal object SecretStore {

    private const val PREFS_NAME = "seriee_secrets"
    private const val TAG = "SecretStore"
    private const val KEY_ALIAS = "seriee_secrets_aes256_v2"
    private const val MODE_KEY = "__secrets_mode_v2"
    private const val MODE_ENCRYPTED = "encrypted"
    private const val MODE_PLAIN = "plain"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    @Volatile
    private var secretsDataStore: DataStore<Preferences>? = null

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
                // The legacy file is deleted by migration, so plaintext
                // entries reappearing here mean a crash mid-migration (or
                // a test reseeding the file in a reused sandbox): merge
                // them again instead of serving the stale snapshot.
                val hasPlaintext = keys.any { plain.safeGetString(it, null) != null }
                if (hasPlaintext) migrateLegacy(appContext, plain, keys, existing)
                existing
            } else {
                resolved.getOrPut(plain) { create(appContext, plain, keys) }
            }
        }
    }

    private fun dataStore(context: Context): DataStore<Preferences> {
        secretsDataStore?.let { return it }
        return synchronized(this) {
            secretsDataStore ?: PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            ) {
                File(context.filesDir, "datastore/secrets.preferences_pb").apply {
                    parentFile?.mkdirs()
                }
            }.also { secretsDataStore = it }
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
        val mode = stored[stringPreferencesKey(MODE_KEY)]
        val initial = mutableMapOf<String, Any?>()
        val modeEncrypted = mode == MODE_ENCRYPTED
        if (key != null || mode != MODE_ENCRYPTED) {
            for ((prefKey, value) in stored.asMap()) {
                if (prefKey.name == MODE_KEY) continue
                val raw = value as? String ?: continue
                val decoded = if (key != null && modeEncrypted) {
                    runCatching { decrypt(key, raw) }.getOrNull()
                } else {
                    raw
                }
                if (decoded != null) initial[prefKey.name] = decoded
            }
        } else if (BuildConfig.DEBUG) {
            Log.w(TAG, "Encrypted secrets present but Keystore unavailable; treating them as absent")
        }

        val store = SnapshotSharedPreferences(
            initial = initial,
            persistAsync = { snap ->
                ioScope.launch { runCatching { persistSecrets(dataStore, snap, key) } }
            },
            persistSync = { snap ->
                runCatching { runBlocking { persistSecrets(dataStore, snap, key) }; true }
                    .getOrDefault(false)
            },
        )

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
        if (encryptedValues.isNullOrEmpty() && plainValues.isEmpty()) return

        legacyEncrypted?.let { legacy ->
            migratePlaintextSecrets(legacy, store, keys)
        }
        migratePlaintextSecrets(plain, store, keys)

        // Plaintext entries still present at creation are the newest
        // word on those keys: they predate any DataStore snapshot (or, in
        // tests, were seeded after it), and production deletes the legacy
        // file below so this cannot fire again afterwards. Encrypted
        // values for the same key still win, matching the old precedence.
        val forced = plainValues.filterKeys { it !in encryptedValues.orEmpty() }
        val forceEditor = store.edit()
        var forceWrote = false
        for ((key, value) in forced) {
            if (store.getString(key, null) != value) {
                forceEditor.putString(key, value)
                forceWrote = true
            }
        }
        if (forceWrote) forceEditor.commit()

        val expected = (encryptedValues.orEmpty() + plainValues).keys
        // Encrypted values win over plaintext for the same key.
        val expectedValues = plainValues + encryptedValues.orEmpty()
        if (expected.all { store.getString(it, null) == expectedValues[it] }) {
            appContext.deleteSharedPreferences(PREFS_NAME)
        } else if (BuildConfig.DEBUG) {
            Log.w(TAG, "Legacy secret migration incomplete; legacy file kept for retry")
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

    private suspend fun persistSecrets(
        dataStore: DataStore<Preferences>,
        snapshot: Map<String, Any?>,
        key: SecretKey?,
    ) {
        dataStore.edit { edited ->
            edited.clear()
            for ((entryKey, value) in snapshot) {
                val text = value as? String ?: continue
                edited[stringPreferencesKey(entryKey)] =
                    if (key != null) encrypt(key, text) else text
            }
            edited[stringPreferencesKey(MODE_KEY)] =
                if (key != null) MODE_ENCRYPTED else MODE_PLAIN
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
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

    private fun encrypt(key: SecretKey, plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val combined = cipher.iv + cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(key: SecretKey, encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > GCM_IV_BYTES) { "ciphertext too short" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key,
            GCMParameterSpec(GCM_TAG_BITS, combined.copyOfRange(0, GCM_IV_BYTES)),
        )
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
    internal fun migratePlaintextSecrets(
        plain: SharedPreferences,
        target: SharedPreferences,
        keys: List<String>
    ) {
        val pending = keys.mapNotNull { key ->
            plain.safeGetString(key, null)?.let { key to it }
        }
        if (pending.isEmpty()) return
        val editor = target.edit()
        var wrote = false
        for ((key, value) in pending) {
            if (target.safeGetString(key, null) == null) {
                editor.putString(key, value)
                wrote = true
            }
        }
        if (wrote && !editor.commit()) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "Secret migration commit failed; plaintext entries kept for a later retry")
            }
            return
        }
        val removal = plain.edit()
        for ((key, _) in pending) removal.remove(key)
        removal.commit()
    }
}
