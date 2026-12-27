package com.fernwallet.piechart.action

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.legacy.appContext
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.legacy.data.model.FromToTimeRange
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.category.LegacyCategoryIncomeWithAccountFiltersAct
import com.fernwallet.wallet.domain.action.transaction.LegacyCalcTrnsIncomeExpenseAct
import com.fernwallet.wallet.domain.action.transaction.TrnsWithRangeAndAccFiltersAct
import com.fernwallet.wallet.domain.pure.data.IncomeExpenseTransferPair
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.UUID

class PieChartTransfersTest {
    private val account = UUID.randomUUID()
    private val accounts = mockk<AccountsAct> { coEvery { this@mockk.invoke(Unit) } returns persistentListOf() }
    private val totals = mockk<LegacyCalcTrnsIncomeExpenseAct> {
        coEvery { this@mockk.invoke(any()) } returns IncomeExpenseTransferPair(
            income = BigDecimal.ZERO,
            expense = BigDecimal.ZERO,
            transferIncome = BigDecimal.TEN,
            transferExpense = BigDecimal.TEN,
        )
    }
    private val categories = mockk<CategoryRepository> { coEvery { findAll() } returns emptyList() }
    private val categoryTotals = mockk<LegacyCategoryIncomeWithAccountFiltersAct> {
        coEvery { this@mockk.invoke(any()) } returns mockk(relaxed = true)
    }

    private fun chart(transfersCount: Boolean) = runBlocking {
        PieChartAct(accounts, mockk<TrnsWithRangeAndAccFiltersAct>(), totals, categories, categoryTotals)(
            PieChartAct.Input(
                baseCurrency = "USD",
                range = FromToTimeRange(from = null, to = null),
                type = TransactionType.EXPENSE,
                accountIdFilterList = listOf(account),
                treatTransferAsIncExp = transfersCount,
                existingTransactions = listOf(
                    Transaction(accountId = account, type = TransactionType.TRANSFER, amount = BigDecimal.TEN)
                ),
            )
        )
    }

    // The action names its transfers slice from the app's resources, which a JVM test has none of.
    @Before
    fun setUp() {
        appContext = mockk { every { getString(any(), *anyVararg()) } returns "Transfers" }
    }

    @Test
    fun `the slices add up to the total whether or not transfers count`() {
        listOf(false, true).forEach { transfersCount ->
            val output = chart(transfersCount)
            output.categoryAmounts.sumOf { it.amount } shouldBe output.totalAmount
            output.totalAmount shouldBe if (transfersCount) 10.0 else 0.0
        }
    }
}
