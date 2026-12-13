package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Field-wise merge-restore (issue #292): local data must never regress. */
class BackupMergeTest {

    private fun item(
        id: String = "1",
        ep: Int = 0,
        updatedAt: Long = 1_000L,
        status: WatchStatus = WatchStatus.Watching,
        rating: Int = 0,
        poster: String = "",
        tags: List<String> = emptyList(),
        seasons: List<Season> = emptyList(),
        source: String = "",
        sourceId: String = "",
        sourceTrusted: Boolean = true,
        episodeNotes: Map<String, String> = emptyMap(),
        linkedSeason: Int? = null
    ) = MediaItem(
        id = id, title = "T$id", type = MediaType.Series, status = status,
        poster = poster, currentEp = ep, totalEp = 20, rating = rating,
        tags = tags, updatedAt = updatedAt, seasons = seasons,
        source = source, sourceId = sourceId, sourceTrusted = sourceTrusted,
        episodeNotes = episodeNotes, linkedSeason = linkedSeason
    )

    @Test
    fun `cleared linked season stays cleared under identical linkage`() {
        // Newer local copy deliberately cleared the linked season;
        // the older backup's value must not resurrect it.
        val local = item(
            updatedAt = 5_000, source = "AniList", sourceId = "42", linkedSeason = null,
        )
        val imported = item(
            updatedAt = 1_000, source = "AniList", sourceId = "42", linkedSeason = 2,
        )
        val merged = mergeBackupItems(listOf(local), listOf(imported)).single()
        assertEquals(null, merged.linkedSeason)
    }

    @Test
    fun `linked season arrives with a backup-only linkage`() {
        val local = item(updatedAt = 5_000)
        val imported = item(
            updatedAt = 1_000, source = "AniList", sourceId = "42", linkedSeason = 2,
        )
        val merged = mergeBackupItems(listOf(local), listOf(imported)).single()
        assertEquals(2, merged.linkedSeason)
    }

    @Test
    fun `older backup does not regress newer local progress rating or poster`() {
        val local = item(ep = 12, updatedAt = 5_000, rating = 5, poster = "posters/a.jpg")
        val imported = item(ep = 3, updatedAt = 1_000, rating = 2, poster = "https://x/y.jpg")
        val merged = mergeBackupItems(listOf(local), listOf(imported)).single()
        assertEquals(12, merged.currentEp)
        assertEquals(5, merged.rating)
        assertEquals("posters/a.jpg", merged.poster)
        assertEquals(5_000L, merged.updatedAt)
    }

    @Test
    fun `newer backup wins scalars but progress is still the furthest`() {
        val local = item(ep = 12, updatedAt = 1_000, rating = 5)
        val imported = item(ep = 3, updatedAt = 9_000, rating = 2)
        val merged = mergeBackupItems(listOf(local), listOf(imported)).single()
        assertEquals(12, merged.currentEp)
        assertEquals(2, merged.rating)
    }

    @Test
    fun `tags lists and notes are unioned`() {
        val local = item(tags = listOf("Action"), episodeNotes = mapOf("S1E1" to "local"))
        val imported = item(
            tags = listOf("action", "Drama"),
            episodeNotes = mapOf("S1E1" to "backup", "S1E2" to "kept")
        ).copy(lists = listOf("Favourites"))
        val merged = mergeBackupItems(listOf(local), listOf(imported)).single()
        assertEquals(listOf("Action", "Drama"), merged.tags)
        assertEquals(listOf("Favourites"), merged.lists)
        assertEquals("kept", merged.episodeNotes["S1E2"])
        assertTrue(merged.episodeNotes.containsKey("S1E1"))
    }

    @Test
    fun `season progress merges per season and keeps local episode files`() {
        val local = item(
            seasons = listOf(Season(1, currentEp = 8, totalEp = 12,
                episodes = listOf(EpisodeFile(1, "content://local/1", "e1.mkv"))))
        )
        val imported = item(
            seasons = listOf(
                Season(1, currentEp = 4, totalEp = 12,
                    episodes = listOf(EpisodeFile(1, "content://backup/1", "e1.mkv"),
                        EpisodeFile(2, "content://backup/2", "e2.mkv"))),
                Season(2, currentEp = 2, totalEp = 10)
            )
        )
        val merged = mergeBackupItems(listOf(local), listOf(imported)).single()
        assertEquals(2, merged.seasons.size)
        assertEquals(8, merged.seasons[0].currentEp)
        assertEquals("content://local/1", merged.seasons[0].episodes[0].uri)
        assertEquals(2, merged.seasons[0].episodes.size)
        assertEquals(2, merged.seasons[1].currentEp)
    }

    @Test
    fun `local-only and imported-only titles are both kept in order`() {
        val merged = mergeBackupItems(
            listOf(item("a"), item("b")),
            listOf(item("c"), item("a", ep = 1))
        )
        assertEquals(listOf("c", "a", "b"), merged.map { it.id })
    }

    @Test
    fun `identical confirmed linkage keeps trust, backup-only linkage does not`() {
        val local = item(source = "AniList", sourceId = "42", sourceTrusted = true)
        val imported = item(source = "AniList", sourceId = "42", sourceTrusted = false)
        assertTrue(mergeBackupItems(listOf(local), listOf(imported)).single().sourceTrusted)

        val untrustedLocal = item(source = "", sourceId = "", sourceTrusted = true)
        val backupLinkage = item(source = "AniList", sourceId = "99", sourceTrusted = false)
        val merged = mergeBackupItems(listOf(untrustedLocal), listOf(backupLinkage)).single()
        assertEquals("99", merged.sourceId)
        assertFalse(merged.sourceTrusted)
    }

    @Test
    fun `completed status survives when merged progress completes the title`() {
        val local = item(ep = 20, status = WatchStatus.Completed, updatedAt = 1_000)
        val imported = item(ep = 20, status = WatchStatus.Watching, updatedAt = 9_000)
        val merged = mergeBackupItems(listOf(local), listOf(imported)).single()
        assertEquals(WatchStatus.Completed, merged.status)
    }
}
