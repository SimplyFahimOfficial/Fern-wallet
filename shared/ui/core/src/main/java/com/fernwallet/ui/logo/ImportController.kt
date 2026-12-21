package com.fernwallet.ui.logo

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fernwallet.data.media.logoimport.ImportError
import com.fernwallet.data.media.logoimport.ImportException
import com.fernwallet.data.media.logoimport.LogoDiscovery
import com.fernwallet.data.media.logoimport.LogoImportSession
import com.fernwallet.data.media.logoimport.LogoImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The state of one import sheet. It runs one import at a time. Whatever was found stays on screen when a later
 * step (allowing another host) fails or is cancelled; only [searchAgain], a new [fetch] and [close] drop the
 * importer and with it every downloaded byte.
 */
@Stable
internal class ImportController(
    private val scope: CoroutineScope,
    private val newImporter: () -> LogoImporter = LogoImportSession::create,
) {
    var phase by mutableStateOf(ImportPhase.Input)
        private set
    var error by mutableStateOf<ImportError?>(null)
        private set
    var discovery by mutableStateOf<LogoDiscovery?>(null)
        private set
    var selectedId by mutableStateOf<Int?>(null)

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

    /** The user agreed to contact [host] too; the results shown so far are kept if this fails. */
    fun allow(host: String) {
        val current = importer ?: return
        if (phase == ImportPhase.Loading) return
        run { current.allow(host) }
    }

    /** Cancel while loading: stops the request; a first search returns to the input, an extension to the results. */
    fun stopLoading() {
        job?.cancel()
        job = null
        if (discovery == null) {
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

    fun selectedBytes(): ByteArray? = discovery?.candidates?.firstOrNull { it.id == selectedId }?.bytes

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

    private fun show(found: LogoDiscovery) {
        val before = selectedBytes()
        discovery = found
        // An extension re-ranks the images: keep the one the user had selected if it is still offered.
        selectedId = found.candidates.firstOrNull { c -> before?.contentEquals(c.bytes) == true }?.id
            ?: found.candidates.firstOrNull()?.id
        val nothing = found.candidates.isEmpty() && found.externalHosts.isEmpty()
        phase = if (nothing) ImportPhase.Input else ImportPhase.Results
    }

    private fun fail(reason: ImportError) {
        error = reason
        phase = if (discovery == null) ImportPhase.Input else ImportPhase.Results
    }

    private fun discard() {
        job?.cancel()
        job = null
        importer?.close()
        importer = null
        discovery = null
        selectedId = null
        error = null
    }
}
