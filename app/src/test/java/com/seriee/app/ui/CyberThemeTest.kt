package com.seriee.app.ui

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.ThemePreset
import com.seriee.app.data.ThemePresetCodec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CyberThemeTest {

    @After
    fun reset() {
        CyberState.active = false
        MetroState.active = false
        CyberColors.setAccent(CyberAccent.Cyan)
    }

    private val box = Size(200f, 200f)
    private val density = Density(1f)

    private fun corners(shape: androidx.compose.ui.graphics.Shape): List<Float> {
        val s = shape as CornerBasedShape
        return listOf(
            s.topStart.toPx(box, density),
            s.topEnd.toPx(box, density),
            s.bottomEnd.toPx(box, density),
            s.bottomStart.toPx(box, density)
        )
    }

    @Test
    fun `dark palette is a void-black console with a neon edge`() {
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Cyber)

        assertTrue(p.isCyber)
        assertFalse(p.isLight)
        assertEquals(CyberColors.Void, p.bg)
        // Not glass, not brutalist, not metro, and no gradient: the grid + glows are drawn by the backdrop.
        assertFalse(p.isGlass)
        assertFalse(p.isNeoBrutalist)
        assertFalse(p.isMetro)
        assertNull(p.gradient)
        // The hairline colour is the accent in disguise, so it must be visible, unlike Metro's.
        assertTrue(p.border.alpha > 0.99f)
        assertTrue(p.border != Color.Transparent)
        assertTrue(p.cyberEffects)
    }

    @Test
    fun `accent and primary follow the chosen neon`() {
        CyberColors.setAccent(CyberAccent.Magenta)
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Cyber)

        assertEquals(CyberAccent.Magenta.color, p.accent)
        assertEquals(CyberAccent.Magenta.color, p.primary)
        assertEquals(CyberAccent.Magenta.pair, cyberPair(p))
    }

    @Test
    fun `there are eight accents and unknown names fall back to cyan`() {
        assertEquals(8, CyberAccent.entries.size)
        assertEquals(CyberAccent.Cyan, CyberAccent.fromName("nope"))
        assertEquals(CyberAccent.Cyan, CyberAccent.fromName(null))
        assertEquals(CyberAccent.Matrix, CyberAccent.fromName("Matrix"))
        // A duotone is only a duotone when the two neons differ.
        CyberAccent.entries.forEach { assertTrue(it.color != it.pair) }
    }

    @Test
    fun `every neon stays readable on the void and carries readable text on its fill`() {
        CyberAccent.entries.forEach { accent ->
            CyberColors.setAccent(accent)
            val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Cyber)
            assertTrue("${accent.name} accent vs bg", p.hasReadableAccent())
            assertTrue(
                "${accent.name} text on neon fill",
                contrastRatio(p.accent, p.onAccent) >= 4.5f
            )
        }
    }

    @Test
    fun `body text and muted text clear WCAG AA on every dark surface`() {
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Cyber)
        listOf(p.bg, p.card, p.surface, p.elevated, p.chip).forEach { surface ->
            assertTrue(contrastRatio(p.text, surface) >= 7f)
            assertTrue(contrastRatio(p.muted, surface) >= 4.5f)
        }
    }

    @Test
    fun `light variant is a blueprint that keeps its accent readable`() {
        CyberAccent.entries.forEach { accent ->
            CyberColors.setAccent(accent)
            val p = resolvePalette(AppThemeMode.Light, AppThemeStyle.Cyber)
            assertTrue(p.isCyber)
            assertTrue(p.isLight)
            assertTrue("${accent.name} ink vs paper", contrastRatio(p.accent, p.bg) >= 3f)
            assertTrue(contrastRatio(p.text, p.bg) >= 7f)
            assertTrue(contrastRatio(p.muted, p.card) >= 4.5f)
        }
    }

    @Test
    fun `reduce transparency strips the glow but keeps the character`() {
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Cyber, reduceTransparency = true)

        assertFalse(p.cyberEffects)
        assertTrue(p.isCyber)
        assertEquals(CyberColors.Void, p.bg)
    }

    @Test
    fun `rounded shapes are chamfered only while cyber is active`() {
        CyberState.active = false
        assertEquals(listOf(22f, 22f, 22f, 22f), corners(RoundedCornerShape(22.dp)))

        CyberState.active = true
        val card = corners(RoundedCornerShape(22.dp))
        // Asymmetric on purpose: top-start and bottom-end are cut, the other two stay sharp.
        assertTrue(card[0] > 0f)
        assertEquals(0f, card[1])
        assertTrue(card[2] > 0f)
        assertEquals(0f, card[3])
        assertEquals(card[0], card[2])
        // The cut is capped so a huge radius never eats a whole button.
        assertTrue(card[0] <= 14f)
        // A zero radius stays square.
        assertEquals(listOf(0f, 0f, 0f, 0f), corners(RoundedCornerShape(0.dp)))
        // Pills (50 %) and the shared tokens go angular too.
        assertEquals(0f, corners(RoundedCornerShape(50))[1])
        assertTrue(corners(SerieeShape.pill)[0] > 0f)
        assertEquals(0f, corners(SerieeShape.card)[3])
    }

    @Test
    fun `circles become octagons in cyber but true circles stay round`() {
        CyberState.active = true
        assertEquals(CyberOctagon, CircleShape)
        assertEquals(androidx.compose.foundation.shape.CircleShape, TrueCircleShape)

        CyberState.active = false
        assertEquals(androidx.compose.foundation.shape.CircleShape, CircleShape)
    }

    @Test
    fun `metro keeps priority if both flags were ever set`() {
        MetroState.active = true
        CyberState.active = true
        assertEquals(listOf(0f, 0f, 0f, 0f), corners(RoundedCornerShape(22.dp)))
        assertEquals(androidx.compose.ui.graphics.RectangleShape, CircleShape)
    }

    @Test
    fun `typography is monospace and only titles glow`() {
        val glowing = cyberTypography(Color(0xFF00F0FF), glow = true)
        val plain = cyberTypography(Color(0xFF00F0FF), glow = false)

        assertEquals(FontFamily.Monospace, glowing.bodyLarge.fontFamily)
        assertEquals(FontFamily.Monospace, glowing.labelSmall.fontFamily)
        assertNotNull(glowing.titleLarge.shadow)
        assertNull(glowing.bodyLarge.shadow)
        assertNull(plain.titleLarge.shadow)
    }

    @Test
    fun `material scheme is neon, not the default purple`() {
        val p = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Cyber)
        val scheme = cyberColorScheme(p)

        assertEquals(p.accent, scheme.primary)
        assertEquals(p.bg, scheme.background)
        assertEquals(Color.Transparent, scheme.surfaceTint)
        assertEquals(p.danger, scheme.error)
    }

    @Test
    fun `theme code round-trips the cyber accent and old codes default to cyan`() {
        val code = ThemePresetCodec.encode(
            ThemePreset(style = AppThemeStyle.Cyber, cyberAccent = "Matrix")
        )
        val decoded = ThemePresetCodec.decode(code)!!
        assertEquals(AppThemeStyle.Cyber, decoded.style)
        assertEquals("Matrix", decoded.cyberAccent)

        val legacy = "seriee-theme:1;mode=Dark;style=Classic;accent=FFFFDE59;bg1=FF101828;bg2=FF7C2A64;gradient=1;flat=0"
        assertEquals("Cyan", ThemePresetCodec.decode(legacy)!!.cyberAccent)
    }

    @Test
    fun `cyber is an enum style placed before custom`() {
        val styles = AppThemeStyle.entries
        assertTrue(styles.indexOf(AppThemeStyle.Cyber) < styles.indexOf(AppThemeStyle.Custom))
        assertEquals(AppThemeStyle.Cyber, AppThemeStyle.fromName("Cyber"))
        assertEquals(AppThemeStyle.Custom, styles.last())
    }
}
