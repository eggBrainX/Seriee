package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Bounty round 3, package A2: Room data integrity.
 *
 * #274 corrupt Room payload rows are counted, quarantined and protected
 * from write-time deletion; #275 bulk deletes are chunked under SQLite's
 * variable limit and a failed queued flush does not poison later flushes;
 * #277 the legacy import only marks itself done after success, failures
 * are retryable, and corrupt or superseded legacy payloads are
 * quarantined instead of silently discarded.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryDataIntegrityTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)
    private val dao get() = SerieeDatabase.get(context).dao()

    @Before
    fun clearPrefs() {
        prefs.edit().clear().commit()
        SettingsStore.get(context).prefs.edit().clear().commit()
    }

    @After
    fun clearFailureInjector() {
        SerieeRepository.storageFailureInjectorForTest = null
    }

    private fun item(id: String) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = 1, totalEp = 20,
    )

    private fun row(id: String, payload: String, position: Int = 0) = MediaItemRow(
        id = id, title = "T$id", type = "Series", status = "Watching",
        pinned = false, updatedAt = 1L, position = position, payload = payload,
    )

    private fun validPayload(id: String) =
        """{"id":"$id","title":"T$id","type":"Series","status":"Watching","poster":""}"""

    private fun quarantined(): String? =
        SettingsStore.get(context).prefs.getString("seriee_data_corrupt_backup", null)

    private fun quarantinedHistory(): String? =
        SettingsStore.get(context).prefs.getString("watch_history_corrupt_backup", null)

    private fun storedLegacy(key: String): String? =
        SettingsStore.get(context).prefs.getString(key, null)

    // --- #274: corrupt Room rows ---------------------------------------------

    @Test
    fun `corrupt Room row is counted quarantined and survives saves until discard`() {
        dao.upsertItems(
            listOf(
                row("good", validPayload("good"), position = 0),
                row("bad", "{not json", position = 1),
            )
        )
        val repo = SerieeRepository(context)
        assertEquals(listOf("good"), repo.loadItems().map { it.id })
        val issue = repo.loadIssue()
        assertNotNull(issue)
        assertEquals(1, issue!!.skippedEntries)
        assertTrue(issue.quarantinePresent)
        assertTrue(quarantined()!!.contains("{not json"))

        // Deleting the parsed item explicitly works; the corrupt row stays.
        repo.saveItems(emptyList())
        assertEquals(listOf("bad"), dao.items().map { it.id })
        assertNotNull(repo.loadIssue())

        // Only the explicit discard resolution removes it.
        repo.discardQuarantinedData()
        assertEquals(emptyList<MediaItemRow>(), dao.items())
        assertNull(repo.loadIssue())
        assertNull(quarantined())
    }

    @Test
    fun `first save before any load never deletes a corrupt row as stale`() {
        dao.upsertItems(
            listOf(
                row("good", validPayload("good"), position = 0),
                row("bad", """{"id":"bad","type":"Banana"}""", position = 1),
            )
        )
        val repo = SerieeRepository(context)
        // Hunt4: a first save before any load may hold only a partial
        // list, so unseen rows (parsed or corrupt) are never deleted.
        repo.saveItems(emptyList())
        assertEquals(listOf("good", "bad"), dao.items().map { it.id })
        assertEquals(1, repo.loadIssue()?.skippedEntries)
        assertTrue(quarantined()!!.contains("Banana"))
    }

    @Test
    fun `duplicate and mismatched payload ids are skipped and protected`() {
        dao.upsertItems(
            listOf(
                row("a", validPayload("a"), position = 0),
                // Payload id duplicates row a's item.
                row("b", validPayload("a"), position = 1),
                // Payload id does not match the row id at all.
                row("c", validPayload("zzz"), position = 2),
            )
        )
        val repo = SerieeRepository(context)
        assertEquals(listOf("a"), repo.loadItems().map { it.id })
        assertEquals(2, repo.loadIssue()?.skippedEntries)

        repo.saveItems(emptyList())
        assertEquals(setOf("b", "c"), dao.items().map { it.id }.toSet())

        repo.discardQuarantinedData()
        assertEquals(emptyList<MediaItemRow>(), dao.items())
        assertNull(repo.loadIssue())
    }

    @Test
    fun `corrupt row asked for by id surfaces an issue instead of vanishing`() {
        dao.upsertItems(listOf(row("bad", "{broken")))
        val repo = SerieeRepository(context)
        assertNull(repo.loadItem("bad"))
        assertEquals(1, repo.loadIssue()?.skippedEntries)
        assertTrue(quarantined()!!.contains("{broken"))

        // And a later save still cannot delete it.
        repo.saveItems(emptyList())
        assertEquals(listOf("bad"), dao.items().map { it.id })
    }

    @Test
    fun `salvageable corrupt row can be recovered and then healed by saving`() {
        dao.upsertItems(
            listOf(row("bad", """{"id":"bad","title":"Bad","type":"Banana","status":"Watching","poster":""}"""))
        )
        val repo = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), repo.loadItems())
        assertTrue(repo.loadIssue()?.unrecoverable == true)

        val recovered = repo.recoverQuarantinedItems()
        assertEquals(listOf("bad"), recovered.map { it.id })
        repo.saveItems(recovered)
        repo.discardQuarantinedData()
        assertEquals(listOf("bad"), SerieeRepository(context).loadItems().map { it.id })
        assertNull(repo.loadIssue())
    }

    @Test
    fun `backup restore preserves corrupt rows until the discard resolution`() {
        dao.upsertItems(
            listOf(
                row("good", validPayload("good"), position = 0),
                row("bad", "{not json", position = 1),
            )
        )
        val repo = SerieeRepository(context)
        repo.loadItems()
        assertTrue(repo.saveRestoredData(listOf(item("restored")), emptyList(), null, null))
        assertEquals(setOf("restored", "bad"), dao.items().map { it.id }.toSet())
        assertNotNull(repo.loadIssue())

        // The restore flow discards the quarantine after a successful
        // commit; that explicit resolution removes the corrupt row.
        repo.discardQuarantinedData()
        assertEquals(listOf("restored"), dao.items().map { it.id })
        assertNull(repo.loadIssue())
    }

    // --- #275: bulk delete + flush poisoning ---------------------------------

    @Test
    fun `deleting more than 999 rows is chunked and succeeds`() {
        val rows = (0 until 1_200).map { i ->
            row("id$i", validPayload("id$i"), position = i)
        }
        dao.upsertItems(rows)
        val repo = SerieeRepository(context)
        assertEquals(1_200, repo.loadItems().size)
        repo.saveItems(emptyList())
        assertEquals(0, dao.itemCount())
    }

    @Test
    fun `failed queued flush keeps the snapshot and does not crash later flushes`() {
        val repo = SerieeRepository(context)
        repo.loadItems()
        SerieeRepository.storageFailureInjectorForTest = { op ->
            if (op == "writeItems") throw IllegalStateException("injected")
        }
        repo.saveItemsAsync(listOf(item("1")))
        // Backgrounding flushes must not rethrow the same failure.
        repo.flushPendingWrites()
        repo.flushPendingWrites()
        // The snapshot is still readable (read-your-writes) and not in Room.
        assertEquals(listOf("1"), repo.loadItems().map { it.id })
        assertEquals(0, dao.itemCount())

        // Once storage works again the queued snapshot lands.
        SerieeRepository.storageFailureInjectorForTest = null
        repo.flushPendingWrites()
        assertEquals(listOf("1"), dao.items().map { it.id })

        // And a subsequent save succeeds normally.
        repo.saveItemsAsync(listOf(item("1"), item("2")))
        repo.flushPendingWrites()
        assertEquals(setOf("1", "2"), dao.items().map { it.id }.toSet())
    }

    // --- #277: legacy import integrity ---------------------------------------

    @Test
    fun `failed legacy import is retryable and keeps the legacy keys`() {
        prefs.edit()
            .putString("seriee_data_v2", """[{"id":"1","title":"One","type":"Series","status":"Watching","poster":""}]""")
            .commit()
        var failImport = true
        SerieeRepository.storageFailureInjectorForTest = { op ->
            if (op == "legacyImport" && failImport) throw IllegalStateException("injected")
        }
        val repo = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), repo.loadItems())
        assertNotNull(repo.loadIssue())
        // Not marked done, not discarded: the payload is still there.
        assertNotNull(storedLegacy("seriee_data_v2"))

        failImport = false
        assertEquals(listOf("1"), repo.loadItems().map { it.id })
        assertNull(storedLegacy("seriee_data_v2"))
        assertNull(repo.loadIssue())
    }

    @Test
    fun `corrupt legacy history is quarantined and flagged not dropped`() {
        prefs.edit()
            .putString("seriee_data_v2", """[{"id":"1","title":"One","type":"Series","status":"Watching","poster":""}]""")
            .putString("watch_history_v1", "this is not history json")
            .commit()
        val repo = SerieeRepository(context)
        assertEquals(listOf("1"), repo.loadItems().map { it.id })
        assertEquals(emptyList<WatchEvent>(), repo.loadHistory())
        assertEquals("this is not history json", quarantinedHistory())
        assertNotNull(repo.loadIssue())
        assertTrue(repo.loadIssue()!!.quarantinePresent)
        assertNull(storedLegacy("watch_history_v1"))

        repo.discardQuarantinedData()
        assertNull(quarantinedHistory())
        assertNull(repo.loadIssue())
    }

    @Test
    fun `legacy payloads superseded by Room data are quarantined before key removal`() {
        dao.upsertItems(listOf(row("db", validPayload("db"))))
        dao.insertHistory(
            listOf(WatchEventRow("db", "Tdb", "Series", 1, 1, 1, 5_000L))
        )
        val legacyLibrary =
            """[{"id":"old","title":"Old","type":"Series","status":"Watching","poster":""}]"""
        val legacyHistory =
            """[{"itemId":"old","title":"Old","type":"Series","season":1,"episode":1,"count":1,"watchedAt":1000}]"""
        prefs.edit()
            .putString("seriee_data_v2", legacyLibrary)
            .putString("watch_history_v1", legacyHistory)
            .commit()

        val repo = SerieeRepository(context)
        // Room data wins, but nothing legacy is deleted unseen.
        assertEquals(listOf("db"), repo.loadItems().map { it.id })
        assertEquals(listOf(5_000L), repo.loadHistory().map { it.watchedAt })
        assertEquals(legacyLibrary, quarantined())
        assertEquals(legacyHistory, quarantinedHistory())
        assertNotNull(repo.loadIssue())
        assertNull(storedLegacy("seriee_data_v2"))
        assertNull(storedLegacy("watch_history_v1"))

        // The superseded library is recoverable through the existing flow.
        assertEquals(listOf("old"), repo.recoverQuarantinedItems().map { it.id })
    }

    @Test
    fun `wrong-typed legacy history is flagged and does not block the library`() {
        prefs.edit()
            .putString("seriee_data_v2", """[{"id":"1","title":"One","type":"Series","status":"Watching","poster":""}]""")
            .putInt("watch_history_v1", 42)
            .commit()
        val repo = SerieeRepository(context)
        assertEquals(listOf("1"), repo.loadItems().map { it.id })
        assertEquals(emptyList<WatchEvent>(), repo.loadHistory())
        assertTrue(repo.loadIssue()?.unrecoverable == true)
        assertNull(storedLegacy("watch_history_v1"))
    }
}
