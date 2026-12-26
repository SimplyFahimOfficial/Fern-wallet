package com.fernwallet.importdata.csvimport

import android.content.Context
import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.Toaster
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.getFileName
import com.fernwallet.base.resource.ResourceProvider
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.data.backup.ImportFailure
import com.fernwallet.data.backup.ImportResult
import com.fernwallet.data.datasource.AppearanceDataSource
import com.fernwallet.data.file.FileSystem
import com.fernwallet.data.transfer.OrphanTransferChoice
import com.fernwallet.data.transfer.OrphanTransfers
import com.fernwallet.design.system.appearance.decodeAppearance
import com.fernwallet.frp.test.TestIdlingResource
import com.fernwallet.legacy.domain.deprecated.logic.csv.CSVImporter
import com.fernwallet.legacy.domain.deprecated.logic.csv.model.ImportType
import com.fernwallet.legacy.utils.asLiveData
import com.fernwallet.legacy.utils.toSummary
import com.fernwallet.navigation.ImportScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.onboarding.viewmodel.OnboardingViewModel
import com.fernwallet.ui.R
import com.fernwallet.ui.transfers.OrphanTransfersSummary
import com.fernwallet.wallet.domain.deprecated.logic.csv.CSVMapper
import com.fernwallet.wallet.domain.deprecated.logic.csv.CSVNormalizer
import com.fernwallet.wallet.domain.deprecated.logic.notification.PlannedPaymentActions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class ImportViewModel @Inject constructor(
    private val fernContext: com.fernwallet.legacy.FernWalletCtx,
    private val nav: Navigation,
    private val fileReader: FileSystem,
    private val csvNormalizer: CSVNormalizer,
    private val csvMapper: CSVMapper,
    private val csvImporter: CSVImporter,
    private val backupDataUseCase: BackupDataUseCase,
    private val plannedPayments: PlannedPaymentActions,
    private val toaster: Toaster,
    private val resourceProvider: ResourceProvider,
    private val appearanceDataSource: AppearanceDataSource,
    private val sharedPrefs: SharedPrefs,
) : ViewModel() {
    private val _importStep = MutableLiveData<ImportStep>()
    val importStep = _importStep.asLiveData()

    private val _importType = MutableLiveData<ImportType>()
    val importType = _importType.asLiveData()

    private val _importProgressPercent = MutableLiveData<Int>()
    val importProgressPercent = _importProgressPercent.asLiveData()

    private val _restoredBackup = MutableLiveData(false)
    val restoredBackup: LiveData<Boolean> = _restoredBackup

    private val _importResult = MutableLiveData<ImportResult>()
    val importResult = _importResult.asLiveData()

    // Set while a backup import waits for the answer about transfers to a missing account. Main thread only.
    private val _orphanQuestion = MutableLiveData<OrphanQuestion?>(null)
    val orphanQuestion = _orphanQuestion.asLiveData()

    // Set while a password protected backup waits for its password. Main thread only.
    private val _passwordPrompt = MutableLiveData<PasswordPrompt?>(null)
    val passwordPrompt = _passwordPrompt.asLiveData()

    // One import at a time: a second pick while one runs is ignored.
    private var importJob: Job? = null

    /** [wrong]: the password tried before didn't work (or the file is damaged: the app can't tell which). */
    class PasswordPrompt(val file: Uri, val wrong: Boolean)

    fun onBackStep() {
        when (importStep.value) {
            ImportStep.INSTRUCTIONS, ImportStep.RESULT -> _importStep.value = ImportStep.IMPORT_FROM
            // Loading: back is disabled until the import finishes.
            else -> Unit
        }
    }

    @ExperimentalStdlibApi
    fun uploadFile(context: Context) {
        val importType = importType.value ?: return

        fernContext.openFile { fileUri -> startImport(context, fileUri, importType, password = null) }
    }

    /** The password for the file the prompt is about; wiped once the attempt is over. */
    @ExperimentalStdlibApi
    fun submitPassword(context: Context, password: CharArray) {
        val prompt = _passwordPrompt.value
        val importType = importType.value
        if (prompt == null || importType == null) {
            password.fill('\u0000')
            return
        }
        _passwordPrompt.value = null
        startImport(context, prompt.file, importType, password)
    }

    /** Stays on the instructions: nothing was read and nothing changed. */
    fun cancelPassword() {
        _passwordPrompt.value = null
    }

    @ExperimentalStdlibApi
    private fun startImport(context: Context, fileUri: Uri, importType: ImportType, password: CharArray?) {
        if (importJob?.isActive == true) {
            password?.fill('\u0000')
            return
        }
        importJob = viewModelScope.launch {
            TestIdlingResource.increment()
            try {
                _importStep.value = ImportStep.LOADING

                val isCsv = hasCSVExtension(context, fileUri)
                _restoredBackup.value = !isCsv
                val result = if (isCsv) {
                    restoreCSVFile(fileUri = fileUri, importType = importType)
                } else {
                    backupDataUseCase.importBackupFile(
                        backupFileUri = fileUri,
                        orphanFallbackTitle = resourceProvider.getString(R.string.orphan_transfer_title),
                        chooseOrphanTransfers = ::askAboutOrphanTransfers,
                        password = password,
                    ) { progressPercent ->
                        com.fernwallet.legacy.utils.uiThread {
                            _importProgressPercent.value =
                                (progressPercent * 100).roundToInt()
                        }
                    }.also {
                        if (it.failure == null) {
                            plannedPayments.refresh() // FIN-04: restored rules continue
                            applyRestoredPreferences()
                        }
                    }
                }

                val needsPassword = result.failure == ImportFailure.PASSWORD_REQUIRED ||
                    result.failure == ImportFailure.WRONG_PASSWORD_OR_CORRUPTED
                if (needsPassword) {
                    // Ask again, here, instead of ending on a failure screen: nothing was changed.
                    _passwordPrompt.value = PasswordPrompt(
                        fileUri,
                        wrong = result.failure == ImportFailure.WRONG_PASSWORD_OR_CORRUPTED,
                    )
                    _importStep.value = ImportStep.INSTRUCTIONS
                } else {
                    _importResult.value = result
                    _importStep.value = ImportStep.RESULT
                }
            } finally {
                password?.fill('\u0000')
                TestIdlingResource.decrement()
            }
        }
    }

    /** The restored appearance and start day of the month apply now, not at the next start. */
    private suspend fun applyRestoredPreferences() {
        fernContext.appearance = decodeAppearance(appearanceDataSource.get())
        fernContext.initStartDayOfMonthInMemory(sharedPrefs = sharedPrefs)
    }

    @ExperimentalStdlibApi
    private suspend fun restoreCSVFile(fileUri: Uri, importType: ImportType): ImportResult {
        return com.fernwallet.legacy.utils.ioThread {
            val token = backupDataUseCase.importToken()
            val nothingImported = ImportResult(
                rowsFound = 0,
                transactionsImported = 0,
                accountsImported = 0,
                categoriesImported = 0,
                failedRows = persistentListOf()
            )
            val rawCSV = fileReader.read(
                uri = fileUri,
                charset = when (importType) {
                    ImportType.FERN -> Charsets.UTF_16
                    else -> Charsets.UTF_8
                }
            ).getOrNull()
            if (rawCSV.isNullOrBlank()) return@ioThread nothingImported

            val normalizedCSV = csvNormalizer.normalize(
                rawCSV = rawCSV,
                importType = importType
            )

            val mapping = csvMapper.mapping(
                type = importType,
                headerRow = normalizedCSV.split("\n").getOrNull(0)
            )

            return@ioThread try {
                // Refused if "Delete all data" ran while the file was read: it would refill the erased wallet.
                val result = backupDataUseCase.csvImport(token) {
                    csvImporter.import(
                        csv = normalizedCSV,
                        rowMapping = mapping,
                        onProgress = { progressPercent ->
                            com.fernwallet.legacy.utils.uiThread {
                                _importProgressPercent.value =
                                    (progressPercent * 100).roundToInt()
                            }
                        }
                    )
                } ?: return@ioThread nothingImported

                if (result.failedRows.isNotEmpty()) {
                    // Only the count: the rows are the user's financial data and stay in the result screen.
                    Timber.e("Import: ${result.failedRows.size} rows could not be imported")
                }

                result
            } catch (e: Exception) {
                // The class only: an exception message can quote the cell that caused it.
                Timber.e("Import failed: ${e.javaClass.simpleName}")
                ImportResult(
                    rowsFound = 0,
                    transactionsImported = 0,
                    accountsImported = 0,
                    categoriesImported = 0,
                    failedRows = persistentListOf()
                )
            }
        }
    }

    /**
     * Nothing is written while this waits; a null answer (cancel) imports nothing. Each question owns
     * its answer, and only clears itself, so a cancelled or finished import can't strand another one.
     */
    private suspend fun askAboutOrphanTransfers(orphans: OrphanTransfers): OrphanTransferChoice? =
        withContext(Dispatchers.Main) {
            val question = OrphanQuestion(orphans.toSummary(), CompletableDeferred())
            _orphanQuestion.value = question
            try {
                question.answer.await()
            } finally {
                if (_orphanQuestion.value === question) _orphanQuestion.value = null
            }
        }

    /** [keep] null: the user cancelled the import. */
    fun answerOrphanTransfers(keep: Boolean?) {
        _orphanQuestion.value?.answer?.complete(
            keep?.let { if (it) OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS else OrphanTransferChoice.DELETE }
        )
    }

    class OrphanQuestion(
        val summary: OrphanTransfersSummary,
        val answer: CompletableDeferred<OrphanTransferChoice?>,
    )

    fun setImportType(importType: ImportType) {
        _importType.value = importType
        _importStep.value = ImportStep.INSTRUCTIONS
    }

    fun skip(
        screen: ImportScreen,
        onboardingViewModel: OnboardingViewModel
    ) {
        if (screen.launchedFromOnboarding) {
            onboardingViewModel.importSkip()
        }

        nav.back()
        resetState()
    }

    fun finish(
        screen: ImportScreen,
        onboardingViewModel: OnboardingViewModel
    ) {
        if (screen.launchedFromOnboarding) {
            val importSuccess = importResult.value?.transactionsImported?.let { it > 0 } ?: false
            onboardingViewModel.importFinished(
                success = importSuccess
            )
        }

        nav.back()
        resetState()
    }

    /** Puts the wallet back as it was before the import that was just shown. */
    fun undoImport(
        screen: ImportScreen,
        onboardingViewModel: OnboardingViewModel
    ) {
        viewModelScope.launch {
            _importStep.value = ImportStep.LOADING
            _importProgressPercent.value = 0
            val report = backupDataUseCase.undoLastImportReporting()
            if (report != null) {
                plannedPayments.refresh()
                applyRestoredPreferences()
                // Budgets as they were before the import, listing categories the data doesn't have: said, not hidden.
                val orphaned = report.budgetsMissingCategories.filter { it.noCategoryLeft }
                if (orphaned.isEmpty()) {
                    toaster.show(R.string.undo_import_done)
                } else {
                    toaster.show(
                        resourceProvider.getString(
                            R.string.undo_import_budgets_no_category,
                            orphaned.joinToString { it.budgetName },
                        )
                    )
                }
                finish(screen, onboardingViewModel)
            } else {
                toaster.error(R.string.undo_import_failed)
                _importStep.value = ImportStep.RESULT
            }
        }
    }

    private fun resetState() {
        _importStep.value = ImportStep.IMPORT_FROM
    }

    private suspend fun hasCSVExtension(
        context: Context,
        fileUri: Uri
    ): Boolean = com.fernwallet.legacy.utils.ioThread {
        val fileName = context.getFileName(fileUri)
        fileName?.endsWith(suffix = ".csv", ignoreCase = true) ?: false
    }
}
