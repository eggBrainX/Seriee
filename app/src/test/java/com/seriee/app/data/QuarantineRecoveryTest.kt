package com.seriee.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #385: quarantine entry extraction/removal behind the recovery
 * screen. Strict = has a valid type, lenient title = any title.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuarantineRecoveryTest {

    private fun entries(raw: String?) = QuarantineRecovery.entries(
        QuarantineSlot.Library,
        raw,
        strict = { it.optString("type") in setOf("Series", "Movie") },
        lenientTitle = { it.optString("title").trim().takeIf { t -> t.isNotEmpty() } }
    )

    @Test
    fun `array entries carry title date size and state`() {
        val raw = """[
            {"id":"a","title":"Alpha","type":"Series","updatedAt":1700000000000},
            {"id":"b","title":"Beta","type":"Banana","updatedAt":1700000001000},
            "{not json",
            {"id":"c"}
        ]"""
        val list = entries(raw)
        assertEquals(4, list.size)
        assertEquals("Alpha", list[0].title)
        assertEquals(1700000000000L, list[0].dateMs)
        assertEquals(QuarantineEntryState.Recoverable, list[0].state)
        assertEquals("a", list[0].idHint)
        assertTrue(list[0].sizeBytes > 0)
        assertEquals(QuarantineEntryState.Repairable, list[1].state)
        assertEquals(QuarantineEntryState.RawOnly, list[2].state)
        assertNull(list[2].title)
        assertEquals(QuarantineEntryState.RawOnly, list[3].state)
    }

    @Test
    fun `non-array payload is one whole-slot entry`() {
        val list = entries("""{"id":"x","title":"Solo","type":"Movie"}""")
        assertEquals(1, list.size)
        assertEquals(-1, list[0].index)
        assertEquals("Solo", list[0].title)
        assertNull(QuarantineRecovery.removeEntry(list[0].raw, list[0]))
    }

    @Test
    fun `blank payload has no entries`() {
        assertTrue(entries(null).isEmpty())
        assertTrue(entries("  ").isEmpty())
        assertTrue(entries("[]").isEmpty())
    }

    @Test
    fun `removeEntry removes only the shown entry`() {
        val raw = """[{"id":"a","title":"Alpha","type":"Series"},{"id":"b","title":"Beta","type":"Movie"}]"""
        val list = entries(raw)
        val updated = QuarantineRecovery.removeEntry(raw, list[0])
        val remaining = entries(updated)
        assertEquals(1, remaining.size)
        assertEquals("Beta", remaining[0].title)
        assertNull(QuarantineRecovery.removeEntry(updated, remaining[0]))
    }

    @Test
    fun `removeEntry refuses stale entries`() {
        val raw = """[{"id":"a","title":"Alpha","type":"Series"}]"""
        val stale = entries(
            """[{"id":"z","title":"Zulu","type":"Series"}]"""
        )[0]
        assertEquals(raw, QuarantineRecovery.removeEntry(raw, stale))
        val outOfRange = stale.copy(index = 5)
        assertEquals(raw, QuarantineRecovery.removeEntry(raw, outOfRange))
    }

    @Test
    fun `history entries use watchedAt and itemId`() {
        val raw = """[{"itemId":"a","title":"Alpha","watchedAt":1700000000000}]"""
        val list = QuarantineRecovery.entries(
            QuarantineSlot.History,
            raw,
            strict = { it.optLong("watchedAt") > 0L },
            lenientTitle = { null }
        )
        assertEquals(1, list.size)
        assertEquals(1700000000000L, list[0].dateMs)
        assertEquals("a", list[0].idHint)
        assertEquals(QuarantineEntryState.Recoverable, list[0].state)
        // JSONObject import keeps the strict predicate honest about types.
        assertTrue(JSONObject(raw.removeSurrounding("[", "]")).has("itemId"))
    }
}
