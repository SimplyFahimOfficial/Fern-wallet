package com.fernwallet.data.backup.auto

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
    private const val PART_SUFFIX = ".part"
    private val COLLISION = Regex(" \\(\\d+\\)(?=\\.(zip|fernbak)$)")
    private val TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)

    // A provider may add " (1)" to keep a name unique.
    private val COMPLETE = Regex("^$PREFIX(\\d{8}-\\d{6})(?: \\(\\d+\\))?\\.(zip|fernbak)$")
    private val PARTIAL = Regex("^${PREFIX}\\d{8}-\\d{6}(?: \\(\\d+\\))?\\.(zip|fernbak)\\.part$")
    private val MARKER = Regex("^${PREFIX}\\d{8}-\\d{6}(?: \\(\\d+\\))?\\.(zip|fernbak)\\.incomplete$")

    /** Time in UTC, so names sort by time whatever the time zone or daylight saving did. */
    fun complete(at: Instant, encrypted: Boolean): String =
        "$PREFIX${TIME.format(at)}.${if (encrypted) "fernbak" else "zip"}"

    fun partial(completeName: String): String = "$completeName$PART_SUFFIX"

    fun marker(completeName: String): String = "$completeName$MARKER_SUFFIX"

    /**
     * Every complete name that is in use or has an unfinished file for it: what [files] lists, the names a marker or a
     * `.part` file is for, and what the journal says is under way (a listing can be a cache that lacks them).
     */
    fun taken(files: List<BackupFolderFile>, journal: List<UnfinishedBackup>): Set<String> = buildSet {
        files.forEach {
            add(it.name)
            if (isMarker(it.name)) add(it.name.removeSuffix(MARKER_SUFFIX))
            if (isPartial(it.name)) add(it.name.removeSuffix(PART_SUFFIX))
        }
        journal.forEach { add(it.name.removeSuffix(PART_SUFFIX)) }
    }

    /** The first complete name for [at], or the seconds after it, that is not in [taken]. */
    fun unused(at: Instant, encrypted: Boolean, taken: Set<String>): String =
        generateSequence(at) { it.plusSeconds(1) }.map { complete(it, encrypted) }.first { it !in taken }

    fun isComplete(name: String): Boolean = COMPLETE.matches(name)

    fun isPartial(name: String): Boolean = PARTIAL.matches(name)

    fun isMarker(name: String): Boolean = MARKER.matches(name)

    /** Leftovers of a run that didn't finish: `.part` files and markers (the files they mark are [unfinished]). */
    fun leftovers(files: List<BackupFolderFile>): List<BackupFolderFile> =
        files.filter { isPartial(it.name) || isMarker(it.name) }

    /** The name without the " (1)" a provider adds to keep a name unique. */
    fun withoutCollisionSuffix(name: String): String = COLLISION.replace(name, "")

    /**
     * Complete-looking files that may be unfinished: those with a marker next to them, by name or under the name a
     * provider gave a clash (" (1)"). Written but never confirmed, so not counted as backups. Whether one really is
     * unfinished isn't known from a name, so these are only kept out of retention, never deleted.
     */
    fun unfinished(files: List<BackupFolderFile>): List<BackupFolderFile> {
        val marked = files.filter { isMarker(it.name) }.map { it.name.removeSuffix(MARKER_SUFFIX) }.toSet()
        return files.filter { isComplete(it.name) && withoutCollisionSuffix(it.name) in marked }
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
    fun obsolete(
        files: List<BackupFolderFile>,
        newest: BackupFolderFile,
        keep: Int,
        journal: List<UnfinishedBackup> = emptyList(),
    ): List<BackupFolderFile> {
        // Unfinished by what the listing shows (a marker next to it), and by what the journal knows by id and name,
        // which holds when the listing lacks the marker, or the provider changed the file's name.
        val unfinished = unfinished(files).map { it.id }.toSet() + journal.mapNotNull { it.fileId }
        val unfinishedNames = journal.filter { it.markerId != null }.map { it.name }.toSet()
        val others = files.filter {
            it.id != newest.id && isComplete(it.name) && it.id !in unfinished &&
                withoutCollisionSuffix(it.name) !in unfinishedNames
        }
            .sortedWith(
                compareByDescending<BackupFolderFile> { timeOf(it.name) ?: Instant.EPOCH }
                    .thenByDescending { it.lastModified }
            )
        return others.drop(maxOf(keep, 1) - 1).reversed()
    }
}
