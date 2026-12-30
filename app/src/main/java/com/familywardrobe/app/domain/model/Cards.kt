package com.familywardrobe.app.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MessageAttachment(
    val id: String,
    val path: String,
    val mimeType: String = "image/jpeg",
    val kind: String = "IMAGE"
)

@Serializable
data class EntityRefs(
    val itemIds: List<String> = emptyList(),
    val captureIds: List<String> = emptyList(),
    val memberIds: List<String> = emptyList(),
    val factIds: List<String> = emptyList()
)

@Serializable
data class ItemDraft(
    val name: String = "",
    val memberId: String? = null,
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
    val notes: String? = null,
    val confidence: Double = 0.0,
    val uncertainties: List<String> = emptyList(),
    val reviewQuestion: String? = null
)

@Serializable
data class ItemBrief(
    val id: String,
    val name: String,
    val imagePath: String? = null,
    val memberId: String? = null,
    val memberName: String? = null,
    val category: String? = null,
    val location: String? = null
)

@Serializable
data class OutfitItemBrief(
    val itemId: String,
    val name: String,
    val imagePath: String? = null,
    val category: String? = null
)

@Serializable
sealed interface CardSpec

@Serializable
@SerialName("ingest_receipt")
data class IngestReceiptCard(
    val invocationId: String?,
    val items: List<ItemBrief>,
    val undoable: Boolean = invocationId != null
) : CardSpec

@Serializable
@SerialName("review")
data class ReviewCard(
    val captureId: String,
    val imagePath: String,
    val draft: ItemDraft,
    val question: String,
    val memberName: String? = null
) : CardSpec

@Serializable
@SerialName("item_list")
data class ItemListCard(
    val title: String,
    val summary: String,
    val total: Int,
    val items: List<ItemBrief>
) : CardSpec

@Serializable
@SerialName("fact_receipt")
data class FactReceiptCard(
    val invocationId: String?,
    val factId: String,
    val memberId: String,
    val memberName: String,
    val category: String,
    val key: String,
    val value: String,
    val undoable: Boolean = invocationId != null
) : CardSpec

@Serializable
@SerialName("outfit")
data class OutfitCard(
    val memberId: String,
    val memberName: String,
    val items: List<OutfitItemBrief>,
    val reason: String,
    val weatherSummary: String? = null,
    val targetWarmth: Int? = null,
    val complete: Boolean = true
) : CardSpec

@Serializable
@SerialName("overview")
data class OverviewCard(
    val heading: String,
    val totalItems: Int,
    val memberCount: Int,
    val idleCount: Int,
    val categoryCounts: Map<String, Int> = emptyMap()
) : CardSpec

@Serializable
@SerialName("insight_list")
data class InsightListCard(
    val heading: String,
    val insights: List<InsightBrief>
) : CardSpec

@Serializable
@SerialName("info")
data class InfoCard(
    val title: String,
    val message: String,
    val tone: String = "INFO"
) : CardSpec

@Serializable
data class InsightBrief(
    val id: String,
    val title: String,
    val summary: String,
    val detail: String = "",
    val itemIds: List<String> = emptyList(),
    val memberId: String? = null
)
