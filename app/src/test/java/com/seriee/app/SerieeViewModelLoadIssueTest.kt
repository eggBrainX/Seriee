package com.seriee.app

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Issue #88, review finding 2: a damaged stored library must surface in the
 * ViewModel as a [com.seriee.app.data.LibraryLoadIssue] and offer a working
 * recovery route (restore / discard) instead of failing silently.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeViewModelLoadIssueTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val prefs = app.getSharedPreferences("seriee", Context.MODE_PRIVATE)

    private fun validEntry(id: String): JSONObject = JSONObject()
        .put("id", id)
        .put("title", "T$id")
        .put("type", "Series")
        .put("status", "Watching")
        .put("poster", "")
        .put("currentEp", 1)
        .put("totalEp", 20)

    private fun awaitCondition(description: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idle()
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("Timed out waiting for: $description")
            }
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `unrecoverable payload is exposed and discard clears it`() {
        prefs.edit().putString("seriee_data_v2", "this is not json").commit()
        val vm = SerieeViewModel(app)
        awaitCondition("initial load") { vm.isLoaded }
        val issue = vm.libraryLoadIssue
        assertNotNull(issue)
        assertTrue(issue!!.unrecoverable)
        assertTrue(issue.quarantinePresent)

        vm.discardQuarantinedData()
        // Discard now runs on IO; the cleared issue is published after it lands.
        awaitCondition("discard clears the issue") { vm.libraryLoadIssue == null }
        assertNull(prefs.getString("seriee_data_corrupt_backup", null))
    }

    @Test
    fun `discard does not resurrect the banner after a restart`() {
        // Issue #155: discarding only removed the quarantine slot while the
        // damaged stored payload stayed, so the next save re-quarantined it
        // and the recovery banner returned.
        val raw = JSONArray().put(validEntry("1")).put(42).toString()
        prefs.edit().putString("seriee_data_v2", raw).commit()
        val vm = SerieeViewModel(app)
        awaitCondition("initial load") { vm.isLoaded }
        assertEquals(1, vm.libraryLoadIssue?.skippedEntries)

        vm.discardQuarantinedData()
        awaitCondition("discard clears the issue") { vm.libraryLoadIssue == null }

        // A fresh ViewModel (process restart) sees a clean library, no issue.
        val restarted = SerieeViewModel(app)
        awaitCondition("restart load") { restarted.isLoaded }
        assertEquals(listOf("1"), restarted.items.map { it.id })
        assertNull(restarted.libraryLoadIssue)
        assertNull(prefs.getString("seriee_data_corrupt_backup", null))
    }

    @Test
    fun `restore merges the skipped entries back and clears the issue`() {
        val salvaged = validEntry("1").put("type", "Banana")
        val raw = JSONArray().put(salvaged).put(validEntry("2")).toString()
        prefs.edit().putString("seriee_data_v2", raw).commit()
        val vm = SerieeViewModel(app)
        awaitCondition("initial load") { vm.isLoaded }
        // Strict load kept only the valid entry; one was skipped.
        assertEquals(listOf("2"), vm.items.map { it.id })
        assertEquals(1, vm.libraryLoadIssue?.skippedEntries)

        vm.restoreFromQuarantine { }
        // The ViewModel swaps its in-memory library after the background save
        // returns, so wait for the merged state itself instead of the prefs
        // write that happens first.
        awaitCondition("restore merged into the library") {
            vm.items.map { it.id }.toSet() == setOf("1", "2") &&
                prefs.getString("seriee_data_corrupt_backup", null) == null
        }
        assertNull(vm.libraryLoadIssue)
    }
}
