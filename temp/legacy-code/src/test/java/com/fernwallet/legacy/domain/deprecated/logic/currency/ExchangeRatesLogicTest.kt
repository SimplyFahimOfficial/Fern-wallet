package com.fernwallet.legacy.domain.deprecated.logic.currency

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.PlannedPaymentRule
import com.fernwallet.wallet.domain.deprecated.logic.currency.ExchangeRatesLogic
import com.fernwallet.wallet.domain.pure.exchange.ExchangeMathContext
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal
import java.util.UUID

/** FIN-03 (PR-06): the screens not on the ledger yet convert through the same function, and never 1:1. */
class ExchangeRatesLogicTest {
    private val rates = mutableMapOf("EUR" to 0.9, "INR" to 83.5)
    private val logic = ExchangeRatesLogic(object : ExchangeRatesDao {
        override fun findAll(): Flow<List<ExchangeRateEntity>> = flowOf(emptyList())
        override suspend fun findAllRates(): List<ExchangeRateEntity> = emptyList()
        override suspend fun findByBaseCurrencyAndCurrency(baseCurrency: String, currency: String) =
            rates[currency]?.let { ExchangeRateEntity(baseCurrency, currency, it) }
    })

    @Test
    fun `converts through the base currency with DECIMAL128`() = runTest {
        logic.convert("USD", BigDecimal("100"), "EUR")!! shouldBeEqualComparingTo
            BigDecimal("100").divide(BigDecimal("0.9"), ExchangeMathContext)
        logic.convert("USD", BigDecimal("100"), "EUR", "INR")!! shouldBeEqualComparingTo
            BigDecimal("8350").divide(BigDecimal("0.9"), ExchangeMathContext)
        logic.convertAmount("USD", 10.0, "USD", "USD") shouldBe 10.0
    }

    @Test
    fun `a missing, zero, negative or non-finite rate is no result, not 1 to 1`() = runTest {
        logic.convertAmount("USD", 10.0, "JPY", "USD") shouldBe null
        logic.convertAmount("USD", 10.0, "USD", "JPY") shouldBe null
        for (bad in listOf(0.0, -1.0, Double.NaN, Double.NEGATIVE_INFINITY)) {
            rates["EUR"] = bad
            logic.convertAmount("USD", 10.0, "EUR", "USD") shouldBe null
            logic.convertAmount("USD", 1.0, "EUR", "INR") shouldBe null
        }
    }

    @Test
    fun `planned payments and transactions use their account's currency`() = runTest {
        val eurAccount = Account(name = "EUR", color = 0, currency = "EUR")
        val jpyAccount = Account(name = "JPY", color = 0, currency = "JPY")
        val accounts = listOf(eurAccount, jpyAccount)
        val rule = PlannedPaymentRule(
            startDate = null,
            intervalN = null,
            intervalType = null,
            oneTime = true,
            type = TransactionType.EXPENSE,
            accountId = eurAccount.id,
            amount = 9.0,
        )
        logic.amountBaseCurrency(rule, "USD", accounts)!! shouldBeEqualComparingTo BigDecimal("10")
        logic.amountBaseCurrency(rule.copy(accountId = jpyAccount.id), "USD", accounts) shouldBe null
        // As before: an account that's gone counts in the base currency.
        logic.amountBaseCurrency(rule.copy(accountId = UUID.randomUUID()), "USD", accounts)!! shouldBeEqualComparingTo
            BigDecimal("9")

        val trn = Transaction(accountId = jpyAccount.id, type = TransactionType.INCOME, amount = BigDecimal("500"))
        logic.amountBaseCurrency(trn, "USD", accounts) shouldBe null
    }
}
