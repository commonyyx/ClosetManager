package com.familywardrobe.app.skills

import com.familywardrobe.app.core.AppJson
import com.familywardrobe.app.data.local.ToolInvocationEntity
import com.familywardrobe.app.data.prefs.AppPreferences
import com.familywardrobe.app.domain.model.EntityRefs
import com.familywardrobe.app.domain.model.MessageAttachment
import com.familywardrobe.app.domain.model.ToolStatus
import com.familywardrobe.app.services.AppServices
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import java.util.UUID
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

class ToolRuntime(
    private val registry: SkillRegistry,
    private val services: AppServices
) {
    suspend fun execute(
        turnId: String,
        userMessageId: String,
        toolName: String,
        rawArguments: String,
        attachments: List<MessageAttachment>,
        disabledSkillIds: Set<String>? = null,
        currentFocus: String? = null,
        now: Long = System.currentTimeMillis()
    ): ToolExecutionResult {
        val disabled = disabledSkillIds ?: services.prefs.prefs.first().disabledSkillIds
        val invocationId = UUID.randomUUID().toString()
        val handler = registry.handler(toolName, disabled)
        if (handler == null) {
            return ToolExecutionResult(
                modelContent = "工具 $toolName 当前不可用或不存在。",
                errorCode = "TOOL_NOT_FOUND",
                ok = false
            )
        }
        val args = runCatching { AppJson.parseToJsonElement(rawArguments.ifBlank { "{}" }).jsonObject }
            .getOrElse {
                return finishError(
                    handler, invocationId, turnId, rawArguments, "INVALID_ARGUMENTS",
                    "参数不是合法的 JSON 对象", now
                )
            }
        SchemaValidator.validate(handler.spec.parameters, args)?.let { message ->
            return finishError(handler, invocationId, turnId, rawArguments, "INVALID_ARGUMENTS", message, now)
        }
        val focus = currentFocus ?: services.prefs.prefs.first().lastSelectedMemberId
        val context = ToolContext(
            services = services,
            turnId = turnId,
            userMessageId = userMessageId,
            currentFocus = focus,
            attachments = attachments,
            invocationId = invocationId
        )
        val result = runCatching { handler.execute(context, args) }.getOrElse { error ->
            finishError(
                handler, invocationId, turnId, AppJson.encodeToString(args), "TOOL_FAILED",
                error.message ?: "工具执行失败", now
            )
        }
        val status = if (result.ok) ToolStatus.OK else ToolStatus.ERROR
        runCatching {
            services.conversation.recordInvocation(
                ToolInvocationEntity(
                    id = invocationId,
                    turnId = turnId,
                    skillId = handler.skillId,
                    toolName = handler.spec.name,
                    argsJson = AppJson.encodeToString(args),
                    resultJson = AppJson.encodeToString(result.modelContent),
                    status = status,
                    errorCode = result.errorCode,
                    undoJson = result.undoJson?.let { AppJson.encodeToString(it) },
                    createdAt = now
                )
            )
        }
        return result
    }

    private suspend fun finishError(
        handler: ToolHandler,
        invocationId: String,
        turnId: String,
        args: String,
        code: String,
        message: String,
        now: Long
    ): ToolExecutionResult {
        runCatching {
            services.conversation.recordInvocation(
                ToolInvocationEntity(
                    id = invocationId,
                    turnId = turnId,
                    skillId = handler.skillId,
                    toolName = handler.spec.name,
                    argsJson = args,
                    resultJson = AppJson.encodeToString(message),
                    status = ToolStatus.ERROR,
                    errorCode = code,
                    createdAt = now
                )
            )
        }
        return ToolExecutionResult(modelContent = "工具调用失败：$message", errorCode = code, ok = false)
    }

    suspend fun undo(
        invocationId: String,
        disabledSkillIds: Set<String>? = null,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        val services = this.services
        val disabled = disabledSkillIds ?: services.prefs.prefs.first().disabledSkillIds
        val invocation = services.conversation.getInvocation(invocationId) ?: return false
        if (invocation.status != ToolStatus.OK) return false
        val handler = registry.handler(invocation.toolName, disabled) ?: return false
        val undo = invocation.undoJson?.let { runCatching { AppJson.parseToJsonElement(it).jsonObject }.getOrNull() } ?: return false
        val focus = services.prefs.prefs.first().lastSelectedMemberId
        val context = ToolContext(
            services = services,
            turnId = invocation.turnId,
            userMessageId = invocation.turnId,
            currentFocus = focus,
            attachments = emptyList(),
            invocationId = invocation.id
        )
        val ok = runCatching { handler.undo(context, undo) }.getOrDefault(false)
        if (ok) {
            services.conversation.updateInvocation(
                invocation.copy(status = ToolStatus.UNDONE, resultJson = JsonPrimitive("UNDONE").toString())
            )
        }
        return ok
    }
}
