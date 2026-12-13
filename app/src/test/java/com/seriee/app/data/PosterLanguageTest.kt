package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Poster language preference (issue #439): TMDB poster selection prefers
 * the requested language, then a textless poster, then gives up so the
 * caller keeps the primary poster; Original never overrides.
 */
class PosterLanguageTest {

    private fun poster(path: String, lang: String?, votes: Int = 0, avg: Double = 0.0) =
        TmdbPosterDto(file_path = path, iso_639_1 = lang, vote_count = votes, vote_average = avg)

    @Test
    fun `picks highest voted poster in the requested language`() {
        val posters = listOf(
            poster("/en-low.jpg", "en", votes = 2, avg = 9.0),
            poster("/ja.jpg", "ja", votes = 50),
            poster("/en-high.jpg", "en", votes = 10, avg = 5.0),
        )
        assertEquals("/en-high.jpg", selectTmdbPosterPath(posters, PosterLanguage.English))
        assertEquals("/ja.jpg", selectTmdbPosterPath(posters, PosterLanguage.Japanese))
    }

    @Test
    fun `falls back to textless poster when language missing`() {
        val posters = listOf(
            poster("/en.jpg", "en", votes = 99),
            poster("/textless.jpg", null, votes = 1),
        )
        assertEquals("/textless.jpg", selectTmdbPosterPath(posters, PosterLanguage.Indonesian))
    }

    @Test
    fun `returns null when no variant matches so caller keeps current poster`() {
        val posters = listOf(poster("/en.jpg", "en", votes = 99))
        assertNull(selectTmdbPosterPath(posters, PosterLanguage.Japanese))
        assertNull(selectTmdbPosterPath(emptyList(), PosterLanguage.English))
        assertNull(selectTmdbPosterPath(listOf(poster("", "ja")), PosterLanguage.Japanese))
    }

    @Test
    fun `original never overrides`() {
        val posters = listOf(poster("/ja.jpg", "ja", votes = 99), poster("/x.jpg", null))
        assertNull(selectTmdbPosterPath(posters, PosterLanguage.Original))
    }

    @Test
    fun `preference parsing is tolerant`() {
        assertEquals(PosterLanguage.Japanese, PosterLanguage.fromName("Japanese"))
        assertEquals(PosterLanguage.Original, PosterLanguage.fromName("bogus"))
        assertEquals(PosterLanguage.Original, PosterLanguage.fromName(null))
        assertEquals(PosterLanguage.Indonesian, PosterLanguage.fromNameOrNull("Indonesian"))
        assertNull(PosterLanguage.fromNameOrNull(""))
        assertNull(PosterLanguage.fromNameOrNull(null))
    }
}
