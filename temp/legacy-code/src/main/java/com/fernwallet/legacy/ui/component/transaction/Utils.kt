package com.fernwallet.legacy.ui.component.transaction

import androidx.compose.runtime.Composable
import com.fernwallet.data.model.Category
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.fernWalletCtx
import java.util.UUID

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun category(
    categoryId: UUID?,
    categories: List<Category>
): Category? {
    val targetId = categoryId ?: return null
    return fernWalletCtx().categoryMap[targetId] ?: categories.find { it.id.value == targetId }
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun account(
    accountId: UUID?,
    accounts: List<Account>
): Account? {
    val targetId = accountId ?: return null
    return fernWalletCtx().accountMap[targetId] ?: accounts.find { it.id == targetId }
}
