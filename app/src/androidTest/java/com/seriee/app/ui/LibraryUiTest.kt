package com.seriee.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seriee.app.uitest.SerieeUiTest
import com.seriee.app.uitest.UiDriver
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryUiTest : SerieeUiTest() {
    @Test
    fun library_search() {
        UiDriver.tap(UiDriver.waitForNode("desc", "Library"))
        UiDriver.assertVisible("All Types")
    }
}
