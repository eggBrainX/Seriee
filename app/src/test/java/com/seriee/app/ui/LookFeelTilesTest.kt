package com.seriee.app.ui

import com.seriee.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Category mapping for the Look & Feel tile panel (#583): every existing
 * control stays in exactly one category, and no category is empty, so the
 * redesign cannot silently drop a setting.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LookFeelTilesTest {

    @Test
    fun everySettingIsInExactlyOneCategory() {
        val grouped = LookFeelCategory.entries.flatMap { lookFeelSettingsIn(it) }
        assertEquals(LookFeelSetting.entries.size, grouped.size)
        assertEquals(LookFeelSetting.entries.toSet(), grouped.toSet())
    }

    @Test
    fun noCategoryIsEmpty() {
        LookFeelCategory.entries.forEach { category ->
            assertTrue(
                "category $category must not be empty",
                lookFeelSettingsIn(category).isNotEmpty()
            )
        }
    }

    @Test
    fun themeControlsStayUnderTheme() {
        assertEquals(
            listOf(
                LookFeelSetting.AppearanceMode,
                LookFeelSetting.ThemeStyle,
                LookFeelSetting.AccentOptions,
                LookFeelSetting.CustomStudio
            ),
            lookFeelSettingsIn(LookFeelCategory.Theme)
        )
    }

    @Test
    fun posterControlsStayUnderPoster() {
        assertEquals(
            listOf(
                LookFeelSetting.PosterAccent,
                LookFeelSetting.AnimatedPoster,
                LookFeelSetting.PosterLanguage
            ),
            lookFeelSettingsIn(LookFeelCategory.Poster)
        )
    }

    @Test
    fun backgroundAndScreenControlsAreGrouped() {
        val settings = lookFeelSettingsIn(LookFeelCategory.BackgroundScreen)
        assertTrue(LookFeelSetting.CustomBackground in settings)
        assertTrue(LookFeelSetting.DisplaySize in settings)
        assertTrue(LookFeelSetting.DataSaver in settings)
        assertTrue(LookFeelSetting.BatterySaverAmoled in settings)
        assertTrue(LookFeelSetting.HideStatusBar in settings)
        assertTrue(LookFeelSetting.HideNavigationBar in settings)
        assertTrue(LookFeelSetting.KeepScreenOn in settings)
    }

    @Test
    fun accessibilityControlsAreGrouped() {
        assertEquals(
            listOf(
                LookFeelSetting.ReduceTransparency,
                LookFeelSetting.ReduceMotion
            ),
            lookFeelSettingsIn(LookFeelCategory.Accessibility)
        )
    }

    @Test
    fun tileStatusLabelFollowsCheckedState() {
        assertEquals(R.string.automation_on, lookFeelTileStatusRes(true))
        assertEquals(R.string.automation_off, lookFeelTileStatusRes(false))
    }

    @Test
    fun themeGridIsCompactThreeColumns() {
        // Device feedback: two-column preview tiles pushed the accent
        // choices a full screen below the style selector.
        assertEquals(3, LOOKFEEL_THEME_COLUMNS)
        assertEquals(48, LOOKFEEL_ACCENT_TOUCH_DP)
    }

    @Test
    fun categoriesHaveDistinctLabels() {
        val labels = LookFeelCategory.entries.map { it.labelRes }
        assertEquals(labels.size, labels.toSet().size)
    }
}
