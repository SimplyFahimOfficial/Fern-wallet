package com.fernwallet.legacy.utils

import com.fernwallet.wallet.domain.data.FernCurrency
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.text.DecimalFormat
import java.util.Locale
import kotlin.random.Random

/**
 * DSN-04: the legacy `Double.format` now delegates to `AmountFormat`. This pins it to the code it replaced
 * (reproduced below) over many random amounts, so no displayed number changes.
 */
class AmountFormatDelegationTest {
    private val fiat = FernCurrency(code = "USD", name = "US Dollar", isCrypto = false)
    private val crypto = FernCurrency(code = "BTC", name = "Bitcoin", isCrypto = true)
    private lateinit var saved: Locale

    @Before
    fun setUp() {
        saved = Locale.getDefault()
    }

    @After
    fun tearDown() {
        Locale.setDefault(saved)
    }

    private fun oldCrypto(value: Double): String {
        val numberStringWithZeros = DecimalFormat("###,###,##0.000000000").format(value)
        var lastTrailingZeroIndex: Int? = null
        for (i in numberStringWithZeros.lastIndex.downTo(0)) {
            if (numberStringWithZeros[i] == '0') lastTrailingZeroIndex = i else break
        }
        val result = lastTrailingZeroIndex?.let { numberStringWithZeros.substring(0, it) } ?: numberStringWithZeros
        val separator = DecimalFormat().decimalFormatSymbols.decimalSeparator
        return when {
            result.lastOrNull() == separator -> result.dropLast(1).ifEmpty { "0" }
            result.isEmpty() -> "0"
            else -> result
        }
    }

    private fun amounts(): List<Double> {
        val random = Random(42)
        val fixed = listOf(0.0, 0.5, 0.005, 2.345, 2.355, 1e-9, 123456789.123456789, -1845.2, 999999.995, 1e15)
        return fixed + List(3000) {
            val magnitude = Math.pow(10.0, random.nextInt(-9, 12).toDouble())
            (random.nextDouble() - 0.5) * magnitude
        }
    }

    @Test
    fun `fiat and crypto text equal the old formatter in en-US and de-DE`() {
        listOf(Locale.US, Locale.GERMANY).forEach { locale ->
            Locale.setDefault(locale)
            amounts().forEach { value ->
                value.format(fiat) shouldBe DecimalFormat("#,##0.00").format(value)
                value.format(crypto) shouldBe oldCrypto(value)
            }
        }
    }

    @Test
    fun `negative zero reads 0 00, the one deliberate difference`() {
        Locale.setDefault(Locale.US)
        (-0.0).format(fiat) shouldBe "0.00"
        (-0.0).format(crypto) shouldBe "0"
    }

    @Test
    fun `NaN and infinity do not crash`() {
        Locale.setDefault(Locale.US)
        Double.NaN.format(fiat) shouldBe DecimalFormat("#,##0.00").format(Double.NaN)
        Double.POSITIVE_INFINITY.format(crypto) shouldBe DecimalFormat("#,##0.00").format(Double.POSITIVE_INFINITY)
    }
}
