package com.fernwallet.wallet

import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.storage.StorageDirs
import com.fernwallet.base.storage.StorageIdentity
import com.fernwallet.base.storage.StorageMigration
import com.fernwallet.base.storage.StorageNames
import com.fernwallet.data.db.FernRoomDatabase
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.File

/**
 * PR-16 storage identity: an install from before it keeps its wallet under the upstream names. These tests build
 * such installs on disk (a real Room database with every table filled, a WAL a killed process left behind, the
 * DataStore and SharedPreferences files with the app lock and backup settings) and check that the move keeps every
 * byte and row, survives being interrupted at any point, and leaves the old files in use whenever it can't move them.
 */
@RunWith(AndroidJUnit4::class)
class StorageMigrationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<FernAndroidApp>()
    private val legacy = StorageIdentity.LEGACY
    private val fern = StorageIdentity.FERN

    private val dirs by lazy {
        StorageDirs(
            databases = tmp.newFolder("databases"),
            dataStore = tmp.newFolder("files", "datastore"),
            sharedPrefs = tmp.newFolder("shared_prefs"),
        )
    }

    private fun db(name: String) = File(dirs.databases, name)
    private fun side(name: String, suffix: String) = File(dirs.databases, name + suffix)
    private fun dataStore(name: String) = File(dirs.dataStore, "$name.preferences_pb")
    private fun prefs(name: String) = File(dirs.sharedPrefs, "$name.xml")

    private fun migrate(rename: ((File, File) -> Boolean)? = null): StorageNames =
        if (rename == null) StorageMigration(dirs).run() else StorageMigration(dirs, rename).run()

    // ---- a realistic older install ----

    private val prefsXml = """
        <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
        <map>
            <boolean name="app_lock_enabled" value="true" />
            <boolean name="hide_current_balance" value="true" />
            <boolean name="onboarding_completed" value="true" />
            <string name="auto_backup_password_wrapped">AAECAwQFBgcICQ==</string>
        </map>
    """.trimIndent()

    /** A Room database (the real schema) with rows in every table, open; [inWal] keeps the writes in the WAL. */
    private fun roomWallet(file: File, inWal: Boolean): FernRoomDatabase {
        val room = Room.databaseBuilder(context, FernRoomDatabase::class.java, file.path)
            .addMigrations(*FernRoomDatabase.migrations())
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()
        val sql = room.openHelper.writableDatabase
        if (inWal) sql.query("PRAGMA wal_autocheckpoint=0").use { it.moveToFirst() }
        val names = sql.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        tables(names).forEach { table ->
            val columns = sql.query("PRAGMA table_info(`$table`)").use { c ->
                buildList { while (c.moveToNext()) add(c.getString(1) to c.getString(2)) }
            }
            repeat(ROWS) { row ->
                val values = columns.map { (name, type) -> value(table, name, type, row) }
                sql.execSQL(
                    "INSERT INTO `$table` (${columns.joinToString { "`${it.first}`" }}) " +
                        "VALUES (${values.joinToString { "?" }})",
                    values.toTypedArray(),
                )
            }
        }
        return room
    }

    private fun tables(all: List<String>) = all.filter {
        it !in setOf("android_metadata", "room_master_table") && !it.startsWith("sqlite_")
    }

    private fun value(table: String, column: String, type: String, row: Int): Any = when {
        type.startsWith("INTEGER") -> row * 7L + column.length
        type.startsWith("REAL") -> 1234.56 * (row + 1) + column.length // amounts and balances
        else -> "$table-$column-$row"
    }

    /** Every user table, every row, in a stable order: what "the wallet" is. */
    private fun snapshot(file: File): Map<String, List<String>> {
        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            val names = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
            return tables(names).associateWith { table ->
                db.rawQuery("SELECT * FROM `$table`", null).use { c ->
                    buildList {
                        while (c.moveToNext()) add((0 until c.columnCount).joinToString("|") { c.getString(it) ?: "∅" })
                    }.sorted()
                }
            }
        } finally {
            db.close()
        }
    }

    private fun writeDataStore(file: File) = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        PreferenceDataStoreFactory.create(scope = scope) { file }.edit {
            it[booleanPreferencesKey("app_lock_v1")] = true
            it[stringPreferencesKey("appearance_v1")] = "v1;preset=Ivy"
        }
        scope.coroutineContext[Job]!!.cancelAndJoin() // one DataStore per file at a time
    }

    private fun readDataStore(file: File): Map<String, Any> = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        PreferenceDataStoreFactory.create(scope = scope) { file }.data.first().asMap()
            .mapKeys { it.key.name }.also { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }

    private fun olderInstall(inWal: Boolean = false): Map<String, List<String>> {
        val room = roomWallet(db(legacy.database), inWal)
        val wallet = snapshot(db(legacy.database))
        room.close()
        writeDataStore(dataStore(legacy.dataStore))
        prefs(legacy.sharedPrefs).writeText(prefsXml)
        return wallet
    }

    // ---- the tests ----

    @Test
    fun `a fresh install uses the Fern names and creates only the markers`() {
        migrate() shouldBe fern
        dirs.databases.list()!!.toList() shouldBe listOf("${fern.database}.moved")
        dirs.sharedPrefs.list()!!.toList() shouldBe listOf("${fern.sharedPrefs}.moved")
        dirs.dataStore.list()!!.toList() shouldBe listOf("${fern.dataStore}.moved")
    }

    @Test
    fun `an older install moves to the Fern names with every row, setting and preference kept`() {
        val wallet = olderInstall()
        val prefsBytes = prefs(legacy.sharedPrefs).readBytes()

        migrate() shouldBe fern

        snapshot(db(fern.database)) shouldBe wallet
        wallet.values.sumOf { it.size } shouldBe wallet.size * ROWS // every table had rows
        readDataStore(dataStore(fern.dataStore)) shouldBe
            mapOf("app_lock_v1" to true, "appearance_v1" to "v1;preset=Ivy")
        prefs(fern.sharedPrefs).readBytes().toList() shouldBe prefsBytes.toList()
        listOf(db(legacy.database), dataStore(legacy.dataStore), prefs(legacy.sharedPrefs)).forEach {
            it.exists() shouldBe false
        }
        listOf("-wal", "-shm", "-journal").forEach { side(legacy.database, it).exists() shouldBe false }
    }

    @Test
    fun `Room opens the moved database with the current schema and finds the wallet`() {
        val wallet = olderInstall()
        migrate()

        val room = Room.databaseBuilder(context, FernRoomDatabase::class.java, db(fern.database).path)
            .addMigrations(*FernRoomDatabase.migrations())
            .build()
        val sql = room.openHelper.readableDatabase // validates Room's schema identity hash
        sql.query("SELECT COUNT(*), SUM(amount) FROM transactions").use { c ->
            c.moveToFirst()
            c.getInt(0) shouldBe ROWS
            c.getDouble(1) shouldNotBe 0.0
        }
        room.close()
        wallet.getValue("transactions").size shouldBe ROWS
    }

    @Test
    fun `committed writes still in the WAL of a killed process are kept`() {
        val room = roomWallet(db("killed.db"), inWal = true)
        val wallet = snapshot(db("killed.db"))
        // What the disk holds when the process is killed now: the WAL has the rows, the database file doesn't.
        listOf("", "-wal", "-shm").forEach { File(dirs.databases, "killed.db$it").copyTo(side(legacy.database, it)) }
        room.close()
        File(dirs.databases, "killed.db").delete()
        listOf("-wal", "-shm").forEach { File(dirs.databases, "killed.db$it").delete() }
        (side(legacy.database, "-wal").length() > 0) shouldBe true

        migrate().database shouldBe fern.database

        snapshot(db(fern.database)) shouldBe wallet
        side(legacy.database, "-wal").exists() shouldBe false
    }

    @Test
    fun `an interrupted move is finished on the next start, whichever step it stopped after`() {
        val wallet = olderInstall()
        // Stopped after the rename, before the old cache files were removed.
        db(legacy.database).renameTo(db(fern.database))
        side(legacy.database, "-shm").writeBytes(ByteArray(32))
        side(legacy.database, "-wal").createNewFile()
        // Stopped mid-way through the stores: the DataStore moved, the preferences didn't.
        dataStore(legacy.dataStore).renameTo(dataStore(fern.dataStore))

        migrate() shouldBe fern

        snapshot(db(fern.database)) shouldBe wallet
        side(legacy.database, "-shm").exists() shouldBe false
        side(legacy.database, "-wal").exists() shouldBe false
        prefs(fern.sharedPrefs).readText() shouldBe prefsXml
    }

    @Test
    fun `running it again changes nothing`() {
        olderInstall()
        migrate()
        val files = listOf(db(fern.database), dataStore(fern.dataStore), prefs(fern.sharedPrefs))
            .associateWith { it.readBytes().toList() }

        migrate() shouldBe fern

        files.forEach { (file, bytes) -> file.readBytes().toList() shouldBe bytes }
    }

    @Test
    fun `an unfinished SharedPreferences write is resolved like SharedPreferences does, the backup wins`() {
        prefs(legacy.sharedPrefs).writeText("<map><boolean name=\"app_lock_enabled\" val") // cut off mid-write
        File(dirs.sharedPrefs, "${legacy.sharedPrefs}.xml.bak").writeText(prefsXml)

        migrate().sharedPrefs shouldBe fern.sharedPrefs

        prefs(fern.sharedPrefs).readText() shouldBe prefsXml
        File(dirs.sharedPrefs, "${legacy.sharedPrefs}.xml.bak").exists() shouldBe false
    }

    @Test
    fun `when both names exist and the Fern files are of unknown origin, the legacy files stay in use`() {
        val wallet = olderInstall()
        db(fern.database).writeText("not the wallet")
        dataStore(fern.dataStore).writeText("x")
        prefs(fern.sharedPrefs).writeText("<map/>")

        migrate() shouldBe legacy

        snapshot(db(legacy.database)) shouldBe wallet
        db(fern.database).readText() shouldBe "not the wallet"
        prefs(legacy.sharedPrefs).readText() shouldBe prefsXml
    }

    @Test
    fun `legacy files an older build creates after the move are left alone and the moved wallet stays in use`() {
        val wallet = olderInstall()
        migrate()
        // An older build installed over this one (same version code) starts a new wallet under the legacy names.
        val stray = roomWallet(db(legacy.database), inWal = true)
        val strayWallet = snapshot(db(legacy.database))
        stray.close()
        prefs(legacy.sharedPrefs).writeText("<map/>")

        migrate() shouldBe fern

        snapshot(db(fern.database)) shouldBe wallet
        snapshot(db(legacy.database)) shouldBe strayWallet // kept, not deleted
        prefs(legacy.sharedPrefs).readText() shouldBe "<map/>"
        prefs(fern.sharedPrefs).readText() shouldBe prefsXml
    }

    @Test
    fun `a Fern-named WAL without its database blocks the move, so it is never applied to the wallet`() {
        val wallet = olderInstall()
        side(fern.database, "-wal").writeText("stray")

        migrate().database shouldBe legacy.database

        snapshot(db(legacy.database)) shouldBe wallet
        db(fern.database).exists() shouldBe false
    }

    @Test
    fun `a failed rename (full or read-only storage) leaves every store under its legacy name, untouched`() {
        val wallet = olderInstall()
        val prefsBytes = prefs(legacy.sharedPrefs).readBytes().toList()

        migrate(rename = { _, _ -> false }) shouldBe legacy

        snapshot(db(legacy.database)) shouldBe wallet
        prefs(legacy.sharedPrefs).readBytes().toList() shouldBe prefsBytes
        readDataStore(dataStore(legacy.dataStore))["app_lock_v1"] shouldBe true
        listOf(db(fern.database), dataStore(fern.dataStore), prefs(fern.sharedPrefs)).forEach {
            it.exists() shouldBe false
        }
    }

    @Test
    fun `a corrupt legacy database is neither moved nor deleted, and the other stores still move`() {
        val garbage = ByteArray(8192) { (it * 31).toByte() }
        db(legacy.database).writeBytes(garbage)
        prefs(legacy.sharedPrefs).writeText(prefsXml)

        val names = migrate()

        names.database shouldBe legacy.database
        names.sharedPrefs shouldBe fern.sharedPrefs
        db(legacy.database).readBytes().toList() shouldBe garbage.toList()
        db(fern.database).exists() shouldBe false
    }

    // ---- startup cost: the database is opened only when there is something to move ----

    @Test
    fun `a start with nothing left to move opens no database, before and after a move`() {
        var opened = 0
        fun start() = StorageMigration(dirs, beforeOpeningDatabase = { opened++ }).run()

        start() shouldBe fern // a fresh install
        opened shouldBe 0

        val wallet = olderInstall()
        start() shouldBe fern
        opened shouldBe 1
        repeat(3) { start() shouldBe fern }

        opened shouldBe 1 // the steady state is a few stat calls
        snapshot(db(fern.database)) shouldBe wallet
    }

    @Test
    fun `a database that keeps failing is tried at once three times, then at most once a day`() {
        val garbage = ByteArray(8192) { (it * 31).toByte() }
        db(legacy.database).writeBytes(garbage)
        var opened = 0
        var clock = T0
        fun start() = StorageMigration(dirs, now = { clock }, beforeOpeningDatabase = { opened++ }).run()

        repeat(3) {
            start().database shouldBe legacy.database
            clock += MINUTE
        }
        opened shouldBe 3

        repeat(5) { start().database shouldBe legacy.database }
        opened shouldBe 3 // backed off: no open, no checkpoint
        clock += 23 * HOUR
        start()
        opened shouldBe 3
        clock += 2 * HOUR // more than a day after the last failure
        start().database shouldBe legacy.database
        opened shouldBe 4
        start()
        opened shouldBe 4 // and backed off again
        db(legacy.database).readBytes().toList() shouldBe garbage.toList()
        db(fern.database).exists() shouldBe false
    }

    @Test
    fun `a failure that clears is retried at the next start and leaves no bookkeeping behind`() {
        val wallet = olderInstall()
        var busy = true
        val start = {
            StorageMigration(dirs, beforeOpeningDatabase = { if (busy) throw java.io.IOException("busy") }).run()
        }

        start().database shouldBe legacy.database
        File(dirs.databases, "${fern.database}.move-failed").exists() shouldBe true
        busy = false

        start().database shouldBe fern.database
        File(dirs.databases, "${fern.database}.move-failed").exists() shouldBe false
        snapshot(db(fern.database)) shouldBe wallet
    }

    @Test
    fun `a clock that went backwards does not hold a retry back`() {
        db(legacy.database).writeBytes(ByteArray(4096) { it.toByte() })
        var opened = 0
        var clock = T0
        fun start() = StorageMigration(dirs, now = { clock }, beforeOpeningDatabase = { opened++ }).run()
        repeat(3) { start() }

        clock = T0 - 10 * HOUR
        start()

        opened shouldBe 4
    }

    @Test
    fun `Room and SharedPrefs open the resolved names`() {
        // The test app has started already: a fresh install, so the Fern names.
        StorageIdentity.names(context) shouldBe fern
        val app = StorageDirs.of(context)

        context.db.openHelper.databaseName shouldBe fern.database
        context.db.openHelper.writableDatabase.path shouldBe File(app.databases, fern.database).path
        // The DataStore is one instance per process (like the delegate it replaces), so under Robolectric its file is
        // in the first test's directory; scripts/ci/tests/test_storage_names.py checks that it is opened by name.
        SharedPrefs(context).putBoolean("storage_check", true)
        shadowOf(Looper.getMainLooper()).idle()
        File(app.sharedPrefs, "${fern.sharedPrefs}.xml").exists() shouldBe true

        listOf(
            File(app.databases, legacy.database),
            File(app.dataStore, "${legacy.dataStore}.preferences_pb"),
            File(app.sharedPrefs, "${legacy.sharedPrefs}.xml"),
        ).forEach { it.exists() shouldBe false }
    }

    private companion object {
        const val ROWS = 3
        const val T0 = 1_800_000_000_000L
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
