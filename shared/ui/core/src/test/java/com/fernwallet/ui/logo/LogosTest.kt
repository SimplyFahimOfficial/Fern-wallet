package com.fernwallet.ui.logo

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.junit.Test

class LogosTest {
    @Test
    fun `ids are unique and the initials key isn't a logo`() {
        Logos.all.map { it.id }.toSet().size shouldBe Logos.all.size
        Logos.find(Logos.InitialsKey) shouldBe null
    }

    @Test
    fun `aliases are kept for the picker's search`() {
        Logos.find("kotak")?.aliases?.shouldContain("kotak 811")
        Logos.find("indusind")?.aliases?.shouldContain("indie")
        Logos.find("americanexpress")?.aliases?.shouldContain("amex")
        Logos.find("googlepay")?.aliases?.shouldContain("gpay")
    }

    @Test
    fun `every logo has a category and the cards are cards`() {
        Logos.all.filter { it.category == LogoCategory.Cards }.map { it.id } shouldContain "visa"
        Logos.all.filter { it.category == LogoCategory.Cards }.map { it.id } shouldNotContain "hdfcbank"
    }

    @Test
    fun `initials take the significant words`() {
        initialsOf("Bank of Baroda") shouldBe "BB"
        initialsOf("IDFC FIRST Bank") shouldBe "IF"
        initialsOf("slice") shouldBe "S"
        initialsOf("811") shouldBe "8"
        initialsOf("  ") shouldBe "?"
    }
}
