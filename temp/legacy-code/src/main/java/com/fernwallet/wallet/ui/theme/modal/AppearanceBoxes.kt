package com.fernwallet.wallet.ui.theme.modal

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.ui.component.account.AccountMark
import com.fernwallet.legacy.ui.component.account.accountBackground
import com.fernwallet.legacy.ui.component.account.accountPaint

private val PreviewSize = 48.dp
private val CardPreviewWidth = 76.dp
private val CardPreviewHeight = 40.dp

/** The row of equal-width choice boxes of the account and credit card editors (icon, backgrounds). */
@Composable
fun AppearanceBoxRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** One box: a [preview] of the current choice over a short [label]; the whole box opens the choice. */
@Composable
fun RowScope.AppearanceBox(
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(UI.shapes.r4)
            .background(UI.colors.medium, UI.shapes.r4)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.height(PreviewSize), contentAlignment = Alignment.Center) { preview() }
        Text(
            text = label,
            textAlign = TextAlign.Center,
            style = UI.typo.c.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold),
        )
    }
}

/** What the icon box shows: the account's logo or image, else its icon, on the icon background. */
@Composable
fun IconBoxPreview(
    appearance: AccountAppearance,
    name: String,
    color: Color,
    iconName: String?,
    tint: Color,
    @DrawableRes defaultIcon: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(PreviewSize).clip(CircleShape).background(color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        AccountMark(
            appearance = appearance,
            name = name,
            color = color,
            iconName = iconName,
            tint = tint,
            defaultIcon = defaultIcon,
            size = PreviewSize,
        )
    }
}

/** A round swatch of [color], ringed so a light colour is visible on the box. */
@Composable
fun ColorBoxPreview(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(PreviewSize)
            .clip(CircleShape)
            .background(color, CircleShape)
            .border(1.dp, UI.colors.mediumInverse.copy(alpha = 0.3f), CircleShape)
    )
}

/** A small card in the background it will have. */
@Composable
fun CardBoxPreview(appearance: AccountAppearance, accountColor: Color, modifier: Modifier = Modifier) {
    val surface = UI.colors.medium
    val paint = remember(appearance, accountColor, surface) { accountPaint(appearance, accountColor, surface) }
    Box(
        modifier
            .width(CardPreviewWidth)
            .height(CardPreviewHeight)
            .clip(RoundedCornerShape(10.dp))
            .accountBackground(paint)
            .border(1.dp, UI.colors.mediumInverse.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
    )
}
