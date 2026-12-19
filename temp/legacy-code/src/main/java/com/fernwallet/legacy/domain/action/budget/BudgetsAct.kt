package com.fernwallet.wallet.domain.action.budget

import com.fernwallet.data.db.dao.read.BudgetDao
import com.fernwallet.frp.action.FPAction
import com.fernwallet.frp.action.thenMap
import com.fernwallet.frp.then
import com.fernwallet.legacy.datamodel.Budget
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import javax.inject.Inject

class BudgetsAct @Inject constructor(
    private val budgetDao: BudgetDao
) : FPAction<Unit, ImmutableList<Budget>>() {
    override suspend fun Unit.compose(): suspend () -> ImmutableList<Budget> = suspend {
        budgetDao.findAll()
    } thenMap { it.toLegacyDomain() } then { it.toImmutableList() }
}
