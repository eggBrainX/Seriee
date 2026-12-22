package com.seriee.app.ui

import com.seriee.app.automationActedStillApplies
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.SharedList
import com.seriee.app.data.WatchStatus
import com.seriee.app.restoreDeletedItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hunt round 7 library-state package (issue #555), pure seams. */
class Hunt7LibraryStateTest {

    private fun item(id: String, lists: List<String> = emptyList()) = MediaItem(
        id = id,
        title = "Title $id",
        type = MediaType.Series,
        status = WatchStatus.Watching,
        poster = "posters/$id.jpg",
        lists = lists,
        updatedAt = id.toLongOrNull() ?: 0L,
    )

    // --- Library filter collapse restore ---

    @Test
    fun `fully collapsed restore rebuilds from fraction at new height`() {
        // Rotated: old height 600px fully collapsed, new height 400px.
        assertEquals(400f, restoredFilterCollapsePx(600f, 1f, 400), 0.001f)
    }

    @Test
    fun `partially collapsed restore keeps its fraction`() {
        assertEquals(100f, restoredFilterCollapsePx(300f, 0.25f, 400), 0.001f)
    }

    @Test
    fun `legacy px-only collapsed save restores fully collapsed`() {
        assertEquals(400f, restoredFilterCollapsePx(600f, 0f, 400), 0.001f)
    }

    @Test
    fun `expanded restore stays expanded`() {
        assertEquals(0f, restoredFilterCollapsePx(0f, 0f, 400), 0.001f)
    }

    // --- Sequential delete Undo ---

    @Test
    fun `sequential deletes restore in original order`() {
        val a = item("1"); val b = item("2"); val c = item("3"); val d = item("4")
        // Deleted b (index 1), then c (index 1 of the shrinking list).
        val restored = restoreDeletedItems(
            listOf(a, d),
            listOf(b to 1, c to 1)
        )
        assertEquals(listOf(a, b, c, d), restored)
    }

    @Test
    fun `restore skips titles already back in the library`() {
        val a = item("1"); val b = item("2")
        assertEquals(listOf(a, b), restoreDeletedItems(listOf(a, b), listOf(b to 1)))
    }

    // --- Automation acted guard ---

    @Test
    fun `acted records apply only while pass values still hold`() {
        val changed = item("1").copy(status = WatchStatus.OnHold)
        assertTrue(automationActedStillApplies(listOf(changed, item("2")), listOf(changed)))
        // User edited the title after the pass: their edit wins.
        assertFalse(
            automationActedStillApplies(
                listOf(changed.copy(rating = 5)),
                listOf(changed)
            )
        )
        // Title deleted/restored away: do not record the act.
        assertFalse(automationActedStillApplies(emptyList(), listOf(changed)))
    }

    // --- Shared list over-cap warning data ---

    @Test
    fun `shared list over 500 reports source total for the warning`() {
        val items = (1..600).map { item(it.toString(), lists = listOf("Big")) }
        val payload = SharedList.payloadFor("Big", items)
        assertEquals(500, payload.entries.size)
        assertEquals(600, payload.totalCount)
        val fitted = SharedList.fittedPayload(payload)
        assertEquals(600, fitted.totalCount)
        assertTrue(fitted.entries.size < fitted.totalCount)
    }

    @Test
    fun `shared list under cap reports no truncation`() {
        val items = (1..3).map { item(it.toString(), lists = listOf("Small")) }
        val payload = SharedList.payloadFor("Small", items)
        assertEquals(3, payload.totalCount)
        assertEquals(payload.entries.size, SharedList.fittedPayload(payload).entries.size)
    }
}
