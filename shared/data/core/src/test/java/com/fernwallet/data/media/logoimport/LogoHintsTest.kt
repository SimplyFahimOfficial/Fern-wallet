@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import io.kotest.matchers.shouldBe
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test

class LogoHintsTest {
    private val page = "https://www.example.com/products/index.html".toHttpUrl()

    private fun hints(html: String) = LogoHints.fromHtml(html, page).hints.map { it.source to it.url.toString() }

    @Test
    fun `finds every kind of source and resolves relative addresses`() {
        val found = hints(
            """
            <html><head>
            <link rel="apple-touch-icon" sizes="180x180" href="/apple.png">
            <link rel="icon" sizes="192x192" href="icons/big.png">
            <link rel="shortcut icon" href="../small.ico">
            <link rel="manifest" href="/site.webmanifest">
            <meta property="og:image" content="//cdn.example.com/og.jpg">
            <script type="application/ld+json">{"@type":"Organization","logo":"https://www.example.com/org.png"}</script>
            </head><body><header><img class="site-logo" src="logo.svg.png"></header><img src="photo.jpg"></body></html>
            """
        )
        found shouldBe listOf(
            LogoSource.AppleTouch to "https://www.example.com/apple.png",
            LogoSource.HighResFavicon to "https://www.example.com/products/icons/big.png",
            LogoSource.Favicon to "https://www.example.com/small.ico",
            LogoSource.OpenGraph to "https://cdn.example.com/og.jpg",
            LogoSource.StructuredData to "https://www.example.com/org.png",
            LogoSource.HtmlLogo to "https://www.example.com/products/logo.svg.png",
            LogoSource.FaviconIco to "https://www.example.com/favicon.ico",
        )
        LogoHints.fromHtml("""<link rel="manifest" href="/m.json">""", page).manifest.toString() shouldBe "https://www.example.com/m.json"
    }

    @Test
    fun `base href, entities, odd quoting and comments are handled`() {
        hints(
            """<!-- <link rel="icon" href="/commented.png"> -->
            <base href="https://www.example.com/static/">
            <LINK REL=icon HREF=a.png?x=1&amp;y=2 sizes='64x64'>"""
        ).first() shouldBe (LogoSource.HighResFavicon to "https://www.example.com/static/a.png?x=1&y=2")
    }

    @Test
    fun `http, data, javascript and svg addresses are dropped`() {
        hints(
            """<link rel="icon" href="http://www.example.com/a.png"><link rel="icon" href="data:image/png;base64,AAAA">
            <link rel="apple-touch-icon" href="javascript:alert(1)"><link rel="icon" href="/vector.svg">
            <link rel="icon" href="/vector.SVG?v=2">"""
        ) shouldBe listOf(LogoSource.FaviconIco to "https://www.example.com/favicon.ico")
    }

    @Test
    fun `structured data logos come from nested organizations and image objects`() {
        hints(
            """<script type="application/ld+json">{"@graph":[{"@type":"WebSite","logo":"/no.png"},
            {"@type":["Organization"],"logo":{"@type":"ImageObject","url":"/yes.png"}}]}</script>
            <script type="application/ld+json">{ broken json</script>"""
        ).filter { it.first == LogoSource.StructuredData } shouldBe
            listOf(LogoSource.StructuredData to "https://www.example.com/yes.png")
    }

    @Test
    fun `scripts and styles are not scanned for tags`() {
        hints("""<script>var x = '<link rel="icon" href="/in-script.png">';</script><style><link rel=icon href=/s.png></style>""") shouldBe
            listOf(LogoSource.FaviconIco to "https://www.example.com/favicon.ico")
    }

    @Test
    fun `a manifest lists its icons and skips monochrome and svg ones`() {
        val manifest = "https://www.example.com/app/site.webmanifest".toHttpUrl()
        LogoHints.fromManifest(
            """{"icons":[{"src":"icon-192.png","sizes":"192x192"},{"src":"/m.png","sizes":"512x512","purpose":"any maskable"},
            {"src":"mono.png","sizes":"96x96","purpose":"monochrome"},{"src":"v.svg"},{"src":"http://www.example.com/x.png"}]}""",
            manifest,
        ).map { Triple(it.source, it.url.toString(), it.size) } shouldBe listOf(
            Triple(LogoSource.Manifest, "https://www.example.com/app/icon-192.png", 192),
            Triple(LogoSource.Manifest, "https://www.example.com/m.png", 512),
        )
        LogoHints.fromManifest("not json", manifest) shouldBe emptyList()
    }

    @Test
    fun `huge or hostile html stays bounded`() {
        val html = "<link rel=icon href=/a.png>".repeat(100_000) + "<unclosed attr=\"" + "x".repeat(1_000_000)
        hints(html).size shouldBe 5001 // the tag cap, plus the conventional favicon.ico
    }
}
