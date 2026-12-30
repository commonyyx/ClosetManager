package com.familywardrobe.app.data.link

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One image found in a product page opened inside the app; [url] is always absolute http(s). */
data class ProductImageCandidate(
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
    val fromMeta: Boolean = false
)

/** Result of scanning a rendered page: login/verification, delisted state, plus images. */
data class ProductPageScan(
    val needsLoginOrVerify: Boolean = false,
    val offShelf: Boolean = false,
    val images: List<ProductImageCandidate> = emptyList()
)

/**
 * Finds the product's main image on pages that need login or anti-bot verification.
 * The page is rendered by the user's own in-app WebView, then [EXTRACT_JS] collects images;
 * this object only parses, filters and ranks those candidates (no network access).
 */
object ProductImageCandidates {
    /**
     * JavaScript injected via `WebView.evaluateJavascript`. Returns a JSON string encoding
     * `{login, off, images: [{url, width, height, main}]}`: og:image/link[rel=image_src] first (main),
     * then every reasonably large `<img>` on the page, including lazy-loaded sources. `login`
     * is true when the visible page is a login / human-verification screen whose images must
     * not be mistaken for product photos; `off` is true when the page says the product has been
     * taken off the shelf / is no longer available.
     */
    const val EXTRACT_JS: String = """(function(){
  var out = [];
  function add(u, w, h, main) {
    if (!u) return;
    try {
      var a = new URL(u, location.href);
      if (a.protocol !== 'https:' && a.protocol !== 'http:') return;
      out.push({url: a.href, width: w || 0, height: h || 0, main: main ? 1 : 0});
    } catch (e) {}
  }
  var metas = document.querySelectorAll('meta[property="og:image"],meta[name="og:image"],meta[property="og:image:secure_url"],link[rel="image_src"]');
  for (var i = 0; i < metas.length; i++) {
    add(metas[i].content || metas[i].href || '', 0, 0, true);
  }
  var imgs = document.querySelectorAll('img');
  for (var j = 0; j < imgs.length && out.length < 120; j++) {
    var img = imgs[j];
    var src = img.currentSrc || img.src || img.getAttribute('data-src') || img.getAttribute('data-lazyload-src') || img.getAttribute('data-ks-lazyload') || img.getAttribute('data-original') || '';
    if (!src || src.indexOf('data:') === 0) continue;
    var w = img.naturalWidth || 0;
    var h = img.naturalHeight || 0;
    if (w < 140 && h < 140) {
      var r = img.getBoundingClientRect ? img.getBoundingClientRect() : null;
      if (!r || (r.width < 140 && r.height < 140)) continue;
      if (!w) w = Math.round(r.width);
      if (!h) h = Math.round(r.height);
    }
    add(src, w, h, false);
  }
  var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
  var loginWords = ['请重新登录','密码登录','短信登录','扫码登录','请输入手机号','获取验证码','忘记密码','京东验证','安全验证','滑动验证','请完成验证','访问验证','验证码'];
  var needLogin = false;
  for (var k = 0; k < loginWords.length; k++) {
    if (bodyText.indexOf(loginWords[k]) >= 0) { needLogin = true; break; }
  }
  if (!needLogin && /login|passport|verify|captcha|risk_handler/i.test(location.href)) needLogin = true;
  var offWords = ['宝贝不存在','您查看的宝贝不存在','该宝贝不存在','商品已下架','该商品已下架','此商品已下架','宝贝已下架','该宝贝已下架','商品已失效','该商品已失效','该宝贝已失效','商品已删除','该商品已删除','您查看的商品已下架','很抱歉，您查看的商品找不到了','很抱歉，该商品已下架','该商品已下柜','商品已下柜','商品不存在'];
  var offShelf = false;
  for (var n = 0; n < offWords.length; n++) {
    if (bodyText.indexOf(offWords[n]) >= 0) { offShelf = true; break; }
  }
  if (!offShelf) {
    var pageTitleText = document.title || '';
    if (pageTitleText.indexOf('页面不存在') >= 0 || pageTitleText.indexOf('商品已下架') >= 0 || pageTitleText.indexOf('宝贝不存在') >= 0 || pageTitleText.indexOf('商品不存在') >= 0) offShelf = true;
  }
  return JSON.stringify({login: needLogin, off: offShelf, images: out});
})()"""

    private val badImageWords = listOf(
        "logo", "icon", "sprite", "avatar", "qrcode", "loading", "blank", "placeholder", "favicon"
    )
    private val smallSizePatterns = listOf(
        Regex("""(?:^|[/_])(\d{2,4})x(\d{2,4})(?=[_.])"""),
        Regex("""-tps-(\d{2,4})-(\d{2,4})""")
    )

    /**
     * Parses the value delivered to `WebView.evaluateJavascript` (a JSON-encoded string whose
     * content is the JSON from [EXTRACT_JS]) and returns the best candidates, best first.
     * Plain JSON arrays are still accepted for callers that only collect images.
     */
    fun parseJsResult(raw: String?, limit: Int = 12): List<ProductImageCandidate> = parseScan(raw, limit).images

    /** Like [parseJsResult] but also reports whether the page is a login / verification screen. */
    fun parseScan(raw: String?, limit: Int = 12): ProductPageScan {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "null") return ProductPageScan()
        val inner = runCatching {
            val element = Json.parseToJsonElement(text)
            if (element is JsonPrimitive && element.isString) element.content else text
        }.getOrDefault(text)
        val root = runCatching { Json.parseToJsonElement(inner) }.getOrNull() ?: return ProductPageScan()
        val needsLogin: Boolean
        val offShelf: Boolean
        val array: JsonArray
        when (root) {
            is JsonArray -> {
                needsLogin = false
                offShelf = false
                array = root
            }
            is JsonObject -> {
                needsLogin = booleanOf(root["login"])
                offShelf = booleanOf(root["off"])
                array = root["images"] as? JsonArray ?: JsonArray(emptyList())
            }
            else -> return ProductPageScan()
        }
        val merged = LinkedHashMap<String, ProductImageCandidate>()
        for (entry in array) {
            val obj = entry as? JsonObject ?: continue
            val rawUrl = (obj["url"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val url = normalizeUrl(rawUrl) ?: continue
            if (isBadImage(url)) continue
            val candidate = ProductImageCandidate(
                url = url,
                width = intOf(obj["width"]),
                height = intOf(obj["height"]),
                fromMeta = booleanOf(obj["main"])
            )
            val existing = merged[url]
            merged[url] = if (existing == null) candidate else existing.copy(
                width = maxOf(existing.width, candidate.width),
                height = maxOf(existing.height, candidate.height),
                fromMeta = existing.fromMeta || candidate.fromMeta
            )
        }
        return merged.values
            .sortedWith(compareByDescending<ProductImageCandidate> { score(it) })
            .take(limit)
            .let { ProductPageScan(needsLoginOrVerify = needsLogin, offShelf = offShelf, images = it) }
    }

    private fun normalizeUrl(raw: String): String? {
        if (raw.isEmpty() || raw.startsWith("data:", ignoreCase = true)) return null
        val absolute = if (raw.startsWith("//")) "https:$raw" else raw
        val lower = absolute.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        return absolute.substringBefore('#').trim().takeIf { it.isNotEmpty() }
    }

    private fun isBadImage(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.endsWith(".svg") || lower.contains("favicon")) return true
        if (badImageWords.any { lower.contains(it) }) return true
        return smallSizePatterns.any { pattern ->
            pattern.findAll(lower).any { match ->
                val w = match.groupValues[1].toIntOrNull() ?: 0
                val h = match.groupValues[2].toIntOrNull() ?: 0
                maxOf(w, h) in 1..159
            }
        }
    }

    private fun score(candidate: ProductImageCandidate): Int {
        var score = 0
        if (candidate.fromMeta) score += 1000
        val lower = candidate.url.lowercase()
        if (lower.contains("imgextra") || lower.contains("o1cn") || lower.contains("bao/uploaded")) score += 300
        if (lower.contains("jfs/") || lower.contains("mobilecms")) score += 150
        if (lower.contains("alicdn.com") || lower.contains("360buyimg.com")) score += 100
        if (candidate.width > 0 && candidate.height > 0) {
            val small = minOf(candidate.width, candidate.height)
            val large = maxOf(candidate.width, candidate.height)
            score += when {
                small >= 400 -> 500
                small >= 250 -> 300
                small >= 160 -> 150
                large < 140 -> -400
                else -> 0
            }
        }
        // Detail-description images are rarely the cover; keep them below main product shots.
        if (lower.contains("detail") || lower.contains("desc")) score -= 20
        return score
    }

    private fun intOf(element: Any?): Int {
        val primitive = element as? JsonPrimitive ?: return 0
        return primitive.contentOrNull?.trim()?.toIntOrNull() ?: 0
    }

    private fun booleanOf(element: Any?): Boolean {
        val primitive = element as? JsonPrimitive ?: return false
        val value = primitive.contentOrNull?.trim()?.lowercase()
        return value == "1" || value == "true"
    }
}
