package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Startup-path guarantees: constructing the repository must not resolve
 * the secret store (Keystore lookup + blocking DataStore read) — that
 * cost belongs to the first actual API-key use — and the startup path
 * shares one repository instance. Kept in its own class so this sandbox
 * is the first to touch the secrets file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `secret store resolves on first key use, not at construction`() {
        // The secret DataStore file and migration marker persist across
        // test classes in this sandbox; reset them so this class really
        // is the first to migrate (target-wins would otherwise keep an
        // earlier class's values over the legacy copy seeded below).
        SecretStore.prefs(context, listOf("tmdb_api_key", "omdb_api_key", "anilist_token"))
            .edit().clear().commit()
        val plain = context.getSharedPreferences("seriee_secrets", Context.MODE_PRIVATE)
        plain.edit().putString("tmdb_api_key", "legacy-tmdb").commit()

        val repo = SerieeRepository(context)

        // Construction alone must not migrate (or otherwise touch) the
        // legacy secrets file: the plaintext entry is still sitting there.
        assertEquals("legacy-tmdb", plain.getString("tmdb_api_key", null))

        // First actual use resolves the store and migrates as before.
        assertEquals("legacy-tmdb", repo.loadTmdbKey())
        // The plaintext-fallback check resolves the store too, so the
        // API-key settings warning can never read a stale "false".
        repo.secretStorePlaintextFallback()
    }

    @Test
    fun `shared returns one instance for the startup path`() {
        val first = SerieeRepository.shared(context)
        val second = SerieeRepository.shared(context)
        assertSame(first, second)
    }
}
