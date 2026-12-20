package com.seriee.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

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
}
