package com.seriee.app.ui

import androidx.biometric.BiometricManager
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Issue #172: the lock gate may fail open only when no credential can ever
 * be presented. Transient canAuthenticate failures must stay locked.
 */
class AppLockAvailabilityTest {

    @Test
    fun successIsAvailable() {
        assertEquals(
            AppLock.Availability.Available,
            AppLock.classify(BiometricManager.BIOMETRIC_SUCCESS)
        )
    }

    @Test
    fun noHardwareAndNoneEnrolledArePermanentlyUnavailable() {
        assertEquals(
            AppLock.Availability.PermanentlyUnavailable,
            AppLock.classify(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE)
        )
        assertEquals(
            AppLock.Availability.PermanentlyUnavailable,
            AppLock.classify(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED)
        )
    }

    @Test
    fun transientFailuresStayLocked() {
        assertEquals(
            AppLock.Availability.TemporarilyUnavailable,
            AppLock.classify(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE)
        )
        assertEquals(
            AppLock.Availability.TemporarilyUnavailable,
            AppLock.classify(BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED)
        )
        // Any other/unknown result must not fail open either.
        assertEquals(
            AppLock.Availability.TemporarilyUnavailable,
            AppLock.classify(Int.MAX_VALUE)
        )
    }
}
