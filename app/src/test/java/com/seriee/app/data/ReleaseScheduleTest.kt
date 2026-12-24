package com.seriee.app.data

import com.seriee.app.reminder.reminderTarget
import com.seriee.app.ui.upcomingCalendarEvents
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coming Soon schedule precision: exact / month-year / TBA, the
 * no-fake-date invariant, manual-schedule protection, batch refetch
 * results, and merge behaviour. All titles are fictional.
 */
class ReleaseScheduleTest {

    private val now = 1_800_000_000_000L // 2027-01-15-ish UTC
    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")

    private fun item(
        id: String = "a",
        title: String = "Moonlit Harbor",
        status: WatchStatus = WatchStatus.ComingSoon,
        precision: SchedulePrecision = SchedulePrecision.Tba,
        releaseDate: Long? = null,
        year: Int? = null,
        month: Int? = null,
        manual: Boolean = false,
        reminder: Boolean = false,
        updatedAt: Long = 1_000L,
        checkedAt: Long = 0L,
        source: String = "AniList",
        sourceId: String = "42",
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = status,
        poster = "",
        releaseDate = releaseDate,
        schedulePrecision = precision,
        releaseYear = year,
        releaseMonth = month,
        scheduleManual = manual,
        scheduleCheckedAt = checkedAt,
        reminderEnabled = reminder,
        updatedAt = updatedAt,
        source = source,
        sourceId = sourceId,
    )

    @Test
    fun `legacy coming soon without a date reads as TBA`() {
        val legacy = item(precision = SchedulePrecision.Exact)
        assertEquals(SchedulePrecision.Tba, ReleaseSchedules.of(legacy).precision)
        assertNull(ReleaseSchedules.exactReleaseDate(legacy))
        assertTrue(ReleaseSchedules.needsRefetch(legacy))
    }

    @Test
    fun `month-year and TBA never carry a timestamp`() {
        val month = ReleaseSchedule(
            SchedulePrecision.MonthYear, releaseDate = now, year = 2027, month = 3
        ).normalized()
        assertNull(month.releaseDate)
        assertEquals(2027, month.year)
        assertEquals(3, month.month)

        val tba = ReleaseSchedule(
            SchedulePrecision.Tba, releaseDate = now, year = 2028, month = 5
        ).normalized()
        assertNull(tba.releaseDate)
        assertEquals(2028, tba.year)
        assertNull(tba.month)

        // A month without a valid month degrades to TBA-with-year.
        assertEquals(
            SchedulePrecision.Tba,
            ReleaseSchedule.monthYear(2027, 13).precision
        )
    }

    @Test
    fun `source date parts keep their real precision`() {
        assertEquals(
            SchedulePrecision.Exact,
            ReleaseSchedule.fromDateParts(2027, 3, 15, zone = zone).precision
        )
        assertEquals(
            ReleaseSchedule.monthYear(2027, 3),
            ReleaseSchedule.fromDateParts(2027, 3, null, zone = zone)
        )
        assertEquals(
            ReleaseSchedule.tba(2027),
            ReleaseSchedule.fromDateParts(2027, null, null, zone = zone)
        )
        assertEquals(
            ReleaseSchedule.TBA,
            ReleaseSchedule.fromDateParts(null, null, null, zone = zone)
        )
        assertEquals(
            ReleaseSchedule.monthYear(2027, 3),
            ReleaseSchedule.fromIsoDate("2027-03", zone)
        )
        assertEquals(
            ReleaseSchedule.tba(2027),
            ReleaseSchedule.fromIsoDate("2027", zone)
        )
        assertEquals(ReleaseSchedule.TBA, ReleaseSchedule.fromIsoDate("", zone))
        assertEquals(ReleaseSchedule.TBA, ReleaseSchedule.fromIsoDate(null, zone))
    }

    @Test
    fun `coming soon list sorts exact then month then TBA`() {
        val tba = item(id = "tba", title = "Zulu Tales")
        val tbaYear = item(id = "tbaYear", title = "Alpha Tales", year = 2028)
        val month = item(
            id = "month", title = "Beta Tales",
            precision = SchedulePrecision.MonthYear, year = 2027, month = 6
        )
        val exact = item(
            id = "exact", title = "Gamma Tales",
            precision = SchedulePrecision.Exact, releaseDate = now + 86_400_000L
        )
        val watching = item(
            id = "watching", title = "Delta Tales", status = WatchStatus.Watching
        )
        assertEquals(
            listOf("exact", "month", "tbaYear", "tba"),
            ReleaseSchedules.comingSoon(
                listOf(tba, watching, month, tbaYear, exact)
            ).map { it.id }
        )
    }

    @Test
    fun `month-year and TBA get no calendar event or reminder`() {
        val month = item(
            id = "month", precision = SchedulePrecision.MonthYear,
            year = 2027, month = 3, reminder = true,
            // Even a planted timestamp must not surface.
            releaseDate = now + 86_400_000L,
        )
        val tba = item(id = "tba", reminder = true)
        val exact = item(
            id = "exact", precision = SchedulePrecision.Exact,
            releaseDate = now + 86_400_000L, reminder = true,
        )
        assertEquals(
            listOf("exact"),
            upcomingCalendarEvents(listOf(month, tba, exact), now, zone)
                .map { it.item.id }
        )
        assertNull(reminderTarget(month, now))
        assertNull(reminderTarget(tba, now))
        assertEquals(now + 86_400_000L, reminderTarget(exact, now))
    }

    @Test
    fun `fetched exact date updates TBA and arms reminder`() {
        val result = ReleaseSchedules.applyFetched(
            item(), ReleaseSchedule.exact(now + 86_400_000L), now
        )
        assertEquals(ScheduleApplyOutcome.Updated, result.outcome)
        assertEquals(SchedulePrecision.Exact, result.item.schedulePrecision)
        assertEquals(now + 86_400_000L, result.item.releaseDate)
        assertTrue(result.item.reminderEnabled)
        assertEquals(now, result.item.scheduleCheckedAt)
        assertFalse(result.item.scheduleManual)
    }

    @Test
    fun `fetched month updates TBA without a reminder or fake day`() {
        val result = ReleaseSchedules.applyFetched(
            item(), ReleaseSchedule.monthYear(2027, 9), now
        )
        assertEquals(ScheduleApplyOutcome.Updated, result.outcome)
        assertNull(result.item.releaseDate)
        assertEquals(9, result.item.releaseMonth)
        assertFalse(result.item.reminderEnabled)
    }

    @Test
    fun `coarser fetched schedule never replaces a precise one`() {
        val month = item(
            precision = SchedulePrecision.MonthYear, year = 2027, month = 9
        )
        val result = ReleaseSchedules.applyFetched(
            month, ReleaseSchedule.tba(2027), now
        )
        assertEquals(ScheduleApplyOutcome.StillImprecise, result.outcome)
        assertEquals(SchedulePrecision.MonthYear, result.item.schedulePrecision)
        assertEquals(now, result.item.scheduleCheckedAt)
    }

    @Test
    fun `manual schedule needs confirmation and is kept until then`() {
        val manual = item(
            precision = SchedulePrecision.MonthYear, year = 2027, month = 9,
            manual = true,
        )
        val fetched = ReleaseSchedule.exact(now + 86_400_000L)
        val result = ReleaseSchedules.applyFetched(manual, fetched, now)
        assertEquals(ScheduleApplyOutcome.NeedsConfirmation, result.outcome)
        assertEquals(fetched, result.proposed)
        assertEquals(SchedulePrecision.MonthYear, result.item.schedulePrecision)
        assertTrue(result.item.scheduleManual)

        val confirmed = ReleaseSchedules.applyFetched(
            manual, fetched, now, manualConfirmed = true
        )
        assertEquals(ScheduleApplyOutcome.Updated, confirmed.outcome)
        assertEquals(SchedulePrecision.Exact, confirmed.item.schedulePrecision)
        assertFalse(confirmed.item.scheduleManual)
        assertTrue(confirmed.item.reminderEnabled)
    }

    @Test
    fun `periodic due respects the interval`() {
        assertTrue(ReleaseSchedules.periodicDue(item(), now))
        assertFalse(
            ReleaseSchedules.periodicDue(item(checkedAt = now - 1_000L), now)
        )
        assertTrue(
            ReleaseSchedules.periodicDue(
                item(checkedAt = now - ReleaseSchedules.PERIODIC_INTERVAL_MS),
                now
            )
        )
        // Exact titles are never periodic candidates.
        assertFalse(
            ReleaseSchedules.periodicDue(
                item(
                    precision = SchedulePrecision.Exact,
                    releaseDate = now + 86_400_000L
                ),
                now
            )
        )
    }

    @Test
    fun `batch refetch reports progress and per-title results`() = runBlocking {
        val dated = item(id = "dated", title = "Moonlit Harbor")
        val still = item(
            id = "still", title = "Paper Comet",
            precision = SchedulePrecision.MonthYear, year = 2027, month = 9
        )
        val manual = item(
            id = "manual", title = "Velvet Orbit", manual = true
        )
        val noSource = item(
            id = "mdl", title = "Quiet Harbor",
            source = "MyDramaList", sourceId = "7"
        )
        val library = listOf(dated, still, manual, noSource)
        val progress = mutableListOf<Pair<Int, Int>>()
        val refetcher = ComingSoonRefetcher(
            fetch = { candidate ->
                when (candidate.id) {
                    "dated" -> ScheduleFetch.Found(
                        ReleaseSchedule.exact(now + 86_400_000L), "AniList"
                    )
                    "still" -> ScheduleFetch.Found(
                        ReleaseSchedule.tba(2027), "TMDB"
                    )
                    "manual" -> ScheduleFetch.Found(
                        ReleaseSchedule.monthYear(2027, 11), "AniList"
                    )
                    else -> ScheduleFetch.NoSource
                }
            },
            now = { now },
        )
        val outcome = refetcher.refetch(
            candidates = library,
            currentItems = { library },
            onProgress = { done, total, _ -> progress += done to total },
        )
        assertEquals(listOf(1 to 4, 2 to 4, 3 to 4, 4 to 4), progress)
        assertEquals(
            listOf(
                ScheduleRefetchKind.Updated,
                ScheduleRefetchKind.StillTba,
                ScheduleRefetchKind.NeedsConfirmation,
                ScheduleRefetchKind.NoSource,
            ),
            outcome.entries.map { it.kind }
        )
        assertEquals(listOf("dated"), outcome.newlyDated.map { it.id })
        assertEquals(
            ReleaseSchedule.monthYear(2027, 11),
            outcome.pendingConfirmations["manual"]
        )
        val byId = outcome.items.associateBy { it.id }
        assertTrue(byId.getValue("dated").reminderEnabled)
        assertEquals(
            SchedulePrecision.MonthYear,
            byId.getValue("still").schedulePrecision
        )
        // Manual title untouched; no-source title stamped as checked.
        assertEquals(SchedulePrecision.Tba, byId.getValue("manual").schedulePrecision)
        assertEquals(now, byId.getValue("mdl").scheduleCheckedAt)
    }

    @Test
    fun `batch refetch re-reads freshest items without losing earlier updates`() = runBlocking {
        val dated = item(id = "dated", title = "Moonlit Harbor")
        val still = item(
            id = "still", title = "Paper Comet",
            precision = SchedulePrecision.MonthYear, year = 2027, month = 9
        )
        var library = listOf(dated, still)
        val refetcher = ComingSoonRefetcher(
            fetch = { candidate ->
                if (candidate.id == "dated") {
                    // The user edits another title while the batch runs.
                    library = library.map {
                        if (it.id == "still") it.copy(title = "Edited Comet") else it
                    }
                    ScheduleFetch.Found(
                        ReleaseSchedule.exact(now + 86_400_000L), "AniList"
                    )
                } else {
                    ScheduleFetch.Found(ReleaseSchedule.tba(2027), "TMDB")
                }
            },
            now = { now },
        )
        val outcome = refetcher.refetch(
            candidates = library,
            currentItems = { library },
        )
        val byId = outcome.items.associateBy { it.id }
        // Earlier title's update survives the per-title re-reads...
        assertTrue(byId.getValue("dated").reminderEnabled)
        // ...and the mid-batch edit is applied onto, not clobbered.
        assertEquals("Edited Comet", byId.getValue("still").title)
        assertEquals(now, byId.getValue("still").scheduleCheckedAt)
    }

    @Test
    fun `merge keeps schedule as one unit with its manual flag`() {
        val local = item(
            precision = SchedulePrecision.MonthYear, year = 2027, month = 9,
            manual = true, updatedAt = 2_000L,
        )
        // Older backup with an exact date must not resurrect it over
        // the newer manual month-year schedule.
        val imported = item(
            precision = SchedulePrecision.Exact,
            releaseDate = now + 86_400_000L, updatedAt = 1_000L,
        )
        val merged = mergeBackupItems(listOf(local), listOf(imported), now)
            .single()
        assertEquals(SchedulePrecision.MonthYear, merged.schedulePrecision)
        assertNull(merged.releaseDate)
        assertEquals(9, merged.releaseMonth)
        assertTrue(merged.scheduleManual)
    }

    @Test
    fun `merge falls back to older schedule when newer is empty`() {
        val local = item(
            precision = SchedulePrecision.MonthYear, year = 2027, month = 9,
            updatedAt = 1_000L,
        )
        val imported = item(updatedAt = 2_000L) // TBA, no year: empty
        val merged = mergeBackupItems(listOf(local), listOf(imported), now)
            .single()
        assertEquals(SchedulePrecision.MonthYear, merged.schedulePrecision)
        assertEquals(9, merged.releaseMonth)
    }
}
