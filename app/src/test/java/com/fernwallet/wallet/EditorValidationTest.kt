package com.fernwallet.wallet

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.domain.forms.FormError
import com.fernwallet.domain.forms.FormIssue
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.navigation.EditPlannedScreen
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.ScreenViewModelStores
import com.fernwallet.planned.edit.EditPlannedScreenEvent
import com.fernwallet.planned.edit.EditPlannedViewModel
import com.fernwallet.transaction.EditTransactionViewEvent
import com.fernwallet.transaction.EditTransactionViewModel
import io.kotest.matchers.shouldBe
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

/**
 * Save explains what is missing under the amount (and the schedule) instead of in a toast, and says nothing more
 * once the user has changed it. The editors are created by the production Hilt factory, like in the app.
 */
@RunWith(AndroidJUnit4::class)
class EditorValidationTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()

    @Before
    fun wallet() {
        runBlocking {
            app.db.writeSettingsDao.save(SettingsEntity(Theme.LIGHT, "USD", 0.0, "Test"))
            app.db.writeAccountDao.save(AccountEntity(name = "Wallet", currency = "USD", color = 0))
        }
        ShadowToast.reset()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun issues(viewModel: Any): List<FormIssue> {
        val field = viewModel.javaClass.getDeclaredField("formIssues\$delegate").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        return (field.get(viewModel) as androidx.compose.runtime.State<List<FormIssue>>).value
    }

    @Test
    fun `a transaction with no amount says so, shows no toast, and the message goes when the amount is typed`() {
        val activity = Robolectric.buildActivity(RootActivity::class.java).create().get()
        val owner = ViewModelProvider(activity)[ScreenViewModelStores::class.java].ownerFor(601, activity)
        val vm = ViewModelProvider(owner)[EditTransactionViewModel::class.java]
        vm.start(EditTransactionScreen(initialTransactionId = null, type = TransactionType.EXPENSE))
        idle()

        vm.onEvent(EditTransactionViewEvent.Save(closeScreen = true))
        idle()

        issues(vm).map { it.error } shouldBe listOf(FormError.AmountRequired)
        ShadowToast.shownToastCount() shouldBe 0

        vm.onEvent(EditTransactionViewEvent.OnAmountChanged(12.3))
        issues(vm) shouldBe emptyList()
    }

    @Test
    fun `a preview shows the tapped row, takes no input, and gives way to the stored transaction`() {
        val activity = Robolectric.buildActivity(RootActivity::class.java).create().get()
        val owner = ViewModelProvider(activity)[ScreenViewModelStores::class.java].ownerFor(603, activity)
        val vm = ViewModelProvider(owner)[EditTransactionViewModel::class.java]
        val account = Account(name = "Wallet", color = 0, currency = "USD")
        val tapped = Transaction(accountId = account.id, type = TransactionType.EXPENSE, amount = BigDecimal("42.5"))
        fun amount(): Double {
            val field = vm.javaClass.getDeclaredField("amount\$delegate").apply { isAccessible = true }
            return (field.get(vm) as androidx.compose.runtime.DoubleState).doubleValue
        }

        vm.preview(tapped, account, toAccount = null, category = null, knownAccounts = listOf(account))
        amount() shouldBe 42.5
        vm.onEvent(EditTransactionViewEvent.OnAmountChanged(1.0)) // nothing is loaded to change
        idle()
        amount() shouldBe 42.5

        // The stored transaction differs from the (stale) row that was tapped: the stored one wins.
        runBlocking {
            val wallet = app.db.accountDao.findAll().first()
            app.db.writeTransactionDao.save(
                TransactionEntity(
                    accountId = wallet.id,
                    type = TransactionType.EXPENSE,
                    amount = 7.0,
                    dateTime = Instant.EPOCH,
                    id = tapped.id,
                )
            )
        }
        vm.start(EditTransactionScreen(initialTransactionId = tapped.id, type = TransactionType.EXPENSE))
        val end = System.nanoTime() + 20_000_000_000L
        while (amount() != 7.0) {
            check(System.nanoTime() < end) { "The editor never finished loading" }
            idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun `a planned payment with no amount and no schedule names both, shows no toast, and each goes when fixed`() {
        val activity = Robolectric.buildActivity(RootActivity::class.java).create().get()
        val owner = ViewModelProvider(activity)[ScreenViewModelStores::class.java].ownerFor(602, activity)
        val vm = ViewModelProvider(owner)[EditPlannedViewModel::class.java]
        vm.start(EditPlannedScreen(plannedPaymentRuleId = null, type = TransactionType.EXPENSE))
        idle()

        vm.onEvent(EditPlannedScreenEvent.OnSave())
        idle()

        issues(vm).map { it.error } shouldBe listOf(FormError.AmountRequired, FormError.ScheduleRequired)
        ShadowToast.shownToastCount() shouldBe 0

        // The editor loads its rule on a background thread; typing before that is refused.
        val end = System.nanoTime() + 20_000_000_000L
        while (runCatching { vm.onEvent(EditPlannedScreenEvent.OnAmountChanged(40.0)) }.isFailure) {
            check(System.nanoTime() < end) { "The planned payment editor never finished loading" }
            idle()
            Thread.sleep(10)
        }
        issues(vm).map { it.error } shouldBe listOf(FormError.ScheduleRequired) // the schedule still needs fixing
    }
}
