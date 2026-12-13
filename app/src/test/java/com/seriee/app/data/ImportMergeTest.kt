package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportMergeTest {

    private fun item(
        id: String,
        title: String = id,
        source: String = "AniList",
        sourceId: String = id,
        type: MediaType = MediaType.Series,
        season: Int = 1,
        currentEp: Int = 0,
        totalEp: Int = 12,
        seasons: List<Season> = emptyList(),
        status: WatchStatus = WatchStatus.PlanToWatch,
        rating: Int = 0,
        tags: List<String> = emptyList(),
        pinned: Boolean = false,
        linkedSeason: Int? = null
    ) = MediaItem(
        id = id,
        title = title,
        type = type,
        status = status,
        poster = "local://poster",
        season = season,
        currentEp = currentEp,
        totalEp = totalEp,
        seasons = seasons,
        pinned = pinned,
        tags = tags,
        rating = rating,
        linkedSeason = linkedSeason,
        source = source,
        sourceId = sourceId
    )

    @Test
    fun `AniList row confirming linkage restates the linked season`() {
        val local = item("anilist-1", sourceId = "42", linkedSeason = 1)
        val imported = item("anilist-1", sourceId = "42", linkedSeason = 2)
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        assertEquals(2, merged.single().linkedSeason)
    }

    @Test
    fun `MAL row preserves the AniList linked season`() {
        // A MAL row never touches the AniList linked season, even when
        // it matches the same local title.
        val local = item("anilist-1", sourceId = "42", linkedSeason = 1)
        val malRow = item(
            "anilist-1", source = "MyAnimeList", sourceId = "42", linkedSeason = 2,
        )
        val (merged, _) = ImportMapper.merge(listOf(malRow), listOf(local))
        assertEquals(1, merged.single().linkedSeason)
    }

    @Test
    fun `new titles are inserted`() {
        val imported = item("anilist-1")
        val (items, result) = ImportMapper.merge(listOf(imported), emptyList())

        assertEquals(1, items.size)
        assertEquals(1, result.added)
        assertEquals(0, result.updated)
    }

    @Test
    fun `progress only ever grows`() {
        val local = item("anilist-1", currentEp = 5, totalEp = 12)
        val higher = item("anilist-1", currentEp = 8, totalEp = 24)
        val (grown, _) = ImportMapper.merge(listOf(higher), listOf(local))
        assertEquals(8, grown.single().currentEp)
        assertEquals(24, grown.single().totalEp)

        val lower = item("anilist-1", currentEp = 2, totalEp = 12)
        val (kept, _) = ImportMapper.merge(listOf(lower), listOf(local))
        assertEquals(5, kept.single().currentEp)
        assertEquals(12, kept.single().totalEp)
    }

    @Test
    fun `status only upgrades`() {
        val local = item("anilist-1", status = WatchStatus.PlanToWatch)
        val imported = item("anilist-1", status = WatchStatus.Watching)
        val (upgraded, _) = ImportMapper.merge(listOf(imported), listOf(local))
        assertEquals(WatchStatus.Watching, upgraded.single().status)

        val completed = item("anilist-1", status = WatchStatus.Completed)
        val downgrade = item("anilist-1", status = WatchStatus.Watching)
        val (kept, _) = ImportMapper.merge(listOf(downgrade), listOf(completed))
        assertEquals(WatchStatus.Completed, kept.single().status)
    }

    @Test
    fun `rating fills blank only`() {
        val local = item("anilist-1", rating = 4)
        val imported = item("anilist-1", rating = 5)
        val (kept, _) = ImportMapper.merge(listOf(imported), listOf(local))
        assertEquals(4, kept.single().rating)

        val blank = item("anilist-2", rating = 0)
        val (filled, _) = ImportMapper.merge(listOf(item("anilist-2", rating = 3)), listOf(blank))
        assertEquals(3, filled.single().rating)
    }

    @Test
    fun `tags union without duplicates`() {
        val local = item("anilist-1", tags = listOf("Action", "Drama"))
        val imported = item("anilist-1", tags = listOf("action", "Comedy"))
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        assertEquals(listOf("Action", "Drama", "Comedy"), merged.single().tags)
    }

    @Test
    fun `merge never truncates local tags to the imported cap`() {
        val localTags = (1..12).map { "Tag$it" }
        val local = item("anilist-1", tags = localTags)
        val imported = item("anilist-1", tags = listOf("Genre1", "Genre2"))
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        assertEquals(localTags + listOf("Genre1", "Genre2"), merged.single().tags)
    }

    @Test
    fun `mal numeric status codes map to watch statuses`() {
        assertEquals(WatchStatus.Watching, ImportMapper.malStatus("1"))
        assertEquals(WatchStatus.Completed, ImportMapper.malStatus("2"))
        assertEquals(WatchStatus.OnHold, ImportMapper.malStatus("3"))
        assertEquals(WatchStatus.Dropped, ImportMapper.malStatus("4"))
        assertEquals(WatchStatus.PlanToWatch, ImportMapper.malStatus("6"))
        assertEquals(WatchStatus.Watching, ImportMapper.malStatus("Watching"))
    }

    @Test
    fun `local-only fields survive the merge`() {
        val local = item("anilist-1", pinned = true).copy(streamUrl = "https://stream", poster = "posters/local.jpg")
        val imported = item("anilist-1").copy(streamUrl = "", poster = "https://remote/poster.jpg")
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertTrue(row.pinned)
        assertEquals("https://stream", row.streamUrl)
        assertEquals("posters/local.jpg", row.poster)
    }

    @Test
    fun `re-import is idempotent`() {
        val imported = item("anilist-1", currentEp = 4, status = WatchStatus.Watching)
        val (first, _) = ImportMapper.merge(listOf(imported), emptyList())
        val (second, result) = ImportMapper.merge(listOf(imported), first)

        assertEquals(1, second.size)
        assertEquals(0, result.added)
        assertEquals(0, result.updated)
        assertEquals(1, result.skipped)
    }

    @Test
    fun `falls back to normalized title when ids are missing`() {
        val local = item("local-1", title = "Some: Show", source = "", sourceId = "", currentEp = 1)
        val imported = item("anilist-9", title = "Some Show", source = "AniList", sourceId = "9", currentEp = 2)
        val (merged, result) = ImportMapper.merge(listOf(imported), listOf(local))

        assertEquals(1, merged.size)
        assertEquals(0, result.added)
        assertEquals(1, result.updated)
        assertEquals("local-1", merged.single().id)
        assertEquals(2, merged.single().currentEp)
    }

    @Test
    fun `non-Latin titles match only the corresponding existing title`() {
        val local = item(
            id = "local-ja",
            title = "進撃の巨人",
            source = "",
            sourceId = "",
            currentEp = 1,
        )
        val unrelated = item(
            id = "local-ja-unrelated",
            title = "鋼の錬金術師",
            source = "",
            sourceId = "",
            currentEp = 2,
        )
        val imported = item(
            id = "imported-ja",
            title = "進撃の巨人",
            source = "AniList",
            sourceId = "",
            currentEp = 5,
        )

        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local, unrelated))

        assertEquals(5, merged.first { it.id == local.id }.currentEp)
        assertEquals(2, merged.first { it.id == unrelated.id }.currentEp)
    }

    @Test
    fun `duplicate normalized titles do not silently overwrite each other`() {
        val first = item(id = "duplicate-a", title = "進撃の巨人", source = "", sourceId = "", currentEp = 1)
        val second = item(id = "duplicate-b", title = "進撃の巨人", source = "", sourceId = "", currentEp = 2)
        val imported = item(id = "imported", title = "進撃の巨人", source = "AniList", sourceId = "", currentEp = 5)

        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(first, second))

        assertEquals(1, merged.first { it.id == first.id }.currentEp)
        assertEquals(2, merged.first { it.id == second.id }.currentEp)
    }

    @Test
    fun `replace keeps only the imported set`() {
        val local = item("local-1", title = "Keep?", sourceId = "1")
        val imported = listOf(item("anilist-2", sourceId = "2"), item("anilist-3", sourceId = "3"))
        val (items, result) = ImportMapper.replace(imported)

        assertEquals(2, items.size)
        assertEquals(2, result.added)
        assertTrue(items.none { it.id == local.id })
    }

    @Test
    fun `preview counts new updated and unchanged`() {
        val local = item("anilist-1", currentEp = 5)
        val imported = listOf(
            item("anilist-1", currentEp = 8),
            item("anilist-2", currentEp = 1)
        )
        val preview = ImportMapper.preview(imported, listOf(local))

        assertEquals(2, preview.total)
        assertEquals(1, preview.newCount)
        assertEquals(1, preview.updatedCount)
        assertEquals(0, preview.unchangedCount)
    }

    // ------------------------------------------------------- season-aware

    @Test
    fun `re-import raises the matching season inside the local season list`() {
        // The issue-#119 scenario: the flat max-merge alone would keep
        // currentEp at 15 (the imported flat 10 loses), so the season list
        // the UI reads never moved. The season merge must land the imported
        // progress in season 2 itself.
        val local = item(
            "anilist-1",
            season = 2,
            currentEp = 15,
            totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 3, 24))
        )
        val imported = item("anilist-1", season = 2, currentEp = 10, totalEp = 24)
        val (merged, result) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(listOf(Season(1, 12, 12), Season(2, 10, 24)), row.seasons)
        assertEquals(22, row.currentEp)
        assertEquals(36, row.totalEp)
        assertEquals(2, row.season)
        assertEquals(22, row.watchedEpisodes)
        assertEquals(1, result.updated)
    }

    @Test
    fun `season raise counts as updated in preview even when the flat counters do not move`() {
        val local = item(
            "anilist-1",
            season = 2,
            currentEp = 15,
            totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 3, 24))
        )
        val imported = item("anilist-1", season = 2, currentEp = 10, totalEp = 24)
        val preview = ImportMapper.preview(listOf(imported), listOf(local))

        assertEquals(1, preview.updatedCount)
        assertEquals(0, preview.unchangedCount)
    }

    @Test
    fun `re-import adds a season the local item does not track yet`() {
        val local = item(
            "anilist-1",
            season = 1,
            currentEp = 12,
            totalEp = 12,
            seasons = listOf(Season(1, 12, 12))
        )
        val imported = item("anilist-1", season = 2, currentEp = 5, totalEp = 13)
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(listOf(Season(1, 12, 12), Season(2, 5, 13)), row.seasons)
        assertEquals(17, row.currentEp)
        assertEquals(25, row.totalEp)
        assertEquals(2, row.season)
    }

    @Test
    fun `season merge never lowers a season and a no-op re-import is skipped`() {
        val local = item(
            "anilist-1",
            season = 2,
            currentEp = 22,
            totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 10, 24))
        )
        // Lower progress AND a lower total for the same season: neither may
        // shrink the local season.
        val imported = item("anilist-1", season = 2, currentEp = 4, totalEp = 12)
        val (merged, result) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(listOf(Season(1, 12, 12), Season(2, 10, 24)), row.seasons)
        assertEquals(22, row.currentEp)
        assertEquals(36, row.totalEp)
        assertEquals(0, result.updated)
        assertEquals(1, result.skipped)
    }

    @Test
    fun `imported season total raises the local season total`() {
        val local = item(
            "anilist-1",
            season = 2,
            currentEp = 15,
            totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 3, 24))
        )
        val imported = item("anilist-1", season = 2, currentEp = 3, totalEp = 26)
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(listOf(Season(1, 12, 12), Season(2, 3, 26)), row.seasons)
        assertEquals(15, row.currentEp)
        assertEquals(38, row.totalEp)
    }

    @Test
    fun `season re-import is idempotent`() {
        val local = item(
            "anilist-1",
            season = 2,
            currentEp = 15,
            totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 3, 24))
        )
        val imported = item("anilist-1", season = 2, currentEp = 10, totalEp = 24)
        val (first, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val (second, result) = ImportMapper.merge(listOf(imported), first)

        assertEquals(first.single().seasons, second.single().seasons)
        assertEquals(0, result.updated)
        assertEquals(1, result.skipped)
    }

    @Test
    fun `imported item carrying its own seasons merges each season`() {
        val local = item(
            "anilist-1",
            season = 2,
            currentEp = 14,
            totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 2, 24))
        )
        val imported = item(
            "anilist-1",
            season = 2,
            currentEp = 21,
            totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 9, 24))
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(listOf(Season(1, 12, 12), Season(2, 9, 24)), row.seasons)
        assertEquals(21, row.currentEp)
        assertEquals(36, row.totalEp)
    }

    @Test
    fun `item without seasons keeps the flat merge and stays season-less`() {
        val local = item("anilist-1", season = 1, currentEp = 5, totalEp = 12)
        val imported = item("anilist-1", season = 1, currentEp = 8, totalEp = 12)
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(8, row.currentEp)
        assertEquals(12, row.totalEp)
        assertTrue(row.seasons.isEmpty())
    }

    @Test
    fun `movie merge never touches the season list`() {
        val local = item(
            "anilist-1",
            type = MediaType.Movie,
            season = 1,
            currentEp = 0,
            totalEp = 1,
            seasons = listOf(Season(1, 0, 1))
        )
        val imported = item(
            "anilist-1",
            type = MediaType.Movie,
            season = 1,
            currentEp = 1,
            totalEp = 1
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(1, row.currentEp)
        assertEquals(listOf(Season(1, 0, 1)), row.seasons)
    }

    // ------------------------------------------- per-season title matching

    @Test
    fun `per-season entry matches the base-title item that tracks that season`() {
        // Issue #159: AniList lists "X Season 2" while the local
        // multi-season item is titled "X". The entry must merge into the
        // local item's season 2 instead of becoming a duplicate.
        val local = item(
            "local-x", title = "X", source = "", sourceId = "",
            season = 2, currentEp = 15, totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 3, 24)),
            status = WatchStatus.Watching
        )
        val imported = item(
            "anilist-2", title = "X Season 2", sourceId = "2",
            season = 2, currentEp = 10, totalEp = 24,
            status = WatchStatus.Watching
        )
        val (merged, result) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(0, result.added)
        assertEquals(listOf(Season(1, 12, 12), Season(2, 10, 24)), row.seasons)
        assertEquals(22, row.currentEp)
    }

    @Test
    fun `season entries for the same local item accumulate instead of skipping`() {
        val local = item(
            "local-x", title = "X", source = "", sourceId = "",
            season = 2, currentEp = 13, totalEp = 36,
            seasons = listOf(Season(1, 10, 12), Season(2, 3, 24)),
            status = WatchStatus.Watching
        )
        val imported = listOf(
            item("anilist-1", title = "X", sourceId = "1", season = 1,
                currentEp = 12, totalEp = 12, status = WatchStatus.Completed),
            item("anilist-2", title = "X Season 2", sourceId = "2", season = 2,
                currentEp = 10, totalEp = 24, status = WatchStatus.Watching)
        )
        val (merged, result) = ImportMapper.merge(imported, listOf(local))
        val row = merged.single()

        assertEquals(0, result.added)
        assertEquals(2, result.updated)
        assertEquals(listOf(Season(1, 12, 12), Season(2, 10, 24)), row.seasons)
        assertEquals(22, row.currentEp)
        // Season 2 is unfinished, so the Completed season-1 entry must not
        // complete the whole item (issue #160).
        assertEquals(WatchStatus.Watching, row.status)
    }

    @Test
    fun `per-season title variants all match the base title`() {
        val titles = listOf("X 2nd Season", "X Season II", "X Part 2", "X S2", "X: Season 2")
        titles.forEach { title ->
            val local = item(
                "local-x", title = "X", source = "", sourceId = "",
                season = 2, currentEp = 15, totalEp = 36,
                seasons = listOf(Season(1, 12, 12), Season(2, 3, 24)),
                status = WatchStatus.Watching
            )
            val imported = item(
                "anilist-2", title = title, sourceId = "2",
                season = 2, currentEp = 10, totalEp = 24,
                status = WatchStatus.Watching
            )
            val (merged, result) = ImportMapper.merge(listOf(imported), listOf(local))
            assertEquals("title: $title", 0, result.added)
            assertEquals("title: $title", 10, merged.single().seasons[1].currentEp)
        }
    }

    @Test
    fun `ambiguous base title does not match`() {
        // The #141 guard still applies to the base-title fallback.
        val seasons = listOf(Season(1, 12, 12), Season(2, 3, 24))
        val first = item("local-a", title = "X", source = "", sourceId = "",
            season = 2, currentEp = 15, totalEp = 36, seasons = seasons)
        val second = item("local-b", title = "X", source = "", sourceId = "",
            season = 2, currentEp = 15, totalEp = 36, seasons = seasons)
        val imported = item("anilist-2", title = "X Season 2", sourceId = "",
            season = 2, currentEp = 10, totalEp = 24)
        val (merged, result) = ImportMapper.merge(listOf(imported), listOf(first, second))

        assertEquals(1, result.added)
        assertEquals(3, merged.size)
        assertEquals(3, merged.first { it.id == "local-a" }.seasons[1].currentEp)
        assertEquals(3, merged.first { it.id == "local-b" }.seasons[1].currentEp)
    }

    @Test
    fun `base title does not match when the local item does not track that season`() {
        val local = item(
            "local-x", title = "X", source = "", sourceId = "",
            season = 1, currentEp = 12, totalEp = 12,
            seasons = listOf(Season(1, 12, 12))
        )
        val imported = item(
            "anilist-2", title = "X Season 2", sourceId = "2",
            season = 2, currentEp = 10, totalEp = 24
        )
        val (merged, result) = ImportMapper.merge(listOf(imported), listOf(local))

        assertEquals(1, result.added)
        assertEquals(2, merged.size)
    }

    // ------------------------------------------------- status reconciliation

    @Test
    fun `completed item demotes to watching when the merge grows the total`() {
        val local = item(
            "anilist-1", season = 1, currentEp = 12, totalEp = 12,
            seasons = listOf(Season(1, 12, 12)),
            status = WatchStatus.Completed
        )
        val imported = item(
            "anilist-1", season = 1, currentEp = 12, totalEp = 24,
            status = WatchStatus.Watching
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(listOf(Season(1, 12, 24)), row.seasons)
        assertEquals(WatchStatus.Watching, row.status)
    }

    @Test
    fun `completed season entry does not complete an item with unfinished seasons`() {
        val local = item(
            "anilist-1", season = 2, currentEp = 15, totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 3, 24)),
            status = WatchStatus.Watching
        )
        val imported = item(
            "anilist-1", season = 1, currentEp = 12, totalEp = 12,
            status = WatchStatus.Completed
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))

        assertEquals(WatchStatus.Watching, merged.single().status)
    }

    @Test
    fun `completed entry completes the item when every season is finished`() {
        val local = item(
            "anilist-1", season = 2, currentEp = 35, totalEp = 36,
            seasons = listOf(Season(1, 12, 12), Season(2, 23, 24)),
            status = WatchStatus.Watching
        )
        val imported = item(
            "anilist-1", season = 2, currentEp = 24, totalEp = 24,
            status = WatchStatus.Completed
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(36, row.currentEp)
        assertEquals(WatchStatus.Completed, row.status)
    }

    @Test
    fun `season added from an in-progress entry with unknown total is not born finished`() {
        // Issue #160: AniList reports no total, so the mapped entry arrives
        // as 5/5. The new season must stay open-ended.
        val local = item(
            "anilist-1", season = 1, currentEp = 12, totalEp = 12,
            seasons = listOf(Season(1, 12, 12)),
            status = WatchStatus.Watching
        )
        val imported = item(
            "anilist-1", season = 2, currentEp = 5, totalEp = 5,
            status = WatchStatus.Watching
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(listOf(Season(1, 12, 12), Season(2, 5, 6)), row.seasons)
        assertTrue(EpisodeProgressRules.canIncrement(row))
        assertEquals(WatchStatus.Watching, row.status)
    }

    @Test
    fun `completed re-import settles the unknown-total placeholder`() {
        val local = item(
            "anilist-1", season = 2, currentEp = 17, totalEp = 18,
            seasons = listOf(Season(1, 12, 12), Season(2, 5, 6)),
            status = WatchStatus.Watching
        )
        val imported = item(
            "anilist-1", season = 2, currentEp = 5, totalEp = 5,
            status = WatchStatus.Completed
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(listOf(Season(1, 12, 12), Season(2, 5, 5)), row.seasons)
        assertEquals(17, row.totalEp)
        assertEquals(WatchStatus.Completed, row.status)
    }

    @Test
    fun `completed re-import settles the flat unknown-total placeholder`() {
        val local = item(
            "anilist-1", season = 1, currentEp = 5, totalEp = 6,
            status = WatchStatus.Watching
        )
        val imported = item(
            "anilist-1", season = 1, currentEp = 5, totalEp = 5,
            status = WatchStatus.Completed
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(5, row.totalEp)
        assertEquals(WatchStatus.Completed, row.status)
    }

    @Test
    fun `unknown total maps open-ended unless completed`() {
        val watching = ImportMapper.fromAniList(
            listOf(
                AniListEntry(
                    id = 7L, title = "Airing Show", format = "TV",
                    totalEpisodes = 0, progress = 5, score10 = 0.0,
                    status = "CURRENT", poster = "", genres = emptyList(),
                    description = "", notes = ""
                )
            )
        ).single()
        assertEquals(5, watching.currentEp)
        assertEquals(6, watching.totalEp)

        val completed = ImportMapper.fromMal(
            listOf(
                MalEntry(
                    id = "7", title = "Finished Show", type = "TV",
                    totalEpisodes = 0, watchedEpisodes = 5, score = 0,
                    status = "Completed", image = "", tags = emptyList(),
                    comments = ""
                )
            )
        ).single()
        assertEquals(5, completed.currentEp)
        assertEquals(5, completed.totalEp)
    }

    @Test
    fun `duplicate and out-of-order seasons are normalized before merging`() {
        val local = item(
            "anilist-1",
            season = 2,
            currentEp = 15,
            totalEp = 25,
            seasons = listOf(
                Season(2, 3, 12, listOf(EpisodeFile(1, "content://s2e1", "S2E1"))),
                Season(1, 10, 12),
                Season(1, 12, 13, listOf(EpisodeFile(1, "content://s1e1", "S1E1")))
            )
        )
        val imported = item(
            "anilist-1",
            season = 2,
            currentEp = 17,
            totalEp = 25,
            seasons = listOf(Season(2, 5, 12), Season(2, 4, 12))
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        val row = merged.single()

        assertEquals(listOf(1, 2), row.seasons.map { it.number })
        assertEquals(12, row.seasons[0].currentEp)
        assertEquals(13, row.seasons[0].totalEp)
        assertEquals(listOf(EpisodeFile(1, "content://s1e1", "S1E1")), row.seasons[0].episodes)
        assertEquals(5, row.seasons[1].currentEp)
        assertEquals(listOf(EpisodeFile(1, "content://s2e1", "S2E1")), row.seasons[1].episodes)
        assertEquals(17, row.currentEp)
        assertEquals(25, row.totalEp)
    }

    @Test
    fun `importing season 1 does not move an unfinished active season`() {
        // User is rewatching season 2; a season-1 entry must not yank the
        // active season back to the first unfinished one.
        val local = item(
            "local-x", title = "X", source = "", sourceId = "",
            season = 2, currentEp = 15, totalEp = 36,
            seasons = listOf(Season(1, 10, 12), Season(2, 5, 24)),
            status = WatchStatus.Watching
        )
        val imported = item(
            "anilist-1", title = "X", sourceId = "1", season = 1,
            currentEp = 12, totalEp = 12, status = WatchStatus.Completed
        )
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        assertEquals(2, merged.single().season)
        assertEquals(listOf(Season(1, 12, 12), Season(2, 5, 24)), merged.single().seasons)
    }

    @Test
    fun `flat counter never exceeds the flat total after season merge`() {
        val local = item(
            "anilist-1", season = 1, currentEp = 50, totalEp = 24,
            seasons = listOf(Season(1, 12, 12), Season(2, 3, 12)),
            status = WatchStatus.Watching
        )
        val imported = item("anilist-1", season = 1, currentEp = 12, totalEp = 12)
        val (merged, _) = ImportMapper.merge(listOf(imported), listOf(local))
        assertEquals(24, merged.single().totalEp)
        assertEquals(24, merged.single().currentEp)
    }

    @Test
    fun `preview accumulates per-season entries like merge`() {
        val local = item(
            "local-x", title = "X", source = "", sourceId = "",
            season = 2, currentEp = 13, totalEp = 36,
            seasons = listOf(Season(1, 10, 12), Season(2, 3, 24)),
            status = WatchStatus.Watching
        )
        val imported = listOf(
            item("anilist-1", title = "X", sourceId = "1", season = 1,
                currentEp = 12, totalEp = 12, status = WatchStatus.Completed),
            // Same season-1 entry again under another id: after the first
            // merge it changes nothing, so preview must call it unchanged.
            item("anilist-1b", title = "X", sourceId = "1", season = 1,
                currentEp = 12, totalEp = 12, status = WatchStatus.Completed)
        )
        val preview = ImportMapper.preview(imported, listOf(local))
        val (_, result) = ImportMapper.merge(imported, listOf(local))
        assertEquals(result.updated, preview.updatedCount)
        assertEquals(result.skipped, preview.unchangedCount)
        assertEquals(1, preview.updatedCount)
        assertEquals(1, preview.unchangedCount)
    }

    @Test
    fun `renamed local title matches through altTitles`() {
        val local = item(
            "local-1", title = "My Custom Name", source = "", sourceId = "",
            currentEp = 3
        ).copy(altTitles = listOf("Original Romaji Title"))
        val imported = item(
            "anilist-9", title = "Original Romaji Title", sourceId = "9", currentEp = 7
        )
        val (merged, result) = ImportMapper.merge(listOf(imported), listOf(local))
        assertEquals(0, result.added)
        assertEquals(1, merged.size)
        assertEquals(7, merged.single().currentEp)
        assertEquals("My Custom Name", merged.single().title)
    }

    @Test
    fun `title fallback refuses a same-source remake with a different id`() {
        val local = item(
            "anilist-100", title = "Fruits Basket", sourceId = "100", currentEp = 26, totalEp = 26,
            status = WatchStatus.Completed
        )
        val remake = item(
            "anilist-200", title = "Fruits Basket", sourceId = "200", currentEp = 5, totalEp = 25,
            status = WatchStatus.Watching
        )
        val (merged, result) = ImportMapper.merge(listOf(remake), listOf(local))
        assertEquals(1, result.added)
        assertEquals(2, merged.size)
        assertEquals(26, merged.first { it.id == "anilist-100" }.currentEp)
    }

    @Test
    fun `same numeric id across types disambiguates by type`() {
        // TMDB movie 123 and TV 123 share the numeric id space.
        val movie = item(
            "local-movie", title = "Some Movie", source = "TMDB", sourceId = "123",
            type = MediaType.Movie, currentEp = 1, totalEp = 1
        )
        val show = item(
            "local-show", title = "Some Show", source = "TMDB", sourceId = "123",
            type = MediaType.Series, currentEp = 3, totalEp = 12
        )
        val importedShow = item(
            "imported", title = "Some Show", source = "TMDB", sourceId = "123",
            type = MediaType.Series, currentEp = 8, totalEp = 12
        )
        val (merged, result) = ImportMapper.merge(listOf(importedShow), listOf(movie, show))
        assertEquals(0, result.added)
        assertEquals(8, merged.first { it.id == "local-show" }.currentEp)
        assertEquals(1, merged.first { it.id == "local-movie" }.currentEp)
    }
}
