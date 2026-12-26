package com.fernwallet.legacy.utils

import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.ui.theme.modal.edit.amountAfterBackspace
import com.fernwallet.wallet.ui.theme.modal.edit.formatExpression
import com.fernwallet.wallet.ui.theme.modal.edit.formatForKeypad
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Locale

class AmountEntryTest {
    private val locale = Locale.getDefault()

    @Before
    fun setUp() = Locale.setDefault(Locale.US)

    @After
    fun tearDown() = Locale.setDefault(locale)

    @Test
    fun `backspace keeps an amount with many decimals`() {
        amountAfterBackspace("0.123456789") shouldBe "0.12345678"
        amountAfterBackspace("1,234.5678") shouldBe "1,234.567"
        amountAfterBackspace("5") shouldBe ""
    }

    @Test
    fun `amounts above the Int range keep every digit`() {
        formatInputAmount("IDR", "300,000,000", "0") shouldBe "3,000,000,000"
        // 15 digits survive the Double they are saved as; the 16th is refused.
        formatInputAmount("IDR", "12,345,678,901,234", "5") shouldBe "123,456,789,012,345"
        formatInputAmount("IDR", "123,456,789,012,345", "6") shouldBe null
        amountAfterBackspace("1234.500000000000") shouldBe "1,234.50000000000"
        amountAfterBackspace("30,000,000,000") shouldBe "3,000,000,000"
        integerPartFormatted(3_000_000_000.0) shouldBe "3,000,000,000"
    }

    @Test
    fun `a negative amount below one keeps its sign`() {
        formatInputAmount("USD", "-0.", "5") shouldBe "-0.5"
        formatInputAmount("USD", "-0.", "0") shouldBe "-0.0"
        formatInputAmount("USD", "-0.0", "5") shouldBe "-0.05"
        amountAfterBackspace("-0.5") shouldBe "-0."
    }

    @Test
    fun `only crypto codes get crypto precision`() {
        FernCurrency.getDecimalPlaces("BTC") shouldBe 18
        listOf("USD", "", "not a code").forEach { FernCurrency.getDecimalPlaces(it) shouldBe 2 }
        0.123456789.format("BTC") shouldBe "0.123456789"
        0.123456789.format("USD") shouldBe "0.12"
    }

    @Test
    fun `the minus sign some locales print is read back`() {
        "\u22125.00".amountToDoubleOrNull() shouldBe -5.0
    }

    @Test
    fun `the calculator keeps an exchange rate's decimals`() {
        formatForKeypad(0.000061, "") shouldBe "0.000061"
        formatForKeypad(0.000000000000005, "") shouldBe "0.000000000000005"
        formatForKeypad(1.95583, "") shouldBe "1.95583"
        formatForKeypad(1.95583, "USD") shouldBe "1.96"
    }

    @Test
    fun `the calculator formats each number without touching the others`() {
        formatExpression("105+05", "USD") shouldBe "105+5"
        formatExpression("100+00", "USD") shouldBe "100+0"
        formatExpression("1000+1", "USD") shouldBe "1,000+1"
        formatExpression("(1000.5×2)", "USD") shouldBe "(1,000.5×2)"
    }
}
