package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hunt7 B: the share card decodes posters at card size, never
 * full-size — a multi-megapixel legacy poster decoded whole could
 * OOM the render.
 */
class SharePosterSampleSizeTest {

    @Test
    fun `card-sized posters are decoded unsampled`() {
        assertEquals(1, sharePosterSampleSize(1080, 1350))
        assertEquals(1, sharePosterSampleSize(500, 750))
        assertEquals(1, sharePosterSampleSize(0, 0))
    }

    @Test
    fun `huge posters are sampled down by powers of two`() {
        assertEquals(2, sharePosterSampleSize(2160, 2700))
        assertEquals(4, sharePosterSampleSize(4320, 5400))
        assertEquals(8, sharePosterSampleSize(8000, 12000))
    }

    @Test
    fun `decoded size stays bounded near the card size class`() {
        for ((width, height) in listOf(
            8000 to 12000, 4000 to 6000, 3000 to 3000, 12000 to 8000,
        )) {
            val sample = sharePosterSampleSize(width, height)
            // Within 2x of the card on the sampled axis class, and
            // never a full-size multi-megapixel decode.
            assertTrue(width / sample < SHARE_CARD_POSTER_HEIGHT * 2)
            assertTrue(height / sample < SHARE_CARD_POSTER_HEIGHT * 2)
        }
    }
}
