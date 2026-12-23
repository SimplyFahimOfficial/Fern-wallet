package com.fernwallet.wallet.ui.theme.modal

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.utils.hideKeyboard
import com.fernwallet.ui.R
import com.fernwallet.ui.glass.SlideToConfirm
import com.fernwallet.wallet.ui.theme.Red
import com.fernwallet.wallet.ui.theme.components.FernNameTextField
import java.util.UUID

private val SlideWidth = 232.dp

@SuppressLint("ComposeModifierMissing")
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun BoxWithConstraintsScope.DeleteModal(
    title: String,
    description: String,
    visible: Boolean,
    dismiss: () -> Unit,
    id: UUID = UUID.randomUUID(),
    buttonText: String = stringResource(R.string.delete),
    iconStart: Int = R.drawable.ic_delete,
    enabled: Boolean = true,
    // For the one deletion nothing can undo: the button becomes a slide, so a stray tap can't trigger it.
    slideToConfirm: Boolean = false,
    onDelete: () -> Unit,
) {
    FernModal(
        id = id,
        visible = visible,
        dismiss = dismiss,
        PrimaryAction = {
            if (slideToConfirm) {
                SlideToConfirm(
                    modifier = Modifier.width(SlideWidth),
                    label = buttonText,
                    onConfirm = onDelete,
                    enabled = enabled,
                    color = Red,
                )
            } else {
                ModalNegativeButton(
                    text = buttonText,
                    iconStart = iconStart,
                    enabled = enabled,
                ) {
                    onDelete()
                }
            }
        }
    ) {
        Spacer(Modifier.height(32.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = title,
            style = UI.typo.b1.style(
                color = Red,
                fontWeight = FontWeight.ExtraBold
            )
        )

        Spacer(Modifier.height(24.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = description,
            style = UI.typo.b2.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.Medium
            )
        )

        Spacer(Modifier.height(48.dp))
    }
}

@SuppressLint("ComposeModifierMissing")
@Composable
fun BoxWithConstraintsScope.DeleteConfirmationModal(
    title: String,
    description: String,
    visible: Boolean,
    enableDeletionButton: Boolean,
    onAccountNameChange: (String) -> Unit,
    dismiss: () -> Unit,
    id: UUID = UUID.randomUUID(),
    hint: String = stringResource(id = R.string.account_name),
    buttonText: String = stringResource(R.string.delete),
    iconStart: Int = R.drawable.ic_delete,
    onDelete: () -> Unit,
) {
    var deletionTextFieldValue by remember(this) {
        mutableStateOf(TextFieldValue(""))
    }
    FernModal(
        id = id,
        visible = visible,
        dismiss = dismiss,
        PrimaryAction = {
            ModalNegativeButton(
                text = buttonText,
                iconStart = iconStart,
                enabled = enableDeletionButton
            ) {
                onDelete()
            }
        }
    ) {
        Spacer(Modifier.height(32.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = title,
            style = UI.typo.b1.style(
                color = Red,
                fontWeight = FontWeight.ExtraBold
            )
        )

        Spacer(Modifier.height(24.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = description,
            style = UI.typo.b2.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.Medium
            )
        )

        Spacer(Modifier.height(12.dp))

        val view = LocalView.current

        FernNameTextField(
            modifier = Modifier
                .padding(start = 28.dp, end = 36.dp),
            underlineModifier = Modifier.padding(start = 24.dp, end = 32.dp),
            value = deletionTextFieldValue,
            hint = hint,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
                keyboardType = KeyboardType.Text,
                autoCorrect = true
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    hideKeyboard(view)
                }
            ),
        ) { newValue ->
            deletionTextFieldValue = newValue
            onAccountNameChange(newValue.text)
        }

        Spacer(Modifier.height(48.dp))
    }
}
