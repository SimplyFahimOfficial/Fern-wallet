package com.ivy.data.backup

import android.content.Context
import android.net.Uri
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.threading.DispatchersProvider
import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.db.DbTransactionRunner
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.BudgetDao
import com.ivy.data.db.dao.read.CategoryDao
import com.ivy.data.db.dao.read.CreditCardDao
import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.db.dao.read.LoanDao
import com.ivy.data.db.dao.read.LoanRecordDao
import com.ivy.data.db.dao.read.PlannedPaymentRuleDao
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.read.TagAssociationDao
import com.ivy.data.db.dao.read.TagDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.dao.write.WriteAccountDao
import com.ivy.data.db.dao.write.WriteBudgetDao
import com.ivy.data.db.dao.write.WriteCategoryDao
import com.ivy.data.db.dao.write.WriteCreditCardDao
import com.ivy.data.db.dao.write.WriteExchangeRatesDao
import com.ivy.data.db.dao.write.WriteLoanDao
import com.ivy.data.db.dao.write.WriteLoanRecordDao
import com.ivy.data.db.dao.write.WritePlannedPaymentRuleDao
import com.ivy.data.db.dao.write.WriteSettingsDao
import com.ivy.data.db.dao.write.WriteTagAssociationDao
import com.ivy.data.db.dao.write.WriteTagDao
import com.ivy.data.db.dao.write.WriteTransactionDao
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.ExchangeRateEntity
import com.ivy.data.db.entity.TagAssociationEntity
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.repository.mapper.AccountMapper
import com.ivy.data.transfer.OrphanTransferChoice
import com.ivy.data.transfer.OrphanTransferResolution
import com.ivy.data.transfer.OrphanTransfers
import com.ivy.data.transfer.resolve
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject

/**
 * Backup export and import.
 *
 * Import is all-or-nothing: the file is read and validated first, a copy of the current wallet
 * is saved ([PreRestoreSnapshots]) so the import can be undone, and then every row is written in
 * one database transaction. If anything fails, the database is left as it was.
 */
class BackupDataUseCase @Inject constructor(
    private val accountDao: AccountDao,
    private val budgetDao: BudgetDao,
    private val categoryDao: CategoryDao,
    private val loanRecordDao: LoanRecordDao,
    private val loanDao: LoanDao,
    private val plannedPaymentRuleDao: PlannedPaymentRuleDao,
    private val settingsDao: SettingsDao,
    private val transactionDao: TransactionDao,
    private val transactionWriter: WriteTransactionDao,
    private val sharedPrefs: SharedPrefs,
    private val accountWriter: WriteAccountDao,
    private val accountMapper: AccountMapper,
    private val categoryWriter: WriteCategoryDao,
    private val settingsWriter: WriteSettingsDao,
    private val budgetWriter: WriteBudgetDao,
    private val loanWriter: WriteLoanDao,
    private val loanRecordWriter: WriteLoanRecordDao,
    private val plannedPaymentRuleWriter: WritePlannedPaymentRuleDao,
    @ApplicationContext
    private val context: Context,
    private val json: Json,
    private val dispatchersProvider: DispatchersProvider,
    private val dataObserver: DataObserver,
    private val tagsReader: TagDao,
    private val tagAssociationReader: TagAssociationDao,
    private val tagsWriter: WriteTagDao,
    private val tagAssociationWriter: WriteTagAssociationDao,
    private val creditCardDao: CreditCardDao,
    private val creditCardWriter: WriteCreditCardDao,
    private val transactionRunner: DbTransactionRunner,
    private val preRestoreSnapshots: PreRestoreSnapshots,
    private val exchangeRatesDao: ExchangeRatesDao,
    private val exchangeRatesWriter: WriteExchangeRatesDao,
) {
    suspend fun exportToFile(
        zipFileUri: Uri
    ) {
        val jsonString = generateJsonBackup()
        withContext(dispatchersProvider.io) {
            val descriptor = context.contentResolver.openFileDescriptor(zipFileUri, MODE_WRITE)
                ?: error("Couldn't open the backup file for writing")
            descriptor.use {
                FileOutputStream(it.fileDescriptor).use { out -> BackupArchive.writeZip(out, jsonString) }
            }
        }
    }

    suspend fun generateJsonBackup(): String {
        return withContext(dispatchersProvider.io) {
            json.encodeToString(readCompleteData())
        }
    }

    private suspend fun readCompleteData(): IvyWalletCompleteData {
        // One read transaction, so the backup is a consistent snapshot of the wallet.
        return transactionRunner.run {
            val rates = exchangeRatesDao.findAllRates()
            IvyWalletCompleteData(
                // Format 3 only when rates are recorded: older versions then refuse the file rather
                // than restore it without the rates the user can't download again.
                formatVersion = if (rates.isEmpty()) {
                    IvyWalletCompleteData.FORMAT_VERSION_WITHOUT_RATES
                } else {
                    IvyWalletCompleteData.CURRENT_FORMAT_VERSION
                },
                accounts = accountDao.findAll(),
                budgets = budgetDao.findAll(),
                categories = categoryDao.findAll(),
                loanRecords = loanRecordDao.findAll(),
                loans = loanDao.findAll(),
                plannedPaymentRules = plannedPaymentRuleDao.findAll(),
                settings = settingsDao.findAll(),
                // Skipped occurrences travel as soft-deleted rows, so a restored wallet doesn't regenerate them.
                transactions = transactionDao.findAll() + transactionDao.findAllSkippedOccurrences(),
                sharedPrefs = getSharedPrefsData(),
                tags = tagsReader.findAll(),
                tagAssociations = tagAssociationReader.findAll(),
                creditCards = creditCardDao.findAll(),
                creditCardStatements = creditCardDao.findAllStatements(),
                exchangeRates = rates,
            )
        }
    }

    private fun getSharedPrefsData(): HashMap<String, String> {
        val hashmap = HashMap<String, String>()
        hashmap[SharedPrefs.SHOW_NOTIFICATIONS] =
            sharedPrefs.getBoolean(SharedPrefs.SHOW_NOTIFICATIONS, true).toString()

        hashmap[SharedPrefs.PLANNED_REMINDER_DAYS] =
            sharedPrefs.getInt(SharedPrefs.PLANNED_REMINDER_DAYS, 0).toString()

        hashmap[SharedPrefs.APP_LOCK_ENABLED] =
            sharedPrefs.getBoolean(SharedPrefs.APP_LOCK_ENABLED, false).toString()

        hashmap[SharedPrefs.HIDE_CURRENT_BALANCE] =
            sharedPrefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false).toString()

        hashmap[SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE] =
            sharedPrefs.getBoolean(SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE, false).toString()

        return hashmap
    }

    suspend fun importBackupFile(
        backupFileUri: Uri,
        orphanFallbackTitle: String? = null,
        chooseOrphanTransfers: suspend (OrphanTransfers) -> OrphanTransferChoice? = { null },
        onProgress: suspend (progressPercent: Double) -> Unit
    ): ImportResult = withContext(dispatchersProvider.io) {
        val token = importToken()
        try {
            val jsonString = try {
                val descriptor = context.contentResolver.openFileDescriptor(backupFileUri, MODE_READ)
                    ?: throw BackupImportException(ImportFailure.NOT_A_BACKUP)
                descriptor.use { BackupArchive.readJson(java.io.FileInputStream(it.fileDescriptor)) }
            } catch (e: BackupImportException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw BackupImportException(ImportFailure.CORRUPTED, e)
            }
            onProgress(PROGRESS_READ)
            importJson(jsonString, onProgress, orphanFallbackTitle, chooseOrphanTransfers, token)
        } catch (e: BackupImportException) {
            Timber.e(e, "Backup import failed: ${e.failure}")
            failedImport(e.failure)
        }
    }

    /**
     * Imports a backup JSON. Never throws for bad input: problems are reported in
     * [ImportResult.failure], and in that case nothing was written.
     *
     * Transfers whose destination account is in neither the backup nor the wallet (left by deleting an
     * account in older versions) don't fail the import: [chooseOrphanTransfers] asks the user what to
     * do with them before anything is written, and null (cancel, the default) imports nothing. Imports,
     * import undo and orphan repairs run one at a time.
     */
    suspend fun importJson(
        jsonString: String,
        onProgress: suspend (Double) -> Unit = {},
        orphanFallbackTitle: String? = null,
        chooseOrphanTransfers: suspend (OrphanTransfers) -> OrphanTransferChoice? = { null },
        token: Int = importToken(),
    ): ImportResult = withContext(dispatchersProvider.io) {
        walletWrites.withLock {
            if (!importAllowed(token)) return@withLock failedImport(ImportFailure.CANCELLED)
            importLocked(jsonString, onProgress, orphanFallbackTitle, chooseOrphanTransfers)
        }
    }

    /** Taken when an import starts (before its file is read); see [importAllowed]. */
    fun importToken(): Int = wipes

    /**
     * Under [walletWrites]: false if "Delete all data" ran since [token] was taken or is unfinished,
     * so an import that started before a wipe can't refill the erased wallet.
     */
    private fun importAllowed(token: Int): Boolean = token == wipes && !wipeMarker(context).exists()

    /** Runs a CSV import one at a time with backup imports and the wipe; null if [importAllowed] refuses. */
    suspend fun <T> csvImport(token: Int, import: suspend () -> T): T? = withContext(dispatchersProvider.io) {
        walletWrites.withLock { if (importAllowed(token)) import() else null }
    }

    // Each early return is a refusal before anything is written; one pipeline reads better than five.
    @Suppress("ReturnCount", "ThrowsCount")
    private suspend fun importLocked(
        jsonString: String,
        onProgress: suspend (Double) -> Unit,
        orphanFallbackTitle: String?,
        chooseOrphanTransfers: suspend (OrphanTransfers) -> OrphanTransferChoice?,
    ): ImportResult {
        val parsed = try {
            parse(jsonString)
        } catch (e: BackupImportException) {
            Timber.e(e, "Backup import failed: ${e.failure}")
            return failedImport(e.failure)
        }
        onProgress(PROGRESS_PARSED)

        // Nothing has been written yet: no copy, no transaction.
        val prepared = prepare(parsed) ?: return failedImport(ImportFailure.CORRUPTED)
        val choice = if (prepared.orphans.isEmpty) {
            null
        } else {
            chooseOrphanTransfers(prepared.orphans) ?: return failedImport(ImportFailure.CANCELLED)
        }
        val resolution = choice?.let { prepared.orphans.resolve(it, orphanFallbackTitle) }

        val snapshot = try {
            savePreRestoreCopyUnlessWalletIsEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Without a copy of the current data, don't risk changing it.
            Timber.e(e, "Couldn't save the pre-restore copy")
            return failedImport(ImportFailure.SAVE_FAILED)
        }
        onProgress(PROGRESS_SNAPSHOT)

        val completeData = try {
            transactionRunner.run {
                // The user may have taken a while to answer: write only what they were shown.
                if (resolution != null && prepare(parsed) != prepared) {
                    throw BackupImportException(ImportFailure.CHANGED)
                }
                val data = prepared.resolvedData(resolution)
                removeWalletCopies(prepared, resolution)
                insertDataToDb(data, prepared.accounts)
                data
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Backup import failed while saving; nothing was changed")
            snapshot?.let(preRestoreSnapshots::delete)
            return failedImport((e as? BackupImportException)?.failure ?: ImportFailure.SAVE_FAILED)
        } finally {
            dataObserver.post(DataWriteEvent.AllDataChange)
        }
        preRestoreSnapshots.prune()
        applySharedPrefs(completeData)
        onProgress(1.0)

        return ImportResult(
            rowsFound = completeData.transactions.count { !it.isDeleted },
            transactionsImported = completeData.transactions.count { !it.isDeleted },
            accountsImported = completeData.accounts.size,
            categoriesImported = completeData.categories.size,
            failedRows = persistentListOf(),
            canUndo = snapshot != null,
            orphanTransfersKept = resolution?.save?.size ?: 0,
            orphanTransfersRemoved = resolution?.delete?.size ?: 0,
        )
    }

    /** The backup merged into the wallet, or null if a transaction can't be attributed to an account. */
    private suspend fun prepare(parsed: IvyWalletCompleteData): PreparedImport? {
        val merged = mergeWithExistingRecords(parsed)
        val accounts = importableAccounts(merged)
        val accountsAfterImport = accountDao.findAll() + accounts
        val missing = merged.firstUnresolvedTransaction(accountsAfterImport.mapTo(mutableSetOf()) { it.id })
        if (missing != null) {
            Timber.e("Backup import refused: transaction $missing refers to an account that can't be restored")
            return null
        }
        val orphans = OrphanTransfers.find(merged.transactions, emptySet(), accountsAfterImport, baseCurrency(merged))
        val orphanIds = (orphans.transfers + orphans.stranded).map { it.id }
        return PreparedImport(merged, accounts, orphans, findTransactions(orphanIds))
    }

    private fun PreparedImport.resolvedData(resolution: OrphanTransferResolution?): IvyWalletCompleteData {
        if (resolution == null) return data
        val replaced = resolution.save.associateBy { it.id }
        val removed = resolution.delete.toSet()
        return data.copy(
            transactions = data.transactions.filter { it.id !in removed }.map { replaced[it.id] ?: it },
            tagAssociations = data.tagAssociations.filter { it.associatedId !in removed },
        )
    }

    // A transfer the user chose not to import may already be in the wallet (restoring the wallet's own
    // backup). Remove that copy only if it is exactly the backup's row; a changed one is the user's.
    private suspend fun removeWalletCopies(prepared: PreparedImport, resolution: OrphanTransferResolution?) {
        val removed = resolution?.delete?.toSet() ?: return
        val incoming = prepared.data.transactions.associateBy { it.id }
        prepared.walletRows.filter { it.id in removed && incoming[it.id] == it }.forEach { deleteWithTags(it.id) }
    }

    /**
     * Transfers in the wallet that point at an account that no longer exists: left by deleting an
     * account before deletion asked about transfers. Empty when there are none.
     */
    suspend fun findOrphanTransfers(): OrphanTransfers = withContext(dispatchersProvider.io) {
        transactionRunner.run { orphanTransfersInWallet() }
    }

    /**
     * Applies [choice] to [expected] in one database transaction and returns what [undoOrphanRepair]
     * needs to put exactly those rows back. Returns null, and changes nothing, if the wallet no longer
     * matches [expected] (the preview the user answered is stale) or the write failed.
     */
    suspend fun resolveOrphanTransfers(
        expected: OrphanTransfers,
        choice: OrphanTransferChoice,
        fallbackTitle: String?,
    ): OrphanRepair? = withContext(dispatchersProvider.io) {
        if (expected.isEmpty) return@withContext null
        val repair = walletWrites.withLock {
            try {
                transactionRunner.run {
                    if (orphanTransfersInWallet() != expected) return@run null
                    val resolution = expected.resolve(choice, fallbackTitle)
                    val tags = findTags(resolution.delete)
                    transactionWriter.saveMany(resolution.save)
                    resolution.delete.forEach { deleteWithTags(it) }
                    OrphanRepair(expected.transfers + expected.stranded, tags, resolution.save, resolution.delete)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Fixing transfers failed; nothing was changed")
                null
            }
        }
        if (repair != null) dataObserver.post(DataWriteEvent.TransactionsChanged)
        repair
    }

    /**
     * Puts back exactly the rows [repair] changed, with their tags. Returns false, and changes nothing,
     * if any of those rows changed since (so later edits are never overwritten) or the write failed.
     */
    suspend fun undoOrphanRepair(repair: OrphanRepair): Boolean = withContext(dispatchersProvider.io) {
        val undone = walletWrites.withLock {
            try {
                transactionRunner.run {
                    val current = findTransactions(repair.written.map { it.id } + repair.deleted).associateBy { it.id }
                    val untouched = repair.written.all { current[it.id] == it } && repair.deleted.none { it in current }
                    if (untouched) {
                        transactionWriter.saveMany(repair.before)
                        // A tag the user deleted since must not come back as a link to nothing.
                        val liveTags = tagsReader.findAll().mapTo(mutableSetOf()) { it.id }
                        tagAssociationWriter.save(repair.tags.filter { it.tagId in liveTags })
                    }
                    untouched
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Undoing the transfer fix failed; nothing was changed")
                false
            }
        }
        if (undone) dataObserver.post(DataWriteEvent.TransactionsChanged)
        undone
    }

    private suspend fun orphanTransfersInWallet(): OrphanTransfers = OrphanTransfers.find(
        transactions = transactionDao.findAllTransfersWithMissingAccount(),
        deleting = emptySet(),
        accounts = accountDao.findAll(),
        baseCurrency = settingsDao.findFirstOrNull()?.currency.orEmpty(),
    )

    private suspend fun deleteWithTags(id: UUID) {
        transactionWriter.deleteById(id)
        tagAssociationWriter.deleteAssociationsByAssociateId(id)
    }

    // Chunked: SQLite limits the number of query parameters.
    private suspend fun findTransactions(ids: List<UUID>): List<TransactionEntity> =
        ids.chunked(QUERY_CHUNK).flatMap { transactionDao.findByIds(it) }.sortedBy { it.id }

    private suspend fun findTags(ids: List<UUID>): List<TagAssociationEntity> =
        ids.chunked(QUERY_CHUNK).flatMap { tagAssociationReader.findAllByAssociatedIds(it) }

    private suspend fun baseCurrency(data: IvyWalletCompleteData): String =
        data.settings.firstOrNull()?.currency ?: settingsDao.findFirstOrNull()?.currency.orEmpty()

    /**
     * Erases every wallet row in one database transaction (with [alsoInTransaction] in the same one),
     * then the copies kept for Undo import, which are kept if the transaction fails. Waits for a
     * running import, import undo or orphan repair (at most [WIPE_WAIT_MS]), so none of them can write
     * erased data back. Throws only if no row was erased. Returns false if the rows are gone but a
     * copy couldn't be deleted. Safe to run again.
     */
    suspend fun deleteAllData(alsoInTransaction: suspend () -> Unit): Boolean = withContext(dispatchersProvider.io) {
        // An import waiting for the user's answer holds the lock; don't wait for it forever. The flag,
        // not the result, says whether the lock was taken: a timeout can drop a completed block's result.
        var locked = false
        try {
            withTimeoutOrNull(WIPE_WAIT_MS) {
                walletWrites.lock()
                locked = true
            }
            check(locked) { "An import is still running" }
            transactionRunner.run {
                deleteAllWalletData(includingRates = true)
                alsoInTransaction()
            }
            wipes++
            dataObserver.post(DataWriteEvent.AllDataChange)
            try {
                preRestoreSnapshots.deleteAll()
                true
            } catch (e: Exception) {
                Timber.e(e, "Couldn't delete the pre-restore copies")
                false
            }
        } finally {
            if (locked) walletWrites.unlock()
        }
    }

    /** True if [undoLastImport] has a copy of the wallet to go back to. */
    suspend fun canUndoLastImport(): Boolean = withContext(dispatchersProvider.io) {
        preRestoreSnapshots.latest() != null
    }

    /**
     * Replaces the whole wallet with the copy saved before the most recent import, in one
     * database transaction. Returns false if there is no copy or it couldn't be restored (in which
     * case the current data is unchanged).
     */
    suspend fun undoLastImport(): Boolean = withContext(dispatchersProvider.io) {
        val token = importToken()
        walletWrites.withLock { importAllowed(token) && undoLastImportLocked() }
    }

    private suspend fun undoLastImportLocked(): Boolean {
        val snapshot = preRestoreSnapshots.latest() ?: return false
        return try {
            val data = parse(snapshot.inputStream().use { BackupArchive.readJson(it) })
            transactionRunner.run {
                // A copy made by an older version has no rates: keep the wallet's then.
                deleteAllWalletData(includingRates = data.exchangeRates != null)
                // Exactly the previous rows: they came from this database, so no re-validation.
                insertDataToDb(data, data.accounts, exactRates = true)
            }
            applySharedPrefs(data)
            preRestoreSnapshots.delete(snapshot)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Couldn't undo the last import")
            false
        } finally {
            dataObserver.post(DataWriteEvent.AllDataChange)
        }
    }

    private fun parse(jsonString: String): IvyWalletCompleteData {
        val data = try {
            json.decodeFromString<IvyWalletCompleteData>(jsonString)
        } catch (e: IllegalArgumentException) {
            // Includes SerializationException: malformed JSON or unexpected values.
            throw BackupImportException(ImportFailure.CORRUPTED, e)
        }
        if (data.formatVersion > IvyWalletCompleteData.CURRENT_FORMAT_VERSION) {
            throw BackupImportException(ImportFailure.NEWER_VERSION)
        }
        return data
    }

    private suspend fun savePreRestoreCopyUnlessWalletIsEmpty(): java.io.File? {
        val current = readCompleteData()
        if (!current.hasRestorableRows()) return null
        preRestoreSnapshots.save(json.encodeToString(current), System.currentTimeMillis())
        return preRestoreSnapshots.latest()
    }

    // Any row the import can overwrite counts, not just accounts and categories: a wallet with
    // only tags, loans, budgets or settings must be restorable too. Shared preferences are not
    // considered: they always have values (defaults on a fresh install), so they'd make every
    // wallet look non-empty; they're still included in the copy whenever one is saved.
    private fun IvyWalletCompleteData.hasRestorableRows(): Boolean = listOf(
        accounts, budgets, categories, loanRecords, loans, plannedPaymentRules, settings,
        transactions, tags, tagAssociations, creditCards, creditCardStatements, exchangeRates.orEmpty(),
    ).any { it.isNotEmpty() }

    // Accounts and categories in the backup are the same records as the wallet's if they share
    // an id, or, failing that, if they are each other's only match by name (see [matchAccounts]).
    // Merged records take the wallet's id in every field that references them.
    private suspend fun mergeWithExistingRecords(parsed: IvyWalletCompleteData): IvyWalletCompleteData {
        val existingBaseCurrency = settingsDao.findFirstOrNull()?.currency
        val maps = BackupIdMaps(
            accounts = matchAccounts(
                incoming = parsed.accounts,
                incomingBaseCurrency = parsed.settings.firstOrNull()?.currency ?: existingBaseCurrency,
                existing = accountDao.findAll(),
                existingBaseCurrency = existingBaseCurrency,
            ),
            categories = matchCategories(parsed.categories, categoryDao.findAll()),
        )
        return parsed.remapIds(maps)
    }

    private suspend fun importableAccounts(completeData: IvyWalletCompleteData): List<AccountEntity> = with(
        accountMapper
    ) {
        completeData.accounts.mapNotNull { entity ->
            // A blank name stays blank in the data; only the screens show a label for it.
            val importable = entity.toDomain().getOrNull()?.toEntity()
            if (entity.name.isBlank()) importable?.copy(name = entity.name) else importable
        }
    }

    private suspend fun deleteAllWalletData(includingRates: Boolean) {
        if (includingRates) exchangeRatesWriter.deleteAll()
        transactionWriter.deleteAll()
        accountWriter.deleteAll()
        categoryWriter.deleteAll()
        budgetWriter.deleteAll()
        loanWriter.deleteAll()
        loanRecordWriter.deleteAll()
        plannedPaymentRuleWriter.deleteAll()
        tagsWriter.deleteAll()
        tagAssociationWriter.deleteAll()
        creditCardWriter.deleteAll()
        creditCardWriter.deleteAllStatements()
        settingsWriter.deleteAll()
    }

    /** Must run inside [transactionRunner]: either every write is kept or none is. */
    private suspend fun insertDataToDb(
        completeData: IvyWalletCompleteData,
        accounts: List<AccountEntity>,
        exactRates: Boolean = false,
    ) {
        accountWriter.saveMany(accounts)
        categoryWriter.saveMany(completeData.categories)
        transactionWriter.saveMany(completeData.transactions)
        budgetWriter.saveMany(completeData.budgets)

        // Card details must only attach to accounts that exist after the import.
        val importedAccountIds = accounts.map { it.id }.toSet()
        creditCardWriter.saveMany(
            completeData.creditCards.filter { it.accountId in importedAccountIds }
        )
        creditCardWriter.saveStatements(
            completeData.creditCardStatements.filter { it.accountId in importedAccountIds }
        )

        loanWriter.saveMany(completeData.loans)
        loanRecordWriter.saveMany(completeData.loanRecords)
        tagsWriter.save(completeData.tags)
        tagAssociationWriter.save(completeData.tagAssociations)
        plannedPaymentRuleWriter.saveMany(completeData.plannedPaymentRules)

        // Rates the backup records replace the wallet's for the same pair (like every other row);
        // unusable ones (blank code, rate not finite and above zero) are left out, never imported.
        // Undo restores the rows exactly as they were; a backup's keys are made the ones conversions
        // look up (AssetCode codes are trimmed upper case).
        completeData.exchangeRates
            ?.let { rates -> if (exactRates) rates else rates.map { it.withCanonicalKeys() }.filter { it.isUsable() } }
            ?.let { exchangeRatesWriter.saveMany(it) }

        // Keep the current settings (base currency etc.) if the backup has none.
        if (completeData.settings.isNotEmpty()) {
            settingsWriter.deleteAll()
            settingsWriter.saveMany(completeData.settings)
        }
    }

    private fun applySharedPrefs(completeData: IvyWalletCompleteData) {
        sharedPrefs.putBoolean(
            SharedPrefs.SHOW_NOTIFICATIONS,
            (completeData.sharedPrefs[SharedPrefs.SHOW_NOTIFICATIONS] ?: "true").toBoolean()
        )

        completeData.sharedPrefs[SharedPrefs.PLANNED_REMINDER_DAYS]?.toIntOrNull()
            ?.takeIf { it in -1..MAX_REMINDER_DAYS }
            ?.let { sharedPrefs.putInt(SharedPrefs.PLANNED_REMINDER_DAYS, it) }

        // Importing a backup may turn the app lock on, but must never silently turn it off
        // on a device where the user has enabled it.
        val appLockCurrentlyEnabled = sharedPrefs.getBoolean(SharedPrefs.APP_LOCK_ENABLED, false)
        val appLockInBackup =
            (completeData.sharedPrefs[SharedPrefs.APP_LOCK_ENABLED] ?: "false").toBoolean()
        sharedPrefs.putBoolean(
            SharedPrefs.APP_LOCK_ENABLED,
            appLockCurrentlyEnabled || appLockInBackup
        )

        sharedPrefs.putBoolean(
            SharedPrefs.HIDE_CURRENT_BALANCE,
            (completeData.sharedPrefs[SharedPrefs.HIDE_CURRENT_BALANCE] ?: "false").toBoolean()
        )

        sharedPrefs.putBoolean(
            SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE,
            (
                completeData.sharedPrefs[SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE]
                    ?: "false"
                ).toBoolean()
        )
    }

    private fun failedImport(failure: ImportFailure): ImportResult = ImportResult(
        rowsFound = 0,
        transactionsImported = 0,
        accountsImported = 0,
        categoriesImported = 0,
        failedRows = persistentListOf(),
        failure = failure,
    )

    companion object {
        /** The largest planned-payment reminder lead time a backup may carry (the setting offers 7). */
        private const val MAX_REMINDER_DAYS = 30

        /** Present while "Delete all data" hasn't finished (written and removed by `LogoutLogic`). */
        fun wipeMarker(context: Context): File = File(context.filesDir, "wipe-pending")

        /** Imports, import undo and orphan repairs are serialized app-wide (this class isn't a singleton). */
        private val walletWrites = Mutex()

        /** "Delete all data" runs that committed in this process; guarded by [walletWrites]. */
        @Volatile
        private var wipes = 0
        private const val WIPE_WAIT_MS = 30_000L
        private const val QUERY_CHUNK = 500
        private const val MODE_READ = "r"
        private const val MODE_WRITE = "w"
        private const val PROGRESS_READ = 0.1
        private const val PROGRESS_PARSED = 0.3
        private const val PROGRESS_SNAPSHOT = 0.5
    }
}

private data class PreparedImport(
    val data: IvyWalletCompleteData,
    val accounts: List<AccountEntity>,
    val orphans: OrphanTransfers,
    /** Wallet rows that share an id with an orphan transfer in the backup, sorted by id. */
    val walletRows: List<TransactionEntity>,
)

/** What a [BackupDataUseCase.resolveOrphanTransfers] call changed, so Undo puts back only that. */
class OrphanRepair internal constructor(
    internal val before: List<TransactionEntity>,
    internal val tags: List<TagAssociationEntity>,
    internal val written: List<TransactionEntity>,
    internal val deleted: List<UUID>,
)

private fun ExchangeRateEntity.isUsable(): Boolean =
    baseCurrency.isNotBlank() && currency.isNotBlank() && rate > 0 && rate.isFinite()

private fun String.code(): String = trim().uppercase()

private fun ExchangeRateEntity.withCanonicalKeys(): ExchangeRateEntity =
    copy(baseCurrency = baseCurrency.code(), currency = currency.code())
