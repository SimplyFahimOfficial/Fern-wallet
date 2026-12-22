// Parsers of markup and addresses: early exits and small constants are the code.
@file:Suppress(
    "MagicNumber",
    "ReturnCount",
    "ThrowsCount",
)

package com.fernwallet.data.media.logoimport

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Why a one-time logo import stopped. Shown to the user; never carries a URL. */
enum class ImportError {
    InvalidAddress,
    UnsafeAddress,
    ExternalSite,
    TooManyRedirects,
    TooLarge,
    NotSupported,
    NoImages,
    Http,
    Secure,
    Timeout,
    Network,
}

/** [host] is only set for [ImportError.ExternalSite]: the host that needs the user's confirmation. */
class ImportException(val error: ImportError, val host: String? = null) : java.io.IOException(error.name) {
    /** The address of the request that failed or was refused: after redirects, the hop, not the first address. */
    internal var at: HttpUrl? = null
        private set

    /** How many redirects were followed to reach [at]; a resume there continues from this count, not from zero. */
    internal var redirects: Int = 0
        private set

    /** This failure, remembered as happening at [url] after [followed] redirects (the first address wins). */
    internal fun failedAt(url: HttpUrl, followed: Int): ImportException = ImportException(error, host).also {
        it.at = at ?: url
        it.redirects = if (at == null) followed else redirects
        it.initCause(this)
    }
}

/** What counts as an address Fern may contact during a logo import. Pure functions, no I/O. */
internal object ImportUrls {
    const val MaxInputLength = 2048

    private val SchemePrefix = Regex("^[A-Za-z][A-Za-z0-9+.-]*:(//)?")
    private val PrivateSuffixes =
        listOf(".localhost", ".local", ".internal", ".lan", ".home.arpa", ".intranet", ".corp", ".home")

    /** "example.com" or "https://example.com/logo.png" as a checked URL; throws [ImportException] otherwise. */
    fun parse(input: String): HttpUrl {
        val text = input.trim()
        if (text.isEmpty() || text.length > MaxInputLength || text.any { it.isWhitespace() }) {
            throw ImportException(ImportError.InvalidAddress)
        }
        // An http:// (or any other) scheme is refused, never upgraded: the user typed something else.
        val hasScheme = SchemePrefix.containsMatchIn(text)
        if (hasScheme && !text.startsWith("https://", ignoreCase = true)) {
            throw ImportException(ImportError.UnsafeAddress)
        }
        val url = (if (hasScheme) text else "https://$text").toHttpUrlOrNull()
            ?: throw ImportException(ImportError.InvalidAddress)
        ensureSafe(url)
        return url.newBuilder().fragment(null).build()
    }

    /** Throws [ImportException] unless [url] is https, port 443, a public-looking host name, no credentials. */
    fun ensureSafe(url: HttpUrl) {
        val ok = url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
            isPublicHostName(url.host)
        if (!ok) throw ImportException(ImportError.UnsafeAddress)
    }

    /**
     * IP literals are refused outright (a name is what a site has), so only names remain; those are
     * checked again after DNS ([isPublicAddress]) because a name can point anywhere.
     */
    fun isPublicHostName(host: String): Boolean {
        val name = host.lowercase().trimEnd('.')
        val labels = name.split('.')
        return labels.size >= 2 &&
            labels.none { it.isEmpty() || it.length > 63 } &&
            labels.all { label -> label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' } } &&
            labels.last().any { it !in '0'..'9' } &&
            PrivateSuffixes.none { name.endsWith(it) }
    }

    /**
     * What the user's consent is given for: exactly one host name. Subdomains, siblings and other tenants of a
     * shared suffix (github.io) are different hosts. The one equivalence is a leading "www.", because a site and its
     * "www." name are the same address people type and are redirected between.
     */
    fun consentHost(host: String): String = host.lowercase().trimEnd('.').removePrefix("www.")

    /** Whether a resolved address is global unicast: not loopback, private, link-local, reserved or multicast. */
    fun isPublicAddress(bytes: ByteArray): Boolean = when (bytes.size) {
        4 -> isPublicV4(IntArray(4) { bytes[it].toInt() and 0xFF })
        16 -> isPublicV6(IntArray(16) { bytes[it].toInt() and 0xFF })
        else -> false
    }

    @Suppress("CyclomaticComplexMethod", "MagicNumber")
    private fun isPublicV4(b: IntArray): Boolean = when {
        b[0] == 0 || b[0] == 10 || b[0] == 127 || b[0] >= 224 -> false
        b[0] == 100 && b[1] in 64..127 -> false
        b[0] == 169 && b[1] == 254 -> false
        b[0] == 172 && b[1] in 16..31 -> false
        b[0] == 192 && b[1] == 168 -> false
        b[0] == 192 && b[1] == 0 && b[2] in 0..2 -> false
        b[0] == 192 && b[1] == 88 && b[2] == 99 -> false
        b[0] == 198 && b[1] in 18..19 -> false
        b[0] == 198 && b[1] == 51 && b[2] == 100 -> false
        b[0] == 203 && b[1] == 0 && b[2] == 113 -> false
        else -> true
    }

    @Suppress("MagicNumber")
    private fun isPublicV6(b: IntArray): Boolean {
        val mapped = (0 until 10).all { b[it] == 0 } && b[10] == 0xFF && b[11] == 0xFF
        if (mapped) return isPublicV4(b.copyOfRange(12, 16))
        if (b[0] and 0xE0 != 0x20) return false // only 2000::/3 is global unicast
        val w0 = b[0] shl 8 or b[1]
        val w1 = b[2] shl 8 or b[3]
        return when {
            w0 == 0x2001 && (w1 < 0x0200 || w1 == 0x0DB8) -> false // protocol assignments, Teredo, documentation
            w0 == 0x2002 -> isPublicV4(b.copyOfRange(2, 6)) // 6to4 embeds an IPv4 address
            w0 == 0x3FFF && w1 < 0x1000 -> false // documentation
            else -> true
        }
    }
}
