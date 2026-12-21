package com.fernwallet.creditcards

import com.fernwallet.creditcards.edit.CardForm
import com.fernwallet.creditcards.edit.CardFormField
import com.fernwallet.creditcards.edit.CardFormResult
import com.fernwallet.creditcards.edit.CardFormValidator
import com.fernwallet.creditcards.edit.isArtChosen
import com.fernwallet.creditcards.edit.isListedAs
import com.fernwallet.creditcards.edit.withBackground
import com.fernwallet.creditcards.edit.withPicked
import com.fernwallet.data.creditcard.CatalogueBank
import com.fernwallet.wallet.ui.theme.modal.PickerSelection
import com.fernwallet.creditcards.edit.withListedBank
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.creditcard.CardAppearance
import com.fernwallet.ui.logo.Logos
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

/** The card's icon and background: how a bank, an icon and a background choice combine, and what saving keeps. */
class CardArtTest {
    private val hdfc = Logos.find("hdfcbank")!!
    private val dbs = Logos.find("dbsbank")!!

    @Test
    fun `choosing a bank gives the card its logo`() {
        val form = CardForm().withListedBank(hdfc, knownBankId = "hdfc-bank")
        form.bankId shouldBe "hdfc-bank"
        form.useCustomBank shouldBe false
        form.art.logoKey shouldBe "hdfcbank"
    }

    @Test
    fun `a bank the card catalogue lacks becomes a custom bank under its listed name`() {
        val form = CardForm().withListedBank(dbs, knownBankId = null)
        form.bankId shouldBe null
        form.useCustomBank shouldBe true
        form.customBankName shouldBe "DBS Bank"
        form.art.logoKey shouldBe "dbsbank"
    }

    @Test
    fun `a bank follows until the user chooses the icon, then never replaces it`() {
        val first = CardForm().withListedBank(hdfc, "hdfc-bank")
        // Changing bank changes the logo: the bank is not locking it.
        first.withListedBank(dbs, null).art.logoKey shouldBe "dbsbank"

        val chosen = first.copy(art = first.art.copy(logoKey = null, customLogoPath = "logo.png"), artManual = true)
        val other = chosen.withListedBank(dbs, null)
        other.art.customLogoPath shouldBe "logo.png"
        other.art.logoKey shouldBe null
        other.customBankName shouldBe "DBS Bank"
    }

    @Test
    fun `a classic design is the card's own look and any other is its art`() {
        val base = CardForm(appearance = CardAppearance.FERN, art = AccountAppearance(logoKey = "hdfcbank"))

        val classic = base.withBackground(
            base.art.copy(
                backgroundStyle = AccountBackgroundStyle.Gradient,
                backgroundColors = listOf(1, 2),
                backgroundDesign = "classic_rose",
            )
        )
        classic.appearance shouldBe CardAppearance.ROSE
        classic.art.backgroundDesign shouldBe null
        classic.art.backgroundStyle shouldBe AccountBackgroundStyle.Solid
        classic.art.logoKey shouldBe "hdfcbank" // the icon is not touched

        val other = base.withBackground(base.art.copy(backgroundDesign = "navy_navy"))
        other.appearance shouldBe CardAppearance.FERN
        other.art.backgroundDesign shouldBe "navy_navy"
        other.art.logoKey shouldBe "hdfcbank"
    }

    @Test
    fun `a catalogue bank is the listed bank by any of its names, so its products stay`() {
        val hsbc = Logos.find("hsbc")!!
        val catalogued = CatalogueBank(
            id = "hsbc-india",
            name = "Hong Kong and Shanghai Banking Corporation Limited",
            displayName = "HSBC India",
            aliases = listOf("HSBC"),
            category = "FOREIGN",
        )
        catalogued.isListedAs(hsbc) shouldBe true
        catalogued.isListedAs(hdfc) shouldBe false
        val citibank = CatalogueBank("x", "Citibank N.A.", "Citibank", aliases = listOf("Citi"), category = "FOREIGN")
        citibank.isListedAs(Logos.find("citi")!!) shouldBe true
    }

    @Test
    fun `removing the image with no icon behind it clears it, and an icon counts as a choice`() {
        val withImage = CardForm(art = AccountAppearance(customLogoPath = "logo.png"))
        withImage.withPicked(null).art.customLogoPath shouldBe null
        withImage.withPicked(PickerSelection.Icon("cash")).icon shouldBe "cash"
        withImage.withPicked(PickerSelection.Icon("cash")).art.customLogoPath shouldBe null
        isArtChosen(AccountAppearance.Default, "cash") shouldBe true
        isArtChosen(AccountAppearance(logoKey = "hdfcbank"), null) shouldBe true
        isArtChosen(AccountAppearance.Default, null) shouldBe false
    }

    @Test
    fun `saving without a credit limit keeps it empty and never makes it zero`() {
        val form = CardForm(
            nickname = "Travel",
            currency = "INR",
            customBankName = "Anywhere Bank",
            useCustomBank = true,
            creditLimit = "",
            openingDate = LocalDate.of(2025, 1, 1),
        )
        val result = CardFormValidator.validate(form, AccountId(UUID.randomUUID()), null, LocalDate.of(2025, 6, 1))
        result.shouldBeInstanceOf<CardFormResult.Valid>().card.creditLimit shouldBe null

        val zero = CardFormValidator.validate(
            form.copy(creditLimit = "0"),
            AccountId(UUID.randomUUID()),
            null,
            LocalDate.of(2025, 6, 1)
        )
        zero.shouldBeInstanceOf<CardFormResult.Invalid>().errors.keys shouldBe setOf(CardFormField.LIMIT)
    }
}
