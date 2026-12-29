package com.familywardrobe.app.data.repo

import com.familywardrobe.app.core.AppJson
import com.familywardrobe.app.core.decodeJsonOrNull
import com.familywardrobe.app.data.local.AppDatabase
import com.familywardrobe.app.data.local.ChatMessageEntity
import com.familywardrobe.app.data.local.ToolInvocationEntity
import com.familywardrobe.app.domain.model.CardSpec
import com.familywardrobe.app.domain.model.EntityRefs
import com.familywardrobe.app.domain.model.MessageAttachment
import com.familywardrobe.app.domain.model.MessageRole
import com.familywardrobe.app.domain.model.MessageStatus
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

class ConversationRepository(private val db: AppDatabase) {
    private val chatDao = db.chatDao()
    private val toolDao = db.toolInvocationDao()

    val messages: Flow<List<ChatMessageEntity>> = chatDao.observeAll()
    val invocations: Flow<List<ToolInvocationEntity>> = toolDao.observeAll()

    suspend fun createMessage(
        role: String,
        text: String,
        attachments: List<MessageAttachment> = emptyList(),
        cards: List<CardSpec> = emptyList(),
        refs: EntityRefs = EntityRefs(),
        status: String = MessageStatus.COMPLETE,
        errorCode: String? = null,
        id: String = UUID.randomUUID().toString(),
        now: Long = System.currentTimeMillis()
    ): ChatMessageEntity {
        val entity = ChatMessageEntity(
            id = id,
            role = role,
            text = text,
            attachmentsJson = AppJson.encodeToString(attachments),
            cardsJson = encodeCards(cards),
            entityRefsJson = AppJson.encodeToString(refs),
            status = status,
            errorCode = errorCode,
            createdAt = now
        )
        chatDao.insert(entity)
        return entity
    }

    suspend fun createUserMessage(
        text: String,
        attachments: List<MessageAttachment>,
        now: Long = System.currentTimeMillis()
    ): ChatMessageEntity = createMessage(
        role = MessageRole.USER,
        text = text,
        attachments = attachments,
        status = MessageStatus.COMPLETE,
        now = now
    )

    suspend fun updateMessage(entity: ChatMessageEntity) = chatDao.update(entity)
    suspend fun getMessage(id: String): ChatMessageEntity? = chatDao.getById(id)
    suspend fun recentMessages(limit: Int): List<ChatMessageEntity> = chatDao.recent(limit)

    suspend fun recordInvocation(entity: ToolInvocationEntity) = toolDao.insert(entity)
    suspend fun updateInvocation(entity: ToolInvocationEntity) = toolDao.update(entity)
    suspend fun getInvocation(id: String): ToolInvocationEntity? = toolDao.getById(id)

    companion object {
        fun encodeCards(cards: List<CardSpec>): String = AppJson.encodeToString(cards)
        fun decodeCards(json: String?): List<CardSpec> =
            json?.let { runCatching { AppJson.decodeFromString<List<CardSpec>>(it) }.getOrNull() } ?: emptyList()

        fun decodeAttachments(json: String?): List<MessageAttachment> =
            json?.let { runCatching { AppJson.decodeFromString<List<MessageAttachment>>(it) }.getOrNull() } ?: emptyList()

        fun encodeAttachments(attachments: List<MessageAttachment>): String = AppJson.encodeToString(attachments)

        fun decodeRefs(json: String?): EntityRefs = decodeJsonOrNull(json) ?: EntityRefs()

        fun encodeRefs(refs: EntityRefs): String = AppJson.encodeToString(refs)
    }
}
