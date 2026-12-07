package com.seriee.app

import com.seriee.app.data.StartTab

/**
 * Pure policy deciding which pager page a cold start opens on (issue #110).
 *
 * The pager's `tab` state in SerieeApp is `rememberSaveable`, so after
 * process death the saved-state restore revives the page that was open when
 * the process died and the `vm.initialTabIndex()` initializer never runs —
 * a configured fixed start tab was silently overridden by the restored
 * page. The policy is consulted exactly once per process start (see
 * SerieeViewModel.consumeColdStartPage), which is what keeps it from
 * fighting ordinary in-session navigation or configuration-change
 * restores: both happen inside one process lifetime, after the one shot
 * has been spent.
 */
object StartTabRestorePolicy {

    /**
     * The page a cold start must jump to, or null to keep the page the
     * saved-state restore produced. A fixed start tab wins over a differing
     * restored page; [StartTab.LastUsed] defers to the restored page, which
     * is the last visited tab by construction, and no jump is needed when
     * the restore already landed on the fixed tab.
     */
    fun coldStartPage(startTab: StartTab, restoredPage: Int): Int? =
        if (startTab == StartTab.LastUsed || startTab.page == restoredPage) null else startTab.page
}
