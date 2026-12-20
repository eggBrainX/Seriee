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

/**
 * A failed transfer must not leave its unique `.part` file behind for the
 * age-based cleanup sweep to find later.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateDownloaderCleanupTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun updatesDir(): File =
        context.getExternalFilesDir("updates")!!.apply { mkdirs() }

    @Test
    fun `download deletes its part file when the body is shorter than declared`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/short.apk") { exchange ->
            exchange.sendResponseHeaders(200, 10)
            exchange.responseBody.use { it.write(ByteArray(5)) }
        }
        server.start()
        try {
            val dir = updatesDir()
            val url = "http://127.0.0.1:${server.address.port}/short.apk"

            val result = UpdateDownloader(context).download(url, "short.apk") { _, _ -> }

            assertNull(result)
            assertFalse(File(dir, "short.apk").exists())
            assertEquals(emptyList<String>(), dir.listFiles().orEmpty().map { it.name })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `download deletes its part file when the host refuses the connection`() = runBlocking {
        val dir = updatesDir()
        // Reserve then release a port so the connection is refused promptly.
        val socket = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val port = socket.localPort
        socket.close()
        val url = "http://127.0.0.1:$port/gone.apk"

        val result = UpdateDownloader(context).download(url, "gone.apk") { _, _ -> }

        assertNull(result)
        assertFalse(File(dir, "gone.apk").exists())
        assertEquals(emptyList<String>(), dir.listFiles().orEmpty().map { it.name })
    }
}
