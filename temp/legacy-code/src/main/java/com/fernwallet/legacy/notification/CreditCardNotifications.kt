@file:Suppress("InvalidPackageDeclaration") // matches the sibling reminder workers

package com.fernwallet.wallet.domain.deprecated.logic.notification

import android.os.SystemClock
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.ui.R
import androidx.core.app.NotificationCompat
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.fernwallet.wallet.android.notification.FernNotificationChannel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import timber.log.Timber

/**
 * Posts and removes credit-card bill notifications, and (NEW-02) planned-payment reminders, which
 * share its locking, redaction and cancellation.
 *
 * Each card notification is tagged with its card (`cc_<cardId>`) and identified by the statement's
 * due date, so all of a card's notifications can be found and removed again, even after the
 * card itself has been deleted. A planned-payment reminder is tagged `pp_<transactionId>`.
 */
class CreditCardNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sharedPrefs: SharedPrefs,
) {
    private val manager: NotificationManager?
        get() = context.getSystemService(NotificationManager::class.java)

    /**
     * True only when a posted reminder would actually be shown: app notifications are allowed
     * (including the Android 13+ runtime permission) and the card channel isn't turned off.
     */
    fun canPost(channel: FernNotificationChannel = FernNotificationChannel.CREDIT_CARD_DUE): Boolean {
        val m = manager
        if (m == null || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val channel = channel.create(context)
        // Creating an existing channel is a no-op and keeps the user's settings.
        m.createNotificationChannel(channel)
        val current = m.getNotificationChannel(channel.id)
        val groupBlocked = current?.group?.let { m.getNotificationChannelGroup(it)?.isBlocked } == true
        return current != null && current.importance != NotificationManager.IMPORTANCE_NONE && !groupBlocked
    }

    /**
     * Builds the reminder for the app lock's current state and posts it, both while holding the
     * same lock as [redactPosted]: a reminder built just before the lock turned on is redacted right
     * after, never left readable. Returns true only when the system accepted it.
     */
    fun post(
        cardId: UUID,
        dueDate: LocalDate,
        build: (appLocked: Boolean) -> Notification,
    ): Boolean = postTagged(tag(cardId), id(dueDate), build = build)

    /** A planned transaction's reminder; posting it again replaces the earlier one. */
    fun postPlanned(transactionId: UUID, build: (appLocked: Boolean) -> Notification): Boolean =
        postTagged(plannedTag(transactionId), 0, build = build)

    /**
     * Updates a planned reminder that is still in the shade when its text changed (a new amount, title or
     * date), without an alert. One the user dismissed, or whose text is the same, is left alone.
     */
    fun refreshPlanned(transactionId: UUID, build: (appLocked: Boolean) -> Notification): Boolean =
        synchronized(Posting) {
            val tag = plannedTag(transactionId)
            val shown = manager?.activeNotifications?.firstOrNull { it.tag == tag } ?: return false
            val updated = build(sharedPrefs.appLockEnabled())
            if (updated.extras.getCharSequence(Notification.EXTRA_TEXT) ==
                shown.notification.extras.getCharSequence(Notification.EXTRA_TEXT)
            ) {
                return false
            }
            postTagged(tag, 0, quiet = true, build)
        }

    /** True while a planned reminder is in the shade, that is, the user hasn't dismissed it. */
    fun isPlannedShown(transactionId: UUID): Boolean = synchronized(Posting) {
        manager?.activeNotifications?.any { it.tag == plannedTag(transactionId) } == true
    }

    private fun postTagged(
        tag: String,
        id: Int,
        quiet: Boolean = false,
        build: (appLocked: Boolean) -> Notification,
    ): Boolean =
        synchronized(Posting) {
            val m = manager ?: return false
            val appLocked = sharedPrefs.appLockEnabled()
            val built = build(appLocked)
            val notification =
                if (quiet) NotificationCompat.Builder(context, built).setOnlyAlertOnce(true).build() else built
            return try {
                m.notify(tag, id, notification)
                // Android shows a submission a moment later, so redactPosted may not see it yet.
                if (!appLocked) unredacted[tag to id] = notification to SystemClock.elapsedRealtime()
                true
            } catch (e: SecurityException) {
                Timber.w(e, "Couldn't post reminder")
                false
            } catch (e: IllegalArgumentException) {
                Timber.w(e, "Couldn't post reminder")
                false
            }
        }

    /** Removes planned-payment reminders except those of the given transactions. */
    fun cancelPlannedExcept(keep: Set<UUID>) {
        val keepTags = keep.map(::plannedTag).toSet()
        cancelWhere { tag, _ -> tag.startsWith(PLANNED_PREFIX) && tag !in keepTags }
    }

    fun cancelPlanned(transactionId: UUID): Unit = cancelWhere { tag, _ -> tag == plannedTag(transactionId) }

    /** Removes a card's notifications except those for the given statement due dates. */
    fun cancelForCardExcept(cardId: UUID, keepDueDates: Set<LocalDate>) {
        val keepIds = keepDueDates.map(::id).toSet()
        val cardTag = tag(cardId)
        cancelWhere { tag, id -> tag == cardTag && id !in keepIds }
    }

    /** Removes every notification of a card; call before deleting it. */
    fun cancelForCard(cardId: UUID) {
        cancelWhere { tag, _ -> tag == tag(cardId) }
    }

    /** Removes the notifications of cards that no longer exist (deleted, data wiped, restored backup). */
    fun cancelOrphans(existingCardIds: Set<UUID>) {
        val keep = existingCardIds.map(::tag).toSet()
        cancelWhere { tag, _ -> tag.startsWith(TAG_PREFIX) && tag !in keep }
    }

    /** Removes all credit-card notifications, e.g. when wallet data is cleared. */
    fun cancelAll() {
        cancelWhere { tag, _ -> tag.startsWith(TAG_PREFIX) }
    }

    // Under the same lock as posting and redacting, so a redaction can't bring back a cancelled reminder.
    private fun cancelWhere(matches: (tag: String, id: Int) -> Boolean): Unit = synchronized(Posting) {
        unredacted.keys.removeAll { (tag, id) -> matches(tag, id) }
        val m = manager ?: return
        m.activeNotifications
            .filter { n -> n.tag?.let { matches(it, n.id) } == true }
            .forEach { n -> m.cancel(n.tag, n.id) }
    }

    /**
     * The app lock was turned on: card and planned-payment reminders already in the shade lose their
     * name, amount and date (SEC-04). Replaced in place, so a reminder isn't lost; new ones are built redacted.
     */
    fun redactPosted(): Unit = synchronized(Posting) {
        val m = manager ?: return
        val shown = m.activeNotifications
            .filter { it.tag?.let { tag -> tag.startsWith(TAG_PREFIX) || tag.startsWith(PLANNED_PREFIX) } == true }
            .associate { (it.tag to it.id) to it.notification }
        // Plus readable ones posted just now that Android may not list yet; a later redacted update
        // with the same tag and id replaces them, since Android applies submissions in order.
        val now = SystemClock.elapsedRealtime()
        val pending = unredacted
            .filterValues { (_, postedAt) -> now - postedAt < PENDING_MILLIS }
            .mapValues { it.value.first }
        unredacted.clear()
        (pending + shown).forEach { (key, original) ->
            val (tag, id) = key
            val redacted = context.getString(
                if (tag.startsWith(PLANNED_PREFIX)) R.string.pp_reminder_redacted else R.string.cc_reminder_redacted
            )
            val notification = NotificationCompat.Builder(context, original)
                .setContentText(redacted)
                .setStyle(NotificationCompat.BigTextStyle().bigText(redacted))
                .setOnlyAlertOnce(true) // a quiet update, not a new alert
                .build()
            try {
                m.notify(tag, id, notification)
            } catch (e: SecurityException) {
                Timber.w(e, "Couldn't redact a reminder")
                m.cancel(tag, id) // if it can't be redacted, it mustn't stay readable
            } catch (e: IllegalArgumentException) {
                Timber.w(e, "Couldn't redact a reminder")
                m.cancel(tag, id)
            }
        }
    }

    /** Stable PendingIntent request code for a planned reminder's [action] (one per button). */
    fun requestCode(transactionId: UUID, action: String): Int = (plannedTag(transactionId) + action).hashCode()

    /** Stable PendingIntent request code for a card's notification. */
    fun requestCode(cardId: UUID, dueDate: LocalDate): Int = (tag(cardId) + dueDate).hashCode()

    private fun tag(cardId: UUID): String = "$TAG_PREFIX$cardId"

    private fun plannedTag(transactionId: UUID): String = "$PLANNED_PREFIX$transactionId"

    private fun id(dueDate: LocalDate): Int = dueDate.toEpochDay().toInt()

    companion object {
        private const val TAG_PREFIX = "cc_"
        private const val PLANNED_PREFIX = "pp_"
        private val Posting = Any()

        // Readable reminders posted in this process, by tag and id, with when (elapsedRealtime). Guarded by Posting.
        private val unredacted = mutableMapOf<Pair<String, Int>, Pair<Notification, Long>>()

        // Android lists a submission within milliseconds. Kept short so a reminder the user dismissed
        // isn't shown again (redacted) when the lock turns on right after: a redacted copy is the
        // trade-off for never leaving a readable one.
        private const val PENDING_MILLIS = 2_000L
    }
}
