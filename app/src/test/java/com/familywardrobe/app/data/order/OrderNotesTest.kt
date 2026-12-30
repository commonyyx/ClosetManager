package com.familywardrobe.app.data.order

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderNotesTest {
    private val notes = "订单指纹:0123456789abcdef0123 · 来源:订单导入 · 平台:京东 · 店铺:示例官方旗舰店 · " +
        "规格:黑色 XL · 订单号:9202600000000000001 · 状态:交易成功 · 链接:https://item.jd.com/10080.html · " +
        "AI补全:0.95 · 待核对:材质"

    @Test
    fun extractsProductLinkAndStructuredFieldsFromNotes() {
        assertEquals("https://item.jd.com/10080.html", OrderNotes.extractLink(notes))
        assertEquals("京东", OrderNotes.field(notes, "平台"))
        assertEquals("示例官方旗舰店", OrderNotes.field(notes, "店铺"))
        assertEquals("黑色 XL", OrderNotes.field(notes, "规格"))
        assertEquals("交易成功", OrderNotes.field(notes, "状态"))
        assertTrue(OrderNotes.isAiEnriched(notes))
        assertFalse(OrderNotes.isAiEligible(notes))
    }

    @Test
    fun eligibilityRequiresAProductLinkAndNoEnrichmentMarker() {
        assertNull(OrderNotes.extractLink("订单指纹:0123456789abcdef0123 · 来源:订单导入"))
        assertFalse(OrderNotes.isAiEligible("订单指纹:0123456789abcdef0123 · 来源:订单导入"))
        assertFalse(OrderNotes.isAiEnriched("订单指纹:0123456789abcdef0123 · 来源:订单导入"))
        val eligible = "订单指纹:0123456789abcdef0123 · 来源:订单导入 · 链接:https://item.example.test/1"
        assertTrue(OrderNotes.isAiEligible(eligible))
        assertEquals("https://item.example.test/1", OrderNotes.extractLink("链接:https://item.example.test/1。"))
        assertTrue(OrderNotes.isAiEligible("AI补全:0.80 · 链接:https://item.example.test/1").not())
    }

    @Test
    fun recognizesProtocolRelativeLinksStoredByJdExports() {
        val legacy = "订单指纹:0123456789abcdef0123 · 来源:订单导入 · 平台:京东 · " +
            "链接://item.jd.com/100177557515.html?pcdk=abc · 状态:已完成"
        assertEquals("https://item.jd.com/100177557515.html?pcdk=abc", OrderNotes.extractLink(legacy))
        assertTrue(OrderNotes.isAiEligible(legacy))
        assertEquals(
            "https://item.jd.com/100177557515.html?pcdk=abc",
            OrderNotes.normalizeProductUrl(" //item.jd.com/100177557515.html?pcdk=abc ")
        )
        assertEquals("https://item.jd.com/1.html", OrderNotes.normalizeProductUrl("https://item.jd.com/1.html"))
        assertNull(OrderNotes.normalizeProductUrl("  "))
    }

    @Test
    fun marksAndClearsOffShelfStatusWithoutLosingOtherFragments() {
        val base = "订单指纹:0123456789abcdef0123 · 来源:订单导入 · 平台:京东 · " +
            "链接:https://item.jd.com/10080.html · AI补全:0.95"
        val marked = OrderNotes.withOffShelf(base, true)!!
        assertTrue(marked.startsWith(base))
        assertEquals("已下架", OrderNotes.field(marked, "商品状态"))
        assertTrue(OrderNotes.isOffShelf(marked))
        assertEquals(marked, OrderNotes.withOffShelf(marked, true))
        assertEquals(base, OrderNotes.withOffShelf(marked, false))
        assertFalse(OrderNotes.isOffShelf(base))
        assertNull(OrderNotes.withOffShelf(null, false))
        assertEquals("商品状态:已下架", OrderNotes.withOffShelf(null, true))
        assertEquals("订单指纹:abc", OrderNotes.withOffShelf("订单指纹:abc · 商品状态:已下架", false))
        assertTrue(OrderNotes.withOffShelf("商品状态:已下架 · 订单指纹:abc", false)!!.contains("订单指纹:abc"))
    }
}
