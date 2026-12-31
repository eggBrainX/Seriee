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
 *
 * Two invariants keep automation from fighting the user or the merge
 * logic:
 * - Automation changes never bump [MediaItem.updatedAt]. That stamp is
 *   the user's edit recency: backup merge picks scalars from the newer
 *   side, stale reminders and "recent" sorting read it, so a housekeeping
 *   pass stamping it would poison all three. The acted record below is
 *   automation's own stamp, read by nothing else.
 * - Every action is remembered as an [AutomationActedRecord] (rule +
 *   item + trigger fingerprint) in the persisted config. If the user
 *   manually undoes a change, the same rule does not redo it while the
 *   trigger facts are unchanged; it acts again only when the trigger
 *   materially changes (a newer episode, a different rating, …) or the
 *   trigger lapses and later re-arms. [applyTracked] returns the config
 *   carrying the updated records for the caller to persist; [apply]
 *   keeps its original signature and simply discards them.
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

/**
 * Memory of one automation action: [rule] already acted on [itemId] for
 * the trigger facts captured in [fingerprint] (the value the rule set
 * plus the external fact that triggered it, e.g. the stale episode's
 * air time). While a record with the same fingerprint exists, the rule
 * must not re-apply that change — if the item no longer shows it, the
 * user undid it by hand and that decision stands.
 */
data class AutomationActedRecord(
    val rule: AutomationRule,
    val itemId: String,
    val fingerprint: String,
    val actedAtMillis: Long = 0L,
)

/** Persisted automation configuration: master switch + per-rule toggles. */
data class AutomationConfig(
    val masterEnabled: Boolean = false,
    val enabledRules: Set<AutomationRule> = emptySet(),
    /** Actions already taken, so manual overrides are not fought. */
    val acted: Set<AutomationActedRecord> = emptySet(),
) {
    fun isActive(rule: AutomationRule): Boolean =
        masterEnabled && rule in enabledRules

    /** Stable storage form: comma-separated rule names. */
    fun encodeRules(): String = enabledRules.joinToString(",") { it.name }

    /**
     * Storage form for [acted]: one `RuleName|itemId|fingerprint|atMillis`
     * line per record, oldest first. Item ids are percent-escaped for the
     * separators so imported ids cannot corrupt the format.
     */
    fun encodeActed(): String =
        acted.sortedWith(ACTED_ORDER).joinToString("\n") { record ->
            listOf(
                record.rule.name,
                escapeActedField(record.itemId),
                record.fingerprint,
                record.actedAtMillis.toString(),
            ).joinToString("|")
        }

    companion object {
        /** Bound on remembered actions; the oldest are forgotten first. */
        const val MAX_ACTED_RECORDS = 5000

        private val ACTED_ORDER = compareBy<AutomationActedRecord>(
            { it.actedAtMillis },
            { it.rule.name },
            { it.itemId },
            // Deterministic tie-break (hunt9 #27): duplicate records
            // with equal stamps kept an arbitrary fingerprint.
            { it.fingerprint },
        )

        fun decodeRules(raw: String?): Set<AutomationRule> =
            raw.orEmpty().split(',')
                .mapNotNull { AutomationRule.fromName(it.trim()) }
                .toSet()

        fun decodeActed(raw: String?): Set<AutomationActedRecord> =
            raw.orEmpty().lines()
                .mapNotNull { line ->
                    val parts = line.trim().split('|')
                    if (parts.size != 4) return@mapNotNull null
                    val rule = AutomationRule.fromName(parts[0]) ?: return@mapNotNull null
                    val itemId = unescapeActedField(parts[1])
                    val fingerprint = parts[2]
                    if (itemId.isEmpty() || fingerprint.isEmpty()) {
                        return@mapNotNull null
                    }
                    AutomationActedRecord(
                        rule = rule,
                        itemId = itemId,
                        fingerprint = fingerprint,
                        actedAtMillis = parts[3].toLongOrNull() ?: 0L,
                    )
                }
                // One record per rule+item; keep the newest if a stored
                // value somehow carries duplicates.
                .groupBy { it.rule to it.itemId }
                .values
                .map { records -> records.maxWith(ACTED_ORDER) }
                .sortedWith(ACTED_ORDER)
                .takeLast(MAX_ACTED_RECORDS)
                .toSet()

        private fun escapeActedField(value: String): String = value
            .replace("%", "%25")
            .replace("|", "%7C")
            .replace("\n", "%0A")
            .replace("\r", "%0D")

        private fun unescapeActedField(value: String): String = value
            .replace("%7C", "|")
            .replace("%0A", "\n")
            .replace("%0D", "\r")
            .replace("%25", "%")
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
     * Acted records in [config] are honoured (a manually undone change
     * is not redone), but the updated records are discarded — callers
     * that persist config should use [applyTracked] instead.
     */
    fun apply(
        items: List<MediaItem>,
        config: AutomationConfig,
        nowMillis: Long,
    ): Pair<List<MediaItem>, List<AutomationAction>> {
        val result = applyTracked(items, config, nowMillis)
        return result.items to result.actions
    }

    /**
     * [apply] plus the config carrying the updated acted records. The
     * caller must persist [AutomationRunResult.config] whenever it
     * differs from the input — including runs that took no action but
     * pruned records whose trigger had lapsed, or a later re-trigger
     * would still be blocked by the stale record.
     */
    fun applyTracked(
        items: List<MediaItem>,
        config: AutomationConfig,
        nowMillis: Long,
    ): AutomationRunResult {
        if (!config.masterEnabled || config.enabledRules.isEmpty()) {
            // Hunt8 D5: even a pass that cannot act must forget acted
            // records whose trigger lapsed while the master switch was
            // off (rating 5 -> 4 -> 5, say). Returning the config
            // untouched kept the stale record, so the first pass after
            // re-enabling mistook the re-trigger for the old manual
            // override and never acted again. The caller persists the
            // pruned config exactly like an action-free active run.
            val byId = items.associateBy { it.id }
            val pruned = config.acted.filter { record ->
                byId[record.itemId]?.let { item ->
                    triggerInputsHold(record.rule, item, nowMillis)
                } == true
            }.toSet()
            return AutomationRunResult(
                items,
                emptyList(),
                if (pruned == config.acted) config else config.copy(acted = pruned),
            )
        }
        var current = items
        val actions = mutableListOf<AutomationAction>()
        // Hunt5 D-L6: records for titles no longer in the library are
        // dead weight that can evict live override records at the cap.
        // applyTracked is always handed the full library (cold start,
        // dialog run, widget reconcile), so prune them up front.
        val liveIds = items.mapTo(HashSet()) { it.id }
        var acted = config.acted.filter { it.itemId in liveIds }.toSet()
        // Hunt5 D-L6: index acted by (rule, item) once instead of an
        // acted.any/filterNot scan per changed item (O(rule x item x
        // acted) on the cold-start thread).
        val actedByKey = acted.associateBy { it.rule to it.itemId }.toMutableMap()
        // Hunt5 D-M8: ComingSoonAired runs BEFORE NewEpisodePin, and a
        // title it transitions in this same run is pin-eligible even
        // when it aired more than the pin window ago (the app simply
        // was not opened) — otherwise the pin depended on open timing.
        val executionOrder = listOf(
            AutomationRule.ComingSoonAired,
            AutomationRule.StaleFinaleOnHold,
            AutomationRule.TopRatedFavorites,
            AutomationRule.CompletedLeavesWatchlist,
            AutomationRule.NewEpisodePin,
        )
        val transitionedIds = mutableSetOf<String>()
        for (rule in executionOrder) {
            if (!config.isActive(rule)) continue
            // A record whose trigger inputs have lapsed (rating dropped,
            // a new episode got scheduled, the title left Completed…)
            // no longer describes a standing manual override: forget it
            // so a later re-trigger is treated as fresh.
            val byId = current.associateBy { it.id }
            val lapsedKeys = actedByKey.keys.filter { key ->
                key.first == rule &&
                    byId[key.second]?.let { item ->
                        !triggerInputsHold(rule, item, nowMillis) &&
                            !(rule == AutomationRule.NewEpisodePin &&
                                item.id in transitionedIds)
                    } == true
            }
            lapsedKeys.forEach { actedByKey.remove(it) }
            current = current.map { item ->
                val justTransitioned = rule == AutomationRule.NewEpisodePin &&
                    item.id in transitionedIds
                val updated = applyRule(rule, item, nowMillis, justTransitioned)
                if (updated == item) {
                    item
                } else {
                    val fingerprint = fingerprint(rule, item)
                    val existing = actedByKey[rule to item.id]
                    if (existing != null && existing.fingerprint == fingerprint) {
                        // The rule already made this exact change and the
                        // item no longer shows it: the user undid it.
                        // Their override stands until the trigger facts
                        // in the fingerprint materially change.
                        item
                    } else {
                        actions += AutomationAction(rule, item.id, item.title)
                        if (rule == AutomationRule.ComingSoonAired) {
                            transitionedIds += item.id
                        }
                        actedByKey[rule to item.id] = AutomationActedRecord(
                            rule = rule,
                            itemId = item.id,
                            fingerprint = fingerprint,
                            actedAtMillis = nowMillis,
                        )
                        // Deliberately no updatedAt bump: that stamp is
                        // the user's edit recency for merge/stale/sort,
                        // and the acted record above is automation's
                        // own bookkeeping.
                        updated
                    }
                }
            }
        }
        acted = actedByKey.values.toSet()
        if (acted.size > AutomationConfig.MAX_ACTED_RECORDS) {
            // Evict lapsed-trigger records first (hunt9 #27): dropping
            // the oldest live override re-fights a manual decision.
            val byId = current.associateBy { it.id }
            val (lapsed, live) = acted.partition { record ->
                byId[record.itemId]?.let {
                    !triggerInputsHold(record.rule, it, nowMillis)
                } ?: true
            }
            acted = (live + lapsed.sortedBy { it.actedAtMillis })
                .sortedBy { it.actedAtMillis }
                .takeLast(AutomationConfig.MAX_ACTED_RECORDS)
                .toSet()
            // If live records alone exceed the cap, oldest live go
            // last-resort (sortedBy above already applied).
            if (live.size > AutomationConfig.MAX_ACTED_RECORDS) {
                acted = live.sortedBy { it.actedAtMillis }
                    .takeLast(AutomationConfig.MAX_ACTED_RECORDS).toSet()
            }
        }
        return AutomationRunResult(current, actions, config.copy(acted = acted))
    }

    /**
     * The trigger facts of [rule] for [item], ignoring the field the
     * rule itself sets. While these hold, an acted record stays in
     * force; when they lapse, the record is pruned (see [applyTracked]).
     */
    private fun triggerInputsHold(
        rule: AutomationRule,
        item: MediaItem,
        nowMillis: Long,
    ): Boolean = when (rule) {
        AutomationRule.StaleFinaleOnHold -> {
            // Episodes still unwatched, the last aired episode is over
            // a week old and nothing newer is scheduled: the finale (or
            // latest drop) has been sitting unwatched. An overdue
            // nextAirAt means an episode aired and is pending refresh —
            // that is "something scheduled (just aired)", not nothing
            // scheduled. Only a missing next airing qualifies.
            val lastAired = item.lastAiredAt
            // Status is part of the trigger (hunt9 #14): cycling
            // OnHold -> PlanToWatch -> Watching lapses the record in
            // between, so the rule can act again; a direct
            // OnHold -> Watching manual override still stands.
            (item.status == WatchStatus.Watching ||
                item.status == WatchStatus.OnHold) &&
                item.watchedEpisodes < item.totalEpisodes &&
                lastAired != null &&
                nowMillis - lastAired > STALE_FINALE_MS &&
                item.nextAirAt == null
        }

        AutomationRule.TopRatedFavorites -> item.rating >= 5

        AutomationRule.CompletedLeavesWatchlist ->
            item.status == WatchStatus.Completed

        AutomationRule.NewEpisodePin -> {
            val lastAired = item.lastAiredAt
            (item.status == WatchStatus.Watching ||
                item.status == WatchStatus.OnHold ||
                item.status == WatchStatus.PlanToWatch) &&
                item.watchedEpisodes < item.totalEpisodes &&
                lastAired != null &&
                lastAired <= nowMillis &&
                nowMillis - lastAired <= NEW_EPISODE_WINDOW_MS
        }

        AutomationRule.ComingSoonAired -> {
            // Status term (hunt8 D15) plus premiere evidence
            // (hunt9 #14): a new-season ComingSoon title whose
            // PREVIOUS season aired long ago must not transition
            // before its premiere. A future exact release date, or a
            // future episode-1 airtime, blocks the trigger however
            // old lastAiredAt is.
            val releaseDate = ReleaseSchedules.exactReleaseDate(item)
            val futurePremiere = (releaseDate != null && releaseDate > nowMillis) ||
                ((item.nextAirAt ?: 0L) > nowMillis &&
                    (item.nextEpisode == null || item.nextEpisode <= 1))
            item.status == WatchStatus.ComingSoon && !futurePremiere &&
                (item.airingStarted ||
                    (item.lastAiredAt ?: Long.MAX_VALUE) <= nowMillis)
        }
    }

    /**
     * What [rule] acted on for [item]: the value it sets plus the
     * external trigger fact. A different fingerprint means the
     * condition materially changed (e.g. a newer episode aired), so
     * acting again does not fight the earlier manual override. User
     * progress alone is deliberately excluded — watching an episode
     * after unpinning / moving back to Watching must not re-trigger.
     */
    private fun fingerprint(rule: AutomationRule, item: MediaItem): String =
        when (rule) {
            AutomationRule.StaleFinaleOnHold ->
                "onhold:${item.lastAiredAt}"
            AutomationRule.TopRatedFavorites ->
                "favorites:${item.rating}"
            AutomationRule.CompletedLeavesWatchlist ->
                "watchlist:${item.status.name}"
            AutomationRule.NewEpisodePin ->
                "pinned:${item.lastAiredAt}"
            AutomationRule.ComingSoonAired ->
                "plantowatch:${item.airingStarted}:${item.lastAiredAt}"
        }

    private fun applyRule(
        rule: AutomationRule,
        item: MediaItem,
        nowMillis: Long,
        justTransitioned: Boolean = false,
    ): MediaItem {
        // Hunt5 D-M8: a title ComingSoonAired moved to Plan to Watch
        // in this same run pins even outside the 2-day window — the
        // transition is what is new, however long ago it aired.
        val pinEligible = justTransitioned &&
            rule == AutomationRule.NewEpisodePin &&
            item.status == WatchStatus.PlanToWatch &&
            item.watchedEpisodes < item.totalEpisodes &&
            (item.lastAiredAt ?: Long.MAX_VALUE) <= nowMillis
        if (!pinEligible && !triggerInputsHold(rule, item, nowMillis)) return item
        return when (rule) {
            AutomationRule.StaleFinaleOnHold ->
                if (item.status == WatchStatus.Watching) {
                    item.copy(status = WatchStatus.OnHold)
                } else {
                    item
                }

            AutomationRule.TopRatedFavorites ->
                // Trimmed comparison (hunt8 D4): a padded " Favorites "
                // list is already Favorites — appending a second,
                // unpadded copy would duplicate it in every list UI.
                if (item.lists.none { it.trim().equals(FAVORITES_LIST, ignoreCase = true) }) {
                    item.copy(lists = item.lists + FAVORITES_LIST)
                } else {
                    item
                }

            AutomationRule.CompletedLeavesWatchlist ->
                if (item.lists.any { it.trim().equals(WATCHLIST_LIST, ignoreCase = true) }) {
                    item.copy(
                        lists = item.lists.filterNot {
                            it.trim().equals(WATCHLIST_LIST, ignoreCase = true)
                        }
                    )
                } else {
                    item
                }

            AutomationRule.NewEpisodePin ->
                if (!item.pinned) item.copy(pinned = true) else item

            AutomationRule.ComingSoonAired ->
                if (item.status == WatchStatus.ComingSoon) {
                    item.copy(status = WatchStatus.PlanToWatch)
                } else {
                    item
                }
        }
    }
}

/** Result of [AutomationRules.applyTracked]: library, actions, new config. */
data class AutomationRunResult(
    val items: List<MediaItem>,
    val actions: List<AutomationAction>,
    val config: AutomationConfig,
)
