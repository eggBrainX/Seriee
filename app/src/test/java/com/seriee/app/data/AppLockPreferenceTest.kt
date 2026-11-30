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
}
