package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

/**
 * A failed transfer must not leave its unique `.part` file behind for the
 * age-based cleanup sweep to find later, and the downloader itself must pin
 * the URL and reject non-200 / empty responses.
 *
 * Local HTTP fixtures pass an explicit always-true trust check; the public
 * entry point validates against [UpdateChecker.isTrustedUpdateUrl] first.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateDownloaderCleanupTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun updatesDir(): File =
        java.io.File(context.filesDir, "updates").apply {
            deleteRecursively()
            mkdirs()
        }

    private fun UpdateDownloader.downloadFromLocal(
        url: String,
        fileName: String,
    ): File? = runBlocking {
        download(url, fileName, { _, _ -> }, isTrustedUrl = { true })
    }

    @Test
    fun `download rejects an untrusted initial url before connecting`() = runBlocking {
        val hits = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/x.apk") { exchange ->
            hits.incrementAndGet()
            exchange.sendResponseHeaders(200, 4)
            exchange.responseBody.use { it.write(byteArrayOf(1, 2, 3, 4)) }
        }
        server.start()
        try {
            val dir = updatesDir()
            val url = "http://127.0.0.1:${server.address.port}/x.apk"

            val result = UpdateDownloader(context).download(url, "x.apk") { _, _ -> }

            assertNull(result)
            assertEquals(0, hits.get())
            assertEquals(emptyList<String>(), dir.listFiles().orEmpty().map { it.name })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `download deletes its part file when the body is shorter than declared`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/short.apk") { exchange ->
            exchange.sendResponseHeaders(200, 10)
            exchange.responseBody.use { it.write(ByteArray(5)) }
        }
        server.start()
        try {
            val dir = updatesDir()
            val url = "http://127.0.0.1:${server.address.port}/short.apk"

            val result = UpdateDownloader(context).downloadFromLocal(url, "short.apk")

            assertNull(result)
            assertFalse(File(dir, "short.apk").exists())
            assertEquals(emptyList<String>(), dir.listFiles().orEmpty().map { it.name })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `download deletes its part file when the host refuses the connection`() {
        val dir = updatesDir()
        // Reserve then release a port so the connection is refused promptly.
        val socket = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val port = socket.localPort
        socket.close()
        val url = "http://127.0.0.1:$port/gone.apk"

        val result = UpdateDownloader(context).downloadFromLocal(url, "gone.apk")

        assertNull(result)
        assertFalse(File(dir, "gone.apk").exists())
        assertEquals(emptyList<String>(), dir.listFiles().orEmpty().map { it.name })
    }

    @Test
    fun `download rejects 204 No Content`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/empty.apk") { exchange ->
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
        }
        server.start()
        try {
            val dir = updatesDir()
            val url = "http://127.0.0.1:${server.address.port}/empty.apk"

            val result = UpdateDownloader(context).downloadFromLocal(url, "empty.apk")

            assertNull(result)
            assertEquals(emptyList<String>(), dir.listFiles().orEmpty().map { it.name })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `download rejects an empty 200 body`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/zero.apk") { exchange ->
            exchange.sendResponseHeaders(200, 0)
            exchange.close()
        }
        server.start()
        try {
            val dir = updatesDir()
            val url = "http://127.0.0.1:${server.address.port}/zero.apk"

            val result = UpdateDownloader(context).downloadFromLocal(url, "zero.apk")

            assertNull(result)
            assertEquals(emptyList<String>(), dir.listFiles().orEmpty().map { it.name })
        } finally {
            server.stop(0)
        }
    }
}
