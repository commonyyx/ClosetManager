package com.familywardrobe.app.domain.insight

import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.encodeStringList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InsightEngineTest {
    private val now = LocalDate.of(2026, 12, 29).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val epochDay = LocalDate.of(2026, 12, 29).toEpochDay()
    private val day = 24L * 60 * 60 * 1000
    private val engine = InsightEngine()
    private val member = MemberEntity(id = "m1", name = "女儿", createdAt = now, updatedAt = now)

    private fun item(
        id: String,
        category: String,
        warmth: Int? = 3,
        seasons: List<String> = listOf(Seasons.WINTER),
        status: String = ItemStatus.IN_USE,
        lastWornAt: Long? = null,
        createdAt: Long = now,
        purchasedAt: Long? = null,
        wearCount: Int = 0
    ) = ItemEntity(
        id = id,
        memberId = "m1",
        name = id,
        category = category,
        seasonsJson = encodeStringList(seasons),
        warmth = warmth,
        status = status,
        purchasedAt = purchasedAt,
        lastWornAt = lastWornAt,
        wearCount = wearCount,
        createdAt = createdAt,
        updatedAt = now
    )

    @Test
    fun emptyWardrobeProducesNoAdvice() {
        assertTrue(engine.generate(listOf(member), emptyList(), now, epochDay).isEmpty())
    }

    @Test
    fun thickDominantCategoryIsReportedWithItems() {
        val items = listOf(
            item("t1", Categories.TOP, warmth = 5),
            item("t2", Categories.TOP, warmth = 4),
            item("t3", Categories.TOP, warmth = 5),
            item("t4", Categories.TOP, warmth = 1)
        )
        val insights = engine.generate(listOf(member), items, now, epochDay, targetWarmth = 2)
        val structure = insights.firstOrNull { it.id == "structure-m1-TOP-thick" }
        assertTrue(structure != null)
        assertEquals(setOf("t1", "t2", "t3", "t4"), structure!!.itemIds.toSet())
        assertTrue(structure.title.contains("厚款偏多"))
    }

    @Test
    fun thinDominantCategoryReportsThinTooMany() {
        val items = listOf(
            item("t1", Categories.TOP, warmth = 1),
            item("t2", Categories.TOP, warmth = 2),
            item("t3", Categories.TOP, warmth = 1),
            item("t4", Categories.TOP, warmth = 5)
        )
        val insights = engine.generate(listOf(member), items, now, epochDay, targetWarmth = 4)
        val structure = insights.firstOrNull { it.id == "structure-m1-TOP-thin" }
        assertTrue(structure != null)
        assertEquals(setOf("t1", "t2", "t3", "t4"), structure!!.itemIds.toSet())
    }

    @Test
    fun idleAndOldItemsAreDetectedWithoutFlaggingFreshNeverWorn() {
        val items = listOf(
            item(
                "idle", Categories.TOP, lastWornAt = now - 31 * day,
                createdAt = now - 100 * day, wearCount = 4
            ),
            item(
                "old", Categories.ACCESSORY, lastWornAt = now - 5 * day,
                createdAt = now - 5 * day, purchasedAt = now - 4 * 365 * day, wearCount = 1
            ),
            item("new", Categories.SHOES, createdAt = now - 5 * day, lastWornAt = null)
        )
        val insights = engine.generate(listOf(member), items, now, epochDay)
        val idle = insights.firstOrNull { it.rule == "IDLE_30" }
        val old = insights.firstOrNull { it.rule == "OLD_UPDATE" }
        assertTrue(idle != null)
        assertTrue(idle!!.itemIds.contains("idle"))
        assertFalse(idle.itemIds.contains("new"))
        assertFalse(idle.itemIds.contains("old"))
        assertTrue(old != null)
        assertTrue(old!!.itemIds.contains("old"))
        assertFalse(old.itemIds.contains("idle"))
        assertFalse(old.itemIds.contains("new"))
    }

    @Test
    fun missingSeasonalOutfitIsFlaggedOnlyWhenThereIsEnoughData() {
        val summerItems = listOf(
            item("top", Categories.TOP, warmth = 1, seasons = listOf(Seasons.SUMMER)),
            item("bottom", Categories.BOTTOM, warmth = 1, seasons = listOf(Seasons.SUMMER)),
            item("shoes", Categories.SHOES, warmth = 1, seasons = listOf(Seasons.SUMMER))
        )
        val insights = engine.generate(listOf(member), summerItems, now, epochDay, targetWarmth = 4)
        val gap = insights.firstOrNull { it.rule == "SEASON_GAP" }
        assertTrue(gap != null)
        assertEquals("gap-m1-WINTER-4", gap!!.id)
        assertTrue(gap.itemIds.isNotEmpty())
    }

    @Test
    fun archivedMembersAndArchivedItemsAreIgnored() {
        val archivedMember = member.copy(id = "m2", archivedAt = now)
        val items = listOf(
            item("idle", Categories.TOP, lastWornAt = now - 50 * day, createdAt = now - 100 * day)
                .copy(memberId = "m2"),
            item("retired", Categories.TOP, status = ItemStatus.ARCHIVED, lastWornAt = now - 50 * day)
        )
        val insights = engine.generate(listOf(member, archivedMember), items, now, epochDay)
        assertTrue(insights.none { it.rule == "IDLE_30" })
    }
}
