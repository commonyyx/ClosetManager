package com.familywardrobe.app.skills.builtin

import com.familywardrobe.app.domain.model.CardSpec
import com.familywardrobe.app.domain.model.EntityRefs
import com.familywardrobe.app.domain.model.FactCategory
import com.familywardrobe.app.domain.model.FactReceiptCard
import com.familywardrobe.app.skills.DashboardModuleSpec
import com.familywardrobe.app.skills.SkillManifest
import com.familywardrobe.app.skills.SkillPack
import com.familywardrobe.app.skills.ToolContext
import com.familywardrobe.app.skills.ToolEffect
import com.familywardrobe.app.skills.ToolExecutionResult
import com.familywardrobe.app.skills.ToolHandler
import com.familywardrobe.app.skills.ToolSpec
import com.familywardrobe.app.skills.arrayProp
import com.familywardrobe.app.skills.jsonSchema
import com.familywardrobe.app.skills.stringProp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

class FamilySkill : SkillPack {
    private val listSpec = ToolSpec(
        name = "family.list_members",
        description = "列出当前有效（未归档）的家庭成员及其结构资料。需要成员 id 或姓名时先调用。",
        parameters = jsonSchema(emptyMap())
    )
    private val getSpec = ToolSpec(
        name = "family.get_member",
        description = "读取某位成员的完整档案：身高体重、尺码、偏好、避雷，以及从对话记下的事实。",
        parameters = jsonSchema(
            properties = mapOf("memberId" to stringProp("成员 id")),
            required = listOf("memberId")
        )
    )
    private val rememberSpec = ToolSpec(
        name = "family.remember_fact",
        description = "当用户在对话中明确说出某位成员的额外偏好、避雷、习惯或其他资料时，记录下来。只记录明确陈述，不推断；memberId 必须来自已查询到的成员。相同类别+键会更新旧值。",
        parameters = jsonSchema(
            properties = mapOf(
                "memberId" to stringProp("成员 id"),
                "category" to stringProp("事实类别", FactCategory.all),
                "key" to stringProp("简短主题，如“领型”“上班着装”；不填则用“备注”"),
                "value" to stringProp("用户明确说出的内容，尽量保留原意，例如“不喜欢高领”")
            ),
            required = listOf("memberId", "category", "value")
        ),
        effect = ToolEffect.WRITE,
        policy = "AUTO"
    )

    override val manifest = SkillManifest(
        id = "family",
        name = "家庭档案",
        description = "读取成员资料，记录用户明确说出的偏好、避雷和习惯。",
        examples = listOf("女儿不喜欢高领", "爸爸上班要穿正式一点", "我比较怕冷"),
        tools = listOf(listSpec, getSpec, rememberSpec),
        dataScopes = listOf("members", "member_facts", "preferences"),
        dashboardModules = listOf(
            DashboardModuleSpec("family_chips", "成员切换", 5, "顶部成员 Chips 与成员详情入口")
        )
    )

    override fun handlers(): List<ToolHandler> = listOf(ListMembers(), GetMember(), RememberFact())

    private inner class ListMembers : ToolHandler {
        override val skillId = "family"
        override val spec = listSpec
        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val members = context.activeMembers()
            val payload = buildJsonArray {
                members.forEach { member ->
                    val facts = context.services.members.factsOf(member.id)
                    add(
                        buildJsonObject {
                            put("profile", memberModel(member))
                            put("factsCount", JsonPrimitive(facts.size))
                        }
                    )
                }
            }
            val model = buildJsonObject { put("members", payload) }.toModelString()
            return ToolExecutionResult(
                modelContent = model,
                refs = EntityRefs(memberIds = members.map { it.id })
            )
        }
    }

    private inner class GetMember : ToolHandler {
        override val skillId = "family"
        override val spec = getSpec
        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val memberId = arguments.optString("memberId") ?: return error("MISSING_MEMBER_ID", "缺少成员 id")
            val member = context.services.members.getMember(memberId)
                ?.takeIf { it.archivedAt == null }
                ?: return error("MEMBER_NOT_FOUND", "没有找到这位有效成员")
            val facts = context.services.members.factsOf(member.id)
            val factsJson = buildJsonArray {
                facts.forEach { fact ->
                    add(
                        buildJsonObject {
                            put("id", JsonPrimitive(fact.id))
                            put("category", JsonPrimitive(fact.category))
                            put("key", JsonPrimitive(fact.key))
                            put("value", JsonPrimitive(fact.value))
                            put("source", JsonPrimitive(fact.source))
                            put("updatedAt", JsonPrimitive(fact.updatedAt))
                        }
                    )
                }
            }
            val model = buildJsonObject {
                put("profile", memberModel(member))
                put("facts", factsJson)
            }.toModelString()
            return ToolExecutionResult(
                modelContent = model,
                refs = EntityRefs(memberIds = listOf(member.id), factIds = facts.map { it.id })
            )
        }
    }

    private inner class RememberFact : ToolHandler {
        override val skillId = "family"
        override val spec = rememberSpec

        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val memberId = arguments.optString("memberId") ?: return error("MISSING_MEMBER_ID", "缺少成员 id")
            val member = context.services.members.getMember(memberId)
                ?.takeIf { it.archivedAt == null }
                ?: return error("MEMBER_NOT_FOUND", "没有找到这位有效成员，请先调用 family.list_members")
            val category = arguments.optString("category")?.uppercase()
                ?: return error("MISSING_CATEGORY", "缺少事实类别")
            if (category !in FactCategory.set) return error("INVALID_CATEGORY", "未知的事实类别")
            val value = arguments.optString("value") ?: return error("MISSING_VALUE", "缺少事实内容")
            if (value.length > 300) return error("VALUE_TOO_LONG", "事实内容请控制在 300 字以内")
            val key = arguments.optString("key") ?: "备注"
            if (key.length > 40) return error("KEY_TOO_LONG", "主题请控制在 40 字以内")
            val change = context.services.members.upsertFact(
                memberId = memberId,
                category = category,
                key = key,
                value = value,
                source = "DIALOG",
                sourceMessageId = context.userMessageId
            )
            val previous = change.previous
            val undo = buildJsonObject {
                put("factId", JsonPrimitive(change.fact.id))
                put("created", JsonPrimitive(change.created))
                if (previous != null) {
                    put("previousCategory", JsonPrimitive(previous.category))
                    put("previousKey", JsonPrimitive(previous.key))
                    put("previousValue", JsonPrimitive(previous.value))
                }
            }
            val cards: List<CardSpec> = listOf(
                FactReceiptCard(
                    invocationId = context.invocationId,
                    factId = change.fact.id,
                    memberId = member.id,
                    memberName = member.name,
                    category = category,
                    key = change.fact.key,
                    value = value,
                    undoable = true
                )
            )
            val model = buildJsonObject {
                put("status", JsonPrimitive("saved"))
                put("factId", JsonPrimitive(change.fact.id))
                put("memberId", JsonPrimitive(member.id))
                put("memberName", JsonPrimitive(member.name))
                put("category", JsonPrimitive(category))
                put("key", JsonPrimitive(change.fact.key))
                put("value", JsonPrimitive(value))
                put("updated", JsonPrimitive(!change.created))
            }.toModelString()
            return ToolExecutionResult(
                modelContent = model,
                cards = cards,
                refs = EntityRefs(memberIds = listOf(member.id), factIds = listOf(change.fact.id)),
                undoJson = undo
            )
        }

        override suspend fun undo(context: ToolContext, undo: JsonObject): Boolean {
            val factId = undo.optString("factId") ?: return false
            val created = undo.optBool("created") ?: false
            if (created) {
                context.services.members.deleteFact(factId)
                return true
            }
            val previousCategory = undo.optString("previousCategory") ?: return false
            val previousKey = undo.optString("previousKey") ?: return false
            val previousValue = undo.optString("previousValue") ?: return false
            context.services.members.editFact(factId, previousCategory, previousKey, previousValue)
            return true
        }
    }

    private fun error(code: String, message: String): ToolExecutionResult =
        ToolExecutionResult(modelContent = "错误：$message", errorCode = code, ok = false)
}
