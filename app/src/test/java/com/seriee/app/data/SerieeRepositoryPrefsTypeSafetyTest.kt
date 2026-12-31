package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Issue #171: a wrong-typed value under a history/settings preference key
 * (corruption, or a prefs file restored from a version that stored the key
 * with a different type) must degrade to the getter's default instead of
 * throwing ClassCastException during ViewModel construction and
 * crash-looping every launch. The library payload already degraded this
 * way (#88); history and settings now do too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryPrefsTypeSafetyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)

    @Before
    fun clearPrefs() {
        prefs.edit().clear().commit()
    }

    @Test
    fun `wrong-typed history degrades to empty instead of throwing`() {
        prefs.edit().putInt("watch_history_v1", 42).commit()
        assertEquals(emptyList<WatchEvent>(), SerieeRepository(context).loadHistory())
    }

    @Test
    fun `wrong-typed settings degrade to their defaults`() {
        prefs.edit()
            // Int getters holding strings/booleans.
            .putString("streak_days", "seven")
            .putBoolean("best_streak", true)
            .putString("custom_accent", "blue")
            .putString("seriee_ui_scale_percent", "big")
            .putString("seriee_last_tab", "library")
            .putString("weekly_goal_episodes", "many")
            // Boolean getters holding strings/ints.
            .putString("seriee_app_lock", "yes")
            .putString("seriee_hide_status_bar", "no")
            .putInt("seriee_grid", 1)
            .putInt("seriee_haptics_enabled", 0)
            // Long getters holding strings/booleans.
            .putString("last_backup_at", "yesterday")
            .putBoolean("last_auto_backup_at", true)
            // String getters holding ints.
            .putInt("last_watch_day", 20261210)
            .putInt("watch_days", 7)
            .putInt("seriee_theme_mode", 3)
            .putInt("seriee_lang", 9)
            .putInt("auto_backup_folder_uri", 5)
            .putString("seriee_notification_permission_asked", "yes")
            .putString("auto_backup_failure_count", "many")
            .commit()

        val repo = SerieeRepository(context)
        assertEquals(0, repo.loadStreakDays())
        assertEquals(0, repo.loadBestStreak())
        assertEquals(0xFF3B82F6.toInt(), repo.loadCustomAccent())
        assertEquals(100, repo.loadUiScalePercent())
        assertEquals(0, repo.loadLastTab())
        assertEquals(12, repo.loadWeeklyGoal())
        assertFalse(repo.loadAppLock())
        // Defaults that are true must stay true, not collapse to false.
        assertTrue(repo.loadHideStatusBar())
        assertTrue(repo.loadGridView())
        assertTrue(repo.loadHapticsEnabled())
        assertEquals(0L, repo.loadLastBackupAt())
        assertEquals(0L, repo.loadLastAutoBackupAt())
        assertEquals("", repo.loadLastWatchDay())
        assertEquals(emptySet<String>(), repo.loadWatchDays())
        assertEquals(AppThemeMode.System, repo.loadThemeMode())
        assertEquals(AppLanguage.fromTag(""), repo.loadLanguage())
        assertEquals("", repo.loadAutoBackupFolderUri())
        assertFalse(repo.loadNotificationPermissionAsked())
        assertEquals(0, repo.loadAutoBackupFailureCount())
    }

    @Test
    fun `wrong-typed legacy secret keys do not crash repository construction`() {
        // Start from empty secrets: the DataStore secrets file persists
        // across test classes in this sandbox (unlike shadowed prefs).
        SecretStore.prefs(context, listOf("tmdb_api_key", "omdb_api_key"))
            .edit().clear().commit()
        // migrateLegacyKeys() runs in init and reads these from the main
        // prefs file; a wrong type there used to crash before anything else.
        prefs.edit()
            .putInt("tmdb_api_key", 1234)
            .putBoolean("omdb_api_key", true)
            .commit()
        val repo = SerieeRepository(context)
        assertEquals("", repo.loadTmdbKey())
        assertEquals("", repo.loadOmdbKey())
    }

    @Test
    fun `correctly typed values are still read back`() {
        val repo = SerieeRepository(context)
        // Today, not a hardcoded date: sanitize() drops watch days
        // older than the 7-day heat-map window.
        val today = LocalDate.now().toString()
        repo.saveStreak(7, 21, today, setOf(today))
        repo.saveAppLock(true)
        repo.saveUiScalePercent(110)
        repo.saveLastBackupAt(123456789L)

        val fresh = SerieeRepository(context)
        assertEquals(7, fresh.loadStreakDays())
        assertEquals(21, fresh.loadBestStreak())
        assertEquals(today, fresh.loadLastWatchDay())
        assertEquals(setOf(today), fresh.loadWatchDays())
        assertTrue(fresh.loadAppLock())
        assertEquals(110, fresh.loadUiScalePercent())
        assertEquals(123456789L, fresh.loadLastBackupAt())
    }

    @Test
    fun `saving a setting overwrites the wrong-typed value`() {
        prefs.edit().putString("streak_days", "seven").commit()
        val repo = SerieeRepository(context)
        assertEquals(0, repo.loadStreakDays())
        val today = java.time.LocalDate.now().toString()
        repo.saveStreak(1, 1, today, setOf(today))
        assertEquals(1, SerieeRepository(context).loadStreakDays())
    }
}
