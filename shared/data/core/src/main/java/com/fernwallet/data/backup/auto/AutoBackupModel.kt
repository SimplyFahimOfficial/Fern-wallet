package com.fernwallet.data.backup.auto

/** How often a scheduled backup is made. WorkManager runs it inexactly, so "daily" means about once a day. */
enum class AutoBackupInterval(val hours: Long) {
    DAILY(hours = 24L),
    WEEKLY(hours = 168L), // 7 days
}

/** What the user chose. A folder and [enabled] are both needed for anything to run. */
@Suppress("DataClassDefaultValues") // the defaults are the "never set up" state
data class AutoBackupConfig(
    val enabled: Boolean = false,
    /** The persisted tree URI of the folder the user picked. */
    val folderUri: String? = null,
    /** What the picker showed for it, to tell the user where the files go. */
    val folderName: String? = null,
    val interval: AutoBackupInterval = AutoBackupInterval.DAILY,
    /** How many backups stay in the folder; older ones are deleted after a new one is verified. */
    val keep: Int = DEFAULT_KEEP,
    /** The user agreed to keep the password on this device (Keystore-wrapped) to encrypt every run. */
    val encrypted: Boolean = false,
) {
    companion object {
        const val DEFAULT_KEEP = 5
        val KEEP_OPTIONS = listOf(3, 5, 10, 30)
        const val MIN_KEEP = 1
        const val MAX_KEEP = 100
    }
}

/** Why the last run didn't produce a backup. Shown to the user with what to do about it. */
enum class AutoBackupFailure {
    /** The folder's permission was taken away (or the folder is gone): choose it again. */
    PERMISSION_REVOKED,

    /** The folder has no room. */
    STORAGE_FULL,

    /** The file couldn't be written or read back (the provider failed, the drive was removed). */
    WRITE_FAILED,

    /** The file was written but didn't read back as exactly the backup that was made. */
    VERIFICATION_FAILED,

    /** Encryption is on but the saved password can't be read (the Keystore key is gone): set it again. */
    CREDENTIALS_UNAVAILABLE,

    /** The wallet is too large to back up with the memory this device gives the app. */
    OUT_OF_MEMORY,

    /** The backup would be larger than a restore accepts, so none was written (an unrestorable file is no backup). */
    TOO_LARGE,

    /** A restore held the wallet; the run is tried again later. */
    WALLET_BUSY,

    /** Anything else; the details are in the log, which never holds data. */
    UNKNOWN,
}

/** Why a change to the schedule or the saved password was not made. Shown on the screen. */
enum class AutoBackupError {
    /** The system wouldn't keep access to the chosen folder (the provider doesn't allow it, or the choice is stale). */
    FOLDER_ACCESS,
    PASSWORD_TOO_SHORT,
    PASSWORD_TOO_LONG,

    /** The password couldn't be wrapped and saved (the Keystore failed). Nothing was changed. */
    PASSWORD_NOT_SAVED,

    /** A plain backup is being written, so encryption wasn't turned on: it is, once that is done. Nothing changed. */
    BACKUP_RUNNING,

    /** Something else failed; what it was is not said (a message can name the folder). */
    NOT_CHANGED,
}

/** The last runs, for Settings. All times are epoch milliseconds. */
@Suppress("DataClassDefaultValues") // the defaults are the "nothing happened yet" state
data class AutoBackupStatus(
    val lastSuccessAt: Long? = null,
    val lastFileName: String? = null,
    val lastFileBytes: Long? = null,
    val lastAttemptAt: Long? = null,
    /** Images the last backup had to leave out (they vanished, or were more than a restore reads). */
    val lastOmittedImages: Int = 0,
    /** Null when the last attempt succeeded. */
    val lastFailure: AutoBackupFailure? = null,
)

/** What one run did. */
sealed interface AutoBackupOutcome {
    /** Nothing to do: off, no folder, or "Delete all data" is running. */
    data object Skipped : AutoBackupOutcome

    /** Another run is in progress in this process. */
    data object AlreadyRunning : AutoBackupOutcome

    data class Succeeded(val fileName: String, val bytes: Long, val deleted: Int) : AutoBackupOutcome

    /** [retry]: worth trying again soon (a restore was running, or the write failed in a way that may pass). */
    data class Failed(val failure: AutoBackupFailure, val retry: Boolean) : AutoBackupOutcome

    /** The run was stopped (or the wallet was erased) and left nothing behind. */
    data object Cancelled : AutoBackupOutcome

    /** The settings changed while the backup was being made, so it was thrown away unpublished (and made again). */
    data object Superseded : AutoBackupOutcome
}
