package com.seriee.app

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Connection
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HttpsOnlyInterceptorTest {

    @Test
    fun `https urls pass the check`() {
        checkImageUrlIsHttps("https://cdn.example.com/poster.jpg".toHttpUrl())
        checkImageUrlIsHttps("https://cdn.example.com:8443/a/b.png?x=1".toHttpUrl())
    }

    @Test
    fun `http urls are refused`() {
        assertThrows(IOException::class.java) {
            checkImageUrlIsHttps("http://cdn.example.com/poster.jpg".toHttpUrl())
        }
        assertThrows(IOException::class.java) {
            checkImageUrlIsHttps("http://192.168.0.10/poster.jpg".toHttpUrl())
        }
    }

    @Test
    fun `interceptor lets https requests to allowlisted hosts proceed`() {
        val chain = RecordingChain(
            Request.Builder().url("https://s4.anilist.co/p.jpg").build()
        )
        val response = HttpsOnlyInterceptor.intercept(chain)
        assertEquals(200, response.code)
        assertEquals(1, chain.proceedCount)
    }

    @Test
    fun `interceptor refuses http requests before they proceed`() {
        val chain = RecordingChain(
            Request.Builder().url("http://cdn.example.com/p.jpg").build()
        )
        assertThrows(IOException::class.java) { HttpsOnlyInterceptor.intercept(chain) }
        assertEquals(0, chain.proceedCount)
    }

    @Test
    fun `interceptor refuses https requests to non-allowlisted hosts`() {
        val chain = RecordingChain(
            Request.Builder().url("https://tracker.example.com/unique-token.jpg").build()
        )
        assertThrows(IOException::class.java) { HttpsOnlyInterceptor.intercept(chain) }
        assertEquals(0, chain.proceedCount)
    }

    /** Minimal [Interceptor.Chain] that records proceed calls instead of doing network IO. */
    private class RecordingChain(private val request: Request) : Interceptor.Chain {
        var proceedCount = 0
            private set

        override fun request(): Request = request

        override fun proceed(request: Request): Response {
            proceedCount++
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .build()
        }

        override fun connection(): Connection? = null

        override fun call(): Call = throw UnsupportedOperationException()

        override fun connectTimeoutMillis(): Int = 0

        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

        override fun readTimeoutMillis(): Int = 0

        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

        override fun writeTimeoutMillis(): Int = 0

        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }
}
