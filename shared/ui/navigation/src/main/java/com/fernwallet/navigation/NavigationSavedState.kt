package com.fernwallet.navigation

import android.os.Bundle
import androidx.savedstate.SavedStateRegistry

/**
 * What the system's saved state held when it killed the process (ARCH-03): the back stack as text,
 * the saved state of each entry's ViewModels, and a fingerprint of the launch intent the app had
 * already handled. Nothing in it is applied before the app decides to (see `RootViewModel`).
 */
class RestoredNavigation(
    val stack: String,
    val entries: Bundle?,
    val handledIntents: List<String>,
    val entryStates: ScreenViewModelStores,
)

/** Wires the back stack and the entries' saved state to an Activity's saved-state registry. */
object NavigationSavedState {
    private const val Key = "fern.navigation"
    private const val StackKey = "stack"
    private const val EntriesKey = "entries"
    private const val IntentKey = "handled_intents"
    private const val MaxIntents = 16
    private const val MaxFingerprint = 256

    /**
     * Registers the provider for the Activity's whole lifetime, and returns what the previous
     * process saved. Call it from `onCreate`, before anything is composed: the lock screen or a wipe
     * replaces the screens, and the saved state must still be written then and found first.
     *
     * @param pending what was offered for restoring and not used yet; it is saved as it is, so a save
     *   before the restore happened can't lose it
     */
    fun attach(
        registry: SavedStateRegistry,
        navigation: Navigation,
        entryStates: ScreenViewModelStores,
        pending: () -> RestoredNavigation?,
        handledIntents: () -> List<String>,
    ): RestoredNavigation? {
        registry.registerSavedStateProvider(Key) {
            val unused = pending()
            Bundle().apply {
                putString(StackKey, unused?.stack ?: navigation.saveState())
                putBundle(EntriesKey, unused?.entries ?: entryStates.saveAll(navigation.liveEntryIds()))
                putStringArrayList(IntentKey, ArrayList(unused?.handledIntents ?: handledIntents()))
            }
        }
        val saved = registry.consumeRestoredStateForKey(Key)
        val stack = saved?.getString(StackKey)
        return stack?.let {
            RestoredNavigation(it, saved.getBundle(EntriesKey), saved.handledIntentList(), entryStates)
        }
    }

    // Our own saved text, but bounded all the same.
    private fun Bundle.handledIntentList(): List<String> =
        getStringArrayList(IntentKey).orEmpty().take(MaxIntents).map { it.take(MaxFingerprint) }
}
