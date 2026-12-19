package com.fernwallet.importdata.csv

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fernwallet.importdata.csv.domain.CSVImporterV2
import com.fernwallet.importdata.csv.domain.SAMPLE_SIZE
import com.fernwallet.importdata.csv.domain.amountNeedsConvention
import com.fernwallet.importdata.csv.domain.decimalSeparatorOf
import com.fernwallet.importdata.csv.domain.parseAccount
import com.fernwallet.importdata.csv.domain.parseAccountCurrency
import com.fernwallet.importdata.csv.domain.parseAmount
import com.fernwallet.importdata.csv.domain.parseCategory
import com.fernwallet.importdata.csv.domain.parseDate
import com.fernwallet.importdata.csv.domain.parseDescription
import com.fernwallet.importdata.csv.domain.parseStatus
import com.fernwallet.importdata.csv.domain.parseTitle
import com.fernwallet.importdata.csv.domain.parseToAccount
import com.fernwallet.importdata.csv.domain.parseToAccountCurrency
import com.fernwallet.importdata.csv.domain.parseTransactionType
import com.fernwallet.importdata.csv.domain.select
import com.fernwallet.navigation.Navigation
import com.fernwallet.data.file.FileSystem
import com.opencsv.CSVParserBuilder
import com.opencsv.CSVReaderBuilder
import com.opencsv.validators.LineValidator
import com.opencsv.validators.RowValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.StringReader
import java.nio.charset.Charset
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class CSVViewModel @Inject constructor(
    private val fileReader: FileSystem,
    private val csvImporter: CSVImporterV2,
    private val nav: Navigation,
) : ViewModel() {

    private var columns by mutableStateOf<CSVRow?>(null)
    private var csv by mutableStateOf<ImmutableList<CSVRow>?>(null)

    // region Important fields
    private var amount by mutableStateOf(
        ColumnMapping(
            fernColumn = "Amount",
            helpInfo = "The amount of the transactions, a positive number. Negative numbers will be made positive.",
            name = "",
            index = -1,
            metadata = 1,
            required = true,
        )
    )
    private var type by mutableStateOf(
        ColumnMapping(
            fernColumn = "Transaction Type",
            helpInfo = """
                Select the column that determines the transaction type.
                The type of the transaction. Can be Income, Expense or a Transfer.
                If the type is determined by the transaction's amount -> simply select the
                amount column and we'll do our best to match it automatically.
            """.trimIndent(),
            name = "",
            index = -1,
            required = true,
            metadata = TrnTypeMetadata(
                income = "",
                expense = "",
                transfer = null,
            )
        )
    )
    private var date by mutableStateOf(
        ColumnMapping(
            fernColumn = "Date",
            helpInfo = """
                The date of the transaction. To help us parse it just tell us
                whether the Date or the Month comes first.
            """.trimIndent(),
            name = "",
            index = -1,
            required = true,
            metadata = DateMetadata.DateFirst
        )
    )
    private var account by mutableStateOf(
        ColumnMapping(
            fernColumn = "Account",
            helpInfo = """
                The account of the transaction.
            """.trimIndent(),
            name = "",
            index = -1,
            required = true,
            metadata = Unit,
        )
    )
    private var accountCurrency by mutableStateOf(
        ColumnMapping(
            fernColumn = "Account Currency",
            helpInfo = """
                The currency of the account that made the transaction.
                In Fern Wallet, transactions don't have a currency but inherit
                the ones from their account.
            """.trimIndent(),
            name = "",
            index = -1,
            required = false,
            metadata = Unit,
        )
    )
    // endregion

    // region Transfer fields
    private var toAccount by mutableStateOf(
        ColumnMapping(
            fernColumn = "To Account",
            helpInfo = """
                The account receiving the transfer.
                If you skip it, transfers won't be imported.
            """.trimIndent(),
            name = "",
            index = -1,
            required = false,
            metadata = Unit,
        )
    )
    private var toAccountCurrency by mutableStateOf(
        ColumnMapping(
            fernColumn = "To Account Currency",
            helpInfo = """
                The currency of the account that receives the transfer.
                Skip it if there's no such.
            """.trimIndent(),
            name = "",
            index = -1,
            required = false,
            metadata = Unit,
        )
    )
    private var toAmount by mutableStateOf(
        ColumnMapping(
            fernColumn = "To Amount",
            helpInfo = """
                The amount that the "To Account" will receive".
                Skip it if there's no such.
            """.trimIndent(),
            name = "",
            index = -1,
            required = false,
            metadata = 1,
        )
    )
    // endregion

    // region Optional fields
    private var category by mutableStateOf(
        ColumnMapping(
            fernColumn = "Category",
            helpInfo = """
                The category of the transaction.
            """.trimIndent(),
            name = "",
            index = -1,
            required = false,
            metadata = Unit,
        )
    )
    private var title by mutableStateOf(
        ColumnMapping(
            fernColumn = "Title",
            helpInfo = """
                The title of the transaction.
            """.trimIndent(),
            name = "",
            index = -1,
            required = false,
            metadata = Unit,
        )
    )
    private var description by mutableStateOf(
        ColumnMapping(
            fernColumn = "Description",
            helpInfo = """
                The description of the transaction.
            """.trimIndent(),
            name = "",
            index = -1,
            required = false,
            metadata = Unit,
        )
    )
    // endregion

    internal var uiState by mutableStateOf<UIState>(UIState.Idle)
        private set

    @Composable
    fun uiState(): CSVState {
        val sampleCSV = remember(csv) {
            // drop the header
            csv?.drop(1)?.take(SAMPLE_SIZE)
        }

        val important = importantFields(sampleCSV)
        return CSVState(
            uiState = uiState,
            columns = columns,
            csv = csv,
            important = important,
            transfer = transferFields(sampleCSV),
            optional = optionalFields(sampleCSV),
            continueEnabled = continueEnabled(important = important)
        )
    }

    @Composable
    private fun continueEnabled(important: ImportantFields?): Boolean {
        return important != null && important.accountStatus.success &&
            important.amountStatus.success &&
            important.typeStatus.success &&
            important.dateStatus.success
    }

    @Composable
    private fun importantFields(sampleCSV: List<CSVRow>?): ImportantFields? {
        return produceState<ImportantFields?>(
            initialValue = null,
            sampleCSV,
            amount,
            type,
            date,
            account,
            accountCurrency,
            toAmount,
        ) {
            val result = withContext(Dispatchers.Default) {
                if (sampleCSV != null) {
                    ImportantFields(
                        amount = amount,
                        amountStatus = amountStatus(sampleCSV, amount),
                        type = type,
                        typeStatus = sampleCSV.parseStatus(type, ::parseTransactionType),
                        date = date,
                        dateStatus = sampleCSV.parseStatus(date, ::parseDate),
                        account = account,
                        accountStatus = sampleCSV.parseStatus(account, ::parseAccount),
                        accountCurrency = accountCurrency,
                        accountCurrencyStatus = sampleCSV.parseStatus(
                            accountCurrency,
                            ::parseAccountCurrency
                        ),
                    )
                } else {
                    null
                }
            }
            value = result
        }.value
    }

    // The whole file decides, as in the import (CSVImporterV2.prepare), not only the sample shown.
    internal fun fileDecimalSeparator(): Char? = csv?.drop(1)?.decimalSeparatorOf(amount, toAmount)

    /**
     * The preview of an amount column: each value as the import reads it. A value only the file's convention could
     * read, in a file that shows none, is listed as such instead of failing the column: the import then lists that row
     * with the reason, and the column's other rows can still be imported.
     */
    internal fun amountStatus(sample: List<CSVRow>, mapping: ColumnMapping<Int>): MappingStatus {
        val decimalSeparator = fileDecimalSeparator()
        return sample.parseStatus(mapping) { value, multiplier ->
            parseAmount(value, multiplier, decimalSeparator)?.toString()
                ?: value.trim().takeIf { amountNeedsConvention(it, decimalSeparator) }
                    ?.let { "$it: is ',' or '.' the decimal separator?" }
        }
    }

    @Composable
    private fun transferFields(sampleCSV: List<CSVRow>?): TransferFields? {
        return produceState<TransferFields?>(
            initialValue = null,
            sampleCSV,
            toAccount,
            toAccountCurrency,
            toAmount,
            amount,
        ) {
            val result = withContext(Dispatchers.Default) {
                if (sampleCSV != null) {
                    TransferFields(
                        toAccount = toAccount,
                        toAccountStatus = sampleCSV.parseStatus(toAccount, ::parseToAccount),
                        toAccountCurrency = toAccountCurrency,
                        toAccountCurrencyStatus = sampleCSV.parseStatus(
                            toAccountCurrency,
                            ::parseToAccountCurrency
                        ),
                        toAmount = toAmount,
                        toAmountStatus = amountStatus(sampleCSV, toAmount)
                    )
                } else {
                    null
                }
            }
            value = result
        }.value
    }

    @Composable
    private fun optionalFields(sampleCSV: List<CSVRow>?): OptionalFields? {
        return produceState<OptionalFields?>(
            initialValue = null,
            sampleCSV,
            category,
            title,
            description,
        ) {
            val result = withContext(Dispatchers.Default) {
                if (sampleCSV != null) {
                    OptionalFields(
                        category = category,
                        categoryStatus = sampleCSV.parseStatus(category, ::parseCategory),
                        title = title,
                        titleStatus = sampleCSV.parseStatus(title, ::parseTitle),
                        description = description,
                        descriptionStatus = sampleCSV.parseStatus(description, ::parseDescription),
                    )
                } else {
                    null
                }
            }
            value = result
        }.value
    }

    private suspend fun handleEvent(event: CSVEvent) {
        when (event) {
            is CSVEvent.FilePicked -> handleFilePicked(event)
            is CSVEvent.AmountMultiplier -> {
                amount = amount.copy(
                    metadata = event.multiplier,
                )
            }

            is CSVEvent.DataMetaChange -> {
                date = date.copy(
                    metadata = event.meta
                )
            }

            is CSVEvent.MapAccount -> {
                account = account.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.MapAccountCurrency -> {
                accountCurrency = accountCurrency.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.MapAmount -> {
                amount = amount.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.MapDate -> {
                date = date.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.MapType -> {
                type = type.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.TypeMetaChange -> {
                type = type.copy(
                    metadata = event.meta
                )
            }

            is CSVEvent.MapCategory -> {
                category = category.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.MapDescription -> {
                description = description.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.MapTitle -> {
                title = title.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.MapToAccount -> {
                toAccount = toAccount.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.MapToAccountCurrency -> {
                toAccountCurrency = toAccountCurrency.copy(
                    index = event.index,
                    name = event.name
                )
            }

            CSVEvent.Continue -> handleContinue()
            is CSVEvent.MapToAmount -> {
                toAmount = toAmount.copy(
                    index = event.index,
                    name = event.name
                )
            }

            is CSVEvent.ToAmountMetaChange -> {
                toAmount = toAmount.copy(
                    metadata = event.multiplier
                )
            }

            CSVEvent.ResetState -> {
                uiState = UIState.Idle
            }

            is CSVEvent.ToggleRow -> handleToggleRow(event.line)
            CSVEvent.ConfirmImport -> handleConfirm()
            CSVEvent.BackToMapping -> uiState = UIState.Idle
            CSVEvent.CancelImport -> resetState()

            is CSVEvent.FinishImport -> {
                handleFinishImport(event)
            }
        }
    }

    // region Import CSV
    private suspend fun handleFilePicked(event: CSVEvent.FilePicked): Unit =
        withContext(Dispatchers.IO) {
            importCSV(uri = event.uri, normalizeCSV = false)
            if (columns?.values?.size?.let { it < 3 } == true) {
                importCSV(uri = event.uri, normalizeCSV = true)
            }
            csv = csv?.map { row ->
                row.copy(values = row.values.map { it.trim() })
            }?.toImmutableList()
        }

    private fun importCSV(uri: Uri, normalizeCSV: Boolean): Unit = try {
        csv = processFile(uri, normalizeCSV = normalizeCSV)?.toImmutableList()
        columns = csv?.firstOrNull()
    } catch (e: Exception) {
        // The class only: an exception message can quote the file's content.
        Timber.e("CSV could not be read: ${e.javaClass.simpleName}")
    }

    private fun processFile(
        uri: Uri,
        normalizeCSV: Boolean = false,
        charset: Charset = Charsets.UTF_8
    ): List<CSVRow>? {
        return try {
            val fileContent = fileReader.read(uri, charset).getOrNull() ?: return null
            parseCSV(fileContent, normalizeCSV).takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            if (charset != Charsets.UTF_16) {
                return processFile(uri, normalizeCSV, charset = Charsets.UTF_16)
            }
            null
        }
    }

    // [normalizeCSV]: the file is separated by ';'. Fields keep their commas: there a comma is usually the
    // decimal separator ("12,50").
    private fun parseCSV(csv: String, normalizeCSV: Boolean): List<CSVRow> {
        val csvReader = CSVReaderBuilder(StringReader(csv))
            .withCSVParser(CSVParserBuilder().withSeparator(if (normalizeCSV) ';' else ',').build())
            .withLineValidator(object : LineValidator {
                override fun isValid(line: String?): Boolean {
                    return true
                }

                override fun validate(line: String?) {
                    // do nothing
                }
            })
            .withRowValidator(object : RowValidator {
                override fun isValid(row: Array<out String>?): Boolean {
                    return true
                }

                override fun validate(row: Array<out String>?) {
                    // do nothing
                }
            })
            .build()

        return buildList {
            while (true) {
                val line = csvReader.linesRead.toInt() + 1
                val values = csvReader.readNext() ?: break
                add(CSVRow(values.toList(), line))
            }
        }
    }
    // endregion

    /** Prepares the import and shows it for review. Doesn't write anything. */
    private suspend fun handleContinue() {
        // A repeated Continue must not replace a review the user is already working on.
        if (uiState != UIState.Idle) return
        val csv = this.csv ?: return
        val emptyStatus = MappingStatus(emptyList(), false)

        withContext(Dispatchers.IO) {
            val plan = csvImporter.prepare(
                csv = csv,
                importantFields = ImportantFields(
                    amount = amount,
                    date = date,
                    type = type,
                    account = account,
                    accountCurrency = accountCurrency,
                    amountStatus = emptyStatus,
                    dateStatus = emptyStatus,
                    accountStatus = emptyStatus,
                    typeStatus = emptyStatus,
                    accountCurrencyStatus = emptyStatus,
                ),
                transferFields = TransferFields(
                    toAccount = toAccount,
                    toAccountCurrency = toAccountCurrency,
                    toAmount = toAmount,
                    toAmountStatus = emptyStatus,
                    toAccountStatus = emptyStatus,
                    toAccountCurrencyStatus = emptyStatus,
                ),
                optionalFields = OptionalFields(
                    category = category,
                    title = title,
                    description = description,
                    categoryStatus = emptyStatus,
                    titleStatus = emptyStatus,
                    descriptionStatus = emptyStatus,
                ),
                onProgress = { progressPercent ->
                    uiState = UIState.Processing((progressPercent * 100).roundToInt())
                }
            )
            uiState = UIState.Review(plan = plan, excludedLines = emptySet(), error = null)
        }
    }

    private fun handleToggleRow(line: Int) {
        val review = uiState as? UIState.Review ?: return
        val excluded = review.excludedLines
        uiState = review.copy(excludedLines = if (line in excluded) excluded - line else excluded + line)
    }

    private suspend fun handleConfirm() {
        // Events are handled one at a time and the state leaves Review right away, so a second
        // tap on Confirm finds no review and does nothing.
        val review = uiState as? UIState.Review ?: return
        if (review.plan.select(review.excludedLines).rows.isEmpty()) return
        uiState = UIState.Processing(0)
        uiState = try {
            val result = withContext(Dispatchers.IO) {
                csvImporter.commit(review.plan, review.excludedLines) { progressPercent ->
                    uiState = UIState.Processing((progressPercent * 100).roundToInt())
                }
            }
            UIState.Result(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e("CSV import failed while saving; nothing was changed: ${e.javaClass.simpleName}")
            review.copy(error = "Couldn't save the import. Your wallet is unchanged, you can try again.")
        }
    }

    private fun handleFinishImport(event: CSVEvent.FinishImport) {
        if (event.launchedFromOnboarding) {
            val importSuccess = (uiState as? UIState.Result)?.importResult
                ?.transactionsImported?.let { it > 0 } ?: false
            event.onboardingViewModel.importFinished(
                success = importSuccess
            )
            nav.back()
        }

        nav.back()
        resetState()
    }

    private fun resetState() {
        uiState = UIState.Idle
        csv = null
        columns = null
    }

    // region Boiler-plate
    private val events = MutableSharedFlow<CSVEvent>(replay = 0)

    init {
        viewModelScope.launch {
            events.collect {
                handleEvent(it)
            }
        }
    }

    fun onEvent(event: CSVEvent) {
        viewModelScope.launch {
            events.emit(event)
        }
    }
    // endregion
}
