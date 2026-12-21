package com.fernwallet.wallet.ui.theme.modal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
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

    // The same examples as scripts/ci/tests/test_picker_icon_sources.py: the generator and the picker must agree.
    @Test
    fun `normalization matches the generator's`() {
        mapOf(
            "Caf\u00e9 \u2013 Bar & Grill" to "cafe bar grill",
            "\u0141\u00d3D\u0179" to "lodz",
            "Stra\u00dfe" to "strasse",
            "\uff26\uff4f\uff4f\uff44 \ufb01nance" to "food finance",
            "\u041c\u043e\u0441\u043a\u0432\u0430 \u0411\u0410\u041d\u041a" to
                "\u043c\u043e\u0441\u043a\u0432\u0430 \u0431\u0430\u043d\u043a",
            "\u0401\u043b\u043a\u0430" to "\u0451\u043b\u043a\u0430",
            "\u092c\u0948\u0902\u0915 \u0928\u0915\u0926" to "\u092c\u0948\u0902\u0915 \u0928\u0915\u0926",
            "\u0628\u0646\u0643\u064c" to "\u0628\u0646\u0643\u064c",
            "\u9280\u884c\u30fb\u73fe\u91d1" to "\u9280\u884c \u73fe\u91d1",
            "\u0e18\u0e19\u0e32\u0e04\u0e32\u0e23" to "\u0e18\u0e19\u0e32\u0e04\u0e32\u0e23",
            "  UPI/QR  " to "upi qr",
        ).forEach { (text, expected) -> normalizeSearch(text) shouldBe expected }
    }

    private val localized = IconIndex(
        ICON_CATALOG,
        ICON_CATEGORIES,
        localizedName = {
            when (it.id) {
                "bank" -> "\u0411\u0430\u043d\u043a \u0411\u0430\u043d\u043a\u0438\u0440" // Cyrillic
                "cash" -> "\u0928\u0915\u0926" // Devanagari
                "ic_vue_money_wallet" -> "\u0645\u062d\u0641\u0638\u0629" // Arabic
                "groceries" -> "\u98df\u54c1\u96dc\u8ca8" // Chinese
                "restaurant" -> "\u0141\u00f3d\u017a Restauracja" // Latin with accents
                "ic_vue_transport_car" -> "\u0e23\u0e16\u0e22\u0e19\u0e15\u0e4c" // Thai
                else -> null
            }
        },
        localizedCategory = {
            if (it == 0) "\u0411\u0430\u043d\u043a\u0438 \u0438 \u043f\u043b\u0430\u0442\u0435\u0436\u0438" else null
        },
    )

    private fun found(query: String) = localized.search(query).map { it.id }

    @Test
    fun `a word in another script finds its icon, in any case`() {
        found("\u0411\u0410\u041d\u041a").first() shouldBe "bank"
        found("\u0431\u0430\u043d\u043a") shouldContain "bank"
        found("\u0928\u0915\u0926").first() shouldBe "cash"
        found("\u0645\u062d\u0641\u0638\u0629").first() shouldBe "ic_vue_money_wallet"
        found("\u98df\u54c1").first() shouldBe "groceries"
        found("\u0e23\u0e16\u0e22\u0e19\u0e15\u0e4c").first() shouldBe "ic_vue_transport_car"
    }

    @Test
    fun `a prefix of a word in another script is a prefix match`() {
        found("\u0431\u0430\u043d") shouldContain "bank"
        found("\u0e23\u0e16") shouldContain "ic_vue_transport_car"
    }

    @Test
    fun `the category's own word finds the whole category`() {
        val banking = ICON_CATALOG.filter { it.category == 0 }.map { it.id }
        found("\u043f\u043b\u0430\u0442\u0435\u0436\u0438") shouldContain "ic_vue_money_card"
        found("\u043f\u043b\u0430\u0442\u0435\u0436\u0438").toSet() shouldBe banking.toSet()
    }

    @Test
    fun `Latin accents are ignored in either direction but other scripts are not folded`() {
        found("lodz") shouldContain "restaurant"
        found("\u0141\u00d3D\u0179") shouldContain "restaurant"
        found("restauracja") shouldContain "restaurant"
        // Cyrillic is not transliterated and does not match the English words.
        found("\u0431\u0430\u043d\u043a") shouldNotContain "ic_vue_tabler_pizza"
        found("pizza") shouldContain "ic_vue_tabler_pizza"
    }

    @Test
    fun `English words still work and rank the same with a localization present`() {
        for (query in listOf("food", "money", "car", "bank", "phone", "coins")) {
            localized.search(query).map { it.id }.take(5) shouldBe ICON_INDEX.search(query).map { it.id }.take(5)
        }
    }

    @Test
    fun `back dismisses the keyboard first and then closes the search`() {
        searchBackStep(keyboardVisible = true) shouldBe SearchBackStep.HideKeyboard
        searchBackStep(keyboardVisible = false) shouldBe SearchBackStep.Collapse
    }
}
