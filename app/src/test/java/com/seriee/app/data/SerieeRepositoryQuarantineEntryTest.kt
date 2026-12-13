package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #385: per-entry quarantine resolution in the repository —
 * entries are listed from both slots, one entry can be recovered and
 * removed (with its protected Room row) while the rest stay
 * quarantined, and the load issue clears only when nothing remains.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryQuarantineEntryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dao get() = SerieeDatabase.get(context).dao()

    @Before
    fun clearPrefs() {
        context.getSharedPreferences("seriee", Context.MODE_PRIVATE)
            .edit().clear().commit()
        SettingsStore.get(context).prefs.edit().clear().commit()
        dao.items().forEach { dao.deleteItems(listOf(it.id)) }
    }

    private fun row(id: String, payload: String, position: Int) = MediaItemRow(
        id = id, title = "T$id", type = "Series", status = "Watching",
        pinned = false, updatedAt = 1L, position = position, payload = payload,
    )

    @Test
    fun `entries listed and removed one at a time until issue clears`() {
        dao.upsertItems(
            listOf(
                row(
                    "bad1",
                    """{"id":"bad1","title":"Broken One","type":"Banana"}""",
                    position = 0
                ),
                row("bad2", "{not json", position = 1),
            )
        )
        val repo = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), repo.loadItems())
        assertNotNull(repo.loadIssue())

        val entries = repo.quarantineEntries()
        assertEquals(2, entries.size)
        val repairable = entries.first { it.title == "Broken One" }
        assertEquals(QuarantineEntryState.Repairable, repairable.state)
        val rawOnly = entries.first { it.title == null }
        assertEquals(QuarantineEntryState.RawOnly, rawOnly.state)

        // Repair decodes the title with safe defaults.
        val recovered = repo.recoverQuarantineItem(repairable)
        assertNotNull(recovered)
        assertEquals("Broken One", recovered!!.title)
        assertEquals(MediaType.Series, recovered.type)
        assertNull(repo.recoverQuarantineItem(rawOnly))

        // Removing one entry keeps the other quarantined and the issue up,
        // and deletes only that entry's protected Room row.
        assertTrue(repo.removeQuarantineEntry(repairable))
        assertEquals(listOf("bad2"), dao.items().map { it.id })
        assertEquals(1, repo.quarantineEntries().size)
        assertNotNull(repo.loadIssue())

        // Removing the last entry resolves the whole quarantine.
        assertTrue(repo.removeQuarantineEntry(repo.quarantineEntries()[0]))
        assertEquals(emptyList<MediaItemRow>(), dao.items())
        assertTrue(repo.quarantineEntries().isEmpty())
        assertNull(repo.loadIssue())
    }

    @Test
    fun `discarding a raw-only entry first does not resurrect it after restart`() {
        dao.upsertItems(
            listOf(
                row(
                    "bad1",
                    """{"id":"bad1","title":"Broken One","type":"Banana"}""",
                    position = 0
                ),
                row("bad2", "{not json", position = 1),
            )
        )
        val repo = SerieeRepository(context)
        repo.loadItems()

        val rawOnly = repo.quarantineEntries()
            .first { it.state == QuarantineEntryState.RawOnly }
        assertTrue(repo.removeQuarantineEntry(rawOnly))
        // The protected row must go even though no id parses from "{not json".
        assertEquals(listOf("bad1"), dao.items().map { it.id })

        // Restart: the load scan must not re-quarantine the discarded text.
        val fresh = SerieeRepository(context)
        fresh.loadItems()
        val remaining = fresh.quarantineEntries()
        assertEquals(1, remaining.size)
        assertEquals("Broken One", remaining.single().title)
    }

    @Test
    fun `stale entry removal touches nothing`() {
        dao.upsertItems(listOf(row("bad", "{not json", position = 0)))
        val repo = SerieeRepository(context)
        repo.loadItems()
        val entry = repo.quarantineEntries().single()
        val stale = entry.copy(raw = """{"id":"other","title":"Other"}""")
        assertFalse(repo.removeQuarantineEntry(stale))
        assertEquals(1, repo.quarantineEntries().size)
        assertEquals(listOf("bad"), dao.items().map { it.id })
    }

    @Test
    fun `history slot entries are listed and recoverable`() {
        SettingsStore.get(context).prefs.edit()
            .putString(
                "watch_history_corrupt_backup",
                """[{"itemId":"a","title":"Alpha","type":"Series","season":1,"episode":3,"count":1,"watchedAt":1700000000000},{"bogus":true}]"""
            )
            .commit()
        val repo = SerieeRepository(context)
        val entries = repo.quarantineEntries()
            .filter { it.slot == QuarantineSlot.History }
        assertEquals(2, entries.size)
        assertEquals(QuarantineEntryState.Recoverable, entries[0].state)
        assertEquals(QuarantineEntryState.RawOnly, entries[1].state)
        val event = repo.recoverQuarantineEvent(entries[0])
        assertNotNull(event)
        assertEquals("Alpha", event!!.title)
        assertEquals(3, event.episode)
        assertTrue(repo.removeQuarantineEntry(entries[0]))
        assertEquals(
            1,
            repo.quarantineEntries().count { it.slot == QuarantineSlot.History }
        )
    }
}
