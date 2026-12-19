package com.fernwallet.data.backup.auto

import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.withLock

/**
 * A backup file a run has started in the folder and not yet published, as the provider's **document ids** (not
 * names, which a provider may change and a listing may not show yet). The store keeps these before the next step is
 * taken, so after a crash the next run finds exactly what to remove, and what must never be counted as a backup.
 *
 * - Where the provider can rename, [name] is the `.part` name and [fileId] its document.
 * - Where it can't, [name] is the final name, [markerId] the marker and [fileId] the file written next to it.
 *   [fileMayExist] is true from the moment its creation is started, because a crash during that call leaves it
 *   unknown whether the file exists: the marker then stays until a listing shows the file and it is removed.
 */
@Suppress("DataClassDefaultValues", "DataClassTypedIDs") // the ids are the provider's document URIs, opaque here
data class UnfinishedBackup(
    val name: String,
    val fileId: String? = null,
    val markerId: String? = null,
    val fileMayExist: Boolean = false,
)

/** The text form kept in the preferences: one line per entry, fields URL-encoded and separated by spaces. */
internal object UnfinishedBackupCodec {
    private const val NONE = "~" // URLEncoder always encodes "~", so it can't be a value

    fun encode(entries: List<UnfinishedBackup>): String = entries.joinToString("\n") { entry ->
        listOf(entry.name, entry.fileId, entry.markerId, if (entry.fileMayExist) "1" else "0")
            .joinToString(" ") { it?.let { value -> URLEncoder.encode(value, "UTF-8") } ?: NONE }
    }

    fun decode(text: String?): List<UnfinishedBackup> = text.orEmpty().lines().mapNotNull { line ->
        val fields = line.split(" ")
        if (fields.size != FIELDS) return@mapNotNull null
        fun value(i: Int) = fields[i].takeIf { it != NONE }?.let { URLDecoder.decode(it, "UTF-8") }
        UnfinishedBackup(name = value(0) ?: return@mapNotNull null, value(1), value(2), fields[FLAG] == "1")
    }

    private const val FIELDS = 4
    private const val FLAG = 3
}

/**
 * Lets encryption be turned on only when no plain backup is being written, and no plain backup start while it is
 * being turned on. A plain file in the folder, even a `.part`, can be read by whatever syncs that folder the moment it
 * exists, so it can't be "fixed" afterwards: the transition waits for the write instead, and is acknowledged only when
 * none is going.
 */
@Singleton
class PlainWriteGate @Inject constructor() {
    private val lock = ReentrantLock()
    private val idle = lock.newCondition()
    private var writing = 0
    private var holding = 0

    /** True, and counted as writing until [end], if no transition is going and [stillValid] holds (under the lock). */
    fun tryBegin(stillValid: () -> Boolean): Boolean = lock.withLock {
        if (holding > 0 || !stillValid()) {
            false
        } else {
            writing++
            true
        }
    }

    fun end(): Unit = lock.withLock {
        writing--
        if (writing == 0) idle.signalAll()
    }

    /**
     * Runs [block] once no plain write is going, and lets none begin until it is done. False, with [block] not run, if
     * one is still going after [timeoutMillis].
     */
    fun whileNoPlainWrite(timeoutMillis: Long, block: () -> Unit): Boolean {
        if (!waitUntilIdle(timeoutMillis)) return false
        try {
            block()
        } finally {
            lock.withLock { holding-- }
        }
        return true
    }

    // Counts as holding from the start, so a write that begins meanwhile is refused instead of overtaking the wait.
    private fun waitUntilIdle(timeoutMillis: Long): Boolean = lock.withLock {
        holding++
        var left = TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        try {
            while (writing > 0 && left > 0) left = idle.awaitNanos(left)
            (writing == 0).also { if (!it) holding-- }
        } catch (e: InterruptedException) {
            holding--
            throw e
        }
    }
}
