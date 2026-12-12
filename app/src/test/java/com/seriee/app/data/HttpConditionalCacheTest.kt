package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * The conditional-request cache must never key on credentialed URLs and
 * must only store responses that sent a validator.
 */
class HttpConditionalCacheTest {

    @Before
    fun setUp() = HttpConditionalCache.clearForTest()

    @Test
    fun `stores and returns validators with the body`() {
        val url = "https://api.tvmaze.com/shows/1/episodes"
        HttpConditionalCache.put(url, "\"abc\"", "Wed, 01 Jan 2025 00:00:00 GMT", "[]")
        val entry = HttpConditionalCache.get(url)
        assertEquals("\"abc\"", entry?.etag)
        assertEquals("Wed, 01 Jan 2025 00:00:00 GMT", entry?.lastModified)
        assertEquals("[]", entry?.body)
    }

    @Test
    fun `credentialed urls are never cached`() {
        val tmdb = "https://api.themoviedb.org/3/search/movie?api_key=secret&query=x"
        val omdb = "https://www.omdbapi.com/?apikey=secret&s=x"
        HttpConditionalCache.put(tmdb, "\"a\"", null, "{}")
        HttpConditionalCache.put(omdb, "\"b\"", null, "{}")
        assertNull(HttpConditionalCache.get(tmdb))
        assertNull(HttpConditionalCache.get(omdb))
        assertEquals(0, HttpConditionalCache.sizeForTest())
    }

    @Test
    fun `responses without validators are not stored`() {
        val url = "https://api.tvmaze.com/shows/2"
        HttpConditionalCache.put(url, null, null, "{}")
        HttpConditionalCache.put(url, "  ", "", "{}")
        assertNull(HttpConditionalCache.get(url))
    }

    @Test
    fun `oversized bodies are not stored`() {
        val url = "https://api.tvmaze.com/shows/3/episodes"
        HttpConditionalCache.put(url, "\"big\"", null, "x".repeat(2 * 1024 * 1024 + 1))
        assertNull(HttpConditionalCache.get(url))
    }

    @Test
    fun `least recently used entries are evicted past the cap`() {
        repeat(70) { i ->
            HttpConditionalCache.put("https://api.tvmaze.com/shows/$i", "\"e$i\"", null, "{}")
        }
        assertEquals(64, HttpConditionalCache.sizeForTest())
        assertNull(HttpConditionalCache.get("https://api.tvmaze.com/shows/0"))
    }
}
