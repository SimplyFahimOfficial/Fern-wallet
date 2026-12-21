package com.fernwallet.base.storage

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject

/**
 * The wallet files of the storage identity that is not in use. After a downgrade, an older build that was installed
 * over this one, a failed move or a conflicting destination, both the Fern-named and the legacy-named wallet can be
 * on disk, and only one of them is open ([StorageIdentity.names]). "Delete all data" erases the open one through the
 * database and the stores; this is the other one, which the app never opens and so can't erase that way.
 */
class WalletStorage(
    private val dirs: StorageDirs,
    private val active: () -> StorageNames,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        dirs = StorageDirs.of(context),
        active = { StorageIdentity.names(context) },
    )

    /** Every file of the inactive identity that exists now, store by store. */
    fun inactiveFiles(): List<File> {
        val names = active()
        return buildList {
            others { it.database }.filter { it != names.database }.forEach { name ->
                DB_FILES.forEach { add(File(dirs.databases, name + it)) }
                if (name == StorageIdentity.FERN.database) add(File(dirs.databases, "$name$MOVED"))
                // Bookkeeping of a failed move of the legacy database, which is gone now.
                if (name == StorageIdentity.LEGACY.database) {
                    add(File(dirs.databases, "${StorageIdentity.FERN.database}.move-failed"))
                }
            }
            others { it.dataStore }.filter { it != names.dataStore }.forEach { name ->
                add(File(dirs.dataStore, "$name.preferences_pb"))
                add(File(dirs.dataStore, "$name.preferences_pb.tmp"))
                if (name == StorageIdentity.FERN.dataStore) add(File(dirs.dataStore, "$name$MOVED"))
            }
            others { it.sharedPrefs }.filter { it != names.sharedPrefs }.forEach { name ->
                add(File(dirs.sharedPrefs, "$name.xml"))
                add(File(dirs.sharedPrefs, "$name.xml.bak"))
                if (name == StorageIdentity.FERN.sharedPrefs) add(File(dirs.sharedPrefs, "$name$MOVED"))
            }
        }.filter { it.exists() }
    }

    /**
     * Deletes them. Returns what is still there (empty when the other identity is gone): the caller must not report
     * "everything is deleted" while this isn't empty, and must try again. Deleting needs no free space.
     */
    fun deleteInactive(): List<File> = inactiveFiles().filterNot { file ->
        (file.delete() || !file.exists()).also { if (!it) Timber.w("Couldn't delete ${file.name}") }
    }

    private fun others(of: (StorageNames) -> String): List<String> =
        listOf(StorageIdentity.LEGACY, StorageIdentity.FERN).map(of)

    private companion object {
        /** Suffixes of one SQLite database's files; the log files first, so no log outlives its database. */
        val DB_FILES = listOf("-wal", "-shm", "-journal", "")
        const val MOVED = ".moved"
    }
}
