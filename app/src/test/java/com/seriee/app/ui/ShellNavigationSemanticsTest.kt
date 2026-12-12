package com.seriee.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for issues #348/#349: hidden chrome leaves the
 * semantics tree, Progress exposes one control set at a time, and the
 * Back ladder closes transient UI before returning to Progress/exiting.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class ShellNavigationSemanticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hiddenFromSemantics_removesSubtreeFromSemanticsTree() {
        composeRule.setContent {
            Box(Modifier.hiddenFromSemantics(hidden = true)) {
                Text(
                    "Schedule",
                    modifier = Modifier.clickable(role = Role.Button) {}
                )
            }
        }
        composeRule.onNodeWithText("Schedule").assertDoesNotExist()
    }

    @Test
    fun hiddenFromSemantics_visible_keepsSubtree() {
        composeRule.setContent {
            Box(Modifier.hiddenFromSemantics(hidden = false)) {
                Text(
                    "Schedule",
                    modifier = Modifier.clickable(role = Role.Button) {}
                )
            }
        }
        composeRule.onNodeWithText("Schedule").assertHasClickAction()
    }

    @Test
    fun progressControls_exactlyOneSetInSemantics() {
        // At the top: strip visible, pill hidden.
        assertFalse(progressStripSemanticsHidden(false, false, false))
        assertTrue(progressPillSemanticsHidden(false, false, false))
        // Scrolled away, nothing open: pill is the visible set.
        assertTrue(progressStripSemanticsHidden(true, false, false))
        assertFalse(progressPillSemanticsHidden(true, false, false))
        // Scrolled away with the pill search open: strip hidden, pill row
        // hidden (the pill search form is the visible set instead).
        assertTrue(progressStripSemanticsHidden(true, false, true))
        assertTrue(progressPillSemanticsHidden(true, false, true))
        // Scrolled away with the strip search field open: strip stays the
        // only set, pill row hidden.
        assertFalse(progressStripSemanticsHidden(true, true, false))
        assertTrue(progressPillSemanticsHidden(true, true, false))
    }

    @Test
    fun shellBackAction_ladder() {
        // Transient UI closes first, on any tab.
        assertEquals(ShellBackAction.CloseTransient, shellBackAction(0, true))
        assertEquals(ShellBackAction.CloseTransient, shellBackAction(1, true))
        assertEquals(ShellBackAction.CloseTransient, shellBackAction(4, true))
        // Non-first tab returns to Progress.
        assertEquals(ShellBackAction.GoToProgress, shellBackAction(1, false))
        assertEquals(ShellBackAction.GoToProgress, shellBackAction(3, false))
        // Progress with nothing open exits (default).
        assertEquals(ShellBackAction.Exit, shellBackAction(0, false))
    }
}
