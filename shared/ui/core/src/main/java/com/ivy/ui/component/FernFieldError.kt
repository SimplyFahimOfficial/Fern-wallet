package com.ivy.ui.component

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
import com.ivy.design.system.FernTypography
import com.ivy.design.system.appearance.ColorToken
import com.ivy.design.system.appearance.FernTheme
import com.ivy.design.system.appearance.get
import com.ivy.domain.forms.FormError
import com.ivy.ui.R

/**
 * The message under a field that stopped a save (INT-03). Nothing is drawn while [message] is null. It is
 * announced when it appears, and read as the field's error by TalkBack. The colour is the palette's error colour.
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
            .semantics {
                liveRegion = LiveRegionMode.Polite
                error(message)
            },
        text = message,
        style = FernTypography.c.copy(color = FernTheme.palette[ColorToken.Overdue]),
    )
}

/** The same, for an editor's [FormError]: resolves the text here, so callers pass the error they have. */
@Composable
fun FernFieldError(
    error: FormError?,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 32.dp,
) {
    val message = when (error) {
        null -> null
        FormError.NameRequired -> stringResource(R.string.form_error_name_required)
        FormError.AccountRequired -> stringResource(R.string.form_error_account_required)
        FormError.AmountRequired -> stringResource(R.string.save_enter_amount)
    }
    FernFieldError(message = message, modifier = modifier, horizontalPadding = horizontalPadding)
}
