package com.fernwallet.uitests

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.accounts.AccountsSampleUi
import com.fernwallet.base.legacy.Theme
import com.fernwallet.home.HomeSampleUi
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.main.BottomBar
import com.fernwallet.main.MainTabs
import com.fernwallet.main.rememberTabBarsVisibility
import com.fernwallet.ui.glass.FloatingBarMetrics
import com.fernwallet.ui.glass.hideBarsOnScroll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Home and Accounts hide the floating bar and the + while the list is read downwards and bring them back on a scroll
 * up, with real swipes on the real lists, through the same wiring the Main screen uses (`rememberTabBarsVisibility`,
 * `MainTabs`, `BottomBar`).
 */
@RunWith(AndroidJUnit4::class)
class BottomBarScrollTest {
    @get:Rule
    val rule = createComposeRule()

    private var tab by mutableStateOf(MainTab.HOME)

    private fun main(compactRows: Boolean = true) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                val bars = rememberTabBarsVisibility(tab)
                MainTabs(
                    tab = tab,
                    home = {
                        HomeSampleUi(
                            modifier = it,
                            tabSelected = tab == MainTab.HOME,
                            compactRows = compactRows,
                            onBarsVisibleChange = bars::onChange,
                        )
                    },
                    accounts = {
                        AccountsSampleUi(
                            modifier = it,
                            barsActive = tab == MainTab.ACCOUNTS,
                            onBarsVisibleChange = bars::onChange,
                        )
                    },
                )
                BottomBar(
                    tab = tab,
                    selectTab = { tab = it },
                    onAddIncome = {},
                    onAddExpense = {},
                    onAddTransfer = {},
                    onAddPlannedPayment = {},
                    showAddAccountModal = {},
                    barsVisible = bars.visible,
                )
            }
        }
        rule.waitForIdle()
    }

    private fun readDown(list: String) {
        rule.onNodeWithTag(list).performTouchInput { swipeUp() }
        rule.waitForIdle()
    }

    private fun readUp(list: String) {
        rule.onNodeWithTag(list).performTouchInput { swipeDown() }
        rule.waitForIdle()
    }

    @Test
    fun `Home hides the bar and the plus on a scroll down and shows them on a scroll up`() {
        main()
        rule.onNodeWithTag("floating_bar").assertIsDisplayed()
        rule.onNodeWithTag("fab_add").assertIsDisplayed()
        readDown("home_lazy_column")
        rule.onNodeWithTag("floating_bar").assertIsNotDisplayed()
        rule.onNodeWithTag("fab_add").assertIsNotDisplayed()
        readUp("home_lazy_column")
        rule.onNodeWithTag("floating_bar").assertIsDisplayed()
        rule.onNodeWithTag("fab_add").assertIsDisplayed()
    }

    @Test
    fun `Accounts does exactly the same`() {
        main()
        rule.onNodeWithTag("accounts").performClick()
        rule.waitForIdle()
        tab shouldBe MainTab.ACCOUNTS
        rule.onNodeWithTag("floating_bar").assertIsDisplayed()
        readDown("accounts_lazy_column")
        rule.onNodeWithTag("floating_bar").assertIsNotDisplayed()
        rule.onNodeWithTag("fab_add").assertIsNotDisplayed()
        readUp("accounts_lazy_column")
        rule.onNodeWithTag("floating_bar").assertIsDisplayed()
        rule.onNodeWithTag("fab_add").assertIsDisplayed()
    }

    @Test
    fun `changing tab with the bar hidden shows it`() {
        main()
        readDown("home_lazy_column")
        rule.onNodeWithTag("floating_bar").assertIsNotDisplayed()
        rule.runOnUiThread { tab = MainTab.ACCOUNTS }
        rule.waitForIdle()
        rule.onNodeWithTag("floating_bar").assertIsDisplayed()
        // And back: Home keeps its scroll position but the bar is shown again, not left hidden.
        rule.runOnUiThread { tab = MainTab.HOME }
        rule.waitForIdle()
        rule.onNodeWithTag("floating_bar").assertIsDisplayed()
    }

    @Test
    fun `an inactive list that scrolls cannot hide or show the bar`() {
        var visible = true
        var topChanges = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                Row {
                    val inactive = rememberLazyListState()
                    val active = rememberLazyListState()
                    LazyColumn(
                        Modifier.width(100.dp).fillMaxHeight().testTag("inactive").hideBarsOnScroll(
                            listState = inactive,
                            active = false,
                            onBarsVisibleChange = { visible = it },
                            onAtTopChange = { topChanges++ },
                        ),
                        state = inactive,
                    ) { items((0..60).toList()) { Text("inactive $it", Modifier.width(100.dp)) } }
                    LazyColumn(
                        Modifier.width(100.dp).fillMaxHeight().testTag("active").hideBarsOnScroll(
                            listState = active,
                            active = true,
                            onBarsVisibleChange = { visible = it },
                        ),
                        state = active,
                    ) { items((0..60).toList()) { Text("active $it", Modifier.width(100.dp)) } }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("inactive").performTouchInput { swipeUp() }
        rule.waitForIdle()
        visible shouldBe true // the inactive list scrolled and said nothing about the bar
        (topChanges > 0) shouldBe true // but it still reports leaving the top (Home's header)
        rule.onNodeWithTag("active").performTouchInput { swipeUp() }
        rule.waitForIdle()
        visible shouldBe false
        rule.onNodeWithTag("inactive").performTouchInput { swipeDown() }
        rule.waitForIdle()
        visible shouldBe false // still the active list's say
        rule.onNodeWithTag("active").performTouchInput { swipeDown() }
        rule.waitForIdle()
        visible shouldBe true
    }

    @Test
    fun `the last Home row can be scrolled clear of the plus and the bar`() {
        // The bar is held visible here, so the + is where it always is; the list is scrolled to its very end.
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                HomeSampleUi(compactRows = true)
                BottomBar(
                    tab = MainTab.HOME,
                    selectTab = {},
                    onAddIncome = {},
                    onAddExpense = {},
                    onAddTransfer = {},
                    onAddPlannedPayment = {},
                    showAddAccountModal = {},
                    barsVisible = true,
                )
            }
        }
        rule.waitForIdle()
        repeat(6) { rule.onNodeWithTag("home_lazy_column").performTouchInput { swipeUp() } }
        rule.waitForIdle()
        val lastRowBottom = rule.onAllNodesWithTag("swipeable_transaction").onLast().getUnclippedBoundsInRoot().bottom
        val plusTop = rule.onNodeWithTag("fab_add").getUnclippedBoundsInRoot().top
        lastRowBottom shouldBeLessThanOrEqualTo plusTop
        // The reserved room is the one the bar's own geometry needs, from the one place that defines both.
        val needed = FloatingBarMetrics.BottomMargin + FloatingBarMetrics.BarHeight +
            FloatingBarMetrics.FabSize / 2 + FloatingBarMetrics.FabRaise
        (FloatingBarMetrics.ContentClearance >= needed) shouldBe true
    }
}
