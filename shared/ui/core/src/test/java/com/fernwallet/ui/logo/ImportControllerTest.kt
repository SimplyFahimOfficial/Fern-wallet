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

    private fun controllerOf(answer: () -> LogoDiscovery): ImportController = ImportController(scope) {
        FakeImporter().also {
            it.next = answer
            importers += it
        }
    }

    private fun gatedController(): ImportController = ImportController(scope) {
        FakeImporter().also {
            it.gate = CompletableDeferred()
            importers += it
        }
    }

    private fun fetched(answer: () -> LogoDiscovery): ImportController = controllerOf(answer).also {
        it.address = "bank.example"
        it.fetch()
    }

    private fun candidate(id: Int, seed: Int = id): LogoCandidate =
        LogoCandidate(
            id,
            byteArrayOf(seed.toByte()),
            ImageInfo(ImageFormat.Png, 64, 64, true),
            LogoSource.AppleTouch,
            100 - id
        )

    private fun found(vararg ids: Int, external: List<String> = emptyList()): LogoDiscovery =
        LogoDiscovery(ids.map { candidate(it) }, external)

    @Test
    fun `nothing starts until fetch, and a blank address never does`() {
        val c = controllerOf { found(0) }

        c.fetch()

        importers.size shouldBe 0
        c.phase shouldBe ImportPhase.Input
    }

    @Test
    fun `fetch shows the results with the best image selected`() {
        val c = fetched { found(0, 1, 2) }

        c.phase shouldBe ImportPhase.Results
        c.selectedId shouldBe 0
        c.selectedBytes()!!.toList() shouldBe listOf<Byte>(0)
        importers.single().calls shouldBe listOf("discover:bank.example")
    }

    @Test
    fun `a failed first search returns to the input with the reason, and the address stays`() {
        val c = fetched { throw ImportException(ImportError.Network) }

        c.phase shouldBe ImportPhase.Input
        c.error shouldBe ImportError.Network
        c.address shouldBe "bank.example"
        c.discovery shouldBe null
    }

    @Test
    fun `editing the address clears the old error`() {
        val c = fetched { throw ImportException(ImportError.Http) }
        c.error shouldBe ImportError.Http

        c.address = "bank.example.org"

        c.error shouldBe null
    }

    @Test
    fun `an empty search result stays on the input`() {
        fetched { found() }.phase shouldBe ImportPhase.Input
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
        c.discovery shouldBe null
    }

    @Test
    fun `a new search closes the previous importer and what it found`() {
        val c = fetched { found(0, 1) }
        c.searchAgain()

        importers.single().closed shouldBe true
        c.discovery shouldBe null
        c.selectedId shouldBe null
        c.phase shouldBe ImportPhase.Input

        c.fetch()

        importers.size shouldBe 2
        importers.last().closed shouldBe false
        c.phase shouldBe ImportPhase.Results
    }

    @Test
    fun `allowing a host extends the results and keeps the selected image`() {
        val c = fetched { found(0, 1, external = listOf("cdn.bank.example")) }
        c.selectedId = 1
        // The extension re-ranks: the selected image (byte 1) is now id 2.
        importers.single().next = {
            LogoDiscovery(listOf(candidate(0, seed = 7), candidate(1, seed = 0), candidate(2, seed = 1)), emptyList())
        }

        c.allow("cdn.bank.example")

        importers.single().calls shouldBe listOf("discover:bank.example", "allow:cdn.bank.example")
        c.phase shouldBe ImportPhase.Results
        c.discovery!!.candidates.size shouldBe 3
        c.selectedId shouldBe 2
        c.selectedBytes()!!.toList() shouldBe listOf<Byte>(1)
    }

    @Test
    fun `when allowing a host fails the results stay and the error shows`() {
        val c = fetched { found(0, 1, external = listOf("cdn.bank.example")) }
        val before = c.discovery
        importers.single().next = { throw ImportException(ImportError.Timeout) }

        c.allow("cdn.bank.example")

        c.phase shouldBe ImportPhase.Results
        c.error shouldBe ImportError.Timeout
        c.discovery shouldBe before
        c.selectedBytes() shouldBe before!!.candidates[0].bytes
        importers.single().closed shouldBe false
    }

    @Test
    fun `an unexpected failure while allowing a host also keeps the results`() {
        val c = fetched { found(0, 1, external = listOf("cdn.bank.example")) }
        importers.single().next = { throw IllegalStateException("boom") }

        c.allow("cdn.bank.example")

        c.phase shouldBe ImportPhase.Results
        c.error shouldBe ImportError.Network
        c.discovery!!.candidates.size shouldBe 2
    }

    @Test
    fun `cancelling while a host is being allowed returns to the results that were found`() {
        val c = fetched { found(0, 1, external = listOf("cdn.bank.example")) }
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
        val c = fetched { found(0) }

        c.close()

        importers.single().closed shouldBe true
        c.discovery shouldBe null
        c.selectedBytes() shouldBe null
    }
}
