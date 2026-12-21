package com.fernwallet.ui.logo

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveAtLeastSize
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.Test
import java.util.Locale

class BankCatalogTest {
    private val english = Locale.ENGLISH

    private fun ids(query: String) = BankCatalog.search(query, english).map { it.id }

    @Test
    fun `the catalogue is large, unique and has no artwork or initials made up for it`() {
        BankCatalog.specs shouldHaveAtLeastSize 400
        Logos.all.map { it.id }.let { it.size shouldBe it.toSet().size }
        // Names are not repeated either: a second "HDFC Bank" would only confuse the list.
        BankCatalog.banks.map { BankCatalog.fold(it.name) }.let { it.size shouldBe it.toSet().size }
        BankCatalog.specs.forEach { spec ->
            (spec.art is LogoArt.Glyph) shouldBe true // a pictogram of its kind, never initials
            spec.brandColor shouldNotBe null
            spec.country shouldNotBe null
            spec.kind shouldNotBe null
        }
    }

    @Test
    fun `every country of the catalogue belongs to a region`() {
        BankCatalog.banks.mapNotNull { it.country }.toSet().forEach { country ->
            (BankCatalog.regionOf(country) != Region.Global) shouldBe true
        }
    }

    @Test
    fun `every region is covered, and the Indian institutions of the brief are there`() {
        val regions = BankCatalog.banks.map { BankCatalog.regionOf(it.country) }.toSet()
        Region.entries.filter { it != Region.Global }.forEach { regions shouldContain it }
        listOf(
            "sbi", "hdfcbank", "icicibank", "axisbank", "kotak", "pnb", "bankofbaroda", "canara", "federal",
            "idfcfirst", "aubank", "indusind", "rblbank", "yesbank", "unionbank", "indianbank", "slice", "jupiter",
            "fi", "onecard",
            "cred", "paytm", "phonepe", "googlepay", "amazonpay",
        ).forEach { Logos.find(it) shouldNotBe null }
    }

    @Test
    fun `search finds a bank by name, abbreviation, alias, country and ignores case and accents`() {
        ids("state bank") shouldContain "sbi"
        ids("SBI").first() shouldBe "sbi"
        ids("rbl") shouldContain "rblbank"
        ids("hdfc").first() shouldBe "hdfcbank"
        ids("amex") shouldContain "americanexpress"
        ids("societe generale") shouldContain "societegenerale"
        ids("Société Générale") shouldContain "societegenerale"
        ids("nubank").first() shouldBe "nubank"
        ids("india") shouldContain "rblbank"
        ids("brazil") shouldContain "nubank"
        ids("GB") shouldContain "monzo"
        BankCatalog.search("zzzzqq", english) shouldBe emptyList()
        BankCatalog.search("   ", english) shouldBe emptyList()
    }

    @Test
    fun `a name ranks above an alias above the country, and every word has to match`() {
        val order = ids("barclays")
        order.first() shouldBe "barclays"
        ids("bank of baroda") shouldContainExactly listOf("bankofbaroda")
        ids("chase uk").first() shouldBe "chasegb"
    }

    @Test
    fun `the first view is short, local first, and falls back for a country that has none`() {
        val india = BankCatalog.suggestions("IN").map { it.id }
        india.size shouldBe 12
        india.first() shouldBe "sbi"
        india shouldNotContain "visa" // a network is not a bank to pick
        BankCatalog.suggestions("US").first().country shouldBe "US"
        // A country without entries gets its region's banks, an unknown one the large markets.
        BankCatalog.suggestions("ZW").isNotEmpty() shouldBe true
        BankCatalog.suggestions(null).isNotEmpty() shouldBe true
    }

    @Test
    fun `browsing groups by country with the device's country, then its region, first`() {
        val groups = BankCatalog.grouped("IN", english)
        groups.first().first shouldBe "IN"
        val countries = groups.mapNotNull { it.first }
        // The rest of South Asia comes before any other region.
        countries.take(5).toSet() shouldBe setOf("IN", "PK", "BD", "LK", "NP")
        groups.sumOf { it.second.size } shouldBe BankCatalog.banks.size
        groups.last().first shouldBe null // global entries last
    }

    @Test
    fun `match reads a name or alias and nothing else`() {
        BankCatalog.match("HDFC Bank")?.id shouldBe "hdfcbank"
        BankCatalog.match("hdfc")?.id shouldBe "hdfcbank"
        BankCatalog.match("A bank nobody has heard of") shouldBe null
        BankCatalog.regionOf("IN") shouldBe Region.SouthAsia
        BankCatalog.countryName("IN", english) shouldBe "India"
    }

    @Test
    fun `search ranks better than it filters`() {
        // "hdfc" reaches the bank before its broker, by position in the ranking.
        ids("hdfc").indexOf("hdfcbank") shouldBe 0
        (ids("hdfc").indexOf("hdfcsecurities") > 0) shouldBe true
        ids("bank").size shouldBeGreaterThan 100
    }
}
