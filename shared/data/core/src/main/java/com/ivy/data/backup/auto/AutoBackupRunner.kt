package com.ivy.data.backup.auto

import com.ivy.base.time.TimeProvider
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.backup.BackupExportOptions
import com.ivy.data.backup.BackupImportException
import com.ivy.data.backup.BackupSummary
import com.ivy.data.backup.WalletAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One scheduled (or "Back up now") backup into the folder the user picked (NEW-01).
 *
 * The order is what keeps the last good backup safe:
 * 1. The backup is built in memory while no restore or wipe is writing the wallet
 *    ([BackupDataUseCase.withStableWallet]), encrypted if the user chose that. If encryption is on and the
 *    password can't be read, the run fails: it never writes a plain file instead.
 * 2. It is written to `<name>.part`, then read back: the bytes must be exactly what was written and the file
 *    must open as a backup with the same number of accounts, transactions and images
 *    ([BackupDataUseCase.inspectBackup]).
 * 3. Only then is it renamed to its final name (again with the wallet held, so "Delete all data" can't have
 *    run in between and left a pre-wipe file behind), and only after that are older backups deleted, the
 *    newest [AutoBackupConfig.keep] kept.
 *
 * Any failure or cancellation deletes the `.part` file and leaves every earlier backup as it was. A `.part`
 * file left by a killed process is deleted by the next run. Nothing of the backup is ever written anywhere
 * but the folder, and nothing of it is logged.
 */
@Singleton
class AutoBackupRunner @Inject constructor(
    private val backup: BackupDataUseCase,
    private val store: AutoBackupStore,
    private val vault: BackupCredentialVault,
    private val folders: BackupFolders,
    private val time: TimeProvider,
) {
    private val running = Mutex()

    /** How long a run waits for a restore to let go of the wallet. Settable for tests. */
    internal var waitForWalletMillis = WAIT_FOR_WALLET_MILLIS

    @Suppress("TooGenericExceptionCaught", "ReturnCount")
    suspend fun run(): AutoBackupOutcome {
        val config = store.config()
        val folderUri = config.folderUri
        if (!config.enabled || folderUri == null) return AutoBackupOutcome.Skipped
        if (!running.tryLock()) return AutoBackupOutcome.AlreadyRunning
        try {
            return runLocked(config, folderUri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            Timber.e("Scheduled backup ran out of memory")
            return failed(AutoBackupFailure.OUT_OF_MEMORY, retry = false)
        } catch (e: Exception) {
            val failure = classify(e)
            // The type says what went wrong; the message may carry a file name, never data.
            Timber.e("Scheduled backup failed: ${e.javaClass.simpleName} -> $failure")
            return failed(failure.first, failure.second)
        } finally {
            running.unlock()
        }
    }

    @Suppress("ReturnCount", "LongMethod")
    private suspend fun runLocked(config: AutoBackupConfig, folderUri: String): AutoBackupOutcome {
        val folder = folders.open(folderUri)
        if (!folder.isAccessible()) return failed(AutoBackupFailure.PERMISSION_REVOKED, retry = false)

        val password: CharArray? = if (config.encrypted) {
            vault.load() ?: return failed(AutoBackupFailure.CREDENTIALS_UNAVAILABLE, retry = false)
        } else {
            null
        }
        try {
            val token = backup.importToken()
            val built = when (val access = backup.withStableWallet(token, waitForWalletMillis) { build(password) }) {
                is WalletAccess.Granted -> access.value
                WalletAccess.Wiped -> return AutoBackupOutcome.Skipped
                WalletAccess.Busy -> return failed(AutoBackupFailure.WALLET_BUSY, retry = true)
            }

            val now = time.utcNow()
            val finalName = BackupFileNames.complete(now, encrypted = password != null)
            removeStaleParts(folder)
            val part = writeAndVerify(folder, built, password, BackupFileNames.partial(finalName))

            val committed = try {
                when (
                    val access = backup.withStableWallet(token, waitForWalletMillis) {
                        commit(folder, part, finalName, built, password)
                    }
                ) {
                    is WalletAccess.Granted -> access.value
                    WalletAccess.Wiped -> {
                        discard(folder, part)
                        return AutoBackupOutcome.Skipped
                    }
                    WalletAccess.Busy -> {
                        discard(folder, part)
                        return failed(AutoBackupFailure.WALLET_BUSY, retry = true)
                    }
                }
            } catch (e: Throwable) {
                discard(folder, part)
                throw e
            }

            val deleted = prune(folder, committed, config.keep)
            val at = time.utcNow().toEpochMilli()
            if (store.config().enabled) store.recordSuccess(at, committed.name, built.bytes.size.toLong())
            return AutoBackupOutcome.Succeeded(committed.name, built.bytes.size.toLong(), deleted)
        } finally {
            password?.fill('\u0000')
        }
    }

    private class Built(val bytes: ByteArray, val summary: BackupSummary, val digest: ByteArray)

    private suspend fun build(password: CharArray?): Built {
        val out = ByteArrayOutputStream()
        val summary = backup.createBackup(out, BackupExportOptions(password = password))
        val bytes = out.toByteArray()
        return Built(bytes, summary, sha256(bytes))
    }

    /** Writes [built] to a new file called [name] and reads it back; throws, after deleting the file, if wrong. */
    private suspend fun writeAndVerify(
        folder: BackupFolder,
        built: Built,
        password: CharArray?,
        name: String,
    ): BackupFolderFile {
        val mime = if (password == null) MIME_ZIP else MIME_BINARY
        val file = folder.create(name, mime)
        try {
            folder.openWrite(file).use {
                it.write(built.bytes)
                it.flush()
            }
            verify(folder, file, built, password)
            return file
        } catch (e: Throwable) {
            discard(folder, file)
            throw e
        }
    }

    private suspend fun verify(folder: BackupFolder, file: BackupFolderFile, built: Built, password: CharArray?) {
        val readBack = folder.openRead(file).use { it.readAtMost(built.bytes.size + 1) }
        val sameBytes = readBack.size == built.bytes.size && MessageDigest.isEqual(sha256(readBack), built.digest)
        // The same bytes also have to be a backup that can be restored, with what was exported.
        val found = if (sameBytes) {
            try {
                backup.inspectBackup(ByteArrayInputStream(readBack), password)
            } catch (e: BackupImportException) {
                null
            }
        } else {
            null
        }
        if (found != built.summary) throw VerificationException()
    }

    /** Makes the verified [part] a complete backup. Called with the wallet held. */
    private suspend fun commit(
        folder: BackupFolder,
        part: BackupFolderFile,
        finalName: String,
        built: Built,
        password: CharArray?,
    ): BackupFolderFile {
        val renamed = folder.rename(part, finalName)
        if (renamed != null) return renamed
        // A provider without rename: write the same bytes under the final name, check them again, drop the part.
        val copy = writeAndVerify(folder, built, password, finalName)
        discard(folder, part)
        return copy
    }

    private fun removeStaleParts(folder: BackupFolder) {
        folder.list().filter { BackupFileNames.isPartial(it.name) }.forEach { runCatching { folder.delete(it) } }
    }

    /** Deletes [file], which this run created, even when the run is being cancelled. */
    private suspend fun discard(folder: BackupFolder, file: BackupFolderFile): Unit = withContext(NonCancellable) {
        try {
            folder.delete(file)
        } catch (e: IOException) {
            Timber.w("Couldn't remove an unfinished backup file")
        } catch (e: SecurityException) {
            Timber.w("Couldn't remove an unfinished backup file")
        }
    }

    /** Deletes the backups beyond [keep]; a file that can't be deleted stays and doesn't fail the run. */
    private fun prune(folder: BackupFolder, newest: BackupFolderFile, keep: Int): Int = try {
        BackupFileNames.obsolete(
            folder.list(),
            newest,
            keep
        ).count { runCatching { folder.delete(it) }.getOrDefault(false) }
    } catch (e: IOException) {
        0
    } catch (e: SecurityException) {
        0
    }

    private fun failed(failure: AutoBackupFailure, retry: Boolean): AutoBackupOutcome {
        // Cleared by "Delete all data" or turned off meanwhile: there is nothing left to report to.
        if (store.config().enabled) store.recordFailure(time.utcNow().toEpochMilli(), failure)
        return AutoBackupOutcome.Failed(failure, retry)
    }

    private fun classify(e: Exception): Pair<AutoBackupFailure, Boolean> = when (e) {
        is BackupFolderUnavailableException -> AutoBackupFailure.PERMISSION_REVOKED to false
        is BackupFolderFullException -> AutoBackupFailure.STORAGE_FULL to false
        is VerificationException -> AutoBackupFailure.VERIFICATION_FAILED to true
        is IOException -> (if (e.isNoSpace()) AutoBackupFailure.STORAGE_FULL else AutoBackupFailure.WRITE_FAILED).let {
            it to (it == AutoBackupFailure.WRITE_FAILED)
        }
        is SecurityException -> AutoBackupFailure.PERMISSION_REVOKED to false
        else -> AutoBackupFailure.UNKNOWN to false
    }

    private class VerificationException(cause: Throwable? = null) : IOException("Backup didn't read back", cause)

    private fun java.io.InputStream.readAtMost(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER)
        var total = 0
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw VerificationException()
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    private companion object {
        const val WAIT_FOR_WALLET_MILLIS = 60_000L
        const val MIME_ZIP = "application/zip"
        const val MIME_BINARY = "application/octet-stream"
        const val BUFFER = 64 * 1024
    }
}
