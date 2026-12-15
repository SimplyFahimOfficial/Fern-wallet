package com.ivy.data.backup.auto

import com.ivy.base.time.TimeProvider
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

    override fun list(): List<BackupFolderFile> {
        failList?.let { throw it }
        if (!accessible) throw BackupFolderUnavailableException()
        return entries.values.map { it.file() }
    }

    override fun create(name: String, mimeType: String): BackupFolderFile {
        if (!accessible) throw BackupFolderUnavailableException()
        var unique = name
        var n = 1
        while (entries.values.any { it.name == unique }) {
            unique = name.replace(Regex("(\\.[a-z]+)(\\.part)?$"), " (${n++})$0")
        }
        val made = put(unique, ByteArray(0))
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

    override fun delete(file: BackupFolderFile): Boolean {
        if (failDelete || failDeleteIf(file.name)) return false
        entries.remove(file.id)
        return true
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

    /** Called inside every change, before it is made: a place for a test to interleave another change. */
    var beforeChange: () -> Unit = {}
    private val lock = java.util.concurrent.locks.ReentrantLock()

    override fun revision(): Long = revision
    override fun <T> transaction(block: () -> T): T = lock.withLock(block)

    override fun config(): AutoBackupConfig = config
    override fun saveConfig(config: AutoBackupConfig): Unit = transaction {
        beforeChange()
        revision++
        this.config = config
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
        revision++
        wrapped = value
    }

    override fun clear(): Unit = transaction {
        revision++
        cleared = true
        config = AutoBackupConfig()
        status = AutoBackupStatus()
        wrapped = null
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

    override fun save(password: CharArray) {
        stored = wrapper.wrap(password)
        this.password = password.copyOf()
    }

    override fun load(): CharArray? = if (unreadable) null else stored?.let(wrapper::unwrap) ?: password?.copyOf()
    override fun hasCredential(): Boolean = stored != null || password != null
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
