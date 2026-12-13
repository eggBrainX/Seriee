package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareQuickAddTest {

    @Test
    fun anilistLinkParsesIdAndSlugTitle() {
        val r = ShareQuickAdd.parse("Check this https://anilist.co/anime/154587/Sousou-no-Frieren/ out")!!
        assertEquals("AniList", r.source)
        assertEquals("154587", r.sourceId)
        assertEquals("Sousou no Frieren", r.titleHint)
        assertEquals(MediaType.Series, r.typeHint)
    }

    @Test
    fun malTmdbTvmazeImdbLinksParse() {
        val mal = ShareQuickAdd.parse("https://myanimelist.net/anime/52991/Sousou_no_Frieren")!!
        assertEquals("MyAnimeList", mal.source)
        assertEquals("52991", mal.sourceId)

        val tmdb = ShareQuickAdd.parse("https://www.themoviedb.org/movie/693134-dune-part-two")!!
        assertEquals("TMDB", tmdb.source)
        assertEquals("693134", tmdb.sourceId)
        assertEquals("dune part two", tmdb.titleHint)
        assertEquals(MediaType.Movie, tmdb.typeHint)

        val tv = ShareQuickAdd.parse("https://www.themoviedb.org/tv/95396-severance")!!
        assertEquals(MediaType.Series, tv.typeHint)

        val maze = ShareQuickAdd.parse("https://www.tvmaze.com/shows/47193/severance")!!
        assertEquals("TVMaze", maze.source)
        assertEquals("47193", maze.sourceId)

        val imdb = ShareQuickAdd.parse("https://www.imdb.com/title/tt11280740/", "Severance")!!
        assertEquals("OMDb", imdb.source)
        assertEquals("tt11280740", imdb.sourceId)
        assertEquals("Severance", imdb.titleHint)
    }

    @Test
    fun youtubeTrailerUsesSubjectCleaned() {
        val r = ShareQuickAdd.parse(
            "https://youtu.be/abc123",
            "Frieren: Beyond Journey's End - Official Trailer",
        )!!
        assertEquals("Frieren: Beyond Journey's End", r.titleHint)
        assertEquals("", r.source)
    }

    @Test
    fun unknownLinkAndLongBlobAreRejected() {
        assertNull(ShareQuickAdd.parse("https://example.com/some/page"))
        assertNull(ShareQuickAdd.parse("x".repeat(200)))
        assertNull(ShareQuickAdd.parse(""))
        assertNull(ShareQuickAdd.parse(null))
    }

    @Test
    fun plainShortTextIsTitleHint() {
        val r = ShareQuickAdd.parse("Frieren")!!
        assertEquals("Frieren", r.titleHint)
    }

    @Test
    fun spoofedHostsDoNotParse() {
        assertNull(ShareQuickAdd.parse("https://anilist.co.evil.example/anime/1/X"))
        assertNull(ShareQuickAdd.parse("https://evil-anilist.co/anime/1/X"))
        assertNull(ShareQuickAdd.parse("seriee://item/some-id"))
    }

    @Test
    fun duplicateMatchesSourceAndIdOnly() {
        val item = MediaItem(
            id = "a", title = "Frieren", type = MediaType.Series,
            status = WatchStatus.Watching, poster = "", source = "AniList", sourceId = "154587",
        )
        val req = ShareQuickAddRequest(source = "anilist", sourceId = "154587")
        assertEquals(item, ShareQuickAdd.findDuplicate(req, listOf(item)))
        assertNull(
            ShareQuickAdd.findDuplicate(
                ShareQuickAddRequest(source = "TMDB", sourceId = "154587"), listOf(item),
            ),
        )
        assertNull(ShareQuickAdd.findDuplicate(ShareQuickAddRequest(titleHint = "Frieren"), listOf(item)))
    }
}
