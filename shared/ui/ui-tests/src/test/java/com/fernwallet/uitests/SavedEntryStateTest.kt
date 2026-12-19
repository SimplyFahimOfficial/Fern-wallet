package com.fernwallet.uitests

import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.navigation.ScreenViewModelStores
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ARCH-03 and TST-04: what an editor keeps in its `SavedStateHandle` comes back, with the same entry,
 * after the process died; two visits of a screen never share it; a cleared entry leaves nothing.
 */
@RunWith(AndroidJUnit4::class)
class SavedEntryStateTest {
    class DraftViewModel(val handle: SavedStateHandle) : ViewModel()

    // The Activity's side: a Hilt-like factory that gives the ViewModel the entry's SavedStateHandle.
    private class ActivityOwner : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
        override val viewModelStore = ViewModelStore()
        override val defaultViewModelProviderFactory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                DraftViewModel(extras.createSavedStateHandle()) as T
        }
        override val defaultViewModelCreationExtras: CreationExtras = CreationExtras.Empty
    }

    private val amount = "12345678901234567890.123456789"

    private fun ScreenViewModelStores.draftOf(entryId: Long, activity: ViewModelStoreOwner): DraftViewModel =
        ViewModelProvider(ownerFor(entryId, activity))[DraftViewModel::class.java]

    // What the system does between two processes.
    private fun Bundle.throughTheSystem(): Bundle {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(this)
            parcel.setDataPosition(0)
            return parcel.readBundle(javaClass.classLoader)!!
        } finally {
            parcel.recycle()
        }
    }

    private fun draft(text: String) = Bundle().apply { putString("amount", text) }

    @Test
    fun `a draft comes back to the same entry after the process died`() {
        val before = ScreenViewModelStores()
        val vm = before.draftOf(7, ActivityOwner())
        vm.handle["draft"] = draft(amount)
        val saved = before.saveAll().throughTheSystem()

        val after = ScreenViewModelStores().also { it.restore(saved) }
        val restored = after.draftOf(7, ActivityOwner())

        restored.handle.get<Bundle>("draft")?.getString("amount") shouldBe amount
    }

    @Test
    fun `a draft survives being restored but not yet opened, and a second save`() {
        val before = ScreenViewModelStores()
        before.draftOf(7, ActivityOwner()).handle["draft"] = draft(amount)

        // The app starts locked: the entry is restored but its screen isn't composed yet.
        val locked = ScreenViewModelStores().also { it.restore(before.saveAll().throughTheSystem()) }
        val savedAgain = locked.saveAll().throughTheSystem()

        val unlocked = ScreenViewModelStores().also { it.restore(savedAgain) }
        unlocked.draftOf(7, ActivityOwner()).handle.get<Bundle>("draft")?.getString("amount") shouldBe amount
    }

    @Test
    fun `two visits of the same screen do not share a draft`() {
        val stores = ScreenViewModelStores()
        val activity = ActivityOwner()
        val first = stores.draftOf(1, activity)
        val second = stores.draftOf(2, activity)

        first.handle["draft"] = draft("1")

        (first === second).shouldBeFalse()
        second.handle.get<Bundle>("draft") shouldBe null
        stores.draftOf(1, activity) shouldBe first
    }

    @Test
    fun `a cleared entry leaves no draft behind, not even for a restored id`() {
        val stores = ScreenViewModelStores()
        stores.draftOf(5, ActivityOwner()).handle["draft"] = draft("5")

        // The entry left the back stack (saved, backed out, or "Delete all data" reset it).
        stores.clear(5)
        stores.hasStore(5).shouldBeFalse()

        val saved = stores.saveAll().throughTheSystem()
        saved.containsKey("5").shouldBeFalse()
        val restored = ScreenViewModelStores().also { it.restore(saved) }
        restored.draftOf(5, ActivityOwner()).handle.get<Bundle>("draft") shouldBe null
    }

    @Test
    fun `an entry restored for a screen that is gone is dropped when it is cleared`() {
        val before = ScreenViewModelStores()
        before.draftOf(3, ActivityOwner()).handle["draft"] = draft("3")
        val after = ScreenViewModelStores().also { it.restore(before.saveAll().throughTheSystem()) }

        after.clear(3) // the navigation did not restore that entry

        after.saveAll().containsKey("3").shouldBeFalse()
        after.hasStore(3).shouldBeFalse()
        after.draftOf(3, ActivityOwner()).handle.get<Bundle>("draft") shouldBe null
    }
}
