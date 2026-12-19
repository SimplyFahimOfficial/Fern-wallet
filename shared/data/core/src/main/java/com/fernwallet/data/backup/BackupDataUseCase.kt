package com.fernwallet.data.backup

import android.content.Context
import android.net.Uri
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.db.BudgetCategoryLoss
import com.fernwallet.data.db.CategoryReferenceGuard
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.BudgetDao
import com.fernwallet.data.db.dao.read.CategoryDao
import com.fernwallet.data.db.dao.read.CreditCardDao
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.LoanDao
import com.fernwallet.data.db.dao.read.LoanRecordDao
import com.fernwallet.data.db.dao.read.PlannedPaymentRuleDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.read.TagAssociationDao
import com.fernwallet.data.db.dao.read.TagDao
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.dao.write.WriteAccountDao
import com.fernwallet.data.db.dao.write.WriteBudgetDao
import com.fernwallet.data.db.dao.write.WriteCategoryDao
import com.fernwallet.data.db.dao.write.WriteCreditCardDao
import com.fernwallet.data.db.dao.write.WriteExchangeRatesDao
import com.fernwallet.data.db.dao.write.WriteLoanDao
import com.fernwallet.data.db.dao.write.WriteLoanRecordDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.dao.write.WriteSettingsDao
import com.fernwallet.data.db.dao.write.WriteTagAssociationDao
import com.fernwallet.data.db.dao.write.WriteTagDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.TagAssociationEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.transfer.OrphanTransferChoice
import com.fernwallet.data.transfer.OrphanTransferResolution
import com.fernwallet.data.transfer.OrphanTransfers
import com.fernwallet.data.transfer.resolve
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject

/**
 * Backup export and import.
 *
 * Import is all-or-nothing: the file is read and validated first, a copy of the current wallet
 * is saved ([PreRestoreSnapshots]) so the import can be undone, and then every row is written in
 * one database transaction. If anything fails, the database is left as it was.
 */
@Suppress("LargeClass") // export, restore, undo and wipe share one lock and one transaction runner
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
    // Account images and the DataStore preferences (format 4). The defaults carry neither, so a caller
    // that has no use for them (a test of something else) gets the behaviour of format 3.
    private val backupMedia: BackupMedia = NoBackupMedia,
    private val backupPreferences: BackupPreferences = NoBackupPreferences,
) {
    // Reads the categories table inside the restore's own transaction; built here so no caller has to pass it.
    private val categoryReferences = CategoryReferenceGuard(categoryDao, transactionRunner)

    /**
     * Writes a backup of the wallet to the file at [zipFileUri]: format 4 by default, or the previous format
     * ([BackupFormat.PREVIOUS]); password protected if [options] has a password. Throws if the file can't be
     * written; the caller decides what to do with the partial file.
     */
    suspend fun exportToFile(
        zipFileUri: Uri,
        options: BackupExportOptions = BackupExportOptions(),
    ): BackupSummary = withContext(dispatchersProvider.io) {
        val descriptor = context.contentResolver.openFileDescriptor(zipFileUri, MODE_WRITE)
            ?: error("Couldn't open the backup file for writing")
        descriptor.use {
            FileOutputStream(it.fileDescriptor).use { out ->
                createBackup(out, options).also { _ ->
                    out.flush()
                    out.fd.sync()
                }
            }
        }
    }

    /**
     * Writes a complete backup to [output], which stays open. Nothing is written to disk but [output]: a
     * password protected backup is built in memory, encrypted and then written, so no readable copy of it
     * ever exists as a file. The plain bytes in memory are wiped afterwards. Throws [BackupTooLargeException]
     * if the backup would be more than a restore accepts, before anything is written for an encrypted one.
     */
    suspend fun createBackup(
        output: OutputStream,
        options: BackupExportOptions = BackupExportOptions(),
    ): BackupSummary = withContext(dispatchersProvider.io) {
        val password = options.password
        if (password == null) {
            write(output, options.format)
        } else {
            val buffer = BackupBuffer()
            try {
                val summary = write(buffer, options.format)
                val plain = buffer.bytes()
                BackupCrypto.encryptTo(output, plain.array, plain.length, password)
                summary.copy(encrypted = true)
            } finally {
                buffer.wipe()
            }
        }
    }

    private suspend fun write(sink: OutputStream, format: BackupFormat): BackupSummary = when (format) {
        BackupFormat.PREVIOUS -> writePrevious(sink)
        BackupFormat.CURRENT -> writeCurrent(sink)
    }

    private suspend fun writePrevious(sink: OutputStream): BackupSummary {
        val data = readCompleteData(Shape.PREVIOUS)
        BackupArchive.writeZip(sink, json.encodeToString(data))
        return data.summary(BackupWriteResult(mediaWritten = 0, mediaOmitted = 0))
    }

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun writeCurrent(sink: OutputStream): BackupSummary {
        val (data, media) = withMediaEntries(readCompleteData(Shape.CURRENT))
        val result = BackupArchive.write(sink, media) { json.encodeToStream(data, it) }
        return data.summary(result)
    }

    // The counts are of what is in the file, not of what was meant to go in.
    private fun FernWalletCompleteData.summary(result: BackupWriteResult): BackupSummary = BackupSummary(
        formatVersion = formatVersion,
        accounts = accounts.size,
        transactions = transactions.count { !it.isDeleted },
        mediaFiles = result.mediaWritten,
        encrypted = false,
        mediaOmitted = result.mediaOmitted,
    )

    /**
     * Account image paths become the names of `media/` entries; an image that isn't there (a path to
     * nothing, or a file that isn't ours) is dropped from the account, so the file has no dangling reference.
     */
    private fun withMediaEntries(data: FernWalletCompleteData): Pair<FernWalletCompleteData, List<BackupMediaSource>> {
        val sources = linkedMapOf<String, BackupMediaSource>()
        fun entryFor(path: String?): String? {
            val file = backupMedia.fileFor(path)
            val name = file?.let { BackupImages.MEDIA_PREFIX + it.name }?.takeIf(BackupImages::isValidEntryName)
            if (file != null && name != null) {
                sources.getOrPut(name) { BackupMediaSource(name) { FileInputStream(file) } }
            }
            return name
        }
        val accounts = data.accounts.map {
            it.copy(
                customLogoPath = entryFor(it.customLogoPath),
                backgroundImagePath = entryFor(it.backgroundImagePath)
            )
        }
        return data.copy(accounts = accounts) to sources.values.toList()
    }

    /** The previous exporter's JSON (format 2 or 3): kept for tests and for [BackupFormat.PREVIOUS]. */
    suspend fun generateJsonBackup(): String {
        return withContext(dispatchersProvider.io) {
            json.encodeToString(readCompleteData(Shape.PREVIOUS))
        }
    }

    /** What a read of the wallet is for: [PREVIOUS] and [CURRENT] are exports, [SNAPSHOT] a copy for Undo. */
    private enum class Shape { PREVIOUS, CURRENT, SNAPSHOT }

    private suspend fun readCompleteData(shape: Shape): FernWalletCompleteData {
        // Read before the transaction: DataStore is not part of the database.
        val preferences = if (shape == Shape.PREVIOUS) null else HashMap(backupPreferences.read())
        // One read transaction, so the backup is a consistent snapshot of the wallet.
        return transactionRunner.run {
            val rates = exchangeRatesDao.findAllRates()
            FernWalletCompleteData(
                formatVersion = when {
                    // A copy for Undo and a format 4 export record preferences, so they are 4.
                    shape != Shape.PREVIOUS -> FernWalletCompleteData.CURRENT_FORMAT_VERSION
                    // Format 3 only when rates are recorded: older versions then refuse the file rather
                    // than restore it without the rates the user can't download again.
                    rates.isEmpty() -> FernWalletCompleteData.FORMAT_VERSION_WITHOUT_RATES
                    else -> FernWalletCompleteData.FORMAT_VERSION_WITH_RATES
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
                sharedPrefs = getSharedPrefsData(extended = shape != Shape.PREVIOUS),
                tags = tagsReader.findAll(),
                tagAssociations = tagAssociationReader.findAll(),
                creditCards = creditCardDao.findAll(),
                creditCardStatements = creditCardDao.findAllStatements(),
                exchangeRates = rates,
                dataStorePrefs = preferences,
            )
        }
    }

    private fun getSharedPrefsData(extended: Boolean): HashMap<String, String> {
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

        if (extended) {
            hashmap[SharedPrefs.START_DATE_OF_MONTH] =
                sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1).toString()
            hashmap[SharedPrefs.HIDE_INCOME] = sharedPrefs.getBoolean(SharedPrefs.HIDE_INCOME, false).toString()
            hashmap[SharedPrefs.CATEGORY_SORT_ORDER] =
                sharedPrefs.getInt(SharedPrefs.CATEGORY_SORT_ORDER, 0).toString()
        }

        return hashmap
    }

    /**
     * Imports the backup file at [backupFileUri]. A password protected file needs [password]: without it the
     * result is [ImportFailure.PASSWORD_REQUIRED], with a wrong one [ImportFailure.WRONG_PASSWORD_OR_CORRUPTED],
     * and in both cases nothing was read into the wallet. The password is not kept or logged.
     */
    suspend fun importBackupFile(
        backupFileUri: Uri,
        orphanFallbackTitle: String? = null,
        chooseOrphanTransfers: suspend (OrphanTransfers) -> OrphanTransferChoice? = { null },
        password: CharArray? = null,
        onProgress: suspend (progressPercent: Double) -> Unit
    ): ImportResult = importFrom(
        read = {
            val descriptor = context.contentResolver.openFileDescriptor(backupFileUri, MODE_READ)
                ?: throw BackupImportException(ImportFailure.NOT_A_BACKUP)
            descriptor.use { readBackup(FileInputStream(it.fileDescriptor), password) }
        },
        orphanFallbackTitle = orphanFallbackTitle,
        chooseOrphanTransfers = chooseOrphanTransfers,
        onProgress = onProgress,
    )

    /** [importBackupFile] for a stream (read to its end, not closed): what a file read back from a backup folder is. */
    suspend fun importBackup(
        input: InputStream,
        orphanFallbackTitle: String? = null,
        chooseOrphanTransfers: suspend (OrphanTransfers) -> OrphanTransferChoice? = { null },
        password: CharArray? = null,
        onProgress: suspend (progressPercent: Double) -> Unit = {},
    ): ImportResult = importFrom(
        read = { readBackup(input, password) },
        orphanFallbackTitle = orphanFallbackTitle,
        chooseOrphanTransfers = chooseOrphanTransfers,
        onProgress = onProgress,
    )

    private suspend fun importFrom(
        read: () -> Loaded,
        orphanFallbackTitle: String?,
        chooseOrphanTransfers: suspend (OrphanTransfers) -> OrphanTransferChoice?,
        onProgress: suspend (Double) -> Unit,
    ): ImportResult = withContext(dispatchersProvider.io) {
        val token = importToken()
        try {
            val loaded = try {
                read()
            } catch (e: BackupImportException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw BackupImportException(ImportFailure.CORRUPTED, e)
            }
            onProgress(PROGRESS_READ)
            importLoaded({ loaded }, onProgress, orphanFallbackTitle, chooseOrphanTransfers, token)
        } catch (e: BackupImportException) {
            Timber.e(e, "Backup import failed: ${e.failure}")
            failedImport(e.failure)
        } catch (e: OutOfMemoryError) {
            // A file under the size limit can still be more than this device's heap can hold (REL-03).
            Timber.e("Backup import ran out of memory")
            failedImport(ImportFailure.TOO_LARGE)
        }
    }

    /** What a backup file holds, ready to import: the data and the images it carries. */
    private class Loaded(val data: FernWalletCompleteData, val media: Map<String, ByteArray>)

    /**
     * Reads, decrypts (if it is password protected), checks and decodes a backup. Nothing of it reaches
     * the wallet: a wrong password or any changed byte fails here, before a single row is looked at.
     */
    private fun readBackup(input: InputStream, password: CharArray?): Loaded {
        val buffered = BufferedInputStream(input)
        if (!BackupCrypto.isEncrypted(BackupArchive.peek(buffered, BackupCrypto.MAGIC_SIZE))) {
            return load(BackupArchive.readContents(buffered))
        }
        if (password == null) throw BackupImportException(ImportFailure.PASSWORD_REQUIRED)
        val encrypted = BackupArchive.readFully(buffered, BackupCrypto.MAX_FILE_BYTES)
        return readEncrypted(encrypted.array, encrypted.length, password)
    }

    // Decrypting authenticates everything first; the decrypted ZIP only lives in this array and is wiped.
    private fun readEncrypted(file: ByteArray, length: Int, password: CharArray?): Loaded {
        if (password == null) throw BackupImportException(ImportFailure.PASSWORD_REQUIRED)
        val plain = BackupCrypto.decrypt(file, length, password)
        try {
            return load(BackupArchive.readContents(ByteArrayInputStream(plain)))
        } finally {
            plain.fill(0)
        }
    }

    private fun load(contents: BackupContents): Loaded = Loaded(decode(contents), contents.media)

    @OptIn(ExperimentalSerializationApi::class)
    private fun decode(contents: BackupContents): FernWalletCompleteData {
        val data = try {
            if (contents.utf8) {
                json.decodeFromStream<FernWalletCompleteData>(
                    ByteArrayInputStream(contents.json, 0, contents.jsonLength)
                )
            } else {
                json.decodeFromString<FernWalletCompleteData>(BackupArchive.decode(contents.json, contents.jsonLength))
            }
        } catch (e: IllegalArgumentException) {
            // Includes SerializationException: malformed JSON or unexpected values.
            throw BackupImportException(ImportFailure.CORRUPTED, e)
        } catch (e: java.io.IOException) {
            throw BackupImportException(ImportFailure.CORRUPTED, e)
        }
        return data.also(::checkVersion)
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
    ): ImportResult = importLoaded(
        { Loaded(parse(jsonString), emptyMap()) },
        onProgress,
        orphanFallbackTitle,
        chooseOrphanTransfers,
        token,
    )

    private suspend fun importLoaded(
        load: () -> Loaded,
        onProgress: suspend (Double) -> Unit,
        orphanFallbackTitle: String?,
        chooseOrphanTransfers: suspend (OrphanTransfers) -> OrphanTransferChoice?,
        token: Int,
    ): ImportResult = withContext(dispatchersProvider.io) {
        walletWrites.withLock {
            if (!importAllowed(token)) return@withLock failedImport(ImportFailure.CANCELLED)
            importLocked(load, onProgress, orphanFallbackTitle, chooseOrphanTransfers)
        }
    }

    /**
     * Reads and checks a backup the way a restore would, without touching the wallet: a password protected one
     * is decrypted, the archive and its images are validated and the JSON is decoded. Returns what the file
     * holds, or throws [BackupImportException]. Used to verify a backup that was just written.
     */
    suspend fun inspectBackup(input: InputStream, password: CharArray? = null): BackupSummary =
        withContext(dispatchersProvider.io) { readBackup(input, password).summary(password != null) }

    /** [inspectBackup] for a backup already in memory (the first [length] bytes of [bytes]): no second copy. */
    suspend fun inspectBackup(bytes: ByteArray, length: Int, password: CharArray? = null): BackupSummary =
        withContext(dispatchersProvider.io) {
            val loaded = if (BackupCrypto.isEncrypted(bytes.copyOf(minOf(length, BackupCrypto.MAGIC_SIZE)))) {
                readEncrypted(bytes, length, password)
            } else {
                load(BackupArchive.readContents(ByteArrayInputStream(bytes, 0, length)))
            }
            loaded.summary(password != null)
        }

    private fun Loaded.summary(encrypted: Boolean): BackupSummary = BackupSummary(
        formatVersion = data.formatVersion,
        accounts = data.accounts.size,
        transactions = data.transactions.count { !it.isDeleted },
        mediaFiles = media.size,
        encrypted = encrypted,
    )

    /**
     * Runs [block] while no restore, Undo, repair or "Delete all data" is writing the wallet, so a backup
     * can be made final knowing the wallet wasn't erased meanwhile. [WalletAccess.Wiped] if "Delete all data"
     * ran since [token] (from [importToken]) or is unfinished; [WalletAccess.Busy] if a restore still holds
     * the wallet after [waitMillis] (it may be waiting for the user's answer).
     */
    suspend fun <T> withStableWallet(token: Int, waitMillis: Long, block: suspend () -> T): WalletAccess<T> =
        withContext(dispatchersProvider.io) {
            var locked = false
            try {
                // The flag, not the result, says whether the lock was taken: a timeout can drop a finished block.
                withTimeoutOrNull(waitMillis) {
                    walletWrites.lock()
                    locked = true
                }
                when {
                    !locked -> WalletAccess.Busy
                    !importAllowed(token) -> WalletAccess.Wiped
                    else -> WalletAccess.Granted(block())
                }
            } finally {
                if (locked) walletWrites.unlock()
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

    // Each early return is a refusal before anything is written; one pipeline, with its cleanup in one `finally`,
    // reads better than five functions that would each have to know what the others made.
    @Suppress("ReturnCount", "ThrowsCount", "CyclomaticComplexMethod", "NestedBlockDepth")
    private suspend fun importLocked(
        load: () -> Loaded,
        onProgress: suspend (Double) -> Unit,
        orphanFallbackTitle: String?,
        chooseOrphanTransfers: suspend (OrphanTransfers) -> OrphanTransferChoice?,
    ): ImportResult {
        val loaded = try {
            load()
        } catch (e: BackupImportException) {
            Timber.e(e, "Backup import failed: ${e.failure}")
            return failedImport(e.failure)
        }
        val parsed = loaded.data
        onProgress(PROGRESS_PARSED)

        // Nothing has been written yet: no copy, no transaction.
        val prepared = prepare(parsed) ?: return failedImport(ImportFailure.CORRUPTED)
        val choice = if (prepared.orphans.isEmpty) {
            null
        } else {
            chooseOrphanTransfers(prepared.orphans) ?: return failedImport(ImportFailure.CANCELLED)
        }
        val resolution = choice?.let { prepared.orphans.resolve(it, orphanFallbackTitle) }

        // Everything this attempt made before the transaction commits (the new image files and the copy for Undo)
        // is removed again on any way out that isn't a commit: a refusal, a failure, a cancellation or an OOM.
        val stored = mutableListOf<String>()
        var snapshot: java.io.File? = null
        var committed = false
        val restored = try {
            // The images are decoded and stored before the copy and the transaction, under new names: a bad image
            // refuses the import with the wallet untouched.
            val accountsToWrite = try {
                storeMedia(prepared.accounts, parsed.formatVersion, loaded.media, stored)
            } catch (e: BackupImportException) {
                Timber.e(e, "Backup import refused: an image can't be read")
                return failedImport(e.failure)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Backup import failed while storing images; nothing was changed")
                return failedImport(ImportFailure.SAVE_FAILED)
            }

            snapshot = try {
                savePreRestoreCopyUnlessWalletIsEmpty()
            } catch (e: BackupTooLargeException) {
                // A copy that Undo couldn't read back is no copy: refuse, rather than change the wallet without one.
                Timber.e("The pre-restore copy would be too large to restore")
                return failedImport(ImportFailure.TOO_LARGE)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Without a copy of the current data, don't risk changing it.
                Timber.e(e, "Couldn't save the pre-restore copy")
                return failedImport(ImportFailure.SAVE_FAILED)
            }
            onProgress(PROGRESS_SNAPSHOT)

            try {
                replacingWallet {
                    // The user may have taken a while to answer: write only what they were shown.
                    if (resolution != null && prepare(parsed) != prepared) {
                        throw BackupImportException(ImportFailure.CHANGED)
                    }
                    val data = prepared.resolvedData(resolution)
                    removeWalletCopies(prepared, resolution)
                    Restored(data, insertDataToDb(data, accountsToWrite))
                }.also { committed = true }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Backup import failed while saving; nothing was changed")
                return failedImport((e as? BackupImportException)?.failure ?: ImportFailure.SAVE_FAILED)
            } finally {
                dataObserver.post(DataWriteEvent.AllDataChange)
            }
        } finally {
            if (!committed) {
                discardMedia(stored)
                snapshot?.let { withContext(NonCancellable) { preRestoreSnapshots.delete(it) } }
            }
        }
        val completeData = restored.data
        preRestoreSnapshots.prune()
        applyPreferences(completeData, exact = false)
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
            budgetsMissingCategories = restored.budgetLosses.toImmutableList(),
        )
    }

    /**
     * The accounts as they are written: from format 4 on, an account's image fields name `media/` entries,
     * and each is replaced by the path of a new private copy ([BackupMedia.storeLogo], [BackupMedia.storeBackground],
     * appended to [stored] as they are made). A name with no entry, or one that isn't a valid entry name (an
     * absolute path, say), becomes no image at all; earlier formats keep their paths as they always did.
     */
    private suspend fun storeMedia(
        accounts: List<AccountEntity>,
        formatVersion: Int,
        media: Map<String, ByteArray>,
        stored: MutableList<String>,
    ): List<AccountEntity> {
        if (formatVersion < FernWalletCompleteData.FORMAT_VERSION_WITH_MEDIA) return accounts
        return accounts.map { account ->
            val logo = account.customLogoPath?.let(media::get)?.let { backupMedia.storeLogo(it) }?.also(stored::add)
            val background = account.backgroundImagePath?.let(media::get)
                ?.let { backupMedia.storeBackground(it) }?.also(stored::add)
            account.copy(customLogoPath = logo, backgroundImagePath = background)
        }
    }

    private suspend fun discardMedia(paths: List<String>) {
        if (paths.isNotEmpty()) withContext(NonCancellable) { backupMedia.discard(paths) }
    }

    /** The backup merged into the wallet, or null if a transaction can't be attributed to an account. */
    private suspend fun prepare(parsed: FernWalletCompleteData): PreparedImport? {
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

    private fun PreparedImport.resolvedData(resolution: OrphanTransferResolution?): FernWalletCompleteData {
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

    /**
     * [transactionRunner] for a write that replaces the whole wallet. [DataObserver.walletReplacements] is raised
     * inside the transaction, before it can commit, so a bulk Undo that checks it inside its own transaction cannot
     * interleave. It is taken back only when [block] itself fails: that always rolls the transaction back, so nothing
     * was replaced. A failure or cancellation that arrives after the block (while committing, or after the commit
     * was made) leaves it raised: the wallet may have been replaced, and an Undo then refuses.
     */
    private suspend fun <T> replacingWallet(block: suspend () -> T): T {
        var rolledBack = false
        return try {
            transactionRunner.run {
                dataObserver.markWalletReplaced()
                try {
                    block()
                } catch (e: Throwable) {
                    rolledBack = true
                    throw e
                }
            }
        } catch (e: Throwable) {
            if (rolledBack) dataObserver.cancelWalletReplacement()
            throw e
        }
    }

    private suspend fun deleteWithTags(id: UUID) {
        transactionWriter.deleteById(id)
        tagAssociationWriter.deleteAssociationsByAssociateId(id)
    }

    // Chunked: SQLite limits the number of query parameters.
    private suspend fun findTransactions(ids: List<UUID>): List<TransactionEntity> =
        ids.chunked(QUERY_CHUNK).flatMap { transactionDao.findByIds(it) }.sortedBy { it.id }

    private suspend fun findTags(ids: List<UUID>): List<TagAssociationEntity> =
        ids.chunked(QUERY_CHUNK).flatMap { tagAssociationReader.findAllByAssociatedIds(it) }

    private suspend fun baseCurrency(data: FernWalletCompleteData): String =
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
            replacingWallet {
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
    suspend fun undoLastImport(): Boolean = undoLastImportReporting() != null

    /**
     * [undoLastImport] that also says which budgets are as they were before the import but list categories that are
     * in no category of the wallet (an older version left them so): restored exactly, never widened, and named
     * here so the user is told. Null if nothing was restored.
     */
    suspend fun undoLastImportReporting(): UndoReport? = withContext(dispatchersProvider.io) {
        val token = importToken()
        walletWrites.withLock { if (importAllowed(token)) undoLastImportLocked() else null }
    }

    private suspend fun undoLastImportLocked(): UndoReport? {
        val snapshot = preRestoreSnapshots.latest() ?: return null
        return try {
            val data = snapshot.inputStream().use { decode(BackupArchive.readContents(it)) }
            // The DataStore goes first, and back again if the rows then fail: the copy is only deleted once both are
            // restored, so a failure of either leaves Undo to try again, never half done with nothing to retry from.
            val saved = data.dataStorePrefs
            val before = if (saved != null) backupPreferences.read() else null
            if (saved != null) backupPreferences.apply(saved, exact = true)
            val budgetLosses = try {
                replacingWallet {
                    // A copy made by an older version has no rates: keep the wallet's then.
                    deleteAllWalletData(includingRates = data.exchangeRates != null)
                    // Exactly the previous rows: they came from this database, so no re-validation.
                    insertDataToDb(data, data.accounts, exactRates = true)
                }
            } catch (e: Throwable) {
                if (before != null) {
                    withContext(
                        NonCancellable
                    ) { runCatching { backupPreferences.apply(before, exact = true) } }
                }
                throw e
            }
            applySharedPrefs(data)
            preRestoreSnapshots.delete(snapshot)
            UndoReport(budgetLosses)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Couldn't undo the last import")
            null
        } finally {
            dataObserver.post(DataWriteEvent.AllDataChange)
        }
    }

    private fun parse(jsonString: String): FernWalletCompleteData {
        val data = try {
            json.decodeFromString<FernWalletCompleteData>(jsonString)
        } catch (e: IllegalArgumentException) {
            // Includes SerializationException: malformed JSON or unexpected values.
            throw BackupImportException(ImportFailure.CORRUPTED, e)
        }
        return data.also(::checkVersion)
    }

    private fun checkVersion(data: FernWalletCompleteData) {
        if (data.formatVersion > FernWalletCompleteData.CURRENT_FORMAT_VERSION) {
            throw BackupImportException(ImportFailure.NEWER_VERSION)
        }
    }

    // Streamed to the file as UTF-8 (format 4): a large wallet is never held as one string. The copy keeps
    // the account image paths as they are: the files stay where they are, so Undo finds them.
    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun savePreRestoreCopyUnlessWalletIsEmpty(): java.io.File? {
        val current = readCompleteData(Shape.SNAPSHOT)
        if (!current.hasRestorableRows()) return null
        preRestoreSnapshots.save(System.currentTimeMillis()) { out ->
            BackupArchive.write(out, media = emptyList()) { json.encodeToStream(current, it) }
        }
        return preRestoreSnapshots.latest()
    }

    // Any row the import can overwrite counts, not just accounts and categories: a wallet with
    // only tags, loans, budgets or settings must be restorable too. Shared preferences are not
    // considered: they always have values (defaults on a fresh install), so they'd make every
    // wallet look non-empty; they're still included in the copy whenever one is saved.
    private fun FernWalletCompleteData.hasRestorableRows(): Boolean = listOf(
        accounts, budgets, categories, loanRecords, loans, plannedPaymentRules, settings,
        transactions, tags, tagAssociations, creditCards, creditCardStatements, exchangeRates.orEmpty(),
    ).any { it.isNotEmpty() }

    // Accounts and categories in the backup are the same records as the wallet's if they share
    // an id, or, failing that, if they are each other's only match by name (see [matchAccounts]).
    // Merged records take the wallet's id in every field that references them.
    private suspend fun mergeWithExistingRecords(parsed: FernWalletCompleteData): FernWalletCompleteData {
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

    private suspend fun importableAccounts(completeData: FernWalletCompleteData): List<AccountEntity> = with(
        accountMapper
    ) {
        // An account without a currency is in the backup's base currency, not in the wallet's before the restore.
        val baseCurrency = baseCurrency(completeData)
        completeData.accounts.mapNotNull { entity ->
            val currency = entity.currency?.takeIf { it.isNotBlank() } ?: baseCurrency
            // A blank name stays blank in the data; only the screens show a label for it.
            val importable = entity.copy(currency = currency).toDomain().getOrNull()?.toEntity()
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

    /**
     * Must run inside [transactionRunner]: either every write is kept or none is. Returns the budgets written that list
     * categories which are in no category of the wallet (see [CategoryReferenceGuard.categoryLosses]): the categories
     * are saved first, so a budget is only named if the backup, or the wallet, really lacks one of its categories.
     */
    private suspend fun insertDataToDb(
        completeData: FernWalletCompleteData,
        accounts: List<AccountEntity>,
        exactRates: Boolean = false,
    ): List<BudgetCategoryLoss> {
        accountWriter.saveMany(accounts)
        categoryWriter.saveMany(completeData.categories)
        transactionWriter.saveMany(completeData.transactions)
        // A budget whose categories are all missing is kept as it is, never emptied (that would cover every category).
        budgetWriter.saveMany(completeData.budgets)
        val budgetLosses = categoryReferences.categoryLosses(completeData.budgets)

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
        return budgetLosses
    }

    /**
     * Applies the backup's preferences after its rows are saved. Each is checked: a value that isn't one
     * the app offers is ignored. Security settings are never loosened: a backup can turn the app lock on,
     * never off. With [exact] (Undo) the DataStore preferences go back to the copy, including being unset.
     */
    private suspend fun applyPreferences(completeData: FernWalletCompleteData, exact: Boolean) {
        applySharedPrefs(completeData)
        val stored = completeData.dataStorePrefs ?: return // an older file: the wallet's own stay
        try {
            backupPreferences.apply(stored, exact)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The rows are saved and the import stands; these settings can be set again by hand.
            Timber.e(e, "Couldn't restore the app preferences")
        }
    }

    private fun applySharedPrefs(completeData: FernWalletCompleteData) {
        val prefs = completeData.sharedPrefs
        sharedPrefs.putBoolean(
            SharedPrefs.SHOW_NOTIFICATIONS,
            (prefs[SharedPrefs.SHOW_NOTIFICATIONS] ?: "true").toBoolean()
        )

        prefs[SharedPrefs.PLANNED_REMINDER_DAYS]?.toIntOrNull()
            ?.takeIf { it in SharedPrefs.PLANNED_REMINDER_DAY_OPTIONS }
            ?.let { sharedPrefs.putInt(SharedPrefs.PLANNED_REMINDER_DAYS, it) }

        // Importing a backup may turn the app lock on, but must never silently turn it off
        // on a device where the user has enabled it.
        val appLockCurrentlyEnabled = sharedPrefs.getBoolean(SharedPrefs.APP_LOCK_ENABLED, false)
        val appLockInBackup = (prefs[SharedPrefs.APP_LOCK_ENABLED] ?: "false").toBoolean()
        sharedPrefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, appLockCurrentlyEnabled || appLockInBackup)

        sharedPrefs.putBoolean(
            SharedPrefs.HIDE_CURRENT_BALANCE,
            (prefs[SharedPrefs.HIDE_CURRENT_BALANCE] ?: "false").toBoolean()
        )

        sharedPrefs.putBoolean(
            SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE,
            (prefs[SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE] ?: "false").toBoolean()
        )

        // Added in format 4: absent in older files, which leave these as they are.
        prefs[SharedPrefs.START_DATE_OF_MONTH]?.toIntOrNull()?.takeIf { it in START_DAY_RANGE }
            ?.let { sharedPrefs.putInt(SharedPrefs.START_DATE_OF_MONTH, it) }
        prefs[SharedPrefs.HIDE_INCOME]?.toBooleanStrictOrNull()
            ?.let { sharedPrefs.putBoolean(SharedPrefs.HIDE_INCOME, it) }
        // The reader of this setting falls back to the default for a number it doesn't know.
        prefs[SharedPrefs.CATEGORY_SORT_ORDER]?.toIntOrNull()?.takeIf { it in 0..MAX_SORT_ORDER }
            ?.let { sharedPrefs.putInt(SharedPrefs.CATEGORY_SORT_ORDER, it) }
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
        /** Present while "Delete all data" hasn't finished (written and removed by `LogoutLogic`). */
        fun wipeMarker(context: Context): File = File(context.filesDir, "wipe-pending")

        /** Imports, import undo and orphan repairs are serialized app-wide (this class isn't a singleton). */
        private val walletWrites = Mutex()

        /** "Delete all data" runs that committed in this process; guarded by [walletWrites]. */
        @Volatile
        private var wipes = 0
        private const val WIPE_WAIT_MS = 30_000L
        private const val QUERY_CHUNK = 500
        private val START_DAY_RANGE = 1..31
        private const val MAX_SORT_ORDER = 1000
        private const val MODE_READ = "r"

        // "wt" truncates: a backup written over a longer file must not leave the old tail behind.
        private const val MODE_WRITE = "wt"
        private const val PROGRESS_READ = 0.1
        private const val PROGRESS_PARSED = 0.3
        private const val PROGRESS_SNAPSHOT = 0.5
    }
}

/** The outcome of [BackupDataUseCase.withStableWallet]. */
sealed interface WalletAccess<out T> {
    class Granted<T>(val value: T) : WalletAccess<T>

    /** "Delete all data" ran, or hasn't finished: nothing may be written from data read before it. */
    data object Wiped : WalletAccess<Nothing>

    /** A restore or repair held the wallet for longer than was waited. */
    data object Busy : WalletAccess<Nothing>
}

private class Restored(val data: FernWalletCompleteData, val budgetLosses: List<BudgetCategoryLoss>)

private data class PreparedImport(
    val data: FernWalletCompleteData,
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
