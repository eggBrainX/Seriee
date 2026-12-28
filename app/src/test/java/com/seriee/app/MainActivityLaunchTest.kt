package com.seriee.app

import android.view.WindowManager
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchStatus
import com.seriee.app.ui.MetroState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    /**
     * Robolectric gives every test method its own [android.app.Application], but
     * [ViewModelProvider.AndroidViewModelFactory] caches the first application it
     * ever saw in a static singleton. Without clearing it, ViewModels in later
     * tests read shared preferences from the previous test's (now stale)
     * application context, so seeded data appears to be missing.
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
            // Field name varies across Lifecycle versions (`_instance` in 2.8.x,
            // `sInstance` in older releases).
            val field = listOf("_instance", "sInstance")
                .mapNotNull { name -> runCatching { factoryClass.getDeclaredField(name) }.getOrNull() }
                .firstOrNull()
                ?: return
            field.isAccessible = true
            field.set(null, null)
        }
    }

    @Test
    fun coldStart_rendersWithoutCrash() {
        composeRule.waitForIdle()
        awaitDataLoaded()
    }

    private fun recreateFresh() {
        composeRule.runOnUiThread { composeRule.activity.viewModelStore.clear() }
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        awaitDataLoaded()
    }

    /** The library now loads on a background thread; wait until the UI has it. */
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

    @Test
    fun switchAllTabsAndOpenAddDialog_rendersWithoutCrash() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveItems(
            listOf(
                MediaItem(
                    id = "item-1",
                    title = "Arcane",
                    type = MediaType.Series,
                    status = WatchStatus.Watching,
                    poster = "",
                    season = 1,
                    currentEp = 3,
                    totalEp = 9,
                    rating = 5,
                    tags = listOf("Action", "Sci-Fi")
                ),
                MediaItem(
                    id = "item-2",
                    title = "Dune",
                    type = MediaType.Movie,
                    status = WatchStatus.ComingSoon,
                    poster = "",
                    releaseDate = System.currentTimeMillis() + 86_400_000L
                )
            )
        )
        recreateFresh()

        // Open item detail sheet
        composeRule.onNodeWithTag("progress_list").performScrollToNode(hasText("Arcane"))
        composeRule.onAllNodesWithText("Arcane").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(context.getString(R.string.close)).performClick()
        composeRule.waitForIdle()

        // Switch through all pager tabs
        composeRule.onNodeWithTag("nav_tab_library").performClick()
        composeRule.waitForIdle()

        // The old Grid/List quick buttons are gone; the single cycling
        // view button covers every mode (tap cycles, long-press picks).
        composeRule.onAllNodesWithTag("library-view-grid").assertCountEquals(0)
        composeRule.onAllNodesWithTag("library-view-list").assertCountEquals(0)

        // Toolbar order (Egi): View left, gap, then Dice, Tools, Share
        // right-aligned in that order.
        fun leftOf(tag: String) =
            composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.left
        val viewLeft = leftOf("library-view-cycle")
        val diceLeft = leftOf("library-spin")
        val toolsLeft = leftOf("library-tools")
        val shareLeft = leftOf("library-share")
        assert(viewLeft < diceLeft && diceLeft < toolsLeft && toolsLeft < shareLeft) {
            "Toolbar order must be View | Dice | Tools | Share, got " +
                "$viewLeft/$diceLeft/$toolsLeft/$shareLeft"
        }

        composeRule.onNodeWithTag("library-view-cycle").performClick()
        composeRule.waitForIdle()

        // Tools dropdown holds the moved tools, labelled, including the
        // continue-watching reminder with its current value.
        composeRule.onNodeWithTag("library-tools").performClick()
        composeRule.waitForIdle()
        for (tag in listOf(
            "library-countdown-widget", "library-import-collection",
            "library-scan-folder", "library-watch-together", "library-health",
            "library-continue-reminder"
        )) {
            composeRule.onAllNodesWithTag(tag).assertCountEquals(1)
        }
        // Continue-watching reminder opens its clear settings dialog
        // with the fictional-title example notification.
        composeRule.onNodeWithTag("library-continue-reminder").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(
            context.getString(R.string.continue_reminder_example_title)
        ).onFirst().assertExists()
        composeRule.onAllNodesWithText(
            context.getString(R.string.settings_stale_reminder_days)
        ).onFirst().assertExists()
        composeRule.onNodeWithText(context.getString(R.string.close)).performClick()
        composeRule.waitForIdle()

        // Opening a tool closes the dropdown and shows its dialog.
        composeRule.onNodeWithTag("library-tools").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library-countdown-widget").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_insights").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_progress").performClick()
        composeRule.waitForIdle()

        // Open Add Media bottom sheet
        composeRule.onNodeWithTag("nav_tab_add").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun allThemeStylesAndModes_renderWithoutCrash() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveItems(
            listOf(
                MediaItem(
                    id = "t-1",
                    title = "Severance",
                    type = MediaType.Series,
                    status = WatchStatus.Watching,
                    poster = "",
                    season = 1,
                    currentEp = 4,
                    totalEp = 9
                )
            )
        )

        for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
            for (style in AppThemeStyle.entries) {
                repo.saveTheme(mode, style)
                recreateFresh()
            }
        }
    }

    @Test
    fun overflowMenuAndDialogs_renderWithoutCrash() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        recreateFresh()

        // Open overflow menu -> Backup & Restore
        composeRule.onNodeWithContentDescription(context.getString(R.string.more_options)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings-list")
            .performScrollToNode(hasText(context.getString(R.string.backup_restore)))
        composeRule.onNodeWithText(context.getString(R.string.backup_restore)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(context.getString(R.string.close)).performClick()
        composeRule.waitForIdle()

        // Import moved to the Library toolbar (#532); Settings search
        // routing to it is covered by SettingsSearchTest.
        composeRule.onNodeWithTag("nav_tab_library").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library-tools").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library-import-collection").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(context.getString(R.string.close)).performClick()
        composeRule.waitForIdle()

        // Open overflow menu -> API Keys
        composeRule.onNodeWithContentDescription(context.getString(R.string.more_options)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings-list")
            .performScrollToNode(hasText(context.getString(R.string.api_keys)))
        composeRule.onNodeWithText(context.getString(R.string.api_keys)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(context.getString(R.string.close)).performClick()
        composeRule.waitForIdle()

        // Open overflow menu -> About
        composeRule.onNodeWithContentDescription(context.getString(R.string.more_options)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings-list")
            .performScrollToNode(hasText(context.getString(R.string.about_title)))
        composeRule.onNodeWithText(context.getString(R.string.about_title)).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun overflowMenuThemePages_measureInsideDropdownWithoutCrash() {
        val context = RuntimeEnvironment.getApplication()
        SerieeRepository(context).saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        recreateFresh()

        // Theme lives behind its own top-bar button, not the overflow menu.
        composeRule.onNodeWithContentDescription(context.getString(R.string.theme)).performClick()
        composeRule.waitForIdle()

        // The dropdown measures its content with intrinsic sizes, so anything
        // built on SubcomposeLayout (e.g. BoxWithConstraints) inside it crashes.
        // Switching the compact segmented control re-measures the pill.
        // The mode labels are visible text (System / Light / Dark).
        composeRule.onNodeWithText(context.getString(AppThemeMode.Dark.labelRes)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(AppThemeMode.System.labelRes)).performClick()
        composeRule.waitForIdle()

        // Picking Custom opens its inline accordion panel; the studio
        // entry inside the panel opens the full-screen Theme Studio.
        composeRule.onNodeWithText(context.getString(AppThemeStyle.Custom.labelRes)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lookfeel-list")
            .performScrollToNode(hasText(context.getString(R.string.theme_customize)))
        composeRule.onNodeWithText(context.getString(R.string.theme_customize)).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun metroStyle_rendersEveryTabAndShowsAccentPicker() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveTheme(AppThemeMode.Dark, AppThemeStyle.Metro)
        recreateFresh()

        assertTrue(MetroState.active)
        listOf(
            "nav_tab_library", "nav_tab_insights",
            "nav_tab_discover", "nav_tab_progress"
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag).performClick()
            composeRule.waitForIdle()
        }

        // The theme popup shows the twenty-colour accent picker for Metro.
        composeRule.onNodeWithContentDescription(context.getString(R.string.theme)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.theme_metro_accent)).assertExists()
    }

    @Test
    fun duplicateAndBlankIdsInRepository_areSanitizedBeforeLazyListComposition() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)

        val arr = JSONArray()
        arr.put(JSONObject().apply {
            put("id", "dup-id")
            put("title", "Show One")
            put("status", "Watching")
            put("totalEp", 0)
        })
        arr.put(JSONObject().apply {
            put("id", "dup-id")
            put("title", "Show Duplicate")
            put("status", "Watching")
        })
        arr.put(JSONObject().apply {
            put("id", "")
            put("title", "Blank Id Show")
            put("status", "Watching")
        })
        val payload = JSONObject().apply { put("items", arr) }.toString()
        val parsed = repo.importBackupJson(payload)
        assertEquals(2, parsed.items.size)
        assertTrue(parsed.items.all { it.id.isNotBlank() && it.totalEp >= 1 })

        repo.saveItems(parsed.items)
        recreateFresh()
        composeRule.onNodeWithTag("progress_list").performScrollToNode(hasText("Show One"))
        composeRule.onAllNodesWithText("Show One").onFirst().assertExists()
    }

    // -- FLAG_SECURE regression coverage (issue #99) ------------------------
    // MainActivity holds WindowManager.LayoutParams.FLAG_SECURE exactly
    // while the biometric app lock switch is on, via a LaunchedEffect on
    // vm.appLockEnabled. These tests drive the real activity and read the
    // real window flags: deleting that effect must fail them.

    private fun serieeViewModel(): SerieeViewModel =
        ViewModelProvider(composeRule.activity)[SerieeViewModel::class.java]

    private fun hasWindowFlag(flag: Int): Boolean =
        composeRule.activity.window.attributes.flags and flag != 0

    @Test
    fun flagSecure_appliedOnLaunchWhenAppLockPersistedOn() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveAppLock(true)
        recreateFresh()

        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))
    }

    @Test
    fun flagSecure_absentOnLaunchWhenAppLockPersistedOff() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveAppLock(false)
        recreateFresh()

        assertFalse(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))
    }

    @Test
    fun flagSecure_followsAppLockToggleSymmetrically() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveAppLock(false)
        recreateFresh()
        assertFalse(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))

        composeRule.runOnUiThread { serieeViewModel().setAppLockEnabled(true) }
        composeRule.waitForIdle()
        assertTrue(repo.loadAppLock())
        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))

        composeRule.runOnUiThread { serieeViewModel().setAppLockEnabled(false) }
        composeRule.waitForIdle()
        assertFalse(repo.loadAppLock())
        assertFalse(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))
    }

    @Test
    fun flagSecure_heldInLockedAndUnlockedStates() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveAppLock(true)
        recreateFresh()

        // A fresh ViewModel starts locked (_appUnlocked = false), so the flag
        // must already be up while the lock gate is the visible state.
        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))

        composeRule.runOnUiThread { serieeViewModel().setAppUnlocked(true) }
        composeRule.waitForIdle()
        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))

        composeRule.runOnUiThread { serieeViewModel().setAppUnlocked(false) }
        composeRule.waitForIdle()
        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))
    }

    // -- App-lock gate composition (issue #172) ---------------------------
    // While locked, SerieeApp must compose ONLY the gate: the main UI
    // (and its screen-internal dialogs/popups and semantics tree) must
    // not exist underneath, or TalkBack/popups can reach it.

    /** Makes canAuthenticate report success so the gate stays locked. */
    private fun stubBiometricAvailable() {
        val context = RuntimeEnvironment.getApplication()
        val manager = context.getSystemService(android.hardware.biometrics.BiometricManager::class.java)
        val shadow: Any = org.robolectric.shadow.api.Shadow.extract(manager)
        // ShadowBiometricManager's setter name has varied; try the known ones.
        val setter = listOf("setCanAuthenticateResult", "setCanAuthenticate")
            .firstNotNullOfOrNull { name ->
                runCatching {
                    (shadow as Any).javaClass.getMethod(name, Int::class.javaPrimitiveType)
                }.getOrNull()
            }
        setter?.invoke(shadow, android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS)
    }

    @Test
    fun lockedGate_mainContentIsNotComposedUnderneath() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveItems(
            listOf(
                MediaItem(
                    id = "locked-1",
                    title = "Locked Secret Show",
                    type = MediaType.Series,
                    status = WatchStatus.Watching,
                    poster = "",
                    season = 1,
                    currentEp = 1,
                    totalEp = 9
                )
            )
        )
        repo.saveAppLock(true)
        stubBiometricAvailable()
        recreateFresh()

        // Gate is up; no library title or navigation exists in semantics.
        composeRule.onNodeWithText(context.getString(R.string.locked_message)).assertExists()
        composeRule.onAllNodesWithText("Locked Secret Show").assertCountEquals(0)
        composeRule.onNodeWithTag("nav_tab_library").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_tab_add").assertDoesNotExist()
        composeRule.onNodeWithTag("fab_search_button").assertDoesNotExist()

        // Unlocking composes the main UI again.
        composeRule.runOnUiThread { serieeViewModel().setAppUnlocked(true) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Locked Secret Show").fetchSemanticsNodes().isNotEmpty()
        }

        // Re-locking disposes it again.
        composeRule.runOnUiThread { serieeViewModel().setAppUnlocked(false) }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Locked Secret Show").assertCountEquals(0)
        composeRule.onNodeWithTag("nav_tab_library").assertDoesNotExist()
    }

    @Test
    fun flagSecure_togglingAppLockPreservesKeepScreenOn() {
        val context = RuntimeEnvironment.getApplication()
        val repo = SerieeRepository(context)
        repo.saveLastSeenVersionCode(BuildConfig.VERSION_CODE)
        repo.saveKeepScreenOn(true)
        repo.saveAppLock(true)
        recreateFresh()

        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))
        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON))

        composeRule.runOnUiThread { serieeViewModel().setAppLockEnabled(false) }
        composeRule.waitForIdle()
        assertFalse(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))
        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON))

        composeRule.runOnUiThread { serieeViewModel().setAppLockEnabled(true) }
        composeRule.waitForIdle()
        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_SECURE))
        assertTrue(hasWindowFlag(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON))
    }
}
