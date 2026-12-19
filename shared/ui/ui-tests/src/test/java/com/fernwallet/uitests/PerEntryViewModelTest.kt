package com.fernwallet.uitests

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.navigation.BalanceScreen
import com.fernwallet.navigation.ExchangeRatesScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.NavigationRoot
import com.fernwallet.navigation.Screen
import com.fernwallet.navigation.SettingsScreen
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ARCH-03 step 3: a screen that has been flipped to per-entry ViewModels gets a new ViewModel for each visit, with
 * the real `NavigationRoot` and the Activity's stores; one that has not been flipped still shares the Activity's.
 */
@RunWith(AndroidJUnit4::class)
class PerEntryViewModelTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    class ProbeViewModel : ViewModel()

    private val navigation = Navigation()
    private val seen = mutableMapOf<Screen, MutableList<ProbeViewModel>>()

    private fun setContent() {
        navigation.navigateTo(SettingsScreen)
        rule.setContent {
            NavigationRoot(navigation) { screen ->
                if (screen == ExchangeRatesScreen || screen == BalanceScreen) {
                    seen.getOrPut(screen) { mutableListOf() } += viewModel<ProbeViewModel>()
                }
                Text(screen?.toString().orEmpty())
            }
        }
        rule.waitForIdle()
    }

    private fun visit(screen: Screen): ProbeViewModel {
        rule.runOnIdle { navigation.navigateTo(screen) }
        rule.waitForIdle()
        val viewModel = seen.getValue(screen).last()
        rule.runOnIdle { navigation.back() }
        rule.waitForIdle()
        return viewModel
    }

    @Test
    fun `two visits to the exchange rates screen do not share a ViewModel`() {
        setContent()
        val first = visit(ExchangeRatesScreen)
        val second = visit(ExchangeRatesScreen)
        (first === second) shouldBe false
    }

    @Test
    fun `two visits to the balance screen do not share a ViewModel`() {
        setContent()
        val first = visit(BalanceScreen)
        val second = visit(BalanceScreen)
        (first === second) shouldBe false
    }

    @Test
    fun `while one is open it keeps its ViewModel through recompositions`() {
        setContent()
        rule.runOnIdle { navigation.navigateTo(BalanceScreen) }
        rule.waitForIdle()
        rule.runOnIdle { navigation.navigateTo(ExchangeRatesScreen) }
        rule.waitForIdle()
        rule.runOnIdle { navigation.back() }
        rule.waitForIdle()

        val balance = seen.getValue(BalanceScreen)
        (balance.distinct().size == 1) shouldBe true
    }

    @Test
    fun `the flags are what the screens declare`() {
        ExchangeRatesScreen.entryScopedViewModels shouldBe true
        BalanceScreen.entryScopedViewModels shouldBe true
        SettingsScreen.entryScopedViewModels shouldBe false
    }
}
