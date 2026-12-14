package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #92: the library and watch history move from JSON strings in
 * SharedPreferences into Room. A pre-Room install is imported once, the keys
 * are cleared, and a stray legacy key can never replace rows that already
 * live in the database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryRoomMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)

    private val legacyLibrary = """
        [
          {"id":"1","title":"One","type":"Series","status":"Watching","poster":"","currentEp":3,"totalEp":12},
          {"id":"2","title":"Two","type":"Movie","status":"Completed","poster":"","currentEp":1,"totalEp":1}
        ]
    """.trimIndent()

    private val legacyHistory = """
        [
          {"itemId":"1","title":"One","type":"Series","season":1,"episode":2,"count":1,"watchedAt":1000},
          {"itemId":"1","title":"One","type":"Series","season":1,"episode":3,"count":1,"watchedAt":2000}
        ]
    """.trimIndent()

    private fun item(id: String) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = 1, totalEp = 12,
    )

    private fun row(id: String) = MediaItemRow(
        id = id, title = "T$id", type = "Series", status = "Watching",
        pinned = false, updatedAt = 1L, position = 0,
        payload = """{"id":"$id","title":"T$id","type":"Series","status":"Watching","poster":""}""",
    )

    @Test
    fun `legacy library and history are imported once and the keys are cleared`() {
        prefs.edit()
            .putString("seriee_data_v2", legacyLibrary)
            .putString("watch_history_v1", legacyHistory)
            .commit()

        val repo = SerieeRepository(context)
        assertEquals(listOf("1", "2"), repo.loadItems().map { it.id })
        assertEquals(listOf(2000L, 1000L), repo.loadHistory().map { it.watchedAt })
        assertNull(prefs.getString("seriee_data_v2", null))
        assertNull(prefs.getString("watch_history_v1", null))

        // A later instance reads the same data back out of Room.
        val fresh = SerieeRepository(context)
        assertEquals(listOf("1", "2"), fresh.loadItems().map { it.id })
        assertEquals(2, fresh.loadHistory().size)
    }

    @Test
    fun `a stray legacy payload never replaces data already in Room`() {
        // Written straight to the database, as if a previous process had
        // already migrated before this legacy key appeared.
        SerieeDatabase.get(context).dao().upsertItems(listOf(row("db")))
        prefs.edit().putString("seriee_data_v2", legacyLibrary).commit()

        assertEquals(listOf("db"), SerieeRepository(context).loadItems().map { it.id })
        assertNull(prefs.getString("seriee_data_v2", null))
    }

    @Test
    fun `legacy key is kept when the quarantine slot cannot take the payload`() {
        // Issue #461: one good entry + one malformed entry, with the
        // quarantine slot occupied by a non-array payload the merge
        // cannot absorb. The parsed entry imports, but the legacy key
        // (the only copy of the malformed remainder) must survive.
        val mixed = """
            [
              {"id":"1","title":"One","type":"Series","status":"Watching","poster":"","currentEp":3,"totalEp":12},
              {"id":12345}
            ]
        """.trimIndent()
        prefs.edit()
            .putString("seriee_data_v2", mixed)
            .putString("seriee_data_corrupt_backup", "{}")
            .commit()

        val repo = SerieeRepository(context)
        assertEquals(listOf("1"), repo.loadItems().map { it.id })
        // The legacy file itself is cleared by the settings migration;
        // the retained key lives in the settings facade the repository
        // reads through.
        assertEquals(
            mixed,
            SettingsStore.get(context).prefs.getString("seriee_data_v2", null)
        )
    }

    @Test
    fun `restore before first load settles the legacy import first`() {
        // Issue #461: restoring into a never-loaded repository must not
        // leave legacy keys behind to resurrect over the restore.
        prefs.edit()
            .putString("seriee_data_v2", legacyLibrary)
            .putString("watch_history_v1", legacyHistory)
            .commit()

        val repo = SerieeRepository(context)
        assertTrue(repo.saveRestoredData(listOf(item("r")), emptyList(), null, null))
        assertNull(prefs.getString("seriee_data_v2", null))
        assertNull(prefs.getString("watch_history_v1", null))
        assertEquals(listOf("r"), repo.loadItems().map { it.id })
    }

    @Test
    fun `saved items and history land in Room and round-trip`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("a"), item("b")))
        val events = listOf(WatchEvent("a", "Ta", MediaType.Series, 1, 4, 1, 1_000L))
        repo.saveHistory(events)

        val dao = SerieeDatabase.get(context).dao()
        assertEquals(setOf("a", "b"), dao.items().map { it.id }.toSet())
        assertEquals(events, SerieeRepository(context).loadHistory())
        assertEquals(1, dao.history().size)
    }

    @Test
    fun `library order survives the move to rows`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("b"), item("a"), item("c")))
        assertEquals(listOf("b", "a", "c"), SerieeDatabase.get(context).dao().items().map { it.id })
    }
}
