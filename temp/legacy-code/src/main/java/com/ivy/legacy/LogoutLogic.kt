package com.ivy.legacy

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.work.WorkManager
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.media.AccountMedia
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.db.dao.read.UserDao
import com.ivy.data.db.dao.write.WriteExchangeRatesDao
import com.ivy.data.media.AccountMediaFiles
import com.ivy.navigation.MainScreen
import com.ivy.navigation.Navigation
import com.ivy.navigation.OnboardingScreen
import com.ivy.ui.undo.UndoController
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * "Delete all data": erases the wallet and everything the app keeps about it on the device. Exported
 * backup and CSV files the user saved elsewhere are not touched.
 *
 * A marker file is written first and removed last, so a wipe interrupted part-way (app killed) is
 * finished by [finishInterruptedWipe] on the next start. Every step is safe to run again. Once the
 * database part has committed the marker says so, and resuming only removes files and settings:
 * rows the user adds after a failed wipe are never erased by a later start. If the database part
 * fails, the marker is removed and nothing was erased.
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
        wipe(eraseDatabase = true) // a new request also erases rows added after an earlier failed wipe
        navigation.resetBackStack()
        navigation.navigateTo(OnboardingScreen)
    }

    /** True while a started wipe hasn't finished (it will finish on the next start). */
    fun wipePending(): Boolean = marker().exists()

    /** Completes a wipe the app was killed during. Returns true if there was one. */
    suspend fun finishInterruptedWipe(): Boolean {
        if (!marker().exists()) return false
        wipe(eraseDatabase = false)
        return true
    }

    // Not cancellable: leaving the screen mustn't stop an erase half-way.
    private suspend fun wipe(eraseDatabase: Boolean): Unit = withContext(Dispatchers.IO + NonCancellable) {
        val marker = marker()
        val databaseErasedBefore = marker.exists() && marker.readText() == DATABASE_ERASED
        if (!marker.exists()) check(marker.createNewFile()) { "Couldn't record that a wipe started" }
        // An Undo still on screen would put a deleted row back.
        undoController.current?.let(undoController::dismiss)
        if (eraseDatabase || !databaseErasedBefore) {
            try {
                backupDataUseCase.deleteAllData {
                    userDao.deleteAll()
                    exchangeRatesWriter.deleteAll()
                }
            } catch (e: Exception) {
                // Rolled back. Only an earlier wipe's file cleanup, if any, is left to finish.
                if (!databaseErasedBefore) marker.delete()
                throw e
            }
            marker.writeText(DATABASE_ERASED)
        }
        mediaFiles.deleteAll()
        check(!AccountMedia.dir(context).exists()) { "Couldn't delete account images" }
        // Images, exports in progress
        check(context.cacheDir.listFiles().orEmpty().all { it.deleteRecursively() }) { "Couldn't clear the cache" }
        File(context.filesDir, LEGACY_DATASTORE).let { check(it.delete() || !it.exists()) }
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
        const val DATABASE_ERASED = "database-erased"

        // Written by older versions' legacy store, which nothing opens any more.
        const val LEGACY_DATASTORE = "datastore/ivy_wallet.preferences_pb"
    }
}
