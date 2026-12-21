package com.fernwallet.data.media.logoimport

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import java.io.Closeable
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/** An image offered to the user. [bytes] are the downloaded file, held in memory only until the session closes. */
class LogoCandidate(val id: Int, val bytes: ByteArray, val info: ImageInfo, val source: LogoSource, val score: Int)

/**
 * [externalSites] are other sites that hold more images; none of them was contacted. They are only
 * contacted after the user agrees ([LogoImportSession.allow]).
 */
class LogoDiscovery(val candidates: List<LogoCandidate>, val externalSites: List<String>)

/**
 * One bounded, one-time import: find images for a website (or take a direct image address), download
 * them, and hand the user up to [MaxCandidates] to choose from. It runs only when [discover] is called,
 * keeps everything in memory (no files, no cache, no stored addresses) and forgets it all on [close].
 */
class LogoImportSession internal constructor(
    private val http: GuardedHttp,
    private val canDecode: (ByteArray) -> Boolean,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : Closeable {
    private var input = ""
    private val approved: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val downloads = ConcurrentHashMap<String, Fetched>()
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Looks for images at [address]: a domain, an https page or a direct https image address. */
    suspend fun discover(address: String): LogoDiscovery {
        input = address
        approved.clear()
        return run()
    }

    /** Continues after the user agreed to contact [site] as well. */
    suspend fun allow(site: String): LogoDiscovery {
        approved += site
        return run()
    }

    override fun close() {
        http.close()
        downloads.clear()
        failed.clear()
        approved.clear()
        input = ""
    }

    private suspend fun run(): LogoDiscovery = try {
        withContext(dispatcher) { withTimeout(Limits.SessionTimeoutMs) { find() } }
    } catch (e: TimeoutCancellationException) {
        throw ImportException(ImportError.Timeout).apply { initCause(e) }
    }

    @Suppress("ReturnCount", "ThrowsCount") // each early exit is a distinct outcome of the discovery
    private suspend fun find(): LogoDiscovery {
        val start = ImportUrls.parse(input)
        approved += ImportUrls.site(start.host)
        val root = try {
            download(start)
        } catch (e: ImportException) {
            if (e.error == ImportError.ExternalSite) return LogoDiscovery(emptyList(), listOf(e.site.orEmpty()))
            throw e
        }
        downloads[root.url.toString()] = root // a redirected page is read again under its final address
        val direct = load(LogoHint(root.url, LogoSource.Direct))
        if (direct != null) return LogoDiscovery(ranked(listOf(direct)), emptyList())
        if (ImageSniffer.looksLikeSvg(root.bytes)) throw ImportException(ImportError.NotSupported)

        val external = sortedSetOf<String>()
        val page = LogoHints.fromHtml(String(root.bytes, Charsets.UTF_8), root.url)
        val hints = page.hints.toMutableList()
        page.manifest?.let { manifestUrl ->
            try {
                hints += LogoHints.fromManifest(String(download(manifestUrl).bytes, Charsets.UTF_8), manifestUrl)
            } catch (e: ImportException) {
                if (e.error == ImportError.ExternalSite) external += e.site.orEmpty()
            }
        }
        val (own, other) = hints.sortedByDescending { it.source.weight }.distinctBy { it.url.toString() }
            .partition { ImportUrls.site(it.url.host) in approved }
        other.mapTo(external) { ImportUrls.site(it.url.host) }

        var found = loadAll(own.filter { it.source != LogoSource.OpenGraph })
        if (found.size < OpenGraphBelow) found = found + loadAll(own.filter { it.source == LogoSource.OpenGraph })
        if (found.isEmpty() && external.isEmpty()) throw ImportException(ImportError.NoImages)
        return LogoDiscovery(ranked(found), external.toList())
    }

    private fun allowed(url: HttpUrl) {
        val site = ImportUrls.site(url.host)
        if (site !in approved) throw ImportException(ImportError.ExternalSite, site)
    }

    private suspend fun download(url: HttpUrl): Fetched {
        val key = url.toString()
        downloads[key]?.let { return it }
        return http.get(url, ::allowed).also { downloads[key] = it }
    }

    /** At most [MaxDownloads] images, the most promising first and a few per source, fetched two at a time. */
    private suspend fun loadAll(hints: List<LogoHint>): List<LogoCandidate> {
        val chosen = hints.groupBy { it.source }.values
            .flatMap { group -> group.sortedByDescending { it.size }.take(PerSource) }
            .sortedByDescending { it.source.weight }
            .take(MaxDownloads)
        return coroutineScope { chosen.map { async { load(it) } }.awaitAll().filterNotNull() }
    }

    /** The hint's image if it downloads and is a supported, decodable, big enough image; otherwise null. */
    @Suppress("ReturnCount")
    private suspend fun load(hint: LogoHint): LogoCandidate? {
        val key = hint.url.toString()
        if (key in failed) return null
        val bytes = try {
            ImageSniffer.normalize(download(hint.url).bytes)
        } catch (e: ImportException) {
            if (e.error != ImportError.ExternalSite) failed += key
            if (hint.source == LogoSource.Direct) throw e
            return null
        }
        val info = ImageSniffer.inspect(bytes)
        val usable = info != null && min(info.width, info.height) >= ImageSniffer.MinSide && canDecode(bytes)
        if (!usable) failed += key
        return if (usable) LogoCandidate(0, bytes, info!!, hint.source, score(hint.source, info)) else null
    }

    private fun ranked(found: List<LogoCandidate>): List<LogoCandidate> =
        found.sortedByDescending { it.score }
            .distinctBy { sha256(it.bytes) }
            .distinctBy { it.source.takeIf { source -> source in OnePerSource } ?: it }
            .take(MaxCandidates)
            .mapIndexed { index, c -> LogoCandidate(index, c.bytes, c.info, c.source, c.score) }

    private fun sha256(bytes: ByteArray): List<Byte> = MessageDigest.getInstance("SHA-256").digest(bytes).toList()

    companion object {
        const val MaxCandidates = 8
        private const val MaxDownloads = 14
        private const val PerSource = 2
        private const val OpenGraphBelow = 3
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
