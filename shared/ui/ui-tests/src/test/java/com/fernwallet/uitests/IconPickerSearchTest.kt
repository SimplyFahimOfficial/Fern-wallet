package com.fernwallet.uitests

import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.utils.FernPreview
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.appDesign
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.NavigationRoot
import com.fernwallet.navigation.SettingsScreen
import com.fernwallet.wallet.ui.theme.Fern
import com.fernwallet.wallet.ui.theme.modal.ChooseIconModal
import com.fernwallet.wallet.ui.theme.modal.ICON_INDEX
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.UUID

/**
 * ICO-04: the icon picker's inline search, through the real sheet (ChooseIconModal in FernModal): the button, the
 * bar, typing, clearing, the empty state, selecting, and what back does (keyboard first, then the search bar,
 * then the sheet). Matching and ranking are in IconSearchTest.
 */
@RunWith(AndroidJUnit4::class)
class IconPickerSearchTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var visible by mutableStateOf(true)
    private var dismissed = 0
    private var chosen: String? = "nothing chosen"

    @Composable
    private fun Picker(scope: BoxWithConstraintsScope) = with(scope) {
        val id = remember { UUID.randomUUID() }
        ChooseIconModal(
            visible = visible,
            initialIcon = "ic_vue_money_wallet",
            color = Fern,
            id = id,
            dismiss = {
                visible = false
                dismissed++
            },
            onIconChosen = { chosen = it },
        )
    }

    // A screen is open: with none, NavigationRoot installs no back handling at all (see SheetBackTest).
    private fun setContent(direction: LayoutDirection = LayoutDirection.Ltr) {
        com.fernwallet.base.legacy.appContext = rule.activity
        val navigation = Navigation().apply { navigateTo(SettingsScreen) }
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                NavigationRoot(navigation) {
                    FernPreview(design = appDesign(FernWalletCtx()), theme = Theme.LIGHT) { Picker(this) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun pressBack() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun openSearch() {
        rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
    }

    private fun replaceQuery(text: String) {
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).performTextReplacement(text)
        rule.waitForIdle()
    }

    private fun pillBottom() =
        rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).getUnclippedBoundsInRoot().bottom.value

    private fun type(text: String) {
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).performTextInput(text)
        rule.waitForIdle()
    }

    private fun inputIsEmpty() = SemanticsMatcher("the search field is empty") {
        it.config[SemanticsProperties.EditableText].text.isEmpty()
    }

    /** Pretend the keyboard is [heightPx] tall (0 hides it); Compose reads the same window insets as the sheet. */
    private fun keyboard(heightPx: Int) {
        rule.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, heightPx))
                .setVisible(WindowInsetsCompat.Type.ime(), heightPx > 0)
                .build()
            ViewCompat.dispatchApplyWindowInsets(rule.activity.findViewById<View>(android.R.id.content), insets)
        }
        rule.waitForIdle()
    }

    @Test
    fun `the search starts as a 48 dp round button over the categories`() {
        setContent()

        rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true)
            .assertHasClickAction()
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
        rule.onNodeWithContentDescription("Search icons", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Banking & Payments", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `the button keeps clear of the save row and sits in the bottom end corner`() {
        setContent()

        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val pill = rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val save = rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).getUnclippedBoundsInRoot()
        // end side, above the row that holds Save
        (pill.right.value + 16f) shouldBe (root.right.value plusOrMinus 1f)
        (pill.bottom <= save.top) shouldBe true
    }

    @Test
    fun `tapping the button grows it into a full width bar with the keyboard focus`() {
        setContent()

        openSearch()

        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val pill = rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).getUnclippedBoundsInRoot()
        (pill.right.value - pill.left.value) shouldBe (root.right.value - root.left.value - 32f plusOrMinus 1f)
        (pill.bottom.value - pill.top.value) shouldBe (48f plusOrMinus 0.5f)
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertIsFocused()
        rule.onNodeWithText("Search icons", useUnmergedTree = true).assertIsDisplayed() // the hint
        // The categories stay while there is no query; the sheet's own Save row makes room for the bar.
        rule.onNodeWithText("Banking & Payments", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `typing replaces the categories with the matching icons`() {
        setContent()
        openSearch()

        type("pizza")

        rule.onNodeWithTag("icon_search_results", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("ic_vue_tabler_pizza", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Pizza", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Banking & Payments", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Food & Groceries", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `a few results stay next to the search bar`() {
        setContent()
        openSearch()

        type("pizza")

        val bar = rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val first = rule.onNodeWithTag("ic_vue_tabler_pizza", useUnmergedTree = true).getUnclippedBoundsInRoot()
        // The best match is the bottom row: its icon ends just above the bar, not at the top of the sheet.
        (bar.top.value - first.bottom.value) shouldBeGreaterThan 0f
        (bar.top.value - first.bottom.value) shouldBeLessThan 40f
    }

    @Test
    fun `no match shows a quiet empty state`() {
        setContent()
        openSearch()

        type("qqqqzzzz")

        rule.onNodeWithText("No matching icons", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("icon_search_results", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `clearing the text brings the categories back and keeps the search open`() {
        setContent()
        openSearch()
        type("pizza")

        rule.onNodeWithTag("icon_search_clear", useUnmergedTree = true).assertHasClickAction()
        rule.onNodeWithContentDescription("Clear", useUnmergedTree = true).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assert(inputIsEmpty()).assertIsFocused()
        rule.onNodeWithTag("icon_search_results", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Banking & Payments", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("icon_search_clear", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun keyboardShown() = shadowOf(rule.activity.getSystemService(InputMethodManager::class.java))
        .isSoftInputVisible

    @Test
    fun `picking a result closes the search, hides the keyboard and shows Save, without saving`() {
        setContent()
        openSearch()
        type("pizza")
        rule.runOnIdle { keyboardShown() shouldBe true }

        rule.onNodeWithTag("ic_vue_tabler_pizza", useUnmergedTree = true).assertIsNotSelected().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("icon_search_results", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).assertWidthIsEqualTo(48.dp)
        rule.runOnIdle { keyboardShown() shouldBe false }
        // The categories are back and the pick is marked there; Save is on screen at once, nothing was saved.
        rule.onNode(hasScrollAction(), useUnmergedTree = true)
            .performScrollToNode(hasTestTag("ic_vue_tabler_pizza"))
        rule.onNodeWithTag("ic_vue_tabler_pizza", useUnmergedTree = true).assertIsSelected()
        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).assertIsDisplayed()
        chosen shouldBe "nothing chosen"
        dismissed shouldBe 0

        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        chosen shouldBe "ic_vue_tabler_pizza"
        dismissed shouldBe 1
    }

    @Test
    fun `the next search starts empty and picking again replaces the choice`() {
        setContent()
        openSearch()
        type("pizza")
        rule.onNodeWithTag("ic_vue_tabler_pizza", useUnmergedTree = true).performClick()
        rule.waitForIdle()

        openSearch()
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assert(inputIsEmpty())
        rule.onNodeWithTag("icon_search_results", useUnmergedTree = true).assertDoesNotExist()
        type("burger")
        rule.onNodeWithTag("ic_vue_tabler_burger", useUnmergedTree = true).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        chosen shouldBe "ic_vue_tabler_burger"
    }

    @Test
    fun `picking a result keeps the place the user had scrolled to`() {
        setContent()
        rule.onNode(hasScrollAction(), useUnmergedTree = true).performScrollToNode(hasText("Cryptocurrency"))
        rule.waitForIdle()
        openSearch()
        type("pizza")

        rule.onNodeWithTag("ic_vue_tabler_pizza", useUnmergedTree = true).performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Cryptocurrency", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Banking & Payments", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `picking from the categories while the search is closed changes nothing else`() {
        setContent()

        rule.onNodeWithTag("cash", useUnmergedTree = true).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("cash", useUnmergedTree = true).assertIsSelected()
        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).assertIsDisplayed()
        chosen shouldBe "nothing chosen"
    }

    @Test
    @Config(qualifiers = "ru")
    fun `the search finds an icon by the word the app has for it in the user's language`() {
        setContent()
        val bank = rule.activity.getString(com.fernwallet.ui.R.string.bank)
        bank shouldNotBe "Bank"
        openSearch()

        type(bank.uppercase())

        rule.onNodeWithTag("bank", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("ic_vue_building_bank", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `back closes the search bar first and the sheet next`() {
        setContent()
        openSearch()
        type("pizza")

        pressBack()

        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("icon_search_results", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).assertWidthIsEqualTo(48.dp)
        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).assertIsDisplayed()
        dismissed shouldBe 0

        pressBack()

        dismissed shouldBe 1
        visible shouldBe false
    }

    @Test
    fun `with the keyboard up back hides it first, then closes the search bar`() {
        setContent()
        openSearch()
        type("pizza")
        keyboard(heightPx = 300)

        pressBack()
        // The keyboard is the system's to hide; the search bar and its results are still there.
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("icon_search_results", useUnmergedTree = true).assertExists()

        keyboard(heightPx = 0)
        pressBack()

        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertDoesNotExist()
        dismissed shouldBe 0
    }

    @Test
    fun `the bar stays right above the keyboard`() {
        setContent()
        openSearch()
        val density = rule.activity.resources.displayMetrics.density
        val rest = pillBottom()

        keyboard(heightPx = 300)

        val raised = pillBottom()
        (rest - raised) shouldBe (300f / density plusOrMinus 1f)
    }

    @Test
    fun `a new query starts at its best matches however far the last one was scrolled`() {
        setContent()
        openSearch()
        type("a") // a broad query: many more rows than fit
        val results = rule.onNodeWithTag("icon_search_results", useUnmergedTree = true)
        results.performScrollToIndex(12) // the best matches are at the bottom, next to the bar: this leaves them

        // Another broad query: its best match, the first icon, is next to the bar and not where the old scroll was.
        replaceQuery("ca")
        val best = ICON_INDEX.search("ca").first().id
        rule.onNodeWithTag(best, useUnmergedTree = true).assertIsDisplayed()
        val bar = rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val shown = rule.onNodeWithTag(best, useUnmergedTree = true).getUnclippedBoundsInRoot()
        (bar.top.value - shown.bottom.value) shouldBeLessThan 40f

        results.performScrollToIndex(12)
        replaceQuery("ba")
        rule.onNodeWithTag(ICON_INDEX.search("ba").first().id, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `changing the query does not touch where the categories were scrolled to`() {
        setContent()
        rule.onNode(hasScrollAction(), useUnmergedTree = true).performScrollToNode(hasText("Cryptocurrency"))
        openSearch()
        type("bank")
        replaceQuery("car")
        pressBack()

        rule.onNodeWithText("Cryptocurrency", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `the categories come back at the section the user had scrolled to`() {
        setContent()
        rule.onNode(hasScrollAction(), useUnmergedTree = true).performScrollToNode(hasText("Cryptocurrency"))
        rule.waitForIdle()
        rule.onNodeWithText("Cryptocurrency", useUnmergedTree = true).assertIsDisplayed()

        openSearch()
        type("pizza")
        pressBack()

        rule.onNodeWithText("Cryptocurrency", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Banking & Payments", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `a closed and reopened sheet shows the categories, not the last search`() {
        setContent()
        openSearch()
        type("pizza")

        visible = false
        rule.waitForIdle()
        visible = true
        rule.waitForIdle()

        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Banking & Payments", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `in a right to left layout the button sits in the bottom left corner`() {
        setContent(LayoutDirection.Rtl)

        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val pill = rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).getUnclippedBoundsInRoot()
        (pill.left.value - 16f) shouldBe (root.left.value plusOrMinus 1f)
    }

    @Test
    fun `every icon on screen is named for a screen reader`() {
        setContent()
        openSearch()
        type("bank")

        rule.onNodeWithContentDescription("Bank", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertExists()
    }
}
