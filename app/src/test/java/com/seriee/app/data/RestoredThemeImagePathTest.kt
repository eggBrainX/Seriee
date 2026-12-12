package com.seriee.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The restore-time decision for a backup's theme background image
 * ([CustomThemeExtras.withRestoredImagePath]): the making device's absolute
 * path is only kept when the backup bundled the file itself.
 */
class RestoredThemeImagePathTest {

    // hasImage validates decodability (magic bytes + bounds), so fixtures
    // that must count as a backdrop carry a JPEG signature.
    private val JPEG_HEADER = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `foreign absolute path is dropped when the backup bundled no file`() {
        val themeDir = tmp.newFolder("theme")
        val extras = CustomThemeExtras(
            imagePath = "/data/user/0/com.seriee.app/files/theme/background-1.jpg",
            imageEnabled = true
        )

        val restored = extras.withRestoredImagePath(themeDir)

        assertNull(restored.imagePath)
        assertFalse(restored.imageEnabled)
        assertFalse(restored.hasImage)
    }

    @Test
    fun `bundled file survives and is re-rooted under this device's theme dir`() {
        val themeDir = tmp.newFolder("theme")
        File(themeDir, "background-1.jpg").writeBytes(JPEG_HEADER)
        val extras = CustomThemeExtras(
            imagePath = "/data/user/10/com.seriee.app/files/theme/background-1.jpg",
            imageEnabled = true
        )

        val restored = extras.withRestoredImagePath(themeDir)

        assertEquals(File(themeDir, "background-1.jpg").absolutePath, restored.imagePath)
        assertTrue(restored.imageEnabled)
        assertTrue(restored.hasImage)
    }

    @Test
    fun `app-owned path already under the theme dir is kept as is`() {
        val themeDir = tmp.newFolder("theme")
        val owned = File(themeDir, "background-7.jpg")
        owned.writeBytes(byteArrayOf(4, 5, 6))
        val extras = CustomThemeExtras(imagePath = owned.absolutePath, imageEnabled = true)

        val restored = extras.withRestoredImagePath(themeDir)

        assertEquals(owned.absolutePath, restored.imagePath)
        assertTrue(restored.imageEnabled)
    }

    @Test
    fun `bare file name resolves against the theme dir`() {
        val themeDir = tmp.newFolder("theme")
        File(themeDir, "background-2.jpg").writeBytes(byteArrayOf(7, 8, 9))
        val extras = CustomThemeExtras(imagePath = "background-2.jpg", imageEnabled = true)

        val restored = extras.withRestoredImagePath(themeDir)

        assertEquals(File(themeDir, "background-2.jpg").absolutePath, restored.imagePath)
    }

    @Test
    fun `hasImage is false when the backdrop file no longer exists`() {
        val themeDir = tmp.newFolder("theme")
        val missing = File(themeDir, "background-gone.jpg")
        val extras = CustomThemeExtras(imagePath = missing.absolutePath, imageEnabled = true)

        assertFalse(extras.hasImage)

        missing.writeBytes(JPEG_HEADER)
        assertTrue(extras.hasImage)
    }

    @Test
    fun `extras without an image pass through unchanged`() {
        val themeDir = tmp.newFolder("theme")
        val extras = CustomThemeExtras(text = 0xFF112233L)

        assertSame(extras, extras.withRestoredImagePath(themeDir))
    }

    @Test
    fun `other extras fields survive when the image is dropped`() {
        val themeDir = tmp.newFolder("theme")
        val extras = CustomThemeExtras(
            text = 0xFF112233L,
            imageDim = 0.5f,
            imagePath = "/elsewhere/bg.jpg",
            imageEnabled = true
        )

        val restored = extras.withRestoredImagePath(themeDir)

        assertNull(restored.imagePath)
        assertEquals(0xFF112233L, restored.text)
        assertEquals(0.5f, restored.imageDim)
    }
}
