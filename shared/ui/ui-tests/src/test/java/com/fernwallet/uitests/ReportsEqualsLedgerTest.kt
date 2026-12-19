package com.fernwallet.uitests

import arrow.core.nonEmptyListOf
import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.AccountType
import com.fernwallet.data.model.Expense
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.PositiveValue
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.model.TransactionMetadata
import com.fernwallet.data.model.Transfer
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.model.primitive.PositiveDouble
import com.fernwallet.legacy.datamodel.ExchangeRate
import com.fernwallet.legacy.domain.ledger.ledgerSnapshot
import com.fernwallet.reports.isInAccounts
import com.fernwallet.reports.net
import com.fernwallet.wallet.domain.pure.data.IncomeExpenseTransferPair
import com.fernwallet.wallet.domain.pure.exchange.exchange
import com.fernwallet.wallet.domain.pure.transaction.WalletValueFunctions
import com.fernwallet.wallet.domain.pure.transaction.foldTransactionsSuspend
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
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
import com.fernwallet.legacy.datamodel.Account as LegacyAccount

/**
 * ARCH-02 acceptance (PR-10 Part C): for generated ledgers, Home's balance, the sum of the account balances and
 * Reports' net figure for all time are the same number. Every generated transfer has its own amount on each side
 * (a fee, a custom rate), the case the old Reports path got wrong.
 *
 * What is the production code here: the ledger, Reports' account filter ([isInAccounts]), the four value functions
 * `CalcTrnsIncomeExpenseAct` folds, and the net formula ([net]). What is not: the exchange rates come from a map
 * instead of the DAO, and the Reports ViewModel itself is not run (it needs the repositories). The whole path, on
 * Room, is in `ReportsVsLedgerRoomTest`; this test adds the many generated cases that one cannot afford.
 */
class ReportsEqualsLedgerTest {
    private val usd = account(1, "USD")
    private val eur = account(2, "EUR")
    private val usdExcluded = account(3, "USD", included = false)
    private val accounts = listOf(usd, eur, usdExcluded)
    private val selected = listOf(usd, eur)

    private val rates = mapOf("EUR" to 0.9)
        .map { (currency, rate) -> ("USD" to currency) to ExchangeRate("USD", currency, rate) }.toMap()

    private val tolerance = BigDecimal("1E-18")

    @Test
    fun `Home balance, the sum of the account balances and Reports' net are one number`() = runTest {
        checkAll(PropTestConfig(iterations = 400), ledgerArb()) { history ->
            val ledger = ledgerSnapshot("USD", accounts, history, emptyList(), emptyMap(), rates)

            val home = ledger.balance().amount
            val sumOfAccounts = ledger.accounts.filter { it.account.includeInBalance }.sumOf { row ->
                ledger.convert(row.balance, row.account.asset.code)!!
            }
            val reports = reportsNet(history)

            ((home - sumOfAccounts).abs() < tolerance) shouldBe true
            ((home - reports).abs() < tolerance) shouldBe true
        }
    }

    @Test
    fun `a transfer into a selected account counts what arrived, in the currency it arrived in`() = runTest {
        // 100 USD leaves the excluded account, 85 EUR arrives (not the 90 the rate says: a fee).
        val history = listOf(transfer(1, usdExcluded, eur, 10_000, 8_500))
        val ledger = ledgerSnapshot("USD", accounts, history, emptyList(), emptyMap(), rates)

        val expected = BigDecimal("85").divide(BigDecimal("0.9"), java.math.MathContext.DECIMAL128)
        ((reportsNet(history) - expected).abs() < tolerance) shouldBe true
        ((ledger.balance().amount - expected).abs() < tolerance) shouldBe true
    }

    @Test
    fun `a transfer between two selected accounts costs exactly its fee`() = runTest {
        val history = listOf(transfer(1, usd, eur, 10_000, 8_500)) // 100 USD out, 85 EUR in
        val fee = BigDecimal("100") - BigDecimal("85").divide(BigDecimal("0.9"), java.math.MathContext.DECIMAL128)

        ((reportsNet(history) + fee).abs() < tolerance) shouldBe true
        val ledger = ledgerSnapshot("USD", accounts, history, emptyList(), emptyMap(), rates)
        ((ledger.balance().amount + fee).abs() < tolerance) shouldBe true
    }

    // ---- Reports, as the ViewModel and the act do it ----

    private suspend fun reportsNet(history: List<Transaction>): BigDecimal {
        val legacy = selected.map {
            LegacyAccount(
                name = it.name.value,
                color = 0,
                currency = it.asset.code,
                includeInBalance = it.includeInBalance,
                id = it.id.value,
            )
        }
        // The Reports ViewModel's own account filter.
        val passed = history.filter { it.isInAccounts(selected.map { account -> account.id.value }) }
        val values = foldTransactionsSuspend(
            transactions = passed,
            valueFunctions = nonEmptyListOf(
                WalletValueFunctions::income,
                WalletValueFunctions::expense,
                WalletValueFunctions::transferIncome,
                WalletValueFunctions::transferExpenses,
            ),
            arg = WalletValueFunctions.Argument(
                accounts = legacy,
                baseCurrency = "USD",
                exchange = { data, amount -> exchange(data, amount) { b, c -> rates[b to c] } },
            ),
        )
        // The ViewModel's own formula: income + transfers in - expenses - transfers out.
        return IncomeExpenseTransferPair(values[0], values[1], values[2], values[3]).net()
    }

    // ---- generators and fixtures (as in LedgerTest) ----

    private fun ledgerArb(): Arb<List<Transaction>> {
        val cents = Arb.long(1L..10_000_000L)
        val one: Arb<(Int) -> Transaction> = Arb.choice(
            Arb.pair(Arb.element(accounts), cents).map { (a, c) -> { i: Int -> income(i, a, c) } },
            Arb.pair(Arb.element(accounts), cents).map { (a, c) -> { i: Int -> expense(i, a, c) } },
            Arb.pair(Arb.pair(Arb.element(accounts), Arb.element(accounts)), Arb.pair(cents, cents))
                .map { (accs, amounts) -> transferBuilder(accs.first, accs.second, amounts.first, amounts.second) },
        )
        return Arb.list(one, 0..60).map { builders -> builders.mapIndexed { i, build -> build(i) } }
    }

    private fun transferBuilder(from: Account, to: Account, fromCents: Long, toCents: Long): (Int) -> Transaction =
        { i -> transfer(i, from, to, fromCents, toCents) }

    private fun account(n: Int, currency: String, included: Boolean = true) = Account(
        id = AccountId(UUID(7, n.toLong())),
        name = NotBlankTrimmedString.unsafe("Account $n"),
        asset = AssetCode.unsafe(currency),
        color = ColorInt(0),
        icon = null,
        includeInBalance = included,
        orderNum = n.toDouble(),
        type = AccountType.ASSET,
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
}
