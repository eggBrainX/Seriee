package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Curated gallery invariants (issue #421). */
class ThemeGalleryTest {

    @Test
    fun `gallery ids are unique and string-resource safe`() {
        val ids = ThemeGallery.themes.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it.matches(Regex("[a-z0-9_]+")) })
        assertTrue(ids.size >= 8)
    }

    @Test
    fun `every gallery code round-trips through the strict codec`() {
        for (entry in ThemeGallery.themes) {
            val decoded = ThemePresetCodec.decode(entry.code)
            assertEquals("gallery entry ${entry.id}", entry.preset, decoded)
        }
    }

    @Test
    fun `gallery entries are custom style with no backdrop file`() {
        for (entry in ThemeGallery.themes) {
            assertEquals(AppThemeStyle.Custom, entry.preset.style)
            assertEquals(null, entry.preset.extras.imagePath)
            assertEquals(false, entry.preset.extras.imageEnabled)
            // Glass and high contrast are mutually exclusive treatments.
            assertTrue(!(entry.preset.glass && entry.preset.highContrast))
        }
    }

    @Test
    fun `gallery covers light and dark`() {
        val modes = ThemeGallery.themes.map { it.preset.mode }.toSet()
        assertTrue(AppThemeMode.Light in modes)
        assertTrue(AppThemeMode.Dark in modes)
    }
}
