package com.ivy.data.backup

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The parts of a backup file once it has been read and checked, before any of it is used. */
class BackupContents(
    /** The JSON document as stored: UTF-8 (format 4) or, in older files, UTF-16 with a byte-order mark. */
    val json: ByteArray,
    /** True if [json] is UTF-8, so it can be decoded as a stream. */
    val utf8: Boolean,
    /** Validated images by entry name (`media/<id>.png` or `.jpg`); empty for formats before 4. */
    val media: Map<String, ByteArray>,
)

/** An image to put in a backup: [name] is its entry name, [open] reads its bytes (may throw if it vanished). */
class BackupMediaSource(val name: String, val open: () -> InputStream)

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
 */
object BackupArchive {
    /** Name of the JSON entry in backups written by this version. */
    const val JSON_ENTRY_NAME = "data.json"

    /**
     * Upper bound for the uncompressed JSON, and for the uncompressed size of all ZIP entries other
     * than images. Format 4 stores UTF-8 (half of UTF-16): a wallet with 100,000 transactions is roughly
     * 60 MB as UTF-8 and 120 MB as UTF-16, so this still reads every wallet that fit the old
     * 256 MB limit in practice, while leaving room for the parsed object graph on a phone. Not measured
     * on a low-memory device (see docs).
     */
    const val MAX_JSON_BYTES: Long = 128L * 1024 * 1024

    /** Per image, and for all images together. Images this app writes are at most a few hundred KB. */
    const val MAX_MEDIA_ENTRY_BYTES: Long = 4L * 1024 * 1024
    const val MAX_MEDIA_TOTAL_BYTES: Long = 64L * 1024 * 1024
    private const val MAX_MEDIA_ENTRIES = 512

    // The JSON, up to MAX_MEDIA_ENTRIES images and a few folder entries or leftovers of other tools.
    private const val MAX_ENTRIES = 1 + MAX_MEDIA_ENTRIES + 31

    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    /**
     * Returns the backup JSON contained in [input] as text, or throws [BackupImportException].
     * The stream is not closed.
     */
    fun readJson(input: InputStream, maxJsonBytes: Long = MAX_JSON_BYTES): String =
        decode(readContents(input, maxJsonBytes).json)

    /**
     * Reads and checks everything in [input]: the JSON and, for format 4, the images. Throws
     * [BackupImportException] for anything that isn't a well-formed backup. The stream is not closed.
     */
    fun readContents(input: InputStream, maxJsonBytes: Long = MAX_JSON_BYTES): BackupContents {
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
            BackupContents(buffered.readLimited(maxJsonBytes), utf8 = false, media = emptyMap())
        }
        return contents.checked()
    }

    /**
     * Writes [json] as a format 1 to 3 backup ZIP (one UTF-16 `data.json` entry) to [output]: the previous
     * exporter, kept for versions that don't know format 4. [output] is flushed but left open.
     */
    fun writeZip(output: OutputStream, json: String) {
        ZipOutputStream(KeepOpen(output)).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY_NAME))
            zip.write(json.toByteArray(Charsets.UTF_16))
            zip.closeEntry()
        }
    }

    /**
     * Writes a format 4 backup to [output]: `data.json` (written by [writeJson] as UTF-8) first, then each
     * of [media]. An image that can't be read any more is left out (the importer drops the reference to
     * it). [output] is flushed but left open, so the caller can sync and close it.
     */
    fun write(output: OutputStream, media: List<BackupMediaSource>, writeJson: (OutputStream) -> Unit) {
        ZipOutputStream(KeepOpen(output)).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY_NAME))
            writeJson(zip)
            zip.closeEntry()
            for (source in media) {
                require(BackupImages.isValidEntryName(source.name)) { "Not a media entry name: ${source.name}" }
                val bytes = readOrNull(source) ?: continue
                zip.putNextEntry(ZipEntry(source.name))
                zip.write(bytes)
                zip.closeEntry()
            }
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
        var json: ByteArray? = null
        val media = linkedMapOf<String, ByteArray>()
        var remaining = maxBytes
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
                    val bytes = zip.readLimited(minOf(MAX_MEDIA_ENTRY_BYTES, mediaRemaining))
                    mediaRemaining -= bytes.size
                    media[name] = bytes
                }
                !entry.isDirectory && name.endsWith(".json", ignoreCase = true) -> {
                    // A second JSON file is refused before it is decompressed.
                    if (json != null) notABackup()
                    json = zip.readLimited(remaining)
                    remaining -= json.size
                }
                else -> remaining -= zip.discardLimited(remaining)
            }
            entry = zip.nextEntry
        }
        BackupContents(json ?: notABackup(), utf8 = false, media = media)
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
    internal fun readFully(input: InputStream, maxBytes: Long): ByteArray = input.readLimited(maxBytes)

    private fun BackupContents.checked(): BackupContents {
        val isUtf8 = looksLikeUtf8Json(json)
        val isJsonObject = if (isUtf8) {
            json.firstOrNull { it.toInt().toChar() !in ASCII_WHITESPACE } == '{'.code.toByte()
        } else {
            decode(json).trimStart().startsWith("{")
        }
        if (!isJsonObject) notABackup()
        for ((name, bytes) in media) {
            val extension = BackupImages.extensionOf(name) ?: notABackup()
            // The header is read, nothing is decoded: a huge declared size is refused here.
            if (BackupImages.checkedSize(bytes, extension) == null) {
                throw BackupImportException(ImportFailure.CORRUPTED)
            }
        }
        return BackupContents(json, isUtf8, media)
    }

    private fun notABackup(): Nothing = throw BackupImportException(ImportFailure.NOT_A_BACKUP)

    private val ASCII_WHITESPACE = charArrayOf(' ', '\t', '\n', '\r')

    /**
     * Text as stored by this version and by hand: no UTF-16 byte-order mark, and starting with `{` or white
     * space. Anything else is read as UTF-16, as older backups are.
     */
    private fun looksLikeUtf8Json(bytes: ByteArray): Boolean {
        if (hasUtf16Bom(bytes)) return false
        val firstChar = bytes.firstOrNull()?.toInt()?.toChar()
        return firstChar == '{' || firstChar?.isWhitespace() == true
    }

    /**
     * Backups before format 4 are written as UTF-16 with a byte-order mark. Files without a BOM that look
     * like plain JSON are read as UTF-8 (format 4, or a hand-edited file).
     */
    internal fun decode(bytes: ByteArray): String =
        if (looksLikeUtf8Json(bytes)) String(bytes, Charsets.UTF_8) else String(bytes, Charsets.UTF_16)

    private fun hasUtf16Bom(bytes: ByteArray): Boolean {
        if (bytes.size < 2) return false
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
    /** Not a Fern/Ivy Wallet backup (no JSON inside, several JSON files, or not JSON at all). */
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
