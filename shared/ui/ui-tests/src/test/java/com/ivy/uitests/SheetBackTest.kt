package com.ivy.uitests

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.base.legacy.Theme
import com.ivy.base.legacy.appContext
import com.ivy.design.utils.IvyPreview
import com.ivy.legacy.IvyWalletCtx
import com.ivy.legacy.appDesign
import com.ivy.navigation.Navigation
import com.ivy.navigation.NavigationRoot
import com.ivy.navigation.SettingsScreen
import com.ivy.wallet.ui.theme.modal.DeleteModal
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * MOT-03: back and the real sheet (IvyModal, not the registration helper SystemBackTest uses). A sheet closes
 * on back, the one opened last closes first, and each back closes exactly one.
 */
@RunWith(AndroidJUnit4::class)
class SheetBackTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var firstOpen by mutableStateOf(false)
    private var secondOpen by mutableStateOf(false)
    private val closed = mutableListOf<String>()

    // The sheets read the state in a composable of their own: a state change must not rebuild the
    // preview root (which makes a new Navigation) around them.
    @Composable
    private fun Sheets(scope: BoxWithConstraintsScope) = with(scope) {
        val firstId = remember { UUID.randomUUID() }
        val secondId = remember { UUID.randomUUID() }
        DeleteModal(
            title = "First",
            description = "Opened first",
            visible = firstOpen,
            dismiss = {
                firstOpen = false
                closed += "first"
            },
            id = firstId,
            onDelete = {},
        )
        DeleteModal(
            title = "Second",
            description = "Opened over the first",
            visible = secondOpen,
            dismiss = {
                secondOpen = false
                closed += "second"
            },
            id = secondId,
            onDelete = {},
        )
    }

    // A screen is open: with none (what IvyWalletPreview shows) NavigationRoot installs no back handling at all.
    private fun setContent() {
        appContext = rule.activity // the legacy theme reads it, as IvyWalletPreview sets it
        val navigation = Navigation().apply { navigateTo(SettingsScreen) }
        rule.setContent {
            NavigationRoot(navigation) {
                IvyPreview(design = appDesign(IvyWalletCtx()), theme = Theme.LIGHT) { Sheets(this) }
            }
        }
        rule.waitForIdle()
    }

    private fun pressBack() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun backClosesAnOpenSheet() {
        setContent()
        firstOpen = true
        rule.waitForIdle()

        pressBack()

        closed shouldBe listOf("first")
        firstOpen shouldBe false
    }

    @Test
    fun theSheetOpenedLastClosesFirstAndEachBackClosesOne() {
        setContent()
        firstOpen = true
        rule.waitForIdle()
        secondOpen = true
        rule.waitForIdle()

        pressBack()
        closed shouldBe listOf("second")

        pressBack()
        closed shouldBe listOf("second", "first")
    }

    @Test
    fun aSheetClosedByItsOwnHandleLeavesNothingBehindForBack() {
        setContent()
        firstOpen = true
        rule.waitForIdle()
        secondOpen = true
        rule.waitForIdle()

        // The lower sheet closes first (out of order); back must then close only the one still open.
        firstOpen = false
        rule.waitForIdle()
        pressBack()

        closed shouldBe listOf("second")
    }
}
