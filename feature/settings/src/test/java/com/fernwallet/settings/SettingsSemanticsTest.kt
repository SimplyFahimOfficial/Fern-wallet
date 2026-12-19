package com.fernwallet.settings

import android.view.View
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.settings.appearance.AppearanceScreenUiTest
import com.fernwallet.ui.R
import com.fernwallet.ui.testing.PaparazziRenderTest
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.Test

/** Settings rows are read and operated as what they are: one control per switch, one heading per section. */
class SettingsSemanticsTest : PaparazziRenderTest() {
    /** Every semantics node of the screen (the tree before merging), taken once it is laid out. */
    private fun renderSemantics(
        whileLaidOut: (List<SemanticsNode>) -> Unit = {},
        content: @androidx.compose.runtime.Composable () -> Unit,
    ): List<SemanticsNode> {
        var nodes: List<SemanticsNode> = emptyList()
        render {
            val view = LocalView.current
            Box(
                Modifier.onGloballyPositioned {
                    nodes = view.allNodes()
                    // Actions only work while the screen is composed, so they run here, as a tap would.
                    if (nodes.isNotEmpty()) whileLaidOut(nodes)
                }
            ) { content() }
        }
        return nodes
    }

    private fun View.allNodes(): List<SemanticsNode> =
        (this as RootForTest).semanticsOwner.getAllSemanticsNodes(mergingEnabled = false)

    private fun SemanticsNode.text(): String? = config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }

    private fun SemanticsNode.isInside(ancestor: SemanticsNode): Boolean =
        generateSequence(parent) { it.parent }.any { it.id == ancestor.id }

    private fun List<SemanticsNode>.texts(): List<String> = mapNotNull { it.text() }

    @Test
    fun `a switch row is one switch control that holds its title and state, not a button next to a switch`() {
        var changed: Boolean? = null
        val nodes = renderSemantics(whileLaidOut = { all ->
            // Operating the first switch turns it the other way.
            if (changed == null) {
                all.first { it.config.getOrNull(SemanticsProperties.Role) == Role.Switch }
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
        }) {
            FernWalletPreview(Theme.LIGHT) {
                Column {
                    SettingsSwitchRow(
                        icon = R.drawable.ic_hide_m,
                        title = "Hide balance",
                        description = "Tap on the hidden balance to reveal it",
                        checked = true,
                        onChange = { changed = it },
                    )
                    SettingsSwitchRow(
                        icon = R.drawable.ic_hide_m,
                        title = "Hide income",
                        checked = false,
                        onChange = {},
                    )
                }
            }
        }

        // One switch per row, and nothing else in the rows that can be clicked or toggled.
        val switches = nodes.filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Switch }
        switches shouldHaveSize 2
        nodes.filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Button } shouldHaveSize 0
        nodes.filter { it.config.contains(SemanticsActions.OnClick) } shouldHaveSize 2
        switches.map { it.config.getOrNull(SemanticsProperties.ToggleableState) } shouldBe
            listOf(ToggleableState.On, ToggleableState.Off)
        // The title and the description sit inside that one control, so they are read with it.
        val title = nodes.first { it.text() == "Hide balance" }
        val description = nodes.first { it.text() == "Tap on the hidden balance to reveal it" }
        title.isInside(switches[0]) shouldBe true
        description.isInside(switches[0]) shouldBe true
        changed shouldBe false
    }

    @Test
    fun `the language is only mentioned where the phone has a language setting`() {
        fun texts(supported: Boolean) = renderSemantics {
            SettingsUiTest(isDark = false, languageSupported = supported)
        }.texts()

        texts(supported = true).any { it.contains("language", ignoreCase = true) } shouldBe true
        texts(supported = false).none { it.contains("language", ignoreCase = true) } shouldBe true
    }

    @Test
    fun `Appearance has one App icon heading, with or without a language row`() {
        listOf<String?>(null, "English (United States)").forEach { language ->
            val texts = renderSemantics {
                AppearanceScreenUiTest(isDark = false, languageSummary = language)
            }.texts()

            texts.count { it == "App icon" } shouldBe 1
            texts.contains("Language") shouldBe (language != null)
        }
    }
}
