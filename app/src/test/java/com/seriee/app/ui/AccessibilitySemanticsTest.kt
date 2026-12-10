package com.seriee.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.seriee.app.MainActivity
import com.seriee.app.data.FabStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Semantics regression tests for issue #185: selected-state and label/role
 * exposure on the custom controls TalkBack drives (filter chips, dropdowns,
 * and the add-button styles including the cat mascot).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AccessibilitySemanticsTest {

    @get:Rule
    // The app has no ui-test-manifest dependency, so host the composables
    // under test in MainActivity (same harness as MainActivityLaunchTest);
    // setContent replaces the activity content for each test.
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun filterChip_exposesSelectedStateAndTabRole() {
        composeRule.setContent {
            Column {
                FilterChip(label = "Action", selected = true, onClick = {})
                FilterChip(label = "Drama", selected = false, onClick = {})
            }
        }

        composeRule.onNodeWithText("Action")
            .assertIsSelected()
            .assertHasClickAction()
        composeRule.onNodeWithText("Drama")
            .assertIsNotSelected()
            .assertHasClickAction()
        assertEquals(
            Role.Tab,
            composeRule.onNodeWithText("Action").fetchSemanticsNode()
                .config[SemanticsProperties.Role]
        )
    }

    @Test
    fun dropdownField_exposesExpandedStateAndSelectedItem() {
        composeRule.setContent {
            DropdownField(
                label = "",
                valueLabel = "Watching",
                options = listOf("watching" to "Watching", "completed" to "Completed"),
                onSelect = {},
                selectedValue = "watching",
                accessibleLabel = "Status"
            )
        }

        val field = composeRule.onNodeWithContentDescription("Status: Watching")
        field.assertHasClickAction()
        assertEquals(
            Role.DropdownList,
            field.fetchSemanticsNode().config[SemanticsProperties.Role]
        )
        assertEquals(
            "Collapsed",
            field.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        )

        field.performClick()
        composeRule.waitForIdle()

        assertEquals(
            "Expanded",
            composeRule.onNodeWithContentDescription("Status: Watching")
                .fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        )
        // "Watching" also appears as the field value; match on state too.
        composeRule.onNode(hasText("Watching") and isSelected()).assertIsSelected()
        composeRule.onNode(hasText("Completed") and isNotSelected()).assertIsNotSelected()
    }

    @Test
    fun catPlusButton_reduceMotion_announcesAddAsButton() {
        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                CatPlusButton(modifier = Modifier.size(64.dp), onClick = {})
            }
        }

        val button = composeRule.onNodeWithContentDescription("Add")
        button.assertHasClickAction()
        assertEquals(
            Role.Button,
            button.fetchSemanticsNode().config[SemanticsProperties.Role]
        )
    }

    @Test
    fun catPlusButton_animated_announcesAddAsButton() {
        // The idle animation never idles; freeze the test clock instead.
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CatPlusButton(modifier = Modifier.size(64.dp), onClick = {})
        }

        val button = composeRule.onNodeWithContentDescription("Add")
        button.assertHasClickAction()
        assertEquals(
            Role.Button,
            button.fetchSemanticsNode().config[SemanticsProperties.Role]
        )
    }

    @Test
    fun canvasFabStyle_announcesAddAsButton() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SerieeAddButton(
                style = FabStyle.Spin,
                modifier = Modifier.size(64.dp),
                onClick = {}
            )
        }

        val button = composeRule.onNodeWithContentDescription("Add")
        button.assertHasClickAction()
        assertEquals(
            Role.Button,
            button.fetchSemanticsNode().config[SemanticsProperties.Role]
        )
    }

    @Test
    fun classicFabStyle_announcesAddAsButton() {
        composeRule.setContent {
            SerieeAddButton(
                style = FabStyle.Classic,
                modifier = Modifier.size(64.dp),
                onClick = {}
            )
        }

        val button = composeRule.onNodeWithContentDescription("Add")
        button.assertHasClickAction()
        assertEquals(
            Role.Button,
            button.fetchSemanticsNode().config[SemanticsProperties.Role]
        )
    }
}
