package com.fernwallet.navigation

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import java.math.BigDecimal
import java.util.UUID

/** ARCH-03 and TST-04: the back stack as saved state, stable entry ids and bounded arguments. */
class NavigationStateTest {
    private val account = UUID(1, 2)
    private val category = UUID(3, 4)

    private fun transaction() =
        Transaction(accountId = account, type = TransactionType.EXPENSE, amount = BigDecimal.ONE)

    @Test
    fun `every screen survives saving and restoring with the same ids`() {
        val screens = listOf(
            MainScreen,
            EditTransactionScreen(
                initialTransactionId = UUID(9, 9),
                type = TransactionType.TRANSFER,
                accountId = account,
            ),
            TransactionsScreen(
                accountId = account,
                accountIdFilterList = listOf(account, category),
            ),
            PieChartStatisticScreen(TransactionType.INCOME, accountList = persistentListOf(account)),
            EditPlannedScreen(
                null,
                TransactionType.EXPENSE,
                amount = "12345678901234567890.123456789",
            ),
            CSVScreen(true),
            ImportScreen(false),
            LoanDetailsScreen(category),
            CreditCardStatementScreen(account, nominalClosingEpochDay = 20_000),
            EditCreditCardScreen(null),
            SettingsScreen,
        )
        val nav = Navigation()
        screens.forEach(nav::navigateTo)
        val lastId = nav.currentEntry!!.id

        val restored = Navigation()
        restored.restoreState(nav.saveState()!!).shouldBeTrue()

        restored.currentScreen shouldBe SettingsScreen
        restored.currentEntry!!.id shouldBe lastId
        val back = generateSequence(restored.currentEntry) { if (restored.back()) restored.currentEntry else null }
            .map { it.screen }.toList()
        back shouldBe screens.reversed()
    }

    @Test
    fun `a restored back stack goes on counting entry ids upwards and keeps each id`() {
        val nav = Navigation()
        nav.navigateTo(MainScreen)
        val main = nav.currentEntry!!
        nav.navigateTo(SettingsScreen)
        val settings = nav.currentEntry!!

        val restored = Navigation()
        restored.restoreState(nav.saveState()!!)
        restored.currentEntry!!.id shouldBe settings.id
        restored.back()
        restored.currentEntry!!.id shouldBe main.id

        restored.navigateTo(ReportScreen)
        (restored.currentEntry!!.id > settings.id).shouldBeTrue()
    }

    @Test
    fun `the saved text holds ids and primitives, never transactions`() {
        val nav = Navigation()
        nav.navigateTo(MainScreen)
        val held = (1..500).map { transaction() }
        nav.navigateTo(PieChartStatisticScreen(TransactionType.EXPENSE, selectionId = nav.holdTransactions(held)))

        val saved = nav.saveState()!!
        (saved.length < 1_000).shouldBeTrue() // a few hundred characters, whatever the selection
        saved shouldNotContain account.toString()
    }

    @Test
    fun `screens that needed a held selection are dropped when it did not survive`() {
        val nav = Navigation()
        nav.navigateTo(MainScreen)
        nav.navigateTo(ReportScreen)
        val selection = nav.holdTransactions(listOf(transaction()))
        nav.navigateTo(PieChartStatisticScreen(TransactionType.INCOME, selectionId = selection))
        nav.navigateTo(TransactionsScreen(categoryId = category, selectionId = selection))

        val afterProcessDeath = Navigation()
        afterProcessDeath.restoreState(nav.saveState()!!).shouldBeTrue()

        // Back where the user still has everything: the Reports screen.
        afterProcessDeath.currentScreen shouldBe ReportScreen
        afterProcessDeath.back().shouldBeTrue()
        afterProcessDeath.currentScreen shouldBe MainScreen
    }

    @Test
    fun `a stack that only had screens without their selection restores nothing`() {
        val nav = Navigation()
        val selection = nav.holdTransactions(listOf(transaction()))
        nav.navigateTo(TransactionsScreen(categoryId = category, selectionId = selection))

        val restored = Navigation()
        restored.restoreState(nav.saveState()!!).shouldBeFalse()
        restored.currentEntry shouldBe null
    }

    @Test
    fun `garbage or an old format restores nothing and changes nothing`() {
        val nav = Navigation()
        nav.navigateTo(MainScreen)
        nav.restoreState("not json").shouldBeFalse()
        nav.restoreState("""{"entries":[{"id":1,"screen":{"screen":"NoSuchScreen"}}],"nextId":2}""").shouldBeFalse()
        nav.currentScreen shouldBe MainScreen
    }

    @Test
    fun `held transactions are released with the screens that use them, and by a reset (wipe)`() {
        val nav = Navigation()
        nav.navigateTo(MainScreen)
        val id = nav.holdTransactions(listOf(transaction()))
        nav.navigateTo(TransactionsScreen(categoryId = category, selectionId = id))
        nav.heldTransactions(id).size shouldBe 1

        nav.back()
        nav.heldTransactions(id).shouldBeEmpty()

        val id2 = nav.holdTransactions(listOf(transaction()))
        nav.navigateTo(PieChartStatisticScreen(TransactionType.INCOME, selectionId = id2))
        // "Delete all data" resets the stack and shows onboarding (LogoutLogic.showOnboarding).
        nav.resetBackStack()
        nav.navigateTo(OnboardingScreen)
        nav.heldTransactions(id2).shouldBeEmpty()
        nav.saveState()!!.contains("Onboarding") shouldBe true
        nav.saveState()!!.contains("PieChart") shouldBe false
    }

    @Test
    fun `two taps on the same row open one screen, back returns to where it came from`() {
        val nav = Navigation()
        nav.navigateTo(MainScreen)
        val row = TransactionsScreen(accountId = account)
        nav.navigateTo(row)
        val first = nav.currentEntry!!
        nav.navigateTo(row) // the second tap

        // One screen on show, one entry: the second tap is no new visit and no new transition.
        nav.currentEntry shouldBe first
        // Back from it is a visual no-op that stays on the same entry (existing behaviour), then it pops.
        nav.back().shouldBeTrue()
        nav.currentEntry shouldBe first
        nav.back().shouldBeTrue()
        nav.currentScreen shouldBe MainScreen
        nav.back().shouldBeFalse()
    }

    @Test
    fun `an empty stack saves nothing`() {
        Navigation().saveState() shouldBe null
    }

    @Test
    fun `the same selection gives the same key, so a repeated tap is one visit`() {
        val nav = Navigation()
        nav.navigateTo(MainScreen)
        val picked = listOf(transaction(), transaction())

        nav.navigateTo(TransactionsScreen(categoryId = category, selectionId = nav.holdTransactions(picked)))
        val first = nav.currentEntry!!
        nav.navigateTo(TransactionsScreen(categoryId = category, selectionId = nav.holdTransactions(picked)))

        nav.currentEntry shouldBe first
        nav.holdTransactions(picked) shouldBe nav.holdTransactions(picked)
        (nav.holdTransactions(picked) == nav.holdTransactions(picked.reversed())).shouldBeFalse()
    }
}
