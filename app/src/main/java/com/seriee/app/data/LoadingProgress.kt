package com.seriee.app.data

import kotlin.math.ceil

/**
 * Pure progress models for the long data operations that used to sit at a
 * stuck 0% or show nothing at all (loading audit A6/A8/A14): QR migration
 * sending, external-import apply and the PDF catalog export. Keeping the
 * arithmetic here makes speed/ETA and percent rules unit-testable without
 * Android, sockets or a PdfDocument.
 */

/** Sender-side migration phases, in the order the sender walks them. */
enum class MigrationSendPhase { Exporting, Encrypting, Connecting, Sending }

/** Whole percent for [done] of [total]; unknown totals read as 0. */
fun progressPercent(done: Long, total: Long): Int =
    if (total <= 0L) 0 else (done.coerceIn(0L, total) * 100L / total).toInt()

/** Fraction in 0..1 for [done] of [total]; unknown totals read as 0. */
fun progressFraction(done: Long, total: Long): Float =
    if (total <= 0L) 0f else (done.coerceIn(0L, total).toDouble() / total).toFloat()

/**
 * One transfer sample: bytes moved plus a smoothed speed/ETA once enough
 * time has passed to measure honestly. [bytesPerSecond] and [etaSeconds]
 * stay null until then, so the UI never invents a rate from one chunk.
 */
data class TransferProgress(
    val doneBytes: Long,
    val totalBytes: Long,
    val bytesPerSecond: Double? = null,
    val etaSeconds: Long? = null
) {
    val percent: Int get() = progressPercent(doneBytes, totalBytes)
    val fraction: Float get() = progressFraction(doneBytes, totalBytes)
}

/**
 * Turns (bytes, time) samples into a [TransferProgress]. The rate is
 * averaged over a recent window, stable on a LAN without whipsawing
 * per chunk or staying optimistic after a stall; it is only reported
 * after [TransferRateTracker.MIN_RATE_WINDOW_MS] so a fast first
 * chunk cannot promise an absurd ETA.
 */
class TransferRateTracker {
    // Recent-window samples (hunt8 D15): average-since-first kept
    // ETA optimistic after a long stall, and a backwards clock
    // suppressed the rate until it caught up. Keep the last
    // RATE_WINDOW_MS of samples; a backwards clock resets.
    private val samples = ArrayDeque<Pair<Long, Long>>() // done to atMs

    fun sample(doneBytes: Long, totalBytes: Long, nowMs: Long): TransferProgress {
        val done = doneBytes.coerceAtLeast(0L)
        val last = samples.lastOrNull()
        if (last != null && (done < last.first || nowMs < last.second)) {
            samples.clear()
        }
        samples.addLast(done to nowMs)
        while (samples.size > 2 &&
            nowMs - samples.first().second > RATE_WINDOW_MS
        ) {
            samples.removeFirst()
        }
        val first = samples.first()
        val elapsedMs = nowMs - first.second
        val moved = done - first.first
        if (elapsedMs < MIN_RATE_WINDOW_MS || moved <= 0L) {
            return TransferProgress(done, totalBytes)
        }
        val rate = moved * 1000.0 / elapsedMs
        val remaining = (totalBytes - done).coerceAtLeast(0L)
        val eta = if (remaining == 0L) 0L else ceil(remaining / rate).toLong()
        return TransferProgress(done, totalBytes, rate, eta)
    }

    companion object {
        const val MIN_RATE_WINDOW_MS = 500L
        const val RATE_WINDOW_MS = 5_000L
    }
}

/**
 * PDF catalog progress: pages finished of pages planned, and titles on
 * those pages of titles in scope. The percent follows pages (the unit of
 * work, poster loads included), never a guessed title rate.
 */
data class PdfExportProgress(
    val pagesDone: Int,
    val pagesTotal: Int,
    val titlesDone: Int,
    val titlesTotal: Int
) {
    val percent: Int
        get() = progressPercent(pagesDone.toLong(), pagesTotal.toLong())
    val fraction: Float
        get() = progressFraction(pagesDone.toLong(), pagesTotal.toLong())
}

/**
 * Which theme family a loading surface must dress as. Every spinner,
 * bar, step row and progress banner in this package resolves through
 * this kind plus the active palette tokens, so loading always follows
 * the selected theme (Metro square accent tiles, Cyber chamfered neon,
 * Glass/Liquid translucent sheen, Frost matte glass, Neo-Brutalist
 * thick borders) instead of one hardcoded style. Frost is the matte
 * glass member: glass without the liquid lens/drift.
 */
enum class LoadingThemeKind { Metro, Cyber, NeoBrutalist, Liquid, Frost, Glass }

fun loadingThemeKind(
    isMetro: Boolean,
    isCyber: Boolean,
    isNeoBrutalist: Boolean,
    isGlass: Boolean,
    isLiquidGlass: Boolean
): LoadingThemeKind = when {
    isMetro -> LoadingThemeKind.Metro
    isCyber -> LoadingThemeKind.Cyber
    isNeoBrutalist -> LoadingThemeKind.NeoBrutalist
    isLiquidGlass -> LoadingThemeKind.Liquid
    isGlass -> LoadingThemeKind.Frost
    else -> LoadingThemeKind.Glass
}
