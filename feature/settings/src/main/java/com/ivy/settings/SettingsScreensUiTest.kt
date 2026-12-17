package com.ivy.settings

import androidx.compose.runtime.Composable
import com.ivy.base.legacy.Theme
import com.ivy.base.security.LockPolicy
import com.ivy.data.backup.auto.AutoBackupConfig
import com.ivy.data.backup.auto.AutoBackupFailure
import com.ivy.data.backup.auto.AutoBackupState
import com.ivy.data.backup.auto.AutoBackupStatus
import com.ivy.legacy.IvyWalletPreview

/** Which Settings sub-screen, in which state, a screenshot test draws. */
enum class SettingsPreview { Security, SecurityLocked, Financial, Backup, BackupFailing }

private const val Now = 1_800_000_000_000L // a fixed time, so the screenshot never changes

private fun sampleState(
    lockApp: Boolean = false,
    autoBackup: AutoBackupState? = null,
): SettingsState = SettingsState(
    currencyCode = "USD",
    name = "Sam",
    lockApp = lockApp,
    lockTimeoutSeconds = LockPolicy.DefaultTimeoutSeconds,
    hideInRecents = lockApp,
    blockScreenshots = false,
    showNotifications = true,
    hideCurrentBalance = true,
    hideIncome = false,
    treatTransfersAsIncomeExpense = false,
    startDateOfMonth = "1",
    progressState = false,
    plannedReminderDays = 0,
    autoBackup = autoBackup,
)

/** For screenshot testing */
@Composable
fun SettingsScreensUiTest(isDark: Boolean, preview: SettingsPreview) {
    IvyWalletPreview(theme = if (isDark) Theme.DARK else Theme.LIGHT) {
        when (preview) {
            SettingsPreview.Security ->
                SecurityPrivacyUi(sampleState(), onEvent = {}, authenticate = { it() })

            SettingsPreview.SecurityLocked ->
                SecurityPrivacyUi(sampleState(lockApp = true), onEvent = {}, authenticate = { it() })

            SettingsPreview.Financial -> FinancialPreferencesUi(sampleState(), onEvent = {})
            SettingsPreview.Backup -> BackupDataUi(
                sampleState(
                    autoBackup = AutoBackupState(
                        AutoBackupConfig(enabled = true, folderUri = "content://tree/b", folderName = "FernBackups"),
                        AutoBackupStatus(lastSuccessAt = Now - 3 * 3_600_000L),
                        true,
                        true,
                        Now,
                    )
                )
            )

            SettingsPreview.BackupFailing -> BackupDataUi(
                sampleState(
                    autoBackup = AutoBackupState(
                        AutoBackupConfig(enabled = true, folderUri = "content://tree/b", folderName = "FernBackups"),
                        AutoBackupStatus(lastFailure = AutoBackupFailure.STORAGE_FULL),
                        true,
                        true,
                        Now,
                    )
                )
            )
        }
    }
}
