package com.fernwallet.domain.usecase.csv

import android.net.Uri
import arrow.core.Either
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.data.file.FileSystem
import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.Expense
import com.fernwallet.data.model.Tag
import com.fernwallet.data.model.primitive.AssociationId
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.Transfer
import com.fernwallet.data.model.primitive.NonNegativeDouble
import com.fernwallet.data.model.primitive.toNonNegative
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.TransactionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.apache.commons.text.StringEscapeUtils
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.experimental.ExperimentalTypeInference

class ExportCsvUseCase @Inject constructor(
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
    private val dispatchers: DispatchersProvider,
    private val fileSystem: FileSystem,
    private val timeConverter: TimeConverter,
    private val tagRepository: TagRepository,
) {

    suspend fun exportToFile(
        outputFile: Uri,
        exportScope: suspend TransactionRepository.() -> List<Transaction> = {
            transactionRepository.findAll()
        }
    ): Either<FileSystem.Failure, Unit> = withContext(dispatchers.io) {
        val writeCsv = try {
            csvWriter(exportScope)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext Either.Left(FileSystem.Failure.IO(e))
        }
        fileSystem.writeToFile(outputFile) { writeCsv(it) }
    }

    suspend fun exportCsv(
        exportScope: suspend TransactionRepository.() -> List<Transaction>
    ): String = withContext(dispatchers.io) {
        val writeCsv = csvWriter(exportScope)
        buildString { writeCsv(this) }
    }

    /** Loads everything the export needs, then writes it row by row, so no file-sized String is built. */
    private suspend fun csvWriter(
        exportScope: suspend TransactionRepository.() -> List<Transaction>
    ): (Appendable) -> Unit {
        val transactions = transactionRepository.exportScope()
        val accountsMap = accountRepository.findAll().associateBy(Account::id)
        val categoriesMap = categoryRepository.findAll().associateBy(Category::id)
        val tagsMap = tagRepository.findAll().associateBy(Tag::id)
        val tagAssociations = tagRepository.findByAllTagsForAssociations()

        return { out ->
            out.append(FernCsvRow.Columns.joinToString(separator = CSV_SEPARATOR))
            out.append(NEWLINE)
            for (trn in transactions) {
                val tags = tagAssociations[AssociationId(trn.id.value)].orEmpty()
                    .mapNotNull { tagsMap[it.id]?.name?.value }
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString(TAG_SEPARATOR)
                out.append(
                    trn.toFernCsvRow().toCsvString(
                        accountsMap = accountsMap,
                        categoriesMap = categoriesMap,
                        tags = tags,
                    )
                )
                out.append(NEWLINE)
            }
        }
    }

    private fun FernCsvRow.toCsvString(
        accountsMap: Map<AccountId, Account>,
        categoriesMap: Map<CategoryId, Category>,
        tags: String?,
    ): String = csvRow {
        // Date
        csvAppend(date?.csvFormat(timeConverter))
        // Title
        csvAppend(title?.value)
        // Category
        csvAppend(categoriesMap[category]?.name?.value)
        // Account
        csvAppend(accountsMap[account]?.name?.value)
        // Amount
        csvAppend(amount.value.csvFormat())
        // Currency
        csvAppend(currency.code)
        // Type
        csvAppend(type.name)
        // Transfer Amount
        csvAppend(transferAmount?.value?.csvFormat())
        // Transfer Currency
        csvAppend(transferCurrency?.code)
        // To Account
        csvAppend(accountsMap[toAccountId]?.name?.value)
        // Receive Amount
        csvAppend(receiveAmount?.value?.csvFormat())
        // Receive Currency
        csvAppend(receiveCurrency?.code)
        // Description
        csvAppend(description?.value)
        // Due Date
        csvAppend(dueData?.csvFormat(timeConverter))
        // ID
        csvAppend(id.value.toString())
        // Tags
        csvAppend(tags)
    }

    @OptIn(ExperimentalTypeInference::class)
    private fun csvRow(@BuilderInference build: CsvRowScope.() -> Unit): String {
        val columns = mutableListOf<String>()
        val rowScope = object : CsvRowScope {
            override fun csvAppend(value: String?) {
                columns.add(value?.spreadsheetSafe()?.escapeCsvString() ?: "")
            }
        }
        rowScope.build()
        return columns.joinToString(separator = CSV_SEPARATOR)
    }

    // RFC 4180 quoting; backslashes are ordinary characters and are kept.
    private fun String.escapeCsvString(): String = StringEscapeUtils.escapeCsv(this)

    /**
     * Stops spreadsheets from running a cell as a formula (OWASP CSV injection): a cell that would
     * start with a formula character, after any apostrophes, gets one more apostrophe in front.
     * [unescapeSpreadsheetSafe] removes exactly that one, so a Fern import gets the value back.
     */
    private fun String.spreadsheetSafe(): String = if (FORMULA_ESCAPED.matches(this)) "'$this" else this

    private fun Transaction.toFernCsvRow(): FernCsvRow = when (this) {
        is Expense -> expenseCsvRow()
        is Income -> incomeCsvRow()
        is Transfer -> transferCsvRow()
    }

    private fun Expense.expenseCsvRow(): FernCsvRow = FernCsvRow(
        date = time.takeIf
        { settled },
        title = title,
        category = category,
        account = account,
        amount = value.amount.toNonNegative(),
        currency = value.asset,
        type = TransactionType.EXPENSE,
        transferAmount = null,
        transferCurrency = null,
        toAccountId = null,
        receiveAmount = null,
        receiveCurrency = null,
        description = description,
        dueData = time.takeIf
        { !settled },
        id = id
    )

    private fun Income.incomeCsvRow(): FernCsvRow = FernCsvRow(
        date = time.takeIf { settled },
        title = title,
        category = category,
        account = account,
        amount = value.amount.toNonNegative(),
        currency = value.asset,
        type = TransactionType.INCOME,
        transferAmount = null,
        transferCurrency = null,
        toAccountId = null,
        receiveAmount = null,
        receiveCurrency = null,
        description = description,
        dueData = time.takeIf { !settled },
        id = id
    )

    private fun Transfer.transferCsvRow(): FernCsvRow = FernCsvRow(
        date = time.takeIf { settled },
        title = title,
        category = category,
        account = fromAccount,
        amount = NonNegativeDouble.unsafe(0.0),
        currency = fromValue.asset,
        type = TransactionType.TRANSFER,
        transferAmount = fromValue.amount,
        transferCurrency = fromValue.asset,
        toAccountId = toAccount,
        receiveAmount = toValue.amount,
        receiveCurrency = toValue.asset,
        description = description,
        dueData = time.takeIf { !settled },
        id = id
    )

    private fun Instant.csvFormat(timeConverter: TimeConverter): String {
        return with(timeConverter) {
            this@csvFormat.toLocalDateTime()
        }.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
    }

    private fun Double.csvFormat(): String = DecimalFormat(NUMBER_FORMAT).apply {
        decimalFormatSymbols = DecimalFormatSymbols.getInstance(Locale.ENGLISH)
        // Every digit a Double has, so amounts aren't rounded to cents on the way out.
        maximumFractionDigits = MAX_FRACTION_DIGITS
    }.format(this)

    interface CsvRowScope {
        fun csvAppend(value: String?)
    }

    companion object {
        private const val CSV_SEPARATOR = ","
        private const val NEWLINE = "\n"
        private const val NUMBER_FORMAT = "#,##0.00"
        private const val MAX_FRACTION_DIGITS = 340
        private const val TAG_SEPARATOR = ", "
        private val FORMULA_ESCAPED = Regex("^'*[=+\\-@\t\r\n].*", RegexOption.DOT_MATCHES_ALL)

        /** Undoes [spreadsheetSafe] for a cell of a Fern CSV export. */
        fun unescapeSpreadsheetSafe(cell: String): String =
            if (cell.startsWith("'") && FORMULA_ESCAPED.matches(cell)) cell.substring(1) else cell
    }
}