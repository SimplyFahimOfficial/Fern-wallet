package com.fernwallet.legacy.ui

import com.fernwallet.ui.search.searchWidth
import com.fernwallet.ui.search.searchFade
import com.fernwallet.ui.search.rememberSearchExpansion
import com.fernwallet.design.system.motion.FernMotion
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.Gray
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l1_buildingBlocks.FernIcon
import com.fernwallet.legacy.utils.onScreenStart
import com.fernwallet.legacy.utils.selectEndTextFieldValue
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.components.FernBasicTextField

private const val ClearScale = 0.6f

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Suppress("MagicNumber")
@Composable
fun SearchInput(
    searchQueryTextFieldValue: TextFieldValue,
    hint: String,
    focus: Boolean = true,
    showClearIcon: Boolean = true,
    onSetSearchQueryTextField: (TextFieldValue) -> Unit
) {
    // The pill grows out of its search icon when it appears; the field and clear button fade in with it.
    val expansion = rememberSearchExpansion()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .searchWidth({ expansion.value })
            .clip(UI.shapes.rFull)
            .background(UI.colors.pure)
            .border(1.dp, Gray, UI.shapes.rFull),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FernIcon(icon = R.drawable.ic_search, modifier = Modifier.weight(1f))

        val searchFocus = remember { FocusRequester() }
        FernBasicTextField(
            modifier = Modifier
                .weight(5f)
                .padding(vertical = 12.dp)
                .searchFade({ expansion.value })
                .focusRequester(searchFocus),
            value = searchQueryTextFieldValue,
            hint = hint,
            onValueChanged = {
                onSetSearchQueryTextField(it)
            }
        )

        if (focus) {
            onScreenStart {
                searchFocus.requestFocus()
            }
        }

        // The slot stays, so typing doesn't move the field; the button fades and scales in with the first letter.
        Box(Modifier.weight(1f).searchFade({ expansion.value }), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(
                visible = showClearIcon,
                enter = fadeIn(FernMotion.standard(FernMotion.Duration.Short)) + scaleIn(initialScale = ClearScale),
                exit = fadeOut(FernMotion.standard(FernMotion.Duration.Short)) + scaleOut(targetScale = ClearScale),
            ) {
                FernIcon(
                    modifier = Modifier.clickable(role = Role.Button) {
                        onSetSearchQueryTextField(selectEndTextFieldValue(""))
                    },
                    icon = R.drawable.ic_outline_clear_24,
                    contentDescription = stringResource(R.string.clear)
                )
            }
        }
    }
}
