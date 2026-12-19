package com.fernwallet.settings

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.fernwallet.base.security.LockPolicy
import com.fernwallet.legacy.rootScreen
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R

/** Settings > Security & privacy: app lock, what the system may show of the app, and hidden amounts. */
@Composable
fun SecurityPrivacyScreenImpl() {
    val viewModel: SettingsViewModel = screenScopedViewModel()
    val rootScreen = rootScreen()
    SecurityPrivacyUi(
        uiState = viewModel.uiState(),
        onEvent = viewModel::onEvent,
        authenticate = rootScreen::authenticate,
    )
}

/** [authenticate] runs its action once the user has proved who they are with the device credential. */
@Composable
internal fun SecurityPrivacyUi(
    uiState: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
    authenticate: (onAuthenticated: () -> Unit) -> Unit,
) {
    SettingsPage(
        title = stringResource(R.string.settings_security_title),
        intro = stringResource(R.string.settings_security_description),
    ) {
        SettingsGroup(title = stringResource(R.string.settings_security_app)) {
            SettingsSwitchRow(
                icon = R.drawable.ic_custom_fingerprint_m,
                title = stringResource(R.string.lock_app),
                checked = uiState.lockApp,
                // Turning the lock on or off needs the device credential (SEC-01); without one, nothing changes.
                onChange = { lock -> authenticate { onEvent(SettingsEvent.SetLockApp(lock)) } },
            )
            if (uiState.lockApp) {
                SettingsRow(
                    icon = R.drawable.ic_custom_fingerprint_m,
                    title = stringResource(R.string.lock_after),
                    description = stringResource(lockTimeoutLabel(uiState.lockTimeoutSeconds)),
                    onClick = {
                        val options = LockPolicy.TimeoutOptions
                        onEvent(
                            SettingsEvent.SetLockTimeout(
                                options[(options.indexOf(uiState.lockTimeoutSeconds) + 1) % options.size]
                            )
                        )
                    },
                )
            }
        }
        SettingsGroup(title = stringResource(R.string.settings_security_screen)) {
            SettingsSwitchRow(
                icon = R.drawable.ic_hide_m,
                title = stringResource(R.string.hide_in_recents),
                description = stringResource(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        R.string.hide_in_recents_description
                    } else {
                        R.string.hide_in_recents_description_legacy
                    }
                ),
                checked = uiState.hideInRecents,
                onChange = { onEvent(SettingsEvent.SetHideInRecents(it)) },
            )
            SettingsSwitchRow(
                icon = R.drawable.ic_hide_m,
                title = stringResource(R.string.block_screenshots),
                description = stringResource(R.string.block_screenshots_description),
                checked = uiState.blockScreenshots,
                onChange = { onEvent(SettingsEvent.SetBlockScreenshots(it)) },
            )
        }
        SettingsGroup(title = stringResource(R.string.settings_security_financial)) {
            SettingsSwitchRow(
                icon = R.drawable.ic_hide_m,
                title = stringResource(R.string.hide_balance),
                description = stringResource(R.string.hide_balance_description),
                checked = uiState.hideCurrentBalance,
                onChange = { onEvent(SettingsEvent.SetHideCurrentBalance(it)) },
            )
            SettingsSwitchRow(
                icon = R.drawable.ic_hide_m,
                title = stringResource(R.string.hide_income),
                description = stringResource(R.string.hide_income_description),
                checked = uiState.hideIncome,
                onChange = { onEvent(SettingsEvent.SetHideIncome(it)) },
            )
        }
    }
}

private fun lockTimeoutLabel(seconds: Int): Int = when (seconds) {
    0 -> R.string.lock_after_immediately
    LockPolicy.DefaultTimeoutSeconds -> R.string.lock_after_1_minute
    else -> R.string.lock_after_5_minutes
}
