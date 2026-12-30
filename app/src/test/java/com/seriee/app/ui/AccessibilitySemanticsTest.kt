package com.seriee.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.seriee.app.data.FabStyle
import org.junit.Assert.assertEquals
import org.junit.Before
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
    val composeRule = createComposeRule()

    @Before
    fun freezeClock() {
        // Several controls animate (glass drift, colour springs, the cat's
        // idle loop); semantics assertions must not wait for an idle that
        // never comes under Robolectric.
        composeRule.mainClock.autoAdvance = false
    }

    @Test
    fun filterChip_exposesSelectedStateAndCheckboxRole() {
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
            Role.Checkbox,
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
        // Current Compose test semantics only observe the recomposed state
        // after frames settle on both sides of the clock advance; without
        // these waits the fetch below reads the pre-click tree and reports
        // Collapsed even though the menu opened.
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1_000)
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

        val button = composeRule.onNodeWithContentDescription("Add a title")
        button.assertHasClickAction()
        assertEquals(
            Role.Button,
            button.fetchSemanticsNode().config[SemanticsProperties.Role]
        )
    }

    @Test
    fun catPlusButton_animated_announcesAddAsButton() {
        composeRule.setContent {
            CatPlusButton(modifier = Modifier.size(64.dp), onClick = {})
        }

        val button = composeRule.onNodeWithContentDescription("Add a title")
        button.assertHasClickAction()
        assertEquals(
            Role.Button,
            button.fetchSemanticsNode().config[SemanticsProperties.Role]
        )
    }

    @Test
    fun canvasFabStyle_announcesAddAsButton() {
        composeRule.setContent {
            SerieeAddButton(
                style = FabStyle.Spin,
                modifier = Modifier.size(64.dp),
                onClick = {}
            )
        }

        val button = composeRule.onNodeWithContentDescription("Add a title")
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

        val button = composeRule.onNodeWithContentDescription("Add a title")
        button.assertHasClickAction()
        assertEquals(
            Role.Button,
            button.fetchSemanticsNode().config[SemanticsProperties.Role]
        )
    }

    @Test
    fun starRatingBar_editable_exposesRadioSelectionAndClearHint() {
        composeRule.setContent {
            StarRatingBar(rating = 3, onRatingChange = {})
        }
        composeRule.onNodeWithContentDescription("Rating 3 of 5, selected, tap to clear")
            .assertIsSelected()
            .assertHasClickAction()
        composeRule.onNodeWithContentDescription("Rating 5 of 5")
            .assertIsNotSelected()
    }

    @Test
    fun starRatingBar_readOnly_isSingleNonClickableNode() {
        composeRule.setContent {
            StarRatingBar(rating = 4, onRatingChange = null)
        }
        composeRule.onNodeWithContentDescription("Rating 4 of 5")
            .assertHasNoClickAction()
        composeRule.onNodeWithContentDescription("Rating 1 of 5").assertDoesNotExist()
    }

    @Test
    fun gradientProgressBar_exposesProgressRange() {
        composeRule.setContent {
            GradientProgressBar(fraction = 0.4f)
        }
        val node = composeRule.onNode(
            androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                SemanticsProperties.ProgressBarRangeInfo
            )
        ).fetchSemanticsNode()
        assertEquals(0.4f, node.config[SemanticsProperties.ProgressBarRangeInfo].current, 0.001f)
    }
}
