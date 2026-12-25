package com.fernwallet.wallet

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.domain.AppStarter
import com.fernwallet.ui.R
import com.fernwallet.wallet.android.notification.NotificationService
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentReminders
import com.fernwallet.data.DataObserver
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentActions
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.util.UUID

/** NEW-02: one reminder per due payment, ended by pay, skip, edit, delete or settings; private and authenticated. */
@RunWith(AndroidJUnit4::class)
class PlannedRemindersTest {
    private lateinit var context: Context
    private lateinit var db: FernRoomDatabase
    private lateinit var fx: PlannedPaymentsFixture
    private lateinit var reminders: PlannedPaymentReminders
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val shown get() = manager.activeNotifications.filter { it.tag?.startsWith("pp_") == true }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        fx = PlannedPaymentsFixture(context, db)
        fx.prefs.removeAll()
        val starter = mockk<AppStarter> {
            every { getRootIntent() } answers { Intent(context, android.app.Activity::class.java) }
        }
        reminders = PlannedPaymentReminders(
            context, db.transactionDao, db.accountDao, db.settingsDao, fx.notifications,
            NotificationService(context), fx.prefs, starter, fx.clock, TestDispatchersProvider,
        )
        runBlocking { fx.givenWallet() }
    }

    @After
    fun tearDown() {
        fx.notifications.cancelPlannedExcept(emptySet()) // also forgets readable reminders not listed yet
        manager.cancelAll()
        fx.prefs.removeAll() // the app lock and reminder settings must not leak into other tests
        db.close()
    }

    private val Notification.text get() = extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()

    /** A monthly rent due today (10 March 2027) and next on 10 April. */
    private suspend fun givenRentDueToday() = fx.givenRule(fx.rule("2027-03-10T09:00:00Z")).first()

    @Test
    fun aPaymentDueTodayIsRemindedExactlyOnce_evenAfterManyRunsAndADismissal(): Unit = runBlocking {
        val rent = givenRentDueToday()

        reminders.sync()
        reminders.sync()

        shown.size shouldBe 1
        shown.single().tag shouldBe "pp_${rent.id}"
        shown.single().notification.text shouldBe "Rent: 10.00 USD is due today."

        manager.cancel(shown.single().tag, shown.single().id) // the user swipes it away
        reminders.sync()
        shown shouldBe emptyList() // not shown again
    }

    @Test
    fun advanceRemindersStartOnTheChosenDayAndTheDueDayIsAnotherOne(): Unit = runBlocking {
        fx.prefs.putInt(SharedPrefs.PLANNED_REMINDER_DAYS, 3)
        val rent = fx.givenRule(fx.rule("2027-03-12T09:00:00Z")).first() // due in two days

        reminders.sync()
        shown.single().notification.text shouldBe "Rent: 10.00 USD is due on Mar 12, 2027."
        reminders.sync()
        shown.size shouldBe 1

        fx.clock.now = fx.clock.now.plusSeconds(2 * 86_400) // the due day: replaces it, once
        reminders.sync()
        reminders.sync()
        shown.single().tag shouldBe "pp_${rent.id}"
        shown.single().notification.text shouldBe "Rent: 10.00 USD is due today."
    }

    @Test
    fun payingOrSkippingRemovesTheReminder(): Unit = runBlocking {
        val rent = givenRentDueToday()
        reminders.sync()
        fx.logic.settleById(rent.id, pay = true)
        shown shouldBe emptyList() // at once, before any later sync

        val rule = fx.rule("2027-03-10T09:00:00Z", title = "Gym").also { fx.givenRule(it) }
        reminders.sync()
        shown.size shouldBe 1
        fx.logic.settleById(fx.rows(rule).first().id, pay = false)
        shown shouldBe emptyList()
        reminders.sync()
        shown shouldBe emptyList() // and it doesn't come back
    }

    @Test
    fun editingOrDeletingMovesOrRemovesTheReminderOnTheNextSync(): Unit = runBlocking {
        val rule = fx.rule("2027-03-10T09:00:00Z")
        val rent = fx.givenRule(rule).first()
        reminders.sync()
        shown.size shouldBe 1

        val moved = rule.copy(startDate = java.time.Instant.parse("2027-03-25T09:00:00Z"))
        db.writePlannedPaymentRuleDao.save(moved)
        fx.topUp.rebuild(moved) // the due day moved out of the window
        reminders.sync()
        shown shouldBe emptyList()
        db.transactionDao.findById(rent.id) shouldBe null

        fx.topUp.rebuild(rule)
        reminders.sync()
        shown.size shouldBe 1 // the rebuilt row has a new id: a new reminder, once
        db.writeTransactionDao.deleteById(shown.single().tag!!.removePrefix("pp_").let(UUID::fromString))
        reminders.sync()
        shown shouldBe emptyList()
    }

    @Test
    fun turnedOffOrNotificationsOff_nothingIsShownAndNothingIsMarkedSent(): Unit = runBlocking {
        givenRentDueToday()
        fx.prefs.putInt(SharedPrefs.PLANNED_REMINDER_DAYS, -1)
        reminders.sync()
        shown shouldBe emptyList()

        fx.prefs.putInt(SharedPrefs.PLANNED_REMINDER_DAYS, 0)
        fx.prefs.putBoolean(SharedPrefs.SHOW_NOTIFICATIONS, false)
        reminders.sync()
        shown shouldBe emptyList()

        fx.prefs.putBoolean(SharedPrefs.SHOW_NOTIFICATIONS, true)
        shadowOf(manager).setNotificationsEnabled(false) // the permission is refused
        reminders.sync()
        shown shouldBe emptyList()

        shadowOf(manager).setNotificationsEnabled(true) // allowed later: still reminded, within the window
        reminders.sync()
        shown.size shouldBe 1
    }

    @Test
    fun turningRemindersOffRemovesWhatWasShown_andLaterWritesDoNothing(): Unit = runBlocking {
        givenRentDueToday()
        reminders.sync()
        shown.size shouldBe 1
        fx.prefs.getString(SharedPrefs.PLANNED_REMINDERS_SENT, null) shouldNotBe null

        fx.prefs.putInt(SharedPrefs.PLANNED_REMINDER_DAYS, -1)
        reminders.sync() // the one run that has something to take back
        shown shouldBe emptyList()
        fx.prefs.getString(SharedPrefs.PLANNED_REMINDERS_SENT, null) shouldBe null

        // Off with nothing left to take back: a write asks the system for nothing (it would be a no-op anyway).
        reminders.sync()
        shown shouldBe emptyList()
    }

    @Test
    fun theAppLockHidesTheDetailsEverywhere_andThePendingIntentsAreImmutable(): Unit = runBlocking {
        val rent = givenRentDueToday()
        reminders.sync()
        val open = shown.single().notification

        open.visibility shouldBe Notification.VISIBILITY_PRIVATE
        open.publicVersion.text shouldBe context.getString(R.string.pp_reminder_redacted)
        open.text shouldBe "Rent: 10.00 USD is due today."

        fx.prefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, true)
        fx.notifications.redactPosted() // the lock was turned on while it was shown
        shown.single().notification.text shouldBe context.getString(R.string.pp_reminder_redacted)

        manager.cancelAll()
        fx.prefs.putString(SharedPrefs.PLANNED_REMINDERS_SENT, null)
        reminders.sync() // posted while locked: built redacted
        val locked = shown.single().notification
        locked.text shouldBe context.getString(R.string.pp_reminder_redacted)

        val intents = listOf(locked.contentIntent) + locked.actions.map { it.actionIntent }
        intents.size shouldBe 3
        intents.forEach { (shadowOf(it).flags and PendingIntent.FLAG_IMMUTABLE) shouldBe PendingIntent.FLAG_IMMUTABLE }
        // Activities of the app, so its lock decides; never a receiver or a service.
        intents.forEach { shadowOf(it).isActivityIntent shouldBe true }
        val (pay, skip) = locked.actions.map { shadowOf(it.actionIntent).savedIntent }
        PlannedPaymentReminders.requestIn(pay) shouldBe ("pay" to rent.id)
        PlannedPaymentReminders.requestIn(skip) shouldBe ("skip" to rent.id)
        PlannedPaymentReminders.requestIn(shadowOf(locked.contentIntent).savedIntent) shouldBe null
        locked.actions.map { it.title.toString() } shouldBe
            listOf(context.getString(R.string.pp_reminder_mark_paid), context.getString(R.string.skip))
    }

    @Test
    fun aCraftedIntentIsNotARequest() {
        val id = UUID.randomUUID().toString()
        fun intent(action: String?, id: String?) = Intent().apply {
            action?.let { putExtra(PlannedPaymentReminders.EXTRA_ACTION, it) }
            id?.let { putExtra(PlannedPaymentReminders.EXTRA_ID, it) }
        }

        PlannedPaymentReminders.requestIn(intent("delete", id)) shouldBe null
        PlannedPaymentReminders.requestIn(intent("pay", "not-a-uuid")) shouldBe null
        PlannedPaymentReminders.requestIn(intent("pay", null)) shouldBe null
        PlannedPaymentReminders.requestIn(intent(null, id)) shouldBe null
        PlannedPaymentReminders.requestIn(Intent().putExtra(PlannedPaymentReminders.EXTRA_ACTION, 5)) shouldBe null
        PlannedPaymentReminders.requestIn(null) shouldBe null
    }

    @Test
    fun theSentMarksArePrunedToThePaymentsStillInTheWindow(): Unit = runBlocking {
        givenRentDueToday()
        reminders.sync()
        (fx.prefs.getString(SharedPrefs.PLANNED_REMINDERS_SENT, null)?.lines()?.size ?: 0) shouldBe 1

        fx.clock.now = fx.clock.now.plusSeconds(3 * 86_400) // nothing due any more
        reminders.sync()

        fx.prefs.getString(SharedPrefs.PLANNED_REMINDERS_SENT, null) shouldBe null
    }

    @Test
    fun aShownReminderFollowsChangedDetailsQuietly_andADismissedOneStaysDismissed(): Unit = runBlocking {
        val rule = fx.rule("2027-03-10T09:00:00Z")
        val rent = fx.givenRule(rule).first()
        reminders.sync()
        shown.single().notification.text shouldBe "Rent: 10.00 USD is due today."

        // An edit of the rule keeps the row (same id), so the notification is updated in place.
        val raised = rule.copy(amount = 12.5, title = "Flat")
        db.writePlannedPaymentRuleDao.save(raised)
        fx.topUp.rebuild(raised)
        reminders.sync()
        shown.single().tag shouldBe "pp_${rent.id}"
        shown.single().notification.text shouldBe "Flat: 12.50 USD is due today."
        (shown.single().notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) shouldBe
            Notification.FLAG_ONLY_ALERT_ONCE

        // The same details again change nothing; dismissed, a later edit doesn't bring it back.
        manager.cancel(shown.single().tag, shown.single().id)
        val raisedAgain = raised.copy(amount = 20.0)
        db.writePlannedPaymentRuleDao.save(raisedAgain)
        fx.topUp.rebuild(raisedAgain)
        reminders.sync()
        shown shouldBe emptyList()
        db.transactionDao.findById(rent.id)!!.amount shouldBe 20.0
    }

    @Test
    fun buttonIntentsOfDifferentPaymentsAndActionsAreNeverTheSamePendingIntent() {
        val a = UUID.fromString("00000000-0000-0000-0000-00000000000a")
        val b = UUID.fromString("00000000-0000-0000-0000-00000000000b")
        fun intent(id: UUID, action: String) =
            PlannedPaymentReminders.buttonIntent(Intent(context, android.app.Activity::class.java), id, action)

        intent(a, "pay").filterEquals(intent(a, "pay")) shouldBe true
        intent(a, "pay").filterEquals(intent(b, "pay")) shouldBe false
        intent(a, "pay").filterEquals(intent(a, "skip")) shouldBe false
        intent(a, "open").filterEquals(intent(a, "pay")) shouldBe false
        intent(a, "pay").data.toString() shouldBe "fern://planned-payment/$a/pay" // the full id, not a hash

        // Even with the same request code (a hash collision), Android keeps them apart.
        fun pending(id: UUID, action: String) =
            PendingIntent.getActivity(context, 42, intent(id, action), PendingIntent.FLAG_IMMUTABLE)
        (pending(a, "pay") == pending(b, "pay")) shouldBe false
        (pending(a, "pay") == pending(a, "pay")) shouldBe true
    }

    @Test
    fun theReminderSettingIsOneOfTheValuesSettingsOffers() {
        fun days(stored: Int?) = PlannedPaymentReminders.daysSetting(
            fx.prefs.also { p -> stored?.let { p.putInt(SharedPrefs.PLANNED_REMINDER_DAYS, it) } }
        )

        days(null) shouldBe 0
        SharedPrefs.PLANNED_REMINDER_DAY_OPTIONS.forEach { days(it) shouldBe it }
        days(5) shouldBe 0 // a stored value Settings can't show or step through
        days(30) shouldBe 0
    }

    @Test
    fun syncRunsOffTheMainThread_andAFailureIsIsolatedButCancellationIsNot(): Unit = runBlocking {
        val seen = mutableListOf<String>()
        val io = kotlinx.coroutines.newSingleThreadContext("reminder-io")
        val dao = mockk<com.fernwallet.data.db.dao.read.TransactionDao>()
        coEvery {
            dao.findAllDueToBetween(any(), any())
        } answers {
            seen += Thread.currentThread().name.substringBefore(" @")
            emptyList()
        }
        fun reminders(dao: com.fernwallet.data.db.dao.read.TransactionDao) = PlannedPaymentReminders(
            context, dao, db.accountDao, db.settingsDao, fx.notifications, NotificationService(context), fx.prefs,
            mockk(), fx.clock,
            object : com.fernwallet.base.threading.DispatchersProvider {
                override val main = io
                override val io = io
                override val default = io
            },
        )

        reminders(dao).sync()
        seen shouldBe listOf("reminder-io")

        val failing = mockk<com.fernwallet.data.db.dao.read.TransactionDao>()
        coEvery { failing.findAllDueToBetween(any(), any()) } throws IllegalStateException("disk")
        reminders(failing).syncSafely() // logged, not thrown

        val cancelled = mockk<com.fernwallet.data.db.dao.read.TransactionDao>()
        coEvery { cancelled.findAllDueToBetween(any(), any()) } throws kotlinx.coroutines.CancellationException("x")
        runCatching { reminders(cancelled).syncSafely() }.exceptionOrNull()
            .shouldBeInstanceOf<kotlinx.coroutines.CancellationException>()
        io.close()
    }

    @Test
    fun nothingActsOrPostsWhileAWipeIsRunningOrUnfinished(): Unit = runBlocking {
        val rent = givenRentDueToday()
        val marker = BackupDataUseCase.wipeMarker(context)
        marker.writeText("")

        reminders.syncSafely()
        shown shouldBe emptyList()
        val actions = PlannedPaymentActions(context, fx.logic, DataObserver(), fx.topUp, reminders)
        actions.run("pay", rent.id)
        db.transactionDao.findById(rent.id) shouldBe rent // not paid

        marker.delete()
        actions.run("pay", rent.id)
        db.transactionDao.findById(rent.id)!!.dateTime shouldBe fx.clock.now
    }
}
