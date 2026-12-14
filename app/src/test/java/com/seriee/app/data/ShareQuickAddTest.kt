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
    fun myDramaListBrowserShareParsesIdAndSubjectTitle() {
        // Browser share: subject is the page title, text is the URL.
        val r = ShareQuickAdd.parse(
            "https://mydramalist.com/808230-choeae-debwi-makeuryeoda-naege",
            "My Idol, My Debut (2026) - MyDramaList",
        )!!
        assertEquals("MyDramaList", r.source)
        assertEquals("808230", r.sourceId)
        assertEquals("My Idol, My Debut", r.titleHint)
        assertEquals(MediaType.Series, r.typeHint)
    }

    @Test
    fun myDramaListLinkWithoutSubjectFallsBackToSlug() {
        val r = ShareQuickAdd.parse("https://www.mydramalist.com/12345-my-dearest")!!
        assertEquals("MyDramaList", r.source)
        assertEquals("12345", r.sourceId)
        assertEquals("my dearest", r.titleHint)
        // Non-title MDL pages and spoofed hosts do not parse as MDL.
        assertNull(ShareQuickAdd.parseUrl("https://mydramalist.com/dramalist/username"))
        assertNull(ShareQuickAdd.parseUrl("https://mydramalist.com.evil.example/1-x"))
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

        val mdlItem = item.copy(source = "MyDramaList", sourceId = "808230")
        val mdlReq = ShareQuickAdd.parse("https://mydramalist.com/808230-choeae-debwi")!!
        assertEquals(mdlItem, ShareQuickAdd.findDuplicate(mdlReq, listOf(mdlItem)))
    }

    @Test
<<<<<<< HEAD
    fun mangaLinksKeepOnlyTitleHint() {
        val ani = ShareQuickAdd.parse("https://anilist.co/manga/30002/Berserk")!!
        assertEquals("", ani.source)
        assertEquals("", ani.sourceId)
        assertEquals("Berserk", ani.titleHint)
        assertNull(ani.typeHint)
        val mal = ShareQuickAdd.parse("https://myanimelist.net/manga/2/Berserk")!!
        assertEquals("", mal.source)
        assertEquals("", mal.sourceId)
    }

    @Test
    fun findDuplicateRespectsType() {
        val request = ShareQuickAddRequest(
            source = "TMDB", sourceId = "123", typeHint = MediaType.Movie
        )
        val series = MediaItem(
            id = "s", title = "Show", type = MediaType.Series,
            status = WatchStatus.Watching, poster = "",
            source = "TMDB", sourceId = "123"
        )
        assertNull(ShareQuickAdd.findDuplicate(request, listOf(series)))
        val movie = series.copy(id = "m", type = MediaType.Movie)
        assertEquals(movie, ShareQuickAdd.findDuplicate(request, listOf(series, movie)))
    }

    @Test
    fun anilistLinkageTrustedOnlyAfterFetchConfirmation() {
        // Shared link, no fetch applied: untrusted.
        assertEquals(false, ShareQuickAdd.isLinkageTrusted("AniList", "1", null, null, false, true))
        // Fetch confirmed exactly this id: trusted.
        assertEquals(true, ShareQuickAdd.isLinkageTrusted("AniList", "1", "AniList", "1", false, false))
        // Fetch confirmed a different id: still untrusted.
        assertEquals(false, ShareQuickAdd.isLinkageTrusted("AniList", "1", "AniList", "2", false, true))
        // Unchanged from the edited item: stored flag carries over.
        assertEquals(false, ShareQuickAdd.isLinkageTrusted("AniList", "1", null, null, true, false))
        assertEquals(true, ShareQuickAdd.isLinkageTrusted("AniList", "1", null, null, true, true))
        // Non-AniList read-only linkage keeps trusted-by-default.
        assertEquals(true, ShareQuickAdd.isLinkageTrusted("TMDB", "1", null, null, false, false))
    }
=======
    fun duplicateRequiresSameTypeWhenLinkCarriesOne() {
        val series = MediaItem(
            id = "s", title = "Show", type = MediaType.Series,
            status = WatchStatus.Watching, poster = "", source = "TMDB", sourceId = "123",
        )
        val movieReq = ShareQuickAdd.parse("https://www.themoviedb.org/movie/123-some-film")!!
        assertEquals(null, ShareQuickAdd.findDuplicate(movieReq, listOf(series)))
        val tvReq = ShareQuickAdd.parse("https://www.themoviedb.org/tv/123-some-show")!!
        assertEquals(series, ShareQuickAdd.findDuplicate(tvReq, listOf(series)))
    }

>>>>>>> e89f7de3 (fix(sync): harden sync packets, shared lists and misc data merges)
}
