package com.fernwallet.uitests

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.ui.component.transaction.CompactTransactionRow
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant

/** A compact row's amount has no sign, so the type must reach a screen reader some other way. */
@RunWith(AndroidJUnit4::class)
class CompactRowSemanticsTest {
    @get:Rule
    val rule = createComposeRule()

    private val account = Account(name = "Cash", color = 0)

    private fun row(type: TransactionType) = Transaction(
        accountId = account.id,
        type = type,
        amount = BigDecimal("25"),
        title = "Lunch",
        dateTime = Instant.parse("2026-12-01T10:00:00Z"),
    )

    @Test
    fun `income, expense and transfer rows announce their type`() {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                val base = AppBaseData("USD", persistentListOf(account), persistentListOf())
                Column {
                    TransactionType.values().forEach {
                        CompactTransactionRow(baseData = base, transaction = row(it), highlight = null) {}
                    }
                }
            }
        }

        listOf("Income", "Expense", "Transfer").forEach {
            rule.onAllNodesWithContentDescription(it).assertCountEquals(1)
        }
    }
}
