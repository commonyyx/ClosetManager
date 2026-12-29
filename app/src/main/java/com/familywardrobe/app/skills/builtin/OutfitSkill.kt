package com.familywardrobe.app.skills.builtin

import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import com.familywardrobe.app.domain.model.CardSpec
import com.familywardrobe.app.domain.model.EntityRefs
import com.familywardrobe.app.domain.model.InfoCard
import com.familywardrobe.app.domain.model.OutfitCard
import com.familywardrobe.app.domain.model.OutfitItemBrief
import com.familywardrobe.app.domain.outfit.suggestOutfit
import com.familywardrobe.app.domain.weather.BuiltInCities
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class OutfitSkill : SkillPack {
    private val suggestSpec = ToolSpec(
        name = "outfit_suggest",
        description = "根据衣橱真实单品、当前天气缓存、季节、近期穿着和反馈生成今日搭配。用户问“今天穿什么/换一套/给谁搭一套”时调用。memberId 可指定成员；不指定时使用当前视角，当前视角是“全家”时返回每位有效成员的建议。单品必须来自本工具结果，不能自己编。只有用户明确表示已经穿上时才调用 wear_accept；不要因为推荐了某套就调用 wear_accept。",
        parameters = jsonSchema(
            properties = mapOf(
                "memberId" to stringProp("指定成员 id；不填则用当前视角"),
                "excludeItemIds" to arrayProp(stringProp("不希望再出现的 itemId"), "换一套时可排除当前方案里的单品")
            )
        )
    )
    private val setCitySpec = ToolSpec(
        name = "weather_set_city",
        description = "当用户明确说自己所在的城市，或说想看某个城市的天气/穿搭天气时，把天气城市设为内置城市列表中的城市（例如“我在杭州”“看看上海天气”）。只支持内置的中国城市名，找不到时请让用户到“天气与城市”页面手动选择。设置后天气会自动刷新；不要编造温度，等看板和天气工具给出数据。",
        parameters = jsonSchema(
            properties = mapOf("cityName" to stringProp("城市名称，如“杭州”或“杭州市”")),
            required = listOf("cityName")
        ),
        effect = ToolEffect.WRITE,
        policy = "AUTO"
    )

    override val manifest = SkillManifest(
        id = "outfit",
        name = "今日搭配",
        description = "根据真实衣橱、天气和反馈生成今日穿搭建议，不编造单品。",
        examples = listOf("今天穿什么", "给女儿换一套", "我在杭州，今天穿什么"),
        tools = listOf(suggestSpec, setCitySpec),
        dataScopes = listOf("members", "items", "item_photos", "outfits", "wear_logs", "preferences", "weather_cache"),
        dashboardModules = listOf(
            DashboardModuleSpec("today_outfits", "今日穿搭", 15, "看板视觉中心的今日穿搭卡")
        )
    )

    override fun handlers(): List<ToolHandler> = listOf(SuggestHandler(), SetCityHandler())

    private inner class SuggestHandler : ToolHandler {
        override val skillId = "outfit"
        override val spec = suggestSpec

        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val now = System.currentTimeMillis()
            val active = context.activeMembers()
            if (active.isEmpty()) {
                return ToolExecutionResult(
                    modelContent = "还没有有效成员，无法推荐搭配。请让用户先添加家庭成员。",
                    cards = listOf(InfoCard("还没有成员", "先到“家庭成员”里添加成员，再来看今日穿搭。")),
                    errorCode = "NO_MEMBERS",
                    ok = false
                )
            }
            val requestedId = arguments.optString("memberId")
            val targets = when {
                requestedId != null -> listOfNotNull(active.firstOrNull { it.id == requestedId || it.name == requestedId })
                    .ifEmpty {
                        return ToolExecutionResult(
                            modelContent = "没有找到成员 $requestedId，请先调用 family_list_members。",
                            errorCode = "MEMBER_NOT_FOUND",
                            ok = false
                        )
                    }
                context.currentFocus != ALL_MEMBERS_ID -> listOfNotNull(active.firstOrNull { it.id == context.currentFocus })
                    .ifEmpty { active }
                else -> active
            }
            val exclude = arguments.optStringList("excludeItemIds").toSet()
            val cards = mutableListOf<CardSpec>()
            val itemRefs = mutableListOf<String>()
            val memberRefs = mutableListOf<String>()
            val suggestionsJson = buildJsonArray {
                targets.forEach { member ->
                    val suggestion = context.services.suggestOutfit(
                        member = member,
                        nowMillis = now,
                        excludeItemIds = exclude
                    )
                    if (suggestion == null) {
                        cards += InfoCard(
                            title = "还没有可搭配的衣服",
                            message = "${member.name}的衣橱还是空的，或者已没有可穿的候选。丢一件衣服图片进来，或到“家庭成员”确认归属。",
                            tone = "INFO"
                        )
                        add(buildJsonObject {
                            put("memberId", JsonPrimitive(member.id))
                            put("memberName", JsonPrimitive(member.name))
                            put("suggestion", JsonPrimitive("EMPTY"))
                        })
                    } else {
                        val itemBriefs = mutableListOf<OutfitItemBrief>()
                        val itemIds = mutableListOf<String>()
                        suggestion.items.forEach { item ->
                            val photo = context.services.wardrobe.photosOf(item.id)
                                .firstOrNull { it.isPrimary }?.localPath
                                ?: context.services.wardrobe.photosOf(item.id).firstOrNull()?.localPath
                            itemIds += item.id
                            itemBriefs += OutfitItemBrief(
                                itemId = item.id,
                                name = item.name,
                                imagePath = photo,
                                category = item.category
                            )
                        }
                        itemRefs += itemIds
                        memberRefs += member.id
                        val weatherSummary = suggestion.weather?.let { weather ->
                            listOfNotNull(
                                weather.cityName,
                                weather.feelsLikeC?.let { "体感 ${it.toInt()}℃" },
                                weather.label
                            ).joinToString(" · ")
                        }
                        cards += OutfitCard(
                            memberId = member.id,
                            memberName = member.name,
                            items = itemBriefs,
                            reason = suggestion.reason,
                            weatherSummary = weatherSummary,
                            targetWarmth = suggestion.targetWarmth,
                            complete = suggestion.complete
                        )
                        add(buildJsonObject {
                            put("memberId", JsonPrimitive(member.id))
                            put("memberName", JsonPrimitive(member.name))
                            put("complete", JsonPrimitive(suggestion.complete))
                            put("targetWarmth", JsonPrimitive(suggestion.targetWarmth))
                            put("reason", JsonPrimitive(suggestion.reason))
                            put("items", buildJsonArray {
                                itemBriefs.forEach { brief ->
                                    add(buildJsonObject {
                                        put("itemId", JsonPrimitive(brief.itemId))
                                        put("name", JsonPrimitive(brief.name))
                                        brief.category?.let { put("category", JsonPrimitive(it)) }
                                    })
                                }
                            })
                        })
                    }
                }
            }
            val model = buildJsonObject {
                put("scope", JsonPrimitive(if (targets.size > 1) "全家" else targets.first().name))
                put("suggestions", suggestionsJson)
                put("note", JsonPrimitive("只能转述/解释这里出现的单品，数量和 id 以结果为准。用户如果只是问推荐，不要调用 wear_accept。"))
            }.toModelString()
            return ToolExecutionResult(
                modelContent = model,
                cards = cards,
                refs = EntityRefs(itemIds = itemRefs, memberIds = memberRefs)
            )
        }
    }

    private inner class SetCityHandler : ToolHandler {
        override val skillId = "outfit"
        override val spec = setCitySpec

        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val requested = arguments.optString("cityName")?.removeSuffix("市")?.trim().orEmpty()
            val city = BuiltInCities.firstOrNull { it.name == requested }
            if (city == null) {
                return ToolExecutionResult(
                    modelContent = "没有找到城市“$requested”。当前只支持内置城市列表，请让用户到“天气与城市”页面手动选择，不要猜测坐标。",
                    cards = listOf(
                        InfoCard(
                            "还不能设置这个城市",
                            "“${requested.ifBlank { "这个城市" }}”不在内置列表里。可以到“天气与城市”页面手动选择已有城市。",
                            tone = "ERROR"
                        )
                    ),
                    errorCode = "CITY_NOT_FOUND",
                    ok = false
                )
            }
            context.services.prefs.setWeatherCity(city)
            return ToolExecutionResult(
                modelContent = buildJsonObject {
                    put("status", JsonPrimitive("saved"))
                    put("cityId", JsonPrimitive(city.id))
                    put("cityName", JsonPrimitive(city.name))
                    put("note", JsonPrimitive("城市已保存，天气缓存会由 App 自动刷新。不要编造当前温度或天气。"))
                }.toModelString(),
                cards = listOf(
                    InfoCard(
                        "天气城市已设为${city.name}",
                        "看板和今日搭配会使用当地天气与体感；如果天气暂时没取到，会先按季节推荐。",
                        tone = "SUCCESS"
                    )
                )
            )
        }
    }
}
