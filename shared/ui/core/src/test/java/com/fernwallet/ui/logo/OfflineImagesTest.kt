package com.fernwallet.ui.logo

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import okhttp3.Request
import org.junit.Test
import java.io.IOException

class OfflineImagesTest {
    @Test
    fun `the image loader's http client refuses to open a connection and counts the attempt`() {
        val before = OfflineImages.RefusedCalls.attempts

        shouldThrow<IOException> {
            OfflineImages.RefusedCalls.newCall(Request.Builder().url("https://example.com/logo.png").build())
        }

        OfflineImages.RefusedCalls.attempts shouldBe before + 1
    }
}
