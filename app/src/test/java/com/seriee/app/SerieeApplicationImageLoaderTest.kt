package com.seriee.app

import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeApplicationImageLoaderTest {

    @Test
    fun `shared image client is one instance carrying the https only interceptor`() {
        val client = SerieeApplication.imageHttpClient
        assertSame(client, SerieeApplication.imageHttpClient)
        assertTrue(client.networkInterceptors.contains(HttpsOnlyInterceptor))
    }

    @Test
    fun `every image loader is handed the shared client as its call factory`() {
        val app = RuntimeEnvironment.getApplication() as SerieeApplication
        val first = app.newImageLoader()
        val firstFactory = first.callFactory
        // Shut the first loader down before building a second one so the
        // two loaders never hold the on-disk image cache open at once.
        first.shutdown()
        val second = app.newImageLoader()
        try {
            assertSame(SerieeApplication.imageHttpClient, firstFactory)
            assertSame(firstFactory, second.callFactory)
        } finally {
            second.shutdown()
        }
    }
}
