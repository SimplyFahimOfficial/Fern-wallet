package com.fernwallet.data.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies of the wallet taken automatically right before a backup is imported, so an import can
 * be undone. Stored in app-private storage (not in the cache, which the system may clear), and
 * only the most recent [KEEP] are kept.
 */
@Singleton
class PreRestoreSnapshots internal constructor(
    private val directory: () -> File,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this({ File(context.filesDir, DIRECTORY) })

    fun save(json: String, timestampMillis: Long) {
        save(timestampMillis) { BackupArchive.writeZip(it, json) }
    }

    /**
     * Saves a copy written by [write] (which may close the stream). Streaming, so a large wallet is never
     * held as one string. Written to a `.partial` file and renamed, so a copy that exists is complete.
     */
    fun save(timestampMillis: Long, write: (OutputStream) -> Unit) {
        val dir = directory().apply { mkdirs() }
        val target = File(dir, "$PREFIX$timestampMillis.zip")
        val partial = File(dir, "${target.name}.partial")
        val failure = try {
            FileOutputStream(partial).use { out ->
                write(out)
                out.flush()
                out.fd.sync()
            }
            null
        } catch (t: Throwable) {
            // Whatever went wrong, including the heap running out: a half written copy is never kept or counted.
            t
        }
        if (failure != null) {
            partial.delete()
            throw failure
        }
        if (!partial.renameTo(target)) {
            partial.delete()
            error("Couldn't save the pre-restore copy")
        }
    }

    /** Keeps the newest [KEEP]. Call only after the change a copy was saved for succeeded. */
    fun prune() {
        all().drop(KEEP).forEach { it.delete() }
    }

    /** The newest snapshot, or null if there is none. */
    fun latest(): File? = all().firstOrNull()

    fun delete(snapshot: File) {
        snapshot.delete()
    }

    /** Removes every copy, including a half-written one (erasing all data). */
    fun deleteAll() {
        check(directory().deleteRecursively()) { "Couldn't delete the pre-restore copies" }
    }

    private fun all(): List<File> = directory()
        .listFiles { file -> file.isFile && file.name.startsWith(PREFIX) && file.name.endsWith(".zip") }
        .orEmpty()
        .sortedByDescending { it.name.removePrefix(PREFIX).removeSuffix(".zip").toLongOrNull() ?: 0L }

    companion object {
        private const val DIRECTORY = "pre-restore"
        private const val PREFIX = "pre-restore-"
        const val KEEP = 3
    }
}
