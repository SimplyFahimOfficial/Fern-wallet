package com.fernwallet.main

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.Fern

/**
 * What the + of the Accounts tab opens: the two things it can add, each going straight to its existing flow. The
 * sheet closes on a tap outside, on back and by dragging down, and closes itself when an option is chosen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAccountSheet(
    onAddAccount: () -> Unit,
    onAddCreditCard: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        modifier = modifier.testTag("add_account_sheet"),
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = UI.colors.pure,
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Option(R.string.add_account, R.drawable.ic_logo_wallet, "add_account_option") {
                onDismiss()
                onAddAccount()
            }
            Option(R.string.cc_add_card, R.drawable.ic_logo_credit_card, "add_credit_card_option") {
                onDismiss()
                onAddCreditCard()
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Option(@StringRes label: Int, @DrawableRes icon: Int, tag: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UI.shapes.r4)
            .background(UI.colors.medium, UI.shapes.r4)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier
                .size(40.dp)
                .background(Fern, CircleShape)
                .padding(8.dp),
            painter = painterResource(icon),
            contentDescription = null,
            tint = UI.colors.pure,
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = stringResource(label),
            style = UI.typo.b1.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold),
        )
    }
}
