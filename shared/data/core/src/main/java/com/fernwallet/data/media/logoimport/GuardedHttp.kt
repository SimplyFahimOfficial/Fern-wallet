package com.fernwallet.data.media.logoimport

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Everything an import session may download, counted after decompression. */
class FetchBudget(private val limit: Long = Limits.SessionBytes) {
    private val used = AtomicLong()
    fun charge(bytes: Int) {
        if (used.addAndGet(bytes.toLong()) > limit) throw ImportException(ImportError.TooLarge)
    }
}

object Limits {
    const val HtmlBytes = 1024 * 1024
    const val ImageBytes = 3 * 1024 * 1024
    const val SessionBytes = 15L * 1024 * 1024
    const val Redirects = 3
    const val Concurrent = 2
    const val SessionTimeoutMs = 60_000L
}

/** What a download returned: the final address it came from and its (bounded) body. */
internal class Fetched(val url: HttpUrl, val bytes: ByteArray)

/** Resolves a name only to public addresses. OkHttp connects to exactly these, so a name can't rebind. */
internal class PublicDns(private val delegate: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        if (addresses.isEmpty() || addresses.any { !ImportUrls.isPublicAddress(it.address) }) {
            throw ImportException(ImportError.UnsafeAddress)
        }
        return addresses
    }
}

/**
 * The only HTTP client of the app. Https on port 443 only, certificates and host names checked by
 * the platform, no cookies, no cache, no proxy, no Referer or credentials, at most
 * [Limits.Concurrent] requests at once. Redirects are followed here, not by OkHttp, so every hop is
 * validated like the first address. Nothing is logged: not addresses, not bodies.
 */
internal class GuardedHttp(
    private val client: OkHttpClient = defaultClient(),
    private val budget: FetchBudget = FetchBudget(),
) {
    /**
     * GETs [first], following up to [Limits.Redirects] redirects in all. [followed] is how many redirects the chain
     * already used before [first] (a resume after consent or a retry starts at the hop that stopped, not at zero).
     * [allow] says whether an address may be contacted at all and throws [ImportException] (with the site to ask
     * the user about) when not. Images may be up to [Limits.ImageBytes]; anything else (a page) is cut at
     * [Limits.HtmlBytes].
     */
    suspend fun get(first: HttpUrl, allow: (HttpUrl) -> Unit, followed: Int = 0): Fetched {
        var url = first
        var used = followed
        while (true) {
            when (val step = hop(url, allow, used)) {
                is Step.Body -> return Fetched(url, step.bytes)
                is Step.Redirect -> {
                    if (++used > Limits.Redirects) throw ImportException(ImportError.TooManyRedirects)
                    url = url.resolve(step.location) ?: throw ImportException(ImportError.InvalidAddress)
                }
            }
        }
    }

    /**
     * One request of the chain, reached after [used] redirects. A refusal or failure remembers this hop and that
     * count, so a later consent or retry resumes here with the redirects that are left.
     */
    private suspend fun hop(url: HttpUrl, allow: (HttpUrl) -> Unit, used: Int): Step {
        ImportUrls.ensureSafe(url)
        return try {
            allow(url)
            request(url)
        } catch (e: ImportException) {
            throw e.failedAt(url, used)
        }
    }

    fun close() {
        client.dispatcher.cancelAll()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private sealed interface Step {
        class Body(val bytes: ByteArray) : Step
        class Redirect(val location: String) : Step
    }

    private suspend fun request(url: HttpUrl): Step = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(
            Request.Builder().url(url).header("Accept", "image/*,text/html,application/json;q=0.8,*/*;q=0.5")
                .header("User-Agent", "Mozilla/5.0 (Android) FernWallet").build()
        )
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e.toImportException())
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    continuation.resume(response.use(::step))
                } catch (e: ImportException) {
                    continuation.resumeWithException(e)
                } catch (e: IOException) {
                    continuation.resumeWithException(e.toImportException())
                }
            }
        })
    }

    private fun step(response: Response): Step = when {
        response.code in RedirectCodes -> Step.Redirect(
            response.header("Location") ?: throw ImportException(ImportError.InvalidAddress)
        )
        !response.isSuccessful -> throw ImportException(ImportError.Http)
        else -> Step.Body(readBounded(response.body ?: throw ImportException(ImportError.Network)))
    }

    /** The decompressed body: an image up to the image limit (more is refused), a page up to the HTML limit (cut). */
    private fun readBounded(body: ResponseBody): ByteArray {
        if (body.contentType()?.type == "image" && body.contentLength() > Limits.ImageBytes) {
            throw ImportException(ImportError.TooLarge)
        }
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BufferSize)
        var limit = Limits.ImageBytes
        var sniffed = false
        body.byteStream().use { stream ->
            var n = stream.read(buffer)
            while (n >= 0 && out.size() <= limit) {
                budget.charge(n)
                out.write(buffer, 0, n)
                if (!sniffed && out.size() >= SniffBytes) {
                    sniffed = true
                    limit = limitFor(out.toByteArray())
                }
                n = if (out.size() > limit) -1 else stream.read(buffer)
            }
        }
        if (out.size() <= limit) return out.toByteArray()
        // A page is cut where the limit is; an image over its limit is refused.
        if (limit == Limits.HtmlBytes) return out.toByteArray().copyOf(limit)
        throw ImportException(ImportError.TooLarge)
    }

    private fun limitFor(head: ByteArray): Int = if (ImageSniffer.isImage(head)) Limits.ImageBytes else Limits.HtmlBytes

    private fun IOException.toImportException(): ImportException = when {
        this is ImportException -> this
        cause is ImportException -> cause as ImportException // a DNS check failing inside OkHttp
        this is SSLException -> ImportException(ImportError.Secure)
        this is InterruptedIOException -> ImportException(ImportError.Timeout)
        else -> ImportException(ImportError.Network)
    }

    companion object {
        private const val BufferSize = 8 * 1024
        private const val SniffBytes = 32
        private val RedirectCodes = setOf(301, 302, 303, 307, 308)

        private fun twoAtATime(): Dispatcher = Dispatcher().also {
            it.maxRequests = Limits.Concurrent
            it.maxRequestsPerHost = Limits.Concurrent
        }

        @Suppress("MagicNumber")
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .dns(PublicDns())
            .proxy(Proxy.NO_PROXY) // a proxy would resolve names itself and skip the address check
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS)) // no cleartext
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .dispatcher(twoAtATime())
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build() // no cookie jar, no cache, no authenticator: OkHttp's defaults are none
    }
}
