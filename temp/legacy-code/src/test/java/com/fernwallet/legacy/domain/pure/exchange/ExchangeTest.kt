package com.fernwallet.legacy.domain.pure.exchange

import arrow.core.None
import arrow.core.Option
import arrow.core.Some
import arrow.core.getOrElse
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.PositiveValue
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.model.TransactionMetadata
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.PositiveDouble
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.ExchangeRate
import com.fernwallet.wallet.domain.pure.exchange.ExchangeData
import com.fernwallet.wallet.domain.pure.exchange.exchange
import com.fernwallet.wallet.domain.pure.transaction.WalletValueFunctions
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID
import kotlin.math.pow

/**
 * FIN-01: conversions used to divide with Kotlin's `/`, which keeps the dividend's scale, so
 * 2.5E+7 / 25000 was 0 and 100.0 / 0.511292 was 195.6. Results are checked against exact decimal
 * arithmetic with a realistic bound (34 significant digits), not exact equality.
 */
class ExchangeTest {
    private val exact = MathContext(60)

    /** [rates] are from [base] to each currency, like the app's exchange_rates table. */
    private suspend fun convert(
        amount: BigDecimal,
        from: String,
        to: String,
        base: String,
        rates: Map<String, Double>,
    ): Option<BigDecimal> = exchange(ExchangeData(base, Some(from), to), amount) { b, c ->
        rates[c]?.let { ExchangeRate(b, c, it) }
    }

    private fun BigDecimal.shouldBeCloseTo(expected: BigDecimal) {
        val bound = expected.abs().multiply(BigDecimal("1E-30")).max(BigDecimal("1E-30"))
        subtract(expected).abs() shouldBeLessThanOrEqualTo bound
    }

    private suspend fun toBase(amount: Double, rate: Double): BigDecimal =
        convert(amount.toBigDecimal(), "X", "BASE", "BASE", mapOf("X" to rate)).getOrElse { error("no result") }

    @Test
    fun `the FIN-01 table converts correctly`() = runTest {
        listOf(
            Triple(100.0, 0.511292, "195.58"),
            Triple(5.0, 0.511292, "9.78"),
            Triple(12.34, 0.511292, "24.13"),
            Triple(1.0E7, 25_000.0, "400.00"),
            Triple(2.5E7, 25_000.0, "1000.00"),
            Triple(1.5E7, 0.511292, "29337443.18"),
            Triple(12_345_678.0, 25_000.0, "493.83"),
        ).forEach { (amount, rate, displayed) ->
            val result = toBase(amount, rate)

            result.shouldBeCloseTo(amount.toBigDecimal().divide(rate.toBigDecimal(), exact))
            // Display rounding happens once, at the end.
            result.setScale(2, RoundingMode.HALF_UP) shouldBeEqualComparingTo BigDecimal(displayed)
        }
    }

    @Test
    fun `a 25,000,000 VND income counts in a USD wallet`() = runTest {
        val vnd = Account(name = "VND wallet", color = 0, currency = "VND", id = UUID(5, 1))
        val income = Income(
            id = TransactionId(UUID(5, 2)), title = null, description = null, category = null,
            time = Instant.EPOCH, settled = true,
            metadata = TransactionMetadata(recurringRuleId = null, paidForDateTime = null, loanRecordId = null),
            tags = emptyList(), value = PositiveValue(PositiveDouble.unsafe(2.5E7), AssetCode.unsafe("VND")),
            account = AccountId(vnd.id),
        )
        val arg = WalletValueFunctions.Argument(
            accounts = listOf(vnd),
            baseCurrency = "USD",
            exchange = { data, amount ->
                exchange(data, amount) { b, c -> ExchangeRate(b, c, 25_000.0).takeIf { c == "VND" } }
            },
        )

        WalletValueFunctions.income(income, arg) shouldBeEqualComparingTo BigDecimal(1000)
    }

    @Test
    fun `zero converts to zero even without a rate, and 0_0 is zero`() = runTest {
        convert(BigDecimal("0.0"), "X", "BASE", "BASE", emptyMap()) shouldBe Some(BigDecimal.ZERO)
    }

    @Test
    fun `missing, zero, negative, NaN and infinite rates give no result`() = runTest {
        convert(BigDecimal.TEN, "X", "BASE", "BASE", emptyMap()) shouldBe None
        listOf(0.0, -1.5, Double.NaN, Double.POSITIVE_INFINITY).forEach { rate ->
            convert(BigDecimal.TEN, "X", "BASE", "BASE", mapOf("X" to rate)) shouldBe None
            convert(BigDecimal.TEN, "BASE", "X", "BASE", mapOf("X" to rate)) shouldBe None
        }
    }

    @Test
    fun `same currency is returned unchanged`() = runTest {
        convert(BigDecimal("12.345"), "EUR", "EUR", "USD", emptyMap()) shouldBe Some(BigDecimal("12.345"))
    }

    // Amounts from 0.01 to 10^12 and rates from 10^-6 to 10^6.
    private val amounts = Arb.long(1L..100_000_000_000_000L).map { BigDecimal.valueOf(it, 2) }
    private val rates = Arb.int(-600..600).map { 10.0.pow(it / 100.0) }

    @Test
    fun `property - conversions match exact arithmetic for extreme values`() = runTest {
        checkAll(500, amounts, rates, rates) { amount, rateX, rateY ->
            val table = mapOf("X" to rateX, "Y" to rateY)
            val x = rateX.toBigDecimal()
            val y = rateY.toBigDecimal()

            convert(amount, "BASE", "X", "BASE", table).getOrNull()!!.shouldBeCloseTo(amount.multiply(x))
            convert(amount, "X", "BASE", "BASE", table).getOrNull()!!.shouldBeCloseTo(amount.divide(x, exact))
            convert(amount, "X", "Y", "BASE", table).getOrNull()!!
                .shouldBeCloseTo(amount.multiply(y).divide(x, exact))
        }
    }

    @Test
    fun `property - converting there and back returns the amount within a realistic bound`() = runTest {
        checkAll(500, amounts, rates, rates) { amount, rateX, rateY ->
            val table = mapOf("X" to rateX, "Y" to rateY)
            val inverse = convert(amount, "BASE", "X", "BASE", table).getOrNull()!!
            val cross = convert(amount, "X", "Y", "BASE", table).getOrNull()!!

            convert(inverse, "X", "BASE", "BASE", table).getOrNull()!!.shouldBeCloseTo(amount)
            convert(cross, "Y", "X", "BASE", table).getOrNull()!!.shouldBeCloseTo(amount)
            // Far inside one minor unit, so settling or displaying at 2 decimals is stable.
            convert(cross, "Y", "X", "BASE", table).getOrNull()!!.setScale(2, RoundingMode.HALF_UP) shouldBe amount
        }
    }
}
