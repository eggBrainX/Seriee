package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The biometric app-lock flag defaults to off and persists through the repository. */
@RunWith(RobolectricTestRunner::class)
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
