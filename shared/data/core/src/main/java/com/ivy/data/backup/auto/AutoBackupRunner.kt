package com.ivy.data.backup.auto

import com.ivy.base.time.TimeProvider
import com.ivy.data.backup.BackupBuffer
import com.ivy.data.backup.BackupBytes
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.backup.BackupExportOptions
import com.ivy.data.backup.BackupImportException
import com.ivy.data.backup.BackupSummary
import com.ivy.data.backup.BackupTooLargeException
import com.ivy.data.backup.WalletAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One scheduled (or "Back up now") backup into the folder the user picked (NEW-01).
 *
 * The order is what keeps the last good backup safe:
 * 1. The settings are read together with their revision ([AutoBackupStore.revision]). The backup is built in
 *    memory while no restore or wipe is writing the wallet ([BackupDataUseCase.withStableWallet]), encrypted if the
 *    settings say so. If encryption is on and the password can't be read, the run fails: it never writes a plain file.
 * 2. It is written to the folder and read back: the bytes must be exactly what was built, and what was built must open
 *    as a backup with the same number of accounts, transactions and images ([BackupDataUseCase.inspectBackup]).
 *    Where the provider can rename, the file is `<name>.part` until step 3. Where it can't, a marker
 *    `<name>.incomplete` is created first and the file is written under its final name next to it. Either way a file
 *    that is not finished is recognisable after a crash, and is never counted as a backup.
 * 3. It is published in one short step, with the wallet held and the settings locked: the rename, or deleting the
 *    marker. Only if the revision is still the one the run started with, so a backup made under settings that have
 *    changed meanwhile (encryption turned on, a password changed, the schedule turned off, another folder) is thrown
 *    away, never published, and made again. Nothing slow happens under those locks: the writing and the reading back
 *    are before them.
 * 4. Only then are older backups with Fern's own names beyond the newest [AutoBackupConfig.keep] deleted.
 *
 * Any failure or cancellation deletes the unfinished file (and marker) and leaves every earlier backup as it was.
 * Leftovers of a killed process are deleted by the next run. Nothing of the backup is ever written anywhere but the
 * folder, and nothing of it is logged.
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
        if (!store.config().isReady()) return AutoBackupOutcome.Skipped
        if (!running.tryLock()) return AutoBackupOutcome.AlreadyRunning
        try {
            repeat(MAX_ATTEMPTS) {
                val (config, revision) = store.transaction { store.config() to store.revision() }
                val folderUri = config.folderUri
                if (!config.isReady() || folderUri == null) return AutoBackupOutcome.Skipped
                val outcome = attempt(config, folderUri, revision)
                if (outcome != AutoBackupOutcome.Superseded) return outcome
            }
            return AutoBackupOutcome.Skipped // settings kept changing under it: the next run starts from the final ones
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

    private fun AutoBackupConfig.isReady(): Boolean = enabled && folderUri != null

    @Suppress("ReturnCount")
    private suspend fun attempt(config: AutoBackupConfig, folderUri: String, revision: Long): AutoBackupOutcome {
        val folder = folders.open(folderUri)
        if (!folder.isAccessible()) return failed(AutoBackupFailure.PERMISSION_REVOKED, retry = false)

        val password: CharArray? = if (config.encrypted) {
            vault.load() ?: return failed(AutoBackupFailure.CREDENTIALS_UNAVAILABLE, retry = false)
        } else {
            null
        }
        var built: Built? = null
        try {
            val token = backup.importToken()
            built = when (val access = backup.withStableWallet(token, waitForWalletMillis) { build(password) }) {
                is WalletAccess.Granted -> access.value
                WalletAccess.Wiped -> return AutoBackupOutcome.Skipped
                WalletAccess.Busy -> return failed(AutoBackupFailure.WALLET_BUSY, retry = true)
            }
            // Settings changed while it was built: don't even write it.
            if (store.revision() != revision) return AutoBackupOutcome.Superseded

            removeLeftovers(folder)
            val staged = stage(folder, built, password)
            val published = try {
                publish(folder, staged, token, revision)
            } catch (e: Throwable) {
                discard(folder, staged)
                throw e
            }
            return when (published) {
                is Published.Done -> finish(folder, published.file, built, config.keep)
                Published.Superseded -> discard(folder, staged).let { AutoBackupOutcome.Superseded }
                Published.Wiped -> discard(folder, staged).let { AutoBackupOutcome.Skipped }
                Published.Busy -> discard(folder, staged).let { failed(AutoBackupFailure.WALLET_BUSY, retry = true) }
            }
        } finally {
            password?.fill('\u0000')
            built?.wipe()
        }
    }

    // Not a pass-through: it is the one place the built bytes are wiped.
    @Suppress("UnnecessaryPassThroughClass")
    private class Built(val bytes: BackupBytes, val summary: BackupSummary, val digest: ByteArray) {
        fun wipe(): Unit = bytes.wipe()
    }

    private suspend fun build(password: CharArray?): Built {
        val out = BackupBuffer()
        val summary = backup.createBackup(out, BackupExportOptions(password = password))
        val bytes = out.bytes()
        return Built(bytes, summary, sha256(bytes.array, bytes.length))
    }

    /** A written, read back and checked file that isn't final yet, and the marker that says so if there is one. */
    private class Staged(val file: BackupFolderFile, val marker: BackupFolderFile?, val finalName: String)

    private sealed interface Published {
        class Done(val file: BackupFolderFile) : Published
        data object Superseded : Published
        data object Wiped : Published
        data object Busy : Published
    }

    /** Writes [built] to the folder in the way its provider allows, reads it back, and returns it unpublished. */
    private suspend fun stage(folder: BackupFolder, built: Built, password: CharArray?): Staged {
        val taken = folder.list().mapTo(mutableSetOf()) { it.name }
        val finalName = BackupFileNames.unused(time.utcNow(), encrypted = password != null, taken = taken)
        val mime = if (password == null) MIME_ZIP else MIME_BINARY
        val part = folder.create(BackupFileNames.partial(finalName), mime)
        val staged = if (folder.canRename(part)) {
            Staged(part, marker = null, finalName = finalName)
        } else {
            // No rename: the marker is created first and deleted last, so a crash never leaves a file that looks done.
            discard(folder, part)
            val marker = createMarker(folder, finalName)
            val file = createMarked(folder, finalName, mime, marker)
            Staged(file, marker, finalName)
        }
        try {
            check(
                staged.marker == null || staged.file.name == staged.finalName
            ) { "The provider changed the file name" }
            folder.openWrite(staged.file).use {
                it.write(built.bytes.array, 0, built.bytes.length)
                it.flush()
            }
            verify(folder, staged.file, built, password)
            return staged
        } catch (e: Throwable) {
            discard(folder, staged)
            throw e
        }
    }

    /** Creates the file [marker] marks. If that fails, the marker goes too, unless a file may have been left. */
    private suspend fun createMarked(
        folder: BackupFolder,
        name: String,
        mime: String,
        marker: BackupFolderFile,
    ): BackupFolderFile = try {
        folder.create(name, mime)
    } catch (e: BackupFolderCleanupException) {
        // A file that may be left without its handle keeps its marker: the next run removes both.
        throw e
    } catch (e: Throwable) {
        discard(folder, marker)
        throw e
    }

    private suspend fun createMarker(folder: BackupFolder, finalName: String): BackupFolderFile {
        val marker = folder.create(BackupFileNames.marker(finalName), MIME_BINARY)
        // Recovery pairs a marker with its file by name: a marker the provider renamed would pair with nothing.
        if (marker.name != BackupFileNames.marker(finalName)) {
            discard(folder, marker)
            throw IOException("The provider changed the marker name")
        }
        return marker
    }

    private suspend fun verify(folder: BackupFolder, file: BackupFolderFile, built: Built, password: CharArray?) {
        val sameBytes = folder.openRead(file).use { it.digest(built.bytes.length + 1L) }.let { (size, digest) ->
            size == built.bytes.length.toLong() && MessageDigest.isEqual(digest, built.digest)
        }
        // The bytes in the folder are the bytes that were built; they also have to be a backup that can be
        // restored, with what was exported. Checked on the bytes in memory, so there is no second copy of them.
        val found = if (sameBytes) {
            try {
                backup.inspectBackup(built.bytes.array, built.bytes.length, password)
            } catch (e: BackupImportException) {
                null
            }
        } else {
            null
        }
        val expected = built.summary
        val ok = found != null && found.formatVersion == expected.formatVersion &&
            found.accounts == expected.accounts && found.transactions == expected.transactions &&
            found.mediaFiles == expected.mediaFiles
        if (!ok) throw VerificationException()
    }

    /**
     * Makes the staged file a complete backup, as one short step with the wallet held and the settings locked. Nothing
     * here takes longer than one provider call.
     */
    private suspend fun publish(folder: BackupFolder, staged: Staged, token: Int, revision: Long): Published =
        when (
            val access = backup.withStableWallet(token, waitForWalletMillis) {
                store.transaction {
                    if (store.revision() != revision) {
                        null
                    } else if (staged.marker == null) {
                        folder.rename(staged.file, staged.finalName)
                            ?: throw IOException("The provider didn't rename the file")
                    } else {
                        if (!folder.delete(staged.marker)) throw IOException("The provider didn't delete the marker")
                        staged.file
                    }
                }
            }
        ) {
            is WalletAccess.Granted -> access.value?.let { Published.Done(it) } ?: Published.Superseded
            WalletAccess.Wiped -> Published.Wiped
            WalletAccess.Busy -> Published.Busy
        }

    private fun finish(folder: BackupFolder, file: BackupFolderFile, built: Built, keep: Int): AutoBackupOutcome {
        val deleted = prune(folder, file, keep)
        val at = time.utcNow().toEpochMilli()
        // Turned off, or cleared by "Delete all data", while it finished: there is nothing left to report to.
        if (store.config().enabled) {
            store.recordSuccess(at, file.name, built.bytes.length.toLong(), built.summary.mediaOmitted)
        }
        return AutoBackupOutcome.Succeeded(file.name, built.bytes.length.toLong(), deleted)
    }

    /** Deletes what an earlier run left unfinished: `.part` files, markers and the files the markers mark. */
    private fun removeLeftovers(folder: BackupFolder) {
        val files = folder.list()
        // Unfinished files first: if this is interrupted, the markers that still say so are left.
        val stuck = BackupFileNames.unfinished(files)
            .filterNot { runCatching { folder.delete(it) }.getOrDefault(false) }
            .mapTo(mutableSetOf()) { BackupFileNames.marker(it.name) }
        // A marker stays while its file does: it is what says the file is not a backup.
        BackupFileNames.leftovers(files).filter { it.name !in stuck }.forEach { runCatching { folder.delete(it) } }
    }

    /** Deletes [staged]'s file, then its marker (so an interrupted cleanup leaves the marker), even when cancelled. */
    private suspend fun discard(folder: BackupFolder, staged: Staged): Unit = withContext(NonCancellable) {
        // The marker goes only once its file is gone: while the file exists, the marker says it isn't a backup.
        if (discard(folder, staged.file)) staged.marker?.let { discard(folder, it) }
    }

    /** Deletes [file], which this run created, even when the run is being cancelled. */
    private suspend fun discard(folder: BackupFolder, file: BackupFolderFile): Boolean = withContext(NonCancellable) {
        try {
            folder.delete(file)
        } catch (e: IOException) {
            Timber.w("Couldn't remove an unfinished backup file")
            false
        } catch (e: SecurityException) {
            Timber.w("Couldn't remove an unfinished backup file")
            false
        }
    }

    /** Deletes the backups beyond [keep]; a file that can't be deleted stays and doesn't fail the run. */
    private fun prune(folder: BackupFolder, newest: BackupFolderFile, keep: Int): Int = try {
        BackupFileNames.obsolete(folder.list(), newest, keep)
            .count { runCatching { folder.delete(it) }.getOrDefault(false) }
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
        is BackupTooLargeException -> AutoBackupFailure.TOO_LARGE to false
        is VerificationException -> AutoBackupFailure.VERIFICATION_FAILED to true
        is IOException -> (if (e.isNoSpace()) AutoBackupFailure.STORAGE_FULL else AutoBackupFailure.WRITE_FAILED).let {
            it to (it == AutoBackupFailure.WRITE_FAILED)
        }
        is SecurityException -> AutoBackupFailure.PERMISSION_REVOKED to false
        else -> AutoBackupFailure.UNKNOWN to false
    }

    private class VerificationException : IOException("Backup did not read back")

    /** The size read (more than [limit] stops the read and counts as "too long") and the SHA-256 of what was read. */
    private fun InputStream.digest(limit: Long): Pair<Long, ByteArray> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER)
        var total = 0L
        while (total <= limit) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            digest.update(buffer, 0, read)
        }
        return total to digest.digest()
    }

    private fun sha256(bytes: ByteArray, length: Int): ByteArray =
        MessageDigest.getInstance("SHA-256").apply { update(bytes, 0, length) }.digest()

    private companion object {
        const val WAIT_FOR_WALLET_MILLIS = 60_000L
        const val MAX_ATTEMPTS = 3
        const val MIME_ZIP = "application/zip"
        const val MIME_BINARY = "application/octet-stream"
        const val BUFFER = 64 * 1024
    }
}
