package com.fernwallet.wallet.ui.theme.modal

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.l1_buildingBlocks.DividerW
import com.fernwallet.design.l1_buildingBlocks.FernText
import com.fernwallet.design.l1_buildingBlocks.SpacerHor
import com.fernwallet.design.l1_buildingBlocks.SpacerVer
import com.fernwallet.design.utils.thenIf
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.utils.bottomInsetPadding
import com.fernwallet.legacy.utils.hideKeyboard
import com.fernwallet.legacy.utils.onScreenStart
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.Fern
import com.fernwallet.wallet.ui.theme.components.ItemIconS
import com.fernwallet.wallet.ui.theme.dynamicContrast
import java.util.UUID

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
private const val ICON_PICKER_ICONS_PER_ROW = 5

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Suppress("ParameterNaming")
@Composable
fun BoxWithConstraintsScope.ChooseIconModal(
    visible: Boolean,
    initialIcon: String?,
    color: Color,

    id: UUID = UUID.randomUUID(),

    dismiss: () -> Unit,
    onIconChosen: (String?) -> Unit
) {
    var selectedIcon by remember(id) {
        mutableStateOf(initialIcon)
    }
    var searchOpen by remember(id) { mutableStateOf(false) }
    var query by remember(id) { mutableStateOf("") }
    val searchBackId = remember(id) { UUID.randomUUID() }
    val view = LocalView.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime

    // A closed modal starts over: the next time it opens it shows the categories.
    LaunchedEffect(visible) {
        if (!visible) {
            searchOpen = false
            query = ""
        }
    }

    // Back and picking a result both end the search: the keyboard goes, the query is dropped and the categories
    // (where the user left them) and the Save row are back.
    val closeSearch = {
        hideKeyboard(view)
        query = ""
        searchOpen = false
    }

    // Registered after the modal's own back handling, so it runs first: the keyboard, then the search bar.
    AddModalBackHandling(modalId = searchBackId, visible = visible && searchOpen) {
        when (searchBackStep(keyboardVisible = ime.getBottom(density) > 0)) {
            SearchBackStep.HideKeyboard -> hideKeyboard(view)
            SearchBackStep.Collapse -> closeSearch()
        }
    }

    FernModal(
        id = id,
        visible = visible,
        dismiss = dismiss,
        scrollState = null,
        includeActionsRowPadding = false,
        shiftIfKeyboardShown = false, // the picker keeps its search bar above the keyboard itself
        showActions = !searchOpen,
        PrimaryAction = {
            ModalSave(
                modifier = Modifier.testTag("choose_icon_save")
            ) {
                onIconChosen(selectedIcon)
                dismiss()
            }
        }
    ) {
        onScreenStart {
            hideKeyboard(view)
        }

        IconPicker(
            selectedIcon = selectedIcon,
            color = color,
            searchOpen = searchOpen,
            query = query,
            onSearchOpen = { searchOpen = true },
            onQueryChange = { query = it },
            onIconSelected = { selectedIcon = it },
            onResultSelected = {
                selectedIcon = it
                closeSearch()
            },
        )
    }
}

/** The categories as rows of icons, built once: the catalogue never changes while the app runs. */
private val BROWSE_SECTIONS: List<Pair<IconCategory, List<List<IconEntry>>>> by lazy {
    ICON_CATEGORIES.mapIndexedNotNull { index, category ->
        val icons = ICON_CATALOG.filter { it.category == index }
        if (icons.isEmpty()) null else category to icons.chunked(ICON_PICKER_ICONS_PER_ROW)
    }
}

/**
 * The picker: the categories, or while the search bar is open and has a query the matching icons, with the search
 * button or bar over the bottom edge. The scroll position of the categories lives in [browseState], so closing
 * the search brings back the categories where they were.
 */
@Composable
fun IconPicker(
    selectedIcon: String?,
    color: Color,
    searchOpen: Boolean,
    query: String,
    onSearchOpen: () -> Unit,
    onQueryChange: (String) -> Unit,
    onIconSelected: (String) -> Unit,
    onResultSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    browseState: LazyListState = rememberLazyListState(),
) {
    val progress = remember { Animatable(if (searchOpen) 1f else 0f) }
    LaunchedEffect(searchOpen) { progress.animateSearch(searchOpen) }
    val actionsRowHeight = modalPreviewActionRowHeight()
    val context = LocalContext.current
    val language = LocalConfiguration.current.locales.toLanguageTags()
    val index = remember(language) { localizedIconIndex(context) }
    val results = remember(query, index) { index.search(query) }
    val searching = searchOpen && normalizeSearch(query).isNotEmpty()

    // Stops above the navigation bar and the keyboard, read while laying out so the keyboard's own animation
    // moves the bar every frame without recomposing anything.
    Box(
        modifier = modifier
            .fillMaxSize()
            .bottomInsetPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
    ) {
        if (searching) {
            SearchResults(
                results = results,
                selectedIcon = selectedIcon,
                color = color,
                clearance = { searchPillClearance(actionsRowHeight, progress.value) },
                onIconSelected = onResultSelected,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = browseState
            ) {
                item {
                    Spacer(Modifier.height(32.dp))

                    ModalTitle(text = stringResource(R.string.choose_icon))

                    Spacer(Modifier.height(4.dp))
                }

                BROWSE_SECTIONS.forEachIndexed { index, (category, rows) ->
                    item(key = "section_$index") {
                        Section(title = category.title)
                    }
                    items(rows, key = { it.first().id }) { row ->
                        IconsRow(
                            icons = row,
                            selectedIcon = selectedIcon,
                            color = color,
                            onIconSelected = onIconSelected
                        )

                        Spacer(Modifier.height(16.dp))
                    }
                }

                item {
                    EndClearance { searchPillClearance(actionsRowHeight, progress.value) }
                }
            }
        }

        IconSearchPill(
            modifier = Modifier.align(Alignment.BottomEnd),
            expanded = searchOpen,
            progress = progress,
            query = query,
            onQueryChange = onQueryChange,
            onExpand = onSearchOpen,
            actionsRowHeight = actionsRowHeight,
        )
    }
}

/** Matches best-first from the bottom up, so a short list stays next to the search bar. */
@Composable
private fun SearchResults(
    results: List<IconEntry>,
    selectedIcon: String?,
    color: Color,
    clearance: () -> Dp,
    onIconSelected: (String) -> Unit,
) {
    if (results.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                modifier = Modifier
                    .testTag("icon_search_empty")
                    .semantics { liveRegion = LiveRegionMode.Polite },
                text = stringResource(R.string.no_matching_icons),
                style = UI.typo.b2.style(color = UI.colors.gray)
            )
            EndClearance(clearance)
        }
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("icon_search_results"),
        reverseLayout = true
    ) {
        item { EndClearance(clearance) }
        items(results.chunked(ICON_PICKER_ICONS_PER_ROW), key = { it.first().id }) { row ->
            IconsRow(icons = row, selectedIcon = selectedIcon, color = color, onIconSelected = onIconSelected)

            Spacer(Modifier.height(16.dp))
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Free space at the end of a list for the search pill; its height is read while laying out. */
@Composable
private fun EndClearance(height: () -> Dp) {
    Spacer(
        Modifier.layout { measurable, constraints ->
            val px = height().roundToPx()
            val placeable = measurable.measure(constraints.copy(minHeight = px, maxHeight = px))
            layout(placeable.width, px) { placeable.place(0, 0) }
        }
    )
}

@Composable
@Suppress("ParameterNaming")
private fun IconsRow(
    icons: List<IconEntry>,
    selectedIcon: String?,
    color: Color,

    onIconSelected: (String) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(24.dp))

        for ((index, icon) in icons.withIndex()) {
            Icon(
                icon = icon,
                selected = selectedIcon == icon.id,
                color = color
            ) {
                onIconSelected(icon.id)
            }

            if (index < icons.lastIndex && icons.size >= 5) {
                Spacer(Modifier.weight(1f))
            } else {
                Spacer(Modifier.width(20.dp))
            }
        }

        Spacer(Modifier.width(24.dp))
    }
}

@Composable
private fun Icon(
    icon: IconEntry,
    selected: Boolean,
    color: Color,

    onClick: () -> Unit,
) {
    ItemIconS(
        modifier = Modifier
            .clip(CircleShape)
            .border(2.dp, if (selected) color else UI.colors.medium, CircleShape)
            .thenIf(selected) {
                background(color, CircleShape)
            }
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = icon.label }
            .padding(all = 8.dp)
            .testTag(icon.id),
        iconName = icon.id,
        tint = if (selected) color.dynamicContrast() else UI.colors.mediumInverse
    )
}

@Composable
private fun Section(
    title: String
) {
    SpacerVer(height = 20.dp)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DividerW()

        SpacerHor(width = 16.dp)

        FernText(
            text = title,
            typo = UI.typo.b1.style(
                color = UI.colors.pureInverse,
            )
        )

        SpacerHor(width = 16.dp)

        DividerW()
    }

    SpacerVer(height = 20.dp)
}

@Preview
@Composable
private fun ChooseIconModal() {
    FernWalletPreview {
        ChooseIconModal(
            visible = true,
            initialIcon = "gift",
            color = Fern,
            dismiss = {}
        ) {
        }
    }
}
