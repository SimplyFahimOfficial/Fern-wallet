@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TagAssociationEntity
import com.fernwallet.data.db.entity.TagEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.Transfer
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.repository.mapper.TagMapper
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.data.search.AmountContextLoader
import com.fernwallet.data.search.AmountRange
import com.fernwallet.data.search.TransactionFilter
import com.fernwallet.data.search.TransactionFilterSql
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.reports.amountForFilter
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * NEW-04: the shared filter on real SQLite and through the real repository: every dimension, the transfer
 * rules, Unicode text, missing rates, and the amount rule against Reports' own reference
 * ([amountForFilter]) for every selection.
 */
@RunWith(AndroidJUnit4::class)
class FilterRoomTest {
    private lateinit var db: FernRoomDatabase
    private val wallet = account("Wallet", "USD")
    private val euro = account("Euro", "EUR")
    private val yen = account("Yen", "JPY") // no rate
    private val bare = account("Bare", null) // no currency of its own: the base currency
    private val food = UUID.randomUUID()
    private val fun_ = UUID.randomUUID()

    @Before
    fun seed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        runBlocking {
            db.writeSettingsDao.save(SettingsEntity(Theme.AUTO, "USD", 0.0, ""))
            db.writeAccountDao.saveMany(listOf(wallet, euro, yen, bare))
            db.writeExchangeRatesDao.save(ExchangeRateEntity(baseCurrency = "USD", currency = "EUR", rate = 0.9))
        }
    }

    @After
    fun close() = db.close()

    private val currencies by lazy { CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider) }
    private val accountRepository by lazy {
        AccountRepository(
            mapper = AccountMapper(currencies),
            accountDao = db.accountDao,
            writeAccountDao = db.writeAccountDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
            mediaFiles = mockk(relaxed = true),
        )
    }
    private val tags by lazy {
        TagRepository(
            mapper = TagMapper(),
            tagDao = db.tagDao,
            tagAssociationDao = db.tagAssociationDao,
            writeTagDao = db.writeTagDao,
            writeTagAssociationDao = db.writeTagAssociationDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
        )
    }
    private val repository by lazy {
        TransactionRepository(
            mapper = TransactionMapper(accountRepository),
            transactionDao = db.transactionDao,
            writeTransactionDao = db.writeTransactionDao,
            dispatchersProvider = TestDispatchersProvider,
            tagRepository = tags,
        )
    }

    private suspend fun find(filter: TransactionFilter): List<String> {
        val context = filter.amount?.let { AmountContextLoader(db.exchangeRatesDao).load("USD") }
        return repository.findAll(filter, context).map { it.title?.value ?: it.description?.value ?: "?" }
    }

    @Test
    fun `a page is cut after the exact text rule, newest first, and counts every match`(): Unit = runBlocking {
        // One day apart, so the cut after two rows does not take more of a day.
        (0 until 5).forEach { save(expense(wallet, 1.0, title = "Café $it", at = it * 86_400L + 43_200)) }
        save(expense(wallet, 1.0, title = "100% done", at = 10 * 86_400L)) // not a match, however new

        val page = repository.findPage(TransactionFilter(includeText = listOf("café")), limit = 2)

        page.total shouldBe 5
        page.notShown shouldBe 3
        page.transactions.map { it.title?.value } shouldBe listOf("Café 4", "Café 3")
        repository.findPage(TransactionFilter(includeText = listOf("café")), limit = 50).let {
            it.total shouldBe 5
            it.notShown shouldBe 0
        }
        repository.findPage(TransactionFilter(includeText = listOf("nothing like this")), limit = 2)
            .transactions shouldBe emptyList()
    }

    @Test
    fun `a page with an amount filter is cut and counted`(): Unit = runBlocking {
        (0 until 4).forEach { save(expense(euro, 16.2, title = "eur $it", at = it * 86_400L + 43_200)) } // 18 USD
        save(expense(yen, 1800.0, title = "jpy", at = 9 * 86_400L)) // no rate: in no range
        val filter = TransactionFilter(amount = AmountRange.exact(BigDecimal("18")))

        val page = repository.findPage(filter, AmountContextLoader(db.exchangeRatesDao).load("USD"), limit = 3)

        page.total shouldBe 4
        page.notShown shouldBe 1
        page.transactions.map { it.title?.value } shouldBe listOf("eur 3", "eur 2", "eur 1")
    }

    @Test
    fun `a day that is far over the limit is cut, not read in full`(): Unit = runBlocking {
        (0 until 10).forEach { save(expense(wallet, 1.0, title = "same day $it", at = 43_200L + it)) }

        val page = repository.findPage(TransactionFilter(), limit = 2)

        page.total shouldBe 10
        page.transactions.size shouldBe 4
    }

    @Test
    fun `a page does not end half-way through a day`(): Unit = runBlocking {
        val day = 86_400L
        (0 until 3).forEach { save(expense(wallet, 1.0, title = "late $it", at = 2 * day + 43_200 + it)) }
        (0 until 2).forEach { save(expense(wallet, 1.0, title = "early $it", at = day + 43_200 + it)) }

        val page = repository.findPage(TransactionFilter(), limit = 2)

        page.transactions.map { it.title?.value }.toSet() shouldBe setOf("late 0", "late 1", "late 2")
        page.total shouldBe 5
        page.notShown shouldBe 2
    }

    @Test
    fun `a page is read in batches and still counts every match`(): Unit = runBlocking {
        db.writeTransactionDao.saveMany(
            (0..5000).map { expense(wallet, 1.0, title = "row $it", at = it * 86_400L + 43_200) }
        )

        val page = repository.findPage(TransactionFilter(), limit = 10)

        page.total shouldBe 5001
        page.transactions.size shouldBe 10
        page.transactions.first().title?.value shouldBe "row 5000"
    }

    @Test
    fun `text finds titles and descriptions, in Unicode, literally, never deleted rows`(): Unit = runBlocking {
        listOf("Café", "CAFÉ", "cafe", "100% done", "100 done", "a_b", "axb", "İzmir taxi").forEachIndexed { i, title ->
            save(expense(wallet, 1.0, title = title, at = i.toLong()))
        }
        save(expense(wallet, 1.0, description = "petit café", at = 20))
        save(expense(wallet, 1.0, title = "Café", at = 21).copy(isDeleted = true))
        save(expense(wallet, 1.0, at = 22)) // no text at all

        find(TransactionFilter(includeText = listOf("café"))) shouldBe
            listOf("petit café", "CAFÉ", "Café")
        find(TransactionFilter(includeText = listOf("100%"))) shouldBe listOf("100% done")
        find(TransactionFilter(includeText = listOf("a_b"))) shouldBe listOf("a_b")
        find(TransactionFilter(includeText = listOf("i\u0307zmir"))) shouldBe listOf("İzmir taxi")
        find(TransactionFilter(includeText = listOf(""))).size shouldBe 9 // everything with some text
        find(TransactionFilter(includeText = listOf("café"), excludeText = listOf("petit"))) shouldBe
            listOf("CAFÉ", "Café")
        find(TransactionFilter()).size shouldBe 10 // the untitled one too, not the deleted one
    }

    @Test
    fun `type, account, category, tag and date filters`(): Unit = runBlocking {
        save(expense(wallet, 5.0, title = "e-wallet", category = food, at = 10))
        save(income(wallet, 5.0, title = "i-wallet", at = 20))
        save(expense(euro, 5.0, title = "e-euro", category = fun_, at = 30))
        save(expense(euro, 5.0, title = "e-none", at = 40))
        save(transfer(wallet, euro, 10.0, 9.0, title = "move", category = food, at = 50))
        save(planned(wallet, 5.0, title = "bill", due = 60))

        find(TransactionFilter(types = setOf(TransactionType.INCOME))) shouldBe listOf("i-wallet")
        find(TransactionFilter(accountIds = setOf(euro.id))).toSet() shouldBe setOf("e-euro", "e-none", "move")
        find(TransactionFilter(accountIds = setOf(wallet.id), types = setOf(TransactionType.TRANSFER))) shouldBe
            listOf("move")

        find(TransactionFilter(categoryIds = setOf(food))).toSet() shouldBe setOf("e-wallet", "move")
        find(TransactionFilter(categoryIds = setOf(fun_))) shouldBe listOf("e-euro")
        find(TransactionFilter(categoryIds = setOf(null))).toSet() shouldBe setOf("i-wallet", "e-none", "bill")
        // Reports: a transfer has no category to choose, so a category filter never removes it
        find(TransactionFilter(categoryIds = setOf(fun_), transfersIgnoreCategory = true)).toSet() shouldBe
            setOf("e-euro", "move")
        find(TransactionFilter(categoryIds = emptySet())) shouldBe emptyList()

        // Dates are the row's own: when it happened, or its due date while unpaid. Both bounds are inclusive.
        find(TransactionFilter(from = at(20), to = at(40))) shouldBe listOf("e-none", "e-euro", "i-wallet")
        find(TransactionFilter(from = at(60), to = at(60))) shouldBe listOf("bill")
        find(TransactionFilter(from = at(55))) shouldBe listOf("bill")
        find(TransactionFilter(to = at(10))) shouldBe listOf("e-wallet")
    }

    @Test
    fun `tags match any included tag and none of the excluded`(): Unit = runBlocking {
        val a = tag("a")
        val b = tag("b")
        val x = expense(wallet, 1.0, title = "x", at = 1)
        val y = expense(wallet, 1.0, title = "y", at = 2)
        val z = expense(wallet, 1.0, title = "z", at = 3)
        listOf(x, y, z).forEach { save(it) }
        associate(a, x)
        associate(a, y)
        associate(b, y)
        associate(b, z)

        find(TransactionFilter(includeTagIds = setOf(a.id))).toSet() shouldBe setOf("x", "y")
        find(TransactionFilter(includeTagIds = setOf(a.id, b.id))).toSet() shouldBe setOf("x", "y", "z")
        find(TransactionFilter(excludeTagIds = setOf(b.id))) shouldBe listOf("x")
        find(TransactionFilter(includeTagIds = setOf(a.id), excludeTagIds = setOf(b.id))) shouldBe listOf("x")
    }

    @Test
    fun `an amount is compared in the base currency, and an unknown rate is in no range`(): Unit = runBlocking {
        save(expense(wallet, 18.0, title = "usd"))
        save(expense(euro, 16.2, title = "eur")) // 16.2 / 0.9 = 18
        save(expense(yen, 1800.0, title = "jpy")) // no rate
        save(expense(bare, 18.0, title = "bare")) // the base currency
        save(expense(wallet, 18.01, title = "close"))

        find(TransactionFilter(amount = AmountRange.exact(BigDecimal("18")))).toSet() shouldBe
            setOf("usd", "eur", "bare")
        find(TransactionFilter(amount = AmountRange(BigDecimal("18"), null))).toSet() shouldBe
            setOf("usd", "eur", "bare", "close")
        find(TransactionFilter(amount = AmountRange(null, BigDecimal("18.005")))).toSet() shouldBe
            setOf("usd", "eur", "bare")
        find(TransactionFilter(amount = AmountRange(BigDecimal.ZERO, BigDecimal("1000000")))).contains("jpy") shouldBe
            false
    }

    @Test
    fun `a blank or null account currency is the base currency in an amount filter`(): Unit = runBlocking {
        val blank = account("Blank", "")
        val spaces = account("Spaces", "  ")
        db.writeAccountDao.saveMany(listOf(blank, spaces))
        save(expense(blank, 18.0, title = "blank"))
        save(expense(spaces, 18.0, title = "spaces"))
        save(expense(bare, 18.0, title = "null"))
        save(expense(wallet, 18.0, title = "usd"))

        find(TransactionFilter(amount = AmountRange.exact(BigDecimal("18")))).toSet() shouldBe
            setOf("blank", "spaces", "null", "usd")
    }

    @Test
    fun `a rate table of thousands of currencies binds a few arguments and gives the same rows`(): Unit =
        runBlocking {
            repeat(5_000) { db.writeExchangeRatesDao.save(ExchangeRateEntity("USD", "ZA%04d".format(it), 1.0 + it)) }
            save(expense(wallet, 18.0, title = "usd"))
            save(expense(euro, 16.2, title = "eur"))
            save(expense(yen, 1800.0, title = "jpy")) // no rate
            save(expense(bare, 18.0, title = "bare"))
            val filter = TransactionFilter(
                accountIds = (1..60).map { UUID.randomUUID() }.toSet() + wallet.id + euro.id + yen.id + bare.id,
                amount = AmountRange.exact(BigDecimal("18")),
            )
            val context = AmountContextLoader(db.exchangeRatesDao).load("USD")

            // Far below SQLite's 999 limit; the account list is bound once, not once per currency.
            (TransactionFilterSql.build(filter, context).args.size < 20) shouldBe true
            find(filter).toSet() shouldBe setOf("usd", "eur", "bare")
        }

    @Test
    fun `any asset code can have a rate, including ones with punctuation`(): Unit = runBlocking {
        val odd = listOf("USD-C", "A|B", "X=Y", "50%", "ab-c")
        odd.forEachIndexed { i, code ->
            db.writeExchangeRatesDao.save(ExchangeRateEntity("USD", code, 2.0))
            val account = account("Odd $i", code)
            db.writeAccountDao.saveMany(listOf(account))
            save(expense(account, 36.0, title = "odd$i")) // 36 / 2 = 18 USD
        }
        save(expense(wallet, 18.0, title = "usd"))

        find(TransactionFilter(amount = AmountRange.exact(BigDecimal("18")))).toSet() shouldBe
            setOf("usd", "odd0", "odd1", "odd2", "odd3", "odd4")
    }

    @Test
    fun `an amount filter on a transfer counts what Reports counts, for every selection`(): Unit = runBlocking {
        // wallet (USD) sends 100 USD, euro (EUR) receives 90 EUR (= 100 USD at 0.9).
        save(transfer(wallet, euro, 100.0, 90.0, title = "fx"))
        // wallet sends 50 USD, bare (USD) receives 49 (a fee)
        save(transfer(wallet, bare, 50.0, 49.0, title = "fee"))
        val selections = listOf(
            setOf(wallet),
            setOf(euro),
            setOf(bare),
            setOf(wallet, euro),
            setOf(euro, bare),
            setOf(wallet, bare),
            setOf(wallet, euro, bare, yen),
        )
        val domain = repository.findAll().filterIsInstance<Transfer>().associateBy { it.title?.value }
        val probes = listOf(100.0, 90.0, 50.0, 49.0, 45.0, 55.0)
        for (selection in selections) {
            for ((title, transfer) in domain) {
                val (amount, currency) = transfer.amountForFilter(
                    selectedAccountIds = selection.map { it.id },
                    accounts = selection.map { it.toLegacyDomain() },
                    baseCurrency = "USD",
                )
                val inBase = if (currency == "EUR") {
                    amount.divide(BigDecimal("0.9"), java.math.MathContext.DECIMAL128)
                } else {
                    amount
                }
                for (probe in probes) {
                    val touched = selection.any { it.id == transfer.fromAccount.value || it.id == transfer.toAccount.value }
                    val expected = touched && inBase.subtract(BigDecimal.valueOf(probe)).abs() < BigDecimal("1E-9")
                    val filter = TransactionFilter(
                        accountIds = selection.map { it.id }.toSet(),
                        amount = AmountRange.exact(BigDecimal.valueOf(probe)),
                    )
                    (title in find(filter)) shouldBe expected
                }
            }
        }
    }

    @Test
    fun `thousands of selected accounts still run as one statement`(): Unit = runBlocking {
        save(expense(wallet, 1.0, title = "kept"))
        val many = (List(5_000) { UUID.randomUUID() } + wallet.id).toSet()

        find(TransactionFilter(accountIds = many)) shouldBe listOf("kept")
        find(TransactionFilter(accountIds = many, categoryIds = many - wallet.id + food)) shouldBe emptyList()
    }

    @Test
    fun `a date range is answered from the date index, not a table scan`() {
        val query = TransactionFilterSql.build(TransactionFilter(from = at(1), to = at(2)))
        val plan = db.openHelper.writableDatabase
            .query("EXPLAIN QUERY PLAN ${query.sql}", query.args.toTypedArray())
            .use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("detail"))) }
            }.joinToString("\n")

        withClue(plan) {
            // settled rows by the date index; unpaid ones are the few with no dateTime. Never a table scan.
            plan.contains("index_transactions_dateTime") shouldBe true
            plan.contains("SCAN") shouldBe false
        }
    }

    // ---- fixtures ----

    private fun at(second: Long): Instant = Instant.ofEpochSecond(second)

    private fun account(name: String, currency: String?) = AccountEntity(name = name, currency = currency, color = 0)

    private fun expense(
        account: AccountEntity,
        amount: Double,
        title: String? = null,
        description: String? = null,
        category: UUID? = null,
        at: Long = 1,
    ) = TransactionEntity(
        account.id,
        TransactionType.EXPENSE,
        amount,
        title = title,
        description = description,
        categoryId = category,
        dateTime = at(at),
    )

    private fun income(account: AccountEntity, amount: Double, title: String, at: Long) =
        TransactionEntity(account.id, TransactionType.INCOME, amount, title = title, dateTime = at(at))

    private fun transfer(
        from: AccountEntity,
        to: AccountEntity,
        amount: Double,
        toAmount: Double,
        title: String,
        category: UUID? = null,
        at: Long = 1,
    ) = TransactionEntity(
        from.id,
        TransactionType.TRANSFER,
        amount,
        toAccountId = to.id,
        toAmount = toAmount,
        title = title,
        categoryId = category,
        dateTime = at(at),
    )

    private fun planned(account: AccountEntity, amount: Double, title: String, due: Long) =
        TransactionEntity(account.id, TransactionType.EXPENSE, amount, title = title, dueDate = at(due))

    private suspend fun save(entity: TransactionEntity) = db.writeTransactionDao.save(entity)

    private suspend fun tag(name: String): TagEntity = TagEntity(
        id = UUID.randomUUID(), name = name, description = null, color = 0, icon = null, orderNum = 0.0,
        dateTime = Instant.EPOCH, isDeleted = false, lastSyncedTime = Instant.EPOCH,
    ).also { db.writeTagDao.save(it) }

    private suspend fun associate(tag: TagEntity, transaction: TransactionEntity) =
        db.writeTagAssociationDao.save(
            TagAssociationEntity(tag.id, transaction.id, lastSyncedTime = Instant.EPOCH, isDeleted = false)
        )
}
