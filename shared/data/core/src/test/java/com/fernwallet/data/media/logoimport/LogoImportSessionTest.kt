@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class LogoImportSessionTest {
    private val web = FakeWeb()
    private val home = "https://www.example.com/"

    private fun discover(input: String = "example.com", session: LogoImportSession = web.session()) =
        runBlocking { session.discover(input) }

    private fun errorOf(input: String, session: LogoImportSession = web.session()) =
        shouldThrow<ImportException> { discover(input, session) }.error

    private fun site(vararg head: String) = web.html(home, "<html><head>${head.joinToString("")}</head></html>")
        .also { web.redirect("https://example.com/", home, 301) }

    @Test
    fun `finds, downloads and ranks logos from a website`() {
        site(
            """<link rel="apple-touch-icon" href="/apple.png">""",
            """<link rel="icon" href="/fav-32.png" sizes="32x32">""",
            """<link rel="manifest" href="/site.webmanifest">""",
            """<meta property="og:image" content="/og.png">""",
        )
        web.image("https://www.example.com/apple.png", TestImages.png(180, alpha = true))
        web.image("https://www.example.com/fav-32.png", TestImages.png(32, alpha = true))
        web.image("https://www.example.com/favicon.ico", TestImages.ico(16))
        web.routes["https://www.example.com/site.webmanifest"] =
            FakeWeb.Reply(body = """{"icons":[{"src":"/m-512.png","sizes":"512x512"}]}""".toByteArray(), type = "application/json")
        web.image("https://www.example.com/m-512.png", TestImages.png(512, alpha = true))
        web.image("https://www.example.com/og.png", TestImages.png(1200, 630))

        val result = discover()

        result.externalSites shouldBe emptyList()
        result.candidates.map { it.source } shouldBe
            listOf(LogoSource.Manifest, LogoSource.AppleTouch, LogoSource.Favicon, LogoSource.FaviconIco)
        result.candidates.map { it.id } shouldBe listOf(0, 1, 2, 3)
        // Three good logos were found, so the Open Graph picture was never downloaded.
        web.requests.none { it.endsWith("/og.png") } shouldBe true
    }

    @Test
    fun `an open graph image is used when nothing better exists`() {
        site("""<meta property="og:image" content="/og.png">""")
        web.image("https://www.example.com/og.png", TestImages.jpeg(1200, 630))

        discover().candidates.map { it.source } shouldBe listOf(LogoSource.OpenGraph)
    }

    @Test
    fun `a bigger, squarer, transparent logo ranks higher`() {
        val square = LogoImportSession.score(LogoSource.AppleTouch, ImageInfo(ImageFormat.Png, 180, 180, true))
        LogoImportSession.score(LogoSource.AppleTouch, ImageInfo(ImageFormat.Png, 180, 180, false)) shouldBe square - 8
        LogoImportSession.score(LogoSource.AppleTouch, ImageInfo(ImageFormat.Png, 60, 60, true)) shouldBe
            square - (180 - 60) * 30 / 512
        (LogoImportSession.score(LogoSource.AppleTouch, ImageInfo(ImageFormat.Png, 180, 36, true)) < square) shouldBe true
        (
            LogoImportSession.score(LogoSource.Favicon, ImageInfo(ImageFormat.Png, 16, 16, true)) <
                LogoImportSession.score(LogoSource.Favicon, ImageInfo(ImageFormat.Png, 64, 64, true))
            ) shouldBe true
        (LogoImportSession.score(LogoSource.OpenGraph, ImageInfo(ImageFormat.Png, 1200, 630, false)) < square) shouldBe true
    }

    @Test
    fun `the same image behind two addresses is offered once, and the same address once`() {
        site(
            """<link rel="icon" sizes="64x64" href="/a.png">""",
            """<link rel="icon" sizes="64x64" href="/a.png#again">""",
            """<img src="/logo.png"><script type="application/ld+json">{"@type":"Organization","logo":"/copy.png"}</script>""",
        )
        val same = TestImages.png(128, alpha = true, seed = 7)
        web.image("https://www.example.com/a.png", same)
        web.image("https://www.example.com/logo.png", same)
        web.image("https://www.example.com/copy.png", same)
        web.image("https://www.example.com/favicon.ico", TestImages.ico(32))

        val result = discover()

        result.candidates shouldHaveSize 2
        web.requests.count { it.endsWith("/a.png") } shouldBe 1
    }

    @Test
    fun `at most eight candidates are offered`() {
        site(
            """<link rel="apple-touch-icon" href="/1.png"><link rel="icon" sizes="96x96" href="/2.png">""",
            """<link rel="icon" href="/3.png"><link rel="manifest" href="/m.json"><img src="/logo7.png"><img src="/logo8.png">""",
            """<script type="application/ld+json">{"@type":"Organization","logo":"/4.png"}</script>""",
            """<script type="application/ld+json">{"@type":"Organization","logo":"/6.png"}</script>""",
        )
        web.routes["https://www.example.com/m.json"] =
            FakeWeb.Reply(body = """{"icons":[{"src":"/5.png","sizes":"192x192"}]}""".toByteArray(), type = "application/json")
        (1..8).forEach {
            web.image(
                "https://www.example.com/${if (it > 6) "logo$it" else "$it"}.png",
                TestImages.png(100 + it, seed = it)
            )
        }
        web.image("https://www.example.com/favicon.ico", TestImages.ico(48))

        discover().candidates.size shouldBe 8 // ten were found
    }

    @Test
    fun `a direct image address needs no page`() {
        web.image("https://img.example.com/logo.webp", TestImages.webpLossless(200), "image/webp")

        val result = discover("https://img.example.com/logo.webp")

        result.candidates.map { it.source } shouldBe listOf(LogoSource.Direct)
        web.requests shouldBe listOf("https://img.example.com/logo.webp")
    }

    @Test
    fun `svg is refused, as a direct image and as a page icon`() {
        web.image("https://example.com/logo.svg", TestImages.svg(), "image/svg+xml")
        errorOf("https://example.com/logo.svg") shouldBe ImportError.NotSupported

        site("""<link rel="icon" href="/vector.svg"><link rel="icon" href="/fav.png" sizes="64x64">""")
        web.image("https://www.example.com/fav.png", TestImages.png(64))
        discover().candidates shouldHaveSize 1
        web.requests.none { it.endsWith(".svg") && it != "https://example.com/logo.svg" } shouldBe true
    }

    @Test
    fun `malformed, undecodable, tiny and html-in-disguise images are skipped`() {
        site(
            """<link rel="apple-touch-icon" href="/garbage.png"><link rel="icon" sizes="64x64" href="/undecodable.png">""",
            """<link rel="icon" href="/tiny.png"><link rel="manifest" href="/m.json"><img src="/logo-ok.png">""",
        )
        web.image("https://www.example.com/garbage.png", "<html>404 page</html>".toByteArray())
        web.image("https://www.example.com/undecodable.png", TestImages.png(64, seed = 99))
        web.image("https://www.example.com/tiny.png", TestImages.png(8))
        web.image("https://www.example.com/logo-ok.png", TestImages.png(96, seed = 3))
        web.image("https://www.example.com/favicon.ico", TestImages.png(10).copyOf(20)) // truncated header

        val result =
            discover(session = web.session(canDecode = { it.contentEquals(TestImages.png(64, seed = 99)).not() }))

        result.candidates.map { it.source } shouldBe listOf(LogoSource.HtmlLogo)
    }

    @Test
    fun `an oversized image is skipped and never read past the limit`() {
        site("""<link rel="apple-touch-icon" href="/huge.png"><link rel="icon" sizes="64x64" href="/ok.png">""")
        web.image("https://www.example.com/huge.png", TestImages.png(512) + ByteArray(Limits.ImageBytes))
        web.image("https://www.example.com/ok.png", TestImages.png(64))

        discover().candidates.map { it.source } shouldBe listOf(LogoSource.HighResFavicon)
    }

    @Test
    fun `the session stops downloading once its total budget is used`() {
        site(
            """<link rel="apple-touch-icon" href="/1.png"><link rel="apple-touch-icon" sizes="152x152" href="/2.png">""",
            """<link rel="icon" sizes="64x64" href="/3.png"><link rel="icon" sizes="96x96" href="/4.png">""",
            """<img src="/logo5.png"><img src="/logo6.png">""",
        )
        listOf("1", "2", "3", "4", "logo5", "logo6").forEachIndexed { i, name ->
            web.image("https://www.example.com/$name.png", TestImages.png(100, seed = i) + ByteArray(2_500_000))
        }
        val result = discover(session = web.session(FetchBudget(8L * 1024 * 1024)))

        (result.candidates.size in 1..3) shouldBe true // 2.5 MB each: a fourth would pass 8 MB
    }

    @Test
    fun `a page is cut at one megabyte`() {
        val big = "<html><head><link rel=icon sizes=64x64 href=/early.png></head><body>" +
            "x".repeat(2 * Limits.HtmlBytes) + "<link rel=icon sizes=64x64 href=/late.png></body></html>"
        web.html("https://example.com/", big)
        web.image("https://example.com/early.png", TestImages.png(64))
        web.image("https://example.com/late.png", TestImages.png(64, seed = 1))

        discover()

        web.requests shouldContain "https://example.com/early.png"
        web.requests.none { it.endsWith("late.png") } shouldBe true
    }

    @Test
    fun `other sites are listed but not contacted until the user allows them`() {
        site(
            """<link rel="icon" sizes="64x64" href="https://static.other-cdn.net/icon.png">""",
            """<link rel="apple-touch-icon" href="/apple.png">""",
        )
        web.image("https://www.example.com/apple.png", TestImages.png(180))
        web.image("https://static.other-cdn.net/icon.png", TestImages.png(256, seed = 5))
        val session = web.session()

        val first = runBlocking { session.discover("example.com") }
        first.externalSites shouldBe listOf("other-cdn.net")
        first.candidates.map { it.source } shouldBe listOf(LogoSource.AppleTouch)
        web.requests.none { "other-cdn" in it } shouldBe true

        val roots = web.requests.count { it == home }
        val second = runBlocking { session.allow("other-cdn.net") }
        second.candidates shouldHaveSize 2
        web.requests.count { it == home } shouldBe roots // nothing already downloaded is fetched again
    }

    @Test
    fun `a redirect to another site waits for the user`() {
        web.redirect("https://example.com/", "https://brand.io/", 301)
        web.html("https://brand.io/", """<link rel="apple-touch-icon" href="/a.png">""")
        web.image("https://brand.io/a.png", TestImages.png(180))
        val session = web.session()

        val first = runBlocking { session.discover("example.com") }
        first.externalSites shouldBe listOf("brand.io")
        web.requests shouldBe listOf("https://example.com/")

        runBlocking { session.allow("brand.io") }.candidates shouldHaveSize 1
    }

    @Test
    fun `up to three redirects are followed, a fourth fails`() {
        web.redirect("https://example.com/", "https://example.com/1").redirect("https://example.com/1", "/2")
            .redirect("https://example.com/2", "https://www.example.com/3")
            .html("https://www.example.com/3", """<link rel="apple-touch-icon" href="/a.png">""")
        web.image("https://www.example.com/a.png", TestImages.png(180))
        discover().candidates shouldHaveSize 1

        web.redirect("https://www.example.com/3", "https://www.example.com/4")
        errorOf("example.com") shouldBe ImportError.TooManyRedirects
    }

    @Test
    fun `a redirect that downgrades or points at a private address is stopped before it is requested`() {
        web.redirect("https://example.com/", "http://example.com/plain")
        errorOf("example.com") shouldBe ImportError.UnsafeAddress
        web.redirect("https://example.com/", "https://127.0.0.1/admin")
        errorOf("example.com") shouldBe ImportError.UnsafeAddress
        web.redirect("https://example.com/", "https://example.com:8443/")
        errorOf("example.com") shouldBe ImportError.UnsafeAddress
        web.redirect("https://example.com/", "https://localhost/")
        errorOf("example.com") shouldBe ImportError.UnsafeAddress
        web.requests.toSet() shouldBe setOf("https://example.com/")
    }

    @Test
    fun `an unsafe address never reaches the network`() {
        listOf("http://example.com", "localhost", "192.168.0.1", "https://user:pw@example.com", "https://[::1]/", "")
            .forEach { errorOf(it) }
        web.requests shouldBe emptyList()
    }

    @Test
    fun `http errors and pages without images are reported`() {
        errorOf("missing.example.org") shouldBe ImportError.Http
        web.html("https://empty.example.org/", "<html></html>")
        errorOf("empty.example.org") shouldBe ImportError.NoImages
    }

    @Test
    fun `requests carry no cookies, credentials or referrer`() {
        site("""<link rel="apple-touch-icon" href="/apple.png">""")
        web.image("https://www.example.com/apple.png", TestImages.png(180))

        discover()

        web.headerNames.map { it.lowercase() }.toSet().filterNot { it == "accept" || it == "user-agent" } shouldBe emptyList()
    }

    @Test
    fun `cancelling stops the request in flight and nothing is left behind`() = runBlocking {
        web.hangOn = "https://example.com/"
        val session = web.session()
        val job = async(Dispatchers.Default) { session.discover("example.com") }
        withTimeout(5_000) { while (web.requests.isEmpty()) kotlinx.coroutines.delay(10) }

        job.cancelAndJoin()

        withTimeout(5_000) { while (!web.sawCancel.get()) kotlinx.coroutines.delay(10) }
        job.isCancelled shouldBe true
        session.close()
    }

    @Test
    fun `a session makes no request until discover is called`() {
        val session = web.session()
        session.close()
        web.requests shouldBe emptyList()
    }
}
