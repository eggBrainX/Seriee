package com.seriee.app.data

import com.seriee.app.reminder.CountdownRules
import com.seriee.app.ui.UnifiedSearchType
import com.seriee.app.ui.foldSearchText
import com.seriee.app.ui.mergeUnifiedSearch
import com.seriee.app.ui.unifiedSearchTypeOf
import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for the hunt 9 (misc) + hunt 10
 * (insights/discover/settings) fix batch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Hunt9Hunt10RegressionTest {

    private fun item(
        id: String = "a",
        title: String = "Paper Moon Academy",
        status: WatchStatus = WatchStatus.ComingSoon,
        type: MediaType = MediaType.Series,
    ) = MediaItem(
        id = id, title = title, type = type, status = status, poster = "",
    )

    private fun result(
        title: String = "Paper Moon Academy",
        source: String = "TMDB",
        sourceId: String = "42",
        tags: List<String> = emptyList(),
        altTitles: List<String> = emptyList(),
    ) = MetadataResult(
        source = source, sourceId = sourceId, title = title,
        posterUrl = "", description = "", tags = tags,
        seasonEpisodeCounts = emptyList(), streamCandidates = emptyList(),
        altTitles = altTitles,
    )

    // ---- Reminder opt-out / Coming Soon (hunt9 #2/#5/#15) ----

    @Test
    fun `opted out reminder is not re-armed when exact date found`() {
        val now = 1_700_000_000_000L
        val optedOut = item().copy(reminderOptOut = true)
        val applied = ReleaseSchedules.applyFetched(
            optedOut, ReleaseSchedule.exact(now + 86_400_000L), now
        )
        assertFalse(applied.item.reminderEnabled)
        val optedIn = ReleaseSchedules.applyFetched(
            item(), ReleaseSchedule.exact(now + 86_400_000L), now
        )
        assertTrue(optedIn.item.reminderEnabled)
    }

    @Test
    fun `equal rank TBA year correction updates`() {
        val now = 1_700_000_000_000L
        val stored = item().copy(
            schedulePrecision = SchedulePrecision.Tba, releaseYear = 2027
        )
        val applied = ReleaseSchedules.applyFetched(
            stored, ReleaseSchedule.tba(2028), now
        )
        assertEquals(ScheduleApplyOutcome.Updated, applied.outcome)
        assertEquals(2028, applied.item.releaseYear)
    }

    @Test
    fun `future premiere is not repaired to watching`() {
        val now = 1_700_000_000_000L
        val future = item().copy(
            airing = true, airingCheckedAt = now,
            nextAirAt = now + 7 * 86_400_000L, nextEpisode = 1,
        )
        assertNull(AiringRules.repairComingSoon(future, now))
    }

    @Test
    fun `countdown uses elapsed days not calendar days`() {
        val now = 1_700_000_000_000L
        assertEquals(0, CountdownRules.daysCeil(now, now + 3_600_000L))
        assertEquals(2, CountdownRules.daysCeil(now, now + 25 * 3_600_000L))
    }

    // ---- LibraryMatch season identity (hunt10 H1) ----

    @Test
    fun `later cour does not match earlier cour entry`() {
        val cour1 = item(title = "Paper Moon Academy").copy(
            source = "AniList", sourceId = "1",
            seasons = listOf(Season(number = 1, totalEp = 12, currentEp = 0)),
        )
        val cour2 = result(
            title = "Paper Moon Academy Season 2",
            source = "TMDB", sourceId = "9",
            altTitles = listOf("Paper Moon Academy"),
        )
        assertNull(findLibraryItem(listOf(cour1), cour2))
        assertFalse(LibraryMatchIndex(listOf(cour1)).contains(cour2))
    }

    @Test
    fun `generic season synonym never matches`() {
        val owned = item(title = "Clockwork Harbor").copy(
            altTitles = listOf("Season 2")
        )
        val other = result(title = "Velvet Archive", altTitles = listOf("Season 2"))
        assertNull(findLibraryItem(listOf(owned), other))
    }

    // ---- Unified search (hunt9 #19) ----

    @Test
    fun `diacritic folding matches pokemon`() {
        assertEquals("pokemon", foldSearchText("Pokémon"))
        val library = listOf(item(title = "Pokémon Journeys"))
        val merged = mergeUnifiedSearch(
            "pokemon", library, emptyList(), UnifiedSearchType.All
        )
        assertEquals(1, merged.library.size)
    }

    @Test
    fun `anime classified by genre from any source`() {
        assertEquals(
            UnifiedSearchType.Anime,
            unifiedSearchTypeOf("TMDB", MediaType.Series, listOf("Animation"))
        )
        assertEquals(
            UnifiedSearchType.Series,
            unifiedSearchTypeOf("TMDB", MediaType.Series, listOf("Drama"))
        )
    }

    // ---- Spin (hunt10 M12/L8) ----

    @Test
    fun `spin segments dedupe and tolerate bad cap`() {
        val a = item(id = "a")
        val b = item(id = "b", title = "Clockwork Harbor")
        val (segments, winner) = spinWheelSegments(
            listOf(a, a.copy(), b), winnerIndex = 2,
            random = Random(1), maxSegments = 0,
        )
        assertEquals(1, segments.size)
        assertEquals("b", segments[winner].id)
        assertTrue(spinPreviewSegments(listOf(a, b), maxSegments = 0).isEmpty())
    }

    @Test
    fun `spin decode rejects bad duration and foreign statuses`() {
        val raw = "v1|Completed|Action||-5|true|"
        assertNull(decodeSpinState(raw))
        val ok = decodeSpinState("v1|Watching,Completed|||30|true|a,a,b")
        assertNotNull(ok)
        assertEquals(listOf("a", "b"), ok!!.recentIds)
    }

    // ---- Marathon / streak (hunt10 M2/M3/L8) ----

    @Test
    fun `marathon plan id with pipe round trips`() {
        val plan = MarathonPlan("id|with|pipes", 2, "2026-12-01", 3)
        assertEquals(plan, MarathonPlan.decode(plan.encode()))
    }

    @Test
    fun `streak display expires after yesterday`() {
        val today = LocalDate.of(2026, 12, 30)
        val stale = StreakState(5, 9, "2026-12-20", setOf("2026-12-20"))
        assertEquals(0, StreakRules.currentStreak(stale, today))
        val fresh = StreakState(5, 9, "2026-12-29", setOf("2026-12-29"))
        assertEquals(5, StreakRules.currentStreak(fresh, today))
    }

    // ---- Theme extras / codec (hunt10 L5) ----

    @Test
    fun `extras NaN tuning falls back and bad colour drops one field`() {
        val extras = CustomThemeExtras.fromJson(
            """{"text":"red","card":4294901760,"imageDim":"NaN",""" +
                """"imagePath":"/tmp/bg.jpg","imageEnabled":true}"""
        )
        assertNull(extras.text)
        assertNotNull(extras.card)
        assertEquals(0.35f, extras.imageDim)
        assertEquals("/tmp/bg.jpg", extras.imagePath)
        // toJson must not throw on NaN.
        assertTrue(
            CustomThemeExtras(imageDim = Float.NaN).toJson()
                .contains("imageDim")
        )
    }

    @Test
    fun `theme encode sanitizes invalid names and floats`() {
        val code = ThemePresetCodec.encode(
            ThemePreset(
                neoTone = "Yellow;mode=Dark",
                extras = CustomThemeExtras(imageDim = Float.NaN),
            )
        )
        val decoded = ThemePresetCodec.decode(code)
        assertNotNull(decoded)
        assertEquals("Yellow", decoded!!.neoTone)
    }

    // ---- Seasonal chart (hunt10 L1) ----

    @Test
    fun `seasonal shift clamps year`() {
        val shifted = SeasonalSelection(AnimeSeason.WINTER, 2026)
            .shifted(Int.MAX_VALUE)
        assertTrue(shifted.year in 1900..2200)
    }

    // ---- Watch recommended / unfinished (hunt10 M13/M14) ----

    @Test
    fun `unfinished unknown total is eligible and future event ignored`() {
        val now = 1_700_000_000_000L
        val watching = item(status = WatchStatus.Watching).copy(
            currentEp = 3, totalEp = 0, updatedAt = now - 30 * 86_400_000L,
        )
        assertTrue(UnfinishedReminderRules.isEligible(watching))
        val futureEvent = WatchEvent(
            itemId = watching.id, title = watching.title,
            type = MediaType.Series, season = 1, episode = 3,
            watchedAt = now + 86_400_000L,
        )
        val activity = UnfinishedReminderRules.lastActivityAt(
            watching, listOf(futureEvent), now
        )
        assertEquals(watching.updatedAt, activity)
    }

    @Test
    fun `dismissal does not suppress forever after history trim`() {
        val now = 1_700_000_000_000L
        val watching = item(status = WatchStatus.Watching).copy(
            currentEp = 3, totalEp = 12,
            updatedAt = now - 40 * 86_400_000L,
        )
        val dismissal = UnfinishedDismissal(
            snoozedUntil = 0L,
            dismissedForActivityAt = now - 30 * 86_400_000L,
        )
        assertTrue(
            UnfinishedReminderRules.isUnfinished(
                watching, emptyList(), now, dismissal
            )
        )
    }
}
