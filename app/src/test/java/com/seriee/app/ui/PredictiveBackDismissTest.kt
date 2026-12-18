package com.seriee.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression (device log 2026-12-18): predictive-back dismissal of the
 * media-form sheet crashed with "This input is not added to any
 * dispatcher" because a redundant in-sheet BackHandler disposed the
 * window mid-gesture. The sheet now owns back and this gate decides
 * whether it may hide or must route to the discard confirmation.
 */
class PredictiveBackDismissTest {

    @Test
    fun `clean idle form sheet may hide on back`() {
        assertTrue(mediaSheetCanHide(pickerBusy = false, dirty = false))
    }

    @Test
    fun `dirty form sheet must not hide on back`() {
        assertFalse(mediaSheetCanHide(pickerBusy = false, dirty = true))
    }

    @Test
    fun `busy picker must not hide on back`() {
        assertFalse(mediaSheetCanHide(pickerBusy = true, dirty = false))
        assertFalse(mediaSheetCanHide(pickerBusy = true, dirty = true))
    }
}
