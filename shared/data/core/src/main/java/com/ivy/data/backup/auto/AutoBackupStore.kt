package com.ivy.data.backup.auto

import com.ivy.base.legacy.SharedPrefs
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import kotlin.concurrent.withLock

/** Where the schedule, the status and the wrapped password live. A seam so the runner is tested without Android. */
interface AutoBackupStore {
    fun config(): AutoBackupConfig
    fun saveConfig(config: AutoBackupConfig)
    fun status(): AutoBackupStatus
    fun recordSuccess(at: Long, fileName: String, bytes: Long, omittedImages: Int)
    fun recordFailure(at: Long, failure: AutoBackupFailure)

    /** The password under Keystore wrapping, as text; null if none is saved. Opaque to the store. */
    fun wrappedCredential(): String?
    fun saveWrappedCredential(value: String?)

    /** Forgets all of it ("Delete all data"). */
    fun clear()

    /**
     * Counts every change to the settings or the saved password. A run notes it when it starts and publishes its file
     * only if it is still the same: a backup made under settings that have since changed is never published.
     */
    fun revision(): Long

    /**
     * Runs [block] with no other change to the settings or the saved password, and no publication by a run,
     * happening at
     * the same time. Short blocks only: other changes wait for it.
     */
    fun <T> transaction(block: () -> T): T

    /** Changes the settings in one step under [transaction], so two changes can never overwrite each other. */
    fun update(transform: (AutoBackupConfig) -> AutoBackupConfig): AutoBackupConfig =
        transaction { transform(config()).also(::saveConfig) }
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

    override fun saveConfig(config: AutoBackupConfig): Unit = transaction {
        bump()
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
        lastOmittedImages = prefs.getInt(LAST_OMITTED, 0),
        lastFailure = AutoBackupFailure.entries.firstOrNull { it.name == prefs.getString(LAST_FAILURE, null) },
    )

    override fun recordSuccess(at: Long, fileName: String, bytes: Long, omittedImages: Int) {
        prefs.putInt(LAST_OMITTED, omittedImages)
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

    override fun saveWrappedCredential(value: String?): Unit = transaction {
        bump()
        if (value == null) prefs.remove(CREDENTIAL) else prefs.putString(CREDENTIAL, value)
    }

    override fun clear(): Unit = transaction {
        listOf(
            ENABLED, FOLDER, FOLDER_NAME, INTERVAL, KEEP, ENCRYPTED, LAST_SUCCESS, LAST_FILE, LAST_BYTES,
            LAST_ATTEMPT, LAST_FAILURE, CREDENTIAL, LAST_OMITTED,
        ).forEach(prefs::remove)
        bump()
    }

    override fun revision(): Long = prefs.getLong(REVISION, 0L)

    // Reentrant: a change made inside a transaction (update, or the controller's password and setting together) nests.
    override fun <T> transaction(block: () -> T): T = lock.withLock(block)

    private fun bump() {
        prefs.putLong(REVISION, revision() + 1)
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
        const val LAST_OMITTED = "auto_backup_last_omitted"
        const val REVISION = "auto_backup_revision"

        // One lock for the process, whichever instance holds the preferences.
        private val lock = ReentrantLock()
    }
}
