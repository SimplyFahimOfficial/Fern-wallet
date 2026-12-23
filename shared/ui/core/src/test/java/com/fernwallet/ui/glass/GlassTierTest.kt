package com.fernwallet.ui.glass

import android.os.PowerManager
import io.kotest.matchers.shouldBe
import org.junit.Test

class GlassTierTest {
    private fun conditions(
        sdk: Int,
        reduceTransparency: Boolean = false,
        lowRam: Boolean = false,
        batterySaver: Boolean = false,
        thermalStatus: Int = PowerManager.THERMAL_STATUS_NONE,
    ) = GlassConditions(sdk, reduceTransparency, lowRam, batterySaver, thermalStatus)

    private val s = 31
    private val t = 33

    @Test
    fun `before Android 12 the bar is opaque, whatever else is true`() {
        resolveGlassTier(conditions(sdk = 28)) shouldBe GlassTier.Opaque
        resolveGlassTier(conditions(sdk = 30)) shouldBe GlassTier.Opaque
    }

    @Test
    fun `Android 12 and 12L blur, Android 13 and later refract`() {
        resolveGlassTier(conditions(sdk = s)) shouldBe GlassTier.Blur
        resolveGlassTier(conditions(sdk = 32)) shouldBe GlassTier.Blur
        resolveGlassTier(conditions(sdk = t)) shouldBe GlassTier.Refraction
        resolveGlassTier(conditions(sdk = 36)) shouldBe GlassTier.Refraction
    }

    @Test
    fun `each fallback condition alone makes the bar opaque on a new device`() {
        resolveGlassTier(conditions(36, reduceTransparency = true)) shouldBe GlassTier.Opaque
        resolveGlassTier(conditions(36, lowRam = true)) shouldBe GlassTier.Opaque
        resolveGlassTier(conditions(36, batterySaver = true)) shouldBe GlassTier.Opaque
        resolveGlassTier(conditions(36, thermalStatus = PowerManager.THERMAL_STATUS_MODERATE)) shouldBe GlassTier.Opaque
        resolveGlassTier(conditions(36, thermalStatus = PowerManager.THERMAL_STATUS_CRITICAL)) shouldBe GlassTier.Opaque
    }

    @Test
    fun `a warm but unthrottled device keeps its glass`() {
        resolveGlassTier(conditions(sdk = 36, thermalStatus = PowerManager.THERMAL_STATUS_LIGHT)) shouldBe
            GlassTier.Refraction
    }

    @Test
    fun `fallbacks also apply on Android 12`() {
        resolveGlassTier(conditions(sdk = s, batterySaver = true)) shouldBe GlassTier.Opaque
        resolveGlassTier(conditions(sdk = s, reduceTransparency = true)) shouldBe GlassTier.Opaque
    }
}
