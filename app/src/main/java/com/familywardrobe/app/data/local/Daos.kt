package com.familywardrobe.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MemberDao {
    @Query("SELECT * FROM members WHERE archivedAt IS NULL ORDER BY sortOrder ASC, createdAt ASC, id ASC")
    fun observeActive(): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members ORDER BY archivedAt IS NULL DESC, sortOrder ASC, createdAt ASC, id ASC")
    fun observeAll(): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MemberEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM members")
    suspend fun nextSortOrder(): Int

    @Insert
    suspend fun insert(entity: MemberEntity)

    @Update
    suspend fun update(entity: MemberEntity)

    @Query("DELETE FROM members WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ItemDao {
    @Query("SELECT * FROM items WHERE status NOT IN ('ARCHIVED', 'SOLD') ORDER BY createdAt DESC, id ASC")
    fun observeInWardrobe(): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items ORDER BY createdAt DESC, id ASC")
    fun observeAll(): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ItemEntity?

    @Query("SELECT * FROM items WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<ItemEntity?>

    @Insert
    suspend fun insert(entity: ItemEntity)

    @Update
    suspend fun update(entity: ItemEntity)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM outfit_items WHERE itemId = :itemId")
    suspend fun outfitReferenceCount(itemId: String): Int

    @Query("SELECT COUNT(*) FROM wear_log_items WHERE itemId = :itemId")
    suspend fun wearReferenceCount(itemId: String): Int

    @Query("SELECT * FROM items WHERE memberId = :memberId")
    suspend fun byMember(memberId: String): List<ItemEntity>

    @Query("SELECT COUNT(*) FROM items WHERE memberId = :memberId")
    suspend fun countByMember(memberId: String): Int

    @Query("DELETE FROM items WHERE memberId = :memberId")
    suspend fun deleteByMember(memberId: String)
}

@Dao
interface ItemPhotoDao {
    @Query("SELECT * FROM item_photos ORDER BY createdAt ASC, id ASC")
    fun observeAll(): Flow<List<ItemPhotoEntity>>

    @Query("SELECT * FROM item_photos WHERE itemId = :itemId ORDER BY isPrimary DESC, createdAt ASC")
    fun observeByItem(itemId: String): Flow<List<ItemPhotoEntity>>

    @Query("SELECT * FROM item_photos WHERE itemId = :itemId ORDER BY isPrimary DESC, createdAt ASC")
    suspend fun getByItem(itemId: String): List<ItemPhotoEntity>

    @Insert
    suspend fun insert(entity: ItemPhotoEntity)

    @Query("DELETE FROM item_photos WHERE itemId = :itemId")
    suspend fun deleteForItem(itemId: String)

    @Query("DELETE FROM item_photos WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM item_photos WHERE itemId IN (SELECT id FROM items WHERE memberId = :memberId)")
    suspend fun deleteForMember(memberId: String)
}

@Dao
interface OutfitDao {
    @Query("SELECT * FROM outfits WHERE memberId = :memberId AND createdAt >= :since ORDER BY createdAt DESC")
    suspend fun recentByMember(memberId: String, since: Long): List<OutfitEntity>

    @Query("SELECT itemId FROM outfit_items WHERE outfitId = :outfitId")
    suspend fun itemIds(outfitId: String): List<String>

    @Insert
    suspend fun insert(entity: OutfitEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<OutfitItemEntity>)

    @Query("DELETE FROM outfit_items WHERE itemId = :itemId")
    suspend fun deleteItemsByItem(itemId: String)

    @Query("DELETE FROM outfit_items WHERE itemId IN (SELECT id FROM items WHERE memberId = :memberId)")
    suspend fun deleteItemsByMemberItems(memberId: String)

    @Query("DELETE FROM outfit_items WHERE outfitId IN (SELECT id FROM outfits WHERE memberId = :memberId)")
    suspend fun deleteItemsForMember(memberId: String)

    @Query("DELETE FROM outfits WHERE memberId = :memberId")
    suspend fun deleteByMember(memberId: String)

    @Query("DELETE FROM outfits WHERE id NOT IN (SELECT DISTINCT outfitId FROM outfit_items)")
    suspend fun deleteEmpty()
}

@Dao
interface WearLogDao {
    @Query("SELECT * FROM wear_logs WHERE memberId = :memberId ORDER BY date DESC, createdAt DESC")
    suspend fun byMember(memberId: String): List<WearLogEntity>

    @Insert
    suspend fun insert(entity: WearLogEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<WearLogItemEntity>)

    @Query("SELECT itemId FROM wear_log_items WHERE wearLogId = :wearLogId")
    suspend fun itemIds(wearLogId: String): List<String>

    @Query("DELETE FROM wear_log_items WHERE itemId = :itemId")
    suspend fun deleteItemsByItem(itemId: String)

    @Query("DELETE FROM wear_log_items WHERE itemId IN (SELECT id FROM items WHERE memberId = :memberId)")
    suspend fun deleteItemsByMemberItems(memberId: String)

    @Query("DELETE FROM wear_log_items WHERE wearLogId IN (SELECT id FROM wear_logs WHERE memberId = :memberId)")
    suspend fun deleteItemsForMember(memberId: String)

    @Query("DELETE FROM wear_logs WHERE memberId = :memberId")
    suspend fun deleteByMember(memberId: String)

    @Query("DELETE FROM wear_logs WHERE id NOT IN (SELECT DISTINCT wearLogId FROM wear_log_items)")
    suspend fun deleteEmpty()
}

@Dao
interface CaptureDao {
    @Query("SELECT * FROM captures WHERE status = :status ORDER BY createdAt ASC, id ASC")
    fun observeByStatus(status: String): Flow<List<CaptureEntity>>

    @Query("SELECT * FROM captures WHERE status IN ('PENDING', 'PROCESSING', 'NEEDS_CONFIRM', 'FAILED') ORDER BY createdAt ASC")
    fun observeOpen(): Flow<List<CaptureEntity>>

    @Query("SELECT * FROM captures WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CaptureEntity?

    @Query("SELECT * FROM captures WHERE sourceAttachmentId = :attachmentId ORDER BY createdAt ASC LIMIT 1")
    suspend fun findBySourceAttachment(attachmentId: String): CaptureEntity?

    @Insert
    suspend fun insert(entity: CaptureEntity)

    @Update
    suspend fun update(entity: CaptureEntity)

    @Query("UPDATE captures SET resultItemId = NULL WHERE resultItemId = :itemId")
    suspend fun clearResultItem(itemId: String)

    @Query("UPDATE captures SET resultItemId = NULL WHERE resultItemId IN (SELECT id FROM items WHERE memberId = :memberId)")
    suspend fun clearResultItemsForMember(memberId: String)

    @Query("UPDATE captures SET memberId = NULL WHERE memberId = :memberId")
    suspend fun clearMember(memberId: String)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY createdAt ASC, id ASC")
    fun observeAll(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ChatMessageEntity?

    @Insert
    suspend fun insert(entity: ChatMessageEntity)

    @Update
    suspend fun update(entity: ChatMessageEntity)
}

@Dao
interface ToolInvocationDao {
    @Query("SELECT * FROM tool_invocations ORDER BY createdAt ASC, id ASC")
    fun observeAll(): Flow<List<ToolInvocationEntity>>

    @Query("SELECT * FROM tool_invocations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ToolInvocationEntity?

    @Insert
    suspend fun insert(entity: ToolInvocationEntity)

    @Update
    suspend fun update(entity: ToolInvocationEntity)
}

@Dao
interface MemberFactDao {
    @Query("SELECT * FROM member_facts WHERE memberId = :memberId ORDER BY updatedAt DESC, id ASC")
    fun observeByMember(memberId: String): Flow<List<MemberFactEntity>>

    @Query("SELECT * FROM member_facts WHERE memberId = :memberId ORDER BY updatedAt DESC, id ASC")
    suspend fun getByMember(memberId: String): List<MemberFactEntity>

    @Query("SELECT * FROM member_facts WHERE memberId = :memberId AND category = :category AND `key` = :key LIMIT 1")
    suspend fun find(memberId: String, category: String, key: String): MemberFactEntity?

    @Query("SELECT * FROM member_facts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MemberFactEntity?

    @Insert
    suspend fun insert(entity: MemberFactEntity)

    @Update
    suspend fun update(entity: MemberFactEntity)

    @Query("DELETE FROM member_facts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM member_facts WHERE memberId = :memberId")
    suspend fun deleteByMember(memberId: String)
}
