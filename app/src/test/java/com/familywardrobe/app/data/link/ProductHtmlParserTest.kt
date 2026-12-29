package com.familywardrobe.app.data.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProductHtmlParserTest {
    @Test
    fun parsesOpenGraphTitleDescriptionPriceAndResolvesRelativeImage() {
        val html = """
            <html><head>
            <meta property="og:title" content="米白色针织开衫 &amp; 柔软保暖">
            <meta name="description" content="秋冬女款圆领开衫">
            <meta property="og:image" content="/img/p.png">
            <meta property="product:price:amount" content="199">
            <meta property="og:site_name" content="示例商城">
            </head><body></body></html>
        """.trimIndent()
        val preview = ProductHtmlParser.parse(html, "https://shop.example.test/item/1")
        assertEquals("米白色针织开衫 & 柔软保暖", preview.title)
        assertEquals("秋冬女款圆领开衫", preview.description)
        assertEquals("199", preview.price)
        assertEquals("示例商城", preview.siteName)
        assertEquals("https://shop.example.test/img/p.png", preview.imageUrl)
        assertNull(preview.error)
    }

    @Test
    fun parsesJdMobileTitleAndFirstProductImageWhileSkippingLogos() {
        val html = """
            <html><head>
            <title>UR2025春季新款女装都市学院风肌理感针织开衫UYU950028【图片 价格 品牌 评论】-京东</title>
            <meta name="description" content="京东JD.COM是国内专业的网上购物商城，为您提供UR2025春季新款女装...">
            </head><body>
            <img src="//m.360buyimg.com/mobilecms/s750x750_jfs/t1/259905/5/9102/55030/677ca858F6f206a37/1f5bd9ea25c95671.jpg!q80.dpg.webp">
            <img src="//img30.360buyimg.com/jdphoto/jfs/t5857/103/5136913465/23872/dd568cf5/595a3043N72498825.png">
            </body></html>
        """.trimIndent()
        val preview = ProductHtmlParser.parse(html, "https://item.m.jd.com/product/100166270790.html")
        assertEquals("UR2025春季新款女装都市学院风肌理感针织开衫UYU950028", preview.title)
        assertEquals(
            "https://m.360buyimg.com/mobilecms/s750x750_jfs/t1/259905/5/9102/55030/677ca858F6f206a37/1f5bd9ea25c95671.jpg!q80.dpg.webp",
            preview.imageUrl
        )
        assertNull(preview.description)
        assertNull(preview.error)
    }

    @Test
    fun javascriptOnlyShoppingShellIsReportedAsNoProductMetadata() {
        val html = """
            <html><head><title></title></head><body>
            <script>location.replace('https://pages-fast.m.taobao.com/wow/bz/jingmi/1323')</script>
            </body></html>
        """.trimIndent()
        val preview = ProductHtmlParser.parse(html, "https://e.tb.cn/h.example")
        assertNull(preview.title)
        assertNull(preview.imageUrl)
        assertNotNull(preview.error)
    }

    @Test
    fun parsesJsonLdProduct() {
        val html = """
            <html><head><script type="application/ld+json">
            {"@context":"https://schema.org","@type":"Product","name":"羊毛针织开衫",
             "description":"柔软保暖的秋冬季针织开衫","image":["https://cdn.example.test/a.jpg"],
             "offers":{"@type":"Offer","price":"399","priceCurrency":"CNY"}}
            </script></head><body></body></html>
        """.trimIndent()
        val preview = ProductHtmlParser.parse(html, "https://shop.example.test/p/2")
        assertEquals("羊毛针织开衫", preview.title)
        assertEquals("柔软保暖的秋冬季针织开衫", preview.description)
        assertEquals("399", preview.price)
        assertEquals("https://cdn.example.test/a.jpg", preview.imageUrl)
        assertNull(preview.error)
    }

    @Test
    fun extractsUrlsAndTaobaoShareTitle() {
        val text = "【淘宝】假一赔十\nhttps://e.tb.cn/h.example?tk=abc，点击链接直接打开\nhttps://e.tb.cn/h.example?tk=abc 「【极寒高充绒量】加厚羽绒服男连帽」"
        assertEquals(listOf("https://e.tb.cn/h.example?tk=abc"), LinkUrlSupport.extractUrls(text))
        assertEquals("【极寒高充绒量】加厚羽绒服男连帽", LinkUrlSupport.extractShareTitle(text))
    }
}
