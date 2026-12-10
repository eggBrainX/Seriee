package com.seriee.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.seriee.app.BuildConfig
import java.util.Collections
import java.util.WeakHashMap

/**
 * Backing store for the user's API keys and AniList token.
 *
 * The secrets live in the `seriee_secrets` preferences file, wrapped in
 * [EncryptedSharedPreferences] so the values are encrypted at rest with a
 * key held in the Android Keystore. The file name is unchanged, so the
 * existing Auto Backup / device-transfer exclusions in
 * res/xml/backup_rules.xml and res/xml/data_extraction_rules.xml keep
 * applying.
 *
 * One-time migration: values written by older versions sit in the file as
 * plaintext under their literal key names. On first use they are copied
 * into the encrypted store and the plaintext entries are removed. Both
 * steps use synchronous `commit()` — the encrypted write must be durable
 * before the plaintext entries are dropped, so a crash mid-migration can
 * neither lose a secret nor leave the migration half-applied. Encrypted
 * entries are stored under encrypted key names, so the migration is
 * idempotent — a later run simply finds no plaintext entries left.
 *
 * If the encrypted store cannot be created on a device (Keystore
 * unavailable or corrupted), the plaintext file is used as-is so nobody
 * loses access to keys they already entered. That fallback is recorded
 * ([isPlaintextFallback]) and surfaced as a warning in the API-key
 * settings rather than happening silently.
 */
internal object SecretStore {

    private const val PREFS_NAME = "seriee_secrets"
    private const val TAG = "SecretStore"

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
            resolved.getOrPut(plain) { create(appContext, plain, keys) }
        }
    }

    private fun create(
        appContext: Context,
        plain: SharedPreferences,
        keys: List<String>
    ): SharedPreferences {
        val encrypted = try {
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
            // Keystore/encrypted store unavailable on this device: keep the
            // existing plaintext store rather than locking the user out of
            // their own keys. Debug builds note the fallback in logcat
            // (exception type only — never key names or values) so the
            // failure stays diagnosable.
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "Encrypted store unavailable (${e.javaClass.simpleName}); using plaintext store")
            }
            markPlaintextFallback(plain)
            return plain
        }
        migratePlaintextSecrets(plain, encrypted, keys)
        return encrypted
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
