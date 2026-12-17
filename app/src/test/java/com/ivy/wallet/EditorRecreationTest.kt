package com.ivy.wallet

import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.base.legacy.Theme
import com.ivy.base.model.TransactionType
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.SettingsEntity
import com.ivy.navigation.EditTransactionScreen
import com.ivy.navigation.ScreenViewModelStores
import com.ivy.transaction.EditTransactionDraft
import com.ivy.transaction.EditTransactionViewEvent
import com.ivy.transaction.EditTransactionViewModel
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * ARCH-03: the transaction editor, created by the production Hilt factory from an entry owner, keeps
 * its draft in the entry's SavedStateHandle: typed amount and title (the title the field shows)
 * come back after the Activity and the process were recreated, and a saved transaction never does.
 */
@RunWith(AndroidJUnit4::class)
class EditorRecreationTest {
    private val app = ApplicationProvider.getApplicationContext<IvyAndroidApp>()
    private val screen = EditTransactionScreen(initialTransactionId = null, type = TransactionType.EXPENSE)

    @Before
    fun wallet() {
        runBlocking {
            app.db.writeSettingsDao.save(SettingsEntity(Theme.LIGHT, "USD", 0.0, "Test"))
            app.db.writeAccountDao.save(AccountEntity(name = "Wallet", currency = "USD", color = 0))
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun awaitMain(done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (System.nanoTime() < end && !done()) {
            idle()
            Thread.sleep(10)
        }
    }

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

    private fun activity(): RootActivity = Robolectric.buildActivity(RootActivity::class.java).create().get()

    // The editor's own Compose state, which is what its screen reads (private to the ViewModel).
    private fun EditTransactionViewModel.state(name: String): Any? {
        val field = javaClass.getDeclaredField("$name\$delegate").apply { isAccessible = true }
        return (field.get(this) as androidx.compose.runtime.State<*>).value
    }

    // The transaction the editor is building; its id is what its tag associations are keyed by.
    private fun EditTransactionViewModel.transactionId(): java.util.UUID {
        val field = javaClass.getDeclaredField("loadedTransaction").apply { isAccessible = true }
        return (field.get(this) as com.ivy.base.legacy.Transaction).id
    }

    // What the editor has put in its entry's SavedStateHandle: what survives the process.
    private fun EditTransactionViewModel.draft(): EditTransactionDraft? {
        val field = javaClass.getDeclaredField("savedState").apply { isAccessible = true }
        val handle = field.get(this) as SavedStateHandle
        return EditTransactionDraft.fromBundle(handle.get<Bundle>(EditTransactionDraft.KEY))
    }

    @Test
    fun `amount and title come back after a new activity and process, from the production factory`() {
        // Process 1: the editor is created for entry 500 exactly like NavigationRoot does.
        val first = activity()
        val firstStores = ViewModelProvider(first)[ScreenViewModelStores::class.java]
        val owner = firstStores.ownerFor(500, first)
        val vm = ViewModelProvider(owner)[EditTransactionViewModel::class.java]
        vm.start(screen)
        awaitMain { (vm.state("accounts") as List<*>).isNotEmpty() }
        // The draft is only watched once the editor has loaded its transaction: typing before that (a loaded machine
        // gets there late) is not stored, which this test would then report as a restore failure.
        awaitMain { runCatching { vm.transactionId() }.isSuccess }
        vm.onEvent(EditTransactionViewEvent.OnAmountChanged(12.3))
        vm.onEvent(EditTransactionViewEvent.OnTitleChanged("Groceries"))
        awaitMain { vm.state("amount") == 12.3 }
        vm.state("amount") shouldBe 12.3 // the typing reached the editor, before it is saved
        // `start` sets the transaction before it reads its tags (IO) and starts watching the draft: typing in between
        // stays in the editor and reaches the handle once the watcher runs. Saving the state before that is what
        // failed on a slow CI runner (a fixed 0.5 s wait here). Wait for the draft itself, then check it.
        awaitMain { vm.draft()?.amount == "12.3" }
        vm.draft()?.amount shouldBe "12.3"
        vm.draft()?.title shouldBe "Groceries"
        val transactionId = vm.transactionId()
        val saved = Bundle().apply { putBundle("entries", firstStores.saveAll()) }.throughTheSystem()

        // Process 2: new Activity, new stores, entry 500 restored before it is created.
        val second = activity()
        val secondStores = ViewModelProvider(second)[ScreenViewModelStores::class.java]
        secondStores.restore(saved.getBundle("entries"))
        val vm2 = ViewModelProvider(secondStores.ownerFor(500, second))[EditTransactionViewModel::class.java]
        vm2.start(screen)
        awaitMain { vm2.state("amount") == 12.3 }

        vm2.state("amount") shouldBe 12.3
        vm2.state("initialTitle") shouldBe "Groceries" // what the title field shows
        // Same transaction, so tags chosen before the restart stay attached and a re-save is an update.
        vm2.transactionId() shouldBe transactionId
    }
}
