package com.fernwallet.exchangerates.component

import com.fernwallet.legacy.utils.formatRate
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Locale

class FormatRateTest {
    private val locale = Locale.getDefault()

    @Before
    fun setUp() = Locale.setDefault(Locale.US)

    @After
    fun tearDown() = Locale.setDefault(locale)

    @Test
    fun `small and precise rates are not rounded to zero`() {
        formatRate(0.000061) shouldBe "0.000061"
        formatRate(1.95583) shouldBe "1.95583"
        formatRate(1234.0) shouldBe "1,234.00"
    }
}
