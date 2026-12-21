package com.fernwallet.ui.logo

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import com.fernwallet.data.media.logoimport.ImportError
import com.fernwallet.ui.PaparazziScreenshotTest
import com.fernwallet.ui.PaparazziTheme
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class ImportLogoFromUrlPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    private val actions = ImportSheetActions({}, {}, {}, {}, {}, {}, {}, {})

    private fun badge(color: Color, size: Int = 96): ImageBitmap = ImageBitmap(size, size).also {
        val canvas = Canvas(it)
        canvas.drawCircle(Offset(size / 2f, size / 2f), size * 0.42f, Paint().apply { this.color = color })
        canvas.drawCircle(Offset(size / 2f, size / 2f), size * 0.16f, Paint().apply { this.color = Color.White })
    }

    private fun previews(count: Int) = listOf(
        Color(0xFFD32F2F),
        Color(0xFF1976D2),
        Color(0xFF388E3C),
        Color(0xFFF57C00),
        Color(0xFF7B1FA2)
    )
        .take(count).mapIndexed { i, c -> ImportPreview("image-$i", 180 - i * 24, 180 - i * 24, badge(c)) }

    private fun show(state: ImportSheetState, target: ImportTarget = ImportTarget.Logo) = snapshot(theme) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Box {
                ImportLogoFromUrlContent(target, "HDFC Bank", Color(0xFF004C8F), state, actions)
            }
        }
    }

    @Test
    fun `empty address`() = show(ImportSheetState())

    @Test
    fun `address with an error`() = show(
        ImportSheetState(address = "http://bank.example", error = ImportError.UnsafeAddress)
    )

    @Test
    fun `loading`() = show(ImportSheetState(phase = ImportPhase.Loading, address = "bank.example"))

    @Test
    fun `results with a selection`() = show(
        ImportSheetState(ImportPhase.Results, "bank.example", previews = previews(5), selectedId = "image-1")
    )

    @Test
    fun `results for a background`() = show(
        ImportSheetState(ImportPhase.Results, "bank.example", previews = previews(3), selectedId = "image-0"),
        ImportTarget.Background,
    )

    @Test
    fun `other sites need confirmation`() = show(
        ImportSheetState(
            ImportPhase.Results,
            "bank.example",
            previews = previews(2),
            selectedId = "image-0",
            externalHosts = listOf("cdn.bankstatic.net")
        )
    )

    @Test
    fun `a host that did not answer can be tried again`() = show(
        ImportSheetState(
            ImportPhase.Results,
            "bank.example",
            previews = previews(1),
            selectedId = "image-0",
            retryHosts = listOf("cdn.bankstatic.net"),
        )
    )
}
