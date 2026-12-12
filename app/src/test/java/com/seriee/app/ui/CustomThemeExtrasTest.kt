package com.seriee.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.CustomThemeExtras
import com.seriee.app.data.ThemePreset
import com.seriee.app.data.ThemePresetCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import com.seriee.app.feature.settings.hasTransparentPixel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric supplies a working org.json; the plain android.jar stub throws.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CustomThemeExtrasTest {

    private fun palette(
        extras: CustomThemeExtras,
        glass: Boolean = false,
        highContrast: Boolean = false
    ) = resolvePalette(
        mode = AppThemeMode.Dark,
        style = AppThemeStyle.Custom,
        custom = CustomThemeColors(
            backgroundStart = Color(0xFF101828),
            glass = glass,
            highContrast = highContrast,
            extras = extras
        )
    )

    /** A real decodable backdrop file (hasImage validates the decode). */
    private fun backdropFile(): java.io.File {
        val image = java.io.File.createTempFile("seriee-bg", ".png")
        val bitmap = android.graphics.Bitmap.createBitmap(
            4, 4, android.graphics.Bitmap.Config.ARGB_8888
        )
        image.outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        return image
    }

    @Test
    fun `no overrides leaves the base palette untouched`() {
        assertEquals(palette(CustomThemeExtras()), palette(CustomThemeExtras()))
        assertFalse(CustomThemeExtras().hasColorOverrides())
    }

    @Test
    fun `colour overrides replace only the chosen tokens`() {
        val base = palette(CustomThemeExtras())
        val p = palette(CustomThemeExtras(text = 0xFFFF0000L, danger = 0xFF00FF00L))

        assertEquals(Color(0xFFFF0000), p.text)
        assertEquals(Color(0xFF00FF00), p.danger)
        assertEquals(base.muted, p.muted)
        assertEquals(base.success, p.success)
    }

    @Test
    fun `surface override also drives elevated surfaces`() {
        val p = palette(CustomThemeExtras(surface = 0xFF223344L))

        assertEquals(Color(0xFF223344), p.surface)
        assertEquals(Color(0xFF223344), p.elevated)
    }

    @Test
    fun `background image makes cards translucent`() {
        // hasImage verifies the file decodes, so the fixture must be real.
        val image = backdropFile()
        try {
            val flat = palette(CustomThemeExtras())
            val withImage = palette(
                CustomThemeExtras(
                    imagePath = image.absolutePath, imageEnabled = true, surfaceOpacity = 0.5f
                )
            )

            assertTrue(withImage.card.alpha < flat.card.alpha)
            // Compose stores alpha in 10 bits, so 0.5 reads back as ~0.5005.
            assertEquals(0.5f, withImage.card.alpha, 0.01f)
        } finally {
            image.delete()
        }
    }

    @Test
    fun `missing background image file does not change surfaces`() {
        val flat = palette(CustomThemeExtras())
        val missing = palette(
            CustomThemeExtras(imagePath = "/x/bg.jpg", imageEnabled = true, surfaceOpacity = 0.5f)
        )

        assertEquals(flat.card, missing.card)
    }

    @Test
    fun `disabled image does not change surfaces`() {
        val flat = palette(CustomThemeExtras())
        val off = palette(CustomThemeExtras(imagePath = "/x/bg.jpg", imageEnabled = false))

        assertEquals(flat.card, off.card)
    }

    @Test
    fun `extras survive a json round trip`() {
        val extras = CustomThemeExtras(
            text = 0xFFABCDEFL,
            star = 0xFF123456L,
            imagePath = "/data/bg.jpg",
            imageEnabled = true,
            imageDim = 0.5f,
            imageBlur = 8f,
            surfaceOpacity = 0.6f
        )

        assertEquals(extras, CustomThemeExtras.fromJson(extras.toJson()))
    }

    @Test
    fun `broken json falls back to defaults`() {
        assertEquals(CustomThemeExtras(), CustomThemeExtras.fromJson("{not json"))
        assertEquals(CustomThemeExtras(), CustomThemeExtras.fromJson(null))
    }

    @Test
    fun `theme code carries overrides but never the image`() {
        val preset = ThemePreset(
            style = AppThemeStyle.Custom,
            extras = CustomThemeExtras(
                text = 0xFFABCDEFL,
                imageDim = 0.5f,
                imagePath = "/private/bg.jpg",
                imageEnabled = true
            )
        )

        val code = ThemePresetCodec.encode(preset)
        val decoded = ThemePresetCodec.decode(code)!!

        assertEquals(0xFFABCDEFL, decoded.extras.text)
        assertEquals(0.5f, decoded.extras.imageDim)
        assertNull(decoded.extras.imagePath)
        assertFalse(code.contains("/private"))
    }

    @Test
    fun `older codes without extras still decode`() {
        val legacy = "seriee-theme:1;mode=Dark;style=Custom;accent=FFFFDE59;bg1=FF101828;bg2=FF7C2A64;gradient=1;flat=0"

        assertEquals(CustomThemeExtras(), ThemePresetCodec.decode(legacy)!!.extras)
    }

    @Test
    fun `corrupt background image file does not change surfaces`() {
        val image = java.io.File.createTempFile("seriee-bg", ".jpg")
        try {
            image.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            val flat = palette(CustomThemeExtras())
            val corrupt = palette(
                CustomThemeExtras(
                    imagePath = image.absolutePath, imageEnabled = true, surfaceOpacity = 0.25f
                )
            )
            assertFalse(
                CustomThemeExtras(imagePath = image.absolutePath, imageEnabled = true).hasImage
            )
            assertEquals(flat.card, corrupt.card)
            assertEquals(flat.surface, corrupt.surface)
        } finally {
            image.delete()
        }
    }

    @Test
    fun `popup stays readable with photo and glass off`() {
        val image = backdropFile()
        try {
            val p = palette(
                CustomThemeExtras(
                    imagePath = image.absolutePath, imageEnabled = true, surfaceOpacity = 0.25f
                )
            )
            assertTrue(p.surface.alpha < 0.5f)
            assertEquals(1f, p.popupContainerColor().alpha, 0.01f)
            assertEquals(1f, p.overflowContainerColor(cardAlpha = 1f).alpha, 0.01f)
            // Glass overflow keeps its deliberate translucency over blur.
            assertEquals(0.85f, p.overflowContainerColor(cardAlpha = 0.85f).alpha, 0.01f)
        } finally {
            image.delete()
        }
    }

    @Test
    fun `high contrast surfaces and popups stay opaque with photo`() {
        val image = backdropFile()
        try {
            val p = palette(
                CustomThemeExtras(
                    imagePath = image.absolutePath, imageEnabled = true, surfaceOpacity = 0.25f
                ),
                highContrast = true
            )
            assertTrue(p.highContrast)
            assertEquals(1f, p.card.alpha, 0.01f)
            assertEquals(1f, p.surface.alpha, 0.01f)
            assertEquals(1f, p.popupContainerColor().alpha, 0.01f)
            assertEquals(1f, p.overflowContainerColor(cardAlpha = 1f).alpha, 0.01f)
        } finally {
            image.delete()
        }
    }

    @Test
    fun `token seed from pre-opacity palette is not multiplied twice`() {
        val image = backdropFile()
        try {
            val extras = CustomThemeExtras(
                imagePath = image.absolutePath, imageEnabled = true, surfaceOpacity = 0.25f
            )
            // Studio seeds from the image-disabled palette, then writes the
            // seed as the override; rendering applies opacity once.
            val seed = palette(extras.copy(imageEnabled = false)).card
            assertEquals(1f, seed.alpha, 0.01f)
            val seeded = palette(
                extras.copy(card = seed.toArgb().toLong() and 0xFFFFFFFFL)
            )
            val auto = palette(extras)
            assertEquals(auto.card.alpha, seeded.card.alpha, 0.01f)
        } finally {
            image.delete()
        }
    }

    @Test
    fun `scrim floor rises as surface opacity falls`() {
        assertEquals(0f, effectiveBackdropDim(dim = 0f, surfaceOpacity = 1f), 0.001f)
        assertEquals(0.375f, effectiveBackdropDim(dim = 0f, surfaceOpacity = 0.25f), 0.001f)
        // The user's larger dim always wins.
        assertEquals(0.8f, effectiveBackdropDim(dim = 0.8f, surfaceOpacity = 0.25f), 0.001f)
    }

    @Test
    fun `foreground backgrounds include scrimmed photo extremes`() {
        val image = backdropFile()
        try {
            val p = palette(
                CustomThemeExtras(
                    imagePath = image.absolutePath,
                    imageEnabled = true,
                    imageDim = 0f,
                    surfaceOpacity = 0.25f
                )
            )
            assertTrue(p.hasBackdropPhoto)
            assertEquals(0.375f, p.backdropDim, 0.001f)
            // Pure white photo under the floor scrim, not raw white.
            val scrimmedWhite = Color.Black.copy(alpha = 0.375f).compositeOver(Color.White)
            assertTrue(p.foregroundBackgrounds().any {
                kotlin.math.abs(it.red - scrimmedWhite.red) < 0.02f &&
                    kotlin.math.abs(it.green - scrimmedWhite.green) < 0.02f
            })
        } finally {
            image.delete()
        }
    }

    @Test
    fun `transparent pixel detection`() {
        assertFalse(hasTransparentPixel(intArrayOf(0xFF112233.toInt(), 0xFF445566.toInt())))
        assertTrue(hasTransparentPixel(intArrayOf(0xFF112233.toInt(), 0x80112233.toInt())))
        assertTrue(hasTransparentPixel(intArrayOf(0x00000000)))
    }
}
