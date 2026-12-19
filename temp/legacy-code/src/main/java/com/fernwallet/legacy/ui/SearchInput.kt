package com.fernwallet.legacy.ui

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

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Suppress("MagicNumber")
@Composable
fun SearchInput(
    searchQueryTextFieldValue: TextFieldValue,
    hint: String,
    focus: Boolean = true,
    showClearIcon: Boolean = true,
    onSetSearchQueryTextField: (TextFieldValue) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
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

        if (showClearIcon) {
            FernIcon(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button) {
                        onSetSearchQueryTextField(selectEndTextFieldValue(""))
                    },
                icon = R.drawable.ic_outline_clear_24,
                contentDescription = stringResource(R.string.clear)
            )
        }
    }
}
