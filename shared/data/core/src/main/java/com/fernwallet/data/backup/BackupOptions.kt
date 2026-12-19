package com.fernwallet.data.backup

/** Which exporter writes a backup. */
enum class BackupFormat {
    /** Format 4: UTF-8 JSON, account images, preferences. What this version reads and writes by default. */
    CURRENT,

    /**
     * Format 2 or 3 as written before PR-11 (UTF-16 JSON, no images, no preferences beyond the original few):
     * for restoring on an app version that doesn't know format 4. Kept for one release.
     */
    PREVIOUS,
}

/**
 * How to write a backup. [password] makes it a password protected file ([BackupCrypto]); the caller owns the
 * array and should wipe it once the backup is written.
 */
class BackupExportOptions(
    val format: BackupFormat = BackupFormat.CURRENT,
    val password: CharArray? = null,
)

/**
 * What a backup contains, for the confirmation shown after it is written: the contents of the file, not what was
 * meant to
 * go in. [mediaOmitted] images were left out (they vanished, or the images would have been more than a restore reads).
 */
@Suppress("DataClassDefaultValues") // an exporter that leaves nothing out says nothing
data class BackupSummary(
    val formatVersion: Int,
    val accounts: Int,
    val transactions: Int,
    val mediaFiles: Int,
    val encrypted: Boolean,
    val mediaOmitted: Int = 0,
)
