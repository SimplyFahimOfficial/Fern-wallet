package com.fernwallet.uitests

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.ui.R
import com.fernwallet.wallet.android.notification.NotificationService
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardNotifications
import com.fernwallet.wallet.domain.deprecated.logic.notification.cardReminderNotification
import com.fernwallet.widget.balance.widgetHidesAmounts
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

/** SEC-04 card reminders, SEC-09 widget, and preferences that must apply at once (SEC-01, SEC-03). */
@RunWith(AndroidJUnit4::class)
class PrivacyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = SharedPrefs(context)
    private val details = "Visa: 120.00 USD due on 5 Jan"

    private fun reminder(appLocked: Boolean) =
        cardReminderNotification(context, NotificationService(context), details, appLocked, contentIntent = null)

    private val Notification.text get() = extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()

    @Test
    fun cardReminder_isPrivateOnTheLockScreenAndShowsNoAmountThere() {
        val notification = reminder(appLocked = false)

        notification.visibility shouldBe Notification.VISIBILITY_PRIVATE
        notification.text shouldBe details
        notification.publicVersion.text shouldBe context.getString(R.string.cc_reminder_redacted)
    }

    @Test
    fun cardReminder_isRedactedEverywhereWhileTheAppLockIsOn() {
        val notification = reminder(appLocked = true)

        notification.text shouldBe context.getString(R.string.cc_reminder_redacted)
        notification.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString() shouldBe
            context.getString(R.string.cc_reminder_redacted)
    }

    @Test
    fun turningTheLockOn_redactsCardRemindersAlreadyShown() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val cardId = UUID.randomUUID()
        prefs.removeAll()
        val cards = CreditCardNotifications(context, prefs)
        cards.canPost() // creates the channel
        cards.post(cardId, LocalDate.of(2027, 1, 5), ::reminder)
        manager.activeNotifications.single().notification.text shouldBe details

        cards.redactPosted()

        val shown = manager.activeNotifications.single()
        shown.notification.text shouldBe context.getString(R.string.cc_reminder_redacted)
        shown.notification.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString() shouldBe
            context.getString(R.string.cc_reminder_redacted)
        shown.tag shouldBe "cc_$cardId" // replaced in place, not added
    }

    @Test
    fun aReminderNotListedYet_isRedactedToo_andACancelledOneStaysGone() {
        val manager = context.getSystemService(NotificationManager::class.java)
        prefs.removeAll()
        val cards = CreditCardNotifications(context, prefs)
        cards.canPost()
        val listed = UUID.randomUUID()
        val pending = UUID.randomUUID()
        val due = LocalDate.of(2027, 1, 5)
        cards.post(listed, due, ::reminder)
        cards.post(pending, due, ::reminder)
        cards.cancelForCard(listed) // the user's or the worker's cancel must win over a later redaction
        // Android may not list a just-submitted reminder yet; simulate that by removing it from the list.
        manager.cancel("cc_$pending", due.toEpochDay().toInt())

        cards.redactPosted()

        manager.activeNotifications.single().let {
            it.tag shouldBe "cc_$pending"
            it.notification.text shouldBe context.getString(R.string.cc_reminder_redacted)
        }
    }

    @Test
    fun aReminderPostedWhileTheLockIsOn_isBuiltRedacted() {
        val manager = context.getSystemService(NotificationManager::class.java)
        prefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, true) // turned on while the worker ran
        val cards = CreditCardNotifications(context, prefs)
        cards.canPost()

        cards.post(UUID.randomUUID(), LocalDate.of(2027, 1, 5), ::reminder)

        manager.activeNotifications.single().notification.text shouldBe
            context.getString(R.string.cc_reminder_redacted)
        prefs.removeAll()
    }

    @Test
    fun widget_hidesAmountsForTheLockOrHideBalance() {
        prefs.removeAll()
        widgetHidesAmounts(prefs) shouldBe false
        prefs.putBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, true)
        widgetHidesAmounts(prefs) shouldBe true
        prefs.putBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false)
        prefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, true)
        widgetHidesAmounts(prefs) shouldBe true
    }

    @Test
    fun hideInRecents_followsTheLockUntilChosen() {
        prefs.removeAll()
        prefs.hideInRecents() shouldBe false
        prefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, true)
        prefs.hideInRecents() shouldBe true
        prefs.putBoolean(SharedPrefs.HIDE_IN_RECENTS, false)
        prefs.hideInRecents() shouldBe false
    }

    @Test
    fun preferenceChanges_areObserved(): Unit = runBlocking {
        prefs.removeAll() // a write of an unchanged value emits nothing
        val changes = async { withTimeout(5_000) { prefs.changes().take(2).toList() } }
        repeat(10) { yield() } // lets the listener register
        prefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, true)
        prefs.putBoolean(SharedPrefs.BLOCK_SCREENSHOTS, true)

        changes.await() shouldBe listOf(SharedPrefs.APP_LOCK_ENABLED, SharedPrefs.BLOCK_SCREENSHOTS)
    }
}
