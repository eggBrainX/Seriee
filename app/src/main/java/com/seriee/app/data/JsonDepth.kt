package com.seriee.app.data

import org.json.JSONException

/**
 * Deepest bracket nesting accepted in JSON that comes from an untrusted
 * source (a restored backup file). Real backups nest about 8 levels
 * (root -> items -> item -> seasons -> season -> episodes -> episode),
 * so 64 leaves generous headroom while staying far below anything that
 * could trouble the recursive org.json parser.
 */
internal const val MAX_UNTRUSTED_JSON_DEPTH = 64

/**
 * Maximum `{`/`[` nesting depth of [json] in a single O(n) pass.
 * Brackets inside string literals do not count, and a backslash inside
 * a string escapes the next character (so `\"` does not end the string
 * and `\\` does not escape the quote after it). Stops early and returns
 * `limit + 1` as soon as the depth exceeds [limit], so hostile payloads
 * are rejected without scanning the whole input.
 */
internal fun jsonNestingDepth(json: String, limit: Int = Int.MAX_VALUE): Int {
    var depth = 0
    var maxDepth = 0
    var inString = false
    var escaped = false
    for (c in json) {
        if (inString) {
            when {
                escaped -> escaped = false
                c == '\\' -> escaped = true
                c == '"' -> inString = false
            }
        } else {
            when (c) {
                '"' -> inString = true
                '{', '[' -> {
                    depth++
                    if (depth > maxDepth) {
                        maxDepth = depth
                        if (maxDepth > limit) return maxDepth
                    }
                }
                '}', ']' -> if (depth > 0) depth--
            }
        }
    }
    return maxDepth
}

/**
 * Rejects [json] nested deeper than [MAX_UNTRUSTED_JSON_DEPTH] before it
 * reaches the recursive org.json parser, which a payload of nothing but
 * brackets could otherwise drive into a [StackOverflowError]. Throws the
 * same [JSONException] a malformed payload produces, so callers reject
 * it through their existing invalid-input path.
 */
internal fun requireJsonDepthWithinCap(json: String) {
    if (jsonNestingDepth(json, MAX_UNTRUSTED_JSON_DEPTH) > MAX_UNTRUSTED_JSON_DEPTH) {
        throw JSONException("JSON nesting exceeds $MAX_UNTRUSTED_JSON_DEPTH levels")
    }
}
