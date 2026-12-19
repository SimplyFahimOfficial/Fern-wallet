package com.fernwallet.settings.backup

import com.fernwallet.data.backup.auto.AutoBackupFailure
import com.fernwallet.data.backup.auto.AutoBackupState
import java.util.concurrent.TimeUnit

/** What the user should be told about scheduled backups, decided apart from the screen so it is testable. */
internal sealed interface BackupStatusUi {
    data object Off : BackupStatusUi

    data object NeverRun : BackupStatusUi

    /** Everything is fine; [stale] if the last backup is older than the schedule explains. */
    data class Ok(val lastAt: Long, val stale: Boolean) : BackupStatusUi

    /** The folder's permission is gone: nothing can be saved until it is chosen again. */
    data object FolderLost : BackupStatusUi

    /** Encryption is on but the saved password can't be read: nothing will be saved until it is set again. */
    data object PasswordLost : BackupStatusUi

    data class Failed(val failure: AutoBackupFailure, val lastSuccessAt: Long?) : BackupStatusUi

    /** Something the user must act on, or the schedule isn't keeping up. */
    val needsAttention: Boolean
        get() = this is FolderLost || this is PasswordLost || this is Failed || this is Ok && stale
}

/** A backup is late when it is more than twice the schedule old: the run may be delayed, but not that long. */
internal const val StalePeriods = 2

internal fun AutoBackupState.statusUi(): BackupStatusUi {
    val folderUri = config.folderUri
    return when {
        !config.enabled || folderUri == null -> BackupStatusUi.Off
        !folderAccessible -> BackupStatusUi.FolderLost
        config.encrypted && !passwordReadable -> BackupStatusUi.PasswordLost
        status.lastFailure != null -> BackupStatusUi.Failed(status.lastFailure!!, status.lastSuccessAt)
        status.lastSuccessAt == null -> BackupStatusUi.NeverRun
        else -> {
            val last = status.lastSuccessAt!!
            BackupStatusUi.Ok(
                last,
                stale = nowMillis - last > TimeUnit.HOURS.toMillis(config.interval.hours) * StalePeriods
            )
        }
    }
}
