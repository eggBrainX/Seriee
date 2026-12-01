package com.seriee.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seriee.app.uitest.SerieeUiTest
import com.seriee.app.uitest.UiDriver
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingUiTest : SerieeUiTest() {
    override val autoDismissOnboarding: Boolean = false

    @Test
    fun onboarding_first_run() {
        UiDriver.assertVisible("Welcome to Seriee")
    }

    @Test
    fun onboarding_skip_persists() {
        UiDriver.assertVisible("Welcome to Seriee")
        UiDriver.tap(UiDriver.waitForNode("text", "Skip"))
        UiDriver.assertVisible("Progress")
    }
}
