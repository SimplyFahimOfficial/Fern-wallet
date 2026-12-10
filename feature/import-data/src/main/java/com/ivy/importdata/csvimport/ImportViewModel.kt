package com.ivy.importdata.csvimport

import android.content.Context
import android.net.Uri
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.base.Toaster
import com.ivy.base.resource.ResourceProvider
import com.ivy.frp.test.TestIdlingResource
import com.ivy.ui.R
import com.ivy.legacy.domain.deprecated.logic.csv.CSVImporter
import com.ivy.legacy.domain.deprecated.logic.csv.model.ImportType
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.legacy.utils.asLiveData
import com.ivy.base.legacy.getFileName
import com.ivy.base.legacy.refreshWidget
import com.ivy.widget.balance.WalletBalanceWidgetReceiver
import com.ivy.navigation.ImportScreen
import com.ivy.navigation.Navigation
import com.ivy.onboarding.viewmodel.OnboardingViewModel
import com.ivy.wallet.domain.deprecated.logic.csv.CSVMapper
import com.ivy.wallet.domain.deprecated.logic.csv.CSVNormalizer
import com.ivy.data.file.FileSystem
import com.ivy.data.backup.ImportResult
import com.ivy.data.transfer.OrphanTransferChoice
import com.ivy.data.transfer.OrphanTransfers
import com.ivy.legacy.utils.toSummary
import com.ivy.ui.transfers.OrphanTransfersSummary
import kotlinx.coroutines.CompletableDeferred
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class ImportViewModel @Inject constructor(
    private val ivyContext: com.ivy.legacy.IvyWalletCtx,
    private val nav: Navigation,
    private val fileReader: FileSystem,
    private val csvNormalizer: CSVNormalizer,
    private val csvMapper: CSVMapper,
    private val csvImporter: CSVImporter,
    private val backupDataUseCase: BackupDataUseCase,
    private val toaster: Toaster,
    private val resourceProvider: ResourceProvider,
) : ViewModel() {
    private val _importStep = MutableLiveData<ImportStep>()
    val importStep = _importStep.asLiveData()

    private val _importType = MutableLiveData<ImportType>()
    val importType = _importType.asLiveData()

    private val _importProgressPercent = MutableLiveData<Int>()
    val importProgressPercent = _importProgressPercent.asLiveData()

    private val _importResult = MutableLiveData<ImportResult>()
    val importResult = _importResult.asLiveData()

    // Set while a backup import waits for the answer about transfers to a missing account. Main thread only.
    private val _orphanQuestion = MutableLiveData<OrphanQuestion?>(null)
    val orphanQuestion = _orphanQuestion.asLiveData()

    // One import at a time: a second pick while one runs is ignored.
    private var importJob: Job? = null

    fun start(screen: ImportScreen) {
        nav.onBackPressed[screen] = {
            when (importStep.value) {
                ImportStep.IMPORT_FROM -> false
                ImportStep.INSTRUCTIONS -> {
                    _importStep.value = ImportStep.IMPORT_FROM
                    true
                }

                ImportStep.LOADING -> {
                    // do nothing, disable back
                    true
                }

                ImportStep.RESULT -> {
                    _importStep.value = ImportStep.IMPORT_FROM
                    true
                }

                null -> false
            }
        }
    }

    @ExperimentalStdlibApi
    fun uploadFile(context: Context) {
        val importType = importType.value ?: return

        ivyContext.openFile { fileUri ->
            if (importJob?.isActive == true) return@openFile
            importJob = viewModelScope.launch {
                TestIdlingResource.increment()

                _importStep.value = ImportStep.LOADING

                _importResult.value = if (hasCSVExtension(context, fileUri)) {
                    restoreCSVFile(fileUri = fileUri, importType = importType)
                } else {
                    backupDataUseCase.importBackupFile(
                        backupFileUri = fileUri,
                        orphanFallbackTitle = resourceProvider.getString(R.string.orphan_transfer_title),
                        chooseOrphanTransfers = ::askAboutOrphanTransfers,
                    ) { progressPercent ->
                        com.ivy.legacy.utils.uiThread {
                            _importProgressPercent.value =
                                (progressPercent * 100).roundToInt()
                        }
                    }
                }

                _importStep.value = ImportStep.RESULT
                // The widget shows the restored wallet, not the one before it (PERF-09).
                refreshWidget(WalletBalanceWidgetReceiver::class.java)

                TestIdlingResource.decrement()
            }
        }
    }

    @ExperimentalStdlibApi
    private suspend fun restoreCSVFile(fileUri: Uri, importType: ImportType): ImportResult {
        return com.ivy.legacy.utils.ioThread {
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
                    ImportType.IVY -> Charsets.UTF_16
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
                            com.ivy.legacy.utils.uiThread {
                                _importProgressPercent.value =
                                    (progressPercent * 100).roundToInt()
                            }
                        }
                    )
                } ?: return@ioThread nothingImported

                if (result.failedRows.isNotEmpty()) {
                    Timber.e("Import failed rows: ${result.failedRows}")
                }

                result
            } catch (e: Exception) {
                Timber.e(e)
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
            val restored = backupDataUseCase.undoLastImport()
            if (restored) {
                refreshWidget(WalletBalanceWidgetReceiver::class.java)
                toaster.show(R.string.undo_import_done)
                finish(screen, onboardingViewModel)
            } else {
                toaster.show(R.string.undo_import_failed)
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
    ): Boolean = com.ivy.legacy.utils.ioThread {
        val fileName = context.getFileName(fileUri)
        fileName?.endsWith(suffix = ".csv", ignoreCase = true) ?: false
    }
}
