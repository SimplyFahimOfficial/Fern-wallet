package com.fernwallet.uitests

import android.os.Bundle
import android.os.Parcel
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.model.TransactionType
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.MainScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.NavigationRoot
import com.fernwallet.navigation.NavigationSavedState
import com.fernwallet.navigation.OnboardingScreen
import com.fernwallet.navigation.RestoredNavigation
import com.fernwallet.navigation.ScreenViewModelStores
import com.fernwallet.navigation.screenScopedViewModel
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ARCH-03 / TST-04: the production wiring (`NavigationSavedState`, `ScreenViewModelStores`,
 * `NavigationRoot`) against a "process" that is born from saved state: the draft of the editor that
 * was open is there on the first frame, also after the app sat locked, and never after a wipe.
 */
@RunWith(AndroidJUnit4::class)
class NavigationRestorationTest {
    @get:Rule
    val rule = createComposeRule()

    class DraftViewModel(val handle: SavedStateHandle) : ViewModel()

    /** A process: its own Activity-level stores and saved-state registry, like a fresh start. */
    private class Process(saved: Bundle?) :
        ViewModelStoreOwner, HasDefaultViewModelProviderFactory, SavedStateRegistryOwner, LifecycleOwner {
        override val viewModelStore = ViewModelStore()
        private val lifecycleRegistry = LifecycleRegistry.createUnsafe(this)
        private val controller = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry
        override val defaultViewModelProviderFactory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                when (modelClass) {
                    ScreenViewModelStores::class.java -> ScreenViewModelStores()
                    else -> DraftViewModel(extras.createSavedStateHandle())
                } as T
        }
        override val defaultViewModelCreationExtras: CreationExtras = CreationExtras.Empty

        val navigation = Navigation()
        val stores = ViewModelProvider(this)[ScreenViewModelStores::class.java]
        private var offered: RestoredNavigation? = null
        val restored: RestoredNavigation?

        init {
            controller.performAttach()
            controller.performRestore(saved)
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
            // RootActivity.onCreate: before anything is composed.
            restored = NavigationSavedState.attach(savedStateRegistry, navigation, stores, { offered }, { emptyList() })
            offered = restored
        }

        /** RootViewModel.start for an onboarded, unlocked-or-not wallet whose restore is allowed. */
        fun restoreNavigation(): Boolean {
            val saved = restored ?: return false
            offered = null
            saved.entryStates.restore(saved.entries)
            val ok = navigation.restoreState(saved.stack)
            if (ok) stores.retainOnly(navigation.liveEntryIds()) else stores.discardRestored()
            return ok
        }

        /** RootViewModel.start for a wallet that is not restored (not onboarded, wiped...). */
        fun rejectRestore() {
            offered = null
            stores.discardRestored()
        }

        /** What the system keeps when it kills this process, as it comes out of its Parcel. */
        fun saveForTheSystem(): Bundle {
            val out = Bundle().also { controller.performSave(it) }
            val parcel = Parcel.obtain()
            try {
                parcel.writeBundle(out)
                parcel.setDataPosition(0)
                return parcel.readBundle(javaClass.classLoader)!!
            } finally {
                parcel.recycle()
            }
        }
    }

    private val editor = EditTransactionScreen(initialTransactionId = null, type = TransactionType.EXPENSE)
    private var shown by mutableStateOf<Process?>(null)
    private val firstFrames = mutableListOf<String?>()

    private fun show(process: Process?) {
        shown = process
        rule.waitForIdle()
    }

    private fun setContent() = rule.setContent {
        shown?.let { process ->
            key(process) {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides process,
                    LocalSavedStateRegistryOwner provides process,
                ) {
                    NavigationRoot(process.navigation) { screen ->
                        if (screen is EditTransactionScreen) {
                            val draft = screenScopedViewModel<DraftViewModel>().handle.get<Bundle>("draft")
                            firstFrames += draft?.getString("amount")
                        }
                    }
                }
            }
        }
    }

    private fun typeAndDie(amount: String): Bundle {
        val first = Process(null)
        first.navigation.navigateTo(MainScreen)
        first.navigation.navigateTo(editor)
        setContent()
        show(first)
        rule.runOnIdle {
            // The editor writes its draft into its entry's SavedStateHandle as the user types.
            val owner = first.stores.ownerFor(first.navigation.currentEntry!!.id, first)
            ViewModelProvider(owner)[DraftViewModel::class.java].handle["draft"] =
                Bundle().apply { putString("amount", amount) }
        }
        val saved = first.saveForTheSystem()
        show(null)
        firstFrames.clear()
        return saved
    }

    @Test
    fun `the draft of the open editor is on the first frame after the process died`() {
        val saved = typeAndDie("12345678901234567890.123456789")

        val second = Process(saved)
        second.restoreNavigation() shouldBe true
        show(second)

        firstFrames.first() shouldBe "12345678901234567890.123456789"
        second.navigation.currentScreen shouldBe editor
    }

    @Test
    fun `a draft stays saved while the app is locked, however often the activity is saved`() {
        val saved = typeAndDie("77.10")

        // The app starts locked: restored, but no screen is composed (show(null)), and it is saved again.
        val locked = Process(saved)
        locked.restoreNavigation() shouldBe true
        val savedWhileLocked = locked.saveForTheSystem()
        val lockedAgain = Process(savedWhileLocked)
        lockedAgain.restoreNavigation() shouldBe true
        val savedAgain = lockedAgain.saveForTheSystem()

        val unlocked = Process(savedAgain)
        unlocked.restoreNavigation() shouldBe true
        show(unlocked)

        firstFrames.first() shouldBe "77.10"
    }

    @Test
    fun `a save before the restore was applied keeps what the previous process left`() {
        val saved = typeAndDie("5.5")

        val early = Process(saved) // restore offered, RootViewModel has not run yet
        val savedEarly = early.saveForTheSystem()

        val later = Process(savedEarly)
        later.restoreNavigation() shouldBe true
        show(later)

        firstFrames.first() shouldBe "5.5"
    }

    @Test
    fun `after a wipe nothing of the old wallet's drafts is saved or shown`() {
        val saved = typeAndDie("999")
        val restored = Process(saved)
        restored.restoreNavigation() shouldBe true
        val oldEntry = restored.navigation.currentEntry!!.id

        // "Delete all data" (LogoutLogic.showOnboarding), then the screens come back.
        restored.navigation.resetBackStack()
        restored.navigation.navigateTo(OnboardingScreen)
        show(restored)

        val afterWipe = restored.saveForTheSystem()
        val next = Process(afterWipe)
        (next.restored!!.entries?.containsKey(oldEntry.toString()) ?: false) shouldBe false
        next.restored!!.stack.contains("EditTransactionScreen") shouldBe false
        firstFrames.size shouldBe 0
    }

    @Test
    fun `a stack that was not restored does not hand its drafts to new entries with the same ids`() {
        val saved = typeAndDie("424242")

        val second = Process(saved)
        second.rejectRestore() // e.g. the wallet is no longer onboarded
        // Fresh start: ids begin at 0 again, so the editor gets the id the old one had.
        second.navigation.navigateTo(MainScreen)
        second.navigation.navigateTo(editor)
        show(second)

        firstFrames.first() shouldBe null
    }
}
