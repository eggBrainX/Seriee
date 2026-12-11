package com.seriee.app

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.seriee.app.data.SerieeDatabase
import com.seriee.app.data.episodeKey
import com.seriee.app.data.seasonKey
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Issue #115: the per-episode / per-season rating and episode-note
 * setters are the storage half of the detail view's episode editor and
 * season star row. These tests pin their keying (episodeKey/seasonKey),
 * set/change/clear semantics, and that the values survive the
 * write-behind save into the stored library payload.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EpisodeRatingsNotesTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val prefs = app.getSharedPreferences("seriee", Context.MODE_PRIVATE)

    private fun seedLibrary() {
        val entry = JSONObject()
            .put("id", "1")
            .put("title", "Test Show")
            .put("type", "Series")
            .put("status", "Watching")
            .put("poster", "")
            .put("currentEp", 1)
            .put("totalEp", 12)
        prefs.edit()
            .putString("seriee_data_v2", JSONArray().put(entry).toString())
            .commit()
    }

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

    private fun loadedViewModel(): SerieeViewModel {
        seedLibrary()
        val vm = SerieeViewModel(app)
        awaitCondition("initial load") { vm.isLoaded }
        assertEquals(listOf("1"), vm.items.map { it.id })
        return vm
    }

    @Test
    fun `episode rating sets changes and clears by key`() {
        val vm = loadedViewModel()
        val key = episodeKey(2, 3)

        vm.setEpisodeRating("1", 2, 3, 4)
        assertEquals(mapOf(key to 4), vm.items.single().episodeRatings)

        vm.setEpisodeRating("1", 2, 3, 5)
        assertEquals(mapOf(key to 5), vm.items.single().episodeRatings)

        // Anything outside 1..5 removes the entry (the clear contract the
        // editor relies on: tapping the selected star sends 0).
        vm.setEpisodeRating("1", 2, 3, 9)
        assertTrue(vm.items.single().episodeRatings.isEmpty())

        vm.setEpisodeRating("1", 2, 3, 4)
        vm.setEpisodeRating("1", 2, 3, 0)
        assertTrue(vm.items.single().episodeRatings.isEmpty())

        // A different episode keys independently.
        vm.setEpisodeRating("1", 1, 1, 2)
        assertEquals(mapOf(episodeKey(1, 1) to 2), vm.items.single().episodeRatings)
    }

    @Test
    fun `episode note trims and blank clears`() {
        val vm = loadedViewModel()
        val key = episodeKey(1, 7)

        vm.setEpisodeNote("1", 1, 7, "  the quiet episode  ")
        assertEquals(mapOf(key to "the quiet episode"), vm.items.single().episodeNotes)

        vm.setEpisodeNote("1", 1, 7, "   ")
        assertTrue(vm.items.single().episodeNotes.isEmpty())
    }

    @Test
    fun `season rating sets and clears by season key`() {
        val vm = loadedViewModel()

        vm.setSeasonRating("1", 2, 5)
        assertEquals(mapOf(seasonKey(2) to 5), vm.items.single().seasonRatings)

        vm.setSeasonRating("1", 2, 0)
        assertTrue(vm.items.single().seasonRatings.isEmpty())
    }

    @Test
    fun `ratings and notes persist into the stored payload`() {
        val vm = loadedViewModel()
        vm.setEpisodeRating("1", 2, 3, 4)
        vm.setEpisodeNote("1", 2, 3, "worth rewatching")
        vm.setSeasonRating("1", 2, 5)

        awaitCondition("write-behind save lands") {
            val payload = SerieeDatabase.get(app).dao().items()
                .firstOrNull { it.id == "1" }?.payload ?: return@awaitCondition false
            payload.contains("\"episodeRatings\"") &&
                payload.contains("\"S2E3\":4") &&
                payload.contains("worth rewatching") &&
                payload.contains("\"seasonRatings\"") &&
                payload.contains("\"S2\":5")
        }
    }
}
