package com.fernwallet.navigation

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Marks a screen in the Fern Wallet's navigation graph.
 * Extend it when creating a new screen.
 *
 * Screens are immutable navigation arguments (data classes/objects with `val`s only); keep it so.
 */
@Immutable
@Serializable
sealed interface Screen {
    /**
     * Marks whether a given screen is a legacy Fern Wallet one.
     * If it's a legacy screen, it automatically adds a Surface to make it work.
     * Do NOT mark new Material3 screens as legacy: give them an opaque root instead (a Scaffold,
     * or `Modifier.background(UI.colors.pure)`). A transparent screen shows the one behind it
     * through the transition.
     */
    val isLegacy: Boolean
        get() = false

    /**
     * Whether this screen's ViewModels belong to its back-stack entry (a visit of the screen), so two
     * visits don't share state and the ViewModel can keep a `SavedStateHandle`. Legacy screens
     * share the Activity's ViewModels, except the ones that opt in here after being made to reset
     * themselves on every visit (ARCH-03).
     */
    val entryScopedViewModels: Boolean
        get() = !isLegacy
}
