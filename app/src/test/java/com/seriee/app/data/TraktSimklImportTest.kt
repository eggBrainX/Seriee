package com.seriee.app.data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetSocketAddress

class TraktSimklImportTest {

    // ------------------------------------------------------------- mapper

    @Test
    fun `maps a Trakt watched series and movie`() {
        val items = ImportMapper.fromTrakt(
            listOf(
                TraktEntry(
                    id = 1390, title = "Breaking Bad", movie = false, year = 2008,
                    progress = 62, totalEpisodes = 62, score10 = 10.0,
                    status = "completed", genres = listOf("drama", "crime"),
                    description = "A teacher cooks."
                ),
                TraktEntry(
                    id = 28, title = "The Dark Knight", movie = true, year = 2008,
                    progress = 1, totalEpisodes = 1, score10 = 9.0,
                    status = "completed", genres = listOf("action"),
                    description = "", rewatchCount = 2
                )
            )
        )
        val show = items[0]
        assertEquals("trakt-1390", show.id)
        assertEquals(MediaType.Series, show.type)
        assertEquals(WatchStatus.Completed, show.status)
        assertEquals(62, show.currentEp)
        assertEquals(62, show.totalEp)
        assertEquals(5, show.rating)
        assertEquals("Trakt", show.source)
        val movie = items[1]
        assertEquals(MediaType.Movie, movie.type)
        assertEquals(1, movie.currentEp)
        assertEquals(1, movie.totalEp)
        assertEquals(2, movie.rewatchCount)
    }

    @Test
    fun `Trakt watchlist maps to plan to watch with open total`() {
        val item = ImportMapper.fromTrakt(
            listOf(
                TraktEntry(
                    id = 5, title = "New Show", movie = false, year = 2026,
                    progress = 0, totalEpisodes = 0, score10 = 0.0,
                    status = "plantowatch", genres = emptyList(), description = ""
                )
            )
        ).single()
        assertEquals(WatchStatus.PlanToWatch, item.status)
        assertEquals(0, item.currentEp)
        assertTrue(item.totalEp >= 1)
    }

    @Test
    fun `maps Simkl statuses including legacy dropped`() {
        assertEquals(WatchStatus.Watching, ImportMapper.simklStatus("watching"))
        assertEquals(WatchStatus.OnHold, ImportMapper.simklStatus("hold"))
        assertEquals(WatchStatus.Dropped, ImportMapper.simklStatus("dropped"))
        assertEquals(WatchStatus.Dropped, ImportMapper.simklStatus("notinteresting"))
        assertEquals(WatchStatus.Completed, ImportMapper.simklStatus("completed"))
        assertEquals(WatchStatus.PlanToWatch, ImportMapper.simklStatus("plantowatch"))

        val item = ImportMapper.fromSimkl(
            listOf(
                SimklEntry(
                    id = 17465, title = "Game of Thrones", movie = false, year = 2011,
                    progress = 73, totalEpisodes = 73, score10 = 8.0,
                    status = "completed",
                    poster = "https://simkl.in/posters/16/abc_m.webp"
                )
            )
        ).single()
        assertEquals("simkl-17465", item.id)
        assertEquals(WatchStatus.Completed, item.status)
        assertEquals(4, item.rating)
        assertEquals("Simkl", item.source)
    }

    @Test
    fun `Simkl poster fragment becomes exact-host URL and junk is dropped`() {
        assertEquals(
            "https://simkl.in/posters/16/16913426086fc13_m.webp",
            SimklImportClient.simklPosterUrl("16/16913426086fc13")
        )
        assertEquals("", SimklImportClient.simklPosterUrl(null))
        assertEquals("", SimklImportClient.simklPosterUrl("../etc/passwd"))
        assertEquals("", SimklImportClient.simklPosterUrl("https://evil.example/x"))
    }

    // ------------------------------------------------------------- clients

    private fun serve(routes: Map<String, Pair<Int, String>>): Pair<HttpServer, String> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val (code, body) = routes.entries
                .firstOrNull { path.endsWith(it.key) }?.value
                ?: (404 to "{}")
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        return server to "http://127.0.0.1:${server.address.port}"
    }

    @Test
    fun `Trakt client merges watched watchlist and ratings`() = runBlocking {
        val (server, base) = serve(
            mapOf(
                "/watched/shows" to (200 to """
                    [{"plays":62,"last_watched_at":"2024-01-01T00:00:00.000Z",
                      "show":{"title":"Breaking Bad","year":2008,"ids":{"trakt":1390},
                              "overview":"Cook.","genres":["drama"],"status":"ended",
                              "aired_episodes":62},
                      "seasons":[
                        {"number":0,"episodes":[{"number":1,"plays":1}]},
                        {"number":1,"episodes":[{"number":1,"plays":1},{"number":2,"plays":1}]},
                        {"number":2,"episodes":[{"number":1,"plays":1}]}
                      ]}]
                """.trimIndent()),
                "/watched/movies" to (200 to """
                    [{"plays":3,"movie":{"title":"Heat","year":1995,"ids":{"trakt":7},
                      "genres":["crime"],"overview":"LA."}}]
                """.trimIndent()),
                "/watchlist/shows,movies" to (200 to """
                    [{"type":"show","show":{"title":"Severance","year":2022,
                      "ids":{"trakt":99},"status":"returning series","aired_episodes":19,
                      "genres":["sci-fi"]}},
                     {"type":"movie","movie":{"title":"Heat","year":1995,"ids":{"trakt":7}}}]
                """.trimIndent()),
                "/ratings/shows" to (200 to """
                    [{"rating":10,"show":{"title":"Breaking Bad","ids":{"trakt":1390}}}]
                """.trimIndent()),
                "/ratings/movies" to (200 to "[]")
            )
        )
        try {
            val entries = TraktImportClient(base).fetch("someuser", "client-id")
            assertEquals(3, entries.size)
            val show = entries.first { it.title == "Breaking Bad" }
            // Specials excluded: 2 + 1 regular episodes.
            assertEquals(3, show.progress)
            assertEquals(62, show.totalEpisodes)
            assertEquals("watching", show.status)
            assertEquals(10.0, show.score10, 0.0)
            val movie = entries.first { it.title == "Heat" }
            assertEquals("completed", movie.status)
            assertEquals(2, movie.rewatchCount)
            val planned = entries.first { it.title == "Severance" }
            assertEquals("plantowatch", planned.status)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `Trakt client requires a client id and maps 403`() = runBlocking {
        try {
            TraktImportClient("http://127.0.0.1:1").fetch("user", "  ")
            fail("expected MissingCredentials")
        } catch (e: ImportException) {
            assertEquals(ImportError.MissingCredentials, e.error)
        }
        val (server, base) = serve(mapOf("/watched/shows" to (403 to "{}")))
        try {
            TraktImportClient(base).fetch("user", "bad-key")
            fail("expected InvalidCredentials")
        } catch (e: ImportException) {
            assertEquals(ImportError.InvalidCredentials, e.error)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `Simkl client reads all-items buckets`() = runBlocking {
        val (server, base) = serve(
            mapOf(
                "/sync/all-items" to (200 to """
                    {"shows":[
                       {"status":"watching","user_rating":8,
                        "watched_episodes_count":10,"total_episodes_count":24,
                        "show":{"title":"Frieren","poster":"74/74415673dcdc9cdd",
                                "year":2023,"ids":{"simkl":123,"slug":"frieren"}}}],
                     "movies":[
                       {"status":"completed","user_rating":9,
                        "watched_episodes_count":0,"total_episodes_count":0,
                        "movie":{"title":"Spirited Away","poster":null,
                                 "year":2001,"ids":{"simkl":456}}}],
                     "anime":[
                       {"status":"completed","anime_type":"movie","user_rating":10,
                        "watched_episodes_count":1,"total_episodes_count":1,
                        "show":{"title":"Your Name","poster":"11/abc",
                                "year":2016,"ids":{"simkl":789}}}]}
                """.trimIndent())
            )
        )
        try {
            val entries = SimklImportClient(base).fetch("client-id", "token")
            assertEquals(3, entries.size)
            val show = entries.first { it.title == "Frieren" }
            assertEquals(false, show.movie)
            assertEquals(10, show.progress)
            assertEquals(24, show.totalEpisodes)
            assertEquals(8.0, show.score10, 0.0)
            assertEquals(
                "https://simkl.in/posters/74/74415673dcdc9cdd_m.webp",
                show.poster
            )
            val movie = entries.first { it.title == "Spirited Away" }
            assertTrue(movie.movie)
            assertEquals(1, movie.progress)
            val animeMovie = entries.first { it.title == "Your Name" }
            assertTrue(animeMovie.movie)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `Trakt client follows pagination across pages`() = runBlocking {
        fun show(id: Long, title: String) =
            """{"plays":1,"show":{"title":"$title","year":2020,"ids":{"trakt":$id},
               "status":"ended","aired_episodes":10},"seasons":[]}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val query = exchange.requestURI.query.orEmpty()
            fun respond(code: Int, body: String, pageCount: Int? = null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                if (pageCount != null) {
                    exchange.responseHeaders.add("X-Pagination-Page-Count", pageCount.toString())
                }
                exchange.sendResponseHeaders(code, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            when {
                path.endsWith("/watched/shows") && query.contains("page=2") ->
                    respond(200, "[${show(3, "Show Three")}]", pageCount = 2)
                path.endsWith("/watched/shows") ->
                    respond(200, "[${show(1, "Show One")},${show(2, "Show Two")}]", pageCount = 2)
                else -> respond(200, "[]")
            }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val entries = TraktImportClient(base).fetch("someuser", "client-id")
            assertEquals(
                setOf("Show One", "Show Two", "Show Three"),
                entries.map { it.title }.toSet(),
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `Trakt client keeps earlier enrichment pages when a later page fails`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val query = exchange.requestURI.query.orEmpty()
            fun respond(code: Int, body: String, pageCount: Int? = null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                if (pageCount != null) {
                    exchange.responseHeaders.add("X-Pagination-Page-Count", pageCount.toString())
                }
                exchange.sendResponseHeaders(code, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            when {
                path.endsWith("/ratings/shows") && query.contains("page=2") ->
                    respond(500, "{}")
                path.endsWith("/ratings/shows") ->
                    respond(
                        200,
                        """[{"rating":8,"show":{"title":"Show One","ids":{"trakt":1}}}]""",
                        pageCount = 2,
                    )
                path.endsWith("/watched/shows") ->
                    respond(
                        200,
                        """[{"plays":1,"show":{"title":"Show One","year":2020,
                           "ids":{"trakt":1},"status":"ended","aired_episodes":10},
                           "seasons":[]}]""",
                    )
                else -> respond(200, "[]")
            }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val entries = TraktImportClient(base).fetch("someuser", "client-id")
            assertEquals(8.0, entries.single().score10, 0.0)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `Simkl client requires both credentials`() = runBlocking {
        try {
            SimklImportClient("http://127.0.0.1:1").fetch("client-id", "")
            fail("expected MissingCredentials")
        } catch (e: ImportException) {
            assertEquals(ImportError.MissingCredentials, e.error)
        }
    }

    @Test
    fun `Trakt pagination is page capped and flagged truncated`() = runBlocking {
        var watchedRequests = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val body: String
            if (path.endsWith("/watched/shows")) {
                watchedRequests++
                exchange.responseHeaders.add("X-Pagination-Page-Count", "100000")
                body = """[{"plays":1,"show":{"title":"Show $watchedRequests","year":2020,
                    "ids":{"trakt":$watchedRequests},"status":"ended","aired_episodes":10},
                    "seasons":[]}]"""
            } else {
                body = "[]"
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val result = TraktImportClient(base).fetchResult("someuser", "client-id")
            assertTrue(result.truncated)
            assertEquals(20, watchedRequests)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `Simkl client id travels in header not url`() = runBlocking {
        var seenQuery: String? = null
        var seenHeader: String? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            seenQuery = exchange.requestURI.rawQuery
            seenHeader = exchange.requestHeaders.getFirst("simkl-api-key")
            val body = """{"shows":[{"status":"watching","watched_episodes_count":1,
                "total_episodes_count":12,"show":{"title":"Show","year":2020,
                "ids":{"simkl":1}}}],"movies":[],"anime":[]}"""
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val entries = SimklImportClient(base).fetch("secret-client", "token")
            assertEquals(1, entries.size)
            assertEquals("secret-client", seenHeader)
            assertTrue(seenQuery.orEmpty().contains("client_id").not())
        } finally {
            server.stop(0)
        }
    }

}
