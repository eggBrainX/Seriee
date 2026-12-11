package com.seriee.app.feature.discover

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.seriee.app.data.MetadataRepository
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.RefreshPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Discover tab cache extracted from SerieeViewModel (tech-stack Task 4):
 * per-mode results, loading/failed flags, and per-mode scroll states.
 * Behavior identical to the former ViewModel members; the ViewModel
 * delegates here.
 */
internal class DiscoverStateHolder(
    private val metadataRepo: MetadataRepository,
    private val scope: CoroutineScope,
) {

    // ---- Discover cache ---------------------------------------------------
    // Discover results live here, not in DiscoverScreen's remember state:
    // the pager disposes the Discover page on far tab jumps, which used to
    // throw the results away and refetch from AniList on every return.
    // Cached per mode; loadDiscover() is a no-op while a mode's cache is
    // fresh (see RefreshPolicy.DISCOVER_TTL_MS), refetches once it goes
    // stale — trending/seasonal must not freeze for the process lifetime —
    // and an explicit pull-to-refresh (force = true) always refetches.
    var discoverMode by mutableStateOf(0)
        private set
    var discoverTrending by mutableStateOf<List<MetadataResult>>(emptyList())
        private set
    var discoverSeasonal by mutableStateOf<List<MetadataResult>>(emptyList())
        private set
    var discoverLoading by mutableStateOf(false)
        private set
    var discoverFailed by mutableStateOf(false)
        private set
    private val discoverLoadedAt = mutableMapOf<Int, Long>()

    /**
     * Held here so each Discover mode keeps its own scroll position. One
     * shared state would carry Trending's position over to This season (and
     * vice versa), dropping the user halfway down a list they just opened.
     */
    private val discoverListStates = mapOf(0 to LazyListState(), 1 to LazyListState())

    fun discoverListState(mode: Int): LazyListState =
        discoverListStates[mode] ?: discoverListStates.getValue(0)

    fun discoverResults(): List<MetadataResult> = discoverResultsFor(discoverMode)

    private fun discoverResultsFor(mode: Int): List<MetadataResult> =
        if (mode == 0) discoverTrending else discoverSeasonal

    fun selectDiscoverMode(mode: Int) {
        if (mode == discoverMode) return
        discoverMode = mode
        discoverFailed = false
        loadDiscover()
    }

    fun loadDiscover(force: Boolean = false) {
        val mode = discoverMode
        if (discoverLoading) return
        if (!force && RefreshPolicy.isDiscoverCacheFresh(
                discoverLoadedAt[mode] ?: 0L, System.currentTimeMillis()
            )
        ) return
        discoverLoading = true
        discoverFailed = false
        scope.launch {
            val res = if (mode == 0) metadataRepo.discoverTrending() else metadataRepo.discoverSeasonal()
            res.onSuccess {
                if (mode == 0) discoverTrending = it else discoverSeasonal = it
                discoverLoadedAt[mode] = System.currentTimeMillis()
            }.onFailure {
                // Keep showing any cached list; only surface the failure
                // when this mode has nothing cached to show.
                if (discoverResultsFor(mode).isEmpty()) discoverFailed = true
            }
            discoverLoading = false
            // The user switched modes while this load was in flight and
            // that load was skipped by the guard above — run it now.
            if (discoverMode != mode) loadDiscover()
        }
    }
}
