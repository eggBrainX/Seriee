package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataSaverPolicyTest {

    @Test
    fun backgroundRefreshOnlyOnUnmeteredWhenEnabled() {
        assertTrue(DataSaverPolicy.backgroundRefreshAllowed(dataSaver = false, unmetered = false))
        assertTrue(DataSaverPolicy.backgroundRefreshAllowed(dataSaver = false, unmetered = true))
        assertTrue(DataSaverPolicy.backgroundRefreshAllowed(dataSaver = true, unmetered = true))
        assertFalse(DataSaverPolicy.backgroundRefreshAllowed(dataSaver = true, unmetered = false))
    }

    @Test
    fun discoverImagesDeferredOnlyWhenEnabledAndMetered() {
        assertFalse(DataSaverPolicy.discoverImagesDeferred(dataSaver = false, unmetered = false))
        assertFalse(DataSaverPolicy.discoverImagesDeferred(dataSaver = true, unmetered = true))
        assertTrue(DataSaverPolicy.discoverImagesDeferred(dataSaver = true, unmetered = false))
    }

    @Test
    fun callbackOnlyJudgesTheActiveNetwork() {
        // Hunt7 B6: a non-active unmetered network must not green-light
        // loads over a metered active path...
        assertFalse(
            DataSaverPolicy.unmeteredForCallback(
                callbackIsActiveNetwork = false,
                callbackNetworkUnmetered = true,
                activeNetworkUnmetered = false,
            )
        )
        // ...and a non-active metered network must not hold loads on
        // active Wi-Fi.
        assertTrue(
            DataSaverPolicy.unmeteredForCallback(
                callbackIsActiveNetwork = false,
                callbackNetworkUnmetered = false,
                activeNetworkUnmetered = true,
            )
        )
        // The active network's own callback decides directly.
        assertTrue(
            DataSaverPolicy.unmeteredForCallback(
                callbackIsActiveNetwork = true,
                callbackNetworkUnmetered = true,
                activeNetworkUnmetered = false,
            )
        )
        assertFalse(
            DataSaverPolicy.unmeteredForCallback(
                callbackIsActiveNetwork = true,
                callbackNetworkUnmetered = false,
                activeNetworkUnmetered = true,
            )
        )
    }

    @Test
    fun tmdbPosterShrinksToW185() {
        assertEquals(
            "https://image.tmdb.org/t/p/w185/abc.jpg",
            DataSaverPolicy.posterUrl("https://image.tmdb.org/t/p/w500/abc.jpg", true)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w185/abc.jpg",
            DataSaverPolicy.posterUrl("https://image.tmdb.org/t/p/original/abc.jpg", true)
        )
    }

    @Test
    fun anilistAndTvmazePostersShrink() {
        assertEquals(
            "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/bx1.jpg",
            DataSaverPolicy.posterUrl(
                "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx1.jpg", true
            )
        )
        assertEquals(
            "https://static.tvmaze.com/uploads/images/medium_portrait/1/2.jpg",
            DataSaverPolicy.posterUrl(
                "https://static.tvmaze.com/uploads/images/original_untouched/1/2.jpg", true
            )
        )
    }

    @Test
    fun unknownOrDisabledUrlsAreUnchanged() {
        val mal = "https://cdn.myanimelist.net/images/anime/1/2.jpg"
        assertEquals(mal, DataSaverPolicy.posterUrl(mal, true))
        val tmdb = "https://image.tmdb.org/t/p/w500/abc.jpg"
        assertEquals(tmdb, DataSaverPolicy.posterUrl(tmdb, false))
        assertEquals("", DataSaverPolicy.posterUrl("", true))
        // A lookalike path on another host is not rewritten.
        val other = "https://example.com/t/p/w500/abc.jpg"
        assertEquals(other, DataSaverPolicy.posterUrl(other, true))
    }

    @Test
    fun anilistNonCoverUrlsAreNotRewritten() {
        // Banner/extraLarge paths have no guaranteed medium variant;
        // rewriting them would 404 into a placeholder (hunt4-I).
        val banner = "https://s4.anilist.co/file/anilistcdn/media/anime/banner/large/1.jpg"
        assertEquals(banner, DataSaverPolicy.posterUrl(banner, true))
        val extra = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/extraLarge/bx1.jpg"
        assertEquals(extra, DataSaverPolicy.posterUrl(extra, true))
        val lookalike = "https://example.com/cover/large/bx1.jpg"
        assertEquals(lookalike, DataSaverPolicy.posterUrl(lookalike, true))
    }
}
