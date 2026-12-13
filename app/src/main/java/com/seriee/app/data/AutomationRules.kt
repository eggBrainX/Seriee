package com.seriee.app.data

import androidx.annotation.StringRes
import com.seriee.app.R

/**
 * Automation rules (issue #426): small, explainable housekeeping rules the
 * user can switch on or off — a master switch plus one toggle per rule,
 * both persisted. Nothing runs while the master switch is off, a disabled
 * rule never acts, and no rule deletes anything: the strongest action is a
 * status move the user can undo by hand.
 *
 * The engine is pure: [preview] computes what the enabled rules *would*
 * change without touching the library, and [apply] returns the updated
 * library plus the actions taken. The clock is injected so tests are
 * deterministic.
 */
enum class AutomationRule(
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int,
) {
    StaleFinaleOnHold(
        R.string.automation_rule_stale_title,
        R.string.automation_rule_stale_desc,
    ),
    TopRatedFavorites(
        R.string.automation_rule_favorites_title,
        R.string.automation_rule_favorites_desc,
    ),
    CompletedLeavesWatchlist(
        R.string.automation_rule_watchlist_title,
        R.string.automation_rule_watchlist_desc,
    ),
    NewEpisodePin(
        R.string.automation_rule_pin_title,
        R.string.automation_rule_pin_desc,
    ),
    ComingSoonAired(
        R.string.automation_rule_coming_soon_title,
        R.string.automation_rule_coming_soon_desc,
    );

    companion object {
        fun fromName(name: String): AutomationRule? =
            entries.firstOrNull { it.name == name }
    }
}

/** Persisted automation configuration: master switch + per-rule toggles. */
data class AutomationConfig(
    val masterEnabled: Boolean = false,
    val enabledRules: Set<AutomationRule> = emptySet(),
) {
    fun isActive(rule: AutomationRule): Boolean =
        masterEnabled && rule in enabledRules

    /** Stable storage form: comma-separated rule names. */
    fun encodeRules(): String = enabledRules.joinToString(",") { it.name }

    companion object {
        fun decodeRules(raw: String?): Set<AutomationRule> =
            raw.orEmpty().split(',')
                .mapNotNull { AutomationRule.fromName(it.trim()) }
                .toSet()
    }
}

/** One change a rule made (or would make, in a preview). */
data class AutomationAction(
    val rule: AutomationRule,
    val itemId: String,
    val itemTitle: String,
)

/** One line of the in-app run log. */
data class AutomationLogEntry(
    val atMillis: Long,
    val actionCount: Int,
    /** Rule name -> number of titles it changed. */
    val perRule: Map<AutomationRule, Int>,
) {
    /** Storage form: `atMillis|RuleName:count,RuleName:count`. */
    fun encode(): String =
        atMillis.toString() + "|" +
            perRule.entries.joinToString(",") { "${it.key.name}:${it.value}" }

    companion object {
        fun decode(raw: String): AutomationLogEntry? {
            val parts = raw.split('|', limit = 2)
            val at = parts.getOrNull(0)?.toLongOrNull() ?: return null
            val perRule = parts.getOrNull(1).orEmpty().split(',')
                .mapNotNull { chunk ->
                    val kv = chunk.split(':', limit = 2)
                    val rule = AutomationRule.fromName(kv.getOrNull(0).orEmpty())
                    val count = kv.getOrNull(1)?.toIntOrNull()
                    if (rule != null && count != null && count > 0) rule to count else null
                }
                .toMap()
            return AutomationLogEntry(at, perRule.values.sum(), perRule)
        }

        /** Newest first, capped so the log never grows unbounded. */
        fun encodeAll(entries: List<AutomationLogEntry>): String =
            entries.take(MAX_LOG_ENTRIES).joinToString("\n") { it.encode() }

        fun decodeAll(raw: String?): List<AutomationLogEntry> =
            raw.orEmpty().lines()
                .mapNotNull { decode(it.trim()) }
                .take(MAX_LOG_ENTRIES)

        const val MAX_LOG_ENTRIES = 30
    }
}

object AutomationRules {

    const val FAVORITES_LIST = "Favorites"
    const val WATCHLIST_LIST = "Watchlist"

    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val STALE_FINALE_MS = 7 * DAY_MS
    private const val NEW_EPISODE_WINDOW_MS = 2 * DAY_MS

    /**
     * What the currently enabled rules would change, without changing it.
     * Returns an empty list while the master switch is off — the preview
     * always reflects what a run right now would actually do.
     */
    fun preview(
        items: List<MediaItem>,
        config: AutomationConfig,
        nowMillis: Long,
    ): List<AutomationAction> = apply(items, config, nowMillis).second

    /**
     * Applies every active rule once. Rules see the result of earlier
     * rules, so a title is never double-counted for the same change.
     * Returns the (possibly unchanged) library and the actions taken.
     */
    fun apply(
        items: List<MediaItem>,
        config: AutomationConfig,
        nowMillis: Long,
    ): Pair<List<MediaItem>, List<AutomationAction>> {
        if (!config.masterEnabled || config.enabledRules.isEmpty()) {
            return items to emptyList()
        }
        var current = items
        val actions = mutableListOf<AutomationAction>()
        for (rule in AutomationRule.entries) {
            if (!config.isActive(rule)) continue
            current = current.map { item ->
                val updated = applyRule(rule, item, nowMillis)
                if (updated != item) {
                    actions += AutomationAction(rule, item.id, item.title)
                    updated.copy(updatedAt = nowMillis)
                } else {
                    item
                }
            }
        }
        return current to actions
    }

    private fun applyRule(
        rule: AutomationRule,
        item: MediaItem,
        nowMillis: Long,
    ): MediaItem = when (rule) {
        AutomationRule.StaleFinaleOnHold -> {
            // Watching, episodes still unwatched, the last aired episode
            // is over a week old and nothing newer is scheduled: the
            // finale (or latest drop) has been sitting unwatched.
            val lastAired = item.lastAiredAt
            // An overdue nextAirAt means an episode aired and is pending
            // refresh — that is "something scheduled (just aired)", not
            // nothing scheduled. Only a missing next airing qualifies.
            val nothingScheduled = item.nextAirAt == null
            if (item.status == WatchStatus.Watching &&
                item.watchedEpisodes < item.totalEpisodes &&
                lastAired != null &&
                nowMillis - lastAired > STALE_FINALE_MS &&
                nothingScheduled
            ) {
                item.copy(status = WatchStatus.OnHold)
            } else {
                item
            }
        }

        AutomationRule.TopRatedFavorites ->
            if (item.rating >= 5 &&
                item.lists.none { it.equals(FAVORITES_LIST, ignoreCase = true) }
            ) {
                item.copy(lists = item.lists + FAVORITES_LIST)
            } else {
                item
            }

        AutomationRule.CompletedLeavesWatchlist ->
            if (item.status == WatchStatus.Completed &&
                item.lists.any { it.equals(WATCHLIST_LIST, ignoreCase = true) }
            ) {
                item.copy(
                    lists = item.lists.filterNot {
                        it.equals(WATCHLIST_LIST, ignoreCase = true)
                    }
                )
            } else {
                item
            }

        AutomationRule.NewEpisodePin -> {
            val lastAired = item.lastAiredAt
            if (!item.pinned &&
                (item.status == WatchStatus.Watching ||
                    item.status == WatchStatus.OnHold ||
                    item.status == WatchStatus.PlanToWatch) &&
                item.watchedEpisodes < item.totalEpisodes &&
                lastAired != null &&
                lastAired <= nowMillis &&
                nowMillis - lastAired <= NEW_EPISODE_WINDOW_MS
            ) {
                item.copy(pinned = true)
            } else {
                item
            }
        }

        AutomationRule.ComingSoonAired ->
            if (item.status == WatchStatus.ComingSoon &&
                (item.airingStarted || (item.lastAiredAt ?: Long.MAX_VALUE) <= nowMillis)
            ) {
                item.copy(status = WatchStatus.PlanToWatch)
            } else {
                item
            }
    }
}
