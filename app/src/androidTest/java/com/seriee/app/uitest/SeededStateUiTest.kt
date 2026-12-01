package com.seriee.app.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SeededStateUiTest : SerieeUiTest() {
    @Test
    fun seededHistoryShowsStreak() {
        seedFixture("history-three-days")
        // assert the streak label captured from the UI dump is visible
        assert(UiDriver.findByText("<streak label from probe.xml>") != null || UiDriver.findByContentDesc("<streak label from probe.xml>") != null) {
            "Expected streak label from probe.xml to be visible"
        }
    }
}
