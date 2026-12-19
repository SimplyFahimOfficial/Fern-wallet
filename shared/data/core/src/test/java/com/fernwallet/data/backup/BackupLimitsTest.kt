package com.fernwallet.data.backup

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The writer and the reader agree: what this app writes, this app reads, and what it can't read it doesn't write. Also
 * the 256 MiB budget of older formats, which stays what it was.
 */
class BackupLimitsTest {
    private val mib = 1024 * 1024

    private fun failureOf(bytes: ByteArray, max: Long = BackupArchive.MAX_LEGACY_JSON_BYTES): ImportFailure =
        shouldThrow<BackupImportException> { contentsOf(bytes, max) }.failure

    /** `{`, then [bytes] - 2 spaces, then `}`, in the encoding of [charset], streamed into a ZIP entry of [name]. */
    private fun zipWithJson(name: String, bytes: Int, utf16: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            if (utf16) zip.write(byteArrayOf(0xFE.toByte(), 0xFF.toByte()))
            val unit = if (utf16) 2 else 1
            fun char(c: Char) = if (utf16) byteArrayOf(0, c.code.toByte()) else byteArrayOf(c.code.toByte())
            zip.write(char('{'))
            val spaces = ByteArray(mib) { if (utf16 && it % 2 == 0) 0 else ' '.code.toByte() }
            var left = bytes - (if (utf16) 2 else 0) - 2 * unit
            while (left > 0) {
                val n = minOf(left, spaces.size)
                zip.write(spaces, 0, n)
                left -= n
            }
            zip.write(char('}'))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    /** A ZIP with [jsonBytes] of UTF-8 JSON and [otherBytes] of something else, in the order of [otherFirst]. */
    private fun zipWithOther(jsonBytes: Int, otherBytes: Int, otherFirst: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun other() {
                zip.putNextEntry(ZipEntry("notes.bin"))
                val zeros = ByteArray(mib)
                var left = otherBytes
                while (left > 0) zip.write(zeros, 0, minOf(left, mib).also { left -= it })
                zip.closeEntry()
            }
            if (otherFirst) other()
            zip.putNextEntry(ZipEntry("data.json"))
            zip.write('{'.code)
            val spaces = ByteArray(mib) { ' '.code.toByte() }
            var left = jsonBytes - 2
            while (left > 0) zip.write(spaces, 0, minOf(left, mib).also { left -= it })
            zip.write('}'.code)
            zip.closeEntry()
            if (!otherFirst) other()
        }
        return out.toByteArray()
    }

    // region older formats keep their budget

    @Test
    fun `an older UTF-16 backup larger than the new limit is still read`() {
        // 140 MiB of UTF-16: over the format 4 limit of 128 MiB, under the 256 MiB every older version read.
        val contents = contentsOf(zipWithJson("data.json", 140 * mib, utf16 = true))

        contents.utf8 shouldBe false
        contents.jsonLength shouldBe 140 * mib
    }

    @Test
    fun `a UTF-8 backup over the format 4 limit is refused, and an older one over 256 MiB too`() {
        failureOf(zipWithJson("data.json", 129 * mib, utf16 = false)) shouldBe ImportFailure.TOO_LARGE
        failureOf(zipWithJson("data.json", 257 * mib, utf16 = true)) shouldBe ImportFailure.TOO_LARGE
    }

    @Test
    fun `a bare older file keeps the old budget as well`() {
        val bare = ByteArray(130 * mib) { if (it % 2 == 0) 0 else ' '.code.toByte() }.also {
            it[0] = 0xFE.toByte()
            it[1] = 0xFF.toByte()
            it[2] = 0
            it[3] = '{'.code.toByte()
            it[it.size - 2] = 0
            it[it.size - 1] = '}'.code.toByte()
        }

        contentsOf(bare).jsonLength shouldBe bare.size
    }

    // endregion

    // region image count and total

    @Test
    fun `more than 512 images is not a backup even when the entry budget has room`() {
        val png = pngOf()
        val entries = (0..512).map { "media/i$it.png" to png }.toTypedArray() // 513 images

        failureOf(zipOf("data.json" to BackupTestJson.toByteArray(), *entries)) shouldBe ImportFailure.NOT_A_BACKUP
    }

    @Test
    fun `exactly 512 images are read`() {
        val png = pngOf()
        val entries = (0 until 512).map { "media/i$it.png" to png }.toTypedArray()

        contentsOf(zipOf("data.json" to BackupTestJson.toByteArray(), *entries)).media.size shouldBe 512
    }

    // endregion

    // region the writer keeps to what the reader reads

    private fun bigImage(sizeBytes: Int): BackupMediaSource = bigImage("media/big.png", sizeBytes)

    private fun bigImage(name: String, sizeBytes: Int) =
        BackupMediaSource(name) { ByteArrayInputStream(pngClaiming(8, 8) + ByteArray(sizeBytes - 33)) }

    @Test
    fun `images past the total limit are left out and counted, and the file reads back with exactly the others`() {
        // 17 images of 4 MB are 68 MB: over the 64 MiB the reader accepts.
        val sources = (0 until 17).map { bigImage("media/i$it.png", 4_000_000) }
        val out = ByteArrayOutputStream()

        val result = BackupArchive.write(out, sources) { it.write(BackupTestJson.toByteArray()) }

        result.mediaWritten shouldBe 16
        result.mediaOmitted shouldBe 1
        contentsOf(out.toByteArray()).media.size shouldBe 16
    }

    @Test
    fun `images past 512 are left out and counted`() {
        val png = pngOf()
        val sources = (0 until 520).map { BackupMediaSource("media/i$it.png") { ByteArrayInputStream(png) } }
        val out = ByteArrayOutputStream()

        val result = BackupArchive.write(out, sources) { it.write(BackupTestJson.toByteArray()) }

        result.mediaWritten shouldBe 512
        result.mediaOmitted shouldBe 8
        contentsOf(out.toByteArray()).media.size shouldBe 512
    }

    @Test
    fun `an image over its own limit, and one that vanished, are left out and counted`() {
        val sources = listOf(
            bigImage("media/huge.png", (BackupArchive.MAX_MEDIA_ENTRY_BYTES + 1).toInt()),
            BackupMediaSource("media/gone.png") { throw java.io.FileNotFoundException() },
            BackupMediaSource("media/fine.png") { ByteArrayInputStream(pngOf()) },
        )

        val result = BackupArchive.write(ByteArrayOutputStream(), sources) { it.write(BackupTestJson.toByteArray()) }

        result.mediaWritten shouldBe 1
        result.mediaOmitted shouldBe 2
    }

    @Test
    fun `a JSON larger than the reader accepts is not written`() {
        val chunk = ByteArray(mib) { ' '.code.toByte() }
        val out = ByteArrayOutputStream()

        shouldThrow<BackupTooLargeException> {
            BackupArchive.write(out, emptyList()) { sink: OutputStream ->
                repeat(129) { sink.write(chunk) }
            }
        }
    }

    @Test
    fun `a JSON exactly at the limit is written and read`() {
        val chunk = ByteArray(mib) { ' '.code.toByte() }
        val out = ByteArrayOutputStream()

        BackupArchive.write(out, emptyList()) { sink ->
            sink.write("{".toByteArray())
            repeat(127) { sink.write(chunk) }
            sink.write(chunk, 0, mib - 2)
            sink.write("}".toByteArray())
        }

        contentsOf(out.toByteArray()).jsonLength.toLong() shouldBe BackupArchive.MAX_JSON_BYTES
    }

    @Test
    fun `everything but images together is held to the format 4 limit, whatever the order`() {
        // 100 MiB of JSON and 100 MiB of something else: each fits 128 MiB, and the sum fits the old 256 MiB.
        failureOf(zipWithOther(100 * mib, 100 * mib, otherFirst = false)) shouldBe ImportFailure.TOO_LARGE
        failureOf(zipWithOther(100 * mib, 100 * mib, otherFirst = true)) shouldBe ImportFailure.TOO_LARGE
        contentsOf(zipWithOther(1 * mib, 100 * mib, otherFirst = true)).jsonLength shouldBe 1 * mib
    }

    @Test
    fun `the previous format counts its byte order mark`() {
        // 2 bytes per character and 2 for the mark: this is 2 bytes over what the reader accepts.
        val exactly = " ".repeat((BackupArchive.MAX_LEGACY_JSON_BYTES / 2).toInt())

        shouldThrow<BackupTooLargeException> { BackupArchive.writeZip(ByteArrayOutputStream(), exactly) }
    }

    @Test
    fun `the previous format refuses a JSON the older reader would refuse`() {
        val tooLong = " ".repeat((BackupArchive.MAX_LEGACY_JSON_BYTES / 2).toInt() + 1)

        shouldThrow<BackupTooLargeException> { BackupArchive.writeZip(ByteArrayOutputStream(), tooLong) }
    }

    // endregion

    // region the encrypted container

    @Test
    fun `the largest file the writers can make fits in what the container reader accepts`() {
        val largestZip = BackupArchive.MAX_JSON_BYTES + BackupArchive.MAX_MEDIA_TOTAL_BYTES
        val bookkeeping = 1024L * 1024 // entries and deflate overhead are far below this

        (BackupCrypto.MAX_FILE_BYTES >= largestZip + bookkeeping) shouldBe true
        (
            BackupCrypto.MAX_FILE_BYTES >=
                BackupArchive.MAX_LEGACY_JSON_BYTES + BackupArchive.MAX_MEDIA_TOTAL_BYTES
        ) shouldBe true
    }

    @Test
    fun `a container larger than the reader accepts is refused before a key is derived`() {
        val started = System.nanoTime()

        shouldThrow<BackupTooLargeException> {
            BackupCrypto.encryptTo(ByteArrayOutputStream(), ByteArray(1), Int.MAX_VALUE, "correct horse".toCharArray())
        }

        ((System.nanoTime() - started) < 100_000_000L) shouldBe true
    }

    @Test
    fun `the password limits are the same everywhere`() {
        BackupCrypto.isAcceptableLength(BackupCrypto.MIN_PASSWORD_LENGTH - 1) shouldBe false
        BackupCrypto.isAcceptableLength(BackupCrypto.MIN_PASSWORD_LENGTH) shouldBe true
        BackupCrypto.isAcceptableLength(BackupCrypto.MAX_PASSWORD_LENGTH) shouldBe true
        BackupCrypto.isAcceptableLength(BackupCrypto.MAX_PASSWORD_LENGTH + 1) shouldBe false
        // What the dialogs accept, the crypto accepts; what they refuse, it refuses too.
        val longest = CharArray(BackupCrypto.MAX_PASSWORD_LENGTH) { 'x' }
        val file = BackupCrypto.encrypt("{}".toByteArray(), longest, iterations = BackupCrypto.MIN_ITERATIONS)
        String(BackupCrypto.decrypt(file, longest)) shouldBe "{}"
        shouldThrow<IllegalArgumentException> { BackupCrypto.encrypt("{}".toByteArray(), CharArray(1025) { 'x' }) }
    }

    @Test
    fun `decrypting from a larger buffer reads only its length`() {
        val password = "correct horse battery staple".toCharArray()
        val file = BackupCrypto.encrypt("{\"a\":1}".toByteArray(), password, iterations = BackupCrypto.MIN_ITERATIONS)
        val buffer = file.copyOf(file.size + 100) // what a growing buffer looks like

        String(BackupCrypto.decrypt(buffer, file.size, password)) shouldBe "{\"a\":1}"
    }

    // endregion
}
