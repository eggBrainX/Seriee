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
    fun `tombstoned rating tag and note stay deleted over an older backup`() {
        val local = item(updatedAt = 9_000).copy(
            deletedFields = mapOf(
                DeletedField.RATING to 8_000L,
                DeletedField.tag("Drama") to 8_000L,
                DeletedField.episodeNote("S1E1") to 8_000L
            )
        )
        val imported = item(
            updatedAt = 1_000, rating = 4, tags = listOf("Drama"),
            episodeNotes = mapOf("S1E1" to "old note")
        )
        val outcome = mergeBackupItemsWithSummary(listOf(local), listOf(imported))
        val merged = outcome.items.single()
        assertEquals(0, merged.rating)
        assertTrue(merged.tags.isEmpty())
        assertTrue(merged.episodeNotes.isEmpty())
        assertEquals(3, outcome.deletionsKept)
        assertEquals(0, outcome.ambiguousKept)
        // Tombstones survive the merge for the next older backup.
        assertEquals(3, merged.deletedFields.size)
    }

    @Test
    fun `value re-added after the tombstone wins and drops it`() {
        val local = item(updatedAt = 5_000).copy(
            deletedFields = mapOf(DeletedField.RATING to 4_000L)
        )
        // The backup copy was edited after the deletion and carries a
        // rating again: the re-add wins.
        val imported = item(updatedAt = 9_000, rating = 3)
        val outcome = mergeBackupItemsWithSummary(listOf(local), listOf(imported))
        val merged = outcome.items.single()
        assertEquals(3, merged.rating)
        assertFalse(merged.deletedFields.containsKey(DeletedField.RATING))
        assertEquals(0, outcome.deletionsKept)
    }

    @Test
    fun `pre-tombstone backup values are kept and counted ambiguous`() {
        val local = item(updatedAt = 9_000)
        val imported = item(updatedAt = 1_000, rating = 4, tags = listOf("Drama"))
        val outcome = mergeBackupItemsWithSummary(listOf(local), listOf(imported))
        val merged = outcome.items.single()
        assertEquals(4, merged.rating)
        assertEquals(listOf("Drama"), merged.tags)
        assertEquals(0, outcome.deletionsKept)
        assertEquals(2, outcome.ambiguousKept)
    }

    @Test
    fun `stampDeletedFields records clearings and drops restored values`() {
        val before = item(rating = 5, tags = listOf("Action", "Drama"),
            episodeNotes = mapOf("S1E1" to "note"))
        val cleared = item(rating = 0, tags = listOf("Action"))
        val stamped = stampDeletedFields(before, cleared, now = 7_000L)
        assertEquals(7_000L, stamped.deletedFields[DeletedField.RATING])
        assertEquals(7_000L, stamped.deletedFields[DeletedField.tag("Drama")])
        assertEquals(7_000L, stamped.deletedFields[DeletedField.episodeNote("S1E1")])
        assertFalse(stamped.deletedFields.containsKey(DeletedField.tag("Action")))

        val restored = stampDeletedFields(stamped, stamped.copy(rating = 2), now = 8_000L)
        assertFalse(restored.deletedFields.containsKey(DeletedField.RATING))
        // Untouched tombstones keep their original timestamp.
        assertEquals(7_000L, restored.deletedFields[DeletedField.tag("Drama")])
    }

    @Test
    fun `completed status survives when merged progress completes the title`() {
        val local = item(ep = 20, status = WatchStatus.Completed, updatedAt = 1_000)
        val imported = item(ep = 20, status = WatchStatus.Watching, updatedAt = 9_000)
        val merged = mergeBackupItems(listOf(local), listOf(imported)).single()
        assertEquals(WatchStatus.Completed, merged.status)
    }
}
