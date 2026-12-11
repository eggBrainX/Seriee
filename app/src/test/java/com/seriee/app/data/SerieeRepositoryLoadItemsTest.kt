package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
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
 * Issue #88: one malformed library entry must not load the whole library as
 * empty (the next save would then destroy the real data), and a payload that
 * cannot be read at all must be preserved aside before the app moves on.
 *
 * Review follow-ups: entries are decoded strictly (invalid entries are
 * skipped, never salvaged or allowed to shadow valid ones), every write
 * preserves a damaged payload before overwriting it, and the problem is
 * exposed via [SerieeRepository.loadIssue] with a recovery route.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryLoadItemsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)

    @Before
    fun clearPrefs() {
        // Settings now live behind the SettingsStore facade (DataStore),
        // which Robolectric does not reset between methods like the
        // framework prefs shadow — clear both seams.
        prefs.edit().clear().commit()
        SettingsStore.get(context).prefs.edit().clear().commit()
    }

    private fun item(id: String) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = 1, totalEp = 20,
    )

    private fun validEntry(id: String): JSONObject = JSONObject()
        .put("id", id)
        .put("title", "T$id")
        .put("type", "Series")
        .put("status", "Watching")
        .put("poster", "")
        .put("currentEp", 1)
        .put("totalEp", 20)

    private fun quarantined(): String? =
        SettingsStore.get(context).prefs.getString("seriee_data_corrupt_backup", null)

    private fun writeRaw(raw: String) {
        prefs.edit().putString("seriee_data_v2", raw).commit()
    }

    // --- Original #88 behaviour -------------------------------------------------

    @Test
    fun `one malformed entry does not wipe the library`() {
        // The legacy payload moves into Room on the first repository instance;
        // seed the damage before that so the import path sees it.
        val healthy = JSONArray().put(validEntry("1")).put(validEntry("2")).toString()
        val damaged = healthy.dropLast(1) + ",42]"
        writeRaw(damaged)
        val fresh = SerieeRepository(context)
        assertEquals(listOf("1", "2"), fresh.loadItems().map { it.id })
        // The damaged payload is preserved so the skipped entry stays recoverable.
        assertEquals(damaged, quarantined())
        assertEquals(1, fresh.loadIssue()?.skippedEntries)
    }

    @Test
    fun `unreadable payload is quarantined and survives the next save`() {
        writeRaw("this is not json")
        val repo = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), repo.loadItems())
        assertEquals("this is not json", quarantined())
        assertTrue(repo.loadIssue()?.unrecoverable == true)
        // The next edit overwrites the data key, but the quarantined copy stays.
        repo.saveItems(emptyList())
        assertEquals("this is not json", quarantined())
    }

    @Test
    fun `array with no recoverable entries is quarantined`() {
        writeRaw("[42,\"junk\"]")
        assertEquals(emptyList<MediaItem>(), SerieeRepository(context).loadItems())
        assertEquals("[42,\"junk\"]", quarantined())
    }

    @Test
    fun `healthy library round-trips without quarantine`() {
        val repo = SerieeRepository(context)
        val list = listOf(item("1"), item("2"))
        repo.saveItems(list)
        val fresh = SerieeRepository(context)
        assertEquals(list, fresh.loadItems())
        assertNull(quarantined())
        assertNull(fresh.loadIssue())
    }

    // --- Strict decoding (review finding 3) --------------------------------------

    @Test
    fun `non-object entries between valid ones are skipped and counted`() {
        val raw = JSONArray()
            .put(validEntry("1")).put(42).put(validEntry("2"))
            .toString()
        writeRaw(raw)
        val repo = SerieeRepository(context)
        assertEquals(listOf("1", "2"), repo.loadItems().map { it.id })
        val issue = repo.loadIssue()
        assertNotNull(issue)
        assertFalse(issue!!.unrecoverable)
        assertEquals(1, issue.skippedEntries)
        assertTrue(issue.quarantinePresent)
        assertEquals(raw, quarantined())
    }

    @Test
    fun `entry with an invalid type is skipped instead of defaulted`() {
        val bad = validEntry("1").put("type", "Banana")
        val raw = JSONArray().put(bad).put(validEntry("2")).toString()
        writeRaw(raw)
        val repo = SerieeRepository(context)
        assertEquals(listOf("2"), repo.loadItems().map { it.id })
        assertEquals(1, repo.loadIssue()?.skippedEntries)
    }

    @Test
    fun `entry with invalid numeric fields is skipped instead of coerced`() {
        val stringTotal = validEntry("1").put("totalEp", "many")
        val negativeTotal = validEntry("2").put("totalEp", -3)
        val raw = JSONArray().put(stringTotal).put(negativeTotal).put(validEntry("3")).toString()
        writeRaw(raw)
        val repo = SerieeRepository(context)
        assertEquals(listOf("3"), repo.loadItems().map { it.id })
        assertEquals(2, repo.loadIssue()?.skippedEntries)
    }

    @Test
    fun `shell entry without an id makes the payload unrecoverable`() {
        writeRaw("[{}]")
        val repo = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), repo.loadItems())
        assertTrue(repo.loadIssue()?.unrecoverable == true)
        assertEquals("[{}]", quarantined())
    }

    @Test
    fun `invalid entry cannot shadow a later valid entry with the same id`() {
        val invalid = validEntry("x").put("type", "Banana").put("title", "Salvaged")
        val valid = validEntry("x").put("title", "Real")
        writeRaw(JSONArray().put(invalid).put(valid).toString())
        val repo = SerieeRepository(context)
        val items = repo.loadItems()
        assertEquals(1, items.size)
        assertEquals("Real", items.single().title)
    }

    @Test
    fun `syntactically invalid array is unrecoverable and quarantined`() {
        val raw = "[{\"id\":\"1\""
        writeRaw(raw)
        val repo = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), repo.loadItems())
        assertTrue(repo.loadIssue()?.unrecoverable == true)
        assertEquals(raw, quarantined())
    }

    @Test
    fun `empty array loads clean with no issue`() {
        writeRaw("[]")
        val repo = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), repo.loadItems())
        assertNull(repo.loadIssue())
        assertNull(quarantined())
    }

    // --- Overwrite boundary (review finding 1) -----------------------------------

    @Test
    fun `async save without a prior load preserves the corrupt payload`() {
        // The reviewer's verified reproduction: the production ViewModel save
        // path must not destroy a damaged payload it never loaded.
        writeRaw("this is not json")
        val repo = SerieeRepository(context)
        repo.saveItemsAsync(emptyList())
        repo.flushPendingWrites()
        assertEquals(emptyList<MediaItem>(), SerieeRepository(context).loadItems())
        assertEquals("this is not json", quarantined())
    }

    @Test
    fun `pending async write over a corrupt payload preserves it first`() {
        writeRaw("not json at all")
        val repo = SerieeRepository(context)
        repo.saveItemsAsync(listOf(item("9")))
        repo.flushPendingWrites()
        assertEquals("not json at all", quarantined())
        assertEquals(listOf("9"), SerieeRepository(context).loadItems().map { it.id })
    }

    @Test
    fun `sync save without a prior load preserves the corrupt payload`() {
        writeRaw("[{\"id\":")
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("9")))
        assertEquals("[{\"id\":", quarantined())
        assertEquals(listOf("9"), SerieeRepository(context).loadItems().map { it.id })
    }

    @Test
    fun `overwrite boundary does not replace an existing quarantine`() {
        prefs.edit().putString("seriee_data_corrupt_backup", "first corruption").commit()
        writeRaw("second corruption")
        SerieeRepository(context).saveItems(emptyList())
        assertEquals("first corruption", quarantined())
    }

    @Test
    fun `first corrupt payload wins across repeated damaged loads`() {
        writeRaw("corrupt one")
        SerieeRepository(context).loadItems()
        writeRaw("corrupt two")
        SerieeRepository(context).loadItems()
        assertEquals("corrupt one", quarantined())
    }

    // --- Wrong-typed values (review minor) ----------------------------------------

    @Test
    fun `wrong-typed data value does not throw and is flagged unrecoverable`() {
        prefs.edit().putInt("seriee_data_v2", 7).commit()
        val repo = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), repo.loadItems())
        val issue = repo.loadIssue()
        assertNotNull(issue)
        assertTrue(issue!!.unrecoverable)
        // Nothing readable exists to preserve, so the quarantine stays empty.
        assertFalse(issue.quarantinePresent)
        assertNull(quarantined())
        // The next save simply replaces the wrong-typed value.
        repo.saveItems(listOf(item("1")))
        assertEquals(listOf("1"), SerieeRepository(context).loadItems().map { it.id })
    }

    @Test
    fun `wrong-typed quarantine value does not block a real quarantine`() {
        prefs.edit().putInt("seriee_data_corrupt_backup", 7).commit()
        writeRaw("broken payload")
        SerieeRepository(context).loadItems()
        assertEquals("broken payload", quarantined())
    }

    // --- Recovery route (review finding 2, repository level) ----------------------

    @Test
    fun `quarantined entries can be recovered with the lenient decoder`() {
        val salvaged = validEntry("1").put("type", "Banana")
        val raw = JSONArray().put(salvaged).put(validEntry("2")).toString()
        writeRaw(raw)
        val repo = SerieeRepository(context)
        // Strict load keeps only the valid entry; the other is skipped.
        assertEquals(listOf("2"), repo.loadItems().map { it.id })
        // The recovery parse is lenient: the skipped entry comes back with defaults.
        val recovered = repo.recoverQuarantinedItems()
        assertEquals(listOf("1", "2"), recovered.map { it.id })
        assertEquals(MediaType.Series, recovered.first { it.id == "1" }.type)
    }

    @Test
    fun `discard clears the quarantine and the issue`() {
        writeRaw("this is not json")
        val repo = SerieeRepository(context)
        repo.loadItems()
        assertNotNull(repo.loadIssue())
        repo.discardQuarantinedData()
        assertNull(quarantined())
        assertNull(repo.loadIssue())
    }

    @Test
    fun `issue persists across a clean load while the quarantine awaits action`() {
        writeRaw("this is not json")
        val repo = SerieeRepository(context)
        repo.loadItems()
        repo.saveItems(listOf(item("1")))
        // The library itself is healthy again, but the preserved copy has not
        // been restored, exported or discarded yet, so the issue stays visible.
        val fresh = SerieeRepository(context)
        assertEquals(listOf("1"), fresh.loadItems().map { it.id })
        val issue = fresh.loadIssue()
        assertNotNull(issue)
        assertFalse(issue!!.unrecoverable)
        assertEquals(0, issue.skippedEntries)
        assertTrue(issue.quarantinePresent)
    }

    // --- Quarantine lifecycle (issue #155) -------------------------------------

    @Test
    fun `discard clears the quarantine so the next save cannot resurrect it`() {
        val raw = JSONArray()
            .put(validEntry("1")).put(42).put(validEntry("2"))
            .toString()
        writeRaw(raw)
        val repo = SerieeRepository(context)
        assertEquals(listOf("1", "2"), repo.loadItems().map { it.id })
        assertEquals(raw, quarantined())

        repo.discardQuarantinedData()
        assertNull(quarantined())
        assertNull(repo.loadIssue())
        // Room already holds the salvaged subset from the one-time import.
        val fresh = SerieeRepository(context)
        assertEquals(listOf("1", "2"), fresh.loadItems().map { it.id })
        assertNull(fresh.loadIssue())

        // A later save only touches Room; it must not re-quarantine anything.
        fresh.saveItems(listOf(item("1"), item("2"), item("3")))
        assertNull(quarantined())
        assertNull(SerieeRepository(context).loadIssue())
    }

    @Test
    fun `discard of an unrecoverable payload leaves a clean empty library`() {
        writeRaw("this is not json")
        val repo = SerieeRepository(context)
        repo.loadItems()
        repo.discardQuarantinedData()
        assertNull(quarantined())
        val fresh = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), fresh.loadItems())
        assertNull(fresh.loadIssue())
        fresh.saveItems(listOf(item("1")))
        assertNull(quarantined())
    }

    @Test
    fun `discard keeps a queued snapshot and clears the quarantine`() {
        // The successful-backup-restore path (#155): a write may be queued
        // while the quarantine is discarded. Discard must not drop that
        // snapshot, and once it lands nothing may re-quarantine the slot.
        writeRaw("this is not json")
        val repo = SerieeRepository(context)
        repo.loadItems()
        assertEquals("this is not json", quarantined())

        repo.saveItemsAsync(listOf(item("9")))
        repo.discardQuarantinedData()
        assertNull(quarantined())
        assertNull(repo.loadIssue())
        // The queued snapshot is still readable (read-your-writes).
        assertEquals(listOf("9"), SerieeRepository(context).loadItems().map { it.id })

        // Let the writer thread land the snapshot, then save again: nothing
        // may come back.
        repo.flushPendingWrites()
        repo.saveItems(listOf(item("9"), item("10")))
        assertNull(quarantined())
        assertNull(SerieeRepository(context).loadIssue())
    }

    @Test
    fun `discard removes a wrong-typed stored value so it is not re-flagged`() {
        prefs.edit().putInt("seriee_data_v2", 42).commit()
        val repo = SerieeRepository(context)
        repo.loadItems()
        assertTrue(repo.loadIssue()?.unrecoverable == true)
        repo.discardQuarantinedData()
        assertNull(repo.loadIssue())
        val fresh = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), fresh.loadItems())
        assertNull(fresh.loadIssue())
    }
}
