package com.fernwallet.uitests

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.domain.bulk.BulkChange
import com.fernwallet.domain.bulk.SelectionTotal
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.ui.component.transaction.CompactTransactionRow
import com.fernwallet.legacy.ui.component.transaction.TransactionSelection
import com.fernwallet.legacy.ui.component.transaction.TransactionSelectionUi
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** INT-08 / NEW-06: long-press selection, the contextual bar, and the pickers, reachable without touch gestures. */
@RunWith(AndroidJUnit4::class)
class SelectionUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val account = Account(name = "Cash", color = 0)
    private val lunch = Transaction(
        account.id,
        TransactionType.EXPENSE,
        BigDecimal("25"),
        title = "Lunch",
        dateTime = Instant.EPOCH
    )
    private val rent = Transaction(
        account.id,
        TransactionType.EXPENSE,
        BigDecimal("900"),
        title = "Rent",
        dateTime = Instant.EPOCH
    )
    private val food = Category(
        name = NotBlankTrimmedString.unsafe("Food"),
        color = ColorInt(0),
        icon = null,
        id = CategoryId(UUID.randomUUID()),
        orderNum = 0.0,
    )

    private fun setRows(selected: () -> Set<UUID>, toggle: (UUID) -> Unit, opened: () -> Unit) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                val base = AppBaseData("USD", persistentListOf(account), persistentListOf())
                val selection = TransactionSelection(selected()) { toggle(it.id) }
                Column {
                    listOf(lunch, rent).forEach {
                        CompactTransactionRow(base, it, highlight = null, selection = selection.rowFor(it)) { opened() }
                    }
                }
            }
        }
    }

    @Test
    fun `a long press selects, and while something is selected a tap selects too instead of opening`() {
        var ids by mutableStateOf(emptySet<UUID>())
        var opened = 0
        setRows({ ids }, { ids = if (it in ids) ids - it else ids + it }, { opened++ })

        rule.onNodeWithText("Lunch").performClick()
        opened shouldBe 1 // nothing selected: a tap opens

        rule.onNodeWithText("Lunch").performTouchInput { longClick() }
        ids shouldBe setOf(lunch.id)

        rule.onNodeWithText("Rent").performClick()
        ids shouldBe setOf(lunch.id, rent.id)
        opened shouldBe 1 // the tap selected, it did not open

        rule.onNodeWithText("Lunch").performClick()
        ids shouldBe setOf(rent.id)
    }

    @Test
    fun `a selected row says so to a screen reader`() {
        setRows({ setOf(lunch.id) }, {}, {})

        val selected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)
        val notSelected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, false)
        val rows = rule.onAllNodes(hasTestTag("transaction_card")).fetchSemanticsNodes()
        rows.size shouldBe 2
        rows.count { selected.matches(it) } shouldBe 1
        rows.count { notSelected.matches(it) } shouldBe 1
    }

    @Test
    fun `the bar shows the count and the total, picks a category, and is off while a change runs`() {
        val changes = mutableListOf<BulkChange>()
        var cleared = 0
        var busy by mutableStateOf(false)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                TransactionSelectionUi(
                    count = 2,
                    total = SelectionTotal(2, BigDecimal("-925.5"), "EUR", transfers = 1, leftOut = listOf("JPY")),
                    busy = busy,
                    categories = listOf(food),
                    accounts = listOf(account),
                    tags = emptyList(),
                    onClear = { cleared++ },
                    onChange = { changes += it },
                )
            }
        }

        rule.onNodeWithText("2 selected").assertExists()
        rule.onNodeWithText("Net -925.50 EUR", substring = true).assertExists()
        rule.onNodeWithText("No exchange rate for JPY", substring = true).assertExists()
        rule.onNodeWithText("1 transfers not counted").assertExists()

        rule.onNodeWithContentDescription("Category").performClick()
        rule.onNodeWithText("Food").performClick()
        rule.waitForIdle() // the picker's exit plays before the change is made
        changes shouldBe listOf(BulkChange.SetCategory(food.id.value))

        rule.onNodeWithContentDescription("Delete").performClick()
        changes.last() shouldBe BulkChange.Delete
        rule.onNodeWithContentDescription("Clear selection").performClick()
        cleared shouldBe 1

        busy = true
        rule.waitForIdle()
        listOf(
            "Category",
            "Account",
            "Tags",
            "Delete"
        ).forEach { rule.onNodeWithContentDescription(it).assertIsNotEnabled() }
        rule.onNodeWithContentDescription("Clear selection").assertIsEnabled()
    }

    @Test
    fun `no category is a choice, and an account picker explains what is left alone`() {
        val changes = mutableListOf<BulkChange>()
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                TransactionSelectionUi(
                    count = 1,
                    total = null,
                    busy = false,
                    categories = listOf(food),
                    accounts = listOf(account),
                    tags = emptyList(),
                    onClear = {},
                    onChange = { changes += it },
                )
            }
        }

        rule.onNodeWithContentDescription("Category").performClick()
        rule.onNodeWithText("No category").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Account").performClick()
        rule.onNodeWithText("Only accounts in the same currency", substring = true).assertExists()
        rule.onNodeWithText("Cash").performClick()
        rule.waitForIdle()

        changes shouldBe listOf(BulkChange.SetCategory(null), BulkChange.MoveToAccount(account.id))
    }
}
