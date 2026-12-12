package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The biometric app-lock flag defaults to off and persists through the repository. */
@RunWith(RobolectricTestRunner::class)
// Robolectric runs tests on targetSdk (36) by default, but SDK 36 needs Java 21
// while CI runs Java 17; pin to SDK 35 (needs Java 17). The flag under test is
// plain SharedPreferences persistence, so the runtime SDK is irrelevant here.
@Config(sdk = [35])
class AppLockPreferenceTest {

    @Test
    fun appLockDefaultsToOffAndPersists() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SerieeRepository(context)

        assertFalse(repo.loadAppLock())

        repo.saveAppLock(true)
        assertTrue(repo.loadAppLock())

        repo.saveAppLock(false)
        assertFalse(repo.loadAppLock())
    }

    @Test
    fun legacySettingsFlagIsAdoptedOnceIntoDeviceLocalPrefs() {
        // #337: a flag restored into the backup-eligible settings
        // store is adopted once and removed, so it stops transferring.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val legacy = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)
        legacy.edit().putBoolean("seriee_app_lock", true).commit()

        val repo = SerieeRepository(context)
        assertTrue(repo.loadAppLock())
        assertFalse(legacy.contains("seriee_app_lock"))

        repo.saveAppLock(false)
        assertFalse(SerieeRepository(context).loadAppLock())
    }

    @Test
    fun widgetLaunchTokenIsStableAndVerifiable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SerieeRepository(context)
        val token = repo.widgetLaunchToken()
        assertTrue(token.isNotBlank())
        assertTrue(repo.isWidgetLaunchToken(token))
        assertFalse(repo.isWidgetLaunchToken("spoofed"))
        assertFalse(repo.isWidgetLaunchToken(null))
        // Stable across repository instances (widget PendingIntents
        // created earlier must keep working).
        assertTrue(SerieeRepository(context).isWidgetLaunchToken(token))
    }
}
