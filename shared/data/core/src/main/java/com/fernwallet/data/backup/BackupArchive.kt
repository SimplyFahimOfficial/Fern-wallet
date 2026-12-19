package com.fernwallet.data.backup

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The parts of a backup file once it has been read and checked, before any of it is used. [json] may be longer
 * than the document (it is a buffer that was read into and not copied): only its first [jsonLength] bytes count.
 */
class BackupContents(
    /** The JSON document as stored: UTF-8 (format 4) or, in older files, UTF-16 with a byte-order mark. */
    val json: ByteArray,
    val jsonLength: Int,
    /** True if the JSON is UTF-8, so it can be decoded as a stream. */
    val utf8: Boolean,
    /** Validated images by entry name (`media/<id>.png` or `.jpg`); empty for formats before 4. */
    val media: Map<String, ByteArray>,
) {
    /** The JSON bytes in an array of their own length (a copy). */
    fun jsonBytes(): ByteArray = json.copyOf(jsonLength)
}

/** Bytes in the first [length] places of [array]; what a read into a growing buffer returns without copying it. */
class BackupBytes(val array: ByteArray, val length: Int) {
    /** Zeroes the buffer: for bytes that were a decrypted backup. */
    fun wipe() {
        array.fill(0)
    }
}

/** A growing byte buffer whose array can be used where it is, so a large backup isn't copied just to be sized right. */
class BackupBuffer(initialCapacity: Int = DEFAULT_BUFFER_SIZE) : ByteArrayOutputStream(initialCapacity) {
    fun bytes(): BackupBytes = BackupBytes(buf, count)

    /** Zeroes everything written and forgets it. */
    fun wipe() {
        buf.fill(0)
        reset()
    }
}

/** The backup is larger than a reader accepts, so it was not written (it would not restore). */
class BackupTooLargeException(message: String) : IOException(message)

/** An image to put in a backup: [name] is its entry name, [open] reads its bytes (may throw if it vanished). */
class BackupMediaSource(val name: String, val open: () -> InputStream)

/** How many images [BackupArchive.write] put in the file, and how many it left out (missing or over a limit). */
class BackupWriteResult(val mediaWritten: Int, val mediaOmitted: Int)

/**
 * Reads and writes the backup file format: a ZIP with exactly one `.json` entry, or, for very old
 * backups, the bare JSON file.
 *
 * - Format 1 to 3: `data.json` as UTF-16 (byte-order mark), nothing else ([writeZip]).
 * - Format 4: `data.json` as UTF-8 first, then the account images under `media/` ([write]).
 *
 * Reading happens fully in memory: entries are never extracted to disk, so entry names (e.g.
 * `../../shared_prefs/x.xml`) can't write anywhere. Sizes are capped so a crafted or corrupted
 * file can't exhaust memory (zip bomb); `media/` entries are also checked for name, type and image
 * dimensions ([BackupImages]).
 *
 * The writers enforce the very limits the reader does, so a file this app writes is a file this app can read:
 * what would not fit is refused ([BackupTooLargeException]) or, for images, left out and counted.
 */
object BackupArchive {
    /** Name of the JSON entry in backups written by this version. */
    const val JSON_ENTRY_NAME = "data.json"

    /**
     * Upper bound for the uncompressed UTF-8 JSON of format 4, and for the uncompressed size of all other ZIP entries
     * but images. Format 4 stores UTF-8 (half of UTF-16): a wallet with 100,000 transactions is roughly 60 MB as UTF-8,
     * so this leaves room for the parsed object graph on a phone. Not measured on a low-memory device (see docs).
     */
    const val MAX_JSON_BYTES: Long = 128L * 1024 * 1024

    /**
     * The same bound for backups written before format 4 (UTF-16, so twice the size): what every earlier version
     * accepted, so a backup that restored before still restores.
     */
    const val MAX_LEGACY_JSON_BYTES: Long = 256L * 1024 * 1024

    /** Per image, and for all images together. Images this app writes are at most a few hundred KB. */
    const val MAX_MEDIA_ENTRY_BYTES: Long = 4L * 1024 * 1024
    const val MAX_MEDIA_TOTAL_BYTES: Long = 64L * 1024 * 1024
    const val MAX_MEDIA_ENTRIES = 512

    // The JSON, up to MAX_MEDIA_ENTRIES images and a few folder entries or leftovers of other tools.
    private const val MAX_ENTRIES = 1 + MAX_MEDIA_ENTRIES + 31

    // Enough of the start of a JSON entry to tell UTF-16 from UTF-8 before its size limit is chosen.
    private const val SNIFF_BYTES = 64

    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    /**
     * Returns the backup JSON contained in [input] as text, or throws [BackupImportException].
     * The stream is not closed.
     */
    fun readJson(input: InputStream, maxJsonBytes: Long = MAX_LEGACY_JSON_BYTES): String =
        readContents(input, maxJsonBytes).let { decode(it.json, it.jsonLength) }

    /**
     * Reads and checks everything in [input]: the JSON and, for format 4, the images. Throws
     * [BackupImportException] for anything that isn't a well-formed backup. The stream is not closed.
     * [maxJsonBytes] bounds the UTF-16 JSON of older formats; a UTF-8 JSON is further bounded by [MAX_JSON_BYTES].
     */
    fun readContents(input: InputStream, maxJsonBytes: Long = MAX_LEGACY_JSON_BYTES): BackupContents {
        val buffered = BufferedInputStream(input)
        buffered.mark(ZIP_MAGIC.size)
        val header = ByteArray(ZIP_MAGIC.size)
        val headerSize = buffered.readNBytesCompat(header)
        buffered.reset()

        if (headerSize == 0) throw BackupImportException(ImportFailure.NOT_A_BACKUP)

        val contents = if (headerSize == ZIP_MAGIC.size && header.contentEquals(ZIP_MAGIC)) {
            readZip(buffered, maxJsonBytes)
        } else {
            // Legacy: a bare JSON file (no ZIP).
            buffered.readJsonBytes(
                maxJsonBytes
            ).let { BackupContents(it.array, it.length, utf8 = false, media = emptyMap()) }
        }
        return contents.checked()
    }

    /**
     * Writes [json] as a format 1 to 3 backup ZIP (one UTF-16 `data.json` entry) to [output]: the previous
     * exporter, kept for versions that don't know format 4. [output] is flushed but left open. Throws
     * [BackupTooLargeException] if the JSON is more than an older version, or this one, reads.
     */
    fun writeZip(output: OutputStream, json: String) {
        // 2 bytes more: the UTF-16 byte-order mark, which the reader counts too
        if (2L + json.length.toLong() * 2 > MAX_LEGACY_JSON_BYTES) {
            throw BackupTooLargeException("The JSON is too large")
        }
        ZipOutputStream(KeepOpen(output)).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY_NAME))
            zip.write(json.toByteArray(Charsets.UTF_16))
            zip.closeEntry()
        }
    }

    /**
     * Writes a format 4 backup to [output]: `data.json` (written by [writeJson] as UTF-8) first, then each
     * of [media]. [output] is flushed but left open, so the caller can sync and close it.
     *
     * Throws [BackupTooLargeException] if the JSON would be larger than [MAX_JSON_BYTES]. An image that can't be
     * read any more, is larger than [MAX_MEDIA_ENTRY_BYTES], or would take the images over [MAX_MEDIA_TOTAL_BYTES]
     * or [MAX_MEDIA_ENTRIES] is left out (the importer drops the reference to it) and counted in the result.
     */
    fun write(
        output: OutputStream,
        media: List<BackupMediaSource>,
        writeJson: (OutputStream) -> Unit
    ): BackupWriteResult {
        var written = 0
        var total = 0L
        ZipOutputStream(KeepOpen(output)).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY_NAME))
            writeJson(LimitedOutput(zip, MAX_JSON_BYTES))
            zip.closeEntry()
            for (source in media) {
                require(BackupImages.isValidEntryName(source.name)) { "Not a media entry name: ${source.name}" }
                val bytes = readOrNull(source)
                val fits = bytes != null && written < MAX_MEDIA_ENTRIES && total + bytes.size <= MAX_MEDIA_TOTAL_BYTES
                if (bytes != null && fits) {
                    zip.putNextEntry(ZipEntry(source.name))
                    zip.write(bytes)
                    zip.closeEntry()
                    written++
                    total += bytes.size
                }
            }
        }
        return BackupWriteResult(mediaWritten = written, mediaOmitted = media.size - written)
    }

    // Counts what passes and refuses the byte that would take it over the limit the reader enforces.
    private class LimitedOutput(target: OutputStream, private val limit: Long) : FilterOutputStream(target) {
        private var count = 0L

        override fun write(b: Int) {
            charge(1)
            out.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            charge(len)
            out.write(b, off, len)
        }

        private fun charge(bytes: Int) {
            count += bytes
            if (count > limit) throw BackupTooLargeException("The JSON is larger than $limit bytes")
        }

        // Closing is the ZIP's job.
        override fun close() {
            flush()
        }
    }

    // Closing the ZIP releases its deflater; the caller's stream stays open to be synced and closed by them.
    @Suppress("UnnecessaryPassThroughClass") // it is the point: close() must not close the caller's stream
    private class KeepOpen(target: OutputStream) : FilterOutputStream(target) {
        // FilterOutputStream writes byte by byte unless told otherwise.
        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
        }

        override fun close() {
            flush()
        }
    }

    // An image that vanished, or is larger than a backup may hold, is left out like a missing file.
    private fun readOrNull(source: BackupMediaSource): ByteArray? = try {
        source.open().use { it.readLimited(MAX_MEDIA_ENTRY_BYTES) }
    } catch (e: IOException) {
        null
    } catch (e: BackupImportException) {
        null
    }

    // maxBytes bounds the uncompressed size of everything except images, which have their own budget:
    // other entries are decompressed (and discarded) too, so they count against the same one.
    @Suppress("NestedBlockDepth") // one loop over the entries, one branch per kind of entry
    private fun readZip(input: InputStream, maxBytes: Long): BackupContents = try {
        val zip = ZipInputStream(input)
        var json: BackupBytes? = null
        val media = linkedMapOf<String, ByteArray>()
        var used = 0L // bytes of everything but images, so far
        var mediaRemaining = MAX_MEDIA_TOTAL_BYTES
        var entryCount = 0
        var entry = zip.nextEntry
        while (entry != null) {
            entryCount++
            if (entryCount > MAX_ENTRIES) notABackup()
            val name = entry.name
            when {
                name.startsWith(BackupImages.MEDIA_PREFIX) && !entry.isDirectory -> {
                    // A name this version doesn't write, or the same name twice, makes the file untrusted.
                    if (!BackupImages.isValidEntryName(name) || name in media) notABackup()
                    if (media.size >= MAX_MEDIA_ENTRIES) notABackup()
                    val bytes = zip.readLimited(minOf(MAX_MEDIA_ENTRY_BYTES, mediaRemaining))
                    mediaRemaining -= bytes.size
                    media[name] = bytes
                }
                !entry.isDirectory && name.endsWith(".json", ignoreCase = true) -> {
                    // A second JSON file is refused before it is decompressed.
                    if (json != null) notABackup()
                    json = zip.readJsonBytes(maxBytes - used, MAX_JSON_BYTES - used)
                    used += json.length
                }
                else -> {
                    // After a format 4 JSON, the smaller budget of format 4 holds for everything that isn't an image.
                    val limit = if (json.isUtf8()) MAX_JSON_BYTES else maxBytes
                    used += zip.discardLimited(maxOf(0L, limit - used))
                }
            }
            entry = zip.nextEntry
        }
        (json ?: notABackup()).let { BackupContents(it.array, it.length, utf8 = false, media = media) }
    } catch (e: IOException) {
        // Includes ZipException: a damaged or truncated archive.
        throw BackupImportException(ImportFailure.CORRUPTED, e)
    }

    /** The first [count] bytes of [input] (fewer at the end), without consuming them. */
    internal fun peek(input: BufferedInputStream, count: Int): ByteArray {
        input.mark(count)
        val bytes = ByteArray(count)
        val size = input.readNBytesCompat(bytes)
        input.reset()
        return bytes.copyOf(size)
    }

    /** Everything in [input], or [ImportFailure.TOO_LARGE] if it is longer than [maxBytes]. */
    internal fun readFully(input: InputStream, maxBytes: Long): BackupBytes {
        val out = BackupBuffer()
        input.copyLimited(out, maxBytes)
        return out.bytes()
    }

    // A JSON entry's limit depends on what it is: UTF-8 (format 4) is held to MAX_JSON_BYTES, UTF-16 (every earlier
    // format) keeps the budget it always had. The first bytes tell which, before more than that is read.
    private fun InputStream.readJsonBytes(budget: Long, utf8Budget: Long = MAX_JSON_BYTES): BackupBytes {
        val sniff = ByteArray(SNIFF_BYTES)
        val sniffed = readNBytesCompat(sniff)
        val limit = if (looksLikeUtf8Json(sniff, sniffed)) minOf(budget, utf8Budget) else budget
        if (sniffed > limit) throw BackupImportException(ImportFailure.TOO_LARGE)
        val out = BackupBuffer()
        out.write(sniff, 0, sniffed)
        if (sniffed == SNIFF_BYTES) copyLimited(out, limit - sniffed)
        return out.bytes()
    }

    private fun InputStream.copyLimited(out: OutputStream, maxBytes: Long) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw BackupImportException(ImportFailure.TOO_LARGE)
            out.write(buffer, 0, read)
        }
    }

    private fun BackupContents.checked(): BackupContents {
        val isUtf8 = looksLikeUtf8Json(json, jsonLength)
        val isJsonObject = if (isUtf8) {
            (0 until jsonLength).firstOrNull { json[it].toInt().toChar() !in ASCII_WHITESPACE }
                ?.let { json[it] == '{'.code.toByte() } == true
        } else {
            decode(json, jsonLength).trimStart().startsWith("{")
        }
        if (!isJsonObject) notABackup()
        for ((name, bytes) in media) {
            val extension = BackupImages.extensionOf(name) ?: notABackup()
            // The header is read, nothing is decoded: a huge declared size is refused here.
            if (BackupImages.checkedSize(bytes, extension) == null) {
                throw BackupImportException(ImportFailure.CORRUPTED)
            }
        }
        return BackupContents(json, jsonLength, isUtf8, media)
    }

    private fun BackupBytes?.isUtf8(): Boolean = this != null && looksLikeUtf8Json(array, length)

    private fun notABackup(): Nothing = throw BackupImportException(ImportFailure.NOT_A_BACKUP)

    private val ASCII_WHITESPACE = charArrayOf(' ', '\t', '\n', '\r')

    /**
     * Text as stored by this version and by hand: no UTF-16 byte-order mark, and starting with `{` or white
     * space. Anything else is read as UTF-16, as older backups are.
     */
    private fun looksLikeUtf8Json(bytes: ByteArray, length: Int): Boolean {
        if (hasUtf16Bom(bytes, length)) return false
        val firstChar = bytes.takeIf { length > 0 }?.first()?.toInt()?.toChar()
        return firstChar == '{' || firstChar?.isWhitespace() == true
    }

    /**
     * Backups before format 4 are written as UTF-16 with a byte-order mark. Files without a BOM that look
     * like plain JSON are read as UTF-8 (format 4, or a hand-edited file).
     */
    internal fun decode(bytes: ByteArray, length: Int = bytes.size): String =
        if (looksLikeUtf8Json(bytes, length)) {
            String(bytes, 0, length, Charsets.UTF_8)
        } else {
            String(bytes, 0, length, Charsets.UTF_16)
        }

    private fun hasUtf16Bom(bytes: ByteArray, length: Int): Boolean {
        if (length < 2) return false
        val first = bytes[0]
        val second = bytes[1]
        val bigEndian = first == BOM_HIGH && second == BOM_LOW
        val littleEndian = first == BOM_LOW && second == BOM_HIGH
        return bigEndian || littleEndian
    }

    private const val BOM_HIGH: Byte = 0xFE.toByte()
    private const val BOM_LOW: Byte = 0xFF.toByte()

    private fun InputStream.readLimited(maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw BackupImportException(ImportFailure.TOO_LARGE)
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun InputStream.discardLimited(maxBytes: Long): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw BackupImportException(ImportFailure.TOO_LARGE)
        }
        return total
    }

    private fun InputStream.readNBytesCompat(target: ByteArray): Int {
        var offset = 0
        while (offset < target.size) {
            val read = read(target, offset, target.size - offset)
            if (read < 0) break
            offset += read
        }
        return offset
    }
}

/** Why a backup couldn't be restored. Shown to the user; nothing is written in any of these cases. */
enum class ImportFailure {
    /** Not a Fern Wallet backup (no JSON inside, several JSON files, or not JSON at all). */
    NOT_A_BACKUP,

    /** The ZIP or the JSON inside is damaged or can't be read. */
    CORRUPTED,

    /** The backup is larger than the app can safely load. */
    TOO_LARGE,

    /** Made by a newer app version, using a format this version doesn't understand. */
    NEWER_VERSION,

    /** Reading was fine but saving failed; the database was left unchanged. */
    SAVE_FAILED,

    /** The user cancelled the import when asked about transfers to missing accounts; nothing changed. */
    CANCELLED,

    /** The wallet changed while the user was answering that question; nothing changed. */
    CHANGED,

    /** The file is password protected and no password was given. */
    PASSWORD_REQUIRED,

    /**
     * Decryption failed: the password is wrong, or the file was changed or damaged. AES-GCM can't tell these
     * apart, and neither can the app, so it says both.
     */
    WRONG_PASSWORD_OR_CORRUPTED,
}

class BackupImportException(
    val failure: ImportFailure,
    cause: Throwable? = null,
) : Exception(failure.name, cause)
