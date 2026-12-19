package com.fernwallet.settings

import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.l1_buildingBlocks.IconScale
import com.fernwallet.design.l1_buildingBlocks.FernIconScaled
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.ui.component.OrphanTransfersRecovery
import com.fernwallet.navigation.AppearanceScreen
import com.fernwallet.navigation.BackupDataScreen
import com.fernwallet.navigation.FeaturesScreen
import com.fernwallet.navigation.FinancialPreferencesScreen
import com.fernwallet.navigation.HelpAboutScreen
import com.fernwallet.navigation.SecurityPrivacyScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.settings.backup.statusUi
import com.fernwallet.ui.R
import com.fernwallet.ui.notifications.NotificationsOffNotice
import com.fernwallet.ui.notifications.rememberNotificationPermissionRequest
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.modal.NameModal
import com.fernwallet.wallet.ui.theme.components.FernToolbar

/**
 * Settings: the profile and the notifications switches, and one row for each of the other topics, which open
 * their own screen. Everything that was on this screen is on one of those (see the screens named below).
 */
@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.SettingsScreen() {
    val viewModel: SettingsViewModel = screenScopedViewModel()
    val uiState = viewModel.uiState()
    val requestNotifications = rememberNotificationPermissionRequest()

    UI(
        nameLocalAccount = uiState.name,
        showNotifications = uiState.showNotifications,
        plannedReminderDays = uiState.plannedReminderDays,
        // The failure of scheduled backups is shown on the Backup & data row, so it is seen without opening it.
        backupNeedsAttention = uiState.autoBackup?.statusUi()?.needsAttention == true,
        onSetName = { viewModel.onEvent(SettingsEvent.SetName(it)) },
        onSetShowNotifications = {
            viewModel.onEvent(SettingsEvent.SetShowNotifications(it))
            if (it) requestNotifications()
        },
        onSetPlannedReminderDays = { viewModel.onEvent(SettingsEvent.SetPlannedReminderDays(it)) },
        attentionNotice = { OrphanTransfersRecovery(autoOpen = false, showNotice = true) },
        notificationsNotice = { NotificationsOffNotice() },
    )
}

@ExperimentalFoundationApi
@Composable
private fun BoxWithConstraintsScope.UI(
    nameLocalAccount: String?,
    onSetName: (String) -> Unit = {},
    showNotifications: Boolean = true,
    plannedReminderDays: Int = 0,
    backupNeedsAttention: Boolean = false,
    languageSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
    onSetShowNotifications: (Boolean) -> Unit = {},
    onSetPlannedReminderDays: (Int) -> Unit = {},
    attentionNotice: @Composable () -> Unit = {},
    notificationsNotice: @Composable () -> Unit = {},
) {
    var nameModalVisible by remember { mutableStateOf(false) }
    val nav = navigation()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_lazy_column")
    ) {
        stickyHeader {
            FernToolbar(onBack = { nav.onBackPressed() })
            // onboarding toolbar include paddingBottom 16.dp
        }

        item {
            Spacer(Modifier.height(8.dp))

            Text(
                modifier = Modifier
                    .padding(start = 32.dp)
                    .semantics { heading() },
                text = stringResource(R.string.settings),
                style = UI.typo.h2.style(
                    fontWeight = FontWeight.Black
                )
            )

            Spacer(Modifier.height(24.dp))

            ProfileHeader(name = nameLocalAccount) { nameModalVisible = true }
        }

        item {
            attentionNotice()
        }

        item {
            SettingsGroup(title = stringResource(R.string.settings_group_preferences)) {
                SettingsNavRow(
                    icon = R.drawable.ic_chrome_design_color_swatch,
                    iconPadding = 6.dp,
                    title = stringResource(R.string.settings_appearance_title),
                    description = stringResource(
                        // The phone only has a language setting per app from Android 13 (see Appearance).
                        if (languageSupported) {
                            R.string.settings_appearance_description_language
                        } else {
                            R.string.settings_appearance_description
                        }
                    ),
                    onClick = { nav.navigateTo(AppearanceScreen) },
                )
                SettingsNavRow(
                    icon = R.drawable.ic_currency,
                    title = stringResource(R.string.settings_financial_title),
                    description = stringResource(R.string.settings_financial_description),
                    onClick = { nav.navigateTo(FinancialPreferencesScreen) },
                )
                SettingsNavRow(
                    icon = R.drawable.ic_vue_security_shield_security,
                    iconPadding = 6.dp,
                    title = stringResource(R.string.settings_security_title),
                    description = stringResource(R.string.settings_security_description),
                    onClick = { nav.navigateTo(SecurityPrivacyScreen) },
                )
            }
        }

        item {
            SettingsGroup(title = stringResource(R.string.settings_group_notifications)) {
                SettingsSwitchRow(
                    icon = R.drawable.ic_notification_m,
                    title = stringResource(R.string.show_notifications),
                    checked = showNotifications,
                    onChange = onSetShowNotifications,
                )
                if (showNotifications) {
                    SettingsRow(
                        icon = R.drawable.ic_notification_m,
                        title = stringResource(R.string.pp_reminders),
                        description = stringResource(plannedReminderLabel(plannedReminderDays)),
                        onClick = {
                            val options = PlannedReminderLabels.map { it.first }
                            onSetPlannedReminderDays(options[(options.indexOf(plannedReminderDays) + 1) % options.size])
                        },
                    )
                }
            }
            // Only while notifications are on and the phone blocks them; it fixes that on tap.
            if (showNotifications) notificationsNotice()
        }

        item {
            SettingsGroup(title = stringResource(R.string.settings_group_data)) {
                SettingsNavRow(
                    icon = R.drawable.ic_chrome_security_shield,
                    iconPadding = 8.dp,
                    title = stringResource(R.string.settings_backup_title),
                    description = stringResource(
                        if (backupNeedsAttention) {
                            R.string.settings_backup_attention
                        } else {
                            R.string.settings_backup_description
                        }
                    ),
                    descriptionColor = if (backupNeedsAttention) UI.colors.red else Gray,
                    onClick = { nav.navigateTo(BackupDataScreen) },
                )
                SettingsNavRow(
                    icon = R.drawable.ic_custom_programming_m,
                    title = stringResource(R.string.advanced_features),
                    description = stringResource(R.string.settings_features_description),
                    onClick = { nav.navigateTo(FeaturesScreen) },
                )
            }
        }

        item {
            SettingsGroup(title = stringResource(R.string.about_fern_wallet)) {
                SettingsNavRow(
                    icon = R.drawable.ic_chrome_messages_msg,
                    iconPadding = 6.dp,
                    title = stringResource(R.string.settings_help_title),
                    description = stringResource(R.string.settings_help_description),
                    onClick = { nav.navigateTo(HelpAboutScreen) },
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(120.dp)) // last item spacer
        }
    }

    NameModal(
        visible = nameModalVisible,
        name = nameLocalAccount ?: "",
        dismiss = { nameModalVisible = false }
    ) {
        onSetName(it)
    }
}

/** The local profile: its name, and a tap anywhere on it edits the name. */
@Composable
private fun ProfileHeader(
    name: String?,
    onClick: () -> Unit
) {
    val editLabel = stringResource(R.string.settings_edit_name)
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(UI.shapes.r4)
            .background(UI.colors.medium, UI.shapes.r4)
            .clickable(role = Role.Button, onClickLabel = editLabel, onClick = onClick)
            .testTag("settings_profile_card")
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FernIconScaled(
            icon = R.drawable.ic_local_account,
            iconScale = IconScale.M
        )

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.account_uppercase),
                style = UI.typo.c.style(
                    fontWeight = FontWeight.Black,
                    color = UI.colors.gray
                )
            )
            Text(
                modifier = Modifier.testTag("local_account_name"),
                text = if (!name.isNullOrBlank()) name else stringResource(R.string.anonymous),
                style = UI.typo.b2.style(
                    fontWeight = FontWeight.Bold
                )
            )
        }

        Spacer(Modifier.width(12.dp))

        Icon(
            painter = painterResource(R.drawable.ic_edit),
            contentDescription = null,
            tint = UI.colors.gray,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** In the order of [SharedPrefs.PLANNED_REMINDER_DAY_OPTIONS]: off, the due day, then also 1, 3 or 7 days before. */
private val PlannedReminderLabels = SharedPrefs.PLANNED_REMINDER_DAY_OPTIONS.zip(
    listOf(
        R.string.pp_reminders_off,
        R.string.pp_reminders_due_day,
        R.string.pp_reminders_1_day,
        R.string.pp_reminders_3_days,
        R.string.pp_reminders_7_days,
    )
)

private fun plannedReminderLabel(days: Int): Int =
    PlannedReminderLabels.firstOrNull { it.first == days }?.second ?: R.string.pp_reminders_due_day

@Composable
internal fun SettingsSectionDivider(
    text: String,
    color: Color = Gray,
    topSpacing: Dp = 32.dp,
) {
    Column {
        Spacer(Modifier.height(topSpacing))

        Text(
            modifier = Modifier
                .padding(start = 32.dp)
                .semantics { heading() },
            text = text,
            style = UI.typo.b2.style(
                color = color,
                fontWeight = FontWeight.Bold
            )
        )
    }
}

@ExperimentalFoundationApi
@Preview
@Composable
private fun Preview(theme: Theme = Theme.LIGHT, languageSupported: Boolean = true) {
    FernWalletPreview(theme) {
        UI(nameLocalAccount = null, languageSupported = languageSupported)
    }
}

/** For screenshot testing */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsUiTest(isDark: Boolean, languageSupported: Boolean = true) {
    val theme = when (isDark) {
        true -> Theme.DARK
        false -> Theme.LIGHT
    }
    Preview(theme, languageSupported)
}
