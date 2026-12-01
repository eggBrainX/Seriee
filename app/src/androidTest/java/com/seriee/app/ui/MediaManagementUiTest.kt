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
        // Type the duplicate title
        val titleField = UiDriver.waitForNode("text", "Title")
        UiDriver.inputText(titleField, "Test Movie")
        // Try to save/add (button text may vary; try common labels)
        // Common labels: "Add", "Save"
        try {
            UiDriver.tap(UiDriver.waitForNode("text", "Add", 2000))
        } catch (_: AssertionError) {
            UiDriver.tap(UiDriver.waitForNode("text", "Save", 2000))
        }
        UiDriver.assertVisible("This title is already in your library.")
    }
}
