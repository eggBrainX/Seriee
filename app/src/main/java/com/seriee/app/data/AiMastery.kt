package com.seriee.app.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * AI mastery pack: the deterministic, on-device half of the assistant.
 *
 * Everything here is pure logic over the library the user already has:
 * audit, smart import parsing, explained recommendations, watch
 * planning, theme design, statistics, data health, preference memory
 * and scheduled-task bookkeeping. Results are expressed as [AiPlan]s
 * or plain text so they flow through the same review/approve/undo
 * path as model-proposed plans — nothing here mutates anything, and
 * nothing here needs the network. The model is only asked to enrich
 * (translate, recap, identify media) when the user taps those tools.
 */

/**
 * How much the assistant may do. Enforced again at apply time.
 * ReadOnly: answers/lists only, no plan is approvable. SuggestOnly:
 * plans are shown as suggestions but cannot be applied.
 * EditWithApproval: plans apply after explicit approval. An unknown
 * stored value fails closed to ReadOnly (hunt9 M2).
 */
enum class AiSafetyMode {
    ReadOnly,
    SuggestOnly,
    EditWithApproval;

    companion object {
        fun fromName(name: String?): AiSafetyMode =
            entries.firstOrNull { it.name == name } ?: ReadOnly
    }
}

/** Where the user was when they opened the assistant. */
data class AiScreenContext(
    val tab: String = "",
    val detailTitle: String = "",
    val detailId: String = ""
) {
    fun promptLine(): String = buildString {
        if (tab.isNotBlank()) append("The user opened the assistant from the $tab tab. ")
        if (detailTitle.isNotBlank()) {
            val safeTitle = detailTitle.replace(Regex("[\\r\\n\"]+"), " ").take(120)
            append("They were looking at \"$safeTitle\"")
            if (detailId.isNotBlank()) {
                append(" (id ${detailId.replace(Regex("[^A-Za-z0-9_\\-]"), "").take(80)})")
            }
            append(", so \"this\"/\"it\" likely means that title. ")
        }
    }.trim()
}

/** One remembered preference. User-visible and deletable in the UI. */
data class AiMemoryEntry(val id: String, val text: String, val atMillis: Long)

/**
 * A recurring assistant check. Runs in the background via an alarm
 * (see AiScheduledAlarm), stores its report in [lastResult] and
 * notifies; actions it proposes still need approval. [lastRunMillis]
 * only advances after a successful run, so a failure does not
 * consume the schedule (hunt9 M4).
 */
data class AiScheduledTask(
    val id: String,
    val text: String,
    val intervalDays: Int,
    val lastRunMillis: Long = 0L,
    val enabled: Boolean = true,
    val lastResult: String = "",
    val createdAtMillis: Long = 0L
) {
    fun isDue(nowMillis: Long): Boolean =
        enabled && nowMillis - lastRunMillis >= intervalDays.coerceAtLeast(1) * DAY_MS

    /** Next alarm time; a never-run task is due one interval after creation. */
    fun nextRunMillis(nowMillis: Long): Long {
        val base = maxOf(lastRunMillis, createdAtMillis)
        val due = base + intervalDays.coerceAtLeast(1) * DAY_MS
        return if (due <= nowMillis) nowMillis + RETRY_DELAY_MS else due
    }

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val RETRY_DELAY_MS = 60L * 60 * 1000
    }
}

/** Media the user attached to one chat turn. Never persisted. */
data class AiAttachment(
    val mimeType: String,
    val base64: String,
    val displayName: String = "",
    val byteCount: Int = 0
) {
    val kind: Kind
        get() = when {
            mimeType.startsWith("image/") -> Kind.Image
            mimeType.startsWith("video/") -> Kind.Video
            mimeType.startsWith("audio/") -> Kind.Audio
            else -> Kind.Other
        }

    enum class Kind { Image, Video, Audio, Other }

    companion object {
        /** Inline payloads stay small; bigger media is refused in the UI. */
        const val MAX_BYTES = 8 * 1024 * 1024
    }
}

/**
 * Reads at most [maxBytes] from [input], aborting as soon as the cap
 * is exceeded instead of materialising the whole file first
 * (hunt9 H5). Returns null when the stream is larger than the cap.
 */
fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
    val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buffer = ByteArray(64 * 1024)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/**
 * Honest per-provider media support for the chat endpoints Seriee
 * uses. Gemini accepts image/video/audio inline; Claude and
 * OpenAI-compatible chat accept images; OpenRouter/custom depend on
 * the chosen model, so images are attempted and video/audio refused
 * with a clear message instead of a provider error.
 */
fun aiProviderSupports(provider: AiProvider, kind: AiAttachment.Kind): Boolean =
    when (provider) {
        AiProvider.Gemini -> kind != AiAttachment.Kind.Other
        AiProvider.Claude, AiProvider.OpenAi,
        AiProvider.OpenRouter, AiProvider.Custom -> kind == AiAttachment.Kind.Image
    }

/**
 * MIME allowlist + per-provider inline size cap, checked before any
 * bytes are sent (hunt9 M8): an SVG/HEIC or an image over Claude's
 * 5 MB inline limit fails here with a clear message, not as a
 * provider error after upload.
 */
fun aiMimeAllowed(provider: AiProvider, attachment: AiAttachment): Boolean {
    val mime = attachment.mimeType.lowercase().substringBefore(';').trim()
    val sizeCap = when (provider) {
        AiProvider.Claude -> 5 * 1024 * 1024
        else -> AiAttachment.MAX_BYTES
    }
    if (attachment.byteCount > sizeCap) return false
    return when (attachment.kind) {
        AiAttachment.Kind.Image -> mime in setOf(
            "image/jpeg", "image/png", "image/webp", "image/gif",
            "image/heic", "image/heif"
        ) && (provider == AiProvider.Gemini || mime != "image/heic" &&
            mime != "image/heif")
        AiAttachment.Kind.Video -> mime in setOf(
            "video/mp4", "video/webm", "video/quicktime", "video/3gpp"
        )
        AiAttachment.Kind.Audio -> mime in setOf(
            "audio/mpeg", "audio/mp3", "audio/wav", "audio/x-wav",
            "audio/ogg", "audio/aac", "audio/flac", "audio/mp4"
        )
        AiAttachment.Kind.Other -> false
    }
}

// ---------------------------------------------------------------- audit

data class AiAuditFinding(val kind: String, val title: String, val detail: String)

/**
 * Season identity for duplicate detection, mirroring LibraryHealth
 * (hunt7 B15): per-season entries sharing a base title (or copies
 * distinguished only by linked season) are NOT duplicates, and the
 * audit must never propose deleting one. Single-season entries
 * canonicalise their linked season (hunt8 C8) exactly as health does.
 */
internal fun auditSeasonIdentity(item: MediaItem): String =
    if (item.type == MediaType.Movie) {
        "movie"
    } else {
        val seasons = item.effectiveSeasons.map { it.number }.distinct().sorted()
        val linked = item.linkedSeason ?: seasons.singleOrNull()
        "s${seasons.joinToString(",")}|linked=${linked ?: "-"}"
    }

/**
 * Duplicate key, or null when the title normalises to nothing
 * (punctuation/emoji only) — such titles are never grouped, and
 * non-Latin titles keep their letters (hunt9 H4).
 */
private fun duplicateKey(item: MediaItem): String? {
    val normalized = aiNormalizeTitle(item.title)
    if (normalized.isEmpty()) return null
    return normalized + "|" + auditSeasonIdentity(item)
}

/**
 * Library audit (feature 3): duplicates, missing poster/description/
 * tags, and season/progress inconsistencies. Merging a duplicate
 * first folds the copy's rating/tags/lists/description/poster/
 * pinned/reminder into the keeper, then deletes the copy (still
 * gated by the delete scope and shown field-by-field in the preview).
 * Fixes are prioritised over suggestions when the plan cap bites,
 * and any truncation is reported (hunt9 M14).
 */
fun auditLibrary(items: List<MediaItem>): Pair<List<AiAuditFinding>, AiPlan> {
    val findings = mutableListOf<AiAuditFinding>()
    val fixActions = mutableListOf<AiAction>()
    val suggestActions = mutableListOf<AiAction>()

    val byTitle = items.mapNotNull { item ->
        duplicateKey(item)?.let { it to item }
    }.groupBy({ it.first }, { it.second })
    for ((_, group) in byTitle) {
        if (group.size < 2) continue
        val keeper = group.maxWith(
            compareBy<MediaItem> { it.watchedEpisodes }
                .thenBy { it.rating }
                .thenBy { it.updatedAt }
        )
        findings += AiAuditFinding(
            "duplicate", keeper.title,
            "${group.size} copies; keep the one at ep " +
                "${keeper.watchedEpisodes}/${keeper.totalEpisodes} and " +
                "merge the others' rating/tags/lists into it"
        )
        var mergedRating = keeper.rating
        var mergedTags = keeper.tags
        var mergedLists = keeper.lists
        var mergedDescription = keeper.description
        var mergedPoster = keeper.poster
        var mergedPinned = keeper.pinned
        var mergedReminder = keeper.reminderEnabled
        for (copy in group.filter { it.id != keeper.id }) {
            mergedRating = maxOf(mergedRating, copy.rating)
            mergedTags = (mergedTags + copy.tags).distinctBy { it.lowercase() }
            mergedLists = (mergedLists + copy.lists).distinctBy { it.lowercase() }
            if (mergedDescription.isBlank()) mergedDescription = copy.description
            if (mergedPoster.isBlank()) mergedPoster = copy.poster
            mergedPinned = mergedPinned || copy.pinned
            mergedReminder = mergedReminder || copy.reminderEnabled
        }
        val mergeEdit = AiAction.Edit(
            id = keeper.id,
            rating = mergedRating.takeIf { it != keeper.rating },
            tags = mergedTags.takeIf { it != keeper.tags },
            description = mergedDescription.takeIf { it != keeper.description },
            reminderEnabled = mergedReminder.takeIf { it != keeper.reminderEnabled },
            pinned = mergedPinned.takeIf { it != keeper.pinned },
            poster = mergedPoster.takeIf { it != keeper.poster },
            lists = mergedLists.takeIf { it != keeper.lists }
        )
        if (mergeEdit.rating != null || mergeEdit.tags != null ||
            mergeEdit.description != null || mergeEdit.reminderEnabled != null ||
            mergeEdit.pinned != null || mergeEdit.poster != null ||
            mergeEdit.lists != null
        ) {
            fixActions += mergeEdit
        }
        group.filter { it.id != keeper.id }
            .forEach { fixActions += AiAction.Delete(it.id) }
    }

    for (item in items) {
        if (item.poster.isBlank()) {
            findings += AiAuditFinding("poster", item.title, "No poster")
            suggestActions += AiAction.Suggest(
                "Fetch a poster for \"${item.title}\""
            )
        }
        if (item.description.isBlank()) {
            findings += AiAuditFinding("description", item.title, "No description")
        }
        if (item.tags.isEmpty()) {
            findings += AiAuditFinding("tags", item.title, "No genre/tags")
        }
        val seasons = item.effectiveSeasons
        if (seasons.map { it.number }.distinct().size != seasons.size) {
            findings += AiAuditFinding(
                "season", item.title, "Duplicate season numbers"
            )
        }
        val overflow = seasons.sumOf { season ->
            if (season.totalEp > 0) {
                maxOf(0, season.currentEp - season.totalEp)
            } else {
                0
            }
        }
        if (overflow > 0) {
            for (season in seasons) {
                if (season.currentEp > season.totalEp && season.totalEp > 0) {
                    findings += AiAuditFinding(
                        "season", item.title,
                        "Season ${season.number}: watched " +
                            "${season.currentEp} of ${season.totalEp}"
                    )
                }
            }
            // Clamp the overflowing season(s), not the flat total:
            // watched drops by exactly the overflow (hunt9 M14).
            fixActions += AiAction.Edit(
                id = item.id,
                currentEp = (item.watchedEpisodes - overflow).coerceAtLeast(0)
            )
        }
        if (item.status == WatchStatus.Completed &&
            item.watchedEpisodes < item.totalEpisodes
        ) {
            findings += AiAuditFinding(
                "progress", item.title,
                "Marked Completed at ${item.watchedEpisodes}/${item.totalEpisodes}"
            )
            fixActions += AiAction.Edit(id = item.id, status = WatchStatus.Watching)
        }
        if (item.status == WatchStatus.Watching && item.totalEpisodes > 0 &&
            item.watchedEpisodes >= item.totalEpisodes
        ) {
            findings += AiAuditFinding(
                "progress", item.title, "Finished but still Watching"
            )
            fixActions += AiAction.Edit(id = item.id, status = WatchStatus.Completed)
        }
    }

    val allActions = (fixActions + suggestActions).distinct()
    val actions = allActions.take(AiPlan.MAX_ACTIONS)
    val truncated = allActions.size - actions.size
    val message = if (findings.isEmpty()) {
        "Library audit: no problems found in ${items.size} titles."
    } else {
        "Library audit: ${findings.size} finding(s) in ${items.size} titles — " +
            findings.groupingBy { it.kind }.eachCount()
                .entries.joinToString(", ") { "${it.key} ×${it.value}" } +
            ". Review the fix plan before approving." +
            if (truncated > 0) {
                " $truncated more fix(es) did not fit this plan; " +
                    "run the audit again after approving."
            } else ""
    }
    return findings to AiPlan(message = message, actions = actions)
}

// ----------------------------------------------------------- smart import

/** Splits one CSV line honouring double-quoted fields (hunt9 M14). */
internal fun splitCsvLine(line: String): List<String> {
    val cols = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
        val c = line[i]
        when {
            inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                current.append('"')
                i++
            }
            c == '"' -> inQuotes = !inQuotes
            c == ',' && !inQuotes -> {
                cols += current.toString().trim()
                current.clear()
            }
            else -> current.append(c)
        }
        i++
    }
    cols += current.toString().trim()
    return cols
}

/**
 * Smart import (feature 4): turns pasted CSV or messy text into an
 * add-plan. Quoted CSV fields survive commas in titles; a header row
 * names the columns; without a header a single number is episodes, a
 * year (1900–2100) is a year, and rating is only read when a second
 * number or a status makes it unambiguous. Truncation at the plan
 * cap is reported. Duplicates against the library are left in the
 * plan; apply-time duplicate skipping reports them.
 */
fun smartImportPlan(raw: String): AiPlan {
    val adds = mutableListOf<AiAction.Add>()
    val seen = mutableSetOf<String>()
    var recognised = 0
    var header: List<String>? = null
    for (line in raw.lineSequence().take(2_000)) {
        var text = line.trim()
        if (text.isEmpty()) continue
        text = text.replace(Regex("^[-*•]\\s*"), "")
            .replace(Regex("^\\d+[.)]\\s*"), "")
            .trim()
        if (text.isEmpty()) continue

        var status = WatchStatus.PlanToWatch
        var rating = 0
        var totalEp = 1
        var title = text
        if (text.contains(',')) {
            val cols = splitCsvLine(text)
            val lowered = cols.map { it.lowercase().trim() }
            if (header == null && lowered.firstOrNull() == "title") {
                header = lowered
                continue
            }
            title = cols.firstOrNull().orEmpty()
            val numbers = mutableListOf<Int>()
            cols.drop(1).forEachIndexed { index, col ->
                val columnName = header?.getOrNull(index + 1)
                val parsedStatus = WatchStatus.entries.firstOrNull {
                    it.name.equals(col.replace(" ", ""), ignoreCase = true)
                }
                val number = col.toIntOrNull()
                when {
                    columnName == "status" && parsedStatus != null ->
                        status = parsedStatus
                    columnName == "rating" && number != null ->
                        rating = number.coerceIn(0, 5)
                    (columnName == "episodes" || columnName == "episode" ||
                        columnName == "totalep" || columnName == "total") &&
                        number != null -> totalEp = number.coerceIn(1, 10_000)
                    columnName == "year" -> Unit
                    columnName != null -> Unit // named genre/other column
                    parsedStatus != null -> status = parsedStatus
                    number != null -> numbers += number
                    else -> Unit
                }
            }
            if (header == null && numbers.isNotEmpty()) {
                val years = numbers.filter { it in 1900..2100 }
                val rest = numbers - years.toSet()
                when {
                    rest.size >= 2 -> {
                        if (rest[0] in 1..5) rating = rest[0]
                        totalEp = rest[1].coerceIn(1, 10_000)
                    }
                    rest.size == 1 -> totalEp = rest[0].coerceIn(1, 10_000)
                }
            }
        }
        Regex("""^(.*?)\s*\(\d{4}\)\s*$""").matchEntire(title)?.let {
            title = it.groupValues[1].trim()
        }
        Regex("""^(.*?)[\s\-–]+ep\.?\s*(\d+)\s*$""", RegexOption.IGNORE_CASE)
            .matchEntire(title)?.let {
                title = it.groupValues[1].trim()
                totalEp = it.groupValues[2].toIntOrNull()
                    ?.coerceIn(1, 10_000) ?: totalEp
            }
        title = title.trim().trim('"')
        if (title.length < 2 || title.length > 200) continue
        val key = aiNormalizeTitle(title)
        if (key.isEmpty() || !seen.add(key)) continue
        recognised++
        if (adds.size < AiPlan.MAX_ACTIONS) {
            adds += AiAction.Add(
                title = title, status = status, rating = rating, totalEp = totalEp
            )
        }
    }
    val truncated = recognised - adds.size
    return AiPlan(
        message = if (adds.isEmpty()) {
            "Smart import: no titles recognised in that text."
        } else {
            "Smart import: ${adds.size} title(s) recognised. Review before adding." +
                if (truncated > 0) {
                    " $truncated more title(s) did not fit this plan; " +
                        "import the rest in a second batch."
                } else ""
        },
        actions = adds
    )
}

// ------------------------------------------------------- recommendations

/**
 * Explained recommendations (feature 5): Plan-to-watch titles scored
 * by tag overlap with the user's 4–5★ titles, each suggestion naming
 * the title it resembles. A candidate never recommends itself and
 * duplicate/case-variant tags count once (hunt9 M14).
 */
fun explainedRecommendations(items: List<MediaItem>, limit: Int = 5): AiPlan {
    val loved = items.filter { it.rating >= 4 }
    val lovedIds = loved.map { it.id }.toSet()
    val candidates = items.filter {
        (it.status == WatchStatus.PlanToWatch ||
            it.status == WatchStatus.ComingSoon) && it.id !in lovedIds
    }
    if (loved.isEmpty() || candidates.isEmpty()) {
        return AiPlan(
            message = "Rate a few titles 4–5★ and keep some Plan-to-watch " +
                "titles, then I can explain recommendations from your taste."
        )
    }
    fun tagSet(item: MediaItem): Set<String> =
        item.tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    val lovedTags = loved.map { it to tagSet(it) }
    val scored = candidates.map { candidate ->
        val candidateTags = tagSet(candidate)
        val best = lovedTags.maxByOrNull { (fav, favTags) ->
            candidateTags.intersect(favTags).size * 10 +
                if (fav.type == candidate.type) 1 else 0
        }
        val overlap = best?.second?.intersect(candidateTags).orEmpty()
            .map { tag ->
                candidate.tags.firstOrNull {
                    it.trim().equals(tag, ignoreCase = true)
                } ?: tag
            }
        Triple(candidate, best?.first, overlap)
    }.filter { it.third.isNotEmpty() }
        .sortedByDescending { it.third.size }
        .take(limit)
    if (scored.isEmpty()) {
        return AiPlan(
            message = "No Plan-to-watch title shares genres with your " +
                "4–5★ titles yet — add tags or more candidates."
        )
    }
    return AiPlan(
        message = "Recommendations from your own ratings:",
        actions = scored.map { (candidate, best, overlap) ->
            AiAction.Suggest(
                "\"${candidate.title}\" — shares ${overlap.joinToString(", ")} " +
                    "with \"${best?.title}\" (your ${best?.rating}★)"
            )
        }
    )
}

// ------------------------------------------------------------ watch plan

/**
 * Watch planner (feature 6): spreads the remaining episodes of
 * Watching titles over the next [days] days at [episodesPerDay],
 * soonest-finishing first. Reminder edits are proposed only for
 * titles actually scheduled inside the horizon and always fit in
 * the plan; episode numbers are per-season (hunt9 M14).
 */
fun watchPlannerPlan(
    items: List<MediaItem>,
    episodesPerDay: Int = 2,
    days: Int = 7
): AiPlan {
    if (days <= 0) {
        return AiPlan(message = "Give the planner at least 1 day to spread episodes over.")
    }
    val watching = items.filter {
        it.status == WatchStatus.Watching && it.watchedEpisodes < it.totalEpisodes
    }.sortedBy { it.totalEpisodes - it.watchedEpisodes }
    if (watching.isEmpty()) {
        return AiPlan(message = "Nothing in Watching with episodes left to plan.")
    }
    val perDay = episodesPerDay.coerceIn(1, 24)
    val lines = mutableListOf<String>()
    val scheduled = mutableListOf<MediaItem>()
    var day = 1
    var budget = perDay
    for (item in watching) {
        if (day > days) break
        // Next unwatched episode, in its own season's numbering.
        val season = item.effectiveSeasons.firstOrNull {
            it.currentEp < it.totalEp.coerceAtLeast(1)
        }
        var remaining = item.totalEpisodes - item.watchedEpisodes
        var nextEp = (season?.currentEp ?: item.watchedEpisodes) + 1
        val seasonLabel = season?.let { "S${it.number} " } ?: ""
        var placed = false
        while (remaining > 0 && day <= days) {
            val take = minOf(budget, remaining)
            lines += "Day $day: \"${item.title}\" $seasonLabel" +
                "ep $nextEp" + if (take > 1) "–${nextEp + take - 1}" else ""
            placed = true
            nextEp += take
            remaining -= take
            budget -= take
            if (budget == 0) {
                day++
                budget = perDay
            }
        }
        if (placed) scheduled += item
    }
    val reminderEdits = scheduled.filter { !it.reminderEnabled }.take(5)
        .map { AiAction.Edit(id = it.id, reminderEnabled = true) }
    val suggestBudget = (AiPlan.MAX_ACTIONS - reminderEdits.size).coerceAtLeast(0)
    val shownLines = lines.take(suggestBudget)
    val actions = shownLines.map { AiAction.Suggest(it) } + reminderEdits
    return AiPlan(
        message = "Watch plan: $perDay episode(s)/day over $days day(s), " +
            "${scheduled.size} title(s) scheduled." +
            if (reminderEdits.isNotEmpty()) {
                " Approving also enables reminders for " +
                    "${reminderEdits.size} scheduled title(s)."
            } else "" +
            if (lines.size > shownLines.size) {
                " ${lines.size - shownLines.size} later day(s) omitted from this plan."
            } else "",
        actions = actions
    )
}

// ---------------------------------------------------------- theme design

private val THEME_COLORS = mapOf(
    "pink" to 0xFFF0559BL, "magenta" to 0xFFF0559BL, "red" to 0xFFE5484DL,
    "orange" to 0xFFF76B15L, "yellow" to 0xFFFFD60AL, "green" to 0xFF46A758L,
    "teal" to 0xFF12A594L, "cyan" to 0xFF00B8D9L, "blue" to 0xFF3B82F6L,
    "purple" to 0xFF8E4EC6L, "violet" to 0xFF8E4EC6L, "brown" to 0xFF8D6E63L
)

/** Whole-word match, so "highlight" is not Light (hunt9 M13/L4). */
internal fun hasWord(text: String, vararg words: String): Boolean =
    words.any { word ->
        Regex("(?<![a-z])" + Regex.escape(word) + "(?![a-z])")
            .containsMatchIn(text)
    }

/**
 * Theme designer (feature 7): maps a plain-words request ("cyber
 * pink", "neo yellow", "glass blue gradient") to a real Seriee theme
 * code, built on top of the user's current preset so accessibility
 * settings and custom extras survive (hunt9 M13). Colours are read
 * in the order spoken; an unrecognised request proposes nothing
 * instead of a default pink theme.
 */
fun designThemePlan(request: String, current: ThemePreset? = null): AiPlan {
    val text = request.lowercase()
    val style = when {
        hasWord(text, "cyber", "neon") -> AppThemeStyle.Cyber
        hasWord(text, "neo", "brutal", "brutalism") -> AppThemeStyle.NeoBrutalism
        hasWord(text, "metro") -> AppThemeStyle.Metro
        hasWord(text, "liquid") -> AppThemeStyle.Liquid
        hasWord(text, "frost", "glass") -> AppThemeStyle.Frost
        hasWord(text, "amoled", "black") -> AppThemeStyle.Amoled
        hasWord(text, "material") -> AppThemeStyle.MaterialYou
        hasWord(text, "classic") -> AppThemeStyle.Classic
        else -> null
    }
    val colorsInOrder = THEME_COLORS.keys
        .mapNotNull { name ->
            val match = Regex("(?<![a-z])" + name + "(?![a-z])").find(text)
            match?.let { it.range.first to THEME_COLORS.getValue(name) }
        }
        .sortedBy { it.first }
        .map { it.second }
        .distinct()
    if (style == null && colorsInOrder.isEmpty()) {
        return AiPlan(
            message = "I could not recognise a style or colour in that. " +
                "Try e.g. \"cyber pink\", \"glass blue gradient\" or " +
                "\"amoled green\". Nothing was changed."
        )
    }
    val base = current ?: ThemePreset()
    val accent = colorsInOrder.firstOrNull() ?: base.accent
    val effectiveStyle = style ?: base.style
    // Background is a deepened accent, not the accent itself, so
    // accent-on-background stays readable (hunt9 M13).
    fun deepen(argb: Long): Long {
        fun scale(shift: Int): Long =
            (((argb shr shift) and 0xFFL) * 0.35).toLong() shl shift
        return 0xFF000000L or scale(16) or scale(8) or scale(0)
    }
    val preset = base.copy(
        mode = when {
            hasWord(text, "light") -> AppThemeMode.Light
            hasWord(text, "dark") || effectiveStyle == AppThemeStyle.Cyber ||
                effectiveStyle == AppThemeStyle.Amoled -> AppThemeMode.Dark
            else -> base.mode
        },
        style = effectiveStyle,
        accent = accent,
        backgroundStart = deepen(accent),
        backgroundEnd = colorsInOrder.getOrNull(1)?.let { deepen(it) }
            ?: base.backgroundEnd,
        gradient = hasWord(text, "gradient") || base.gradient,
        glass = effectiveStyle == AppThemeStyle.Frost ||
            effectiveStyle == AppThemeStyle.Liquid || base.glass,
        cyberAccent = when {
            hasWord(text, "magenta", "pink") -> "Magenta"
            hasWord(text, "green", "matrix") -> "Matrix"
            else -> base.cyberAccent
        },
        neoTone = when {
            hasWord(text, "pink") -> "Pink"
            hasWord(text, "blue") -> "Blue"
            hasWord(text, "green", "mint") -> "Mint"
            hasWord(text, "yellow") -> "Yellow"
            else -> base.neoTone
        },
        metroAccent = when {
            hasWord(text, "crimson", "red") -> "Crimson"
            hasWord(text, "orange") -> "Orange"
            hasWord(text, "cyan", "blue") -> "Cyan"
            else -> base.metroAccent
        }
        // highContrast / reduceTransparency / extras / scale / data
        // saver / reduce motion / poster settings ride along from
        // the current preset untouched.
    )
    val code = ThemePresetCodec.encode(preset)
    return AiPlan(
        message = "Theme preview: ${effectiveStyle.name} with accent " +
            "#${(accent and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')}. " +
            "Your accessibility and custom colour settings are kept. " +
            "Approve to apply; Undo in History restores your old theme.",
        actions = listOf(AiAction.Theme(code))
    )
}

// --------------------------------------------------------------- stats

/** Statistics & insights (feature 11), computed on-device. */
fun statsInsights(items: List<MediaItem>, nowMillis: Long = System.currentTimeMillis()): String {
    if (items.isEmpty()) return "Your library is empty — add titles first."
    val byStatus = items.groupingBy { it.status }.eachCount()
    val watched = items.sumOf { it.watchedEpisodes }
    val rated = items.filter { it.rating > 0 }
    val avgRating = if (rated.isEmpty()) 0.0
    else rated.sumOf { it.rating }.toDouble() / rated.size
    // Case-insensitive, once per title (hunt9 L5).
    val topTags = items.flatMap { item ->
        item.tags.map { it.trim() }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }.groupingBy { it.lowercase() }.eachCount().entries
        .sortedByDescending { it.value }.take(5)
    val stale = items.count {
        it.status == WatchStatus.Watching &&
            nowMillis - it.updatedAt > 21 * AiScheduledTask.DAY_MS
    }
    return buildString {
        append("${items.size} titles · $watched episodes watched\n")
        append(
            WatchStatus.entries.mapNotNull { status ->
                byStatus[status]?.let { "${status.name} $it" }
            }.joinToString(" · ")
        )
        append("\nAverage rating %.1f★ over ${rated.size} rated titles".format(avgRating))
        if (topTags.isNotEmpty()) {
            append(
                "\nTop genres: " + topTags.joinToString(", ") {
                    "${it.key} (${it.value})"
                }
            )
        }
        if (stale > 0) {
            append(
                "\n$stale Watching title(s) not edited in 3+ weeks " +
                    "(based on last edit, not last watch)"
            )
        }
    }
}

// ---------------------------------------------------------- data health

/**
 * Data health (feature 15): backup freshness and library integrity
 * warnings. [lastBackupMillis] 0 means no backup is known; auto-
 * backup being enabled without a known successful backup still
 * warns, and AI audit/memory/scheduled retention is reported
 * (hunt9 L5).
 */
fun dataHealthReport(
    items: List<MediaItem>,
    lastBackupMillis: Long,
    nowMillis: Long,
    autoBackupEnabled: Boolean,
    aiAuditCount: Int = 0,
    aiMemoryCount: Int = 0,
    aiScheduledCount: Int = 0
): String {
    val warnings = mutableListOf<String>()
    when {
        lastBackupMillis <= 0L && !autoBackupEnabled ->
            warnings += "No backup known and auto-backup is off — " +
                "export a backup from Settings → Data & Backup."
        lastBackupMillis <= 0L && autoBackupEnabled ->
            warnings += "Auto-backup is on but no successful backup is " +
                "known yet — check its folder once."
        lastBackupMillis > 0 &&
            nowMillis - lastBackupMillis > 30 * AiScheduledTask.DAY_MS ->
            warnings += "Last backup is over 30 days old."
    }
    val noPoster = items.count { it.poster.isBlank() }
    if (noPoster > 0) warnings += "$noPoster title(s) without a poster."
    val dupes = items.mapNotNull { duplicateKey(it) }
        .groupingBy { it }.eachCount().values.count { it > 1 }
    if (dupes > 0) warnings += "$dupes duplicated title(s) — run the library audit."
    val broken = items.count {
        it.effectiveSeasons.any { s -> s.currentEp > s.totalEp && s.totalEp > 0 }
    }
    if (broken > 0) warnings += "$broken title(s) with progress past their total."
    if (aiAuditCount > 0 || aiMemoryCount > 0 || aiScheduledCount > 0) {
        warnings += "AI data kept on this device only: $aiAuditCount audit " +
            "entr${if (aiAuditCount == 1) "y" else "ies"} (last 30 kept), " +
            "$aiMemoryCount remembered preference(s), " +
            "$aiScheduledCount scheduled check(s). Clear them in the assistant."
    }
    return if (warnings.isEmpty()) {
        "Data health: everything looks fine (${items.size} titles)."
    } else {
        "Data health warnings:\n" + warnings.joinToString("\n") { "• $it" }
    }
}

// ------------------------------------------------- automation from words

/**
 * Automation in plain words (feature 8): maps a sentence to the
 * existing automation rules with whole-word matching and negation
 * handling ("don't turn off favorites" enables; "offline" is not
 * "off"). Ambiguous sentences naming two rules propose nothing
 * (hunt9 L4). Unknown sentences explain what can be switched.
 */
fun automationFromWords(request: String): AiPlan {
    val text = request.lowercase()
    val matched = mutableListOf<AutomationRule>()
    if (hasWord(text, "favorite", "favorites", "favourite", "favourites") ||
        "top rated" in text
    ) {
        matched += AutomationRule.TopRatedFavorites
    }
    if (hasWord(text, "pin", "pinned") || "new episode" in text) {
        matched += AutomationRule.NewEpisodePin
    }
    if ("coming soon" in text || hasWord(text, "aired", "premiere", "premieres")) {
        matched += AutomationRule.ComingSoonAired
    }
    if (hasWord(text, "watchlist") ||
        (hasWord(text, "completed") && hasWord(text, "leave", "leaves", "remove"))
    ) {
        matched += AutomationRule.CompletedLeavesWatchlist
    }
    if (hasWord(text, "stale", "finale") || "on hold" in text) {
        matched += AutomationRule.StaleFinaleOnHold
    }
    if (matched.isEmpty()) {
        return AiPlan(
            message = "I can switch these automation rules: stale finale → " +
                "On hold, top-rated → Favorites, completed leaves Watchlist, " +
                "pin new episodes, Coming Soon aired. Say e.g. " +
                "\"pin new episodes\" or \"turn off favorites\"."
        )
    }
    if (matched.distinct().size > 1) {
        return AiPlan(
            message = "That mentions more than one rule " +
                "(${matched.distinct().joinToString(", ") { it.name }}). " +
                "Ask for one rule at a time so nothing else changes."
        )
    }
    val rule = matched.single()
    val negatedOff = Regex(
        "(don'?t|do not|never|not|no longer)\\s+" +
            "(\\w+\\s+){0,2}(turn\\s+)?(off|disable|stop)"
    ).containsMatchIn(text)
    val wantsOff = hasWord(text, "off", "disable", "disabled", "stop", "deactivate")
    val enable = negatedOff || !wantsOff
    return AiPlan(
        message = "Automation: ${if (enable) "enable" else "disable"} ${rule.name}.",
        actions = listOf(AiAction.Automation(rule.name, enable))
    )
}
