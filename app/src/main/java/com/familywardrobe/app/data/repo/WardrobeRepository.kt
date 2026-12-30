package com.familywardrobe.app.data.repo

import androidx.room.withTransaction
import com.familywardrobe.app.core.AppJson
import com.familywardrobe.app.core.decodeJsonOrNull
import com.familywardrobe.app.data.local.AppDatabase
import com.familywardrobe.app.data.local.CaptureEntity
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.ItemPhotoEntity
import com.familywardrobe.app.data.local.OutfitEntity
import com.familywardrobe.app.data.local.OutfitItemEntity
import com.familywardrobe.app.data.local.WearLogEntity
import com.familywardrobe.app.data.local.WearLogItemEntity
import com.familywardrobe.app.domain.model.CaptureStatus
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.Feedback
import com.familywardrobe.app.domain.model.ItemDraft
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.encodeStringList
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.domain.outfit.OutfitFeedbackSignal
import com.familywardrobe.app.domain.outfit.OutfitWeatherSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

data class ManualItemInput(
    val memberId: String,
    val name: String,
    val category: String? = null,
    val colors: List<String> = emptyList(),
    val seasons: List<String> = emptyList(),
    val warmth: Int? = null,
    val formality: Int? = null,
    val brand: String? = null,
    val size: String? = null,
    val priceFen: Long? = null,
    val purchasedAt: Long? = null,
    val location: String? = null,
    val status: String = ItemStatus.IN_USE,
    val notes: String? = null
)

data class ItemSearchFilter(
    val memberId: String? = null,
    val memberIds: Set<String>? = null,
    val categories: Set<String> = emptySet(),
    val seasons: Set<String> = emptySet(),
    val colors: List<String> = emptyList(),
    val warmthMin: Int? = null,
    val warmthMax: Int? = null,
    val formalityMin: Int? = null,
    val formalityMax: Int? = null,
    val locationQuery: String? = null,
    val text: String? = null,
    val statuses: Set<String> = ItemStatus.inWardrobe,
    val notWornForDays: Int? = null,
    val wornWithinDays: Int? = null,
    val limit: Int = 50
)

data class ItemSearchResult(
    val total: Int,
    val items: List<ItemEntity>
)

data class SavedIngest(
    val item: ItemEntity,
    val capture: CaptureEntity
)

data class PendingCaptureSave(
    val capture: CaptureEntity,
    val alreadySaved: Boolean
)

class WardrobeRepository(private val db: AppDatabase) {
    private val itemDao = db.itemDao()
    private val photoDao = db.itemPhotoDao()
    private val outfitDao = db.outfitDao()
    private val wearLogDao = db.wearLogDao()
    private val captureDao = db.captureDao()
    private val memberDao = db.memberDao()

    val wardrobeItems: Flow<List<ItemEntity>> = itemDao.observeInWardrobe()
    val allItems: Flow<List<ItemEntity>> = itemDao.observeAll()
    val photos: Flow<List<ItemPhotoEntity>> = photoDao.observeAll()
    val openCaptures: Flow<List<CaptureEntity>> = captureDao.observeOpen()

    suspend fun getItem(id: String): ItemEntity? = itemDao.getById(id)
    suspend fun photosOf(itemId: String): List<ItemPhotoEntity> = photoDao.getByItem(itemId)
    suspend fun observeItem(id: String): Flow<ItemEntity?> = itemDao.observeById(id)
    suspend fun observePhotosOf(itemId: String): Flow<List<ItemPhotoEntity>> = photoDao.observeByItem(itemId)
    suspend fun observeCaptureList(): Flow<List<CaptureEntity>> = captureDao.observeOpen()

    suspend fun saveManualItem(
        existingId: String?,
        input: ManualItemInput,
        newPhotoPath: String?,
        now: Long = System.currentTimeMillis()
    ): ItemEntity = db.withTransaction {
        val clean = validateInput(input)
        requireActiveMember(clean.memberId)
        val existing = existingId?.let { itemDao.getById(it) }
        val item = if (existing == null) {
            ItemEntity(
                id = UUID.randomUUID().toString(),
                memberId = clean.memberId,
                name = clean.name,
                category = clean.category,
                colorsJson = encodeStringList(clean.colors),
                seasonsJson = encodeStringList(clean.seasons),
                warmth = clean.warmth,
                formality = clean.formality,
                brand = clean.brand,
                size = clean.size,
                priceFen = clean.priceFen,
                purchasedAt = clean.purchasedAt,
                location = clean.location,
                status = clean.status,
                notes = clean.notes,
                createdAt = now,
                updatedAt = now
            )
        } else {
            existing.copy(
                memberId = clean.memberId,
                name = clean.name,
                category = clean.category,
                colorsJson = encodeStringList(clean.colors),
                seasonsJson = encodeStringList(clean.seasons),
                warmth = clean.warmth,
                formality = clean.formality,
                brand = clean.brand,
                size = clean.size,
                priceFen = clean.priceFen,
                purchasedAt = clean.purchasedAt,
                location = clean.location,
                status = clean.status,
                notes = clean.notes,
                updatedAt = now
            )
        }
        if (existing == null) itemDao.insert(item) else itemDao.update(item)
        if (!newPhotoPath.isNullOrBlank()) {
            photoDao.deleteForItem(item.id)
            photoDao.insert(
                ItemPhotoEntity(
                    id = UUID.randomUUID().toString(),
                    itemId = item.id,
                    localPath = newPhotoPath,
                    isPrimary = true,
                    createdAt = now
                )
            )
        }
        item
    }

    suspend fun archiveItem(id: String, now: Long = System.currentTimeMillis()): Boolean =
        db.withTransaction {
            val item = itemDao.getById(id) ?: return@withTransaction false
            if (item.status == ItemStatus.ARCHIVED) return@withTransaction true
            itemDao.update(item.copy(status = ItemStatus.ARCHIVED, updatedAt = now))
            true
        }

    suspend fun searchItems(
        filter: ItemSearchFilter,
        nowMillis: Long = System.currentTimeMillis()
    ): ItemSearchResult {
        val all = itemDao.observeAll().first()
        val lowerText = filter.text?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val lowerLocation = filter.locationQuery?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val filtered = all.asSequence()
            .filter { it.status in filter.statuses }
            .filter { filter.memberId == null || it.memberId == filter.memberId }
            .filter { filter.memberIds == null || it.memberId in filter.memberIds }
            .filter { filter.categories.isEmpty() || (it.category ?: Categories.OTHER) in filter.categories }
            .filter { item ->
                filter.seasons.isEmpty() || parseStringList(item.seasonsJson).let { list ->
                    Seasons.ALL_SEASON in list || filter.seasons.any { s -> s in list }
                }
            }
            .filter { item ->
                filter.colors.isEmpty() || parseStringList(item.colorsJson).let { itemColors ->
                    filter.colors.any { wanted ->
                        itemColors.any { have -> have.contains(wanted.trim()) || wanted.trim().contains(have) }
                    }
                }
            }
            .filter { filter.warmthMin == null || (it.warmth != null && it.warmth >= filter.warmthMin) }
            .filter { filter.warmthMax == null || (it.warmth != null && it.warmth <= filter.warmthMax) }
            .filter { filter.formalityMin == null || (it.formality != null && it.formality >= filter.formalityMin) }
            .filter { filter.formalityMax == null || (it.formality != null && it.formality <= filter.formalityMax) }
            .filter { lowerLocation == null || it.location?.lowercase()?.contains(lowerLocation) == true }
            .filter { item ->
                lowerText == null || listOfNotNull(item.name, item.brand, item.notes, item.location)
                    .any { it.lowercase().contains(lowerText) }
            }
            .filter { item ->
                filter.notWornForDays?.let { days ->
                    val window = days.toLong() * DAY_MILLIS
                    val last = item.lastWornAt
                    if (last != null) nowMillis - last >= window else nowMillis - item.createdAt >= window
                } ?: true
            }
            .filter { item ->
                filter.wornWithinDays?.let { days ->
                    val last = item.lastWornAt
                    last != null && nowMillis - last <= days.toLong() * DAY_MILLIS
                } ?: true
            }
            .toList()
        val sorted = when {
            filter.notWornForDays != null -> filtered.sortedWith(
                compareBy<ItemEntity> { it.lastWornAt ?: Long.MIN_VALUE }.thenBy { it.createdAt }.thenBy { it.id }
            )
            else -> filtered.sortedWith(
                compareByDescending<ItemEntity> { it.createdAt }.thenBy { it.id }
            )
        }
        val limit = filter.limit.coerceIn(1, 200)
        return ItemSearchResult(total = sorted.size, items = sorted.take(limit))
    }

    suspend fun savePendingCapture(
        attachmentId: String,
        uploadPath: String,
        draft: ItemDraft,
        now: Long = System.currentTimeMillis()
    ): PendingCaptureSave = db.withTransaction {
        val existing = captureDao.findBySourceAttachment(attachmentId)
        if (existing != null && existing.status == CaptureStatus.SAVED) {
            return@withTransaction PendingCaptureSave(existing, alreadySaved = true)
        }
        val entity = if (existing != null) {
            existing.copy(
                memberId = draft.memberId,
                mediaUri = uploadPath,
                status = CaptureStatus.NEEDS_CONFIRM,
                aiResultJson = AppJson.encodeToString(draft),
                confidence = draft.confidence,
                processedAt = now
            )
        } else {
            CaptureEntity(
                id = UUID.randomUUID().toString(),
                memberId = draft.memberId,
                mediaUri = uploadPath,
                status = CaptureStatus.NEEDS_CONFIRM,
                aiResultJson = AppJson.encodeToString(draft),
                confidence = draft.confidence,
                sourceAttachmentId = attachmentId,
                createdAt = now,
                processedAt = now
            )
        }
        if (existing != null) captureDao.update(entity) else captureDao.insert(entity)
        PendingCaptureSave(entity, alreadySaved = false)
    }

    suspend fun saveAutoIngest(
        attachmentId: String,
        uploadPath: String,
        itemPhotoPath: String,
        draft: ItemDraft,
        memberId: String,
        now: Long = System.currentTimeMillis()
    ): SavedIngest = db.withTransaction {
        val existing = captureDao.findBySourceAttachment(attachmentId)
        check(existing?.status != CaptureStatus.SAVED) { "这张图片已经入库" }
        requireActiveMember(memberId)
        val finalDraft = validateDraft(draft.copy(memberId = memberId))
        val item = newItemFromDraft(finalDraft, memberId, now)
        itemDao.insert(item)
        photoDao.insert(
            ItemPhotoEntity(
                id = UUID.randomUUID().toString(),
                itemId = item.id,
                localPath = itemPhotoPath,
                isPrimary = true,
                createdAt = now
            )
        )
        val capture = if (existing != null) {
            existing.copy(
                memberId = memberId,
                mediaUri = uploadPath,
                status = CaptureStatus.SAVED,
                aiResultJson = AppJson.encodeToString(finalDraft),
                confidence = finalDraft.confidence,
                resultItemId = item.id,
                processedAt = now
            )
        } else {
            CaptureEntity(
                id = UUID.randomUUID().toString(),
                memberId = memberId,
                mediaUri = uploadPath,
                status = CaptureStatus.SAVED,
                aiResultJson = AppJson.encodeToString(finalDraft),
                confidence = finalDraft.confidence,
                sourceAttachmentId = attachmentId,
                resultItemId = item.id,
                createdAt = now,
                processedAt = now
            )
        }
        if (existing != null) captureDao.update(capture) else captureDao.insert(capture)
        SavedIngest(item, capture)
    }

    suspend fun confirmCapture(
        captureId: String,
        memberId: String,
        draftOverride: ItemDraft? = null,
        itemPhotoPath: String,
        now: Long = System.currentTimeMillis()
    ): ItemEntity? = db.withTransaction {
        val capture = captureDao.getById(captureId) ?: return@withTransaction null
        if (capture.status != CaptureStatus.NEEDS_CONFIRM && capture.status != CaptureStatus.FAILED) {
            return@withTransaction null
        }
        requireActiveMember(memberId)
        val draft = draftOverride ?: decodeJsonOrNull<ItemDraft>(capture.aiResultJson)
        if (draft == null || draft.name.isBlank()) return@withTransaction null
        val finalDraft = validateDraft(draft.copy(memberId = memberId))
        val item = newItemFromDraft(finalDraft, memberId, now)
        itemDao.insert(item)
        photoDao.insert(
            ItemPhotoEntity(
                id = UUID.randomUUID().toString(),
                itemId = item.id,
                localPath = itemPhotoPath,
                isPrimary = true,
                createdAt = now
            )
        )
        captureDao.update(
            capture.copy(
                memberId = memberId,
                status = CaptureStatus.SAVED,
                aiResultJson = AppJson.encodeToString(finalDraft),
                resultItemId = item.id,
                processedAt = now
            )
        )
        item
    }

    suspend fun discardCapture(captureId: String, now: Long = System.currentTimeMillis()) {
        val capture = captureDao.getById(captureId) ?: return
        if (capture.status == CaptureStatus.SAVED) return
        captureDao.update(capture.copy(status = CaptureStatus.DISCARDED, processedAt = now))
    }

    suspend fun undoAutoIngest(captureId: String, itemId: String, now: Long = System.currentTimeMillis()): Boolean =
        db.withTransaction {
            val capture = captureDao.getById(captureId) ?: return@withTransaction false
            val item = itemDao.getById(itemId) ?: return@withTransaction false
            if (capture.status != CaptureStatus.SAVED) return@withTransaction false
            if (itemDao.outfitReferenceCount(itemId) > 0 || itemDao.wearReferenceCount(itemId) > 0) {
                return@withTransaction false
            }
            itemDao.deleteById(itemId)
            captureDao.update(
                capture.copy(
                    status = CaptureStatus.NEEDS_CONFIRM,
                    resultItemId = null,
                    processedAt = now
                )
            )
            true
        }

    suspend fun findCaptureBySource(attachmentId: String): CaptureEntity? =
        captureDao.findBySourceAttachment(attachmentId)

    suspend fun getCapture(id: String): CaptureEntity? = captureDao.getById(id)

    suspend fun acceptOutfit(
        memberId: String,
        itemIds: List<String>,
        weatherJson: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<String, String> = db.withTransaction {
        val items = validatedOutfitItems(memberId, itemIds)
        val outfitId = UUID.randomUUID().toString()
        val logId = UUID.randomUUID().toString()
        val outfit = OutfitEntity(
            id = outfitId,
            memberId = memberId,
            weatherJson = weatherJson,
            feedback = Feedback.LIKED,
            createdAt = nowMillis
        )
        outfitDao.insert(outfit)
        outfitDao.insertItems(items.map { OutfitItemEntity(outfitId, it.id) })
        val epochDay = Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val log = WearLogEntity(
            id = logId,
            memberId = memberId,
            outfitId = outfitId,
            date = epochDay,
            feedback = Feedback.LIKED,
            createdAt = nowMillis
        )
        wearLogDao.insert(log)
        wearLogDao.insertItems(items.map { WearLogItemEntity(logId, it.id) })
        items.forEach { item ->
            itemDao.update(
                item.copy(
                    wearCount = item.wearCount + 1,
                    lastWornAt = nowMillis,
                    updatedAt = nowMillis
                )
            )
        }
        outfitId to logId
    }

    suspend fun recordOutfitFeedback(
        memberId: String,
        itemIds: List<String>,
        weatherJson: String?,
        feedback: String,
        nowMillis: Long = System.currentTimeMillis()
    ): String = db.withTransaction {
        require(feedback in Feedback.set) { "未知反馈" }
        val items = validatedOutfitItems(memberId, itemIds)
        val outfitId = UUID.randomUUID().toString()
        outfitDao.insert(
            OutfitEntity(
                id = outfitId,
                memberId = memberId,
                weatherJson = weatherJson,
                feedback = feedback,
                createdAt = nowMillis
            )
        )
        outfitDao.insertItems(items.map { OutfitItemEntity(outfitId, it.id) })
        outfitId
    }

    suspend fun recentFeedbackSignals(
        memberId: String,
        sinceMillis: Long
    ): List<OutfitFeedbackSignal> {
        val outfits = outfitDao.recentByMember(memberId, sinceMillis)
        return outfits.filter { !it.feedback.isNullOrBlank() }.mapNotNull { outfit ->
            val ids = outfitDao.itemIds(outfit.id)
            if (ids.isEmpty()) return@mapNotNull null
            val weather = decodeJsonOrNull<OutfitWeatherSnapshot>(outfit.weatherJson)
            OutfitFeedbackSignal(
                itemIds = ids,
                feedback = outfit.feedback ?: return@mapNotNull null,
                targetWarmth = weather?.targetWarmth,
                createdAt = outfit.createdAt
            )
        }
    }

    private suspend fun validatedOutfitItems(memberId: String, itemIds: List<String>): List<ItemEntity> {
        val distinctIds = itemIds.distinct()
        require(distinctIds.isNotEmpty()) { "搭配里还没有衣物" }
        requireActiveMember(memberId)
        val items = distinctIds.map { itemDao.getById(it) ?: throw IllegalArgumentException("衣物不存在：$it") }
        require(items.all { it.memberId == memberId }) { "衣物不属于当前成员" }
        require(items.all { it.status in ItemStatus.recommendable }) { "有衣物当前不可穿" }
        return items
    }

    private suspend fun requireActiveMember(memberId: String) {
        val member = memberDao.getById(memberId) ?: throw IllegalArgumentException("成员不存在")
        require(member.archivedAt == null) { "成员已归档" }
    }

    private fun validateInput(input: ManualItemInput): ManualItemInput {
        val name = input.name.trim()
        require(name.isNotEmpty()) { "衣物名称不能为空" }
        require(name.length <= 80) { "衣物名称过长" }
        require(input.category == null || input.category in Categories.set) { "未知品类" }
        require(input.warmth == null || input.warmth in 1..5) { "厚薄需为 1–5" }
        require(input.formality == null || input.formality in 1..5) { "正式度需为 1–5" }
        require(input.size == null || input.size.trim().length <= 24) { "尺码过长（最多 24 个字符）" }
        require(input.priceFen == null || input.priceFen >= 0) { "价格不能为负" }
        require(input.status in ItemStatus.all) { "未知状态" }
        require(input.seasons.all { it in Seasons.set }) { "未知季节" }
        return input.copy(
            name = name,
            colors = input.colors.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            seasons = input.seasons.distinct(),
            brand = input.brand?.trim()?.takeIf { it.isNotEmpty() },
            size = input.size?.trim()?.takeIf { it.isNotEmpty() }?.take(24),
            location = input.location?.trim()?.takeIf { it.isNotEmpty() },
            notes = input.notes?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    private fun validateDraft(draft: ItemDraft): ItemDraft {
        val name = draft.name.trim()
        require(name.isNotEmpty()) { "衣物名称不能为空" }
        val category = draft.category?.takeIf { it in Categories.set } ?: Categories.OTHER
        val warmth = draft.warmth?.takeIf { it in 1..5 }
        val formality = draft.formality?.takeIf { it in 1..5 }
        return draft.copy(
            name = name.take(80),
            category = category,
            colors = draft.colors.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(8),
            seasons = draft.seasons.filter { it in Seasons.set }.distinct(),
            warmth = warmth,
            formality = formality,
            brand = draft.brand?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
            size = draft.size?.trim()?.takeIf { it.isNotEmpty() }?.take(24),
            priceFen = draft.priceFen?.takeIf { it >= 0 },
            location = draft.location?.trim()?.takeIf { it.isNotEmpty() }?.take(80),
            notes = draft.notes?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
            confidence = draft.confidence.coerceIn(0.0, 1.0),
            uncertainties = draft.uncertainties.map { it.trim() }.filter { it.isNotEmpty() }.take(8)
        )
    }

    private fun newItemFromDraft(draft: ItemDraft, memberId: String, now: Long): ItemEntity =
        ItemEntity(
            id = UUID.randomUUID().toString(),
            memberId = memberId,
            name = draft.name,
            category = draft.category,
            colorsJson = encodeStringList(draft.colors),
            seasonsJson = encodeStringList(draft.seasons),
            warmth = draft.warmth,
            formality = draft.formality,
            brand = draft.brand,
            size = draft.size,
            priceFen = draft.priceFen,
            purchasedAt = draft.purchasedAt,
            location = draft.location,
            status = ItemStatus.IN_USE,
            notes = draft.notes,
            createdAt = now,
            updatedAt = now
        )

    companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}
