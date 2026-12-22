package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryHealthTest {

    private val now = 1_800_000_000_000L

    private fun item(
        id: String = "1",
        title: String = "Frieren",
        type: MediaType = MediaType.Series,
        status: WatchStatus = WatchStatus.Watching,
        poster: String = "https://cdn.example/p.jpg",
        currentEp: Int = 5,
        totalEp: Int = 28,
        seasons: List<Season> = listOf(Season(1, currentEp = 5, totalEp = 28)),
        source: String = "",
        sourceId: String = "",
        sourceTrusted: Boolean = true,
        rating: Int = 4,
        tags: List<String> = emptyList(),
        updatedAt: Long = now
    ) = MediaItem(
        id = id, title = title, type = type, status = status, poster = poster,
        currentEp = currentEp, totalEp = totalEp, seasons = seasons,
        source = source, sourceId = sourceId, sourceTrusted = sourceTrusted,
        rating = rating, tags = tags, updatedAt = updatedAt
    )

    private fun kinds(items: List<MediaItem>) =
        analyzeLibraryHealth(items, now = now).map { it.kind }

    @Test
    fun healthyLibraryReportsNothing() {
        assertTrue(analyzeLibraryHealth(listOf(item()), now = now).isEmpty())
    }

    @Test
    fun duplicatesByTitleAndLinkageAreSeparateGroups() {
        // A duplicates B by title and C by linkage; B and C are not
        // duplicates of each other, so no single merge may delete
        // all three — the findings resolve one merge at a time.
        val a = item(id = "a", title = "Frieren!", source = "AniList", sourceId = "1")
        val b = item(id = "b", title = "frieren", currentEp = 9,
            seasons = listOf(Season(1, currentEp = 9, totalEp = 28)))
        val c = item(id = "c", title = "Other", source = "AniList", sourceId = "1")
        val issues = analyzeLibraryHealth(listOf(a, b, c), now = now)
            .filter { it.kind == HealthIssueKind.DuplicateTitle }
        assertEquals(2, issues.size)
        assertEquals(
            setOf(setOf("a", "b"), setOf("a", "c")),
            issues.map { it.itemIds.toSet() }.toSet()
        )
        // Survivor of the title group = furthest progress.
        val titleGroup = issues.single { it.itemIds.toSet() == setOf("a", "b") }
        assertEquals("b", titleGroup.primaryId)
    }

    @Test
    fun sameTitleDifferentSeasonsAreNotDuplicates() {
        // Season 1 and Season 2 entries with the same base title are
        // kept per season on purpose; merging them would delete one.
        val s1 = item(
            id = "s1", title = "Moonlit Harbor",
            seasons = listOf(Season(1, currentEp = 12, totalEp = 12))
        )
        val s2 = item(
            id = "s2", title = "Moonlit Harbor",
            seasons = listOf(Season(2, currentEp = 3, totalEp = 12))
        )
        val issues = analyzeLibraryHealth(listOf(s1, s2), now = now)
            .filter { it.kind == HealthIssueKind.DuplicateTitle }
        assertTrue(issues.isEmpty())
        // The merge backstop refuses a stale cross-season group too.
        assertEquals(listOf(s1, s2), mergeDuplicateGroup(listOf(s1, s2), listOf("s1", "s2")))
    }

    @Test
    fun sameTitleDifferentLinkedSeasonsAreNotDuplicates() {
        val base = item(id = "a", title = "Moonlit Harbor", source = "AniList", sourceId = "10")
        val s1 = base.copy(linkedSeason = 1)
        val s2 = item(id = "b", title = "Moonlit Harbor", source = "AniList", sourceId = "11")
            .copy(linkedSeason = 2)
        val issues = analyzeLibraryHealth(listOf(s1, s2), now = now)
            .filter { it.kind == HealthIssueKind.DuplicateTitle }
        assertTrue(issues.isEmpty())
        // Same linked season + same linkage is still one duplicate group,
        // reported once even though both rules find it.
        val copy = s1.copy(id = "c")
        val dupes = analyzeLibraryHealth(listOf(s1, copy), now = now)
            .filter { it.kind == HealthIssueKind.DuplicateTitle }
        assertEquals(1, dupes.size)
        assertEquals(setOf("a", "c"), dupes.single().itemIds.toSet())
    }

    @Test
    fun mergeDuplicateGroupKeepsFurthestProgressAndUnions() {
        val a = item(id = "a", tags = listOf("fantasy"), rating = 5)
        val b = item(
            id = "b", currentEp = 20,
            seasons = listOf(Season(1, currentEp = 20, totalEp = 28)),
            tags = listOf("elf"), rating = 0, updatedAt = now + 1
        )
        val merged = mergeDuplicateGroup(listOf(a, b), listOf("b", "a"))
        assertEquals(1, merged.size)
        assertEquals("b", merged.single().id)
        assertEquals(20, merged.single().watchedEpisodes)
        assertEquals(setOf("fantasy", "elf"), merged.single().tags.toSet())
        assertEquals(5, merged.single().rating)
    }

    @Test
    fun posterProblems() {
        assertEquals(
            listOf(HealthIssueKind.MissingPoster),
            kinds(listOf(item(poster = "")))
        )
        assertEquals(
            listOf(HealthIssueKind.BrokenPoster),
            kinds(listOf(item(poster = "content://media/1")))
        )
        val local = item(poster = "posters/x.jpg")
        assertEquals(
            listOf(HealthIssueKind.BrokenPoster),
            analyzeLibraryHealth(listOf(local), now = now, localPosterExists = { false })
                .map { it.kind }
        )
        assertTrue(
            analyzeLibraryHealth(listOf(local), now = now, localPosterExists = { true })
                .isEmpty()
        )
    }

    @Test
    fun progressOverTotalClamps() {
        val over = item(
            currentEp = 30,
            seasons = listOf(Season(1, currentEp = 30, totalEp = 28))
        )
        assertEquals(listOf(HealthIssueKind.ProgressOverTotal), kinds(listOf(over)))
        val fixed = repairHealthIssue(over, HealthIssueKind.ProgressOverTotal)
        assertEquals(28, fixed.watchedEpisodes)
        assertEquals(28, fixed.currentEp)
        assertTrue(analyzeLibraryHealth(listOf(fixed), now = now).isEmpty())
    }

    @Test
    fun orphanLinkageUnlinks() {
        val half = item(source = "AniList", sourceId = "")
        val untrusted = item(source = "AniList", sourceId = "9", sourceTrusted = false)
        assertEquals(listOf(HealthIssueKind.OrphanLinkage), kinds(listOf(half)))
        // Full-but-untrusted is the deliberate post-restore state, not
        // an orphan: reporting it made unlink destroy recovery linkage.
        assertTrue(kinds(listOf(untrusted)).isEmpty())
        val fixed = repairHealthIssue(untrusted, HealthIssueKind.OrphanLinkage)
        assertEquals("", fixed.source)
        assertEquals("", fixed.sourceId)
        assertTrue(fixed.sourceTrusted)
    }

    @Test
    fun brokenEpisodeFilesRemovedOnlyWhenDefinitelyGone() {
        val withFiles = item(
            seasons = listOf(
                Season(
                    1, currentEp = 5, totalEp = 28,
                    episodes = listOf(
                        EpisodeFile(1, "content://gone", "e1.mkv"),
                        EpisodeFile(2, "content://unknown", "e2.mkv"),
                        EpisodeFile(3, "content://ok", "e3.mkv")
                    )
                )
            )
        )
        val readable: (String) -> Boolean? = {
            when (it) {
                "content://gone" -> false
                "content://ok" -> true
                else -> null
            }
        }
        val issues = analyzeLibraryHealth(
            listOf(withFiles), now = now, episodeFileReadable = readable
        )
        assertEquals(listOf(HealthIssueKind.BrokenEpisodeFile), issues.map { it.kind })
        assertEquals(1, issues.single().count)
        val fixed = repairHealthIssue(
            withFiles, HealthIssueKind.BrokenEpisodeFile, readable
        )
        assertEquals(
            listOf("content://unknown", "content://ok"),
            fixed.seasons.single().episodes.map { it.uri }
        )
    }

    @Test
    fun emptyAndDuplicateSeasonsRepaired() {
        val messy = item(
            seasons = listOf(
                Season(1, currentEp = 5, totalEp = 28),
                Season(2, currentEp = 0, totalEp = 0),
                Season(1, currentEp = 3, totalEp = 28)
            )
        )
        assertTrue(HealthIssueKind.EmptySeason in kinds(listOf(messy)))
        val fixed = repairHealthIssue(messy, HealthIssueKind.EmptySeason)
        assertEquals(listOf(1), fixed.seasons.map { it.number })
        assertEquals(5, fixed.seasons.single().currentEp)
    }

    @Test
    fun staleAiringClearedButCompletedUntouched() {
        val stale = item().copy(
            airing = true,
            nextEpisode = 6,
            nextAirAt = now - 30L * 86_400_000L,
            airingCheckedAt = now - 40L * 86_400_000L
        )
        assertEquals(listOf(HealthIssueKind.StaleAiring), kinds(listOf(stale)))
        val fixed = repairHealthIssue(stale, HealthIssueKind.StaleAiring)
        assertTrue(!fixed.airing && fixed.nextAirAt == null)
        val completed = stale.copy(status = WatchStatus.Completed, rating = 5)
        assertTrue(HealthIssueKind.StaleAiring !in kinds(listOf(completed)))
    }

    @Test
    fun unratedCompletedAndStatusMismatch() {
        val done = item(
            status = WatchStatus.Completed, rating = 0,
            currentEp = 28, seasons = listOf(Season(1, currentEp = 28, totalEp = 28))
        )
        assertEquals(listOf(HealthIssueKind.UnratedCompleted), kinds(listOf(done)))
        val mismatch = item(status = WatchStatus.Completed, rating = 5)
        assertEquals(listOf(HealthIssueKind.StatusMismatch), kinds(listOf(mismatch)))
        val planned = item(status = WatchStatus.PlanToWatch)
        assertEquals(listOf(HealthIssueKind.StatusMismatch), kinds(listOf(planned)))
    }

    @Test
    fun orphanEpisodeDataPruned() {
        val orphaned = item().copy(
            episodeRatings = mapOf("S1E3" to 5, "S9E1" to 4),
            episodeNotes = mapOf("S1E99" to "lost"),
            seasonRatings = mapOf("S1" to 5, "S7" to 3)
        )
        val issues = analyzeLibraryHealth(listOf(orphaned), now = now)
        assertEquals(listOf(HealthIssueKind.OrphanEpisodeData), issues.map { it.kind })
        assertEquals(3, issues.single().count)
        val fixed = repairHealthIssue(orphaned, HealthIssueKind.OrphanEpisodeData)
        assertEquals(mapOf("S1E3" to 5), fixed.episodeRatings)
        assertTrue(fixed.episodeNotes.isEmpty())
        assertEquals(mapOf("S1" to 5), fixed.seasonRatings)
    }

    @Test
    fun symbolOnlyTitlesAreNotDuplicates() {
        val issues = analyzeLibraryHealth(
            listOf(item(id = "a", title = "!!!"), item(id = "b", title = "???")),
            now = now
        ).filter { it.kind == HealthIssueKind.DuplicateTitle }
        assertTrue(issues.isEmpty())
    }

    @Test
    fun duplicateGroupsAreNotUnionedTransitively() {
        // A-B share a title, C-D share a title, B-C share linkage.
        // A and D connect only through intermediaries; one merge
        // must never delete all four.
        val a = item(id = "a", title = "Alpha")
        val b = item(id = "b", title = "Alpha", source = "AniList", sourceId = "7")
        val c = item(id = "c", title = "Beta", source = "AniList", sourceId = "7")
        val d = item(id = "d", title = "Beta")
        val issues = analyzeLibraryHealth(listOf(a, b, c, d), now = now)
            .filter { it.kind == HealthIssueKind.DuplicateTitle }
        assertEquals(
            setOf(setOf("a", "b"), setOf("b", "c"), setOf("c", "d")),
            issues.map { it.itemIds.toSet() }.toSet()
        )
        assertTrue(issues.none { it.itemIds.size > 2 })
    }

    @Test
    fun untrustedFullLinkageIsNotOrphanButHalfLinkageIs() {
        val restored = item(source = "AniList", sourceId = "42", sourceTrusted = false)
        assertTrue(
            analyzeLibraryHealth(listOf(restored), now = now)
                .none { it.kind == HealthIssueKind.OrphanLinkage }
        )
        val half = item(source = "AniList", sourceId = "")
        assertTrue(
            analyzeLibraryHealth(listOf(half), now = now)
                .any { it.kind == HealthIssueKind.OrphanLinkage }
        )
        // Unlinking clears the linked season too.
        val unlinked = unlinkSource(restored.copy(linkedSeason = 2))
        assertEquals(null, unlinked.linkedSeason)
    }

    @Test
    fun mergeDuplicateGroupUnionsReminderMuteCollectionPosterLanguage() {
        val a = item(id = "a").copy(collection = "", posterLanguage = null)
        val b = item(id = "b").copy(
            reminderEnabled = true,
            notificationsMuted = true,
            collection = "Frieren",
            posterLanguage = PosterLanguage.Japanese
        )
        val merged = mergeDuplicateGroup(listOf(a, b), listOf("a", "b")).single()
        assertTrue(merged.reminderEnabled)
        assertTrue(merged.notificationsMuted)
        assertEquals("Frieren", merged.collection)
        assertEquals(PosterLanguage.Japanese, merged.posterLanguage)
    }

    @Test
    fun repairSeasonsKeepsProgressAndFilesOnZeroTotalSeason() {
        val broken = item(
            currentEp = 99, totalEp = 99,
            seasons = listOf(
                Season(1, currentEp = 12, totalEp = 12),
                Season(
                    2, currentEp = 3, totalEp = 0,
                    episodes = listOf(EpisodeFile(number = 3, uri = "content://x/3", displayName = "ep3.mkv"))
                ),
                Season(3, currentEp = 0, totalEp = 0)
            )
        ).copy(season = 3, linkedSeason = 3)
        val repaired = repairSeasons(broken)
        assertEquals(listOf(1, 2), repaired.seasons.map { it.number })
        assertEquals(3, repaired.seasons[1].totalEp)
        assertEquals(1, repaired.seasons[1].episodes.size)
        assertEquals(15, repaired.currentEp)
        assertEquals(15, repaired.totalEp)
        assertEquals(1, repaired.season)
        assertEquals(null, repaired.linkedSeason)
    }

    @Test
    fun healthRepairRevalidatesIssueStillApplies() {
        // Hunt8 C3: a manual fix made while a repair runs must not
        // be undone by the recomputed second attempt.
        val brokenPoster = item(poster = "not-a-poster")
        assertTrue(
            healthIssueStillApplies(brokenPoster, HealthIssueKind.BrokenPoster, now = now)
        )
        val posterFixed = brokenPoster.copy(poster = "https://cdn.example/good.jpg")
        assertFalse(
            healthIssueStillApplies(posterFixed, HealthIssueKind.BrokenPoster, now = now)
        )
        // Half linkage relinked to a full pair: no longer orphaned.
        val halfLinked = item(source = "AniList", sourceId = "")
        assertTrue(
            healthIssueStillApplies(halfLinked, HealthIssueKind.OrphanLinkage, now = now)
        )
        assertFalse(
            healthIssueStillApplies(
                halfLinked.copy(sourceId = "42"),
                HealthIssueKind.OrphanLinkage,
                now = now
            )
        )
        // Stale airing refreshed to a future episode: no longer stale.
        val stale = item().copy(
            airing = true,
            nextAirAt = now - 30L * 86_400_000L,
            airingCheckedAt = now - 40L * 86_400_000L
        )
        assertTrue(
            healthIssueStillApplies(stale, HealthIssueKind.StaleAiring, now = now)
        )
        assertFalse(
            healthIssueStillApplies(
                stale.copy(nextAirAt = now + 86_400_000L, airingCheckedAt = now),
                HealthIssueKind.StaleAiring,
                now = now
            )
        )
    }
}
