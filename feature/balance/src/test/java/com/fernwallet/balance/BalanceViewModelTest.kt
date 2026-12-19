@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.balance

import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.domain.insights.CategoryComparison
import com.fernwallet.domain.insights.InsightsResult
import com.fernwallet.domain.insights.InsightsSpan
import com.fernwallet.domain.insights.InsightsUseCase
import com.fernwallet.domain.insights.TrendPoint
import com.fernwallet.domain.insights.TrendSeries
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.wallet.domain.action.settings.BaseCurrencyAct
import com.fernwallet.wallet.domain.action.viewmodel.home.ShouldHideBalanceAct
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class BalanceViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val useCase = mockk<InsightsUseCase>()
    private lateinit var viewModel: BalanceViewModel

    private fun result(vararg net: Int) = InsightsResult(
        baseCurrency = "USD",
        series = TrendSeries(
            points = net.mapIndexed { i, value ->
                TrendPoint(
                    MonthBucket(i, Instant.ofEpochSecond(i * 100L), Instant.ofEpochSecond(i * 100L + 100)),
                    BigDecimal(value),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                )
            },
            missingRates = emptyList(),
            convertedAtCurrentRates = false,
        ),
        categories = CategoryComparison(emptyList(), 0, emptyList()),
        netWorthAfterPlanned = BigDecimal.ZERO,
        plannedImpact = BigDecimal.ZERO,
        missingRates = emptyList(),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val dispatchers = object : DispatchersProvider {
            override val main = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        }
        viewModel = BalanceViewModel(
            insightsUseCase = useCase,
            baseCurrencyAct = mockk<BaseCurrencyAct> { coEvery { this@mockk(Unit) } returns "USD" },
            categoryRepository = mockk<CategoryRepository> { coEvery { findAll() } returns emptyList() },
            shouldHideBalanceAct = mockk<ShouldHideBalanceAct> { coEvery { this@mockk(Unit) } returns true },
            fernContext = mockk<FernWalletCtx> { every { startDayOfMonth } returns 1 },
            dispatchers = dispatchers,
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** The state as the screen would read it, without a composition. */
    private fun state(): BalanceState = viewModel.snapshot()

    @Test
    fun `a newer span replaces a slower older one, and the old result never shows`() = runTest(dispatcher) {
        coEvery { useCase.load(InsightsSpan.SixMonths, any(), any()) } coAnswers {
            delay(1_000)
            result(1, 2, 3)
        }
        coEvery { useCase.load(InsightsSpan.AllHistory, any(), any()) } returns result(9)

        viewModel.start()
        advanceTimeBy(10)
        viewModel.onEvent(BalanceEvent.OnSetSpan(InsightsSpan.AllHistory))
        advanceUntilIdle()

        state().span shouldBe InsightsSpan.AllHistory
        state().insights!!.series.points.size shouldBe 1
        state().loading shouldBe false
        state().selected shouldBe 0
    }

    @Test
    fun `the latest month is selected, a selection stays inside the series`() = runTest(dispatcher) {
        coEvery { useCase.load(any(), any(), any()) } returns result(1, 2, 3)

        viewModel.start()
        advanceUntilIdle()
        state().selected shouldBe 2

        viewModel.onEvent(BalanceEvent.OnSelect(0))
        state().selected shouldBe 0
        viewModel.onEvent(BalanceEvent.OnSelect(99))
        state().selected shouldBe 2
        viewModel.onEvent(BalanceEvent.OnSelect(-4))
        state().selected shouldBe 0
    }

    @Test
    fun `a failure is shown and Try again loads once more`() = runTest(dispatcher) {
        var calls = 0
        coEvery { useCase.load(any(), any(), any()) } answers {
            if (++calls == 1) error("disk") else result(5)
        }

        viewModel.start()
        advanceUntilIdle()
        state().failed shouldBe true
        state().insights shouldBe null
        state().loading shouldBe false

        viewModel.onEvent(BalanceEvent.OnRetry)
        advanceUntilIdle()
        state().failed shouldBe false
        state().insights!!.series.points.single().netWorth shouldBe BigDecimal(5)
    }

    @Test
    fun `amounts start hidden when the user hides the balance, and the eye shows them`() = runTest(dispatcher) {
        coEvery { useCase.load(any(), any(), any()) } returns result(1)

        viewModel.start()
        advanceUntilIdle()
        state().hidden shouldBe true

        viewModel.onEvent(BalanceEvent.OnToggleHidden)
        state().hidden shouldBe false
    }

    @Test
    fun `the same span again does not load again`() = runTest(dispatcher) {
        var calls = 0
        coEvery { useCase.load(any(), any(), any()) } answers {
            calls++
        result(1)
        }

        viewModel.start()
        advanceUntilIdle()
        viewModel.onEvent(BalanceEvent.OnSetSpan(InsightsSpan.SixMonths))
        advanceUntilIdle()

        calls shouldBe 1
    }
}
