package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The backdrop decode bound: huge files are sampled down, screen-sized ones are not. */
class BackdropSampleSizeTest {

    @Test
    fun `small images are decoded unsampled`() {
        assertEquals(1, backdropSampleSize(800, 600))
        assertEquals(1, backdropSampleSize(2048, 1024))
    }

    @Test
    fun `large images are sampled down by powers of two`() {
        assertEquals(2, backdropSampleSize(4096, 3072))
        assertEquals(2, backdropSampleSize(8000, 6000))
        assertEquals(4, backdropSampleSize(12000, 9000))
    }

    @Test
    fun `the longest edge drives the sample size`() {
        assertEquals(2, backdropSampleSize(1000, 8000))
        assertEquals(1, backdropSampleSize(1000, 1500))
    }
}
