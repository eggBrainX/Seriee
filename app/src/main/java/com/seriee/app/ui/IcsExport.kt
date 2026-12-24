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
    val isRelease: Boolean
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
        CalendarEventCandidate(
            item = item,
            at = at,
            isRelease = at == exactRelease && at != item.nextAirAt
        )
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
    val safeId = item.id.map { c ->
        if (c.isLetterOrDigit() || c == '.' || c == '_' || c == '-') c else '-'
    }.joinToString("").ifBlank { "title" }
    val suffix = when {
        candidate.isRelease -> "release"
        item.nextEpisode != null ->
            "s${item.nextEpisodeSeason ?: item.season.coerceAtLeast(1)}e${item.nextEpisode}"
        else -> "next"
    }
    return "seriee-$safeId-$suffix@seriee.app"
}

/** Event length: real runtime metadata when known, else a 30-minute slot. */
internal fun icsDurationMinutes(item: MediaItem): Int =
    item.episodeDurationMin.takeIf { it in 1..600 } ?: 30

internal fun icsSummary(candidate: CalendarEventCandidate, labels: IcsLabels): String {
    val item = candidate.item
    val detail = when {
        candidate.isRelease -> labels.releaseLabel
        item.nextEpisode != null -> {
            val episode = String.format(Locale.getDefault(), labels.episodeTemplate, item.nextEpisode)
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
    for (c in value) {
        when (c) {
            '\\' -> append("\\\\")
            ';' -> append("\\;")
            ',' -> append("\\,")
            '\n' -> append("\\n")
            '\r' -> Unit // folded into the \n of CRLF pairs / dropped alone
            else -> append(c)
        }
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
        lines += "DTSTART:${icsUtc(candidate.at)}"
        lines += "DTEND:${icsUtc(candidate.at + icsDurationMinutes(item) * 60_000L)}"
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
        context.contentResolver.openOutputStream(uri)?.use { out ->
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
        type = "text/calendar"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.calendar_export_share_text))
        clipData = ClipData.newUri(context.contentResolver, file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.calendar_export_share))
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
    }
    return try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
