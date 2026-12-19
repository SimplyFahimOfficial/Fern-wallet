package com.fernwallet.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.FernRadius
import com.fernwallet.design.system.FernSpacing
import com.fernwallet.design.system.FernTypography
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.ui.R

/** Why a list shows nothing (or that it does not): what a screen puts in its place. */
enum class ListEmpty { None, Loading, NoItems, NoMatches }

/**
 * Tells "still loading" from "nothing yet" from "nothing matches the search". [shown] is what the list displays
 * after the search; [hasAny] is whether there is anything at all before it.
 */
fun listEmpty(loaded: Boolean, shown: Int, hasAny: Boolean): ListEmpty = when {
    !loaded -> ListEmpty.Loading
    shown > 0 -> ListEmpty.None
    hasAny -> ListEmpty.NoMatches
    else -> ListEmpty.NoItems
}

private val StateTextPadding = 32.dp
private const val SkeletonRowAlpha = 0.6f

/**
 * A list or screen with nothing in it (DSN-07): an icon, a title, one sentence on what to do, and where there
 * is a next step, a button for it. The title is a step darker than the sentence under it. Colours come from the
 * user's palette, not fixed greys.
 */
@Composable
fun FernEmptyState(
    @DrawableRes icon: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    topSpace: Dp = 32.dp,
    iconGap: Dp = 24.dp,
    bottomSpace: Dp = 96.dp,
    action: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val secondary = FernTheme.palette[ColorToken.TextSecondary]
    val titleColor = lerp(secondary, FernTheme.palette[ColorToken.TextPrimary], TitleDarkening)
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(topSpace))
        Icon(painter = painterResource(icon), contentDescription = null, tint = secondary)
        Spacer(Modifier.height(iconGap))
        Text(
            text = title,
            textAlign = TextAlign.Center,
            style = FernTypography.b1.copy(color = titleColor, fontWeight = FontWeight.ExtraBold),
        )
        Spacer(Modifier.height(FernSpacing.s))
        Text(
            modifier = Modifier.padding(horizontal = StateTextPadding),
            text = body,
            style = FernTypography.b2.copy(
                color = secondary,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            ),
        )
        if (action != null) {
            Spacer(Modifier.height(FernSpacing.xxl))
            action()
        }
        Spacer(Modifier.height(bottomSpace))
    }
}

private const val TitleDarkening = 0.5f

/** Something went wrong and the user can try again (DSN-07). The same layout as [FernEmptyState], plus the retry. */
@Composable
fun FernErrorState(
    title: String,
    body: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int = R.drawable.ic_chrome_error,
    bottomSpace: Dp = 96.dp,
) {
    FernEmptyState(icon = icon, title = title, body = body, modifier = modifier, bottomSpace = bottomSpace) {
        Button(onClick = onRetry, modifier = Modifier.testTag("fern_error_retry")) {
            Text(stringResource(R.string.try_again))
        }
    }
}

/**
 * A short wait (DSN-07): nothing for [delayMillis] so a quick load never flashes a spinner, then a fade-in.
 * With [placeholderRows] above zero it also draws that many still, rounded rows in the card colour (no shimmer:
 * a moving highlight costs frames on the devices that need them most).
 */
@Composable
fun FernLoading(
    modifier: Modifier = Modifier,
    placeholderRows: Int = 0,
    delayMillis: Int = DefaultLoadingDelay,
) {
    // No delay means "show it now": no fade from nothing.
    val alpha = remember { Animatable(if (delayMillis == 0) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (delayMillis > 0) {
            alpha.animateTo(1f, FernMotion.standard(FernMotion.Duration.Medium, delayMillis = delayMillis))
        }
    }
    val description = stringResource(R.string.loading)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha.value }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (placeholderRows > 0) {
            Column(
                modifier = Modifier.padding(FernSpacing.l),
                verticalArrangement = Arrangement.spacedBy(FernSpacing.m),
            ) {
                repeat(placeholderRows) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(PlaceholderRowHeight)
                            .background(
                                FernTheme.palette[ColorToken.Card].copy(alpha = SkeletonRowAlpha),
                                RoundedCornerShape(FernRadius.r4),
                            ),
                    )
                }
            }
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(SpinnerSize),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp,
            )
        }
    }
}

private const val DefaultLoadingDelay = 150
private val SpinnerSize = 32.dp
private val PlaceholderRowHeight = 64.dp
