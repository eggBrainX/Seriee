package com.seriee.app

import com.seriee.app.data.AutomationActedRecord
import com.seriee.app.data.AutomationConfig
import com.seriee.app.data.AutomationLogEntry
import com.seriee.app.data.AutomationRule
import com.seriee.app.data.AutomationRules
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationRulesTest {

    private val now = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun item(
        id: String = "1",
        status: WatchStatus = WatchStatus.Watching,
        rating: Int = 0,
        lists: List<String> = emptyList(),
        pinned: Boolean = false,
        currentEp: Int = 2,
        totalEp: Int = 12,
        lastAiredAt: Long? = null,
        nextAirAt: Long? = null,
        airingStarted: Boolean = false,
    ) = MediaItem(
        id = id,
        title = "Title $id",
        type = MediaType.Series,
        status = status,
        poster = "",
        seasons = listOf(Season(number = 1, currentEp = currentEp, totalEp = totalEp)),
        rating = rating,
        lists = lists,
        pinned = pinned,
        lastAiredAt = lastAiredAt,
        nextAirAt = nextAirAt,
        airingStarted = airingStarted,
        updatedAt = now - day,
    )

    private fun config(vararg rules: AutomationRule, master: Boolean = true) =
        AutomationConfig(masterEnabled = master, enabledRules = rules.toSet())

    @Test
    fun masterOffNothingRunsEvenWithRulesEnabled() {
        val items = listOf(item(rating = 5))
        val (updated, actions) = AutomationRules.apply(
            items,
            config(AutomationRule.TopRatedFavorites, master = false),
            now,
        )
        assertEquals(items, updated)
        assertTrue(actions.isEmpty())
        assertTrue(
            AutomationRules.preview(
                items,
                config(AutomationRule.TopRatedFavorites, master = false),
                now,
            ).isEmpty()
        )
    }

    @Test
    fun disabledRuleNeverActs() {
        val items = listOf(item(rating = 5))
        val (_, actions) = AutomationRules.apply(
            items,
            config(AutomationRule.NewEpisodePin),
            now,
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun staleFinaleMovesToOnHoldOnlyWhenNothingScheduled() {
        val stale = item(lastAiredAt = now - 8 * day)
        val scheduled = item(id = "2", lastAiredAt = now - 8 * day, nextAirAt = now + day)
        val fresh = item(id = "3", lastAiredAt = now - 2 * day)
        val caughtUp = item(id = "4", currentEp = 12, lastAiredAt = now - 30 * day)
        val (updated, actions) = AutomationRules.apply(
            listOf(stale, scheduled, fresh, caughtUp),
            config(AutomationRule.StaleFinaleOnHold),
            now,
        )
        assertEquals(WatchStatus.OnHold, updated[0].status)
        assertEquals(WatchStatus.Watching, updated[1].status)
        assertEquals(WatchStatus.Watching, updated[2].status)
        assertEquals(WatchStatus.Watching, updated[3].status)
        assertEquals(1, actions.size)
    }

    @Test
    fun topRatedJoinsFavoritesOnce() {
        val items = listOf(
            item(rating = 5),
            item(id = "2", rating = 5, lists = listOf("favorites")),
            item(id = "3", rating = 4),
        )
        val (updated, actions) = AutomationRules.apply(
            items,
            config(AutomationRule.TopRatedFavorites),
            now,
        )
        assertEquals(listOf("Favorites"), updated[0].lists)
        assertEquals(listOf("favorites"), updated[1].lists)
        assertTrue(updated[2].lists.isEmpty())
        assertEquals(1, actions.size)
    }

    @Test
    fun completedLeavesWatchlist() {
        val items = listOf(
            item(status = WatchStatus.Completed, lists = listOf("Watchlist", "Best")),
            item(id = "2", status = WatchStatus.Watching, lists = listOf("Watchlist")),
        )
        val (updated, _) = AutomationRules.apply(
            items,
            config(AutomationRule.CompletedLeavesWatchlist),
            now,
        )
        assertEquals(listOf("Best"), updated[0].lists)
        assertEquals(listOf("Watchlist"), updated[1].lists)
    }

    @Test
    fun newEpisodePinsWithinWindowOnly() {
        val items = listOf(
            item(lastAiredAt = now - day),
            item(id = "2", lastAiredAt = now - 3 * day),
            item(id = "3", lastAiredAt = now - day, pinned = true),
            item(id = "4", status = WatchStatus.Dropped, lastAiredAt = now - day),
        )
        val (updated, actions) = AutomationRules.apply(
            items,
            config(AutomationRule.NewEpisodePin),
            now,
        )
        assertTrue(updated[0].pinned)
        assertTrue(!updated[1].pinned)
        assertTrue(updated[2].pinned)
        assertTrue(!updated[3].pinned)
        assertEquals(1, actions.size)
    }

    @Test
    fun comingSoonThatAiredMovesToPlanToWatch() {
        val items = listOf(
            item(status = WatchStatus.ComingSoon, airingStarted = true),
            item(id = "2", status = WatchStatus.ComingSoon, lastAiredAt = now - day),
            item(id = "3", status = WatchStatus.ComingSoon, nextAirAt = now + 30 * day),
        )
        val (updated, actions) = AutomationRules.apply(
            items,
            config(AutomationRule.ComingSoonAired),
            now,
        )
        assertEquals(WatchStatus.PlanToWatch, updated[0].status)
        assertEquals(WatchStatus.PlanToWatch, updated[1].status)
        assertEquals(WatchStatus.ComingSoon, updated[2].status)
        assertEquals(2, actions.size)
    }

    @Test
    fun previewMatchesApplyAndDoesNotMutate() {
        val items = listOf(item(rating = 5, lastAiredAt = now - day))
        val cfg = config(
            AutomationRule.TopRatedFavorites,
            AutomationRule.NewEpisodePin,
        )
        val preview = AutomationRules.preview(items, cfg, now)
        val (_, actions) = AutomationRules.apply(items, cfg, now)
        assertEquals(actions, preview)
        assertEquals(2, preview.size)
        assertTrue(items[0].lists.isEmpty())
        assertTrue(!items[0].pinned)
    }

    @Test
    fun configAndLogRoundTrip() {
        val cfg = config(
            AutomationRule.StaleFinaleOnHold,
            AutomationRule.NewEpisodePin,
        )
        assertEquals(cfg.enabledRules, AutomationConfig.decodeRules(cfg.encodeRules()))
        assertTrue(AutomationConfig.decodeRules("bogus,,").isEmpty())
        assertTrue(AutomationConfig.decodeRules(null).isEmpty())

        val entries = listOf(
            AutomationLogEntry(now, 3, mapOf(AutomationRule.NewEpisodePin to 3)),
            AutomationLogEntry(now - day, 1, mapOf(AutomationRule.TopRatedFavorites to 1)),
        )
        assertEquals(
            entries,
            AutomationLogEntry.decodeAll(AutomationLogEntry.encodeAll(entries)),
        )
        assertTrue(AutomationLogEntry.decodeAll("garbage\n").isEmpty())
    }
    @Test
    fun automationDoesNotBumpUpdatedAtAndRespectsManualOverride() {
        val cfg = config(AutomationRule.TopRatedFavorites)
        val first = AutomationRules.applyTracked(listOf(item(rating = 5)), cfg, now)
        assertEquals(now - day, first.items[0].updatedAt)
        assertTrue("Favorites" in first.items[0].lists)
        // User removes it manually: the same trigger must not re-add it.
        val undone = listOf(first.items[0].copy(lists = emptyList()))
        val second = AutomationRules.applyTracked(undone, first.config, now + day)
        assertTrue(second.actions.isEmpty())
        assertTrue(second.items[0].lists.isEmpty())
        assertTrue(AutomationRules.preview(undone, first.config, now + day).isEmpty())
        // Acted records round-trip through storage form.
        val restored = first.config.copy(
            acted = AutomationConfig.decodeActed(first.config.encodeActed()),
        )
        assertEquals(first.config.acted, restored.acted)
    }

    @Test
    fun comingSoonAiredLongAgoTransitionsAndPinsInSameRun() {
        // Hunt5 D-M8: aired 5 days ago (outside the 2-day pin window)
        // but the app was not opened since: the ComingSoon -> Plan to
        // Watch transition and the pin must both happen in one run.
        val aired = item(
            status = WatchStatus.ComingSoon,
            currentEp = 0,
            lastAiredAt = now - 5 * day,
            airingStarted = true,
        )
        val cfg = config(
            AutomationRule.NewEpisodePin,
            AutomationRule.ComingSoonAired,
        )
        val result = AutomationRules.applyTracked(listOf(aired), cfg, now)
        assertEquals(WatchStatus.PlanToWatch, result.items[0].status)
        assertTrue(result.items[0].pinned)
        assertEquals(2, result.actions.size)
        // Preview agrees with the run.
        assertEquals(2, AutomationRules.preview(listOf(aired), cfg, now).size)
    }

    @Test
    fun actedRecordsForDeletedTitlesArePruned() {
        // Hunt5 D-L6: dead records must not evict live overrides.
        val cfg = config(AutomationRule.TopRatedFavorites).copy(
            acted = setOf(
                AutomationActedRecord(
                    AutomationRule.TopRatedFavorites, "deleted", "favorites:5", now - day,
                ),
                AutomationActedRecord(
                    AutomationRule.TopRatedFavorites, "1", "favorites:5", now - day,
                ),
            ),
        )
        val result = AutomationRules.applyTracked(listOf(item(rating = 5)), cfg, now)
        assertEquals(setOf("1"), result.config.acted.map { it.itemId }.toSet())
        // The live override still stands: no re-adding Favorites.
        assertTrue(result.actions.isEmpty())
    }

    @Test
    fun paddedFavoritesAndWatchlistAreNotDuplicatedOrKept() {
        // Hunt8 D4: trimmed list comparisons in automation.
        val items = listOf(
            item(rating = 5, lists = listOf(" Favorites ")),
            item(
                id = "2",
                status = WatchStatus.Completed,
                lists = listOf(" Watchlist ", "Best"),
            ),
        )
        val cfg = config(
            AutomationRule.TopRatedFavorites,
            AutomationRule.CompletedLeavesWatchlist,
        )
        val (updated, actions) = AutomationRules.apply(items, cfg, now)
        assertEquals(listOf(" Favorites "), updated[0].lists)
        assertEquals(listOf("Best"), updated[1].lists)
        assertEquals(1, actions.size)
    }

    @Test
    fun actedRecordLapsingWhileMasterOffIsPrunedAndRetriggerActs() {
        // Hunt8 D5: act -> manual undo -> master off -> trigger lapses
        // and re-triggers -> master on must act again, not honour the
        // stale override record forever.
        val cfg = config(AutomationRule.TopRatedFavorites)
        val first = AutomationRules.applyTracked(listOf(item(rating = 5)), cfg, now)
        assertEquals(listOf("Favorites"), first.items[0].lists)
        // Manual undo, then master off while the rating drops to 4.
        val undone = listOf(first.items[0].copy(lists = emptyList(), rating = 4))
        val masterOff = first.config.copy(masterEnabled = false)
        val pruned = AutomationRules.applyTracked(undone, masterOff, now + day)
        assertTrue(pruned.actions.isEmpty())
        assertEquals(undone, pruned.items)
        assertTrue(
            "lapsed record must be pruned even while master is off",
            pruned.config.acted.isEmpty(),
        )
        // Rating back to 5 and master back on: a fresh trigger.
        val retriggered = listOf(undone[0].copy(rating = 5))
        val second = AutomationRules.applyTracked(
            retriggered,
            pruned.config.copy(masterEnabled = true),
            now + 2 * day,
        )
        assertEquals(listOf("Favorites"), second.items[0].lists)
        assertEquals(1, second.actions.size)
        // A still-holding trigger keeps its record while master is off:
        // the manual override must survive a master toggle alone.
        val stillHolding = listOf(first.items[0].copy(lists = emptyList()))
        val kept = AutomationRules.applyTracked(stillHolding, masterOff, now + day)
        assertEquals(first.config.acted, kept.config.acted)
    }

}
