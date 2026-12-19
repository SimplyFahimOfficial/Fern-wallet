package com.fernwallet.wallet.domain.action.viewmodel.home

import com.fernwallet.data.model.Category
import com.fernwallet.frp.action.FPAction
import com.fernwallet.legacy.FernWalletCtx
import javax.inject.Inject

class UpdateCategoriesCacheAct @Inject constructor(
    private val fernWalletCtx: FernWalletCtx
) : FPAction<List<Category>, List<Category>>() {
    override suspend fun List<Category>.compose(): suspend () -> List<Category> = suspend {
        val categories = this

        fernWalletCtx.categoryMap.clear()
        fernWalletCtx.categoryMap.putAll(categories.map { it.id.value to it })

        categories
    }
}
