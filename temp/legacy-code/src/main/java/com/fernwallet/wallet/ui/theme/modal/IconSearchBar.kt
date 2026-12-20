package com.fernwallet.wallet.ui.theme.modal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.legacy.utils.hideKeyboard
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.components.FernIcon
import kotlin.math.roundToInt

/** The collapsed button is a circle this size: Android's minimum touch target. */
val SearchPillSize = 48.dp
private val SearchPillMargin = 16.dp

/** The gap between the button and what is under it (the modal's close and save row, or the keyboard). */
private val SearchPillGap = 8.dp

/** Space an icon list has to keep free at its end so the search pill never covers an icon: pill, gap and a margin. */
fun searchPillClearance(actionsRowHeight: Dp, progress: Float): Dp {
    val collapsed = actionsRowHeight + SearchPillGap + SearchPillSize + SearchPillMargin
    val expanded = SearchPillGap + SearchPillSize + SearchPillMargin
    return collapsed + (expanded - collapsed) * progress
}

/**
 * 0 while the search is a button, 1 while it is a bar. One spring (the sheets' own) drives the pill's width and
 * position and the list's end padding, so they move together; with reduced motion it snaps. Read it in layout,
 * draw or a lambda, never in composition: it changes every frame.
 */
@Composable
fun rememberSearchProgress(expanded: Boolean): Animatable<Float, AnimationVector1D> {
    val progress = remember { Animatable(if (expanded) 1f else 0f) }
    LaunchedEffect(expanded) {
        val spec = if (MotionPreferences.reduceMotion) snap<Float>() else FernMotion.Springs.surface<Float>()
        progress.animateTo(if (expanded) 1f else 0f, spec)
    }
    return progress
}

/**
 * The icon picker's search: one rounded component that is a circular button in the bottom corner and grows
 * sideways into a full-width bar above the keyboard. Place it with `Modifier.align(Alignment.BottomEnd)` in a box
 * that already stops above the navigation bar and keyboard; [actionsRowHeight] is what the collapsed button keeps
 * above the modal's own bottom row.
 */
@Composable
fun IconSearchPill(
    expanded: Boolean,
    progress: Animatable<Float, AnimationVector1D>,
    query: String,
    onQueryChange: (String) -> Unit,
    onExpand: () -> Unit,
    actionsRowHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val hint = stringResource(R.string.search_icons)
    val clear = stringResource(R.string.clear)
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val animating by remember { derivedStateOf { progress.value > 0f } }
    val fieldShown = expanded || animating

    LaunchedEffect(expanded) {
        if (expanded) {
            withFrameNanos { } // the field is attached and placed
            focus.requestFocus()
            keyboard?.show()
        }
    }

    // The outer box only places and sizes the pill: its width and its distance from the bottom follow the spring in
    // layout, so the motion never recomposes anything.
    Box(
        modifier = modifier.layout { measurable, constraints ->
            val p = progress.value
            val margin = SearchPillMargin.roundToPx()
            val size = SearchPillSize.roundToPx()
            val width = size + ((constraints.maxWidth - 2 * margin - size) * p).roundToInt()
            val collapsedBottom = (actionsRowHeight + SearchPillGap).roundToPx()
            val bottom = collapsedBottom + ((SearchPillGap.roundToPx() - collapsedBottom) * p).roundToInt()
            val placeable = measurable.measure(Constraints.fixed(width, size))
            layout(width + 2 * margin, size + bottom) { placeable.placeRelative(margin, 0) }
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(UI.colors.pure, CircleShape)
                .border(2.dp, UI.colors.mediumInverse, CircleShape)
                .testTag("icon_search_pill")
                .then(
                    if (expanded) {
                        Modifier
                    } else {
                        Modifier
                            .semantics { contentDescription = hint }
                            .clickable(role = Role.Button, onClick = onExpand)
                    }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(SearchPillSize), contentAlignment = Alignment.Center) {
                FernIcon(icon = R.drawable.ic_search)
            }

            if (fieldShown) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = progress.value },
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = hint,
                            style = UI.typo.b2.style(color = UI.colors.gray, fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                            .semantics { contentDescription = hint }
                            .testTag("icon_search_input"),
                        value = query,
                        onValueChange = onQueryChange,
                        enabled = expanded,
                        singleLine = true,
                        textStyle = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold),
                        cursorBrush = SolidColor(UI.colors.pureInverse),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { hideKeyboard(view) }),
                    )
                }

                if (expanded && query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(SearchPillSize)
                            .clip(CircleShape)
                            .semantics { contentDescription = clear }
                            .clickable(role = Role.Button) { onQueryChange("") }
                            .testTag("icon_search_clear"),
                        contentAlignment = Alignment.Center
                    ) {
                        FernIcon(icon = R.drawable.ic_outline_clear_24)
                    }
                }
            }
        }
    }
}
