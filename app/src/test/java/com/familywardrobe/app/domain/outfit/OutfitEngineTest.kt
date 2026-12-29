package com.familywardrobe.app.domain.outfit

import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.Feedback
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.MemberPreferences
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.encodeMemberPreferences
import com.familywardrobe.app.domain.model.encodeStringList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OutfitEngineTest {
    private val now = LocalDate.of(2026, 12, 29).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val epochDay = LocalDate.of(2026, 12, 29).toEpochDay()
    private val weather = OutfitWeatherSnapshot(cityName = "北京", feelsLikeC = 18.0, targetWarmth = 3)
    private val engine = OutfitEngine()
    private val member = MemberEntity(id = "m1", name = "女儿", createdAt = now, updatedAt = now)

    private fun item(
        id: String,
        category: String,
        memberId: String = "m1",
        warmth: Int = 3,
        seasons: List<String> = listOf(Seasons.WINTER),
        colors: List<String> = listOf("黑"),
        status: String = ItemStatus.IN_USE,
        lastWornAt: Long? = null,
        wearCount: Int = 0
    ) = ItemEntity(
        id = id,
        memberId = memberId,
        name = id,
        category = category,
        colorsJson = encodeStringList(colors),
        seasonsJson = encodeStringList(seasons),
        warmth = warmth,
        status = status,
        wearCount = wearCount,
        lastWornAt = lastWornAt,
        createdAt = now,
        updatedAt = now
    )

    @Test
    fun temperatureMappingUsesDocumentedThresholds() {
        assertEquals(1, targetWarmthForTemperature(26.0))
        assertEquals(2, targetWarmthForTemperature(25.9))
        assertEquals(2, targetWarmthForTemperature(22.0))
        assertEquals(3, targetWarmthForTemperature(21.9))
        assertEquals(3, targetWarmthForTemperature(17.0))
        assertEquals(4, targetWarmthForTemperature(16.9))
        assertEquals(4, targetWarmthForTemperature(11.0))
        assertEquals(5, targetWarmthForTemperature(10.9))
        assertEquals(5, targetWarmthForTemperature(-5.0))
    }

    @Test
    fun unknownWeatherFallsBackToSeason() {
        val suggestion = engine.suggest(
            member = member,
            items = listOf(item("top", Categories.TOP, warmth = 4)),
            nowMillis = now,
            epochDay = epochDay,
            weather = null
        )
        assertNotNull(suggestion)
        assertEquals(4, suggestion!!.targetWarmth)
    }

    @Test
    fun coldWeatherAssemblesTopBottomOuterwearAndShoes() {
        val items = listOf(
            item("top", Categories.TOP),
            item("bottom", Categories.BOTTOM),
            item("outer", Categories.OUTERWEAR, warmth = 3),
            item("shoes", Categories.SHOES)
        )
        val suggestion = engine.suggest(member, items, nowMillis = now, epochDay = epochDay, weather = weather)!!
        assertEquals(setOf("top", "bottom", "outer", "shoes"), suggestion.items.map { it.id }.toSet())
        assertTrue(suggestion.complete)
        assertTrue(suggestion.reason.contains("18"))
    }

    @Test
    fun onlyRecommendableItemsOfCurrentMemberAreUsed() {
        val items = listOf(
            item("top", Categories.TOP),
            item("bottom", Categories.BOTTOM),
            item("archived", Categories.OUTERWEAR, status = ItemStatus.ARCHIVED),
            item("washing", Categories.SHOES, status = ItemStatus.LAUNDRY),
            item("otherMember", Categories.OUTERWEAR, memberId = "m2"),
            item("excluded", Categories.SHOES)
        )
        val suggestion = engine.suggest(
            member, items, nowMillis = now, epochDay = epochDay, weather = weather,
            excludedItemIds = setOf("excluded")
        )!!
        assertEquals(listOf("top", "bottom"), suggestion.items.map { it.id })
    }

    @Test
    fun dressCanBeatPoorlyMatchingTopAndBottom() {
        val items = listOf(
            item("dress", Categories.DRESS, seasons = listOf(Seasons.WINTER), warmth = 3),
            item("top", Categories.TOP, seasons = listOf(Seasons.SUMMER), warmth = 1),
            item("bottom", Categories.BOTTOM, seasons = listOf(Seasons.SUMMER), warmth = 1)
        )
        val suggestion = engine.suggest(member, items, nowMillis = now, epochDay = epochDay, weather = weather)!!
        assertEquals(listOf("dress"), suggestion.items.map { it.id })
        assertTrue(suggestion.complete)
    }

    @Test
    fun incompleteWardrobeReturnsAtMostThreePiecesAndFlagsIt() {
        val items = listOf(
            item("a", Categories.TOP, warmth = 2),
            item("b", Categories.TOP, warmth = 4),
            item("c", Categories.ACCESSORY, warmth = 1),
            item("d", Categories.SHOES, warmth = 5)
        )
        val suggestion = engine.suggest(member, items, nowMillis = now, epochDay = epochDay, weather = weather)!!
        assertFalse(suggestion.complete)
        assertTrue(suggestion.items.size in 1..3)
        assertTrue(suggestion.reason.contains("组不成完整"))
    }

    @Test
    fun recentWearPenaltyAndFeedbackChangeChoice() {
        val items = listOf(
            item("topA", Categories.TOP, warmth = 3),
            item("topB", Categories.TOP, warmth = 3),
            item("bottom", Categories.BOTTOM, warmth = 3)
        )
        val feedback = listOf(
            OutfitFeedbackSignal(
                itemIds = listOf("topA"),
                feedback = Feedback.TOO_HOT,
                targetWarmth = 3,
                createdAt = now - 60_000
            )
        )
        val suggestion = engine.suggest(
            member, items, feedback = feedback, nowMillis = now, epochDay = epochDay, weather = weather
        )!!
        val topIds = suggestion.items.map { it.id }
        assertTrue(topIds.contains("topB"))
        assertFalse(topIds.contains("topA"))
    }

    @Test
    fun recentWearMakesAnotherTopPreferred() {
        val items = listOf(
            item("recent", Categories.TOP, lastWornAt = now - 24L * 60 * 60 * 1000, wearCount = 3),
            item("fresh", Categories.TOP),
            item("bottom", Categories.BOTTOM)
        )
        val suggestion = engine.suggest(member, items, nowMillis = now, epochDay = epochDay, weather = weather)!!
        val ids = suggestion.items.map { it.id }
        assertTrue(ids.contains("fresh"))
        assertFalse(ids.contains("recent"))
    }

    @Test
    fun avoidedColorIsPenalizedInFavourOfNeutralTop() {
        val prefsMember = member.copy(
            preferencesJson = encodeMemberPreferences(MemberPreferences(avoidedColors = listOf("红")))
        )
        val items = listOf(
            item("redTop", Categories.TOP, colors = listOf("红")),
            item("blackTop", Categories.TOP, colors = listOf("黑")),
            item("bottom", Categories.BOTTOM, colors = listOf("黑"))
        )
        val suggestion = engine.suggest(prefsMember, items, nowMillis = now, epochDay = epochDay, weather = weather)!!
        assertTrue(suggestion.items.map { it.id }.contains("blackTop"))
        assertFalse(suggestion.items.map { it.id }.contains("redTop"))
    }

    @Test
    fun noEligibleItemsReturnsNull() {
        assertNull(engine.suggest(member, emptyList(), nowMillis = now, epochDay = epochDay, weather = weather))
        assertNull(
            engine.suggest(
                member,
                listOf(item("other", Categories.TOP, memberId = "m2")),
                nowMillis = now,
                epochDay = epochDay,
                weather = weather
            )
        )
    }

    @Test
    fun resultOrderIsStable() {
        val items = listOf(
            item("shoes", Categories.SHOES),
            item("bottom", Categories.BOTTOM),
            item("top", Categories.TOP),
            item("outer", Categories.OUTERWEAR)
        )
        val first = engine.suggest(member, items, nowMillis = now, epochDay = epochDay, weather = weather)!!
        val second = engine.suggest(member, items.reversed(), nowMillis = now, epochDay = epochDay, weather = weather)!!
        assertEquals(first.items.map { it.id }, second.items.map { it.id })
        assertEquals(listOf("top", "bottom", "outer", "shoes"), first.items.map { it.id })
    }
}
