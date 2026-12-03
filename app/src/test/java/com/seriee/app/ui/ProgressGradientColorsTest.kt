package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressGradientColorsTest {

    private val primary = Color(0xFF3366FF)
    private val accent = Color(0xFFFF6633)

    @Test
    fun singleColor_isExpandedToTwoStops() {
        val only = Color(0xFF112233)

        assertEquals(listOf(only, only), progressGradientColors(listOf(only), primary, accent))
    }

    @Test
    fun nullOrEmpty_fallsBackToThemePair() {
        assertEquals(listOf(primary, accent), progressGradientColors(null, primary, accent))
        assertEquals(listOf(primary, accent), progressGradientColors(emptyList(), primary, accent))
    }

    @Test
    fun multipleColors_areKeptAsIs() {
        val colors = listOf(Color.Red, Color.Green, Color.Blue)

        assertEquals(colors, progressGradientColors(colors, primary, accent))
    }
}
