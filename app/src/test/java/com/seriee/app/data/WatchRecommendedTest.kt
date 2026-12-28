package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Watch Recommended scoring + unfinished rules (issue #600): pure,
 * deterministic logic, fictional titles only.
 */
class WatchRecommendedTest {
    private val day = UnfinishedReminderRules.DAY_MS
    private val now = 1_800_000_000_000L

    private fun libraryItem(
        id: String,
        title: String = "Title $id",
        rating: Int = 0,
        tags: List<String> = emptyList(),
        type: MediaType = MediaType.Series,
        status: WatchStatus = WatchStatus.Completed,
        currentEp: Int = 12,
        totalEp: Int = 12,
        updatedAt: Long = now - 30 * day,
        source: String = "AniList",
        sourceId: String = id,
        muted: Boolean = false,
    ) = MediaItem(
        id = id,
        title = title,
        type = type,
        status = status,
        poster = "",
        currentEp = currentEp,
        totalEp = totalEp,
        tags = tags,
        rating = rating,
        updatedAt = updatedAt,
        source = source,
        sourceId = sourceId,
        notificationsMuted = muted,
    )

    private fun candidate(
        id: String,
        title: String = "Candidate $id",
        tags: List<String> = emptyList(),
        type: MediaType = MediaType.Series,
        source: String = "AniList",
        averageScore: Int = 0,
        popularity: Int = 0,
    ) = MetadataResult(
        source = source,
        sourceId = id,
        title = title,
        posterUrl = "",
        description = "",
        tags = tags,
        seasonEpisodeCounts = listOf(12),
        streamCandidates = emptyList(),
        type = type,
        averageScore = averageScore,
        popularity = popularity,
    )

    private val bakery = libraryItem(
        "bakery", title = "Starlight Bakery", rating = 5,
        tags = listOf("Drama", "Slice of Life"),
    )

    @Test
    fun `similar candidate is recommended with explanation`() {
        val result = WatchRecommended.recommend(
            library = listOf(bakery),
            candidates = listOf(
                candidate("moon", "Moon Harbor", listOf("Drama", "Slice of Life")),
                candidate("mecha", "Steel Titans", listOf("Mecha", "Action")),
            ),
            feedback = RecommendationFeedback(),
        )
        assertEquals(1, result.recommendations.size)
        val rec = result.recommendations.single()
        assertEquals("Moon Harbor", rec.candidate.title)
        assertEquals("Starlight Bakery", rec.similarToTitle)
        assertEquals(5, rec.similarToRating)
        assertEquals(listOf("drama", "slice of life"), rec.sharedTags)
        assertEquals(null, result.emptyReason)
    }

    @Test
    fun `higher rating pulls harder than lower rating`() {
        val fourStar = libraryItem(
            "cafe", title = "Paper Moon Cafe", rating = 4,
            tags = listOf("Comedy"),
        )
        val result = WatchRecommended.recommend(
            library = listOf(bakery, fourStar),
            candidates = listOf(
                candidate("comedy", "Giggle Garden", listOf("Comedy")),
                candidate("drama", "Quiet Harbor", listOf("Drama")),
            ),
            feedback = RecommendationFeedback(),
        )
        // Same single-tag overlap; the 5-star anchor must win.
        assertEquals(
            listOf("Quiet Harbor", "Giggle Garden"),
            result.recommendations.map { it.candidate.title },
        )
    }

    @Test
    fun `owned and skipped candidates are excluded`() {
        val ownedById = candidate("bakery", "Starlight Bakery", listOf("Drama"))
        val ownedByTitle = candidate(
            "other-source", "  starlight   bakery ", listOf("Drama"),
            source = "TMDB",
        )
        val skipped = candidate("moon", "Moon Harbor", listOf("Drama"))
        val fresh = candidate("garden", "Clockwork Garden", listOf("Drama"))
        val feedback = RecommendationFeedback().withSkip(skipped)
        val result = WatchRecommended.recommend(
            library = listOf(bakery),
            candidates = listOf(ownedById, ownedByTitle, skipped, fresh),
            feedback = feedback,
        )
        assertEquals(
            listOf("Clockwork Garden"),
            result.recommendations.map { it.candidate.title },
        )
    }

    @Test
    fun `insufficient ratings is an honest empty state`() {
        val unrated = libraryItem("x", rating = 0, tags = listOf("Drama"))
        val threeStar = libraryItem("y", rating = 3, tags = listOf("Drama"))
        val taglessFive = libraryItem("z", rating = 5, tags = emptyList())
        val result = WatchRecommended.recommend(
            library = listOf(unrated, threeStar, taglessFive),
            candidates = listOf(candidate("moon", tags = listOf("Drama"))),
            feedback = RecommendationFeedback(),
        )
        assertTrue(result.recommendations.isEmpty())
        assertEquals(
            RecommendationEmptyReason.InsufficientRatings,
            result.emptyReason,
        )
    }

    @Test
    fun `no matching candidates is a distinct empty state`() {
        val result = WatchRecommended.recommend(
            library = listOf(bakery),
            candidates = listOf(candidate("mecha", tags = listOf("Mecha"))),
            feedback = RecommendationFeedback(),
        )
        assertTrue(result.recommendations.isEmpty())
        assertEquals(RecommendationEmptyReason.NoCandidates, result.emptyReason)
    }

    @Test
    fun `skipped genres demote and added genres boost`() {
        val dramaOnly = candidate("a", "Alpha Drama", listOf("Drama"))
        val sliceOnly = candidate("b", "Beta Slice", listOf("Slice of Life"))
        val base = WatchRecommended.recommend(
            listOf(bakery), listOf(dramaOnly, sliceOnly),
            RecommendationFeedback(),
        )
        // Equal overlap: deterministic title order.
        assertEquals(
            listOf("Alpha Drama", "Beta Slice"),
            base.recommendations.map { it.candidate.title },
        )
        val skippedDrama = RecommendationFeedback()
            .withSkip(candidate("s", tags = listOf("Drama")))
        val demoted = WatchRecommended.recommend(
            listOf(bakery), listOf(dramaOnly, sliceOnly), skippedDrama,
        )
        assertEquals(
            listOf("Beta Slice", "Alpha Drama"),
            demoted.recommendations.map { it.candidate.title },
        )
        val addedDrama = RecommendationFeedback()
            .withAdd(candidate("s", tags = listOf("Drama")))
        val boosted = WatchRecommended.recommend(
            listOf(bakery), listOf(sliceOnly, dramaOnly), addedDrama,
        )
        assertEquals("Alpha Drama", boosted.recommendations.first().candidate.title)
        assertTrue(
            boosted.recommendations.first().score >
                base.recommendations.first().score
        )
    }

    @Test
    fun `undo skip and undo add restore feedback`() {
        val moon = candidate("moon", "Moon Harbor", listOf("Drama"))
        val skipped = RecommendationFeedback().withSkip(moon)
        assertTrue(WatchRecommended.keyOf(moon) in skipped.skippedKeys)
        assertEquals(RecommendationFeedback(), skipped.withoutSkip(moon))
        val added = RecommendationFeedback().withAdd(moon)
        assertEquals(RecommendationFeedback(), added.withoutAdd(moon))
    }

    @Test
    fun `ranking is deterministic regardless of candidate order`() {
        val candidates = listOf(
            candidate("1", "Bravo", listOf("Drama")),
            candidate("2", "Alpha", listOf("Drama")),
            candidate("3", "Charlie", listOf("Drama", "Slice of Life")),
        )
        val forward = WatchRecommended.recommend(
            listOf(bakery), candidates, RecommendationFeedback(),
        ).recommendations.map { it.candidate.title }
        val reversed = WatchRecommended.recommend(
            listOf(bakery), candidates.reversed(), RecommendationFeedback(),
        ).recommendations.map { it.candidate.title }
        assertEquals(forward, reversed)
        assertEquals("Charlie", forward.first())
    }

    // ---- Unfinished (>3 weeks) rules ----

    private fun watching(
        id: String,
        updatedAt: Long,
        currentEp: Int = 8,
        totalEp: Int = 12,
        status: WatchStatus = WatchStatus.Watching,
        muted: Boolean = false,
    ) = libraryItem(
        id, title = "Paper Moon Cafe $id", status = status,
        currentEp = currentEp, totalEp = totalEp,
        updatedAt = updatedAt, muted = muted,
    )

    private fun event(id: String, watchedAt: Long) = WatchEvent(
        itemId = id, title = "Paper Moon Cafe $id", type = MediaType.Series,
        season = 1, episode = 8, watchedAt = watchedAt,
    )

    @Test
    fun `exactly 21 days is not unfinished, over 21 days is`() {
        val exactly = watching("a", updatedAt = now - 21 * day)
        val over = watching("b", updatedAt = now - 21 * day - 1)
        assertFalse(UnfinishedReminderRules.isUnfinished(exactly, emptyList(), now))
        assertTrue(UnfinishedReminderRules.isUnfinished(over, emptyList(), now))
        val listed = UnfinishedReminderRules.unfinished(
            listOf(exactly, over), emptyList(), now,
        )
        assertEquals(listOf("b"), listed.map { it.item.id })
        assertEquals(21, listed.single().daysSinceActivity)
    }

    @Test
    fun `history event is the activity baseline over updatedAt`() {
        val item = watching("a", updatedAt = now - 60 * day)
        // Watched yesterday despite the old updatedAt: not unfinished.
        assertFalse(
            UnfinishedReminderRules.isUnfinished(
                item, listOf(event("a", now - day)), now,
            )
        )
        // Last event 25 days ago: unfinished even if updatedAt is fresh.
        val fresh = watching("a", updatedAt = now)
        assertTrue(
            UnfinishedReminderRules.isUnfinished(
                fresh, listOf(event("a", now - 25 * day)), now,
            )
        )
    }

    @Test
    fun `completed not-started muted and on-hold titles are excluded`() {
        val old = now - 40 * day
        assertFalse(UnfinishedReminderRules.isUnfinished(
            watching("a", old, currentEp = 12), emptyList(), now))
        assertFalse(UnfinishedReminderRules.isUnfinished(
            watching("b", old, currentEp = 0), emptyList(), now))
        assertFalse(UnfinishedReminderRules.isUnfinished(
            watching("c", old, muted = true), emptyList(), now))
        assertFalse(UnfinishedReminderRules.isUnfinished(
            watching("d", old, status = WatchStatus.OnHold), emptyList(), now))
        assertFalse(UnfinishedReminderRules.isUnfinished(
            watching("e", old, status = WatchStatus.Completed), emptyList(), now))
    }

    @Test
    fun `snooze and dismiss hide until activity moves`() {
        val item = watching("a", updatedAt = now - 30 * day)
        val snoozed = UnfinishedDismissal(snoozedUntil = now + 7 * day)
        assertFalse(
            UnfinishedReminderRules.isUnfinished(item, emptyList(), now, snoozed)
        )
        val snoozeExpired = UnfinishedDismissal(snoozedUntil = now - 1)
        assertTrue(
            UnfinishedReminderRules.isUnfinished(
                item, emptyList(), now, snoozeExpired,
            )
        )
        val dismissed = UnfinishedDismissal(
            dismissedForActivityAt = now - 30 * day,
        )
        assertFalse(
            UnfinishedReminderRules.isUnfinished(item, emptyList(), now, dismissed)
        )
        // Watching again (newer baseline, then stale again) resurfaces.
        val resumed = watching("a", updatedAt = now - 22 * day)
        assertTrue(
            UnfinishedReminderRules.isUnfinished(
                resumed, emptyList(), now, dismissed,
            )
        )
    }

    @Test
    fun `longest paused comes first`() {
        val listed = UnfinishedReminderRules.unfinished(
            listOf(
                watching("newer", updatedAt = now - 25 * day),
                watching("older", updatedAt = now - 50 * day),
            ),
            emptyList(), now,
        )
        assertEquals(listOf("older", "newer"), listed.map { it.item.id })
        assertEquals(50, listed.first().daysSinceActivity)
    }
}
