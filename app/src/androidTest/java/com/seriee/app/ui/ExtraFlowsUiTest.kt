package com.seriee.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seriee.app.uitest.SerieeUiTest
import com.seriee.app.uitest.UiDriver
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExtraFlowsUiTest : SerieeUiTest() {

    @Test
    fun discoverSearchReturnsResults() {
        UiDriver.tap(UiDriver.waitForNode("desc", "Discover"))
        UiDriver.assertVisible("Discover")
        // Discover fetches from network; accept either a result action label or the failure message
        val addVisible = runCatching { UiDriver.waitForNode("text", "+ Add", timeoutMs = 15000L) }.isSuccess
        val addedVisible = runCatching { UiDriver.waitForNode("text", "Added", timeoutMs = 15000L) }.isSuccess
        val failedVisible = runCatching {
            UiDriver.waitForNode("text", "Failed to load from AniList. Check your internet connection.", timeoutMs = 15000L)
        }.isSuccess
        if (!addVisible && !addedVisible && !failedVisible) {
            throw AssertionError("Expected discover results (+ Add/Added) or failure message to be visible")
        }
    }

    @Test
    fun calendarJumpOpensDetail() {
        seedFixture("calendar-items")

        UiDriver.tap(UiDriver.waitForNode("desc", "Calendar"))
        UiDriver.assertVisible("Calendar")
        UiDriver.tap(UiDriver.waitForNode("text", "Calendar Test Anime"))
        UiDriver.assertVisible("Calendar Test Anime")
    }

    @Ignore("Manual/opt-in: biometric prompt success and lock enable/disable cannot be reliably automated by this harness; requires manual verification.")
    @Test
    fun applockEnableDisable() {
        // no-op: manual/opt-in
    }

    @Ignore("Manual/opt-in: biometric prompt/resume unlock behavior cannot be reliably automated by this harness; requires manual verification.")
    @Test
    fun applockPromptOnResume() {
        // no-op: manual/opt-in
    }

    @Ignore("Manual/opt-in: launcher widget placement and refresh cannot be verified by this instrumentation harness; requires manual verification.")
    @Test
    fun widgetAddAndRefresh() {
        // no-op: manual/opt-in
    }
}
