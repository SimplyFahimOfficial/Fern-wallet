package com.fernwallet.search

import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.Expense
import com.fernwallet.data.model.PositiveValue
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.model.TransactionMetadata
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.model.primitive.PositiveDouble
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.search.AmountContext
import com.fernwallet.data.search.AmountContextLoader
import com.fernwallet.data.search.RecentSearchStore
import com.fernwallet.data.search.SavedFilterStore
import com.fernwallet.data.search.TransactionFilter
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.domain.action.exchange.MissingExchangeRatesAct
import java.math.BigDecimal
import com.fernwallet.data.repository.TransactionPage
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.settings.BaseCurrencyAct
import com.fernwallet.wallet.domain.action.transaction.TrnsWithDateDivsAct
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<TransactionRepository>()
    private val dateDividers = mockk<TrnsWithDateDivsAct>()
    private val searched = mutableListOf<List<Transaction>>()
    private val filters = mutableListOf<TransactionFilter>()
    private val contexts = mutableListOf<AmountContext?>()
    private val recent = mockk<RecentSearchStore>(relaxed = true)
    private val saved = mockk<SavedFilterStore>(relaxed = true)
    private val bulk = mockk<com.fernwallet.ui.selection.BulkActions>(relaxed = true)
    private val missing = mockk<MissingExchangeRatesAct> { coEvery { this@mockk(any(), any()) } returns emptyList() }
    private val observer = com.fernwallet.data.DataObserver()
    private lateinit var viewModel: SearchViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val input = slot<TrnsWithDateDivsAct.Input>()
        coEvery { dateDividers(capture(input)) } coAnswers {
            searched += input.captured.transactions
            emptyList()
        }
        val currency = mockk<BaseCurrencyAct> { coEvery { this@mockk(Unit) } returns "USD" }
        val accounts = mockk<AccountsAct> { coEvery { this@mockk(Unit) } returns persistentListOf() }
        val categories = mockk<CategoryRepository> { coEvery { findAll() } returns emptyList() }
        val tags = mockk<TagRepository> { coEvery { findAll() } returns emptyList() }
        val rates = mockk<AmountContextLoader> {
            coEvery { load(any()) } returns AmountContext("USD", mapOf("EUR" to 0.5))
        }
        val fernContext = mockk<FernWalletCtx> { every { startDayOfMonth } returns 1 }
        val dispatchers = object : DispatchersProvider {
            override val main = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        }
        every { recent.all() } returns emptyList()
        viewModel = SearchViewModel(
            dateDividers, accounts, categories, tags, currency, missing, repository, rates, recent, saved,
            fernContext, mockk<TimeConverter>(relaxed = true), mockk<TimeProvider>(relaxed = true), bulk, observer,
            dispatchers,
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.type(vararg queries: String) = queries.forEach {
        viewModel.onEvent(SearchEvent.Search(it))
        advanceTimeBy(KEYSTROKE_MILLIS)
    }

    private fun answer(block: suspend (TransactionFilter) -> List<Transaction>) {
        coEvery { repository.findPage(any(), any(), any()) } coAnswers {
            val filter = firstArg<TransactionFilter>()
            filters += filter
            contexts += secondArg<AmountContext?>()
            block(filter).let { TransactionPage(it, it.size, it.size) }
        }
    }

    @Test
    fun `rapid typing runs one query, for the last text`() = runTest(dispatcher) {
        answer { emptyList() }

        type("c", "co", "Cof")
        advanceUntilIdle()

        filters.map { it.includeText } shouldBe listOf(listOf("Cof"))
    }

    @Test
    fun `a search asks for at most 500 rows`() = runTest(dispatcher) {
        answer { emptyList() }

        type("c")
        advanceUntilIdle()

        coVerify { repository.findPage(any(), any(), 500) }
    }

    @Test
    fun `a slow older query never replaces a newer result`() = runTest(dispatcher) {
        val old = expense("apple")
        val new = expense("banana")
        answer {
            if (it.includeText == listOf("appl")) {
                delay(SLOW_MILLIS)
                listOf(old)
            } else {
                listOf(new)
            }
        }

        viewModel.onEvent(SearchEvent.Search("appl"))
        advanceTimeBy(PAST_DEBOUNCE_MILLIS) // the old query is now waiting on the database
        viewModel.onEvent(SearchEvent.Search("banana"))
        advanceUntilIdle()

        searched shouldBe listOf(listOf(new))
    }

    @Test
    fun `a newer search cancels the running query itself`() = runTest(dispatcher) {
        var cancelled = false
        answer {
            try {
                delay(SLOW_MILLIS)
                emptyList()
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled = true
                throw e
            }
        }

        viewModel.onEvent(SearchEvent.Search("slow"))
        advanceTimeBy(PAST_DEBOUNCE_MILLIS)
        viewModel.onEvent(SearchEvent.Search("slower"))
        advanceUntilIdle()

        cancelled shouldBe true
    }

    @Test
    fun `a refresh after a committed change cannot be overtaken by an older, slower query`() = runTest(dispatcher) {
        val old = expense("old")
        val new = expense("new")
        var calls = 0
        answer {
            if (calls++ == 0) {
                delay(SLOW_MILLIS)
                listOf(old)
            } else {
                listOf(new)
            }
        }
        runCurrent() // the ViewModel is listening for changes

        viewModel.onEvent(SearchEvent.Search("x"))
        advanceTimeBy(PAST_DEBOUNCE_MILLIS) // the first query is waiting on the database
        observer.post(com.fernwallet.data.DataWriteEvent.TransactionsChanged) // an Undo or a bulk change somewhere
        advanceUntilIdle()

        searched shouldBe listOf(listOf(new))
    }

    @Test
    fun `a change elsewhere and typing share one refresh`() = runTest(dispatcher) {
        answer { emptyList() }
        runCurrent()

        viewModel.onEvent(SearchEvent.Search("rent"))
        observer.post(com.fernwallet.data.DataWriteEvent.TransactionsChanged)
        advanceUntilIdle()

        // the change cancelled the waiting keystroke search and ran for the same text: one query, not two
        filters.map { it.includeText } shouldBe listOf(listOf("rent"))
    }

    @Test
    fun `leaving keeps the last search that finished with a result`() = runTest(dispatcher) {
        answer { listOf(expense("coffee")) }

        type("coffee")
        advanceUntilIdle()
        leave()

        io.mockk.verify(exactly = 1) { recent.add("coffee") }
    }

    @Test
    fun `a search still running, or cancelled, or without a result is not kept`() = runTest(dispatcher) {
        answer {
            if (it.includeText == listOf("slow")) delay(SLOW_MILLIS)
            if (it.includeText == listOf("none")) emptyList() else listOf(expense("hit"))
        }

        type("none")
        advanceUntilIdle()
        type("slow")
        advanceTimeBy(PAST_DEBOUNCE_MILLIS) // running, not finished
        leave()

        io.mockk.verify(exactly = 0) { recent.add(any()) }
    }

    @Test
    fun `the text typed after the last finished search is not what is kept`() = runTest(dispatcher) {
        answer {
            if (it.includeText == listOf("coffe")) delay(SLOW_MILLIS)
            listOf(expense("hit"))
        }

        type("coffee")
        advanceUntilIdle()
        type("coffe")
        advanceTimeBy(PAST_DEBOUNCE_MILLIS)
        leave()

        io.mockk.verify(exactly = 1) { recent.add("coffee") }
        io.mockk.verify(exactly = 0) { recent.add("coffe") }
    }

    @Test
    fun `a search with only chips is never kept as a recent text`() = runTest(dispatcher) {
        answer { listOf(expense("hit")) }

        viewModel.onEvent(SearchEvent.SetTypes(setOf(TransactionType.EXPENSE)))
        advanceUntilIdle()
        leave()

        io.mockk.verify(exactly = 0) { recent.add(any()) }
    }

    private fun leave() {
        SearchViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(viewModel)
    }

    @Test
    fun `an empty query with no chip lists every titled or described transaction, without a limit`() =
        runTest(dispatcher) {
            val all = List(LOTS) { expense("t$it") }
            answer { all }

            type("  ")
            advanceUntilIdle()

            filters.single().includeText shouldBe listOf("")
            searched shouldBe listOf(all)
        }

    @Test
    fun `a chip with no text searches every transaction, untitled ones too`() = runTest(dispatcher) {
        answer { emptyList() }

        viewModel.onEvent(SearchEvent.SetTypes(setOf(TransactionType.EXPENSE)))
        advanceUntilIdle()

        filters.single().includeText shouldBe emptyList()
        filters.single().types shouldBe setOf(TransactionType.EXPENSE)
        contexts.single() shouldBe null // no amount range, so no rates are read
    }

    @Test
    fun `an amount range reads the rates once and names currencies without one`() = runTest(dispatcher) {
        answer { emptyList() }
        coEvery { missing(any(), any()) } returns listOf("JPY")

        viewModel.onEvent(SearchEvent.SetAmount(BigDecimal("10"), BigDecimal("10")))
        advanceUntilIdle()

        filters.single().amount?.min shouldBe BigDecimal("10")
        contexts.single() shouldBe AmountContext("USD", mapOf("EUR" to 0.5))
    }

    @Test
    fun `clearing the chips searches again without them`() = runTest(dispatcher) {
        answer { emptyList() }

        viewModel.onEvent(SearchEvent.SetAccounts(setOf(UUID.randomUUID())))
        advanceUntilIdle()
        viewModel.onEvent(SearchEvent.ClearFilters)
        advanceUntilIdle()

        filters.last().accountIds shouldBe emptySet()
        filters.last().includeText shouldBe listOf("")
    }

    @Test
    fun `saving a search keeps its text and chips as a report filter`() = runTest(dispatcher) {
        answer { emptyList() }
        val stored = slot<com.fernwallet.data.search.SavedFilter>()
        every { saved.save(capture(stored)) } returns Unit

        viewModel.onEvent(SearchEvent.Search("rent"))
        viewModel.onEvent(SearchEvent.SetTypes(setOf(TransactionType.EXPENSE)))
        viewModel.onEvent(SearchEvent.SaveAsReport("  Rent  "))
        advanceUntilIdle()

        stored.captured.name shouldBe "Rent"
        stored.captured.includeText shouldBe listOf("rent")
        stored.captured.types shouldBe listOf(TransactionType.EXPENSE)
    }

    @Test
    fun `a blank name saves nothing`() = runTest(dispatcher) {
        answer { emptyList() }

        viewModel.onEvent(SearchEvent.SaveAsReport("   "))

        io.mockk.verify(exactly = 0) { saved.save(any()) }
    }

    @Test
    fun `a bulk change runs once for the ticked transactions, and a second tap while it runs is ignored`() =
        runTest(dispatcher) {
            answer { emptyList() }
            coEvery { bulk.rates() } returns com.fernwallet.domain.insights.RateTable("USD", emptyMap())
            coEvery { bulk.run(any(), any()) } coAnswers { delay(SLOW_MILLIS) }
            val id = UUID.randomUUID()

            viewModel.onEvent(SearchEvent.ToggleSelect(id))
            viewModel.onEvent(SearchEvent.Bulk(com.fernwallet.domain.bulk.BulkChange.Delete))
            viewModel.onEvent(SearchEvent.Bulk(com.fernwallet.domain.bulk.BulkChange.Delete))
            advanceUntilIdle()

            io.mockk.coVerify(exactly = 1) { bulk.run(setOf(id), com.fernwallet.domain.bulk.BulkChange.Delete) }
        }

    @Test
    fun `nothing selected, nothing to change`() = runTest(dispatcher) {
        answer { emptyList() }

        viewModel.onEvent(SearchEvent.Bulk(com.fernwallet.domain.bulk.BulkChange.Delete))
        advanceUntilIdle()

        io.mockk.coVerify(exactly = 0) { bulk.run(any(), any()) }
    }

    private fun expense(title: String?, description: String? = null): Transaction = Expense(
        id = TransactionId(UUID.randomUUID()),
        title = title?.let { NotBlankTrimmedString.from(it).getOrNull() },
        description = description?.let { NotBlankTrimmedString.from(it).getOrNull() },
        category = null,
        time = Instant.EPOCH,
        settled = true,
        metadata = TransactionMetadata(recurringRuleId = null, paidForDateTime = null, loanRecordId = null),
        tags = emptyList(),
        value = PositiveValue(PositiveDouble.from(1.0).getOrNull()!!, AssetCode.from("USD").getOrNull()!!),
        account = AccountId(UUID.randomUUID()),
    )

    private companion object {
        const val KEYSTROKE_MILLIS = 50L
        const val PAST_DEBOUNCE_MILLIS = 200L
        const val SLOW_MILLIS = 1_000L
        const val LOTS = 600
    }
}
