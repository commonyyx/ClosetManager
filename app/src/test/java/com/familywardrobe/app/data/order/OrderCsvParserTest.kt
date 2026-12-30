package com.familywardrobe.app.data.order

import com.familywardrobe.app.domain.model.Categories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OrderCsvParserTest {
    private val headers = listOf(
        "下单日期", "订单编号", "子订单编号", "店铺名称", "商品名称", "快照商品名称",
        "商品颜色分类名称", "商品主图链接", "商品链接", "单价", "数量", "商品退款状态",
        "订单实付款", "订单交易状态", "收货人", "收货地址"
    )

    @Test
    fun parsesTaobaoStyleCsvWithQuotedCommaDedupAndPrivacyColumnIgnore() {
        val csv = "\uFEFF" + headers.joinToString(",") + "\n" +
            "2026-11-11 10:20:30,1234567890,9876543210,优衣库官方旗舰店,\"女装 摇粒绒开衫, 米白色\",快照旧名称,米白色 M,https://img.example.test/a.jpg,https://item.taobao.com/item.htm?id=1,¥199.00,2,无退款,398.00,交易成功,张三,杭州市西湖区某路1号\n" +
            "2026/11/12 08:05,2234567890,9876543211,某羽绒店,男装 羽绒服,旧名,黑色 XL,https://img.example.test/b.jpg,https://item.jd.com/2.html,299.5,1,退款成功,299.5,交易关闭,李四,北京市某区\n" +
            "2026-11-11 10:20:30,1234567890,9876543210,优衣库官方旗舰店,\"女装 摇粒绒开衫, 米白色\",快照旧名称,米白色 M,https://img.example.test/a.jpg,https://item.taobao.com/item.htm?id=1,¥199.00,2,无退款,398.00,交易成功,张三,杭州市西湖区某路1号\n"

        val result = OrderCsvParser.parse(csv.toByteArray(Charsets.UTF_8))

        assertEquals("UTF-8", result.encoding)
        assertEquals(2, result.rows.size)
        assertEquals(1, result.duplicateRows)
        assertEquals("商品名称", result.mappedColumns["title"])
        assertEquals("单价", result.mappedColumns["price"])
        assertEquals("商品主图链接", result.mappedColumns["imageUrl"])
        assertTrue(result.headers.contains("收货地址"))
        val first = result.rows.first()
        assertEquals("女装 摇粒绒开衫, 米白色", first.title)
        assertEquals(19900L, first.unitPriceFen)
        assertEquals(2, first.quantity)
        assertEquals("1234567890", first.orderId)
        assertEquals("9876543210", first.subOrderId)
        assertEquals("优衣库官方旗舰店", first.shop)
        assertEquals("米白色 M", first.spec)
        assertEquals("交易成功", first.status)
        assertEquals("https://img.example.test/a.jpg", first.imageUrl)
        assertEquals("https://item.taobao.com/item.htm?id=1", first.productUrl)
        assertNotNull(first.purchasedAt)
        assertEquals(Categories.TOP, first.categoryGuess)
        val second = result.rows[1]
        assertEquals(29950L, second.unitPriceFen)
        assertEquals(Categories.OUTERWEAR, second.categoryGuess)
        assertFalse(second.fingerprint == first.fingerprint)
        val notes = OrderCsvParser.buildNotes(first)
        assertTrue(notes.contains("订单指纹:${first.fingerprint}"))
        assertEquals(first.fingerprint, OrderCsvParser.extractFingerprint(notes))
        assertFalse("buyer name must not be copied into notes", notes.contains("张三"))
        assertFalse("address must not be copied into notes", notes.contains("西湖区"))
    }

    @Test
    fun fallsBackToGb18030WhenBytesAreNotValidUtf8() {
        val text = "商品名称,单价,数量,下单日期\n羊毛针织开衫,199.00,1,2026-10-01\n"
        val bytes = text.toByteArray(Charset.forName("GB18030"))
        val result = OrderCsvParser.parse(bytes)
        assertEquals("GB18030", result.encoding)
        assertEquals("羊毛针织开衫", result.rows.single().title)
        assertEquals(19900L, result.rows.single().unitPriceFen)
    }

    @Test
    fun rejectsCsvWithoutAProductTitleColumn() {
        val csv = "订单编号,单价,数量\n1,10,1\n"
        try {
            OrderCsvParser.parse(csv.toByteArray())
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("未找到商品名称列"))
        }
    }

    @Test
    fun parsesPricesDatesAndCategoryGuesses() {
        assertEquals(129950L, OrderCsvParser.parsePriceFen("¥1,299.50"))
        assertNull(OrderCsvParser.parsePriceFen(""))
        val date = OrderCsvParser.parseDate("2026-12-29 12:34:56")
        assertNotNull(date)
        assertNull(OrderCsvParser.parseDate("not-a-date"))
        assertEquals(Categories.OTHER, OrderCsvParser.guessCategory("红色纯棉睡衣套装"))
        assertEquals(Categories.DRESS, OrderCsvParser.guessCategory("皮尔卡丹西服套装男（西服+裤子+衬衫）"))
        assertEquals(Categories.OUTERWEAR, OrderCsvParser.guessCategory("波司登男款羽绒服"))
        assertEquals(Categories.BOTTOM, OrderCsvParser.guessCategory("女装高腰阔腿牛仔裤"))
        assertEquals(Categories.SHOES, OrderCsvParser.guessCategory("男款网面运动鞋"))
        assertEquals(Categories.TOP, OrderCsvParser.guessCategory("纯棉圆领短袖T恤"))
        assertEquals(Categories.ACCESSORY, OrderCsvParser.guessCategory("羊毛围巾"))
        assertNull(OrderCsvParser.guessCategory("神秘商品"))
    }

    @Test
    fun parsesRealTaobaoOrderExportColumnsAndMarksNonClothingAndClosedOrders() {
        val taobaoHeaders = "订单号,订单提交时间,订单状态,店铺名称,商品名称,商品链接,型号款式,商品数量,商品金额,实付金额,运费\n"
        val csv = taobaoHeaders +
            "5127886620300007011,2026-11-22 16:04:44,交易成功,某服饰旗舰店,男士纯棉短袖T恤,https://item.taobao.com/item.htm?id=1,黑色;XL,2,￥39.90,￥79.80,￥0.00\n" +
            "5127718752230007011,2026-09-23 09:58:29,交易成功,某数码专营店,适用2026款华为matepad11.5s保护套pro全包防摔,https://item.taobao.com/item.htm?id=2,雅致黑,1,￥25.22,￥25.22,￥0.00\n" +
            "5123769123529007011,2026-07-14 11:37:48,交易关闭,某运动店,特步男鞋运动鞋跑步鞋,https://item.taobao.com/item.htm?id=3,灰黑;43,1,￥33.70,￥33.70,￥0.00\n"

        val result = OrderCsvParser.parse(csv.toByteArray(Charsets.UTF_8))

        assertEquals("日期", "订单提交时间", result.mappedColumns["date"])
        assertEquals("商品金额", result.mappedColumns["price"])
        assertEquals("型号款式", result.mappedColumns["spec"])
        assertEquals("订单号", result.mappedColumns["orderId"])
        assertNull(result.mappedColumns["imageUrl"])
        assertTrue(result.warnings.any { it.contains("未找到商品主图链接列") })
        assertFalse(result.warnings.any { it.contains("未找到下单日期列") })
        assertEquals(3, result.rows.size)

        val clothing = result.rows[0]
        assertNotNull(clothing.purchasedAt)
        assertEquals(3990L, clothing.unitPriceFen) // 商品金额（单件），不是 实付金额（2 件）
        assertEquals(2, clothing.quantity)
        assertEquals("黑色;XL", clothing.spec)
        assertEquals("淘宝", clothing.platform)
        assertEquals(Categories.TOP, clothing.categoryGuess)
        assertFalse(clothing.orderClosed)

        val nonClothing = result.rows[1]
        assertNull(nonClothing.categoryGuess)
        assertFalse(nonClothing.orderClosed)
        assertFalse(OrderCsvParser.isDefaultSelected(nonClothing, alreadyImported = false))

        val closed = result.rows[2]
        assertEquals(Categories.SHOES, closed.categoryGuess)
        assertTrue(closed.orderClosed)
        assertFalse(OrderCsvParser.isDefaultSelected(closed, alreadyImported = false))
        assertTrue(OrderCsvParser.isDefaultSelected(clothing, alreadyImported = false))
        assertFalse(OrderCsvParser.isDefaultSelected(clothing, alreadyImported = true))
    }

    @Test
    fun parsesRealXlsxExportWithInlineStringCells() {
        val rows = listOf(
            listOf("订单号", "订单提交时间", "订单状态", "店铺名称", "商品名称", "商品链接", "型号款式", "商品数量", "商品金额", "实付金额", "运费"),
            listOf("5127886620300007011", "2026-11-22 16:04:44", "交易成功", "某服饰旗舰店", "女装 摇粒绒开衫 米白色", "https://item.taobao.com/item.htm?id=1", "米白色 M", "1", "￥199.00", "￥199.00", "￥0.00"),
            listOf("5127718752230007011", "2026-09-23 09:58:29", "交易关闭", "某运动店", "特步男鞋运动鞋", "https://item.taobao.com/item.htm?id=2", "灰黑;43", "1", "￥33.70", "￥33.70", "￥0.00")
        )
        val xlsx = buildXlsx(rows, sharedStrings = false)

        val result = OrderCsvParser.parse(xlsx)

        assertEquals("XLSX", result.encoding)
        assertEquals(2, result.rows.size)
        val first = result.rows[0]
        assertEquals("女装 摇粒绒开衫 米白色", first.title)
        assertEquals(19900L, first.unitPriceFen)
        assertEquals(Categories.TOP, first.categoryGuess)
        assertEquals("淘宝", first.platform)
        assertNotNull(first.purchasedAt)
        assertEquals("商品名称", result.mappedColumns["title"])
        assertEquals("订单提交时间", result.mappedColumns["date"])
        assertTrue(result.rows[1].orderClosed)
    }

    @Test
    fun parsesXlsxWithSharedStringsAndNumericQuantityCells() {
        val rows = listOf(
            listOf("订单号", "订单提交时间", "订单状态", "店铺名称", "商品名称", "商品链接", "型号款式", "商品数量", "商品金额", "实付金额", "运费"),
            listOf("9001", "2026-10-01 08:00:00", "交易成功", "某店", "男士纯棉短袖T恤", "https://item.taobao.com/item.htm?id=9", "黑色;XL", "2", "39.90", "79.80", "0.00")
        )
        val xlsx = buildXlsx(rows, sharedStrings = true)

        val result = OrderCsvParser.parse(xlsx)

        assertEquals("XLSX", result.encoding)
        val row = result.rows.single()
        assertEquals("男士纯棉短袖T恤", row.title)
        assertEquals(2, row.quantity)
        assertEquals(3990L, row.unitPriceFen)
        assertNotNull(row.purchasedAt)
        assertEquals(Categories.TOP, row.categoryGuess)
    }

    @Test
    fun rejectsLegacyXlsWithActionableMessage() {
        val ole2 = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0, 0, 0, 0)
        try {
            OrderCsvParser.parse(ole2)
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains(".xls"))
            assertTrue(e.message!!.contains(".xlsx"))
        }
    }

    @Test
    fun conservativeCategoryRulesDoNotMistakeSnacksOrPhoneCasesForClothing() {
        assertNull(OrderCsvParser.guessCategory("三只松鼠_麻辣零食大礼包 整箱 包邮"))
        assertNull(OrderCsvParser.guessCategory("适用2026款华为matepad11.5s保护套pro11寸全包防摔"))
        assertNull(OrderCsvParser.guessCategory("晾袜子衣架多夹子多功能圆盘家用晒挂架内衣内裤"))
        assertNull(OrderCsvParser.guessCategory("旅行洗漱杯便携出差洗漱用品神器套装"))
        assertEquals(Categories.TOP, OrderCsvParser.guessCategory("抹茶色针织开衫 包邮"))
        assertEquals(Categories.ACCESSORY, OrderCsvParser.guessCategory("双肩包男大容量运动旅行背包电脑书包"))
        assertEquals(Categories.TOP, OrderCsvParser.guessCategory("秋冬款 英雄联盟长袖夜光T恤 圆领内衣纯棉男"))
        assertEquals("京东", OrderCsvParser.inferPlatform("https://item.jd.com/10080539602940.html"))
        assertEquals("天猫", OrderCsvParser.inferPlatform("https://detail.tmall.com/item.htm?id=1"))
        assertNull(OrderCsvParser.inferPlatform("https://example.test/item"))
    }

    @Test
    fun repositorySyntheticSampleFilesParseAsDocumented() {
        val dir = listOf(java.io.File("../samples/order-import"), java.io.File("samples/order-import"))
            .firstOrNull { it.isDirectory } ?: return

        val taobaoCsv = OrderCsvParser.parse(java.io.File(dir, "taobao-orders-sample.csv").readBytes())
        assertEquals(6, taobaoCsv.rows.size)
        assertEquals(1, taobaoCsv.duplicateRows)
        assertEquals(1, taobaoCsv.rows.count { it.categoryGuess == null })
        assertEquals(1, taobaoCsv.rows.count { it.orderClosed })
        assertEquals(4, taobaoCsv.rows.count { OrderCsvParser.isDefaultSelected(it, false) })
        assertTrue(taobaoCsv.rows.all { it.platform == "淘宝" })

        val taobaoXlsx = OrderCsvParser.parse(java.io.File(dir, "taobao-orders-sample.xlsx").readBytes())
        assertEquals("XLSX", taobaoXlsx.encoding)
        assertEquals(6, taobaoXlsx.rows.size)
        assertEquals(1, taobaoXlsx.duplicateRows)
        assertEquals(4, taobaoXlsx.rows.count { OrderCsvParser.isDefaultSelected(it, false) })
        assertEquals(taobaoCsv.rows.map { it.fingerprint }, taobaoXlsx.rows.map { it.fingerprint })
        assertEquals(taobaoCsv.rows.map { it.unitPriceFen }, taobaoXlsx.rows.map { it.unitPriceFen })

        val jd = OrderCsvParser.parse(java.io.File(dir, "jd-orders-sample.csv").readBytes())
        assertEquals(3, jd.rows.size)
        assertEquals(1, jd.rows.count { OrderCsvParser.isDefaultSelected(it, false) })
        val coat = jd.rows.first()
        assertEquals(29900L, coat.unitPriceFen)
        assertEquals("京东", coat.platform)
        assertEquals(Categories.OUTERWEAR, coat.categoryGuess)
        assertTrue(jd.rows[1].orderClosed)
        assertNull(jd.rows[2].categoryGuess)
        val notes = OrderCsvParser.buildNotes(coat)
        assertFalse(notes.contains("示例买家"))
        assertFalse(notes.contains("示例地址"))
    }

    @Test
    fun extractsSizeFromSpecAndOnlyExplicitTitleMentions() {
        assertEquals("M", OrderCsvParser.extractSize("米白色 M", "女装 摇粒绒开衫"))
        assertEquals("XL", OrderCsvParser.extractSize("黑色 XL", null))
        assertEquals("2XL", OrderCsvParser.extractSize("黑色2XL", null))
        assertEquals("43", OrderCsvParser.extractSize("灰黑;43", "特步男鞋"))
        assertEquals("42.5", OrderCsvParser.extractSize("黑/大红/安踏白;42.5", null))
        assertEquals("90cm", OrderCsvParser.extractSize("萌小鹿 90cm", null))
        assertEquals("110cm", OrderCsvParser.extractSize("黑/灰 110cm", null))
        assertEquals("30", OrderCsvParser.extractSize("能量红 30码", null))
        assertEquals("均码", OrderCsvParser.extractSize("均码", null))
        assertEquals("XL", OrderCsvParser.extractSize(null, "男士保暖外套 XL码"))
        assertNull(OrderCsvParser.extractSize("黑色", "2026新款"))
        assertNull(OrderCsvParser.extractSize("颜色分类：黑色", null))
        assertNull(OrderCsvParser.extractSize(null, "2026新款女士风衣"))
    }

    @Test
    fun demoOrderFilesProduceACompleteShowcaseWardrobe() {
        val dir = listOf(java.io.File("../samples/order-import"), java.io.File("samples/order-import"))
            .firstOrNull { it.isDirectory } ?: return
        val men = OrderCsvParser.parse(java.io.File(dir, "demo-menswear-orders.csv").readBytes())
        val women = OrderCsvParser.parse(java.io.File(dir, "demo-womenswear-orders.xlsx").readBytes())
        val kids = OrderCsvParser.parse(java.io.File(dir, "demo-kids-orders.csv").readBytes())

        assertEquals(13, men.rows.size)
        assertEquals("UTF-8", men.encoding)
        assertEquals(13, women.rows.size)
        assertEquals("XLSX", women.encoding)
        assertEquals(4, kids.rows.size)
        val all = men.rows + women.rows + kids.rows
        assertEquals(30, all.size)
        assertTrue("all demo items should be classified as clothing", all.all { it.categoryGuess != null })
        assertTrue("demo orders should all be preselected", all.all { OrderCsvParser.isDefaultSelected(it, false) })
        assertTrue("demo orders should carry a public image url", all.all { it.imageUrl?.startsWith("https://") == true })
        assertTrue("demo orders come from JD product links", all.all { it.platform == "京东" })
        assertTrue("demo orders should have a deterministic size from spec", all.all { !it.sizeGuess.isNullOrBlank() })
        assertEquals(30, all.map { it.fingerprint }.distinct().size)
        assertEquals(59900L, men.rows.first().unitPriceFen)
        assertEquals("黑色 XL", men.rows.first().spec)
        assertEquals(Categories.OUTERWEAR, men.rows.first().categoryGuess)
        assertEquals("商品主图链接", men.mappedColumns["imageUrl"])

        val categories = all.groupingBy { it.categoryGuess }.eachCount()
        assertTrue((categories[Categories.TOP] ?: 0) >= 10)
        assertTrue((categories[Categories.OUTERWEAR] ?: 0) >= 8)
        assertTrue((categories[Categories.SHOES] ?: 0) >= 2)
        assertTrue((categories[Categories.BOTTOM] ?: 0) >= 7)
        assertEquals(Categories.OUTERWEAR, all.first { it.title.contains("皮尔卡丹") }.categoryGuess)
        assertEquals(Categories.TOP, all.first { it.title.contains("丝柏舍") }.categoryGuess)
        assertEquals(Categories.TOP, all.first { it.title.contains("回力") }.categoryGuess)
    }

    private fun buildXlsx(rows: List<List<String>>, sharedStrings: Boolean): ByteArray {
        val shared = mutableListOf<String>()
        val sharedIndex = mutableMapOf<String, Int>()
        fun sharedId(value: String): Int = sharedIndex.getOrPut(value) {
            shared += value
            shared.size - 1
        }
        val sheet = StringBuilder()
        sheet.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sheet.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { r, cells ->
            sheet.append("""<row r="${r + 1}">""")
            cells.forEachIndexed { c, value ->
                val ref = columnName(c) + (r + 1)
                val numericQuantity = sharedStrings && r > 0 && c == 7
                when {
                    numericQuantity -> sheet.append("""<c r="$ref"><v>${xmlEscape(value)}</v></c>""")
                    sharedStrings -> sheet.append("""<c r="$ref" t="s"><v>${sharedId(value)}</v></c>""")
                    else -> sheet.append("""<c r="$ref" t="str"><v>${xmlEscape(value)}</v></c>""")
                }
            }
            sheet.append("</row>")
        }
        sheet.append("</sheetData></worksheet>")
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="订单数据" sheetId="1" r:id="rId1"/></sheets></workbook>"""
            )
            put(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>"""
            )
            if (sharedStrings) {
                val sst = buildString {
                    append("""<?xml version="1.0" encoding="UTF-8"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${shared.size}" uniqueCount="${shared.size}">""")
                    shared.forEach { append("<si><t>").append(xmlEscape(it)).append("</t></si>") }
                    append("</sst>")
                }
                put("xl/sharedStrings.xml", sst)
            }
            put("xl/worksheets/sheet1.xml", sheet.toString())
        }
        return out.toByteArray()
    }

    private fun columnName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (true) {
            sb.insert(0, ('A' + n % 26))
            n = n / 26 - 1
            if (n < 0) break
        }
        return sb.toString()
    }

    @Test
    fun normalizesProtocolRelativeJdProductLinksFromRealExports() {
        val csv = "订单号,订单时间,订单状态,店铺名称,商品名称,商品链接,型号款式,数量,实付金额\n" +
            "345259346287,2025-12-17 11:54:38,已完成,示例店铺,宝宝爬爬服,//item.jd.com/10121177952487.html?pcdk=abc,红色 80cm,1,55.86\n"
        val row = OrderCsvParser.parse(csv.toByteArray(Charsets.UTF_8)).rows.single()

        assertEquals("https://item.jd.com/10121177952487.html?pcdk=abc", row.productUrl)
        assertEquals("京东", row.platform)
        assertTrue(OrderCsvParser.buildNotes(row).contains("链接:https://item.jd.com/10121177952487.html?pcdk=abc"))
    }

    private fun xmlEscape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
