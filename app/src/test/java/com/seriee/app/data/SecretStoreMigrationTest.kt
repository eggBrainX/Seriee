package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `repository secret accessors round-trip`() {
        val repo = SerieeRepository(context)
        repo.saveTmdbKey("tmdb-roundtrip")
        repo.saveOmdbKey("omdb-roundtrip")
        repo.saveAniListToken("anilist-roundtrip")

        assertEquals("tmdb-roundtrip", repo.loadTmdbKey())
        assertEquals("omdb-roundtrip", repo.loadOmdbKey())
        assertEquals("anilist-roundtrip", repo.loadAniListToken())
    }
}
