package com.familywardrobe.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.familywardrobe.app.core.AppJson
import com.familywardrobe.app.data.local.AppDatabase
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.data.repo.ItemSearchFilter
import com.familywardrobe.app.data.repo.ManualItemInput
import com.familywardrobe.app.data.repo.WardrobeRepository
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.CaptureStatus
import com.familywardrobe.app.domain.model.Feedback
import com.familywardrobe.app.domain.model.ItemDraft
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.outfit.OutfitWeatherSnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WardrobeRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: WardrobeRepository
    private val now = 1_800_000_000_000L

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = WardrobeRepository(db)
        db.memberDao().insert(MemberEntity(id = "m1", name = "女儿", createdAt = now, updatedAt = now))
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun input(name: String, category: String, extra: ManualItemInput.() -> ManualItemInput = { this }) =
        ManualItemInput(
            memberId = "m1",
            name = name,
            category = category,
            seasons = listOf(Seasons.WINTER),
            warmth = 3
        ).extra()

    @Test
    fun manualItemCanBeSavedSearchedAndArchived() = runBlocking {
        val item = repo.saveManualItem(
            existingId = null,
            input = input("白衬衫", Categories.TOP) { copy(colors = listOf("白"), seasons = listOf(Seasons.SPRING), warmth = 2) },
            newPhotoPath = "photos/shirt.jpg",
            now = now
        )
        assertEquals("白衬衫", repo.getItem(item.id)?.name)
        assertEquals("photos/shirt.jpg", repo.photosOf(item.id).single().localPath)
        assertEquals(1, repo.searchItems(ItemSearchFilter(memberId = "m1"), now).total)

        assertTrue(repo.archiveItem(item.id, now + 1))
        assertEquals(ItemStatus.ARCHIVED, repo.getItem(item.id)?.status)
        assertEquals(0, repo.searchItems(ItemSearchFilter(memberId = "m1"), now).total)
        // Archived items are still visible in the full "all" flow for history/diagnostics.
        assertTrue(repo.allItems.first().any { it.id == item.id })
    }

    @Test
    fun manualItemValidationRejectsBlankNameAndMissingMember() = runBlocking {
        try {
            repo.saveManualItem(null, input("  ", Categories.TOP), null, now)
            fail("blank name should be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("名称"))
        }
        try {
            repo.saveManualItem(null, input("裙子", Categories.DRESS).copy(memberId = "missing"), null, now)
            fail("missing member should be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("成员"))
        }
    }

    @Test
    fun autoIngestCanBeUndoneButNotTwiceAndPreventsDuplicateIngest() = runBlocking {
        val draft = ItemDraft(
            name = "米白针织开衫",
            memberId = "m1",
            category = Categories.TOP,
            colors = listOf("米白"),
            seasons = listOf(Seasons.WINTER),
            warmth = 3,
            confidence = 0.95
        )
        val saved = repo.saveAutoIngest(
            attachmentId = "att1",
            uploadPath = "uploads/a.jpg",
            itemPhotoPath = "photos/a.jpg",
            draft = draft,
            memberId = "m1",
            now = now
        )
        assertEquals(CaptureStatus.SAVED, saved.capture.status)
        assertEquals(saved.item.id, saved.capture.resultItemId)
        assertEquals("photos/a.jpg", repo.photosOf(saved.item.id).single().localPath)
        assertEquals(1, repo.searchItems(ItemSearchFilter(memberId = "m1"), now).total)

        try {
            repo.saveAutoIngest("att1", "uploads/a.jpg", "photos/a2.jpg", draft, "m1", now + 1)
            fail("same attachment must not create a second item")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("已经入库"))
        }

        assertTrue(repo.undoAutoIngest(saved.capture.id, saved.item.id, now + 2))
        assertNull(repo.getItem(saved.item.id))
        assertEquals(CaptureStatus.NEEDS_CONFIRM, repo.getCapture(saved.capture.id)?.status)
        assertFalse(repo.undoAutoIngest(saved.capture.id, saved.item.id, now + 3))
    }

    @Test
    fun pendingCaptureNeedsNameAndMemberBeforeItBecomesAnItem() = runBlocking {
        val pending = repo.savePendingCapture(
            attachmentId = "att2",
            uploadPath = "uploads/b.jpg",
            draft = ItemDraft(confidence = 0.4),
            now = now
        )
        assertEquals(CaptureStatus.NEEDS_CONFIRM, pending.capture.status)
        assertNull(
            repo.confirmCapture(
                captureId = pending.capture.id,
                memberId = "m1",
                draftOverride = ItemDraft(name = "", memberId = "m1", category = Categories.BOTTOM),
                itemPhotoPath = "photos/b.jpg",
                now = now + 1
            )
        )
        val item = repo.confirmCapture(
            captureId = pending.capture.id,
            memberId = "m1",
            draftOverride = ItemDraft(name = "黑色长裤", memberId = "m1", category = Categories.BOTTOM, confidence = 0.4),
            itemPhotoPath = "photos/b.jpg",
            now = now + 2
        )
        assertNotNull(item)
        assertEquals(CaptureStatus.SAVED, repo.getCapture(pending.capture.id)?.status)
        assertEquals("黑色长裤", repo.getItem(item!!.id)?.name)
        assertEquals("photos/b.jpg", repo.photosOf(item.id).single().localPath)
        // Confirmations of AI-captured items can also be undone while no wear history references them.
        assertTrue(repo.undoAutoIngest(pending.capture.id, item.id, now + 3))
    }

    @Test
    fun acceptOutfitWritesWearLogInOneTransactionAndFeedbackDoesNotCountAsWear() = runBlocking {
        val top = repo.saveManualItem(null, input("毛衣", Categories.TOP), null, now)
        val bottom = repo.saveManualItem(null, input("长裤", Categories.BOTTOM), null, now)
        val weatherJson = AppJson.encodeToString(OutfitWeatherSnapshot(cityName = "北京", feelsLikeC = 15.0, targetWarmth = 4))

        val (outfitId, logId) = repo.acceptOutfit("m1", listOf(top.id, bottom.id), weatherJson, now + 10)
        assertTrue(outfitId.isNotBlank() && logId.isNotBlank())
        val topAfter = repo.getItem(top.id)!!
        val bottomAfter = repo.getItem(bottom.id)!!
        assertEquals(1, topAfter.wearCount)
        assertEquals(now + 10, topAfter.lastWornAt)
        assertEquals(1, bottomAfter.wearCount)
        assertEquals(now + 10, bottomAfter.lastWornAt)
        assertEquals(1, count("wear_logs"))
        assertEquals(1, count("outfits"))
        assertEquals(2, count("outfit_items"))
        assertEquals(2, count("wear_log_items"))

        repo.recordOutfitFeedback("m1", listOf(top.id, bottom.id), weatherJson, Feedback.TOO_HOT, now + 20)
        assertEquals(1, repo.getItem(top.id)!!.wearCount)
        assertEquals(1, count("wear_logs"))
        assertEquals(2, count("outfits"))
        val signals = repo.recentFeedbackSignals("m1", now)
        assertTrue(signals.any { it.feedback == Feedback.TOO_HOT && it.targetWarmth == 4 && top.id in it.itemIds })
        assertTrue(signals.any { it.feedback == Feedback.LIKED && it.targetWarmth == 4 })
    }

    @Test
    fun acceptOutfitRejectsItemsFromAnotherMemberOrRecentlyPutAway() = runBlocking {
        val top = repo.saveManualItem(null, input("毛衣", Categories.TOP), null, now)
        db.memberDao().insert(MemberEntity(id = "m2", name = "爸爸", createdAt = now, updatedAt = now))
        val other = repo.saveManualItem(null, input("衬衫", Categories.TOP).copy(memberId = "m2"), null, now)
        try {
            repo.acceptOutfit("m1", listOf(top.id, other.id), null, now)
            fail("mixed members must be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("不属于"))
        }
        assertEquals(0, count("wear_logs"))
        db.itemDao().update(top.copy(status = ItemStatus.LAUNDRY))
        try {
            repo.acceptOutfit("m1", listOf(top.id), null, now)
            fail("laundry item must not be worn")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("不可穿"))
        }
    }

    @Test
    fun searchHonoursDatabaseFiltersAndCounts() = runBlocking {
        repo.saveManualItem(
            null,
            input("厚羽绒外套", Categories.OUTERWEAR) {
                copy(warmth = 5, colors = listOf("黑色"), location = "主卧衣柜")
            },
            null, now
        )
        repo.saveManualItem(
            null,
            input("薄防晒外套", Categories.OUTERWEAR) {
                copy(warmth = 1, colors = listOf("白色"), location = "玄关")
            },
            null, now + 1
        )
        val thick = repo.searchItems(
            ItemSearchFilter(
                memberId = "m1",
                categories = setOf(Categories.OUTERWEAR),
                warmthMin = 4
            ),
            now + 2
        )
        assertEquals(1, thick.total)
        assertEquals("厚羽绒外套", thick.items.single().name)
        val white = repo.searchItems(ItemSearchFilter(memberId = "m1", colors = listOf("白")), now)
        assertEquals(1, white.total)
        assertEquals("薄防晒外套", white.items.single().name)
        val byLocation = repo.searchItems(ItemSearchFilter(memberId = "m1", locationQuery = "主卧"), now)
        assertEquals(1, byLocation.total)
        val all = repo.searchItems(ItemSearchFilter(), now)
        assertEquals(2, all.total)
        val notWorn = repo.searchItems(ItemSearchFilter(memberId = "m1", notWornForDays = 30), now + 31L * 24 * 60 * 60 * 1000)
        assertEquals(2, notWorn.total)
    }

    private fun count(table: String): Int {
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0)
        }
    }
}
