package com.fernwallet.wallet

import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.ScreenViewModelStores
import com.fernwallet.transaction.EditTransactionDraft
import com.fernwallet.transaction.EditTransactionViewEvent
import com.fernwallet.transaction.EditTransactionViewModel
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Job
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
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()
    private val screen = EditTransactionScreen(initialTransactionId = null, type = TransactionType.EXPENSE)

    @Before
    fun wallet() {
        runBlocking {
            app.db.writeSettingsDao.save(SettingsEntity(Theme.LIGHT, "USD", 0.0, "Test"))
            app.db.writeAccountDao.save(AccountEntity(name = "Wallet", currency = "USD", color = 0))
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    // Waits for [done], doing what a running app does every frame: the editor's draft is a snapshotFlow, which only
    // sees a change once the snapshot's writes are applied. Without a frame loop (this test has no composition), a
    // change made after the draft watcher started was never seen, and the draft kept the amount it had.
    private fun awaitMain(done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (System.nanoTime() < end && !done()) {
            idle()
            Snapshot.sendApplyNotifications()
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
        return (field.get(this) as com.fernwallet.base.legacy.Transaction).id
    }

    // What the editor has put in its entry's SavedStateHandle: what survives the process.
    private fun EditTransactionViewModel.draft(): EditTransactionDraft? {
        val field = javaClass.getDeclaredField("savedState").apply { isAccessible = true }
        val handle = field.get(this) as SavedStateHandle
        return EditTransactionDraft.fromBundle(handle.get<Bundle>(EditTransactionDraft.KEY))
    }

    private fun EditTransactionViewModel.watchingDraft(): Boolean {
        val job = javaClass.getDeclaredField("draftJob").apply { isAccessible = true }.get(this) as Job?
        return job?.isActive == true
    }

    @Test
    fun `typing after the draft watcher is running is stored too`() {
        val activity = activity()
        val stores = ViewModelProvider(activity)[ScreenViewModelStores::class.java]
        val vm = ViewModelProvider(stores.ownerFor(501, activity))[EditTransactionViewModel::class.java]
        vm.start(screen)
        // Deterministically the late ordering: the watcher is running and has stored its first value before any typing.
        awaitMain { vm.watchingDraft() && vm.draft() != null }
        vm.draft()?.amount shouldBe "0.0" // nothing typed yet

        vm.onEvent(EditTransactionViewEvent.OnAmountChanged(12.3))
        vm.onEvent(EditTransactionViewEvent.OnTitleChanged("Groceries"))
        awaitMain { vm.draft()?.amount == "12.3" && vm.draft()?.title == "Groceries" }

        vm.draft()?.amount shouldBe "12.3"
        vm.draft()?.title shouldBe "Groceries"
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
        // Whether the typing came before the draft watcher started (it then reaches the handle with the watcher's first
        // value) or after (it needs the apply notification a frame sends, see awaitMain) depends on timing, and either
        // way the handle must end up holding it. Wait for the draft itself, then check it: no fixed delay.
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
