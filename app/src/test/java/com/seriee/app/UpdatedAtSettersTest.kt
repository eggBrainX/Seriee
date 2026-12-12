package com.seriee.app

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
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
 * Issue #197: the small per-title setters (pin, ratings, notes, share
 * comment, mute, rewatch, custom lists) must bump `updatedAt` like the
 * progress/status setters do, or recency sorting goes stale. A setter
 * that changes nothing must not bump it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdatedAtSettersTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val prefs = app.getSharedPreferences("seriee", Context.MODE_PRIVATE)

    private companion object {
        const val SEEDED_UPDATED_AT = 1_000L
    }

    private fun loadedViewModel(): SerieeViewModel {
        val entry = JSONObject()
            .put("id", "1")
            .put("title", "Test Show")
            .put("type", "Series")
            .put("status", "Watching")
            .put("poster", "")
            .put("currentEp", 1)
            .put("totalEp", 12)
            .put("updatedAt", SEEDED_UPDATED_AT)
        prefs.edit()
            .putString("seriee_data_v2", JSONArray().put(entry).toString())
            .commit()
        val vm = SerieeViewModel(app)
        val deadline = System.currentTimeMillis() + 10_000
        while (!vm.isLoaded) {
            shadowOf(Looper.getMainLooper()).idle()
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("Timed out waiting for initial load")
            }
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SEEDED_UPDATED_AT, vm.items.single().updatedAt)
        return vm
    }

    @Test
    fun `pin toggle bumps updatedAt`() {
        val vm = loadedViewModel()
        vm.togglePin("1")
        assertTrue(vm.items.single().pinned)
        assertTrue(vm.items.single().updatedAt > SEEDED_UPDATED_AT)
    }

    @Test
    fun `episode and season ratings and episode note bump updatedAt`() {
        val vm = loadedViewModel()
        vm.setEpisodeRating("1", 1, 1, 4)
        assertTrue(vm.items.single().updatedAt > SEEDED_UPDATED_AT)

        // Re-setting the same rating changes nothing and must not bump.
        val afterRating = vm.items.single().updatedAt
        vm.setEpisodeRating("1", 1, 1, 4)
        assertEquals(afterRating, vm.items.single().updatedAt)

        vm.setEpisodeNote("1", 1, 1, "great")
        assertTrue(vm.items.single().updatedAt >= afterRating)
        assertEquals("great", vm.items.single().episodeNotes.values.single())

        vm.setSeasonRating("1", 1, 5)
        assertTrue(vm.items.single().updatedAt > SEEDED_UPDATED_AT)
        assertEquals(5, vm.items.single().seasonRatings.values.single())
    }

    @Test
    fun `share comment bumps updatedAt only when it changes`() {
        val vm = loadedViewModel()
        vm.setShareComment("1", "  loved it  ")
        assertEquals("loved it", vm.items.single().shareComment)
        assertTrue(vm.items.single().updatedAt > SEEDED_UPDATED_AT)

        val after = vm.items.single().updatedAt
        vm.setShareComment("1", "loved it")
        assertEquals(after, vm.items.single().updatedAt)
    }

    @Test
    fun `mute toggle bumps updatedAt`() {
        val vm = loadedViewModel()
        vm.toggleNotificationsMuted("1")
        assertTrue(vm.items.single().notificationsMuted)
        assertTrue(vm.items.single().updatedAt > SEEDED_UPDATED_AT)
    }

    @Test
    fun `rewatch bumps updatedAt`() {
        val vm = loadedViewModel()
        vm.addRewatch("1")
        assertEquals(1, vm.items.single().rewatchCount)
        assertTrue(vm.items.single().updatedAt > SEEDED_UPDATED_AT)
    }

    @Test
    fun `rewatch correction decrements and clamps at zero`() {
        val vm = loadedViewModel()
        vm.removeRewatch("1")
        assertEquals(0, vm.items.single().rewatchCount)
        assertEquals(SEEDED_UPDATED_AT, vm.items.single().updatedAt)
        vm.addRewatch("1")
        vm.addRewatch("1")
        assertEquals(2, vm.items.single().rewatchCount)
        vm.removeRewatch("1")
        assertEquals(1, vm.items.single().rewatchCount)
        vm.removeRewatch("1")
        vm.removeRewatch("1")
        assertEquals(0, vm.items.single().rewatchCount)
    }

    @Test
    fun `custom list toggle bumps updatedAt`() {
        val vm = loadedViewModel()
        vm.toggleCustomList("1", "Favourites")
        assertEquals(listOf("Favourites"), vm.items.single().lists)
        assertTrue(vm.items.single().updatedAt > SEEDED_UPDATED_AT)
    }
}
