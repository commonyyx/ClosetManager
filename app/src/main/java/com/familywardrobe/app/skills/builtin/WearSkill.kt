package com.familywardrobe.app.skills.builtin

import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import com.familywardrobe.app.domain.model.Feedback
import com.familywardrobe.app.domain.model.InfoCard
import com.familywardrobe.app.domain.outfit.currentOutfitWeatherJson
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class WearSkill : SkillPack {
    private val acceptSpec = ToolSpec(
        name = "wear_accept",
        description = "用户明确表示今天已经穿了某套搭配时，记录穿着并增加衣物穿着次数。只有明确确认“就这套/今天穿这套/已经穿了”才调用，不能因为用户只是请求推荐就调用。itemIds 必须来自之前的 outfit_suggest 结果或用户明确指定的已有单品；memberId 不填则使用当前具体成员视角。",
        parameters = jsonSchema(
            properties = mapOf(
                "memberId" to stringProp("成员 id；不填则用当前具体成员视角"),
                "itemIds" to arrayProp(stringProp("衣物 id"), "这套里的衣物 id，来自推荐或用户明确指定")
            ),
            required = listOf("itemIds")
        ),
        effect = ToolEffect.WRITE,
        policy = "AUTO"
    )
    private val feedbackSpec = ToolSpec(
        name = "wear_feedback",
        description = "用户对刚推荐的一套给出不合适反馈时记录：换一套=REJECTED，太热=TOO_HOT，太冷=TOO_COLD，不合适/不喜欢=NOT_SUITABLE。不写穿着记录；反馈会用于后续推荐。",
        parameters = jsonSchema(
            properties = mapOf(
                "memberId" to stringProp("成员 id；不填则用当前具体成员视角"),
                "itemIds" to arrayProp(stringProp("衣物 id"), "被反馈的搭配单品，来自推荐结果"),
                "feedback" to stringProp("反馈代码", listOf(Feedback.REJECTED, Feedback.TOO_HOT, Feedback.TOO_COLD, Feedback.NOT_SUITABLE))
            ),
            required = listOf("itemIds", "feedback")
        ),
        effect = ToolEffect.WRITE,
        policy = "AUTO"
    )

    override val manifest = SkillManifest(
        id = "wear",
        name = "穿着与反馈",
        description = "记录已经发生的穿着和对搭配的反馈，让下次推荐更合适。",
        examples = listOf("就这套", "今天穿了这套", "这套太热了", "换一套"),
        tools = listOf(acceptSpec, feedbackSpec),
        dataScopes = listOf("members", "items", "outfits", "wear_logs", "preferences", "weather_cache")
    )

    override fun handlers(): List<ToolHandler> = listOf(AcceptHandler(), FeedbackHandler())

    private inner class AcceptHandler : ToolHandler {
        override val skillId = "wear"
        override val spec = acceptSpec
        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val itemIds = arguments.optStringList("itemIds")
            if (itemIds.isEmpty()) return error("MISSING_ITEM_IDS", "缺少这套搭配的 itemIds，请先调用 outfit_suggest 或询问用户")
            val member = resolveMember(context, arguments.optString("memberId"))
                ?: return error("NEEDS_MEMBER", "不确定是家里哪位成员穿的；当前视角是全家，请先确认成员")
            val weatherJson = context.services.currentOutfitWeatherJson()
            val result = runCatching {
                context.services.wardrobe.acceptOutfit(member.id, itemIds, weatherJson)
            }.getOrElse { e ->
                return error("WEAR_SAVE_FAILED", e.message ?: "穿着记录保存失败")
            }
            val card = InfoCard(
                title = "已记录穿着",
                message = "已为${member.name}记录今天这套（${itemIds.size} 件）。下次推荐会记住这次选择。",
                tone = "SUCCESS"
            )
            val model = buildJsonObject {
                put("status", JsonPrimitive("saved"))
                put("memberId", JsonPrimitive(member.id))
                put("memberName", JsonPrimitive(member.name))
                put("outfitId", JsonPrimitive(result.first))
                put("wearLogId", JsonPrimitive(result.second))
                put("itemIds", kotlinx.serialization.json.buildJsonArray { itemIds.forEach { add(JsonPrimitive(it)) } })
                put("dateEpochDay", JsonPrimitive(java.time.LocalDate.now().toEpochDay()))
            }.toModelString()
            return ToolExecutionResult(
                modelContent = model,
                cards = listOf(card),
                refs = com.familywardrobe.app.domain.model.EntityRefs(itemIds = itemIds, memberIds = listOf(member.id))
            )
        }
    }

    private inner class FeedbackHandler : ToolHandler {
        override val skillId = "wear"
        override val spec = feedbackSpec
        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val itemIds = arguments.optStringList("itemIds")
            if (itemIds.isEmpty()) return error("MISSING_ITEM_IDS", "缺少被反馈搭配的 itemIds")
            val feedback = arguments.optString("feedback")?.uppercase()?.takeIf { it in Feedback.set && it != Feedback.LIKED }
                ?: return error("INVALID_FEEDBACK", "反馈代码必须是 REJECTED/TOO_HOT/TOO_COLD/NOT_SUITABLE")
            val member = resolveMember(context, arguments.optString("memberId"))
                ?: return error("NEEDS_MEMBER", "不确定是家里哪位成员的搭配；当前视角是全家，请先确认成员")
            val weatherJson = context.services.currentOutfitWeatherJson()
            val result = runCatching {
                context.services.wardrobe.recordOutfitFeedback(member.id, itemIds, weatherJson, feedback)
            }.getOrElse { e -> return error("FEEDBACK_SAVE_FAILED", e.message ?: "反馈保存失败") }
            val card = InfoCard(
                title = "已记下反馈",
                message = when (feedback) {
                    Feedback.TOO_HOT -> "这套对${member.name}来说偏热，下次会在类似温度下避开这些单品。"
                    Feedback.TOO_COLD -> "这套对${member.name}来说偏冷，下次会在类似温度下避开这些单品。"
                    Feedback.REJECTED -> "已换下这套建议，下次会尝试别的组合。"
                    else -> "已记下${member.name}觉得不合适，下次会调整。"
                },
                tone = "INFO"
            )
            val model = buildJsonObject {
                put("status", JsonPrimitive("feedback_saved"))
                put("memberId", JsonPrimitive(member.id))
                put("outfitId", JsonPrimitive(result))
                put("feedback", JsonPrimitive(feedback))
                put("note", JsonPrimitive("反馈已保存；没有写入 WearLog。若用户想换一套，请再调用 outfit_suggest 并排除当前单品。"))
            }.toModelString()
            return ToolExecutionResult(
                modelContent = model,
                cards = listOf(card),
                refs = com.familywardrobe.app.domain.model.EntityRefs(itemIds = itemIds, memberIds = listOf(member.id))
            )
        }
    }

    private suspend fun resolveMember(context: ToolContext, requested: String?): com.familywardrobe.app.data.local.MemberEntity? {
        val active = context.activeMembers()
        if (requested != null) return active.firstOrNull { it.id == requested || it.name == requested }
        if (context.currentFocus == ALL_MEMBERS_ID) return null
        return active.firstOrNull { it.id == context.currentFocus }
    }

    private fun error(code: String, message: String): ToolExecutionResult =
        ToolExecutionResult(modelContent = "错误：$message", errorCode = code, ok = false)
}
