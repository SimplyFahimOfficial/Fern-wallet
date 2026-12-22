// Parsers of markup and addresses: early exits and small constants are the code.
@file:Suppress(
    "MagicNumber",
    "ReturnCount",
    "CyclomaticComplexMethod",
    "NestedBlockDepth",
    "ComplexCondition",
    "LoopWithTooManyJumpStatements",
)

package com.fernwallet.data.media.logoimport

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl

/** Where a candidate image was found; the weight is how relevant that place usually is to a site's logo. */
enum class LogoSource(val weight: Int) {
    Direct(100),
    AppleTouch(70),
    Manifest(65),
    StructuredData(62),
    HighResFavicon(55),
    HtmlLogo(50),
    Favicon(30),
    FaviconIco(25),
    OpenGraph(5),
}

/** An image address found on a page, not yet downloaded. [size] is the declared side in px, 0 if unknown. */
internal class LogoHint(val url: HttpUrl, val source: LogoSource, val size: Int = 0)

internal class PageHints(val hints: List<LogoHint>, val manifest: HttpUrl?)

/**
 * Finds logo-like image addresses in static HTML: no JavaScript, no DOM, no external parser.
 * Everything is resolved against the page address and only https results are kept.
 */
internal object LogoHints {
    private val OpenGraphKeys = setOf("og:image", "og:image:url", "og:image:secure_url", "twitter:image")
    private const val MaxTags = 5000
    private const val MaxImgHints = 5
    private const val MaxJsonLength = 64 * 1024
    private const val MaxJsonDepth = 6
    private const val HighRes = 64
    private val json = Json { isLenient = true }

    private class Tag(val name: String, val attrs: Map<String, String>)

    fun fromHtml(html: String, page: HttpUrl): PageHints {
        var base = page
        val hints = mutableListOf<LogoHint>()
        var manifest: HttpUrl? = null
        var imgs = 0
        fun add(href: String?, source: LogoSource, size: Int = 0) {
            resolve(base, href)?.let { hints += LogoHint(it, source, size) }
        }
        for (tag in tags(html)) {
            val a = tag.attrs
            when (tag.name) {
                "base" -> resolve(page, a["href"])?.let { base = it }
                "link" -> {
                    val rel = a["rel"].orEmpty().lowercase().split(' ').filter { it.isNotEmpty() }
                    val size = sizeOf(a["sizes"])
                    when {
                        rel.any { it.startsWith("apple-touch-icon") } -> add(a["href"], LogoSource.AppleTouch, size)
                        "icon" in rel -> add(
                            a["href"],
                            if (size >= HighRes) LogoSource.HighResFavicon else LogoSource.Favicon,
                            size,
                        )
                        "manifest" in rel && manifest == null -> manifest = resolve(base, a["href"])
                    }
                }
                "meta" -> {
                    val key = (a["property"] ?: a["name"]).orEmpty().lowercase()
                    if (key in OpenGraphKeys) {
                        add(a["content"], LogoSource.OpenGraph)
                    }
                }
                "img" -> if (imgs < MaxImgHints && isLogoImg(a)) {
                    imgs++
                    add(a["src"] ?: a["data-src"], LogoSource.HtmlLogo)
                }
                LdJson -> structuredLogos(a["body"].orEmpty()).forEach { add(it, LogoSource.StructuredData) }
            }
        }
        // Every site may answer at the conventional address, even without a <link>.
        resolve(page, "/favicon.ico")?.let { hints += LogoHint(it, LogoSource.FaviconIco, 0) }
        return PageHints(hints, manifest)
    }

    /** Icons of a web app manifest; [manifest] is its own address, which relative `src` values resolve against. */
    fun fromManifest(text: String, manifest: HttpUrl): List<LogoHint> {
        val icons = (
            runCatching {
                json.parseToJsonElement(
                    text
                )
            }.getOrNull() as? JsonObject
            )?.get("icons") as? JsonArray
        return icons.orEmpty().mapNotNull { element ->
            val icon = element as? JsonObject ?: return@mapNotNull null
            val purpose = (icon["purpose"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if ("monochrome" in purpose) return@mapNotNull null
            val url = resolve(manifest, (icon["src"] as? JsonPrimitive)?.contentOrNull) ?: return@mapNotNull null
            LogoHint(url, LogoSource.Manifest, sizeOf((icon["sizes"] as? JsonPrimitive)?.contentOrNull))
        }
    }

    /** [href] against [base], only when the result is an https address that is not an SVG. */
    fun resolve(base: HttpUrl, href: String?): HttpUrl? {
        val text = href?.trim()?.takeIf { it.isNotEmpty() && it.length <= ImportUrls.MaxInputLength } ?: return null
        val url = base.resolve(text) ?: return null
        return url.takeIf { it.isHttps && !it.encodedPath.endsWith(".svg", ignoreCase = true) }
            ?.newBuilder()?.fragment(null)?.build()
    }

    /** The largest "WxH" side of a `sizes` value ("16x16 32x32"); 0 for "any" or nothing. */
    private fun sizeOf(sizes: String?): Int =
        sizes.orEmpty().lowercase().split(' ').maxOfOrNull { it.substringBefore('x').toIntOrNull() ?: 0 } ?: 0

    private fun isLogoImg(a: Map<String, String>): Boolean =
        listOf("src", "alt", "class", "id", "data-src").any { a[it].orEmpty().contains("logo", ignoreCase = true) }

    private fun structuredLogos(text: String): List<String> {
        if (text.length > MaxJsonLength) return emptyList()
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        val found = mutableListOf<String>()
        fun walk(e: JsonElement, depth: Int) {
            if (depth > MaxJsonDepth) return
            when (e) {
                is JsonArray -> e.forEach { walk(it, depth + 1) }
                is JsonObject -> {
                    val type = e["@type"].toString()
                    if (type.contains("Organization") || type.contains("Corporation") || type.contains("Brand")) {
                        when (val logo = e["logo"]) {
                            is JsonPrimitive -> logo.contentOrNull?.let(found::add)
                            is JsonObject -> listOf("url", "contentUrl").firstNotNullOfOrNull {
                                (logo[it] as? JsonPrimitive)?.contentOrNull
                            }?.let(found::add)
                            else -> Unit
                        }
                    }
                    e.values.forEach { walk(it, depth + 1) }
                }
                else -> Unit
            }
        }
        walk(root, 0)
        return found
    }

    private const val LdJson = "script:ld+json"

    /** A forgiving, linear tag scanner: skips comments, scripts and styles, keeps JSON-LD bodies. */
    private fun tags(html: String): Sequence<Tag> = sequence {
        var i = 0
        var count = 0
        while (count < MaxTags) {
            i = html.indexOf('<', i)
            if (i < 0 || i + 1 >= html.length) break
            if (html.startsWith("<!--", i)) {
                val end = html.indexOf("-->", i + 4)
                if (end < 0) break
                i = end + 3
                continue
            }
            val nameStart = i + 1
            var j = nameStart
            while (j < html.length && (html[j].isLetterOrDigit() || html[j] == '-')) j++
            if (j == nameStart) {
                i = nameStart
                continue
            }
            val name = html.substring(nameStart, j).lowercase()
            val attrs = LinkedHashMap<String, String>()
            j = readAttributes(html, j, attrs)
            count++
            i = j
            if (name == "script" || name == "style") {
                val end = html.indexOf("</$name", i, ignoreCase = true)
                val bodyEnd = if (end < 0) html.length else end
                if (name == "script" && attrs["type"].orEmpty().contains("ld+json", ignoreCase = true)) {
                    yield(Tag(LdJson, mapOf("body" to html.substring(i, bodyEnd))))
                }
                i = bodyEnd
            } else {
                yield(Tag(name, attrs))
            }
        }
    }

    /** Reads `name="value"` pairs from [from] up to the closing '>' and returns the index after it. */
    private fun readAttributes(html: String, from: Int, into: MutableMap<String, String>): Int {
        var i = from
        while (i < html.length) {
            val c = html[i]
            when {
                c == '>' -> return i + 1
                c.isWhitespace() || c == '/' -> i++
                else -> {
                    val nameStart = i
                    while (i < html.length && !html[i].endsName()) i++
                    val name = html.substring(nameStart, i).lowercase()
                    while (i < html.length && html[i].isWhitespace()) i++
                    var value = ""
                    if (i < html.length && html[i] == '=') {
                        i++
                        while (i < html.length && html[i].isWhitespace()) i++
                        if (i < html.length && (html[i] == '"' || html[i] == '\'')) {
                            val quote = html[i]
                            val end = html.indexOf(quote, i + 1).let { if (it < 0) html.length else it }
                            value = html.substring(i + 1, end)
                            i = minOf(end + 1, html.length)
                        } else {
                            val valueStart = i
                            while (i < html.length && !html[i].isWhitespace() && html[i] != '>') i++
                            value = html.substring(valueStart, i)
                        }
                    }
                    if (name.isNotEmpty()) into.putIfAbsent(name, unescape(value))
                }
            }
        }
        return i
    }

    private fun Char.endsName(): Boolean = isWhitespace() || this == '=' || this == '>' || this == '/'

    private fun unescape(value: String): String {
        if ('&' !in value) return value
        return value.replace(Entity) { m ->
            when (val e = m.groupValues[1]) {
                "amp" -> "&"
                "quot" -> "\""
                "apos" -> "'"
                "lt" -> "<"
                "gt" -> ">"
                else -> {
                    val code = if (e.startsWith("#x", true)) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull()
                    if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
                }
            }
        }
    }

    private val Entity = Regex("&(amp|quot|apos|lt|gt|#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6});")
}
