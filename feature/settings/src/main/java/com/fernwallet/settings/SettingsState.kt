package com.fernwallet.settings

import com.fernwallet.data.backup.BackupSummary
import com.fernwallet.data.backup.auto.AutoBackupState

@Suppress("DataClassDefaultValues") // the two optional parts are absent until read
data class SettingsState(
    val currencyCode: String,
    val name: String,
    val lockApp: Boolean,
    val lockTimeoutSeconds: Int,
    val hideInRecents: Boolean,
    val blockScreenshots: Boolean,
    val showNotifications: Boolean,
    val hideCurrentBalance: Boolean,
    val hideIncome: Boolean,
    val treatTransfersAsIncomeExpense: Boolean,
    val startDateOfMonth: String,
    val progressState: Boolean,
    /** Planned-payment reminders: -1 off, 0 on the due day, N also N days before. */
    val plannedReminderDays: Int,
    /** Scheduled backups, for the line under the entry; null until read. */
    val autoBackup: AutoBackupState? = null,
    /** A manual backup that was just written, until the user closes the confirmation. */
    val backupSaved: BackupSavedUi? = null,
)

/** What the confirmation after a manual backup needs. */
data class BackupSavedUi(
    val summary: BackupSummary,
    val previousFormat: Boolean,
)
