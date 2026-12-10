package com.ivy.legacy.domain.ledger

import arrow.core.Some
import arrow.core.nonEmptyListOf
import com.ivy.data.model.Account
import com.ivy.data.model.AccountId
import com.ivy.data.model.AccountType
import com.ivy.data.model.Expense
import com.ivy.data.model.Income
import com.ivy.data.model.PositiveValue
import com.ivy.data.model.Transaction
import com.ivy.data.model.TransactionId
import com.ivy.data.model.TransactionMetadata
import com.ivy.data.model.Transfer
import com.ivy.data.model.primitive.AssetCode
import com.ivy.data.model.primitive.ColorInt
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.data.model.primitive.PositiveDouble
import com.ivy.data.temp.migration.getAccountId
import com.ivy.legacy.datamodel.ExchangeRate
import com.ivy.legacy.domain.pure.transaction.AccountValueFunctions
import com.ivy.wallet.domain.pure.exchange.ExchangeData
import com.ivy.wallet.domain.pure.exchange.ExchangeMathContext
import com.ivy.wallet.domain.pure.exchange.exchange
import com.ivy.wallet.domain.pure.transaction.foldTransactions
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.pair
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * ARCH-02, FIN-03, FIN-07, PERF-03 (PR-06): the ledger gives the same numbers as the legacy fold
 * per account, its totals are consistent across scopes, money is exact, and a missing or invalid
 * rate is reported, never counted as 0 or 1:1.
 */
class LedgerTest {
    private val usd = account(1, "USD")
    private val eur = account(2, "EUR")
    private val usdExcluded = account(3, "USD", included = false)
    private val card = account(4, "INR", included = false, type = AccountType.CREDIT_CARD)
    private val jpyNoRate = account(5, "JPY")
    private val accounts = listOf(usd, eur, usdExcluded, card, jpyNoRate)

    /** From USD, like the exchange_rates table; JPY has none. */
    private val rates = mapOf("EUR" to 0.9, "INR" to 83.123456)
        .map { (currency, rate) -> ("USD" to currency) to ExchangeRate("USD", currency, rate) }.toMap()

    @Test
    fun `every account's sums equal the legacy fold of its own transactions and transfers into it`() = runTest {
        checkAll(300, ledgerArb(), ledgerArb(), Arb.long(-10_000_000L..10_000_000L)) { history, period, openingCents ->
            val opening = BigDecimal(openingCents).movePointLeft(2)
            val snapshot = snapshot(history, period, mapOf(card.id to opening))

            for (row in snapshot.accounts) {
                val id = row.account.id
                val legacyBalance = legacyFold(history, id, AccountValueFunctions::balance)
                val expected = if (id == card.id) legacyBalance - opening else legacyBalance
                row.balance shouldBeEqualComparingTo expected
                row.period.income shouldBeEqualComparingTo legacyFold(period, id, AccountValueFunctions::income)
                row.period.expense shouldBeEqualComparingTo legacyFold(period, id, AccountValueFunctions::expense)
                row.period.transfersIn shouldBeEqualComparingTo
                    legacyFold(period, id, AccountValueFunctions::transferIncome)
                row.period.transfersOut shouldBeEqualComparingTo
                    legacyFold(period, id, AccountValueFunctions::transferExpense)
            }
        }
    }

    @Test
    fun `totals agree across scopes and with the per-account rows`() = runTest {
        checkAll(200, ledgerArb(), ledgerArb()) { history, period ->
            val snapshot = snapshot(history, period)
            suspend fun inBase(rows: List<AccountLedger>, amount: (AccountLedger) -> BigDecimal) =
                rows.filter { it.account != jpyNoRate }
                    .sumOf { requireNotNull(snapshot.convert(amount(it), it.account.asset.code)) }

            val included = snapshot.accounts.filter { it.account.includeInBalance }
            val incomeScope = snapshot.accounts.filter { it.account.includeInBalance || it.account == card }

            // Home, the widget and Accounts' "without excluded" total are the same call.
            snapshot.balance().amount shouldBeEqualComparingTo inBase(included) { it.balance }
            snapshot.balance(withExcluded = true).amount shouldBeEqualComparingTo
                inBase(snapshot.accounts) { it.balance }
            snapshot.income().amount shouldBeEqualComparingTo inBase(incomeScope) { it.period.income }
            snapshot.expense().amount shouldBeEqualComparingTo inBase(incomeScope) { it.period.expense }
            // The old wallet calculation (sum of each included account's converted balance) agrees.
            snapshot.balance().amount shouldBeEqualComparingTo legacyWalletBalance(included)
        }
    }

    @Test
    fun `sums are exact decimal arithmetic on the amounts entered`() = runTest {
        checkAll(300, Arb.list(Arb.long(1L..99_999_999_999L), 0..200)) { cents ->
            val history = cents.mapIndexed { i, c -> income(i, usd, c) }
            val exact = cents.fold(BigDecimal.ZERO) { sum, c -> sum + BigDecimal(c).movePointLeft(2) }
            snapshot(history).accounts.first { it.account == usd }.balance shouldBeEqualComparingTo exact
        }
    }

    @Test
    fun `a currency without a rate is left out of the total and named, never 0 or 1 to 1`() = runTest {
        val history = listOf(income(1, usd, 10_000), income(2, jpyNoRate, 500_000), income(3, eur, 9_000))
        val total = snapshot(history).balance()

        total.missingRates shouldBe listOf("JPY")
        // 100 USD + 90 EUR at 0.9: the 5000 JPY is not in it, neither as 0 nor as 5000.
        total.amount shouldBeEqualComparingTo BigDecimal("200")
    }

    @Test
    fun `zero, negative and non-finite rates count as missing`() = runTest {
        for (bad in listOf(0.0, -0.9, Double.NaN, Double.POSITIVE_INFINITY)) {
            val badRates = rates + (("USD" to "EUR") to ExchangeRate("USD", "EUR", bad))
            val snapshot =
                ledgerSnapshot("USD", listOf(usd, eur), listOf(income(1, eur, 100)), emptyList(), emptyMap(), badRates)
            snapshot.convert(BigDecimal.ONE, "EUR") shouldBe null
            snapshot.balance().missingRates shouldBe listOf("EUR")
            snapshot.balance().amount shouldBeEqualComparingTo BigDecimal.ZERO
        }
    }

    @Test
    fun `an account without a rate is reported even when its balance is zero`() = runTest {
        snapshot(emptyList()).balance().missingRates shouldBe listOf("JPY")
        snapshot(emptyList()).balance(currency = "EUR").missingRates shouldBe listOf("JPY")
    }

    @Test
    fun `a transfer moves its explicit amount on each side`() = runTest {
        // 100 USD sent, 92.50 EUR received: never the sent amount converted or 1:1.
        val rows = snapshot(listOf(transfer(1, usd, eur, 10_000, 9_250))).accounts.associateBy { it.account }
        rows.getValue(usd).balance shouldBeEqualComparingTo BigDecimal("-100")
        rows.getValue(eur).balance shouldBeEqualComparingTo BigDecimal("92.5")
    }

    @Test
    fun `excluded accounts count only with excluded, and an excluded card's spending still counts`() = runTest {
        val history = listOf(income(1, usd, 10_000), income(2, usdExcluded, 5_000))
        val period = listOf(expense(3, card, 8_312), expense(4, usdExcluded, 700), expense(5, usd, 100))
        val snapshot = snapshot(history, period)

        snapshot.balance().amount shouldBeEqualComparingTo BigDecimal("100")
        snapshot.balance(withExcluded = true).amount shouldBeEqualComparingTo BigDecimal("150")
        // 1 USD + 83.12 INR / 83.123456 (DECIMAL128); the excluded bank account's 7 USD is not spending.
        snapshot.expense().amount shouldBeEqualComparingTo
            BigDecimal("1") + BigDecimal("83.12").divide(BigDecimal("83.123456"), ExchangeMathContext)
    }

    @Test
    fun `a card's opening outstanding is part of its balance, and only a card's`() = runTest {
        val opening = mapOf(card.id to BigDecimal("2500.50"), usd.id to BigDecimal("99"))
        val rows = snapshot(listOf(expense(1, card, 10_000)), opening = opening).accounts.associateBy { it.account }
        rows.getValue(card).balance shouldBeEqualComparingTo BigDecimal("-2600.50")
        rows.getValue(usd).balance shouldBeEqualComparingTo BigDecimal.ZERO
    }

    @Test
    fun `conversion keeps 34 significant digits and rounds nothing for display`() = runTest {
        val snapshot = snapshot(listOf(income(1, eur, 10_000)))
        val expected = BigDecimal(100).divide(BigDecimal("0.9"), ExchangeMathContext)
        snapshot.balance().amount shouldBeEqualComparingTo expected
        snapshot.balance().amount.precision() shouldBe 34
    }

    @Test
    fun `an income that also lists another account as destination counts only in its own account`() = runTest {
        // AccTrnsAct loads a row for EUR when its toAccountId is EUR, whatever its type (an old row
        // that kept its destination). The legacy rule counted any income in that list for EUR.
        val leftover = income(1, usd, 10_000)
        foldTransactions(listOf(leftover), nonEmptyListOf(AccountValueFunctions::balance), eur.id.value).head
            .shouldBeEqualComparingTo(BigDecimal("100"))
        accountSums(listOf(leftover)).keys shouldBe setOf(usd.id)
    }

    @Test
    fun `transactions of deleted accounts are ignored, transfers into a live account still count`() = runTest {
        val deleted = account(9, "USD")
        val rows = snapshot(listOf(income(1, deleted, 500), transfer(2, deleted, usd, 300, 300)))
            .accounts.associateBy { it.account }
        rows.keys shouldBe accounts.toSet()
        rows.getValue(usd).balance shouldBeEqualComparingTo BigDecimal("3")
        snapshot(listOf(income(1, deleted, 500))).balance(withExcluded = true).amount shouldBeEqualComparingTo
            BigDecimal.ZERO
    }

    @Test
    fun `accounts without their own currency follow the base currency, explicit and valid ones are kept`() {
        // eur and usd are resolved against the old base (USD) by the memoized repository.
        val inheriting = usd.copy(id = AccountId(UUID(7, 50)))
        val stored = mapOf(
            inheriting.id to null,
            eur.id to "eur", // explicit, in any case
            usd.id to " ", // blank: the mapper falls back to the base currency
            jpyNoRate.id to "JPY",
        )
        val resolved = inheritBaseCurrency(listOf(inheriting, eur, usd, jpyNoRate), stored, "GBP")
            .associate { it.id to it.asset.code }
        resolved shouldBe mapOf(
            inheriting.id to "GBP",
            eur.id to "EUR",
            usd.id to "GBP",
            jpyNoRate.id to "JPY",
        )
    }

    @Test
    fun `the notice names a currency missing from any of the totals`() = runTest {
        missingRatesOf(
            LedgerTotal(BigDecimal.ZERO, listOf("JPY")),
            LedgerTotal(BigDecimal.ZERO, emptyList()),
            LedgerTotal(BigDecimal.ONE, listOf("CHF", "JPY")),
        ) shouldBe listOf("CHF", "JPY")
        missingRatesOf() shouldBe emptyList()
    }

    // ---- helpers ----

    private fun snapshot(
        history: List<Transaction>,
        period: List<Transaction> = emptyList(),
        opening: Map<AccountId, BigDecimal> = emptyMap(),
    ) = ledgerSnapshot("USD", accounts, history, period, opening, rates)

    private fun legacyFold(
        transactions: List<Transaction>,
        account: AccountId,
        valueFunction: (Transaction, UUID) -> BigDecimal,
    ): BigDecimal = foldTransactions(
        // AccTrnsAct: the account's own transactions plus the transfers into it.
        transactions = transactions.filter {
            it.getAccountId() == account.value || (it is Transfer && it.toAccount == account)
        },
        valueFunctions = nonEmptyListOf(valueFunction),
        arg = account.value,
    ).head

    /** What CalcWalletBalanceAct did before the ledger: each included account converted, then summed. */
    private suspend fun legacyWalletBalance(included: List<AccountLedger>): BigDecimal =
        included.sumOf { row ->
            exchange(ExchangeData("USD", Some(row.account.asset.code)), row.balance) { b, c -> rates[b to c] }
                .getOrNull() ?: BigDecimal.ZERO // the old fallback; the JPY account has nothing in these ledgers
        }

    private fun ledgerArb(): Arb<List<Transaction>> {
        val withRate = listOf(usd, eur, usdExcluded, card)
        val cents = Arb.long(1L..10_000_000L)
        val one: Arb<(Int) -> Transaction> = Arb.choice(
            Arb.pair(Arb.element(withRate), cents).map { (a, c) -> { i: Int -> income(i, a, c) } },
            Arb.pair(Arb.element(withRate), cents).map { (a, c) -> { i: Int -> expense(i, a, c) } },
            Arb.pair(Arb.pair(Arb.element(withRate), Arb.element(withRate)), Arb.pair(cents, cents))
                .map { (accs, amounts) -> transferBuilder(accs.first, accs.second, amounts.first, amounts.second) },
        )
        return Arb.list(one, 0..60).map { builders -> builders.mapIndexed { i, build -> build(i) } }
    }

    private fun transferBuilder(from: Account, to: Account, fromCents: Long, toCents: Long): (Int) -> Transaction =
        { i -> transfer(i, from, to, fromCents, toCents) }

    private fun account(n: Int, currency: String, included: Boolean = true, type: AccountType = AccountType.ASSET) =
        Account(
            id = AccountId(UUID(7, n.toLong())),
            name = NotBlankTrimmedString.unsafe("Account $n"),
            asset = AssetCode.unsafe(currency),
            color = ColorInt(0),
            icon = null,
            includeInBalance = included,
            orderNum = n.toDouble(),
            type = type,
        )

    private val meta = TransactionMetadata(recurringRuleId = null, paidForDateTime = null, loanRecordId = null)
    private val start = Instant.parse("2026-01-01T00:00:00Z")
    private fun id(i: Int) = TransactionId(UUID(8, i.toLong()))
    private fun value(cents: Long, account: Account) =
        PositiveValue(PositiveDouble.unsafe(cents / 100.0), account.asset)

    private fun income(i: Int, account: Account, cents: Long) = Income(
        id = id(i), title = null, description = null, category = null, time = start.plusSeconds(i * 60L),
        settled = true, metadata = meta, tags = emptyList(), value = value(cents, account), account = account.id,
    )

    private fun expense(i: Int, account: Account, cents: Long) = Expense(
        id = id(i), title = null, description = null, category = null, time = start.plusSeconds(i * 60L),
        settled = true, metadata = meta, tags = emptyList(), value = value(cents, account), account = account.id,
    )

    private fun transfer(i: Int, from: Account, to: Account, fromCents: Long, toCents: Long) = Transfer(
        id = id(i), title = null, description = null, category = null, time = start.plusSeconds(i * 60L),
        settled = true, metadata = meta, tags = emptyList(), fromAccount = from.id, fromValue = value(fromCents, from),
        toAccount = to.id, toValue = value(toCents, to),
    )

    private fun income(i: Int, account: Account, cents: Int) = income(i, account, cents.toLong())
    private fun expense(i: Int, account: Account, cents: Int) = expense(i, account, cents.toLong())
    private fun transfer(i: Int, from: Account, to: Account, fromCents: Int, toCents: Int) =
        transfer(i, from, to, fromCents.toLong(), toCents.toLong())
}
