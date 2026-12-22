@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import io.kotest.matchers.shouldBe
import org.junit.Test

class ImageSnifferTest {
    private fun info(bytes: ByteArray) = ImageSniffer.inspect(bytes)

    @Test
    fun `png, jpeg, webp and ico headers are read from the bytes`() {
        info(TestImages.png(180, 180, alpha = true)) shouldBe ImageInfo(ImageFormat.Png, 180, 180, true)
        info(TestImages.png(64, 32)) shouldBe ImageInfo(ImageFormat.Png, 64, 32, false)
        info(TestImages.pngWithTrns(48))?.hasAlpha shouldBe true
        info(TestImages.jpeg(300, 200)) shouldBe ImageInfo(ImageFormat.Jpeg, 300, 200, false)
        info(TestImages.webpLossless(96, 48)) shouldBe ImageInfo(ImageFormat.WebP, 96, 48, true)
        info(TestImages.ico(32)) shouldBe ImageInfo(ImageFormat.Ico, 32, 32, true)
        info(TestImages.ico(256))?.width shouldBe 256
    }

    @Test
    fun `an ico holding a png is read, and unwrapped for the png decoder`() {
        val png = TestImages.png(48, 48, alpha = true)
        val ico = TestImages.ico(48, embedded = png)
        info(ico) shouldBe ImageInfo(ImageFormat.Ico, 48, 48, true)
        ImageSniffer.normalize(ico).contentEquals(png) shouldBe true
        ImageSniffer.normalize(png).contentEquals(png) shouldBe true
    }

    @Test
    fun `the file name and content type do not matter, only the signature`() {
        info("<html><body>not an image</body></html>".toByteArray()) shouldBe null
        info(ByteArray(0)) shouldBe null
        info(byteArrayOf(1, 2, 3)) shouldBe null
        info(TestImages.svg()) shouldBe null
        ImageSniffer.looksLikeSvg(TestImages.svg()) shouldBe true
        ImageSniffer.looksLikeSvg(TestImages.png(32)) shouldBe false
    }

    @Test
    fun `truncated and malformed headers are rejected without throwing`() {
        val png = TestImages.png(64)
        (1 until 24 step 3).forEach { info(png.copyOf(it)) shouldBe null }
        info(TestImages.jpeg(64).copyOf(10)) shouldBe null
        info(TestImages.webpLossless(64).copyOf(22)) shouldBe null
        info(TestImages.ico(32).copyOf(12)) shouldBe null
        info(byteArrayOf(0, 0, 1, 0, 1, 0, 16, 16, 0, 0, 1, 0, 32, 0, 100, 0, 0, 0, 22, 0, 0, 0)) shouldBe null // entry past the end
    }

    @Test
    fun `decoded dimension and pixel limits are enforced from the header`() {
        info(TestImages.png(3000, 4000))?.width shouldBe 3000
        info(TestImages.png(3000, 4001)) shouldBe null // over 12 megapixels
        info(TestImages.png(4096, 4096)) shouldBe null
        info(TestImages.png(5000, 10)) shouldBe null
        info(TestImages.png(0, 10)) shouldBe null
        info(TestImages.jpeg(65535, 65535)) shouldBe null
    }

    @Test
    fun `an ico shorter than its directory header is malformed, never an exception`() {
        listOf(4, 5, 6, 10, 21).forEach { size ->
            val ico = TestImages.ico(32).copyOf(size)
            info(ico) shouldBe null
            ImageSniffer.normalize(ico).contentEquals(ico) shouldBe true // returned as it came, nothing thrown
        }
        info(TestImages.ico(32)) shouldBe ImageInfo(ImageFormat.Ico, 32, 32, true)
    }

    @Test
    fun `only a document whose root is svg is an svg`() {
        fun svg(text: String) = ImageSniffer.looksLikeSvg(text.toByteArray())
        svg("""<svg xmlns="http://www.w3.org/2000/svg"/>""") shouldBe true
        svg("""  <?xml version="1.0"?><!-- c --><!DOCTYPE svg PUBLIC "a" "b"><SVG/>""") shouldBe true
        svg("""<!DOCTYPE svg [ <!ENTITY x "y"> ]><svg>""") shouldBe true
        ImageSniffer.looksLikeSvg(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "<svg>".toByteArray()) shouldBe true
        svg("""<!DOCTYPE html><html><body><svg></svg></body></html>""") shouldBe false
        svg("""<html><head><script>var s = "<svg>"</script></head></html>""") shouldBe false
        svg("""<svgfoo>""") shouldBe false
        svg("") shouldBe false
        svg("<!-- never closed") shouldBe false
    }

    @Test
    fun `binary content is told apart from markup`() {
        ImageSniffer.looksBinary("GIF89a".toByteArray() + ByteArray(20)) shouldBe true
        ImageSniffer.looksBinary("<html>\n\t<body></body></html>".toByteArray()) shouldBe false
        ImageSniffer.looksBinary("{\"icons\": []}".toByteArray()) shouldBe false
    }

    @Test(timeout = 10_000)
    fun `unfinished or malformed prologs end the scan and are not svg`() {
        listOf(
            "<!doctype", "<!DOCTYPE", "<!doctype svg", "<!DOCTYPE svg [", "<!DOCTYPE svg [ <!ENTITY a \"b\">",
            "<?xml", "<?xml version=\"1.0\"", "<!--", "<!-- x", "<!doctype><!doctype><!doctype>", "<?<?<?<?",
        ).forEach { ImageSniffer.looksLikeSvg(it.toByteArray()) shouldBe false }
        // Many prolog pieces in a row stop at the cap instead of running on.
        ImageSniffer.looksLikeSvg(("<!-- a -->".repeat(500) + "<svg>").toByteArray()) shouldBe false
        ImageSniffer.looksLikeSvg(("<!doctype a>".repeat(10) + "<svg>").toByteArray()) shouldBe true
    }

    @Test(timeout = 20_000)
    fun `every truncation and random corruption of a svg or html head terminates`() {
        val sources = listOf(
            """<?xml version="1.0" encoding="UTF-8"?><!-- c --><!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "x.dtd" [ <!ENTITY e "v"> ]><svg xmlns="u"/>""",
            """<!DOCTYPE html><html><head><link rel="icon" href="/i.png"></head><body><svg/></body></html>""",
        )
        val random = java.util.Random(7)
        val noise = "<>![]?-\"' x".toByteArray()
        sources.forEach { source ->
            val bytes = source.toByteArray()
            for (cut in 0..bytes.size) ImageSniffer.looksLikeSvg(bytes.copyOf(cut))
            repeat(300) {
                val copy = bytes.copyOf()
                repeat(3) { copy[random.nextInt(copy.size)] = noise[random.nextInt(noise.size)] }
                ImageSniffer.looksLikeSvg(copy)
                ImageSniffer.looksBinary(copy)
            }
        }
        ImageSniffer.looksLikeSvg(ByteArray(5000) { '<'.code.toByte() }) shouldBe false
    }
}
