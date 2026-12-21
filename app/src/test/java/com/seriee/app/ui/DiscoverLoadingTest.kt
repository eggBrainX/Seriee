package com.seriee.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.SeasonalChartProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Progressive Discover loading: cold-start skeleton + stage text,
 * honest partial-load counts, and the Data Saver deferred state —
 * TalkBack semantics and palette tokens, in English.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class DiscoverLoadingTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun freezeClock() {
        composeRule.mainClock.autoAdvance = false
    }

    @Test
    fun skeleton_announcesStageTextAsOneNode() {
        composeRule.setContent {
            DiscoverLoadingSkeleton(stageText = "Loading from AniList…", grid = true)
        }
        composeRule.onNodeWithContentDescription("Loading from AniList…").assertExists()
    }

    @Test
    fun skeleton_rendersUnderEveryPalette() {
        // Skeleton placeholders are palette tokens (chip on bg, muted
        // stage text): every style/mode must render and announce, and
        // the placeholder token must stay distinguishable from the
        // background it sits on.
        for (style in AppThemeStyle.entries) {
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                val palette = resolvePalette(mode, style)
                // A themed placeholder reads through its fill, its
                // border/glass edge, or (Metro) its accent — at least
                // one must separate from the background. (Frost's
                // matte chip alone is intentionally near-bg; its
                // glass edge carries it.)
                val separation = maxOf(
                    contrastRatio(palette.chip.compositeOver(palette.bg), palette.bg),
                    contrastRatio(palette.border.compositeOver(palette.bg), palette.bg),
                    contrastRatio(palette.primary, palette.bg),
                )
                assertTrue(
                    "$style/$mode skeleton placeholder invisible on bg ($separation)",
                    separation > 1.2f
                )
            }
        }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPalette provides resolvePalette(AppThemeMode.Dark, AppThemeStyle.Cyber)
            ) {
                DiscoverLoadingSkeleton(stageText = "Loading from AniList…", grid = false)
            }
        }
        composeRule.onNodeWithContentDescription("Loading from AniList…").assertExists()
    }

    @Test
    fun loadingPlaceholderStyle_followsActiveTheme() {
        // Egi's rule: loading takes the active theme's form — Metro
        // accent squares, Cyber chamfer neon, Neo thick border,
        // Glass/Liquid/Frost glass, matte otherwise.
        assertEquals(
            LoadingPlaceholderStyle.MetroAccent,
            loadingPlaceholderStyle(resolvePalette(AppThemeMode.Dark, AppThemeStyle.Metro))
        )
        assertEquals(
            LoadingPlaceholderStyle.CyberPanel,
            loadingPlaceholderStyle(resolvePalette(AppThemeMode.Dark, AppThemeStyle.Cyber))
        )
        assertEquals(
            LoadingPlaceholderStyle.NeoBorder,
            loadingPlaceholderStyle(resolvePalette(AppThemeMode.Light, AppThemeStyle.NeoBrutalism))
        )
        assertEquals(
            LoadingPlaceholderStyle.Glass,
            loadingPlaceholderStyle(resolvePalette(AppThemeMode.Dark, AppThemeStyle.Liquid))
        )
        assertEquals(
            LoadingPlaceholderStyle.Glass,
            loadingPlaceholderStyle(resolvePalette(AppThemeMode.Light, AppThemeStyle.Frost))
        )
        assertEquals(
            LoadingPlaceholderStyle.Matte,
            loadingPlaceholderStyle(resolvePalette(AppThemeMode.Dark, AppThemeStyle.Classic))
        )
    }

    @Test
    fun skeletonBannerAndBar_renderUnderEveryThemeAndReduceMotion() {
        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                Column {
                    for (style in AppThemeStyle.entries) {
                        CompositionLocalProvider(
                            LocalPalette provides resolvePalette(AppThemeMode.Dark, style)
                        ) {
                            DiscoverLoadingSkeleton(
                                stageText = "Loading $style",
                                grid = style == AppThemeStyle.Metro
                            )
                            LoadingMoreBanner(
                                SeasonalChartProgress(50, 187, 1, true)
                            )
                            SerieeThemedLinearProgress()
                        }
                    }
                }
            }
        }
        for (style in AppThemeStyle.entries) {
            composeRule.onNodeWithContentDescription("Loading $style").assertExists()
        }
    }

    @Test
    fun loadingMoreBanner_showsHonestCount() {
        composeRule.setContent {
            LoadingMoreBanner(
                SeasonalChartProgress(loadedCount = 50, totalCount = 187, page = 1, hasMore = true)
            )
        }
        composeRule.onNodeWithText("Loaded 50 of 187 titles — loading more…").assertExists()
    }

    @Test
    fun loadingMoreBanner_withoutTotalStillCounts() {
        composeRule.setContent {
            LoadingMoreBanner(
                SeasonalChartProgress(loadedCount = 50, totalCount = null, page = 1, hasMore = true)
            )
        }
        composeRule.onNodeWithText("Loaded 50 titles — loading more…").assertExists()
    }

    @Test
    fun dataSaverDeferred_explainsItselfWithLoadNow() {
        var refreshed = false
        composeRule.setContent {
            DiscoverScreen(
                list = emptyList(),
                padding = PaddingValues(0.dp),
                onAddFromMetadata = {},
                mode = 0,
                onModeChange = {},
                results = emptyList(),
                loading = false,
                failed = false,
                onLoad = {},
                onRefresh = { refreshed = true },
                listState = LazyListState(),
                discoverDeferred = true,
            )
        }
        // Not the misleading empty-feed copy.
        composeRule.onNodeWithText("Paused by Data Saver").assertExists()
        composeRule.onNodeWithText("Nothing to discover yet").assertDoesNotExist()
        composeRule.onNode(hasClickAction() and hasAnyDescendant(hasText("Load now")))
            .assertHasClickAction()
            .performClick()
        assertEquals(true, refreshed)
    }

    @Test
    fun coldStartLoading_showsSkeletonStageNotEmptyState() {
        composeRule.setContent {
            DiscoverScreen(
                list = emptyList(),
                padding = PaddingValues(0.dp),
                onAddFromMetadata = {},
                mode = 0,
                onModeChange = {},
                results = emptyList(),
                loading = true,
                failed = false,
                onLoad = {},
                onRefresh = {},
                listState = LazyListState(),
            )
        }
        composeRule.onNodeWithContentDescription("Loading from AniList…").assertExists()
        composeRule.onNodeWithText("Nothing to discover yet").assertDoesNotExist()
    }
}

/** Same loading copy in Indonesian (values-in). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "in-w412dp-h915dp-xxhdpi")
class DiscoverLoadingIndonesianTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun freezeClock() {
        composeRule.mainClock.autoAdvance = false
    }

    @Test
    fun loadingMoreBanner_indonesianCount() {
        composeRule.setContent {
            LoadingMoreBanner(
                SeasonalChartProgress(loadedCount = 50, totalCount = 187, page = 1, hasMore = true)
            )
        }
        composeRule.onNodeWithText("Terambil 50 dari 187 judul — memuat sisanya…").assertExists()
    }

    @Test
    fun dataSaverDeferred_indonesianCopy() {
        composeRule.setContent {
            DiscoverScreen(
                list = emptyList(),
                padding = PaddingValues(0.dp),
                onAddFromMetadata = {},
                mode = 0,
                onModeChange = {},
                results = emptyList(),
                loading = false,
                failed = false,
                onLoad = {},
                onRefresh = {},
                listState = LazyListState(),
                discoverDeferred = true,
            )
        }
        composeRule.onNodeWithText("Ditunda Hemat Data").assertExists()
        composeRule.onNode(hasClickAction() and hasAnyDescendant(hasText("Muat sekarang"))).assertHasClickAction()
    }
}
