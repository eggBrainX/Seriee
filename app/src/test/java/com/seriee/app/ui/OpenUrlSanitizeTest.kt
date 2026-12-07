package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenUrlSanitizeTest {

    @Test
    fun `http and https URLs pass through unchanged`() {
        assertEquals("https://example.com/watch/1", sanitizeWebUrl("https://example.com/watch/1"))
        assertEquals("http://example.com/watch/1", sanitizeWebUrl("http://example.com/watch/1"))
        assertEquals("HTTPS://example.com", sanitizeWebUrl("HTTPS://example.com"))
    }

    @Test
    fun `scheme-less input is treated as a bare host`() {
        assertEquals("https://example.com/watch", sanitizeWebUrl("example.com/watch"))
        assertEquals("https://example.com:8080/watch", sanitizeWebUrl("example.com:8080/watch"))
        assertEquals("https://192.168.1.1:9000/watch", sanitizeWebUrl("192.168.1.1:9000/watch"))
    }

    @Test
    fun `non-web schemes are rejected`() {
        assertNull(sanitizeWebUrl("intent://example.com/#Intent;scheme=https;end"))
        assertNull(sanitizeWebUrl("file:///sdcard/secret.txt"))
        assertNull(sanitizeWebUrl("content://com.example.provider/1"))
        assertNull(sanitizeWebUrl("javascript:alert(1)"))
        assertNull(sanitizeWebUrl("tel:+123456"))
        assertNull(sanitizeWebUrl("sms:+123456"))
        assertNull(sanitizeWebUrl("mailto:someone@example.com"))
        assertNull(sanitizeWebUrl("data:text/html;base64,SGVsbG8="))
    }

    @Test
    fun `empty and blank input is rejected`() {
        assertNull(sanitizeWebUrl(""))
        assertNull(sanitizeWebUrl("   "))
    }

    @Test
    fun `surrounding whitespace is trimmed`() {
        assertEquals("https://example.com", sanitizeWebUrl("  https://example.com  "))
    }
}
