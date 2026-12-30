package com.familywardrobe.app.data.repo

import androidx.room.withTransaction
import com.familywardrobe.app.data.local.AppDatabase
import com.familywardrobe.app.data.local.ItemPhotoEntity
import com.familywardrobe.app.data.prefs.AppPreferences
import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import kotlinx.coroutines.flow.first

/** Result of permanently deleting one wardrobe item. [photoPaths] are files the caller should remove. */
data class DeletedItem(
    val itemName: String,
    val photoPaths: List<String>
)

/** Result of permanently deleting a member together with everything owned by that member. */
data class DeletedMember(
    val memberName: String,
    val deletedItems: Int,
    val deletedPhotos: Int,
    val deletedOutfits: Int,
    val deletedWearLogs: Int,
    val photoPaths: List<String>
)

/**
 * Permanently deletes wardrobe items and members, cleaning every row that references them.
 * Archiving stays the reversible default; this is only used after an explicit confirmation.
 *
 * Deletion order follows the foreign keys (join rows -> outfits/logs -> photos -> items -> member)
 * so it never relies on ON DELETE CASCADE/SET_NULL being enabled. Chat history is kept as a record
 * of past conversations (old cards simply fail validation if their items/member no longer exist).
 */
class DeletionRepository(
    private val db: AppDatabase,
    private val preferences: AppPreferences
) {
    suspend fun countItemsOfMember(memberId: String): Int = db.itemDao().countByMember(memberId)

    suspend fun deleteItem(itemId: String): DeletedItem? = db.withTransaction {
        val item = db.itemDao().getById(itemId) ?: return@withTransaction null
        val photos = db.itemPhotoDao().getByItem(itemId)
        // Captures keep their history; only drop the pointer to the item being deleted.
        db.captureDao().clearResultItem(itemId)
        // Removing an item from outfits / wear logs first; if a record has no items left, remove it.
        db.outfitDao().deleteItemsByItem(itemId)
        db.wearLogDao().deleteItemsByItem(itemId)
        db.outfitDao().deleteEmpty()
        db.wearLogDao().deleteEmpty()
        db.itemPhotoDao().deleteForItem(itemId)
        db.itemDao().deleteById(itemId)
        DeletedItem(itemName = item.name, photoPaths = photoPaths(photos))
    }

    suspend fun deleteMember(memberId: String): DeletedMember? = db.withTransaction {
        val member = db.memberDao().getById(memberId) ?: return@withTransaction null
        val items = db.itemDao().byMember(memberId)
        val photos = items.flatMap { db.itemPhotoDao().getByItem(it.id) }
        val outfits = db.outfitDao().recentByMember(memberId, 0L)
        val wearLogs = db.wearLogDao().byMember(memberId)
        // Captures keep media/history; detach them from the deleted member/items.
        db.captureDao().clearResultItemsForMember(memberId)
        db.captureDao().clearMember(memberId)
        // Join rows first (including any cross-member references to this member's items).
        db.outfitDao().deleteItemsByMemberItems(memberId)
        db.outfitDao().deleteItemsForMember(memberId)
        db.wearLogDao().deleteItemsByMemberItems(memberId)
        db.wearLogDao().deleteItemsForMember(memberId)
        // Then the member's own outfits / wear logs.
        db.outfitDao().deleteByMember(memberId)
        db.wearLogDao().deleteByMember(memberId)
        db.outfitDao().deleteEmpty()
        db.wearLogDao().deleteEmpty()
        // Facts, photos, items, member.
        db.memberFactDao().deleteByMember(memberId)
        db.itemPhotoDao().deleteForMember(memberId)
        db.itemDao().deleteByMember(memberId)
        db.memberDao().deleteById(memberId)
        if (preferences.prefs.first().lastSelectedMemberId == memberId) {
            preferences.setLastSelectedMemberId(ALL_MEMBERS_ID)
        }
        DeletedMember(
            memberName = member.name,
            deletedItems = items.size,
            deletedPhotos = photos.size,
            deletedOutfits = outfits.size,
            deletedWearLogs = wearLogs.size,
            photoPaths = photoPaths(photos)
        )
    }

    private fun photoPaths(photos: List<ItemPhotoEntity>): List<String> =
        photos.flatMap { photo ->
            listOfNotNull(
                photo.localPath.takeIf { it.isNotBlank() },
                photo.cutoutPath?.takeIf { it.isNotBlank() }
            )
        }.distinct()
}
