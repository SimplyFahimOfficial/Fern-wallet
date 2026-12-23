package com.fernwallet.ui.backup

import com.fernwallet.ui.glass.LensSwitch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import com.fernwallet.ui.dialog.FernAlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.FernTypography
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.smallText
import com.fernwallet.ui.R

@Composable
fun PasswordField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    modifier: Modifier = Modifier,
    error: String? = null,
    testTag: String? = null,
) {
    OutlinedTextField(
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { message -> { Text(message) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        // No suggestions, no autocorrect: the keyboard shouldn't learn a password.
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
    )
}

/** The password prompt of a restore: also asked again, with an explanation, when the password didn't work. */
@Composable
fun RestorePasswordDialog(
    wrong: Boolean,
    onSubmit: (CharArray) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Not saved with the instance state: a password is never written into a Bundle.
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    FernAlertDialog(
        modifier = modifier,
        onDismissRequest = onCancel,
        title = {
            Text(
                text = stringResource(R.string.backup_import_password_title),
                modifier = Modifier.semantics { heading() }
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(
                        if (wrong) R.string.backup_import_password_wrong else R.string.backup_import_password_message
                    ),
                    style = FernTypography.b2.copy(
                        color = if (wrong) {
                            FernTheme.palette.smallText(ColorToken.Overdue)
                        } else {
                            FernTheme.palette[ColorToken.TextSecondary]
                        },
                    ),
                )
                Spacer(Modifier.height(12.dp))
                PasswordField(
                    value = password,
                    onChange = { password = it },
                    label = stringResource(R.string.backup_password),
                    visible = visible,
                    testTag = "restore_password",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = visible, role = Role.Switch, onValueChange = { visible = it })
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        modifier = Modifier.weight(1f),
                        text = stringResource(R.string.backup_password_show),
                        style = FernTypography.b2.copy(color = FernTheme.palette[ColorToken.TextPrimary]),
                    )
                    LensSwitch(checked = visible, onCheckedChange = null)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.isNotEmpty(),
                onClick = { onSubmit(password.toCharArray().also { password = "" }) },
            ) { Text(stringResource(R.string.backup_import_password_action)) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.auto_backup_cancel)) } },
    )
}
