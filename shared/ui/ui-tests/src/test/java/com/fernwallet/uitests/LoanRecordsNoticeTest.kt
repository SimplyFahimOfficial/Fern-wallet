package com.fernwallet.uitests

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.ui.component.MissingRatesNotice
import com.fernwallet.ui.R
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** FIN-03: loan records saved without a conversion are named, and nothing is shown when there are none. */
@RunWith(AndroidJUnit4::class)
class LoanRecordsNoticeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the loan records notice names the currencies and is a button that opens Exchange rates`() {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                MissingRatesNotice(persistentListOf("EUR", "INR"), message = R.string.loan_records_left_out_notice)
            }
        }

        rule.onNodeWithText("EUR, INR", substring = true).assertExists()
        rule.onAllNodes(hasClickAction()).assertCountEquals(1)
    }

    @Test
    fun `no left out records, no notice`() {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                MissingRatesNotice(persistentListOf(), message = R.string.loan_records_left_out_notice)
            }
        }

        rule.onAllNodes(hasClickAction()).assertCountEquals(0)
    }
}
