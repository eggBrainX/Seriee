package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterStoreTest {

    @Test
    fun `keeps known image extensions`() {
        assertEquals("jpeg", PosterStore.sanitizeExtension("jpeg"))
        assertEquals("png", PosterStore.sanitizeExtension("PNG"))
        assertEquals("webp", PosterStore.sanitizeExtension(".webp"))
        assertEquals("heic", PosterStore.sanitizeExtension(" heic "))
    }

    @Test
    fun `falls back to jpg for unknown or unsafe extensions`() {
        assertEquals("jpg", PosterStore.sanitizeExtension(null))
        assertEquals("jpg", PosterStore.sanitizeExtension(""))
        assertEquals("jpg", PosterStore.sanitizeExtension("svg+xml"))
        assertEquals("jpg", PosterStore.sanitizeExtension("../../evil"))
        assertEquals("jpg", PosterStore.sanitizeExtension("php"))
    }

    @Test
    fun `downscale ignores unsupported formats and missing files`() {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "poster-test-${System.nanoTime()}").apply { mkdirs() }
        val heic = java.io.File(dir, "a.heic").apply { writeBytes(ByteArray(10)) }
        val missing = java.io.File(dir, "none.jpg")
        assertEquals(false, PosterStore.downscaleInPlace(heic))
        assertEquals(false, PosterStore.downscaleInPlace(missing))
        dir.deleteRecursively()
    }

    // Prune safety (issue #158): the active set is the reference count, so
    // a path shared by several items survives while any of them remains;
    // pending (unsaved-form) and freshly copied files are exempt.
    private val now = 1_000_000_000_000L
    private val old = now - PosterStore.PRUNE_MIN_AGE_MS - 1

    @Test
    fun `prune keeps a poster still referenced by another item`() {
        assertFalse(
            PosterStore.shouldPrune(
                "posters/shared.jpg", setOf("posters/shared.jpg"), emptySet(), old, now
            )
        )
    }

    @Test
    fun `prune keeps a pending unsaved-form poster however old`() {
        assertFalse(
            PosterStore.shouldPrune(
                "posters/pending.jpg", emptySet(), setOf("posters/pending.jpg"), old, now
            )
        )
    }

    @Test
    fun `prune keeps a freshly copied poster`() {
        assertFalse(
            PosterStore.shouldPrune("posters/new.jpg", emptySet(), emptySet(), now - 1_000, now)
        )
        assertFalse(
            PosterStore.shouldPrune(
                "posters/new.jpg", emptySet(), emptySet(),
                now - PosterStore.PRUNE_MIN_AGE_MS + 1, now
            )
        )
    }

    @Test
    fun `prune deletes an old unreferenced poster`() {
        assertTrue(
            PosterStore.shouldPrune("posters/orphan.jpg", emptySet(), emptySet(), old, now)
        )
        assertTrue(
            PosterStore.shouldPrune(
                "posters/orphan.jpg", setOf("posters/other.jpg"), emptySet(), old, now
            )
        )
    }

    @Test
    fun `prune keeps a poster with unknown modification time`() {
        assertFalse(
            PosterStore.shouldPrune("posters/mystery.jpg", emptySet(), emptySet(), 0L, now)
        )
    }
}
