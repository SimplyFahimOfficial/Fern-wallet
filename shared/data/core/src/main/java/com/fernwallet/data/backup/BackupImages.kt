package com.fernwallet.data.backup

/**
 * What a backup's `media/` entries may look like, checked before anything is decoded.
 *
 * Entry bytes are untrusted: a crafted PNG can declare 60,000 x 60,000 pixels in a few dozen bytes.
 * The size is read from the file header (never by decoding) and refused above [MAX_SIDE] or
 * [MAX_PIXELS]. The bytes are never stored as they are: the image store decodes and re-encodes every
 * one, like an image the user picked.
 */
// Offsets and markers of two binary formats: named constants for each would hide what the bytes are.
@Suppress("MagicNumber", "ReturnCount", "LoopWithTooManyJumpStatements")
internal object BackupImages {
    /** Files this app writes are at most 1080 px on the long side; this leaves room for later versions. */
    const val MAX_SIDE = 4096
    const val MAX_PIXELS = 16_000_000L

    /** Names of entries under `media/`: a flat file name, no path separators, no dot-only parts. */
    private val ENTRY_NAME = Regex("^media/([A-Za-z0-9][A-Za-z0-9_-]{0,63})\\.(png|jpg)$")

    const val MEDIA_PREFIX = "media/"

    /** True if [name] is a valid media entry name (`media/<id>.png` or `.jpg`). */
    fun isValidEntryName(name: String): Boolean = ENTRY_NAME.matches(name)

    /** The extension of a valid entry name: "png" or "jpg". */
    fun extensionOf(name: String): String? = ENTRY_NAME.matchEntire(name)?.groupValues?.get(2)

    /**
     * The pixel size of [bytes] if it is a PNG or JPEG whose type matches [extension] and whose size is
     * within bounds; null for anything else (wrong type, truncated header, zero or oversized).
     */
    fun checkedSize(bytes: ByteArray, extension: String): Pair<Int, Int>? {
        val size = when (extension) {
            "png" -> pngSize(bytes)
            "jpg" -> jpegSize(bytes)
            else -> null
        } ?: return null
        val (width, height) = size
        val ok = width in 1..MAX_SIDE && height in 1..MAX_SIDE && width.toLong() * height <= MAX_PIXELS
        return size.takeIf { ok }
    }

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(),
        0x50,
        0x4E,
        0x47,
        0x0D,
        0x0A,
        0x1A,
        0x0A,
    )

    // Signature, then the IHDR chunk: length (13), "IHDR", width, height (big endian).
    private fun pngSize(b: ByteArray): Pair<Int, Int>? {
        if (b.size < PNG_HEADER_SIZE) return null
        if (!b.copyOfRange(0, PNG_SIGNATURE.size).contentEquals(PNG_SIGNATURE)) return null
        val isIhdr = b.int(8) == IHDR_LENGTH && b.int(12) == IHDR_TAG
        return if (isIhdr) b.int(16) to b.int(20) else null
    }

    private const val PNG_HEADER_SIZE = 24
    private const val IHDR_LENGTH = 13
    private const val IHDR_TAG = 0x49484452 // "IHDR"

    // SOI, then marker segments until a start-of-frame (SOF0..SOF15 except DHT, JPG and DAC) which holds
    // precision (1), height (2) and width (2). Bounded: every step moves forward over a declared length.
    private fun jpegSize(b: ByteArray): Pair<Int, Int>? {
        if (b.size < 4 || b.u8(0) != 0xFF || b.u8(1) != 0xD8) return null
        var i = 2
        while (i + 4 <= b.size) {
            if (b.u8(i) != 0xFF) return null
            val marker = b.u8(i + 1)
            if (marker == 0xFF) { // fill byte
                i++
                continue
            }
            if (marker in STANDALONE_MARKERS) {
                i += 2
                continue
            }
            val length = (b.u8(i + 2) shl 8) or b.u8(i + 3)
            if (length < 2) return null
            if (marker in SOF_MARKERS) {
                if (i + 9 > b.size) return null
                return ((b.u8(i + 7) shl 8) or b.u8(i + 8)) to ((b.u8(i + 5) shl 8) or b.u8(i + 6))
            }
            if (marker == START_OF_SCAN) return null // image data without a frame header
            i += 2 + length
        }
        return null
    }

    private const val START_OF_SCAN = 0xDA
    private val STANDALONE_MARKERS = (0xD0..0xD9).toSet() + 0x01
    private val SOF_MARKERS = (0xC0..0xCF).toSet() - setOf(0xC4, 0xC8, 0xCC)

    private fun ByteArray.u8(index: Int): Int = this[index].toInt() and 0xFF

    private fun ByteArray.int(index: Int): Int =
        (u8(index) shl 24) or (u8(index + 1) shl 16) or (u8(index + 2) shl 8) or u8(index + 3)
}
