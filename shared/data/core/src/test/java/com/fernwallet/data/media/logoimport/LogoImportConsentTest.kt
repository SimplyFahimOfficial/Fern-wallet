@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

/** Consent, retries and resuming: what the user can do about hosts that wait, fail or were cancelled. */
class LogoImportConsentTest {
    private val web = FakeWeb()
    private val home = "https://www.example.com/"

    private fun discover(input: String = "example.com", session: LogoImportSession = web.session()) =
        runBlocking { session.discover(input) }

    private fun site(vararg head: String) = web.html(home, "<html><head>${head.joinToString("")}</head></html>")
        .also { web.redirect("https://example.com/", home, 301) }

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

    /** Starts [block] on a worker, waits until [url] was requested, cancels it, and waits for the cancel to be seen. */
    private fun cancelWhileRequesting(url: String, block: suspend () -> Unit) = runBlocking {
        web.hangOn = url
        val before = web.requests.count { it == url }
        val job = async(Dispatchers.Default) { block() }
        withTimeout(5_000) { while (web.requests.count { it == url } == before) kotlinx.coroutines.delay(10) }
        job.cancelAndJoin()
        withTimeout(5_000) { while (!web.sawCancel.get()) kotlinx.coroutines.delay(10) }
        web.hangOn = null
        web.sawCancel.set(false)
    }

    @Test
    fun `cancelling an allowed host's downloads leaves them to resume`() {
        pageWith("""<link rel="apple-touch-icon" href="https://cdn.assets-example.net/a.png">""")
        web.image("https://cdn.assets-example.net/a.png", TestImages.png(180))
        val session = web.session()
        runBlocking { session.discover("example.com") }.externalHosts shouldBe listOf("cdn.assets-example.net")

        cancelWhileRequesting("https://cdn.assets-example.net/a.png") { session.allow("cdn.assets-example.net") }

        val resumed = runBlocking { session.allow("cdn.assets-example.net") } // the same tap again
        resumed.candidates shouldHaveSize 1
        resumed.externalHosts shouldBe emptyList()
        web.requests.count { it.endsWith("/a.png") } shouldBe 2
    }

    @Test
    fun `cancelling a retry or a manifest of a host leaves them to resume`() {
        pageWith("""<link rel="manifest" href="https://cdn.assets-example.net/m.json">""")
        web.routes["https://cdn.assets-example.net/m.json"] =
            FakeWeb.Reply(body = """{"icons":[{"src":"/i.png","sizes":"192x192"}]}""".toByteArray(), type = "application/json")
        web.image("https://cdn.assets-example.net/i.png", TestImages.png(192))
        val session = web.session()
        runBlocking { session.discover("example.com") }.externalHosts shouldBe listOf("cdn.assets-example.net")

        cancelWhileRequesting("https://cdn.assets-example.net/m.json") { session.allow("cdn.assets-example.net") }
        val resumed = runBlocking { session.allow("cdn.assets-example.net") }

        resumed.candidates.map { it.source } shouldBe listOf(LogoSource.Manifest)
        resumed.externalHosts shouldBe emptyList()
    }

    @Test
    fun `cancelling while the icons of a read manifest download leaves those icons to resume`() {
        pageWith("""<link rel="manifest" href="https://cdn.assets-example.net/m.json">""")
        web.routes["https://cdn.assets-example.net/m.json"] =
            FakeWeb.Reply(body = """{"icons":[{"src":"/i.png","sizes":"192x192"}]}""".toByteArray(), type = "application/json")
        web.image("https://cdn.assets-example.net/i.png", TestImages.png(192))
        val session = web.session()
        runBlocking { session.discover("example.com") }.externalHosts shouldBe listOf("cdn.assets-example.net")

        // The manifest is read and settled; the cancel comes while its icon is still downloading.
        cancelWhileRequesting("https://cdn.assets-example.net/i.png") { session.allow("cdn.assets-example.net") }
        val resumed = runBlocking { session.allow("cdn.assets-example.net") }

        resumed.candidates.map { it.source } shouldBe listOf(LogoSource.Manifest)
        resumed.externalHosts shouldBe emptyList()
        resumed.retryHosts shouldBe emptyList()
        web.requests.count { it.endsWith("/m.json") } shouldBe 1 // read once, not again
        web.requests.count { it.endsWith("/i.png") } shouldBe 2 // the cancelled try, then the resumed one
    }

    @Test
    fun `cancelling the first search while a manifest's icons download leaves them to resume`() {
        pageWith("""<link rel="manifest" href="/m.json">""")
        web.routes["https://www.example.com/m.json"] =
            FakeWeb.Reply(body = """{"icons":[{"src":"/i.png","sizes":"192x192"}]}""".toByteArray(), type = "application/json")
        web.image("https://www.example.com/i.png", TestImages.png(192))
        val session = web.session()

        cancelWhileRequesting("https://www.example.com/i.png") { session.discover("example.com") }
        val resumed = runBlocking { session.allow("example.com") }

        resumed.candidates.map { it.source } shouldBe listOf(LogoSource.Manifest)
        web.requests.count { it.endsWith("/m.json") } shouldBe 1
    }

    @Test
    fun `a cancelled try uses up no retry attempt`() {
        pageWith("""<link rel="manifest" href="https://cdn.assets-example.net/m.json">""")
        web.routes["https://cdn.assets-example.net/m.json"] =
            FakeWeb.Reply(body = """{"icons":[{"src":"/i.png","sizes":"192x192"}]}""".toByteArray(), type = "application/json")
        web.image("https://cdn.assets-example.net/i.png", TestImages.png(192))
        val session = web.session()
        runBlocking { session.discover("example.com") }
        val icon = "https://cdn.assets-example.net/i.png"
        repeat(4) {
            cancelWhileRequesting(icon) { session.allow("cdn.assets-example.net") }
        }

        runBlocking { session.allow("cdn.assets-example.net") }.candidates shouldHaveSize 1 // more cancels than MaxAttempts
    }

    @Test
    fun `cancelling the redirected first page leaves it to resume`() {
        web.redirect("https://example.com/", "https://brand.io/", 301)
        web.html("https://brand.io/", """<link rel="apple-touch-icon" href="/a.png">""")
        web.image("https://brand.io/a.png", TestImages.png(180))
        val session = web.session()
        runBlocking { session.discover("example.com") }.externalHosts shouldBe listOf("brand.io")

        cancelWhileRequesting("https://brand.io/") { session.allow("brand.io") }
        val during = runBlocking { session.allow("not-the-host.example") } // another host can't take its place
        during.externalHosts shouldBe listOf("brand.io")

        runBlocking { session.allow("brand.io") }.candidates shouldHaveSize 1
    }

    @Test
    fun `a failing cdn behind a redirect is the host that is retried, and the redirecting host is not asked again`() {
        pageWith("""<link rel="apple-touch-icon" href="/logo.png">""")
        web.redirect("https://www.example.com/logo.png", "https://cdn.assets-example.net/l/logo.png")
        web.image("https://cdn.assets-example.net/l/logo.png", TestImages.png(180))
        web.failing["https://cdn.assets-example.net/l/logo.png"] = 1
        val session = web.session()
        val first = runBlocking { session.discover("example.com") }
        first.externalHosts shouldBe listOf("cdn.assets-example.net")
        web.requests.count { it.endsWith("/logo.png") && "www.example.com" in it } shouldBe 1

        val failed = runBlocking { session.allow("cdn.assets-example.net") }
        failed.retryHosts shouldBe listOf("cdn.assets-example.net") // the failing host, not example.com

        // The retry of the cdn's address is not an ask of the host that redirected to it, now or on any later try.
        runBlocking { session.allow("example.com") }.candidates shouldBe emptyList() // nothing of its own to retry
        val retried = runBlocking { session.allow("cdn.assets-example.net") }
        retried.candidates shouldHaveSize 1
        retried.retryHosts shouldBe emptyList()
        web.requests.count { "www.example.com/logo.png" in it } shouldBe 1
        web.requests.count { it.endsWith("/l/logo.png") } shouldBe 2 // the failure, then the retry; the refusal was no request
    }

    private val a = "https://cdn.a-example.net"
    private val b = "https://cdn.b-example.org"

    private fun json(url: String, body: String) {
        web.routes[url] = FakeWeb.Reply(body = body.toByteArray(), type = "application/json")
    }

    // ---- the three-redirect limit counts every hop, across consents, resumes and retries ----

    @Test
    fun `an image may use three redirects in total across two consented hosts`() {
        pageWith("""<link rel="apple-touch-icon" href="/logo.png">""")
        web.redirect("https://www.example.com/logo.png", "$a/1") // redirect 1, then a is asked about
        web.redirect("$a/1", "$b/2") // 2, then b is asked about
        web.redirect("$b/2", "$b/3") // 3
        web.image("$b/3", TestImages.png(180))
        val session = web.session()
        runBlocking { session.discover("example.com") }.externalHosts shouldBe listOf("cdn.a-example.net")

        runBlocking { session.allow("cdn.a-example.net") }.externalHosts shouldBe listOf("cdn.b-example.org")
        val done = runBlocking { session.allow("cdn.b-example.org") }

        done.candidates shouldHaveSize 1
    }

    @Test
    fun `a fourth redirect fails even when each earlier redirect was a separate consent`() {
        pageWith("""<link rel="apple-touch-icon" href="/logo.png">""")
        web.redirect("https://www.example.com/logo.png", "$a/1")
        web.redirect("$a/1", "$b/2")
        web.redirect("$b/2", "$b/3")
        web.redirect("$b/3", "$b/4") // the fourth
        web.image("$b/4", TestImages.png(180))
        val session = web.session()
        runBlocking { session.discover("example.com") }
        runBlocking { session.allow("cdn.a-example.net") }

        val done = runBlocking { session.allow("cdn.b-example.org") }

        done.candidates shouldBe emptyList()
        done.note shouldBe ImportError.TooManyRedirects
        web.requests.none { it == "$b/4" } shouldBe true // refused before it was requested
    }

    @Test
    fun `a manifest keeps its redirect count when it waits for consent`() {
        pageWith("""<link rel="manifest" href="/m.json">""")
        web.redirect("https://www.example.com/m.json", "$a/1")
        web.redirect("$a/1", "$b/2")
        web.redirect("$b/2", "$b/3")
        web.redirect("$b/3", "$b/4") // the fourth
        json("$b/4", """{"icons":[{"src":"/i.png","sizes":"192x192"}]}""")
        web.image("$b/i.png", TestImages.png(192))
        val session = web.session()
        runBlocking { session.discover("example.com") }
        runBlocking { session.allow("cdn.a-example.net") }

        val done = runBlocking { session.allow("cdn.b-example.org") }

        done.candidates shouldBe emptyList()
        web.requests.none { it == "$b/4" } shouldBe true
    }

    @Test
    fun `a manifest may use three redirects in total across two consented hosts`() {
        pageWith("""<link rel="manifest" href="/m.json">""")
        web.redirect("https://www.example.com/m.json", "$a/1")
        web.redirect("$a/1", "$b/2")
        web.redirect("$b/2", "$b/3")
        json("$b/3", """{"icons":[{"src":"/i.png","sizes":"192x192"}]}""")
        web.image("$b/i.png", TestImages.png(192))
        val session = web.session()
        runBlocking { session.discover("example.com") }
        runBlocking { session.allow("cdn.a-example.net") }

        runBlocking { session.allow("cdn.b-example.org") }.candidates.map { it.source } shouldBe listOf(LogoSource.Manifest)
    }

    @Test
    fun `a retry resumes with the redirects already used`() {
        pageWith("""<link rel="apple-touch-icon" href="/logo.png">""")
        web.redirect("https://www.example.com/logo.png", "$a/1") // redirect 1
        web.redirect("$a/1", "$a/2") // 2
        web.redirect("$a/2", "$a/3") // 3, answered only on the second try
        web.redirect("$a/3", "$a/4") // the fourth
        web.image("$a/4", TestImages.png(180))
        web.failing["$a/2"] = 1
        val session = web.session()
        runBlocking { session.discover("example.com") }
        runBlocking { session.allow("cdn.a-example.net") }.retryHosts shouldBe listOf("cdn.a-example.net")

        val retried = runBlocking { session.allow("cdn.a-example.net") }

        retried.candidates shouldBe emptyList()
        retried.note shouldBe ImportError.TooManyRedirects
        web.requests.none { it == "$a/4" } shouldBe true
    }

    @Test
    fun `a redirected first page counts the redirects of every consent`() {
        web.redirect("https://example.com/", "$a/1")
        web.redirect("$a/1", "$b/2")
        web.redirect("$b/2", "$b/3")
        web.redirect("$b/3", "$b/4") // the fourth
        web.html("$b/4", """<link rel="apple-touch-icon" href="/a.png">""")
        val session = web.session()
        runBlocking { session.discover("example.com") }.externalHosts shouldBe listOf("cdn.a-example.net")
        runBlocking { session.allow("cdn.a-example.net") }.externalHosts shouldBe listOf("cdn.b-example.org")

        shouldThrow<ImportException> { runBlocking { session.allow("cdn.b-example.org") } }.error shouldBe
            ImportError.TooManyRedirects
        web.requests.none { it == "$b/4" } shouldBe true
    }

    @Test
    fun `cancelling after a redirected page was read leaves its icons to resume`() {
        web.redirect("https://example.com/", "https://brand.io/", 301)
        web.html("https://brand.io/", """<link rel="apple-touch-icon" href="/a.png">""")
        web.image("https://brand.io/a.png", TestImages.png(180))
        val session = web.session()
        runBlocking { session.discover("example.com") }.externalHosts shouldBe listOf("brand.io")

        // The page is read and discovery moved on; the cancel comes while its icon downloads.
        cancelWhileRequesting("https://brand.io/a.png") { session.allow("brand.io") }
        val resumed = runBlocking { session.allow("brand.io") }

        resumed.candidates shouldHaveSize 1
        resumed.externalHosts shouldBe emptyList()
        web.requests.count { it == "https://brand.io/" } shouldBe 1 // the page is read once, not again on resume
    }

    @Test
    fun `the redirect target is still checked for consent when a retry resumes there`() {
        pageWith("""<link rel="apple-touch-icon" href="/logo.png">""")
        web.redirect("https://www.example.com/logo.png", "https://cdn.assets-example.net/l/logo.png")
        web.image("https://cdn.assets-example.net/l/logo.png", TestImages.png(180))
        val session = web.session()

        val first = runBlocking { session.discover("example.com") }

        first.externalHosts shouldBe listOf("cdn.assets-example.net")
        web.requests.none { "assets-example" in it } shouldBe true
    }

    @Test
    fun `an image linked by the page and listed by the manifest of the same host is downloaded once per try`() {
        pageWith(
            """<link rel="manifest" href="https://cdn.assets-example.net/m.json">""",
            """<link rel="apple-touch-icon" href="https://cdn.assets-example.net/x.png">""",
        )
        web.routes["https://cdn.assets-example.net/m.json"] =
            FakeWeb.Reply(body = """{"icons":[{"src":"x.png","sizes":"192x192"}]}""".toByteArray(), type = "application/json")
        web.image("https://cdn.assets-example.net/x.png", TestImages.png(192))
        web.failing["https://cdn.assets-example.net/x.png"] = 1
        val session = web.session()
        runBlocking { session.discover("example.com") }

        runBlocking { session.allow("cdn.assets-example.net") }.retryHosts shouldBe listOf("cdn.assets-example.net")
        web.requests.count { it.endsWith("/x.png") } shouldBe 1 // one request, one attempt used

        runBlocking { session.allow("cdn.assets-example.net") }.candidates shouldHaveSize 1
        web.requests.count { it.endsWith("/x.png") } shouldBe 2
    }
}
