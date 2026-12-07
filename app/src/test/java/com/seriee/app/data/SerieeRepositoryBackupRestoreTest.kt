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
 * Issue #89: one malformed item entry in a backup must not fail the whole
 * restore — items get the same per-entry skip policy history already had.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryBackupRestoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repo = SerieeRepository(context)

    private fun itemJson(id: String) =
        """{"id":"$id","title":"T$id","type":"Series","status":"Watching","poster":""}"""

    @Test
    fun `one malformed item entry does not fail the restore`() {
        val json = """{"version":4,"items":[${itemJson("1")},"oops",${itemJson("2")}]}"""
        val items = repo.parseBackupJson(json).payload.items
        assertEquals(listOf("1", "2"), items.map { it.id })
    }

    @Test
    fun `legacy array backup skips malformed item entries`() {
        val json = """[${itemJson("1")},42,${itemJson("2")}]"""
        val parsed = repo.parseBackupJson(json)
        assertEquals(listOf("1", "2"), parsed.payload.items.map { it.id })
        assertNull(parsed.payload.history)
    }

    @Test
    fun `all valid backup restores everything`() {
        val json = """{"version":4,"items":[${itemJson("1")},${itemJson("2")}],""" +
            """"history":[{"itemId":"1","title":"T1","type":"Series","season":1,"episode":3,"count":1,"watchedAt":1000}]}"""
        val payload = repo.parseBackupJson(json).payload
        assertEquals(listOf("1", "2"), payload.items.map { it.id })
        assertEquals(1, payload.history?.size)
        assertEquals(3, payload.history?.single()?.episode)
    }

    @Test
    fun `history still skips malformed entries`() {
        val json = """{"version":4,"items":[${itemJson("1")}],""" +
            """"history":["oops",{"itemId":"1","title":"T1","type":"Series","season":1,"episode":3,"count":1,"watchedAt":1000}]}"""
        val payload = repo.parseBackupJson(json).payload
        assertEquals(listOf("1"), payload.items.map { it.id })
        assertEquals(1, payload.history?.size)
    }
}
