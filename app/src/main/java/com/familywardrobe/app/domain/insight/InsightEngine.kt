package com.familywardrobe.app.domain.insight

import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.domain.outfit.currentSeason
import com.familywardrobe.app.domain.outfit.targetWarmthForEpochDay
import kotlin.math.abs

data class Insight(
    val id: String,
    val rule: String,
    val title: String,
    val summary: String,
    val detail: String,
    val itemIds: List<String>,
    val memberId: String? = null,
    val category: String? = null
)

/**
 * All numbers and suggestions here are deterministic consequences of the local database.
 * Suggestions describe structure and options; they never judge the owner or claim certainty.
 */
class InsightEngine {
    fun generate(
        members: List<MemberEntity>,
        items: List<ItemEntity>,
        nowMillis: Long,
        epochDay: Long,
        targetWarmth: Int? = null
    ): List<Insight> {
        val activeMembers = members.filter { it.archivedAt == null }
        val memberIds = activeMembers.map { it.id }.toSet()
        val wardrobe = items.filter { it.memberId in memberIds && it.status in ItemStatus.inWardrobe }
        if (wardrobe.isEmpty()) return emptyList()
        val target = (targetWarmth ?: targetWarmthForEpochDay(epochDay)).coerceIn(1, 5)
        val season = currentSeason(epochDay)
        val result = mutableListOf<Insight>()

        val idle = wardrobe.filter { item ->
            val last = item.lastWornAt
            if (last != null) nowMillis - last >= 30L * DAY
            else nowMillis - item.createdAt >= 30L * DAY
        }
        if (idle.isNotEmpty()) {
            result += Insight(
                id = "idle-30",
                rule = "IDLE_30",
                title = "${idle.size} 件衣服 30 天没穿了",
                summary = "换季收起来、忘了穿，或者只是最近不合适。点开看看有没有想重新穿上的。",
                detail = "统计范围：有效衣橱里的衣物中，上次穿着在 30 天以前，或从未穿过且入库已超过 30 天。",
                itemIds = idle.map { it.id }
            )
        }

        val old = wardrobe.filter { item ->
            val basis = item.purchasedAt ?: item.createdAt
            val age = nowMillis - basis
            val last = item.lastWornAt
            age >= THREE_YEARS && (last == null || nowMillis - last >= YEAR || item.wearCount <= 2)
        }
        if (old.isNotEmpty()) {
            result += Insight(
                id = "old-update",
                rule = "OLD_UPDATE",
                title = "${old.size} 件旧衣可以想想去留",
                summary = "有些衣服已经陪伴很久，但最近穿得少了，可以考虑继续穿、流转或补充替换。",
                detail = "统计范围：购买时间（没有购买时间时按入库时间估算）超过约 3 年，且近一年未穿或穿着不超过 2 次。旧不等于不好，是否更新由你决定。",
                itemIds = old.map { it.id }
            )
        }

        activeMembers.forEach { member ->
            val memberItems = wardrobe.filter { it.memberId == member.id }
            memberItems.groupBy { it.category ?: Categories.OTHER }.forEach { (category, categoryItems) ->
                val withWarmth = categoryItems.filter { it.warmth != null }
                if (category != Categories.OTHER && withWarmth.size >= 3) {
                    val total = withWarmth.size
                    val thick = withWarmth.count { it.warmth!! >= 4 }
                    val thin = withWarmth.count { it.warmth!! <= 2 }
                    if (thick.toDouble() / total >= 0.7 && thin <= 1) {
                        result += Insight(
                            id = "structure-${member.id}-$category-thick",
                            rule = "STRUCTURE",
                            title = "${member.name}的${Categories.label(category)}：厚款偏多",
                            summary = "这个品类里 ${thick}/${total} 件偏厚，薄款只有 ${thin} 件。",
                            detail = "按衣橱现有厚薄分布计算：偏厚（4–5 档）占比不低于 70%，偏薄（1–2 档）不超过 1 件。当前季节参考厚薄为 $target/5，可结合实际天气决定是否补充薄款。",
                            itemIds = categoryItems.map { it.id },
                            memberId = member.id,
                            category = category
                        )
                    } else if (thin.toDouble() / total >= 0.7 && thick <= 1) {
                        result += Insight(
                            id = "structure-${member.id}-$category-thin",
                            rule = "STRUCTURE",
                            title = "${member.name}的${Categories.label(category)}：薄款偏多",
                            summary = "这个品类里 ${thin}/${total} 件偏薄，厚款只有 ${thick} 件。",
                            detail = "按衣橱现有厚薄分布计算：偏薄（1–2 档）占比不低于 70%，偏厚（4–5 档）不超过 1 件。当前季节参考厚薄为 $target/5，可结合实际天气决定是否补充厚款。",
                            itemIds = categoryItems.map { it.id },
                            memberId = member.id,
                            category = category
                        )
                    }
                }
            }

            if (memberItems.size >= 3) {
                val usable = memberItems.filter { item ->
                    val seasons = parseStringList(item.seasonsJson)
                    val seasonOk = season in seasons || Seasons.ALL_SEASON in seasons || seasons.isEmpty()
                    val warmthOk = item.warmth == null || abs(item.warmth - target) <= 1
                    seasonOk && warmthOk
                }
                val hasDress = usable.any { it.category == Categories.DRESS }
                val hasTopBottom = usable.any { it.category == Categories.TOP } && usable.any { it.category == Categories.BOTTOM }
                if (!hasDress && !hasTopBottom) {
                    result += Insight(
                        id = "gap-${member.id}-$season-$target",
                        rule = "SEASON_GAP",
                        title = "${member.name}的当季组合可能不够",
                        summary = "按当前季节和厚薄 $target/5，暂时凑不出一套完整搭配。",
                        detail = "统计范围：当季或四季、厚薄在当前目标 ±1 档内的有效单品。完整组合指一件连衣裙，或一件上装加一件下装；鞋和配饰不是必需条件。",
                        itemIds = memberItems.map { it.id },
                        memberId = member.id
                    )
                }
            }
        }
        return result
    }

    companion object {
        const val DAY = 24L * 60 * 60 * 1000
        const val YEAR = 365L * DAY
        const val THREE_YEARS = 3L * YEAR
    }
}
