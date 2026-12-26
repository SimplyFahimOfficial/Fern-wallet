package com.fernwallet.disclaimer.composables

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.fernwallet.disclaimer.CheckboxViewState

@Composable
fun AgreementCheckBox(
    viewState: CheckboxViewState,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        // One control for screen readers: the text is the checkbox's label.
        modifier = modifier.toggleable(value = viewState.checked, role = Role.Checkbox, onValueChange = { onClick() }),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            modifier = Modifier.minimumInteractiveComponentSize(), // same layout as a clickable checkbox
            checked = viewState.checked,
            onCheckedChange = null,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = viewState.text)
    }
}