package com.fernwallet.ui.logo

import com.fernwallet.design.system.motion.FernMotion
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import com.fernwallet.ui.sheet.FernSheet
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.fernwallet.ui.R

private val ListMaxHeight = 440.dp
private const val SuggestionCount = 12

/**
 * Search and choose a bank or financial service from the whole catalogue, worldwide. It opens on a short list for the
 * device's country; a search covers every name, abbreviation, alias and country, and "browse all" lists everything
 * under its country, the device's first. The list scrolls on its own and shows only what is on screen.
 *
 * @param onNotListed called with the typed text when the bank is not in the catalogue; null hides the option.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BankSelectorSheet(
    onSelect: (LogoSpec) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onNotListed: ((String) -> Unit)? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val deviceCountry = locale.country.takeIf { it.isNotBlank() }
    var query by remember { mutableStateOf("") }
    var browseAll by remember { mutableStateOf(false) }
    val results = remember(query, locale) { BankCatalog.search(query, locale) }
    val suggestions = remember(deviceCountry) { BankCatalog.suggestions(deviceCountry, SuggestionCount) }
    val groups = remember(deviceCountry, locale) { BankCatalog.grouped(deviceCountry, locale) }
    val searching = query.isNotBlank()

    FernSheet(
        modifier = modifier,
        onDismissRequest = onDismiss,
    ) {
        Column(Modifier.padding(horizontal = 16.dp).testTag("bank_sheet")) {
            Text(
                modifier = Modifier.semantics { heading() },
                text = stringResource(R.string.bank_selector_title),
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedTextField(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("bank_search"),
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = {
                    AnimatedVisibility(
                        visible = searching,
                        enter = fadeIn(FernMotion.standard(FernMotion.Duration.Short)) + scaleIn(initialScale = 0.6f),
                        exit = fadeOut(FernMotion.standard(FernMotion.Duration.Short)) + scaleOut(targetScale = 0.6f),
                    ) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                painterResource(R.drawable.ic_outline_clear_24),
                                contentDescription = stringResource(R.string.bank_selector_clear),
                            )
                        }
                    }
                },
                placeholder = { Text(stringResource(R.string.bank_selector_search)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { results.firstOrNull()?.let(onSelect) }),
            )
            if (!searching) {
                TextButton(onClick = { browseAll = !browseAll }, modifier = Modifier.testTag("bank_browse_all")) {
                    Text(
                        stringResource(
                            if (browseAll) R.string.bank_selector_hide_all else R.string.bank_selector_browse_all
                        )
                    )
                }
            }
            BankList(
                modifier = Modifier.weight(1f, fill = false),
                searching = searching,
                query = query,
                results = results,
                suggestions = suggestions,
                groups = groups,
                browseAll = browseAll,
                onSelect = onSelect,
            )
            if (onNotListed != null) {
                TextButton(onClick = { onNotListed(query.trim()) }, modifier = Modifier.testTag("bank_not_listed")) {
                    Text(stringResource(R.string.bank_selector_not_listed))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
@Suppress("LongParameterList")
private fun BankList(
    searching: Boolean,
    query: String,
    results: List<LogoSpec>,
    suggestions: List<LogoSpec>,
    groups: List<Pair<String?, List<LogoSpec>>>,
    browseAll: Boolean,
    onSelect: (LogoSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth().heightIn(max = ListMaxHeight).testTag("bank_list"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        when {
            searching -> {
                if (results.isEmpty()) {
                    item(key = "none") {
                        Text(
                            modifier = Modifier.padding(vertical = 16.dp),
                            text = stringResource(R.string.bank_selector_no_results, query.trim()),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                items(results, key = { it.id }) { BankRow(it, onSelect) }
            }

            browseAll -> groups.forEach { (country, banks) ->
                stickyHeader(key = "group_${country ?: "global"}") {
                    GroupHeader(
                        country?.let { BankCatalog.countryName(it) } ?: stringResource(R.string.bank_region_global)
                    )
                }
                items(banks, key = { it.id }) { BankRow(it, onSelect) }
            }

            else -> {
                item(key = "suggested") { GroupHeader(stringResource(R.string.bank_selector_suggested)) }
                items(suggestions, key = { it.id }) { BankRow(it, onSelect) }
            }
        }
    }
}

@Composable
private fun GroupHeader(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Text(
            modifier = Modifier.padding(vertical = 8.dp).semantics { heading() },
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BankRow(spec: LogoSpec, onSelect: (LogoSpec) -> Unit) {
    val country = spec.country?.let { BankCatalog.countryName(it) } ?: stringResource(R.string.bank_region_global)
    val kind = spec.kind?.let { stringResource(it.label) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onSelect(spec) }
            .padding(vertical = 8.dp)
            .testTag("bank_${spec.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountLogo(
            logoKey = spec.id,
            customLogoPath = null,
            name = spec.name,
            color = MaterialTheme.colorScheme.primary,
            size = 40.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(spec.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                text = listOfNotNull(country, kind).joinToString(" \u00B7 "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
