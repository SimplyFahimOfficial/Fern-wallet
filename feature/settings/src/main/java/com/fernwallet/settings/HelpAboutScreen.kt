package com.fernwallet.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.Constants
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.rootScreen
import com.fernwallet.navigation.AttributionsScreen
import com.fernwallet.navigation.HelpSupportScreen
import com.fernwallet.navigation.ReleasesScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.settings.support.LinkEmphasis
import com.fernwallet.settings.support.SupportDestinationLinkRow
import com.fernwallet.ui.R

/**
 * Settings > Help & about. Help & Support is always here, whether or not the Home menu shows its support card.
 */
@Composable
fun HelpAboutScreenImpl() {
    val rootScreen = rootScreen()
    HelpAboutUi(
        version = stringResource(
            R.string.settings_version_value,
            rootScreen.buildVersionName,
            rootScreen.buildVersionCode
        ),
        onOpenUrl = rootScreen::openUrlInBrowser,
        onShare = rootScreen::shareFernWallet,
    )
}

@Composable
internal fun HelpAboutUi(
    version: String,
    onOpenUrl: (String) -> Unit,
    onShare: () -> Unit,
) {
    val nav = navigation()
    SettingsPage(
        title = stringResource(R.string.settings_help_title),
        intro = stringResource(R.string.settings_help_description),
    ) {
        SettingsSectionDivider(text = stringResource(R.string.settings_group_help))
        Spacer(Modifier.height(12.dp))
        // The one entry for help and support, so it stands out from the plain rows around it.
        SupportDestinationLinkRow(
            icon = R.drawable.ic_chrome_messages_msg,
            title = stringResource(R.string.help_support),
            description = stringResource(R.string.help_support_entry_description),
            external = false,
            onClick = { nav.navigateTo(HelpSupportScreen) },
            emphasis = LinkEmphasis.Filled,
        )

        SettingsGroup(title = stringResource(R.string.about_fern_wallet)) {
            SettingsRow(
                icon = R.drawable.ic_custom_label_m,
                title = stringResource(R.string.settings_version),
                description = version,
            )
            SettingsNavRow(
                icon = R.drawable.github_logo,
                iconPadding = 10.dp,
                title = stringResource(R.string.fern_wallet_is_opensource),
                description = stringResource(R.string.fern_wallet_is_opensource_description),
                externalLink = true,
                onClick = { onOpenUrl(Constants.URL_FERN_WALLET_REPO) },
            )
            SettingsRow(
                icon = R.drawable.ic_custom_family_m,
                title = stringResource(R.string.share_fern_wallet),
                onClick = onShare,
            )
            SettingsNavRow(
                icon = R.drawable.ic_chrome_money_tag,
                iconPadding = 8.dp,
                title = stringResource(R.string.releases),
                onClick = { nav.navigateTo(ReleasesScreen) },
            )
            SettingsNavRow(
                icon = R.drawable.ic_chrome_location_global,
                iconPadding = 6.dp,
                title = stringResource(R.string.attributions),
                onClick = { nav.navigateTo(AttributionsScreen) },
            )
        }

        SettingsGroup(title = stringResource(R.string.settings_legal)) {
            SettingsNavRow(
                icon = R.drawable.ic_custom_document_m,
                title = stringResource(R.string.terms_conditions),
                externalLink = true,
                onClick = { onOpenUrl(Constants.URL_TC) },
            )
            SettingsNavRow(
                icon = R.drawable.ic_vue_security_shield,
                iconPadding = 6.dp,
                title = stringResource(R.string.privacy_policy),
                externalLink = true,
                onClick = { onOpenUrl(Constants.URL_PRIVACY_POLICY) },
            )
        }
    }
}

/** For screenshot testing */
@Composable
fun HelpAboutScreenUiTest(isDark: Boolean) {
    FernWalletPreview(theme = if (isDark) Theme.DARK else Theme.LIGHT) {
        HelpAboutUi(version = "2025.07.17 (build 206)", onOpenUrl = {}, onShare = {})
    }
}
