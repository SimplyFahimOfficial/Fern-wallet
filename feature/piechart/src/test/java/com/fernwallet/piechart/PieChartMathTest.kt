package com.fernwallet.piechart

import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.util.UUID

/** The pie's geometry: which wedges exist, how wide they are and which one a touch lands on. */
class PieChartMathTest {
    private fun category(name: String) = Category(
        name = NotBlankTrimmedString.unsafe(name),
        color = ColorInt(0xFF00FF00.toInt()),
        icon = null,
        id = CategoryId(UUID.randomUUID()),
        orderNum = 0.0,
    )

    private val food = category("Food")
    private val rent = category("Rent")

    private fun slices(vararg amounts: Pair<Category?, Double>) =
        pieSlices(amounts.map { CategoryAmount(category = it.first, amount = it.second) })

    @Test
    fun `wedges follow the shares and fill the circle`() {
        val result = slices(rent to 750.0, food to 250.0)

        result.map { it.sweep } shouldBe listOf(270f, 90f)
        result.map { it.start } shouldBe listOf(0f, 270f)
        result.map { it.percent } shouldBe listOf(75.0, 25.0)
    }

    @Test
    fun `no data, zero and negative amounts draw nothing`() {
        slices().isEmpty() shouldBe true
        slices(food to 0.0, rent to 0.0).isEmpty() shouldBe true
        slices(food to -10.0).isEmpty() shouldBe true
        slices(food to Double.NaN, rent to Double.POSITIVE_INFINITY).isEmpty() shouldBe true
    }

    @Test
    fun `zero and negative amounts next to real ones are left out without changing the shares`() {
        val result = slices(food to 100.0, rent to -50.0, null to 0.0)

        result.size shouldBe 1
        result.single().sweep shouldBe 360f
        result.single().percent shouldBe (100.0 plusOrMinus 1e-9)
    }

    @Test
    fun `the unspecified category gets a wedge of its own`() {
        val result = slices(food to 50.0, null to 50.0)

        result.map { it.category } shouldBe listOf(food, null)
        result[0].key shouldBe food.id
        (result[0].key == result[1].key) shouldBe false
    }

    @Test
    fun `a touch lands on the wedge under it, clockwise from twelve o'clock`() {
        val result = slices(rent to 750.0, food to 250.0)

        // Right of centre is 90 degrees clockwise: inside the first (270 degree) wedge.
        pieHit(result, x = 50f, y = 0f, radius = 100f)?.category shouldBe rent
        // Left of centre is 270 degrees: the start of the second wedge.
        pieHit(result, x = -50f, y = 0f, radius = 100f)?.category shouldBe food
        // Just left of twelve o'clock is the end of the second wedge.
        pieHit(result, x = -1f, y = -50f, radius = 100f)?.category shouldBe food
        // Just right of twelve o'clock is the start of the first.
        pieHit(result, x = 1f, y = -50f, radius = 100f)?.category shouldBe rent
    }

    @Test
    fun `a touch outside the circle or on an empty chart hits nothing`() {
        pieHit(slices(rent to 1.0), x = 150f, y = 0f, radius = 100f) shouldBe null
        pieHit(slices(), x = 0f, y = 10f, radius = 100f) shouldBe null
    }

    @Test
    fun `selection eases the dimming between the old and the new wedge`() {
        val selection = PieSelection(null)
        selection.alpha("a", 1f) shouldBe 1f

        selection.retarget("a")
        selection.alpha("b", 0f) shouldBe 1f
        selection.alpha("b", 1f) shouldBe (0.15f plusOrMinus 1e-6f)
        selection.alpha("a", 1f) shouldBe 1f
        selection.lift("a", 1f) shouldBe 1f
        selection.lift("b", 1f) shouldBe 0f
    }

    @Test
    fun `new data eases from the wedges that were on screen, and a new wedge grows from nothing`() {
        val before = slices(rent to 50.0, food to 50.0)
        val layout = PieLayout(before)
        val after = slices(rent to 75.0, food to 25.0, null to 25.0)
        layout.retarget(after, t = 1f)

        val newRent = after.first { it.category == rent }
        layout.sweep(newRent, 0f) shouldBe before[0].sweep
        layout.sweep(newRent, 1f) shouldBe newRent.sweep
        val added = after.first { it.category == null }
        layout.sweep(added, 0f) shouldBe 0f
        layout.sweep(added, 1f) shouldBe added.sweep
    }
}
