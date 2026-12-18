package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Spin Wheel selection + landing math (issue #418), all seedable. */
class SpinWheelTest {

    private fun item(
        id: String,
        status: WatchStatus = WatchStatus.PlanToWatch,
        type: MediaType = MediaType.Series,
        tags: List<String> = emptyList(),
        duration: Int = 0
    ) = MediaItem(
        id = id,
        title = "Title $id",
        type = type,
        status = status,
        poster = "",
        tags = tags,
        episodeDurationMin = duration
    )

    @Test
    fun candidatesFilterByStatusTypeTagAndDuration() {
        val items = listOf(
            item("a", tags = listOf("Action"), duration = 24),
            item("b", status = WatchStatus.Watching, tags = listOf("action"), duration = 45),
            item("c", status = WatchStatus.Completed, tags = listOf("Action"), duration = 24),
            item("d", type = MediaType.Movie, tags = listOf("Drama"), duration = 110),
            item("e", tags = listOf("Action"), duration = 0)
        )
        // Default: Plan + Watching only.
        assertEquals(
            listOf("a", "b", "d", "e"),
            spinCandidates(items, SpinFilters()).map { it.id }
        )
        // Tag match is case-insensitive.
        assertEquals(
            listOf("a", "b", "e"),
            spinCandidates(items, SpinFilters(tag = "ACTION")).map { it.id }
        )
        // Duration cap excludes over-cap and unknown durations.
        assertEquals(
            listOf("a"),
            spinCandidates(items, SpinFilters(tag = "Action", maxDurationMin = 30)).map { it.id }
        )
        // Type filter.
        assertEquals(
            listOf("d"),
            spinCandidates(items, SpinFilters(type = MediaType.Movie)).map { it.id }
        )
    }

    @Test
    fun excludeRecentDropsRecentButNeverEmptiesThePool() {
        val items = listOf(item("a"), item("b"), item("c"))
        assertEquals(
            listOf("b", "c"),
            spinCandidates(items, SpinFilters(), recentIds = listOf("a")).map { it.id }
        )
        // Everything recent: exclusion is dropped rather than dead-ending.
        assertEquals(
            listOf("a", "b", "c"),
            spinCandidates(items, SpinFilters(), recentIds = listOf("a", "b", "c")).map { it.id }
        )
        // Toggle off keeps recent titles.
        assertEquals(
            listOf("a", "b", "c"),
            spinCandidates(
                items,
                SpinFilters(excludeRecent = false),
                recentIds = listOf("a")
            ).map { it.id }
        )
    }

    @Test
    fun winnerPickIsDeterministicForASeed() {
        val first = pickSpinWinnerIndex(20, Random(42))
        assertEquals(first, pickSpinWinnerIndex(20, Random(42)))
        assertTrue(first in 0 until 20)
        assertEquals(0, pickSpinWinnerIndex(1, Random(7)))
    }

    @Test
    fun smallPoolsDrawWholeAndLargePoolsKeepTheWinner() {
        val small = (1..5).map { item("s$it") }
        val (smallWheel, smallWinner) = spinWheelSegments(small, 3, Random(1))
        assertEquals(small, smallWheel)
        assertEquals(3, smallWinner)

        val large = (1..40).map { item("l$it") }
        val (wheel, winnerSegment) = spinWheelSegments(large, 17, Random(99))
        assertEquals(SPIN_MAX_SEGMENTS, wheel.size)
        assertEquals("l18", wheel[winnerSegment].id)
        assertEquals(wheel.size, wheel.distinctBy { it.id }.size)
        // Same seed, same wheel.
        assertEquals(wheel, spinWheelSegments(large, 17, Random(99)).first)
    }

    @Test
    fun targetRotationLandsWinnerUnderPointerAndOnlySpinsForward() {
        for (count in listOf(1, 2, 3, 5, 8, 12)) {
            for (winner in 0 until count) {
                for (jitter in listOf(-0.35f, -0.1f, 0f, 0.2f, 0.35f)) {
                    val start = 123.4f
                    val target = spinTargetRotation(start, count, winner, 5, jitter)
                    assertTrue("forward", target > start + 5 * 360f)
                    assertEquals(
                        "count=$count winner=$winner jitter=$jitter",
                        winner,
                        spinSegmentAtPointer(target, count)
                    )
                }
            }
        }
    }

    @Test
    fun jitterIsClampedInsideTheSegment() {
        val target = spinTargetRotation(0f, 8, 3, extraTurns = 5, jitterFraction = 10f)
        assertEquals(3, spinSegmentAtPointer(target, 8))
    }

    @Test
    fun topTagsOnlyCountEligibleStatusesAndNormaliseCaseAndSpace() {
        val items = listOf(
            item("a", tags = listOf("Action", " action ", "Drama")),
            item("b", status = WatchStatus.Watching, tags = listOf("ACTION")),
            item("c", status = WatchStatus.Completed, tags = listOf("Horror", "Horror")),
            item("d", status = WatchStatus.Dropped, tags = listOf("Horror")),
            item("e", status = WatchStatus.OnHold, tags = listOf("Drama")),
        )
        // Action counted once per title (a, b) with most-common casing;
        // Horror never appears: its titles cannot be spun.
        assertEquals(listOf("Action", "Drama"), spinTopTags(items))
    }

    @Test
    fun tagFilterTrimsStoredTags() {
        val items = listOf(item("a", tags = listOf("  Action  ")))
        assertEquals(
            listOf("a"),
            spinCandidates(items, SpinFilters(tag = "action")).map { it.id }
        )
    }

    @Test
    fun previewSegmentsSpreadAcrossPoolAndAreStable() {
        val pool = (1..40).map { item("p$it") }
        val preview = spinPreviewSegments(pool)
        assertEquals(SPIN_MAX_SEGMENTS, preview.size)
        assertEquals(preview, spinPreviewSegments(pool))
        // Not simply the first 12 in library order.
        assertTrue(preview.map { it.id } != pool.take(12).map { it.id })
        val small = (1..5).map { item("s$it") }
        assertEquals(small, spinPreviewSegments(small))
    }

    @Test
    fun persistedStateRoundTripsAndRejectsGarbage() {
        val state = SpinPersistedState(
            filters = SpinFilters(
                statuses = setOf(WatchStatus.Watching, WatchStatus.OnHold),
                tag = "Slice of Life",
                type = MediaType.Movie,
                maxDurationMin = 60,
                excludeRecent = false
            ),
            recentIds = listOf("id-1", "id|2")
        )
        assertEquals(state, decodeSpinState(encodeSpinState(state)))
        assertEquals(
            SpinPersistedState(),
            decodeSpinState(encodeSpinState(SpinPersistedState()))
        )
        assertEquals(null, decodeSpinState(null))
        assertEquals(null, decodeSpinState(""))
        assertEquals(null, decodeSpinState("garbage"))
        assertEquals(null, decodeSpinState("v1|Nope||||true|"))
    }
}
