package com.fernwallet.ui.logo

import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.smallText
import com.fernwallet.ui.sheet.FernSheet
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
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
import com.fernwallet.data.media.logoimport.LogoImportSession
import com.fernwallet.data.media.logoimport.LogoImporter
import com.fernwallet.design.system.appearance.contentColor
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.ui.R
import kotlinx.coroutines.launch

/** Where the sheet gets its importer; previews and tests provide one that needs no network. */
val LocalLogoImporterFactory = staticCompositionLocalOf<() -> LogoImporter> { LogoImportSession::create }

/** What the confirmed image becomes: a round logo, or a card background. */
enum class ImportTarget { Logo, Background }

/** Where the sheet is: asking for an address, searching, or showing what was found. */
enum class ImportPhase { Input, Loading, Results }

/** One image to choose from. [id] is the candidate's content identity; [bitmap] is null if it can't be drawn. */
@Stable
class ImportPreview(val id: String, val width: Int, val height: Int, val bitmap: ImageBitmap?)

@Stable
class ImportSheetState(
    val phase: ImportPhase = ImportPhase.Input,
    val address: String = "",
    val error: ImportError? = null,
    val previews: List<ImportPreview> = emptyList(),
    val selectedId: String? = null,
    val externalHosts: List<String> = emptyList(),
    val retryHosts: List<String> = emptyList(),
)

class ImportSheetActions(
    val onAddressChange: (String) -> Unit,
    val onPaste: () -> Unit,
    val onFetch: () -> Unit,
    val onCancel: () -> Unit,
    val onSelect: (String) -> Unit,
    val onAllow: (String) -> Unit, // a host name: allows it, or tries it again when it was allowed before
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
    val newImporter = LocalLogoImporterFactory.current
    val controller = remember { ImportController(scope, newImporter = newImporter) }
    DisposableEffect(controller) { onDispose(controller::close) }
    // One immutable snapshot: the discovery, its thumbnails and the selection change together.
    val results = controller.results
    FernSheet(
        modifier = modifier,
        onDismissRequest = onDismiss,
    ) {
        ImportLogoFromUrlContent(
            target = target,
            accountName = accountName,
            accountColor = accountColor,
            state = ImportSheetState(
                phase = controller.phase,
                address = controller.address,
                error = controller.error,
                previews = results?.previews.orEmpty(),
                selectedId = results?.selectedId,
                externalHosts = results?.discovery?.externalHosts.orEmpty(),
                retryHosts = results?.discovery?.retryHosts.orEmpty(),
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
                onCancel = controller::stopLoading,
                onSelect = controller::select,
                onAllow = controller::allow,
                onSearchAgain = controller::searchAgain,
                onConfirm = { controller.selectedBytes()?.let(onConfirm) },
            ),
        )
    }
}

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
        color = FernTheme.palette.smallText(ColorToken.Overdue),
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
        state.externalHosts.forEach { host -> ExternalHost(host) { actions.onAllow(host) } }
        state.retryHosts.forEach { host -> RetryHost(host) { actions.onAllow(host) } }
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
private fun RetryHost(host: String, onRetry: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("logo_url_retry"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.logo_url_retry_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.logo_url_retry_body, host), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.logo_url_retry_action)) }
        }
    }
}

@Composable
private fun ExternalHost(host: String, onAllow: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("logo_url_external"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.logo_url_external_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.logo_url_external_body, host), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onAllow) { Text(stringResource(R.string.logo_url_external_allow, host)) }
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
    ImportError.UnsafeAddress -> R.string.logo_url_error_unsafe
    ImportError.ExternalSite -> R.string.logo_url_error_external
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
