package com.seriee.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.seriee.app.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Loading rows for the Library tools (episode folder scan, screenshot
 * import, library health): TalkBack semantics, palette-driven colours
 * and the English/Indonesian strings behind them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class ToolLoadingProgressTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun freezeClock() {
        composeRule.mainClock.autoAdvance = false
    }

    private fun palette(
        primary: Color,
        chip: Color,
        isLight: Boolean,
        isGlass: Boolean = false,
        isLiquidGlass: Boolean = false,
        isNeoBrutalist: Boolean = false,
        isMetro: Boolean = false,
        isCyber: Boolean = false,
        hasBackdropPhoto: Boolean = false,
    ) = SeriePalette(
        bg = if (isLight) Color.White else Color.Black,
        card = chip,
        surface = chip,
        elevated = chip,
        chip = chip,
        border = chip,
        primary = primary,
        accent = primary,
        accentSoft = primary.copy(alpha = 0.16f),
        text = if (isLight) Color.Black else Color.White,
        muted = Color.Gray,
        success = Color.Green,
        warning = Color.Yellow,
        danger = Color.Red,
        info = primary,
        reminder = Color.Yellow,
        star = Color.Yellow,
        isLight = isLight,
        isGlass = isGlass,
        isLiquidGlass = isLiquidGlass,
        isNeoBrutalist = isNeoBrutalist,
        isMetro = isMetro,
        isCyber = isCyber,
        hasBackdropPhoto = hasBackdropPhoto,
    )

    @Test
    fun fraction_isClampedAndSafeForEmptyTotals() {
        assertEquals(0f, toolProgressFraction(0, 0), 0.001f)
        assertEquals(0f, toolProgressFraction(3, 0), 0.001f)
        assertEquals(0.25f, toolProgressFraction(1, 4), 0.001f)
        assertEquals(1f, toolProgressFraction(9, 4), 0.001f)
        assertEquals(0f, toolProgressFraction(-2, 4), 0.001f)
    }

    @Test
    fun determinate_announcesStageCountAndRangeToTalkBack() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPalette provides palette(Color(0xFF7C3AED), Color(0xFF221133), false)
            ) {
                ToolDeterminateProgress(label = "Matching files…", done = 3, total = 10)
            }
        }
        val node = composeRule.onNodeWithContentDescription("Matching files… 3 / 10")
            .fetchSemanticsNode()
        assertEquals(
            LiveRegionMode.Polite,
            node.config[SemanticsProperties.LiveRegion]
        )
        val range = node.config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(3f, range.current, 0.001f)
        assertEquals(0f, range.range.start, 0.001f)
        assertEquals(10f, range.range.endInclusive, 0.001f)
    }

    @Test
    fun determinate_clampsOverrunCounts() {
        composeRule.setContent {
            ToolDeterminateProgress(label = "Matching titles…", done = 12, total = 10)
        }
        val node = composeRule.onNodeWithContentDescription("Matching titles… 10 / 10")
            .fetchSemanticsNode()
        assertEquals(
            10f,
            node.config[SemanticsProperties.ProgressBarRangeInfo].current,
            0.001f
        )
    }

    @Test
    fun indeterminate_announcesStageAsPoliteLiveRegion() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPalette provides palette(Color(0xFF0F766E), Color(0xFFE6FFFA), true)
            ) {
                ToolIndeterminateProgress(label = "Checking again…", small = true)
            }
        }
        val node = composeRule.onNodeWithContentDescription("Checking again…")
            .fetchSemanticsNode()
        assertEquals(
            LiveRegionMode.Polite,
            node.config[SemanticsProperties.LiveRegion]
        )
    }

    @Test
    fun styleAndShape_followActiveTheme() {
        val metro = palette(Color.Cyan, Color.DarkGray, false, isMetro = true)
        val cyber = palette(Color.Cyan, Color.DarkGray, false, isCyber = true)
        val neo = palette(Color.Yellow, Color.White, true, isNeoBrutalist = true)
        val liquid = palette(Color.Blue, Color.DarkGray, false,
            isGlass = true, isLiquidGlass = true)
        val frost = palette(Color.Gray, Color.DarkGray, false, isGlass = true)
        val classic = palette(Color.Blue, Color.DarkGray, false)
        assertEquals(ToolLoadingStyle.Metro, toolLoadingStyle(metro))
        assertEquals(ToolLoadingStyle.Cyber, toolLoadingStyle(cyber))
        assertEquals(ToolLoadingStyle.NeoBrutalist, toolLoadingStyle(neo))
        assertEquals(ToolLoadingStyle.LiquidGlass, toolLoadingStyle(liquid))
        assertEquals(ToolLoadingStyle.FrostGlass, toolLoadingStyle(frost))
        assertEquals(ToolLoadingStyle.Classic, toolLoadingStyle(classic))
        // Metro square, Cyber chamfer (cut corners), others rounded.
        assertEquals(RectangleShape, toolLoadingShape(ToolLoadingStyle.Metro))
        assertEquals(
            "CutCornerShape",
            toolLoadingShape(ToolLoadingStyle.Cyber)::class.simpleName
        )
        assertEquals(
            "RoundedCornerShape",
            toolLoadingShape(ToolLoadingStyle.LiquidGlass)::class.simpleName
        )
        // Solid accent slabs for Metro/Cyber/Neo, AA token for Frost/Classic.
        assertEquals(Color.Cyan, toolLoadingBarColor(metro))
        assertEquals(Color.Cyan, toolLoadingBarColor(cyber))
        assertEquals(Color.Yellow, toolLoadingBarColor(neo))
        assertEquals(frost.primaryForeground, toolLoadingBarColor(frost))
        assertEquals(classic.primaryForeground, toolLoadingBarColor(classic))
    }

    @Test
    fun trackColor_getsAlphaFloorOverCustomBackground() {
        val photo = palette(
            Color.Blue, Color.White.copy(alpha = 0.2f), false,
            isGlass = true, isLiquidGlass = true, hasBackdropPhoto = true
        )
        assertTrue(toolLoadingTrackColor(photo).alpha >= 0.92f)
        val plain = palette(Color.Blue, Color.DarkGray, false)
        assertEquals(Color.DarkGray, toolLoadingTrackColor(plain))
    }

    @Test
    fun everyThemeStyle_rendersProgressWithSemantics() {
        val palettes = listOf(
            palette(Color.Cyan, Color.DarkGray, false, isMetro = true),
            palette(Color.Cyan, Color.DarkGray, false, isCyber = true),
            palette(Color.Yellow, Color.White, true, isNeoBrutalist = true),
            palette(Color.Blue, Color.DarkGray, false,
                isGlass = true, isLiquidGlass = true),
            palette(Color.Gray, Color.DarkGray, false, isGlass = true),
            palette(Color.Blue, Color.DarkGray, false,
                hasBackdropPhoto = true),
        )
        composeRule.setContent {
            Column {
                palettes.forEachIndexed { index, palette ->
                    CompositionLocalProvider(LocalPalette provides palette) {
                        ToolDeterminateProgress(
                            label = "Matching files… $index", done = index, total = 10
                        )
                        ToolIndeterminateProgress(label = "Checking again… $index")
                    }
                }
            }
        }
        palettes.indices.forEach { index ->
            val node = composeRule
                .onNodeWithContentDescription("Matching files… $index $index / 10")
                .fetchSemanticsNode()
            assertEquals(
                index.toFloat(),
                node.config[SemanticsProperties.ProgressBarRangeInfo].current,
                0.001f
            )
            composeRule.onNodeWithContentDescription("Checking again… $index")
                .fetchSemanticsNode()
        }
    }

    @Test
    fun reduceMotion_rendersFrozenProgressWithSemantics() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPalette provides palette(
                    Color.Blue, Color.DarkGray, false,
                    isGlass = true, isLiquidGlass = true
                ),
                LocalReduceMotion provides true,
            ) {
                Column {
                    ToolDeterminateProgress(label = "Matching titles…", done = 3, total = 10)
                    ToolIndeterminateProgress(label = "Preparing image…")
                }
            }
        }
        composeRule.onNodeWithContentDescription("Matching titles… 3 / 10")
            .fetchSemanticsNode()
        composeRule.onNodeWithContentDescription("Preparing image…")
            .fetchSemanticsNode()
    }

    @Test
    fun toolLoadingStrings_existInEnglishAndIndonesian() {
        val app = RuntimeEnvironment.getApplication()
        fun stringsFor(locale: Locale): Map<Int, String> {
            val config = Configuration(app.resources.configuration)
            config.setLocale(locale)
            val localized = app.createConfigurationContext(config)
            return listOf(
                R.string.folder_scan_matching,
                R.string.screenshot_import_decoding,
                R.string.screenshot_import_stop,
                R.string.screenshot_import_stopping,
                R.string.screenshot_import_stopped,
                R.string.health_rescanning,
                R.string.health_repairing,
                R.string.changelog_103,
            ).associateWith { localized.getString(it) }
        }
        val en = stringsFor(Locale.ENGLISH)
        // values-in is the legacy Indonesian qualifier.
        val id = stringsFor(Locale("in"))
        en.values.forEach { assertTrue(it.isNotBlank()) }
        id.values.forEach { assertTrue(it.isNotBlank()) }
        assertEquals("Stop", en[R.string.screenshot_import_stop])
        assertEquals("Berhenti", id[R.string.screenshot_import_stop])
        assertNotEquals(
            en[R.string.folder_scan_matching],
            id[R.string.folder_scan_matching]
        )
        assertNotEquals(
            en[R.string.health_rescanning],
            id[R.string.health_rescanning]
        )
        // Formatted strings keep their placeholder in both locales.
        val enTitle = app.createConfigurationContext(
            Configuration(app.resources.configuration).apply { setLocale(Locale.ENGLISH) }
        ).getString(R.string.screenshot_import_matching_title, "Moonlit Harbor")
        val idTitle = app.createConfigurationContext(
            Configuration(app.resources.configuration).apply { setLocale(Locale("in")) }
        ).getString(R.string.screenshot_import_matching_title, "Moonlit Harbor")
        assertTrue(enTitle.contains("Moonlit Harbor"))
        assertTrue(idTitle.contains("Moonlit Harbor"))
    }
}
