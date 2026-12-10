package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Backup JSON is parsed by the recursive org.json parser, so payloads from
 * a restored file are depth-capped by a cheap pre-scan (issue #101): a
 * bracket bomb must fail as invalid JSON, never as a StackOverflowError.
 * Robolectric supplies a working org.json; the plain android.jar stub throws.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JsonDepthTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repo = SerieeRepository(context)

    // -- the scanner itself -------------------------------------------------

    @Test
    fun `flat json has depth one`() {
        assertEquals(0, jsonNestingDepth(""))
        assertEquals(1, jsonNestingDepth("{}"))
        assertEquals(1, jsonNestingDepth("""{"a":1,"b":2}"""))
        assertEquals(2, jsonNestingDepth("""{"a":[1,2]}"""))
    }

    @Test
    fun `nested json depth counts every level`() {
        assertEquals(4, jsonNestingDepth("""{"a":{"b":{"c":[]}}}"""))
        assertEquals(3, jsonNestingDepth("[[[]]]"))
    }

    @Test
    fun `brackets inside strings do not count`() {
        assertEquals(1, jsonNestingDepth("""{"a":"[[[{{{"}"""))
        assertEquals(2, jsonNestingDepth("""{"a":"]]]","b":{}}"""))
    }

    @Test
    fun `escaped quotes do not end the string`() {
        // The \" is inside the string, so the ]]] after it are too.
        assertEquals(2, jsonNestingDepth("""{"a":"\"]]]","b":{}}"""))
    }

    @Test
    fun `escaped backslash does not escape the closing quote`() {
        // The string is "\\" — it ends at the quote, so the arrays count.
        assertEquals(4, jsonNestingDepth("""{"a":"\\","b":[[[]]]}"""))
    }

    @Test
    fun `scanner reports depth beyond the cap`() {
        val bomb = "[".repeat(200) + "]".repeat(200)
        assertEquals(200, jsonNestingDepth(bomb))
        assertTrue(jsonNestingDepth(bomb, MAX_UNTRUSTED_JSON_DEPTH) > MAX_UNTRUSTED_JSON_DEPTH)
    }

    @Test
    fun `require throws only past the cap`() {
        requireJsonDepthWithinCap("[".repeat(MAX_UNTRUSTED_JSON_DEPTH) + "]".repeat(MAX_UNTRUSTED_JSON_DEPTH))
        assertThrows(JSONException::class.java) {
            requireJsonDepthWithinCap("[".repeat(MAX_UNTRUSTED_JSON_DEPTH + 1))
        }
    }

    // -- the parse entry points ----------------------------------------------

    @Test
    fun `over-deep backup object is rejected as invalid json`() {
        val bomb = """{"items":""" + "[".repeat(200) + "]".repeat(200) + "}"
        assertThrows(JSONException::class.java) { repo.parseBackupJson(bomb) }
    }

    @Test
    fun `over-deep legacy array backup is rejected as invalid json`() {
        val bomb = "[".repeat(200) + "]".repeat(200)
        assertThrows(JSONException::class.java) { repo.parseBackupJson(bomb) }
    }

    @Test
    fun `normal backup still parses`() {
        val json = """{"version":4,"items":[{"id":"1","title":"T","type":"Series","status":"Watching","poster":""}]}"""
        assertEquals(1, repo.parseBackupJson(json).payload.items.size)
    }

    @Test
    fun `deep but legitimate nesting still parses`() {
        val nested = "[".repeat(40) + "]".repeat(40)
        val json = """{"version":4,"items":[],"extra":$nested}"""
        assertEquals(0, repo.parseBackupJson(json).payload.items.size)
    }

    @Test
    fun `over-deep theme extras fall back to defaults`() {
        val bomb = "[".repeat(200) + "]".repeat(200)
        assertEquals(CustomThemeExtras(), CustomThemeExtras.fromJson(bomb))
    }

    // -- stored payloads (Auto Backup / device transfer can deliver these) --

    @Test
    fun `over-deep stored library loads as unrecoverable, not a stack overflow`() {
        val bomb = "[".repeat(200) + "]".repeat(200)
        context.getSharedPreferences("seriee", Context.MODE_PRIVATE)
            .edit().putString("seriee_data_v2", bomb).commit()

        val fresh = SerieeRepository(context)
        assertEquals(emptyList<MediaItem>(), fresh.loadItems())
        assertTrue(fresh.loadIssue()?.unrecoverable == true)
        // The payload is quarantined for recovery, exactly like other
        // unreadable stored data.
        assertEquals(bomb, fresh.quarantinedData())
    }

    @Test
    fun `over-deep stored history loads as empty, not a stack overflow`() {
        val bomb = "[".repeat(200) + "]".repeat(200)
        context.getSharedPreferences("seriee", Context.MODE_PRIVATE)
            .edit().putString("watch_history_v1", bomb).commit()

        assertEquals(emptyList<WatchEvent>(), SerieeRepository(context).loadHistory())
    }
}
