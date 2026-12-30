package com.familywardrobe.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.familywardrobe.app.domain.model.CaptureStatus
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.MessageStatus

@Entity(
    tableName = "members",
    indices = [Index("archivedAt")]
)
data class MemberEntity(
    @PrimaryKey val id: String,
    val name: String,
    val relation: String? = null,
    val avatarColor: String = "#B45638",
    val heightCm: Int? = null,
    val weightKg: Double? = null,
    val sizesJson: String? = null,
    val preferencesJson: String? = null,
    val avoidancesJson: String? = null,
    val sortOrder: Int = 0,
    val archivedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "items",
    foreignKeys = [
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["id"],
            childColumns = ["memberId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("memberId"), Index("status"), Index("lastWornAt")]
)
data class ItemEntity(
    @PrimaryKey val id: String,
    val memberId: String,
    val name: String,
    val category: String? = null,
    val colorsJson: String = "[]",
    val seasonsJson: String = "[]",
    val warmth: Int? = null,
    val formality: Int? = null,
    val brand: String? = null,
    val size: String? = null,
    val priceFen: Long? = null,
    val purchasedAt: Long? = null,
    val location: String? = null,
    val status: String = ItemStatus.IN_USE,
    val notes: String? = null,
    val embedding: ByteArray? = null,
    val wearCount: Int = 0,
    val lastWornAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "item_photos",
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("itemId")]
)
data class ItemPhotoEntity(
    @PrimaryKey val id: String,
    val itemId: String,
    val localPath: String,
    val cutoutPath: String? = null,
    val isPrimary: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "outfits",
    foreignKeys = [
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["id"],
            childColumns = ["memberId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("memberId"), Index("createdAt")]
)
data class OutfitEntity(
    @PrimaryKey val id: String,
    val memberId: String,
    val occasion: String? = null,
    val weatherJson: String? = null,
    val feedback: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "outfit_items",
    primaryKeys = ["outfitId", "itemId"],
    foreignKeys = [
        ForeignKey(
            entity = OutfitEntity::class,
            parentColumns = ["id"],
            childColumns = ["outfitId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("itemId")]
)
data class OutfitItemEntity(
    val outfitId: String,
    val itemId: String
)

@Entity(
    tableName = "wear_logs",
    foreignKeys = [
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["id"],
            childColumns = ["memberId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = OutfitEntity::class,
            parentColumns = ["id"],
            childColumns = ["outfitId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("memberId"), Index("outfitId"), Index("date")]
)
data class WearLogEntity(
    @PrimaryKey val id: String,
    val memberId: String,
    val outfitId: String? = null,
    val date: Long,
    val feedback: String? = null,
    val notes: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "wear_log_items",
    primaryKeys = ["wearLogId", "itemId"],
    foreignKeys = [
        ForeignKey(
            entity = WearLogEntity::class,
            parentColumns = ["id"],
            childColumns = ["wearLogId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("itemId")]
)
data class WearLogItemEntity(
    val wearLogId: String,
    val itemId: String
)

@Entity(
    tableName = "captures",
    foreignKeys = [
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["id"],
            childColumns = ["memberId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("memberId"), Index("status"), Index("sourceAttachmentId")]
)
data class CaptureEntity(
    @PrimaryKey val id: String,
    val memberId: String? = null,
    val mediaUri: String,
    val mediaType: String = "image/jpeg",
    val status: String = CaptureStatus.PENDING,
    val aiResultJson: String? = null,
    val confidence: Double? = null,
    val sourceAttachmentId: String? = null,
    val resultItemId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val processedAt: Long? = null
)

@Entity(
    tableName = "chat_messages",
    indices = [Index("createdAt"), Index("status")]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val role: String,
    val text: String = "",
    val attachmentsJson: String = "[]",
    val cardsJson: String = "[]",
    val entityRefsJson: String = "{}",
    val status: String = MessageStatus.COMPLETE,
    val errorCode: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "tool_invocations",
    indices = [Index("turnId"), Index("toolName"), Index("idempotencyKey")]
)
data class ToolInvocationEntity(
    @PrimaryKey val id: String,
    val turnId: String,
    val skillId: String,
    val toolName: String,
    val argsJson: String,
    val resultJson: String? = null,
    val status: String,
    val errorCode: String? = null,
    val idempotencyKey: String? = null,
    val undoJson: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "member_facts",
    foreignKeys = [
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["id"],
            childColumns = ["memberId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["memberId", "category", "key"], unique = true)]
)
data class MemberFactEntity(
    @PrimaryKey val id: String,
    val memberId: String,
    val category: String,
    val key: String,
    val value: String,
    val source: String = "DIALOG",
    val sourceMessageId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
