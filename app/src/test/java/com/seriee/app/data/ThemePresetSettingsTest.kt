package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Theme codes carry the appearance-adjacent settings added after the
 * first codes shipped (hunt4-I). They are nullable in the preset so an
 * older code (or a gallery preset) leaves the receiver's own settings
 * untouched instead of resetting them.
 */
class ThemePresetSettingsTest {

    @Test
    fun newSettingsRoundTrip() {
        val preset = ThemePreset(
            posterAccent = true,
            animatedPoster = false,
            dataSaver = true,
            uiScalePercent = 115,
            reduceMotion = true
        )
        val decoded = ThemePresetCodec.decode(ThemePresetCodec.encode(preset))
        assertEquals(true, decoded?.posterAccent)
        assertEquals(false, decoded?.animatedPoster)
        assertEquals(true, decoded?.dataSaver)
        assertEquals(115, decoded?.uiScalePercent)
        assertEquals(true, decoded?.reduceMotion)
    }

    @Test
    fun oldCodeWithoutNewFieldsLeavesSettingsUntouched() {
        val decoded = ThemePresetCodec.decode("seriee-theme:1;mode=Dark;style=Liquid")
        assertNull(decoded?.posterAccent)
        assertNull(decoded?.animatedPoster)
        assertNull(decoded?.dataSaver)
        assertNull(decoded?.uiScalePercent)
        assertNull(decoded?.reduceMotion)
    }

    @Test
    fun malformedNewFieldsRejectTheCode() {
        assertNull(ThemePresetCodec.decode("seriee-theme:1;mode=Dark;pa=yes"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;mode=Dark;scale=200"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;mode=Dark;scale=abc"))
    }
}
