@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.io.File

/**
 * INTERNET is granted for the one-time logo import only. This is a source scan, not a runtime proof: it fails the
 * build when other code starts to use the idioms below, and the app-wide image loader refuses every connection
 * (`OfflineImages`, tested in :shared:ui:core) whatever a future call passes to Coil. What it can't see: a library
 * that opens a connection by itself. Dependencies are reviewed through the APK policy and the dependency scan.
 *
 * Covered: OkHttp, `HttpURLConnection`, `URL.openStream`, sockets, Ktor; Coil requests built from a string; any
 * http(s) literal in the files that show or store account images.
 */
class NetworkIsolationTest {
    private val root = generateSequence(
        File("").absoluteFile
    ) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val mainSources = listOf("app", "shared", "feature", "widget", "temp").flatMap { module ->
        File(root, module).walkTopDown().onEnter { it.name != "build" }
            .filter { it.isFile && it.extension == "kt" && "/src/main/" in it.path }.toList()
    }
    private val code = mainSources.associateWith { codeOnly(it.readText()) }

    /** Files that may talk to the network: the import itself, and the image loader that refuses to. */
    private fun allowed(file: File) = "/media/logoimport/" in file.path || file.name == "OfflineImages.kt"

    @Test
    fun `only the logo import package and the refusing image loader use a network api`() {
        code.filter { (file, text) -> !allowed(file) && NetworkApis.containsMatchIn(text) }
            .keys.map { it.relativeTo(root).path }.shouldBeEmpty()
    }

    @Test
    fun `no coil request is built from a string, so images load from files only`() {
        code.filter { (_, text) ->
            CoilFromString.containsMatchIn(
                text
            )
        }.keys.map { it.relativeTo(root).path }.shouldBeEmpty()
    }

    @Test
    fun `the files that show or store account images contain no address`() {
        val names = setOf("AccountLogo.kt", "AccountMediaStore.kt", "AccountBackground.kt", "AccountMedia.kt")
        val files = code.filterKeys { it.name in names }
        files.size shouldBe names.size
        files.filter { (_, text) -> Address.containsMatchIn(text) }.keys.map { it.name }.shouldBeEmpty()
    }

    @Test
    fun `an import session is created by the import sheet's controller only, and the sheet by user actions`() {
        fun users(
            pattern: Regex
        ) = code.filter { (_, text) -> pattern.containsMatchIn(text) }.keys.map { it.name }.sorted()
        users(Regex("""LogoImportSession(\.|::)create""")) shouldBe listOf("ImportController.kt", "ImportLogoFromUrlSheet.kt")
        users(Regex("""\bImportController\(""")) shouldBe listOf("ImportController.kt", "ImportLogoFromUrlSheet.kt")
        // The app turns the offline image loader on before anything is shown.
        users(Regex("""OfflineImages\.install\(""")) shouldBe listOf("FernAndroidApp.kt")
    }

    @Test
    fun `the scanner sees a remote image request and keeps urls inside strings`() {
        val remote = """AsyncImage(model = ImageRequest.Builder(c).data("https://example.com/logo.png").build()) // https://comment.example"""
        val stripped = codeOnly(remote)
        CoilFromString.containsMatchIn(stripped) shouldBe true
        Address.containsMatchIn(stripped) shouldBe true
        Address.containsMatchIn(codeOnly("val x = 1 // see https://example.com\n/* https://block.example */")) shouldBe false
        CoilFromString.containsMatchIn(codeOnly("""AsyncImage(model = ImageRequest.Builder(c).data(file).build())""")) shouldBe false
        CoilFromString.containsMatchIn(codeOnly("""AsyncImage(model = "http://x/y.png", contentDescription = null)""")) shouldBe true
        NetworkApis.containsMatchIn(codeOnly("""val c = java.net.URL("x").openConnection()""")) shouldBe true
        codeOnly("""val s = "a // b" // tail""") shouldBe """val s = "a // b" """
    }

    private companion object {
        val NetworkApis = Regex(
            """okhttp3|HttpURLConnection|openConnection\(|java\.net\.Socket|java\.net\.URL\b|\bURL\(|openStream\(|io\.ktor"""
        )
        val CoilFromString = Regex("""\.data\(\s*"|\bmodel\s*=\s*"|ImageRequest\.Builder\([^)]*\)\s*\.data\(\s*"""")
        val Address = Regex("""https?://""")

        /** [source] without comments; string literals are kept whole, so a `//` inside one is not a comment. */
        @Suppress("NestedBlockDepth", "CyclomaticComplexMethod")
        fun codeOnly(source: String): String {
            val out = StringBuilder()
            var i = 0
            while (i < source.length) {
                val c = source[i]
                when {
                    source.startsWith("//", i) -> i = source.indexOf('\n', i).let { if (it < 0) source.length else it }
                    source.startsWith(
                        "/*",
                        i
                    ) ->
                        i = source.indexOf("*/", i).let { if (it < 0) source.length else it + 2 }
                    source.startsWith("\"\"\"", i) -> {
                        val end = source.indexOf("\"\"\"", i + 3).let { if (it < 0) source.length else it + 3 }
                        out.append(source, i, end)
                        i = end
                    }
                    c == '"' -> {
                        var j = i + 1
                        while (j < source.length && source[j] != '"' && source[j] != '\n') j += if (source[j] == '\\') 2 else 1
                        val end = minOf(j + 1, source.length)
                        out.append(source, i, end)
                        i = end
                    }
                    else -> {
                        out.append(c)
                        i++
                    }
                }
            }
            return out.toString()
        }
    }
}
