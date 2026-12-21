package com.fernwallet.data.media.logoimport

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import java.io.Closeable
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.min

/**
 * An image offered to the user. [bytes] are the downloaded file, held in memory only until the session closes.
 * [id] is the SHA-256 of [bytes]: it names this image and no other, however the results are re-ranked or extended, so
 * a thumbnail, a selection and the bytes that get saved can never drift apart.
 */
class LogoCandidate(val id: String, val bytes: ByteArray, val info: ImageInfo, val source: LogoSource, val score: Int)

/**
 * [externalHosts] are other hosts that hold more images (or that something redirected to); none of them was
 * contacted. Each is contacted only after the user agrees to that exact host ([LogoImporter.allow]).
 * [retryHosts] are hosts the user already agreed to, where a download failed in a way that may pass (no connection,
 * a timeout): [LogoImporter.allow] with the same host tries again, a few times at most.
 */
class LogoDiscovery(
    val candidates: List<LogoCandidate>,
    val externalHosts: List<String>,
    val retryHosts: List<String> = emptyList(),
)

/** One import the user can run, extend with a consented host, and discard. [LogoImportSession] is the real one. */
interface LogoImporter : Closeable {
    /** Looks for images at [address]: a domain, an https page or a direct https image address. */
    suspend fun discover(address: String): LogoDiscovery

    /** Continues after the user agreed to contact [host] as well; what was already found is kept. */
    suspend fun allow(host: String): LogoDiscovery
}

/**
 * One bounded, one-time import: find images for a website (or take a direct image address), download
 * them, and hand the user up to [MaxCandidates] to choose from. It runs only when [discover] is called,
 * keeps everything in memory (no files, no cache, no stored addresses) and forgets it all on [close].
 *
 * Consent is per exact host ([ImportUrls.consentHost]): the address the user typed, and every other host (an
 * image on a CDN, a redirect to another domain) only after [allow]. The whole run shares one deadline of
 * [timeoutMs]; when it ends while images are still downloading, the ones already found are returned.
 */
class LogoImportSession internal constructor(
    private val http: GuardedHttp,
    private val canDecode: (ByteArray) -> Boolean,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val timeoutMs: Long = Limits.SessionTimeoutMs,
) : LogoImporter {
    private var input = ""
    private var deadline = 0L
    private val approved: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val blocked: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val retryable: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val attempts = ConcurrentHashMap<String, Int>()
    private val downloads = ConcurrentHashMap<String, Fetched>()
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override suspend fun discover(address: String): LogoDiscovery {
        input = address
        approved.clear()
        return run()
    }

    override suspend fun allow(host: String): LogoDiscovery {
        approved += ImportUrls.consentHost(host)
        return run()
    }

    override fun close() {
        http.close()
        downloads.clear()
        failed.clear()
        approved.clear()
        blocked.clear()
        retryable.clear()
        attempts.clear()
        input = ""
    }

    private suspend fun run(): LogoDiscovery = withContext(dispatcher) {
        deadline = System.nanoTime() + timeoutMs * NanosPerMilli
        blocked.clear()
        retryable.clear()
        find()
    }

    @Suppress("ReturnCount", "ThrowsCount") // each early exit is a distinct outcome of the discovery
    private suspend fun find(): LogoDiscovery {
        val start = ImportUrls.parse(input)
        approved += ImportUrls.consentHost(start.host)
        val root = try {
            withinDeadline { download(start) }
        } catch (e: ImportException) {
            if (e.error == ImportError.ExternalSite) return LogoDiscovery(emptyList(), listOf(e.host.orEmpty()))
            throw e
        }
        downloads[root.url.toString()] = root // a redirected page is read again under its final address
        val direct = load(LogoHint(root.url, LogoSource.Direct))
        if (direct != null) return LogoDiscovery(ranked(listOf(direct)), emptyList())
        if (ImageSniffer.looksLikeSvg(root.bytes)) throw ImportException(ImportError.NotSupported)
        // Something that is neither a page nor an image (a GIF, an AVIF, a PDF) has nothing to discover.
        if (ImageSniffer.looksBinary(root.bytes)) throw ImportException(ImportError.NotSupported)

        val page = LogoHints.fromHtml(String(root.bytes, Charsets.UTF_8), root.url)
        val hints = page.hints.toMutableList()
        page.manifest?.let { hints += manifestHints(it) }
        val (own, other) = hints.sortedByDescending { it.source.weight }.distinctBy { it.url.toString() }
            .partition { ImportUrls.consentHost(it.url.host) in approved }
        blocked += other.map { ImportUrls.consentHost(it.url.host) }

        var found = loadAll(own.filter { it.source != LogoSource.OpenGraph })
        if (found.size < OpenGraphBelow) found = found + loadAll(own.filter { it.source == LogoSource.OpenGraph })
        val external = blocked.sorted()
        val retry = retryable.sorted()
        if (found.isEmpty() && external.isEmpty() && retry.isEmpty()) {
            throw ImportException(if (expired()) ImportError.Timeout else ImportError.NoImages)
        }
        return LogoDiscovery(ranked(found), external, retry)
    }

    /** The icons a manifest lists, resolved against the address the manifest was actually served from. */
    private suspend fun manifestHints(manifestUrl: HttpUrl): List<LogoHint> = try {
        val manifest = withinDeadline { download(manifestUrl) }
        LogoHints.fromManifest(String(manifest.bytes, Charsets.UTF_8), manifest.url)
    } catch (e: ImportException) {
        if (e.error == ImportError.ExternalSite) blocked += e.host.orEmpty()
        emptyList() // a missing or broken manifest only means fewer candidates
    }

    private fun allowed(url: HttpUrl) {
        val host = ImportUrls.consentHost(url.host)
        if (host !in approved) throw ImportException(ImportError.ExternalSite, host)
    }

    private fun expired(): Boolean = System.nanoTime() >= deadline

    private suspend fun <T> withinDeadline(block: suspend () -> T): T {
        val remaining = (deadline - System.nanoTime()) / NanosPerMilli
        if (remaining <= 0) throw ImportException(ImportError.Timeout)
        return try {
            withTimeout(remaining) { block() }
        } catch (e: TimeoutCancellationException) {
            throw ImportException(ImportError.Timeout).apply { initCause(e) }
        }
    }

    private suspend fun download(url: HttpUrl): Fetched {
        val key = url.toString()
        downloads[key]?.let { return it }
        return http.get(url, ::allowed).also { downloads[key] = it }
    }

    /**
     * At most [MaxDownloads] images, the most promising first and a few per source, fetched two at a time.
     * Each one is kept the moment it is ready, so a deadline that ends the rest keeps what already arrived.
     */
    private suspend fun loadAll(hints: List<LogoHint>): List<LogoCandidate> {
        val chosen = hints.groupBy { it.source }.values
            .flatMap { group -> group.sortedByDescending { it.size }.take(PerSource) }
            .sortedByDescending { it.source.weight }
            .take(MaxDownloads)
        val ready = ConcurrentLinkedQueue<LogoCandidate>()
        val remaining = (deadline - System.nanoTime()) / NanosPerMilli
        if (remaining > 0) {
            withTimeoutOrNull(remaining) {
                coroutineScope { chosen.forEach { hint -> launch { load(hint)?.let(ready::add) } } }
            }
        }
        return ready.toList()
    }

    /** The hint's image if it downloads and is a supported, decodable, big enough image; otherwise null. */
    @Suppress("ReturnCount")
    private suspend fun load(hint: LogoHint): LogoCandidate? {
        val key = hint.url.toString()
        if (key in failed) return null
        val fetched = try {
            download(hint.url)
        } catch (e: ImportException) {
            noteFailure(hint, e)
            if (hint.source == LogoSource.Direct && e.error != ImportError.ExternalSite) throw e
            return null
        }
        return candidateOf(hint, fetched.bytes).also { if (it == null) failed += key }
    }

    /**
     * What a failed download means for later: an image that redirects to another host is offered for consent; a
     * failure that may pass (no connection, a timeout) can be tried again by the user, [MaxAttempts] times per
     * address at most and always inside the session's byte budget and deadline; anything else is final.
     */
    private fun noteFailure(hint: LogoHint, e: ImportException) {
        val key = hint.url.toString()
        when {
            e.error == ImportError.ExternalSite -> blocked += e.host.orEmpty()
            e.error in Transient && (attempts.merge(key, 1, Int::plus) ?: 1) < MaxAttempts ->
                retryable += ImportUrls.consentHost(hint.url.host)
            else -> failed += key
        }
    }

    /** Bytes from a website are untrusted: whatever goes wrong while reading them only means "not usable". */
    private fun candidateOf(hint: LogoHint, downloaded: ByteArray): LogoCandidate? = runCatching {
        val bytes = ImageSniffer.normalize(downloaded)
        val info = ImageSniffer.inspect(bytes)
        if (info != null && min(info.width, info.height) >= ImageSniffer.MinSide && canDecode(bytes)) {
            LogoCandidate(sha256(bytes), bytes, info, hint.source, score(hint.source, info))
        } else {
            null
        }
    }.getOrNull()

    private fun ranked(found: List<LogoCandidate>): List<LogoCandidate> =
        found.sortedByDescending { it.score }
            .distinctBy { it.id }
            .distinctBy { it.source.takeIf { source -> source in OnePerSource } ?: it }
            .take(MaxCandidates)

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        const val MaxCandidates = 8
        private const val MaxDownloads = 14
        private const val PerSource = 2
        private const val OpenGraphBelow = 3
        private const val MaxAttempts = 3
        private val Transient = setOf(ImportError.Network, ImportError.Timeout)
        private const val NanosPerMilli = 1_000_000L
        private val OnePerSource = setOf(
            LogoSource.AppleTouch,
            LogoSource.Manifest,
            LogoSource.HighResFavicon,
            LogoSource.Favicon,
        )

        /** A session that talks to the real network. */
        fun create(): LogoImportSession =
            LogoImportSession(GuardedHttp(), LogoImageDecoding::canDecode)

        /** Where it was found, how big it really is, how square, and whether it is transparent. Higher is better. */
        @Suppress("MagicNumber")
        internal fun score(source: LogoSource, info: ImageInfo): Int {
            val side = min(info.width, info.height)
            val resolution = min(side, 512) * 30 / 512 - if (side < 32) 15 else 0
            val ratio = ImageSniffer.aspect(info)
            val aspect = when {
                ratio <= 1.1f -> 15
                ratio <= 1.5f -> 8
                ratio <= 2f -> 0
                else -> -min((ratio * 5).toInt(), 30)
            }
            return source.weight + resolution + aspect + if (info.hasAlpha) 8 else 0
        }
    }
}
