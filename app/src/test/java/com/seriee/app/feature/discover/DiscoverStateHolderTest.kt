package com.seriee.app.feature.discover

import com.seriee.app.data.MetadataRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Chart data-saver gate + memoised chart view (#516). */
class DiscoverStateHolderTest {

    @Test
    fun chartAutoLoadRespectsDataSaver() {
        val holder = DiscoverStateHolder(
            MetadataRepository(),
            CoroutineScope(Dispatchers.Unconfined),
        ) { false }
        // Auto-load (entering Chart mode / season change) must not
        // start a fetch while Data Saver blocks background loads.
        holder.loadChart()
        assertFalse(holder.chartLoading)
        assertTrue(holder.chartResults.isEmpty())
        holder.selectDiscoverMode(2)
        assertFalse(holder.chartLoading)
    }

    @Test
    fun dataSaverWithNoCacheIsDeferredNotEmpty() {
        val holder = DiscoverStateHolder(
            MetadataRepository(),
            CoroutineScope(Dispatchers.Unconfined),
        ) { false }
        // No cache + Data Saver: an explicit deferred state the UI can
        // explain (with a Load-now action), not a misleading empty feed.
        holder.loadDiscover()
        assertFalse(holder.discoverLoading)
        assertTrue(holder.discoverDeferred)
        holder.loadChart()
        assertFalse(holder.chartLoading)
        assertTrue(holder.chartDeferred)
    }

    @Test
    fun chartViewIsMemoisedAcrossDisplayAndTagReads() {
        val holder = DiscoverStateHolder(
            MetadataRepository(),
            CoroutineScope(Dispatchers.Unconfined),
        ) { true }
        // Same instance back: the second read did not recompute.
        assertSame(holder.chartDisplayResults(), holder.chartDisplayResults())
        assertSame(holder.chartTagOptions(), holder.chartTagOptions())
    }
}
