package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.OffsetDateTime

/**
 * Decoder tolerance (Review Focus #2): a malformed element or a
 * float-typed numeric field in one provider entry must not blank the
 * whole page — the former org.json code skipped bad elements, treated
 * non-array containers as absent, and read numbers via Number.intValue().
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetworkJsonTest {

    @Test
    fun `anilist page skips null and junk elements and tolerates wrong-type containers and float counts`() {
        val json = """{"data":{"Page":{"media":[
            {"id":1,"title":{"english":"Good One"},"format":"TV","episodes":24.0,"status":"FINISHED","genres":"Action"},
            null,
            "junk",
            {"id":2,"title":{"english":"Good Two"},"format":"TV","episodes":12,"status":"RELEASING","nextAiringEpisode":{"episode":3,"airingAt":1795788000}}
        ]}}}"""

        val results = parseAniListPage(json, "Good")

        assertEquals(listOf("1", "2"), results.map { it.sourceId })
        assertEquals(listOf(24), results[0].seasonEpisodeCounts)
        assertEquals(emptyList<String>(), results[0].tags)
        assertEquals(3, results[1].nextEpisode)
    }

    @Test
    fun `tvmaze episodes skip malformed elements and accept string and float numerics`() {
        val future = OffsetDateTime.parse("2026-11-27T15:00:00+00:00")
        val json = """
            [
              {"season":3,"number":8,"airstamp":"2026-11-20T15:00:00+00:00"},
              null,
              "junk",
              {"season":"3","number":9.0,"airstamp":"$future"}
            ]
        """.trimIndent()

        val episodes = decodeNetworkJsonList<TvmazeEpisodeDto>(json)
        val schedule = parseTvmazeSchedule(episodes, future.toInstant().minusSeconds(3600).toEpochMilli())

        assertEquals(9, schedule.nextEpisode)
        assertEquals(3, schedule.nextEpisodeSeason)
        assertEquals(1, schedule.airedCount)
        assertTrue(schedule.nextAirAt != null)
    }
    @Test
    fun `credential bearing urls are detected and unparseable fails closed`() {
        assertTrue(isCredentialBearingUrl("https://graphql.anilist.co"))
        assertTrue(isCredentialBearingUrl("https://api.themoviedb.org/3/search?api_key=x"))
        assertTrue(isCredentialBearingUrl("https://example.com/?apikey=x"))
        assertTrue(isCredentialBearingUrl("not a url"))
        assertEquals(false, isCredentialBearingUrl("https://api.tvmaze.com/search/shows?q=x"))
    }
}
