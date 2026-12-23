package com.fernwallet.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.ui.PaparazziScreenshotTest
import com.fernwallet.ui.PaparazziTheme
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The dialog card (dialogs open in their own window, which a screenshot cannot show): a short confirmation, a
 * destructive one, and a long message at a large font that scrolls above its buttons instead of running under them.
 */
@RunWith(TestParameterInjector::class)
class DialogCardPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    private val long = "Deleting this card removes it and every payment recorded on it. ".repeat(12)

    @Test
    fun `short, destructive and long at a large font`() {
        snapshot(theme) {
            Column(Modifier.fillMaxSize().background(FernTheme.palette[ColorToken.Background])) {
                DialogCard(
                    title = { Text("Close card") },
                    text = { Text("It stays in your history.") },
                    modifier = Modifier.padding(16.dp),
                ) {
                    TextButton(onClick = {}) { Text("Cancel") }
                    TextButton(onClick = {}) { Text("Close card") }
                }
                DialogCard(
                    title = { Text("Delete card") },
                    text = { Text("This cannot be undone.") },
                    modifier = Modifier.padding(16.dp),
                ) {
                    TextButton(onClick = {}) { Text("Cancel") }
                    TextButton(onClick = {}) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                    DialogCard(
                        title = { Text("Delete card") },
                        text = { Text(long) },
                        modifier = Modifier.padding(16.dp).height(360.dp),
                    ) {
                        TextButton(onClick = {}) { Text("Cancel") }
                        TextButton(onClick = {}) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
}
