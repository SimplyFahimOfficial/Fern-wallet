package com.fernwallet.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private const val ColumnsPerRow = 3
private const val SwatchAspect = 1.6f

/**
 * The shared card background gallery: a row of categories and, for the chosen one, miniature previews of its
 * designs. Used by the account and the credit card editors, so both offer the same backgrounds.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardDesignGallery(
    selectedId: String?,
    onSelect: (CardDesign) -> Unit,
    modifier: Modifier = Modifier,
) {
    var group by remember { mutableStateOf(CardDesigns.find(selectedId)?.group ?: DesignGroup.Minimal) }
    Column(modifier) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
            modifier = Modifier.testTag("design_groups"),
        ) {
            items(DesignGroup.entries, key = { it.name }) { entry ->
                FilterChip(
                    selected = entry == group,
                    onClick = { group = entry },
                    label = { Text(stringResource(entry.label)) },
                    modifier = Modifier.testTag("design_group_${entry.name}"),
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            maxItemsInEachRow = ColumnsPerRow,
        ) {
            val designs = CardDesigns.inGroup(group)
            designs.forEach { design ->
                DesignSwatch(
                    design = design,
                    selected = design.id == selectedId,
                    onClick = { onSelect(design) },
                    modifier = Modifier.weight(1f),
                )
            }
            // A short last row keeps the same swatch width instead of stretching.
            repeat((ColumnsPerRow - designs.size % ColumnsPerRow) % ColumnsPerRow) {
                Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DesignSwatch(design: CardDesign, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val name = stringResource(design.name)
    val shape = RoundedCornerShape(12.dp)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(SwatchAspect)
                .clip(shape)
                .cardDesign(design)
                .border(
                    if (selected) {
                        BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    shape,
                )
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .semantics { contentDescription = name }
                .testTag("design_${design.id}"),
            contentAlignment = Alignment.BottomStart,
        ) {
            Text(
                modifier = Modifier.padding(8.dp),
                text = "Aa",
                color = design.ink,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            modifier = Modifier.padding(top = 4.dp),
            text = name,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}
