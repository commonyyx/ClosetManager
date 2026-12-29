package com.familywardrobe.app.skills.builtin

import com.familywardrobe.app.core.AppJson
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.domain.model.ItemBrief
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.services.AppServices
import com.familywardrobe.app.skills.ToolContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

internal suspend fun ToolContext.activeMembers(): List<MemberEntity> =
    services.members.activeMembers.first()

internal suspend fun ToolContext.memberName(memberId: String): String =
    services.members.getMember(memberId)?.name ?: "未知成员"

internal suspend fun AppServices.itemBrief(item: ItemEntity, memberName: String? = null): ItemBrief {
    val photo = wardrobe.photosOf(item.id).firstOrNull { it.isPrimary }?.localPath ?: wardrobe.photosOf(item.id).firstOrNull()?.localPath
    val name = memberName ?: members.getMember(item.memberId)?.name
    return ItemBrief(
        id = item.id,
        name = item.name,
        imagePath = photo,
        memberId = item.memberId,
        memberName = name,
        category = item.category,
        location = item.location
    )
}

internal fun JsonElement.toModelString(): String = AppJson.encodeToString(this)

internal fun memberModel(member: MemberEntity): JsonElement = buildJsonObject {
    put("id", JsonPrimitive(member.id))
    put("name", JsonPrimitive(member.name))
    member.relation?.let { put("relation", JsonPrimitive(it)) }
    member.heightCm?.let { put("heightCm", JsonPrimitive(it)) }
    member.weightKg?.let { put("weightKg", JsonPrimitive(it)) }
    put("sizes", parseMapSafely(member.sizesJson))
    put("preferences", runCatching {
        AppJson.parseToJsonElement(member.preferencesJson ?: "{}")
    }.getOrDefault(buildJsonObject {}))
    put("avoidances", stringArray(parseStringList(member.avoidancesJson)))
}

internal fun itemModel(item: ItemEntity): JsonElement = buildJsonObject {
    put("id", JsonPrimitive(item.id))
    put("name", JsonPrimitive(item.name))
    put("memberId", JsonPrimitive(item.memberId))
    item.category?.let { put("category", JsonPrimitive(it)) }
    put("colors", stringArray(parseStringList(item.colorsJson)))
    put("seasons", stringArray(parseStringList(item.seasonsJson)))
    item.warmth?.let { put("warmth", JsonPrimitive(it)) }
    item.formality?.let { put("formality", JsonPrimitive(it)) }
    item.brand?.let { put("brand", JsonPrimitive(it)) }
    item.priceFen?.let { put("priceFen", JsonPrimitive(it)) }
    item.purchasedAt?.let { put("purchasedAt", JsonPrimitive(it)) }
    item.location?.let { put("location", JsonPrimitive(it)) }
    put("status", JsonPrimitive(item.status))
    item.notes?.let { put("notes", JsonPrimitive(it)) }
    put("wearCount", JsonPrimitive(item.wearCount))
    item.lastWornAt?.let { put("lastWornAt", JsonPrimitive(it)) }
    put("createdAt", JsonPrimitive(item.createdAt))
}

private fun parseMapSafely(json: String?): JsonElement = runCatching {
    AppJson.parseToJsonElement(json ?: "{}")
}.getOrDefault(buildJsonObject {})

private fun stringArray(values: List<String>): JsonArray = buildJsonArray {
    values.forEach { add(JsonPrimitive(it)) }
}

internal fun ItemEntity.isRecommendable(): Boolean = status in ItemStatus.recommendable

internal fun normalizedCategory(value: String?): String? {
    val code = value?.trim()?.uppercase() ?: return null
    return code.takeIf { it in Categories.set }
}
