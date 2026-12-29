package com.familywardrobe.app.data.repo

import com.familywardrobe.app.data.local.MemberDao
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.data.local.MemberFactDao
import com.familywardrobe.app.data.local.MemberFactEntity
import com.familywardrobe.app.data.prefs.AppPreferences
import com.familywardrobe.app.domain.model.MemberDraft
import com.familywardrobe.app.domain.model.MemberPreferences
import com.familywardrobe.app.domain.model.encodeMemberPreferences
import com.familywardrobe.app.domain.model.encodeStringList
import com.familywardrobe.app.domain.model.encodeStringMap
import com.familywardrobe.app.domain.model.parseMemberPreferences
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.domain.model.parseStringMap
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class FactChange(
    val fact: MemberFactEntity,
    val previous: MemberFactEntity?,
    val created: Boolean
)

class MemberRepository(
    private val memberDao: MemberDao,
    private val factDao: MemberFactDao,
    private val preferences: AppPreferences
) {
    val activeMembers: Flow<List<MemberEntity>> = memberDao.observeActive()
    val allMembers: Flow<List<MemberEntity>> = memberDao.observeAll()
    val appPrefs = preferences.prefs

    suspend fun getMember(id: String): MemberEntity? = memberDao.getById(id)

    suspend fun createMember(draft: MemberDraft, now: Long = System.currentTimeMillis()): MemberEntity {
        val entity = draft.toEntity(
            id = UUID.randomUUID().toString(),
            sortOrder = memberDao.nextSortOrder(),
            now = now
        )
        memberDao.insert(entity)
        return entity
    }

    suspend fun updateMember(draft: MemberDraft, now: Long = System.currentTimeMillis()): MemberEntity {
        val id = requireNotNull(draft.id) { "更新成员需要 id" }
        val existing = requireNotNull(memberDao.getById(id)) { "成员不存在" }
        val updated = existing.copy(
            name = draft.name.validName(),
            relation = draft.relation.nullIfBlank(),
            avatarColor = draft.avatarColor,
            heightCm = draft.heightCm.validHeight(),
            weightKg = draft.weightKg.validWeight(),
            sizesJson = encodeStringMap(draft.sizes.filterValues { it.isNotBlank() }),
            preferencesJson = encodeMemberPreferences(draft.preferences),
            avoidancesJson = encodeStringList(draft.avoidances.map { it.trim() }.filter { it.isNotEmpty() }.distinct()),
            updatedAt = now
        )
        memberDao.update(updated)
        return updated
    }

    suspend fun archiveMember(id: String, now: Long = System.currentTimeMillis()) {
        val existing = memberDao.getById(id) ?: return
        memberDao.update(existing.copy(archivedAt = now, updatedAt = now))
    }

    suspend fun restoreMember(id: String, now: Long = System.currentTimeMillis()) {
        val existing = memberDao.getById(id) ?: return
        memberDao.update(existing.copy(archivedAt = null, updatedAt = now))
    }

    suspend fun setSelectedMember(id: String) = preferences.setLastSelectedMemberId(id)

    fun facts(memberId: String): Flow<List<MemberFactEntity>> = factDao.observeByMember(memberId)

    suspend fun factsOf(memberId: String): List<MemberFactEntity> = factDao.getByMember(memberId)

    suspend fun upsertFact(
        memberId: String,
        category: String,
        key: String,
        value: String,
        source: String = "DIALOG",
        sourceMessageId: String? = null,
        now: Long = System.currentTimeMillis()
    ): FactChange {
        val cleanKey = key.trim().ifBlank { "备注" }
        val cleanValue = value.trim()
        require(cleanValue.isNotEmpty()) { "事实内容不能为空" }
        require(category in com.familywardrobe.app.domain.model.FactCategory.set) { "未知的事实类别" }
        val existing = factDao.find(memberId, category, cleanKey)
        return if (existing != null) {
            val updated = existing.copy(
                value = cleanValue,
                source = source,
                sourceMessageId = sourceMessageId,
                updatedAt = now
            )
            factDao.update(updated)
            FactChange(updated, existing, created = false)
        } else {
            val entity = MemberFactEntity(
                id = UUID.randomUUID().toString(),
                memberId = memberId,
                category = category,
                key = cleanKey,
                value = cleanValue,
                source = source,
                sourceMessageId = sourceMessageId,
                createdAt = now,
                updatedAt = now
            )
            factDao.insert(entity)
            FactChange(entity, null, created = true)
        }
    }

    suspend fun undoFactChange(change: FactChange) {
        if (change.created) {
            factDao.deleteById(change.fact.id)
        } else if (change.previous != null) {
            factDao.update(change.previous)
        }
    }

    suspend fun deleteFact(id: String) = factDao.deleteById(id)

    suspend fun editFact(id: String, category: String, key: String, value: String, now: Long = System.currentTimeMillis()) {
        val existing = factDao.getById(id) ?: return
        val cleanKey = key.trim().ifBlank { "备注" }
        val cleanValue = value.trim()
        require(cleanValue.isNotEmpty()) { "事实内容不能为空" }
        require(category in com.familywardrobe.app.domain.model.FactCategory.set) { "未知的事实类别" }
        factDao.update(existing.copy(category = category, key = cleanKey, value = cleanValue, updatedAt = now))
    }

    suspend fun clearDismissedInsights() = preferences.clearDismissedInsights()
}

fun MemberEntity.toDraft(): MemberDraft = MemberDraft(
    id = id,
    name = name,
    relation = relation,
    avatarColor = avatarColor,
    heightCm = heightCm,
    weightKg = weightKg,
    sizes = parseStringMap(sizesJson),
    preferences = parseMemberPreferences(preferencesJson),
    avoidances = parseStringList(avoidancesJson)
)

private fun MemberDraft.toEntity(id: String, sortOrder: Int, now: Long): MemberEntity = MemberEntity(
    id = id,
    name = name.validName(),
    relation = relation.nullIfBlank(),
    avatarColor = avatarColor,
    heightCm = heightCm.validHeight(),
    weightKg = weightKg.validWeight(),
    sizesJson = encodeStringMap(sizes.filterValues { it.isNotBlank() }),
    preferencesJson = encodeMemberPreferences(preferences),
    avoidancesJson = encodeStringList(avoidances.map { it.trim() }.filter { it.isNotEmpty() }.distinct()),
    sortOrder = sortOrder,
    createdAt = now,
    updatedAt = now
)

private fun String.validName(): String {
    val value = trim()
    require(value.isNotEmpty()) { "成员名称不能为空" }
    require(value.length <= 30) { "成员名称过长" }
    return value
}

private fun String?.nullIfBlank(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

private fun Int?.validHeight(): Int? {
    if (this == null) return null
    require(this in 40..250) { "身高需在 40–250 cm 之间" }
    return this
}

private fun Double?.validWeight(): Double? {
    if (this == null) return null
    require(this in 3.0..400.0) { "体重需在 3–400 kg 之间" }
    return this
}
