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

    private fun PieSlice.lifted(dx: Float) = PieWedge(this, start, sweep, dx = dx)

    private fun hit(slices: List<PieSlice>, x: Float, y: Float) =
        pieHit(slices.map { it.asWedge() }, x, y, radius = 100f)?.slice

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
        hit(result, x = 50f, y = 0f)?.category shouldBe rent
        // Left of centre is 270 degrees: the start of the second wedge.
        hit(result, x = -50f, y = 0f)?.category shouldBe food
        // Just left of twelve o'clock is the end of the second wedge.
        hit(result, x = -1f, y = -50f)?.category shouldBe food
        // Just right of twelve o'clock is the start of the first.
        hit(result, x = 1f, y = -50f)?.category shouldBe rent
    }

    @Test
    fun `a touch outside the circle or on an empty chart hits nothing`() {
        hit(slices(rent to 1.0), x = 150f, y = 0f) shouldBe null
        hit(slices(), x = 0f, y = 10f) shouldBe null
    }

    @Test
    fun `selection eases the dimming and the lift between the old and the new wedge`() {
        val selection = PieSelection(null)
        selection.alpha("a") shouldBe 1f

        selection.retarget("a", listOf("a", "b"))
        selection.progress = 0f
        selection.alpha("b") shouldBe 1f
        selection.progress = 1f
        selection.alpha("b") shouldBe (0.15f plusOrMinus 1e-6f)
        selection.alpha("a") shouldBe 1f
        selection.lift("a") shouldBe 1f
        selection.lift("b") shouldBe 0f
    }

    @Test
    fun `changing the selection half way starts from what each wedge shows, with no jump`() {
        val selection = PieSelection(null)
        selection.retarget("a", listOf("a", "b", "c"))
        selection.progress = 0.5f
        val bDim = selection.alpha("b")
        val aLift = selection.lift("a")
        (bDim < 1f && bDim > 0.15f) shouldBe true
        (aLift > 0f && aLift < 1f) shouldBe true

        // The user picks another wedge before the first has settled.
        selection.retarget("c", listOf("a", "b", "c"))
        selection.progress = 0f
        selection.alpha("b") shouldBe (bDim plusOrMinus 1e-6f)
        selection.lift("a") shouldBe (aLift plusOrMinus 1e-6f)
        selection.progress = 1f
        selection.alpha("c") shouldBe 1f
        selection.lift("a") shouldBe 0f
    }

    @Test
    fun `choosing the selection that is already shown starts nothing`() {
        val selection = PieSelection("a")
        selection.retarget("a", listOf("a", "b")) shouldBe false
        selection.retarget(null, listOf("a", "b")) shouldBe true
    }

    private fun PieLayout.assertTiles(t: Float) {
        val wedges = arrange(t)
        var end = 0f
        for (wedge in wedges) {
            wedge.start shouldBe (end plusOrMinus 1e-3f)
            (wedge.sweep >= 0f) shouldBe true
            end = wedge.start + wedge.sweep
        }
        end shouldBe (360f plusOrMinus 1e-2f)
    }

    private fun PieLayout.sweepOf(category: Category?, t: Float) = arrange(t).single { it.slice.category == category }

    @Test
    fun `new data eases from the wedges that were on screen, and a new wedge grows from nothing`() {
        val before = slices(rent to 50.0, food to 50.0)
        val layout = PieLayout(before)
        val after = slices(rent to 75.0, food to 25.0, null to 25.0)
        layout.retarget(after)

        layout.sweepOf(rent, 0f).sweep shouldBe before[0].sweep
        layout.sweepOf(rent, 1f).sweep shouldBe after.first { it.category == rent }.sweep
        layout.sweepOf(null, 0f).sweep shouldBe 0f
        layout.sweepOf(null, 1f).sweep shouldBe after.first { it.category == null }.sweep
        for (t in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) layout.assertTiles(t)
    }

    @Test
    fun `two categories that swap places never overlap or leave a gap on the way`() {
        val a = category("A")
        val b = category("B")
        val layout = PieLayout(slices(a to 50.0, b to 50.0))
        layout.retarget(slices(b to 50.0, a to 50.0))

        for (i in 0..20) layout.assertTiles(i / 20f)
        // The ends are exactly the old and the new picture.
        layout.arrange(0f).map { it.slice.category } shouldBe listOf(a, b)
        layout.arrange(1f).map { it.slice.category } shouldBe listOf(b, a)
    }

    @Test
    fun `a full reversal of a ranking keeps the circle tiled at every step`() {
        val cats = (1..6).map { category("C$it") }
        val amounts = cats.map { it to (it.name.value.drop(1).toDouble() * 10) }
        val layout = PieLayout(slices(*amounts.toTypedArray()))
        layout.retarget(slices(*amounts.reversed().toTypedArray()))

        for (i in 0..40) layout.assertTiles(i / 40f)
    }

    @Test
    fun `a category that leaves shrinks to nothing, and retargeting mid-morph starts from what was shown`() {
        val layout = PieLayout(slices(rent to 60.0, food to 40.0))
        layout.retarget(slices(rent to 100.0))
        layout.sweepOf(food, 0f).sweep shouldBe 144f
        layout.sweepOf(food, 0.5f).sweep shouldBe (72f plusOrMinus 1e-3f)
        layout.sweepOf(food, 1f).sweep shouldBe 0f

        // Halfway through, new data arrives: the next morph begins from the half-way picture, still a full circle.
        val halfway = layout.arrange(0.5f).associate { it.slice.category to it.sweep }
        layout.progress = 0.5f
        layout.retarget(slices(food to 50.0, rent to 50.0))
        layout.sweepOf(rent, 0f).sweep shouldBe (halfway.getValue(rent) plusOrMinus 1e-3f)
        layout.sweepOf(food, 0f).sweep shouldBe (halfway.getValue(food) plusOrMinus 1e-3f)
        for (i in 0..10) layout.assertTiles(i / 10f)
    }

    @Test
    fun `a touch lands on the wedge as painted, including a lifted one`() {
        val result = slices(rent to 750.0, food to 250.0)
        val painted = listOf(result[0].asWedge(), result[1].lifted(dx = -30f))

        // 250 degrees is food's wedge; food is lifted 30px left, so the point just left of the old edge belongs to it.
        pieHit(painted, x = -110f, y = 0f, radius = 100f)?.slice?.category shouldBe food
        // Without the lift that point is outside the circle.
        pieHit(result.map { it.asWedge() }, x = -110f, y = 0f, radius = 100f) shouldBe null
        // The lifted wedge no longer covers the right-hand side of the centre.
        pieHit(painted, x = 50f, y = 0f, radius = 100f)?.slice?.category shouldBe rent
    }

    @Test
    fun `where a lifted wedge overlaps its neighbour the one drawn on top wins`() {
        val result = slices(rent to 500.0, food to 500.0)
        // Food (the second, drawn last) is lifted towards rent's side and covers a point both contain.
        val painted = listOf(result[0].asWedge(), result[1].lifted(dx = 40f))
        pieHit(painted, x = 20f, y = 0f, radius = 100f)?.slice?.category shouldBe food
        // A point only rent's wedge reaches still lands on rent.
        pieHit(painted, x = 50f, y = 50f, radius = 100f)?.slice?.category shouldBe rent
    }

    @Test
    fun `a spring that overshoots or undershoots never gives a wedge a negative sweep or a gap`() {
        val a = category("A")
        val b = category("B")
        val layout = PieLayout(slices(a to 80.0, b to 20.0))
        layout.retarget(slices(a to 10.0, b to 90.0))

        // Progress as an under-damped spring would report it: past 1, and below 0 on the way back.
        for (t in listOf(-0.3f, -0.05f, 0f, 0.5f, 1f, 1.08f, 1.35f, 2f)) {
            val wedges = layout.arrange(t)
            wedges.forEach { (it.sweep >= 0f) shouldBe true }
            layout.assertTiles(t)
        }
        layout.arrange(1.35f).map { it.sweep } shouldBe layout.arrange(1f).map { it.sweep }
        layout.arrange(-0.3f).map { it.sweep } shouldBe layout.arrange(0f).map { it.sweep }
    }

    @Test
    fun `categories that leave, return and swap in rapid succession keep a full tiled circle`() {
        val cats = (1..5).map { category("R$it") }
        val layout = PieLayout(slices(*cats.mapIndexed { i, c -> c to (i + 1) * 10.0 }.toTypedArray()))
        var step = 0
        // Ten changes, each arriving at an arbitrary point of the previous one.
        for (round in 0 until 10) {
            val keep = cats.filterIndexed { i, _ -> (i + round) % 4 != 0 }
            val next = slices(*keep.mapIndexed { i, c -> c to ((i + round) % 5 + 1) * 7.0 }.toTypedArray())
            layout.progress = (round % 4) * 0.3f
            layout.retarget(next)
            for (i in 0..10) {
                val wedges = layout.arrange(i / 10f)
                wedges.forEach { (it.sweep >= 0f && it.sweep.isFinite()) shouldBe true }
                layout.assertTiles(i / 10f)
                step++
            }
        }
        step shouldBe 110
    }

    @Test
    fun `retargeting to the data already shown does nothing, and settling drops wedges that left`() {
        val layout = PieLayout(slices(rent to 60.0, food to 40.0))
        layout.retarget(slices(rent to 60.0, food to 40.0)) shouldBe false

        layout.retarget(slices(rent to 100.0)) shouldBe true
        layout.arrange(1f).size shouldBe 2 // food is still there, with nothing left to draw
        layout.settle()
        layout.arrange(1f).map { it.slice.category } shouldBe listOf(rent)
        layout.retarget(slices(rent to 100.0)) shouldBe false
    }
}
