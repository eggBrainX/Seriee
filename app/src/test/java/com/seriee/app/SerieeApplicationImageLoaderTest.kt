package com.seriee.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Pins the lifecycle of the Coil call factory: Coil 2.7.0 does not
 * expose the factory back off a built ImageLoader, so the sharing
 * guarantee is asserted at the seam the loader is wired from —
 * [SerieeApplication.imageHttpClient] must be one process-wide
 * instance, and it must carry exactly the HTTPS-only network
 * interceptor the cleartext policy depends on.
 */
class SerieeApplicationImageLoaderTest {

    @Test
    fun `image http client is a single shared instance`() {
        assertSame(SerieeApplication.imageHttpClient, SerieeApplication.imageHttpClient)
    }

    @Test
    fun `image http client carries exactly the https only network interceptor`() {
        assertEquals(
            listOf(HttpsOnlyInterceptor),
            SerieeApplication.imageHttpClient.networkInterceptors
        )
    }
}
