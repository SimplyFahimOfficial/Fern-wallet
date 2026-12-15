package com.ivy.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import com.ivy.base.Toaster
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.legacy.Theme
import com.ivy.base.legacy.refreshWidget
import com.ivy.base.security.LockPolicy
import com.ivy.data.backup.BackupCrypto
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.backup.BackupExportOptions
import com.ivy.data.backup.BackupFormat
import com.ivy.data.backup.BackupSummary
import com.ivy.data.backup.BackupTooLargeException
import com.ivy.data.backup.auto.AutoBackupController
import com.ivy.data.backup.auto.AutoBackupState
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.write.WriteSettingsDao
import com.ivy.domain.RootScreen
import com.ivy.domain.usecase.csv.ExportCsvUseCase
import com.ivy.frp.monad.Res
import com.ivy.legacy.IvyWalletCtx
import com.ivy.legacy.LogoutLogic
import com.ivy.legacy.domain.action.settings.UpdateSettingsAct
import com.ivy.legacy.utils.getISOFormattedDateTime
import com.ivy.legacy.utils.ioThread
import com.ivy.legacy.utils.timeNowUTC
import com.ivy.legacy.utils.uiThread
import com.ivy.settings.backup.BackupRequest
import com.ivy.ui.ComposeViewModel
import com.ivy.ui.R
import com.ivy.wallet.domain.action.global.StartDayOfMonthAct
import com.ivy.wallet.domain.action.global.UpdateStartDayOfMonthAct
import com.ivy.wallet.domain.action.settings.SettingsAct
import com.ivy.wallet.domain.deprecated.logic.notification.PlannedPaymentReminders
import com.ivy.widget.balance.WalletBalanceWidgetReceiver
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject

@Stable
@SuppressLint("StaticFieldLeak")
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsDao: SettingsDao,
    private val ivyContext: IvyWalletCtx,
    private val logoutLogic: LogoutLogic,
    private val sharedPrefs: SharedPrefs,
    private val backupDataUseCase: BackupDataUseCase,
    private val autoBackupController: AutoBackupController,
    private val startDayOfMonthAct: StartDayOfMonthAct,
    private val updateStartDayOfMonthAct: UpdateStartDayOfMonthAct,
    private val settingsAct: SettingsAct,
    private val updateSettingsAct: UpdateSettingsAct,
    private val settingsWriter: WriteSettingsDao,
    private val exportCsvUseCase: ExportCsvUseCase,
    private val plannedReminders: PlannedPaymentReminders,
    private val toaster: Toaster,
    @ApplicationContext private val context: Context
) : ComposeViewModel<SettingsState, SettingsEvent>() {

    private val currencyCode = mutableStateOf("")
    private val name = mutableStateOf("")
    private val currentTheme = mutableStateOf<Theme>(Theme.AUTO)
    private val lockApp = mutableStateOf(false)
    private val lockTimeoutSeconds = mutableIntStateOf(LockPolicy.DefaultTimeoutSeconds)
    private val hideInRecents = mutableStateOf(false)
    private val blockScreenshots = mutableStateOf(false)
    private val showNotifications = mutableStateOf(true)
    private val plannedReminderDays = mutableIntStateOf(0)
    private val hideCurrentBalance = mutableStateOf(false)
    private val hideIncome = mutableStateOf(false)
    private val treatTransfersAsIncomeExpense = mutableStateOf(false)
    private val startDateOfMonth = mutableIntStateOf(1)
    private val progressState = mutableStateOf(false)
    private val autoBackup = mutableStateOf<AutoBackupState?>(null)
    private val backupSaved = mutableStateOf<BackupSavedUi?>(null)

    // The file of the backup just written, to share it; and the request while the user picks a place.
    private var savedBackupUri: Uri? = null
    private var pendingBackup: BackupRequest? = null

    @Composable
    override fun uiState(): SettingsState {
        LaunchedEffect(Unit) {
            onStart()
        }

        return SettingsState(
            currencyCode = getCurrencyCode(),
            name = getName(),
            currentTheme = getCurrentTheme(),
            lockApp = getLockApp(),
            lockTimeoutSeconds = lockTimeoutSeconds.intValue,
            hideInRecents = hideInRecents.value,
            blockScreenshots = blockScreenshots.value,
            showNotifications = getShowNotifications(),
            plannedReminderDays = plannedReminderDays.intValue,
            hideCurrentBalance = getHideCurrentBalance(),
            treatTransfersAsIncomeExpense = getTreatTransfersAsIncomeExpense(),
            startDateOfMonth = getStartDateOfMonth(),
            progressState = getProgressState(),
            hideIncome = getHideIncome(),
            languageOptionVisible = isLanguageOptionVisible(),
            autoBackup = autoBackup.value,
            backupSaved = backupSaved.value,
        )
    }

    private suspend fun onStart() {
        initializeCurrency()
        initializeName()
        initializeCurrentTheme()
        initializeLockApp()
        initializeShowNotifications()
        initializeHideCurrentBalance()
        initializeHideIncome()
        initializeTransfersAsIncomeExpense()
        initializeStartDateOfMonth()
        autoBackup.value = autoBackupController.state()
    }

    private suspend fun initializeCurrency() {
        val settings = ioThread {
            settingsDao.findFirst()
        }

        currencyCode.value = settings.currency
    }

    private suspend fun initializeName() {
        val settings = ioThread {
            settingsDao.findFirst()
        }

        name.value = settings.name
    }

    private suspend fun initializeCurrentTheme() {
        currentTheme.value = settingsAct(Unit).theme
    }

    private fun initializeLockApp() {
        lockApp.value = sharedPrefs.appLockEnabled()
        lockTimeoutSeconds.intValue =
            sharedPrefs.getInt(SharedPrefs.APP_LOCK_TIMEOUT_SECONDS, LockPolicy.DefaultTimeoutSeconds)
        hideInRecents.value = sharedPrefs.hideInRecents()
        blockScreenshots.value = sharedPrefs.getBoolean(SharedPrefs.BLOCK_SCREENSHOTS, false)
    }

    private fun initializeShowNotifications() {
        plannedReminderDays.intValue = PlannedPaymentReminders.daysSetting(sharedPrefs)
        showNotifications.value = sharedPrefs.getBoolean(
            SharedPrefs.SHOW_NOTIFICATIONS, true
        )
    }

    private fun initializeHideCurrentBalance() {
        hideCurrentBalance.value =
            sharedPrefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false)
    }

    private fun initializeHideIncome() {
        hideIncome.value =
            sharedPrefs.getBoolean(SharedPrefs.HIDE_INCOME, false)
    }

    private fun initializeTransfersAsIncomeExpense() {
        treatTransfersAsIncomeExpense.value =
            sharedPrefs.getBoolean(SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE, false)
    }

    private suspend fun initializeStartDateOfMonth() {
        startDateOfMonth.intValue = startDayOfMonthAct(Unit)
    }

    @Composable
    private fun getCurrencyCode(): String {
        return currencyCode.value
    }

    @Composable
    private fun getName(): String {
        return name.value
    }

    @Composable
    private fun getCurrentTheme(): Theme {
        return currentTheme.value
    }

    @Composable
    private fun getLockApp(): Boolean {
        return lockApp.value
    }

    @Composable
    private fun getShowNotifications(): Boolean {
        return showNotifications.value
    }

    @Composable
    private fun getHideCurrentBalance(): Boolean {
        return hideCurrentBalance.value
    }

    @Composable
    private fun getHideIncome(): Boolean {
        return hideIncome.value
    }

    @Composable
    private fun getTreatTransfersAsIncomeExpense(): Boolean {
        return treatTransfersAsIncomeExpense.value
    }

    @Composable
    private fun getStartDateOfMonth(): String {
        return startDateOfMonth.intValue.toString()
    }

    @Composable
    private fun getProgressState(): Boolean {
        return progressState.value
    }

    private fun isLanguageOptionVisible(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }

    @Suppress("CyclomaticComplexMethod") // one branch per setting
    override fun onEvent(event: SettingsEvent) {
        when (event) {
            is SettingsEvent.SetCurrency -> setCurrency(event.newCurrency)
            is SettingsEvent.SetName -> setName(event.newName)
            is SettingsEvent.ExportToCsv -> exportToCSV(event.rootScreen)
            is SettingsEvent.BackupData -> exportToZip(event.request)
            is SettingsEvent.ShareBackup -> shareSavedBackup(event.rootScreen)
            SettingsEvent.DismissBackupSaved -> backupSaved.value = null
            SettingsEvent.SwitchTheme -> switchTheme()
            is SettingsEvent.SetLockApp -> setLockApp(event.lockApp)
            is SettingsEvent.SetLockTimeout -> {
                lockTimeoutSeconds.intValue = event.seconds
                sharedPrefs.putInt(SharedPrefs.APP_LOCK_TIMEOUT_SECONDS, event.seconds)
            }
            is SettingsEvent.SetPlannedReminderDays -> {
                plannedReminderDays.intValue = event.days
                sharedPrefs.putInt(SharedPrefs.PLANNED_REMINDER_DAYS, event.days)
                // Turning them off removes the ones shown; a longer lead time posts the ones now in range.
                viewModelScope.launch { plannedReminders.syncSafely() }
            }
            is SettingsEvent.SetHideInRecents -> {
                hideInRecents.value = event.hide
                sharedPrefs.putBoolean(SharedPrefs.HIDE_IN_RECENTS, event.hide)
            }
            is SettingsEvent.SetBlockScreenshots -> {
                blockScreenshots.value = event.block
                sharedPrefs.putBoolean(SharedPrefs.BLOCK_SCREENSHOTS, event.block)
            }
            is SettingsEvent.SetShowNotifications -> setShowNotifications(event.showNotifications)
            is SettingsEvent.SetHideCurrentBalance -> setHideCurrentBalance(
                event.hideCurrentBalance
            )

            is SettingsEvent.SetHideIncome -> setHideIncome(
                event.hideIncome
            )

            is SettingsEvent.SetTransfersAsIncomeExpense -> setTransfersAsIncomeExpense(
                event.treatTransfersAsIncomeExpense
            )

            is SettingsEvent.SetStartDateOfMonth -> setStartDateOfMonth(event.startDate)

            SettingsEvent.DeleteCloudUserData -> deleteCloudUserData()
            SettingsEvent.DeleteAllUserData -> deleteAllUserData()
            SettingsEvent.SwitchLanguage -> switchLanguage()
        }
    }

    private fun setCurrency(newCurrency: String) {
        currencyCode.value = newCurrency

        viewModelScope.launch {
            ioThread {
                settingsWriter.save(
                    settingsDao.findFirst().copy(
                        currency = newCurrency
                    )
                )
            }
        }
    }

    private fun setName(newName: String) {
        name.value = newName

        viewModelScope.launch {
            ioThread {
                settingsWriter.save(
                    settingsDao.findFirst().copy(
                        name = newName
                    )
                )
            }
        }
    }

    private fun exportToCSV(rootScreen: RootScreen) {
        ivyContext.createNewFile(
            "FernWalletExport_${
                timeNowUTC().getISOFormattedDateTime()
            }.csv"
        ) { fileUri ->
            viewModelScope.launch {
                exportCsvUseCase.exportToFile(outputFile = fileUri).fold(
                    ifLeft = { toaster.show(R.string.export_failed) },
                    ifRight = { rootScreen.shareCSVFile(fileUri = fileUri) },
                )
            }
        }
    }

    private fun exportToZip(request: BackupRequest) {
        pendingBackup?.wipe() // a picker that was dismissed never called back
        if (request.password != null && !BackupCrypto.isAcceptableLength(request.password.size)) {
            // the dialog doesn't offer this; a password the crypto would refuse is refused here,
            // not after the file is chosen
            request.wipe()
            return
        }
        pendingBackup = request
        // Leaving the picker without a file is a cancellation: the password is wiped then,
        // not kept until a later request.
        ivyContext.onCreateFileCancelled = {
            pendingBackup?.wipe()
            pendingBackup = null
        }
        val extension = if (request.password != null) "fernbak" else "zip"
        ivyContext.createNewFile(
            "FernWalletBackup_${
                timeNowUTC().getISOFormattedDateTime()
            }.$extension"
        ) { fileUri ->
            val chosen = pendingBackup.also { pendingBackup = null } ?: return@createNewFile
            // ATOMIC: the body starts even if the screen is already gone, so the password it owns is always wiped.
            viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
                var written = false
                val failure = try {
                    progressState.value = true
                    val options = BackupExportOptions(
                        format = if (chosen.previousFormat) BackupFormat.PREVIOUS else BackupFormat.CURRENT,
                        password = chosen.password,
                    )
                    runCatchingExport {
                        backupDataUseCase.exportToFile(zipFileUri = fileUri, options = options).also { written = true }
                    }
                } catch (e: CancellationException) {
                    // Cancelled while writing: the file made for this backup is empty or half written. One that was
                    // written completely stays.
                    if (!written) deleteUnusableFile(fileUri)
                    throw e
                } finally {
                    chosen.wipe()
                    progressState.value = false
                }
                val summary = failure.summary
                if (summary == null) {
                    // The file was just made for this backup and is unusable: don't leave it as a backup
                    // that isn't one.
                    deleteUnusableFile(fileUri)
                    toaster.show(
                        if (failure.tooLarge) R.string.backup_export_too_large else R.string.backup_export_failed
                    )
                    return@launch
                }

                sharedPrefs.putBoolean(SharedPrefs.DATA_BACKUP_COMPLETED, true)
                ivyContext.dataBackupCompleted = true

                savedBackupUri = fileUri
                backupSaved.value = BackupSavedUi(summary, previousFormat = chosen.previousFormat)
            }
        }
    }

    private class ExportOutcome(val summary: BackupSummary?, val tooLarge: Boolean)

    // Failures are reported by their type only (a message can name the file);
    // running out of memory is one of them, not a crash.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun runCatchingExport(export: suspend () -> BackupSummary): ExportOutcome = try {
        ExportOutcome(export(), tooLarge = false)
    } catch (e: CancellationException) {
        throw e
    } catch (e: BackupTooLargeException) {
        Timber.e("Backup export refused: larger than a restore reads")
        ExportOutcome(null, tooLarge = true)
    } catch (e: OutOfMemoryError) {
        Timber.e("Backup export ran out of memory")
        ExportOutcome(null, tooLarge = true)
    } catch (e: Exception) {
        Timber.e("Backup export failed: ${e.javaClass.simpleName}")
        ExportOutcome(null, tooLarge = false)
    }

    private fun deleteUnusableFile(uri: Uri) {
        try {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } catch (e: IOException) {
            Timber.w("Couldn't remove the unfinished backup file")
        } catch (e: UnsupportedOperationException) {
            Timber.w("Couldn't remove the unfinished backup file")
        } catch (e: SecurityException) {
            Timber.w("Couldn't remove the unfinished backup file")
        } catch (e: IllegalArgumentException) {
            Timber.w("Couldn't remove the unfinished backup file")
        }
    }

    private fun shareSavedBackup(rootScreen: RootScreen) {
        val uri = savedBackupUri ?: return
        val encrypted = backupSaved.value?.summary?.encrypted == true
        backupSaved.value = null
        viewModelScope.launch {
            uiThread {
                rootScreen.shareZipFile(
                    fileUri = uri,
                    mimeType = if (encrypted) "application/octet-stream" else "application/zip"
                )
            }
        }
    }

    override fun onCleared() {
        ivyContext.onCreateFileCancelled = null
        pendingBackup?.wipe()
        pendingBackup = null
        super.onCleared()
    }

    private fun switchTheme() {
        viewModelScope.launch {
            settingsAct.getSettingsWithNextTheme().run {
                updateSettingsAct(this)
                ivyContext.switchTheme(this.theme)
                currentTheme.value = this.theme
            }
        }
    }

    /** Only called after the user authenticated (see SettingsScreen). */
    private fun setLockApp(lock: Boolean) {
        lockApp.value = lock
        sharedPrefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, lock)
        hideInRecents.value = sharedPrefs.hideInRecents() // its default follows the lock
        // The widget hides amounts while the lock is on (shown card reminders: see RootViewModel).
        refreshWidget(WalletBalanceWidgetReceiver::class.java)
    }

    private fun setShowNotifications(notificationsShow: Boolean) {
        showNotifications.value = notificationsShow

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.SHOW_NOTIFICATIONS, notificationsShow)
        }
    }

    private fun setHideCurrentBalance(hideBalance: Boolean) {
        hideCurrentBalance.value = hideBalance

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, hideBalance)
            refreshWidget(WalletBalanceWidgetReceiver::class.java) // the widget follows "Hide balance"
        }
    }

    private fun setHideIncome(isHideIncome: Boolean) {
        hideIncome.value = isHideIncome

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.HIDE_INCOME, isHideIncome)
        }
    }

    private fun setTransfersAsIncomeExpense(setTransfersAsIncomeExpense: Boolean) {
        treatTransfersAsIncomeExpense.value = setTransfersAsIncomeExpense

        viewModelScope.launch {
            sharedPrefs.putBoolean(
                SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE,
                treatTransfersAsIncomeExpense.value
            )
        }
    }

    private fun setStartDateOfMonth(startDate: Int) {
        viewModelScope.launch {
            when (val res = updateStartDayOfMonthAct(startDate)) {
                is Res.Err -> {}
                is Res.Ok -> {
                    startDateOfMonth.intValue = res.data
                }
            }
        }
    }

    private fun deleteCloudUserData() {
        viewModelScope.launch {
            cloudLogout()
        }
    }

    private fun cloudLogout() {
        viewModelScope.launch {
            logoutLogic.cloudLogout()
        }
    }

    private fun deleteAllUserData() {
        viewModelScope.launch {
            logout()
        }
    }

    private fun logout() {
        viewModelScope.launch {
            try {
                logoutLogic.logout()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Deleting all data failed")
                // Unfinished: the wipe screen covers the app and offers Try again. Otherwise nothing was erased.
                if (logoutLogic.state.value == null) toaster.show(R.string.delete_failed)
            } finally {
                refreshWidget(WalletBalanceWidgetReceiver::class.java)
            }
        }
    }

    private fun switchLanguage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS)
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.data = Uri.fromParts("package", context.packageName, null)
            context.applicationContext.startActivity(intent)
        }
    }
}
