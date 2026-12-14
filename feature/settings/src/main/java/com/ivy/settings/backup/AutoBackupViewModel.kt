package com.ivy.settings.backup

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.data.backup.auto.AutoBackupController
import com.ivy.data.backup.auto.AutoBackupInterval
import com.ivy.data.backup.auto.AutoBackupScheduler
import com.ivy.data.backup.auto.AutoBackupState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
        if (folder != null) controller.chooseFolder(folder.toString())
    }

    fun setEnabled(enabled: Boolean): Unit = change { controller.setEnabled(enabled) }

    fun setInterval(interval: AutoBackupInterval): Unit = change { controller.setInterval(interval) }

    fun setKeep(keep: Int): Unit = change { controller.setKeep(keep) }

    /** Takes the user's consent to keep [password] wrapped on this device, and wipes it. */
    fun enableEncryption(password: CharArray): Unit = change {
        try {
            controller.enableEncryption(password)
        } finally {
            password.fill('\u0000')
        }
    }

    fun disableEncryption(): Unit = change { controller.disableEncryption() }

    fun runNow(): Unit = change { controller.runNow() }

    private fun change(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Timber.e(e, "Changing automatic backups failed")
            }
            state = controller.state()
        }
    }
}
