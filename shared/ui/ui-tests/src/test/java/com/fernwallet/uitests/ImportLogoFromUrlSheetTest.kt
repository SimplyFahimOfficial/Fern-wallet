package com.fernwallet.uitests

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.data.media.logoimport.ImportError
import com.fernwallet.ui.logo.ImportLogoFromUrlContent
import com.fernwallet.ui.logo.ImportPhase
import com.fernwallet.ui.logo.ImportPreview
import com.fernwallet.ui.logo.ImportSheetActions
import com.fernwallet.ui.logo.ImportSheetState
import com.fernwallet.ui.logo.ImportTarget
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The stateless body of the URL import sheet: what is enabled when, and which callbacks the taps reach. */
@RunWith(AndroidJUnit4::class)
class ImportLogoFromUrlSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = ImportSheetActions(
        onAddressChange = { calls += "address:$it" },
        onPaste = { calls += "paste" },
        onFetch = { calls += "fetch" },
        onCancel = { calls += "cancel" },
        onSelect = { calls += "select:$it" },
        onAllow = { calls += "allow:$it" },
        onSearchAgain = { calls += "again" },
        onConfirm = { calls += "confirm" },
    )

    private fun show(state: ImportSheetState) = rule.setContent {
        MaterialTheme { ImportLogoFromUrlContent(ImportTarget.Logo, "Bank", Color.Blue, state, actions) }
    }

    @Test
    fun `fetch needs an address and nothing happens before it is tapped`() {
        show(ImportSheetState())
        rule.onNodeWithTag("logo_url_fetch").assertIsNotEnabled()
        rule.onNodeWithTag("logo_url_paste").performClick()
        calls shouldBe listOf("paste")
    }

    @Test
    fun `an address can be fetched and shows its error`() {
        show(ImportSheetState(address = "bank.example", error = ImportError.Network))
        rule.onNodeWithTag("logo_url_error").assertIsDisplayed()
        rule.onNodeWithTag("logo_url_fetch").assertIsEnabled().performClick()
        calls shouldBe listOf("fetch")
    }

    @Test
    fun `while loading there is progress and a way to cancel, and no fetch`() {
        show(ImportSheetState(phase = ImportPhase.Loading, address = "bank.example"))
        rule.onNodeWithTag("logo_url_progress").assertIsDisplayed()
        rule.onNodeWithTag("logo_url_fetch").assertDoesNotExist()
        rule.onNodeWithTag("logo_url_cancel").performClick()
        calls shouldBe listOf("cancel")
    }

    @Test
    fun `results are selectable, and the image is only used once one is selected`() {
        val previews = listOf(ImportPreview("a", 180, 180, null), ImportPreview("b", 96, 96, null))
        show(ImportSheetState(ImportPhase.Results, "bank.example", previews = previews, selectedId = "a"))
        rule.onNodeWithTag("logo_url_image_a").assertIsSelected()
        rule.onNodeWithTag("logo_url_image_b").performScrollTo().performClick()
        rule.onNodeWithTag("logo_url_use").performScrollTo().assertIsEnabled().performClick()
        rule.onNodeWithTag("logo_url_again").performScrollTo().performClick()
        calls shouldBe listOf("select:b", "confirm", "again")
    }

    @Test
    fun `without a selection the use button is disabled and other sites need an explicit allow`() {
        show(ImportSheetState(ImportPhase.Results, "bank.example", externalHosts = listOf("cdn.example.net")))
        rule.onNodeWithTag("logo_url_use").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag("logo_url_external").assertIsDisplayed()
        calls shouldBe emptyList()
    }

    @Test
    fun `a host that did not answer offers a try again that asks for that host only`() {
        show(ImportSheetState(ImportPhase.Results, "bank.example", retryHosts = listOf("cdn.bank.example")))

        rule.onNodeWithTag("logo_url_retry").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Try again").performScrollTo().performClick()

        calls shouldBe listOf("allow:cdn.bank.example")
    }
}
