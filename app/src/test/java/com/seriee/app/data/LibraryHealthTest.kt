package com.seriee.app.data

import org.junit.Assert.assertEquals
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
    fun duplicatesByTitleAndLinkageMergeIntoOneGroup() {
        val a = item(id = "a", title = "Frieren!", source = "AniList", sourceId = "1")
        val b = item(id = "b", title = "frieren", currentEp = 9,
            seasons = listOf(Season(1, currentEp = 9, totalEp = 28)))
        val c = item(id = "c", title = "Other", source = "AniList", sourceId = "1")
        val issues = analyzeLibraryHealth(listOf(a, b, c), now = now)
            .filter { it.kind == HealthIssueKind.DuplicateTitle }
        assertEquals(1, issues.size)
        assertEquals(setOf("a", "b", "c"), issues.single().itemIds.toSet())
        // Survivor = furthest progress.
        assertEquals("b", issues.single().primaryId)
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
        assertEquals(listOf(HealthIssueKind.OrphanLinkage), kinds(listOf(untrusted)))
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
}
