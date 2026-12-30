package com.familywardrobe.app.domain.wardrobe

import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.domain.outfit.currentSeason

/**
 * Everything the home "衣橱概览" card shows. Built from the items in the current
 * member scope (all active members, or the selected member).
 */
data class OverviewSummary(
    val totalItems: Int = 0,
    val memberCount: Int = 0,
    val idleCount: Int = 0,
    val categoryCounts: Map<String, Int> = emptyMap(),
    val seasonCode: String = "",
    val seasonCount: Int = 0,
    val topColors: List<Pair<String, Int>> = emptyList(),
    val brandCount: Int = 0,
    val topBrands: List<Pair<String, Int>> = emptyList(),
    val wornItemCount: Int = 0,
    val wearCountTotal: Int = 0
)

/**
 * True when an item can be worn in [season]: tagged with that season, all-season,
 * or no season tag at all (unknown is not excluded, matching the outfit/insight rules).
 */
fun isSeasonSuitable(seasonsJson: String?, season: String): Boolean {
    val seasons = parseStringList(seasonsJson)
    return seasons.isEmpty() || season in seasons || Seasons.ALL_SEASON in seasons
}

fun buildOverviewSummary(
    members: List<MemberEntity>,
    items: List<ItemEntity>,
    idleCount: Int,
    epochDay: Long,
    topColorLimit: Int = 4,
    topBrandLimit: Int = 3
): OverviewSummary {
    val season = currentSeason(epochDay)
    val colorCounts = items.asSequence()
        .flatMap { parseStringList(it.colorsJson).asSequence() }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .groupingBy { it }
        .eachCount()
    val brandCounts = items.asSequence()
        .mapNotNull { item -> item.brand?.trim()?.takeIf { it.isNotEmpty() } }
        .groupingBy { it }
        .eachCount()
    return OverviewSummary(
        totalItems = items.size,
        memberCount = members.size,
        idleCount = idleCount,
        categoryCounts = items.groupingBy { it.category?.takeIf { code -> code.isNotBlank() } ?: Categories.OTHER }.eachCount(),
        seasonCode = season,
        seasonCount = items.count { isSeasonSuitable(it.seasonsJson, season) },
        topColors = colorCounts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(topColorLimit)
            .map { it.key to it.value },
        brandCount = brandCounts.size,
        topBrands = brandCounts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(topBrandLimit)
            .map { it.key to it.value },
        wornItemCount = items.count { it.wearCount > 0 },
        wearCountTotal = items.sumOf { it.wearCount }
    )
}
