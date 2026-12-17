package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun `plain versions compare numerically`() {
        assertEquals(0, UpdateChecker.compareVersions("0.6.1", "0.6.1"))
        assertTrue(UpdateChecker.compareVersions("0.6.2", "0.6.1") > 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1", "0.6.2") < 0)
        assertTrue(UpdateChecker.compareVersions("0.10.0", "0.9.9") > 0)
        assertTrue(UpdateChecker.compareVersions("1.0", "0.9.9") > 0)
        assertEquals(0, UpdateChecker.compareVersions("1.0.0+build5", "1.0.0"))
    }

    @Test
    fun `apk asset without url falls back to release page`() {
        val info = UpdateChecker.parseRelease(
            """{"tag_name":"v9.9.9","body":"notes","html_url":"https://github.com/eggBrainX/Seriee/releases/tag/v9.9.9",
                "assets":[{"name":"Seriee.apk"}]}"""
        )
        assertEquals("9.9.9", info?.version)
        assertNull(info?.apkUrl)
        assertEquals("https://github.com/eggBrainX/Seriee/releases/tag/v9.9.9", info?.pageUrl)
    }

    @Test
    fun `later apk asset with url wins over url-less one`() {
        val info = UpdateChecker.parseRelease(
            """{"tag_name":"v9.9.9","html_url":"https://github.com/eggBrainX/Seriee/releases/tag/v9.9.9",
                "assets":[{"name":"a.apk","browser_download_url":""},
                          {"name":"b.apk","browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v9.9.9/b.apk"}]}"""
        )
        assertEquals("https://github.com/eggBrainX/Seriee/releases/download/v9.9.9/b.apk", info?.apkUrl)
    }

    @Test
    fun `prerelease is older than the same release`() {
        assertTrue(UpdateChecker.compareVersions("0.6.1-beta", "0.6.1") < 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1", "0.6.1-beta") > 0)
        assertTrue(UpdateChecker.compareVersions("0.6.2-beta", "0.6.1") > 0)
    }

    @Test
    fun `prerelease identifiers compare in order`() {
        assertTrue(UpdateChecker.compareVersions("0.6.1-beta.2", "0.6.1-beta.1") > 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1-beta", "0.6.1-beta.1") < 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1-alpha", "0.6.1-beta") < 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1-1", "0.6.1-alpha") < 0)
        assertEquals(0, UpdateChecker.compareVersions("0.6.1-rc.1", "0.6.1-rc.1"))
    }

    @Test
    fun `update urls are pinned to github https hosts`() {
        // #338: only HTTPS on github.com / the release-asset CDN may
        // be handed to ACTION_VIEW.
        assertTrue(
            UpdateChecker.isTrustedUpdateUrl(
                "https://github.com/eggBrainX/Seriee/releases/download/v0.6.2/Seriee.apk"
            )
        )
        assertTrue(
            UpdateChecker.isTrustedUpdateUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/x.apk"
            )
        )
        assertFalse(UpdateChecker.isTrustedUpdateUrl("http://github.com/x.apk"))
        assertFalse(UpdateChecker.isTrustedUpdateUrl("https://github.com.evil.com/x.apk"))
        assertFalse(UpdateChecker.isTrustedUpdateUrl("https://evilgithub.com/x.apk"))
        assertFalse(UpdateChecker.isTrustedUpdateUrl("intent://github.com/x#Intent;end"))
        assertFalse(UpdateChecker.isTrustedUpdateUrl(""))
        assertFalse(UpdateChecker.isTrustedUpdateUrl("not a url"))
    }

    @Test
    fun `update apk file name is versioned`() {
        assertEquals("seriee-0.8.2.apk", UpdateChecker.updateFileName("0.8.2"))
        assertEquals("seriee-0.8.1.5.apk", UpdateChecker.updateFileName("0.8.1.5"))
    }

    @Test
    fun `apk asset matching the device abi is preferred`() {
        val info = UpdateChecker.parseRelease(
            """{"tag_name":"v0.8.2","html_url":"https://github.com/eggBrainX/Seriee/releases/tag/v0.8.2",
                "assets":[{"name":"Seriee-v0.8.2-x86_64.apk","browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-x86_64.apk"},
                          {"name":"Seriee-v0.8.2-arm64-v8a.apk","browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-arm64-v8a.apk"},
                          {"name":"Seriee-v0.8.2-universal.apk","browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-universal.apk"}]}""",
            deviceAbis = listOf("arm64-v8a", "armeabi-v7a")
        )
        assertEquals(
            "https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-arm64-v8a.apk",
            info?.apkUrl
        )
    }

    @Test
    fun `abi preference order decides between supported abis`() {
        val info = UpdateChecker.parseRelease(
            """{"tag_name":"v0.8.2","assets":[{"name":"Seriee-v0.8.2-armeabi-v7a.apk","browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-armeabi-v7a.apk"},
                          {"name":"Seriee-v0.8.2-arm64-v8a.apk","browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-arm64-v8a.apk"}]}""",
            deviceAbis = listOf("armeabi-v7a", "arm64-v8a")
        )
        assertEquals(
            "https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-armeabi-v7a.apk",
            info?.apkUrl
        )
    }

    @Test
    fun `universal apk is the fallback when no abi specific asset matches`() {
        val info = UpdateChecker.parseRelease(
            """{"tag_name":"v0.8.2","assets":[{"name":"Seriee-v0.8.2-arm64-v8a.apk","browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-arm64-v8a.apk"},
                          {"name":"Seriee-v0.8.2-universal.apk","browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-universal.apk"}]}""",
            deviceAbis = listOf("x86")
        )
        assertEquals(
            "https://github.com/eggBrainX/Seriee/releases/download/v0.8.2/Seriee-v0.8.2-universal.apk",
            info?.apkUrl
        )
    }

    @Test
    fun `whats new section is extracted and markdown stripped`() {
        val body = """
            ### Seriee 0.8.1

            Signed release built from commit `e3b1451`.

            **What's new**

            - Bug fixes: **Library** filter labels are visible again

            ### Verify the download

            ```bash
            sha256sum -c SHA256SUMS.txt
            ```
        """.trimIndent()
        assertEquals(
            "Seriee 0.8.1\n\nSigned release built from commit e3b1451.\n\nWhat's new\n\n" +
                "- Bug fixes: Library filter labels are visible again",
            UpdateChecker.cleanNotesForDisplay(body)
        )
    }

    @Test
    fun `body without whats new section is cleaned not emptied`() {
        val body = "### Notes\nSome **bold** `code` text\n```\nsha256sum -c X\n```"
        assertEquals(
            "Notes\nSome bold code text\nsha256sum -c X",
            UpdateChecker.cleanNotesForDisplay(body)
        )
    }
}
