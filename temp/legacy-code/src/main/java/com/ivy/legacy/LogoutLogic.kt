package com.ivy.legacy

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.work.WorkManager
import com.ivy.base.legacy.SharedPrefs
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.db.dao.read.UserDao
import com.ivy.data.db.dao.write.WriteExchangeRatesDao
import com.ivy.data.media.AccountMediaFiles
import com.ivy.legacy.utils.ioThread
import com.ivy.navigation.MainScreen
import com.ivy.navigation.Navigation
import com.ivy.navigation.OnboardingScreen
import com.ivy.ui.undo.UndoController
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/**
 * "Delete all data": erases the wallet and everything the app keeps about it on the device. Exported
 * backup and CSV files the user saved elsewhere are not touched.
 *
 * A marker file is written first and removed last, so a wipe interrupted part-way (app killed) is
 * finished by [finishInterruptedWipe] on the next start. Every step is safe to run again.
 */
@Deprecated("Migrate to an UseCase in the domain layer.")
class LogoutLogic @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sharedPrefs: SharedPrefs,
    private val navigation: Navigation,
    private val dataStore: DataStore<Preferences>,
    private val backupDataUseCase: BackupDataUseCase,
    private val userDao: UserDao,
    private val exchangeRatesWriter: WriteExchangeRatesDao,
    private val mediaFiles: AccountMediaFiles,
    private val undoController: UndoController,
) {
    suspend fun logout() {
        wipe()
        navigation.resetBackStack()
        navigation.navigateTo(OnboardingScreen)
    }

    /** Completes a wipe the app was killed during. Returns true if there was one. */
    suspend fun finishInterruptedWipe(): Boolean {
        if (!marker().exists()) return false
        wipe()
        return true
    }

    private suspend fun wipe(): Unit = ioThread {
        val marker = marker()
        if (!marker.exists()) check(marker.createNewFile()) { "Couldn't record that a wipe started" }
        // An Undo still on screen would put a deleted row back.
        undoController.current?.let(undoController::dismiss)
        backupDataUseCase.deleteAllData {
            userDao.deleteAll()
            exchangeRatesWriter.deleteAll()
        }
        mediaFiles.deleteAll()
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } // images, exports in progress
        File(context.filesDir, LEGACY_DATASTORE).delete()
        WorkManager.getInstance(context).cancelAllWork()
        NotificationManagerCompat.from(context).cancelAll()
        dataStore.edit { it.clear() }
        sharedPrefs.removeAll()
        marker.delete()
    }

    private fun marker(): File = File(context.filesDir, WIPE_MARKER)

    suspend fun cloudLogout() {
        navigation.navigateTo(MainScreen)
    }

    private companion object {
        const val WIPE_MARKER = "wipe-pending"

        // Written by older versions' legacy store, which nothing opens any more.
        const val LEGACY_DATASTORE = "datastore/ivy_wallet.preferences_pb"
    }
}
