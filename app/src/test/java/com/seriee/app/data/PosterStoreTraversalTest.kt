package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Stored poster values can come from restored backups, so resolving or
 * deleting one must never reach a file outside the posters directory.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PosterStoreTraversalTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var postersDir: File
    private lateinit var insidePoster: File
    private lateinit var siblingSecret: File
    private lateinit var aboveSecret: File

    @Before
    fun setUp() {
        postersDir = File(context.filesDir, "posters").apply { mkdirs() }
        insidePoster = File(postersDir, "keep_1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        siblingSecret = File(context.filesDir, "secret.txt").apply { writeBytes(byteArrayOf(9)) }
        aboveSecret = File(context.filesDir.parentFile, "above.txt").apply { writeBytes(byteArrayOf(9)) }
    }

    @Test
    fun `normal poster resolves inside posters directory`() {
        val resolved = PosterStore.fileFor(context, "posters/keep_1.jpg")
        assertNotNull(resolved)
        assertEquals(insidePoster.canonicalPath, resolved?.canonicalPath)
    }

    @Test
    fun `missing poster inside posters directory resolves to null`() {
        assertNull(PosterStore.fileFor(context, "posters/missing.jpg"))
    }

    @Test
    fun `traversal to a sibling file does not resolve`() {
        assertTrue(siblingSecret.exists())
        assertNull(PosterStore.fileFor(context, "posters/../secret.txt"))
    }

    @Test
    fun `traversal above the files directory does not resolve`() {
        assertTrue(aboveSecret.exists())
        assertNull(PosterStore.fileFor(context, "posters/../../above.txt"))
    }

    @Test
    fun `nested traversal does not resolve`() {
        assertNull(PosterStore.fileFor(context, "posters/nested/../../secret.txt"))
    }

    @Test
    fun `posters directory itself does not resolve`() {
        assertNull(PosterStore.fileFor(context, "posters/"))
        assertNull(PosterStore.fileFor(context, "posters/."))
    }

    @Test
    fun `delete removes a poster inside the posters directory`() {
        PosterStore.deleteIfLocal(context, "posters/keep_1.jpg")
        assertFalse(insidePoster.exists())
    }

    @Test
    fun `delete never touches a file outside the posters directory`() {
        PosterStore.deleteIfLocal(context, "posters/../secret.txt")
        PosterStore.deleteIfLocal(context, "posters/../../above.txt")
        PosterStore.deleteIfLocal(context, "posters/nested/../../secret.txt")
        assertTrue(siblingSecret.exists())
        assertTrue(aboveSecret.exists())
    }

    @Test
    fun `remote and blank posters are ignored`() {
        assertNull(PosterStore.fileFor(context, "https://example.com/poster.jpg"))
        assertNull(PosterStore.fileFor(context, ""))
        PosterStore.deleteIfLocal(context, "https://example.com/poster.jpg")
        PosterStore.deleteIfLocal(context, "")
        assertTrue(insidePoster.exists())
    }
}
