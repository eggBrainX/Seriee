package com.seriee.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files

/** Internal update download: progress math and the bounded copy loop. */
class UpdateDownloaderTest {

    @Test
    fun `fraction handles unknown and overflowing totals`() {
        assertEquals(0f, downloadFraction(done = 10, total = 0), 0.001f)
        assertEquals(0f, downloadFraction(done = 10, total = -1), 0.001f)
        assertEquals(0.5f, downloadFraction(done = 50, total = 100), 0.001f)
        assertEquals(1f, downloadFraction(done = 150, total = 100), 0.001f)
    }

    @Test
    fun `sizes format in MB independent of locale`() {
        assertEquals("1.0 MB", formatDownloadSize(1024 * 1024))
        assertEquals("0.5 MB", formatDownloadSize(512 * 1024))
        assertEquals("0.0 MB", formatDownloadSize(0))
    }

    @Test
    fun `copy reports progress and enforces the cap`() = runBlocking {
        val source = ByteArray(200_000) { (it % 251).toByte() }
        val out = ByteArrayOutputStream()
        val updates = mutableListOf<Long>()
        val copied = copyWithProgress(
            input = source.inputStream(),
            output = out,
            total = source.size.toLong(),
            maxBytes = 1_000_000L
        ) { done, total ->
            assertEquals(source.size.toLong(), total)
            updates += done
        }
        assertEquals(source.size.toLong(), copied)
        assertEquals(source.toList(), out.toByteArray().toList())
        assertEquals(copied, updates.last())

        try {
            copyWithProgress(
                input = source.inputStream(),
                output = ByteArrayOutputStream(),
                total = 0,
                maxBytes = 100_000L
            ) { _, _ -> }
            fail("expected DownloadTooLargeException")
        } catch (_: DownloadTooLargeException) {
            // expected
        }
    }

    @Test
    fun `copy fails when the body ends short of the declared length`() = runBlocking {
        val out = ByteArrayOutputStream()
        try {
            copyWithProgress(
                input = ByteArray(5).inputStream(),
                output = out,
                total = 10,
                maxBytes = 1_000
            ) { _, _ -> }
            fail("expected IOException for a truncated download")
        } catch (_: IOException) {
            // expected: a truncated APK must not be reported as downloaded
        }
    }

    @Test
    fun `copy rejects an oversized declared length before reading`() = runBlocking {
        var reads = 0
        val input = object : InputStream() {
            override fun read(): Int {
                reads++
                return -1
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                reads++
                return -1
            }
        }
        try {
            copyWithProgress(
                input = input,
                output = ByteArrayOutputStream(),
                total = 1_001,
                maxBytes = 1_000
            ) { _, _ -> }
            fail("expected DownloadTooLargeException")
        } catch (_: DownloadTooLargeException) {
            // expected
        }
        assertEquals(0, reads)
    }

    @Test
    fun `unknown declared length does not count as truncated`() = runBlocking {
        val source = ByteArray(1234) { 7 }
        val out = ByteArrayOutputStream()
        val copied = copyWithProgress(
            input = source.inputStream(),
            output = out,
            total = -1,
            maxBytes = 10_000
        ) { _, _ -> }
        assertEquals(1234L, copied)
        assertEquals(source.toList(), out.toByteArray().toList())
    }

    @Test
    fun `body longer than the declared total fails before writing or reporting it`() = runBlocking {
        val out = ByteArrayOutputStream()
        val updates = mutableListOf<Long>()
        try {
            copyWithProgress(
                input = ByteArray(10).inputStream(),
                output = out,
                total = 5,
                maxBytes = 100
            ) { done, _ -> updates += done }
            fail("expected IOException when the body overshoots Content-Length")
        } catch (_: IOException) {
            // expected
        }
        assertTrue(updates.isEmpty())
        assertEquals(0, out.size())
    }

    @Test
    fun `redirect targets are resolved and pinned to trusted hosts`() {
        val asset = "https://github.com/eggBrainX/Seriee/releases/download/v0.8.3.1/Seriee.apk"
        assertEquals(
            "https://release-assets.githubusercontent.com/github-production-release-asset/x.apk",
            resolveTrustedRedirect(
                asset,
                "https://release-assets.githubusercontent.com/github-production-release-asset/x.apk"
            )
        )
        assertEquals(
            "https://github.com/eggBrainX/Seriee/releases/download/next.apk",
            resolveTrustedRedirect(asset, "/eggBrainX/Seriee/releases/download/next.apk")
        )
        assertNull(resolveTrustedRedirect(asset, "https://evil.example/x.apk"))
        assertNull(resolveTrustedRedirect(asset, "https://evil.example@github.com/x.apk"))
        assertNull(resolveTrustedRedirect(asset, "https://github.com:8443/x.apk"))
        assertNull(resolveTrustedRedirect(asset, "http://github.com/eggBrainX/Seriee/x.apk"))
        assertNull(resolveTrustedRedirect(asset, "intent://github.com/x#Intent;end"))
        assertNull(resolveTrustedRedirect(asset, null))
        assertNull(resolveTrustedRedirect(asset, "  "))
    }

    @Test
    fun `stale cleanup removes old leftovers but keeps recent and unrelated files`() {
        val dir = Files.createTempDirectory("seriee-updates").toFile()
        try {
            val now = maxOf(STALE_APK_AGE_MS, STALE_DOWNLOAD_AGE_MS) * 2
            val oldPart = File(dir, "old.part").apply {
                writeText("old")
                setLastModified(now - STALE_DOWNLOAD_AGE_MS - 1)
            }
            val freshPart = File(dir, "fresh.part").apply {
                writeText("fresh")
                setLastModified(now - 1_000)
            }
            val oldApk = File(dir, "old.apk").apply {
                writeText("apk")
                setLastModified(now - STALE_APK_AGE_MS - 1)
            }
            // A completed APK from a recent update is kept long enough for the
            // pending installer handoff, even past the part-file cutoff.
            val recentApk = File(dir, "recent.apk").apply {
                writeText("apk")
                setLastModified(now - STALE_DOWNLOAD_AGE_MS - 1)
            }
            val other = File(dir, "notes.txt").apply {
                writeText("keep")
                setLastModified(now - STALE_APK_AGE_MS - 1)
            }
            cleanStaleDownloads(dir, now)
            assertFalse(oldPart.exists())
            assertTrue(freshPart.exists())
            assertFalse(oldApk.exists())
            assertTrue(recentApk.exists())
            assertTrue(other.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
