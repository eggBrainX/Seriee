package com.seriee.app.data

/**
 * Small in-memory conditional-request cache for metadata GETs.
 *
 * Metadata endpoints (TVMaze show/episodes especially) are re-fetched on
 * every airing refresh and form fetch, and the previous plain
 * [java.net.HttpURLConnection] path had no HTTP cache at all: every
 * repeat paid the full body. This keeps the validators (ETag /
 * Last-Modified) plus the body of recent responses so a repeat can send
 * If-None-Match / If-Modified-Since and reuse the body on a 304.
 *
 * Deliberately in-memory only and conservative:
 * - URLs carrying credentials (`api_key=` / `apikey=`, i.e. TMDB/OMDb)
 *   are never cached, so a user API key never sits in a cache key.
 * - Only responses that actually sent a validator are stored, and only
 *   up to [MAX_ENTRY_CHARS] each, [MAX_ENTRIES] total (LRU eviction).
 * - Bodies still go through the caller's size/depth bounds when first
 *   read; a 304 reuses exactly the text that passed those bounds.
 */
internal object HttpConditionalCache {

    internal data class Entry(
        val etag: String?,
        val lastModified: String?,
        val body: String,
    )

    private const val MAX_ENTRIES = 64
    private const val MAX_ENTRY_CHARS = 2 * 1024 * 1024

    // Access-ordered so eviction drops the least recently used entry.
    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
            size > MAX_ENTRIES
    }

    /** Credentialed URLs must never become cache keys. */
    internal fun isCacheable(url: String): Boolean {
        val lower = url.lowercase()
        return "api_key=" !in lower && "apikey=" !in lower
    }

    @Synchronized
    fun get(url: String): Entry? = if (isCacheable(url)) entries[url] else null

    @Synchronized
    fun put(url: String, etag: String?, lastModified: String?, body: String) {
        if (!isCacheable(url)) return
        if (etag.isNullOrBlank() && lastModified.isNullOrBlank()) return
        if (body.length > MAX_ENTRY_CHARS) return
        entries[url] = Entry(etag?.takeIf { it.isNotBlank() }, lastModified?.takeIf { it.isNotBlank() }, body)
    }

    @Synchronized
    internal fun clearForTest() = entries.clear()

    @Synchronized
    internal fun sizeForTest(): Int = entries.size
}
