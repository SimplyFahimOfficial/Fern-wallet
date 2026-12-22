@file:Suppress("MagicNumber", "ReturnCount") // format and markup parsers: offsets and early exits are the code

package com.fernwallet.data.media.logoimport

import kotlin.math.max
import kotlin.math.min

enum class ImageFormat { Png, Jpeg, WebP, Ico }

/** What the file header says; nothing here has been decoded yet. */
data class ImageInfo(val format: ImageFormat, val width: Int, val height: Int, val hasAlpha: Boolean)

/**
 * Reads image headers from the actual bytes (never the file name or Content-Type) to accept only
 * PNG, JPEG, WebP and ICO of a sane size, before any decoder sees them. SVG is never accepted.
 */
object ImageSniffer {
    const val MaxSide = 4096
    const val MaxPixels = 12_000_000
    const val MinSide = 16

    /** The header of [bytes] when it is a supported, plausible image within the size limits; otherwise null. */
    fun inspect(bytes: ByteArray): ImageInfo? {
        val info = runCatching {
            when {
                isPng(bytes) -> png(bytes)
                isJpeg(bytes) -> jpeg(bytes)
                isWebP(bytes) -> webp(bytes)
                isIco(bytes) -> ico(bytes)
                else -> null
            }
        }.getOrNull() // a truncated header throws IndexOutOfBounds: that is "malformed"
        return info?.takeIf {
            it.width in 1..MaxSide && it.height in 1..MaxSide && it.width.toLong() * it.height <= MaxPixels
        }
    }

    /**
     * True when the document itself is an SVG: after an optional byte order mark, whitespace, an XML prolog,
     * comments and a doctype, its root element is `<svg`. An HTML page that merely contains inline SVG is not one.
     */
    fun looksLikeSvg(bytes: ByteArray): Boolean {
        val text = String(
            bytes,
            0,
            min(bytes.size, SvgScanBytes),
            Charsets.ISO_8859_1
        ).removePrefix("\u00EF\u00BB\u00BF")
        var i = 0
        // Every step moves i forward past a prolog, comment or doctype, or ends the scan; the cap bounds the rest.
        repeat(MaxSvgPrologSteps) {
            while (i < text.length && text[i].isWhitespace()) i++
            val next = when {
                text.startsWith("<?", i) -> text.skipPast("?>", i)
                text.startsWith("<!--", i) -> text.skipPast("-->", i)
                text.startsWith("<!doctype", i, ignoreCase = true) -> text.skipDoctype(i)
                else -> return text.startsWith("<svg", i, ignoreCase = true) &&
                    text.getOrNull(i + SvgTagLength)?.let { it.isWhitespace() || it == '>' || it == '/' } == true
            }
            if (next <= i) return false // unterminated (-1) or no progress: not a document we can call an SVG
            i = next
        }
        return false
    }

    /** True for content that is plainly not text (control bytes in its first kilobyte), such as a GIF or an AVIF. */
    fun looksBinary(bytes: ByteArray): Boolean = bytes.take(BinaryScanBytes).any {
        val b = it.toInt() and 0xFF
        b < 9 || b in 14..31
    }

    /** The index after [end] found at or after [from], or -1 when it never closes. */
    private fun String.skipPast(end: String, from: Int): Int =
        indexOf(end, from).let { if (it < 0) -1 else it + end.length }

    /** The index after a doctype that starts at [from], or -1 when it never closes. */
    private fun String.skipDoctype(from: Int): Int {
        val close = indexOf('>', from)
        val subset = indexOf('[', from)
        // An internal subset (`<!DOCTYPE svg [ ... ]>`) holds '>' characters of its own.
        val hasSubset = subset >= 0 && (close < 0 || subset < close)
        return if (hasSubset) skipPast("]>", subset) else if (close < 0) -1 else close + 1
    }

    /** [bytes] with an ICO's best image unwrapped when it is a PNG, so only the PNG decoder reads it. */
    fun normalize(bytes: ByteArray): ByteArray {
        if (!isIco(bytes)) return bytes
        val entry = bestIcoEntry(bytes) ?: return bytes
        val slice = bytes.copyOfRange(entry.offset, entry.offset + entry.size)
        return if (isPng(slice)) slice else bytes
    }

    fun isImage(bytes: ByteArray): Boolean = isPng(bytes) || isJpeg(bytes) || isWebP(bytes) || isIco(bytes)

    private fun isPng(b: ByteArray): Boolean = b.startsWith(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private fun isJpeg(b: ByteArray): Boolean = b.startsWith(0xFF, 0xD8, 0xFF)
    private fun isIco(b: ByteArray): Boolean = b.startsWith(0x00, 0x00, 0x01, 0x00)
    private fun isWebP(b: ByteArray): Boolean =
        b.size >= WebPHeader && b.startsWith(0x52, 0x49, 0x46, 0x46) && b.sliceAscii(8, 12) == "WEBP"

    private fun png(b: ByteArray): ImageInfo? {
        if (b.sliceAscii(12, 16) != "IHDR") return null
        val colorType = b[25].toInt()
        var alpha = colorType == 4 || colorType == 6
        var pos = 33 // first chunk after IHDR
        while (!alpha && pos + 8 <= b.size) {
            val length = b.int(pos)
            when (b.sliceAscii(pos + 4, pos + 8)) {
                "tRNS" -> alpha = true
                "IDAT", "IEND" -> break
            }
            if (length < 0 || length > b.size) return null
            pos += 12 + length
        }
        return ImageInfo(ImageFormat.Png, b.int(16), b.int(20), alpha)
    }

    private fun jpeg(b: ByteArray): ImageInfo? {
        var i = 2
        while (i + 4 <= b.size) {
            if (b[i].u() != 0xFF) return null
            val marker = b[i + 1].u()
            when {
                marker == 0xFF -> i++ // fill byte
                marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7 -> i += 2
                marker == 0xD9 || marker == 0xDA -> return null // end of image / scan before a frame header
                marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC ->
                    return ImageInfo(ImageFormat.Jpeg, b.u16(i + 7), b.u16(i + 5), hasAlpha = false)
                else -> i += 2 + b.u16(i + 2)
            }
        }
        return null
    }

    private fun webp(b: ByteArray): ImageInfo? = when (b.sliceAscii(12, 16)) {
        "VP8 " -> if (b[23].u() == 0x9D && b[24].u() == 0x01 && b[25].u() == 0x2A) {
            ImageInfo(ImageFormat.WebP, b.le16(26) and 0x3FFF, b.le16(28) and 0x3FFF, hasAlpha = false)
        } else {
            null
        }
        "VP8L" -> if (b[20].u() == 0x2F) {
            val bits = b.le32(21)
            ImageInfo(ImageFormat.WebP, (bits and 0x3FFF) + 1, ((bits shr 14) and 0x3FFF) + 1, (bits shr 28) and 1 == 1)
        } else {
            null
        }
        "VP8X" -> ImageInfo(ImageFormat.WebP, b.le24(24) + 1, b.le24(27) + 1, b[20].u() and 0x10 != 0)
        else -> null
    }

    private class IcoEntry(val width: Int, val height: Int, val bpp: Int, val size: Int, val offset: Int)

    private fun bestIcoEntry(b: ByteArray): IcoEntry? {
        if (b.size < IcoHeader) return null // the entry count is read from bytes 4 and 5
        val count = b.le16(4)
        if (count !in 1..MaxIcoEntries || b.size < 6 + count * 16) return null
        return (0 until count).map { n ->
            val at = 6 + n * 16
            IcoEntry(
                width = b[at].u().let { if (it == 0) 256 else it },
                height = b[at + 1].u().let { if (it == 0) 256 else it },
                bpp = b.le16(at + 6),
                size = b.le32(at + 8),
                offset = b.le32(at + 12),
            )
        }.filter { it.size > 0 && it.offset >= 0 && it.offset.toLong() + it.size <= b.size }
            .maxWithOrNull(compareBy<IcoEntry>({ min(it.width, it.height) }, { it.bpp }))
    }

    private fun ico(b: ByteArray): ImageInfo? {
        val e = bestIcoEntry(b) ?: return null
        val embedded = b.copyOfRange(e.offset, e.offset + e.size)
        // An embedded PNG states its own size and alpha; a bitmap entry has alpha at 32 bits per pixel.
        if (isPng(embedded)) return png(embedded)?.copy(format = ImageFormat.Ico)
        return ImageInfo(ImageFormat.Ico, e.width, e.height, hasAlpha = e.bpp == 32)
    }

    /** Longest side over shortest side, 1.0 for a square. */
    fun aspect(info: ImageInfo): Float = max(info.width, info.height).toFloat() / min(info.width, info.height)

    private const val WebPHeader = 30
    private const val MaxIcoEntries = 64
    private const val IcoHeader = 6
    private const val SvgScanBytes = 4096
    private const val SvgTagLength = 4
    private const val MaxSvgPrologSteps = 32
    private const val BinaryScanBytes = 1024

    private fun Byte.u(): Int = toInt() and 0xFF
    private fun ByteArray.startsWith(vararg prefix: Int): Boolean =
        size >= prefix.size && prefix.indices.all { this[it].u() == prefix[it] }
    private fun ByteArray.sliceAscii(from: Int, to: Int): String = String(this, from, to - from, Charsets.ISO_8859_1)
    private fun ByteArray.u16(at: Int): Int = (this[at].u() shl 8) or this[at + 1].u()
    private fun ByteArray.le16(at: Int): Int = this[at].u() or (this[at + 1].u() shl 8)
    private fun ByteArray.le24(at: Int): Int = le16(at) or (this[at + 2].u() shl 16)
    private fun ByteArray.le32(at: Int): Int = le24(at) or (this[at + 3].u() shl 24)
    private fun ByteArray.int(at: Int): Int = (u16(at) shl 16) or u16(at + 2)
}
