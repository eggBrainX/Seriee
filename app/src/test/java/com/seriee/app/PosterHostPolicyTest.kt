package com.seriee.app

import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterHostPolicyTest {

    @After
    fun resetApprovedHosts() {
        PosterHostPolicy.seedUserApprovedHosts(emptySet())
    }

    @Test
    fun `poster CDN hosts of the app's own sources are allowed`() {
        assertTrue(PosterHostPolicy.isAllowedHost("s4.anilist.co"))
        assertTrue(PosterHostPolicy.isAllowedHost("image.tmdb.org"))
        assertTrue(PosterHostPolicy.isAllowedHost("static.tvmaze.com"))
        assertTrue(PosterHostPolicy.isAllowedHost("cdn.myanimelist.net"))
        assertTrue(PosterHostPolicy.isAllowedHost("m.media-amazon.com"))
        assertTrue(PosterHostPolicy.isAllowedHost("myanimelist.cdn-dena.com"))
    }

    @Test
    fun `lookalike and unrelated hosts are blocked`() {
        assertFalse(PosterHostPolicy.isAllowedHost("anilist.co.evil.com"))
        assertFalse(PosterHostPolicy.isAllowedHost("evilanilist.co"))
        assertFalse(PosterHostPolicy.isAllowedHost("tmdb.org.evil.io"))
        assertFalse(PosterHostPolicy.isAllowedHost("nottmdb.org"))
        assertFalse(PosterHostPolicy.isAllowedHost("tracker.example.com"))
        // The legacy MAL host is exact-match only: other tenants of the
        // shared CDN domain stay blocked.
        assertFalse(PosterHostPolicy.isAllowedHost("cdn-dena.com"))
        assertFalse(PosterHostPolicy.isAllowedHost("other-tenant.cdn-dena.com"))
        // #335: CDN hosts are exact — sibling subdomains of the same
        // registrable domain are not allowlisted.
        assertFalse(PosterHostPolicy.isAllowedHost("anilist.co"))
        assertFalse(PosterHostPolicy.isAllowedHost("cdn.anilist.co"))
        assertFalse(PosterHostPolicy.isAllowedHost("www.themoviedb.org"))
        assertFalse(PosterHostPolicy.isAllowedHost("api.tvmaze.com"))
        assertFalse(PosterHostPolicy.isAllowedHost("myanimelist.net"))
        assertFalse(PosterHostPolicy.isAllowedHost("images.media-amazon.com"))
        assertFalse(PosterHostPolicy.isAllowedHost("evil.s4.anilist.co"))
    }

    @Test
    fun `LAN and loopback hosts are blocked`() {
        assertFalse(PosterHostPolicy.isAllowedHost("192.168.1.10"))
        assertFalse(PosterHostPolicy.isAllowedHost("10.0.0.5"))
        assertFalse(PosterHostPolicy.isAllowedHost("localhost"))
    }

    @Test
    fun `user approved hosts are allowed, case-insensitively`() {
        assertFalse(PosterHostPolicy.isAllowedHost("posters.example.org"))
        assertTrue(PosterHostPolicy.approveUserHost("Posters.Example.ORG"))
        assertTrue(PosterHostPolicy.isAllowedHost("posters.example.org"))
        // Approving twice reports no change the second time.
        assertFalse(PosterHostPolicy.approveUserHost("posters.example.org"))
    }

    @Test
    fun `seeded approved hosts replace the previous set`() {
        PosterHostPolicy.seedUserApprovedHosts(setOf("a.example.org"))
        assertTrue(PosterHostPolicy.isAllowedHost("a.example.org"))
        PosterHostPolicy.seedUserApprovedHosts(setOf("b.example.org"))
        assertFalse(PosterHostPolicy.isAllowedHost("a.example.org"))
        assertTrue(PosterHostPolicy.isAllowedHost("b.example.org"))
    }

    @Test
    fun `approvable host comes only from https poster urls`() {
        assertEquals(
            "posters.example.org",
            PosterHostPolicy.approvableHostOf("https://posters.example.org/x.jpg")
        )
        assertEquals(
            "posters.example.org",
            PosterHostPolicy.approvableHostOf("  https://posters.example.org:8443/x.jpg  ")
        )
        assertNull(PosterHostPolicy.approvableHostOf("http://posters.example.org/x.jpg"))
        assertNull(PosterHostPolicy.approvableHostOf("posters/local.jpg"))
        assertNull(PosterHostPolicy.approvableHostOf(""))
        assertNull(PosterHostPolicy.approvableHostOf("not a url"))
    }

    @Test
    fun `host check throws for blocked hosts and passes allowed ones`() {
        checkPosterHostAllowed("https://s4.anilist.co/file/anilistcdn/media/anime/cover/x.jpg".toHttpUrl())
        assertThrows(IOException::class.java) {
            checkPosterHostAllowed("https://tracker.example.com/unique-token.jpg".toHttpUrl())
        }
        assertThrows(IOException::class.java) {
            checkPosterHostAllowed("https://192.168.1.10/poster.jpg".toHttpUrl())
        }
    }
}
