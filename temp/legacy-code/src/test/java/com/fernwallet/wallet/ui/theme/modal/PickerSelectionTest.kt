package com.fernwallet.wallet.ui.theme.modal

import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.ui.logo.LogoCategory
import com.fernwallet.ui.logo.Logos
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.shouldBe
import org.junit.Test

/** ICO-05: one picker for icons and logos: what the logos add to it, and how a choice becomes an appearance. */
class PickerSelectionTest {
    private val withLogos = IconIndex(ICON_CATALOG + LOGO_ENTRIES, ICON_CATEGORIES)

    @Test
    fun `every logo of the registry but the generic ones is an entry in one of the categories`() {
        val offered = Logos.all.filter { it.category != LogoCategory.Generic }
        LOGO_ENTRIES.mapNotNull { it.logoKey() }.sorted() shouldBe offered.map { it.id }.sorted()
        LOGO_ENTRIES.forEach { it.category shouldBeInRange 0..ICON_CATEGORIES.lastIndex }
        (ICON_CATALOG + LOGO_ENTRIES).map { it.id }.let { it.size shouldBe it.toSet().size }
    }

    @Test
    fun `a logo is in the category that fits it`() {
        fun category(key: String) = ICON_CATEGORIES[LOGO_ENTRIES.first { it.logoKey() == key }.category].title
        category("hdfcbank") shouldBe "Banking & Payments"
        category("visa") shouldBe "Banking & Payments"
        category("zerodha") shouldBe "Savings & Investments"
        category("bitcoin") shouldBe "Cryptocurrency"
    }

    @Test
    fun `the generic logos are not offered twice but their keys still resolve`() {
        LOGO_ENTRIES.mapNotNull { it.logoKey() } shouldNotContain "generic_wallet"
        Logos.all.map { it.id } shouldContain "generic_wallet"
        Logos.find("generic_bank")?.name shouldBe "Bank"
        pickerSelectionOf("account", AccountAppearance(logoKey = "generic_bank")) shouldBe
            PickerSelection.Logo("generic_bank")
    }

    @Test
    fun `search finds logos by name and alias, with the icons`() {
        withLogos.search("hdfc").map { it.id } shouldContain "logo_hdfcbank"
        withLogos.search("state bank of india").map { it.id } shouldContain "logo_sbi"
        withLogos.search("yono").map { it.id } shouldContain "logo_sbi"
        withLogos.search("bank").map { it.id }.let {
            it shouldContain "bank"
            it shouldContain "logo_hdfcbank"
        }
        // The icon list alone never offers a logo.
        IconIndex(ICON_CATALOG, ICON_CATEGORIES).search("hdfc").map { it.id } shouldNotContain "logo_hdfcbank"
    }

    @Test
    fun `the aliases the logo search had still find their logo`() {
        withLogos.search("kotak 811").map { it.id } shouldContain "logo_kotak"
        withLogos.search("INDIE").map { it.id } shouldContain "logo_indusind"
        withLogos.search("amex").map { it.id } shouldContain "logo_americanexpress"
        withLogos.search("gpay").map { it.id } shouldContain "logo_googlepay"
    }

    @Test
    fun `an exact logo name ranks first`() {
        // Exactly named: the logo and the icon that stands in for the brand come before everything else.
        withLogos.search("paypal").take(2).map { it.id }.toSet() shouldBe setOf("logo_paypal", "ic_vue_brands_paypal")
        withLogos.search("citi").first().id shouldBe "logo_citi"
    }

    @Test
    fun `an icon, a logo, the initials and an image replace one another`() {
        val logo = AccountAppearance(logoKey = "hdfcbank")
        val image = AccountAppearance(logoKey = "hdfcbank", customLogoPath = "/files/a.png")
        AccountAppearance.Default.with(PickerSelection.Logo("sbi")).logoKey shouldBe "sbi"
        logo.with(PickerSelection.Icon("ic_vue_tabler_pizza")) shouldBe AccountAppearance.Default
        logo.with(PickerSelection.Initials).logoKey shouldBe Logos.InitialsKey
        image.with(PickerSelection.Logo("sbi")).customLogoPath shouldBe null
        logo.with(PickerSelection.CustomImage("/files/b.png")).customLogoPath shouldBe "/files/b.png"
    }

    @Test
    fun `the picker starts from what the account has, an image first`() {
        pickerSelectionOf("ic_vue_tabler_pizza", AccountAppearance.Default) shouldBe
            PickerSelection.Icon("ic_vue_tabler_pizza")
        pickerSelectionOf("account", AccountAppearance(logoKey = "sbi")) shouldBe PickerSelection.Logo("sbi")
        pickerSelectionOf("account", AccountAppearance(logoKey = Logos.InitialsKey)) shouldBe PickerSelection.Initials
        pickerSelectionOf("account", AccountAppearance(logoKey = "sbi", customLogoPath = "/f.png")) shouldBe
            PickerSelection.CustomImage("/f.png")
        pickerSelectionOf(null, AccountAppearance.Default) shouldBe null
        pickerSelectionOf("account", AccountAppearance(logoKey = "unknown")) shouldBe PickerSelection.Icon("account")
    }
}
