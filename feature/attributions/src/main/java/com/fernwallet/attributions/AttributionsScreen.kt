package com.fernwallet.attributions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.navigation.FernPreview
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R
import com.fernwallet.ui.component.FernTopBar
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Composable
fun AttributionsScreenImpl(
    viewModel: AttributionsViewModel = screenScopedViewModel()
) {
    val uiState = viewModel.uiState()

    AttributionsUI(uiState = uiState)
}

@Composable
private fun AttributionsUI(
    uiState: AttributionsState
) {
    val nav = navigation()

    Scaffold(
        topBar = {
            FernTopBar(
                title = stringResource(R.string.attributions),
                onBack = { nav.back() },
            )
        },
        content = {
            AttributionsContent(paddingValues = it, attributionItems = uiState.attributionItems)
        }
    )
}

@Composable
private fun AttributionsContent(
    paddingValues: PaddingValues,
    attributionItems: ImmutableList<AttributionItem>
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(attributionItems) { attributionItem ->
            AttributionLayout(attributionItem)
        }
    }
}

@Composable
private fun AttributionLayout(
    attributionItem: AttributionItem
) {
    when (attributionItem) {
        is AttributionItem.Attribution -> {
            AttributionCard(attribution = attributionItem)
        }

        is AttributionItem.Divider -> {
            Spacer(modifier = Modifier.height(12.dp))
            AttributionsSectionDivider(text = attributionItem.sectionName)
        }
    }
}

@Composable
private fun AttributionCard(attribution: AttributionItem.Attribution) {
    val browser = LocalUriHandler.current

    Card(
        shape = RoundedCornerShape(12.dp),
        onClick = {
            browser.openUri(attribution.link)
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = attribution.name
            )
        }
    }
}

@Composable
private fun AttributionsSectionDivider(
    text: String
) {
    Text(
        modifier = Modifier.padding(start = 12.dp),
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.tertiary
    )
}

@Preview
@Composable
private fun AttributionsUIPreview(isDark: Boolean = false) {
    val attributionItems = persistentListOf<AttributionItem>(
        AttributionItem.Divider(sectionName = stringResource(R.string.icons)),
        AttributionItem.Attribution(name = "iconsax", link = "https://iconsax.io"),
        AttributionItem.Attribution(
            name = "Material Symbols Google",
            link = "https://fonts.google.com/icons"
        ),
        AttributionItem.Attribution(
            name = "coolicons",
            link = "https://github.com/krystonschwarze/coolicons"
        ),
        AttributionItem.Divider(sectionName = stringResource(R.string.fonts)),
        AttributionItem.Attribution(
            name = "Open Sans",
            link = "https://fonts.google.com/specimen/Open+Sans"
        ),
        AttributionItem.Attribution(
            name = "Raleway",
            link = "https://fonts.google.com/specimen/Raleway?query=raleway"
        ),
        AttributionItem.Attribution(
            name = "Nunito Sans",
            link = "https://fonts.google.com/specimen/Nunito+Sans?query=nunito"
        )
    )

    FernPreview(isDark) {
        AttributionsUI(uiState = AttributionsState(attributionItems))
    }
}

/** For screenshot testing */
@Composable
fun AttributionScreenUiTest(isDark: Boolean) {
    AttributionsUIPreview(isDark)
}