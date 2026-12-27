package com.seriee.app.data

import java.time.Instant
import java.time.ZoneId

/** One summarized changelog group shown in the update dialog. */
data class UpdateNoteGroup(
    val kind: Kind,
    val items: List<String>,
) {
    enum class Kind { New, Fixes, Other }
}

/**
 * Pure decisions for the in-app update flow (issue #598): the automatic
 * check runs at most once per local day, "Later" snoozes until tomorrow,
 * "Skip this version" suppresses only that version's automatic offer, and
 * the release notes are summarized into New / Fixes groups instead of the
 * raw GitHub body. Manual checks bypass every gate here.
 */
object UpdatePolicy {

    /** True when no automatic check has run yet on [nowMs]'s local day. */
    fun autoCheckDue(lastCheckAtMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (lastCheckAtMs <= 0L) return true
        val lastDay = Instant.ofEpochMilli(lastCheckAtMs).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return today.isAfter(lastDay)
    }

    /** Start of tomorrow (local), the moment a "Later" snooze expires. */
    fun laterUntilMs(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().plusDays(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()

    /**
     * Whether an automatic offer for [version] may be shown: not snoozed
     * and not the skipped version. A newer release than the skipped one
     * is offered again.
     */
    fun autoOfferAllowed(version: String, skippedVersion: String, laterUntilMs: Long, nowMs: Long): Boolean =
        nowMs >= laterUntilMs && version != skippedVersion

    /**
     * Whether a download may start on the current network: Wi-Fi-only
     * (unmetered) when the user asked for it, or Data Saver is on and this
     * is an automatic (background) download. A manual tap on metered data
     * with Wi-Fi-only off always proceeds.
     */
    fun downloadAllowed(
        wifiOnly: Boolean,
        dataSaver: Boolean,
        unmetered: Boolean,
        automatic: Boolean,
    ): Boolean = when {
        unmetered -> true
        wifiOnly -> false
        automatic && dataSaver -> false
        else -> true
    }

    private val FIX_WORDS = listOf(
        "fix", "fixed", "fixes", "bug", "crash", "repair", "regression",
        "perbaikan", "diperbaiki", "memperbaiki",
    )
    private val NEW_WORDS = listOf(
        "new", "added", "add", "feature", "introduc", "now ", "baru", "ditambah",
    )

    /**
     * Summarizes cleaned release notes into at most [maxPerGroup] short
     * bullets per group. Headings and the version/signed-release preamble
     * are dropped; bullets are classified by their leading words, with
     * section headings ("Added", "Fixed", …) steering the lines under
     * them. Pure so the dialog contract is unit-testable.
     */
    fun summarizeNotes(notes: String, maxPerGroup: Int = 4): List<UpdateNoteGroup> {
        val groups = linkedMapOf<UpdateNoteGroup.Kind, MutableList<String>>()
        var section: UpdateNoteGroup.Kind? = null
        for (raw in notes.lines()) {
            val line = raw.trim().trimStart('-', '•', '*').trim()
            if (line.isEmpty()) continue
            val lower = line.lowercase()
            // Section headings steer classification and are not items.
            val headingKind = when {
                lower in setOf("added", "new", "features", "baru") -> UpdateNoteGroup.Kind.New
                lower in setOf("fixed", "fixes", "bug fixes", "perbaikan") -> UpdateNoteGroup.Kind.Fixes
                lower in setOf("changed", "other", "what's new", "whats new") -> null
                else -> null
            }
            if (headingKind != null || lower == "what's new" || lower == "changed") {
                section = headingKind
                continue
            }
            // Drop the release preamble (version line, signed-release line).
            if (lower.startsWith("seriee ") || lower.startsWith("signed release") ||
                lower.startsWith("built from commit")
            ) continue
            val kind = section ?: when {
                FIX_WORDS.any { lower.startsWith(it) || lower.contains(" $it") } ->
                    UpdateNoteGroup.Kind.Fixes
                NEW_WORDS.any { lower.startsWith(it) } -> UpdateNoteGroup.Kind.New
                else -> UpdateNoteGroup.Kind.Other
            }
            val item = line.removeSuffix(".").take(140)
            val bucket = groups.getOrPut(kind) { mutableListOf() }
            if (item !in bucket && bucket.size < maxPerGroup) bucket += item
        }
        return listOf(
            UpdateNoteGroup.Kind.New,
            UpdateNoteGroup.Kind.Fixes,
            UpdateNoteGroup.Kind.Other,
        ).mapNotNull { kind -> groups[kind]?.takeIf { it.isNotEmpty() }?.let { UpdateNoteGroup(kind, it) } }
    }

    /** Seconds remaining at the observed rate, null when not estimable yet. */
    fun etaSeconds(done: Long, total: Long, elapsedMs: Long): Long? {
        if (done <= 0 || total <= done || elapsedMs <= 0) return null
        val bytesPerMs = done.toDouble() / elapsedMs.toDouble()
        if (bytesPerMs <= 0.0) return null
        return (((total - done) / bytesPerMs) / 1000.0).toLong().coerceAtLeast(1)
    }
}
