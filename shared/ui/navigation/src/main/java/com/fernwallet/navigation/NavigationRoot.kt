package com.fernwallet.navigation

import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fernwallet.design.system.motion.FernMotion
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

@SuppressLint("ComposeCompositionLocalUsage")
private val LocalNavigation = compositionLocalOf<Navigation> { error("No LocalNavigation") }

/**
 * The screen whose content is being composed. Unlike [Navigation.currentScreen] it doesn't change
 * while the screen animates out, so per-screen effects keyed on it don't restart during transitions.
 * Null outside [NavigationRoot] (previews).
 */
@SuppressLint("ComposeCompositionLocalUsage")
val LocalHostScreen = staticCompositionLocalOf<Screen?> { null }

/**
 * Default screen transition, direction taken from the back-stack order. A screen that can grow
 * out of an element of the previous one (see [sharedContainer]) only fades: the shared bounds
 * carry the motion, so nothing else competes with them.
 */
fun AnimatedContentTransitionScope<NavEntry>.defaultScreenTransition(): ContentTransform {
    val forward = targetState.id >= initialState.id
    val front = if (forward) targetState.screen else initialState.screen
    return FernMotion.screenTransform(forward = forward, container = front.containerKey() != null)
}

/**
 * Shows the current screen and animates between screens.
 *
 * Back goes through the system's predictive back: when back would simply return to the previous
 * screen, the transition follows the gesture (the previous screen is revealed as the finger moves,
 * releasing finishes the transition from where it is, cancelling plays it back). Back that a modal
 * or a screen intercepts runs when the gesture commits. When the app has nothing to go back to,
 * the handler is disabled so the system can show its own "back to home" preview.
 *
 * @param onUnhandledBack called when a screen's back override declines and there is nowhere to go.
 */
@SuppressLint("ComposeModifierMissing")
@Composable
fun NavigationRoot(
    navigation: Navigation,
    transitionSpec: AnimatedContentTransitionScope<NavEntry>.() -> ContentTransform = {
        defaultScreenTransition()
    },
    onUnhandledBack: () -> Unit = {},
    navGraph: @Composable (screen: Screen?) -> Unit
) {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val backAction = remember(dispatcher) { { dispatcher?.onBackPressed() ?: Unit } }
    CompositionLocalProvider(
        LocalNavigation provides navigation,
        LocalBackAction provides backAction,
    ) {
        val entry = navigation.currentEntry
        if (entry == null) {
            // Nothing navigated yet (app start) or previews.
            navGraph(null)
        } else {
            val parentOwner = LocalViewModelStoreOwner.current
            val stores: ScreenViewModelStores? = parentOwner?.let {
                viewModel<ScreenViewModelStores>(viewModelStoreOwner = it)
            }
            val saveableStates = rememberSaveableStateHolder()
            // First composition (also after the lock screen or a wipe): nothing of entries that are gone survives.
            remember(stores, navigation) { stores?.also { it.retainOnly(navigation.liveEntryIds()) } }
            val seekState = remember { SeekableTransitionState(entry) }
            LaunchedEffect(entry) {
                // Also finishes a predictive back from the fraction the gesture reached.
                seekState.animateTo(entry)
            }
            PredictiveBack(navigation, seekState, onUnhandledBack)

            // Lets elements of the outgoing and incoming screen connect (see sharedContainer).
            val containerShapes = remember { ContainerShapes() }
            SharedTransitionLayout {
                CompositionLocalProvider(
                    LocalSharedTransitionScope provides this,
                    LocalContainerShapes provides containerShapes,
                ) {
                    val screens = rememberTransition(seekState, label = "screen")
                    screens.AnimatedContent(
                        transitionSpec = transitionSpec,
                        contentKey = { it.id },
                    ) { shown ->
                        val visibility = transition
                        // Settled unless this screen is arriving in front (back reveals it at once).
                        val enterSettled = remember(shown) {
                            derivedStateOf {
                                val arrivingInFront = screens.targetState.id == shown.id &&
                                    screens.currentState.id < shown.id
                                !arrivingInFront || visibility.currentState == EnterExitState.Visible
                            }
                        }
                        val other = if (shown.id == screens.targetState.id) {
                            screens.currentState
                        } else {
                            screens.targetState
                        }
                        val behind = shown.id < other.id
                        // A State, read while drawing: a frame of the recede never recomposes the screen.
                        val covered = visibility.animateFloat(
                            transitionSpec = {
                                // Arriving = back reveals this screen; it must land with the leaving one.
                                if (targetState == EnterExitState.Visible) {
                                    FernMotion.recedeBackSpec()
                                } else {
                                    FernMotion.recedeSpec()
                                }
                            },
                            label = "screen_recede",
                        ) { state ->
                            if (state == EnterExitState.Visible || !behind) 0f else 1f
                        }
                        CompositionLocalProvider(
                            LocalScreenAnimationScope provides this,
                            LocalScreenEnterSettled provides enterSettled,
                        ) {
                            Box(
                                Modifier.applyPreviousScreenRecedeEffect(behind) { covered.value },
                            ) {
                                ScreenContent(shown, navigation, stores, parentOwner, saveableStates, navGraph)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Scales and dims the older screen as the newer screen enters, following predictive back progress.
 */
private fun Modifier.applyPreviousScreenRecedeEffect(
    behind: Boolean,
    covered: () -> Float,
): Modifier {
    if (!behind) return this
    return graphicsLayer {
        val scale = 1f - (1f - FernMotion.RecededScale) * covered()
        scaleX = scale
        scaleY = scale
    }.drawWithContent {
        drawContent()
        drawRect(Color.Black, alpha = FernMotion.RecededDim * covered())
    }
}

@Composable
private fun ScreenContent(
    shown: NavEntry,
    navigation: Navigation,
    stores: ScreenViewModelStores?,
    parentOwner: ViewModelStoreOwner?,
    saveableStates: SaveableStateHolder,
    navGraph: @Composable (screen: Screen?) -> Unit,
) {
    // Saved with the entry (scroll positions, text fields), kept while the entry is off screen under
    // another one and restored after process death with the entry's stable id.
    saveableStates.SaveableStateProvider(shown.id) {
        // Legacy screens keep using the Activity's ViewModels (their historic behaviour), unless they
        // opt in. Every other screen gets ViewModels of its own, kept while it's on the back stack.
        if (shown.screen.entryScopedViewModels && stores != null && parentOwner != null) {
            val owner = remember(shown, stores, parentOwner) { stores.ownerFor(shown.id, parentOwner) }
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides owner,
                LocalSavedStateRegistryOwner provides owner,
                LocalHostScreen provides shown.screen,
            ) {
                navGraph(shown.screen)
            }
        } else {
            CompositionLocalProvider(LocalHostScreen provides shown.screen) {
                navGraph(shown.screen)
            }
        }
    }
    DisposableEffect(shown, stores) {
        onDispose {
            // Runs after the exit transition. Release only if it can't be returned to.
            if (!navigation.isAlive(shown)) {
                stores?.clear(shown.id)
                saveableStates.removeState(shown.id)
            }
        }
    }
}

@Composable
private fun PredictiveBack(
    navigation: Navigation,
    seekState: SeekableTransitionState<NavEntry>,
    onUnhandledBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestOnUnhandledBack by rememberUpdatedState(onUnhandledBack)
    PredictiveBackHandler(enabled = navigation.handlesBack()) { progress ->
        val target = navigation.predictiveBackTarget()
        if (target == null) {
            // A modal or the screen decides: act once the gesture commits.
            try {
                progress.collect { navigation.modalBackProgress = it.progress }
            } finally {
                // Cancelled: the modal springs back. Committed: it keeps closing from where it is.
                navigation.modalBackProgress = 0f
            }
            @Suppress("DEPRECATION")
            if (!navigation.onBackPressed()) latestOnUnhandledBack()
            return@PredictiveBackHandler
        }
        try {
            progress.collect { event ->
                seekState.seekTo(event.progress, targetState = target)
            }
            navigation.back()
        } catch (e: CancellationException) {
            // Gesture cancelled: play the transition back to the screen that stays.
            scope.launch { seekState.animateTo(seekState.currentState) }
            throw e
        }
    }
}

@SuppressLint("ComposeCompositionLocalUsage")
private val LocalScreenEnterSettled = staticCompositionLocalOf<State<Boolean>?> { null }

/**
 * False while the screen is still sliding or growing in front of the previous one; true once it
 * has landed (and always when it is revealed by back, in previews and in tests). Use it to defer
 * heavy content, e.g. a long list, so the transition's frames stay cheap.
 */
@Composable
fun screenEnterSettled(): Boolean = LocalScreenEnterSettled.current?.value ?: true

@Composable
fun navigation(): Navigation {
    return LocalNavigation.current
}

/**
 * Provides a [ViewModel] instance scoped the screen's life.
 * When the user navigates away from the screen (it leaves the back stack) all screen scoped
 * viewModels are destroyed.
 * Does not apply for legacy screens.
 */
@Composable
inline fun <reified T : ViewModel> screenScopedViewModel(
    factory: ViewModelProvider.Factory? = null
): T {
    val viewModelStoreOwner = LocalViewModelStoreOwner.current
    requireNotNull(viewModelStoreOwner) { "No ViewModelStoreOwner provided" }
    val viewModelProvider = factory?.let {
        ViewModelProvider(viewModelStoreOwner, it)
    } ?: ViewModelProvider(viewModelStoreOwner)
    return viewModelProvider[T::class.java]
}

/**
 * Performs a system back, like the toolbar's back arrow of a screen: it goes to the screen's own
 * back handler if it has one, else through [NavigationRoot]'s predictive back handler. Provided by
 * [NavigationRoot]; it is a no-op where there is none (previews).
 */
@SuppressLint("ComposeCompositionLocalUsage")
val LocalBackAction = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * A back handler of a screen's own step (a wizard, a multi-step flow). It stands aside while a
 * legacy modal is open, so back closes the modal first (through [NavigationRoot]), and it is not a
 * predictive handler: back is committed on release, as before.
 */
@Composable
fun StepBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled && !navigation().hasOpenModal(), onBack = onBack)
}
