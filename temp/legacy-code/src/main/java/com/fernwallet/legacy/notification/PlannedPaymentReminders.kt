@file:Suppress("InvalidPackageDeclaration") // matches the sibling reminder workers

package com.fernwallet.wallet.domain.deprecated.logic.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.planned.TopUpPlannedPaymentsUseCase
import com.fernwallet.domain.AppStarter
import com.fernwallet.domain.planned.DuePayment
import com.fernwallet.domain.planned.PaymentReminder
import com.fernwallet.domain.planned.PlannedPaymentReminderPlanner
import com.fernwallet.legacy.LogoutLogic
import com.fernwallet.legacy.utils.format
import com.fernwallet.ui.R
import com.fernwallet.wallet.android.notification.FernNotificationChannel
import com.fernwallet.wallet.android.notification.NotificationService
import com.fernwallet.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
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
    private val dispatchers: DispatchersProvider,
) {
    private val running = Mutex()

    /** [sync] that never throws (cancellation aside) and never runs alongside "Delete all data". */
    @Suppress("TooGenericExceptionCaught")
    suspend fun syncSafely() {
        try {
            LogoutLogic.unlessWiping(context) { sync() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Syncing planned payment reminders failed")
        }
    }

    // Off the main thread: it queries the database and calls the notification service several times.
    suspend fun sync(): Unit = withContext(dispatchers.io) { syncLocked() }

    private suspend fun syncLocked(): Unit = running.withLock {
        val days = daysSetting(sharedPrefs)
        val on = days >= 0 && sharedPrefs.getBoolean(SharedPrefs.SHOW_NOTIFICATIONS, true)
        val stored = sentKeys()
        // Off, and nothing was ever posted that could still be on screen: every write would only ask the system
        // for its notifications and rewrite an empty list.
        if (!on && stored.isEmpty()) return@withLock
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
        val sent = stored.intersect(reminders.map { it.dedupKey }.toSet()).toMutableSet()
        val canPost = reminders.isNotEmpty() && notifications.canPost(FernNotificationChannel.PLANNED_PAYMENT_DUE)
        reminders.forEach { reminder ->
            val row = rows.getValue(reminder.id)
            when {
                // Shown before: updated if its details changed. Dismissed since: left dismissed.
                reminder.dedupKey in sent ->
                    if (notifications.isPlannedShown(reminder.id)) post(row, reminder, refresh = true)
                canPost -> if (post(row, reminder, refresh = false)) sent += reminder.dedupKey
            }
        }
        if (sent != stored) {
            sharedPrefs.putString(SharedPrefs.PLANNED_REMINDERS_SENT, sent.joinToString("\n").ifEmpty { null })
        }
    }

    private fun sentKeys(): Set<String> =
        sharedPrefs.getString(
            SharedPrefs.PLANNED_REMINDERS_SENT,
            null
        )?.lines()?.filter { it.isNotBlank() }.orEmpty().toSet()

    private suspend fun post(row: TransactionEntity, reminder: PaymentReminder, refresh: Boolean): Boolean {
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
        val build = { appLocked: Boolean -> build(row.id, text, appLocked) }
        return if (refresh) notifications.refreshPlanned(row.id, build) else notifications.postPlanned(row.id, build)
    }

    private fun build(id: UUID, text: String, appLocked: Boolean): Notification = reminderNotification(
        context, notificationService, FernNotificationChannel.PLANNED_PAYMENT_DUE,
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
        buttonIntent(appStarter.getRootIntent(), id, action),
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

        /** The reminder setting, as one of the values Settings offers. */
        fun daysSetting(prefs: SharedPrefs): Int = prefs.getInt(SharedPrefs.PLANNED_REMINDER_DAYS, DEFAULT_DAYS)
            .takeIf { it in SharedPrefs.PLANNED_REMINDER_DAY_OPTIONS } ?: DEFAULT_DAYS

        /**
         * [base] made specific to one payment and button: the full id and the action are in the intent's data,
         * so PendingIntents are told apart whatever their request codes (which are hashes and may collide,
         * and FLAG_UPDATE_CURRENT would then give one payment's button the other's id).
         */
        fun buttonIntent(base: Intent, id: UUID, action: String): Intent = base.apply {
            data = Uri.Builder().scheme("fern").authority("planned-payment").appendPath(id.toString())
                .appendPath(action).build()
            if (action != ACTION_OPEN) putExtra(EXTRA_ACTION, action).putExtra(EXTRA_ID, id.toString())
        }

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
