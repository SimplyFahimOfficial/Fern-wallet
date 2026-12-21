package com.fernwallet.ui.logo

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fernwallet.data.media.logoimport.ImportError
import com.fernwallet.data.media.logoimport.ImportException
import com.fernwallet.data.media.logoimport.LogoCandidate
import com.fernwallet.data.media.logoimport.LogoDiscovery
import com.fernwallet.data.media.logoimport.LogoImageDecoding
import com.fernwallet.data.media.logoimport.LogoImportSession
import com.fernwallet.design.system.appearance.contentColor
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.ui.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the confirmed image becomes: a round logo, or a card background. */
enum class ImportTarget { Logo, Background }

/** Where the sheet is: asking for an address, searching, or showing what was found. */
enum class ImportPhase { Input, Loading, Results }

/** One image to choose from; [bitmap] is null until its thumbnail is decoded. */
@Stable
class ImportPreview(val id: Int, val width: Int, val height: Int, val bitmap: ImageBitmap?)

@Stable
class ImportSheetState(
    val phase: ImportPhase = ImportPhase.Input,
    val address: String = "",
    val error: ImportError? = null,
    val previews: List<ImportPreview> = emptyList(),
    val selectedId: Int? = null,
    val externalSites: List<String> = emptyList(),
)

class ImportSheetActions(
    val onAddressChange: (String) -> Unit,
    val onPaste: () -> Unit,
    val onFetch: () -> Unit,
    val onCancel: () -> Unit,
    val onSelect: (Int) -> Unit,
    val onAllow: (String) -> Unit,
    val onSearchAgain: () -> Unit,
    val onConfirm: () -> Unit,
)

/**
 * Bottom sheet for the one-time import of a website's logo (or a direct image) into an account.
 * Nothing is requested until the user taps Fetch; the sheet's session lives only as long as the sheet
 * and keeps everything in memory. [onConfirm] gets the bytes of the one image the user chose.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportLogoFromUrlSheet(
    target: ImportTarget,
    accountName: String,
    accountColor: Color,
    onConfirm: (ByteArray) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val controller = remember { ImportController(scope) }
    DisposableEffect(controller) { onDispose(controller::close) }
    val previews by produceState(emptyList<ImportPreview>(), controller.discovery) {
        value = withContext(Dispatchers.Default) { controller.discovery?.candidates.orEmpty().map(::preview) }
    }
    ModalBottomSheet(
        modifier = modifier,
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        ImportLogoFromUrlContent(
            target = target,
            accountName = accountName,
            accountColor = accountColor,
            state = ImportSheetState(
                phase = controller.phase,
                address = controller.address,
                error = controller.error,
                previews = previews,
                selectedId = controller.selectedId,
                externalSites = controller.discovery?.externalSites.orEmpty(),
            ),
            actions = ImportSheetActions(
                onAddressChange = { controller.address = it },
                onPaste = {
                    scope.launch {
                        clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
                            ?.let { controller.address = it.toString().trim() }
                    }
                },
                onFetch = controller::fetch,
                onCancel = controller::cancel,
                onSelect = { controller.selectedId = it },
                onAllow = controller::allow,
                onSearchAgain = controller::cancel,
                onConfirm = { controller.selectedBytes()?.let(onConfirm) },
            ),
        )
    }
}

/** Runs one import at a time; cancelling or closing drops the session and every downloaded byte. */
@Stable
internal class ImportController(
    private val scope: CoroutineScope,
    private val newSession: () -> LogoImportSession = LogoImportSession::create,
) {
    var phase by mutableStateOf(ImportPhase.Input)
        private set
    var address by mutableStateOf("")
    var error by mutableStateOf<ImportError?>(null)
        private set
    var discovery by mutableStateOf<LogoDiscovery?>(null)
        private set
    var selectedId by mutableStateOf<Int?>(null)
    private var session: LogoImportSession? = null
    private var job: Job? = null

    fun fetch() {
        if (address.isBlank() || phase == ImportPhase.Loading) return
        reset()
        session = newSession()
        run { it.discover(address) }
    }

    fun allow(site: String) {
        val current = session ?: return
        job?.cancel()
        run { current.allow(site) }
    }

    /** Stops what is running and forgets everything that was found. */
    fun cancel() {
        reset()
        phase = ImportPhase.Input
    }

    fun close() {
        reset()
    }

    fun selectedBytes(): ByteArray? = discovery?.candidates?.firstOrNull { it.id == selectedId }?.bytes

    private fun run(block: suspend (LogoImportSession) -> LogoDiscovery) {
        val current = session ?: return
        phase = ImportPhase.Loading
        error = null
        job = scope.launch {
            try {
                val found = block(current)
                discovery = found
                selectedId = found.candidates.firstOrNull()?.id
                val nothing = found.candidates.isEmpty() && found.externalSites.isEmpty()
                phase = if (nothing) ImportPhase.Input else ImportPhase.Results
            } catch (e: ImportException) {
                error = e.error
                phase = ImportPhase.Input
            }
        }
    }

    private fun reset() {
        job?.cancel()
        job = null
        session?.close()
        session = null
        discovery = null
        selectedId = null
        error = null
    }
}

private fun preview(candidate: LogoCandidate): ImportPreview = ImportPreview(
    id = candidate.id,
    width = candidate.info.width,
    height = candidate.info.height,
    bitmap = LogoImageDecoding.thumbnail(candidate.bytes, ThumbnailPx)?.asImageBitmap(),
)

/** The stateless sheet body, so every state can be previewed and tested without a network. */
@Suppress("LongMethod")
@Composable
fun ImportLogoFromUrlContent(
    target: ImportTarget,
    accountName: String,
    accountColor: Color,
    state: ImportSheetState,
    actions: ImportSheetActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .animateContentSize(FernMotion.standard(FernMotion.Duration.Short)),
    ) {
        Text(text = stringResource(R.string.logo_url_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.logo_url_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        AddressField(state, actions)
        state.error?.let { ErrorText(it) }
        Spacer(Modifier.height(12.dp))
        when (state.phase) {
            ImportPhase.Input -> Button(
                modifier = Modifier.fillMaxWidth().testTag("logo_url_fetch"),
                enabled = state.address.isNotBlank(),
                onClick = actions.onFetch,
            ) { Text(stringResource(R.string.logo_url_fetch)) }

            ImportPhase.Loading -> Loading(actions.onCancel)
            ImportPhase.Results -> Results(target, accountName, accountColor, state, actions)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AddressField(state: ImportSheetState, actions: ImportSheetActions) {
    val editable = state.phase == ImportPhase.Input
    OutlinedTextField(
        modifier = Modifier.fillMaxWidth().testTag("logo_url_input"),
        value = state.address,
        onValueChange = actions.onAddressChange,
        enabled = editable,
        singleLine = true,
        isError = state.error != null,
        placeholder = { Text(stringResource(R.string.logo_url_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { actions.onFetch() }),
        trailingIcon = {
            if (editable) {
                TextButton(onClick = actions.onPaste, modifier = Modifier.testTag("logo_url_paste")) {
                    Text(stringResource(R.string.logo_url_paste))
                }
            }
        },
    )
}

@Composable
private fun ErrorText(error: ImportError) {
    Text(
        modifier = Modifier.padding(
            top = 8.dp
        ).semantics { liveRegion = LiveRegionMode.Polite }.testTag("logo_url_error"),
        text = stringResource(error.message()),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun Loading(onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        LinearProgressIndicator(Modifier.fillMaxWidth().testTag("logo_url_progress"))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.logo_url_loading), style = MaterialTheme.typography.bodyMedium)
        TextButton(modifier = Modifier.testTag("logo_url_cancel"), onClick = onCancel) {
            Text(stringResource(R.string.logo_url_cancel))
        }
    }
}

@Composable
private fun Results(
    target: ImportTarget,
    accountName: String,
    accountColor: Color,
    state: ImportSheetState,
    actions: ImportSheetActions,
) {
    Column {
        val selected = state.previews.firstOrNull { it.id == state.selectedId }
        if (state.previews.isNotEmpty()) {
            Text(stringResource(R.string.logo_url_choose), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            state.previews.chunked(Columns).forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    row.forEach { preview ->
                        PreviewCell(
                            modifier = Modifier.weight(1f),
                            preview = preview,
                            position = state.previews.indexOf(preview) + 1 to state.previews.size,
                            selected = preview.id == state.selectedId,
                            onClick = { actions.onSelect(preview.id) },
                        )
                    }
                    repeat(Columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        state.externalSites.forEach { site -> ExternalSite(site) { actions.onAllow(site) } }
        if (selected?.bitmap != null) {
            Spacer(Modifier.height(4.dp))
            Preview(target, accountName, accountColor, selected.bitmap)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = actions.onSearchAgain, modifier = Modifier.testTag("logo_url_again")) {
                Text(stringResource(R.string.logo_url_search_again))
            }
            Button(
                modifier = Modifier.weight(1f).testTag("logo_url_use"),
                enabled = selected != null,
                onClick = actions.onConfirm,
            ) { Text(stringResource(R.string.logo_url_use)) }
        }
    }
}

@Composable
private fun PreviewCell(
    preview: ImportPreview,
    position: Pair<Int, Int>,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val size = stringResource(R.string.logo_url_image_size, preview.width, preview.height)
    val description = stringResource(R.string.logo_url_image_description, position.first, position.second, size)
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag("logo_url_image_${preview.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(
                if (selected) 2.dp else 1.dp,
                if (selected) accent else MaterialTheme.colorScheme.outlineVariant
            ),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
                preview.bitmap?.let { Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Fit) }
                // Fully qualified: the plain overload, not the ColumnScope one of the enclosing cell.
                androidx.compose.animation.AnimatedVisibility(
                    modifier = Modifier.align(Alignment.BottomEnd),
                    visible = selected,
                    enter = scaleIn(FernMotion.Springs.bouncy()) +
                        fadeIn(FernMotion.standard(FernMotion.Duration.Short)),
                    exit = scaleOut(FernMotion.standard(FernMotion.Duration.Short)) +
                        fadeOut(FernMotion.standard(FernMotion.Duration.Short)),
                ) {
                    Icon(
                        modifier = Modifier.size(20.dp).background(accent, CircleShape).padding(2.dp),
                        painter = painterResource(R.drawable.ic_chrome_check),
                        contentDescription = null,
                        tint = accent.contentColor(),
                    )
                }
            }
        }
        Text(
            text = size,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ExternalSite(site: String, onAllow: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("logo_url_external"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.logo_url_external_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.logo_url_external_body, site), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onAllow) { Text(stringResource(R.string.logo_url_external_allow, site)) }
        }
    }
}

/** How the chosen image will look once saved: a round badge for a logo, a card strip for a background. */
@Composable
private fun Preview(target: ImportTarget, accountName: String, accountColor: Color, bitmap: ImageBitmap) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when (target) {
            ImportTarget.Logo -> Box(
                modifier = Modifier.size(56.dp).clip(CircleShape).background(accountColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                // The saved logo is the image padded to a square, never cropped: Fit shows the same thing.
                Image(bitmap, contentDescription = accountName.ifBlank { null }, contentScale = ContentScale.Fit)
            }

            ImportTarget.Background -> Image(
                modifier = Modifier.size(width = 96.dp, height = 56.dp).clip(MaterialTheme.shapes.medium),
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
            )
        }
        Text(stringResource(R.string.logo_url_preview), style = MaterialTheme.typography.bodyMedium)
    }
}

private fun ImportError.message(): Int = when (this) {
    ImportError.InvalidAddress -> R.string.logo_url_error_invalid
    ImportError.UnsafeAddress, ImportError.ExternalSite -> R.string.logo_url_error_unsafe
    ImportError.TooManyRedirects -> R.string.logo_url_error_redirects
    ImportError.TooLarge -> R.string.logo_url_error_too_large
    ImportError.NotSupported -> R.string.logo_url_error_not_supported
    ImportError.NoImages -> R.string.logo_url_error_none
    ImportError.Http -> R.string.logo_url_error_http
    ImportError.Secure -> R.string.logo_url_error_secure
    ImportError.Timeout -> R.string.logo_url_error_timeout
    ImportError.Network -> R.string.logo_url_error_network
}

private const val Columns = 4
private const val ThumbnailPx = 160
