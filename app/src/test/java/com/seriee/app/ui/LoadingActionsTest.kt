package com.seriee.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TalkBack + palette pins for the background-action loading states
 * (issue #536): every placeholder/status is a single polite live region
 * carrying its label, with no click action and no fake progress, and the
 * placeholder label colour clears WCAG AA on the surfaces it sits on in
 * every palette.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class LoadingActionsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun freezeClock() {
        // The spinner animates forever; semantics assertions must not
        // wait for an idle that never comes under Robolectric.
        composeRule.mainClock.autoAdvance = false
    }

    @Test
    fun loadingStatusRow_announcesLabelAsPoliteLiveRegion() {
        composeRule.setContent {
            LoadingStatusRow(label = "Running automation…")
        }
        val node = composeRule.onNodeWithContentDescription("Running automation…")
        node.assertHasNoClickAction()
        assertEquals(
            LiveRegionMode.Polite,
            node.fetchSemanticsNode().config[SemanticsProperties.LiveRegion]
        )
    }

    @Test
    fun qrSkeleton_announcesLabelAsSingleLiveRegion() {
        composeRule.setContent {
            QrSkeletonPlaceholder(label = "Preparing QR code…")
        }
        val node = composeRule.onNodeWithContentDescription("Preparing QR code…")
        node.assertHasNoClickAction()
        assertEquals(
            LiveRegionMode.Polite,
            node.fetchSemanticsNode().config[SemanticsProperties.LiveRegion]
        )
        // No fake determinate progress for indeterminate encoding.
        assertTrue(
            SemanticsProperties.ProgressBarRangeInfo !in node.fetchSemanticsNode().config
        )
    }

    @Test
    fun shareCardSkeleton_announcesLabelAsSingleLiveRegion() {
        composeRule.setContent {
            Column {
                ShareCardSkeleton(label = "Preparing share card…")
            }
        }
        val node = composeRule.onNodeWithContentDescription("Preparing share card…")
        node.assertHasNoClickAction()
        assertEquals(
            LiveRegionMode.Polite,
            node.fetchSemanticsNode().config[SemanticsProperties.LiveRegion]
        )
    }

    @Test
    fun placeholderLabel_clearsAaOnPaletteSurfaces() {
        // The placeholders render palette text on card/chip surfaces;
        // foregroundBackgrounds() is exactly those surfaces composited
        // over the palette stops, so AA there covers every theme.
        for (style in AppThemeStyle.entries) {
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                val p = resolvePalette(mode, style)
                p.foregroundBackgrounds().forEach { background ->
                    val ratio = contrastRatio(p.text, background)
                    assertTrue(
                        "$style/$mode placeholder text: $ratio < 4.5",
                        ratio >= 4.5f
                    )
                    val accentRatio = contrastRatio(p.accentForeground, background)
                    assertTrue(
                        "$style/$mode placeholder spinner: $accentRatio < 4.5",
                        accentRatio >= 4.5f
                    )
                }
            }
        }
    }
}
