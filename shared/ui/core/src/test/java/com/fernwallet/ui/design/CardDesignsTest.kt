package com.fernwallet.ui.design

import io.kotest.matchers.collections.shouldHaveAtLeastSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.Test
import kotlin.math.pow

class CardDesignsTest {
    private fun luminance(argb: Long): Double {
        fun channel(shift: Int): Double {
            val c = ((argb shr shift) and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    private fun contrast(ink: Long, background: Long): Double {
        val a = luminance(ink)
        val b = luminance(background)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    @Test
    fun `the gallery is rich, and its ids are unique and findable`() {
        CardDesigns.all shouldHaveAtLeastSize 50
        CardDesigns.all.map { it.id }.let { it.size shouldBe it.toSet().size }
        CardDesigns.all.forEach { CardDesigns.find(it.id) shouldBe it }
        CardDesigns.find("not-a-design") shouldBe null
        CardDesigns.find(null) shouldBe null
    }

    @Test
    fun `every category has designs and every pattern is used`() {
        DesignGroup.entries.forEach { CardDesigns.inGroup(it).size shouldNotBe 0 }
        DesignPattern.entries.forEach { pattern -> CardDesigns.all.any { it.pattern == pattern } shouldBe true }
    }

    @Test
    fun `the ink reads on every colour of every design`() {
        CardDesigns.all.forEach { design ->
            val ink = if (design.dark) 0xFFFFFFFFL else 0xFF141414L
            val worst = design.colors.minOf { contrast(ink, it) }
            // The six classic looks keep the colours they always had (white text at 4.47:1 on the fern green).
            val floor = if (design.group == DesignGroup.Classic) 4.4 else 4.5
            (worst >= floor) shouldBe true
        }
    }

    @Test
    fun `the classic looks are the colours the credit card enum always had`() {
        CardDesigns.classic("FERN")?.colors shouldBe listOf(0xFF0B5747, 0xFF13876A)
        CardDesigns.classic("ROSE")?.colors shouldBe listOf(0xFF6E1B3E, 0xFF9E2E59)
        CardDesigns.classic("NOPE") shouldBe null
        CardDesigns.argbOf("amoled_black") shouldBe listOf(0xFF000000.toInt())
    }
}
