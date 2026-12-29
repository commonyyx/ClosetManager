package com.familywardrobe.app.skills.builtin

import com.familywardrobe.app.domain.insight.Insight
import com.familywardrobe.app.domain.model.CardSpec
import com.familywardrobe.app.domain.model.EntityRefs
import com.familywardrobe.app.domain.model.InfoCard
import com.familywardrobe.app.domain.model.InsightBrief
import com.familywardrobe.app.domain.model.InsightListCard
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.OverviewCard
import com.familywardrobe.app.domain.outfit.currentOutfitWeather
import com.familywardrobe.app.domain.outfit.todayEpochDay
import com.familywardrobe.app.skills.DashboardModuleSpec
import com.familywardrobe.app.skills.SkillManifest
import com.familywardrobe.app.skills.SkillPack
import com.familywardrobe.app.skills.ToolContext
import com.familywardrobe.app.skills.ToolExecutionResult
import com.familywardrobe.app.skills.ToolHandler
import com.familywardrobe.app.skills.ToolSpec
import com.familywardrobe.app.skills.jsonSchema
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class OverviewSkill : SkillPack {
    private val summarySpec = ToolSpec(
        name = "overview.summary",
        description = "读取衣橱真实汇总：有效成员数、有效衣物总数、各品类数量、30 天未穿数量。用于回答“全家多少件/有哪些/统计”等问题。",
        parameters = jsonSchema(emptyMap())
    )
    private val insightsSpec = ToolSpec(
        name = "overview.insights",
        description = "读取当前衣橱的结构偏科、闲置、高龄更新、当季组合不足建议。建议由确定性规则计算；用户问“有什么建议/衣橱缺什么/哪些没穿”时调用。",
        parameters = jsonSchema(emptyMap())
    )

    override val manifest = SkillManifest(
        id = "overview",
        name = "概览与洞察",
        description = "汇总衣橱数量、品类构成、闲置与结构建议，所有结论来自本地数据和规则。",
        examples = listOf("全家有多少件衣服", "我有什么厚外套", "衣橱里缺什么", "哪些衣服很久没穿了"),
        tools = listOf(summarySpec, insightsSpec),
        dataScopes = listOf("members", "items", "outfits", "preferences", "weather_cache"),
        dashboardModules = listOf(
            DashboardModuleSpec("insights", "衣橱洞察", 30, "结构、闲置与高龄更新建议"),
            DashboardModuleSpec("wardrobe_overview", "衣橱数据", 50, "总件数、品类分布与 30 天未穿")
        )
    )

    override fun handlers(): List<ToolHandler> = listOf(SummaryHandler(), InsightsHandler())

    private inner class SummaryHandler : ToolHandler {
        override val skillId = "overview"
        override val spec = summarySpec
        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val members = context.activeMembers()
            val memberIds = members.map { it.id }.toSet()
            val items = context.services.wardrobe.wardrobeItems.first().filter {
                it.memberId in memberIds && it.status in ItemStatus.inWardrobe
            }
            val now = System.currentTimeMillis()
            val insights = context.services.insightEngine.generate(
                members = members,
                items = items,
                nowMillis = now,
                epochDay = todayEpochDay()
            )
            val idleCount = insights.firstOrNull { it.rule == "IDLE_30" }?.itemIds?.size ?: 0
            val categoryCounts = items.groupingBy { it.category ?: "OTHER" }.eachCount()
            val model = buildJsonObject {
                put("totalItems", JsonPrimitive(items.size))
                put("memberCount", JsonPrimitive(members.size))
                put("idle30", JsonPrimitive(idleCount))
                put("categoryCounts", buildJsonObject { categoryCounts.forEach { (k, v) -> put(k, JsonPrimitive(v)) } })
                put("members", buildJsonArray {
                    members.forEach { member ->
                        add(buildJsonObject {
                            put("id", JsonPrimitive(member.id))
                            put("name", JsonPrimitive(member.name))
                            put("items", JsonPrimitive(items.count { it.memberId == member.id }))
                        })
                    }
                })
            }.toModelString()
            val card = OverviewCard(
                heading = "全家的衣橱",
                totalItems = items.size,
                memberCount = members.size,
                idleCount = idleCount,
                categoryCounts = categoryCounts
            )
            return ToolExecutionResult(
                modelContent = model,
                cards = listOf(card),
                refs = EntityRefs(memberIds = members.map { it.id })
            )
        }
    }

    private inner class InsightsHandler : ToolHandler {
        override val skillId = "overview"
        override val spec = insightsSpec
        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val members = context.activeMembers()
            val items = context.services.wardrobe.wardrobeItems.first()
            val prefs = context.services.prefs.prefs.first()
            val weather = context.services.currentOutfitWeather()
            val insights = context.services.insightEngine.generate(
                members = members,
                items = items,
                nowMillis = System.currentTimeMillis(),
                epochDay = todayEpochDay(),
                targetWarmth = weather?.targetWarmth
            ).filter { it.id !in prefs.dismissedInsightKeys }
            if (insights.isEmpty()) {
                return ToolExecutionResult(
                    modelContent = buildJsonObject { put("insights", JsonArray(emptyList())); put("note", JsonPrimitive("目前没有由规则触发的衣橱建议；不要自己编造建议。")) }.toModelString(),
                    cards = listOf(InfoCard("暂时没有新的衣橱建议", "数据还不多，或者目前结构挺均衡。继续拍照/截图，我会持续整理。", tone = "INFO")),
                    refs = EntityRefs(memberIds = members.map { it.id })
                )
            }
            val payload = buildJsonArray {
                insights.forEach { insight ->
                    add(
                        buildJsonObject {
                            put("id", JsonPrimitive(insight.id))
                            put("title", JsonPrimitive(insight.title))
                            put("summary", JsonPrimitive(insight.summary))
                            put("detail", JsonPrimitive(insight.detail))
                            put("rule", JsonPrimitive(insight.rule))
                            put("itemIds", buildJsonArray { insight.itemIds.forEach { add(JsonPrimitive(it)) } })
                            insight.memberId?.let { put("memberId", JsonPrimitive(it)) }
                        }
                    )
                }
            }
            val model = buildJsonObject {
                put("insights", payload)
                put("note", JsonPrimitive("以上是规则计算出的建议，只能基于这些内容回答，不要补充没有依据的数字或结论。"))
            }.toModelString()
            val briefs = insights.map { it.toBrief() }
            return ToolExecutionResult(
                modelContent = model,
                cards = listOf(InsightListCard("衣橱洞察", briefs)),
                refs = EntityRefs(
                    itemIds = insights.flatMap { it.itemIds }.distinct(),
                    memberIds = insights.mapNotNull { it.memberId }.distinct()
                )
            )
        }
    }

    private fun Insight.toBrief(): InsightBrief =
        InsightBrief(id = id, title = title, summary = summary, detail = detail, itemIds = itemIds, memberId = memberId)
}
