package com.seriee.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Shell state for [SerieeApp] extracted from the composable (tech-stack
 * Task 4): selected tab, dialog hosting flags, scroll-chrome state, and
 * pager navigation. The saveable group (tab + dialog flags) round-trips
 * through a Saver exactly as the former `rememberSaveable` delegates did;
 * transient chrome state resets on process death just as `remember` did.
 * Effects (pager settle sync, haptics, deep links, lock clearing) stay in
 * the composable and read/write these fields.
 */
internal class SerieeShellCoordinator(
    val pagerState: PagerState,
    private val scope: CoroutineScope,
    private val exceptionHandler: CoroutineExceptionHandler,
    initialTab: Int,
) {
    var tab by mutableIntStateOf(initialTab)
    var showForm by mutableStateOf(false)
    var editingId by mutableStateOf<String?>(null)
    var detailId by mutableStateOf<String?>(null)
    var showBackupRestore by mutableStateOf(false)
    var showApiKeys by mutableStateOf(false)
    var showAbout by mutableStateOf(false)
    var showThemeStudio by mutableStateOf(false)
    var showImport by mutableStateOf(false)
    var showWatchTogether by mutableStateOf(false)
    var showSharedList by mutableStateOf(false)
    var showNotifications by mutableStateOf(false)
    var showLibraryRecovery by mutableStateOf(false)
    // Health check is a transient scan; not part of the saveable group.
    var showLibraryHealth by mutableStateOf(false)
    var showDebugOverlay by mutableStateOf(false)
    var showAutomation by mutableStateOf(false)
    var showSpinWheel by mutableStateOf(false)
    // Calendar overlay + unified search (issue #601): full-screen
    // surfaces over the shell, saveable like the other dialog flags so
    // rotation keeps them open.
    var showCalendar by mutableStateOf(false)
    var showUnifiedSearch by mutableStateOf(false)
    // Migration owns live sockets; never restored after process death.
    var showQrMigration by mutableStateOf(false)

    var fabVisible by mutableStateOf(true)
    var topBarVisible by mutableStateOf(true)
    var chromeScrolling by mutableStateOf(false)
    val scrollPulse = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    var tapTargetPage by mutableStateOf<Int?>(null)
    val lastTickPage = mutableIntStateOf(initialTab)
    var bannerHeightPx by mutableIntStateOf(0)

    fun goToTab(index: Int, reduceMotion: Boolean) {
        tab = index
        tapTargetPage = index
        fabVisible = true
        topBarVisible = true
        scope.launch(exceptionHandler) {
            if (reduceMotion) {
                // Reduce motion: land on the tab instantly, no teleport
                // or spring.
                pagerState.scrollToPage(index)
                return@launch
            }
            // Seriee.2 tab motion: teleport beside far targets so heavy
            // intermediate pages are never scrolled through, then spring
            // the last step (and adjacent taps) with the old app's spring
            // (damping 0.85, StiffnessMediumLow) — the recipe that made
            // the 2-tab version feel lag-free.
            val from = pagerState.currentPage
            if (abs(index - from) > 1) {
                pagerState.scrollToPage(if (index > from) index - 1 else index + 1)
            }
            pagerState.animateScrollToPage(
                page = index,
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    companion object {
        /**
         * Builds the Saver for the saveable group. The pager/scope/handler
         * are composition-owned, so the saver captures them at creation.
         * Null ids encode as "" (real ids are UUIDs, never empty) to keep
         * every saved element non-null.
         */
        fun saver(
            pagerState: PagerState,
            scope: CoroutineScope,
            exceptionHandler: CoroutineExceptionHandler,
        ): Saver<SerieeShellCoordinator, List<Any>> = Saver(
            save = { shell ->
                listOf(
                    shell.tab,
                    shell.showForm,
                    shell.editingId.orEmpty(),
                    shell.detailId.orEmpty(),
                    shell.showBackupRestore,
                    shell.showApiKeys,
                    shell.showAbout,
                    shell.showThemeStudio,
                    shell.showImport,
                    shell.showNotifications,
                    shell.showLibraryRecovery,
                    shell.showDebugOverlay,
                    shell.showAutomation,
                    shell.showSpinWheel,
                    shell.showWatchTogether,
                    shell.showSharedList,
                    shell.showCalendar,
                    shell.showUnifiedSearch,
                )
            },
            restore = { saved ->
                // Validate unchecked casts (hunt8 D15): corrupt or
                // downgrade saved state must restore defaults, not
                // crash or land on an out-of-range tab.
                fun boolAt(index: Int): Boolean =
                    saved.getOrNull(index) as? Boolean ?: false
                fun stringAt(index: Int): String? =
                    (saved.getOrNull(index) as? String)?.ifEmpty { null }
                // Four pager pages since issue #601; a tab saved by an
                // older build (4 = Discover) clamps onto Discover.
                val restoredTab =
                    (saved.getOrNull(0) as? Int)?.coerceIn(0, NavMapping.PAGE_COUNT - 1) ?: 0
                SerieeShellCoordinator(
                    pagerState, scope, exceptionHandler, restoredTab
                ).apply {
                    showForm = boolAt(1)
                    editingId = stringAt(2)
                    detailId = stringAt(3)
                    showBackupRestore = boolAt(4)
                    showApiKeys = boolAt(5)
                    showAbout = boolAt(6)
                    showThemeStudio = boolAt(7)
                    showImport = boolAt(8)
                    showNotifications = boolAt(9)
                    showLibraryRecovery = boolAt(10)
                    showDebugOverlay = boolAt(11)
                    // Appended after the original group (#426/#418/#448):
                    // older saved state has none of these and restores closed.
                    showAutomation = saved.getOrNull(12) as? Boolean ?: false
                    showSpinWheel = saved.getOrNull(13) as? Boolean ?: false
                    showWatchTogether = saved.getOrNull(14) as? Boolean ?: false
                    // Hunt5: was missing from the saver, so rotation /
                    // process death closed the SharedList sheet.
                    showSharedList = saved.getOrNull(15) as? Boolean ?: false
                    // Issue #601, appended like the flags above.
                    showCalendar = saved.getOrNull(16) as? Boolean ?: false
                    showUnifiedSearch = saved.getOrNull(17) as? Boolean ?: false
                }
            },
        )
    }
}
