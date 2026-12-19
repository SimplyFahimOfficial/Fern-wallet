package com.fernwallet.legacy.utils

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.Test
import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.util.Locale

class AmountTextTest {
    private val us = symbols("en-US")
    private val german = symbols("de-DE")
    private val french = symbols("fr-FR")
    private val swiss = symbols("de-CH")
    private val indian = symbols("en-IN")
    private val arabic = symbols("ar-EG")
    private val locales = listOf(us, german, french, swiss, indian, arabic, symbols("pt-PT"), symbols("fa-IR"))

    private fun symbols(tag: String) = DecimalFormatSymbols.getInstance(Locale.forLanguageTag(tag))

    private fun parse(text: String, symbols: DecimalFormatSymbols) = parseLocalizedAmount(text, symbols)

    @Test
    fun `a stored amount put in a field reads back exactly, in every locale and at every precision`() {
        val values = listOf(
            "0", "0.001", "12.345", "1500.5", "1500.50", "-12000.5", "1234567.891", "123456789.123456789", "0.00000001",
        ).map(::BigDecimal)
        for (symbols in locales) {
            for (value in values) {
                // shouldBe on BigDecimal compares the scale too: "1500.50" stays 1500.50.
                parse(formatAmountInput(value, symbols), symbols) shouldBe value
            }
        }
        // The defect: toPlainString() "12.345" read in German was 12345.
        formatAmountInput(BigDecimal("12.345"), german) shouldBe "12,345"
    }

    @Test
    fun `what users type reads as before, a lone separator before three digits following the locale`() {
        parse("1.500,50", german) shouldBe BigDecimal("1500.50")
        parse("1500,50", german) shouldBe BigDecimal("1500.50")
        parse("1.500", german) shouldBe BigDecimal("1500")
        parse("1,500", german) shouldBe BigDecimal("1.500")
        parse("1,500", us) shouldBe BigDecimal("1500")
        parse("1.500", us) shouldBe BigDecimal("1.500")
        parse("1.500", french) shouldBe BigDecimal("1.500")
        parse("1 500,25", french) shouldBe BigDecimal("1500.25")
        parse("1\u202F500,25", french) shouldBe BigDecimal("1500.25")
        parse("1’234.50", swiss) shouldBe BigDecimal("1234.50")
        // A separator the text shows to be the decimal is the decimal in every locale.
        parse("1500.50", german) shouldBe BigDecimal("1500.50")
        parse("0.500", german) shouldBe BigDecimal("0.500") // "0.500" can't be grouping
        parse("1234.567", german) shouldBe BigDecimal("1234.567") // nor can four digits before it
    }

    @Test
    fun `Indian grouping and the digits and separators of other scripts`() {
        parse("1,23,456.78", indian) shouldBe BigDecimal("123456.78")
        parse("12,34,567", indian) shouldBe BigDecimal("1234567")
        parse("१,२३,४५६.७८", indian) shouldBe BigDecimal("123456.78")
        parse("١٬٢٣٤٫٥٦", arabic) shouldBe BigDecimal("1234.56")
        parse("١٢٣٤٫٥", arabic) shouldBe BigDecimal("1234.5")
        parse("12.5", arabic) shouldBe BigDecimal("12.5")
        // One leading sign is accepted, as the old parser did.
        parse("+12.5", us) shouldBe BigDecimal("12.5")
        parse("-12,5", german) shouldBe BigDecimal("-12.5")
    }

    @Test
    fun `malformed numbers are refused, never read as another amount`() {
        val malformed = listOf(
            "1.500.50", "12.3.4", "12,3,4", "1,2,3.4", "1.2,3.4", "1,234,56", "1,23,4567", "12 34", "1..5", ",5,",
            "1e5", "1E+3", "1.5e3", "12a34", "0x1F", "1/2", "12-3", "--1", "-", "", " ", ".", "1.234 567", "1,,234",
            "+-1", "++1", "1+2", "+",
        )
        for (text in malformed) {
            for (symbols in locales) {
                parse(text, symbols) shouldBe null
            }
            readAmount(text) shouldBe AmountReading.Invalid
        }
    }

    @Test
    fun `what a text proves about its convention`() {
        readAmount("12,50") shouldBe AmountReading.Number(BigDecimal("12.50"), ',')
        readAmount("1.234,56") shouldBe AmountReading.Number(BigDecimal("1234.56"), ',')
        readAmount("1.234.567") shouldBe AmountReading.Number(BigDecimal("1234567"), ',')
        readAmount("1,234,567") shouldBe AmountReading.Number(BigDecimal("1234567"), '.')
        readAmount("0.250") shouldBe AmountReading.Number(BigDecimal("0.250"), '.')
        readAmount("1 250") shouldBe AmountReading.Number(BigDecimal("1250"), null)
        readAmount("1250") shouldBe AmountReading.Number(BigDecimal("1250"), null)
        readAmount("-1,250").shouldBeInstanceOf<AmountReading.Ambiguous>().let {
            it.separator shouldBe ','
            it.asGrouping shouldBe BigDecimal("-1250")
            it.asDecimal shouldBe BigDecimal("-1.250")
        }
    }
}
