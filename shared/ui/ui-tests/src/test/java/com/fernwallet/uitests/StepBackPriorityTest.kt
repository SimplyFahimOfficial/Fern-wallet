package com.fernwallet.uitests

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.navigation.ImportScreen
import com.fernwallet.navigation.LocalBackAction
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.NavigationRoot
import com.fernwallet.navigation.SettingsScreen
import com.fernwallet.navigation.StepBackHandler
import com.fernwallet.wallet.ui.theme.modal.AddModalBackHandling
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * MOT-04: a screen's own step back handler (onboarding, import) must not take back from an open
 * legacy modal, and the toolbar arrow goes the same way as the system gesture.
 */
@RunWith(AndroidJUnit4::class)
class StepBackPriorityTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val navigation = Navigation()
    private var modalOpen by mutableStateOf(false)
    private var stepBacks by mutableIntStateOf(0)
    private var stepHandles by mutableStateOf(true)
    private var toolbarBack: () -> Unit = {}

    private fun setContent() {
        navigation.navigateTo(SettingsScreen)
        navigation.navigateTo(ImportScreen(launchedFromOnboarding = false))
        rule.setContent {
            NavigationRoot(navigation) { screen ->
                if (screen is ImportScreen) {
                    Text("import")
                    StepBackHandler(enabled = stepHandles) { stepBacks++ }
                    toolbarBack = LocalBackAction.current
                    val modalId = remember { UUID.randomUUID() }
                    AddModalBackHandling(modalId = modalId, visible = modalOpen) { modalOpen = false }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun systemBack() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun `an open modal gets back before the step`() {
        setContent()
        modalOpen = true
        rule.waitForIdle()

        systemBack()

        modalOpen shouldBe false
        stepBacks shouldBe 0
        navigation.currentScreen shouldBe ImportScreen(launchedFromOnboarding = false)
    }

    @Test
    fun `with the modal closed the step takes back, then the screen is left`() {
        setContent()

        systemBack()
        stepBacks shouldBe 1
        navigation.currentScreen shouldBe ImportScreen(launchedFromOnboarding = false)

        stepHandles = false // the first step: nothing left to go back to inside the screen
        rule.waitForIdle()
        systemBack()
        stepBacks shouldBe 1
        navigation.currentScreen shouldBe SettingsScreen
    }

    @Test
    fun `the toolbar arrow follows the same order as the gesture`() {
        setContent()
        modalOpen = true
        rule.waitForIdle()

        rule.runOnIdle { toolbarBack() }
        rule.waitForIdle()
        modalOpen shouldBe false
        stepBacks shouldBe 0

        rule.runOnIdle { toolbarBack() }
        rule.waitForIdle()
        stepBacks shouldBe 1
    }
}
