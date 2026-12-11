package com.seriee.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * Task 5: one-time migration from the legacy `seriee` SharedPreferences
 * file into DataStore. Valid values are preserved, a wrong-typed value
 * degrades to the getter's default (the safeGet* contract), absent keys
 * stay absent, the legacy file is cleared only after the copy is durable,
 * and re-running migration is a no-op.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun tempDataStore(): DataStore<Preferences> {
        val dir = Files.createTempDirectory("settings-migration").toFile()
        return PreferenceDataStoreFactory.create(
            corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler {
                emptyPreferences()
            },
        ) { File(dir, "settings.preferences_pb") }
    }

    @Test
    fun `migration preserves values, defaults wrong-typed and absent, clears legacy, and is idempotent`() {
        val legacy = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)
        legacy.edit().clear().commit()
        legacy.edit()
            .putInt("streak_days", 7)
            .putString("seriee_theme_mode", "dark")
            .putBoolean("seriee_grid", false)
            .putString("custom_accent", "blue") // wrong type: Int getter key holding a String
            .commit()

        val dataStore = tempDataStore()
        val store = SettingsStore.createForTest(dataStore, legacy)

        assertEquals(7, store.prefs.safeGetInt("streak_days", 0))
        assertEquals("dark", store.prefs.safeGetString("seriee_theme_mode", null))
        assertEquals(false, store.prefs.safeGetBoolean("seriee_grid", true))
        assertEquals(0xFF3B82F6.toInt(), store.prefs.safeGetInt("custom_accent", 0xFF3B82F6.toInt()))
        assertEquals("", store.prefs.safeGetString("seriee_lang", ""))

        // Legacy file cleared only after the durable copy.
        assertTrue("legacy not cleared: ${legacy.all}", legacy.all.isEmpty())

        // Re-running over the same DataStore is a no-op: migrated values win.
        val rerun = SettingsStore.createForTest(dataStore, legacy)
        assertEquals(7, rerun.prefs.safeGetInt("streak_days", 0))
        assertEquals("dark", rerun.prefs.safeGetString("seriee_theme_mode", null))
    }
}
