package com.ivy.ui.amount

import io.kotest.matchers.shouldBe
import org.junit.Test
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

class AmountFormatTest {
    private val enUs = Locale.US
    private val deDe = Locale.GERMANY
    private val hiIn = Locale.forLanguageTag("hi-IN")
    private val ar = Locale.forLanguageTag("ar")

    @Test
    fun `fiat amounts group by locale and always have two decimals`() {
        AmountFormat.fiat(BigDecimal("1234.5"), enUs) shouldBe "1,234.50"
        AmountFormat.fiat(BigDecimal("1234.5"), deDe) shouldBe "1.234,50"
        AmountFormat.fiat(BigDecimal("0"), enUs) shouldBe "0.00"
        AmountFormat.fiat(BigDecimal("-1845.2"), enUs) shouldBe "-1,845.20"
    }

    @Test
    fun `the number of decimals is exact for 0, 2, 3 and 8`() {
        val value = BigDecimal("1234.56789012")
        AmountFormat.fixed(value, 0, enUs) shouldBe "1,235"
        AmountFormat.fixed(value, 2, enUs) shouldBe "1,234.57"
        AmountFormat.fixed(value, 3, enUs) shouldBe "1,234.568"
        AmountFormat.fixed(value, 8, enUs) shouldBe "1,234.56789012"
        AmountFormat.fixed(value, 8, deDe) shouldBe "1.234,56789012"
    }

    @Test
    fun `rounding happens once, half even like the formatter before it`() {
        AmountFormat.fiat(BigDecimal("2.345"), enUs) shouldBe "2.34"
        AmountFormat.fiat(BigDecimal("2.355"), enUs) shouldBe "2.36"
        AmountFormat.fiat(BigDecimal("0.005"), enUs) shouldBe "0.00"
    }

    @Test
    fun `crypto drops trailing zeros and a dangling separator`() {
        AmountFormat.crypto(BigDecimal("0.00012300"), enUs) shouldBe "0.000123"
        AmountFormat.crypto(BigDecimal("1000"), enUs) shouldBe "1,000"
        AmountFormat.crypto(BigDecimal("0"), enUs) shouldBe "0"
        AmountFormat.crypto(BigDecimal("1.5"), deDe) shouldBe "1,5"
        AmountFormat.crypto(BigDecimal("0.123456789"), enUs) shouldBe "0.123456789"
    }

    @Test
    fun `hi-IN and ar read back to the same value`() {
        listOf(hiIn, ar, enUs, deDe).forEach { locale ->
            listOf("0", "7", "1234.5", "-98765.43", "1000000.01").forEach { raw ->
                val text = AmountFormat.fiat(BigDecimal(raw), locale)
                val parsed = DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(locale))
                    .also { it.isParseBigDecimal = true }
                    .parse(text) as BigDecimal
                parsed.compareTo(BigDecimal(raw)) shouldBe 0
            }
        }
    }

    @Test
    fun `crypto in a locale with other digits still drops its trailing zeros`() {
        val zero = DecimalFormatSymbols.getInstance(ar).zeroDigit
        AmountFormat.crypto(BigDecimal("0"), ar) shouldBe zero.toString()
        AmountFormat.crypto(BigDecimal("1.50"), ar).endsWith(zero.toString()) shouldBe false
    }

    @Test
    fun `a stored double rounds by its exact value only when the short decimal is a tie`() {
        // 0.005 is stored as 0.005000000000000000104...: up. 0.125 is exactly representable: half even, down.
        AmountFormat.fiat(AmountFormat.decimalOf(0.005, 2), enUs) shouldBe "0.01"
        AmountFormat.fiat(AmountFormat.decimalOf(0.125, 2), enUs) shouldBe "0.12"
        AmountFormat.fiat(AmountFormat.decimalOf(2.345, 2), enUs) shouldBe "2.35"
        // No tie: the short decimal is used, so 0.1 does not become 0.1000000000000000055...
        AmountFormat.decimalOf(0.1, 2) shouldBe BigDecimal("0.1")
        AmountFormat.decimalOf(-1845.2, 2) shouldBe BigDecimal("-1845.2")
    }
}
