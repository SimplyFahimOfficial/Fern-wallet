package com.fernwallet.data.backup.auto

import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.backup.BackupCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.inject.Inject
import javax.inject.Singleton

/** What Settings shows about scheduled backups. */
data class AutoBackupState(
    val config: AutoBackupConfig,
    val status: AutoBackupStatus,
    /** False if a folder is set but the app can no longer use it. */
    val folderAccessible: Boolean,
    /** True if the password for encrypted runs is saved and can be read. */
    val passwordReadable: Boolean,
    val nowMillis: Long,
)

/**
 * Everything Settings can do about scheduled backups, in one place. The rules live here, not in the screen:
 * - Every change to the settings or the saved password is one atomic step ([AutoBackupStore.transaction]) that also
 *   advances the revision, so changes can't overwrite each other and a backup that was being made under the old
 *   settings is never published (see [AutoBackupRunner]).
 * - Turning encryption on needs a password of [BackupCrypto.MIN_PASSWORD_LENGTH] to [BackupCrypto.MAX_PASSWORD_LENGTH]
 *   characters and is the user's explicit consent to keeping it, wrapped by the Keystore, on this device.
 * - Turning it off is a separate, explicit call: a run never drops to a plain file by itself.
 * - Choosing another folder gives back the permission for the old one. Turning scheduled backups off keeps it, so
 *   turning them on again works without choosing the folder again; "Delete all data" gives it back.
 * - A failed change is reported ([AutoBackupError]) and leaves the settings as they were.
 */
@Singleton
class AutoBackupController @Inject constructor(
    private val store: AutoBackupStore,
    private val vault: BackupCredentialVault,
    private val folders: BackupFolders,
    private val scheduler: AutoBackupScheduler,
    private val time: TimeProvider,
    private val gate: PlainWriteGate,
) {
    /** How long turning encryption on waits for a plain backup that is being written. Settable for tests. */
    internal var plainWriteWaitMillis = PLAIN_WRITE_WAIT_MILLIS

    suspend fun state(): AutoBackupState = withContext(Dispatchers.IO) {
        val config = store.config()
        AutoBackupState(
            config = config,
            status = store.status(),
            folderAccessible = config.folderUri?.let {
                runCatching { folders.open(it).isAccessible() }.getOrDefault(false)
            } ?: true,
            passwordReadable = !config.encrypted || vault.load()?.also { it.fill('\u0000') } != null,
            nowMillis = time.utcNow().toEpochMilli(),
        )
    }

    /**
     * Uses the tree [folderUri] (picked by the user) for backups: keeps access to it across restarts, lets go of the
     * previous folder, and turns scheduled backups on. The first backup is made right away. If the system won't keep
     * access, nothing is saved and [AutoBackupError.FOLDER_ACCESS] says so: a folder that would fail every run is not
     * shown as connected.
     */
    fun chooseFolder(folderUri: String): AutoBackupError? {
        if (!folders.keepAccess(folderUri)) return AutoBackupError.FOLDER_ACCESS
        val previous = store.transaction {
            val before = store.config()
            store.saveConfig(
                before.copy(enabled = true, folderUri = folderUri, folderName = folders.displayName(folderUri))
            )
            // The unfinished files of the old folder can't be reached once its permission is given back.
            if (before.folderUri != folderUri) store.clearUnfinished()
            before.folderUri
        }
        previous?.takeIf { it != folderUri }?.let(folders::releaseAccess)
        scheduler.sync(replace = true)
        scheduler.runNow()
        return null
    }

    fun setEnabled(enabled: Boolean) {
        val changed = store.transaction {
            val config = store.config()
            (!enabled || config.folderUri != null).also { if (it) store.saveConfig(config.copy(enabled = enabled)) }
        }
        if (!changed) return
        scheduler.sync(
            replace = true
        ) // off: also stops a "Back up now" that is waiting, and any run that is going notices
        if (enabled) scheduler.runNow()
    }

    fun setInterval(interval: AutoBackupInterval) {
        store.update { it.copy(interval = interval) }
        scheduler.sync(replace = true)
    }

    fun setKeep(keep: Int) {
        store.update { it.copy(keep = keep.coerceIn(AutoBackupConfig.MIN_KEEP, AutoBackupConfig.MAX_KEEP)) }
    }

    /**
     * Encrypts every scheduled backup with [password], which is kept on this device wrapped by the Keystore. The
     * password and the setting change together or not at all; null if it worked. The caller owns [password] and wipes
     * it; nothing here keeps it.
     */
    fun enableEncryption(password: CharArray): AutoBackupError? {
        return when {
            password.size < BackupCrypto.MIN_PASSWORD_LENGTH -> AutoBackupError.PASSWORD_TOO_SHORT
            password.size > BackupCrypto.MAX_PASSWORD_LENGTH -> AutoBackupError.PASSWORD_TOO_LONG
            else -> savePassword(password)
        }
    }

    private fun savePassword(password: CharArray): AutoBackupError? {
        return try {
            // Waits for a plain backup that is being written, and lets none start until this is done: it is
            // acknowledged only when no plain file is being made. Not under the store's lock, which a run needs to
            // publish.
            val saved = gate.whileNoPlainWrite(plainWriteWaitMillis) {
                store.transaction {
                    // Wrapped first (nothing is stored yet), then the password and the setting in one write: both are
                    // on disk when this succeeds, and if it fails or the process dies, neither is.
                    val wrapped = vault.wrap(password)
                    store.saveConfigWithCredential(store.config().copy(encrypted = true), wrapped)
                }
            }
            if (saved) null else AutoBackupError.BACKUP_RUNNING
        } catch (e: GeneralSecurityException) {
            Timber.e("Couldn't save the backup password: ${e.javaClass.simpleName}")
            AutoBackupError.PASSWORD_NOT_SAVED
        } catch (e: ProviderException) {
            Timber.e("Couldn't save the backup password: ${e.javaClass.simpleName}")
            AutoBackupError.PASSWORD_NOT_SAVED
        } catch (e: IllegalStateException) {
            Timber.e("Couldn't save the backup password: ${e.javaClass.simpleName}")
            AutoBackupError.PASSWORD_NOT_SAVED
        }
    }

    /**
     * From now on scheduled backups are plain files, and the saved password is deleted. Only ever called on
     * the user's say-so.
     */
    fun disableEncryption() {
        store.transaction {
            // The setting and the password go together; the key is deleted after, and a key left behind is harmless.
            store.saveConfigWithCredential(store.config().copy(encrypted = false), null)
            vault.clear()
        }
    }

    fun runNow(): Unit = scheduler.runNow()

    /** Called by "Delete all data": no schedule, no permission, no password, no key, no status. */
    fun forgetEverything() {
        store.transaction {
            scheduler.cancelAll()
            store.config().folderUri?.let(folders::releaseAccess)
            store.clear()
            vault.clear() // after: a key left behind by a kill in between is harmless, a lost setting is not
        }
    }

    private companion object {
        const val PLAIN_WRITE_WAIT_MILLIS = 60_000L
    }
}
