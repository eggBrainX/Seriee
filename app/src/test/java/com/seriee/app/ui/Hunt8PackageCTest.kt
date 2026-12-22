package com.seriee.app.ui

import com.seriee.app.PENDING_DELETE_UNDO_WINDOW_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hunt round 8 package C state rules that live in UI-owned holders:
 * migration apply superseded-session recovery (C7) and the delete
 * Undo window the ViewModel timer enforces (D2).
 */
class Hunt8PackageCTest {

    @Test
    fun supersededMigrationApplyStillClearsApplying() {
        val state = MigrationUiState(CoroutineScope(Dispatchers.Unconfined))
        val applying = state.sessions.newSession()
        applying.applying = true
        state.applying = true
        state.step = MigrationStep.ReceiveApply
        assertTrue(state.busy)

        // A newer session supersedes the applying one before its
        // callback lands: the result is dropped, but applying/busy
        // must clear or the sheet can never be dismissed (C7).
        state.sessions.newSession()
        assertFalse(state.finishApply(applying))
        assertFalse(applying.applying)
        assertFalse(state.applying)

        // The current session's callback reports as current.
        val current = state.sessions.current!!
        current.applying = true
        state.applying = true
        assertTrue(state.finishApply(current))
        assertFalse(state.applying)
        assertFalse(current.applying)
    }

    @Test
    fun deleteUndoWindowMatchesSnackbarLongDuration() {
        // The ViewModel expiry timer (D2) ends the Undo offer on the
        // same schedule the Long snackbar would have, even when
        // rotation destroys the snackbar first.
        assertEquals(10_000L, PENDING_DELETE_UNDO_WINDOW_MS)
    }
}
