package com.seriee.app.ui

import android.app.Application
import android.content.Context
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.CustomThemeExtras
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.ThemePreset
import com.seriee.app.data.ThemePresetCodec
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #190: strict theme-code decoding, complete appearance reset, and
 * Material scheme tokens derived from the resolved palette.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemeCodeResetSchemeTest {

    // ------------------------------------------------------------ codec

    @Test
    fun `valid codes still round-trip exactly`() {
        val preset = ThemePreset(
            mode = AppThemeMode.Dark,
            style = AppThemeStyle.Custom,
            accent = 0xFF112233L,
            backgroundStart = 0xFF445566L,
            backgroundEnd = 0xFF778899L,
            gradient = true,
            glass = true,
            highContrast = false,
            reduceTransparency = true,
            neoTone = "Pink",
            metroAccent = "Magenta",
            cyberAccent = "Matrix",
            extras = CustomThemeExtras(text = 0xFFABCDEFL, imageDim = 0.5f)
        )
        assertEquals(preset, ThemePresetCodec.decode(ThemePresetCodec.encode(preset)))
        assertEquals(
            ThemePreset(),
            ThemePresetCodec.decode(ThemePresetCodec.encode(ThemePreset()))
        )
    }

    @Test
    fun `garbage and unknown-only codes are rejected`() {
        assertNull(ThemePresetCodec.decode("seriee-theme:1;garbage"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;foo=bar"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;mode=Dark;mode=Light"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;mode="))
    }

    @Test
    fun `booleans accept only 0 and 1`() {
        assertNull(ThemePresetCodec.decode("seriee-theme:1;glass=false"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;glass=true"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;gradient=yes"))
        assertTrue(ThemePresetCodec.decode("seriee-theme:1;glass=1")!!.glass)
        assertFalse(ThemePresetCodec.decode("seriee-theme:1;glass=0")!!.glass)
    }

    @Test
    fun `colours must be 6 or 8 hex digits`() {
        assertNull(ThemePresetCodec.decode("seriee-theme:1;accent=12345"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;accent=1234567"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;accent=123456789"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;accent=-1234567"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;accent=GGGGGGGG"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;t_text=XYZ"))
        // 6 digits imply opaque alpha; '#' prefix and lower case are fine.
        assertEquals(
            0xFF112233L,
            ThemePresetCodec.decode("seriee-theme:1;accent=112233")!!.accent
        )
        // 8 digits parse as ARGB, but accent alpha is clamped opaque (#326).
        assertEquals(
            0xFF112233L,
            ThemePresetCodec.decode("seriee-theme:1;accent=#80112233")!!.accent
        )
    }

    @Test
    fun `enum and accent names are case-insensitive but must exist`() {
        val decoded = ThemePresetCodec.decode(
            "seriee-theme:1;mode=dark;style=cyber;neo=pink;metro=magenta;cyber=matrix"
        )!!
        assertEquals(AppThemeMode.Dark, decoded.mode)
        assertEquals(AppThemeStyle.Cyber, decoded.style)
        assertEquals("Pink", decoded.neoTone)
        assertEquals("Magenta", decoded.metroAccent)
        assertEquals("Matrix", decoded.cyberAccent)

        assertNull(ThemePresetCodec.decode("seriee-theme:1;mode=Midnight"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;style=Pixel"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;neo=Beige"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;metro=Beige"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;cyber=Beige"))
    }

    @Test
    fun `codec accent name sets match the ui enums`() {
        assertEquals(NeoTone.entries.map { it.name }.toSet(), ThemePresetCodec.NEO_TONES)
        assertEquals(
            MetroAccent.entries.map { it.name }.toSet(),
            ThemePresetCodec.METRO_ACCENTS
        )
        assertEquals(
            CyberAccent.entries.map { it.name }.toSet(),
            ThemePresetCodec.CYBER_ACCENTS
        )
    }

    @Test
    fun `glass plus high contrast normalizes to high contrast only`() {
        val decoded = ThemePresetCodec.decode("seriee-theme:1;glass=1;contrast=1")!!
        assertTrue(decoded.highContrast)
        assertFalse(decoded.glass)
    }

    @Test
    fun `missing gradient defaults off like the repository and custom colours`() {
        val legacy =
            "seriee-theme:1;mode=Dark;style=Custom;accent=FFFFDE59;bg1=FF101828;bg2=FF7C2A64;flat=0"
        assertFalse(ThemePresetCodec.decode(legacy)!!.gradient)
        assertFalse(ThemePreset().gradient)
    }

    @Test
    fun `image tuning numbers must be finite numbers`() {
        assertNull(ThemePresetCodec.decode("seriee-theme:1;i_dim=abc"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;i_dim=NaN"))
        assertNull(ThemePresetCodec.decode("seriee-theme:1;i_op=Infinity"))
        // Out-of-range but numeric values are still clamped, as before.
        assertEquals(
            0.85f,
            ThemePresetCodec.decode("seriee-theme:1;i_dim=2")!!.extras.imageDim
        )
    }

    @Test
    fun `unknown fields are still ignored for forward compatibility`() {
        val decoded = ThemePresetCodec.decode("seriee-theme:1;mode=Dark;future_field=xyz")!!
        assertEquals(AppThemeMode.Dark, decoded.mode)
    }

    // ------------------------------------------------------------ reset

    @Test
    fun `appearance reset clears the complete appearance key set and image file`() {
        val app: Application = ApplicationProvider.getApplicationContext()
        val repo = SerieeRepository(app)
        val prefs = com.seriee.app.data.SettingsStore.get(app).prefs

        repo.saveTheme(AppThemeMode.Dark, AppThemeStyle.Custom)
        prefs.edit().putString("seriee_theme", "Glass").apply()
        repo.saveNeoTone("Pink")
        repo.saveMetroAccent("Magenta")
        repo.saveCyberAccent("Matrix")
        repo.saveCustomAccent(0xFF112233.toInt())
        repo.saveCustomBackground(0xFF445566.toInt(), 0xFF778899.toInt())
        repo.saveCustomGradient(true)
        repo.saveCustomGlass(true)
        repo.saveCustomHighContrast(true)
        val themeDir = File(app.filesDir, "theme").apply { mkdirs() }
        val image = File(themeDir, "background-1.jpg").apply { writeText("img") }
        repo.saveCustomExtras(
            CustomThemeExtras(text = 0xFFABCDEFL, imagePath = image.absolutePath, imageEnabled = true)
        )
        repo.saveReduceTransparency(true)
        repo.saveReduceMotion(true)
        repo.saveBatterySaverAmoled(true)

        repo.resetAppearanceToDefaults()

        assertEquals(AppThemeMode.System, repo.loadThemeMode())
        assertEquals(AppThemeStyle.Classic, repo.loadThemeStyle())
        assertFalse(prefs.contains("seriee_theme"))
        assertEquals("Yellow", repo.loadNeoTone())
        assertEquals("Cyan", repo.loadMetroAccent())
        assertEquals("Cyan", repo.loadCyberAccent())
        assertEquals(0xFF3B82F6.toInt(), repo.loadCustomAccent())
        assertEquals(0xFF1D4ED8.toInt(), repo.loadCustomBackgroundStart())
        assertEquals(0xFF7C2A64.toInt(), repo.loadCustomBackgroundEnd())
        assertFalse(repo.loadCustomGradient())
        assertFalse(repo.loadCustomGlass())
        assertFalse(repo.loadCustomHighContrast())
        assertEquals(CustomThemeExtras(), repo.loadCustomExtras())
        assertFalse(repo.loadReduceTransparency())
        assertFalse(repo.loadReduceMotion())
        assertFalse(repo.loadBatterySaverAmoled())
        assertFalse(image.exists())
    }

    // ------------------------------------------------------------ schemes

    @Test
    fun `custom high contrast scheme follows the user accent and background`() {
        val accent = Color(0xFF7C3AED)
        val bg = Color(0xFF101828)
        val p = resolvePalette(
            mode = AppThemeMode.Dark,
            style = AppThemeStyle.Custom,
            custom = CustomThemeColors(
                accent = accent,
                backgroundStart = bg,
                highContrast = true
            )
        )
        val scheme = schemeFor(p)
        // #230: dual-use tokens take the AA foreground variant; the raw
        // accent stays in the container fills.
        assertEquals(p.primaryForeground, scheme.primary)
        assertEquals(accent, scheme.primaryContainer)
        assertTrue(contrastRatio(scheme.inversePrimary, scheme.inverseSurface) >= 4.5f)
        assertEquals(bg, scheme.background)
        assertEquals(p.text, scheme.onBackground)
        assertEquals(p.surface, scheme.surface)
    }

    @Test
    fun `genuine neo scheme keeps pop containers and gains AA inverse tokens`() {
        val light = schemeFor(resolvePalette(AppThemeMode.Light, AppThemeStyle.NeoBrutalism))
        // #230: primary is the AA foreground variant, the pop colour stays
        // as the container fill.
        assertEquals(NeoBrutalistColors.Yellow, light.primaryContainer)
        assertEquals(NeoBrutalistColors.Black, light.inverseSurface)
        assertEquals(NeoBrutalistColors.Cream, light.inverseOnSurface)
        assertTrue(contrastRatio(light.inversePrimary, light.inverseSurface) >= 4.5f)
        assertNotEquals(lightColorScheme().inverseSurface, light.inverseSurface)

        val dark = schemeFor(resolvePalette(AppThemeMode.Dark, AppThemeStyle.NeoBrutalism))
        assertEquals(NeoBrutalistColors.Cream, dark.inverseSurface)
        assertEquals(NeoBrutalistColors.Black, dark.inverseOnSurface)
        assertTrue(contrastRatio(dark.inversePrimary, dark.inverseSurface) >= 4.5f)
        assertNotEquals(darkColorScheme().inverseSurface, dark.inverseSurface)
    }

    @Test
    fun `cyber and metro schemes populate tertiary container from the palette`() {
        val cyberLight = resolvePalette(AppThemeMode.Light, AppThemeStyle.Cyber)
        val cyberLightScheme = schemeFor(cyberLight)
        assertEquals(cyberLight.text, cyberLightScheme.onTertiaryContainer)
        assertNotEquals(
            lightColorScheme().tertiaryContainer,
            cyberLightScheme.tertiaryContainer
        )

        val cyberDark = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Cyber)
        val cyberDarkScheme = schemeFor(cyberDark)
        assertEquals(cyberDark.text, cyberDarkScheme.onTertiaryContainer)
        assertNotEquals(
            darkColorScheme().tertiaryContainer,
            cyberDarkScheme.tertiaryContainer
        )

        val metroLight = resolvePalette(AppThemeMode.Light, AppThemeStyle.Metro)
        assertEquals(metroLight.info, schemeFor(metroLight).tertiaryContainer)
        assertEquals(contrastOn(metroLight.info), schemeFor(metroLight).onTertiaryContainer)

        val metroDark = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Metro)
        assertEquals(metroDark.info, schemeFor(metroDark).tertiaryContainer)
        assertEquals(contrastOn(metroDark.info), schemeFor(metroDark).onTertiaryContainer)
    }
}
