package com.seriee.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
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
 * into the encrypted store and the plaintext entries are removed. Encrypted
 * entries are stored under encrypted key names, so the migration is
 * idempotent — a later run simply finds no plaintext entries left.
 *
 * If the encrypted store cannot be created on a device (Keystore
 * unavailable or corrupted), the plaintext file is used as-is so nobody
 * loses access to keys they already entered.
 */
internal object SecretStore {

    private const val PREFS_NAME = "seriee_secrets"

    /**
     * Resolved stores, keyed by the plaintext prefs object — the same
     * pattern as the repository's write-behind state, so tests that create
     * a fresh application never see each other's store.
     */
    private val resolved = WeakHashMap<SharedPreferences, SharedPreferences>()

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
            // their own keys.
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
     */
    internal fun migratePlaintextSecrets(
        plain: SharedPreferences,
        target: SharedPreferences,
        keys: List<String>
    ) {
        val pending = keys.mapNotNull { key ->
            plain.getString(key, null)?.let { key to it }
        }
        if (pending.isEmpty()) return
        val editor = target.edit()
        var wrote = false
        for ((key, value) in pending) {
            if (target.getString(key, null) == null) {
                editor.putString(key, value)
                wrote = true
            }
        }
        if (wrote) editor.apply()
        plain.edit().apply {
            for ((key, _) in pending) remove(key)
        }.apply()
    }
}
