package com.seriee.app.data

/**
 * Small in-memory conditional-request cache for metadata GETs.
 *
 * Hunt10 H3 hardening:
 * - A fresh 200 without a validator, an oversized body, a
 *   `Cache-Control: no-store/private` response, or an error response
 *   EVICTS any previous entry — the old entry used to survive and a
 *   later 304 resurrected the pre-update body.
 * - Total retained chars are bounded ([MAX_TOTAL_CHARS]), not just
 *   entry count: 64 x 2M chars pinned ~256 MB for process life.
 * - Entries expire after [TTL_MS]; there is no indefinite revalidation.
 * - Credentialed URLs are never cached: any credential-looking query
 *   parameter (api_key/apikey/token/key/secret/auth, incl. encoded
 *   `api_key%3D`) disqualifies the URL, so search terms and keys do
 *   not sit in cache keys. Search URLs (q=/query=/s=) are not cached
 *   either — user search terms are not retained.
 */
internal object HttpConditionalCache {

    internal data class Entry(
        val etag: String?,
        val lastModified: String?,
        val body: String,
        val storedAt: Long = System.currentTimeMillis(),
    )

    private const val MAX_ENTRIES = 32
    private const val MAX_ENTRY_CHARS = 512 * 1024
    private const val MAX_TOTAL_CHARS = 4 * 1024 * 1024
    private const val TTL_MS = 6L * 60 * 60 * 1000

    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
            size > MAX_ENTRIES
    }

    private val credentialParams = listOf(
        "api_key", "apikey", "token", "secret", "auth", "password", "key",
    )

    /** Credentialed / search URLs must never become cache keys. */
    internal fun isCacheable(url: String): Boolean {
        val lower = url.lowercase()
        val query = lower.substringAfter('?', "")
        if (query.isEmpty()) return true
        val params = query.split('&').map { it.substringBefore('=') }
        if (params.any { it in credentialParams }) return false
        if ("api_key%3d" in lower || "apikey%3d" in lower || "token%3d" in lower) {
            return false
        }
        // User search terms are not retained as cache keys.
        if (params.any { it == "q" || it == "query" || it == "s" || it == "search" }) {
            return false
        }
        return true
    }

    @Synchronized
    fun get(url: String): Entry? {
        if (!isCacheable(url)) return null
        val entry = entries[url] ?: return null
        if (System.currentTimeMillis() - entry.storedAt > TTL_MS) {
            entries.remove(url)
            return null
        }
        return entry
    }

    @Synchronized
    fun put(
        url: String,
        etag: String?,
        lastModified: String?,
        body: String,
        cacheControl: String? = null,
    ) {
        if (!isCacheable(url)) return
        val cc = cacheControl?.lowercase().orEmpty()
        if ("no-store" in cc || "private" in cc || "no-cache" in cc ||
            (etag.isNullOrBlank() && lastModified.isNullOrBlank()) ||
            body.length > MAX_ENTRY_CHARS
        ) {
            // Never leave a stale entry behind a fresher response.
            entries.remove(url)
            return
        }
        entries[url] = Entry(
            etag?.takeIf { it.isNotBlank() },
            lastModified?.takeIf { it.isNotBlank() },
            body,
        )
        // Bound total retained chars, evicting least-recently-used.
        var total = entries.values.sumOf { it.body.length }
        val iterator = entries.entries.iterator()
        while (total > MAX_TOTAL_CHARS && iterator.hasNext()) {
            val eldest = iterator.next()
            total -= eldest.value.body.length
            iterator.remove()
        }
    }

    @Synchronized
    fun evict(url: String) {
        entries.remove(url)
    }

    @Synchronized
    internal fun clearForTest() = entries.clear()

    @Synchronized
    internal fun sizeForTest(): Int = entries.size
}
