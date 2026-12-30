package com.seriee.app.data

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.math.roundToInt

/**
 * Streaming reader for MyAnimeList XML exports.
 *
 * MAL downloads are gzip files (`myanimelist_<user>.xml.gz`), so the first two
 * bytes are sniffed and the stream is wrapped in [GZIPInputStream]. The parsed
 * data never leaves the device.
 *
 * A small tag scanner is used instead of `XmlPullParser` so this stays a pure
 * JVM class that unit tests can exercise without Robolectric. The scanner is
 * index-based and linear: every cursor only moves forward, so a crafted file
 * full of unclosed `<anime>` tags cannot make it rescan to EOF per candidate
 * the way the previous DOTALL regexes did (issue #176).
 */
object MalXmlParser {

    /**
     * Cap on the size of a MAL export, applied to the raw stream and again to
     * the gzip expansion. A real export is a few MB at most, so 64 MB is far
     * above any legitimate file (and matches the plain-backup cap), but a
     * crafted archive can no longer expand without bound and exhaust memory
     * while it is being read.
     */
    const val MAX_BYTES: Long = 64L * 1024 * 1024

    /**
     * Cap on entry blocks in one export. Real MAL lists run to a few
     * thousand entries at most, so 20,000 is generous headroom, while a
     * crafted file of a million tiny entries can no longer exhaust memory
     * in the import preview/merge. Blocks are counted whether or not they
     * carry a title, so blank entries cannot be used to bypass the cap.
     */
    const val MAX_ENTRIES: Int = 20_000

    fun parse(input: InputStream): List<MalEntry> {
        val bytes = try {
            input.readPlainBackup(MAX_BYTES)
        } catch (e: Exception) {
            throw ImportException(ImportError.FileInvalid, e)
        }
        return parseBytes(bytes)
    }

    fun parseBytes(bytes: ByteArray): List<MalEntry> {
        val decoded = try {
            if (isGzip(bytes)) {
                GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readPlainBackup(MAX_BYTES) }
            } else {
                bytes
            }
        } catch (e: Exception) {
            throw ImportException(ImportError.FileInvalid, e)
        }

        val text = decoded.toString(Charsets.UTF_8)
            .removePrefix("\uFEFF")
            .trim()

        if (text.isBlank()) throw ImportException(ImportError.FileInvalid)
        if (!text.contains("<myanimelist", ignoreCase = true) &&
            !text.contains("<anime", ignoreCase = true)
        ) {
            throw ImportException(ImportError.FileInvalid)
        }
        if (text.contains("<anime", ignoreCase = true) &&
            !text.contains("</anime>", ignoreCase = true) &&
            !text.contains("</entry>", ignoreCase = true)
        ) {
            throw ImportException(ImportError.FileInvalid)
        }

        val sanitized = sanitizeXml(text)
        val entries = ArrayList<MalEntry>()
        var entryBlocks = 0

        fun addEntry(block: String) {
            entryBlocks++
            if (entryBlocks > MAX_ENTRIES) {
                throw ImportException(ImportError.FileInvalid)
            }
            val title = tag(block, "series_title")
            if (title.isNotBlank()) {
                entries.add(
                    MalEntry(
                        id = tag(block, "series_animedb_id").take(64),
                        title = title.take(500),
                        type = tag(block, "series_type").take(64),
                        totalEpisodes = tag(block, "series_episodes").toIntOrNull() ?: 0,
                        watchedEpisodes = tag(block, "my_watched_episodes").toIntOrNull() ?: 0,
                        // Newer exports can write a decimal score ("8.50").
                        score = tag(block, "my_score").toDoubleOrNull()
                            ?.takeIf { it.isFinite() }?.roundToInt() ?: 0,
                        status = tag(block, "my_status").take(64),
                        image = tag(block, "series_image").take(2_048),
                        // Per-field caps: one entry must not store a
                        // multi-MB title/comment/tag list in the DB and
                        // every future backup.
                        tags = tag(block, "my_tags").take(4_000)
                            .split(',')
                            .map { it.trim().take(100) }
                            .filter { it.isNotEmpty() }
                            .take(20),
                        comments = tag(block, "my_comments").take(4_000)
                    )
                )
            }
        }

        forEachBlock(sanitized, "anime") { animeBlock ->
            // A real MAL export puts the fields directly under <anime>;
            // some tools wrap them in an <entry> child instead. Accept
            // both: nested <entry> blocks when present, otherwise the
            // <anime> block itself is the entry.
            var nested = 0
            forEachBlock(animeBlock, "entry") { block ->
                nested++
                addEntry(block)
            }
            if (nested == 0) addEntry(animeBlock)
        }

        return entries
    }

    fun isGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()

    /**
     * Calls [action] with the inner content of every `<name …>…</name>`
     * block in [text], in order. Matching mirrors the regex this replaced
     * (`<name(?:\s[^>]*)?>(.*?)</name>`, case-sensitive, non-greedy): the
     * first closing tag ends the block, and scanning resumes after it.
     * An opening tag with no closing tag ends the scan — no later block
     * can close either, since its close would have been this one's — so
     * unclosed-tag floods stay linear instead of quadratic.
     */
    private inline fun forEachBlock(text: String, name: String, action: (String) -> Unit) {
        val open = "<$name"
        val close = "</$name>"
        var cursor = 0
        while (true) {
            val contentStart = openTagContentStart(text, open, cursor) ?: return
            val contentEnd = text.indexOf(close, contentStart)
            if (contentEnd < 0) return
            action(text.substring(contentStart, contentEnd))
            cursor = contentEnd + close.length
        }
    }

    /**
     * Index just past the `>` of the first `<name>` / `<name …>` opening
     * tag at or after [from], or null when there is none. A `<name` prefix
     * followed by anything other than `>` or whitespace (e.g.
     * `<series_title_extra>`, `<anime/>`) is not this tag and is skipped.
     */
    private fun openTagContentStart(text: String, open: String, from: Int): Int? {
        var searchFrom = from
        while (true) {
            val start = text.indexOf(open, searchFrom)
            if (start < 0) return null
            val afterName = start + open.length
            if (afterName >= text.length) return null
            val boundary = text[afterName]
            if (boundary == '>') return afterName + 1
            if (boundary.isWhitespace()) {
                // Attribute values may contain '>' (hunt9 L1): scan
                // respecting quotes.
                var i = afterName
                var quote: Char? = null
                while (i < text.length) {
                    val c = text[i]
                    when {
                        quote != null -> if (c == quote) quote = null
                        c == '"' || c == '\'' -> quote = c
                        c == '>' -> return i + 1
                    }
                    i++
                }
                return null
            }
            searchFrom = afterName
        }
    }

    /** Inner text of the first `<name>…</name>` in [block], or "" when absent. */
    private fun tag(block: String, name: String): String {
        val contentStart = openTagContentStart(block, "<$name", 0) ?: return ""
        val contentEnd = block.indexOf("</$name>", contentStart)
        if (contentEnd < 0) return ""
        var value = block.substring(contentStart, contentEnd).trim()
        if (value.startsWith("<![CDATA[")) {
            value = value.removePrefix("<![CDATA[")
            val end = value.indexOf("]]>")
            if (end >= 0) value = value.substring(0, end)
        }
        return decodeEntities(value).trim()
    }

    /**
     * Removes XML comments and escapes CDATA contents (hunt9 L1), so
     * a comment/CDATA containing a closing tag cannot trick the tag
     * scanner. CDATA text round-trips through [decodeEntities].
     */
    private fun sanitizeXml(text: String): String {
        if (!text.contains("<!--") && !text.contains("<![CDATA[")) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("<!--", i) -> {
                    val end = text.indexOf("-->", i + 4)
                    i = if (end < 0) text.length else end + 3
                }
                text.startsWith("<![CDATA[", i) -> {
                    val end = text.indexOf("]]>", i + 9)
                    val contentEnd = if (end < 0) text.length else end
                    for (c in text.substring(i + 9, contentEnd)) {
                        when (c) {
                            '&' -> out.append("&amp;")
                            '<' -> out.append("&lt;")
                            '>' -> out.append("&gt;")
                            else -> out.append(c)
                        }
                    }
                    i = if (end < 0) text.length else end + 3
                }
                else -> out.append(text[i++])
            }
        }
        return out.toString()
    }

    /**
     * Single-pass entity decoding (hunt9 L1): `&amp;#60;` decodes to
     * the literal `&#60;`, never double-decodes to `<`.
     */
    private fun decodeEntities(value: String): String {
        if ('&' !in value) return value
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c != '&') {
                out.append(c); i++; continue
            }
            val semi = value.indexOf(';', i + 1)
            if (semi < 0 || semi - i > 12) {
                out.append(c); i++; continue
            }
            val entity = value.substring(i + 1, semi)
            val decoded: String? = when (entity) {
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "amp" -> "&"
                else -> when {
                    entity.startsWith("#x") || entity.startsWith("#X") ->
                        entity.drop(2).toIntOrNull(16)?.let(::codePointOrNull)
                    entity.startsWith("#") ->
                        entity.drop(1).toIntOrNull()?.let(::codePointOrNull)
                    else -> null
                }
            }
            if (decoded == null) {
                out.append(c); i++
            } else {
                out.append(decoded); i = semi + 1
            }
        }
        return out.toString()
    }

    /**
     * Decodes a numeric entity only when it is a valid, non-surrogate code
     * point. `Character.toChars` throws on out-of-range values, and lone
     * surrogates cannot be encoded as UTF-8, so malformed exports would
     * otherwise crash the import.
     */
    private fun codePointOrNull(value: Int): String? =
        if (Character.isValidCodePoint(value) && value !in 0xD800..0xDFFF) {
            String(Character.toChars(value))
        } else {
            null
        }
}
