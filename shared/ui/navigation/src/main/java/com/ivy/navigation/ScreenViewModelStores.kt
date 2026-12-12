package com.ivy.navigation

import android.os.Bundle
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/**
 * Holds one [EntryViewModelStoreOwner] per back-stack entry ([NavEntry.id]) whose screen scopes
 * its ViewModels to the entry ([Screen.entryScopedViewModels]).
 *
 * It is itself a ViewModel of the Activity, so screen ViewModels survive configuration changes and
 * are cleared together with the Activity. An entry's owner is cleared as soon as the entry has left
 * the back stack and its screen has left the composition (after its exit transition).
 *
 * Each owner has a saved-state registry of its own, so a ViewModel's `SavedStateHandle` is kept in
 * the Activity's saved state under the entry's id and given back, after the process died, to the
 * ViewModel of the entry that was restored with that id.
 *
 * This replaces clearing the whole Activity ViewModelStore on navigation, which also destroyed the
 * ViewModels of the screen being opened and of the app root (blank screens, dead buttons).
 */
class ScreenViewModelStores : ViewModel() {
    private val owners = HashMap<Long, EntryViewModelStoreOwner>()

    // Saved state of entries of a previous process, handed out once, when their owner is created.
    private var restored: Bundle? = null

    @Synchronized
    fun ownerFor(entryId: Long, parent: ViewModelStoreOwner): EntryViewModelStoreOwner =
        owners.getOrPut(entryId) {
            EntryViewModelStoreOwner(parent, restored?.getBundle(entryId.toString()))
        }

    @Synchronized
    fun clear(entryId: Long) {
        owners.remove(entryId)?.destroy()
        restored?.remove(entryId.toString())
    }

    @Synchronized
    fun hasStore(entryId: Long): Boolean = entryId in owners

    /** Saved state of every live entry, for the Activity's saved state. */
    @Synchronized
    fun saveAll(): Bundle = Bundle().also { out ->
        // Entries that weren't composed yet in this process keep what was restored for them.
        restored?.let { out.putAll(it) }
        owners.forEach { (id, owner) -> out.putBundle(id.toString(), owner.save()) }
    }

    @Synchronized
    fun restore(saved: Bundle?) {
        if (restored == null) restored = saved
    }

    @Synchronized
    internal fun clearAll() {
        val all = owners.values.toList().also { owners.clear() }
        restored = null
        all.forEach { it.destroy() }
    }

    override fun onCleared() {
        clearAll()
    }
}

/**
 * ViewModel, saved-state and lifecycle owner of one back-stack entry. Creates ViewModels with the
 * Activity's (Hilt) factory, so a `@HiltViewModel` that takes a `SavedStateHandle` gets the
 * entry's own.
 */
class EntryViewModelStoreOwner internal constructor(
    private val parent: ViewModelStoreOwner,
    restoredState: Bundle?,
) : ViewModelStoreOwner, SavedStateRegistryOwner, HasDefaultViewModelProviderFactory {
    override val viewModelStore = ViewModelStore()

    // Unsafe: no main-thread check; the owner is only touched from composition and tests.
    private val registry = LifecycleRegistry.createUnsafe(this)
    private val controller = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    init {
        controller.performAttach()
        controller.performRestore(restoredState)
        enableSavedStateHandles()
        registry.currentState = Lifecycle.State.RESUMED
    }

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = (parent as? HasDefaultViewModelProviderFactory)?.defaultViewModelProviderFactory
            ?: ViewModelProvider.NewInstanceFactory()

    override val defaultViewModelCreationExtras: CreationExtras
        get() {
            val parentExtras = (parent as? HasDefaultViewModelProviderFactory)?.defaultViewModelCreationExtras
                ?: CreationExtras.Empty
            // This entry's store and registry: its SavedStateHandles live and are saved here.
            return MutableCreationExtras(parentExtras).apply {
                set(VIEW_MODEL_STORE_OWNER_KEY, this@EntryViewModelStoreOwner)
                set(SAVED_STATE_REGISTRY_OWNER_KEY, this@EntryViewModelStoreOwner)
            }
        }

    fun save(): Bundle = Bundle().also { controller.performSave(it) }

    internal fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
