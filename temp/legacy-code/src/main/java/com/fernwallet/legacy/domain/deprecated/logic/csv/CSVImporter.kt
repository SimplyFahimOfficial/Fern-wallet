package com.fernwallet.legacy.domain.deprecated.logic.csv

import androidx.compose.ui.graphics.toArgb
import arrow.core.raise.either
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.backup.CSVRow
import com.fernwallet.data.backup.ImportResult
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.design.FERN_COLOR_PICKER_COLORS_FREE
import com.fernwallet.design.l0_system.Green
import com.fernwallet.design.l0_system.FernDark
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.legacy.datamodel.toEntity
import com.fernwallet.legacy.utils.convertLocalToUTC
import com.fernwallet.legacy.utils.toLowerCaseLocal
import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.AccountSpec
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.CsvDraft
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.CsvSlot
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.RowMapping
import com.fernwallet.wallet.domain.deprecated.logic.csv.sameName
import com.fernwallet.wallet.domain.pure.util.nextOrderNum
import com.fernwallet.domain.usecase.csv.ExportCsvUseCase
import com.opencsv.CSVReaderBuilder
import com.opencsv.RFC4180Parser
import com.opencsv.validators.LineValidator
import com.opencsv.validators.RowValidator
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.StringReader
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.UUID
import javax.inject.Inject
import kotlin.math.absoluteValue
import com.fernwallet.legacy.datamodel.Account as LegacyAccount

class CSVImporter @Inject constructor(
    private val settingsDao: SettingsDao,
    private val accountDao: AccountDao,
    private val categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
    private val transactionMapper: TransactionMapper,
    private val accountRepository: AccountRepository,
    private val currencyRepository: CurrencyRepository,
    private val timeConverter: TimeConverter,
    private val transactionRunner: DbTransactionRunner,
    private val dataObserver: DataObserver,
) {

    lateinit var accounts: List<LegacyAccount>
    lateinit var categories: List<Category>

    private var newCategoryColorIndex = 0
    private var newAccountColorIndex = 0

    suspend fun import(
        csv: String,
        rowMapping: RowMapping,
        onProgress: suspend (progressPercent: Double) -> Unit,
    ): ImportResult {
        val csvReader = CSVReaderBuilder(StringReader(csv))
            // Fern exports are RFC 4180: a backslash is an ordinary character, not an escape.
            .apply { if (rowMapping.fernExport) withCSVParser(RFC4180Parser()) }
            .withSkipLines(1)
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

        val rows = csvReader.readAll()
            .map { row ->
                if (rowMapping.fernExport) row.map(ExportCsvUseCase::unescapeSpreadsheetSafe) else row.toList()
            }
        val rowsCount = rows.size

        newCategoryColorIndex = 0
        newAccountColorIndex = 0

        accounts = accountDao.findAll().map { it.toLegacyDomain() }
        val initialAccountsCount = accounts.size

        categories = categoryRepository.findAll()
        val initialCategoriesCount = categories.size

        val baseCurrency = settingsDao.findFirst().currency

        // Source rows (0-based) that could not be imported, whatever the reason. Sorted, each at most once.
        val failedRows = sortedSetOf<Int>()

        // 1. Check every row. Nothing is created yet: a row that fails must leave no account or category behind.
        val slots = rows.mapIndexed { index, row ->
            onProgress(if (rowsCount > 0) index / rowsCount.toDouble() * CheckShare else 0.0)
            parseRow(index, row, rowMapping).also { if (it.draft == null) failedRows += index }
        }

        // 2. Rows that belong together (a Financisto transfer is two rows) stand or fall together.
        val joinResult = rowMapping.joinRows(slots)
        failedRows += joinResult.rejected
        val drafts = joinResult.drafts.filter { draft ->
            val destination = draft.toAccount
            val valid = draft.type != TransactionType.TRANSFER ||
                (destination != null && !destination.name.sameName(draft.account.name))
            if (!valid) failedRows += draft.rows
            valid
        }

        // 3. Only now create accounts and categories, and count what was really saved. All of it is one database
        // transaction: a failure, a cancellation or a killed process leaves the wallet as it was (FIN-05).
        val counts = try {
            transactionRunner.run { saveDrafts(drafts, baseCurrency, rowMapping, failedRows, onProgress) }
        } finally {
            // Also after a rollback: the repositories cache what they saved inside the transaction.
            withContext(NonCancellable) { dataObserver.post(DataWriteEvent.AllDataChange) }
        }
        val saved = counts.transactions
        val savedPairs = counts.pairs

        return ImportResult(
            rowsFound = rowsCount - savedPairs,
            transactionsImported = saved,
            accountsImported = accounts.size - initialAccountsCount,
            categoriesImported = categories.size - initialCategoriesCount,
            // 2: the header is skipped, and rows are counted from 1.
            failedRows = failedRows.map { CSVRow(index = it + 2, content = rows[it]) }.toImmutableList()
        )
    }

    private class SavedCounts(val transactions: Int, val pairs: Int)

    /** Creates what the rows need and saves them; a row that cannot be built is added to [failedRows]. */
    private suspend fun saveDrafts(
        drafts: List<CsvDraft>,
        baseCurrency: String,
        rowMapping: RowMapping,
        failedRows: MutableSet<Int>,
        onProgress: suspend (progressPercent: Double) -> Unit,
    ): SavedCounts {
        var saved = 0
        var savedPairs = 0
        for ((index, draft) in drafts.withIndex()) {
            onProgress(CheckShare + (index / drafts.size.toDouble()) * (1 - CheckShare))
            val transaction = build(draft, baseCurrency, rowMapping)
                ?.let { with(transactionMapper) { it.toEntity().toDomain().getOrNull() } }
            if (transaction == null) {
                failedRows += draft.rows
                continue
            }
            transactionRepository.save(transaction)
            saved++
            if (draft.rows.size > 1) savedPairs++
        }
        return SavedCounts(saved, savedPairs)
    }

    /**
     * Everything about a row that can be checked without creating anything. A date that is there but cannot be read
     * rejects the row: it is never replaced by a made-up one.
     */
    @Suppress("ReturnCount")
    private fun parseRow(index: Int, row: List<String>, rowMapping: RowMapping): CsvSlot {
        val type = mapType(row, rowMapping) ?: return CsvSlot(index, null, false, null, null)
        val isTransfer = type == TransactionType.TRANSFER
        // What has been read so far goes into a rejected row too (see CsvSlot).
        var readAmount: Double? = null
        var readAccount: String? = null
        fun rejected() = CsvSlot(index, null, isTransfer, readAmount, readAccount)

        val csvAmount = mapAmount(row.extract(if (isTransfer) rowMapping.transferAmount else rowMapping.amount))
            ?.takeIf { it.isFinite() }
            ?: return rejected()
        readAmount = csvAmount
        val amount = csvAmount.absoluteValue
        // Not finite ("NaN", "1e999") or zero: such a transaction cannot be saved.
        if (amount <= 0) return rejected()

        val account = accountSpec(
            row = row,
            name = rowMapping.account,
            currency = rowMapping.accountCurrency,
            color = rowMapping.accountColor,
            icon = rowMapping.accountIcon,
            orderNum = rowMapping.accountOrderNum,
        ) ?: return rejected()
        readAccount = account.name
        val toAccount = if (isTransfer) {
            accountSpec(
                row = row,
                name = rowMapping.toAccount,
                currency = rowMapping.toAccountCurrency,
                color = rowMapping.toAccountColor,
                icon = rowMapping.toAccountIcon,
                orderNum = rowMapping.toAccountOrderNum,
            )
        } else {
            null
        }

        // The receiving amount of a transfer. Not supplied (no such column, a short row, a blank cell) is fine: the
        // sending amount is used, as for every format without the column. Supplied but not a real amount (text, NaN,
        // infinite or too big to be a number, zero, negative) rejects the row. It used to be replaced by the sending
        // amount without a word, or to throw while saving, after earlier rows had been saved.
        val toAmountText = if (isTransfer) row.extract(rowMapping.toAmount)?.trim() else null
        val toAmount = if (toAmountText.isNullOrEmpty()) {
            null
        } else {
            mapAmount(toAmountText)?.takeIf { it.isFinite() && it > 0 } ?: return rejected()
        }

        val dates = readDates(row, rowMapping) ?: return rejected()

        return CsvSlot(
            row = index,
            isTransfer = isTransfer,
            signedAmount = csvAmount,
            accountName = account.name,
            draft = CsvDraft(
                rows = listOf(index),
                cells = row,
                type = type,
                csvAmount = csvAmount,
                amount = amount,
                toAmount = toAmount,
                dateTime = dates.dateTime,
                dueDate = dates.dueDate,
                account = account,
                toAccount = toAccount,
            ),
        )
    }

    private class RowDates(val dateTime: LocalDateTime?, val dueDate: LocalDateTime?)

    /**
     * The date and the due date of a row, or null when the row has no usable date: one that is there but cannot be read
     * (never replaced by a made-up one), or none at all. The time column goes with the date: a blank date is no date,
     * whatever the time says, so a row with only a due date still imports.
     */
    @Suppress("ReturnCount")
    private fun readDates(row: List<String>, rowMapping: RowMapping): RowDates? {
        val dateCell = row.extract(rowMapping.date)?.takeIf { it.isNotBlank() }
        val timeCell = row.extract(rowMapping.timeOnly)?.takeIf { it.isNotBlank() }
        val dateText = dateCell?.let { if (timeCell != null) "$it $timeCell" else it }
        val dueText = row.extract(rowMapping.dueDate)?.takeIf { it.isNotBlank() }

        val dateTime = dateText?.let { mapDate(rowMapping, it) ?: return null }
        val dueDate = dueText?.let { mapDate(rowMapping, it) ?: return null }
        // Cannot save transactions without any date
        if (dateTime == null && dueDate == null) return null
        return RowDates(dateTime, dueDate)
    }

    private fun accountSpec(
        row: List<String>,
        name: Int?,
        currency: Int?,
        color: Int?,
        icon: Int?,
        orderNum: Int?,
    ): AccountSpec? {
        // Trimmed here, once: the same rule as NotBlankTrimmedString, which stores the name. Validation, the lookup of
        // an existing account and the stored name then agree ("Cash " and "Cash" are one account).
        val accountName = row.extract(name)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return AccountSpec(
            name = accountName,
            currency = row.extract(currency),
            color = row.extract(color)?.toIntOrNull(),
            icon = row.extract(icon),
            orderNum = row.extract(orderNum)?.toDoubleOrNull(),
        )
    }

    /** Creates what the draft needs (accounts, category) and the transaction. Null: it cannot be made. */
    private suspend fun build(
        draft: CsvDraft,
        baseCurrency: String,
        rowMapping: RowMapping,
    ): Transaction? {
        val row = draft.cells
        val account = mapAccount(baseCurrency, draft.account) ?: return null
        val toAccount = draft.toAccount?.let { mapAccount(baseCurrency, it) }

        val category = mapCategory(
            categoryNameString = row.extract(rowMapping.category),
            color = row.extract(rowMapping.categoryColor)?.toIntOrNull(),
            icon = row.extract(rowMapping.categoryIcon),
            orderNum = row.extract(rowMapping.categoryOrderNum)?.toDoubleOrNull()
        )

        return rowMapping.transformTransaction(
            Transaction(
                id = mapId(row.extract(rowMapping.id)),
                type = draft.type,
                amount = draft.amount.toBigDecimal(),
                accountId = account.id,
                toAccountId = toAccount?.id,
                toAmount = draft.toAmount?.toBigDecimal() ?: draft.amount.toBigDecimal(),
                dateTime = with(timeConverter) { draft.dateTime?.toUTC() },
                dueDate = with(timeConverter) { draft.dueDate?.toUTC() },
                categoryId = category?.id?.value,
                title = row.extract(rowMapping.title),
                description = row.extract(rowMapping.description)
            ),
            category,
            draft.csvAmount
        )
    }

    private fun mapType(
        row: List<String>,
        rowMapping: RowMapping
    ): TransactionType? {
        // Return Expense for intentionally set Type mapping to null
        // Example: Fortune City
        if (rowMapping.type == null) return TransactionType.EXPENSE

        val type = row.extract(rowMapping.type) ?: return null
        // default is expense as some apps only declare transfers
        if (type.isBlank()) return TransactionType.EXPENSE

        val normalizedType = type.toLowerCaseLocal()

        return when {
            normalizedType.contains("income") -> TransactionType.INCOME
            normalizedType.contains("expense") -> TransactionType.EXPENSE
            normalizedType.contains("transfer") -> TransactionType.TRANSFER
            else -> {
                // Default to Expense because Financisto messed up its CSV Export
                // and mixes it with another (ignored) column
                if (rowMapping.defaultTypeToExpense) TransactionType.EXPENSE else null
            }
        }
    }

    private fun mapAmount(amount: String?): Double? {
        if (amount == null || amount.isBlank()) return null

        return amount
            .replace(",", "")
            .toDoubleOrNull()
    }

    /**
     * The date in [dateString], or null if it is not one. Every pattern is strict: "31/04/2026", "2026-02-30" or
     * "24:00" are not dates and are never moved to a nearby valid one. Nothing is logged: the text is the user's data,
     * and so is the exception message that quotes it.
     */
    @Suppress("ReturnCount")
    private fun mapDate(
        rowMapping: RowMapping,
        dateString: String
    ): LocalDateTime? {
        if (rowMapping.dateOnlyFormat != null) {
            try {
                return dateString.parseDateOnly(rowMapping.dateOnlyFormat)
            } catch (e: DateTimeParseException) {
                // not this pattern
            }
        }

        if (rowMapping.dateTimeFormat != null) {
            try {
                return dateString.parseDateTime(rowMapping.dateTimeFormat)
            } catch (e: DateTimeParseException) {
                // not this pattern
            }
        }

        val supportedPatterns = listOf(
            "dd/MM/yyyy HH:mm",
            "dd/MM/yyyy HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-dd-MM HH:mm:ss",
            "yyyy/MM/dd HH:mm:ss",
            "MM/dd/yyyy HH:mm:ss",
            "dd/MM/yyyy h:mm a",

            // Fortune City Date variations with 24-h
            "d/M/yyyy HH:mm",
            "d/MM/yyyy HH:mm",
            "dd/M/yyyy HH:mm",
            "dd/MM/yyyy HH:mm",
            "M/d/yyyy HH:mm",
            "M/dd/yyyy HH:mm",
            "MM/d/yyyy HH:mm",
            "MM/dd/yyyy HH:mm",

            // Fortune City Date variations with 12-h (am/pm)
            "d/M/yyyy h:mm a",
            "d/MM/yyyy h:mm a",
            "dd/M/yyyy h:mm a",
            "dd/MM/yyyy h:mm a",
            "M/d/yyyy h:mm a",
            "M/dd/yyyy h:mm a",
            "MM/d/yyyy h:mm a",
            "MM/dd/yyyy h:mm a",

            // Fortune City Date with "-" variations with 24-h
            "d-M-yyyy HH:mm",
            "d-MM-yyyy HH:mm",
            "dd-M-yyyy HH:mm",
            "dd-MM-yyyy HH:mm",
            "M-d-yyyy HH:mm",
            "M-dd-yyyy HH:mm",
            "MM-d-yyyy HH:mm",
            "MM-dd-yyyy HH:mm",

            // Fortune City Date with "-" variations with 12-h (am/pm)
            "d-M-yyyy h:mm a",
            "d-MM-yyyy h:mm a",
            "dd-M-yyyy h:mm a",
            "dd-MM-yyyy h:mm a",
            "M-d-yyyy h:mm a",
            "M-dd-yyyy h:mm a",
            "MM-d-yyyy h:mm a",
            "MM-dd-yyyy h:mm a",

            // More Fortune City Date formats
            "dd-MM-yy H:mm",
            "dd-MM-yy HH:mm",
            "MM-dd-yy H:mm",
            "MM-dd-yy HH:mm",
        )

        for (pattern in supportedPatterns) {
            try {
                return dateString.parseDateTime(dateTimeFormat = pattern)
            } catch (e: DateTimeParseException) {
                // not this pattern
            }
        }

        val supportedDateOnlyPatterns = listOf(
            "MM/dd/yyyy",
            "yyyy-MM-dd",
            "yyyy/MM/dd",
            "dd/MM/yyyy"
        )

        for (pattern in supportedDateOnlyPatterns) {
            try {
                return dateString.parseDateOnly(dateFormat = pattern)
            } catch (e: DateTimeParseException) {
                // not this pattern
            }
        }

        val isoFormats = listOf(
            DateTimeFormatter.ISO_DATE_TIME,
            DateTimeFormatter.ISO_INSTANT,
            DateTimeFormatter.ISO_LOCAL_DATE_TIME,
            DateTimeFormatter.ISO_OFFSET_DATE_TIME,
            DateTimeFormatter.ISO_ZONED_DATE_TIME,
            DateTimeFormatter.RFC_1123_DATE_TIME
        )

        for (format in isoFormats) {
            try {
                return LocalDateTime.parse(dateString, format)
            } catch (e: DateTimeParseException) {
                // not this format
            }
        }

        return null
    }

    private fun String.parseDateOnly(
        dateFormat: String
    ): LocalDateTime {
        return LocalDate.parse(this, strictFormatter(dateFormat)).atTime(12, 0).convertLocalToUTC()
    }

    private fun String.parseDateTime(
        dateTimeFormat: String
    ): LocalDateTime {
        return LocalDateTime.parse(this, strictFormatter(dateTimeFormat)).convertLocalToUTC()
    }

    /**
     * The default (smart) resolver moves 31 April to 30 April and accepts 24:00 as midnight of the next day.
     * A strict one needs the proleptic year `u` where the patterns say year-of-era `y`.
     */
    private fun strictFormatter(pattern: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(pattern.replace('y', 'u')).withResolverStyle(ResolverStyle.STRICT)

    @Suppress("ReturnCount")
    private suspend fun mapAccount(baseCurrency: String, spec: AccountSpec): LegacyAccount? {
        val accountNameString = spec.name
        val color = spec.color
        val icon = spec.icon
        val orderNum = spec.orderNum
        val currencyRawString = spec.currency

        val existingAccount = accounts.firstOrNull { accountNameString.sameName(it.name) }
        if (existingAccount != null) {
            return existingAccount
        }

        // create new account
        val colorArgb = color ?: when {
            accountNameString.toLowerCaseLocal().contains("cash") -> {
                Green
            }

            accountNameString.toLowerCaseLocal().contains("revolut") -> {
                FernDark
            }

            else -> FERN_COLOR_PICKER_COLORS_FREE.getOrElse(newAccountColorIndex++) {
                newAccountColorIndex = 0
                FERN_COLOR_PICKER_COLORS_FREE.first()
            }
        }.toArgb()

        val newAccount = LegacyAccount(
            name = accountNameString,
            currency = mapCurrency(
                baseCurrency = baseCurrency,
                currencyCode = currencyRawString
            ),
            color = colorArgb,
            icon = icon,
            orderNum = orderNum ?: accountDao.findMaxOrderNum().nextOrderNum()
        )
        val domainAccount = newAccount.toDomainAccount(currencyRepository).getOrNull()
            ?: return null
        accountRepository.save(domainAccount)
        accounts = accountDao.findAll().map { it.toLegacyDomain() }

        return newAccount
    }

    private fun mapCurrency(
        baseCurrency: String,
        currencyCode: String?
    ): String {
        return try {
            if (currencyCode != null && currencyCode.isNotBlank()) {
                FernCurrency.fromCode(currencyCode)?.code ?: baseCurrency
            } else {
                baseCurrency
            }
        } catch (e: Exception) {
            baseCurrency
        }
    }

    private suspend fun mapCategory(
        categoryNameString: String?,
        color: Int?,
        icon: String?,
        orderNum: Double?
    ): Category? {
        if (categoryNameString == null || categoryNameString.isBlank()) return null

        val existingCategory = categories.firstOrNull { categoryNameString.sameName(it.name.value) }
        if (existingCategory != null) {
            return existingCategory
        }

        // create new category
        val colorArgb = color ?: FERN_COLOR_PICKER_COLORS_FREE.getOrElse(newCategoryColorIndex++) {
            newCategoryColorIndex = 0
            FERN_COLOR_PICKER_COLORS_FREE.first()
        }.toArgb()

        val newCategory: Category? = either {
            Category(
                name = NotBlankTrimmedString.from(categoryNameString).bind(),
                color = ColorInt(colorArgb),
                icon = icon?.let(IconAsset::from)?.getOrNull(),
                orderNum = orderNum ?: categoryRepository.findMaxOrderNum().nextOrderNum(),
                id = CategoryId(UUID.randomUUID()),
            )
        }.getOrNull()

        if (newCategory != null) {
            categoryRepository.save(newCategory)
            categories = categoryRepository.findAll()
        }

        return newCategory
    }

    private fun mapId(idString: String?): UUID {
        return try {
            if (idString.isNullOrBlank()) UUID.randomUUID()

            UUID.fromString(idString)
        } catch (e: Exception) {
            UUID.randomUUID()
        }
    }

    private fun List<String>.extract(index: Int?): String? =
        index?.let { this.getOrNull(index) }

    private companion object {
        /** Checking rows is the first third of the progress bar; creating and saving is the rest. */
        const val CheckShare = 1.0 / 3
    }
}
