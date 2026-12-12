package com.seriee.app.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Issue #347: an uploaded poster's relative `posters/...` path must resolve
 * through PosterStore before loading; the raw path is never handed to Coil.
 */
class SharePosterSourceTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun localPosterResolvesToStoredFile() {
        val stored = temp.newFile("poster.jpg")
        assertSame(stored, sharePosterSource("posters/poster.jpg", stored))
    }

    @Test
    fun missingLocalPosterIsNotLoadedAsRawPath() {
        assertNull(sharePosterSource("posters/gone.jpg", null))
    }

    @Test
    fun remotePosterStaysUrl() {
        val url = "https://image.tmdb.org/t/p/w500/abc.jpg"
        assertEquals(url, sharePosterSource(url, null))
    }

    @Test
    fun blankPosterHasNoSource() {
        assertNull(sharePosterSource("", null))
        assertNull(sharePosterSource("   ", null))
    }

    @Test
    fun absoluteFilePosterIsNeverRendered() {
        // #334/#355: crafted absolute paths are rejected outright, even
        // when the file exists.
        val file = temp.newFile("abs.jpg")
        assertNull(sharePosterSource(file.absolutePath, null))
        assertNull(sharePosterSource(File(temp.root, "nope.jpg").absolutePath, null))
    }
}
