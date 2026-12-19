package com.fernwallet.ui.undo

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fernwallet.ui.R
import javax.inject.Inject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Singleton

/**
 * App-wide "<something> deleted · Undo" message, shown by [UndoSnackbarHost] at the root so it
 * survives the screen that caused it closing (deleting a transaction closes its edit screen).
 *
 * Use it for reversible slips instead of a confirmation dialog: act immediately and offer Undo.
 * Keep confirmations for actions that can't be undone or that remove a lot at once.
 */
@Stable
@Singleton
class UndoController @Inject constructor() {
    var current: UndoMessage? by mutableStateOf(null)
        private set

    private var nextId = 0L

    /** Shows [text] with an Undo action, replacing any message still on screen. */
    fun show(
        @StringRes text: Int,
        @StringRes actionLabel: Int = R.string.undo,
        onUndo: suspend () -> Unit,
    ) {
        current = UndoMessage(id = nextId++, text = text, actionLabel = actionLabel, onUndo = onUndo)
    }

    /** Counts [invalidateAll] calls; read it before a change and pass it to [showSince] once the change is made. */
    @Volatile
    var epoch: Long = 0L
        private set

    /**
     * Like [show], but only if no [invalidateAll] happened since [since] was read: all data was erased meanwhile,
     * so the Undo would put rows back into the erased wallet. Returns whether it was shown.
     */
    fun showSince(since: Long, @StringRes text: Int, onUndo: suspend () -> Unit): Boolean {
        if (since != epoch) return false
        show(text, onUndo = onUndo)
        return true
    }

    private val undoing = Mutex()
    private var oldestValidId = 0L

    /** Runs [message]'s Undo, unless [invalidateAll] was called after it was shown. */
    suspend fun undo(message: UndoMessage) {
        undoing.withLock { if (message.id >= oldestValidId) message.onUndo() }
    }

    /** Hides any message, waits for an Undo that is running and refuses the earlier ones (all data is erased). */
    suspend fun invalidateAll() {
        undoing.withLock {
            oldestValidId = nextId
            epoch++
            current = null
        }
    }

    /** Hides [message] if it's still the one shown (it may have been replaced meanwhile). */
    fun dismiss(message: UndoMessage) {
        if (current?.id == message.id) current = null
    }
}

@Immutable
class UndoMessage internal constructor(
    val id: Long,
    @StringRes val text: Int,
    @StringRes val actionLabel: Int,
    val onUndo: suspend () -> Unit,
)
