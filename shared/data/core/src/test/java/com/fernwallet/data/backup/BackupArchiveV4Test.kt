package com.fernwallet.data.backup

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** Format 4: UTF-8 JSON first, then validated images under `media/`. */
class BackupArchiveV4Test {
    private val json = BackupTestJson
    private val logo = pngOf()
    private val background = jpegOf(32, 16)

    private fun failureOf(bytes: ByteArray, max: Long = BackupArchive.MAX_JSON_BYTES): ImportFailure =
        shouldThrow<BackupImportException> { contentsOf(bytes, max) }.failure

    @Test
    fun `round trip keeps UTF-8 JSON and every image byte for byte`() {
        val media = mapOf("media/logo-1.png" to logo, "media/bg_2.jpg" to background)

        val contents = contentsOf(backup4Of(json, media))

        contents.utf8 shouldBe true
        String(contents.jsonBytes(), Charsets.UTF_8) shouldBe json
        contents.media shouldBe media
    }

    @Test
    fun `data json is the first entry, so it can be decoded before any image is read`() {
        val bytes = backup4Of(json, mapOf("media/a.png" to logo))

        val zip = ZipInputStream(ByteArrayInputStream(bytes))
        val names = generateSequence { zip.nextEntry?.name }.toList()

        names shouldBe listOf("data.json", "media/a.png")
    }

    @Test
    fun `an image that can't be read when writing is left out`() {
        val out = ByteArrayOutputStream()
        BackupArchive.write(
            out,
            listOf(
                BackupMediaSource("media/gone.png") { throw java.io.FileNotFoundException() },
                BackupMediaSource("media/there.png") { ByteArrayInputStream(logo) },
            ),
        ) { it.write(json.toByteArray()) }

        contentsOf(out.toByteArray()).media.keys shouldBe setOf("media/there.png")
    }

    @Test
    fun `readJson of a format 4 file returns its JSON`() {
        readBackup(backup4Of(json, mapOf("media/a.png" to logo))) shouldBe json
    }

    @Test
    fun `a UTF-16 file of an older version has no images and is not UTF-8`() {
        val contents = contentsOf(zipOf("data.json" to json.toByteArray(Charsets.UTF_16)))

        contents.utf8 shouldBe false
        contents.media shouldBe emptyMap()
    }

    // region entry names

    @Test
    fun `media entry names that are not a flat id with png or jpg are not a backup`() {
        listOf(
            "media/../evil.png",
            "media/..png",
            "media/a/b.png",
            "media//a.png",
            "media/a.gif",
            "media/a.PNG",
            "media/a.png.exe",
            "media/.png",
            "media/ a.png",
            "media/a\\b.png",
            "media/" + "x".repeat(65) + ".png",
            "media/\u0430.png", // Cyrillic a
        ).forEach { name ->
            withClue(
                name
            ) { failureOf(zipOf("data.json" to json.toByteArray(), name to logo)) shouldBe ImportFailure.NOT_A_BACKUP }
        }
    }

    @Test
    fun `the same media entry twice is not a backup`() {
        // java.util.zip refuses to write a duplicate, so rename the second entry in the finished bytes.
        val zip = zipOf("data.json" to json.toByteArray(), "media/a.png" to logo, "media/b.png" to logo)
        val duplicated = String(zip, Charsets.ISO_8859_1).replace("media/b.png", "media/a.png")
            .toByteArray(Charsets.ISO_8859_1)

        failureOf(duplicated) shouldBe ImportFailure.NOT_A_BACKUP
    }

    @Test
    fun `entries outside media are read in memory and ignored`() {
        val zip = zipOf(
            "data.json" to json.toByteArray(),
            "../../shared_prefs/x.xml" to "x".toByteArray(),
            "/abs/path.txt" to "x".toByteArray(),
            "media/" to ByteArray(0),
        )

        contentsOf(zip).media shouldBe emptyMap()
    }

    @Test
    fun `too many entries are refused`() {
        val entries = (0..700).map { "padding/$it.bin" to ByteArray(1) }.toTypedArray()

        failureOf(zipOf("data.json" to json.toByteArray(), *entries)) shouldBe ImportFailure.NOT_A_BACKUP
    }

    // endregion

    // region image checks

    @Test
    fun `an image claiming a huge size is refused from its header, before any decoding`() {
        failureOf(zipOf("data.json" to json.toByteArray(), "media/a.png" to pngClaiming(60_000, 60_000))) shouldBe
            ImportFailure.CORRUPTED
    }

    @Test
    fun `an image with too many pixels in total is refused even if each side is allowed`() {
        failureOf(zipOf("data.json" to json.toByteArray(), "media/a.png" to pngClaiming(4096, 4096 + 0))) shouldBe
            ImportFailure.CORRUPTED
    }

    @Test
    fun `an image of the largest allowed size passes`() {
        contentsOf(zipOf("data.json" to json.toByteArray(), "media/a.png" to pngClaiming(4000, 4000)))
            .media.keys shouldBe setOf("media/a.png")
    }

    @Test
    fun `an image whose type doesn't match its name is refused`() {
        failureOf(zipOf("data.json" to json.toByteArray(), "media/a.jpg" to logo)) shouldBe ImportFailure.CORRUPTED
        failureOf(zipOf("data.json" to json.toByteArray(), "media/a.png" to background)) shouldBe
            ImportFailure.CORRUPTED
    }

    @Test
    fun `bytes that are no image, or a cut-off header, are refused`() {
        failureOf(zipOf("data.json" to json.toByteArray(), "media/a.png" to "not an image".toByteArray())) shouldBe
            ImportFailure.CORRUPTED
        failureOf(zipOf("data.json" to json.toByteArray(), "media/a.png" to logo.copyOf(12))) shouldBe
            ImportFailure.CORRUPTED
        failureOf(zipOf("data.json" to json.toByteArray(), "media/a.jpg" to background.copyOf(6))) shouldBe
            ImportFailure.CORRUPTED
    }

    @Test
    fun `a zero sized image is refused`() {
        failureOf(zipOf("data.json" to json.toByteArray(), "media/a.png" to pngClaiming(0, 10))) shouldBe
            ImportFailure.CORRUPTED
    }

    @Test
    fun `a single image over the entry limit is refused without being decompressed in full`() {
        val big = logo + ByteArray(BackupArchive.MAX_MEDIA_ENTRY_BYTES.toInt()) // compresses to almost nothing

        failureOf(zipOf("data.json" to json.toByteArray(), "media/a.png" to big)) shouldBe ImportFailure.TOO_LARGE
    }

    @Test
    fun `images together over the total limit are refused`() {
        // Each is under the entry limit; 17 of ~4 MB are over 64 MB. They compress to almost nothing.
        val nearLimit = pngClaiming(8, 8) + ByteArray(BackupArchive.MAX_MEDIA_ENTRY_BYTES.toInt() - 100)
        val entries = (0 until 17).map { "media/img$it.png" to nearLimit }.toTypedArray()

        failureOf(zipOf("data.json" to json.toByteArray(), *entries)) shouldBe ImportFailure.TOO_LARGE
    }

    @Test
    fun `a backup that is not JSON is refused even with valid images`() {
        failureOf(zipOf("data.json" to "[1,2]".toByteArray(), "media/a.png" to logo)) shouldBe
            ImportFailure.NOT_A_BACKUP
    }

    // endregion

    @Test
    fun `a UTF-8 file starting with white space still reads as UTF-8 JSON`() {
        val contents = contentsOf(zipOf("data.json" to "\n  $json".toByteArray()))

        contents.utf8 shouldBe true
    }

    @Test
    fun `a hundred thousand transactions round trip through the stream writer`() {
        // REL-03: the writer streams and the reader keeps bytes, not a UTF-16 string next to them.
        val row = """{"id":"00000000-0000-0000-0000-000000000000","title":"Coffee ☕","amount":3.5}"""
        val big = "{\"transactions\":[" + List(100_000) { row }.joinToString(",") + "]}"

        val bytes = backup4Of(big)
        val contents = contentsOf(bytes)

        contents.jsonLength shouldBe big.toByteArray().size
        (bytes.size < big.length / 5) shouldBe true // compressed, as a backup is
    }

    private inline fun withClue(clue: String, block: () -> Unit) =
        io.kotest.assertions.withClue(clue) { block() }
}
