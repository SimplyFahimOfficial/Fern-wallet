package com.fernwallet.wallet.ui.theme.modal

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.font.FontWeight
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
import com.fernwallet.ui.logo.AccountLogo
import com.fernwallet.ui.logo.Logos
import com.fernwallet.wallet.ui.theme.Fern
import com.fernwallet.wallet.ui.theme.components.FernIcon
import com.fernwallet.wallet.ui.theme.components.ItemIconS
import com.fernwallet.wallet.ui.theme.dynamicContrast
import java.util.UUID

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
private const val ICON_PICKER_ICONS_PER_ROW = 5

// The picker opens over category, loan and account editors, whose own close and save row is above a default sheet.
private const val PickerModalLayer = DefaultModalLayer + 200f

/** The icon picker of the category and loan editors: icons only, and the chosen icon's ID. */
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Suppress("ParameterNaming")
@Composable
fun BoxWithConstraintsScope.ChooseIconModal(
    visible: Boolean,
    initialIcon: String?,
    color: Color,

    id: UUID? = null,

    dismiss: () -> Unit,
    onIconChosen: (String?) -> Unit
) {
    IconLogoPickerModal(
        visible = visible,
        initial = initialIcon?.let { PickerSelection.Icon(it) },
        color = color,
        logos = null,
        id = id,
        dismiss = dismiss,
    ) { chosen -> onIconChosen((chosen as? PickerSelection.Icon)?.id) }
}

/**
 * The one picker for icons and logos: every icon in its category, the registry's logos where the editor can keep
 * one ([logos]; the account editor), a custom image, and a search over all of it. Category and loan editors pass no
 * [logos] and get the icons.
 */
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Suppress("ParameterNaming", "LongMethod", "LongParameterList", "ComposeModifierMissing")
@Composable
fun BoxWithConstraintsScope.IconLogoPickerModal(
    visible: Boolean,
    initial: PickerSelection?,
    color: Color,
    logos: LogoOptions?,
    dismiss: () -> Unit,

    id: UUID? = null,

    onChosen: (PickerSelection?) -> Unit
) {
    // A caller that passes no ID would otherwise get a new one whenever it recomposes, and with it a picker that
    // forgets its selection and closes its search the moment the editor underneath redraws.
    val modalId = id ?: remember { UUID.randomUUID() }
    val latestInitial by rememberUpdatedState(initial)
    var selection by remember { mutableStateOf(initial) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val searchBackId = remember { UUID.randomUUID() }
    val view = LocalView.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime

    // Every opening starts from what the editor has; a closed picker also drops its search.
    LaunchedEffect(visible) {
        if (visible) selection = latestInitial
        searchOpen = false
        query = ""
    }

    // The editor imported an image (it becomes the choice) or the user removed it (back to what was there).
    val customImage = logos?.customImagePath
    val fallback = logos?.fallback
    LaunchedEffect(customImage) {
        if (customImage != null) {
            selection = PickerSelection.CustomImage(customImage)
        } else if (selection is PickerSelection.CustomImage) {
            selection = fallback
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
        id = modalId,
        visible = visible,
        dismiss = dismiss,
        scrollState = null,
        includeActionsRowPadding = false,
        shiftIfKeyboardShown = false, // the picker keeps its search bar above the keyboard itself
        showActions = !searchOpen,
        layer = PickerModalLayer,
        PrimaryAction = {
            ModalSave(
                modifier = Modifier.testTag("choose_icon_save")
            ) {
                onChosen(selection)
                dismiss()
            }
        }
    ) {
        onScreenStart {
            hideKeyboard(view)
        }

        IconPicker(
            selection = selection,
            color = color,
            logos = logos,
            searchOpen = searchOpen,
            query = query,
            onSearchOpen = { searchOpen = true },
            onQueryChange = { query = it },
            onSelected = { selection = it },
            onResultSelected = {
                selection = it
                closeSearch()
            },
        )
    }
}

private fun pickerEntries(withLogos: Boolean): List<IconEntry> =
    if (withLogos) ICON_CATALOG + LOGO_ENTRIES else ICON_CATALOG

/** The categories as rows of entries: icons first, then the logos of the category. */
private fun browseSections(entries: List<IconEntry>): List<Pair<IconCategory, List<List<IconEntry>>>> =
    ICON_CATEGORIES.mapIndexedNotNull { index, category ->
        val inCategory = entries.filter { it.category == index && !it.isSearchOnly() }
        if (inCategory.isEmpty()) null else category to inCategory.chunked(ICON_PICKER_ICONS_PER_ROW)
    }

private val ICON_SECTIONS by lazy { browseSections(pickerEntries(withLogos = false)) }
private val ICON_AND_LOGO_SECTIONS by lazy { browseSections(pickerEntries(withLogos = true)) }

/**
 * The picker: the categories, or while the search bar is open and has a query the matching entries, with the search
 * button or bar over the bottom edge. The scroll position of the categories lives in [browseState], so closing
 * the search brings back the categories where they were; the results always start at the best match.
 */
@Composable
fun IconPicker(
    selection: PickerSelection?,
    color: Color,
    searchOpen: Boolean,
    query: String,
    onSearchOpen: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSelected: (PickerSelection) -> Unit,
    onResultSelected: (PickerSelection) -> Unit,
    modifier: Modifier = Modifier,
    logos: LogoOptions? = null,
    browseState: LazyListState = rememberLazyListState(),
) {
    val progress = remember { Animatable(if (searchOpen) 1f else 0f) }
    LaunchedEffect(searchOpen) { progress.animateSearch(searchOpen) }
    val actionsRowHeight = modalPreviewActionRowHeight()
    val context = LocalContext.current
    val language = LocalConfiguration.current.locales.toLanguageTags()
    val withLogos = logos != null
    val index = remember(language, withLogos) { localizedIconIndex(context, pickerEntries(withLogos)) }
    val normalizedQuery = normalizeSearch(query)
    val results = remember(normalizedQuery, index) { index.search(normalizedQuery) }
    val searching = searchOpen && normalizedQuery.isNotEmpty()
    val sections = if (withLogos) ICON_AND_LOGO_SECTIONS else ICON_SECTIONS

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
                resultsKey = normalizedQuery,
                selection = selection,
                color = color,
                logos = logos,
                clearance = { searchPillClearance(actionsRowHeight, progress.value) },
                onSelected = onResultSelected,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("picker_categories"),
                state = browseState
            ) {
                item {
                    Spacer(Modifier.height(32.dp))

                    ModalTitle(text = stringResource(R.string.choose_icon))

                    Spacer(Modifier.height(4.dp))
                }

                if (logos != null) {
                    item(key = "custom") {
                        CustomImageSection(logos = logos, selection = selection, color = color, onSelected = onSelected)
                    }
                }

                sections.forEachIndexed { sectionIndex, (category, rows) ->
                    item(key = "section_$sectionIndex") {
                        Section(title = category.title)
                    }
                    items(rows, key = { it.first().id }) { row ->
                        EntriesRow(
                            entries = row,
                            selection = selection,
                            color = color,
                            logos = logos,
                            onSelected = onSelected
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
    resultsKey: String,
    selection: PickerSelection?,
    color: Color,
    logos: LogoOptions?,
    clearance: () -> Dp,
    onSelected: (PickerSelection) -> Unit,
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
    // A new query is a new list: its best matches are at the bottom, next to the bar, wherever the last one was
    // scrolled to.
    val listState = remember(resultsKey) { LazyListState() }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("icon_search_results"),
        state = listState,
        reverseLayout = true
    ) {
        item { EndClearance(clearance) }
        items(results.chunked(ICON_PICKER_ICONS_PER_ROW), key = { it.first().id }) { row ->
            EntriesRow(entries = row, selection = selection, color = color, logos = logos, onSelected = onSelected)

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

private fun IconEntry.selectionValue(): PickerSelection = logoKey()?.let { PickerSelection.Logo(it) }
    ?: PickerSelection.Icon(id)

private fun PickerSelection?.isEntry(entry: IconEntry): Boolean = when (this) {
    is PickerSelection.Icon -> entry.logoKey() == null && id == entry.id
    is PickerSelection.Logo -> entry.logoKey() == key
    else -> false
}

@Composable
@Suppress("ParameterNaming")
private fun EntriesRow(
    entries: List<IconEntry>,
    selection: PickerSelection?,
    color: Color,
    logos: LogoOptions?,

    onSelected: (PickerSelection) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(24.dp))

        for ((index, entry) in entries.withIndex()) {
            val selected = selection.isEntry(entry)
            val logoKey = entry.logoKey()
            if (logoKey != null) {
                LogoCell(
                    entry = entry,
                    logoKey = logoKey,
                    accountName = logos?.accountName.orEmpty(),
                    selected = selected,
                    color = color,
                ) { onSelected(entry.selectionValue()) }
            } else {
                Icon(icon = entry, selected = selected, color = color) { onSelected(entry.selectionValue()) }
            }

            if (index < entries.lastIndex && entries.size >= 5) {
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

/** A logo in the same 48 dp ring as an icon; the chosen one gets the colour as a thicker ring. */
@Composable
private fun LogoCell(
    entry: IconEntry,
    logoKey: String,
    accountName: String,
    selected: Boolean,
    color: Color,

    onClick: () -> Unit,
) {
    RingCell(
        selected = selected,
        color = color,
        label = entry.label,
        tag = entry.id,
        onClick = onClick,
    ) {
        AccountLogo(logoKey = logoKey, customLogoPath = null, name = accountName, color = color, size = LOGO_SIZE)
    }
}

private val RING_SIZE = 48.dp
private val LOGO_SIZE = 38.dp

@Composable
private fun RingCell(
    selected: Boolean,
    color: Color,
    label: String,
    tag: String,
    onClick: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(RING_SIZE)
            .clip(CircleShape)
            .border(if (selected) 3.dp else 2.dp, if (selected) color else UI.colors.medium, CircleShape)
            .then(
                if (onClick != null) {
                    Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .semantics { contentDescription = label }
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * First in the account editor's picker: the account's own image (choose, preview, replace, remove) and its initials.
 * The image keeps its colours, transparency and shape; the editor imports and stores it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomImageSection(
    logos: LogoOptions,
    selection: PickerSelection?,
    color: Color,
    onSelected: (PickerSelection) -> Unit,
) {
    Column {
        val path = logos.customImagePath
        val customLabel = stringResource(R.string.picker_custom_image)
        Section(title = customLabel)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                RingCell(
                    selected = selection is PickerSelection.CustomImage,
                    color = color,
                    label = if (path != null) customLabel else stringResource(R.string.picker_choose_image),
                    tag = "picker_custom_image",
                    onClick = {
                        if (path != null) onSelected(PickerSelection.CustomImage(path)) else logos.onPickImage?.invoke()
                    },
                ) {
                    if (path != null) {
                        AccountLogo(
                            logoKey = null,
                            customLogoPath = path,
                            name = logos.accountName,
                            color = color,
                            size = LOGO_SIZE
                        )
                    } else {
                        FernIcon(icon = R.drawable.ic_vue_media_image, modifier = Modifier.size(24.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                FernText(
                    text = if (path != null) customLabel else stringResource(R.string.picker_choose_image),
                    typo = UI.typo.c.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Normal)
                )
            }

            Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                RingCell(
                    selected = selection == PickerSelection.Initials,
                    color = color,
                    label = stringResource(R.string.picker_initials),
                    tag = "picker_initials",
                    onClick = { onSelected(PickerSelection.Initials) },
                ) {
                    AccountLogo(
                        logoKey = Logos.InitialsKey,
                        customLogoPath = null,
                        name = logos.accountName,
                        color = color,
                        size = LOGO_SIZE
                    )
                }
                Spacer(Modifier.height(4.dp))
                FernText(
                    text = stringResource(R.string.picker_initials),
                    typo = UI.typo.c.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Normal)
                )
            }
        }

        if (path != null || logos.onImportUrl != null) {
            Spacer(Modifier.height(8.dp))
            // Up to three buttons: they wrap on a narrow screen instead of running off its edge.
            FlowRow(
                modifier = Modifier.padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (path != null) {
                    ImageAction(R.string.picker_replace_image, "picker_replace_image") { logos.onPickImage?.invoke() }
                }
                logos.onImportUrl?.let { ImageAction(R.string.logo_import_url, "picker_import_url", it) }
                if (path != null) {
                    ImageAction(R.string.picker_remove_image, "picker_remove_image") { logos.onRemoveImage() }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** A text button of at least 48 dp height. */
@Composable
private fun ImageAction(@StringRes text: Int, tag: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(UI.shapes.rFull)
            .border(2.dp, UI.colors.medium, UI.shapes.rFull)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        FernText(text = stringResource(text), typo = UI.typo.b2.style(color = UI.colors.pureInverse))
    }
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
