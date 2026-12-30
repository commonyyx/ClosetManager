package com.familywardrobe.app.data.order

/**
 * Helpers for the structured fragments that order import stores in an item's notes
 * (`平台:京东 · 店铺:xx · 规格:xx · 链接:https://... · AI补全:0.95`).
 */
object OrderNotes {
    const val AI_MARKER = "AI补全"
    const val GOODS_STATUS_LABEL = "商品状态"
    const val OFF_SHELF = "已下架"
    /** Matches `https://...`, `http://...` and protocol-relative `//host/...` product links. */
    private val linkRegex = Regex("""(?:https?:)?//[^\s·]+""")
    private val goodsStatusRegex = Regex("""(?:^|·)\s*商品状态:[^·\n]+""")
    private val trailing = charArrayOf('。', '，', ',', '.', ';', '；', ')', '）', ']', '】', '"', '\'')

    /** First product link in the notes, if any. */
    fun extractLink(notes: String?): String? {
        val raw = notes ?: return null
        val match = linkRegex.find(raw)?.value?.trimEnd(*trailing) ?: return null
        val link = normalizeProductUrl(match) ?: return null
        return link.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
    }

    /**
     * Some real exports (e.g. JD) store protocol-relative links such as `//item.jd.com/123.html`.
     * Normalizing them to https keeps the link fetchable and visible to the AI entry points.
     */
    fun normalizeProductUrl(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (value.startsWith("//")) "https:$value" else value
    }

    fun isAiEnriched(notes: String?): Boolean = notes?.contains(AI_MARKER) == true

    /** Can be sent to AI enrichment: notes carry a product link and it has not been enriched yet. */
    fun isAiEligible(notes: String?): Boolean = extractLink(notes) != null && !isAiEnriched(notes)

    /** True when the product page reported that the item is delisted / no longer available. */
    fun isOffShelf(notes: String?): Boolean = field(notes, GOODS_STATUS_LABEL) == OFF_SHELF

    /**
     * Adds or removes the `商品状态:已下架` fragment, keeping every other note fragment intact.
     * Used by the product-page browser (auto-detected) and by the manual mark action.
     */
    fun withOffShelf(notes: String?, offShelf: Boolean): String? {
        val base = notes?.trim().orEmpty()
        var cleaned = base.replace(goodsStatusRegex, "").trim()
        cleaned = cleaned.replace(Regex("""^\s*·\s*"""), "")
            .replace(Regex("""\s*·\s*$"""), "")
            .replace(Regex("""\s*·\s*·\s*"""), " · ")
            .trim()
            .trim('·')
            .trim()
        return when {
            offShelf -> if (cleaned.isEmpty()) "$GOODS_STATUS_LABEL:$OFF_SHELF" else "$cleaned · $GOODS_STATUS_LABEL:$OFF_SHELF"
            else -> cleaned.ifEmpty { null }
        }
    }

    /** Reads `label:value` from notes, e.g. field(notes, "店铺"). */
    fun field(notes: String?, label: String): String? {
        val raw = notes ?: return null
        val pattern = Regex("""(?:^|·)\s*${Regex.escape(label)}:([^·\n]+)""")
        return pattern.find(raw)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }
}
