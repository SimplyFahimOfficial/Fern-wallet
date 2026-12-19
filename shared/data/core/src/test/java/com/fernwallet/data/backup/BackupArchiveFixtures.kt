package com.fernwallet.data.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal const val BackupTestJson = """{"accounts":[],"note":"ünïcødé ₹"}"""

internal fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        for ((name, bytes) in entries) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

internal fun readBackup(bytes: ByteArray, max: Long = BackupArchive.MAX_LEGACY_JSON_BYTES): String =
    BackupArchive.readJson(ByteArrayInputStream(bytes), max)

/** A real PNG of [width] x [height] pixels (small images only: the pixels are really encoded). */
internal fun pngOf(width: Int = 8, height: Int = 8): ByteArray = imageOf("png", width, height)

internal fun jpegOf(width: Int = 8, height: Int = 8): ByteArray = imageOf("jpg", width, height)

private fun imageOf(format: String, width: Int, height: Int): ByteArray {
    val image = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB)
    val out = ByteArrayOutputStream()
    javax.imageio.ImageIO.write(image, format, out)
    return out.toByteArray()
}

/** Only the header of a PNG that claims [width] x [height] pixels: how a decompression bomb of pixels looks. */
internal fun pngClaiming(width: Int, height: Int): ByteArray {
    val out = ByteArrayOutputStream()
    java.io.DataOutputStream(out).run {
        write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        writeInt(13)
        write("IHDR".toByteArray())
        writeInt(width)
        writeInt(height)
        write(byteArrayOf(8, 2, 0, 0, 0)) // depth, colour type, compression, filter, interlace
        writeInt(0) // CRC: not checked here, and the decoder would refuse the file anyway
    }
    return out.toByteArray()
}

/** A format 4 backup in memory: [json] as UTF-8, then [media] (entry name to bytes). */
internal fun backup4Of(json: String = BackupTestJson, media: Map<String, ByteArray> = emptyMap()): ByteArray {
    val out = ByteArrayOutputStream()
    BackupArchive.write(
        out,
        media.map { (name, bytes) -> BackupMediaSource(name) { java.io.ByteArrayInputStream(bytes) } },
    ) { it.write(json.toByteArray(Charsets.UTF_8)) }
    return out.toByteArray()
}

internal fun contentsOf(bytes: ByteArray, max: Long = BackupArchive.MAX_LEGACY_JSON_BYTES): BackupContents =
    BackupArchive.readContents(ByteArrayInputStream(bytes), max)
