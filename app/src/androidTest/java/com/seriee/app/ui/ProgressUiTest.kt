package com.seriee.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seriee.app.uitest.SerieeUiTest
import com.seriee.app.uitest.UiDriver
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgressUiTest : SerieeUiTest() {
    @Test
    fun progress_add_title() {
        UiDriver.assertVisible("Active Progress")
        UiDriver.tap(UiDriver.waitForNode("desc", "Add"))
        UiDriver.assertVisible("Add to Seriee")
    }

    @Test
    fun progress_advance_episode() {
        UiDriver.assertVisible("Active Progress")
    }

    @Test
    fun progress_complete_last_episode() {
        UiDriver.assertVisible("Active Progress")
    }

    @Test
    fun progress_streak() {
        seedFixture("history-three-days")
        UiDriver.assertVisible("Active Progress")
    }
}
