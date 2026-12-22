package com.fernwallet.uitests

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.main.BottomBar
import com.fernwallet.ui.R
import com.fernwallet.ui.glass.GlassTier
import com.fernwallet.ui.glass.LocalGlassTierOverride
import com.fernwallet.ui.glass.glassSource
import com.fernwallet.ui.glass.rememberGlassState
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The floating glass bar on the JVM, in every rendering tier: the same tabs, the same selection, the same
 * add menu. Whether a tier looks right on a device is not something this can say.
 */
@RunWith(AndroidJUnit4::class)
class FloatingBarTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val selected = mutableListOf<MainTab>()
    private val added = mutableListOf<String>()

    private fun bar(tier: GlassTier, start: MainTab = MainTab.HOME) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                CompositionLocalProvider(LocalGlassTierOverride provides tier) {
                    var tab by remember { mutableStateOf(start) }
                    val glass = rememberGlassState()
                    Box(Modifier.fillMaxSize().glassSource(glass, tier)) { Text("content under the bar") }
                    BottomBar(
                        tab = tab,
                        selectTab = {
                            tab = it
                            selected += it
                        },
                        onAddIncome = { added += "income" },
                        onAddExpense = { added += "expense" },
                        onAddTransfer = { added += "transfer" },
                        onAddPlannedPayment = { added += "planned" },
                        showAddAccountModal = { added += "account" },
                        glass = glass,
                        glassTier = tier,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun tabsSelectAndDrag(tier: GlassTier) {
        bar(tier)
        rule.onNodeWithTag("home").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        rule.onNodeWithTag("home").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        rule.onNodeWithTag("accounts").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
        rule.onNodeWithTag("accounts").performClick()
        rule.waitForIdle()
        selected shouldBe listOf(MainTab.ACCOUNTS)
        rule.onNodeWithTag("accounts").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        // Dragging the lens back across the bar selects Home; dragging again forward selects Accounts.
        rule.onNodeWithTag("floating_bar").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        selected.last() shouldBe MainTab.HOME
        rule.onNodeWithTag("floating_bar").performTouchInput { swipeRight() }
        rule.waitForIdle()
        selected.last() shouldBe MainTab.ACCOUNTS
    }

    private fun fabOpensTheMenu(tier: GlassTier) {
        bar(tier)
        rule.onNodeWithTag("fab_add").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.add_expense)).assertIsDisplayed()
        rule.onNodeWithContentDescription(context.getString(R.string.add_income)).performClick()
        rule.waitForIdle()
        added shouldBe listOf("income")
    }

    @Test fun `opaque tier, tabs select by tap and by drag`() = tabsSelectAndDrag(GlassTier.Opaque)

    @Test fun `blur tier, tabs select by tap and by drag`() = tabsSelectAndDrag(GlassTier.Blur)

    @Test fun `refraction tier, tabs select by tap and by drag`() = tabsSelectAndDrag(GlassTier.Refraction)

    @Test fun `opaque tier, the add button opens the menu and an action runs`() = fabOpensTheMenu(GlassTier.Opaque)

    @Test fun `blur tier, the add button opens the menu and an action runs`() = fabOpensTheMenu(GlassTier.Blur)

    @Test fun `refraction tier, the add button opens the menu and an action runs`() =
        fabOpensTheMenu(GlassTier.Refraction)

    @Test
    fun `on Accounts the add button offers an account, not the transaction menu`() {
        bar(GlassTier.Opaque, start = MainTab.ACCOUNTS)
        rule.onNodeWithTag("fab_add").performClick()
        rule.waitForIdle()
        added shouldBe listOf("account")
    }
}
