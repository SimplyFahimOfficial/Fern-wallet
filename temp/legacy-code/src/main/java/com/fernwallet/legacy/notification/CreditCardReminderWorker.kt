@file:Suppress("InvalidPackageDeclaration") // matches the sibling reminder workers

package com.fernwallet.wallet.domain.deprecated.logic.notification

import com.fernwallet.legacy.LogoutLogic
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.planned.TopUpPlannedPaymentsUseCase
import com.fernwallet.domain.AppStarter
import com.fernwallet.domain.creditcard.CardReminder
import com.fernwallet.domain.creditcard.CardReminderPlanner
import com.fernwallet.domain.creditcard.CreditCardOverviewUseCase
import com.fernwallet.domain.creditcard.CreditCardWithOverview
import com.fernwallet.domain.creditcard.dedupKey
import com.fernwallet.legacy.utils.format
import com.fernwallet.ui.R
import com.fernwallet.ui.amount.AmountFormat
import com.fernwallet.wallet.android.notification.FernNotificationChannel
import com.fernwallet.wallet.android.notification.NotificationService
import com.fernwallet.wallet.domain.data.FernCurrency
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import timber.log.Timber

/**
 * Twice-a-day local check, no network or server involved: tops up recurring planned payments (FIN-04),
 * posts credit-card payment reminders and planned-payment reminders (NEW-02). One worker, so one schedule.
 */
@HiltWorker
class CreditCardReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val overviewUseCase: CreditCardOverviewUseCase,
    private val notificationService: NotificationService,
    private val cardNotifications: CreditCardNotifications,
    private val sharedPrefs: SharedPrefs,
    private val appStarter: AppStarter,
    private val timeProvider: TimeProvider,
    private val topUpPlannedPayments: TopUpPlannedPaymentsUseCase,
    private val plannedReminders: PlannedPaymentReminders,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // Never alongside "Delete all data", and not while one is unfinished: no reminder of erased data.
        LogoutLogic.unlessWiping(applicationContext) { remind() } ?: Result.success()
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun remind(): Result {
        // Rows first: the reminders below are planned from them. A failure retries later, after the rest ran.
        val topUpFailed = try {
            topUpPlannedPayments.topUpAll()
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Topping up planned payments failed")
            true
        }
        val notificationsOn = sharedPrefs.getBoolean(SharedPrefs.SHOW_NOTIFICATIONS, true)
        val today = timeProvider.localDateNow()
        val items = overviewUseCase.loadAll()
        // Deleted cards have no row left to clean up from, so sweep their notifications here too.
        cardNotifications.cancelOrphans(items.map { it.account.id.value }.toSet())
        items.forEach { item -> process(item, today, notificationsOn) }
        plannedReminders.sync()
        return if (topUpFailed) Result.retry() else Result.success()
    }

    private fun process(item: CreditCardWithOverview, today: LocalDate, notificationsOn: Boolean) {
        val cardId = item.account.id.value
        cardNotifications.cancelForCardExcept(cardId, CardReminderPlanner.dueDatesToKeep(item.card, item.overview))
        val reminders = CardReminderPlanner.remindersFor(item.card, item.overview, today)
        // Nothing is marked as sent while notifications are blocked, so the reminder is
        // retried on a later run once they are allowed again (within the reminder window).
        if (!notificationsOn || reminders.isEmpty() || !cardNotifications.canPost()) return
        reminders.forEach { reminder ->
            val key = reminder.dedupKey(cardId.toString())
            if (sharedPrefs.getBoolean(key, false)) return@forEach
            val posted = show(
                cardId = cardId,
                cardName = item.account.name.value,
                currency = item.account.asset.code,
                reminder = reminder,
            )
            if (posted) sharedPrefs.putBoolean(key, true)
        }
    }

    private fun show(cardId: UUID, cardName: String, currency: String, reminder: CardReminder): Boolean {
        // The exact BigDecimal, not a Double that was made from it.
        val isCrypto = FernCurrency.fromCode(currency)?.isCrypto == true
        val amount = "${AmountFormat.format(reminder.remainingDue, isCrypto)} $currency"
        val date = reminder.dueDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        val text = when (reminder.kind) {
            CardReminder.Kind.DUE_TODAY ->
                applicationContext.getString(R.string.cc_reminder_due_today, cardName, amount)
            CardReminder.Kind.BEFORE_DUE ->
                applicationContext.getString(R.string.cc_reminder_due_on, cardName, amount, date)
        }
        val contentIntent = PendingIntent.getActivity(
            applicationContext,
            cardNotifications.requestCode(cardId, reminder.dueDate),
            appStarter.getRootIntent(),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return cardNotifications.post(cardId, reminder.dueDate) { appLocked ->
            cardReminderNotification(applicationContext, notificationService, text, appLocked, contentIntent)
        }
    }
}

/**
 * SEC-04: the lock screen shows only "A card payment is due" (no card name, amount or date). While
 * the app lock is on, that redacted text is used everywhere, so the shade doesn't reveal what the
 * lock hides.
 */
fun cardReminderNotification(
    context: Context,
    notificationService: NotificationService,
    text: String,
    appLocked: Boolean,
    contentIntent: PendingIntent?,
): Notification = reminderNotification(
    context,
    notificationService,
    FernNotificationChannel.CREDIT_CARD_DUE,
    R.string.cc_reminder_title,
    R.string.cc_reminder_redacted,
    text,
    appLocked,
    contentIntent,
)

/** The privacy rules of [cardReminderNotification], shared with planned-payment reminders. */
@Suppress("LongParameterList")
fun reminderNotification(
    context: Context,
    notificationService: NotificationService,
    channel: FernNotificationChannel,
    @StringRes title: Int,
    @StringRes redactedText: Int,
    text: String,
    appLocked: Boolean,
    contentIntent: PendingIntent?,
    actions: List<NotificationCompat.Action> = emptyList(),
): Notification {
    fun builder(body: String) = notificationService
        .defaultFernNotification(
            channel = channel,
            priority = NotificationCompat.PRIORITY_HIGH,
        )
        .setContentTitle(context.getString(title))
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setContentIntent(contentIntent)
    val redacted = context.getString(redactedText)
    return builder(if (appLocked) redacted else text)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(builder(redacted).build())
        .apply { actions.forEach(::addAction) }
        .build()
}

class CreditCardReminderScheduler @Inject constructor(
    @ApplicationContext private val appContext: Context,
) {
    /** Runs roughly once a day; KEEP so app restarts don't reset the schedule. */
    fun schedule() {
        val request = PeriodicWorkRequestBuilder<CreditCardReminderWorker>(REPEAT_HOURS, TimeUnit.HOURS)
            .setInitialDelay(INITIAL_DELAY_MINUTES, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /**
     * Runs the check once now, so a payment, edit or closure updates or removes the card's
     * notifications right away instead of on the next periodic run.
     */
    fun refreshNow() {
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            REFRESH_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CreditCardReminderWorker>().build()
        )
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "credit_card_reminder_work_v1"
        private const val REFRESH_WORK_NAME = "credit_card_reminder_refresh"
        private const val REPEAT_HOURS = 12L
        private const val INITIAL_DELAY_MINUTES = 15L
    }
}
