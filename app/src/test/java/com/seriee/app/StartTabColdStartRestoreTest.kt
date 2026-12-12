package com.seriee.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.StartTab
import com.seriee.app.data.WatchStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Process-death regression tests for the fixed start tab (issue #110).
 *
 * [StartTabRestorePolicyTest] covers the pure policy, but the bug lived in
 * the wiring: after process death `rememberSaveable` revives the tab that
 * was open when the process died, and only the one-shot cold-start effect
 * in SerieeApp (backed by [SerieeViewModel.consumeColdStartPage]) makes a
 * configured fixed start tab win over that restored page. These tests
 * render the real MainActivity, navigate away from the fixed tab, then
 * simulate process death — the ViewModel store is cleared (a fresh
 * ViewModel, so the one shot is unspent) while the activity is recreated
 * with its saved instance state (so `tab` and the pager page are restored
 * exactly as after a real process death).
 *
 * The observable is the persisted last-visited tab: SerieeApp reports every
 * settled tab through `noteTabVisited`, and `tab` is continuously re-synced
 * from the pager's current page, so the last tab the repository ends up
 * with is the page the pager actually settled on. Deleting the cold-start
 * effect from SerieeApp leaves the restored page in place and these tests
 * fail; the Progress and Library cases also cross-check the visible screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class StartTabColdStartRestoreTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val repo: SerieeRepository
        get() = SerieeRepository(RuntimeEnvironment.getApplication())

    /**
     * Same AndroidViewModelFactory singleton reset as MainActivityLaunchTest:
     * without it, ViewModels created after a store clear can keep reading
     * the previous test's application context.
     */
    @Before
    fun resetCachedViewModelFactory() {
        clearAndroidViewModelFactorySingleton()
    }

    @After
    fun clearCachedViewModelFactory() {
        clearAndroidViewModelFactorySingleton()
    }

    private fun clearAndroidViewModelFactorySingleton() {
        runCatching {
            val factoryClass = ViewModelProvider.AndroidViewModelFactory::class.java
            val field = listOf("_instance", "sInstance")
                .mapNotNull { name -> runCatching { factoryClass.getDeclaredField(name) }.getOrNull() }
                .firstOrNull()
                ?: return
            field.isAccessible = true
            field.set(null, null)
        }
    }

    private fun seed() {
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveItems(
            listOf(
                MediaItem(
                    id = "restore-1",
                    title = "Restore Show",
                    type = MediaType.Series,
                    status = WatchStatus.Watching,
                    poster = "",
                    season = 1,
                    currentEp = 1,
                    totalEp = 8
                )
            )
        )
    }

    /**
     * Process-death simulation: clearing the ViewModel store makes the
     * recreated activity build a brand-new [SerieeViewModel] (its cold-start
     * one shot unspent), while `recreate()` restores the saved instance
     * state, reviving `tab` and the pager page from "when the process died".
     */
    private fun simulateProcessDeath() {
        composeRule.runOnUiThread { composeRule.activity.viewModelStore.clear() }
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        awaitDataLoaded()
    }

    private fun awaitDataLoaded() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            ViewModelProvider(composeRule.activity)[SerieeViewModel::class.java].isLoaded &&
                // Splash consumes touches now (#345); wait it out instead
                // of tapping through it.
                composeRule.onAllNodesWithContentDescription("Seriee")
                    .fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun navTagFor(page: Int): String = when (page) {
        0 -> "nav_tab_progress"
        1 -> "nav_tab_library"
        2 -> "nav_tab_insights"
        3 -> "nav_tab_calendar"
        else -> "nav_tab_discover"
    }

    /** Waits until the pager's settled page has been reported to the repository. */
    private fun awaitSettledPage(page: Int) {
        composeRule.waitUntil(timeoutMillis = 5_000) { repo.loadLastTab() == page }
        composeRule.waitForIdle()
        assertEquals(page, repo.loadLastTab())
    }

    private fun goToPage(page: Int) {
        composeRule.onNodeWithTag(navTagFor(page)).performClick()
        awaitSettledPage(page)
    }

    @Test
    fun processDeath_fixedStartTab_overridesTheRestoredPage_forEveryFixedTab() {
        seed()
        val fixedTabs = listOf(
            StartTab.Progress, StartTab.Library, StartTab.Insights,
            StartTab.Calendar, StartTab.Discover
        )
        for (fixed in fixedTabs) {
            repo.saveStartTab(fixed)
            // Fresh ViewModel reads the new setting; the cold start must land
            // on the fixed tab even though a different page was restored.
            simulateProcessDeath()
            awaitSettledPage(fixed.page)

            // Use the app, ending on a page that is not the fixed tab.
            val away = (fixed.page + 2) % 5
            goToPage(away)

            // Process death: saved state revives `away`, the fixed tab wins.
            simulateProcessDeath()
            awaitSettledPage(fixed.page)
            when (fixed) {
                StartTab.Progress ->
                    composeRule.onNodeWithTag("progress_list").assertIsDisplayed()
                StartTab.Library ->
                    composeRule.onNodeWithTag("library-filter-type").assertIsDisplayed()
                else -> Unit
            }
        }
    }

    @Test
    fun processDeath_lastUsed_keepsTheRestoredPage() {
        seed()
        repo.saveStartTab(StartTab.LastUsed)
        repo.saveLastTab(0)
        simulateProcessDeath()
        awaitSettledPage(0)

        goToPage(1)
        simulateProcessDeath()
        // No override in LastUsed mode: the restored Library page stays, and
        // the Library screen is what is actually on screen.
        awaitSettledPage(1)
        composeRule.onNodeWithTag("library-filter-type").assertIsDisplayed()
    }

    @Test
    fun processDeath_restoredPageAlreadyOnTheFixedTab_staysPut() {
        seed()
        repo.saveStartTab(StartTab.Calendar)
        simulateProcessDeath()
        awaitSettledPage(StartTab.Calendar.page)

        // The restore revives Calendar, which already is the fixed tab: the
        // override must be a no-op and the app stays on Calendar.
        simulateProcessDeath()
        awaitSettledPage(StartTab.Calendar.page)
    }
}
