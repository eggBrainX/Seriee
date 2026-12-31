package com.seriee.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Identity-based key for a background computation. List inputs (the
 * library, history, a filtered list) are replaced wholesale on every
 * commit, so reference identity is both correct and O(1) — structural
 * equality would walk every title on the main thread just to decide
 * whether to avoid main-thread work. Scalar parts (a date, a flag)
 * compare by value.
 */
internal class ComputationKey(private val parts: List<Any?>) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ComputationKey || parts.size != other.parts.size) return false
        return parts.indices.all { i ->
            val a = parts[i]
            val b = other.parts[i]
            if (a is List<*> || b is List<*> || a is Set<*> || b is Set<*>) a === b else a == b
        }
    }

    override fun hashCode(): Int = parts.fold(1) { acc, part ->
        acc * 31 + when (part) {
            is List<*>, is Set<*> -> System.identityHashCode(part)
            else -> part?.hashCode() ?: 0
        }
    }
}

/**
 * One-entry process cache per slot (Calendar / Insights / Collections):
 * pager disposal or a tab round-trip reuses the last result for the
 * same inputs instead of recomputing, while a new library snapshot
 * (new list identity) always misses. Only the newest entry is kept,
 * so the cache cannot pin old libraries.
 */
internal object ComputationCache {
    // Weakly held (hunt8 D13): a strong one-entry cache pinned the
    // last library/history snapshot for the process lifetime, even
    // after a clear/lock. The key's list parts are weak too, via
    // the entry pair being the only strong holder being removed.
    private val entries =
        HashMap<String, java.lang.ref.WeakReference<Pair<ComputationKey, Any?>>>()

    @Synchronized
    fun get(slot: String, key: ComputationKey): Pair<Boolean, Any?> {
        val entry = entries[slot]?.get() ?: return false to null
        return if (entry.first == key) true to entry.second else false to null
    }

    @Synchronized
    fun put(slot: String, key: ComputationKey, value: Any?) {
        entries[slot] = java.lang.ref.WeakReference(key to value)
    }

    @Synchronized
    fun clearForTest() = entries.clear()
}

/**
 * Runs [compute] on [Dispatchers.Default] whenever [keyParts] change,
 * keeping the previous result visible meanwhile. Returns the latest
 * result (null until the first pass lands, unless the process cache
 * already holds this exact key) and whether a pass for the current
 * inputs is still pending, so callers can dim stale content or show
 * a loading state instead of claiming an empty result.
 */
@Composable
internal fun <T> rememberBackgroundComputed(
    slot: String,
    keyParts: List<Any?>,
    compute: () -> T
): Pair<T?, Boolean> {
    val key = ComputationKey(keyParts)
    var result by remember(slot) {
        val (hit, cached) = ComputationCache.get(slot, key)
        @Suppress("UNCHECKED_CAST")
        mutableStateOf<Pair<ComputationKey, T?>?>(if (hit) key to (cached as T?) else null)
    }
    LaunchedEffect(slot, key) {
        if (result?.first == key) return@LaunchedEffect
        val (hit, cached) = ComputationCache.get(slot, key)
        if (hit) {
            @Suppress("UNCHECKED_CAST")
            result = key to (cached as T?)
            return@LaunchedEffect
        }
        // A throwing compute must not crash the tab (hunt8 D13):
        // keep the previous result (or the loading/empty state)
        // and mark this key settled so it does not retry-loop.
        val computed = try {
            withContext(Dispatchers.Default) { compute() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Hunt10 L7: do NOT settle this key with the stale
            // result — pending stays true, so callers dim it and
            // share actions stay disabled instead of presenting
            // stale numbers as current. No retry loop: the effect
            // only reruns when inputs change.
            return@LaunchedEffect
        }
        ComputationCache.put(slot, key, computed)
        result = key to computed
    }
    val current = result
    return current?.second to (current?.first != key)
}
