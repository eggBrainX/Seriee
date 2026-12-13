package com.seriee.app.ui

import com.seriee.app.data.ThemeGallery
import com.seriee.app.data.ThemePresetCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric for android.graphics.Bitmap (QR encode/decode round-trip).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemeQrTest {

    @Test
    fun `theme code survives QR encode and decode`() {
        val code = ThemeGallery.themes.first().code
        val bitmap = themeQrBitmap(code, sizePx = 512)
        assertNotNull(bitmap)
        assertEquals(code, decodeThemeQrBitmap(bitmap!!))
    }

    @Test
    fun `longest gallery code survives QR round-trip`() {
        val code = ThemeGallery.themes.maxByOrNull { it.code.length }!!.code
        val bitmap = themeQrBitmap(code, sizePx = 768)
        assertNotNull(bitmap)
        assertEquals(code, decodeThemeQrBitmap(bitmap!!))
    }

    @Test
    fun `extract accepts bare code and code inside share prose`() {
        val code = ThemeGallery.themes.first().code
        assertEquals(code, extractThemeCode(code))
        assertEquals(code, extractThemeCode("  $code  "))
        assertEquals(
            code,
            extractThemeCode("My Seriee theme — scan the QR, or paste this code:\n$code")
        )
    }

    @Test
    fun `extract rejects non-seriee payloads`() {
        assertNull(extractThemeCode(null))
        assertNull(extractThemeCode(""))
        assertNull(extractThemeCode("https://example.com/theme"))
        assertNull(extractThemeCode("WIFI:T:WPA;S:home;P:secret;;"))
        assertNull(extractThemeCode("seriee-theme:1;garbage"))
        assertNull(extractThemeCode("seriee-theme:2;mode=Dark"))
        // A code with one malformed known field rejects as a whole.
        assertNull(extractThemeCode("seriee-theme:1;mode=Banana"))
    }

    @Test
    fun `extract rejects oversized paste input without decoding it`() {
        val code = ThemeGallery.themes.first().code
        // A valid code padded with blank segments decodes pre-cap; the
        // paste path must refuse it before walking the whole payload.
        val padded = code + ";".repeat(100_000)
        assertNull(extractThemeCode(padded))
        assertNull(ThemePresetCodec.decode(padded))
        assertEquals(code, extractThemeCode(code))
    }

    @Test
    fun `decoded gallery preset equals the gallery preset`() {
        val entry = ThemeGallery.themes.last()
        val bitmap = themeQrBitmap(entry.code, sizePx = 512)!!
        val scanned = decodeThemeQrBitmap(bitmap)
        assertEquals(entry.preset, ThemePresetCodec.decode(scanned))
    }
}
