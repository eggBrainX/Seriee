package com.seriee.app.ui

import android.content.ClipData
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.content.FileProvider
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.MediaItem
import com.seriee.app.data.OngoingSeasonRules
import com.seriee.app.data.WatchStatus
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Airing-calendar export (issue #396): upcoming episodes/releases as a
 * standard iCalendar (.ics, RFC 5545) file the user can save or share into
 * Google Calendar / Outlook / Apple Calendar.
 *
 * Seriee tracks one known future instant per title (the next episode, or a
 * Coming Soon release), so the export carries one VEVENT per included
 * title. Times are written in UTC (`DTSTART:...Z`): the instant stays
 * correct in every timezone and across DST transitions without shipping a
 * VTIMEZONE block. UIDs are stable per title+episode, so re-exporting and
 * re-importing updates the same calendar events instead of duplicating
 * them. No calendar permission is involved: the file route and the
 * ACTION_INSERT intent route both work permission-free.
 *
 * The text builder ([buildAiringIcs]) is pure so it is unit-tested
 * directly; writing/sharing mirrors [CsvExport].
 */

/** One exportable upcoming airing/release. */
internal data class CalendarEventCandidate(
    val item: MediaItem,
    /** Epoch millis the episode airs / the title releases. */
    val at: Long,
    /** True when [at] is the release date rather than a next-episode airing. */
    val isRelease: Boolean,
    /** Episode number for projected weekly occurrences; null = item's next. */
    val episodeOverride: Int? = null,
    /** Date-only release: export as all-day VALUE=DATE (hunt10 L2). */
    val allDay: Boolean = false,
)

/**
 * The one candidate derivation shared by the Calendar tab and the .ics
 * export (hunt8 D3): titles with a known upcoming instant at/after
 * [nowMillis] — the weekly-projected next airing when the stored one has
 * passed, else the earliest of next-airing / release, so a stale past
 * nextAirAt never hides a future release — excluding Completed and
 * Dropped like the other airing surfaces. Soonest first. The tab passes
 * start-of-today as [nowMillis] so episodes airing earlier today stay
 * visible; the export picker uses the same reading, so what the tab
 * shows is exactly what can be exported.
 */
internal fun upcomingCalendarEvents(
    items: List<MediaItem>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault()
): List<CalendarEventCandidate> =
    items.mapNotNull { item ->
        if (item.status == WatchStatus.Completed || item.status == WatchStatus.Dropped) {
            return@mapNotNull null
        }
        // Month-year/TBA Coming Soon titles have no day to put on a
        // calendar: they stay in the Coming Soon list, never here.
        if (item.status == WatchStatus.ComingSoon &&
            com.seriee.app.data.ReleaseSchedules.of(item).precision !=
            com.seriee.app.data.SchedulePrecision.Exact
        ) {
            return@mapNotNull null
        }
        val projected = OngoingSeasonRules.projectedNextAir(item, nowMillis, zone)
        val exactRelease = com.seriee.app.data.ReleaseSchedules.exactReleaseDate(item)
        val at = listOfNotNull(projected, item.nextAirAt, exactRelease)
            .filter { it >= nowMillis }
            .minOrNull() ?: return@mapNotNull null
        val isRelease = at == exactRelease && at != item.nextAirAt
        // Date-only release at local midnight -> all-day.
        val allDay = isRelease && java.time.Instant.ofEpochMilli(at).atZone(zone)
            .toLocalTime() == java.time.LocalTime.MIDNIGHT
        CalendarEventCandidate(item, at, isRelease, allDay = allDay)
    }.flatMap { candidate ->
        // Weekly shows: next 8 projected occurrences so next month in
        // Calendar/ICS is not empty (hunt10 L2), bounded by season total.
        if (candidate.isRelease || candidate.item.nextEpisode == null) {
            listOf(candidate)
        } else {
            val zoneId = zone
            (0 until 8).mapNotNull { week ->
                val ep = (candidate.item.nextEpisode ?: 0) + week
                val seasonTotal = candidate.item.effectiveSeasons
                    .firstOrNull { it.number == (candidate.item.nextEpisodeSeason ?: candidate.item.season) }
                    ?.totalEp ?: 0
                if (seasonTotal > 0 && ep > seasonTotal) return@mapNotNull null
                val at = java.time.Instant.ofEpochMilli(candidate.at).atZone(zoneId)
                    .plusWeeks(week.toLong()).toInstant().toEpochMilli()
                candidate.copy(at = at, episodeOverride = ep)
            }.ifEmpty { listOf(candidate) }
        }
    }.sortedWith(compareBy({ it.at }, { it.item.title.lowercase(Locale.ROOT) }))

/** Localized fragments the ICS builder needs, resolved by the UI layer. */
internal data class IcsLabels(
    val calendarName: String,
    /** e.g. "Episode %1$d" */
    val episodeTemplate: String,
    /** e.g. "• Season %1$d" */
    val seasonSuffixTemplate: String,
    /** Summary suffix for a release event, e.g. "Release". */
    val releaseLabel: String,
    /** e.g. "Tracked in Seriee • %1$s" with the localized status. */
    val descriptionTemplate: String,
    val statusLabel: (WatchStatus) -> String
)

/**
 * Stable event identity: the same title+episode always exports the same
 * UID, so a calendar that already imported an earlier export updates the
 * event in place. Ids arriving from backups can contain arbitrary
 * characters, so anything outside the UID-safe set is folded to '-'.
 */
internal fun icsUid(candidate: CalendarEventCandidate): String {
    val item = candidate.item
    // Hash the full id (hunt10 M5): folding punctuation made a/b, a:b,
    // "a b" and a-b collide; non-ASCII/long ids also broke strict parsers.
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(item.id.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }.take(32)
    val episode = candidate.episodeOverride ?: item.nextEpisode
    val suffix = when {
        candidate.isRelease -> "release"
        episode != null ->
            "s${item.nextEpisodeSeason ?: item.season.coerceAtLeast(1)}e$episode"
        else -> "next"
    }
    return "seriee-$digest-$suffix@seriee.app"
}

/** Event length: real runtime metadata when known, else a 30-minute slot. */
internal fun icsDurationMinutes(item: MediaItem): Int =
    item.episodeDurationMin.takeIf { it in 1..600 } ?: 30

internal fun icsSummary(candidate: CalendarEventCandidate, labels: IcsLabels): String {
    val item = candidate.item
    val detail = when {
        candidate.isRelease -> labels.releaseLabel
        (candidate.episodeOverride ?: item.nextEpisode) != null -> {
            val episode = String.format(
                Locale.getDefault(), labels.episodeTemplate,
                candidate.episodeOverride ?: item.nextEpisode,
            )
            val season = item.nextEpisodeSeason?.let {
                " " + String.format(Locale.getDefault(), labels.seasonSuffixTemplate, it)
            } ?: ""
            episode + season
        }
        else -> labels.releaseLabel
    }
    return "${item.title} • $detail"
}

private val ICS_UTC_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.US)
        .withZone(ZoneOffset.UTC)

internal fun icsUtc(millis: Long): String =
    ICS_UTC_FORMAT.format(Instant.ofEpochMilli(millis))

/** RFC 5545 TEXT escaping: backslash, semicolon, comma, newlines. */
internal fun escapeIcsText(value: String): String = buildString(value.length) {
    var i = 0
    while (i < value.length) {
        val c = value[i]
        when {
            c == '\\' -> append("\\\\")
            c == ';' -> append("\\;")
            c == ',' -> append("\\,")
            c == '\n' -> append("\\n")
            c == '\r' -> Unit
            c == '\t' -> append(c)
            // C0 controls + DEL are forbidden in RFC5545 TEXT (hunt10 M5).
            c.code < 0x20 || c.code == 0x7F -> Unit
            // Lone surrogates dropped; valid pairs kept together.
            c.isHighSurrogate() -> {
                if (i + 1 < value.length && value[i + 1].isLowSurrogate()) {
                    append(c); append(value[i + 1]); i++
                }
            }
            c.isLowSurrogate() -> Unit
            else -> append(c)
        }
        i++
    }
}

/**
 * RFC 5545 line folding: no physical line over 75 octets; continuation
 * lines start with one space (which counts toward the 75). Folds on
 * character boundaries so multi-byte UTF-8 is never split.
 */
internal fun foldIcsLine(line: String): String {
    if (line.toByteArray(Charsets.UTF_8).size <= 75) return line
    val out = StringBuilder()
    var budget = 75
    var used = 0
    var i = 0
    // Fold on code points: a lone UTF-16 surrogate half encodes as '?'
    // and would corrupt supplementary characters (e.g. emoji) at the seam.
    while (i < line.length) {
        val codePoint = line.codePointAt(i)
        val width = Character.charCount(codePoint)
        val bytes = line.substring(i, i + width).toByteArray(Charsets.UTF_8).size
        if (used + bytes > budget) {
            out.append("\r\n ")
            budget = 75
            used = 1
        }
        out.appendCodePoint(codePoint)
        used += bytes
        i += width
    }
    return out.toString()
}

/**
 * Builds the full .ics document for [candidates] (already filtered and
 * user-selected). [nowMillis] becomes DTSTAMP; [includeReminder] adds a
 * 15-minute-before display alarm to every event.
 */
internal fun buildAiringIcs(
    candidates: List<CalendarEventCandidate>,
    nowMillis: Long,
    includeReminder: Boolean,
    labels: IcsLabels
): String {
    val lines = mutableListOf(
        "BEGIN:VCALENDAR",
        "VERSION:2.0",
        "PRODID:-//Seriee//Airing Calendar//EN",
        "CALSCALE:GREGORIAN",
        "METHOD:PUBLISH",
        "X-WR-CALNAME:${escapeIcsText(labels.calendarName)}"
    )
    for (candidate in candidates) {
        val item = candidate.item
        val summary = icsSummary(candidate, labels)
        val description = String.format(
            Locale.getDefault(),
            labels.descriptionTemplate,
            labels.statusLabel(item.status)
        )
                lines += "BEGIN:VEVENT"
        lines += "UID:${icsUid(candidate)}"
        lines += "DTSTAMP:${icsUtc(nowMillis)}"
        // SEQUENCE/LAST-MODIFIED so re-export updates win (hunt10 M5).
        lines += "SEQUENCE:${(nowMillis / 1000L).coerceAtLeast(1)}"
        lines += "LAST-MODIFIED:${icsUtc(nowMillis)}"
        if (candidate.allDay) {
            val date = Instant.ofEpochMilli(candidate.at).atZone(ZoneId.systemDefault()).toLocalDate()
            val fmt = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)
            lines += "DTSTART;VALUE=DATE:${date.format(fmt)}"
            lines += "DTEND;VALUE=DATE:${date.plusDays(1).format(fmt)}"
        } else {
            lines += "DTSTART:${icsUtc(candidate.at)}"
            lines += "DTEND:${icsUtc(candidate.at + icsDurationMinutes(item) * 60_000L)}"
        }
        lines += "SUMMARY:${escapeIcsText(summary)}"
        lines += "DESCRIPTION:${escapeIcsText(description)}"
        if (includeReminder) {
            lines += "BEGIN:VALARM"
            lines += "ACTION:DISPLAY"
            lines += "TRIGGER:-PT15M"
            lines += "DESCRIPTION:${escapeIcsText(summary)}"
            lines += "END:VALARM"
        }
        lines += "END:VEVENT"
    }
    lines += "END:VCALENDAR"
    return lines.joinToString(separator = "\r\n", postfix = "\r\n") { foldIcsLine(it) }
}

/** Writes the .ics into [uri] (e.g. from a CreateDocument picker). */
internal suspend fun writeAiringIcs(
    context: Context,
    uri: Uri,
    candidates: List<CalendarEventCandidate>,
    includeReminder: Boolean,
    labels: IcsLabels
): Result<Int> = withContext(Dispatchers.IO) {
    runCatching {
        val bytes = buildAiringIcs(
            candidates, System.currentTimeMillis(), includeReminder, labels
        ).toByteArray(Charsets.UTF_8)
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(bytes)
        } ?: error(context.getString(R.string.error_open_output))
        candidates.size
    }.onFailure { if (it is CancellationException) throw it }
}

/** Renders the .ics into the cache and opens the share sheet. */
internal suspend fun shareAiringIcs(
    context: Context,
    candidates: List<CalendarEventCandidate>,
    includeReminder: Boolean,
    labels: IcsLabels
): Result<Unit> = runCatching {
    val file = withContext(Dispatchers.IO) {
        val target = ShareFiles.uniqueFile(
            File(context.cacheDir, "shared"), "seriee-airing-calendar", "ics"
        )
        FileOutputStream(target).use { out ->
            out.write(
                buildAiringIcs(
                    candidates, System.currentTimeMillis(), includeReminder, labels
                ).toByteArray(Charsets.UTF_8)
            )
        }
        target
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/ics"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.calendar_export_share_text))
        clipData = ClipData.newUri(context.contentResolver, file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        com.seriee.app.shareChooser(intent, context.getString(R.string.calendar_export_share))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
}.onFailure { if (it is CancellationException) throw it }

/**
 * Adds one episode/release to the user's calendar app via ACTION_INSERT.
 * The calendar app shows its own editor for confirmation; no permission
 * is needed. Returns false when no calendar app can take the intent.
 */
internal fun addEventToCalendar(
    context: Context,
    candidate: CalendarEventCandidate,
    labels: IcsLabels
): Boolean {
    if (candidate.at < System.currentTimeMillis() - 60_000L) return false
    val summary = icsSummary(candidate, labels)
    val description = String.format(
        Locale.getDefault(),
        labels.descriptionTemplate,
        labels.statusLabel(candidate.item.status)
    )
    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, summary)
        putExtra(CalendarContract.Events.DESCRIPTION, description)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, candidate.at)
        putExtra(
            CalendarContract.EXTRA_EVENT_END_TIME,
            candidate.at + icsDurationMinutes(candidate.item) * 60_000L
        )
        putExtra(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        putExtra(
            CalendarContract.Events.AVAILABILITY,
            CalendarContract.Events.AVAILABILITY_BUSY
        )
        if (candidate.allDay) putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        // 15-minute reminder, matching the .ics VALARM (hunt10 L8).
        putExtra(
            "reminders",
            arrayListOf(
                android.content.ContentValues().apply {
                    put(CalendarContract.Reminders.MINUTES, 15)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                },
            ),
        )
    }
    return try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}

/** Writes an already-rendered ICS snapshot (see CalendarExportDialog). */
internal suspend fun writeAiringIcsText(
    context: Context,
    uri: Uri,
    icsText: String,
    count: Int,
): Result<Int> = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(icsText.toByteArray(Charsets.UTF_8))
        } ?: error(context.getString(R.string.error_open_output))
        count
    }.onFailure { if (it is CancellationException) throw it }
}
