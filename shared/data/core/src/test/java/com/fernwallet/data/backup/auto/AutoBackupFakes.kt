package com.fernwallet.data.backup.auto

import com.fernwallet.base.time.TimeProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.concurrent.withLock

/** A folder in memory, with the ways a real one fails. */
internal class FakeBackupFolder : BackupFolder {
    class Entry(val id: String, var name: String, var bytes: ByteArray, var lastModified: Long)

    val entries = LinkedHashMap<String, Entry>()
    var accessible = true
    var supportsRename = true

    /** Called with the file just before its bytes are stored; may throw to fail the write. */
    var beforeWrite: (name: String) -> Unit = {}

    /** Stores only this many bytes, then throws: a write cut short. */
    var cutWriteAfter: Int? = null

    /** Changes the bytes that are read back. */
    var corruptReads: ((ByteArray) -> ByteArray)? = null
    var failList: IOException? = null
    var failDelete = false

    /** Makes the file with this name and then fails, as a provider does that made it but can't say so or undo it. */
    var createThenFail: (String) -> IOException? = { null }

    /** Files with these names can't be deleted. */
    var failDeleteIf: (String) -> Boolean = { false }

    /** The provider says it can rename and then doesn't. */
    var renameReturnsNull = false
    var clock = 1_000L

    fun names(): List<String> = entries.values.map { it.name }.sorted()

    fun put(name: String, bytes: ByteArray = ByteArray(10), modified: Long = clock++): Entry =
        Entry(UUID.randomUUID().toString(), name, bytes, modified).also { entries[it.id] = it }

    private fun BackupFolderFile.entry(): Entry = entries[id] ?: throw java.io.FileNotFoundException(name)

    private fun Entry.file(): BackupFolderFile = BackupFolderFile(id, name, lastModified, bytes.size.toLong())

    override fun isAccessible(): Boolean = accessible

    /** A listing that is a stale cache: these files exist (find and delete see them) but are not in it. */
    var hiddenFromListing: (Entry) -> Boolean = { false }

    /** Fails a lookup by id: the provider can't say what a document is. */
    var failFind: IOException? = null

    override fun list(): List<BackupFolderFile> {
        failList?.let { throw it }
        if (!accessible) throw BackupFolderUnavailableException()
        return entries.values.filterNot(hiddenFromListing).map { it.file() }
    }

    override fun find(id: String): BackupFolderFile? {
        failFind?.let { throw it }
        if (!accessible) throw BackupFolderUnavailableException()
        return entries[id]?.file()
    }

    /** A create with this name never returns: the provider made the document and the process was killed. */
    var diesInCreate: (String) -> Boolean = { false }
    val diedInCreate = java.util.concurrent.CountDownLatch(1)

    /** Every name a file was created with, in order: what was ever put in the folder, even if it was deleted again. */
    val created = mutableListOf<String>()

    override fun create(name: String, mimeType: String, onCreated: (String) -> Unit): BackupFolderFile {
        created += name
        if (!accessible) throw BackupFolderUnavailableException()
        var unique = name
        var n = 1
        while (entries.values.any { it.name == unique }) {
            unique = name.replace(Regex("(\\.[a-z]+)(\\.part)?$"), " (${n++})$0")
        }
        val made = put(unique, ByteArray(0))
        if (diesInCreate(name)) {
            // The process dies after the provider made the document and before it told anyone: nothing runs again.
            diedInCreate.countDown()
            Thread.sleep(Long.MAX_VALUE)
        }
        onCreated(made.id)
        createThenFail(name)?.let { throw it }
        return made.file()
    }

    override fun openWrite(file: BackupFolderFile): OutputStream {
        val entry = file.entry()
        beforeWrite(entry.name)
        return object : ByteArrayOutputStream() {
            override fun close() {
                val limit = cutWriteAfter
                if (limit != null) {
                    entry.bytes = toByteArray().copyOf(minOf(limit, size()))
                    throw IOException("The drive was removed")
                }
                entry.bytes = toByteArray()
            }
        }
    }

    override fun openRead(file: BackupFolderFile): InputStream {
        val bytes = file.entry().bytes
        return ByteArrayInputStream(corruptReads?.invoke(bytes) ?: bytes)
    }

    /** Called when a file is renamed, before the rename: a place for a test to change the settings meanwhile. */
    var beforeRename: () -> Unit = {}

    override fun canRename(file: BackupFolderFile): Boolean = supportsRename

    override fun rename(file: BackupFolderFile, newName: String): BackupFolderFile? {
        beforeRename()
        if (!supportsRename || renameReturnsNull) return null
        val entry = file.entry()
        var unique = newName
        if (entries.values.any { it !== entry && it.name == newName }) {
            unique = newName.replace(Regex("(\\.[a-z]+)$"), " (1)$0")
        }
        entry.name = unique
        return entry.file()
    }

    override fun deleteDocument(id: String): Boolean {
        val entry = entries[id]
        val blocked = entry != null && (failDelete || failDeleteIf(entry.name))
        if (!blocked) entries.remove(id)
        return !blocked
    }
}

internal class FakeFolders(val folder: FakeBackupFolder) : BackupFolders {
    val kept = mutableSetOf<String>()
    val released = mutableSetOf<String>()

    /** False: the system refuses to keep access to a folder. */
    var grantAccess = true

    override fun open(folderUri: String): BackupFolder = folder
    override fun keepAccess(folderUri: String): Boolean {
        if (grantAccess) kept += folderUri
        return grantAccess
    }

    override fun releaseAccess(folderUri: String) {
        released += folderUri
    }

    override fun displayName(folderUri: String): String? = "Backups"
}

internal class FakeAutoBackupStore(config: AutoBackupConfig = AutoBackupConfig()) : AutoBackupStore {
    private var config = config
    private var status = AutoBackupStatus()
    private var wrapped: String? = null
    private var revision = 0L
    var cleared = false
    private var journal = listOf<UnfinishedBackup>()

    override fun unfinished(): List<UnfinishedBackup> = journal
    override fun saveUnfinished(entry: UnfinishedBackup) {
        journal = journal.filter { it.name != entry.name } + entry
    }

    override fun forgetUnfinished(name: String) {
        journal = journal.filter { it.name != name }
    }

    override fun clearUnfinished() {
        journal = emptyList()
    }

    /** Called inside every change, before it is made: a place for a test to interleave another change. */
    var beforeChange: () -> Unit = {}
    private val lock = java.util.concurrent.locks.ReentrantLock()

    /** Called with the number of this read, after every read of the revision: a place to pause a run between steps. */
    var afterRevisionRead: (Int) -> Unit = {}
    private var revisionReads = 0

    override fun revision(): Long = revision.also { afterRevisionRead(++revisionReads) }
    override fun <T> transaction(block: () -> T): T = lock.withLock(block)

    override fun config(): AutoBackupConfig = config

    /** The write to disk fails: nothing is changed, as with the real store, which puts the old values back. */
    var failWrites = false

    private fun checkWritable() {
        check(!failWrites) { "Couldn't save preferences" }
    }

    override fun saveConfig(config: AutoBackupConfig): Unit = transaction {
        beforeChange()
        checkWritable()
        revision++
        this.config = config
    }

    override fun saveConfigWithCredential(config: AutoBackupConfig, wrapped: String?): Unit = transaction {
        beforeChange()
        checkWritable()
        revision++
        this.config = config
        this.wrapped = wrapped
    }

    override fun status(): AutoBackupStatus = status
    override fun recordSuccess(at: Long, fileName: String, bytes: Long, omittedImages: Int) {
        status = AutoBackupStatus(
            lastSuccessAt = at,
            lastFileName = fileName,
            lastFileBytes = bytes,
            lastAttemptAt = at,
            lastOmittedImages = omittedImages,
        )
    }

    override fun recordFailure(at: Long, failure: AutoBackupFailure) {
        status = status.copy(lastAttemptAt = at, lastFailure = failure)
    }

    override fun wrappedCredential(): String? = wrapped
    override fun saveWrappedCredential(value: String?): Unit = transaction {
        checkWritable()
        revision++
        wrapped = value
    }

    override fun clear(): Unit = transaction {
        revision++
        cleared = true
        config = AutoBackupConfig()
        status = AutoBackupStatus()
        wrapped = null
        journal = emptyList()
    }
}

/** The real wrapping on a software AES key instead of the Keystore's. */
internal class FakeVault(
    var password: CharArray? = null,
    private val key: SecretKey = newKey()
) : BackupCredentialVault {
    var unreadable = false
    private val wrapper = CredentialWrapper { key }
    var stored: String? = null

    /** Where the wrapped password is kept, as in the app: what the controller saved is what [load] reads. */
    var store: AutoBackupStore? = null

    override fun wrap(password: CharArray): String = wrapper.wrap(password)

    /** A password saved before the test starts (the controller doesn't take this way). */
    fun save(password: CharArray) {
        stored = wrapper.wrap(password)
        this.password = password.copyOf()
    }

    override fun load(): CharArray? = if (unreadable) {
        null
    } else {
        store?.wrappedCredential()?.let(wrapper::unwrap) ?: stored?.let(wrapper::unwrap) ?: password?.copyOf()
    }

    override fun hasCredential(): Boolean = stored != null || password != null || store?.wrappedCredential() != null
    override fun clear() {
        stored = null
        password = null
    }

    companion object {
        fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }
}

internal class FakeTime(var now: Instant = Instant.parse("2026-12-14T10:30:00Z")) : TimeProvider {
    override fun getZoneId(): ZoneId = ZoneOffset.UTC
    override fun utcNow(): Instant = now
    override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(now, ZoneOffset.UTC)
    override fun localDateNow(): LocalDate = localNow().toLocalDate()
    override fun localTimeNow(): LocalTime = localNow().toLocalTime()
}

internal val GoodPassword = "correct horse battery staple".toCharArray()
