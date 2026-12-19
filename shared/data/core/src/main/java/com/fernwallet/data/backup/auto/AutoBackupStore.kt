package com.fernwallet.data.backup.auto

import com.fernwallet.base.legacy.SharedPrefs
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import kotlin.concurrent.withLock

/** Where the schedule, the status and the wrapped password live. A seam so the runner is tested without Android. */
interface AutoBackupStore {
    fun config(): AutoBackupConfig
    fun saveConfig(config: AutoBackupConfig)

    /**
     * Saves [config] and the wrapped password ([wrapped]; null removes it) together, in one write to disk that is done
     * when this returns: after a kill, or a failure, both are saved or neither. Throws if it couldn't be written, and
     * then nothing has changed. This is how encryption is turned on or off: the setting and the password can never be
     * saved apart, and an acknowledged setting is on disk, so it can't be lost and fall back to plain files.
     */
    fun saveConfigWithCredential(config: AutoBackupConfig, wrapped: String?)
    fun status(): AutoBackupStatus
    fun recordSuccess(at: Long, fileName: String, bytes: Long, omittedImages: Int)
    fun recordFailure(at: Long, failure: AutoBackupFailure)

    /** The password under Keystore wrapping, as text; null if none is saved. Opaque to the store. */
    fun wrappedCredential(): String?
    fun saveWrappedCredential(value: String?)

    /**
     * What runs have started in the folder and not published ([UnfinishedBackup]). Written to disk before it returns:
     * a killed process must still know which documents are not backups. Not part of the settings: no revision.
     */
    fun unfinished(): List<UnfinishedBackup>

    /** Adds [entry], or replaces the one with its name. */
    fun saveUnfinished(entry: UnfinishedBackup)

    fun forgetUnfinished(name: String)

    /** Forgets all entries: they belong to a folder the app is giving up and can't reach any more. */
    fun clearUnfinished()

    /** Forgets all of it ("Delete all data"). */
    fun clear()

    /**
     * Counts every change to the settings or the saved password. A run notes it when it starts and publishes its file
     * only if it is still the same: a backup made under settings that have since changed is never published.
     */
    fun revision(): Long

    /**
     * Runs [block] with no other change to the settings or the saved password, and no publication by a run,
     * happening at the same time. Short blocks only: other changes wait for it.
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

    // Every change of the settings or the password is one write to disk that is finished when it returns: a kill or a
    // failure leaves the old state or the new one, never half of it.
    override fun saveConfig(config: AutoBackupConfig): Unit = transaction {
        prefs.putAllNow(configValues(config) + nextRevision())
    }

    override fun saveConfigWithCredential(config: AutoBackupConfig, wrapped: String?): Unit = transaction {
        prefs.putAllNow(configValues(config) + (CREDENTIAL to wrapped) + nextRevision())
    }

    private fun configValues(config: AutoBackupConfig): Map<String, Any?> = mapOf(
        ENABLED to config.enabled,
        FOLDER to config.folderUri,
        FOLDER_NAME to config.folderName,
        INTERVAL to config.interval.name,
        KEEP to config.keep.coerceIn(AutoBackupConfig.MIN_KEEP, AutoBackupConfig.MAX_KEEP),
        ENCRYPTED to config.encrypted,
    )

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
        prefs.putAllNow(mapOf(CREDENTIAL to value) + nextRevision())
    }

    override fun unfinished(): List<UnfinishedBackup> = synchronized(journal) {
        UnfinishedBackupCodec.decode(prefs.getString(UNFINISHED, null))
    }

    override fun saveUnfinished(entry: UnfinishedBackup): Unit = synchronized(journal) {
        writeJournal(unfinished().filter { it.name != entry.name } + entry)
    }

    override fun forgetUnfinished(name: String): Unit = synchronized(journal) {
        writeJournal(unfinished().filter { it.name != name })
    }

    override fun clearUnfinished(): Unit = synchronized(journal) { writeJournal(emptyList()) }

    private fun writeJournal(entries: List<UnfinishedBackup>) {
        prefs.putStringNow(UNFINISHED, entries.takeIf { it.isNotEmpty() }?.let(UnfinishedBackupCodec::encode))
    }

    override fun clear(): Unit = transaction {
        val everything = listOf(
            ENABLED, FOLDER, FOLDER_NAME, INTERVAL, KEEP, ENCRYPTED, LAST_SUCCESS, LAST_FILE, LAST_BYTES,
            LAST_ATTEMPT, LAST_FAILURE, CREDENTIAL, LAST_OMITTED, UNFINISHED,
        ).associateWith { null }
        prefs.putAllNow(everything + nextRevision())
    }

    override fun revision(): Long = prefs.getLong(REVISION, 0L)

    // Reentrant: a change made inside a transaction (update, or the controller's password and setting together) nests.
    override fun <T> transaction(block: () -> T): T = lock.withLock(block)

    private fun nextRevision(): Pair<String, Long> = REVISION to revision() + 1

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
        const val UNFINISHED = "auto_backup_unfinished"

        // One lock for the process, whichever instance holds the preferences.
        private val lock = ReentrantLock()
        private val journal = Any()
    }
}
