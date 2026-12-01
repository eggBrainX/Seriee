package com.seriee.app.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FrameworkSmokeUiTest : SerieeUiTest() {
    @Test
    fun launchesAndShowsTabs() {
        UiDriver.assertVisible("Progress")
        UiDriver.assertVisible("Library")
        UiDriver.assertVisible("Insights")
    }
}
