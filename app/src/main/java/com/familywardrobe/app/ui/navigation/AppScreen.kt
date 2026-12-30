package com.familywardrobe.app.ui.navigation

sealed interface AppScreen {
    data object Home : AppScreen
    data class MemberForm(val memberId: String? = null) : AppScreen
    data object MemberList : AppScreen
    data class MemberDetail(val memberId: String) : AppScreen
    data class ItemForm(val itemId: String? = null, val memberId: String? = null) : AppScreen
    data class ItemDetail(val itemId: String) : AppScreen
    /** In-app browser used to pick a product photo when the store page needs login/verification. */
    data class ProductImage(val itemId: String, val url: String) : AppScreen
    data class Wardrobe(
        val title: String = "全部衣物",
        val memberId: String? = null,
        val category: String? = null,
        val notWornForDays: Int? = null,
        val onlyItemIds: List<String>? = null,
        /** Only items suitable for this season (tagged with it, all-season, or untagged). */
        val season: String? = null
    ) : AppScreen
    data object Settings : AppScreen
    data object AiSettings : AppScreen
    data object Weather : AppScreen
    data object OrderImport : AppScreen
}
