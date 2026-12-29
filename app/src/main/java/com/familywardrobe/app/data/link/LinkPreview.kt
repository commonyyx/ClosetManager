package com.familywardrobe.app.data.link

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Product metadata extracted from a user-provided shopping link. A missing title/image is normal for
 * JavaScript-only or anti-bot pages, so callers must fall back to asking for a photo/manual input.
 */
data class LinkPreview(
    val url: String,
    val finalUrl: String? = null,
    val title: String? = null,
    val description: String? = null,
    val price: String? = null,
    val imageUrl: String? = null,
    val siteName: String? = null,
    val error: String? = null
)

interface LinkPreviewFetcher {
    /** Reads a public shopping page and returns metadata. Never throws for expected HTTP/parse failures. */
    suspend fun fetch(url: String): LinkPreview

    /** Downloads the main product image, or returns null when it is not a bounded image response. */
    suspend fun downloadImage(imageUrl: String): ByteArray?
}

object LinkUrlSupport {
    private val urlRegex = Regex("""https?://[^\s<>"'，。；、）】」』]+""", RegexOption.IGNORE_CASE)
    private const val TRAILING = ".,;:!?)]}>，。；：！？、）】」』"

    fun extractUrls(text: String): List<String> = urlRegex.findAll(text)
        .map { it.value.trimEnd { ch -> ch in TRAILING } }
        .filter { it.length > "https://".length }
        .distinct()
        .toList()

    /** Taobao share texts usually include the product title inside 「...」 even when the link cannot be fetched. */
    fun extractShareTitle(text: String): String? {
        val patterns = listOf(Regex("""「([^」]{2,160})」"""), Regex("""“([^”]{2,160})”"""))
        return patterns.asSequence().flatMap { it.findAll(text) }
            .map { it.groupValues[1].trim() }
            .firstOrNull { it.isNotBlank() }
    }
}

/** Small, dependency-free extractor for common product-page metadata (OpenGraph, JSON-LD, <img>). */
object ProductHtmlParser {
    private val metaTagRegex = Regex("""<meta\b[^>]*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val imgTagRegex = Regex("""<img\b[^>]*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val titleTagRegex = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val jsonLdRegex = Regex(
        """<script[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val attrRegex = Regex("""([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""")
    private val entityRegex = Regex("""&(#x?[0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]+);""")
    private val spaceRegex = Regex("""\s+""")
    private val jdTitleSuffix = Regex("""【(?:图片|行情)[^】]*】""")
    private val trailingSite = Regex("""[-_|]\s*京东\s*$""")
    private val genericTitles = setOf("商品详情页", "产品详情", "淘宝网", "天猫", "京东")
    private val imageHints = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".bmp")
    private val badImageWords = listOf("logo", "icon", "sprite", "avatar", "qrcode", "loading", "blank", "placeholder", "favicon")

    fun parse(html: String, pageUrl: String): LinkPreview {
        val meta = parseMeta(html).mapValues { decodeEntities(it.value) }
        val structured = parseJsonLd(html)
        val title = usefulTitle(
            meta["og:title"] ?: meta["twitter:title"] ?: meta["title"]
                ?: titleTagRegex.find(html)?.groupValues?.getOrNull(1)?.let(::decodeEntities)
                ?: structured?.name
        )
        val description = usefulDescription(
            meta["og:description"] ?: meta["description"] ?: meta["twitter:description"] ?: structured?.description
        )
        val price = listOfNotNull(
            meta["product:price:amount"], meta["og:price:amount"], meta["price"], structured?.price
        ).map { cleanText(it) }.firstOrNull { !it.isNullOrBlank() }
        val image = listOfNotNull(
            meta["og:image"], meta["og:image:url"], meta["og:image:secure_url"],
            meta["twitter:image"], structured?.image
        ).asSequence()
            .map { resolveImageUrl(pageUrl, it) }
            .firstOrNull { it != null }
            ?: firstHtmlImage(html, pageUrl)
        val site = cleanText(meta["og:site_name"]) ?: pageUrl.toHttpUrlOrNull()?.host
        val error = if (title == null && description == null && image == null) "页面没有可读取的商品标题、描述或图片" else null
        return LinkPreview(
            url = pageUrl,
            finalUrl = pageUrl,
            title = title,
            description = description,
            price = price,
            imageUrl = image,
            siteName = site,
            error = error
        )
    }

    private data class Structured(val name: String?, val description: String?, val image: String?, val price: String?)

    private fun parseMeta(html: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (tag in metaTagRegex.findAll(html)) {
            val attrs = parseAttributes(tag.value)
            val content = attrs["content"] ?: continue
            val key = (attrs["property"] ?: attrs["name"] ?: attrs["itemprop"])?.trim()?.lowercase() ?: continue
            if (key.isNotBlank() && key !in result) result[key] = content
        }
        return result
    }

    private fun parseAttributes(tag: String): Map<String, String> = buildMap {
        for (m in attrRegex.findAll(tag)) {
            val key = m.groupValues[1].lowercase()
            val value = m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
            putIfAbsent(key, value)
        }
    }

    private fun parseJsonLd(html: String): Structured? {
        for (m in jsonLdRegex.findAll(html)) {
            val root = runCatching { Json.parseToJsonElement(m.groupValues[1].trim()) }.getOrNull() ?: continue
            val product = findProduct(root) ?: continue
            val offers = product["offers"]
            return Structured(
                name = stringValue(product["name"]),
                description = stringValue(product["description"]),
                image = stringValue(product["image"]),
                price = priceValue(offers)
            )
        }
        return null
    }

    private fun findProduct(element: JsonElement): JsonObject? = when (element) {
        is JsonObject -> {
            val types = when (val raw = element["@type"]) {
                is JsonArray -> raw.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                is JsonPrimitive -> listOfNotNull(raw.contentOrNull)
                else -> emptyList()
            }
            if (types.any { it.contains("Product", ignoreCase = true) }) element
            else element.values.firstNotNullOfOrNull { findProduct(it) }
        }
        is JsonArray -> element.firstNotNullOfOrNull { findProduct(it) }
        else -> null
    }

    private fun stringValue(element: JsonElement?): String? = when (element) {
        is JsonPrimitive -> element.contentOrNull?.takeIf { it.isNotBlank() }
        is JsonArray -> element.firstNotNullOfOrNull { stringValue(it) }
        is JsonObject -> stringValue(element["url"] ?: element["contentUrl"] ?: element["name"])
        else -> null
    }

    private fun priceValue(element: JsonElement?): String? = when (element) {
        is JsonObject -> stringValue(element["price"] ?: element["lowPrice"])
            ?: element.values.firstNotNullOfOrNull { priceValue(it) }
        is JsonArray -> element.firstNotNullOfOrNull { priceValue(it) }
        else -> null
    }

    private fun firstHtmlImage(html: String, pageUrl: String): String? {
        for (tag in imgTagRegex.findAll(html)) {
            val attrs = parseAttributes(tag.value)
            val raw = listOf("data-lazy-img", "data-src", "data-original", "src")
                .firstNotNullOfOrNull { attrs[it]?.trim()?.takeIf(String::isNotEmpty) }
                ?: continue
            val lower = raw.lowercase()
            if (lower.startsWith("data:") || lower.endsWith(".svg") || badImageWords.any { lower.contains(it) }) continue
            val resolved = resolveImageUrl(pageUrl, raw) ?: continue
            val resolvedLower = resolved.lowercase()
            if (imageHints.any { resolvedLower.contains(it) } || resolvedLower.contains("img")) return resolved
        }
        return null
    }

    private fun resolveImageUrl(pageUrl: String, raw: String?): String? {
        val value = decodeEntities(raw?.trim().orEmpty())
        if (value.isBlank() || value.startsWith("data:", ignoreCase = true)) return null
        if (value.lowercase().endsWith(".svg")) return null
        val absolute = if (value.startsWith("//")) "https:$value" else value
        val resolved = runCatching { pageUrl.toHttpUrlOrNull()?.resolve(absolute)?.toString() }.getOrNull() ?: return null
        return resolved.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
    }

    private fun usefulTitle(raw: String?): String? {
        val value = cleanText(raw) ?: return null
        val cleaned = value.replace(jdTitleSuffix, "").replace(trailingSite, "").trim()
        if (cleaned.isBlank() || cleaned in genericTitles || cleaned.startsWith("产品详情") || cleaned.startsWith("商品详情")) return null
        return cleaned.take(240)
    }

    private fun usefulDescription(raw: String?): String? {
        val value = cleanText(raw) ?: return null
        if (value.contains("京东JD.COM是国内专业的网上购物商城")) return null
        return value.takeIf { it.length >= 6 }?.take(600)
    }

    private fun cleanText(raw: String?): String? = raw
        ?.let { decodeEntities(it) }
        ?.replace(spaceRegex, " ")
        ?.trim()
        ?.takeIf { it.isNotBlank() }

    private fun decodeEntities(value: String): String = entityRegex.replace(value) { match ->
        val entity = match.groupValues[1]
        when {
            entity.startsWith("#x", ignoreCase = true) ->
                entity.drop(2).toIntOrNull(16)?.let { codePoint -> runCatching { Character.toChars(codePoint).concatToString() }.getOrNull() } ?: match.value
            entity.startsWith("#") ->
                entity.drop(1).toIntOrNull()?.let { codePoint -> runCatching { Character.toChars(codePoint).concatToString() }.getOrNull() } ?: match.value
            else -> when (entity.lowercase()) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                else -> match.value
            }
        }
    }
}
