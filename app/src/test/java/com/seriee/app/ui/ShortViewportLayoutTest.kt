package com.seriee.app.ui

import com.seriee.app.debug.LogEntry
import com.seriee.app.debug.LogLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Short-viewport layout guards (#340 app-lock gate, #341 Library filter
 * block) and stable debug-log identity (#342).
 */
class ShortViewportLayoutTest {

    @Test
    fun appLockCatCompactsOnShortViewports() {
        // Landscape phone heights.
        assertEquals(80, appLockCatSizeDp(320))
        assertEquals(80, appLockCatSizeDp(359))
        assertEquals(120, appLockCatSizeDp(360))
        assertEquals(120, appLockCatSizeDp(479))
        // Portrait keeps the full-size mascot.
        assertEquals(190, appLockCatSizeDp(480))
        assertEquals(190, appLockCatSizeDp(800))
    }

    @Test
    fun libraryFilterCapLeavesResultsUsableShare() {
        // Landscape: filter block capped well under the viewport so the
        // weight(1f) results / empty-state CTA keep real height.
        assertEquals(198, libraryFilterMaxHeightDp(360))
        assertTrue(libraryFilterMaxHeightDp(360) < 360 - 140)
        assertEquals(220, libraryFilterMaxHeightDp(400))
        // Portrait: cap sits above the block's natural height (no change),
        // and is itself bounded on very tall screens.
        assertEquals(440, libraryFilterMaxHeightDp(800))
        assertEquals(560, libraryFilterMaxHeightDp(1600))
        // Degenerate tiny heights still get a scrollable minimum.
        assertEquals(160, libraryFilterMaxHeightDp(200))
    }

    @Test
    fun debugLogKeyIsStableWhenNewerEntriesArePrepended() {
        val older = LogEntry(1_000L, LogLevel.ERROR, "Sync", "boom", "trace")
        val newer = LogEntry(2_000L, LogLevel.INFO, "Sync", "ok")
        val before = listOf(older).map { debugLogEntryKey(it) }
        val after = listOf(newer, older).map { debugLogEntryKey(it) }
        // The older entry keeps its key (its index changed 0 -> 1).
        assertEquals(before.single(), after[1])
        assertNotEquals(after[0], after[1])
    }

    @Test
    fun debugLogKeyDistinguishesDuplicatesByOccurrence() {
        val entry = LogEntry(1_000L, LogLevel.WARN, "Tag", "same", "trace")
        assertNotEquals(debugLogEntryKey(entry, 0), debugLogEntryKey(entry, 1))
        assertEquals(debugLogEntryKey(entry, 0), debugLogEntryKey(entry.copy(), 0))
    }
}
