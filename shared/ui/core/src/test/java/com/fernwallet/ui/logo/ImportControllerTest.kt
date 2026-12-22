package com.fernwallet.ui.logo

import com.fernwallet.data.media.logoimport.ImageFormat
import com.fernwallet.data.media.logoimport.ImageInfo
import com.fernwallet.data.media.logoimport.ImportError
import com.fernwallet.data.media.logoimport.ImportException
import com.fernwallet.data.media.logoimport.LogoCandidate
import com.fernwallet.data.media.logoimport.LogoDiscovery
import com.fernwallet.data.media.logoimport.LogoImporter
import com.fernwallet.data.media.logoimport.LogoSource
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

class ImportControllerTest {
    private val job = Job()
    private val scope = CoroutineScope(job + Dispatchers.Unconfined)
    private val importers = mutableListOf<FakeImporter>()

    /** An importer whose answers the test controls; with a [gate] a call waits until the gate is completed. */
    private class FakeImporter : LogoImporter {
        var closed = false
        var cancelled = false
        val calls = mutableListOf<String>()
        var gate: CompletableDeferred<LogoDiscovery>? = null
        var next: () -> LogoDiscovery = { error("no answer set") }

        private suspend fun answer(): LogoDiscovery {
            val pending = gate ?: return next()
            try {
                return pending.await()
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            }
        }

        override suspend fun discover(address: String): LogoDiscovery {
            calls += "discover:$address"
            return answer()
        }

        override suspend fun allow(host: String): LogoDiscovery {
            calls += "allow:$host"
            return answer()
        }

        override fun close() {
            closed = true
        }
    }

    @After
    fun tearDown() {
        job.cancel()
    }

    private fun newController(
        previewContext: CoroutineContext = EmptyCoroutineContext,
        preview: (LogoCandidate) -> ImportPreview = { ImportPreview(it.id, 64, 64, null) },
        setUp: (FakeImporter) -> Unit,
    ): ImportController = ImportController(scope, previewContext, preview) {
        FakeImporter().also {
            setUp(it)
            importers += it
        }
    }

    private fun controllerOf(answer: () -> LogoDiscovery): ImportController = newController { it.next = answer }

    private fun gatedController(): ImportController = newController { it.gate = CompletableDeferred() }

    private fun fetched(answer: () -> LogoDiscovery): ImportController = controllerOf(answer).also {
        it.address = "bank.example"
        it.fetch()
    }

    /** An image whose content is its [seed]: the id is the seed, like a hash of the bytes. */
    private fun candidate(seed: String): LogoCandidate =
        LogoCandidate(seed, seed.toByteArray(), ImageInfo(ImageFormat.Png, 64, 64, true), LogoSource.AppleTouch, 1)

    private fun found(
        vararg seeds: String,
        external: List<String> = emptyList(),
        retry: List<String> = emptyList(),
        note: ImportError? = null,
    ) = LogoDiscovery(seeds.map(::candidate), external, retry, note)

    @Test
    fun `nothing starts until fetch, and a blank address never does`() {
        val c = controllerOf { found("a") }

        c.fetch()

        importers.size shouldBe 0
        c.phase shouldBe ImportPhase.Input
    }

    @Test
    fun `fetch shows the results with the best image selected`() {
        val c = fetched { found("a", "b", "c") }

        c.phase shouldBe ImportPhase.Results
        c.selectedId shouldBe "a"
        String(c.selectedBytes()!!) shouldBe "a"
        importers.single().calls shouldBe listOf("discover:bank.example")
    }

    @Test
    fun `a failed first search returns to the input, keeps the address and drops the importer`() {
        val c = fetched { throw ImportException(ImportError.Network) }

        c.phase shouldBe ImportPhase.Input
        c.error shouldBe ImportError.Network
        c.address shouldBe "bank.example"
        c.results shouldBe null
        importers.single().closed shouldBe true // what it downloaded is released at once, not when the sheet closes
    }

    @Test
    fun `a search that found nothing is an error and releases the importer`() {
        val c = fetched { found() }

        c.phase shouldBe ImportPhase.Input
        c.error shouldBe ImportError.NoImages
        importers.single().closed shouldBe true
    }

    @Test
    fun `editing the address clears the old error`() {
        val c = fetched { throw ImportException(ImportError.Http) }
        c.error shouldBe ImportError.Http

        c.address = "bank.example.org"

        c.error shouldBe null
    }

    @Test
    fun `an unexpected exception becomes a message, never a crash`() {
        val c = fetched { throw IllegalStateException("decoder") }

        c.phase shouldBe ImportPhase.Input
        c.error shouldBe ImportError.Network
        job.isActive shouldBe true
    }

    @Test
    fun `fetch is ignored while a search runs`() {
        val c = gatedController()
        c.address = "bank.example"
        c.fetch()
        c.phase shouldBe ImportPhase.Loading

        c.fetch()

        importers.size shouldBe 1
    }

    @Test
    fun `cancelling the first search cancels the request, closes the importer and returns to the input`() {
        val c = gatedController()
        c.address = "bank.example"
        c.fetch()

        c.stopLoading()

        c.phase shouldBe ImportPhase.Input
        importers.single().cancelled shouldBe true
        importers.single().closed shouldBe true
        c.results shouldBe null
    }

    @Test
    fun `a new search closes the previous importer and what it found`() {
        val c = fetched { found("a", "b") }
        c.searchAgain()

        importers.single().closed shouldBe true
        c.results shouldBe null
        c.selectedId shouldBe null
        c.phase shouldBe ImportPhase.Input

        c.fetch()

        importers.size shouldBe 2
        importers.last().closed shouldBe false
        c.phase shouldBe ImportPhase.Results
    }

    @Test
    fun `the results are one value, previews and selection always belong to the discovery`() {
        val c = fetched { found("a", "b", external = listOf("cdn.bank.example")) }

        c.results!!.previews.map { it.id } shouldBe c.discovery!!.candidates.map { it.id }
        c.select("b")
        c.selectedId shouldBe "b"
        c.results!!.previews.map { it.id } shouldBe listOf("a", "b")

        c.select("not-offered") // an image of another search, or one that never existed
        c.selectedId shouldBe "b"
    }

    @Test
    fun `allowing a host keeps the selected image by identity when the ranking changes`() {
        val c = fetched { found("a", "b", external = listOf("cdn.bank.example")) }
        c.select("b")
        importers.single().next = { found("c", "b", "a") } // re-ranked, and a new image first

        c.allow("cdn.bank.example")

        importers.single().calls shouldBe listOf("discover:bank.example", "allow:cdn.bank.example")
        c.phase shouldBe ImportPhase.Results
        c.results!!.previews.map { it.id } shouldBe listOf("c", "b", "a")
        c.selectedId shouldBe "b"
        String(c.selectedBytes()!!) shouldBe "b"
    }

    @Test
    fun `while thumbnails of a new search are prepared the sheet still shows one consistent older result`() {
        val release = CountDownLatch(1)
        val started = CountDownLatch(1)
        var calls = 0
        val c = newController(
            previewContext = Dispatchers.Default,
            preview = {
                if (++calls > 2) { // the second search's previews wait
                    started.countDown()
                    release.await(5, TimeUnit.SECONDS)
                }
                ImportPreview(it.id, 64, 64, null)
            },
        ) { it.next = { if (calls == 0) found("a", "b", external = listOf("h")) else found("c", "a", "b") } }
        c.address = "bank.example"
        c.fetch()
        waitFor { c.phase == ImportPhase.Results }
        c.select("b")

        c.allow("h")
        started.await(5, TimeUnit.SECONDS)

        // Mid-way: still the first results, whole, with their own previews and selection.
        c.phase shouldBe ImportPhase.Loading
        c.results!!.previews.map { it.id } shouldBe listOf("a", "b")
        c.results!!.discovery.candidates.map { it.id } shouldBe listOf("a", "b")
        c.selectedId shouldBe "b"
        c.select("c") // not an image of the results on screen: ignored
        c.selectedId shouldBe "b"

        release.countDown()
        waitFor { c.phase == ImportPhase.Results }
        c.results!!.previews.map { it.id } shouldBe listOf("c", "a", "b")
        c.selectedId shouldBe "b"
        String(c.selectedBytes()!!) shouldBe "b"
    }

    @Test
    fun `a retry is the same request as an allow, passed on with the host`() {
        val c = fetched { found("a", retry = listOf("bank.example")) }
        c.discovery!!.retryHosts shouldBe listOf("bank.example")

        c.allow("bank.example")

        importers.single().calls shouldBe listOf("discover:bank.example", "allow:bank.example")
    }

    @Test
    fun `when allowing a host fails the results stay, the importer stays, and the error shows`() {
        val c = fetched { found("a", "b", external = listOf("cdn.bank.example")) }
        val before = c.results
        importers.single().next = { throw ImportException(ImportError.Timeout) }

        c.allow("cdn.bank.example")

        c.phase shouldBe ImportPhase.Results
        c.error shouldBe ImportError.Timeout
        c.results shouldBe before
        String(c.selectedBytes()!!) shouldBe "a"
        importers.single().closed shouldBe false // so it can be tried again
    }

    @Test
    fun `an unexpected failure while allowing a host also keeps the results`() {
        val c = fetched { found("a", "b", external = listOf("cdn.bank.example")) }
        importers.single().next = { throw IllegalStateException("boom") }

        c.allow("cdn.bank.example")

        c.phase shouldBe ImportPhase.Results
        c.error shouldBe ImportError.Network
        c.discovery!!.candidates.size shouldBe 2
    }

    @Test
    fun `cancelling while a host is being allowed returns to the results that were found`() {
        val c = fetched { found("a", "b", external = listOf("cdn.bank.example")) }
        importers.single().gate = CompletableDeferred()

        c.allow("cdn.bank.example")
        c.phase shouldBe ImportPhase.Loading
        c.stopLoading()

        c.phase shouldBe ImportPhase.Results
        c.discovery!!.candidates.size shouldBe 2
        importers.single().cancelled shouldBe true
        importers.single().closed shouldBe false
    }

    @Test
    fun `closing the sheet drops the importer and every image`() {
        val c = fetched { found("a") }

        c.close()

        importers.single().closed shouldBe true
        c.results shouldBe null
        c.selectedBytes() shouldBe null
    }

    @Test
    fun `an extension that adds nothing shows its reason and keeps the images, thumbnails and selection`() {
        val c = fetched { found("a", "b", external = listOf("cdn.bank.example")) }
        c.select("b")
        importers.single().next = { found("a", "b", retry = listOf("cdn.bank.example"), note = ImportError.Network) }

        c.allow("cdn.bank.example")

        c.phase shouldBe ImportPhase.Results
        c.error shouldBe ImportError.Network
        c.results!!.previews.map { it.id } shouldBe listOf("a", "b")
        c.selectedId shouldBe "b"
        c.discovery!!.retryHosts shouldBe listOf("cdn.bank.example")
    }

    @Test
    fun `an exhausted retry disappears at once, with the error, and the other host's action stays`() {
        val c = fetched { found("a", retry = listOf("cdn1.bank.example"), external = listOf("cdn2.bank.example")) }
        importers.single().next = {
            found("a", external = listOf("cdn2.bank.example"), retry = emptyList(), note = ImportError.Timeout)
        }

        c.allow("cdn1.bank.example")

        c.discovery!!.retryHosts shouldBe emptyList()
        c.discovery!!.externalHosts shouldBe listOf("cdn2.bank.example")
        c.error shouldBe ImportError.Timeout
        c.selectedId shouldBe "a"
        importers.single().calls shouldBe listOf("discover:bank.example", "allow:cdn1.bank.example")
    }

    @Test
    fun `when the last retry expires with no image left the empty result is applied and nothing stale stays`() {
        val c = fetched { found(retry = listOf("cdn.bank.example")) } // a search that found only something to retry
        c.phase shouldBe ImportPhase.Results
        c.discovery!!.retryHosts shouldBe listOf("cdn.bank.example")
        importers.single().next = { found(note = ImportError.Network) } // the third attempt failed: nothing is left

        c.allow("cdn.bank.example")

        c.phase shouldBe ImportPhase.Results
        c.discovery!!.retryHosts shouldBe emptyList()
        c.discovery!!.externalHosts shouldBe emptyList()
        c.results!!.previews shouldBe emptyList()
        c.selectedId shouldBe null
        c.selectedBytes() shouldBe null
        c.error shouldBe ImportError.Network
        importers.single().closed shouldBe false // Search again is still possible and closes it
    }

    @Test
    fun `an empty extension answer without a reason still says there were no images`() {
        val c = fetched { found(retry = listOf("cdn.bank.example")) }
        importers.single().next = { found() }

        c.allow("cdn.bank.example")

        c.discovery!!.retryHosts shouldBe emptyList()
        c.error shouldBe ImportError.NoImages
    }

    @Test
    fun `the next successful extension clears the error`() {
        val c = fetched { found("a", retry = listOf("cdn.bank.example")) }
        importers.single().next = { found("a", retry = listOf("cdn.bank.example"), note = ImportError.Network) }
        c.allow("cdn.bank.example")
        c.error shouldBe ImportError.Network

        importers.single().next = { found("b", "a") }
        c.allow("cdn.bank.example")

        c.error shouldBe null
        c.results!!.previews.map { it.id } shouldBe listOf("b", "a")
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000L
        while (!condition() && System.nanoTime() < end) Thread.sleep(5)
        condition() shouldBe true
    }
}
