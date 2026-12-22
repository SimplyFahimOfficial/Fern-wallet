package com.fernwallet.ui.logo

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import com.fernwallet.data.media.logoimport.ImportError
import com.fernwallet.data.media.logoimport.ImportException
import com.fernwallet.data.media.logoimport.LogoCandidate
import com.fernwallet.data.media.logoimport.LogoDiscovery
import com.fernwallet.data.media.logoimport.LogoImageDecoding
import com.fernwallet.data.media.logoimport.LogoImportSession
import com.fernwallet.data.media.logoimport.LogoImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * What the sheet shows for a finished search, as one immutable value: the [discovery], one preview per candidate
 * (same ids, same order) and the selection, which is always one of those ids. Because it is replaced whole, a
 * thumbnail on screen, the selection and the bytes that [ImportController.selectedBytes] returns can't come from
 * different searches.
 */
@Stable
internal class ImportResults(
    val discovery: LogoDiscovery,
    val previews: List<ImportPreview>,
    val selectedId: String?,
)

/** A candidate as the sheet draws it; a thumbnail that can't be decoded stays selectable but is not drawn. */
internal fun previewOf(candidate: LogoCandidate): ImportPreview = ImportPreview(
    id = candidate.id,
    width = candidate.info.width,
    height = candidate.info.height,
    bitmap = LogoImageDecoding.thumbnail(candidate.bytes, ThumbnailPx)?.asImageBitmap(),
)

/**
 * The state of one import sheet. It runs one import at a time. Whatever was found stays on screen when a later
 * step (allowing another host, trying one again) fails or is cancelled; the importer, with the address and every
 * downloaded byte, is dropped when a search fails or is cancelled before it found anything, on a new search and
 * when the sheet closes.
 */
@Stable
internal class ImportController(
    private val scope: CoroutineScope,
    private val previewContext: CoroutineContext = Dispatchers.Default,
    private val makePreview: (LogoCandidate) -> ImportPreview = ::previewOf,
    private val newImporter: () -> LogoImporter = LogoImportSession::create,
) {
    var phase by mutableStateOf(ImportPhase.Input)
        private set
    var error by mutableStateOf<ImportError?>(null)
        private set
    var results by mutableStateOf<ImportResults?>(null)
        private set

    val discovery: LogoDiscovery? get() = results?.discovery
    val selectedId: String? get() = results?.selectedId

    private var typed by mutableStateOf("")
    private var importer: LogoImporter? = null
    private var job: Job? = null

    /** What the user typed; editing it clears the previous error. */
    var address: String
        get() = typed
        set(value) {
            typed = value
            error = null
        }

    /** The explicit user action: starts a fresh import of [address]. Does nothing while one is running. */
    fun fetch() {
        if (typed.isBlank() || phase == ImportPhase.Loading) return
        discard()
        val fresh = newImporter()
        importer = fresh
        run { fresh.discover(typed) }
    }

    /**
     * The user agreed to contact [host] too, or asked to try an allowed host again. The results shown so far are
     * kept if this fails. The importer decides what is allowed; this only passes the request on.
     */
    fun allow(host: String) {
        val current = importer ?: return
        if (phase == ImportPhase.Loading) return
        run { current.allow(host) }
    }

    /** Selects the image [id]; an id the current results don't offer changes nothing. */
    fun select(id: String) {
        val current = results ?: return
        if (current.previews.none { it.id == id }) return
        results = ImportResults(current.discovery, current.previews, id)
    }

    /** Cancel while loading: stops the request; a first search returns to the input, an extension to the results. */
    fun stopLoading() {
        job?.cancel()
        job = null
        if (results == null) {
            discard()
            phase = ImportPhase.Input
        } else {
            phase = ImportPhase.Results
        }
    }

    /** Back to the address field with nothing kept. */
    fun searchAgain() {
        discard()
        phase = ImportPhase.Input
    }

    fun close() {
        discard()
    }

    /** The bytes of the selected image, from the same results the thumbnails are drawn from. */
    fun selectedBytes(): ByteArray? {
        val current = results ?: return null
        return current.discovery.candidates.firstOrNull { it.id == current.selectedId }?.bytes
    }

    @Suppress("TooGenericExceptionCaught") // whatever an import throws must end in a message, never a crash
    private fun run(block: suspend () -> LogoDiscovery) {
        phase = ImportPhase.Loading
        error = null
        job = scope.launch {
            try {
                show(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                fail(e.error)
            } catch (_: Exception) {
                fail(ImportError.Network)
            }
        }
    }

    private suspend fun show(found: LogoDiscovery) {
        val empty = found.candidates.isEmpty() && found.externalHosts.isEmpty() && found.retryHosts.isEmpty()
        // A first search that found nothing goes back to the input. An extension's empty answer is applied as it is:
        // the actions that expired (a last retry, a host with nothing left) must not stay on screen.
        if (empty && results == null) return fail(ImportError.NoImages)
        val previews = withContext(previewContext) { found.candidates.map(makePreview) }
        // An extension re-ranks the images; the selected one stays selected if still offered (same id, same bytes).
        val kept = selectedId?.takeIf { id -> found.candidates.any { it.id == id } }
        results = ImportResults(found, previews, kept ?: found.candidates.firstOrNull()?.id)
        error = found.note ?: ImportError.NoImages.takeIf { empty } // why an extension added nothing
        phase = ImportPhase.Results
    }

    private fun fail(reason: ImportError) {
        error = reason
        if (results == null) {
            // Nothing was found: the importer, the address and what it downloaded are of no use any more.
            releaseImporter()
            phase = ImportPhase.Input
        } else {
            phase = ImportPhase.Results
        }
    }

    private fun releaseImporter() {
        importer?.close()
        importer = null
    }

    private fun discard() {
        job?.cancel()
        job = null
        releaseImporter()
        results = null
        error = null
    }
}

private const val ThumbnailPx = 160
