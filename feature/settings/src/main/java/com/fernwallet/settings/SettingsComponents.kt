package com.fernwallet.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.l1_buildingBlocks.IconScale
import com.fernwallet.design.l1_buildingBlocks.FernIconScaled
import com.fernwallet.design.system.motion.FernHaptics
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.components.FernSwitch
import com.fernwallet.wallet.ui.theme.components.FernToolbar
import androidx.compose.ui.text.style.TextOverflow

/**
 * A Settings sub-screen: pinned back arrow, a title with an optional one-line intro, then [content] scrolling.
 * Sub-screens are not legacy screens, so the root is opaque (nothing of the screen behind shows through).
 */
@Composable
internal fun SettingsPage(
    title: String,
    intro: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val nav = navigation()
    Column(
        Modifier
            .fillMaxSize()
            .background(UI.colors.pure)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        FernToolbar(onBack = { nav.onBackPressed() })
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .semantics { heading() },
                text = title,
                style = UI.typo.h2.style(fontWeight = FontWeight.Black),
            )
            if (intro != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    text = intro,
                    style = UI.typo.b2.style(color = UI.colors.gray, fontWeight = FontWeight.Medium),
                )
            }
            content()
            Spacer(Modifier.height(48.dp))
        }
    }
}

/**
 * A heading and one rounded container whose rows are separated by a thin gap. Every row draws its own
 * background, so rows that only appear sometimes (e.g. "Lock after") need no divider logic.
 */
@Composable
internal fun SettingsGroup(
    title: String?,
    modifier: Modifier = Modifier,
    titleColor: Color = Gray,
    topSpacing: Dp = 32.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier) {
        if (title != null) {
            SettingsSectionDivider(text = title, color = titleColor, topSpacing = topSpacing)
            Spacer(Modifier.height(12.dp))
        } else {
            Spacer(Modifier.height(topSpacing))
        }
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(UI.shapes.r4),
            verticalArrangement = Arrangement.spacedBy(GroupRowGap),
            content = content,
        )
    }
}

private val GroupRowGap = 2.dp

/**
 * One row of a [SettingsGroup]: icon, title, optional subtitle and a [trailing] part. [onClick] null means the row
 * only informs (or its [trailing] part is the control).
 */
@Composable
internal fun SettingsRow(
    @DrawableRes icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    iconPadding: Dp = 0.dp,
    background: Color = UI.colors.medium,
    contentColor: Color = UI.colors.pureInverse,
    descriptionColor: Color = Gray,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(background)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .defaultMinSize(minHeight = RowMinHeight)
            .padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FernIconScaled(
            icon = icon,
            tint = contentColor,
            iconScale = IconScale.M,
            padding = iconPadding,
            // The title names the row; the icon only decorates it, so it says nothing (clearAndSetSemantics would
            // also drop the row's merged title and description).
            contentDescription = "",
        )
        Spacer(Modifier.width(8.dp))
        Column(
            Modifier
                .weight(1f)
                .padding(vertical = 14.dp)
        ) {
            Text(
                text = title,
                style = UI.typo.b2.style(color = contentColor, fontWeight = FontWeight.Bold),
            )
            if (!description.isNullOrEmpty()) {
                Text(
                    text = description,
                    style = UI.typo.nB2.style(color = descriptionColor, fontWeight = FontWeight.Normal)
                        .copy(fontSize = 14.sp),
                )
            }
        }
        trailing()
    }
}

private val RowMinHeight = 64.dp

/** A row that opens a screen or a picker. [value] is the current choice, shown before the arrow. */
@Composable
internal fun SettingsNavRow(
    @DrawableRes icon: Int,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    value: String? = null,
    iconPadding: Dp = 0.dp,
    contentColor: Color = UI.colors.pureInverse,
    descriptionColor: Color = Gray,
    externalLink: Boolean = false,
) {
    SettingsRow(
        modifier = modifier,
        icon = icon,
        title = title,
        description = description,
        iconPadding = iconPadding,
        contentColor = contentColor,
        descriptionColor = descriptionColor,
        onClick = onClick,
    ) {
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                style = UI.typo.nB2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.ExtraBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            painter = painterResource(
                if (externalLink) R.drawable.ic_chrome_open_in_new else R.drawable.ic_arrow_right
            ),
            // Read with the row, so screen-reader users know the link leaves the app.
            contentDescription = if (externalLink) stringResource(R.string.support_opens_in_another_app) else null,
            tint = UI.colors.gray,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * A row that is one switch: the whole row is a single control (one TalkBack stop that reads the title, the
 * description and "on" or "off"), and tapping anywhere on it turns the setting on or off.
 */
@Composable
internal fun SettingsSwitchRow(
    @DrawableRes icon: Int,
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val view = LocalView.current
    SettingsRow(
        modifier = modifier.toggleable(value = checked, role = Role.Switch) {
            FernHaptics.toggle(view, it)
            onChange(it)
        },
        icon = icon,
        title = title,
        description = description,
    ) {
        Spacer(Modifier.width(8.dp))
        // Only draws the state; the row above is the control.
        FernSwitch(enabled = checked, onEnabledChange = null)
    }
}
