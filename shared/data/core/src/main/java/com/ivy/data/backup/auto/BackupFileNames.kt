package com.ivy.data.backup.auto

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The names of scheduled backups, and the rule for which of them to delete. Only files with these names are
 * ever listed, counted or deleted: whatever else is in the folder is the user's.
 *
 * A backup is made final in one of two ways, and in both a file that is not finished is recognisable after a crash:
 * - where the provider can rename, it is written as `<name>.part` and renamed to `<name>` once it has been read back
 *   and checked: a name without `.part` is a complete file;
 * - where it can't, a marker `<name>.incomplete` is created first, then `<name>` is written and checked, and the marker
 *   is deleted last. A `<name>` that has a marker next to it is unfinished: deleted, never kept or counted.
 */
internal object BackupFileNames {
    private const val PREFIX = "FernWalletAuto_"
    private const val MARKER_SUFFIX = ".incomplete"
    private val TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)

    // A provider may add " (1)" to keep a name unique.
    private val COMPLETE = Regex("^$PREFIX(\\d{8}-\\d{6})(?: \\(\\d+\\))?\\.(zip|fernbak)$")
    private val PARTIAL = Regex("^${PREFIX}\\d{8}-\\d{6}(?: \\(\\d+\\))?\\.(zip|fernbak)\\.part$")
    private val MARKER = Regex("^${PREFIX}\\d{8}-\\d{6}(?: \\(\\d+\\))?\\.(zip|fernbak)\\.incomplete$")

    /** Time in UTC, so names sort by time whatever the time zone or daylight saving did. */
    fun complete(at: Instant, encrypted: Boolean): String =
        "$PREFIX${TIME.format(at)}.${if (encrypted) "fernbak" else "zip"}"

    fun partial(completeName: String): String = "$completeName.part"

    fun marker(completeName: String): String = "$completeName.incomplete"

    /** The first complete name for [at], or the seconds after it, that is not in [taken]. */
    fun unused(at: Instant, encrypted: Boolean, taken: Set<String>): String =
        generateSequence(at) { it.plusSeconds(1) }.map { complete(it, encrypted) }.first { it !in taken }

    fun isComplete(name: String): Boolean = COMPLETE.matches(name)

    fun isPartial(name: String): Boolean = PARTIAL.matches(name)

    fun isMarker(name: String): Boolean = MARKER.matches(name)

    /** Leftovers of a run that didn't finish: `.part` files and markers (the files they mark are [unfinished]). */
    fun leftovers(files: List<BackupFolderFile>): List<BackupFolderFile> =
        files.filter { isPartial(it.name) || isMarker(it.name) }

    /** Complete-looking files that have a marker next to them: written but never confirmed, so not backups. */
    fun unfinished(files: List<BackupFolderFile>): List<BackupFolderFile> {
        val marked = files.filter { isMarker(it.name) }.map { it.name.removeSuffix(MARKER_SUFFIX) }.toSet()
        return files.filter { isComplete(it.name) && it.name in marked }
    }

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
        val unfinished = unfinished(files).map { it.id }.toSet()
        val others = files.filter { it.id != newest.id && isComplete(it.name) && it.id !in unfinished }
            .sortedWith(
                compareByDescending<BackupFolderFile> { timeOf(it.name) ?: Instant.EPOCH }
                    .thenByDescending { it.lastModified }
            )
        return others.drop(maxOf(keep, 1) - 1).reversed()
    }
}
