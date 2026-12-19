package com.fernwallet.design.utils

import android.os.Handler
import android.os.Looper

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun postDelayed(delayMs: Long, run: () -> Unit) {
    Handler(Looper.getMainLooper()).postDelayed({ run() }, delayMs)
}
