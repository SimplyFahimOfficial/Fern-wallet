package com.fernwallet.legacy

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.work.WorkManager
import androidx.work.await
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.media.AccountMedia
import com.fernwallet.base.storage.WalletStorage
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.data.backup.auto.AutoBackupController
import com.fernwallet.data.db.dao.read.UserDao
import com.fernwallet.data.db.dao.write.WriteExchangeRatesDao
import com.fernwallet.data.media.AccountMediaFiles
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.OnboardingScreen
import com.fernwallet.ui.notice.NoticeController
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** Shown instead of the whole app while "Delete all data" runs or hasn't finished. */
enum class WipeState { RUNNING, UNFINISHED }

/**
 * "Delete all data": erases the wallet and everything the app keeps about it on the device. Exported
 * backup and CSV files the user saved elsewhere, and the files of scheduled backups in their folder, are not touched.
 *
 * A marker file is written (and synced) before anything is erased and removed only when everything
 * is. While it exists the app shows nothing but the wipe screen ([state]), imports refuse to start
 * and background work that reads the wallet doesn't run ([unlessWiping]), so nothing new can be
 * written. That makes every step safe to redo: an interrupted or failed wipe is finished by running
 * it again, at the next start or from the wipe screen. If the database step fails before a wipe was
 * pending, nothing was erased and the marker is removed again.
 */
@Deprecated("Migrate to an UseCase in the domain layer.")
@Singleton
class LogoutLogic @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sharedPrefs: SharedPrefs,
    private val navigation: Navigation,
    private val dataStore: DataStore<Preferences>,
    private val backupDataUseCase: BackupDataUseCase,
    private val userDao: UserDao,
    private val exchangeRatesWriter: WriteExchangeRatesDao,
    private val mediaFiles: AccountMediaFiles,
    private val undoController: NoticeController,
    private val autoBackup: AutoBackupController,
    private val walletStorage: WalletStorage = WalletStorage(context),
) {
    private val wipeState = MutableStateFlow(WipeState.RUNNING.takeIf { marker(context).exists() })
    val state: StateFlow<WipeState?> = wipeState

    // Navigation and the gate are finished even if the caller (a screen) is cancelled meanwhile.
    suspend fun logout(): Unit = withContext(NonCancellable) {
        wipe()
        showOnboarding()
    }

    /** Lifts the wipe gate only once the old screens are gone from the back stack. */
    private fun showOnboarding() {
        try {
            navigation.resetBackStack()
            navigation.navigateTo(OnboardingScreen)
        } finally {
            wipeState.value = null
        }
    }

    /** Finishes a wipe that didn't complete (app killed, or a step failed). Returns true if there was one. */
    suspend fun finishInterruptedWipe(): Boolean = withContext(NonCancellable) {
        if (!marker(context).exists()) return@withContext false
        wipe()
        showOnboarding()
        true
    }

    // Not cancellable: leaving the screen mustn't stop an erase half-way. One wipe at a time.
    private suspend fun wipe(): Unit = withContext(Dispatchers.IO + NonCancellable) {
        wipeLock.withLock {
            val marker = marker(context)
            val wasPending = marker.exists()
            wipeState.value = WipeState.RUNNING
            val undoCopiesDeleted = try {
                if (!wasPending) FileOutputStream(marker).use { it.fd.sync() }
                // Waits for an Undo that is running and refuses the others: they'd put rows back.
                undoController.invalidateAll()
                backupDataUseCase.deleteAllData {
                    userDao.deleteAll()
                    exchangeRatesWriter.deleteAll()
                }.also { wipeCount.incrementAndGet() }
            } catch (e: Exception) {
                // The database rolled back or wasn't reached: nothing of this request was erased.
                if (!wasPending) marker.delete()
                wipeState.value = WipeState.UNFINISHED.takeIf { marker.exists() }
                throw e
            }
            try {
                check(undoCopiesDeleted) { "Couldn't delete the copies kept for Undo import" }
                // The other storage identity's wallet (after a downgrade, a failed move or a conflict): the app never
                // opens it, so it isn't in the rows erased above. Until it is gone this wipe is unfinished.
                val remaining = walletStorage.deleteInactive()
                check(remaining.isEmpty()) { "Couldn't delete the other wallet files: ${remaining.map { it.name }}" }
                mediaFiles.deleteAll()
                check(!AccountMedia.dir(context).exists()) { "Couldn't delete account images" }
                // Images, exports in progress
                val cacheCleared = context.cacheDir.listFiles().orEmpty().all { it.deleteRecursively() }
                check(cacheCleared) { "Couldn't clear the cache" }
                File(context.filesDir, LEGACY_DATASTORE).let { check(it.delete() || !it.exists()) }
                // Reminder workers can't post meanwhile (they need wipeLock), so this removes the last ones.
                WorkManager.getInstance(context).cancelAllWork().await()
                NotificationManagerCompat.from(context).cancelAll()
                dataStore.edit { it.clear() }
                // Scheduled backups: the schedule, the folder permission, the saved password and its Keystore key.
                // The files already in the user's folder stay: they are theirs, like any exported backup.
                autoBackup.forgetEverything()
                sharedPrefs.removeAll()
                check(marker.delete()) { "Couldn't remove the wipe marker" }
            } catch (e: Exception) {
                wipeState.value = WipeState.UNFINISHED // the wallet rows are gone; the rest is redone
                throw e
            }
        }
    }

    suspend fun <T> unlessWiping(since: Int, block: suspend () -> T): T? = unlessWiping(context, since, block)

    companion object {
        // Written by older versions' legacy store, which nothing opens any more.
        private const val LEGACY_DATASTORE = "datastore/ivy_wallet.preferences_pb"

        private val wipeLock = Mutex()

        /** Wipes whose rows were erased in this process. Take it when an action starts; see [unlessWiping]. */
        val wipeCount = AtomicInteger()

        private fun marker(context: Context): File = BackupDataUseCase.wipeMarker(context)

        /**
         * For work that reads or writes the wallet and may outlive the screen that started it (reminders,
         * widget, saves): never runs alongside a wipe, not while one is unfinished, and not if one
         * erased the wallet after [since] (a [wipeCount] taken when the work was requested), so it
         * can't show or restore erased data. Returns null if skipped.
         */
        suspend fun <T> unlessWiping(context: Context, since: Int? = null, block: suspend () -> T): T? =
            wipeLock.withLock {
                // Without [since] only a wipe in progress or unfinished matters.
                if (marker(context).exists() || since != null && wipeCount.get() != since) null else block()
            }
    }
}
