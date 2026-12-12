package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #197: API keys saved by versions <= 0.2.7 in the backed-up
 * `seriee` prefs file move into the secret store on first use. A key
 * already in the secret store wins over the legacy copy, and the legacy
 * entries are cleaned up either way. Kept in its own class so the
 * repository is the first thing to touch the secrets file in this
 * sandbox.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LegacyKeyMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private companion object {
        // Mirrors the repository's private constants.
        const val KEY_TMDB = "tmdb_api_key"
        const val KEY_OMDB = "omdb_api_key"
        const val KEY_ANILIST_TOKEN = "anilist_access_token"
    }

    @Test
    fun `legacy keys migrate without overwriting a saved secret`() {
        // OMDb already has a (newer) secret; TMDB only exists as legacy.
        context.getSharedPreferences("seriee_secrets", Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_OMDB, "current-omdb")
            .commit()
        val legacy = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)
        legacy.edit()
            .putString(KEY_TMDB, "legacy-tmdb")
            .putString(KEY_OMDB, "legacy-omdb-old")
            .putString(KEY_ANILIST_TOKEN, "legacy-token")
            .commit()

        val repo = SerieeRepository(context)

        assertEquals("legacy-tmdb", repo.loadTmdbKey())
        assertEquals("current-omdb", repo.loadOmdbKey())
        assertNull(legacy.getString(KEY_TMDB, null))
        assertNull(legacy.getString(KEY_OMDB, null))
        // #333: the AniList token migrates too, and no secret is left
        // in the backup-eligible settings snapshot.
        assertEquals("legacy-token", repo.loadAniListToken())
        assertNull(legacy.getString(KEY_ANILIST_TOKEN, null))
    }
}
