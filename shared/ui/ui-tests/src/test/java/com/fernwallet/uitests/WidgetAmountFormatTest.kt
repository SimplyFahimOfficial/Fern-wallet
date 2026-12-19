package com.fernwallet.uitests

import android.icu.text.DecimalFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.ui.amount.AmountFormat
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.util.Locale
import kotlin.random.Random

/**
 * The balance widget shows small balances through the shared formatter. This pins it to what the widget
 * printed before (an ICU DecimalFormat on the double), for many amounts in two locales.
 */
@RunWith(AndroidJUnit4::class)
class WidgetAmountFormatTest {
    private val saved = Locale.getDefault()

    @After
    fun restore() = Locale.setDefault(saved)

    @Test
    fun `small balances read exactly as the widget printed them`() {
        val random = Random(7)
        val amounts = listOf(0.0, 0.5, 0.005, 0.125, 2.675, 999.995, -0.01, -999.99) +
            List(2000) { (random.nextDouble() - 0.5) * 2000 }
        listOf(Locale.US, Locale.GERMANY).forEach { locale ->
            Locale.setDefault(locale)
            amounts.filter { kotlin.math.abs(it) < 1000 }.forEach { value ->
                AmountFormat.upTo(BigDecimal.valueOf(value), maxDecimals = 2) shouldBe
                    DecimalFormat("###,###.##").format(value)
            }
        }
    }
}
