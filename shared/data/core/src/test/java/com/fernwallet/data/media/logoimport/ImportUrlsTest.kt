@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.net.InetAddress

class ImportUrlsTest {
    private fun errorOf(input: String) = shouldThrow<ImportException> { ImportUrls.parse(input) }.error

    @Test
    fun `a bare domain becomes an https address`() {
        ImportUrls.parse("  Example.COM ").toString() shouldBe "https://example.com/"
        ImportUrls.parse("https://www.bank.co.uk/about#top").toString() shouldBe "https://www.bank.co.uk/about"
    }

    @Test
    fun `unsafe schemes are refused and never upgraded`() {
        errorOf("http://example.com") shouldBe ImportError.UnsafeAddress
        errorOf("javascript:alert(1)") shouldBe ImportError.UnsafeAddress
        errorOf("file:///etc/passwd") shouldBe ImportError.UnsafeAddress
        errorOf("ftp://example.com/logo.png") shouldBe ImportError.UnsafeAddress
    }

    @Test
    fun `credentials, other ports and private names are refused`() {
        errorOf("https://user:pw@example.com") shouldBe ImportError.UnsafeAddress
        errorOf("https://example.com:8443/") shouldBe ImportError.UnsafeAddress
        errorOf("example.com:8080") shouldBe ImportError.UnsafeAddress
        listOf("localhost", "https://foo.localhost", "intranet", "printer.local", "nas.home.arpa", "svc.internal")
            .forEach { errorOf(it) shouldBe ImportError.UnsafeAddress }
    }

    @Test
    fun `ip literals in any notation are refused`() {
        listOf(
            "https://127.0.0.1",
            "https://10.0.0.5/logo.png",
            "https://[::1]/",
            "https://[fe80::1]/",
            "https://169.254.169.254/latest",
            "https://8.8.8.8",
            "https://2130706433",
            "https://0x7f.1",
        ).forEach { errorOf(it) shouldBe ImportError.UnsafeAddress }
    }

    @Test
    fun `empty, spaced and oversized input is invalid`() {
        errorOf("") shouldBe ImportError.InvalidAddress
        errorOf("my bank.com") shouldBe ImportError.InvalidAddress
        errorOf("a".repeat(3000) + ".com") shouldBe ImportError.InvalidAddress
    }

    private fun public(ip: String) = ImportUrls.isPublicAddress(InetAddress.getByName(ip).address)

    @Test
    fun `non public IPv4 destinations are rejected`() {
        listOf(
            "0.0.0.0", "10.1.2.3", "100.64.0.1", "127.0.0.1", "169.254.1.1", "172.16.0.1", "172.31.255.255",
            "192.0.0.1", "192.0.2.1", "192.168.1.1", "198.18.0.1", "198.51.100.1", "203.0.113.1", "224.0.0.1",
            "240.0.0.1", "255.255.255.255",
        ).forEach { public(it) shouldBe false }
    }

    @Test
    fun `non public IPv6 destinations are rejected, including ones that embed IPv4`() {
        listOf(
            "::", "::1", "fe80::1", "fc00::1", "fd12:3456::1", "ff02::1", "2001:db8::1", "2001::1",
            "64:ff9b::7f00:1", "2002:7f00:1::1", "2002:0a00:0001::1", "::ffff:127.0.0.1", "::ffff:10.0.0.1",
        ).forEach { public(it) shouldBe false }
    }

    @Test
    fun `ordinary public addresses pass`() {
        listOf(
            "8.8.8.8",
            "1.1.1.1",
            "172.32.0.1",
            "100.63.0.1",
            "2606:4700:4700::1111",
            "2a00:1450:4001::200e",
            "::ffff:8.8.8.8"
        )
            .forEach { public(it) shouldBe true }
    }

    @Test
    fun `a name that resolves to a private address is refused at connection time`() {
        val dns = PublicDns(object : okhttp3.Dns {
            override fun lookup(hostname: String) = listOf(
                InetAddress.getByName("93.184.216.34"),
                InetAddress.getByName("127.0.0.1")
            )
        })
        shouldThrow<ImportException> { dns.lookup("rebind.example.com") }.error shouldBe ImportError.UnsafeAddress
    }

    @Test
    fun `consent is for one exact host, and only a leading www is the same host`() {
        ImportUrls.consentHost("www.example.com") shouldBe "example.com"
        ImportUrls.consentHost("EXAMPLE.com.") shouldBe "example.com"
        // Siblings, subdomains and tenants of a shared suffix are different hosts: each needs its own consent.
        listOf("cdn.example.com", "static.cdn.example.com", "bob.github.io", "x.blogspot.com", "firm.co.in").forEach {
            ImportUrls.consentHost(it) shouldBe it
        }
        (ImportUrls.consentHost("alice.github.io") == ImportUrls.consentHost("bob.github.io")) shouldBe false
        (ImportUrls.consentHost("www.example.com") == ImportUrls.consentHost("www.example.org")) shouldBe false
    }
}
