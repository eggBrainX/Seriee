package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #173: data arriving inside a backup file is untrusted. Episode video
 * URIs must be plain `content://` outside Seriee's own FileProvider, AniList
 * linkage from a backup must not drive outbound progress writes until an
 * in-app AniList import re-confirms it, and TVMaze IDs must be plain
 * positive integers before they are interpolated into a URL.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportedLinkageTrustTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repo = SerieeRepository(context)

    // --- sanitizeVideoUriString ---

    @Test
    fun `picked SAF content URIs pass through`() {
        assertEquals(
            "content://com.android.externalstorage.documents/document/primary%3Aep1.mkv",
            sanitizeVideoUriString("content://com.android.externalstorage.documents/document/primary%3Aep1.mkv")
        )
        assertEquals(
            "content://media/external/video/media/42",
            sanitizeVideoUriString("  content://media/external/video/media/42  ")
        )
    }

    @Test
    fun `non-content schemes are rejected`() {
        assertNull(sanitizeVideoUriString("file:///sdcard/secret.mkv"))
        assertNull(sanitizeVideoUriString("https://example.com/ep1.mkv"))
        assertNull(sanitizeVideoUriString("intent://x/#Intent;scheme=https;end"))
        assertNull(sanitizeVideoUriString("/storage/emulated/0/ep1.mkv"))
        assertNull(sanitizeVideoUriString(""))
        assertNull(sanitizeVideoUriString("content:///no-authority"))
    }

    @Test
    fun `own FileProvider authority is rejected`() {
        assertNull(sanitizeVideoUriString("content://com.seriee.app.fileprovider/debug_logs/seriee-debug-logs.txt"))
        assertNull(sanitizeVideoUriString("content://com.seriee.app.debug.fileprovider/cache/shared/seriee-collection.csv"))
        // Another app's provider is a legitimate picked-file source.
        assertEquals(
            "content://com.example.player.fileprovider/video/1",
            sanitizeVideoUriString("content://com.example.player.fileprovider/video/1")
        )
    }

    // --- validTvmazeShowId ---

    @Test
    fun `tvmaze ids must be positive integers`() {
        assertEquals("169", validTvmazeShowId("169"))
        assertEquals("169", validTvmazeShowId(" 169 "))
        assertNull(validTvmazeShowId("../../search/shows"))
        assertNull(validTvmazeShowId("1?embed=episodes"))
        assertNull(validTvmazeShowId("1/episodes"))
        assertNull(validTvmazeShowId("0"))
        assertNull(validTvmazeShowId("-5"))
        assertNull(validTvmazeShowId(""))
        assertNull(validTvmazeShowId("abc"))
    }

    // --- backup parse: linkage trust + URI sanitising ---

    private fun backupWith(itemJson: String) = """{"version":4,"items":[$itemJson]}"""

    @Test
    fun `backup AniList linkage is marked untrusted, other sources stay trusted`() {
        val json = backupWith(
            """{"id":"1","title":"A","type":"Series","status":"Watching","poster":"",
                "source":"AniList","sourceId":"12345"}"""
        )
        val item = repo.parseBackupJson(json).payload.items.single()
        assertFalse(item.sourceTrusted)

        val mal = backupWith(
            """{"id":"2","title":"B","type":"Series","status":"Watching","poster":"",
                "source":"MyAnimeList","sourceId":"678"}"""
        )
        assertTrue(repo.parseBackupJson(mal).payload.items.single().sourceTrusted)
    }

    @Test
    fun `backup video URIs are sanitised on parse`() {
        val json = backupWith(
            """{"id":"1","title":"A","type":"Series","status":"Watching","poster":"",
                "videoUri":"content://com.seriee.app.fileprovider/debug_logs/x.txt",
                "seasons":[{"number":1,"currentEp":0,"totalEp":2,"episodes":[
                  {"number":1,"uri":"file:///sdcard/a.mkv","displayName":"a.mkv"},
                  {"number":2,"uri":"content://media/external/video/media/7","displayName":"b.mkv"}
                ]}]}"""
        )
        val item = repo.parseBackupJson(json).payload.items.single()
        assertEquals("", item.videoUri)
        val episodes = item.seasons.single().episodes
        assertEquals("", episodes[0].uri)
        assertEquals("content://media/external/video/media/7", episodes[1].uri)
    }

    @Test
    fun `sourceTrusted round-trips through backup export`() {
        val item = MediaItem(
            id = "1", title = "A", type = MediaType.Series,
            status = WatchStatus.Watching, poster = "",
            source = "AniList", sourceId = "12345", sourceTrusted = false
        )
        val exported = repo.exportBackupJson(listOf(item), emptyList())
        // Re-parsing a backup keeps it untrusted (never upgrades trust).
        assertFalse(repo.parseBackupJson(exported).payload.items.single().sourceTrusted)
    }

    // --- import merge re-confirmation ---

    private fun localItem(trusted: Boolean) = MediaItem(
        id = "local", title = "Show", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "",
        source = "AniList", sourceId = "12345", sourceTrusted = trusted
    )

    private fun importedRow(sourceId: String) = MediaItem(
        id = "row", title = "Show", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "",
        source = "AniList", sourceId = sourceId
    )

    @Test
    fun `aniList re-import confirming the same id restores trust`() {
        val (items, _) = ImportMapper.merge(listOf(importedRow("12345")), listOf(localItem(trusted = false)))
        assertTrue(items.single().sourceTrusted)
    }

    @Test
    fun `import row with a different id does not confirm local linkage`() {
        // Title match merges, but the local linkage (kept) was not confirmed
        // by this row, so it stays untrusted.
        val (items, _) = ImportMapper.merge(listOf(importedRow("99999")), listOf(localItem(trusted = false)))
        val merged = items.single()
        assertEquals("12345", merged.sourceId)
        assertFalse(merged.sourceTrusted)
    }

    @Test
    fun `trusted local linkage stays trusted through merge`() {
        val (items, _) = ImportMapper.merge(listOf(importedRow("12345")), listOf(localItem(trusted = true)))
        assertTrue(items.single().sourceTrusted)
    }

    @Test
    fun `trusted linkage with a different same-source id does not title-merge`() {
        // Issue #316: a remake/reboot row must not merge into the old
        // entry by title alone when the local linkage is trusted. (The
        // untrusted case above keeps the title-match recovery path.)
        val (items, result) = ImportMapper.merge(listOf(importedRow("99999")), listOf(localItem(trusted = true)))
        assertEquals(1, result.added)
        assertEquals(2, items.size)
        assertTrue(items.first { it.id == "local" }.sourceTrusted)
    }
}
