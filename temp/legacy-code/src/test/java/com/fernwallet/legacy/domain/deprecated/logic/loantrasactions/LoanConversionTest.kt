package com.fernwallet.legacy.domain.deprecated.logic.loantrasactions

import io.kotest.matchers.shouldBe
import org.junit.Test

class LoanConversionTest {
    private fun step(
        same: Boolean = false,
        recalculate: Boolean = false,
        changed: Boolean = false,
        oldConverted: Double? = 200.0,
        oldAmount: Double = 100.0,
        newAmount: Double = 100.0,
    ) = conversionStep(same, recalculate, changed, oldConverted, oldAmount, newAmount)

    @Test
    fun `a record in the loan currency stores no conversion`() {
        step(same = true) shouldBe ConversionStep.None
        step(same = true, recalculate = true, oldConverted = null) shouldBe ConversionStep.None
    }

    @Test
    fun `a new record, a changed currency or an explicit request is converted again`() {
        step(oldConverted = null) shouldBe ConversionStep.Convert
        step(changed = true) shouldBe ConversionStep.Convert
        step(recalculate = true) shouldBe ConversionStep.Convert
    }

    @Test
    fun `an unchanged amount keeps the stored conversion`() {
        step() shouldBe ConversionStep.Use(200.0)
    }

    @Test
    fun `a changed amount scales the stored conversion`() {
        step(newAmount = 50.0) shouldBe ConversionStep.Use(100.0)
    }

    @Test
    fun `an old amount that cannot be divided by is converted again, never infinity or NaN`() {
        step(oldAmount = 0.0, newAmount = 5.0) shouldBe ConversionStep.Convert
        step(oldAmount = -3.0, newAmount = 5.0) shouldBe ConversionStep.Convert
        step(oldAmount = Double.NaN, newAmount = 5.0) shouldBe ConversionStep.Convert
        step(oldAmount = Double.POSITIVE_INFINITY, newAmount = 5.0) shouldBe ConversionStep.Convert
    }

    @Test
    fun `a stored conversion that is not a number is converted again`() {
        step(oldConverted = Double.NaN) shouldBe ConversionStep.Convert
        step(oldConverted = Double.POSITIVE_INFINITY, newAmount = 5.0) shouldBe ConversionStep.Convert
    }

    @Test
    fun `a scaled conversion that overflows is converted again`() {
        step(oldConverted = Double.MAX_VALUE, oldAmount = 1.0, newAmount = 10.0) shouldBe ConversionStep.Convert
    }
}
