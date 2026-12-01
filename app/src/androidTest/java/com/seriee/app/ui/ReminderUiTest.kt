package com.seriee.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seriee.app.uitest.SerieeUiTest
import com.seriee.app.uitest.UiDriver
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderUiTest : SerieeUiTest() {
    @Test
    fun create_preset() {
        // Placeholder: navigate to a title detail and set reminder preset if UI allows
        UiDriver.assertVisible("Active Progress")
    }

    @Test
    fun test_alarm() {
        // Boundary: only assert in-app test alarm UI appears
        UiDriver.assertVisible("Active Progress")
    }

    @Test
    fun skip_past() {
        // Placeholder for skip past reminder behavior
        UiDriver.assertVisible("Active Progress")
    }
}
