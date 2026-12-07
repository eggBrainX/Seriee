package com.seriee.app

import com.seriee.app.data.StartTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Unit tests for the cold-start start-tab override rule (issue #110). */
class StartTabRestorePolicyTest {

    @Test
    fun fixedStartTabWinsOverADifferentRestoredPage() {
        assertEquals(1, StartTabRestorePolicy.coldStartPage(StartTab.Library, restoredPage = 4))
        assertEquals(0, StartTabRestorePolicy.coldStartPage(StartTab.Progress, restoredPage = 3))
        assertEquals(4, StartTabRestorePolicy.coldStartPage(StartTab.Discover, restoredPage = 0))
    }

    @Test
    fun lastUsedKeepsTheRestoredPage() {
        assertNull(StartTabRestorePolicy.coldStartPage(StartTab.LastUsed, restoredPage = 0))
        assertNull(StartTabRestorePolicy.coldStartPage(StartTab.LastUsed, restoredPage = 4))
    }

    @Test
    fun noJumpWhenTheRestoreAlreadyLandedOnTheFixedTab() {
        assertNull(StartTabRestorePolicy.coldStartPage(StartTab.Calendar, restoredPage = 3))
    }
}
