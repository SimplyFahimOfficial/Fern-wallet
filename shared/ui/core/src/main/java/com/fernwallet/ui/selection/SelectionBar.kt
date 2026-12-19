package com.fernwallet.ui.selection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.ui.R

/**
 * The contextual bar over a list while transactions are selected (INT-08): how many, what they add up to, and the
 * four actions. The count is a live region, so a screen reader says it as it changes. [onClear] is the visible
 * way out; system back does the same. Actions stay off while a change is running ([busy]).
 */
@Composable
fun SelectionBar(
    count: Int,
    total: String?,
    notes: List<String>,
    busy: Boolean,
    onClear: () -> Unit,
    onCategory: () -> Unit,
    onAccount: () -> Unit,
    onTags: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.selection_count, count)
    Surface(
        modifier = modifier.fillMaxWidth().statusBarsPadding().semantics { paneTitle = title },
        color = FernTheme.palette[ColorToken.Elevated],
        shadowElevation = 4.dp,
    ) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClear) {
                    Icon(painterResource(R.drawable.ic_outline_clear_24), stringResource(R.string.selection_close))
                }
                Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (total != null) Text(total, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.End) {
                    Action(R.drawable.ic_custom_category_s, R.string.selection_category, !busy, onCategory)
                    Action(R.drawable.ic_custom_account_s, R.string.selection_account, !busy, onAccount)
                    Action(R.drawable.ic_chrome_money_tag, R.string.selection_tags, !busy, onTags)
                    Action(R.drawable.ic_delete, R.string.selection_delete, !busy, onDelete)
                }
            }
            notes.forEach { Text(it, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun Action(icon: Int, label: Int, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), stringResource(label))
    }
}
