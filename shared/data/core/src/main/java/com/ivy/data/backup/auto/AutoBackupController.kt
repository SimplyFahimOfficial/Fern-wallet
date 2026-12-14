package com.ivy.data.backup.auto

import com.ivy.base.time.TimeProvider
import com.ivy.data.backup.BackupCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
 * - Turning encryption on needs a password of at least [BackupCrypto.MIN_PASSWORD_LENGTH] characters and is the
 *   user's explicit consent to keeping it, wrapped by the Keystore, on this device.
 * - Turning it off is a separate, explicit call: a run never drops to a plain file by itself.
 * - Turning scheduled backups off, or choosing another folder, gives back the permission for the old folder.
 */
@Singleton
class AutoBackupController @Inject constructor(
    private val store: AutoBackupStore,
    private val vault: BackupCredentialVault,
    private val folders: BackupFolders,
    private val scheduler: AutoBackupScheduler,
    private val time: TimeProvider,
) {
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
     * Uses [folder] (a tree the user picked) for backups: keeps access to it across restarts, lets go of the previous
     * folder, and turns scheduled backups on. The first backup is made right away.
     */
    fun chooseFolder(folderUri: String) {
        folders.keepAccess(folderUri)
        val before = store.config()
        before.folderUri?.takeIf { it != folderUri }?.let(folders::releaseAccess)
        store.saveConfig(
            before.copy(enabled = true, folderUri = folderUri, folderName = folders.displayName(folderUri))
        )
        scheduler.sync(replace = true)
        scheduler.runNow()
    }

    fun setEnabled(enabled: Boolean) {
        val config = store.config()
        if (enabled && config.folderUri == null) return
        store.saveConfig(config.copy(enabled = enabled))
        scheduler.sync(replace = true)
        if (enabled) scheduler.runNow()
    }

    fun setInterval(interval: AutoBackupInterval) {
        store.saveConfig(store.config().copy(interval = interval))
        scheduler.sync(replace = true)
    }

    fun setKeep(keep: Int) {
        store.saveConfig(
            store.config().copy(keep = keep.coerceIn(AutoBackupConfig.MIN_KEEP, AutoBackupConfig.MAX_KEEP))
        )
    }

    /**
     * Encrypts every scheduled backup with [password], which is kept on this device wrapped by the Keystore. Returns
     * false, changing nothing, if the password is too short. The caller wipes [password].
     */
    fun enableEncryption(password: CharArray): Boolean {
        if (password.size < BackupCrypto.MIN_PASSWORD_LENGTH) return false
        vault.save(password)
        store.saveConfig(store.config().copy(encrypted = true))
        return true
    }

    /**
     * From now on scheduled backups are plain files, and the saved password is deleted. Only ever called on
     * the user's say-so.
     */
    fun disableEncryption() {
        store.saveConfig(store.config().copy(encrypted = false))
        vault.clear()
    }

    fun runNow(): Unit = scheduler.runNow()

    /** Called by "Delete all data": no schedule, no permission, no password, no key, no status. */
    fun forgetEverything() {
        scheduler.cancelAll()
        store.config().folderUri?.let(folders::releaseAccess)
        vault.clear()
        store.clear()
    }
}
