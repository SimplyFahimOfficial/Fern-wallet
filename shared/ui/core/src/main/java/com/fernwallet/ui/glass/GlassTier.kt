package com.fernwallet.ui.glass

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode

/**
 * How a glass surface over scrolling content is drawn. Layout and motion are the same in every tier.
 *
 * - [Opaque]: a solid palette colour with a drawn rim. Nothing is captured.
 * - [Blur]: the content behind is blurred and tinted (Android 12 and 12L).
 * - [Refraction]: blur plus refraction and a lit rim (Android 13 and later).
 */
enum class GlassTier { Opaque, Blur, Refraction }

/** What decides the [GlassTier]. Plain values, so the rule is testable on the JVM. */
data class GlassConditions(
    val sdk: Int,
    val reduceTransparency: Boolean,
    val lowRam: Boolean,
    val batterySaver: Boolean,
    /** A `PowerManager.THERMAL_STATUS_*` value; below API 29 there is none, so 0. */
    val thermalStatus: Int,
)

private const val FirstBlurSdk = Build.VERSION_CODES.S
private const val FirstRefractionSdk = Build.VERSION_CODES.TIRAMISU

/**
 * The one rule. Anything that makes the GPU work harder or the content harder to read takes the opaque
 * tier: before Android 12 (no `RenderEffect`), "Reduce transparency", a low-RAM device, battery saver and a
 * device that is throttling ([PowerManager.THERMAL_STATUS_MODERATE] or worse).
 */
fun resolveGlassTier(conditions: GlassConditions): GlassTier = when {
    conditions.sdk < FirstBlurSdk -> GlassTier.Opaque
    conditions.reduceTransparency || conditions.lowRam || conditions.batterySaver -> GlassTier.Opaque
    conditions.thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> GlassTier.Opaque
    conditions.sdk < FirstRefractionSdk -> GlassTier.Blur
    else -> GlassTier.Refraction
}

/** Tests and previews set this to pin a tier; null (the default) reads the device. */
val LocalGlassTierOverride = compositionLocalOf<GlassTier?> { null }

/** The tier for the device right now; recomposes when battery saver, heat or the accessibility setting change. */
@Composable
fun rememberGlassTier(): GlassTier {
    // Android Studio previews and layoutlib have no power or settings services.
    val pinned = LocalGlassTierOverride.current ?: GlassTier.Opaque.takeIf { LocalInspectionMode.current }
    return pinned ?: rememberDeviceGlassTier()
}

@Composable
private fun rememberDeviceGlassTier(): GlassTier {
    val context = LocalContext.current
    var conditions by remember { mutableStateOf(readGlassConditions(context)) }
    DisposableEffect(context) {
        val refresh = { conditions = readGlassConditions(context) }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?): Unit = refresh()
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean): Unit = refresh()
        }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(HighContrastText),
            false,
            observer,
        )
        val power = context.getSystemService(PowerManager::class.java)
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            PowerManager.OnThermalStatusChangedListener { refresh() }.also {
                power?.addThermalStatusListener(context.mainExecutor, it)
            }
        } else {
            null
        }
        onDispose {
            context.unregisterReceiver(receiver)
            context.contentResolver.unregisterContentObserver(observer)
            if (thermal != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                power?.removeThermalStatusListener(thermal)
            }
        }
    }
    return resolveGlassTier(conditions)
}

// Android has no public "Reduce transparency" switch. "High contrast text" is the closest accessibility
// signal every device has (shortcut: it is a hidden Settings key, so an OEM that renames it just gets blur).
private const val HighContrastText = "high_text_contrast_enabled"

private fun readGlassConditions(context: Context): GlassConditions {
    val power = context.getSystemService(PowerManager::class.java)
    return GlassConditions(
        sdk = Build.VERSION.SDK_INT,
        reduceTransparency = Settings.Secure.getInt(context.contentResolver, HighContrastText, 0) == 1,
        lowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true,
        batterySaver = power?.isPowerSaveMode == true,
        thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            power?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        } else {
            PowerManager.THERMAL_STATUS_NONE
        },
    )
}
