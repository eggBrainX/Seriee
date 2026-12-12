package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportApiKeyInputTest {
    @Test
    fun usernameIsTrimmed() {
        assertEquals("user", normalizeImportUsername("  user  "))
        assertEquals("", normalizeImportUsername("   "))
        assertEquals("user_name", normalizeImportUsername("user_name"))
    }

    @Test
    fun apiKeyWhitespaceIsStripped() {
        assertEquals("abc123", sanitizeApiKeyInput("  abc123\n"))
        assertEquals("abc123", sanitizeApiKeyInput("abc 123"))
        assertEquals("", sanitizeApiKeyInput(" \n\t "))
    }
}
