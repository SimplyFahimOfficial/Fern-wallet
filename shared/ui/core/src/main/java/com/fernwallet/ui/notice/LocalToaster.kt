package com.fernwallet.ui.notice

import androidx.compose.runtime.staticCompositionLocalOf
import com.fernwallet.base.Toaster

/** The app's [Toaster] for composables with no ViewModel to inject it into; null in previews and tests. */
val LocalToaster = staticCompositionLocalOf<Toaster?> { null }
