@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.io.File

/**
 * INTERNET is now granted, so nothing else may start using it. Reopening an account, listing accounts
 * or restarting the app only reads saved files; the one code path that can open a connection is a
 * [LogoImportSession], and it is created only by the URL import sheet after the user taps Fetch.
 */
class NetworkIsolationTest {
    private val root = generateSequence(File("").absoluteFile) {
        it.parentFile
    }.first { File(it, "settings.gradle.kts").exists() }
    private val mainSources = listOf("app", "shared", "feature", "widget", "temp").flatMap { module ->
        File(root, module).walkTopDown().onEnter { it.name != "build" }
            .filter { it.isFile && it.extension == "kt" && "/src/main/" in it.path }.toList()
    }
    private val networkApis =
        Regex(
            """okhttp3|HttpURLConnection|openConnection\(|java\.net\.Socket|java\.net\.URL\b|URL\(|openStream\(|io\.ktor"""
        )

    @Test
    fun `only the logo import package uses a network api`() {
        mainSources.filter { "/media/logoimport/" !in it.path && networkApis.containsMatchIn(it.readText()) }
            .map { it.relativeTo(root).path }.shouldBeEmpty()
    }

    @Test
    fun `a session is created only by the url import sheet`() {
        val creators = mainSources.filter {
            Regex("""LogoImportSession(\.|::)create""").containsMatchIn(it.readText())
        }.map { it.name }
        creators shouldBe listOf("ImportLogoFromUrlSheet.kt")
    }

    @Test
    fun `no account or logo code loads images from an address`() {
        val logoCode = mainSources.filter {
            it.name == "AccountLogo.kt" || it.name == "AccountMediaStore.kt" || it.name == "AccountBackground.kt"
        }
        logoCode.size shouldBe 3
        logoCode.filter { Regex("""https?://""").containsMatchIn(it.readText().replace(Regex("""//.*|\*.*"""), "")) }
            .map { it.name }.shouldBeEmpty()
    }
}
