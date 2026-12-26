package com.fernwallet.settings

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.MinTextContrast
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.readableOn
import com.fernwallet.design.system.appearance.smallText
import com.fernwallet.legacy.rootScreen
import com.fernwallet.navigation.AutoBackupScreen
import com.fernwallet.navigation.ImportScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.settings.backup.BackupExportDialog
import com.fernwallet.settings.backup.BackupRequest
import com.fernwallet.settings.backup.BackupSavedDialog
import com.fernwallet.settings.backup.BackupStatusUi
import com.fernwallet.settings.backup.relativeTime
import com.fernwallet.settings.backup.statusUi
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.White
import com.fernwallet.wallet.ui.theme.modal.DeleteModal
import com.fernwallet.wallet.ui.theme.modal.ProgressModal
import com.fernwallet.design.l0_system.UI

/**
 * Settings > Backup & data: saving a backup by hand, automatic backups, import and CSV export, and, apart at the
 * bottom, deleting everything.
 */
@Composable
fun BoxWithConstraintsScope.BackupDataScreenImpl() {
    val viewModel: SettingsViewModel = screenScopedViewModel()
    val rootScreen = rootScreen()
    BackupDataUi(
        uiState = viewModel.uiState(),
        onExportCsv = { viewModel.onEvent(SettingsEvent.ExportToCsv(rootScreen)) },
        onBackup = { viewModel.onEvent(SettingsEvent.BackupData(rootScreen, it)) },
        onShareBackup = { viewModel.onEvent(SettingsEvent.ShareBackup(rootScreen)) },
        onDismissBackupSaved = { viewModel.onEvent(SettingsEvent.DismissBackupSaved) },
        onDeleteAllUserData = { viewModel.onEvent(SettingsEvent.DeleteAllUserData) },
    )
}

@Composable
internal fun BoxWithConstraintsScope.BackupDataUi(
    uiState: SettingsState,
    onExportCsv: () -> Unit = {},
    onBackup: (BackupRequest) -> Unit = {},
    onShareBackup: () -> Unit = {},
    onDismissBackupSaved: () -> Unit = {},
    onDeleteAllUserData: () -> Unit = {},
) {
    val nav = navigation()
    var backupDialogVisible by remember { mutableStateOf(false) }
    var deleteAllDataModalVisible by remember { mutableStateOf(false) }
    var deleteAllDataModalFinalVisible by remember { mutableStateOf(false) }

    // The line under "Automatic backups": off, waiting for the first backup, how long ago, or that it needs a look.
    val autoBackupStatus = uiState.autoBackup?.statusUi()
    val autoBackupSummary = when {
        autoBackupStatus == null -> null
        autoBackupStatus is BackupStatusUi.Off -> stringResource(R.string.auto_backup_summary_off)
        autoBackupStatus.needsAttention -> stringResource(R.string.auto_backup_summary_attention)
        autoBackupStatus is BackupStatusUi.Ok -> stringResource(
            R.string.auto_backup_summary_last,
            relativeTime(autoBackupStatus.lastAt, checkNotNull(uiState.autoBackup).nowMillis),
        )
        else -> stringResource(R.string.auto_backup_summary_never)
    }
    val needsAttention = autoBackupStatus?.needsAttention == true

    SettingsPage(
        title = stringResource(R.string.settings_backup_title),
        intro = stringResource(R.string.settings_backup_description),
    ) {
        SettingsGroup(title = stringResource(R.string.settings_backup_group)) {
            SettingsRow(
                icon = R.drawable.ic_chrome_security_shield,
                iconPadding = 8.dp,
                title = stringResource(R.string.backup_data),
                description = stringResource(R.string.backup_data_description),
                onClick = { backupDialogVisible = true },
            )
            SettingsNavRow(
                icon = R.drawable.ic_vue_files_folder,
                iconPadding = 6.dp,
                title = stringResource(R.string.auto_backup),
                description = autoBackupSummary,
                descriptionColor = if (needsAttention) UI.colors.red else Gray,
                onClick = { nav.navigateTo(AutoBackupScreen) },
            )
        }

        SettingsGroup(title = stringResource(R.string.import_export)) {
            SettingsNavRow(
                icon = R.drawable.ic_export_csv,
                title = stringResource(R.string.import_data),
                onClick = { nav.navigateTo(ImportScreen(launchedFromOnboarding = false)) },
            )
            SettingsRow(
                icon = R.drawable.ic_chrome_pc_printer,
                iconPadding = 6.dp,
                title = stringResource(R.string.export_to_csv),
                description = stringResource(R.string.do_not_use_for_backup_purposes),
                onClick = onExportCsv,
            )
        }

        SettingsGroup(
            title = stringResource(R.string.danger_zone),
            titleColor = FernTheme.palette.smallText(ColorToken.Overdue),
            topSpacing = 48.dp,
        ) {
            SettingsRow(
                icon = R.drawable.ic_delete,
                title = stringResource(R.string.delete_all_user_data),
                background = FernTheme.palette[ColorToken.Overdue].readableOn(White, MinTextContrast),
                contentColor = White,
                onClick = { deleteAllDataModalVisible = true },
            )
        }
    }

    DeleteModal(
        title = stringResource(R.string.delete_all_user_data_question),
        description = stringResource(
            R.string.delete_all_user_data_warning,
            stringResource(R.string.your_account)
        ),
        visible = deleteAllDataModalVisible,
        dismiss = { deleteAllDataModalVisible = false },
        onDelete = {
            deleteAllDataModalVisible = false
            deleteAllDataModalFinalVisible = true
        }
    )

    DeleteModal(
        title = stringResource(
            R.string.confirm_all_userd_data_deletion,
            stringResource(R.string.all_of_your_data)
        ),
        description = stringResource(R.string.final_deletion_warning),
        visible = deleteAllDataModalFinalVisible,
        dismiss = { deleteAllDataModalFinalVisible = false },
        slideToConfirm = true,
        onDelete = onDeleteAllUserData
    )

    ProgressModal(
        title = stringResource(R.string.exporting_data),
        description = stringResource(R.string.exporting_data_description),
        visible = uiState.progressState
    )

    if (backupDialogVisible) {
        BackupExportDialog(
            onDismiss = { backupDialogVisible = false },
            onChoose = { request ->
                backupDialogVisible = false
                onBackup(request)
            },
        )
    }

    uiState.backupSaved?.let { saved ->
        BackupSavedDialog(
            summary = saved.summary,
            previousFormat = saved.previousFormat,
            onShare = onShareBackup,
            onDismiss = onDismissBackupSaved,
        )
    }
}
