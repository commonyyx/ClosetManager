package com.familywardrobe.app.domain.outfit

import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.parseMemberPreferences
import com.familywardrobe.app.domain.model.parseStringList
import kotlin.math.abs

/**
 * Deterministic rule-only outfit selection. It never calls a model and never invents items.
 * The same engine feeds the dashboard, the "换一套" action and the AI `outfit.suggest` tool.
 */
class OutfitEngine {
    private data class Scored(val item: ItemEntity, val score: Int)

    private data class Candidate(
        val core: List<Scored>,
        val extras: List<Scored>,
        val value: Double,
        val itemIds: List<String>
    )

    fun suggest(
        member: MemberEntity,
        items: List<ItemEntity>,
        feedback: List<OutfitFeedbackSignal> = emptyList(),
        nowMillis: Long,
        epochDay: Long,
        weather: OutfitWeatherSnapshot? = null,
        excludedItemIds: Set<String> = emptySet()
    ): OutfitSuggestion? {
        val targetWarmth = (weather?.targetWarmth ?: targetWarmthForEpochDay(epochDay)).coerceIn(1, 5)
        val season = currentSeason(epochDay)
        val candidateItems = items.filter {
            it.memberId == member.id && it.status in ItemStatus.recommendable && it.id !in excludedItemIds
        }
        if (candidateItems.isEmpty()) return null
        val scored = candidateItems.map { Scored(it, scoreItem(it, member, season, targetWarmth, feedback, nowMillis)) }
        val byCategory = scored.groupBy { it.item.category ?: Categories.OTHER }
        fun best(category: String): Scored? = byCategory[category]?.maxWithOrNull(
            compareBy<Scored> { it.score }.thenByDescending { it.item.id }
        )

        val top = best(Categories.TOP)
        val bottom = best(Categories.BOTTOM)
        val dress = best(Categories.DRESS)
        val outer = best(Categories.OUTERWEAR)?.takeIf { targetWarmth >= 3 }
        val shoes = best(Categories.SHOES)
        val accessory = best(Categories.ACCESSORY)
        val extras = listOfNotNull(shoes, accessory)
        val coldOuter = outer?.let { listOf(it) } ?: emptyList()

        val candidates = mutableListOf<Candidate>()
        if (top != null && bottom != null) {
            val core = listOfNotNull(top, bottom) + coldOuter
            candidates += buildCandidate(core, extras)
        }
        if (dress != null) {
            val core = listOf(dress) + coldOuter
            candidates += buildCandidate(core, extras)
        }

        val chosen = candidates.maxWithOrNull(
            compareBy<Candidate> { it.value }.thenByDescending { it.itemIds.joinToString(",") }
        )
        if (chosen != null) {
            val ordered = orderByCategory(chosen.core + chosen.extras)
            val reason = buildReason(weather, targetWarmth, hasOuter = outer != null, isFallback = false)
            return OutfitSuggestion(
                memberId = member.id,
                memberName = member.name,
                items = ordered.map { it.item },
                reason = reason,
                targetWarmth = targetWarmth,
                epochDay = epochDay,
                weather = weather,
                complete = true
            )
        }

        val fallback = scored.sortedWith(
            compareByDescending<Scored> { it.score }.thenBy { it.item.id }
        ).take(3).map { it.item }.ifEmpty { return null }
        return OutfitSuggestion(
            memberId = member.id,
            memberName = member.name,
            items = fallback,
            reason = "目前还组不成完整的一套（缺少上装/下装或连衣裙），先列出最值得穿的 ${fallback.size} 件。",
            targetWarmth = targetWarmth,
            epochDay = epochDay,
            weather = weather,
            complete = false
        )
    }

    private fun buildCandidate(core: List<Scored>, extras: List<Scored>): Candidate {
        val coreAverage = core.sumOf { it.score }.toDouble() / core.size
        val extrasValue = extras.sumOf { it.score * 0.2 }
        val ordered = orderByCategory(core + extras)
        return Candidate(
            core = core,
            extras = extras,
            value = coreAverage + extrasValue,
            itemIds = ordered.map { it.item.id }
        )
    }

    private fun orderByCategory(scored: List<Scored>): List<Scored> {
        val order = listOf(
            Categories.DRESS, Categories.TOP, Categories.BOTTOM, Categories.OUTERWEAR,
            Categories.SHOES, Categories.ACCESSORY, Categories.OTHER
        )
        return scored.sortedWith(
            compareBy<Scored> { order.indexOf(it.item.category ?: Categories.OTHER).let { i -> if (i < 0) 99 else i } }
                .thenByDescending { it.score }
                .thenBy { it.item.id }
        )
    }

    private fun scoreItem(
        item: ItemEntity,
        member: MemberEntity,
        season: String,
        targetWarmth: Int,
        feedback: List<OutfitFeedbackSignal>,
        nowMillis: Long
    ): Int {
        var score = 50
        val seasons = parseStringList(item.seasonsJson)
        score += when {
            season in seasons -> 20
            Seasons.ALL_SEASON in seasons -> 8
            seasons.isNotEmpty() -> -20
            else -> 0
        }
        val warmth = item.warmth
        if (warmth != null) {
            score += 25 - 9 * abs(warmth - targetWarmth)
        } else {
            score += 5
        }
        val last = item.lastWornAt
        if (last == null) {
            score += 15
        } else {
            val days = (nowMillis - last).coerceAtLeast(0L) / DAY_MILLIS
            score += when {
                days < 2 -> -35
                days < 7 -> -5
                days < 30 -> 4
                else -> 12
            }
        }
        if (item.wearCount == 0) score += 6

        val freshFeedback = feedback.filter {
            it.createdAt >= nowMillis - FEEDBACK_WINDOW_MILLIS &&
                (it.targetWarmth == null || it.targetWarmth == targetWarmth) &&
                item.id in it.itemIds
        }
        score += freshFeedback.sumOf { outfitFeedbackPenalty(it.feedback) }

        val prefs = parseMemberPreferences(member.preferencesJson)
        val colors = parseStringList(item.colorsJson)
        if (colors.any { color -> prefs.avoidedColors.any { avoid -> color.contains(avoid.trim()) } }) {
            score -= 20
        }
        if (colors.any { color -> prefs.favoriteColors.any { fav -> color.contains(fav.trim()) } }) {
            score += 10
        }
        return score
    }

    private fun buildReason(
        weather: OutfitWeatherSnapshot?,
        targetWarmth: Int,
        hasOuter: Boolean,
        isFallback: Boolean
    ): String {
        if (isFallback) return "先看看这几件。"
        val basis = if (weather?.feelsLikeC != null) {
            "今天体感约 ${weather.feelsLikeC.toInt()}℃"
        } else {
            "按当前季节"
        }
        val outer = if (hasOuter) "，加一件外套应对温差" else ""
        return "$basis，挑了厚薄 $targetWarmth/5 的组合$outer；优先选择应季、最近穿得少的单品。"
    }

    companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
        const val FEEDBACK_WINDOW_MILLIS = 7L * DAY_MILLIS
    }
}
