package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #335: user-approved poster hosts are a device-local trust
 * decision. They live in the backup-excluded device-local prefs, and a
 * value left in the backup-eligible settings store by an older version
 * (or restored by Auto Backup) is adopted once and removed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ApprovedPosterHostsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `approved hosts persist device-locally and legacy settings value is adopted once`() {
        val legacy = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)
        legacy.edit()
            .putString("seriee_approved_poster_hosts", "posters.example.org")
            .commit()

        val repo = SerieeRepository(context)
        assertEquals(setOf("posters.example.org"), repo.loadApprovedPosterHosts())
        // Adopted out of the settings store, so it stops transferring.
        assertFalse(legacy.contains("seriee_approved_poster_hosts"))

        repo.saveApprovedPosterHosts(setOf("a.example.org", "b.example.org"))
        assertEquals(
            setOf("a.example.org", "b.example.org"),
            SerieeRepository(context).loadApprovedPosterHosts()
        )
    }
}
