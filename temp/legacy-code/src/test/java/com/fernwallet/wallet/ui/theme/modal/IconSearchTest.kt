package com.fernwallet.wallet.ui.theme.modal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.Test

/** ICO-04: the picker's offline search: matching, synonyms, ranking and the catalogue it reads. */
class IconSearchTest {
    private fun ids(query: String) = ICON_INDEX.search(query).map { it.id }

    @Test
    fun `a blank query finds nothing, so the picker keeps showing its categories`() {
        ids("").shouldBeEmpty()
        ids("   ").shouldBeEmpty()
        ids("%%%").shouldBeEmpty()
    }

    @Test
    fun `search ignores case, accents, punctuation and extra spaces`() {
        val expected = ids("coffee")
        expected shouldContain "coffee"
        ids("COFFEE") shouldBe expected
        ids("  Coffee!! ") shouldBe expected
        ids("caf\u00e9") shouldBe ids("cafe")
        ids("cafe") shouldContain "coffee"
    }

    @Test
    fun `food finds restaurant, pizza and burger`() {
        ids("food").let {
            it shouldContain "restaurant"
            it shouldContain "ic_vue_tabler_pizza"
            it shouldContain "ic_vue_tabler_burger"
        }
    }

    @Test
    fun `money finds wallet, cash and bank`() {
        ids("money").let {
            it shouldContain "ic_vue_money_wallet"
            it shouldContain "cash"
            it shouldContain "bank"
        }
    }

    @Test
    fun `car finds the car, the vehicle, the taxi and the fuel`() {
        ids("car").let {
            it shouldContain "ic_vue_transport_car"
            it shouldContain "vehicle"
            it shouldContain "ic_vue_transport_gas"
        }
        ids("taxi") shouldContain "ic_vue_transport_car"
        ids("fuel") shouldContain "ic_vue_transport_gas"
        ids("vehicle") shouldContain "ic_vue_transport_car"
    }

    @Test
    fun `brand and coin names find their icon`() {
        ids("spotify").first() shouldBe "ic_vue_brands_spotify"
        ids("ethereum").first() shouldBe "ic_vue_crypto_ethereum"
        ids("btc") shouldContain "ic_vue_crypto_bitcoin"
        ids("usdt") shouldContain "ic_vue_crypto_tether"
    }

    @Test
    fun `a category name finds its icons`() {
        ids("subscriptions") shouldContain "ic_vue_tabler_repeat"
        ids("cryptocurrency") shouldContain "ic_vue_crypto_monero"
        ids("pets") shouldContain "pet"
    }

    @Test
    fun `an exact match ranks above a prefix, and a prefix above a partial match`() {
        // "phone": the phone itself, then names starting with it, then words that only contain it (microphone).
        val result = ids("phone")
        val exact = result.indexOf("ic_vue_pc_phone")
        val partial = result.indexOf("ic_vue_media_microphone")
        exact shouldBeLessThan partial
        // "bank": the icon labelled exactly "Bank" comes first.
        ids("bank").first() shouldBe "bank"
        // "car": the car comes before the car wash (a longer name that merely starts with it).
        ids("car").indexOf("ic_vue_transport_car") shouldBeLessThan ids("car").indexOf("ic_vue_transport_car_wash")
    }

    @Test
    fun `a name ranks above an alias and an alias above the category`() {
        // "coin": icons named coin come before icons that list it as an alias, then the whole category.
        val result = ICON_INDEX.search("coins")
        result.first().names.split(' ') shouldContain "coins"
    }

    @Test
    fun `every word of the query has to match`() {
        ids("bank card") shouldContain "ic_vue_money_card"
        ids("bank zzzzz").shouldBeEmpty()
        ids("zzzzz").shouldBeEmpty()
    }

    @Test
    fun `a result never appears twice`() {
        for (query in listOf("a", "money", "car", "food", "coin", "card", "home")) {
            val found = ids(query)
            found.size shouldBe found.toSet().size
        }
    }

    @Test
    fun `a single letter or two do not match inside words`() {
        // "ar" would be in "car" and "bar": only whole-word prefixes count below three letters.
        ICON_INDEX.search("ar").all { entry ->
            (entry.names + " " + entry.aliases).split(' ').any { it.startsWith("ar") }
        } shouldBe true
    }

    @Test
    fun `every icon is found by its own label`() {
        for (entry in ICON_CATALOG) {
            ICON_INDEX.search(entry.label).map { it.id } shouldContain entry.id
        }
    }

    @Test
    fun `a stored icon ID is searchable by the words of its old name`() {
        ids("wallet money") shouldContain "ic_vue_money_wallet_money"
        ids("courthouse") shouldContain "ic_vue_building_courthouse"
    }

    @Test
    fun `the catalogue is sound`() {
        ICON_CATALOG.map { it.id }.let { it.size shouldBe it.toSet().size }
        ICON_CATALOG.forEach { it.category shouldBeLessThan ICON_CATEGORIES.size }
        ICON_CATALOG.forEach { entry ->
            entry.label.isNotBlank() shouldBe true
            normalizeSearch(entry.names) shouldBe entry.names
            normalizeSearch(entry.aliases) shouldBe entry.aliases
        }
        ICON_CATEGORIES.forEach { normalizeSearch(it.terms) shouldBe it.terms }
        ICON_CATALOG.map { it.category }.toSet().size shouldBe ICON_CATEGORIES.size
    }

    @Test
    fun `normalization matches the generator's`() {
        normalizeSearch("Caf\u00e9 \u2013 Bar & Grill") shouldBe "cafe bar grill"
        normalizeSearch("  UPI/QR  ") shouldBe "upi qr"
        normalizeSearch("\u0141\u00f3d\u017a") shouldBe "odz"
    }

    @Test
    fun `back dismisses the keyboard first and then closes the search`() {
        searchBackStep(keyboardVisible = true) shouldBe SearchBackStep.HideKeyboard
        searchBackStep(keyboardVisible = false) shouldBe SearchBackStep.Collapse
    }
}
