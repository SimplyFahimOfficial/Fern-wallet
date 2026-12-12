package com.ivy.settings

import com.ivy.base.legacy.Theme

data class SettingsState(
    val currencyCode: String,
    val name: String,
    val currentTheme: Theme,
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
    val languageOptionVisible: Boolean,
    /** Planned-payment reminders: -1 off, 0 on the due day, N also N days before. */
    val plannedReminderDays: Int,
)
