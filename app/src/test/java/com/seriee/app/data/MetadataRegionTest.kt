package com.seriee.app.data

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * TMDB watch-provider region follows the device region instead of a fixed
 * default: the region is read at call time from the locale's ISO country
 * code, with the previous default ("ID") as the fallback when the locale
 * has none.
 */
class MetadataRegionTest {

    @Test
    fun `uses the locale country code uppercase`() {
        assertEquals("US", systemRegion(Locale.US))
        assertEquals("ID", systemRegion(Locale("id", "ID")))
        assertEquals("GB", systemRegion(Locale("en", "gb")))
    }

    @Test
    fun `falls back to the English default without a country`() {
        assertEquals("US", systemRegion(Locale.ENGLISH))
        assertEquals("US", systemRegion(Locale("id")))
    }
}
