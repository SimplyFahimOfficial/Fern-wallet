package com.fernwallet.settings.appearance

import com.fernwallet.ui.glass.LensSwitch
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.fernwallet.domain.appicon.AppIcon
import com.fernwallet.legacy.rootScreen
import com.fernwallet.settings.AppIconPicker
import timber.log.Timber
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.fernwallet.design.system.appearance.ignoredOverrides
import com.fernwallet.design.system.motion.FernHaptics
import com.fernwallet.legacy.ui.component.account.LocalAccountColorsInTransactions
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.get
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.system.appearance.AppearanceSettings
import com.fernwallet.design.system.appearance.ColorGroup
import com.fernwallet.design.system.appearance.FernPalette
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.colors
import com.fernwallet.design.system.appearance.overrides
import com.fernwallet.design.system.appearance.resetGroup
import com.fernwallet.design.system.appearance.withColor
import com.fernwallet.design.system.appearance.withPreset
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.ui.component.account.LocalCompactTransactionRows
import com.fernwallet.navigation.CategoriesScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.components.FernToolbar

@Immutable
internal class AppearanceActions(
    val onBack: () -> Unit,
    val onTheme: (Theme) -> Unit,
    val onUpdate: ((AppearanceSettings) -> AppearanceSettings) -> Unit,
    val onOpenCategories: () -> Unit,
    val onAccountColors: (Boolean) -> Unit = {},
    val onCompactRows: (Boolean) -> Unit = {},
    val onSupportCard: (Boolean) -> Unit = {},
    val onAppIcon: (AppIcon) -> Unit = {},
    val onLanguage: () -> Unit = {},
)

/** Settings > Appearance: theme mode, presets and every customisable colour, grouped. */
@Composable
fun AppearanceScreenImpl() {
    val viewModel: AppearanceViewModel = screenScopedViewModel()
    val nav = navigation()
    val rootScreen = rootScreen()
    val context = LocalContext.current
    var appIcon by remember { mutableStateOf(rootScreen.currentAppIcon) }
    AppearanceUi(
        appearance = viewModel.appearance,
        theme = viewModel.theme,
        palette = FernTheme.palette,
        saving = viewModel.saving,
        supportCard = viewModel.showSupportCard,
        appIcon = appIcon,
        // Picking the language is the phone's own screen, and only Android 13 has one per app.
        languageSummary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocalConfiguration.current.locales[0].displayName
        } else {
            null
        },
        actions = remember(viewModel, nav, rootScreen, context) {
            AppearanceActions(
                onBack = { nav.onBackPressed() },
                onTheme = viewModel::setTheme,
                onUpdate = viewModel::update,
                onOpenCategories = { nav.navigateTo(CategoriesScreen) },
                onAccountColors = viewModel::setAccountColorsInTransactions,
                onCompactRows = viewModel::setCompactTransactionRows,
                onSupportCard = viewModel::setSupportCardEnabled,
                onAppIcon = { icon ->
                    rootScreen.setAppIcon(icon)
                    appIcon = icon
                },
                onLanguage = { openAppLanguageSettings(context) },
            )
        },
    )
}

@Composable
private fun AppearanceUi(
    appearance: AppearanceSettings,
    theme: Theme,
    palette: FernPalette,
    actions: AppearanceActions,
    saving: Boolean? = null,
    supportCard: Boolean = true,
    appIcon: AppIcon = AppIcon.Default,
    languageSummary: String? = null,
) {
    // The colours being edited are those of the theme on screen now.
    val dark = !palette.isLight
    val overrides = appearance.overrides(dark)
    val ignored = remember(palette, overrides) { palette.ignoredOverrides(overrides) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmResetAll by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(UI.colors.pure)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        FernToolbar(onBack = actions.onBack)
        // Pinned: every control below scrolls under it, so a change is always seen in context.
        val accountColors = LocalAccountColorsInTransactions.current
        AppearancePreview(palette, accountColors = accountColors)
        LocalAppearanceSaveStatusIndicator(saving)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        AppearanceHeader()

        SectionTitle(R.string.appearance_theme)
        ThemeModeRow(theme, actions.onTheme)

        SectionTitle(R.string.appearance_presets)
        PresetRow(appearance, dark) { preset -> actions.onUpdate { it.withPreset(preset) } }

        EditingThemeHint(dark)

        SectionTitle(R.string.appearance_transactions)
        AppearanceSwitch(
            title = R.string.appearance_account_colors,
            description = R.string.appearance_account_colors_description,
            checked = accountColors,
            testTag = "appearance_account_colors",
            onChange = actions.onAccountColors,
        )
        AppearanceSwitch(
            title = R.string.appearance_compact_rows,
            description = R.string.appearance_compact_rows_description,
            checked = LocalCompactTransactionRows.current,
            testTag = "appearance_compact_rows",
            onChange = actions.onCompactRows,
        )

        SectionTitle(R.string.appearance_home_menu)
        AppearanceSwitch(
            title = R.string.appearance_support_card,
            description = R.string.appearance_support_card_description,
            checked = supportCard,
            testTag = "appearance_support_card",
            onChange = actions.onSupportCard,
        )

        // The picker has its own "App icon" heading.
        Spacer(Modifier.height(28.dp))
        AppIconPicker(selected = appIcon, onSelect = actions.onAppIcon)
        if (languageSummary != null) {
            Spacer(Modifier.height(12.dp))
            AppearanceLink(
                title = R.string.language,
                description = languageSummary,
                testTag = "appearance_language",
                onClick = actions.onLanguage,
            )
        }

        ColorGroup.entries.forEach { group ->
            GroupSection(
                group = group,
                palette = palette,
                overrides = overrides,
                ignored = ignored,
                onTokenClick = { editing = it.name },
                onReset = { actions.onUpdate { it.resetGroup(dark, group) } },
            )
        }

        AccountsAndCategoriesCard(actions.onOpenCategories)

        ResetAllButton { confirmResetAll = true }
    }
    }

    val editingToken = editing?.let { name -> ColorToken.entries.firstOrNull { it.name == name } }
    if (editingToken != null) {
        ColorPickerDialog(
            token = editingToken,
            palette = palette,
            isCustomised = editingToken in overrides,
            onApply = { color ->
                actions.onUpdate { it.withColor(dark, editingToken, color) }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    if (confirmResetAll) {
        AppearanceResetConfirmationSheet(
            appearance = appearance,
            onConfirm = {
                actions.onUpdate { AppearanceSettings.Default }
                confirmResetAll = false
            },
            onDismiss = { confirmResetAll = false },
        )
    }
}

@Composable
private fun AppearanceHeader() {
    Column {
        Text(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .semantics { heading() },
            text = stringResource(R.string.settings_appearance_title),
            style = UI.typo.h2.style(fontWeight = FontWeight.Black),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.appearance_intro),
            style = UI.typo.b2.style(color = UI.colors.gray, fontWeight = FontWeight.Medium).copy(lineHeight = 22.sp),
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ResetAllButton(onClick: () -> Unit) {
    TextButton(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 48.dp),
        onClick = onClick,
    ) {
        Text(
            text = stringResource(R.string.appearance_reset_all),
            style = UI.typo.b2.style(color = UI.colors.red, fontWeight = FontWeight.Bold),
        )
    }
}

/** Confirms which appearance settings will be reset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceResetConfirmationSheet(
    appearance: AppearanceSettings,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = UI.colors.pure) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text(
                modifier = Modifier.semantics { heading() },
                text = stringResource(R.string.appearance_reset_all_title),
                style = UI.typo.b1.style(fontWeight = FontWeight.ExtraBold),
            )
            Spacer(Modifier.height(12.dp))
            val lines = listOf(
                stringResource(R.string.appearance_reset_summary_preset, stringResource(appearance.preset.nameRes())),
                stringResource(R.string.appearance_reset_summary_light, appearance.lightOverrides.size),
                stringResource(R.string.appearance_reset_summary_dark, appearance.darkOverrides.size),
                stringResource(R.string.appearance_reset_summary_theme),
            )
            lines.forEach { line ->
                Text(
                    modifier = Modifier.padding(vertical = 4.dp),
                    text = "• $line",
                    style = UI.typo.b2.style(color = UI.colors.gray, fontWeight = FontWeight.Medium),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(modifier = Modifier.weight(1f), onClick = onDismiss) {
                    Text(stringResource(R.string.appearance_cancel))
                }
                TextButton(modifier = Modifier.weight(1f), onClick = onConfirm) {
                    Text(
                        text = stringResource(R.string.appearance_reset_all),
                        color = UI.colors.red,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** Shows whether changed appearance settings are still saving or saved locally. */
@Composable
private fun LocalAppearanceSaveStatusIndicator(saving: Boolean?) {
    AnimatedVisibility(visible = saving != null, enter = fadeIn(), exit = fadeOut()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 6.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedContent(targetState = saving == true, label = "save_state") { inProgress ->
                if (inProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = UI.colors.gray,
                    )
                } else {
                    Icon(
                        modifier = Modifier.size(14.dp),
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = FernTheme.palette[ColorToken.Income],
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(if (saving == true) R.string.appearance_saving else R.string.appearance_saved),
                style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Medium),
            )
        }
    }
}

/** A row that is one switch: tap anywhere on it to turn the setting on or off. */
@Composable
private fun AppearanceSwitch(
    @StringRes title: Int,
    @StringRes description: Int,
    checked: Boolean,
    testTag: String,
    onChange: (Boolean) -> Unit,
) {
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(UI.colors.medium)
            .toggleable(value = checked, role = Role.Switch) {
                FernHaptics.toggle(view, it)
                onChange(it)
            }
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(title),
                style = UI.typo.b2.style(fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(description),
                style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Medium),
            )
        }
        Spacer(Modifier.width(12.dp))
        // The row is the toggle; the switch only shows its state.
        LensSwitch(checked = checked, onCheckedChange = null)
    }
}

/** A row that opens something else (the phone's language settings): the look of [AppearanceSwitch], plus an arrow. */
@Composable
private fun AppearanceLink(
    @StringRes title: Int,
    description: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(UI.colors.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(title),
                style = UI.typo.b2.style(fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = description,
                style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Medium),
            )
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            painter = painterResource(R.drawable.ic_arrow_right),
            contentDescription = null,
            tint = UI.colors.gray,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun openAppLanguageSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    try {
        context.startActivity(
            Intent(Settings.ACTION_APP_LOCALE_SETTINGS).setData(Uri.fromParts("package", context.packageName, null))
        )
    } catch (e: ActivityNotFoundException) {
        Timber.w(e, "No per-app language settings screen")
    }
}

@Composable
private fun EditingThemeHint(dark: Boolean) {
    Text(
        modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 20.dp, bottom = 4.dp),
        text = stringResource(if (dark) R.string.appearance_editing_dark else R.string.appearance_editing_light),
        style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Medium),
    )
}

@Composable
private fun SectionTitle(text: Int) {
    Text(
        modifier = Modifier
            .padding(start = 32.dp, end = 32.dp, top = 28.dp, bottom = 12.dp)
            .semantics { heading() },
        text = stringResource(text),
        style = UI.typo.b1.style(fontWeight = FontWeight.Bold),
    )
}

@Composable
private fun AccountsAndCategoriesCard(onOpenCategories: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(UI.colors.medium)
            .padding(20.dp)
    ) {
        Text(
            text = stringResource(R.string.appearance_accounts_categories),
            style = UI.typo.b2.style(fontWeight = FontWeight.Bold)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.appearance_accounts_categories_description),
            style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Medium),
        )
        TextButton(onClick = onOpenCategories) { Text(stringResource(R.string.appearance_open_categories)) }
    }
}

/** For screenshot testing */
@Composable
fun AppearanceScreenUiTest(
    isDark: Boolean,
    appearance: AppearanceSettings = AppearanceSettings.Default,
    languageSummary: String? = null,
) {
    FernWalletPreview(theme = if (isDark) Theme.DARK else Theme.LIGHT, appearance = appearance) {
        AppearanceUi(
            appearance = appearance,
            theme = if (isDark) Theme.DARK else Theme.LIGHT,
            palette = FernTheme.palette,
            languageSummary = languageSummary,
            actions = AppearanceActions(onBack = {}, onTheme = {}, onUpdate = {}, onOpenCategories = {}),
        )
    }
}
