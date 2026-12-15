package com.ivy.settings.backup

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.ui.testing.PaparazziScreenshotTest
import com.ivy.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class AutoBackupScreenPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
    @param:TestParameter
    private val preview: AutoBackupPreview,
) : PaparazziScreenshotTest() {
    @Test
    fun `snapshot automatic backups screen`() {
        snapshot(theme) {
            AutoBackupScreenUiTest(isDark = theme == PaparazziTheme.Dark, preview = preview)
        }
    }
}
