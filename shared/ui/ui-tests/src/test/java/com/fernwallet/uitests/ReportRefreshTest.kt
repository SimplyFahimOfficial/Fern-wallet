@file:Suppress("MaximumLineLength", "MaxLineLength", "LongParameterList")

package com.fernwallet.uitests

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.appContext
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.domain.insights.InsightsUseCase
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.reports.ReportViewModel
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.settings.BaseCurrencyAct
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** NEW-03: the card at the top of Reports is read again after a committed change or an Undo, not only on opening. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ReportRefreshTest {
    private val dispatcher = StandardTestDispatcher()
    private val observer = DataObserver()
    private val insights = mockk<InsightsUseCase>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        appContext = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = ReportViewModel(
        plannedPaymentsLogic = mockk(relaxed = true),
        transactionRepository = mockk(relaxed = true),
        fernContext = mockk<FernWalletCtx> { every { startDayOfMonth } returns 1 },
        accountsAct = mockk<AccountsAct> { coEvery { this@mockk(Unit) } returns persistentListOf() },
        missingExchangeRatesAct = mockk(relaxed = true),
        categoryRepository = mockk(relaxed = true),
        trnsWithDateDivsAct = mockk(relaxed = true),
        calcTrnsIncomeExpenseAct = mockk(relaxed = true),
        baseCurrencyAct = mockk<BaseCurrencyAct> { coEvery { this@mockk(Unit) } returns "USD" },
        transactionMapper = mockk(relaxed = true),
        tagRepository = mockk(relaxed = true),
        amountContextLoader = mockk(relaxed = true),
        savedFilterStore = mockk(relaxed = true),
        insightsUseCase = insights,
        shouldHideBalanceAct = mockk(relaxed = true),
        bulkActions = mockk(relaxed = true),
        dataObserver = observer,
        exportCsvUseCase = mockk(relaxed = true),
        timeProvider = mockk(relaxed = true),
        timeConverter = mockk(relaxed = true),
        toaster = mockk(relaxed = true),
    )

    @Test
    fun `a committed change or an Undo reads the insights card again`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent() // listening

        observer.post(DataWriteEvent.TransactionsChanged)
        runCurrent()

        coVerify(timeout = 5_000, exactly = 1) { insights.load(any(), any(), any()) }
        observer.post(DataWriteEvent.AllDataChange)
        runCurrent()
        coVerify(timeout = 5_000, exactly = 2) { insights.load(any(), any(), any()) }
        vm.hashCode() // keep the ViewModel (and its collector) alive until here
    }

    @Test
    fun `other writes leave the card alone`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()

        observer.post(DataWriteEvent.SaveTags(emptyList()))
        runCurrent()

        coVerify(exactly = 0) { insights.load(any(), any(), any()) }
        vm.hashCode()
    }
}
