package com.seriee.app.data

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

/** How much the assistant may do. Enforced again at apply time. */
enum class AiSafetyMode {
    /** Answers and lists only; every mutating action is skipped. */
    ReadOnly,

    /** May propose plans, but applying one is blocked. */
    SuggestOnly,

    /** Plans apply after the user's explicit approval (default). */
    EditWithApproval;

    companion object {
        fun fromName(name: String?): AiSafetyMode =
            entries.firstOrNull { it.name == name } ?: EditWithApproval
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
            append("They were looking at \"$detailTitle\"")
            if (detailId.isNotBlank()) append(" (id $detailId)")
            append(", so \"this\"/\"it\" likely means that title. ")
        }
    }.trim()
}

/** One remembered preference. User-visible and deletable in the UI. */
data class AiMemoryEntry(val id: String, val text: String, val atMillis: Long)

/** A recurring assistant check. Runs report; actions still need approval. */
data class AiScheduledTask(
    val id: String,
    val text: String,
    val intervalDays: Int,
    val lastRunMillis: Long = 0L,
    val enabled: Boolean = true
) {
    fun isDue(nowMillis: Long): Boolean =
        enabled && nowMillis - lastRunMillis >= intervalDays.coerceAtLeast(1) * DAY_MS

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

/** Media the user attached to one chat turn. Never persisted. */
data class AiAttachment(
    val mimeType: String,
    val base64: String,
    val displayName: String = ""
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

// ---------------------------------------------------------------- audit

data class AiAuditFinding(val kind: String, val title: String, val detail: String)

private fun normalizeTitle(title: String): String =
    title.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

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

private fun duplicateKey(item: MediaItem): String =
    normalizeTitle(item.title) + "|" + auditSeasonIdentity(item)

/**
 * Library audit (feature 3): duplicates, missing poster/description/
 * tags, and season/progress inconsistencies. The returned plan only
 * contains fixes that are safe to express as plan actions — merging a
 * duplicate keeps the furthest progress on the keeper and deletes the
 * copy (still gated by the delete scope); missing artwork/metadata is
 * reported as suggestions because only a metadata fetch can fill it.
 */
fun auditLibrary(items: List<MediaItem>): Pair<List<AiAuditFinding>, AiPlan> {
    val findings = mutableListOf<AiAuditFinding>()
    val actions = mutableListOf<AiAction>()

    val byTitle = items.groupBy { duplicateKey(it) }
        .filterKeys { it.isNotEmpty() }
    for ((_, group) in byTitle) {
        if (group.size < 2) continue
        val keeper = group.maxWith(
            compareBy<MediaItem> { it.watchedEpisodes }.thenBy { it.rating }
        )
        findings += AiAuditFinding(
            "duplicate", keeper.title,
            "${group.size} copies; keep the one at ep ${keeper.watchedEpisodes}/${keeper.totalEpisodes}"
        )
        for (copy in group.filter { it.id != keeper.id }) {
            if (copy.rating > keeper.rating) {
                actions += AiAction.Edit(id = keeper.id, rating = copy.rating)
            }
            actions += AiAction.Delete(copy.id)
        }
    }

    for (item in items) {
        if (item.poster.isBlank()) {
            findings += AiAuditFinding("poster", item.title, "No poster")
            actions += AiAction.Suggest("Fetch a poster for \"${item.title}\"")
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
        for (season in seasons) {
            if (season.currentEp > season.totalEp && season.totalEp > 0) {
                findings += AiAuditFinding(
                    "season", item.title,
                    "Season ${season.number}: watched ${season.currentEp} of ${season.totalEp}"
                )
                actions += AiAction.Edit(
                    id = item.id, currentEp = item.totalEpisodes
                )
            }
        }
        if (item.status == WatchStatus.Completed &&
            item.watchedEpisodes < item.totalEpisodes
        ) {
            findings += AiAuditFinding(
                "progress", item.title,
                "Marked Completed at ${item.watchedEpisodes}/${item.totalEpisodes}"
            )
            actions += AiAction.Edit(id = item.id, status = WatchStatus.Watching)
        }
        if (item.status == WatchStatus.Watching && item.totalEpisodes > 0 &&
            item.watchedEpisodes >= item.totalEpisodes
        ) {
            findings += AiAuditFinding(
                "progress", item.title, "Finished but still Watching"
            )
            actions += AiAction.Edit(id = item.id, status = WatchStatus.Completed)
        }
    }

    val message = if (findings.isEmpty()) {
        "Library audit: no problems found in ${items.size} titles."
    } else {
        "Library audit: ${findings.size} finding(s) in ${items.size} titles — " +
            findings.groupingBy { it.kind }.eachCount()
                .entries.joinToString(", ") { "${it.key} ×${it.value}" } +
            ". Review the fix plan before approving."
    }
    return findings to AiPlan(
        message = message,
        actions = actions.distinct().take(AiPlan.MAX_ACTIONS)
    )
}

// ----------------------------------------------------------- smart import

/**
 * Smart import (feature 4): turns pasted CSV or messy text into an
 * add-plan. Handles `title,status,rating,episodes` CSV rows (with or
 * without a header), numbered/bulleted lists, and `Title (2024)` /
 * `Title - ep 12` suffixes. Duplicates against the library are left
 * in the plan; apply-time duplicate skipping reports them.
 */
fun smartImportPlan(raw: String): AiPlan {
    val adds = mutableListOf<AiAction.Add>()
    val seen = mutableSetOf<String>()
    for (line in raw.lines()) {
        var text = line.trim()
        if (text.isEmpty()) continue
        val lower = text.lowercase()
        if (lower.startsWith("title,") || lower == "title") continue // CSV header
        text = text.replace(Regex("^[-*•]\\s*"), "")
            .replace(Regex("^\\d+[.)]\\s*"), "")
            .trim()
        if (text.isEmpty()) continue

        var status = WatchStatus.PlanToWatch
        var rating = 0
        var totalEp = 1
        var title = text
        if (text.contains(',')) {
            val cols = text.split(',').map { it.trim().trim('"') }
            title = cols[0]
            for (col in cols.drop(1)) {
                val parsedStatus = WatchStatus.entries.firstOrNull {
                    it.name.equals(col.replace(" ", ""), ignoreCase = true)
                }
                when {
                    parsedStatus != null -> status = parsedStatus
                    col.toIntOrNull() in 1..5 -> rating = col.toInt()
                    col.toIntOrNull() != null -> totalEp = col.toInt().coerceIn(1, 10_000)
                    col.isNotEmpty() -> Unit // genre/year column: ignored
                }
            }
        }
        // "Title (2024)", "Title - ep 12", "Title ep. 12"
        Regex("""^(.*?)\s*\(\d{4}\)\s*$""").matchEntire(title)?.let {
            title = it.groupValues[1].trim()
        }
        Regex("""^(.*?)[\s\-–]+ep\.?\s*(\d+)\s*$""", RegexOption.IGNORE_CASE)
            .matchEntire(title)?.let {
                title = it.groupValues[1].trim()
                totalEp = it.groupValues[2].toIntOrNull()?.coerceIn(1, 10_000) ?: totalEp
            }
        title = title.trim().trim('"')
        if (title.length < 2 || title.length > 200) continue
        if (!seen.add(normalizeTitle(title))) continue
        adds += AiAction.Add(
            title = title, status = status, rating = rating, totalEp = totalEp
        )
        if (adds.size >= AiPlan.MAX_ACTIONS) break
    }
    return AiPlan(
        message = if (adds.isEmpty()) {
            "Smart import: no titles recognised in that text."
        } else {
            "Smart import: ${adds.size} title(s) recognised. Review before adding."
        },
        actions = adds
    )
}

// ------------------------------------------------------- recommendations

/**
 * Explained recommendations (feature 5): Plan-to-watch titles scored
 * by tag overlap with the user's 4–5★ titles, each suggestion naming
 * the title it resembles. Deterministic and offline.
 */
fun explainedRecommendations(items: List<MediaItem>, limit: Int = 5): AiPlan {
    val loved = items.filter { it.rating >= 4 }
    val candidates = items.filter {
        it.status == WatchStatus.PlanToWatch || it.status == WatchStatus.ComingSoon
    }
    if (loved.isEmpty() || candidates.isEmpty()) {
        return AiPlan(
            message = "Rate a few titles 4–5★ and keep some Plan-to-watch " +
                "titles, then I can explain recommendations from your taste."
        )
    }
    val scored = candidates.map { candidate ->
        val best = loved.maxByOrNull { fav ->
            candidate.tags.count { tag ->
                fav.tags.any { it.equals(tag, ignoreCase = true) }
            } * 10 + if (fav.type == candidate.type) 1 else 0
        }
        val overlap = best?.tags?.filter { tag ->
            candidate.tags.any { it.equals(tag, ignoreCase = true) }
        }.orEmpty()
        Triple(candidate, best, overlap)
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
 * soonest-finishing first, and proposes enabling reminders for the
 * planned titles. Calendar/reminder application stays behind plan
 * approval like everything else.
 */
fun watchPlannerPlan(
    items: List<MediaItem>,
    episodesPerDay: Int = 2,
    days: Int = 7
): AiPlan {
    val watching = items.filter {
        it.status == WatchStatus.Watching && it.watchedEpisodes < it.totalEpisodes
    }.sortedBy { it.totalEpisodes - it.watchedEpisodes }
    if (watching.isEmpty()) {
        return AiPlan(message = "Nothing in Watching with episodes left to plan.")
    }
    val perDay = episodesPerDay.coerceIn(1, 24)
    val lines = mutableListOf<String>()
    var day = 1
    var budget = perDay
    for (item in watching) {
        var remaining = item.totalEpisodes - item.watchedEpisodes
        var nextEp = item.watchedEpisodes + 1
        while (remaining > 0 && day <= days) {
            val take = minOf(budget, remaining)
            lines += "Day $day: \"${item.title}\" ep $nextEp" +
                if (take > 1) "–${nextEp + take - 1}" else ""
            nextEp += take
            remaining -= take
            budget -= take
            if (budget == 0) {
                day++
                budget = perDay
            }
        }
        if (day > days) break
    }
    val actions = mutableListOf<AiAction>()
    actions += lines.map { AiAction.Suggest(it) }
    watching.filter { !it.reminderEnabled }.take(5).forEach {
        actions += AiAction.Edit(id = it.id, reminderEnabled = true)
    }
    return AiPlan(
        message = "Watch plan: $perDay episode(s)/day over $days day(s). " +
            "Approving also enables reminders for the planned titles.",
        actions = actions.take(AiPlan.MAX_ACTIONS)
    )
}

// ---------------------------------------------------------- theme design

private val THEME_COLORS = mapOf(
    "pink" to 0xFFF0559BL, "magenta" to 0xFFF0559BL, "red" to 0xFFE5484DL,
    "orange" to 0xFFF76B15L, "yellow" to 0xFFFFD60AL, "green" to 0xFF46A758L,
    "teal" to 0xFF12A594L, "cyan" to 0xFF00B8D9L, "blue" to 0xFF3B82F6L,
    "purple" to 0xFF8E4EC6L, "violet" to 0xFF8E4EC6L, "brown" to 0xFF8D6E63L
)

/**
 * Theme designer (feature 7): maps a plain-words request ("cyber
 * pink", "neo yellow", "glass blue gradient") to a real Seriee theme
 * code. The plan preview shows the code; approving applies it through
 * the same applyThemeCode path as a pasted code, and Undo restores
 * the previous code from the audit entry.
 */
fun designThemePlan(request: String): AiPlan {
    val text = request.lowercase()
    val style = when {
        "cyber" in text || "neon" in text -> AppThemeStyle.Cyber
        "neo" in text || "brutal" in text -> AppThemeStyle.NeoBrutalism
        "metro" in text -> AppThemeStyle.Metro
        "liquid" in text -> AppThemeStyle.Liquid
        "frost" in text || "glass" in text -> AppThemeStyle.Frost
        "amoled" in text || "black" in text -> AppThemeStyle.Amoled
        "material" in text -> AppThemeStyle.MaterialYou
        else -> AppThemeStyle.Custom
    }
    val accent = THEME_COLORS.entries.firstOrNull { it.key in text }?.value
        ?: 0xFFF0559BL
    val preset = ThemePreset(
        mode = when {
            "light" in text -> AppThemeMode.Light
            "dark" in text || style == AppThemeStyle.Cyber ||
                style == AppThemeStyle.Amoled -> AppThemeMode.Dark
            else -> AppThemeMode.System
        },
        style = style,
        accent = accent,
        backgroundStart = accent,
        backgroundEnd = THEME_COLORS.entries
            .filter { it.key in text }.getOrNull(1)?.value ?: 0xFF1D4ED8L,
        gradient = "gradient" in text,
        glass = style == AppThemeStyle.Frost || style == AppThemeStyle.Liquid,
        cyberAccent = when {
            "magenta" in text || "pink" in text -> "Magenta"
            "green" in text || "matrix" in text -> "Matrix"
            else -> "Cyan"
        },
        neoTone = when {
            "pink" in text -> "Pink"
            "blue" in text -> "Blue"
            "green" in text -> "Mint"
            else -> "Yellow"
        },
        metroAccent = when {
            "crimson" in text || "red" in text -> "Crimson"
            "orange" in text -> "Orange"
            else -> "Cyan"
        }
    )
    val code = ThemePresetCodec.encode(preset)
    return AiPlan(
        message = "Theme preview: ${style.name} with accent " +
            "#${accent.toString(16).uppercase().takeLast(6)}. " +
            "Approve to apply; Undo in History restores your old theme.",
        actions = listOf(AiAction.Theme(code))
    )
}

// --------------------------------------------------------------- stats

/** Statistics & insights (feature 11), computed on-device. */
fun statsInsights(items: List<MediaItem>): String {
    if (items.isEmpty()) return "Your library is empty — add titles first."
    val byStatus = items.groupingBy { it.status }.eachCount()
    val watched = items.sumOf { it.watchedEpisodes }
    val rated = items.filter { it.rating > 0 }
    val avgRating = if (rated.isEmpty()) 0.0
    else rated.sumOf { it.rating }.toDouble() / rated.size
    val topTags = items.flatMap { it.tags }
        .groupingBy { it }.eachCount().entries
        .sortedByDescending { it.value }.take(5)
    val stale = items.count {
        it.status == WatchStatus.Watching &&
            System.currentTimeMillis() - it.updatedAt > 21 * AiScheduledTask.DAY_MS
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
        if (stale > 0) append("\n$stale Watching title(s) untouched for 3+ weeks")
    }
}

// ---------------------------------------------------------- data health

/**
 * Data health (feature 15): backup freshness and library integrity
 * warnings. [lastBackupMillis] 0 means no backup is known.
 */
fun dataHealthReport(
    items: List<MediaItem>,
    lastBackupMillis: Long,
    nowMillis: Long,
    autoBackupEnabled: Boolean
): String {
    val warnings = mutableListOf<String>()
    when {
        lastBackupMillis <= 0L && !autoBackupEnabled ->
            warnings += "No backup known and auto-backup is off — " +
                "export a backup from Settings → Data & Backup."
        lastBackupMillis > 0 &&
            nowMillis - lastBackupMillis > 30 * AiScheduledTask.DAY_MS ->
            warnings += "Last backup is over 30 days old."
    }
    val noPoster = items.count { it.poster.isBlank() }
    if (noPoster > 0) warnings += "$noPoster title(s) without a poster."
    val dupes = items.groupBy { duplicateKey(it) }
        .values.count { it.size > 1 }
    if (dupes > 0) warnings += "$dupes duplicated title(s) — run the library audit."
    val broken = items.count {
        it.effectiveSeasons.any { s -> s.currentEp > s.totalEp && s.totalEp > 0 }
    }
    if (broken > 0) warnings += "$broken title(s) with progress past their total."
    return if (warnings.isEmpty()) {
        "Data health: everything looks fine (${items.size} titles)."
    } else {
        "Data health warnings:\n" + warnings.joinToString("\n") { "• $it" }
    }
}

// ------------------------------------------------- automation from words

/**
 * Automation in plain words (feature 8): maps a sentence to the
 * existing automation rules. Unknown sentences return a suggestion
 * explaining what can be switched, never a silent no-op.
 */
fun automationFromWords(request: String): AiPlan {
    val text = request.lowercase()
    val rule = when {
        "favorite" in text || "favourite" in text || "top rated" in text ->
            AutomationRule.TopRatedFavorites
        "pin" in text || "new episode" in text -> AutomationRule.NewEpisodePin
        "coming soon" in text || "aired" in text || "premiere" in text ->
            AutomationRule.ComingSoonAired
        "watchlist" in text || "completed" in text ->
            AutomationRule.CompletedLeavesWatchlist
        "stale" in text || "on hold" in text || "finale" in text ->
            AutomationRule.StaleFinaleOnHold
        else -> null
    }
    if (rule == null) {
        return AiPlan(
            message = "I can switch these automation rules: stale finale → " +
                "On hold, top-rated → Favorites, completed leaves Watchlist, " +
                "pin new episodes, Coming Soon aired. Say e.g. " +
                "\"pin new episodes\" or \"turn off favorites\"."
        )
    }
    val enable = !("off" in text || "disable" in text || "stop" in text)
    return AiPlan(
        message = "Automation: ${if (enable) "enable" else "disable"} ${rule.name}.",
        actions = listOf(AiAction.Automation(rule.name, enable))
    )
}
