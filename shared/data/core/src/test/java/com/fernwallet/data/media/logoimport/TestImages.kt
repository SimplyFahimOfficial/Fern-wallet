@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import java.io.ByteArrayOutputStream

/** Headers only: enough for [ImageSniffer]; the real decoder is faked in JVM tests. [seed] makes bytes unique. */
object TestImages {
    private fun ByteArrayOutputStream.be32(v: Int): Unit = (24 downTo 0 step 8).forEach { write(v shr it and 0xFF) }
    private fun ByteArrayOutputStream.le16(v: Int): Unit = write(v and 0xFF).also { write(v shr 8 and 0xFF) }
    private fun ByteArrayOutputStream.le32(v: Int): Unit = (0..24 step 8).forEach { write(v shr it and 0xFF) }

    fun png(width: Int, height: Int = width, alpha: Boolean = false, seed: Int = 0): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        be32(13)
        write("IHDR".toByteArray())
        be32(width)
        be32(height)
        write(8)
        write(if (alpha) 6 else 2)
        write(0)
        write(0)
        write(0)
        be32(0)
        be32(4)
        write("IDAT".toByteArray())
        be32(seed)
        be32(0)
        be32(0)
        write("IEND".toByteArray())
        be32(0)
    }.toByteArray()

    fun pngWithTrns(width: Int, height: Int = width): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        be32(13)
        write("IHDR".toByteArray())
        be32(width)
        be32(height)
        write(8)
        write(3)
        write(0)
        write(0)
        write(0)
        be32(0)
        be32(1)
        write("tRNS".toByteArray())
        write(0)
        be32(0)
        be32(0)
        write("IDAT".toByteArray())
        be32(0)
    }.toByteArray()

    fun jpeg(width: Int, height: Int = width, seed: Int = 0): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 4, seed.toByte(), 0))
        write(byteArrayOf(0xFF.toByte(), 0xC0.toByte(), 0, 11, 8, (height shr 8).toByte(), height.toByte()))
        write(byteArrayOf((width shr 8).toByte(), width.toByte(), 1, 0x11, 0))
        write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
    }.toByteArray()

    fun webpLossless(width: Int, height: Int = width, alpha: Boolean = true): ByteArray = ByteArrayOutputStream().apply {
        write("RIFF".toByteArray())
        le32(30)
        write("WEBP".toByteArray())
        write("VP8L".toByteArray())
        le32(10)
        write(0x2F)
        le32((width - 1) or ((height - 1) shl 14) or ((if (alpha) 1 else 0) shl 28))
        repeat(5) { write(0) }
    }.toByteArray()

    /** An ICO with one 32-bit bitmap entry, or one PNG entry when [embedded] is given. */
    fun ico(side: Int, embedded: ByteArray? = null): ByteArray = ByteArrayOutputStream().apply {
        val payload = embedded ?: ByteArray(40) { 1 }
        write(byteArrayOf(0, 0, 1, 0, 1, 0))
        write(if (side >= 256) 0 else side)
        write(if (side >= 256) 0 else side)
        write(0)
        write(0)
        le16(1)
        le16(32)
        le32(payload.size)
        le32(22)
        write(payload)
    }.toByteArray()

    fun svg(): ByteArray = """<?xml version="1.0"?><svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"/>""".toByteArray()
}
