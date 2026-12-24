package com.fernwallet.categories

import com.fernwallet.wallet.domain.data.SortOrder
import com.fernwallet.wallet.ui.theme.modal.edit.CategoryModalData
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

data class CategoriesScreenState(
    val baseCurrency: String = "",
    val categories: ImmutableList<CategoryData> = persistentListOf(),
    val reorderModalVisible: Boolean = false,
    val categoryModalData: CategoryModalData? = null,
    val sortModalVisible: Boolean = false,
    val sortOrderItems: ImmutableList<SortOrder> = SortOrder.values().toList().toImmutableList(),
    val sortOrder: SortOrder = SortOrder.DEFAULT,
    val compactCategoriesModeEnabled: Boolean,
    val showCategorySearchBar: Boolean,
    /** False until the categories were read, so an empty list isn't shown as "nothing here" while loading. */
    val loaded: Boolean,
    /** Whether there are any categories at all, whatever the search shows: "none yet" versus "no match". */
    val hasCategories: Boolean,
    /** Account currencies without an exchange rate: their amounts are left out of the totals (FIN-03). */
    val missingRates: ImmutableList<String> = persistentListOf(),
)
