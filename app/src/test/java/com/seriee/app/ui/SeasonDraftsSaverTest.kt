package com.seriee.app.ui

import androidx.compose.runtime.saveable.SaverScope
import com.seriee.app.data.EpisodeFile
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #90: the season drafts in the add/edit sheet are held in saveable
 * state through [SeasonDraftsSaver], so they must survive the JSON
 * round-trip unchanged — that round-trip is what a configuration change or
 * process death does to the form. (Robolectric only for a working org.json.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeasonDraftsSaverTest {

    private val scope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = true
    }

    private fun roundTrip(drafts: MutableList<SeasonDraft>): MutableList<SeasonDraft> {
        val saved = with(SeasonDraftsSaver) { scope.save(drafts) }!!
        return SeasonDraftsSaver.restore(saved)!!
    }

    @Test
    fun `drafts with episode files round-trip unchanged`() {
        val drafts = mutableListOf(
            SeasonDraft(
                number = 1,
                totalEpStr = "12",
                currentEpStr = "3",
                episodes = mapOf(
                    1 to EpisodeFile(1, "content://media/ep%201.mkv", "Ep 1 — “pilot” [1080p].mkv"),
                    2 to EpisodeFile(2, "content://media/ep2.mkv", "第二話.mkv"),
                ),
            ),
            SeasonDraft(number = 2, totalEpStr = "", currentEpStr = "0"),
        )
        assertEquals(drafts, roundTrip(drafts))
    }

    @Test
    fun `empty draft list round-trips`() {
        assertEquals(mutableListOf<SeasonDraft>(), roundTrip(mutableListOf()))
    }

    @Test
    fun `unedited text fields are kept verbatim`() {
        // The draft fields are raw text the user is still typing into; the
        // saver must not trim or reformat them.
        val drafts = mutableListOf(SeasonDraft(3, " 1x ", "abc"))
        assertEquals(drafts, roundTrip(drafts))
    }
}
