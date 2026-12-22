@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import io.kotest.matchers.shouldBe
import okhttp3.Authenticator
import okhttp3.ConnectionSpec
import okhttp3.CookieJar
import org.junit.Test
import java.net.Proxy

class GuardedHttpTest {
    private val client = GuardedHttp.defaultClient()

    @Test
    fun `the client is https only, without cookies, cache, proxy, redirects or authentication`() {
        client.connectionSpecs shouldBe listOf(ConnectionSpec.MODERN_TLS)
        client.cookieJar shouldBe CookieJar.NO_COOKIES
        client.cache shouldBe null
        client.proxy shouldBe Proxy.NO_PROXY
        client.followRedirects shouldBe false
        client.followSslRedirects shouldBe false
        client.authenticator shouldBe Authenticator.NONE
        client.proxyAuthenticator shouldBe Authenticator.NONE
        client.dns::class shouldBe PublicDns::class
        client.dispatcher.maxRequests shouldBe Limits.Concurrent
        (client.callTimeoutMillis in 1..20_000) shouldBe true
    }

    @Test
    fun `limits match the import rules`() {
        Limits.HtmlBytes shouldBe 1_048_576
        Limits.ImageBytes shouldBe 3 * 1_048_576
        Limits.SessionBytes shouldBe 15L * 1_048_576
        Limits.Redirects shouldBe 3
        Limits.Concurrent shouldBe 2
    }
}
