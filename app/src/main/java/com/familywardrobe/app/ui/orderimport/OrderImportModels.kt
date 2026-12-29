package com.familywardrobe.app.ui.orderimport

import com.familywardrobe.app.data.order.ParsedOrderRow

data class OrderImportRowUi(
    val row: ParsedOrderRow,
    val alreadyImported: Boolean,
    val selected: Boolean
) {
    val key: String get() = "row-${row.index}-${row.fingerprint}"
}

data class OrderImportState(
    val fileName: String? = null,
    val parsing: Boolean = false,
    val parseError: String? = null,
    val rows: List<OrderImportRowUi> = emptyList(),
    val headers: List<String> = emptyList(),
    val mappedColumns: Map<String, String> = emptyMap(),
    val totalDataRows: Int = 0,
    val duplicateRows: Int = 0,
    val invalidRows: Int = 0,
    val blankRows: Int = 0,
    val warnings: List<String> = emptyList(),
    val encoding: String? = null,
    val memberId: String? = null,
    val importing: Boolean = false,
    val progress: String? = null,
    val importedCount: Int = 0,
    val failedCount: Int = 0,
    val imageFailedCount: Int = 0,
    val done: Boolean = false,
    val message: String? = null
) {
    val selectableCount: Int get() = rows.count { !it.alreadyImported }
    val selectedCount: Int get() = rows.count { it.selected && !it.alreadyImported }
    val alreadyImportedCount: Int get() = rows.count { it.alreadyImported }
    val likelyWardrobeCount: Int get() = rows.count { it.row.categoryGuess != null }
    val closedOrderCount: Int get() = rows.count { it.row.orderClosed }
    val nonClothingCount: Int get() = rows.count { it.row.categoryGuess == null }
}
