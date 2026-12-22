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
import java.util.concurrent.CopyOnWriteArrayList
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
 * a timeout) and attempts are left: [LogoImporter.allow] with that host tries those images again, and only that
 * host's. [note] is why the last [LogoImporter.allow] added nothing (null when it did, or for the first search).
 * [candidates] always include everything found earlier.
 */
class LogoDiscovery(
    val candidates: List<LogoCandidate>,
    val externalHosts: List<String>,
    val retryHosts: List<String> = emptyList(),
    val note: ImportError? = null,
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
 * image on a CDN, a redirect to another domain) only after [allow]. What waits for a host is kept as tasks:
 * [allow] runs the tasks of that one host and nothing else, so another host's images, consent and retry attempts are
 * untouched, and everything found earlier stays. Each run shares one deadline of [timeoutMs]; when it ends while
 * images are still downloading, the ones already found are kept and the rest can be tried again.
 */
class LogoImportSession internal constructor(
    private val http: GuardedHttp,
    private val canDecode: (ByteArray) -> Boolean,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val timeoutMs: Long = Limits.SessionTimeoutMs,
) : LogoImporter {
    /** Something to do once the user agrees to a host: download an image, or read a manifest for more images. */
    private sealed interface Task {
        val key: String
    }

    private class ImageTask(val hint: LogoHint) : Task {
        override val key: String = hint.url.toString()
    }

    private class ManifestTask(val url: HttpUrl) : Task {
        override val key: String = "manifest:$url"
    }

    private var input = ""
    private var deadline = 0L
    private var rootHost: String? = null // the host the first page redirected to and waits for consent
    private var started = false
    private var runError: ImportError? = null
    private val approved: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val loaded = ConcurrentHashMap<String, LogoCandidate>() // image address -> what it turned out to be
    private val waiting = ConcurrentHashMap<String, MutableList<Task>>() // host that needs consent -> its tasks
    private val retrying = ConcurrentHashMap<String, ImageTask>() // images that may work on another attempt
    private val attempts = ConcurrentHashMap<String, Int>()
    private val downloads = ConcurrentHashMap<String, Fetched>()
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override suspend fun discover(address: String): LogoDiscovery {
        reset()
        input = address
        return run { find() }
    }

    override suspend fun allow(host: String): LogoDiscovery {
        val chosen = ImportUrls.consentHost(host)
        return if (started) allowTasksOf(chosen) else allowRootHost(chosen)
    }

    /** Still the first search: only the host its first page redirected to can be allowed. */
    private suspend fun allowRootHost(chosen: String): LogoDiscovery {
        if (chosen != rootHost) return snapshot()
        approved += chosen
        rootHost = null
        return run { find() }
    }

    /** Only a host the user was asked about, or one already allowed whose images failed, has anything to run. */
    private suspend fun allowTasksOf(chosen: String): LogoDiscovery {
        val tasks = waiting[chosen].orEmpty() + retrying.values.filter { it.host() == chosen }
        if (tasks.isEmpty()) return snapshot()
        approved += chosen
        return run { extend(chosen, tasks) }
    }

    override fun close() {
        http.close()
        reset()
    }

    private fun reset() {
        downloads.clear()
        failed.clear()
        approved.clear()
        loaded.clear()
        waiting.clear()
        retrying.clear()
        attempts.clear()
        rootHost = null
        started = false
        runError = null
        input = ""
    }

    private suspend fun run(block: suspend () -> LogoDiscovery): LogoDiscovery = withContext(dispatcher) {
        deadline = System.nanoTime() + timeoutMs * NanosPerMilli
        runError = null
        block()
    }

    private fun ImageTask.host(): String = ImportUrls.consentHost(hint.url.host)

    @Suppress("ReturnCount", "ThrowsCount") // each early exit is a distinct outcome of the discovery
    private suspend fun find(): LogoDiscovery {
        val start = ImportUrls.parse(input)
        approved += ImportUrls.consentHost(start.host)
        val root = try {
            withinDeadline { download(start) }
        } catch (e: ImportException) {
            if (e.error != ImportError.ExternalSite) throw e
            rootHost = e.host
            return snapshot()
        }
        started = true
        downloads[root.url.toString()] = root // a redirected page is read again under its final address
        loadHints(listOf(LogoHint(root.url, LogoSource.Direct)))
        if (loaded.isNotEmpty()) return snapshot()
        if (ImageSniffer.looksLikeSvg(root.bytes)) throw ImportException(ImportError.NotSupported)
        // Something that is neither a page nor an image (a GIF, an AVIF, a PDF) has nothing to discover.
        if (ImageSniffer.looksBinary(root.bytes)) throw ImportException(ImportError.NotSupported)

        val page = LogoHints.fromHtml(String(root.bytes, Charsets.UTF_8), root.url)
        val hints = page.hints + page.manifest?.let { manifestHints(it) }.orEmpty()
        val own = dispatch(hints)
        loadHints(own.filter { it.source != LogoSource.OpenGraph })
        if (loaded.size < OpenGraphBelow) loadHints(own.filter { it.source == LogoSource.OpenGraph })
        val found = snapshot()
        if (found.candidates.isEmpty() && found.externalHosts.isEmpty() && found.retryHosts.isEmpty()) {
            throw ImportException(if (expired()) ImportError.Timeout else ImportError.NoImages)
        }
        return found
    }

    /** Runs the tasks of [host], which the user just allowed (or asked to try again), and no others. */
    private suspend fun extend(host: String, tasks: List<Task>): LogoDiscovery {
        waiting.remove(host)
        val before = loaded.size
        val images = tasks.filterIsInstance<ImageTask>().map { it.hint }
        val manifestHints = tasks.filterIsInstance<ManifestTask>().flatMap { manifestHints(it.url) }
        loadHints(images + dispatch(manifestHints))
        return snapshot(note = if (loaded.size > before) null else runError ?: ImportError.NoImages)
    }

    /** The hints of approved hosts, to load now; the others wait, per host, for the user's consent. */
    private fun dispatch(hints: List<LogoHint>): List<LogoHint> {
        val (own, other) = hints.sortedByDescending { it.source.weight }.distinctBy { it.url.toString() }
            .partition { ImportUrls.consentHost(it.url.host) in approved }
        other.forEach { wait(ImportUrls.consentHost(it.url.host), ImageTask(it)) }
        return own
    }

    private fun wait(host: String, task: Task) {
        val queue = waiting.getOrPut(host) { CopyOnWriteArrayList() }
        if (queue.none { it.key == task.key }) queue += task
    }

    private fun snapshot(note: ImportError? = null): LogoDiscovery = LogoDiscovery(
        candidates = ranked(loaded.values.toList()),
        externalHosts = (waiting.filterValues { it.isNotEmpty() }.keys + listOfNotNull(rootHost)).sorted(),
        retryHosts = retrying.values.map { it.host() }.distinct().sorted(),
        note = note,
    )

    /** The icons a manifest lists, resolved against the address the manifest was actually served from. */
    private suspend fun manifestHints(manifestUrl: HttpUrl): List<LogoHint> = try {
        val manifest = withinDeadline { download(manifestUrl) }
        LogoHints.fromManifest(String(manifest.bytes, Charsets.UTF_8), manifest.url)
    } catch (e: ImportException) {
        if (e.error == ImportError.ExternalSite) wait(e.host.orEmpty(), ManifestTask(manifestUrl))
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
     * At most [MaxDownloads] images, the most promising first and a few per source, fetched two at a time. Each one
     * is kept the moment it is ready, so a deadline that ends the rest keeps what already arrived; the ones the
     * deadline cut off can be tried again.
     */
    private suspend fun loadHints(hints: List<LogoHint>) {
        val chosen = hints.groupBy { it.source }.values
            .flatMap { group -> group.sortedByDescending { it.size }.take(PerSource) }
            .sortedByDescending { it.source.weight }
            .take(MaxDownloads)
        val settled: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val remaining = (deadline - System.nanoTime()) / NanosPerMilli
        if (remaining > 0) {
            withTimeoutOrNull(remaining) {
                coroutineScope {
                    chosen.forEach { hint ->
                        launch {
                            loadHint(hint)
                            settled += hint.url.toString()
                        }
                    }
                }
            }
        }
        chosen.filter { it.url.toString() !in settled && it.source != LogoSource.Direct }.forEach {
            retrying[it.url.toString()] = ImageTask(it) // cut off by the deadline, not failed: no attempt is used up
            runError = ImportError.Timeout
        }
    }

    /** Downloads one image and files the outcome: loaded, waiting for consent, to retry, or final. */
    private suspend fun loadHint(hint: LogoHint) {
        val key = hint.url.toString()
        if (key in failed || loaded.containsKey(key)) return
        val fetched = try {
            download(hint.url)
        } catch (e: ImportException) {
            noteFailure(hint, e)
            if (hint.source == LogoSource.Direct && e.error != ImportError.ExternalSite) throw e
            return
        }
        retrying.remove(key)
        val candidate = candidateOf(hint, fetched.bytes)
        if (candidate != null) loaded[key] = candidate else failed += key
    }

    /**
     * What a failed download means for later: an image that redirects to another host waits for consent to that
     * host; a failure that may pass (no connection, a timeout) can be tried again by the user, [MaxAttempts] times per
     * address at most and always inside the session's byte budget and deadline; anything else is final. Exhausted
     * attempts remove the retry at once.
     */
    private fun noteFailure(hint: LogoHint, e: ImportException) {
        val key = hint.url.toString()
        runError = if (e.error == ImportError.ExternalSite) runError else e.error
        when {
            e.error == ImportError.ExternalSite -> {
                retrying.remove(key)
                wait(e.host.orEmpty(), ImageTask(hint))
            }
            e.error in Transient && (attempts.merge(key, 1, Int::plus) ?: 1) < MaxAttempts ->
                retrying[key] = ImageTask(hint)
            else -> {
                retrying.remove(key)
                failed += key
            }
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
        found.sortedWith(compareByDescending<LogoCandidate> { it.score }.thenBy { it.id })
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
