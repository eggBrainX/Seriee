package com.seriee.app.ui

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class NeoThemeConsistencyTest {

    @After
    fun reset() {
        NeoState.active = false
        MetroState.active = false
        CyberState.active = false
    }

    private fun topStartPx(shape: androidx.compose.ui.graphics.Shape): Float =
        (shape as CornerBasedShape).topStart.toPx(Size(200f, 200f), Density(1f))

    @Test
    fun `neo caps every package corner at 8dp`() {
        NeoState.active = true
        assertEquals(8f, topStartPx(RoundedCornerShape(24.dp)))
        assertEquals(8f, topStartPx(RoundedCornerShape(50)))
        assertEquals(8f, topStartPx(RoundedCornerShape(100.dp)))
        assertEquals(6f, topStartPx(RoundedCornerShape(6.dp)))
        assertEquals(8f, topStartPx(SerieeShape.card))
        assertEquals(8f, topStartPx(SerieeShape.sheet))
        assertEquals(8f, topStartPx(SerieeShape.pill))
    }

    @Test
    fun `neo circles become square-ish tiles but true circles stay round`() {
        NeoState.active = true
        assertEquals(8f, topStartPx(CircleShape))
        assertEquals(100f, topStartPx(TrueCircleShape))
    }

    @Test
    fun `corners are untouched while neo is inactive`() {
        NeoState.active = false
        assertEquals(24f, topStartPx(RoundedCornerShape(24.dp)))
        assertEquals(100f, topStartPx(RoundedCornerShape(50)))
    }
}
