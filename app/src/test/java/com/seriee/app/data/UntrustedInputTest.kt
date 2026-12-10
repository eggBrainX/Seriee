package com.seriee.app.data

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

/**
 * Network responses are untrusted input (issue #176): bodies are read
 * through a byte cap enforced while reading, and JSON is depth-capped
 * before the recursive org.json parser sees it. Robolectric supplies a
 * working org.json; the plain android.jar stub throws.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UntrustedInputTest {

    // -- bounded reading ----------------------------------------------------

    @Test
    fun `body under the cap reads fully`() {
        val text = ByteArrayInputStream("hello".toByteArray()).readBoundedText(limitBytes = 16)
        assertEquals("hello", text)
    }

    @Test
    fun `body exactly at the cap reads fully`() {
        val bytes = ByteArray(1024) { 'a'.code.toByte() }
        val read = ByteArrayInputStream(bytes).readBoundedBytes(limitBytes = 1024)
        assertEquals(1024, read.size)
    }

    @Test
    fun `body past the cap is rejected while reading`() {
        val bytes = ByteArray(1025) { 'a'.code.toByte() }
        assertThrows(ResponseTooLargeException::class.java) {
            ByteArrayInputStream(bytes).readBoundedBytes(limitBytes = 1024)
        }
    }

    @Test
    fun `multibyte utf8 survives the bounded read`() {
        val original = "Pokémon — Frieren"
        val text = ByteArrayInputStream(original.toByteArray(Charsets.UTF_8))
            .readBoundedText(limitBytes = 1024)
        assertEquals(original, text)
    }

    @Test
    fun `network cap is generous for legitimate responses`() {
        // AniList pages, TVMaze/TMDB/OMDb search pages and the GitHub
        // release payload are all far below a few MB.
        assertTrue(MAX_NETWORK_RESPONSE_BYTES >= 8L * 1024 * 1024)
    }

    // -- depth-capped parsing -----------------------------------------------

    @Test
    fun `normal object and array parse`() {
        assertEquals(1, parseUntrustedJsonObject("""{"a":1}""").optInt("a"))
        assertEquals(2, parseUntrustedJsonArray("""[1,2]""").length())
    }

    @Test
    fun `over-deep object is rejected as invalid json, not a stack overflow`() {
        val bomb = """{"a":""" + "[".repeat(200) + "]".repeat(200) + "}"
        assertThrows(JSONException::class.java) { parseUntrustedJsonObject(bomb) }
    }

    @Test
    fun `over-deep array is rejected as invalid json, not a stack overflow`() {
        val bomb = "[".repeat(200) + "]".repeat(200)
        assertThrows(JSONException::class.java) { parseUntrustedJsonArray(bomb) }
    }

    @Test
    fun `deep but legitimate nesting still parses`() {
        val nested = "[".repeat(40) + "]".repeat(40)
        assertEquals(1, parseUntrustedJsonArray("[$nested]").length())
    }
}
