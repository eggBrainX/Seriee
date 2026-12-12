package com.seriee.app.ui

import androidx.biometric.BiometricManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue #346: one biometric prompt at a time (rapid Unlock taps and the
 * disable-lock switch must not stack prompts), and the device credential is
 * only offered — and promised in copy — on API 30+.
 */
class AppLockPromptGuardTest {

    @After
    fun releaseGuard() {
        AppLock.endPrompt()
    }

    @Test
    fun secondPromptIsRejectedWhileFirstInFlight() {
        assertTrue(AppLock.tryBeginPrompt())
        assertTrue(AppLock.isPromptInFlight())
        assertFalse(AppLock.tryBeginPrompt())
        assertFalse(AppLock.tryBeginPrompt())
    }

    @Test
    fun guardReleasesForNextPrompt() {
        assertTrue(AppLock.tryBeginPrompt())
        AppLock.endPrompt()
        assertFalse(AppLock.isPromptInFlight())
        assertTrue(AppLock.tryBeginPrompt())
    }

    @Test
    fun deviceCredentialOnlyFromApi30() {
        assertFalse(AppLock.deviceCredentialAllowed(28))
        assertFalse(AppLock.deviceCredentialAllowed(29))
        assertTrue(AppLock.deviceCredentialAllowed(30))
        assertTrue(AppLock.deviceCredentialAllowed(34))
    }

    @Test
    fun authenticatorsMatchApiLevel() {
        assertEquals(
            BiometricManager.Authenticators.BIOMETRIC_STRONG,
            AppLock.authenticatorsFor(29)
        )
        assertEquals(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            AppLock.authenticatorsFor(30)
        )
    }
}
