package com.fernwallet.creditcards

import com.fernwallet.creditcards.edit.BankLinks
import com.fernwallet.creditcards.edit.CardForm
import com.fernwallet.creditcards.edit.withListedBank
import com.fernwallet.data.creditcard.CardCatalogue
import com.fernwallet.ui.logo.BankCatalog
import com.fernwallet.ui.logo.Logos
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.Test

/** The explicit links between the worldwide bank list and the card catalogue: complete, one to one, never guessed. */
class BankLinksTest {
    private val catalogue = CardCatalogue()

    @Test
    fun `every catalogue bank is linked once, to a bank of the list that exists`() {
        catalogue.banks.size shouldBe 48
        BankLinks.all.map { it.second } shouldContainExactlyInAnyOrder catalogue.banks.map { it.id }
        BankLinks.all.map { it.first }.let { it.size shouldBe it.toSet().size }
        BankLinks.all.forEach { (listId, catalogueId) ->
            Logos.find(listId) shouldNotBe null
            catalogue.bank(catalogueId) shouldNotBe null
            BankLinks.listIdOf(catalogueId) shouldBe listId
            BankLinks.catalogueIdOf(listId) shouldBe catalogueId
        }
    }

    @Test
    fun `a linked bank is in the country of its catalogue bank, or is global`() {
        // The catalogue is Indian: a bank of another country that shares a name is not its bank.
        BankLinks.all.forEach { (listId, _) ->
            val country = Logos.find(listId)!!.country
            (country == "IN" || country == null) shouldBe true
        }
    }

    @Test
    fun `banks that share an abbreviation are never each other`() {
        // SCB: Standard Chartered (its card catalogue bank) and Siam Commercial Bank of Thailand.
        BankLinks.catalogueIdOf("scb") shouldBe null
        BankLinks.catalogueIdOf("standardchartered") shouldBe null // the British bank, not its Indian arm
        BankLinks.catalogueIdOf("scbindia") shouldBe "standard-chartered-bank"
        val thai = CardForm().withListedBank(Logos.find("scb")!!, BankLinks.catalogueIdOf("scb"))
        thai.bankId shouldBe null
        thai.customBankName shouldBe "SCB"
        thai.art.logoKey shouldBe "scb"
        val india = CardForm().withListedBank(Logos.find("scbindia")!!, BankLinks.catalogueIdOf("scbindia"))
        india.bankId shouldBe "standard-chartered-bank"
        india.useCustomBank shouldBe false
        // TD Bank (US) and TD (Canada), BCP (Peru) and Millennium bcp (Portugal), KB Kookmin and Komercni banka ...
        listOf(
            "tdbankus", "td", "bcp", "millennium", "kbkookmin", "komercni", "momo", "mtnmomo", "airtelmoney",
            "airtelpayments",
        ).forEach { BankLinks.catalogueIdOf(it) shouldBe null }
    }

    @Test
    fun `the name of a bank finds it, an abbreviation never does`() {
        BankCatalog.match("SCB")?.id shouldBe "scb"
        BankCatalog.match("Standard Chartered")?.id shouldBe "standardchartered"
        BankCatalog.match("MoMo")?.id shouldBe "momo"
        BankCatalog.match("MTN MoMo")?.id shouldBe "mtnmomo"
        BankCatalog.match("BCP")?.id shouldBe "bcp"
        BankCatalog.match("Airtel Money")?.id shouldBe "airtelmoney"
        BankCatalog.match("CS") shouldBe null
        BankCatalog.match("KB") shouldBe null
        BankCatalog.match("TD Bank") shouldBe null // two banks are called that, neither by this name alone
        BankCatalog.match("hdfc") shouldBe null
    }
}
