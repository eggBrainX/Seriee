package com.seriee.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Cap on a single network response body, applied to the decoded stream
 * (`HttpURLConnection` transparently gunzips, so this bounds the expansion,
 * not just the wire size). The largest legitimate responses are an AniList
 * list page (50 entries with descriptions), a TVMaze schedule/search page
 * and TMDB/OMDb search pages — all well under a few MB — so 16 MiB leaves
 * generous headroom while a compromised or misbehaving endpoint can no
 * longer exhaust memory with an unbounded body (issue #176).
 */
internal const val MAX_NETWORK_RESPONSE_BYTES: Long = 16L * 1024 * 1024

/** Thrown when a response body grows past its byte cap while being read. */
internal class ResponseTooLargeException(limitBytes: Long) :
    IOException("Response exceeds $limitBytes bytes")

/**
 * Reads this stream fully, but refuses to buffer more than [limitBytes]:
 * the cap is enforced while reading, so an oversized body is rejected
 * after at most one buffer past the limit instead of after being loaded
 * into memory whole.
 */
internal fun InputStream.readBoundedBytes(limitBytes: Long): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        total += count
        if (total > limitBytes) throw ResponseTooLargeException(limitBytes)
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

/** [readBoundedBytes] decoded as UTF-8, the encoding every endpoint here uses. */
internal fun InputStream.readBoundedText(
    limitBytes: Long = MAX_NETWORK_RESPONSE_BYTES
): String = readBoundedBytes(limitBytes).toString(Charsets.UTF_8)

/**
 * Parses [text] from an untrusted source (a network response) as a JSON
 * object, rejecting absurd bracket nesting first: the org.json parser is
 * recursive, so a bracket bomb could otherwise exhaust the stack before
 * it ever fails as invalid JSON (see [requireJsonDepthWithinCap]).
 */
internal fun parseUntrustedJsonObject(text: String): JSONObject {
    requireJsonDepthWithinCap(text)
    return JSONObject(text)
}

/** Array twin of [parseUntrustedJsonObject]. */
internal fun parseUntrustedJsonArray(text: String): JSONArray {
    requireJsonDepthWithinCap(text)
    return JSONArray(text)
}
