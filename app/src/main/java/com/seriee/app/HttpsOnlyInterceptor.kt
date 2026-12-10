package com.seriee.app

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Cleartext and host policy for Coil image loads.
 *
 * The network security config forbids cleartext for the app's own
 * HttpURLConnection clients, but Coil fetches posters through OkHttp,
 * which does not enforce that config — so a user-supplied or imported
 * `http://` poster URL would otherwise be fetched in the clear. The
 * host check ([PosterHostPolicy]) additionally refuses auto-fetching
 * from arbitrary HTTPS hosts, so a poster URL planted by a crafted
 * backup or import cannot phone home or probe the LAN merely by the
 * library rendering. This interceptor sits on the loader's OkHttp
 * client as a network interceptor (see
 * [SerieeApplication.newImageLoader]), so every network hop is
 * checked, including an HTTPS-to-HTTP redirect downgrade or a
 * redirect to a non-allowlisted host, and refused before any bytes
 * move. Local posters never reach it: Coil only routes http(s) data
 * through the call factory, so file and content sources are
 * untouched.
 */
internal object HttpsOnlyInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        checkImageUrlIsHttps(request.url)
        checkPosterHostAllowed(request.url)
        return chain.proceed(request)
    }
}

/** Throws [IOException] unless [url] is HTTPS. Split out so the policy is unit-testable. */
internal fun checkImageUrlIsHttps(url: HttpUrl) {
    if (!url.isHttps) {
        throw IOException("Cleartext image loads are blocked (host: ${url.host})")
    }
}
