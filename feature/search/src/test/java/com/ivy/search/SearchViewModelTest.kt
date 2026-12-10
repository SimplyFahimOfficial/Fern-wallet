package com.ivy.search

import com.ivy.base.threading.DispatchersProvider
import com.ivy.data.model.AccountId
import com.ivy.data.model.Expense
import com.ivy.data.model.PositiveValue
import com.ivy.data.model.Transaction
import com.ivy.data.model.TransactionId
import com.ivy.data.model.TransactionMetadata
import com.ivy.data.model.primitive.AssetCode
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.data.model.primitive.PositiveDouble
import com.ivy.data.repository.CategoryRepository
import com.ivy.data.repository.TransactionRepository
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.settings.BaseCurrencyAct
import com.ivy.wallet.domain.action.transaction.TrnsWithDateDivsAct
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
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
        val dispatchers = object : DispatchersProvider {
            override val main = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        }
        viewModel = SearchViewModel(dateDividers, accounts, categories, currency, repository, dispatchers)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.type(vararg queries: String) = queries.forEach {
        viewModel.onEvent(SearchEvent.Search(it))
        advanceTimeBy(KEYSTROKE_MILLIS)
    }

    @Test
    fun `rapid typing runs one query, for the last text`() = runTest(dispatcher) {
        coEvery { repository.findAllByTitleOrDescriptionLike(any()) } returns emptyList()

        type("c", "co", "Cof")
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.findAllByTitleOrDescriptionLike(any()) }
        coVerify { repository.findAllByTitleOrDescriptionLike("%cof%") }
    }

    @Test
    fun `a slow older query never replaces a newer result`() = runTest(dispatcher) {
        val old = expense("apple")
        val new = expense("banana")
        coEvery { repository.findAllByTitleOrDescriptionLike("%appl%") } coAnswers {
            delay(SLOW_MILLIS)
            listOf(old)
        }
        coEvery { repository.findAllByTitleOrDescriptionLike("%banana%") } returns listOf(new)

        viewModel.onEvent(SearchEvent.Search("appl"))
        advanceTimeBy(PAST_DEBOUNCE_MILLIS) // the old query is now waiting on the database
        viewModel.onEvent(SearchEvent.Search("banana"))
        advanceUntilIdle()

        searched shouldBe listOf(listOf(new))
    }

    @Test
    fun `matches case-insensitively in Unicode and keeps only real matches`() = runTest(dispatcher) {
        val cafe = expense("Café")
        val upper = expense("CAFÉ")
        val inDescription = expense(title = null, description = "Petit café")
        val notAMatch = expense("cafe") // SQL's `_` lets it through; the exact rule drops it
        coEvery { repository.findAllByTitleOrDescriptionLike("%caf_%") } returns
            listOf(cafe, upper, inDescription, notAMatch)

        type("Café")
        advanceUntilIdle()

        searched shouldBe listOf(listOf(cafe, upper, inDescription))
    }

    @Test
    fun `an empty query lists every titled or described transaction, without a limit`() = runTest(dispatcher) {
        val all = List(LOTS) { expense("t$it") } + expense(title = null, description = null)
        coEvery { repository.findAllByTitleOrDescriptionLike("%%") } returns all

        type("  ")
        advanceUntilIdle()

        searched shouldBe listOf(all.dropLast(1))
    }

    @Test
    fun `a pasted query too long for SQLite uses a bounded prefilter and still matches the whole query`() =
        runTest(dispatcher) {
            val whole = expense(title = null, description = "%".repeat(30_000))
            val prefixOnly = expense(title = null, description = "%".repeat(1_000))
            coEvery { repository.findAllByTitleOrDescriptionLike("%" + "\\%".repeat(1_000) + "%") } returns
                listOf(whole, prefixOnly)

            type("%".repeat(30_000))
            advanceUntilIdle()

            searched shouldBe listOf(listOf(whole))
        }

    @Test
    fun `a title with İ is found by searching İ or i̇`() = runTest(dispatcher) {
        val izmir = expense("İzmir taxi")
        coEvery { repository.findAllByTitleOrDescriptionLike("%_%zm_r tax_%") } returns listOf(izmir)

        type("İzmir taxi")
        advanceUntilIdle()

        searched shouldBe listOf(listOf(izmir))
    }

    @Test
    fun `no match shows an empty list`() = runTest(dispatcher) {
        coEvery { repository.findAllByTitleOrDescriptionLike(any()) } returns emptyList()

        type("zzz")
        advanceUntilIdle()

        searched shouldBe listOf(emptyList())
    }

    @Test
    fun `like pattern escapes wildcards and widens what SQLite can't fold`() {
        likePattern("100%") shouldBe "%100\\%%"
        likePattern("a_b") shouldBe "%a\\_b%"
        likePattern("c:\\x") shouldBe "%c:\\\\x%"
        likePattern("café") shouldBe "%caf_%"
        likePattern("\uD83C\uDF55 pizza") shouldBe "%_ p_zza%" // one emoji is one character for SQLite
        likePattern("kiwi") shouldBe "%__w_%" // `i`, `k`: lower-cased İ and the Kelvin sign
        likePattern("i\u0307zm") shouldBe "%_%zm%" // `İ` lower-cases to two characters
        likePattern("молоко") shouldBe "%______%" // still one position per character
        likePattern("50%") shouldBe "%50\\%%"
        likePattern("") shouldBe "%%"
        likePattern("ab\u0000cd") shouldBe "%ab%" // SQLite would stop the pattern at NUL and drop the closing %
        likePattern("%".repeat(30_000)) shouldBe "%" + "\\%".repeat(1_000) + "%" // bounded prefix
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
