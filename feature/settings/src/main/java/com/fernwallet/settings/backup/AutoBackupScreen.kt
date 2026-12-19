package com.fernwallet.settings.backup

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.backup.BackupCrypto
import com.fernwallet.data.backup.auto.AutoBackupConfig
import com.fernwallet.data.backup.auto.AutoBackupError
import com.fernwallet.data.backup.auto.AutoBackupFailure
import com.fernwallet.data.backup.auto.AutoBackupInterval
import com.fernwallet.data.backup.auto.AutoBackupState
import com.fernwallet.data.backup.auto.AutoBackupStatus
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.components.FernToolbar

/**
 * Settings > Automatic backups (NEW-01): folder, schedule, number kept, password protection and the status of
 * the last run.
 */
@Composable
fun AutoBackupScreenImpl() {
    val viewModel: AutoBackupViewModel = screenScopedViewModel()
    val nav = navigation()
    val state = viewModel.state
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        viewModel.chooseFolder(it)
    }

    AutoBackupUi(
        state = state,
        running = viewModel.running,
        error = viewModel.error,
        onDismissError = viewModel::dismissError,
        onBack = { nav.onBackPressed() },
        actions = AutoBackupActions(
            onChooseFolder = { folderPicker.launch(null) },
            onEnabled = { enabled ->
                // With no folder yet, turning it on means choosing one.
                if (enabled && state?.config?.folderUri == null) {
                    folderPicker.launch(
                        null
                    )
                } else {
                    viewModel.setEnabled(enabled)
                }
            },
            onInterval = viewModel::setInterval,
            onKeep = viewModel::setKeep,
            onEnableEncryption = viewModel::enableEncryption,
            onDisableEncryption = viewModel::disableEncryption,
            onRunNow = viewModel::runNow,
        ),
    )
}

class AutoBackupActions(
    val onChooseFolder: () -> Unit,
    val onEnabled: (Boolean) -> Unit,
    val onInterval: (AutoBackupInterval) -> Unit,
    val onKeep: (Int) -> Unit,
    val onEnableEncryption: (CharArray) -> Unit,
    val onDisableEncryption: () -> Unit,
    val onRunNow: () -> Unit,
)

@Composable
fun AutoBackupUi(
    state: AutoBackupState?,
    running: Boolean,
    onBack: () -> Unit,
    actions: AutoBackupActions,
    modifier: Modifier = Modifier,
    error: AutoBackupError? = null,
    onDismissError: () -> Unit = {},
) {
    var askPassword by remember { mutableStateOf(false) }
    var confirmPlain by remember { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            .background(UI.colors.pure)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        FernToolbar(onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
        ) {
            Text(
                modifier = Modifier.semantics { heading() },
                text = stringResource(R.string.auto_backup),
                style = UI.typo.h2.style(fontWeight = FontWeight.Black),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.auto_backup_intro),
                style = UI.typo.b2.style(color = UI.colors.gray, fontWeight = FontWeight.Medium),
            )
            Spacer(Modifier.height(20.dp))

            if (state == null) return@Column
            val config = state.config
            val status = state.statusUi()

            StatusCard(
                status = status,
                state = state,
                running = running,
                onRunNow = actions.onRunNow,
                onChooseFolder = actions.onChooseFolder,
                onSetPassword = { askPassword = true },
            )

            Spacer(Modifier.height(16.dp))
            SwitchRow(
                title = stringResource(R.string.auto_backup_switch),
                description = null,
                checked = config.enabled && config.folderUri != null,
                onChange = actions.onEnabled,
                testTag = "auto_backup_switch",
            )

            SectionTitle(R.string.auto_backup_folder)
            Text(
                text = config.folderName ?: stringResource(R.string.auto_backup_folder_none),
                style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = actions.onChooseFolder, modifier = Modifier.testTag("auto_backup_choose_folder")) {
                val label = if (config.folderUri == null) {
                    R.string.auto_backup_choose_folder
                } else {
                    R.string.auto_backup_change_folder
                }
                Text(stringResource(label))
            }

            SectionTitle(R.string.auto_backup_schedule)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipChoice(
                    R.string.auto_backup_daily,
                    config.interval == AutoBackupInterval.DAILY,
                    "auto_backup_daily"
                ) {
                    actions.onInterval(AutoBackupInterval.DAILY)
                }
                ChipChoice(
                    R.string.auto_backup_weekly,
                    config.interval == AutoBackupInterval.WEEKLY,
                    "auto_backup_weekly"
                ) {
                    actions.onInterval(AutoBackupInterval.WEEKLY)
                }
            }
            Note(R.string.auto_backup_schedule_note)

            SectionTitle(R.string.auto_backup_keep)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoBackupConfig.KEEP_OPTIONS.forEach { keep ->
                    FilterChip(
                        selected = config.keep == keep,
                        onClick = { actions.onKeep(keep) },
                        label = { Text(keep.toString()) },
                        modifier = Modifier.testTag("auto_backup_keep_$keep"),
                    )
                }
            }
            Note(R.string.auto_backup_keep_note)

            SectionTitle(R.string.auto_backup_encryption)
            SwitchRow(
                title = stringResource(R.string.auto_backup_encryption),
                description = stringResource(
                    if (config.encrypted) R.string.auto_backup_encryption_on else R.string.auto_backup_encryption_off,
                ),
                checked = config.encrypted,
                // Both directions are a decision: a password to keep, or plain files from now on.
                onChange = { if (it) askPassword = true else confirmPlain = true },
                testTag = "auto_backup_encryption_switch",
            )
            if (!config.encrypted) Note(R.string.auto_backup_encryption_cloud_hint)

            Spacer(Modifier.height(20.dp))
            Note(R.string.auto_backup_restore_hint)
            Spacer(Modifier.height(48.dp))
        }
    }

    if (askPassword) {
        ConsentPasswordDialog(
            onConfirm = { password ->
                askPassword = false
                // A copy for the change to own: this dialog wipes its array as it leaves the screen, which is now.
                actions.onEnableEncryption(password.copyOf())
            },
            onDismiss = { askPassword = false },
        )
    }
    error?.let { ErrorDialog(it, onDismissError) }
    if (confirmPlain) {
        AlertDialog(
            onDismissRequest = { confirmPlain = false },
            title = { Text(stringResource(R.string.auto_backup_plain_title)) },
            text = { Text(stringResource(R.string.auto_backup_plain_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmPlain = false
                    actions.onDisableEncryption()
                }) { Text(stringResource(R.string.auto_backup_plain_confirm), color = UI.colors.red) }
            },
            dismissButton = {
                TextButton(onClick = { confirmPlain = false }) { Text(stringResource(R.string.auto_backup_cancel)) }
            },
        )
    }
}

/** The explicit consent to keep the password on this device, with the password to keep. */
@Composable
private fun ConsentPasswordDialog(onConfirm: (CharArray) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf<CharArray?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.auto_backup_consent_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.auto_backup_consent_body),
                    style = UI.typo.b2.style(color = UI.colors.gray),
                )
                Spacer(Modifier.height(12.dp))
                NewPasswordFields(onPassword = { next ->
                    password?.fill('\u0000')
                    password = next
                })
            }
        },
        confirmButton = {
            TextButton(enabled = password != null, onClick = { password?.let(onConfirm) }) {
                Text(stringResource(R.string.auto_backup_consent_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.auto_backup_cancel)) } },
    )
}

@Composable
private fun StatusCard(
    status: BackupStatusUi,
    state: AutoBackupState,
    running: Boolean,
    onRunNow: () -> Unit,
    onChooseFolder: () -> Unit,
    onSetPassword: () -> Unit,
) {
    val warn = status.needsAttention
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(UI.colors.medium)
            .padding(16.dp)
            // A result that appears after a run is announced.
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("auto_backup_status")
    ) {
        Text(
            text = stringResource(R.string.auto_backup_status_title),
            style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = when (status) {
                BackupStatusUi.Off -> stringResource(R.string.auto_backup_status_off)
                BackupStatusUi.NeverRun -> stringResource(R.string.auto_backup_status_never)
                is BackupStatusUi.Ok ->
                    stringResource(R.string.auto_backup_status_last, relativeTime(status.lastAt, state.nowMillis))
                BackupStatusUi.FolderLost, BackupStatusUi.PasswordLost ->
                    stringResource(R.string.auto_backup_summary_attention)
                is BackupStatusUi.Failed -> stringResource(R.string.auto_backup_failure_title)
            },
            style = UI.typo.b1.style(
                color = if (warn) UI.colors.red else UI.colors.pureInverse,
                fontWeight = FontWeight.Bold
            ),
        )
        explanation(status)?.let {
            Spacer(Modifier.height(4.dp))
            Text(text = stringResource(it), style = UI.typo.b2.style(color = UI.colors.pureInverse))
        }
        if (state.status.lastOmittedImages > 0 && status is BackupStatusUi.Ok) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.auto_backup_status_omitted, state.status.lastOmittedImages),
                style = UI.typo.c.style(color = UI.colors.red),
            )
        }
        val showsFile = status is BackupStatusUi.Ok || status is BackupStatusUi.Failed
        state.status.lastFileName?.takeIf { showsFile }?.let { name ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.auto_backup_status_file,
                    name,
                    android.text.format.Formatter.formatShortFileSize(
                        LocalContext.current,
                        state.status.lastFileBytes ?: 0L
                    ),
                ),
                style = UI.typo.c.style(color = UI.colors.gray),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (status) {
                BackupStatusUi.FolderLost -> Button(onClick = onChooseFolder) {
                    Text(stringResource(R.string.auto_backup_choose_folder))
                }
                BackupStatusUi.PasswordLost -> Button(onClick = onSetPassword) {
                    Text(stringResource(R.string.auto_backup_set_password_again))
                }
                BackupStatusUi.Off -> Unit
                else -> Button(
                    enabled = !running,
                    onClick = onRunNow,
                    modifier = Modifier.testTag("auto_backup_run_now"),
                ) { Text(stringResource(if (running) R.string.auto_backup_running else R.string.auto_backup_run_now)) }
            }
        }
    }
}

@StringRes
private fun explanation(status: BackupStatusUi): Int? = when (status) {
    is BackupStatusUi.Ok -> if (status.stale) R.string.auto_backup_status_stale else null
    BackupStatusUi.FolderLost -> R.string.auto_backup_folder_lost
    BackupStatusUi.PasswordLost -> R.string.auto_backup_failure_credentials
    is BackupStatusUi.Failed -> status.failure.messageRes()
    else -> null
}

@StringRes
internal fun AutoBackupFailure.messageRes(): Int = when (this) {
    AutoBackupFailure.PERMISSION_REVOKED -> R.string.auto_backup_failure_permission_revoked
    AutoBackupFailure.STORAGE_FULL -> R.string.auto_backup_failure_storage_full
    AutoBackupFailure.WRITE_FAILED -> R.string.auto_backup_failure_write_failed
    AutoBackupFailure.VERIFICATION_FAILED -> R.string.auto_backup_failure_verification_failed
    AutoBackupFailure.CREDENTIALS_UNAVAILABLE -> R.string.auto_backup_failure_credentials
    AutoBackupFailure.OUT_OF_MEMORY -> R.string.auto_backup_failure_out_of_memory
    AutoBackupFailure.TOO_LARGE -> R.string.auto_backup_failure_too_large
    AutoBackupFailure.WALLET_BUSY -> R.string.auto_backup_failure_wallet_busy
    AutoBackupFailure.UNKNOWN -> R.string.auto_backup_failure_unknown
}

internal fun relativeTime(then: Long, now: Long): String =
    DateUtils.getRelativeTimeSpanString(then, now, DateUtils.MINUTE_IN_MILLIS).toString()

@Composable
private fun SectionTitle(@StringRes title: Int) {
    Column {
        Spacer(Modifier.height(24.dp))
        Text(
            modifier = Modifier.semantics { heading() },
            text = stringResource(title),
            style = UI.typo.b2.style(color = UI.colors.gray, fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Note(@StringRes text: Int) {
    Column {
        Spacer(Modifier.height(8.dp))
        Text(text = stringResource(text), style = UI.typo.c.style(color = UI.colors.gray))
    }
}

@Composable
private fun ChipChoice(@StringRes label: Int, selected: Boolean, testTag: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        modifier = Modifier.testTag(testTag),
    )
}

/** Which state the screenshot test draws. */
enum class AutoBackupPreview { Off, Healthy, FailedEncrypted }

/** For screenshot testing */
@Composable
fun AutoBackupScreenUiTest(isDark: Boolean, preview: AutoBackupPreview) {
    @Suppress("MagicNumber") // a fixed time, so the screenshot never changes
    val now = 1_800_000_000_000L
    val folder = AutoBackupConfig(enabled = true, folderUri = "content://tree/backups", folderName = "FernBackups")
    val state = when (preview) {
        AutoBackupPreview.Off -> AutoBackupState(AutoBackupConfig(), AutoBackupStatus(), true, true, now)
        AutoBackupPreview.Healthy -> AutoBackupState(
            folder,
            AutoBackupStatus(
                lastSuccessAt = now - 3 * 3_600_000L,
                lastFileName = "FernWalletAuto_20261214-103000.zip",
                lastFileBytes = 184_320L
            ),
            true,
            true,
            now,
        )
        AutoBackupPreview.FailedEncrypted -> AutoBackupState(
            folder.copy(encrypted = true, keep = 10),
            AutoBackupStatus(
                lastSuccessAt = now - 2 * 24 * 3_600_000L,
                lastAttemptAt = now - 3_600_000L,
                lastFailure = AutoBackupFailure.STORAGE_FULL,
            ),
            true,
            true,
            now,
        )
    }
    FernWalletPreview(if (isDark) Theme.DARK else Theme.LIGHT) {
        AutoBackupUi(
            state = state,
            running = false,
            onBack = {},
            actions = AutoBackupActions({}, {}, {}, {}, {}, {}, {})
        )
    }
}

/** A change that wasn't made, and why, so a closed dialog or picker never leaves the user guessing. */
@Composable
private fun ErrorDialog(error: AutoBackupError, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Text(
                modifier = Modifier.testTag("auto_backup_error"),
                text = when (error) {
                    AutoBackupError.FOLDER_ACCESS -> stringResource(R.string.auto_backup_error_folder_access)
                    AutoBackupError.PASSWORD_TOO_SHORT ->
                        stringResource(R.string.auto_backup_error_password_short, BackupCrypto.MIN_PASSWORD_LENGTH)
                    AutoBackupError.PASSWORD_TOO_LONG ->
                        stringResource(R.string.auto_backup_error_password_long, BackupCrypto.MAX_PASSWORD_LENGTH)
                    AutoBackupError.PASSWORD_NOT_SAVED -> stringResource(R.string.auto_backup_error_password_not_saved)
                    AutoBackupError.BACKUP_RUNNING -> stringResource(R.string.auto_backup_error_backup_running)
                    AutoBackupError.NOT_CHANGED -> stringResource(R.string.auto_backup_error_not_changed)
                },
                style = UI.typo.b2.style(color = UI.colors.pureInverse),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss
            ) { Text(stringResource(R.string.auto_backup_error_dismiss)) }
        },
    )
}
