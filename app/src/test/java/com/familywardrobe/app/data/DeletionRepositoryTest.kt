package com.familywardrobe.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.familywardrobe.app.data.local.AppDatabase
import com.familywardrobe.app.data.local.CaptureEntity
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.ItemPhotoEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.data.prefs.AppPreferences
import com.familywardrobe.app.data.repo.DeletionRepository
import com.familywardrobe.app.data.repo.ManualItemInput
import com.familywardrobe.app.data.repo.MemberRepository
import com.familywardrobe.app.data.repo.WardrobeRepository
import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import com.familywardrobe.app.domain.model.CaptureStatus
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.FactCategory
import com.familywardrobe.app.domain.model.MemberDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeletionRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var members: MemberRepository
    private lateinit var wardrobe: WardrobeRepository
    private lateinit var deletion: DeletionRepository

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = AppPreferences(context)
        members = MemberRepository(db.memberDao(), db.memberFactDao(), prefs)
        wardrobe = WardrobeRepository(db)
        deletion = DeletionRepository(db, prefs)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun member(name: String): MemberEntity =
        members.createMember(MemberDraft(name = name, avatarColor = "#B45638"))

    private suspend fun item(memberId: String, name: String, photo: String = "photos/$name.jpg"): ItemEntity =
        wardrobe.saveManualItem(
            existingId = null,
            input = ManualItemInput(memberId = memberId, name = name, category = Categories.TOP),
            newPhotoPath = photo
        )

    @Test
    fun deletingAnItemRemovesItFromOutfitsAndWearLogsAndCleansEmptyRecords() = runBlocking {
        val m = member("测试成员")
        val a = item(m.id, "a")
        val b = item(m.id, "b")
        val (outfitId, wearLogId) = wardrobe.acceptOutfit(m.id, listOf(a.id, b.id), null)
        db.itemPhotoDao().insert(
            ItemPhotoEntity(
                id = "cutout-a",
                itemId = a.id,
                localPath = "photos/a-cutout.jpg",
                cutoutPath = "photos/a-cutout-alpha.jpg",
                isPrimary = false
            )
        )

        val deletedA = deletion.deleteItem(a.id)!!
        assertEquals("a", deletedA.itemName)
        assertEquals(
            setOf("photos/a.jpg", "photos/a-cutout.jpg", "photos/a-cutout-alpha.jpg"),
            deletedA.photoPaths.toSet()
        )
        assertNull(db.itemDao().getById(a.id))
        assertTrue(db.itemPhotoDao().getByItem(a.id).isEmpty())
        assertEquals(listOf(b.id), db.outfitDao().itemIds(outfitId))
        assertEquals(listOf(b.id), db.wearLogDao().itemIds(wearLogId))

        val deletedB = deletion.deleteItem(b.id)!!
        assertEquals(listOf("photos/b.jpg"), deletedB.photoPaths)
        assertNull(db.itemDao().getById(b.id))
        assertTrue(db.outfitDao().recentByMember(m.id, 0L).isEmpty())
        assertTrue(db.wearLogDao().byMember(m.id).isEmpty())
        assertTrue(db.itemDao().byMember(m.id).isEmpty())
        assertNull(deletion.deleteItem(b.id))
    }

    @Test
    fun deletingAnItemClearsCapturePointersAndLeavesOtherItemsAlone() = runBlocking {
        val m = member("成员")
        val keep = item(m.id, "keep")
        val target = item(m.id, "target")
        db.captureDao().insert(
            CaptureEntity(
                id = "cap-1",
                memberId = m.id,
                mediaUri = "file://x",
                status = CaptureStatus.SAVED,
                resultItemId = target.id
            )
        )

        val deleted = deletion.deleteItem(target.id)!!
        assertEquals("target", deleted.itemName)
        val cap = db.captureDao().getById("cap-1")!!
        assertEquals(CaptureStatus.SAVED, cap.status)
        assertNull(cap.resultItemId)
        assertEquals(m.id, cap.memberId)
        assertNotNull(db.itemDao().getById(keep.id))
        assertNull(db.itemDao().getById(target.id))
        assertTrue(db.itemPhotoDao().getByItem(target.id).isEmpty())
        assertNull(deletion.deleteItem("missing"))
    }

    @Test
    fun deletingAMemberRemovesAllOwnedDataAndKeepsOtherMembers() = runBlocking {
        val a = member("要删除的成员")
        val b = member("保留的成员")
        val a1 = item(a.id, "a1")
        val a2 = item(a.id, "a2")
        val b1 = item(b.id, "b1")
        wardrobe.acceptOutfit(a.id, listOf(a1.id, a2.id), null)
        val (bOutfit, bLog) = wardrobe.acceptOutfit(b.id, listOf(b1.id), null)
        members.upsertFact(a.id, FactCategory.PREFERENCE, "领型", "喜欢圆领")
        members.upsertFact(b.id, FactCategory.PREFERENCE, "颜色", "喜欢蓝色")
        db.captureDao().insert(
            CaptureEntity(id = "cap-a", memberId = a.id, mediaUri = "file://a", status = CaptureStatus.SAVED, resultItemId = a1.id)
        )
        db.captureDao().insert(
            CaptureEntity(id = "cap-b", memberId = b.id, mediaUri = "file://b", status = CaptureStatus.SAVED, resultItemId = b1.id)
        )
        prefs.setLastSelectedMemberId(a.id)

        val deleted = deletion.deleteMember(a.id)!!

        assertEquals("要删除的成员", deleted.memberName)
        assertEquals(2, deleted.deletedItems)
        assertEquals(2, deleted.deletedPhotos)
        assertEquals(1, deleted.deletedOutfits)
        assertEquals(1, deleted.deletedWearLogs)
        assertEquals(setOf("photos/a1.jpg", "photos/a2.jpg"), deleted.photoPaths.toSet())
        assertNull(members.getMember(a.id))
        assertNull(db.itemDao().getById(a1.id))
        assertNull(db.itemDao().getById(a2.id))
        assertTrue(db.itemPhotoDao().getByItem(a1.id).isEmpty())
        assertTrue(db.itemPhotoDao().getByItem(a2.id).isEmpty())
        assertTrue(db.outfitDao().recentByMember(a.id, 0L).isEmpty())
        assertTrue(db.wearLogDao().byMember(a.id).isEmpty())
        assertTrue(members.factsOf(a.id).isEmpty())

        assertNotNull(members.getMember(b.id))
        assertNotNull(db.itemDao().getById(b1.id))
        assertEquals(1, db.itemPhotoDao().getByItem(b1.id).size)
        assertEquals(listOf(b1.id), db.outfitDao().itemIds(bOutfit))
        assertEquals(listOf(b1.id), db.wearLogDao().itemIds(bLog))
        assertEquals(1, members.factsOf(b.id).size)

        val capA = db.captureDao().getById("cap-a")!!
        assertEquals(CaptureStatus.SAVED, capA.status)
        assertNull(capA.memberId)
        assertNull(capA.resultItemId)
        val capB = db.captureDao().getById("cap-b")!!
        assertEquals(b.id, capB.memberId)
        assertEquals(b1.id, capB.resultItemId)

        assertEquals(ALL_MEMBERS_ID, prefs.prefs.first().lastSelectedMemberId)
        assertNull(deletion.deleteMember("missing"))
    }

    @Test
    fun deletingAnotherMemberKeepsSelectionAndCountIncludesArchivedItems() = runBlocking {
        val a = member("A")
        val b = member("B")
        item(a.id, "a1")
        val archived = item(a.id, "a2")
        wardrobe.archiveItem(archived.id)
        prefs.setLastSelectedMemberId(b.id)

        assertEquals(2, deletion.countItemsOfMember(a.id))
        val deletedA = deletion.deleteMember(a.id)!!
        assertEquals(2, deletedA.deletedItems)
        assertEquals(b.id, prefs.prefs.first().lastSelectedMemberId)
        assertNotNull(members.getMember(b.id))

        val deletedB = deletion.deleteMember(b.id)!!
        assertEquals(0, deletedB.deletedItems)
        assertTrue(deletedB.photoPaths.isEmpty())
        assertNull(members.getMember(b.id))
        assertEquals(ALL_MEMBERS_ID, prefs.prefs.first().lastSelectedMemberId)
    }
}
