package com.familywardrobe.app.skills

import com.familywardrobe.app.domain.model.CardSpec
import com.familywardrobe.app.domain.model.EntityRefs
import com.familywardrobe.app.domain.model.MessageAttachment
import com.familywardrobe.app.services.AppServices
import kotlinx.serialization.json.JsonObject

object ToolEffect {
    const val READ = "READ"
    const val WRITE = "WRITE"
}

object ToolPolicy {
    const val AUTO = "AUTO"
    const val WHEN_UNCERTAIN = "WHEN_UNCERTAIN"
    const val ALWAYS_CONFIRM = "ALWAYS_CONFIRM"
}

data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: JsonObject,
    val effect: String = ToolEffect.READ,
    val policy: String = ToolPolicy.AUTO
)

data class DashboardModuleSpec(
    val id: String,
    val title: String,
    val order: Int,
    val description: String
)

data class SkillManifest(
    val id: String,
    val name: String,
    val description: String,
    val examples: List<String>,
    val tools: List<ToolSpec>,
    val dashboardModules: List<DashboardModuleSpec> = emptyList(),
    /**
     * Data domains this skill reads or writes, e.g. "items", "member_facts", "preferences".
     * First-round skills are trusted built-ins; the list is a declared contract, not a sandbox
     * for arbitrary downloaded code (which is intentionally unsupported).
     */
    val dataScopes: List<String> = emptyList(),
    val canDisable: Boolean = true
)

interface SkillPack {
    val manifest: SkillManifest
    fun handlers(): List<ToolHandler>
}

data class ToolContext(
    val services: AppServices,
    val turnId: String,
    val userMessageId: String,
    val currentFocus: String,
    val attachments: List<MessageAttachment>,
    val invocationId: String
)

data class ToolExecutionResult(
    val modelContent: String,
    val cards: List<CardSpec> = emptyList(),
    val refs: EntityRefs = EntityRefs(),
    val undoJson: JsonObject? = null,
    val errorCode: String? = null,
    val ok: Boolean = true
)

interface ToolHandler {
    val skillId: String
    val spec: ToolSpec
    suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult
    suspend fun undo(context: ToolContext, undo: JsonObject): Boolean = false
}
