package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #88: one malformed library entry must not load the whole library as
 * empty (the next save would then destroy the real data), and a payload that
 * cannot be read at all must be preserved aside before the app moves on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryLoadItemsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)

    private fun item(id: String) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = 1, totalEp = 20,
    )

    private fun storedRaw(): String = prefs.getString("seriee_data_v2", null)!!

    private fun writeRaw(raw: String) {
        prefs.edit().putString("seriee_data_v2", raw).commit()
    }

    @Test
    fun `one malformed entry does not wipe the library`() {
        val repo = SerieeRepository(context)
        repo.saveItems(listOf(item("1"), item("2")))
        // Append an entry that is not a JSON object at all.
        writeRaw(storedRaw().dropLast(1) + ",42]")
        assertEquals(listOf("1", "2"), SerieeRepository(context).loadItems().map { it.id })
        assertNull(prefs.getString("seriee_data_corrupt_backup", null))
    }

    @Test
    fun `unreadable payload is quarantined and survives the next save`() {
        writeRaw("this is not json")
        val repo = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), repo.loadItems())
        assertEquals("this is not json", prefs.getString("seriee_data_corrupt_backup", null))
        // The next edit overwrites the data key, but the quarantined copy stays.
        repo.saveItems(emptyList())
        assertEquals("this is not json", prefs.getString("seriee_data_corrupt_backup", null))
    }

    @Test
    fun `array with no recoverable entries is quarantined`() {
        writeRaw("[42,\"junk\"]")
        assertEquals(emptyList<MediaItem>(), SerieeRepository(context).loadItems())
        assertEquals("[42,\"junk\"]", prefs.getString("seriee_data_corrupt_backup", null))
    }

    @Test
    fun `healthy library round-trips without quarantine`() {
        val repo = SerieeRepository(context)
        val list = listOf(item("1"), item("2"))
        repo.saveItems(list)
        assertEquals(list, SerieeRepository(context).loadItems())
        assertNull(prefs.getString("seriee_data_corrupt_backup", null))
    }
}
