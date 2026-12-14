package com.ivy.data.backup.auto

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The names of scheduled backups, and the rule for which of them to delete. Only files with these names are
 * ever listed, counted or deleted: whatever else is in the folder is the user's.
 *
 * A backup is written as `<name>.part` and renamed to `<name>` once it has been read back and checked, so a name
 * without `.part` is a complete, verified file (the exception is a provider that can't rename: see the runner).
 */
internal object BackupFileNames {
    private const val PREFIX = "FernWalletAuto_"
    private val TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)

    // A provider may add " (1)" to keep a name unique.
    private val COMPLETE = Regex("^$PREFIX(\\d{8}-\\d{6})(?: \\(\\d+\\))?\\.(zip|fernbak)$")
    private val PARTIAL = Regex("^${PREFIX}\\d{8}-\\d{6}(?: \\(\\d+\\))?\\.(zip|fernbak)\\.part$")

    /** Time in UTC, so names sort by time whatever the time zone or daylight saving did. */
    fun complete(at: Instant, encrypted: Boolean): String =
        "$PREFIX${TIME.format(at)}.${if (encrypted) "fernbak" else "zip"}"

    fun partial(completeName: String): String = "$completeName.part"

    fun isComplete(name: String): Boolean = COMPLETE.matches(name)

    fun isPartial(name: String): Boolean = PARTIAL.matches(name)

    /** The time in a complete name, or null. */
    fun timeOf(name: String): Instant? = COMPLETE.matchEntire(name)?.groupValues?.get(1)?.let {
        runCatching { Instant.from(TIME.parse(it)) }.getOrNull()
    }

    /**
     * The complete backups to delete once [newest] (just written and verified) exists: all but the newest [keep],
     * oldest first. [newest] itself is never listed, and [keep] below 1 keeps 1, so a run never leaves the
     * folder without the backup it just made.
     */
    fun obsolete(files: List<BackupFolderFile>, newest: BackupFolderFile, keep: Int): List<BackupFolderFile> {
        val others = files.filter { it.id != newest.id && isComplete(it.name) }
            .sortedWith(
                compareByDescending<BackupFolderFile> { timeOf(it.name) ?: Instant.EPOCH }
                    .thenByDescending { it.lastModified }
            )
        return others.drop(maxOf(keep, 1) - 1).reversed()
    }
}
