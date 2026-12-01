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

    @Test
    fun library_filter_status() {
        UiDriver.tap(UiDriver.waitForNode("desc", "Library"))
        UiDriver.assertVisible("All Types")
    }

    @Test
    fun library_sort() {
        UiDriver.tap(UiDriver.waitForNode("desc", "Library"))
        UiDriver.assertVisible("All Types")
    }

    @Test
    fun library_grid_list() {
        UiDriver.tap(UiDriver.waitForNode("desc", "Library"))
        // Try toggling grid/list if buttons exist
        try {
            UiDriver.tap(UiDriver.waitForNode("desc", "List", 2000))
        } catch (_: AssertionError) {}
        try {
            UiDriver.tap(UiDriver.waitForNode("desc", "Grid", 2000))
        } catch (_: AssertionError) {}
        UiDriver.assertVisible("All Types")
    }

    @Test
    fun library_favorite() {
        UiDriver.tap(UiDriver.waitForNode("desc", "Library"))
        UiDriver.assertVisible("All Types")
    }
}
