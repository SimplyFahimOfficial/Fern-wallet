package com.ivy.legacy.utils

import io.kotest.matchers.shouldBe
import org.junit.Test
import java.math.BigDecimal

class ParseLocalizedAmountTest {
    private fun read(text: String, grouping: Char) = parseLocalizedAmount(text, grouping)?.stripTrailingZeros()

    private fun amount(text: String) = BigDecimal(text).stripTrailingZeros()

    @Test
    fun `a plain number reads the same whatever the grouping separator`() {
        // A German locale's grouping '.' used to be stripped from "1500.50", making it 150050.
        for (grouping in listOf('.', ',', '\u00A0')) {
            read("1500.50", grouping) shouldBe amount("1500.50")
            read("1500.5", grouping) shouldBe amount("1500.5")
            read("1500", grouping) shouldBe amount("1500")
            read("0.07", grouping) shouldBe amount("0.07")
        }
    }

    @Test
    fun `both separators present - the last one is the decimal`() {
        read("1.234,56", ',') shouldBe amount("1234.56")
        read("1,234.56", '.') shouldBe amount("1234.56")
        read("1.234.567,8", ',') shouldBe amount("1234567.8")
    }

    @Test
    fun `a decimal comma`() {
        read("12,5", ',') shouldBe amount("12.5")
        read("12,50", '.') shouldBe amount("12.5")
    }

    @Test
    fun `a lone separator before three digits follows the grouping separator, as before`() {
        read("1,250", ',') shouldBe amount("1250")
        read("1.250", '.') shouldBe amount("1250")
        read("1,250", '.') shouldBe amount("1.25")
        read("1.250", ',') shouldBe amount("1.25")
    }

    @Test
    fun `grouping spaces, apostrophes and repeated grouping are dropped`() {
        read("1 234,56", '\u00A0') shouldBe amount("1234.56")
        read("1\u202F234,56", '\u202F') shouldBe amount("1234.56")
        read("1'234.56", '\'') shouldBe amount("1234.56")
        read("1.234.567", ',') shouldBe amount("1234567")
    }

    @Test
    fun `a sign is kept and anything else is not a number`() {
        read("-12.5", ',') shouldBe amount("-12.5")
        read("", ',') shouldBe null
        read(".", ',') shouldBe null
        read("12a", ',') shouldBe null
        read("1.2,3.4", ',') shouldBe null
        read("--1", ',') shouldBe null
    }
}
