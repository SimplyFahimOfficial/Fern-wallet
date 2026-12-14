package com.ivy.data.backup.auto

import com.ivy.base.legacy.SharedPrefs
import javax.inject.Inject

/** Where the schedule, the status and the wrapped password live. A seam so the runner is tested without Android. */
interface AutoBackupStore {
    fun config(): AutoBackupConfig
    fun saveConfig(config: AutoBackupConfig)
    fun status(): AutoBackupStatus
    fun recordSuccess(at: Long, fileName: String, bytes: Long)
    fun recordFailure(at: Long, failure: AutoBackupFailure)

    /** The password under Keystore wrapping, as text; null if none is saved. Opaque to the store. */
    fun wrappedCredential(): String?
    fun saveWrappedCredential(value: String?)

    /** Forgets all of it ("Delete all data"). */
    fun clear()
}

/**
 * Kept in the app's own preferences (which "Delete all data" clears and a backup never exports: the backup's
 * allow-list names its keys one by one).
 */
class SharedPrefsAutoBackupStore @Inject constructor(
    private val prefs: SharedPrefs,
) : AutoBackupStore {

    override fun config(): AutoBackupConfig = AutoBackupConfig(
        enabled = prefs.getBoolean(ENABLED, false),
        folderUri = prefs.getString(FOLDER, null),
        folderName = prefs.getString(FOLDER_NAME, null),
        interval = AutoBackupInterval.entries.firstOrNull { it.name == prefs.getString(INTERVAL, null) }
            ?: AutoBackupInterval.DAILY,
        keep = prefs.getInt(KEEP, AutoBackupConfig.DEFAULT_KEEP)
            .coerceIn(AutoBackupConfig.MIN_KEEP, AutoBackupConfig.MAX_KEEP),
        encrypted = prefs.getBoolean(ENCRYPTED, false),
    )

    override fun saveConfig(config: AutoBackupConfig) {
        prefs.putBoolean(ENABLED, config.enabled)
        prefs.putString(FOLDER, config.folderUri)
        prefs.putString(FOLDER_NAME, config.folderName)
        prefs.putString(INTERVAL, config.interval.name)
        prefs.putInt(KEEP, config.keep.coerceIn(AutoBackupConfig.MIN_KEEP, AutoBackupConfig.MAX_KEEP))
        prefs.putBoolean(ENCRYPTED, config.encrypted)
    }

    override fun status(): AutoBackupStatus = AutoBackupStatus(
        lastSuccessAt = prefs.getLong(LAST_SUCCESS, NONE).takeIf { it != NONE },
        lastFileName = prefs.getString(LAST_FILE, null),
        lastFileBytes = prefs.getLong(LAST_BYTES, NONE).takeIf { it != NONE },
        lastAttemptAt = prefs.getLong(LAST_ATTEMPT, NONE).takeIf { it != NONE },
        lastFailure = AutoBackupFailure.entries.firstOrNull { it.name == prefs.getString(LAST_FAILURE, null) },
    )

    override fun recordSuccess(at: Long, fileName: String, bytes: Long) {
        prefs.putLong(LAST_ATTEMPT, at)
        prefs.putLong(LAST_SUCCESS, at)
        prefs.putString(LAST_FILE, fileName)
        prefs.putLong(LAST_BYTES, bytes)
        prefs.remove(LAST_FAILURE)
    }

    override fun recordFailure(at: Long, failure: AutoBackupFailure) {
        prefs.putLong(LAST_ATTEMPT, at)
        prefs.putString(LAST_FAILURE, failure.name)
    }

    override fun wrappedCredential(): String? = prefs.getString(CREDENTIAL, null)

    override fun saveWrappedCredential(value: String?) {
        if (value == null) prefs.remove(CREDENTIAL) else prefs.putString(CREDENTIAL, value)
    }

    override fun clear() {
        listOf(
            ENABLED, FOLDER, FOLDER_NAME, INTERVAL, KEEP, ENCRYPTED, LAST_SUCCESS, LAST_FILE, LAST_BYTES,
            LAST_ATTEMPT, LAST_FAILURE, CREDENTIAL,
        ).forEach(prefs::remove)
    }

    companion object {
        private const val NONE = -1L
        const val ENABLED = "auto_backup_enabled"
        const val FOLDER = "auto_backup_folder"
        const val FOLDER_NAME = "auto_backup_folder_name"
        const val INTERVAL = "auto_backup_interval"
        const val KEEP = "auto_backup_keep"
        const val ENCRYPTED = "auto_backup_encrypted"
        const val LAST_SUCCESS = "auto_backup_last_success"
        const val LAST_FILE = "auto_backup_last_file"
        const val LAST_BYTES = "auto_backup_last_bytes"
        const val LAST_ATTEMPT = "auto_backup_last_attempt"
        const val LAST_FAILURE = "auto_backup_last_failure"
        const val CREDENTIAL = "auto_backup_credential"
    }
}
