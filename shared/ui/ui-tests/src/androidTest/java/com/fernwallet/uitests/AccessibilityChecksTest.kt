@file:Suppress("MagicNumber")

package com.fernwallet.uitests

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityViewCheckException
import com.fernwallet.balance.BalanceState
import com.fernwallet.balance.InsightsScreenForTest
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.domain.insights.CategoryComparison
import com.fernwallet.domain.insights.CategorySpend
import com.fernwallet.domain.insights.InsightsResult
import com.fernwallet.domain.insights.TrendPoint
import com.fernwallet.domain.insights.TrendSeries
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.main.BottomBar
import com.fernwallet.piechart.CategoryAmount
import com.fernwallet.piechart.PieChart
import com.fernwallet.ui.amount.ProvideAmountPrivacy
import com.fernwallet.ui.component.TransactionTypeSelector
import com.fernwallet.ui.dialog.FernConfirmDialog
import com.fernwallet.ui.glass.LensDayPicker
import com.fernwallet.ui.glass.LensSegmentedControl
import com.fernwallet.ui.glass.LensSwitch
import com.fernwallet.ui.glass.rememberGlassState
import com.fernwallet.ui.notice.NoticeController
import com.fernwallet.ui.notice.NoticeHost
import com.fernwallet.ui.notice.NoticeType
import com.fernwallet.ui.sheet.FernSheet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * TST-05: the Accessibility Test Framework (labels, touch targets, contrast) over the screens and controls that can
 * be composed alone. An error fails the test. A finding that is accepted gets a suppression here with its reason;
 * there is none today.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class AccessibilityChecksTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(content: @Composable BoxWithConstraintsScope.() -> Unit) {
        rule.enableAccessibilityChecks()
        rule.setContent { FernWalletPreview(Theme.LIGHT, content = content) }
        rule.waitForIdle()
    }

    // A dialog or a sheet is a root of its own.
    private fun checkRoots() {
        val roots = rule.onAllNodes(isRoot())
        val count = roots.fetchSemanticsNodes().size
        assertTrue("Nothing on screen to check", count > 0)
        repeat(count) { roots[it].tryPerformAccessibilityChecks() }
    }

    private fun check(content: @Composable BoxWithConstraintsScope.() -> Unit) {
        show(content)
        checkRoots()
    }

    /** The checker is silent when it does not run, so prove that it runs. */
    @Test
    fun anUnlabelledTinyButtonFails() {
        show { Box(Modifier.size(12.dp).clickable {}) }

        assertThrows(AccessibilityViewCheckException::class.java) { checkRoots() }
    }

    @Test
    fun floatingBar() = check {
        BottomBar(
            tab = MainTab.HOME,
            selectTab = {},
            onAddIncome = {},
            onAddExpense = {},
            onAddTransfer = {},
            onAddPlannedPayment = {},
            showAddAccountModal = {},
            glass = rememberGlassState(),
        )
    }

    @Test
    fun lensControlsAndTypeSelector() = check {
        Column {
            LensSegmentedControl(
                options = listOf("Month", "Year"),
                selected = "Month",
                onSelect = {},
                label = { it },
            )
            // The app's switches sit in a row that is the control.
            Column(Modifier.toggleable(value = true, role = Role.Switch) {}) {
                Text("Reminders")
                LensSwitch(checked = true, onCheckedChange = null)
            }
            TransactionTypeSelector(type = TransactionType.EXPENSE, onSelect = {})
            LensDayPicker(selected = 5, days = 31, onSelect = {}, describe = { "Day $it" })
        }
    }

    @Test
    fun noticeHost() {
        val controller = NoticeController()
        check {
            Box(Modifier.fillMaxSize()) { NoticeHost(controller = controller, requests = emptyFlow()) }
        }
        rule.runOnIdle { controller.notify(NoticeType.Error, "Save failed") }
        rule.waitForIdle()
        checkRoots()
    }

    @Test
    fun sheet() = check {
        FernSheet(onDismissRequest = {}) { Text("Sheet content") }
    }

    @Test
    fun confirmDialog() = check {
        FernConfirmDialog(
            title = "Delete account?",
            message = "Its transactions are deleted too.",
            confirmLabel = "Delete",
            dismissLabel = "Cancel",
            onConfirm = {},
            onDismiss = {},
            destructive = true,
        )
    }

    @Test
    fun pieChart() = check {
        PieChart(
            type = TransactionType.EXPENSE,
            categoryAmounts = persistentListOf(
                CategoryAmount(category = category("Food"), amount = 600.0),
                CategoryAmount(category = category("Travel"), amount = 400.0),
            ),
            selectedCategory = null,
        )
    }

    @Test
    fun insights() = check { InsightsScreenForTest(insightsState()) }

    @Test
    fun insightsWithHiddenAmounts() = check {
        ProvideAmountPrivacy(hideBalance = true, hideIncome = true) { InsightsScreenForTest(insightsState()) }
    }

    private fun category(name: String) = Category(
        name = NotBlankTrimmedString.unsafe(name),
        color = ColorInt(0xFF13876A.toInt()),
        icon = null,
        id = CategoryId(UUID.randomUUID()),
        orderNum = 0.0,
    )

    private fun insightsState(): BalanceState {
        val food = UUID.randomUUID()
        val points = (0..2).map { i ->
            val month = MonthBucket(
                i,
                Instant.parse("2026-%02d-01T00:00:00Z".format(i + 7)),
                Instant.parse("2026-%02d-01T00:00:00Z".format(i + 8)),
            )
            val amount = BigDecimal(1000 * (i + 1))
            TrendPoint(month, amount, amount, amount, amount)
        }
        return BalanceState(
            loading = false,
            insights = InsightsResult(
                baseCurrency = "EUR",
                series = TrendSeries(points, listOf("JPY"), convertedAtCurrentRates = true),
                categories = CategoryComparison(
                    listOf(CategorySpend(food, BigDecimal(420), BigDecimal(380))),
                    periodsAveraged = 3,
                    missingRates = emptyList(),
                ),
                netWorthAfterPlanned = BigDecimal(9500),
                plannedImpact = BigDecimal(-300),
                missingRates = listOf("JPY"),
            ),
            selected = 2,
            categoryNames = persistentMapOf(food to "Food"),
        )
    }
}
