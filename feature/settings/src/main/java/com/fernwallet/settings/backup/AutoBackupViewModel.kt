package com.fernwallet.settings.backup

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fernwallet.data.backup.auto.AutoBackupController
import com.fernwallet.data.backup.auto.AutoBackupError
import com.fernwallet.data.backup.auto.AutoBackupInterval
import com.fernwallet.data.backup.auto.AutoBackupScheduler
import com.fernwallet.data.backup.auto.AutoBackupState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class AutoBackupViewModel @Inject constructor(
    private val controller: AutoBackupController,
    private val scheduler: AutoBackupScheduler,
) : ViewModel() {
    internal var state by mutableStateOf<AutoBackupState?>(null)
        private set
    var running by mutableStateOf(false)
        private set

    /** Why the last change wasn't made, until the user has seen it. */
    internal var error by mutableStateOf<AutoBackupError?>(null)
        private set

    init {
        refresh()
        viewModelScope.launch {
            scheduler.isRunning().collect {
                running = it
                if (!it) refresh() // a run just ended: its result is in the status
            }
        }
    }

    fun refresh() {
        viewModelScope.launch { state = controller.state() }
    }

    fun chooseFolder(folder: Uri?): Unit = change {
        if (folder != null) controller.chooseFolder(folder.toString()) else null
    }

    fun setEnabled(enabled: Boolean): Unit = change { controller.setEnabled(enabled).let { null } }

    fun setInterval(interval: AutoBackupInterval): Unit = change { controller.setInterval(interval).let { null } }

    fun setKeep(keep: Int): Unit = change { controller.setKeep(keep).let { null } }

    /**
     * Takes the user's consent to keep [password] wrapped on this device. The array belongs to this call from here on:
     * the screen hands over a copy, and it is wiped when the change is done, however it ends (even if it never starts).
     */
    fun enableEncryption(password: CharArray): Unit = change(onEnd = { password.fill('\u0000') }) {
        controller.enableEncryption(password)
    }

    fun disableEncryption(): Unit = change { controller.disableEncryption().let { null } }

    fun runNow(): Unit = change { controller.runNow().let { null } }

    fun dismissError() {
        error = null
    }

    // One change at a time, in the order the user made them, so a slow one can never land after a later one.
    private val changes = Mutex()

    private fun change(onEnd: () -> Unit = {}, block: () -> AutoBackupError?) {
        // Started on the calling thread, in the order of the calls (the mutex is fair), and only then run on IO: a
        // dispatcher could reorder two changes. ATOMIC: the body starts even if the screen is already gone, so the
        // password it owns is always wiped.
        viewModelScope.launch(start = CoroutineStart.ATOMIC) {
            try {
                changes.withLock { withContext(Dispatchers.IO) { apply(block) } }
            } finally {
                onEnd()
            }
        }
    }

    private suspend fun apply(block: () -> AutoBackupError?) {
        error = try {
            block()
        } catch (e: SecurityException) {
            // Reported by type only: a message can carry the folder's name.
            Timber.e("Changing automatic backups failed: ${e.javaClass.simpleName}")
            AutoBackupError.FOLDER_ACCESS
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            Timber.e("Changing automatic backups failed: ${e.javaClass.simpleName}")
            AutoBackupError.NOT_CHANGED
        }
        state = controller.state()
    }
}
