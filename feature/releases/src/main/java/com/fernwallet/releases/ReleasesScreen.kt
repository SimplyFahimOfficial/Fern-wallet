package com.fernwallet.releases

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.ui.component.FernTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What changed in each version: the CHANGELOG.md bundled into the app. Nothing is downloaded. */
@Composable
fun ReleasesScreenImpl(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lines by produceState(initialValue = emptyList<ChangelogLine>()) {
        value = withContext(Dispatchers.IO) {
            // Bundled at build time, so only a broken build lacks it; then the list stays empty.
            runCatching { context.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() } }
                .map(::parseChangelog)
                .getOrDefault(emptyList())
        }
    }
    val browser = LocalUriHandler.current
    val nav = navigation()
    Scaffold(
        modifier = modifier,
        topBar = {
            FernTopBar(title = stringResource(R.string.releases), onBack = { nav.back() })
        },
        floatingActionButton = {
            // Only on the user's request, in their browser: Fern itself never connects.
            FloatingActionButton(
                onClick = { browser.openUri(com.fernwallet.base.links.FernLinks.RELEASES) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(painter = painterResource(id = R.drawable.github_logo), contentDescription = "GitHub")
            }
        },
    ) { innerPadding ->
        LazyColumn(modifier = Modifier.padding(horizontal = 16.dp), contentPadding = innerPadding) {
            items(lines) { ChangelogText(it) }
        }
    }
}

@Composable
private fun ChangelogText(line: ChangelogLine) {
    when (line) {
        is ChangelogLine.Heading -> Text(
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
            text = line.text,
            style = if (line.level <= 2) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        is ChangelogLine.Bullet -> Text(modifier = Modifier.padding(vertical = 2.dp), text = "• ${line.text}")
        is ChangelogLine.Paragraph -> Text(modifier = Modifier.padding(vertical = 4.dp), text = line.text)
    }
}
