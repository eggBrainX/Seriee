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

    @Test
    fun `sparse newer copy defaults do not wipe local fields`() {
        // A sparse/older-format backup parses with defaults; even when
        // its copy is nominally newer those defaults must not erase
        // the local title/type/season/status/opt-ins/collection/
        // poster-language.
        val local = item(updatedAt = 1_000, status = WatchStatus.Dropped).copy(
            title = "Real Title", type = MediaType.Movie, season = 3,
            pinned = true, reminderEnabled = true, notificationsMuted = true,
            collection = "Franchise", posterLanguage = PosterLanguage.Japanese
        )
        val imported = item(updatedAt = 9_000).copy(title = "")
        val outcome = mergeBackupItemsWithSummary(listOf(local), listOf(imported))
        val merged = outcome.items.single()
        assertEquals("Real Title", merged.title)
        assertEquals(MediaType.Movie, merged.type)
        assertEquals(3, merged.season)
        assertEquals(WatchStatus.Dropped, merged.status)
        assertTrue(merged.pinned)
        assertTrue(merged.reminderEnabled)
        assertTrue(merged.notificationsMuted)
        assertEquals("Franchise", merged.collection)
        assertEquals(PosterLanguage.Japanese, merged.posterLanguage)
        // Every fallback except the title is ambiguous without a
        // tombstone: type, season, status, pin, reminder, mute,
        // collection, poster language.
        assertEquals(8, outcome.ambiguousKept)
        assertEquals(0, outcome.deletionsKept)
    }

    @Test
    fun `deliberate switch to defaults sticks via tombstones`() {
        val before = item(updatedAt = 1_000, status = WatchStatus.Dropped).copy(
            type = MediaType.Movie, season = 3, pinned = true,
            reminderEnabled = true, notificationsMuted = true,
            collection = "Franchise", posterLanguage = PosterLanguage.Japanese
        )
        val cleared = item(updatedAt = 9_000) // all defaults
        val stamped = stampDeletedFields(before, cleared, now = 8_000L)
        val outcome = mergeBackupItemsWithSummary(listOf(stamped), listOf(before))
        val merged = outcome.items.single()
        assertEquals(MediaType.Series, merged.type)
        assertEquals(1, merged.season)
        assertEquals(WatchStatus.Watching, merged.status)
        assertFalse(merged.pinned)
        assertFalse(merged.reminderEnabled)
        assertFalse(merged.notificationsMuted)
        assertEquals("", merged.collection)
        assertEquals(null, merged.posterLanguage)
        assertEquals(8, outcome.deletionsKept)
        assertEquals(0, outcome.ambiguousKept)
    }

    @Test
    fun `unpin sticks over an older pinned backup`() {
        val local = item(updatedAt = 9_000).copy(
            deletedFields = mapOf(DeletedField.PINNED to 8_000L)
        )
        val imported = item(updatedAt = 1_000).copy(pinned = true)
        val outcome = mergeBackupItemsWithSummary(listOf(local), listOf(imported))
        assertFalse(outcome.items.single().pinned)
        assertEquals(1, outcome.deletionsKept)
    }

    @Test
    fun `video path uri and release date tombstones stay cleared`() {
        val before = item(updatedAt = 1_000).copy(
            videoPath = "movie.mkv", videoUri = "content://x/1",
            releaseDate = 123_456L
        )
        val stamped = stampDeletedFields(before, item(updatedAt = 9_000), now = 8_000L)
        assertEquals(8_000L, stamped.deletedFields[DeletedField.VIDEO_PATH])
        assertEquals(8_000L, stamped.deletedFields[DeletedField.VIDEO_URI])
        assertEquals(8_000L, stamped.deletedFields[DeletedField.RELEASE_DATE])

        val outcome = mergeBackupItemsWithSummary(listOf(stamped), listOf(before))
        val merged = outcome.items.single()
        assertEquals("", merged.videoPath)
        assertEquals("", merged.videoUri)
        assertEquals(null, merged.releaseDate)
        assertEquals(3, outcome.deletionsKept)
        assertEquals(0, outcome.ambiguousKept)
    }

    @Test
    fun `video fields fall back ambiguously without tombstones`() {
        val local = item(updatedAt = 1_000).copy(
            videoPath = "movie.mkv", videoUri = "content://x/1",
            releaseDate = 123_456L
        )
        val imported = item(updatedAt = 9_000)
        val outcome = mergeBackupItemsWithSummary(listOf(local), listOf(imported))
        val merged = outcome.items.single()
        assertEquals("movie.mkv", merged.videoPath)
        assertEquals("content://x/1", merged.videoUri)
        assertEquals(123_456L, merged.releaseDate)
        assertEquals(3, outcome.ambiguousKept)
    }

    @Test
    fun `unlink stays unlinked instead of resurrecting via fallback`() {
        val before = item(
            updatedAt = 1_000, source = "AniList", sourceId = "42",
            linkedSeason = 2
        )
        val stamped = stampDeletedFields(before, item(updatedAt = 9_000), now = 8_000L)
        assertEquals(8_000L, stamped.deletedFields[DeletedField.LINKAGE])

        val outcome = mergeBackupItemsWithSummary(listOf(stamped), listOf(before))
        val merged = outcome.items.single()
        assertEquals("", merged.source)
        assertEquals("", merged.sourceId)
        assertEquals(null, merged.linkedSeason)
        assertEquals(1, outcome.deletionsKept)
    }

    @Test
    fun `deleted season and episode file stay deleted`() {
        val before = item(
            updatedAt = 1_000,
            seasons = listOf(
                Season(1, currentEp = 2, totalEp = 12, episodes = listOf(
                    EpisodeFile(1, "content://x/1", "e1.mkv"),
                    EpisodeFile(2, "content://x/2", "e2.mkv")
                )),
                Season(2, currentEp = 0, totalEp = 10, episodes = listOf(
                    EpisodeFile(1, "content://x/s2e1", "s2e1.mkv")
                ))
            )
        )
        val after = item(
            updatedAt = 9_000,
            seasons = listOf(
                Season(1, currentEp = 2, totalEp = 12, episodes = listOf(
                    EpisodeFile(1, "content://x/1", "e1.mkv")
                ))
            )
        )
        val stamped = stampDeletedFields(before, after, now = 8_000L)
        assertEquals(8_000L, stamped.deletedFields[DeletedField.seasonRemoved(2)])
        assertEquals(8_000L, stamped.deletedFields[DeletedField.episodeFile(1, 2)])
        assertEquals(8_000L, stamped.deletedFields[DeletedField.episodeFile(2, 1)])

        val outcome = mergeBackupItemsWithSummary(listOf(stamped), listOf(before))
        val merged = outcome.items.single()
        assertEquals(listOf(1), merged.seasons.map { it.number })
        assertEquals(listOf(1), merged.seasons.single().episodes.map { it.number })
        // Season 2 as a whole, plus S1E2; S2's file goes with its season.
        assertEquals(2, outcome.deletionsKept)
        assertEquals(0, outcome.ambiguousKept)
    }

    @Test
    fun `deleting every season is not undone by an older backup`() {
        val before = item(
            updatedAt = 1_000,
            seasons = listOf(Season(1, currentEp = 2, totalEp = 12))
        )
        val stamped = stampDeletedFields(before, item(updatedAt = 9_000), now = 8_000L)
        val merged = mergeBackupItems(listOf(stamped), listOf(before)).single()
        assertTrue(merged.seasons.isEmpty())
    }

    @Test
    fun `season only in older backup is kept and counted ambiguous`() {
        val local = item(
            updatedAt = 9_000,
            seasons = listOf(Season(1, currentEp = 2, totalEp = 12))
        )
        val imported = item(
            updatedAt = 1_000,
            seasons = listOf(
                Season(1, currentEp = 2, totalEp = 12),
                Season(2, currentEp = 0, totalEp = 10)
            )
        )
        val outcome = mergeBackupItemsWithSummary(listOf(local), listOf(imported))
        assertEquals(listOf(1, 2), outcome.items.single().seasons.map { it.number })
        assertEquals(1, outcome.ambiguousKept)
    }

    @Test
    fun `missing updatedAt is oldest and loses to local`() {
        val local = item(updatedAt = 1_000, rating = 5)
        val imported = item(updatedAt = 0L, rating = 2)
        val merged = mergeBackupItems(
            listOf(local), listOf(imported), now = 10_000L
        ).single()
        assertEquals(5, merged.rating)
        assertEquals(1_000L, merged.updatedAt)
    }

    @Test
    fun `future updatedAt is clamped and not propagated`() {
        val now = 10_000L
        val local = item(updatedAt = 1_000, rating = 5)
        // Backup from a clock 7 days ahead: it may win this merge as
        // "now", but the merged item must not stay future-dated.
        val imported = item(updatedAt = now + 7L * 86_400_000L, rating = 2)
        val merged = mergeBackupItems(listOf(local), listOf(imported), now = now).single()
        assertEquals(now, merged.updatedAt)

        // Both sides future-dated: clamped to a tie, local wins.
        val futureLocal = item(updatedAt = now + 86_400_000L, rating = 5)
        val mergedTie = mergeBackupItems(
            listOf(futureLocal), listOf(imported), now = now
        ).single()
        assertEquals(5, mergedTie.rating)
        assertEquals(now, mergedTie.updatedAt)

        // Imported-only future items are clamped too.
        val only = mergeBackupItems(
            emptyList(), listOf(item("z", updatedAt = now + 86_400_000L)), now = now
        ).single()
        assertEquals(now, only.updatedAt)
    }

    @Test
    fun `future tombstone is clamped before comparison`() {
        val now = 10_000L
        // Tombstone stamped "in the future" against a local copy edited
        // at 9_500: clamped to now it still postdates 1_000, so the
        // deletion holds, and the stored tombstone is clamped too.
        val local = item(updatedAt = 9_500).copy(
            deletedFields = mapOf(DeletedField.RATING to now + 86_400_000L)
        )
        val imported = item(updatedAt = 1_000, rating = 4)
        val merged = mergeBackupItems(listOf(local), listOf(imported), now = now).single()
        assertEquals(0, merged.rating)
        assertEquals(now, merged.deletedFields[DeletedField.RATING])
    }

    @Test
    fun `long tag tombstone key is hashed under the parser cap and matches`() {
        val longTag = "x".repeat(300)
        val key = DeletedField.tag(longTag)
        assertTrue(key.length <= DeletedField.MAX_KEY_CHARS)
        // Short values keep the legacy plain form.
        assertEquals("tag:drama", DeletedField.tag("Drama"))

        val before = item(updatedAt = 1_000, tags = listOf(longTag))
        val stamped = stampDeletedFields(before, item(updatedAt = 9_000), now = 8_000L)
        assertEquals(8_000L, stamped.deletedFields[key])
        assertTrue(stamped.deletedFields.keys.all { it.length <= 200 })

        val outcome = mergeBackupItemsWithSummary(listOf(stamped), listOf(before))
        assertTrue(outcome.items.single().tags.isEmpty())
        assertEquals(1, outcome.deletionsKept)
    }

    @Test
    fun `legacy over-long plain tombstone key is normalised in merge`() {
        val longTag = "y".repeat(300)
        val local = item(updatedAt = 9_000).copy(
            deletedFields = mapOf("tag:$longTag" to 8_000L)
        )
        val imported = item(updatedAt = 1_000, tags = listOf(longTag))
        val outcome = mergeBackupItemsWithSummary(listOf(local), listOf(imported))
        val merged = outcome.items.single()
        assertTrue(merged.tags.isEmpty())
        assertEquals(1, outcome.deletionsKept)
        assertTrue(merged.deletedFields.keys.all { it.length <= 200 })
    }
}
