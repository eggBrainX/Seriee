package com.seriee.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The one-time migration that moves plaintext secrets into the encrypted
 * store (see SecretStore). The migration decision is exercised here with
 * two plain preferences files standing in for the plaintext source and the
 * encrypted target, so it does not depend on the Android Keystore being
 * available under Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecretStoreMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private companion object {
        // Mirrors the repository's private constants for the secrets file.
        const val KEY_TMDB = "tmdb_api_key"
        const val KEY_OMDB = "omdb_api_key"
        const val KEY_ANILIST_TOKEN = "anilist_access_token"
    }

    private val keys = listOf(
        KEY_TMDB,
        KEY_OMDB,
        KEY_ANILIST_TOKEN
    )

    @Test
    fun `migration copies plaintext secrets and removes the plaintext entries`() {
        val plain = context.getSharedPreferences("secret_test_plain_a", Context.MODE_PRIVATE)
        val target = context.getSharedPreferences("secret_test_target_a", Context.MODE_PRIVATE)
        plain.edit()
            .putString(KEY_TMDB, "tmdb-value")
            .putString(KEY_OMDB, "omdb-value")
            .putString(KEY_ANILIST_TOKEN, "anilist-value")
            .commit()

        SecretStore.migratePlaintextSecrets(plain, target, keys)

        assertEquals("tmdb-value", target.getString(KEY_TMDB, null))
        assertEquals("omdb-value", target.getString(KEY_OMDB, null))
        assertEquals("anilist-value", target.getString(KEY_ANILIST_TOKEN, null))
        assertFalse(plain.contains(KEY_TMDB))
        assertFalse(plain.contains(KEY_OMDB))
        assertFalse(plain.contains(KEY_ANILIST_TOKEN))
    }

    @Test
    fun `migration keeps values already present in the target`() {
        val plain = context.getSharedPreferences("secret_test_plain_b", Context.MODE_PRIVATE)
        val target = context.getSharedPreferences("secret_test_target_b", Context.MODE_PRIVATE)
        target.edit().putString(KEY_TMDB, "newer-tmdb").commit()
        plain.edit()
            .putString(KEY_TMDB, "stale-tmdb")
            .putString(KEY_OMDB, "omdb-value")
            .commit()

        SecretStore.migratePlaintextSecrets(plain, target, keys)

        assertEquals("newer-tmdb", target.getString(KEY_TMDB, null))
        assertEquals("omdb-value", target.getString(KEY_OMDB, null))
        assertFalse(plain.contains(KEY_TMDB))
        assertFalse(plain.contains(KEY_OMDB))
    }

    @Test
    fun `migration keeps plaintext entries when the target commit fails`() {
        val plain = context.getSharedPreferences("secret_test_plain_c", Context.MODE_PRIVATE)
        plain.edit()
            .putString(KEY_TMDB, "tmdb-value")
            .putString(KEY_OMDB, "omdb-value")
            .commit()
        // A target whose durable write fails: commit() reports failure and
        // the buffered values never land (apply() would have hidden this).
        val target = FakeSharedPreferences(commitSucceeds = false)

        SecretStore.migratePlaintextSecrets(plain, target, keys)

        assertEquals("tmdb-value", plain.getString(KEY_TMDB, null))
        assertEquals("omdb-value", plain.getString(KEY_OMDB, null))
        assertFalse(target.contains(KEY_TMDB))
        assertFalse(target.contains(KEY_OMDB))
    }

    @Test
    fun `migration never resurrects a cleared or replaced secret`() {
        val plain = context.getSharedPreferences("secret_test_plain_f", Context.MODE_PRIVATE)
        val target = context.getSharedPreferences("secret_test_target_f", Context.MODE_PRIVATE)
        // Cleared (present-but-empty) and replaced values both win over
        // the stale legacy copy.
        target.edit().putString(KEY_TMDB, "").putString(KEY_OMDB, "replaced").commit()
        plain.edit()
            .putString(KEY_TMDB, "stale-tmdb")
            .putString(KEY_OMDB, "stale-omdb")
            .putString(KEY_ANILIST_TOKEN, "legacy-anilist")
            .commit()

        assertTrue(SecretStore.migratePlaintextSecrets(plain, target, keys))

        assertEquals("", target.getString(KEY_TMDB, null))
        assertEquals("replaced", target.getString(KEY_OMDB, null))
        assertEquals("legacy-anilist", target.getString(KEY_ANILIST_TOKEN, null))
        assertTrue(plain.all.isEmpty())
    }

    @Test
    fun `repository secret accessors round-trip`() {
        val repo = SerieeRepository(context)
        repo.saveTmdbKey("tmdb-roundtrip")
        repo.saveOmdbKey("omdb-roundtrip")
        repo.saveAniListToken("anilist-roundtrip")

        assertEquals("tmdb-roundtrip", repo.loadTmdbKey())
        assertEquals("omdb-roundtrip", repo.loadOmdbKey())
        assertEquals("anilist-roundtrip", repo.loadAniListToken())
    }

    @Test
    fun `plaintext fallback is recorded per prefs file`() {
        // The API-key settings warn from this flag, so it must be set
        // exactly for the store that fell back and no other.
        val fallenBack = context.getSharedPreferences("secret_test_plain_d", Context.MODE_PRIVATE)
        val healthy = context.getSharedPreferences("secret_test_plain_e", Context.MODE_PRIVATE)

        assertFalse(SecretStore.isPlaintextFallback(fallenBack))
        SecretStore.markPlaintextFallback(fallenBack)
        assertTrue(SecretStore.isPlaintextFallback(fallenBack))
        assertFalse(SecretStore.isPlaintextFallback(healthy))
    }
}

/**
 * Minimal in-memory [SharedPreferences] whose editor can be told to fail
 * its durable write, so the migration's commit-failure path is testable
 * without a real Keystore. A failed [SharedPreferences.Editor.commit]
 * applies nothing and returns false, mirroring a durable-write failure.
 */
private class FakeSharedPreferences(
    private val commitSucceeds: Boolean
) : SharedPreferences {

    private val values = mutableMapOf<String, Any?>()

    override fun getAll(): Map<String, *> = values.toMap()
    override fun getString(key: String, defValue: String?): String? =
        values[key] as? String ?: defValue
    override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = defValues
    override fun getInt(key: String, defValue: Int): Int = defValue
    override fun getLong(key: String, defValue: Long): Long = defValue
    override fun getFloat(key: String, defValue: Float): Float = defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = defValue
    override fun contains(key: String): Boolean = values.containsKey(key)
    override fun edit(): SharedPreferences.Editor = Editor()
    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val puts = mutableMapOf<String, Any?>()
        private val removals = mutableSetOf<String>()
        private var clearAll = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor =
            apply { puts[key] = value }
        override fun putStringSet(key: String, values: Set<String>?): SharedPreferences.Editor =
            apply { puts[key] = values }
        override fun putInt(key: String, value: Int): SharedPreferences.Editor =
            apply { puts[key] = value }
        override fun putLong(key: String, value: Long): SharedPreferences.Editor =
            apply { puts[key] = value }
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor =
            apply { puts[key] = value }
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor =
            apply { puts[key] = value }
        override fun remove(key: String): SharedPreferences.Editor =
            apply { removals.add(key) }
        override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

        override fun commit(): Boolean {
            if (!commitSucceeds) return false
            flush()
            return true
        }

        override fun apply() = flush()

        private fun flush() {
            if (clearAll) values.clear()
            values.keys.removeAll(removals)
            values.putAll(puts)
        }
    }
}
