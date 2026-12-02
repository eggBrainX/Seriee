package com.seriee.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seriee.app.uitest.SerieeUiTest
import com.seriee.app.uitest.UiDriver
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaManagementUiTest : SerieeUiTest() {
    @Test
    fun duplicateTitleIsRejected() {
        seedFixture("media-duplicate")
        // Open Add dialog from Progress screen (FAB) or via nav? Usually FAB adds.
        UiDriver.tap(UiDriver.waitForNode("desc", "Add"))
        UiDriver.assertVisible("Add to Seriee")
        // Type the duplicate title into the first text field
        val titleField = UiDriver.waitForNode("class", "android.widget.EditText")
        UiDriver.inputText(titleField, "Test Movie")
        // Hide the IME before scrolling to the dialog's action row.
        device.executeShellCommand("input keyevent 111")
        // Confirm with the dialog's Save button
        UiDriver.tap(UiDriver.scrollToNode("text", "Save"))
        UiDriver.assertVisible("This title is already in your library.")
    }
}
