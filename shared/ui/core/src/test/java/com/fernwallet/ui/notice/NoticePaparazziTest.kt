package com.fernwallet.ui.notice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.ui.PaparazziScreenshotTest
import com.fernwallet.ui.PaparazziTheme
import com.fernwallet.ui.R
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Every kind of notice at rest: one frame, with animations removed so the pill is open and its icon complete. */
@RunWith(TestParameterInjector::class)
class NoticePaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Before
    fun noAnimations() {
        MotionPreferences.reduceMotion = true
    }

    @After
    fun reset() {
        MotionPreferences.reduceMotion = false
    }

    private fun notice(
        type: NoticeType,
        text: String,
        count: Int = 1,
        undo: Boolean = false,
        timeout: Long = 0,
    ) = Notice(
        id = 1,
        slot = 1,
        type = type,
        text = text,
        count = count,
        actionLabel = if (undo) R.string.undo else 0,
        onUndo = if (undo) ({ true }) else null,
        timeoutMillis = timeout,
    )

    @Test
    fun `every kind of notice`() {
        snapshot(theme) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                listOf(
                    notice(NoticeType.Success, "Backup saved"),
                    notice(NoticeType.Error, "Save failed", count = 3),
                    notice(NoticeType.Warning, "Some exchange rates are missing"),
                    notice(NoticeType.Info, "Copied to clipboard"),
                    notice(NoticeType.Loading, "Restoring the transaction"),
                    notice(NoticeType.Info, "Transaction deleted", undo = true, timeout = 5_000),
                    notice(
                        NoticeType.Error,
                        "The backup could not be written because the device has no space left. " +
                            "Free some space and try again.",
                    ),
                ).forEach { NoticePill(it, onTimeout = {}, onDismiss = {}, onUndo = {}) }
            }
        }
    }
}
