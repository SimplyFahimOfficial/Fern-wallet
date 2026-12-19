package com.fernwallet.uitests

import com.fernwallet.reports.signedAmount
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * The Reports balance lines use the shared currency-aware formatter, not a fiat-only one. Runs on Robolectric: the
 * currency lookup needs a real `android.icu.util.Currency`; on the plain stub jar it fails and every code falls back
 * to the fiat format, which would let a fiat-only formatter pass.
 */
@RunWith(AndroidJUnit4::class)
class ReportsBalanceFormatTest {
    private lateinit var saved: Locale

    @Before
    fun pinLocale() {
        saved = Locale.getDefault(Locale.Category.FORMAT)
        Locale.setDefault(Locale.Category.FORMAT, Locale.US)
    }

    @After
    fun restoreLocale() = Locale.setDefault(Locale.Category.FORMAT, saved)

    @Test
    fun `fiat has two decimals and a plus only for a gain`() {
        signedAmount(1234.5, "USD") shouldBe "+1,234.50"
        signedAmount(-6405.66, "BGN") shouldBe "-6,405.66"
        signedAmount(0.0, "USD") shouldBe "0.00"
    }

    @Test
    fun `crypto keeps its precision instead of rounding to cents`() {
        signedAmount(0.00012345, "BTC") shouldBe "+0.00012345"
        signedAmount(-0.5, "ETH") shouldBe "-0.5"
    }

    @Test
    fun `separators follow the locale`() {
        Locale.setDefault(Locale.Category.FORMAT, Locale.GERMANY)
        signedAmount(1234.5, "EUR") shouldBe "+1.234,50"
    }
}
