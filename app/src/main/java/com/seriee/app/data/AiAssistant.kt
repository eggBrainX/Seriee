package com.seriee.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * In-app AI assistant (issue #611): pure plan logic.
 *
 * The model never touches the library directly. It replies with a
 * structured plan (JSON), the user reviews and approves it, and only
 * then [applyAiPlan] mutates a copy of the items. Every applied plan
 * produces an [AiAuditEntry] holding the pre-change snapshots so the
 * whole plan can be undone from the History tab. The API key itself
 * lives in SecretStore (see SerieeRepository) and is never part of a
 * prompt, a plan, an audit entry, a backup or a log line.
 */

enum class AiProvider(
    val label: String,
    val defaultModel: String,
    val defaultEndpoint: String,
    val suggestedModels: List<String> = emptyList()
) {
    Gemini(
        "Gemini",
        "gemini-helium",
        "https://generativelanguage.googleapis.com/v1beta",
        listOf(
            "gemini-helium",
            "gemini-4-carbon",
            "gemini-4-neon",
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite",
            "gemini-3.1-pro-preview",
            "gemini-3-flash-preview"
        )
    ),
    OpenAi("OpenAI", "gpt-4o-mini", "https://api.openai.com/v1"),
    Claude("Claude", "claude-3-5-haiku-latest", "https://api.anthropic.com/v1"),
    OpenRouter("OpenRouter", "openai/gpt-4o-mini", "https://openrouter.ai/api/v1"),
    Custom("Custom", "", "");

    companion object {
        fun fromName(name: String?): AiProvider =
            entries.firstOrNull { it.name == name } ?: Gemini
    }
}

/**
 * User-controlled assistant settings. [shareLibrary] decides whether a
 * compact library snapshot is sent with each request; the allow*
 * scopes decide which action kinds a plan may contain at all — a
 * disallowed action is skipped at apply time even if the model
 * proposed it and the user approved the plan. Delete defaults off.
 */
data class AiConfig(
    val enabled: Boolean = false,
    val provider: AiProvider = AiProvider.Gemini,
    val model: String = "",
    val endpoint: String = "",
    val shareLibrary: Boolean = true,
    val allowAdd: Boolean = true,
    val allowEdit: Boolean = true,
    val allowDelete: Boolean = false,
    val privacyAck: Boolean = false,
    /** Read-only / suggest-only / edit-with-approval (feature 16). */
    val safetyMode: AiSafetyMode = AiSafetyMode.EditWithApproval,
    /** Speak assistant replies aloud (feature 12). */
    val voiceReply: Boolean = false
) {
    val effectiveModel: String get() = model.trim().ifBlank { provider.defaultModel }
    val effectiveEndpoint: String
        get() = endpoint.trim().trimEnd('/').ifBlank { provider.defaultEndpoint }
}

sealed interface AiAction {
    /** Short English description for the audit log. */
    fun describe(items: List<MediaItem>): String

    val isDestructive: Boolean get() = false

    data class Add(
        val title: String,
        val type: MediaType = MediaType.Series,
        val status: WatchStatus = WatchStatus.PlanToWatch,
        val tags: List<String> = emptyList(),
        val rating: Int = 0,
        val totalEp: Int = 1,
        val description: String = ""
    ) : AiAction {
        override fun describe(items: List<MediaItem>) = "Add \"$title\""
    }

    /** Edit and fix share one shape: only non-null fields change. */
    data class Edit(
        val id: String,
        val title: String? = null,
        val status: WatchStatus? = null,
        val rating: Int? = null,
        val tags: List<String>? = null,
        val currentEp: Int? = null,
        val totalEp: Int? = null,
        val description: String? = null,
        val reminderEnabled: Boolean? = null,
        val pinned: Boolean? = null
    ) : AiAction {
        override fun describe(items: List<MediaItem>): String {
            val name = items.firstOrNull { it.id == id }?.title ?: id
            return "Edit \"$name\""
        }
    }

    data class Delete(val id: String) : AiAction {
        override val isDestructive: Boolean get() = true
        override fun describe(items: List<MediaItem>): String {
            val name = items.firstOrNull { it.id == id }?.title ?: id
            return "Delete \"$name\""
        }
    }

    /** A suggestion only — never mutates the library. */
    data class Suggest(val text: String) : AiAction {
        override fun describe(items: List<MediaItem>) = "Suggest: $text"
    }

    /** Apply a Seriee theme code (feature 7). Undo restores the old code. */
    data class Theme(val code: String) : AiAction {
        override fun describe(items: List<MediaItem>) = "Apply theme $code"
    }

    /** Switch an existing automation rule (feature 8). */
    data class Automation(val rule: String, val enabled: Boolean) : AiAction {
        override fun describe(items: List<MediaItem>) =
            "${if (enabled) "Enable" else "Disable"} automation $rule"
    }

    /** Remember a user preference (feature 13). Visible + deletable. */
    data class Remember(val text: String) : AiAction {
        override fun describe(items: List<MediaItem>) = "Remember: $text"
    }

    /** Create a recurring assistant check (feature 14). */
    data class Schedule(val text: String, val intervalDays: Int) : AiAction {
        override fun describe(items: List<MediaItem>) =
            "Every $intervalDays day(s): $text"
    }

    /** Ask to list titles, optionally filtered by status. Read-only. */
    data class ListTitles(val status: WatchStatus? = null) : AiAction {
        override fun describe(items: List<MediaItem>) =
            if (status == null) "List all titles" else "List ${status.name} titles"
    }
}

data class AiPlan(val message: String, val actions: List<AiAction> = emptyList()) {
    val mutatingActions: List<AiAction>
        get() = actions.filter {
            it is AiAction.Add || it is AiAction.Edit || it is AiAction.Delete ||
                it is AiAction.Theme || it is AiAction.Automation ||
                it is AiAction.Remember || it is AiAction.Schedule
        }

    /** Destructive or mass plans need the extra confirmation tap. */
    val needsExtraConfirm: Boolean
        get() = actions.any { it.isDestructive } || mutatingActions.size > MASS_ACTION_THRESHOLD

    companion object {
        const val MAX_ACTIONS = 20
        const val MASS_ACTION_THRESHOLD = 5
    }
}

/** One applied plan, with everything needed to undo it. */
data class AiAuditEntry(
    val id: String,
    val atMillis: Long,
    val summary: String,
    val addedIds: List<String> = emptyList(),
    /** Pre-change snapshots of edited/deleted titles, with their index. */
    val before: List<Pair<Int, MediaItem>> = emptyList(),
    /** Theme code before a Theme action applied, for Undo. */
    val themeBefore: String = "",
    val undone: Boolean = false
)

data class AiApplyResult(
    val items: List<MediaItem>,
    val audit: AiAuditEntry,
    val applied: List<String>,
    val skipped: List<String>
)

private fun parseStatus(raw: String?): WatchStatus? =
    WatchStatus.entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }

private fun parseType(raw: String?): MediaType =
    if (raw?.trim().equals("Movie", ignoreCase = true)) MediaType.Movie else MediaType.Series

private fun JsonObject.str(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull

private fun JsonObject.bool(key: String): Boolean? =
    this[key]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()

private fun JsonObject.strList(key: String): List<String>? =
    (this[key] as? JsonArray)?.mapNotNull {
        it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
    }?.take(12)

/**
 * Parses a model reply into a plan. A reply that is not JSON (or has
 * no usable actions) becomes a plain chat message, so a chatty model
 * can never mutate anything by accident. Unknown action kinds and
 * malformed entries are dropped, counts and lengths are capped.
 */
fun parseAiPlan(reply: String): AiPlan {
    val text = reply.trim()
    val start = text.indexOf('{')
    val end = text.lastIndexOf('}')
    if (start < 0 || end <= start) return AiPlan(message = text)
    val root = runCatching {
        Json.parseToJsonElement(text.substring(start, end + 1)).jsonObject
    }.getOrNull() ?: return AiPlan(message = text)
    val message = root.str("message") ?: ""
    val rawActions = (root["actions"] as? JsonArray).orEmpty()
    val actions = rawActions.take(AiPlan.MAX_ACTIONS).mapNotNull { element ->
        val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
        when (obj.str("kind")?.lowercase()) {
            "add" -> obj.str("title")?.take(200)?.let { title ->
                AiAction.Add(
                    title = title,
                    type = parseType(obj.str("type")),
                    status = parseStatus(obj.str("status")) ?: WatchStatus.PlanToWatch,
                    tags = obj.strList("tags").orEmpty(),
                    rating = (obj.int("rating") ?: 0).coerceIn(0, 5),
                    totalEp = (obj.int("totalEp") ?: 1).coerceIn(1, 10_000),
                    description = obj.str("description")?.take(2_000).orEmpty()
                )
            }
            "edit", "fix" -> obj.str("id")?.let { id ->
                AiAction.Edit(
                    id = id,
                    title = obj.str("title")?.take(200),
                    status = parseStatus(obj.str("status")),
                    rating = obj.int("rating")?.coerceIn(0, 5),
                    tags = obj.strList("tags"),
                    currentEp = obj.int("currentEp")?.coerceIn(0, 10_000),
                    totalEp = obj.int("totalEp")?.coerceIn(1, 10_000),
                    description = obj.str("description")?.take(2_000),
                    reminderEnabled = obj.bool("reminderEnabled"),
                    pinned = obj.bool("pinned")
                )
            }
            "theme" -> obj.str("code")?.take(4096)
                ?.takeIf { ThemePresetCodec.decode(it) != null }
                ?.let { AiAction.Theme(it) }
            "automation" -> obj.str("rule")
                ?.let { AutomationRule.fromName(it) }
                ?.let { AiAction.Automation(it.name, obj.bool("enabled") ?: true) }
            "remember" -> obj.str("text")?.take(500)?.let { AiAction.Remember(it) }
            "schedule" -> obj.str("text")?.take(500)?.let {
                AiAction.Schedule(it, (obj.int("intervalDays") ?: 7).coerceIn(1, 90))
            }
            "delete" -> obj.str("id")?.let { AiAction.Delete(it) }
            "suggest" -> obj.str("text")?.take(1_000)?.let { AiAction.Suggest(it) }
            "list" -> AiAction.ListTitles(parseStatus(obj.str("status")))
            else -> null
        }
    }
    return AiPlan(message = message.ifBlank { text.take(2_000) }, actions = actions)
}

/**
 * System prompt: the plan schema, the user's scopes, and — only when
 * [AiConfig.shareLibrary] is on — a compact snapshot (id, title, type,
 * status, rating, progress, tags). Episode notes, file paths, poster
 * URLs and every secret stay on the device.
 */
fun buildAiSystemPrompt(
    config: AiConfig,
    items: List<MediaItem>,
    context: AiScreenContext = AiScreenContext(),
    memories: List<AiMemoryEntry> = emptyList()
): String {
    val scopes = buildList {
        if (config.allowAdd) add("add")
        if (config.allowEdit) add("edit/fix")
        if (config.allowDelete) add("delete")
        add("suggest")
        add("list")
        add("theme")
        add("automation")
        add("remember")
        add("schedule")
    }.joinToString(", ")
    val snapshot = if (config.shareLibrary && items.isNotEmpty()) {
        val lines = items.take(MAX_SNAPSHOT_ITEMS).joinToString("\n") { item ->
            "${item.id} | ${item.title} | ${item.type.name} | ${item.status.name} | " +
                "rating ${item.rating}/5 | ep ${item.currentEp}/${item.totalEp} | " +
                item.tags.joinToString(",")
        }
        "\n\nThe user's library (id | title | type | status | rating | progress | tags):\n$lines" +
            if (items.size > MAX_SNAPSHOT_ITEMS) "\n… and ${items.size - MAX_SNAPSHOT_ITEMS} more titles not shown." else ""
    } else {
        "\n\nThe user did not share their library snapshot, so you do not know existing title ids: only propose add/suggest/list actions."
    }
    return """
        You are the assistant inside Seriee, a watch-progress tracker app.
        You may propose these action kinds only: $scopes.
        Reply with ONE JSON object and nothing else:
        {"message":"short reply to the user","actions":[
          {"kind":"add","title":"...","type":"Series|Movie","status":"Watching|Completed|PlanToWatch|ComingSoon|OnHold|Dropped","tags":["..."],"rating":0,"totalEp":12,"description":"..."},
          {"kind":"edit","id":"existing id","title":"optional","status":"optional","rating":0,"tags":["..."],"currentEp":0,"totalEp":12,"description":"optional"},
          {"kind":"fix","id":"existing id","currentEp":0,"totalEp":12},
          {"kind":"delete","id":"existing id"},
          {"kind":"suggest","text":"..."},
          {"kind":"list","status":"optional"},
          {"kind":"theme","code":"seriee-theme:1;..."},
          {"kind":"automation","rule":"StaleFinaleOnHold|TopRatedFavorites|CompletedLeavesWatchlist|NewEpisodePin|ComingSoonAired","enabled":true},
          {"kind":"remember","text":"preference to remember"},
          {"kind":"schedule","text":"recurring check","intervalDays":7}
        ]}
        Rules: at most ${AiPlan.MAX_ACTIONS} actions; edit/fix/delete must use ids from the library snapshot; never invent ids; for pure questions or recommendations use message plus suggest/list actions only; the user reviews and approves the plan before anything is applied, so explain changes in message.
    """.trimIndent() +
        (context.promptLine().takeIf { it.isNotBlank() }?.let { "\n\n$it" } ?: "") +
        (if (memories.isEmpty()) "" else
            "\n\nRemembered user preferences:\n" +
                memories.take(30).joinToString("\n") { "- ${it.text}" }) +
        "\n\nYou can also: identify attached media and propose its full " +
        "detail info as an add action; audit the library; import messy " +
        "lists; explain recommendations from ratings; plan watching; " +
        "design themes; recap without spoilers beyond the user's " +
        "progress; translate titles/synopses; report statistics and " +
        "data health. Safety mode: ${config.safetyMode.name}." + snapshot
}

private const val MAX_SNAPSHOT_ITEMS = 300

/**
 * Applies an approved plan to a copy of [items], enforcing the user's
 * scopes again at apply time. Duplicate adds, unknown ids and
 * disallowed kinds are skipped with a reason instead of failing the
 * whole plan.
 */
fun applyAiPlan(
    items: List<MediaItem>,
    plan: AiPlan,
    config: AiConfig,
    nowMillis: Long,
    newId: () -> String
): AiApplyResult {
    var result = items
    val addedIds = mutableListOf<String>()
    val before = mutableListOf<Pair<Int, MediaItem>>()
    val applied = mutableListOf<String>()
    val skipped = mutableListOf<String>()

    fun snapshotBefore(item: MediaItem) {
        if (before.none { it.second.id == item.id }) {
            before += items.indexOfFirst { it.id == item.id }.coerceAtLeast(0) to item
        }
    }

    val readOnly = config.safetyMode != AiSafetyMode.EditWithApproval
    for (action in plan.actions) {
        when (action) {
            is AiAction.Add -> when {
                readOnly -> skipped += "Add \"${action.title}\" (safety mode ${config.safetyMode.name})"
                !config.allowAdd -> skipped += "Add \"${action.title}\" (add is off)"
                result.any { it.title.equals(action.title, ignoreCase = true) } ->
                    skipped += "Add \"${action.title}\" (already in library)"
                else -> {
                    val item = MediaItem(
                        id = newId(),
                        title = action.title,
                        type = action.type,
                        status = action.status,
                        poster = "",
                        currentEp = 0,
                        totalEp = action.totalEp,
                        tags = action.tags,
                        rating = action.rating,
                        updatedAt = nowMillis,
                        description = action.description,
                        seasons = listOf(
                            Season(number = 1, currentEp = 0, totalEp = action.totalEp)
                        )
                    )
                    result = listOf(item) + result
                    addedIds += item.id
                    applied += action.describe(items)
                }
            }
            is AiAction.Edit -> {
                val current = result.firstOrNull { it.id == action.id }
                when {
                    readOnly ->
                        skipped += "${action.describe(items)} (safety mode ${config.safetyMode.name})"
                    !config.allowEdit ->
                        skipped += "${action.describe(items)} (edit is off)"
                    current == null ->
                        skipped += "Edit ${action.id} (title not found)"
                    else -> {
                        snapshotBefore(items.first { it.id == action.id })
                        val total = action.totalEp ?: current.totalEp
                        val watched = (action.currentEp ?: current.currentEp)
                            .coerceIn(0, total.coerceAtLeast(1))
                        val baseSeasons = current.effectiveSeasons
                        val seasons = if (baseSeasons.size <= 1) {
                            baseSeasons.mapIndexed { index, season ->
                                if (index == 0) {
                                    season.copy(
                                        currentEp = watched.coerceAtMost(season.totalEp.coerceAtLeast(1)),
                                        totalEp = action.totalEp ?: season.totalEp
                                    )
                                } else season
                            }
                        } else {
                            // Multi-season: the plan schema speaks flat
                            // aggregates, but watched/total are derived
                            // as season sums - writing both onto season 1
                            // would corrupt them. Distribute watched in
                            // order and put the total delta on the last
                            // season; untouched dimensions keep theirs.
                            var remainingWatched = watched
                            val totalDelta = if (action.totalEp != null) {
                                total - baseSeasons.sumOf { it.totalEp.coerceAtLeast(1) }
                            } else {
                                0
                            }
                            baseSeasons.mapIndexed { index, season ->
                                val newTotal = if (index == baseSeasons.lastIndex) {
                                    (season.totalEp + totalDelta).coerceAtLeast(0)
                                } else {
                                    season.totalEp
                                }
                                val seasonWatched = if (action.currentEp != null) {
                                    val w = remainingWatched
                                        .coerceAtMost(newTotal.coerceAtLeast(1))
                                    remainingWatched -= w
                                    w
                                } else {
                                    season.currentEp
                                        .coerceIn(0, newTotal.coerceAtLeast(1))
                                }
                                season.copy(currentEp = seasonWatched, totalEp = newTotal)
                            }
                        }
                        val edited = current.copy(
                            title = action.title ?: current.title,
                            status = action.status ?: current.status,
                            rating = action.rating ?: current.rating,
                            tags = action.tags ?: current.tags,
                            currentEp = watched,
                            totalEp = total,
                            description = action.description ?: current.description,
                            reminderEnabled = action.reminderEnabled
                                ?: current.reminderEnabled,
                            pinned = action.pinned ?: current.pinned,
                            seasons = seasons,
                            updatedAt = nowMillis
                        )
                        result = result.map { if (it.id == action.id) edited else it }
                        applied += action.describe(items)
                    }
                }
            }
            is AiAction.Delete -> {
                val current = result.firstOrNull { it.id == action.id }
                when {
                    readOnly ->
                        skipped += "${action.describe(items)} (safety mode ${config.safetyMode.name})"
                    !config.allowDelete ->
                        skipped += "${action.describe(items)} (delete is off)"
                    current == null ->
                        skipped += "Delete ${action.id} (title not found)"
                    else -> {
                        snapshotBefore(items.first { it.id == action.id })
                        result = result.filterNot { it.id == action.id }
                        applied += action.describe(items)
                    }
                }
            }
            is AiAction.Theme, is AiAction.Automation,
            is AiAction.Remember, is AiAction.Schedule ->
                if (readOnly) {
                    skipped += "${action.describe(items)} (safety mode ${config.safetyMode.name})"
                } else {
                    // Applied by the caller (theme/automation/memory/
                    // schedule live outside the item list); recorded
                    // here so audit + summary cover the whole plan.
                    applied += action.describe(items)
                }
            is AiAction.Suggest, is AiAction.ListTitles -> applied += action.describe(items)
        }
    }

    val summary = applied.joinToString("; ").ifBlank { "No changes" }
    return AiApplyResult(
        items = result,
        audit = AiAuditEntry(
            id = newId(),
            atMillis = nowMillis,
            summary = summary,
            addedIds = addedIds,
            before = before
        ),
        applied = applied,
        skipped = skipped
    )
}

/**
 * Undoes one applied plan: titles it added are removed, edited and
 * deleted titles return to their pre-plan snapshot (deleted ones at
 * their original position, clamped to the current list size).
 */
fun undoAiPlan(items: List<MediaItem>, audit: AiAuditEntry): List<MediaItem> {
    var result = items.filterNot { it.id in audit.addedIds }
    for ((index, snapshot) in audit.before.sortedBy { it.first }) {
        result = if (result.any { it.id == snapshot.id }) {
            result.map { if (it.id == snapshot.id) snapshot else it }
        } else {
            result.toMutableList().apply {
                add(index.coerceIn(0, size), snapshot)
            }
        }
    }
    return result
}
