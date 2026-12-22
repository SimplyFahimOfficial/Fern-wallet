package com.fernwallet.ui.component

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.FernTypography
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.smallText
import com.fernwallet.domain.forms.FormError
import com.fernwallet.ui.R

/**
 * The message under a field that stopped a save (INT-03). Nothing is drawn while [message] is null. It is announced
 * once, when it appears (a polite live region). The field itself carries the error through [fieldError], so a screen
 * reader also says it when the field gets the focus; the message is not marked as an error too, which read it twice.
 * The colour is the palette's error colour.
 */
@Composable
fun FernFieldError(
    message: String?,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 32.dp,
) {
    if (message == null) return
    Text(
        modifier = modifier
            .padding(horizontal = horizontalPadding, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        text = message,
        style = FernTypography.c.copy(color = FernTheme.palette.smallText(ColorToken.Overdue)),
    )
}

/** The string resource of an editor's [FormError]. Not composable: a composable that returns a value can't skip. */
@StringRes
fun FormError.messageRes(): Int = when (this) {
    FormError.NameRequired -> R.string.form_error_name_required
    FormError.AccountRequired -> R.string.form_error_account_required
    FormError.AmountRequired -> R.string.save_enter_amount
    FormError.SameTransferAccounts -> R.string.msg_source_account_destination_account_same_for_transfer
    FormError.ToAccountRequired -> R.string.msg_select_account_to_transfer
    FormError.ExchangeRateRequired -> R.string.save_enter_exchange_rate
    FormError.ScheduleRequired -> R.string.save_choose_start_and_interval
}

/** The same, for an editor's [FormError]: resolves the text here, so callers pass the error they have. */
@Composable
fun FernFieldError(
    error: FormError?,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 32.dp,
) {
    FernFieldError(
        message = error?.let { stringResource(it.messageRes()) },
        modifier = modifier,
        horizontalPadding = horizontalPadding,
    )
}

/**
 * Marks the input itself as being in error (what TalkBack reads on focus); [message] null leaves it as it is. Put it
 * on the node that takes the focus or the tap (the text field, the amount button), not on a container around it.
 */
fun Modifier.fieldError(message: String?): Modifier =
    if (message == null) this else semantics { error(message) }
