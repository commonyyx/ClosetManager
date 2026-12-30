package com.familywardrobe.app.data.link

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductImageCandidatesTest {
    /** WebView.evaluateJavascript delivers the script result as a JSON-encoded string. */
    private fun jsResult(inner: String): String = JsonPrimitive(inner).toString()

    @Test
    fun parsesDoubleEncodedArrayPrefersMainAndNormalizesProtocolRelativeUrls() {
        val inner = """[{"url":"https://img.example.test/logo.png","width":96,"height":96,"main":0},""" +
            """{"url":"//m.360buyimg.com/mobilecms/s750x750_jfs/t1/abc.jpg","width":750,"height":750,"main":0},""" +
            """{"url":"https://img.alicdn.com/imgextra/i1/O1CN01main.jpg","width":800,"height":800,"main":0},""" +
            """{"url":"https://img.example.test/icon.png","width":32,"height":32,"main":0}]"""
        val result = ProductImageCandidates.parseJsResult(jsResult(inner))

        assertTrue(result.any { it.url == "https://m.360buyimg.com/mobilecms/s750x750_jfs/t1/abc.jpg" })
        assertEquals("https://img.alicdn.com/imgextra/i1/O1CN01main.jpg", result.first().url)
        assertFalse(result.any { it.url.contains("logo") || it.url.contains("icon") })
    }

    @Test
    fun metaImageWinsEvenWithoutKnownDimensionsAndBadUrlsAreDropped() {
        val inner = """[{"url":"https://img.example.test/product/main.jpg","width":1200,"height":1200,"main":0},""" +
            """{"url":"https://img.example.test/og-cover.jpg","width":0,"height":0,"main":1},""" +
            """{"url":"data:image/png;base64,AAAA","width":500,"height":500,"main":0},""" +
            """{"url":"https://img.example.test/sprite.svg","width":500,"height":500,"main":0},""" +
            """{"url":"https://img.example.test/placeholder.jpg","width":500,"height":500,"main":0}]"""
        val result = ProductImageCandidates.parseJsResult(jsResult(inner))

        assertEquals("https://img.example.test/og-cover.jpg", result.first().url)
        assertTrue(result.first().fromMeta)
        assertFalse(result.any { it.url.startsWith("data:") || it.url.endsWith(".svg") || it.url.contains("placeholder") })
    }

    @Test
    fun dedupesUrlsKeepsTheLargestDimensionsAndRespectsTheLimit() {
        val many = (1..20).joinToString(",", "[", "]") { i ->
            """{"url":"https://img.example.test/p$i.jpg","width":${100 + i},"height":${100 + i},"main":0}"""
        }
        val limited = ProductImageCandidates.parseJsResult(jsResult(many), limit = 4)
        assertEquals(4, limited.size)
        assertTrue(limited.all { it.url.startsWith("https://img.example.test/p") })

        val dup = """[{"url":"https://img.example.test/same.jpg","width":200,"height":200,"main":0},""" +
            """{"url":"https://img.example.test/same.jpg#frag","width":900,"height":900,"main":1}]"""
        val single = ProductImageCandidates.parseJsResult(jsResult(dup)).single()
        assertEquals("https://img.example.test/same.jpg", single.url)
        assertEquals(900, single.width)
        assertTrue(single.fromMeta)
    }

    @Test
    fun invalidOrEmptyValuesYieldNoCandidatesAndPlainArraysAlsoParse() {
        assertTrue(ProductImageCandidates.parseJsResult(null).isEmpty())
        assertTrue(ProductImageCandidates.parseJsResult("").isEmpty())
        assertTrue(ProductImageCandidates.parseJsResult("null").isEmpty())
        assertTrue(ProductImageCandidates.parseJsResult("[]").isEmpty())
        assertTrue(ProductImageCandidates.parseJsResult("not json").isEmpty())
        assertTrue(ProductImageCandidates.parseJsResult(jsResult("[]")).isEmpty())
        assertTrue(ProductImageCandidates.parseJsResult("""[{"url":"ftp://example.test/a.jpg"}]""").isEmpty())

        val plain = """[{"url":"https://img.example.test/a.jpg","width":500,"height":500}]"""
        assertEquals("https://img.example.test/a.jpg", ProductImageCandidates.parseJsResult(plain).single().url)
    }

    @Test
    fun reportsLoginOrVerificationPagesSeparatelyFromTheirImages() {
        val login = """{"login":1,"images":[{"url":"https://img.example.test/taobao-icon.png","width":200,"height":200,"main":0}]}"""
        val gate = ProductImageCandidates.parseScan(jsResult(login))
        assertTrue(gate.needsLoginOrVerify)

        val product = """{"login":0,"images":[{"url":"https://img.alicdn.com/imgextra/i1/O1CN01x.jpg","width":900,"height":900,"main":0}]}"""
        val open = ProductImageCandidates.parseScan(jsResult(product))
        assertFalse(open.needsLoginOrVerify)
        assertEquals("https://img.alicdn.com/imgextra/i1/O1CN01x.jpg", open.images.single().url)
    }

    @Test
    fun reportsOffShelfPagesSeparatelyFromLoginPages() {
        val off = """{"login":0,"off":1,"images":[{"url":"https://img.example.test/recommend.jpg","width":800,"height":800,"main":0}]}"""
        val scan = ProductImageCandidates.parseScan(jsResult(off))
        assertTrue(scan.offShelf)
        assertFalse(scan.needsLoginOrVerify)

        val normal = """{"login":0,"off":0,"images":[{"url":"https://img.alicdn.com/imgextra/i1/O1CN01y.jpg","width":900,"height":900,"main":0}]}"""
        val ok = ProductImageCandidates.parseScan(jsResult(normal))
        assertFalse(ok.offShelf)
        assertFalse(ok.needsLoginOrVerify)
        assertEquals("https://img.alicdn.com/imgextra/i1/O1CN01y.jpg", ok.images.single().url)
    }
}
