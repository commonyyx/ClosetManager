package com.familywardrobe.app.domain.wardrobe

import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.Seasons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OverviewStatsTest {
    private val winterDay = LocalDate.of(2026, 12, 30).toEpochDay()
    private val summerDay = LocalDate.of(2026, 7, 15).toEpochDay()
    private val members = listOf(MemberEntity("m1", "张振宇"), MemberEntity("m2", "闫昱轩"))

    private fun item(
        name: String,
        category: String?,
        colors: String = "[]",
        seasons: String = "[]",
        brand: String? = null,
        wearCount: Int = 0
    ) = ItemEntity(
        id = name,
        memberId = "m1",
        name = name,
        category = category,
        colorsJson = colors,
        seasonsJson = seasons,
        brand = brand,
        wearCount = wearCount
    )

    @Test
    fun summarizesCountsSeasonColorsBrandsAndWear() {
        val items = listOf(
            item("a", Categories.TOP, colors = "[\"黑色\",\"白色\"]", seasons = "[\"WINTER\"]", brand = "优衣库", wearCount = 2),
            item("b", Categories.BOTTOM, colors = "[\"黑色\",\"灰色\"]", seasons = "[\"AUTUMN\",\"WINTER\"]", brand = "优衣库"),
            item("c", Categories.OUTERWEAR, colors = "[\"黑色\"]", seasons = "[\"ALL_SEASON\"]", brand = "波司登", wearCount = 1),
            item("d", Categories.SHOES, colors = "[]", seasons = "[\"SUMMER\"]", brand = " "),
            item("e", Categories.OTHER, colors = "[\"米白色\"]", seasons = "[]", brand = null),
            item("f", null, colors = "[\"蓝色\"]", seasons = "[\"SUMMER\"]", brand = "耐克")
        )
        val summary = buildOverviewSummary(members, items, idleCount = 3, epochDay = winterDay)

        assertEquals(6, summary.totalItems)
        assertEquals(2, summary.memberCount)
        assertEquals(3, summary.idleCount)
        assertEquals(
            mapOf(
                Categories.TOP to 1,
                Categories.BOTTOM to 1,
                Categories.OUTERWEAR to 1,
                Categories.SHOES to 1,
                Categories.OTHER to 2
            ),
            summary.categoryCounts
        )
        assertEquals(Seasons.WINTER, summary.seasonCode)
        // a, b, c (all-season) and e (untagged) are wearable in winter; d and f are summer-only.
        assertEquals(4, summary.seasonCount)
        assertEquals("黑色" to 3, summary.topColors.first())
        assertEquals(4, summary.topColors.size)
        assertEquals(setOf("黑色", "白色", "灰色", "米白色"), summary.topColors.map { it.first }.toSet())
        // blank and null brands are ignored; the 5th color is cut by the top-4 limit.
        assertEquals(3, summary.brandCount)
        assertEquals("优衣库" to 2, summary.topBrands.first())
        assertEquals(3, summary.topBrands.size)
        assertEquals(setOf("优衣库", "波司登", "耐克"), summary.topBrands.map { it.first }.toSet())
        assertEquals(2, summary.wornItemCount)
        assertEquals(3, summary.wearCountTotal)
    }

    @Test
    fun seasonScopeFollowsTheDateAndUnknownSeasonsAreNotExcluded() {
        val items = listOf(
            item("s", Categories.TOP, seasons = "[\"SUMMER\"]"),
            item("w", Categories.TOP, seasons = "[\"WINTER\"]"),
            item("all", Categories.TOP, seasons = "[\"ALL_SEASON\"]"),
            item("untagged", Categories.TOP, seasons = "[]")
        )
        val summer = buildOverviewSummary(members, items, idleCount = 0, epochDay = summerDay)
        assertEquals(Seasons.SUMMER, summer.seasonCode)
        assertEquals(3, summer.seasonCount) // summer + all-season + untagged

        val winter = buildOverviewSummary(members, items, idleCount = 0, epochDay = winterDay)
        assertEquals(Seasons.WINTER, winter.seasonCode)
        assertEquals(3, winter.seasonCount) // winter + all-season + untagged

        assertTrue(isSeasonSuitable("[\"ALL_SEASON\"]", Seasons.WINTER))
        assertTrue(isSeasonSuitable("[]", Seasons.SUMMER))
        assertTrue(isSeasonSuitable(null, Seasons.WINTER))
        assertFalse(isSeasonSuitable("[\"SUMMER\"]", Seasons.WINTER))
        assertFalse(isSeasonSuitable("[\"WINTER\"]", Seasons.SUMMER))
    }

    @Test
    fun emptyScopeProducesZeroedSummary() {
        val summary = buildOverviewSummary(emptyList(), emptyList(), idleCount = 0, epochDay = winterDay)
        assertEquals(0, summary.totalItems)
        assertEquals(0, summary.memberCount)
        assertEquals(Seasons.WINTER, summary.seasonCode)
        assertEquals(0, summary.seasonCount)
        assertTrue(summary.categoryCounts.isEmpty())
        assertTrue(summary.topColors.isEmpty())
        assertEquals(0, summary.brandCount)
        assertTrue(summary.topBrands.isEmpty())
        assertEquals(0, summary.wornItemCount)
        assertEquals(0, summary.wearCountTotal)
    }

    @Test
    fun limitsKeepTheMostFrequentColorsAndBrands() {
        val items = listOf(
            item("i1", Categories.TOP, colors = "[\"常见色\",\"颜色1\",\"颜色2\",\"颜色3\",\"颜色4\",\"颜色5\"]", brand = "A"),
            item("i2", Categories.TOP, colors = "[\"常见色\",\"颜色1\"]", brand = "B"),
            item("i3", Categories.TOP, colors = "[\"常见色\"]", brand = "C"),
            item("i4", Categories.TOP, colors = "[\"颜色1\"]", brand = "D")
        )
        val summary = buildOverviewSummary(
            members,
            items,
            idleCount = 0,
            epochDay = winterDay,
            topColorLimit = 2,
            topBrandLimit = 2
        )
        assertEquals(listOf("常见色" to 3, "颜色1" to 3), summary.topColors)
        assertEquals(4, summary.brandCount)
        assertEquals(2, summary.topBrands.size)
        assertEquals(setOf("A", "B"), summary.topBrands.map { it.first }.toSet())
    }
}
