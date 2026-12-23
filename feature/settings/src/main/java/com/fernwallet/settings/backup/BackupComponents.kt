package com.fernwallet.settings.backup

import com.fernwallet.ui.glass.LensSwitch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import com.fernwallet.ui.dialog.FernAlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.data.backup.BackupCrypto
import com.fernwallet.data.backup.BackupSummary
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.ui.R
import com.fernwallet.ui.backup.PasswordField

/**
 * What the user chose for a manual backup. [password] is a copy made for this request, owned by whoever receives it
 * (the dialog that made the request wipes its own array when it closes, and must not be able to touch this one): it
 * is wiped after the backup is written, when a newer request replaces this one, or when the screen goes away.
 */
class BackupRequest(
    val password: CharArray?,
    val previousFormat: Boolean,
) {
    fun wipe() {
        password?.fill('\u0000')
    }
}

/**
 * The password and its repeat, with what is wrong with them. [onPassword] gets the password only while both
 * match and are long enough.
 */
@Composable
internal fun NewPasswordFields(onPassword: (CharArray?) -> Unit, modifier: Modifier = Modifier) {
    // Not saved with the instance state: a password is never written into a Bundle.
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val tooShort = password.isNotEmpty() && password.length < BackupCrypto.MIN_PASSWORD_LENGTH
    val tooLong = password.length > BackupCrypto.MAX_PASSWORD_LENGTH
    val mismatch = repeat.isNotEmpty() && repeat != password
    val valid = BackupCrypto.isAcceptableLength(password.length) && password == repeat

    // The string lives in this field's state only; what leaves is a char array the receiver wipes.
    LaunchedEffect(password, repeat) { onPassword(if (valid) password.toCharArray() else null) }
    DisposableEffect(Unit) { onDispose { onPassword(null) } }

    Column(modifier = modifier) {
        PasswordField(
            value = password,
            onChange = { password = it },
            label = stringResource(R.string.backup_password),
            visible = visible,
            error = when {
                tooShort -> stringResource(R.string.backup_password_too_short, BackupCrypto.MIN_PASSWORD_LENGTH)
                tooLong -> stringResource(R.string.backup_password_too_long, BackupCrypto.MAX_PASSWORD_LENGTH)
                else -> null
            },
            testTag = "backup_password",
        )
        Spacer(Modifier.height(8.dp))
        PasswordField(
            value = repeat,
            onChange = { repeat = it },
            label = stringResource(R.string.backup_password_confirm),
            visible = visible,
            error = if (mismatch) stringResource(R.string.backup_password_mismatch) else null,
            testTag = "backup_password_repeat",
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
                style = UI.typo.b2.style(color = UI.colors.pureInverse),
            )
            LensSwitch(checked = visible, onCheckedChange = null)
        }
        Text(
            text = stringResource(R.string.backup_password_no_recovery),
            style = UI.typo.c.style(color = UI.colors.gray),
        )
    }
}

/** Settings > Back up data: password and format, then the system file picker. */
@Composable
fun BackupExportDialog(
    onDismiss: () -> Unit,
    onChoose: (BackupRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    var protect by rememberSaveable { mutableStateOf(false) }
    var previous by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf<CharArray?>(null) }
    val canContinue = !protect || password != null
    FernAlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.backup_export_title),
                modifier = Modifier.semantics { heading() }
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.backup_export_intro),
                    style = UI.typo.b2.style(color = UI.colors.gray),
                )
                Spacer(Modifier.height(16.dp))
                SwitchRow(
                    title = stringResource(R.string.backup_export_password_switch),
                    description = stringResource(R.string.backup_export_password_description),
                    checked = protect,
                    onChange = { protect = it },
                    testTag = "backup_protect_switch",
                )
                if (protect) {
                    Spacer(Modifier.height(8.dp))
                    NewPasswordFields(onPassword = { next ->
                        password?.fill('\u0000')
                        password = next
                    })
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    title = stringResource(R.string.backup_export_previous_format),
                    description = stringResource(R.string.backup_export_previous_format_description),
                    checked = previous,
                    onChange = { previous = it },
                    testTag = "backup_previous_switch",
                )
                if (protect && previous) {
                    // Older versions can't open an encrypted file, whatever the format inside it.
                    Text(
                        modifier = Modifier.testTag("backup_protected_previous_note"),
                        text = stringResource(R.string.backup_export_protected_previous_note),
                        style = UI.typo.c.style(color = UI.colors.red),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canContinue,
                onClick = {
                    // A copy: this dialog wipes its own array as it leaves the screen, before the file is chosen.
                    onChoose(
                        BackupRequest(password = if (protect) password?.copyOf() else null, previousFormat = previous)
                    )
                },
            ) { Text(stringResource(R.string.backup_export_action)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.auto_backup_cancel)) } },
    )
}

/** Shown after a manual backup was written: what is in it, what to remember, and a way to share it. */
@Composable
fun BackupSavedDialog(
    summary: BackupSummary,
    previousFormat: Boolean,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FernAlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.backup_export_done_title),
                modifier = Modifier.semantics { heading() }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        R.string.backup_export_done_counts,
                        summary.accounts,
                        summary.transactions,
                        summary.mediaFiles,
                    ),
                    style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold),
                )
                Text(
                    text = stringResource(
                        if (summary.encrypted) {
                            R.string.backup_export_done_encrypted
                        } else {
                            R.string.backup_export_done_plain
                        },
                    ),
                    style = UI.typo.b2.style(color = if (summary.encrypted) UI.colors.pureInverse else UI.colors.gray),
                )
                if (summary.mediaOmitted > 0) {
                    Text(
                        text = stringResource(R.string.backup_export_done_omitted, summary.mediaOmitted),
                        style = UI.typo.c.style(color = UI.colors.red),
                    )
                }
                if (previousFormat) {
                    Text(
                        text = stringResource(R.string.backup_export_done_previous),
                        style = UI.typo.c.style(color = UI.colors.gray),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onShare) { Text(stringResource(R.string.backup_export_done_share)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_export_done_close)) } },
    )
}

/** A label, a line under it and a switch; the whole row toggles. */
@Composable
internal fun SwitchRow(
    title: String,
    description: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold))
            if (description != null) {
                Text(text = description, style = UI.typo.c.style(color = UI.colors.gray))
            }
        }
        // The row handles the click; the switch only shows the state (one control for TalkBack).
        LensSwitch(checked = checked, onCheckedChange = null)
    }
}
