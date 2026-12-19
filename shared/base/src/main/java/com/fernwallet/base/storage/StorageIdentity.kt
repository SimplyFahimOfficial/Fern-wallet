package com.fernwallet.base.storage

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import timber.log.Timber
import java.io.File
import java.io.IOException

/** The file names the wallet's storage is opened under: Fern's, or the legacy ones where those still hold the data. */
data class StorageNames(val database: String, val dataStore: String, val sharedPrefs: String)

/**
 * Storage identity (PR-16). Builds before it kept the wallet under the upstream Ivy Wallet names. The first start of
 * a newer build renames those files to the Fern names, once, before anything opens them; every opener asks
 * [names] for the name to use, so the order in which the app starts its parts doesn't matter.
 *
 * Nothing is copied: each store is moved with one atomic rename in its own directory, which needs no free space and
 * leaves either the old or the new name. A store that can't be moved safely (an unreadable database, a WAL that can't
 * be emptied, a full disk, a Fern-named file of unknown origin already there) stays under its legacy name and is
 * opened there, as before; the next start tries again. So no start sees an empty wallet while the old files hold one.
 * A `.moved` marker next to each store records that its Fern name is the wallet, so legacy files an older build
 * creates later (installed over this one) are left alone instead of replacing it.
 */
object StorageIdentity {
    /** The upstream names, kept only to find and move an older install's files. */
    val LEGACY = StorageNames(
        database = "ivywallet.db",
        dataStore = "ivy_wallet_datastore_v1",
        sharedPrefs = "ivy_wallet_prefs",
    )
    val FERN = StorageNames(
        database = "fernwallet.db",
        dataStore = "fern_wallet_datastore_v1",
        sharedPrefs = "fern_wallet_prefs",
    )

    @Volatile
    private var resolved: StorageNames? = null

    /** The names to open the wallet's storage with. Moves legacy-named files first, once per process. */
    fun names(context: Context): StorageNames = resolved ?: synchronized(this) {
        resolved ?: StorageMigration(StorageDirs.of(context)).run().also { resolved = it }
    }
}

/** Where each store lives, as the platform puts them (Room/SQLite, Preferences DataStore, SharedPreferences). */
class StorageDirs(val databases: File, val dataStore: File, val sharedPrefs: File) {
    companion object {
        fun of(context: Context): StorageDirs {
            val app = context.applicationContext ?: context
            return StorageDirs(
                databases = requireNotNull(app.getDatabasePath(StorageIdentity.FERN.database).parentFile),
                dataStore = File(app.filesDir, "datastore"),
                sharedPrefs = File(app.dataDir, "shared_prefs"),
            )
        }
    }
}

class StorageMigration(
    private val dirs: StorageDirs,
    private val rename: (File, File) -> Boolean = { from, to -> from.renameTo(to) },
) {
    private val legacy = StorageIdentity.LEGACY
    private val fern = StorageIdentity.FERN

    fun run(): StorageNames = StorageNames(
        database = if (database()) fern.database else legacy.database,
        dataStore = if (dataStore()) fern.dataStore else legacy.dataStore,
        sharedPrefs = if (sharedPrefs()) fern.sharedPrefs else legacy.sharedPrefs,
    )

    /** True when the store is (now) under its Fern name, false when it stays under the legacy one. */
    private fun move(
        store: String,
        legacyExists: () -> Boolean,
        fernExists: () -> Boolean,
        migrate: () -> Unit,
    ): Boolean {
        val marker = marker(store)
        if (legacyExists() && fernExists()) {
            // Never resolved by deleting. With the marker the Fern files are the wallet (the legacy ones came later,
            // from an older build); without it the Fern files are of unknown origin and the legacy ones stay in use.
            val used = if (marker.exists()) "Fern" else "legacy"
            Timber.w("Storage migration: both names exist for $store; using the $used one, nothing changed")
            return marker.exists()
        }
        if (legacyExists()) {
            // Whatever fails, the files tell what happened: the store is used under whichever name it has now.
            @Suppress("TooGenericExceptionCaught")
            try {
                migrate()
            } catch (e: Exception) {
                Timber.w(e, "Storage migration of $store failed; it stays under its legacy name")
            }
        }
        val moved = !legacyExists()
        if (moved && !marker.exists()) {
            // Only decides a later conflict; a start that can't write it (full disk) is fine and retries next time.
            runCatching {
                marker.parentFile?.mkdirs()
                marker.createNewFile()
            }
                .onFailure { Timber.w(it, "Couldn't write ${marker.name}") }
        }
        return moved
    }

    private fun marker(store: String): File = when (store) {
        DATABASE -> db("${fern.database}.moved")
        DATASTORE -> File(dirs.dataStore, "${fern.dataStore}.moved")
        else -> File(dirs.sharedPrefs, "${fern.sharedPrefs}.moved")
    }

    private fun db(name: String): File = File(dirs.databases, name)
    private fun sidecars(name: String): List<File> = SIDECARS.map { File(dirs.databases, name + it) }
    private fun dataStoreFile(name: String): File = File(dirs.dataStore, "$name.preferences_pb")
    private fun prefsFile(name: String): File = File(dirs.sharedPrefs, "$name.xml")
    private fun prefsBackup(name: String): File = File(dirs.sharedPrefs, "$name.xml.bak")

    private fun database(): Boolean {
        val from = db(legacy.database)
        val to = db(fern.database)
        // A Fern-named WAL or journal without its database would be applied to the moved file: treat it as taken.
        val fernTaken = { to.exists() || sidecars(fern.database).any { it.exists() } }
        val moved = move(DATABASE, from::exists, fernTaken) {
            val size = checkpointAndVerify(from)
            renameOrThrow(from, to)
            if (to.length() != size) throw IOException("Moved database has ${to.length()} bytes, expected $size")
        }
        // The WAL is empty once the move happened; what is left of the old sidecars is cache, never data.
        if (moved && !from.exists()) {
            sidecars(legacy.database).filter { it.exists() && (it.name.endsWith("-shm") || it.length() == 0L) }
                .forEach { if (!it.delete()) Timber.w("Couldn't delete ${it.name}") }
        }
        return moved
    }

    /**
     * Writes everything in the WAL into the database file, so the single file holds the whole wallet. Returns the
     * database's size. Throws, having changed nothing a normal start wouldn't, if it can't (an unreadable or corrupt
     * file, a checkpoint that didn't finish, a full disk).
     */
    private fun checkpointAndVerify(file: File): Long {
        // The platform's default error handler deletes a database it finds corrupt; this one leaves it alone.
        val db = SQLiteDatabase.openDatabase(
            file.path,
            null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        ) { Timber.w("Storage migration: ${file.name} is corrupt; left as it is") }
        // Result row: busy, frames in the log, frames written back. Busy means another connection held it.
        val blocked = try {
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() && it.getInt(0) != 0 }
        } finally {
            db.close()
        }
        val unsaved = sidecars(file.name).filter { !it.name.endsWith("-shm") && it.exists() && it.length() > 0 }
        val error = when {
            blocked -> "WAL checkpoint was blocked"
            unsaved.isNotEmpty() -> "not empty after checkpoint: ${unsaved.map { it.name }}"
            else -> null
        }
        if (error != null) throw IOException(error)
        return file.length()
    }

    private fun dataStore(): Boolean {
        val from = dataStoreFile(legacy.dataStore)
        val to = dataStoreFile(fern.dataStore)
        return move(DATASTORE, from::exists, to::exists) { renameOrThrow(from, to) }
    }

    private fun sharedPrefs(): Boolean {
        val file = prefsFile(legacy.sharedPrefs)
        val backup = prefsBackup(legacy.sharedPrefs)
        val to = prefsFile(fern.sharedPrefs)
        val fernExists = { to.exists() || prefsBackup(fern.sharedPrefs).exists() }
        return move(PREFS, { file.exists() || backup.exists() }, fernExists) {
            // A backup means the last write didn't finish: like SharedPreferences itself, the backup is the data.
            if (backup.exists()) {
                if (file.exists() && !file.delete()) throw IOException("Couldn't drop the unfinished prefs write")
                renameOrThrow(backup, file)
            }
            renameOrThrow(file, to)
        }
    }

    private fun renameOrThrow(from: File, to: File) {
        if (to.exists()) throw IOException("${to.name} exists")
        if (!rename(from, to)) throw IOException("Couldn't rename ${from.name} to ${to.name}")
    }

    private companion object {
        const val DATABASE = "database"
        const val DATASTORE = "datastore"
        const val PREFS = "shared preferences"
        val SIDECARS = listOf("-wal", "-shm", "-journal")
    }
}
