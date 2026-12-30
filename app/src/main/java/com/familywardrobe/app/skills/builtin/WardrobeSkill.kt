package com.familywardrobe.app.skills.builtin

import com.familywardrobe.app.core.decodeJsonOrNull
import com.familywardrobe.app.data.repo.ItemSearchFilter
import com.familywardrobe.app.data.repo.ItemSearchResult
import com.familywardrobe.app.domain.model.CaptureStatus
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.EntityRefs
import com.familywardrobe.app.domain.model.IngestReceiptCard
import com.familywardrobe.app.domain.model.ItemBrief
import com.familywardrobe.app.domain.model.ItemDraft
import com.familywardrobe.app.domain.model.ItemListCard
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.ReviewCard
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.skills.DashboardModuleSpec
import com.familywardrobe.app.skills.SkillManifest
import com.familywardrobe.app.skills.SkillPack
import com.familywardrobe.app.skills.ToolContext
import com.familywardrobe.app.skills.ToolEffect
import com.familywardrobe.app.skills.ToolExecutionResult
import com.familywardrobe.app.skills.ToolHandler
import com.familywardrobe.app.skills.ToolSpec
import com.familywardrobe.app.skills.arrayProp
import com.familywardrobe.app.skills.integerProp
import com.familywardrobe.app.skills.jsonSchema
import com.familywardrobe.app.skills.numberProp
import com.familywardrobe.app.skills.stringProp
import com.familywardrobe.app.skills.booleanProp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class WardrobeSkill : SkillPack {
    private val ingestSpec = ToolSpec(
        name = "wardrobe_ingest",
        description = "把用户消息中的一张图片附件识别成一件衣物并入库。一次只处理一个 image 附件；attachmentId 必须来自当前用户消息的图片附件列表。必须根据图片填写 name/category/colors/seasons 等；不确定就不用填或写进 uncertainties。只有归属成员明确、名称/品类有效、confidence>=0.80、没有不确定项或重复嫌疑时才自动保存，否则工具会生成待确认卡并返回 needs_confirm。用户只发文本、没有图片时不要调用此工具。单张图只处理一个主单品。",
        parameters = jsonSchema(
            properties = mapOf(
                "attachmentId" to stringProp("当前用户消息里的图片附件 id"),
                "name" to stringProp("清洗后的简短衣物名称，去掉营销词，例如“米白色针织开衫”；不知道可留空"),
                "memberId" to stringProp("归属成员 id；当前视角是具体成员时可省略；不确定时留空"),
                "category" to stringProp("品类代码", Categories.all),
                "colors" to arrayProp(stringProp("颜色名称，如“米白”"), "主要颜色，最多 4 个"),
                "seasons" to arrayProp(stringProp("季节代码", Seasons.all), "适合的季节"),
                "warmth" to integerProp("厚薄 1–5，1 最薄，5 最厚", 1, 5),
                "formality" to integerProp("正式度 1–5，1 最休闲，5 最正式", 1, 5),
                "brand" to stringProp("品牌，不确定时不填"),
                "size" to stringProp("尺码，如 M、XL、42、90cm；图片/资料里明确可见时才填"),
                "priceFen" to integerProp("价格，单位分；截图无价格时不填", 0),
                "purchasedAt" to integerProp("购买时间 epoch millis，不确定时不填", 0),
                "location" to stringProp("存放位置，用户或截图明确提到才填"),
                "notes" to stringProp("材质、版型等确定信息，简短"),
                "confidence" to numberProp("你对“成员+名称+品类”等关键信息的总体置信度 0–1", 0.0, 1.0),
                "uncertainties" to arrayProp(stringProp("还不确定的点，简短中文"), "未解决的关键疑问；空数组表示没有"),
                "reviewQuestion" to stringProp("若需确认，最想问用户的一个问题")
            ),
            required = listOf("attachmentId")
        ),
        effect = ToolEffect.WRITE,
        policy = "WHEN_UNCERTAIN"
    )
    private val confirmCaptureSpec = ToolSpec(
        name = "wardrobe_confirm_capture",
        description = "用户回答了待确认卡上的问题后，用 captureId 和补充/修正后的字段把待确认图片正式入库。captureId 来自待确认卡或上下文实体引用。仍然缺少名称或归属成员时，不要调用，先问用户一个问题；如果还不能确认，继续询问。",
        parameters = jsonSchema(
            properties = mapOf(
                "captureId" to stringProp("待确认 capture id"),
                "memberId" to stringProp("确认的归属成员 id"),
                "name" to stringProp("确认或修正后的名称"),
                "category" to stringProp("品类代码", Categories.all),
                "colors" to arrayProp(stringProp("颜色名称"), "颜色"),
                "seasons" to arrayProp(stringProp("季节代码", Seasons.all), "季节"),
                "warmth" to integerProp("厚薄 1–5", 1, 5),
                "formality" to integerProp("正式度 1–5", 1, 5),
                "brand" to stringProp("品牌"),
                "size" to stringProp("尺码"),
                "priceFen" to integerProp("价格，分", 0),
                "location" to stringProp("存放位置"),
                "notes" to stringProp("备注")
            ),
            required = listOf("captureId")
        ),
        effect = ToolEffect.WRITE,
        policy = "WHEN_UNCERTAIN"
    )
    private val searchSpec = ToolSpec(
        name = "wardrobe_search",
        description = "按条件查询家庭成员的有效衣橱，返回数据库里的准确数量、单品列表和摘要。用户问“有什么/多少件/在哪/上周穿过什么”等事实时必须调用此工具，不能凭记忆回答。当前视角是具体成员时默认只查该成员；includeAllMembers=true 查全家；memberId 指定成员。厚外套可映射为 category=OUTERWEAR + warmthMin=4；位置关键字用 location。",
        parameters = jsonSchema(
            properties = mapOf(
                "memberId" to stringProp("指定成员 id；不指定时使用当前视角或用 includeAllMembers"),
                "includeAllMembers" to booleanProp("true 表示所有有效成员（全家）"),
                "categories" to arrayProp(stringProp("品类代码", Categories.all), "品类过滤"),
                "seasons" to arrayProp(stringProp("季节代码", Seasons.all), "季节过滤；四季单品也匹配"),
                "colors" to arrayProp(stringProp("颜色关键词，如“白”"), "颜色过滤"),
                "warmthMin" to integerProp("厚薄下限 1–5", 1, 5),
                "warmthMax" to integerProp("厚薄上限 1–5", 1, 5),
                "formalityMin" to integerProp("正式度下限 1–5", 1, 5),
                "formalityMax" to integerProp("正式度上限 1–5", 1, 5),
                "text" to stringProp("在名称、品牌、备注里搜索的关键词"),
                "location" to stringProp("位置关键词"),
                "notWornForDays" to integerProp("超过多少天没穿（含从未穿且入库超过该天数）", 1),
                "wornWithinDays" to integerProp("最近多少天内穿过", 1),
                "limit" to integerProp("返回条目上限，默认 20，最多 80", 1, 80)
            )
        )
    )
    private val getItemSpec = ToolSpec(
        name = "wardrobe_get_item",
        description = "读取单件衣物的完整信息；当用户说“这件”时，可从上下文的实体引用里取 itemId。",
        parameters = jsonSchema(
            properties = mapOf("itemId" to stringProp("衣物 id")),
            required = listOf("itemId")
        )
    )

    override val manifest = SkillManifest(
        id = "wardrobe",
        name = "衣橱",
        description = "把照片/截图识别成衣物并入库，查询真实库存，读取单品详情。",
        examples = listOf("女儿有什么厚外套", "这件放哪了", "给女儿记一件新毛衣", "上周穿过什么"),
        tools = listOf(ingestSpec, confirmCaptureSpec, searchSpec, getItemSpec),
        dataScopes = listOf("members", "items", "item_photos", "captures", "preferences"),
        dashboardModules = listOf(
            DashboardModuleSpec("pending_review", "待确认", 20, "需要用户确认或修正的 AI 入库"),
            DashboardModuleSpec("recent_items", "最近入库", 40, "最近添加的衣物")
        )
    )

    override fun handlers(): List<ToolHandler> = listOf(
        IngestHandler(), ConfirmCaptureHandler(), SearchHandler(), GetItemHandler()
    )

    private inner class IngestHandler : ToolHandler {
        override val skillId = "wardrobe"
        override val spec = ingestSpec

        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val attachmentId = arguments.optString("attachmentId")
                ?: return badRequest("MISSING_ATTACHMENT_ID", "缺少 attachmentId")
            val attachment = context.attachments.firstOrNull { it.id == attachmentId }
                ?: return badRequest(
                    "ATTACHMENT_NOT_FOUND",
                    "当前消息里没有附件 $attachmentId。只能使用这条用户消息的附件 id，不能使用历史消息或其他来源的 id。"
                )
            if (!context.services.photos.exists(attachment.path)) {
                return badRequest("ATTACHMENT_MISSING", "附件文件不存在，请告诉用户重新发送这张图片")
            }
            val existing = context.services.wardrobe.findCaptureBySource(attachmentId)
            if (existing?.status == CaptureStatus.SAVED) {
                val item = existing.resultItemId?.let { context.services.wardrobe.getItem(it) }
                val brief = item?.let { context.services.itemBrief(it) }
                val cards = if (brief != null) listOf(IngestReceiptCard(invocationId = null, items = listOf(brief), undoable = false)) else emptyList()
                val model = buildJsonObject {
                    put("status", JsonPrimitive("already_saved"))
                    put("captureId", JsonPrimitive(existing.id))
                    item?.let { put("itemId", JsonPrimitive(it.id)); put("name", JsonPrimitive(it.name)) }
                }.toModelString()
                return ToolExecutionResult(
                    modelContent = model,
                    cards = cards,
                    refs = EntityRefs(itemIds = listOfNotNull(item?.id), captureIds = listOf(existing.id))
                )
            }

            val activeMembers = context.activeMembers()
            val requestedMemberId = arguments.optString("memberId")
            val member = resolveMember(requestedMemberId, activeMembers, context.currentFocus)
            val requestedInvalid = requestedMemberId != null && member == null
            val draft = parseDraft(arguments).copy(memberId = member?.id)
            val duplicate = if (member != null && draft.name.isNotBlank()) {
                isDuplicateSuspected(context, member.id, draft)
            } else false
            val auto = member != null &&
                draft.name.isNotBlank() &&
                !draft.category.isNullOrBlank() &&
                draft.category != Categories.OTHER &&
                draft.confidence >= AUTO_THRESHOLD &&
                draft.uncertainties.isEmpty() &&
                draft.reviewQuestion.isNullOrBlank() &&
                !duplicate &&
                !requestedInvalid

            if (auto) {
                val itemPhotoPath = context.services.photos.copyToItemPhotos(attachment.path)
                    ?: return badRequest("PHOTO_COPY_FAILED", "图片处理失败，请让用户重新发送或改用手动录入")
                val finalDraft = draft.copy(memberId = member.id)
                val saved = runCatching {
                    context.services.wardrobe.saveAutoIngest(
                        attachmentId = attachmentId,
                        uploadPath = attachment.path,
                        itemPhotoPath = itemPhotoPath,
                        draft = finalDraft,
                        memberId = member.id
                    )
                }.getOrElse { error ->
                    return badRequest("SAVE_FAILED", "保存失败：${error.message ?: "请稍后重试"}")
                }
                val brief = ItemBrief(
                    id = saved.item.id,
                    name = saved.item.name,
                    imagePath = itemPhotoPath,
                    memberId = member.id,
                    memberName = member.name,
                    category = saved.item.category,
                    location = saved.item.location
                )
                val card = IngestReceiptCard(
                    invocationId = context.invocationId,
                    items = listOf(brief),
                    undoable = true
                )
                val undo = buildJsonObject {
                    put("kind", JsonPrimitive("ingest"))
                    put("captureId", JsonPrimitive(saved.capture.id))
                    put("itemId", JsonPrimitive(saved.item.id))
                }
                val model = buildJsonObject {
                    put("status", JsonPrimitive("saved"))
                    put("itemId", JsonPrimitive(saved.item.id))
                    put("captureId", JsonPrimitive(saved.capture.id))
                    put("name", JsonPrimitive(saved.item.name))
                    put("memberId", JsonPrimitive(member.id))
                    put("memberName", JsonPrimitive(member.name))
                    saved.item.category?.let { put("category", JsonPrimitive(it)) }
                    put("auto", JsonPrimitive(true))
                }.toModelString()
                return ToolExecutionResult(
                    modelContent = model,
                    cards = listOf(card),
                    refs = EntityRefs(itemIds = listOf(saved.item.id), captureIds = listOf(saved.capture.id), memberIds = listOf(member.id)),
                    undoJson = undo
                )
            }

            val question = when {
                requestedInvalid -> "没找到你说的那位成员，能再确认一下这件是谁的吗？"
                member == null -> "这件衣服是谁的？"
                draft.name.isBlank() -> "这件衣服叫什么名字？"
                duplicate -> "衣柜里可能已经有类似的一件，要再入库一次吗？"
                !draft.reviewQuestion.isNullOrBlank() -> draft.reviewQuestion
                draft.uncertainties.isNotEmpty() -> "我还有点拿不准：${draft.uncertainties.first()}，可以确认一下吗？"
                draft.category.isNullOrBlank() || draft.category == Categories.OTHER -> "这大概是什么品类？比如上装、下装、外套或鞋。"
                draft.confidence < AUTO_THRESHOLD -> "我拿不准，确认一下这些信息再入库可以吗？"
                else -> "确认一下再入库，可以吗？"
            }
            val pendingDraft = draft.copy(reviewQuestion = question)
            val pending = runCatching {
                context.services.wardrobe.savePendingCapture(
                    attachmentId = attachmentId,
                    uploadPath = attachment.path,
                    draft = pendingDraft
                )
            }.getOrElse { error ->
                return badRequest("SAVE_PENDING_FAILED", "保存待确认项失败：${error.message ?: "请稍后重试"}")
            }
            if (pending.alreadySaved) {
                val item = pending.capture.resultItemId?.let { context.services.wardrobe.getItem(it) }
                val brief = item?.let { context.services.itemBrief(it) }
                val cards = if (brief != null) listOf(IngestReceiptCard(invocationId = null, items = listOf(brief), undoable = false)) else emptyList()
                return ToolExecutionResult(
                    modelContent = buildJsonObject {
                        put("status", JsonPrimitive("already_saved"))
                        put("captureId", JsonPrimitive(pending.capture.id))
                        item?.let { put("itemId", JsonPrimitive(it.id)); put("name", JsonPrimitive(it.name)) }
                    }.toModelString(),
                    cards = cards,
                    refs = EntityRefs(itemIds = listOfNotNull(item?.id), captureIds = listOf(pending.capture.id))
                )
            }
            val card = ReviewCard(
                captureId = pending.capture.id,
                imagePath = attachment.path,
                draft = pendingDraft,
                question = question,
                memberName = member?.name
            )
            val model = buildJsonObject {
                put("status", JsonPrimitive("needs_confirm"))
                put("captureId", JsonPrimitive(pending.capture.id))
                put("question", JsonPrimitive(question))
                put("duplicateSuspected", JsonPrimitive(duplicate))
                put("confidence", JsonPrimitive(draft.confidence))
                put("name", JsonPrimitive(draft.name))
                put("memberId", member?.id?.let { JsonPrimitive(it) } ?: JsonPrimitive(null as String?))
                put("note", JsonPrimitive("不要写 Item；等用户回答或点卡片确认后再调用 wardrobe_confirm_capture。只需问一个问题。"))
            }.toModelString()
            return ToolExecutionResult(
                modelContent = model,
                cards = listOf(card),
                refs = EntityRefs(captureIds = listOf(pending.capture.id), memberIds = listOfNotNull(member?.id))
            )
        }

        override suspend fun undo(context: ToolContext, undo: JsonObject): Boolean {
            if (undo.optString("kind") != "ingest") return false
            val captureId = undo.optString("captureId") ?: return false
            val itemId = undo.optString("itemId") ?: return false
            return context.services.wardrobe.undoAutoIngest(captureId, itemId)
        }
    }

    private inner class ConfirmCaptureHandler : ToolHandler {
        override val skillId = "wardrobe"
        override val spec = confirmCaptureSpec

        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val captureId = arguments.optString("captureId") ?: return badRequest("MISSING_CAPTURE_ID", "缺少 captureId")
            val capture = context.services.wardrobe.getCapture(captureId)
                ?: return badRequest("CAPTURE_NOT_FOUND", "没找到这张待确认图片，请让用户重新发送或在看板待确认卡中处理")
            if (capture.status == CaptureStatus.SAVED) {
                val item = capture.resultItemId?.let { context.services.wardrobe.getItem(it) }
                val brief = item?.let { context.services.itemBrief(it) }
                return ToolExecutionResult(
                    modelContent = buildJsonObject {
                        put("status", JsonPrimitive("already_saved"))
                        put("captureId", JsonPrimitive(capture.id))
                        item?.let { put("itemId", JsonPrimitive(it.id)); put("name", JsonPrimitive(it.name)) }
                    }.toModelString(),
                    cards = brief?.let { listOf(IngestReceiptCard(invocationId = null, items = listOf(it), undoable = false)) } ?: emptyList(),
                    refs = EntityRefs(itemIds = listOfNotNull(item?.id), captureIds = listOf(capture.id))
                )
            }
            if (capture.status == CaptureStatus.DISCARDED) {
                return badRequest("CAPTURE_DISCARDED", "这张图片已被丢弃，请让用户重新发送")
            }
            val current = decodeJsonOrNull<ItemDraft>(capture.aiResultJson) ?: ItemDraft()
            val merged = current.copy(
                name = arguments.optString("name") ?: current.name,
                category = arguments.optString("category")?.uppercase()?.takeIf { it in Categories.set } ?: current.category,
                colors = if (arguments.containsKey("colors")) arguments.optStringList("colors") else current.colors,
                seasons = if (arguments.containsKey("seasons")) arguments.optStringList("seasons").map { it.uppercase() }.filter { it in Seasons.set } else current.seasons,
                warmth = arguments.optInt("warmth") ?: current.warmth,
                formality = arguments.optInt("formality") ?: current.formality,
                brand = arguments.optString("brand") ?: current.brand,
                size = arguments.optString("size") ?: current.size,
                priceFen = arguments.optLong("priceFen") ?: current.priceFen,
                location = arguments.optString("location") ?: current.location,
                notes = arguments.optString("notes") ?: current.notes
            )
            val activeMembers = context.activeMembers()
            val member = when {
                arguments.optString("memberId") != null -> resolveMember(arguments.optString("memberId"), activeMembers, context.currentFocus)
                merged.memberId != null -> activeMembers.firstOrNull { it.id == merged.memberId }
                else -> resolveMember(null, activeMembers, context.currentFocus)
            }
            if (member == null) {
                return ToolExecutionResult(
                    modelContent = "还不能确认归属成员，请只问用户这件是谁的，不要再次调用此工具。",
                    errorCode = "NEEDS_MEMBER",
                    ok = false
                )
            }
            if (merged.name.isBlank()) {
                return ToolExecutionResult(
                    modelContent = "还缺少衣物名称，请只问用户这件叫什么名字，不要再次调用此工具。",
                    errorCode = "NEEDS_NAME",
                    ok = false
                )
            }
            val photo = context.services.photos.copyToItemPhotos(capture.mediaUri)
                ?: return badRequest("PHOTO_COPY_FAILED", "图片处理失败，请让用户重新发送图片或手动录入")
            val finalDraft = merged.copy(memberId = member.id, reviewQuestion = null)
            val item = runCatching {
                context.services.wardrobe.confirmCapture(
                    captureId = captureId,
                    memberId = member.id,
                    draftOverride = finalDraft,
                    itemPhotoPath = photo
                )
            }.getOrNull() ?: return badRequest("CONFIRM_FAILED", "确认入库失败，请检查内容后重试或手动录入")
            val brief = ItemBrief(
                id = item.id,
                name = item.name,
                imagePath = photo,
                memberId = member.id,
                memberName = member.name,
                category = item.category,
                location = item.location
            )
            val card = IngestReceiptCard(invocationId = context.invocationId, items = listOf(brief), undoable = true)
            val undo = buildJsonObject {
                put("kind", JsonPrimitive("ingest"))
                put("captureId", JsonPrimitive(captureId))
                put("itemId", JsonPrimitive(item.id))
            }
            val model = buildJsonObject {
                put("status", JsonPrimitive("saved"))
                put("itemId", JsonPrimitive(item.id))
                put("captureId", JsonPrimitive(captureId))
                put("name", JsonPrimitive(item.name))
                put("memberId", JsonPrimitive(member.id))
                put("memberName", JsonPrimitive(member.name))
                item.category?.let { put("category", JsonPrimitive(it)) }
                put("auto", JsonPrimitive(false))
            }.toModelString()
            return ToolExecutionResult(
                modelContent = model,
                cards = listOf(card),
                refs = EntityRefs(itemIds = listOf(item.id), captureIds = listOf(captureId), memberIds = listOf(member.id)),
                undoJson = undo
            )
        }

        override suspend fun undo(context: ToolContext, undo: JsonObject): Boolean {
            if (undo.optString("kind") != "ingest") return false
            val captureId = undo.optString("captureId") ?: return false
            val itemId = undo.optString("itemId") ?: return false
            return context.services.wardrobe.undoAutoIngest(captureId, itemId)
        }
    }

    private inner class SearchHandler : ToolHandler {
        override val skillId = "wardrobe"
        override val spec = searchSpec

        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val activeMembers = context.activeMembers()
            if (activeMembers.isEmpty()) return badRequest("NO_MEMBERS", "还没有家庭成员，请先在家庭成员里添加")
            val memberNameById = activeMembers.associate { it.id to it.name }
            val requestedMemberId = arguments.optString("memberId")
            val includeAll = arguments.optBool("includeAllMembers") ?: false
            val targetMemberId: String? = when {
                requestedMemberId != null -> {
                    val found = activeMembers.firstOrNull { it.id == requestedMemberId }
                        ?: return badRequest("MEMBER_NOT_FOUND", "没有找到成员 $requestedMemberId，请先调用 family_list_members")
                    found.id
                }
                includeAll -> null
                context.currentFocus != com.familywardrobe.app.domain.model.ALL_MEMBERS_ID -> {
                    activeMembers.firstOrNull { it.id == context.currentFocus }?.id
                }
                else -> null
            }
            val categories = arguments.optStringList("categories").map { it.uppercase() }.filter { it in Categories.set }.toSet()
            val seasons = arguments.optStringList("seasons").map { it.uppercase() }.filter { it in Seasons.set }.toSet()
            val limit = (arguments.optInt("limit") ?: 20).coerceIn(1, 80)
            val filter = ItemSearchFilter(
                memberId = targetMemberId,
                memberIds = if (targetMemberId == null) activeMembers.map { it.id }.toSet() else null,
                categories = categories,
                seasons = seasons,
                colors = arguments.optStringList("colors"),
                warmthMin = arguments.optInt("warmthMin")?.coerceIn(1, 5),
                warmthMax = arguments.optInt("warmthMax")?.coerceIn(1, 5),
                formalityMin = arguments.optInt("formalityMin")?.coerceIn(1, 5),
                formalityMax = arguments.optInt("formalityMax")?.coerceIn(1, 5),
                locationQuery = arguments.optString("location"),
                text = arguments.optString("text"),
                statuses = ItemStatus.inWardrobe,
                notWornForDays = arguments.optInt("notWornForDays"),
                wornWithinDays = arguments.optInt("wornWithinDays"),
                limit = limit
            )
            val result = context.services.wardrobe.searchItems(filter)
            val itemsJson = buildJsonArray {
                result.items.forEach { item ->
                    add(
                        buildJsonObject {
                            put("item", itemModel(item))
                            put("memberName", JsonPrimitive(memberNameById[item.memberId] ?: "未知成员"))
                        }
                    )
                }
            }
            val model = buildJsonObject {
                put("total", JsonPrimitive(result.total))
                put("returned", JsonPrimitive(result.items.size))
                put("scope", JsonPrimitive(if (targetMemberId == null) "全家" else memberNameById[targetMemberId] ?: "当前成员"))
                put("items", itemsJson)
            }.toModelString()
            val briefs = result.items.map { item ->
                context.services.itemBrief(item, memberNameById[item.memberId])
            }
            val title = if (result.total == 0) "没有找到符合条件的衣物" else "找到 ${result.total} 件"
            val selectedMemberName = targetMemberId?.let { memberNameById[it] }
            val summary = buildSearchSummary(filter, selectedMemberName)
            val card = ItemListCard(
                title = title,
                summary = summary,
                total = result.total,
                items = briefs
            )
            return ToolExecutionResult(
                modelContent = model,
                cards = listOf(card),
                refs = EntityRefs(
                    itemIds = result.items.map { it.id },
                    memberIds = listOfNotNull(targetMemberId)
                )
            )
        }
    }

    private inner class GetItemHandler : ToolHandler {
        override val skillId = "wardrobe"
        override val spec = getItemSpec
        override suspend fun execute(context: ToolContext, arguments: JsonObject): ToolExecutionResult {
            val itemId = arguments.optString("itemId") ?: return badRequest("MISSING_ITEM_ID", "缺少 itemId")
            val item = context.services.wardrobe.getItem(itemId)
                ?: return badRequest("ITEM_NOT_FOUND", "没有找到这件衣物，可能 id 不正确")
            val member = context.services.members.getMember(item.memberId)
            val photos = context.services.wardrobe.photosOf(item.id)
            val payload = buildJsonObject {
                put("item", itemModel(item))
                put("memberName", JsonPrimitive(member?.name ?: "未知成员"))
                put("photos", buildJsonArray { photos.forEach { add(JsonPrimitive(it.localPath)) } })
            }.toModelString()
            val brief = context.services.itemBrief(item, member?.name)
            return ToolExecutionResult(
                modelContent = payload,
                refs = EntityRefs(itemIds = listOf(item.id), memberIds = listOf(item.memberId)),
                cards = listOf(
                    ItemListCard(
                        title = item.name,
                        summary = buildString {
                            append(Categories.label(item.category))
                            item.location?.let { append(" · 放在 $it") }
                            append(" · 已穿 ${item.wearCount} 次")
                        },
                        total = 1,
                        items = listOf(brief)
                    )
                )
            )
        }
    }

    private fun parseDraft(arguments: JsonObject): ItemDraft {
        val name = arguments.optString("name")?.take(80) ?: ""
        val confidence = (arguments.optDouble("confidence") ?: 0.0).coerceIn(0.0, 1.0)
        return ItemDraft(
            name = name,
            memberId = arguments.optString("memberId"),
            category = arguments.optString("category")?.uppercase()?.takeIf { it in Categories.set },
            colors = arguments.optStringList("colors").take(8),
            seasons = arguments.optStringList("seasons").map { it.uppercase() }.filter { it in Seasons.set }.distinct(),
            warmth = arguments.optInt("warmth")?.takeIf { it in 1..5 },
            formality = arguments.optInt("formality")?.takeIf { it in 1..5 },
            brand = arguments.optString("brand")?.take(60),
            size = arguments.optString("size")?.trim()?.takeIf { it.isNotEmpty() }?.take(24),
            priceFen = arguments.optLong("priceFen")?.takeIf { it >= 0 },
            purchasedAt = arguments.optLong("purchasedAt"),
            location = arguments.optString("location")?.take(80),
            notes = arguments.optString("notes")?.take(500),
            confidence = confidence,
            uncertainties = arguments.optStringList("uncertainties").take(8),
            reviewQuestion = arguments.optString("reviewQuestion")
        )
    }

    private fun resolveMember(
        requestedMemberId: String?,
        activeMembers: List<com.familywardrobe.app.data.local.MemberEntity>,
        currentFocus: String
    ): com.familywardrobe.app.data.local.MemberEntity? {
        if (requestedMemberId != null) return activeMembers.firstOrNull { it.id == requestedMemberId || it.name == requestedMemberId }
        if (currentFocus == com.familywardrobe.app.domain.model.ALL_MEMBERS_ID) return null
        return activeMembers.firstOrNull { it.id == currentFocus }
    }

    private suspend fun isDuplicateSuspected(context: ToolContext, memberId: String, draft: ItemDraft): Boolean {
        val result = context.services.wardrobe.searchItems(
            ItemSearchFilter(
                memberId = memberId,
                categories = setOfNotNull(draft.category?.takeIf { it != Categories.OTHER }),
                text = draft.name,
                statuses = ItemStatus.inWardrobe,
                limit = 30
            )
        )
        val target = draft.name.trim().lowercase().replace(" ", "")
        return result.items.any { item ->
            val other = item.name.trim().lowercase().replace(" ", "")
            other == target
        }
    }

    private fun buildSearchSummary(filter: ItemSearchFilter, memberName: String?): String {
        val parts = mutableListOf<String>()
        parts += if (memberName != null) "成员：$memberName" else "范围：全家"
        if (filter.categories.isNotEmpty()) parts += "品类：${filter.categories.joinToString("、") { Categories.label(it) }}"
        if (filter.seasons.isNotEmpty()) parts += "季节：${filter.seasons.joinToString("、") { Seasons.label(it) }}"
        if (filter.colors.isNotEmpty()) parts += "颜色：${filter.colors.joinToString("、")}"
        filter.warmthMin?.let { parts += "厚薄 ≥$it" }
        filter.warmthMax?.let { parts += "厚薄 ≤$it" }
        filter.locationQuery?.let { parts += "位置含“$it”" }
        filter.text?.let { parts += "文字含“$it”" }
        filter.notWornForDays?.let { parts += "$it 天以上没穿" }
        filter.wornWithinDays?.let { parts += "最近 $it 天穿过" }
        return parts.joinToString(" · ")
    }

    private fun badRequest(code: String, message: String): ToolExecutionResult =
        ToolExecutionResult(modelContent = "错误：$message", errorCode = code, ok = false)

    companion object {
        const val AUTO_THRESHOLD = 0.80
    }
}
