package com.familywardrobe.app.data.link

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Fetches product pages and their main image directly from the user's phone.
 *
 * Only standard HTTPS public hosts are allowed; redirects are followed manually and re-checked,
 * private/loopback addresses are rejected by both literal-host validation and DNS filtering.
 * Pages that are JavaScript-only or require login (e.g. Taobao/Tmall shells) simply yield a
 * LinkPreview with an error/empty metadata instead of throwing.
 */
class HttpLinkPreviewFetcher(
    http: OkHttpClient = defaultClient()
) : LinkPreviewFetcher {
    private val http: OkHttpClient = http.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    override suspend fun fetch(url: String): LinkPreview = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(url)
            ?: return@withContext LinkPreview(url = url, error = "只支持 https:// 公网购物链接")
        try {
            val fetched = fetchBytes(
                normalized,
                accept = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
                maxBytes = MAX_HTML_BYTES
            )
            val type = fetched.contentType
            if (type.isNotBlank() && !type.contains("html", ignoreCase = true) && !type.contains("xml", ignoreCase = true)) {
                return@withContext LinkPreview(url = url, finalUrl = fetched.url.toString(), error = "链接返回的不是网页")
            }
            val html = decodeText(fetched.bytes, type)
            ProductHtmlParser.parse(html, fetched.url.toString()).copy(url = url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LinkPreview(url = url, error = friendly(e))
        }
    }

    override suspend fun downloadImage(imageUrl: String): ByteArray? = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(imageUrl) ?: return@withContext null
        runCatching {
            val fetched = fetchBytes(
                normalized,
                accept = "image/avif,image/webp,image/apng,image/*,*/*;q=0.8",
                maxBytes = MAX_IMAGE_BYTES
            )
            if (fetched.bytes.isEmpty()) return@runCatching null
            val type = fetched.contentType.lowercase()
            if (!type.startsWith("image/") && !looksLikeImageUrl(fetched.url.toString())) return@runCatching null
            fetched.bytes
        }.getOrNull()
    }

    private data class Fetched(val url: HttpUrl, val contentType: String, val bytes: ByteArray)

    private fun fetchBytes(startUrl: HttpUrl, accept: String, maxBytes: Int): Fetched {
        var current = startUrl
        repeat(MAX_REDIRECTS + 1) { round ->
            ensureSafeHttps(current)
            val request = Request.Builder()
                .url(current)
                .header("User-Agent", MOBILE_USER_AGENT)
                .header("Accept", accept)
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
                .build()
            http.newCall(request).execute().use { response ->
                if (response.isRedirect) {
                    if (round >= MAX_REDIRECTS) throw IOException("链接跳转次数过多")
                    val location = response.header("Location") ?: throw IOException("链接跳转缺少地址")
                    current = current.resolve(location) ?: throw IOException("链接跳转地址无效")
                    return@repeat
                }
                if (!response.isSuccessful) throw IOException("页面返回 HTTP ${response.code}")
                val body = response.body ?: throw IOException("页面没有内容")
                val declared = body.contentLength()
                if (declared > maxBytes) throw IOException("链接内容过大")
                val bytes = body.bytes()
                if (bytes.size > maxBytes) throw IOException("链接内容过大")
                return Fetched(current, response.header("Content-Type").orEmpty(), bytes)
            }
        }
        throw IOException("链接跳转次数过多")
    }

    private fun normalizeUrl(raw: String): HttpUrl? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        val host = parsed.host.lowercase()
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return null
        if (host.contains(':') || IPV4_REGEX.matches(host)) return null
        return parsed
    }

    private fun ensureSafeHttps(url: HttpUrl) {
        if (url.scheme != "https") throw IOException("只支持 https:// 链接")
        val host = url.host.lowercase()
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) throw IOException("不支持本地地址")
        if (host.contains(':') || IPV4_REGEX.matches(host)) throw IOException("不支持直接用 IP 的链接")
    }

    private fun decodeText(bytes: ByteArray, contentType: String): String {
        val charset = contentType.toMediaTypeOrNull()?.charset() ?: Charsets.UTF_8
        return String(bytes, charset)
    }

    private fun looksLikeImageUrl(url: String): Boolean {
        val lower = url.lowercase()
        return IMAGE_HINTS.any { lower.contains(it) }
    }

    private fun friendly(error: Exception): String = when (error) {
        is SocketTimeoutException -> "读取链接超时，请稍后再试"
        is UnknownHostException -> "无法访问该链接（域名解析失败）"
        is ConnectException -> "无法连接该链接"
        is IOException -> error.message?.takeIf { it.isNotBlank() } ?: "读取链接失败"
        else -> "读取链接失败"
    }

    companion object {
        const val MAX_HTML_BYTES = 2_000_000
        const val MAX_IMAGE_BYTES = 8_000_000
        const val MAX_REDIRECTS = 5
        private const val MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; 23113RKC6C) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private val IMAGE_HINTS = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".bmp")
        private val IPV4_REGEX = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .dns(PublicDns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private object PublicDns : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val addresses = Dns.SYSTEM.lookup(hostname)
            if (addresses.isEmpty() || addresses.any(::isBlockedAddress)) throw UnknownHostException("blocked address")
            return addresses
        }

        private fun isBlockedAddress(address: InetAddress): Boolean {
            if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
                address.isSiteLocalAddress || address.isMulticastAddress
            ) return true
            val bytes = address.address
            if (bytes.size == 4) {
                val a = bytes[0].toInt() and 0xFF
                val b = bytes[1].toInt() and 0xFF
                if (a == 0 || a == 10 || a == 127) return true
                if (a == 169 && b == 254) return true
                if (a == 172 && b in 16..31) return true
                if (a == 192 && b == 168) return true
                if (a == 100 && b in 64..127) return true
            }
            if (bytes.size == 16) {
                val first = bytes[0].toInt() and 0xFF
                if ((first and 0xFE) == 0xFC) return true
                if (first == 0xFE && (bytes[1].toInt() and 0xC0) == 0x80) return true
            }
            return false
        }
    }
}
