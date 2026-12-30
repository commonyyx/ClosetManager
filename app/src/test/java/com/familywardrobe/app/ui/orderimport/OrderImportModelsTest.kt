package com.familywardrobe.app.ui.orderimport

import com.familywardrobe.app.data.order.ParsedOrderRow
import com.familywardrobe.app.domain.model.Categories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderImportModelsTest {
    private fun parsed(index: Int, fingerprint: String) = ParsedOrderRow(
        index = index,
        fingerprint = fingerprint,
        title = "测试衣物 $index",
        orderId = "o$index",
        subOrderId = null,
        unitPriceFen = 1000L,
        quantity = 1,
        purchasedAt = null,
        imageUrl = null,
        productUrl = null,
        shop = null,
        spec = null,
        status = "交易成功",
        platform = "淘宝",
        categoryGuess = Categories.TOP,
        orderClosed = false,
        sizeGuess = null
    )

    @Test
    fun pendingEnrichCountOnlyIncludesActiveMemberItemsThatAreNotEnrichedYet() {
        val activePending = OrderImportRowUi(
            row = parsed(1, "a"),
            alreadyImported = true,
            selected = false,
            enriched = false,
            itemId = "i1",
            enrichable = true
        )
        val archivedMemberPending = OrderImportRowUi(
            row = parsed(2, "b"),
            alreadyImported = true,
            selected = false,
            enriched = false,
            itemId = "i2",
            enrichable = false
        )
        val alreadyEnriched = OrderImportRowUi(
            row = parsed(3, "c"),
            alreadyImported = true,
            selected = false,
            enriched = true,
            itemId = "i3",
            enrichable = true
        )
        val newRow = OrderImportRowUi(
            row = parsed(4, "d"),
            alreadyImported = false,
            selected = true,
            enriched = false
        )
        val state = OrderImportState(rows = listOf(activePending, archivedMemberPending, alreadyEnriched, newRow))

        assertEquals(1, state.pendingEnrichCount)
        assertEquals(1, state.selectedCount)
        assertEquals(3, state.alreadyImportedCount)
        assertEquals(1, state.enrichedRowCount)
    }

    @Test
    fun busyCoversParsingImportingAndEnrichingButNotIdle() {
        val idle = OrderImportState()
        assertTrue(!idle.busy)
        assertTrue(OrderImportState(parsing = true).busy)
        assertTrue(OrderImportState(importing = true).busy)
        assertTrue(OrderImportState(enriching = true).busy)
        assertTrue(OrderImportState(done = true).let { !it.busy })
    }
}
