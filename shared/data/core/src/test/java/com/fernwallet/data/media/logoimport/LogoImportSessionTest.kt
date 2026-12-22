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

        result.externalHosts shouldBe emptyList()
        result.candidates.map { it.source } shouldBe
            listOf(LogoSource.Manifest, LogoSource.AppleTouch, LogoSource.Favicon, LogoSource.FaviconIco)
        // An id names the image's bytes (SHA-256), not its place in the ranking.
        result.candidates.map { it.id }.toSet().size shouldBe 4
        result.candidates.forEach { c ->
            c.id shouldBe java.security.MessageDigest.getInstance("SHA-256").digest(c.bytes).joinToString("") { "%02x".format(it) }
        }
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
        first.externalHosts shouldBe listOf("static.other-cdn.net")
        first.candidates.map { it.source } shouldBe listOf(LogoSource.AppleTouch)
        web.requests.none { "other-cdn" in it } shouldBe true

        val roots = web.requests.count { it == home }
        val second = runBlocking { session.allow("static.other-cdn.net") }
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
        first.externalHosts shouldBe listOf("brand.io")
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
        session.close()
    }

    @Test
    fun `a session makes no request until discover is called`() {
        val session = web.session()
        session.close()
        web.requests shouldBe emptyList()
    }

    @Test
    fun `a sibling or tenant host is not the same site`() {
        web.html(
            "https://alice.github.io/",
            """<link rel="apple-touch-icon" href="https://bob.github.io/logo.png"><link rel="icon" sizes="64x64" href="https://cdn.alice.github.io/c.png">"""
        )
        web.image("https://bob.github.io/logo.png", TestImages.png(180, seed = 1))
        web.image("https://cdn.alice.github.io/c.png", TestImages.png(180, seed = 2))

        val result = discover("alice.github.io")

        result.externalHosts shouldBe listOf("bob.github.io", "cdn.alice.github.io")
        result.candidates shouldBe emptyList()
        web.requests.none { "bob.github.io" in it || "cdn.alice" in it } shouldBe true
    }

    @Test
    fun `www and the bare name are one host`() {
        web.html("https://www.example.com/", """<link rel="apple-touch-icon" href="https://example.com/a.png">""")
        web.image("https://example.com/a.png", TestImages.png(180))

        val result = discover("www.example.com")

        result.externalHosts shouldBe emptyList()
        result.candidates shouldHaveSize 1
    }

    @Test
    fun `an image that redirects to another host is offered for consent and fetched only after it`() {
        site("""<link rel="apple-touch-icon" href="/logo.png">""")
        web.redirect("https://www.example.com/logo.png", "https://cdn.assets-example.net/l/logo.png")
        web.image("https://cdn.assets-example.net/l/logo.png", TestImages.png(180))
        val session = web.session()

        val first = runBlocking { session.discover("example.com") }
        first.candidates shouldBe emptyList()
        first.externalHosts shouldBe listOf("cdn.assets-example.net")
        web.requests.none { "assets-example" in it } shouldBe true

        runBlocking { session.allow("cdn.assets-example.net") }.candidates shouldHaveSize 1
    }

    @Test
    fun `a redirected manifest resolves its icons against where it was served from`() {
        site("""<link rel="manifest" href="/manifest">""")
        web.redirect("https://www.example.com/manifest", "https://www.example.com/assets/site.webmanifest")
        web.routes["https://www.example.com/assets/site.webmanifest"] =
            FakeWeb.Reply(body = """{"icons":[{"src":"logo.png","sizes":"192x192"}]}""".toByteArray(), type = "application/json")
        web.image("https://www.example.com/assets/logo.png", TestImages.png(192, seed = 4))
        web.image("https://www.example.com/logo.png", TestImages.png(192, seed = 5)) // where the old code looked

        discover().candidates.map { it.source } shouldBe listOf(LogoSource.Manifest)

        web.requests shouldContain "https://www.example.com/assets/logo.png"
        web.requests.none { it == "https://www.example.com/logo.png" } shouldBe true
    }

    @Test
    fun `a manifest that redirects to another host is offered for consent`() {
        site("""<link rel="manifest" href="/manifest"><link rel="apple-touch-icon" href="/a.png">""")
        web.redirect("https://www.example.com/manifest", "https://manifests.other.net/m.json")
        web.image("https://www.example.com/a.png", TestImages.png(180))

        val result = discover()

        result.externalHosts shouldBe listOf("manifests.other.net")
        web.requests.none { "other.net" in it } shouldBe true
    }

    @Test
    fun `a page with inline svg is still searched, but a standalone svg is refused`() {
        web.html(
            "https://example.com/",
            """<!DOCTYPE html><html><head><link rel="apple-touch-icon" href="/a.png"></head><body><svg width="1" height="1"></svg></body></html>""",
        )
        web.image("https://example.com/a.png", TestImages.png(180))
        discover().candidates.map { it.source } shouldBe listOf(LogoSource.AppleTouch)

        val svg = """<?xml version="1.0"?><!-- logo --><!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "x.dtd"><svg xmlns="http://www.w3.org/2000/svg"/>"""
        web.image("https://example.com/logo.svg", svg.toByteArray(), "image/svg+xml")
        errorOf("https://example.com/logo.svg") shouldBe ImportError.NotSupported
    }

    @Test
    fun `a direct address that is not a supported image is refused instead of being read as a page`() {
        web.image("https://example.com/logo.gif", "GIF89a".toByteArray() + ByteArray(40), "image/gif")
        errorOf("https://example.com/logo.gif") shouldBe ImportError.NotSupported
        web.requests shouldBe listOf("https://example.com/logo.gif") // no favicon.ico request on top
    }

    @Test
    fun `a truncated ico from a site is skipped without failing the import`() {
        site("""<link rel="apple-touch-icon" href="/a.png">""")
        web.image("https://www.example.com/a.png", TestImages.png(180))
        listOf(4, 5, 6).forEach { size ->
            web.image("https://www.example.com/favicon.ico", TestImages.ico(32).copyOf(size), "image/x-icon")

            discover().candidates.map { it.source } shouldBe listOf(LogoSource.AppleTouch)
        }
    }

    @Test
    fun `a decoder that throws on a hostile image only drops that image`() {
        site("""<link rel="apple-touch-icon" href="/a.png"><link rel="icon" sizes="64x64" href="/b.png">""")
        web.image("https://www.example.com/a.png", TestImages.png(180, seed = 1))
        web.image("https://www.example.com/b.png", TestImages.png(64, seed = 2))

        val hostile = TestImages.png(180, seed = 1)
        val result = discover(
            session = web.session(canDecode = { if (it.contentEquals(hostile)) error("boom") else true })
        )

        result.candidates.map { it.source } shouldBe listOf(LogoSource.HighResFavicon)
    }

    @Test
    fun `when the deadline ends while images load, the ones already found are returned`() {
        site("""<link rel="apple-touch-icon" href="/slow.png"><link rel="icon" sizes="64x64" href="/fast.png">""")
        web.image("https://www.example.com/fast.png", TestImages.png(64))
        web.hangOn = "https://www.example.com/slow.png"

        val result = discover(session = web.session(timeoutMs = 1_500))

        result.candidates.map { it.source } shouldBe listOf(LogoSource.HighResFavicon)
        runBlocking { withTimeout(5_000) { while (!web.sawCancel.get()) kotlinx.coroutines.delay(10) } }
    }

    @Test
    fun `a page that never answers is a timeout, not a hang`() {
        web.hangOn = "https://example.com/"

        errorOf("example.com", web.session(timeoutMs = 600)) shouldBe ImportError.Timeout
    }

    @Test
    fun `a closed session has nothing left to continue and makes no request`() {
        site("""<link rel="apple-touch-icon" href="/a.png">""")
        web.image("https://www.example.com/a.png", TestImages.png(180))
        val session = web.session()
        runBlocking { session.discover("example.com") }
        val before = web.requests.size

        session.close()
        // Everything is gone with the session: nothing is left to continue, and no host can be allowed.
        val after = runBlocking { session.allow("anything.example") }
        after.candidates shouldBe emptyList()
        after.externalHosts shouldBe emptyList()

        web.requests.size shouldBe before
    }

    @Test
    fun `an image keeps its id when more hosts are allowed and the ranking changes`() {
        site(
            """<link rel="apple-touch-icon" href="/a.png"><link rel="icon" sizes="512x512" href="https://cdn.assets-example.net/big.png">"""
        )
        web.image("https://www.example.com/a.png", TestImages.png(64, alpha = true, seed = 1))
        web.image("https://cdn.assets-example.net/big.png", TestImages.png(512, alpha = true, seed = 2))
        val session = web.session()

        val before = runBlocking { session.discover("example.com") }
        val after = runBlocking { session.allow("cdn.assets-example.net") }

        before.candidates.map { it.source } shouldBe listOf(LogoSource.AppleTouch)
        after.candidates.map { it.source } shouldBe listOf(LogoSource.HighResFavicon, LogoSource.AppleTouch) // re-ranked
        after.candidates.last().id shouldBe before.candidates.single().id
    }

    @Test
    fun `an unfinished doctype, prolog or comment ends the search instead of looping`() {
        listOf(
            "<!doctype",
            "<!DOCTYPE svg [ <!ENTITY a \"b\">",
            "<?xml version=\"1.0\"",
            "<!-- never closed",
            "<!doctype svg"
        ).forEach { page ->
            web.html("https://example.com/", page)

            errorOf("example.com") shouldBe ImportError.NoImages
        }
    }

    @Test
    fun `a transient failure of an allowed host can be tried again, and the host is never asked about twice for consent`() {
        site("""<link rel="apple-touch-icon" href="https://cdn.assets-example.net/a.png">""")
        web.image("https://cdn.assets-example.net/a.png", TestImages.png(180))
        web.failing["https://cdn.assets-example.net/a.png"] = 1
        val session = web.session()
        runBlocking { session.discover("example.com") }.externalHosts shouldBe listOf("cdn.assets-example.net")

        val failed = runBlocking { session.allow("cdn.assets-example.net") }

        failed.candidates shouldBe emptyList()
        failed.externalHosts shouldBe emptyList() // consent was given once
        failed.retryHosts shouldBe listOf("cdn.assets-example.net")

        val retried = runBlocking { session.allow("cdn.assets-example.net") }

        retried.candidates shouldHaveSize 1
        retried.retryHosts shouldBe emptyList()
        web.requests.count { it.endsWith("/a.png") } shouldBe 2
    }

    @Test
    fun `retrying is limited to a few attempts per address`() {
        site("""<link rel="apple-touch-icon" href="https://cdn.assets-example.net/a.png">""")
        web.failing["https://cdn.assets-example.net/a.png"] = Int.MAX_VALUE
        val session = web.session()
        runBlocking { session.discover("example.com") }

        runBlocking { session.allow("cdn.assets-example.net") }.retryHosts shouldBe listOf("cdn.assets-example.net")
        runBlocking { session.allow("cdn.assets-example.net") }.retryHosts shouldBe listOf("cdn.assets-example.net")
        // The third failure is final: the retry is gone at once, with the reason, and nothing more is requested.
        val exhausted = runBlocking { session.allow("cdn.assets-example.net") }
        exhausted.retryHosts shouldBe emptyList()
        exhausted.externalHosts shouldBe emptyList()
        exhausted.note shouldBe ImportError.Network
        runBlocking { session.allow("cdn.assets-example.net") }.retryHosts shouldBe emptyList()

        web.requests.count { it.endsWith("/a.png") } shouldBe 3
    }

    @Test
    fun `a retry never contacts a host that was not allowed`() {
        site(
            """<link rel="apple-touch-icon" href="/a.png"><link rel="icon" sizes="64x64" href="https://cdn.assets-example.net/b.png">"""
        )
        web.image("https://cdn.assets-example.net/b.png", TestImages.png(64))
        web.failing["https://www.example.com/a.png"] = 1
        val session = web.session()

        val first = runBlocking { session.discover("example.com") }

        first.retryHosts shouldBe listOf("example.com")
        first.externalHosts shouldBe listOf("cdn.assets-example.net")
        runBlocking { session.allow("example.com") } // trying the typed host again
        web.requests.none { "assets-example" in it } shouldBe true
    }

    @Test
    fun `a final failure is not retried`() {
        site("""<link rel="apple-touch-icon" href="/a.png"><link rel="icon" sizes="64x64" href="/b.png">""")
        web.image("https://www.example.com/b.png", TestImages.png(64))
        // /a.png is a 404: a final answer
        val session = web.session()

        val first = runBlocking { session.discover("example.com") }
        first.retryHosts shouldBe emptyList()
        runBlocking { session.allow("example.com") }

        web.requests.count { it.endsWith("/a.png") } shouldBe 1
    }

    private fun pageWith(vararg heads: String) = site(*heads)

    @Test
    fun `trying one host again leaves every other host and its attempts alone`() {
        pageWith(
            """<link rel="apple-touch-icon" href="/a.png">""",
            """<link rel="icon" sizes="64x64" href="https://cdn1.assets-example.net/one.png">""",
            """<link rel="icon" sizes="96x96" href="https://cdn2.assets-example.net/two.png">""",
        )
        web.image("https://cdn1.assets-example.net/one.png", TestImages.png(64, seed = 1))
        web.image("https://cdn2.assets-example.net/two.png", TestImages.png(96, seed = 2))
        web.failing["https://www.example.com/a.png"] = Int.MAX_VALUE
        web.failing["https://cdn1.assets-example.net/one.png"] = Int.MAX_VALUE
        val session = web.session()

        val first = runBlocking { session.discover("example.com") }
        first.retryHosts shouldBe listOf("example.com")
        first.externalHosts shouldBe listOf("cdn1.assets-example.net", "cdn2.assets-example.net")

        val afterCdn1 = runBlocking { session.allow("cdn1.assets-example.net") }
        afterCdn1.retryHosts shouldBe listOf("cdn1.assets-example.net", "example.com")
        afterCdn1.externalHosts shouldBe listOf("cdn2.assets-example.net") // still waiting for its own consent
        web.requests.none { "cdn2" in it } shouldBe true
        web.requests.count { it.endsWith("/a.png") } shouldBe 1 // the typed host's attempt was not spent

        runBlocking { session.allow("cdn1.assets-example.net") }
        web.requests.count { it.endsWith("/one.png") } shouldBe 2
        web.requests.count { it.endsWith("/a.png") } shouldBe 1

        runBlocking { session.allow("example.com") }
        web.requests.count { it.endsWith("/a.png") } shouldBe 2
        web.requests.count { it.endsWith("/one.png") } shouldBe 2 // cdn1 was not asked for this time
        web.requests.none { "cdn2" in it } shouldBe true
    }

    @Test
    fun `an allowed host that fails keeps what was found before, and an exhausted retry goes away with a reason`() {
        pageWith(
            """<link rel="apple-touch-icon" href="/local.png">""",
            """<link rel="apple-touch-icon" sizes="152x152" href="https://cdn.assets-example.net/b152.png">""",
            """<link rel="apple-touch-icon" sizes="180x180" href="https://cdn.assets-example.net/b180.png">""",
        )
        web.image("https://www.example.com/local.png", TestImages.png(120, seed = 9))
        web.failing["https://cdn.assets-example.net/b152.png"] = Int.MAX_VALUE
        web.failing["https://cdn.assets-example.net/b180.png"] = Int.MAX_VALUE
        val session = web.session()
        val first = runBlocking { session.discover("example.com") }
        val localId = first.candidates.single().id

        repeat(2) {
            val failed = runBlocking { session.allow("cdn.assets-example.net") }
            failed.candidates.map { it.id } shouldBe listOf(localId) // the working image is still offered
            failed.retryHosts shouldBe listOf("cdn.assets-example.net")
            failed.note shouldBe ImportError.Network
        }
        val exhausted = runBlocking { session.allow("cdn.assets-example.net") }

        exhausted.candidates.map { it.id } shouldBe listOf(localId)
        exhausted.retryHosts shouldBe emptyList()
        exhausted.note shouldBe ImportError.Network
        web.requests.count { it.endsWith("/b152.png") } shouldBe 3
    }

    @Test
    fun `an allowed host whose image is unusable adds nothing and says so`() {
        pageWith(
            """<link rel="apple-touch-icon" href="/local.png">""",
            """<link rel="icon" sizes="64x64" href="https://cdn.assets-example.net/bad.png">""",
        )
        web.image("https://www.example.com/local.png", TestImages.png(120))
        web.image("https://cdn.assets-example.net/bad.png", "<html>not an image</html>".toByteArray())
        val session = web.session()
        val first = runBlocking { session.discover("example.com") }

        val after = runBlocking { session.allow("cdn.assets-example.net") }

        after.candidates.map { it.id } shouldBe first.candidates.map { it.id }
        after.note shouldBe ImportError.NoImages
        after.externalHosts shouldBe emptyList()
        after.retryHosts shouldBe emptyList()
    }

    @Test
    fun `a host nobody asked about cannot be allowed in advance`() {
        pageWith("""<link rel="apple-touch-icon" href="/a.png">""")
        web.image("https://www.example.com/a.png", TestImages.png(180))
        web.image("https://elsewhere.example.org/x.png", TestImages.png(180, seed = 3))
        val session = web.session()
        runBlocking { session.discover("example.com") }

        val after = runBlocking { session.allow("elsewhere.example.org") }

        after.candidates shouldHaveSize 1
        web.requests.none { "elsewhere" in it } shouldBe true
    }
}
