package com.fernwallet.ui.notice

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fernwallet.base.ToastRequest
import com.fernwallet.ui.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

enum class NoticeType { Success, Error, Warning, Info, Loading }

/**
 * One message on screen. A notice that takes over from another (a newer message, an Undo that has been
 * tapped) keeps its [slot], so the screen morphs the old one into the new one in place; [id] is new each time
 * the content changes, and restarts the timer.
 */
@Immutable
class Notice internal constructor(
    val id: Long,
    val slot: Long,
    val type: NoticeType,
    @StringRes val textRes: Int = 0,
    val text: String? = null,
    @StringRes val actionLabel: Int = 0,
    internal val onUndo: (suspend () -> Boolean)? = null,
    val count: Int = 1,
    /** 0 = stays until dismissed. */
    val timeoutMillis: Long = QuickMillis,
) {
    val hasAction: Boolean get() = onUndo != null

    /** Failures and work in progress are not replaced by a newer message, and are not dismissed by the clock. */
    internal val held: Boolean get() = type == NoticeType.Error || type == NoticeType.Loading || hasAction

    private val started = AtomicBoolean(false)

    /** True once: the Undo of a notice runs once, however many times it is tapped. */
    internal fun claimUndo(): Boolean = started.compareAndSet(false, true)

    internal fun isRepeatOf(other: Notice): Boolean =
        !hasAction && !other.hasAction && type != NoticeType.Loading &&
            type == other.type && textRes == other.textRes && text == other.text

    internal companion object {
        const val QuickMillis = 4_000L
        const val UndoMillis = 5_000L
        const val DoneMillis = 2_000L
    }
}

/** How many notices fit above the bar. */
const val MaxVisibleNotices = 2

/**
 * The notices to draw when there are too many: failures first, then the newest. The rest wait (their timers
 * start when they appear). Kept in the order they arrived.
 */
fun List<Notice>.visible(limit: Int = MaxVisibleNotices): List<Notice> {
    if (size <= limit) return this
    val shown = sortedWith(compareByDescending<Notice> { it.type == NoticeType.Error }.thenByDescending { it.id })
        .take(limit)
        .toSet()
    return filter { it in shown }
}

/**
 * App-wide messages, shown by [NoticeHost] at the root so they survive the screen that caused them closing
 * (deleting a transaction closes its edit screen): failures, short confirmations, and "<something> deleted · Undo".
 *
 * Use [show] for reversible slips instead of a confirmation dialog: act immediately and offer Undo. Keep
 * confirmations for actions that can't be undone or that remove a lot at once. An Undo returns whether everything
 * was restored. Only then does its notice say "Undone". When it was not (a conflict, a failed write, an Undo
 * refused after all data was erased) the notice goes, and the callback has already said why.
 *
 * What a screen can rely on:
 * - a newer message replaces the quick one on screen, and a newer Undo replaces the older Undo (as before);
 * - a failure or an Undo keeps its place when a quick message arrives, and only the user (or its timeout, for an
 *   Undo) removes it;
 * - the same message again counts (×2) instead of piling up, wherever the first one is in the list.
 *
 * Callers are on any thread (view models, workers). Every change to the list, the ids and the erase counter happens
 * under this object's lock, so no two notices share an id and an Undo posted around an erase is either refused or
 * never shown.
 *
 * Messages must not contain amounts or other private values: they can be read from the lock screen and recents.
 */
@Stable
@Singleton
class NoticeController @Inject constructor() {
    var notices: List<Notice> by mutableStateOf(emptyList())
        private set

    /** The Undo on screen, if any. */
    val current: Notice? get() = notices.lastOrNull { it.hasAction }

    private var nextId = 0L

    @Synchronized
    private fun newId(): Long = nextId++

    /** Shows [text] with an Undo action, replacing the Undo still on screen. */
    fun show(
        @StringRes text: Int,
        @StringRes actionLabel: Int = R.string.undo,
        onUndo: suspend () -> Boolean,
    ) {
        post { slot ->
            Notice(
                id = newId(),
                slot = slot,
                type = NoticeType.Info,
                textRes = text,
                actionLabel = actionLabel,
                onUndo = onUndo,
                timeoutMillis = Notice.UndoMillis,
            )
        }
    }

    /** Shows a message of [type]. Failures stay until dismissed. */
    fun notify(type: NoticeType, text: String) {
        post { slot -> Notice(id = newId(), slot = slot, type = type, text = text, timeoutMillis = timeoutOf(type)) }
    }

    /** The same, for a message from the app's own strings. */
    fun notify(type: NoticeType, @StringRes text: Int) {
        post { slot ->
            Notice(id = newId(), slot = slot, type = type, textRes = text, timeoutMillis = timeoutOf(type))
        }
    }

    private fun timeoutOf(type: NoticeType): Long =
        if (type == NoticeType.Error || type == NoticeType.Loading) 0L else Notice.QuickMillis

    /** Shows what [Toaster][com.fernwallet.base.Toaster] is asked to say, for as long as this is collected. */
    suspend fun collect(requests: Flow<ToastRequest>) {
        requests.collect { notify(if (it.isError) NoticeType.Error else NoticeType.Info, it.message) }
    }

    @Synchronized
    private fun post(create: (slot: Long) -> Notice) {
        val incoming = create(nextId)
        // The same message again counts, wherever the earlier one is: a failure with a quick message after it is
        // still the same failure, and must not take a second slot.
        val earlier = notices.lastOrNull { incoming.isRepeatOf(it) }
        if (earlier != null) {
            replace(
                earlier,
                Notice(
                    id = newId(),
                    slot = earlier.slot,
                    type = earlier.type,
                    textRes = earlier.textRes,
                    text = earlier.text,
                    count = earlier.count + 1,
                    timeoutMillis = earlier.timeoutMillis,
                )
            )
            return
        }
        val taken = notices.lastOrNull { it.kindOf() == incoming.kindOf() && it.kindOf() != Kind.Held }
        if (taken == null) {
            notices = notices + incoming
        } else {
            replace(
                taken,
                Notice(
                    id = incoming.id,
                    slot = taken.slot,
                    type = incoming.type,
                    textRes = incoming.textRes,
                    text = incoming.text,
                    actionLabel = incoming.actionLabel,
                    onUndo = incoming.onUndo,
                    timeoutMillis = incoming.timeoutMillis,
                )
            )
        }
    }

    private enum class Kind { Undo, Quick, Held }

    private fun Notice.kindOf(): Kind = when {
        hasAction -> Kind.Undo
        held -> Kind.Held
        else -> Kind.Quick
    }

    // False when [old] is no longer shown (it was replaced, dismissed or invalidated meanwhile).
    @Synchronized
    private fun replace(old: Notice, new: Notice): Boolean {
        val index = notices.indexOfFirst { it.id == old.id }
        if (index < 0) return false
        notices = notices.toMutableList().also { it[index] = new }
        return true
    }

    /** Counts [invalidateAll] calls; read it before a change and pass it to [showSince] once the change is made. */
    @Volatile
    var epoch: Long = 0L
        private set

    /**
     * Like [show], but only if no [invalidateAll] happened since [since] was read: all data was erased meanwhile,
     * so the Undo would put rows back into the erased wallet. Returns whether it was shown. The check and the post
     * are one step: an erase can't fall between them.
     */
    @Synchronized
    fun showSince(since: Long, @StringRes text: Int, onUndo: suspend () -> Boolean): Boolean {
        if (since != epoch) return false
        show(text, onUndo = onUndo)
        return true
    }

    private val undoing = Mutex()
    private var oldestValidId = 0L

    /**
     * Runs [message]'s Undo once, unless [invalidateAll] was called after it was shown. While it runs the notice
     * shows progress. If everything was restored it says it is done, in the same place. If not (the Undo returned
     * false, was refused, or failed) the notice goes: the Undo has said why itself, or an error says it here.
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun undo(message: Notice) {
        if (!message.claimUndo()) return
        val working = Notice(
            id = newId(),
            slot = message.slot,
            type = NoticeType.Loading,
            textRes = message.textRes,
            text = message.text,
            timeoutMillis = 0L,
        )
        val shown = replace(message, working)
        var restored = false
        var failed = false
        try {
            restored = undoing.withLock { message.id >= oldestValidId && message.onUndo?.invoke() == true }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A failing Undo must not take the app down, or leave a spinner behind.
            Timber.e(e, "Undo failed")
            failed = true
        } finally {
            if (!restored) dismiss(working)
        }
        when {
            failed -> notify(NoticeType.Error, R.string.undo_failed)
            restored && shown -> replace(
                working,
                Notice(
                    id = newId(),
                    slot = message.slot,
                    type = NoticeType.Success,
                    textRes = R.string.undone,
                    timeoutMillis = Notice.DoneMillis,
                )
            )
        }
    }

    /** Hides every message, waits for an Undo that is running and refuses the earlier ones (all data is erased). */
    suspend fun invalidateAll() {
        undoing.withLock {
            synchronized(this) {
                oldestValidId = nextId
                epoch++
                notices = emptyList()
            }
        }
    }

    /** Hides [notice] if it's still the one shown (it may have been replaced meanwhile). */
    @Synchronized
    fun dismiss(notice: Notice) {
        notices = notices.filterNot { it.id == notice.id }
    }
}
