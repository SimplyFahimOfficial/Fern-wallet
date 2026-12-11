@file:Suppress("InvalidPackageDeclaration") // matches the sibling reminder workers

package com.ivy.wallet.domain.deprecated.logic.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.time.TimeProvider
import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.planned.TopUpPlannedPaymentsUseCase
import com.ivy.domain.AppStarter
import com.ivy.domain.planned.DuePayment
import com.ivy.domain.planned.PaymentReminder
import com.ivy.domain.planned.PlannedPaymentReminderPlanner
import com.ivy.legacy.LogoutLogic
import com.ivy.legacy.utils.format
import com.ivy.ui.R
import com.ivy.wallet.android.notification.IvyNotificationChannel
import com.ivy.wallet.android.notification.NotificationService
import com.ivy.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local reminders for planned payments (NEW-02): one notification per unpaid planned transaction, on
 * its due day and, if the user chose, some days before. Nothing leaves the device.
 *
 * [sync] is the whole job and recomputes everything from the data, so it is safe to run as often as
 * writes happen: it removes the notification of a payment that was paid, skipped, edited out of the
 * window or deleted, and posts each wanted one once (the planner's dedup key is stored, and pruned to
 * the payments still in the window). It runs from the daily worker and, shortly after any change to
 * transactions or rules, from the app. The buttons open the app (see [PlannedPaymentActions]), so
 * the app lock decides whether they act.
 */
@Singleton
class PlannedPaymentReminders @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transactionDao: TransactionDao,
    private val accountDao: AccountDao,
    private val settingsDao: SettingsDao,
    private val notifications: CreditCardNotifications,
    private val notificationService: NotificationService,
    private val sharedPrefs: SharedPrefs,
    private val appStarter: AppStarter,
    private val timeProvider: TimeProvider,
) {
    private val running = Mutex()

    suspend fun sync(): Unit = running.withLock {
        val days = sharedPrefs.getInt(SharedPrefs.PLANNED_REMINDER_DAYS, DEFAULT_DAYS)
        val on = days >= 0 && sharedPrefs.getBoolean(SharedPrefs.SHOW_NOTIFICATIONS, true)
        val zone = timeProvider.getZoneId()
        val today = timeProvider.localDateNow()
        val rows = if (on) {
            transactionDao.findAllDueToBetween(
                today.atStartOfDay(zone).toInstant(),
                today.plusDays(days + 1L).atStartOfDay(zone).toInstant()
            ).filter { it.dateTime == null }.associateBy { it.id }
        } else {
            emptyMap()
        }
        val due = rows.values.mapNotNull { row ->
            row.dueDate?.let { DuePayment(row.id, it.atZone(zone).toLocalDate()) }
        }
        val reminders = PlannedPaymentReminderPlanner.remindersFor(due, today, days)

        notifications.cancelPlannedExcept(reminders.map { it.id }.toSet())
        // Marked sent only once posted, so a blocked notification is retried later within its window.
        val sent = sentKeys().intersect(reminders.map { it.dedupKey }.toSet()).toMutableSet()
        if (reminders.isNotEmpty() && notifications.canPost(IvyNotificationChannel.PLANNED_PAYMENT_DUE)) {
            reminders.filter { it.dedupKey !in sent }.forEach { reminder ->
                if (post(rows.getValue(reminder.id), reminder)) sent += reminder.dedupKey
            }
        }
        sharedPrefs.putString(SharedPrefs.PLANNED_REMINDERS_SENT, sent.joinToString("\n").ifEmpty { null })
    }

    private fun sentKeys(): Set<String> =
        sharedPrefs.getString(
            SharedPrefs.PLANNED_REMINDERS_SENT,
            null
        )?.lines()?.filter { it.isNotBlank() }.orEmpty().toSet()

    private suspend fun post(row: TransactionEntity, reminder: PaymentReminder): Boolean {
        val currency = accountDao.findById(row.accountId)?.currency ?: settingsDao.findFirst().currency
        val name = row.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.pp_reminder_untitled)
        val amount = "${row.amount.format(currency)} $currency"
        val text = when (reminder.kind) {
            PaymentReminder.Kind.DUE_TODAY -> context.getString(R.string.pp_reminder_due_today, name, amount)
            PaymentReminder.Kind.BEFORE_DUE -> context.getString(
                R.string.pp_reminder_due_on,
                name,
                amount,
                reminder.dueDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
            )
        }
        return notifications.postPlanned(row.id) { appLocked -> build(row.id, text, appLocked) }
    }

    private fun build(id: UUID, text: String, appLocked: Boolean): Notification = reminderNotification(
        context, notificationService, IvyNotificationChannel.PLANNED_PAYMENT_DUE,
        R.string.pp_reminder_title, R.string.pp_reminder_redacted, text, appLocked,
        contentIntent = activity(id, ACTION_OPEN),
        actions = listOf(
            NotificationCompat.Action.Builder(
                0,
                context.getString(R.string.pp_reminder_mark_paid),
                activity(id, ACTION_PAY)
            )
                .build(),
            NotificationCompat.Action.Builder(0, context.getString(R.string.skip), activity(id, ACTION_SKIP)).build(),
        ),
    )

    /** Opens the app (so the app lock applies); the buttons carry the id of the payment they act on. */
    private fun activity(id: UUID, action: String): PendingIntent = PendingIntent.getActivity(
        context,
        notifications.requestCode(id, action),
        appStarter.getRootIntent().apply {
            if (action != ACTION_OPEN) putExtra(EXTRA_ACTION, action).putExtra(EXTRA_ID, id.toString())
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    companion object {
        const val EXTRA_ACTION = "planned_payment_action"
        const val EXTRA_ID = "planned_payment_id"
        const val ACTION_OPEN = "open"
        const val ACTION_PAY = "pay"
        const val ACTION_SKIP = "skip"

        /** On the due day only, until the user chooses otherwise. */
        const val DEFAULT_DAYS = 0

        /** A planned-payment button in an intent, or null. Strings only: a crafted intent can't make us unparcel. */
        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun requestIn(intent: Intent?): Pair<String, UUID>? = try {
            val action = intent?.getStringExtra(EXTRA_ACTION)?.takeIf { it == ACTION_PAY || it == ACTION_SKIP }
            val id = intent?.getStringExtra(EXTRA_ID)?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            if (action != null && id != null) action to id else null
        } catch (e: RuntimeException) {
            null
        }
    }
}

/**
 * Planned-payment work started from outside a screen: the start-up and restore top-up, and the
 * notification buttons once the user got past the app lock. Never alongside "Delete all data".
 */
class PlannedPaymentActions @Inject constructor(
    @ApplicationContext private val context: Context,
    private val plannedPaymentsLogic: PlannedPaymentsLogic,
    private val dataObserver: DataObserver,
    private val topUp: TopUpPlannedPaymentsUseCase,
    private val reminders: PlannedPaymentReminders,
) {
    /** Tops up the recurring rules and re-plans the reminders (app start, backup restore). Never throws. */
    @Suppress("TooGenericExceptionCaught")
    suspend fun refresh() {
        try {
            LogoutLogic.unlessWiping(context) {
                topUp.topUpAll()
                reminders.sync()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Refreshing planned payments failed")
        }
    }

    /** Pays the planned payment [id], or skips it (with Undo). */
    suspend fun run(action: String, id: UUID) {
        LogoutLogic.unlessWiping(context) {
            plannedPaymentsLogic.settleById(id, pay = action == PlannedPaymentReminders.ACTION_PAY)
        }
        dataObserver.post(DataWriteEvent.TransactionsChanged)
    }
}
