package com.seriee.app.ui

import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IcsExportTest {

    private val labels = IcsLabels(
        calendarName = "Seriee airing calendar",
        episodeTemplate = "Episode %1\$d",
        seasonSuffixTemplate = "• Season %1\$d",
        releaseLabel = "Release",
        descriptionTemplate = "Tracked in Seriee • %1\$s",
        statusLabel = { it.name }
    )

    private fun item(
        id: String = "abc",
        title: String = "Frieren",
        status: WatchStatus = WatchStatus.Watching,
        nextAirAt: Long? = null,
        releaseDate: Long? = null,
        nextEpisode: Int? = null,
        nextEpisodeSeason: Int? = null,
        episodeDurationMin: Int = 0
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = status,
        poster = "",
        nextAirAt = nextAirAt,
        releaseDate = releaseDate,
        nextEpisode = nextEpisode,
        nextEpisodeSeason = nextEpisodeSeason,
        episodeDurationMin = episodeDurationMin
    )

    @Test
    fun `candidates keep future airings and drop completed dropped and past`() {
        val now = 1_000_000L
        val items = listOf(
            item(id = "a", nextAirAt = now + 10),
            item(id = "b", status = WatchStatus.Completed, nextAirAt = now + 10),
            item(id = "c", status = WatchStatus.Dropped, nextAirAt = now + 10),
            item(id = "d", nextAirAt = now - 10),
            item(id = "e", status = WatchStatus.ComingSoon, releaseDate = now + 20),
            item(id = "f")
        )
        val result = upcomingCalendarEvents(items, now)
        assertEquals(listOf("a", "e"), result.map { it.item.id })
        assertFalse(result[0].isRelease)
        assertTrue(result[1].isRelease)
    }

    @Test
    fun `stale past nextAirAt does not hide a future release`() {
        val now = 1_000_000L
        val result = upcomingCalendarEvents(
            listOf(item(nextAirAt = now - 5, releaseDate = now + 5)), now
        )
        assertEquals(1, result.size)
        assertEquals(now + 5, result[0].at)
        assertTrue(result[0].isRelease)
    }

    @Test
    fun `uid is stable per title and episode and sanitized`() {
        val candidate = CalendarEventCandidate(
            item(id = "weird/id with spaces", nextEpisode = 7, nextEpisodeSeason = 2),
            at = 123L,
            isRelease = false
        )
        assertTrue(icsUid(candidate).matches(Regex("seriee-[0-9a-f]{32}-s2e7@seriee.app")))
        // Punctuation-folding collisions are gone (hunt10 M5).
        val colliding = CalendarEventCandidate(
            item(id = "weird-id-with-spaces", nextEpisode = 7, nextEpisodeSeason = 2),
            at = 123L, isRelease = false,
        )
        assertFalse(icsUid(candidate) == icsUid(colliding))
        // Same title+episode at a different time keeps the UID, so a
        // re-import updates the event instead of duplicating it.
        assertEquals(icsUid(candidate), icsUid(candidate.copy(at = 999L)))
        val release = CalendarEventCandidate(item(id = "x"), at = 1L, isRelease = true)
        assertTrue(icsUid(release).endsWith("-release@seriee.app"))
    }

    @Test
    fun `text escaping covers backslash semicolon comma and newline`() {
        assertEquals(
            "A\\; B\\, C\\\\D\\nE",
            escapeIcsText("A; B, C\\D\nE")
        )
        assertEquals("plain", escapeIcsText("plain"))
        assertEquals("AB", escapeIcsText("A\u0000\u000B\u001FB"))
        assertEquals("A", escapeIcsText("A\uD800"))
    }

    @Test
    fun `long lines fold at 75 octets without splitting utf8`() {
        val line = "SUMMARY:" + "あ".repeat(40) // 3 bytes each
        val folded = foldIcsLine(line)
        val physical = folded.split("\r\n")
        assertTrue(physical.size > 1)
        for (part in physical) {
            assertTrue(part.toByteArray(Charsets.UTF_8).size <= 75)
        }
        // Unfolding (drop CRLF + one space) restores the original line.
        assertEquals(line, folded.replace("\r\n ", ""))
        assertEquals("SHORT:line", foldIcsLine("SHORT:line"))
    }

    @Test
    fun `folding never splits a surrogate pair at the boundary`() {
        // 8 + 66 = 74 octets, then a 4-byte emoji straddling the fold.
        val line = "SUMMARY:" + "x".repeat(66) + "😀" + "END"
        val folded = foldIcsLine(line)
        for (part in folded.split("\r\n")) {
            val bytes = part.toByteArray(Charsets.UTF_8)
            assertTrue(bytes.size <= 75)
            // Each physical line is encoded separately: a lone surrogate
            // half would come back as '?', so require an exact round-trip.
            assertEquals(part, bytes.decodeToString())
        }
        assertEquals(line, folded.replace("\r\n ", ""))
    }

    @Test
    fun `utc timestamps are correct across dst transitions`() {
        val newYork = ZoneId.of("America/New_York")
        // Spring forward 2026-03-08: 03:30 EDT is 07:30 UTC.
        val spring = ZonedDateTime.of(2026, 3, 8, 3, 30, 0, 0, newYork)
        assertEquals("20260308T073000Z", icsUtc(spring.toInstant().toEpochMilli()))
        // Fall back 2026-11-01: the second 01:30 (EST) is 06:30 UTC, the
        // first (EDT) is 05:30 UTC — the instant, not the wall clock,
        // decides, so both export unambiguously.
        val firstPass = Instant.parse("2026-11-01T05:30:00Z")
        val secondPass = Instant.parse("2026-11-01T06:30:00Z")
        assertEquals("20261101T053000Z", icsUtc(firstPass.toEpochMilli()))
        assertEquals("20261101T063000Z", icsUtc(secondPass.toEpochMilli()))
        assertEquals(
            firstPass.atZone(newYork).toLocalTime(),
            secondPass.atZone(newYork).toLocalTime()
        )
    }

    @Test
    fun `document has crlf endings duration alarm and escaped summary`() {
        val at = Instant.parse("2026-12-20T13:00:00Z").toEpochMilli()
        val candidate = CalendarEventCandidate(
            item(
                title = "Title; With, Punctuation",
                nextEpisode = 3,
                nextEpisodeSeason = 1,
                episodeDurationMin = 24
            ),
            at = at,
            isRelease = false
        )
        val ics = buildAiringIcs(listOf(candidate), at, includeReminder = true, labels)
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"))
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"))
        assertFalse(ics.replace("\r\n", "").contains("\n"))
        assertTrue(ics.contains("DTSTART:20261220T130000Z\r\n"))
        assertTrue(ics.contains("DTEND:20261220T132400Z\r\n"))
        assertTrue(ics.contains("SUMMARY:Title\\; With\\, Punctuation • Episode 3 • Season 1"))
        assertTrue(ics.contains("BEGIN:VALARM\r\nACTION:DISPLAY\r\nTRIGGER:-PT15M\r\n"))
        assertTrue(ics.contains("-s1e3@seriee.app\r\n"))
        assertTrue(ics.contains("SEQUENCE:"))
        assertTrue(ics.contains("LAST-MODIFIED:"))

        val noAlarm = buildAiringIcs(listOf(candidate), at, includeReminder = false, labels)
        assertFalse(noAlarm.contains("VALARM"))
    }

    @Test
    fun `duration falls back to 30 minutes when runtime unknown or absurd`() {
        assertEquals(30, icsDurationMinutes(item(episodeDurationMin = 0)))
        assertEquals(30, icsDurationMinutes(item(episodeDurationMin = 99_999)))
        assertEquals(45, icsDurationMinutes(item(episodeDurationMin = 45)))
    }

    @Test
    fun `projected episode is exportable and completed dropped stay out of tab and export`() {
        // Hunt8 D3: the tab and the .ics export share one derivation.
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 12, 22)
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayMs = 24L * 60 * 60 * 1000
        fun airing(id: String, status: WatchStatus) = item(
            id = id,
            status = status,
            nextAirAt = from - dayMs,
            nextEpisode = 3,
            nextEpisodeSeason = 1,
        ).copy(
            seasons = listOf(Season(number = 1, currentEp = 2, totalEp = 12)),
            airing = true,
        )
        val items = listOf(
            airing("watching", WatchStatus.Watching),
            airing("done", WatchStatus.Completed),
            airing("dropped", WatchStatus.Dropped),
            item(id = "future", status = WatchStatus.Completed, nextAirAt = from + dayMs),
        )
        val candidates = upcomingCalendarEvents(items, from, zone)
        // Weekly occurrences: episodes 3..10 (8 weeks, hunt10 L2).
        assertEquals(List(8) { "watching" }, candidates.map { it.item.id })
        assertEquals(from + 6 * dayMs, candidates[0].at)
        assertFalse(candidates[0].isRelease)
        val grouped = groupCalendarEntries(items, zone, today)
        assertEquals(
            candidates.map { it.item.id },
            grouped.values.flatten().map { it.item.id },
        )
        assertEquals(today.plusDays(6), grouped.keys.first())
    }

}
