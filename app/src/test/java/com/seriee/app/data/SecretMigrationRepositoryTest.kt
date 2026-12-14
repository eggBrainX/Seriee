package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Secrets saved by older versions as plaintext in `seriee_secrets` stay
 * readable after the store moves to EncryptedSharedPreferences: the
 * repository migrates them on first use (or, where the Keystore is
 * unavailable, keeps reading the plaintext file). Kept in its own class so
 * the repository is the first thing to touch the secrets file in this
 * sandbox.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecretMigrationRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private companion object {
        // Mirrors the repository's private constants for the secrets file.
        const val KEY_TMDB = "tmdb_api_key"
        const val KEY_OMDB = "omdb_api_key"
        const val KEY_ANILIST_TOKEN = "anilist_access_token"
    }

    @Test
    fun `plaintext secrets from older versions stay readable`() {
        // The secret DataStore file and migration marker persist across
        // test classes in this sandbox; reset them so this class really
        // is the first to migrate (target-wins would otherwise keep an
        // earlier class's values over the legacy copy seeded below).
        SecretStore.prefs(context, listOf("tmdb_api_key", "omdb_api_key", "anilist_token"))
            .edit().clear().commit()
        context.getSharedPreferences("seriee_secrets", Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TMDB, "legacy-tmdb")
            .putString(KEY_OMDB, "legacy-omdb")
            .putString(KEY_ANILIST_TOKEN, "legacy-anilist")
            .commit()

        val repo = SerieeRepository(context)

        assertEquals("legacy-tmdb", repo.loadTmdbKey())
        assertEquals("legacy-omdb", repo.loadOmdbKey())
        assertEquals("legacy-anilist", repo.loadAniListToken())
    }
}
