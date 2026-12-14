package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHistoryRulesTest {

    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun event(
        itemId: String = "a",
        season: Int = 1,
        episode: Int = 1,
        count: Int = 1,
        watchedAt: Long
    ) = WatchEvent(
        itemId = itemId,
        title = "Title",
        type = MediaType.Series,
        season = season,
        episode = episode,
        count = count,
        watchedAt = watchedAt
    )

    @Test
    fun emptyInputStaysEmpty() {
        assertTrue(WatchHistoryRules.trim(emptyList(), now).isEmpty())
    }

    @Test
    fun newestFirstOrdering() {
        val events = listOf(
            event(episode = 1, watchedAt = now - 2 * day),
            event(episode = 3, watchedAt = now),
            event(episode = 2, watchedAt = now - day)
        )

        assertEquals(listOf(3, 2, 1), WatchHistoryRules.trim(events, now).map { it.episode })
    }

    @Test
    fun capKeepsNewestEvents() {
        val events = (0 until 600).map { index ->
            event(episode = index, watchedAt = now - index * 1_000L)
        }

        val trimmed = WatchHistoryRules.trim(events, now)

        assertEquals(WatchHistoryRules.MAX_EVENTS, trimmed.size)
        assertEquals(now, trimmed.first().watchedAt)
        assertEquals(now - 499_000L, trimmed.last().watchedAt)
    }

    @Test
    fun eventsOlderThanRetentionAreDropped() {
        val events = listOf(
            event(episode = 1, watchedAt = now - 366 * day),
            event(episode = 2, watchedAt = now - 364 * day)
        )

        assertEquals(listOf(2), WatchHistoryRules.trim(events, now).map { it.episode })
    }

    @Test
    fun exactDuplicatesAreRemoved() {
        val events = listOf(
            event(episode = 5, watchedAt = now),
            event(episode = 5, watchedAt = now)
        )

        assertEquals(1, WatchHistoryRules.trim(events, now).size)
    }

    @Test
    fun removeForDecrement_countOfOneRemovesTheEvent() {
        val events = listOf(
            event(episode = 5, watchedAt = now),
            event(episode = 4, watchedAt = now - day)
        )

        val result = WatchHistoryRules.removeForDecrement(events, itemId = "a", season = 1, episode = 5)

        assertEquals(listOf(4), result.map { it.episode })
    }

    @Test
    fun removeForDecrement_countAboveOneOnlyLowersTheCount() {
        val events = listOf(event(episode = 5, count = 3, watchedAt = now))

        val result = WatchHistoryRules.removeForDecrement(events, itemId = "a", season = 1, episode = 5)

        assertEquals(1, result.size)
        assertEquals(2, result.single().count)
    }

    @Test
    fun removeForDecrement_noMatchLeavesListUnchanged() {
        val events = listOf(
            event(episode = 5, watchedAt = now),
            event(itemId = "b", episode = 5, watchedAt = now - day)
        )

        assertEquals(events, WatchHistoryRules.removeForDecrement(events, itemId = "a", season = 2, episode = 5))
        assertEquals(events, WatchHistoryRules.removeForDecrement(events, itemId = "c", season = 1, episode = 5))
    }

    @Test
    fun removeForDecrement_onlyTheMostRecentMatchIsAffected() {
        // Stored newest-first: the head match is the one the last + logged.
        val events = listOf(
            event(episode = 5, watchedAt = now),
            event(episode = 5, watchedAt = now - day)
        )

        val result = WatchHistoryRules.removeForDecrement(events, itemId = "a", season = 1, episode = 5)

        assertEquals(1, result.size)
        assertEquals(now - day, result.single().watchedAt)
    }

    @Test
    fun removeForJump_undoesAMultiCountJumpEvent() {
        // Jump 0->10 logged one count=10 event; jumping back to 0 removes it,
        // so jumping forward again cannot double-count.
        val events = listOf(event(episode = 10, count = 10, watchedAt = now))

        val result = WatchHistoryRules.removeForJump(events, itemId = "a", season = 1, count = 10)

        assertTrue(result.isEmpty())
    }

    @Test
    fun restore_absentHistoryKeepsCurrentInReplaceMode() {
        // Issue #157: a pre-history backup (history == null) must not wipe
        // the current history on a replace-restore.
        val current = listOf(
            event(episode = 2, watchedAt = now),
            event(episode = 1, watchedAt = now - day)
        )

        val result = WatchHistoryRules.restore(current, imported = null, replace = true, now = now)

        assertEquals(listOf(2, 1), result.map { it.episode })
    }

    @Test
    fun restore_absentHistoryKeepsCurrentInMergeMode() {
        val current = listOf(event(episode = 1, watchedAt = now))

        val result = WatchHistoryRules.restore(current, imported = null, replace = false, now = now)

        assertEquals(listOf(1), result.map { it.episode })
    }

    @Test
    fun restore_explicitEmptyHistoryClearsInReplaceMode() {
        // An explicit empty history is authoritative: the backup really
        // recorded no history, so replace clears it.
        val current = listOf(event(episode = 1, watchedAt = now))

        val result = WatchHistoryRules.restore(current, imported = emptyList(), replace = true, now = now)

        assertTrue(result.isEmpty())
    }

    @Test
    fun removeForJump_partialJumpOnlyLowersTheCount() {
        val events = listOf(event(episode = 10, count = 10, watchedAt = now))

        val result = WatchHistoryRules.removeForJump(events, itemId = "a", season = 1, count = 3)

        assertEquals(7, result.single().count)
    }

    @Test
    fun removeForJump_spansSingleEventsNewestFirst() {
        // Watched via +1 ten times (newest first), then jumped back 4.
        val events = (10 downTo 1).map { ep -> event(episode = ep, watchedAt = now - (10 - ep) * day) }

        val result = WatchHistoryRules.removeForJump(events, itemId = "a", season = 1, count = 4)

        assertEquals(listOf(6, 5, 4, 3, 2, 1), result.map { it.episode })
        assertEquals(6, result.sumOf { it.count })
    }

    @Test
    fun removeForJump_leavesOtherItemsAndSeasonsAlone() {
        val events = listOf(
            event(itemId = "b", episode = 5, count = 5, watchedAt = now),
            event(season = 2, episode = 5, count = 5, watchedAt = now - day),
            event(episode = 5, count = 2, watchedAt = now - 2 * day),
        )

        // Asking for more than this item/season logged removes only its own.
        val result = WatchHistoryRules.removeForJump(events, itemId = "a", season = 1, count = 10)

        assertEquals(listOf("b", "a"), result.map { it.itemId })
        assertEquals(listOf(5, 5), result.map { it.count })
    }

    @Test
    fun removeForJump_nonPositiveCountIsANoOp() {
        val events = listOf(event(episode = 5, watchedAt = now))

        assertEquals(events, WatchHistoryRules.removeForJump(events, "a", 1, 0))
        assertEquals(events, WatchHistoryRules.removeForJump(events, "a", 1, -3))
    }

    @Test
    fun restoreOutcome_countsTrimmedImportedEvents() {
        val now = 1_800_000_000_000L
        val day = 86_400_000L
        val imported = listOf(
            event(itemId = "a", watchedAt = now),
            event(itemId = "b", watchedAt = now - 400 * day),
            event(itemId = "c", watchedAt = now + 30 * day),
        ) + (1..WatchHistoryRules.MAX_EVENTS).map {
            event(itemId = "x$it", watchedAt = now - it * 1_000L)
        }
        val outcome = WatchHistoryRules.restoreOutcome(
            current = emptyList(), imported = imported, replace = true, now = now
        )
        assertEquals(WatchHistoryRules.MAX_EVENTS, outcome.events.size)
        assertEquals(imported.size - WatchHistoryRules.MAX_EVENTS, outcome.skipped)
    }

    @Test
    fun restore_replaceUsesImportedHistoryOnly() {
        val current = listOf(event(episode = 1, watchedAt = now))
        val imported = listOf(event(itemId = "b", episode = 7, watchedAt = now - day))

        val result = WatchHistoryRules.restore(current, imported, replace = true, now = now)

        assertEquals(listOf("b"), result.map { it.itemId })
    }

    @Test
    fun restore_mergeUnionsCurrentAndImported() {
        val current = listOf(event(episode = 1, watchedAt = now))
        val imported = listOf(event(itemId = "b", episode = 7, watchedAt = now - day))

        val result = WatchHistoryRules.restore(current, imported, replace = false, now = now)

        assertEquals(listOf("a", "b"), result.map { it.itemId })
    }

    @Test
    fun dedupe_dropsDuplicateTuplesKeepingFirst() {
        // #199: stored history that never passed through trim() can carry
        // duplicate (item, season, episode, watchedAt) tuples; the tuple is
        // the full-history LazyColumn key, so duplicates would crash it.
        val events = listOf(
            event(episode = 5, count = 3, watchedAt = now),
            event(episode = 5, count = 1, watchedAt = now),
            event(episode = 5, watchedAt = now - day),
            event(itemId = "b", episode = 5, watchedAt = now)
        )

        val result = WatchHistoryRules.dedupe(events)

        assertEquals(3, result.size)
        // First occurrence wins, so the count-3 event survives.
        assertEquals(3, result.first().count)
    }

    @Test
    fun groupByDay_duplicateTuplesYieldUniqueKeys() {
        val events = listOf(
            event(episode = 5, watchedAt = now),
            event(episode = 5, watchedAt = now),
            event(episode = 6, watchedAt = now)
        )

        val groups = WatchHistoryRules.groupByDay(events, java.time.ZoneId.of("UTC"))

        val keys = groups.flatMap { it.events }
            .map { "${it.itemId}-${it.season}-${it.episode}-${it.watchedAt}" }
        assertEquals(keys.size, keys.distinct().size)
        assertEquals(2, keys.size)
    }

    @Test
    fun groupByDay_emptyInputStaysEmpty() {
        assertTrue(WatchHistoryRules.groupByDay(emptyList(), java.time.ZoneId.of("UTC")).isEmpty())
    }

    @Test
    fun groupByDay_groupsAndOrdersNewestFirst() {
        val zone = java.time.ZoneId.of("UTC")
        // 1_800_000_000_000 ms is 2027-01-15T08:00:00Z; the day offsets below
        // stay inside distinct UTC days.
        val events = listOf(
            event(episode = 1, watchedAt = now - 2 * day),
            event(episode = 3, watchedAt = now),
            event(episode = 2, watchedAt = now - 3_600_000L),
            event(episode = 4, watchedAt = now - day)
        )

        val groups = WatchHistoryRules.groupByDay(events, zone)

        assertEquals(3, groups.size)
        assertEquals(
            listOf(
                java.time.LocalDate.of(2027, 1, 15),
                java.time.LocalDate.of(2027, 1, 14),
                java.time.LocalDate.of(2027, 1, 13)
            ),
            groups.map { it.date }
        )
        // Same-day events keep newest-first order (episode 3 before 2).
        assertEquals(listOf(3, 2), groups.first().events.map { it.episode })
        assertEquals(listOf(4), groups[1].events.map { it.episode })
        assertEquals(listOf(1), groups[2].events.map { it.episode })
    }

    @Test
    fun groupByDay_usesTheGivenZoneForDayBoundaries() {
        // 2027-01-15T23:30:00Z is already 2027-01-16 in Asia/Jakarta (UTC+7).
        val lateUtc = now + 15 * 3_600_000L + 1_800_000L
        val events = listOf(event(episode = 1, watchedAt = lateUtc))

        val utc = WatchHistoryRules.groupByDay(events, java.time.ZoneId.of("UTC"))
        val jakarta = WatchHistoryRules.groupByDay(events, java.time.ZoneId.of("Asia/Jakarta"))

        assertEquals(java.time.LocalDate.of(2027, 1, 15), utc.single().date)
        assertEquals(java.time.LocalDate.of(2027, 1, 16), jakarta.single().date)
    }

    @Test
    fun trim_futureEventsBeyondSkewDoNotOccupyTheCap() {
        val future = (0 until 600).map { index ->
            event(episode = index, watchedAt = now + 30 * day + index)
        }
        val real = event(episode = 999, watchedAt = now)
        val trimmed = WatchHistoryRules.trim(future + real, now)
        assertEquals(listOf(999), trimmed.map { it.episode })
        // Within clock skew the event is kept.
        val skewed = event(episode = 5, watchedAt = now + day)
        assertEquals(1, WatchHistoryRules.trim(listOf(skewed), now).size)
    }

    @Test
    fun groupByDay_giantTimestampIsSkippedInsteadOfHeadingTheList() {
        val events = listOf(
            event(episode = 1, watchedAt = Long.MAX_VALUE),
            event(episode = 2, watchedAt = now)
        )
        val groups = WatchHistoryRules.groupByDay(events, java.time.ZoneId.of("UTC"))
        assertEquals(listOf(2), groups.flatMap { it.events }.map { it.episode })
    }

    @Test
    fun negativeCountIsDroppedAndNeverAmplifiesRemoveForJump() {
        val corrupt = event(episode = 5, count = -10, watchedAt = now)
        val good = event(episode = 4, count = 3, watchedAt = now - day)
        assertEquals(
            listOf(good),
            WatchHistoryRules.trim(listOf(corrupt, good), now)
        )
        val result = WatchHistoryRules.removeForJump(
            listOf(corrupt, good), itemId = "a", season = 1, count = 2
        )
        assertEquals(1, result.size)
        assertEquals(1, result.single().count)
    }

}
