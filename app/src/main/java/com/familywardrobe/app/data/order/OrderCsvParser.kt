package com.familywardrobe.app.data.order

import com.familywardrobe.app.domain.model.Categories
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneId

data class ParsedOrderRow(
    val index: Int,
    val fingerprint: String,
    val title: String,
    val orderId: String?,
    val subOrderId: String?,
    val unitPriceFen: Long?,
    val quantity: Int,
    val purchasedAt: Long?,
    val imageUrl: String?,
    val productUrl: String?,
    val shop: String?,
    val spec: String?,
    val status: String?,
    val platform: String?,
    val categoryGuess: String?,
    val orderClosed: Boolean = false,
    val sizeGuess: String? = null
)

data class OrderCsvParseResult(
    val rows: List<ParsedOrderRow>,
    val headers: List<String>,
    val mappedColumns: Map<String, String>,
    val totalDataRows: Int,
    val duplicateRows: Int,
    val blankRows: Int,
    val invalidRows: Int,
    val warnings: List<String>,
    val encoding: String
)

/**
 * Local-only parser for e-commerce buyer order exports (CSV or .xlsx, e.g. Taobao/Tmall buyer
 * order exports). Only the first worksheet of an .xlsx is read.
 *
 * Only columns needed for wardrobe import are read: the parser never copies recipient name,
 * phone, address, payment account or other privacy columns into the app data.
 */
object OrderCsvParser {
    private val titleAliases = listOf("商品名称", "商品标题", "宝贝标题", "商品名", "快照商品名称", "商品快照名称", "标题")
    // 单价类列优先（按件价格）；没有单价列时使用商品金额，再退到实付/总价。
    // 注意淘宝订单导出里「商品金额」是单件金额，「实付金额」是整笔实付（数量×商品金额）。
    private val priceAliases = listOf(
        "单价", "商品单价", "成交单价", "商品金额", "订单实付款", "实付款", "实付金额", "价格", "商品价格", "总价"
    )
    private val quantityAliases = listOf("数量", "购买数量", "商品数量")
    private val dateAliases = listOf(
        "下单日期", "下单时间", "订单创建时间", "创建时间", "订单提交时间", "提交时间", "成交时间", "订单日期", "日期", "时间"
    )
    private val imageAliases = listOf("商品主图链接", "商品主图", "主图链接", "商品图片", "商品图片链接", "图片链接")
    private val productUrlAliases = listOf("商品链接", "宝贝链接", "商品详情链接", "商品URL", "商品地址")
    private val orderIdAliases = listOf("订单编号", "订单号", "主订单编号", "交易订单号")
    private val subOrderIdAliases = listOf("子订单编号", "子订单号", "子订单ID", "订单明细编号")
    private val shopAliases = listOf("店铺名称", "店铺", "商家名称", "卖家名称", "店铺名")
    private val specAliases = listOf("商品颜色分类名称", "颜色分类名称", "颜色分类", "商品规格", "规格", "SKU信息", "SKU", "型号款式", "款式")
    private val statusAliases = listOf("订单交易状态", "交易状态", "订单状态", "商品退款状态", "退款状态")
    private val platformAliases = listOf("平台", "来源平台", "电商平台", "渠道")

    private val headerNormalize = Regex("""[\s\uFEFF]+""")
    private val whitespace = Regex("""\s+""")
    private val priceRegex = Regex("""\d+(?:\.\d+)?""")
    private val quantityRegex = Regex("""\d+""")
    private val dateRegex = Regex("""(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})日?(?:[ T](\d{1,2}):(\d{2})(?::(\d{2}))?)?""")
    private val fingerprintRegex = Regex("""订单指纹:([0-9a-f]{20})""")
    private val whitespaceAny = Regex("""\s+""")
    private val sizeTokenRegex = Regex(
        """(?<![A-Za-z0-9])(6XL|5XL|4XL|3XL|2XL|XXXL|XXL|XL|XS|S|M|L)(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE
    )
    private val cmSizeRegex = Regex("""(\d{2,3}(?:\.\d)?)\s*cm""", RegexOption.IGNORE_CASE)
    private val trailingNumericSizeRegex = Regex("""(?:^|[;；,，/、\s])(\d{2,3}(?:\.5)?)(?:\s*(?:码|号))?\s*$""")
    private val titleNumericSizeRegex = Regex("""(?<![A-Za-z0-9])(\d{2,3}(?:\.5)?)\s*(?:码|号)(?![A-Za-z0-9])""")

    /**
     * Non-clothing signals that would otherwise collide with wardrobe keywords
     * (包/套装/内衣/鞋...). Kept deliberately narrow: generic marketing words such as 包邮 or
     * colour names such as 抹茶色 must not exclude real clothing.
     */
    private val nonClothingKeywords = listOf(
        "衣架", "晾袜子", "鞋架", "鞋柜", "洗鞋", "烘鞋", "擦鞋", "鞋垫", "鞋带", "洗衣袋", "洗衣",
        "手机壳", "手机", "保护套", "贴膜", "数据线", "充电宝", "移动电源", "硬盘", "内存", "显卡", "耳机", "耳麦",
        "麦克风", "鼠标", "键盘", "路由器", "平板", "显示器", "相机", "镜头", "充电器", "电池",
        "话费", "流量", "充值", "点卡", "代练", "会员", "考研", "教材", "教程", "图书", "真题", "试卷", "词典",
        "读物", "零食", "辣条", "食品", "饮料", "啤酒", "红酒", "葡萄酒", "茶叶", "薄荷茶", "花茶", "酸辣粉",
        "方便面", "锅盔", "锅巴", "豌豆", "调料", "香醋", "避孕套", "安全套", "香水", "面膜", "护肤", "洗发",
        "沐浴", "洁面", "牙膏", "牙刷", "洗漱", "餐巾", "抽纸", "纸巾", "湿巾", "眼罩", "耳塞", "眼镜", "水杯",
        "杯子", "太空杯", "保温杯", "瑜伽垫", "雨伞", "锅", "理发器", "电推剪", "印章", "印泥", "橡皮章", "钥匙扣",
        "logo", "商标", "地图", "挂图", "装饰画", "床垫", "被子", "枕头", "四件套", "床单", "窗帘", "地毯", "宠物",
        "猫粮", "狗粮", "猫砂", "抓周", "道具", "酒店", "宾馆", "旅舍", "民宿", "床位", "门票", "机票", "火车票"
    )
    private val bagKeywords = listOf("双肩包", "背包", "书包", "斜挎包", "单肩包", "手提包", "钱包", "腰包", "旅行包", "登山包", "电脑包", "公文包")
    private val closedStatusKeywords = listOf("关闭", "取消", "退款成功", "退款完成", "未付款", "等待付款")

    fun parse(bytes: ByteArray): OrderCsvParseResult {
        require(bytes.isNotEmpty()) { "文件为空" }
        val (rawRows, encoding) = when {
            isZip(bytes) -> OrderXlsxReader.readRows(bytes) to "XLSX"
            isOle2(bytes) -> throw IllegalArgumentException("检测到旧版 .xls 格式，请在 Excel/WPS 中另存为 .xlsx 或 CSV 后再导入")
            else -> {
                val (text, charset) = decode(bytes)
                parseCsv(text) to charset
            }
        }
        val nonEmptyRows = rawRows.filter { row -> row.any { it.isNotBlank() } }
        require(nonEmptyRows.isNotEmpty()) { "文件没有数据" }
        val headerIndex = nonEmptyRows.indexOfFirst(::looksLikeHeader).let { if (it >= 0) it else 0 }
        val headers = nonEmptyRows[headerIndex].map { it.trim().removePrefix("\uFEFF") }
        val dataRows = nonEmptyRows.drop(headerIndex + 1)
        val columns = mapColumns(headers)
        val titleIndex = columns["title"] ?: throw IllegalArgumentException(
            "未找到商品名称列。需要包含“商品名称”“商品标题”“宝贝标题”或“快照商品名称”等列；当前表头：${
                headers.take(12).joinToString("、") { it.take(16) }
            }"
        )
        val warnings = mutableListOf<String>()
        if (headerIndex > 0) warnings += "已跳过表头前的 $headerIndex 行说明/空行"
        if (columns["price"] == null) warnings += "未找到单价列，导入时将不包含价格"
        if (columns["date"] == null) warnings += "未找到下单日期列，导入时将不包含购买时间"
        if (columns["imageUrl"] == null) warnings += "未找到商品主图链接列：将尝试从商品链接取主图，淘宝/天猫等需登录页面通常无法获取"

        val seen = mutableSetOf<String>()
        val rows = mutableListOf<ParsedOrderRow>()
        var blankRows = 0
        var invalidRows = 0
        var duplicateRows = 0
        for (row in dataRows) {
            if (row.all { it.isBlank() }) {
                blankRows++
                continue
            }
            val title = cell(row, titleIndex)?.let { whitespace.replace(it, " ").trim() }.orEmpty()
            if (title.isBlank()) {
                invalidRows++
                continue
            }
            val orderId = cell(row, columns["orderId"])
            val subOrderId = cell(row, columns["subOrderId"])
            val priceFen = parsePriceFen(cell(row, columns["price"]))
            val quantity = parseQuantity(cell(row, columns["quantity"]))
            val purchasedAt = parseDate(cell(row, columns["date"]))
            val rawProductUrl = cell(row, columns["productUrl"])
            val productUrl = OrderNotes.normalizeProductUrl(rawProductUrl)
            // Fingerprint keeps using the raw cell so items imported before normalization still dedupe.
            val fingerprint = fingerprint(orderId, subOrderId, rawProductUrl, title, priceFen, purchasedAt)
            if (!seen.add(fingerprint)) {
                duplicateRows++
                continue
            }
            rows += ParsedOrderRow(
                index = rows.size + 1,
                fingerprint = fingerprint,
                title = title,
                orderId = orderId,
                subOrderId = subOrderId,
                unitPriceFen = priceFen,
                quantity = quantity,
                purchasedAt = purchasedAt,
                imageUrl = OrderNotes.normalizeProductUrl(cell(row, columns["imageUrl"])),
                productUrl = productUrl,
                shop = cell(row, columns["shop"]),
                spec = cell(row, columns["spec"]),
                status = cell(row, columns["status"]),
                platform = cell(row, columns["platform"]) ?: inferPlatform(productUrl),
                categoryGuess = guessCategory(title),
                orderClosed = isClosedStatus(cell(row, columns["status"])),
                sizeGuess = extractSize(cell(row, columns["spec"]), title)
            )
        }
        if (rows.isEmpty()) throw IllegalArgumentException("文件中没有可导入的有效商品行")
        if (duplicateRows > 0) warnings += "文件内重复订单明细 $duplicateRows 行已忽略"
        if (invalidRows > 0) warnings += "缺少商品名称的行 $invalidRows 行已忽略"
        return OrderCsvParseResult(
            rows = rows,
            headers = headers,
            mappedColumns = columns.mapValues { (_, idx) -> headers.getOrNull(idx).orEmpty() },
            totalDataRows = dataRows.size,
            duplicateRows = duplicateRows,
            blankRows = blankRows,
            invalidRows = invalidRows,
            warnings = warnings,
            encoding = encoding
        )
    }

    fun extractFingerprint(notes: String?): String? =
        notes?.let { fingerprintRegex.find(it)?.groupValues?.getOrNull(1) }

    /** Only likely clothing rows from completed orders are preselected; everything else needs a manual tick. */
    fun isDefaultSelected(row: ParsedOrderRow, alreadyImported: Boolean): Boolean =
        !alreadyImported && !row.orderClosed && row.categoryGuess != null

    /**
     * Deterministic first pass for size from the order's spec/model column, then a cautious title
     * fallback (only explicit "XL码"/"90cm"-style mentions). Returns null rather than guessing.
     */
    fun extractSize(spec: String?, title: String?): String? {
        val s = spec?.trim().orEmpty()
        if (s.isNotEmpty()) {
            if (s.contains("均码") || s.equals("free", ignoreCase = true) || s.equals("free size", ignoreCase = true)) return "均码"
            sizeTokenRegex.findAll(s).lastOrNull()?.let { return it.value.uppercase() }
            cmSizeRegex.find(s)?.let { return it.groupValues[1] + "cm" }
            trailingNumericSizeRegex.find(s)?.let { match ->
                val value = match.groupValues[1]
                val number = value.toDoubleOrNull()
                if (number != null && number >= 20.0 && number <= 60.0) return value
            }
        }
        val t = title?.trim().orEmpty()
        if (t.isNotEmpty()) {
            cmSizeRegex.find(t)?.let { return it.groupValues[1] + "cm" }
            val explicit = titleNumericSizeRegex.findAll(t).map { it.groupValues[1] }.lastOrNull { v ->
                val n = v.toDoubleOrNull()
                n != null && n >= 20.0 && n <= 60.0
            }
            if (explicit != null) return explicit
            // 标题里的字母尺码只在紧跟“码/号”时采用，避免把颜色/型号中的单个字母当尺码。
            val explicitLetter = Regex("""(?<![A-Za-z0-9])(6XL|5XL|4XL|3XL|2XL|XXXL|XXL|XL|XS|S|M|L)\s*(?:码|号)(?![A-Za-z0-9])""")
                .findAll(t).lastOrNull()
            if (explicitLetter != null) return explicitLetter.groupValues[1].uppercase()
        }
        return null
    }

    fun buildNotes(row: ParsedOrderRow): String {
        val parts = mutableListOf("订单指纹:${row.fingerprint}", "来源:订单导入")
        row.platform?.let { parts += "平台:$it" }
        row.shop?.let { parts += "店铺:$it" }
        if (row.quantity > 1) parts += "数量:${row.quantity}"
        row.spec?.let { parts += "规格:$it" }
        row.orderId?.let { parts += "订单号:$it" }
        row.subOrderId?.let { parts += "子订单:$it" }
        row.status?.let { parts += "状态:$it" }
        row.productUrl?.let { parts += "链接:$it" }
        return parts.joinToString(" · ").take(500)
    }

    fun guessCategory(title: String): String? {
        val t = whitespaceAny.replace(title.lowercase(), "")
        if (nonClothingKeywords.any { t.contains(it) }) return null
        return when {
            listOf("睡衣", "家居服", "浴袍").any { t.contains(it) } -> Categories.OTHER
            listOf("鞋", "靴", "拖鞋", "凉鞋").any { t.contains(it) } -> Categories.SHOES
            listOf("连衣裙", "旗袍", "婚纱", "西服", "西装").any { t.contains(it) } -> Categories.DRESS
            // 强外套词先于"上衣/卫衣"等：如"夹克男…运动上衣"仍是外套；纯"外套"一词留给后置，
            // 避免"卫衣连帽外套"被抢成外套。
            listOf("羽绒服", "棉服", "棉衣", "大衣", "风衣", "夹克", "冲锋衣", "派克服", "皮衣", "马甲", "运动服", "正装").any { t.contains(it) } -> Categories.OUTERWEAR
            listOf("t恤", "恤", "衬衫", "衬衣", "卫衣", "毛衣", "针织", "开衫", "打底", "背心", "吊带", "上衣").any { t.contains(it) } -> Categories.TOP
            listOf("内裤", "秋衣", "秋裤", "内衣", "文胸").any { t.contains(it) } -> Categories.OTHER
            listOf("半身裙", "裙裤", "短裤", "裤", "裙").any { t.contains(it) } -> Categories.BOTTOM
            listOf("外套").any { t.contains(it) } -> Categories.OUTERWEAR
            listOf("帽子", "帽", "围巾", "腰带", "领带", "手套", "袜子", "袜", "皮带").any { t.contains(it) } -> Categories.ACCESSORY
            bagKeywords.any { t.contains(it) } -> Categories.ACCESSORY
            else -> null
        }
    }

    /** Taobao/Tmall buyer exports use `交易关闭` for cancelled orders; treat them as closed. */
    fun isClosedStatus(status: String?): Boolean {
        val s = status?.trim().orEmpty()
        if (s.isEmpty()) return false
        return closedStatusKeywords.any { s.contains(it) }
    }

    /** Infers the platform from a product link when the export has no platform column. */
    fun inferPlatform(url: String?): String? {
        val host = runCatching { java.net.URI(url ?: return null).host?.lowercase() }.getOrNull() ?: return null
        return when {
            host.endsWith("taobao.com") || host.endsWith("tb.cn") -> "淘宝"
            host.endsWith("tmall.com") -> "天猫"
            host.endsWith("jd.com") || host.endsWith("3.cn") -> "京东"
            host.endsWith("pinduoduo.com") || host.endsWith("yangkeduo.com") -> "拼多多"
            host.endsWith("1688.com") -> "1688"
            host.endsWith("douyin.com") || host.endsWith("jinritemai.com") -> "抖音"
            host.endsWith("vip.com") -> "唯品会"
            host.endsWith("xiaohongshu.com") -> "小红书"
            host.endsWith("suning.com") -> "苏宁"
            else -> null
        }
    }

    fun parsePriceFen(raw: String?): Long? {
        val cleaned = raw?.trim()?.replace(",", "")?.replace("，", "").orEmpty()
        if (cleaned.isEmpty()) return null
        val number = priceRegex.find(cleaned)?.value?.toBigDecimalOrNull() ?: return null
        if (number < BigDecimal.ZERO) return null
        return runCatching {
            number.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }.getOrNull()
    }

    fun parseDate(raw: String?): Long? {
        val m = dateRegex.find(raw?.trim().orEmpty()) ?: return null
        val g = m.groupValues
        return runCatching {
            LocalDateTime.of(
                g[1].toInt(),
                g[2].toInt(),
                g[3].toInt(),
                g[4].takeIf { it.isNotEmpty() }?.toInt() ?: 0,
                g[5].takeIf { it.isNotEmpty() }?.toInt() ?: 0,
                g[6].takeIf { it.isNotEmpty() }?.toInt() ?: 0
            ).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
    }

    fun fingerprint(
        orderId: String?,
        subOrderId: String?,
        productUrl: String?,
        title: String,
        priceFen: Long?,
        purchasedAt: Long?
    ): String {
        val base = when {
            !orderId.isNullOrBlank() && !subOrderId.isNullOrBlank() -> "order:$orderId|$subOrderId"
            !orderId.isNullOrBlank() -> "order:$orderId|${title.trim()}|$priceFen|${purchasedAt ?: ""}"
            !productUrl.isNullOrBlank() -> "url:${productUrl.trim()}|${purchasedAt ?: ""}|${priceFen ?: ""}"
            else -> "row:${title.trim()}|${purchasedAt ?: ""}|${priceFen ?: ""}"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(base.toByteArray())
        return digest.take(10).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    private fun parseQuantity(raw: String?): Int {
        val n = quantityRegex.find(raw.orEmpty())?.value?.toIntOrNull() ?: 1
        return n.coerceIn(1, 9999)
    }

    private fun mapColumns(headers: List<String>): Map<String, Int> {
        val normalized = headers.map { normalizeHeader(it) }
        fun find(aliases: List<String>): Int? {
            for (alias in aliases) {
                val target = normalizeHeader(alias)
                val exact = normalized.indexOfFirst { it == target }
                if (exact >= 0) return exact
            }
            for (alias in aliases) {
                val target = normalizeHeader(alias)
                val partial = normalized.indexOfFirst { it.contains(target) }
                if (partial >= 0) return partial
            }
            return null
        }
        return buildMap {
            find(titleAliases)?.let { put("title", it) }
            find(priceAliases)?.let { put("price", it) }
            find(quantityAliases)?.let { put("quantity", it) }
            find(dateAliases)?.let { put("date", it) }
            find(imageAliases)?.let { put("imageUrl", it) }
            find(productUrlAliases)?.let { put("productUrl", it) }
            find(orderIdAliases)?.let { put("orderId", it) }
            find(subOrderIdAliases)?.let { put("subOrderId", it) }
            find(shopAliases)?.let { put("shop", it) }
            find(specAliases)?.let { put("spec", it) }
            find(statusAliases)?.let { put("status", it) }
            find(platformAliases)?.let { put("platform", it) }
        }
    }

    private fun looksLikeHeader(row: List<String>): Boolean =
        row.count { it.isNotBlank() } >= 2 &&
            row.any { cell -> titleAliases.any { normalizeHeader(cell).contains(normalizeHeader(it)) } }

    private fun normalizeHeader(value: String): String =
        headerNormalize.replace(value, "").lowercase()

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

    private fun isOle2(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte()

    private fun cell(row: List<String>, index: Int?): String? =
        index?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }

    private fun decode(bytes: ByteArray): Pair<String, String> {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8) to "UTF-8"
        }
        val utf8 = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
                .removePrefix("\uFEFF")
        }.getOrNull()
        if (utf8 != null) return utf8 to "UTF-8"
        return String(bytes, Charset.forName("GB18030")).removePrefix("\uFEFF") to "GB18030"
    }

    private fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun finishRow() {
            row.add(field.toString())
            field.setLength(0)
            rows.add(row.toList())
            row.clear()
        }
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                    } else {
                        inQuotes = false
                        i++
                    }
                } else {
                    field.append(c)
                    i++
                }
            } else {
                when (c) {
                    '"' -> {
                        inQuotes = true
                        i++
                    }
                    ',' -> {
                        row.add(field.toString())
                        field.setLength(0)
                        i++
                    }
                    '\r' -> {
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        finishRow()
                        i++
                    }
                    '\n' -> {
                        finishRow()
                        i++
                    }
                    else -> {
                        field.append(c)
                        i++
                    }
                }
            }
        }
        if (field.isNotEmpty() || row.isNotEmpty()) finishRow()
        return rows
    }
}
