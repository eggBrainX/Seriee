package com.seriee.app.uitest

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SeededStateUiTest : SerieeUiTest() {
    @Test
    fun seededHistoryShowsStreak() {
        seedFixture("history-three-days")
        UiDriver.assertVisible("Daily streak")
        UiDriver.assertVisible("3 days")
    }
}
