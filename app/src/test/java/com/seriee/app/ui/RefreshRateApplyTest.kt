package com.seriee.app.ui

import android.app.Activity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RefreshRateApplyTest {

    @Test fun no_120_mode_does_not_throw_and_resets_request() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.window.attributes.preferredRefreshRate = 120f
        // No 120 Hz supported mode on a bare shadow display -> safe no-op, reset to 0.
        activity.applyPreferredRefreshRate()
        assertEquals(0f, activity.window.attributes.preferredRefreshRate, 0f)
    }

    @Test fun disabled_clears_preferred_refresh_rate_request() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.window.attributes.preferredRefreshRate = 120f
        activity.window.attributes.preferredDisplayModeId = 1
        activity.applyPreferredRefreshRate(enabled = false)
        assertEquals(0f, activity.window.attributes.preferredRefreshRate, 0f)
        assertEquals(-1, activity.window.attributes.preferredDisplayModeId)
    }
}
