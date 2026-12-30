package com.familywardrobe.app.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.familywardrobe.app.AppContainer
import com.familywardrobe.app.ai.AiException
import com.familywardrobe.app.ai.providerConfigError
import com.familywardrobe.app.core.AppJson
import com.familywardrobe.app.core.decodeJsonOrNull
import com.familywardrobe.app.data.local.CaptureEntity
import com.familywardrobe.app.data.local.ChatMessageEntity
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.ItemPhotoEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.data.local.MemberFactEntity
import com.familywardrobe.app.data.local.ToolInvocationEntity
import com.familywardrobe.app.data.order.OrderCsvParser
import com.familywardrobe.app.data.order.OrderNotes
import com.familywardrobe.app.data.prefs.AppPrefs
import com.familywardrobe.app.data.repo.ManualItemInput
import com.familywardrobe.app.domain.ai.AiCapabilityResult
import com.familywardrobe.app.domain.ai.AiProviderConfig
import com.familywardrobe.app.domain.insight.Insight
import com.familywardrobe.app.domain.member.resolveMemberSelection
import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import com.familywardrobe.app.domain.model.CardSpec
import com.familywardrobe.app.domain.model.EntityRefs
import com.familywardrobe.app.domain.model.Feedback
import com.familywardrobe.app.domain.model.InfoCard
import com.familywardrobe.app.domain.model.ItemDraft
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.MemberDraft
import com.familywardrobe.app.domain.model.MessageAttachment
import com.familywardrobe.app.domain.model.MessageRole
import com.familywardrobe.app.domain.model.OutfitCard
import com.familywardrobe.app.domain.model.OutfitItemBrief
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.domain.outfit.OutfitSuggestion
import com.familywardrobe.app.domain.outfit.OutfitWeatherSnapshot
import com.familywardrobe.app.domain.outfit.currentOutfitWeatherJson
import com.familywardrobe.app.domain.outfit.suggestOutfit
import com.familywardrobe.app.domain.outfit.targetWarmthForTemperature
import com.familywardrobe.app.domain.outfit.todayEpochDay
import com.familywardrobe.app.domain.wardrobe.buildOverviewSummary
import com.familywardrobe.app.domain.weather.City
import com.familywardrobe.app.domain.weather.WeatherSnapshot
import com.familywardrobe.app.domain.weather.weatherLabel
import com.familywardrobe.app.skills.ToolSpec
import com.familywardrobe.app.ui.navigation.AppScreen
import com.familywardrobe.app.ui.orderimport.OrderImportRowUi
import com.familywardrobe.app.ui.orderimport.OrderImportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID

class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val services = container.services
    private val prefsFlow = container.preferences.prefs
    private val activeFlow = container.memberRepository.activeMembers
    private val allFlow = container.memberRepository.allMembers
    private val itemsFlow = container.wardrobeRepository.wardrobeItems
    private val photosFlow = container.wardrobeRepository.photos
    private val capturesFlow = container.wardrobeRepository.openCaptures
    private val messagesFlow = container.conversationRepository.messages
    private val invocationsFlow = container.conversationRepository.invocations

    private val _screens = MutableStateFlow<List<AppScreen>>(listOf(AppScreen.Home))
    val screens: StateFlow<List<AppScreen>> = _screens.asStateFlow()

    private val _composer = MutableStateFlow(ComposerState())
    val composer: StateFlow<ComposerState> = _composer.asStateFlow()

    private val _orderImport = MutableStateFlow(OrderImportState())
    val orderImport: StateFlow<OrderImportState> = _orderImport.asStateFlow()

    private val _aiFill = MutableStateFlow(AiFillState())
    val aiFill: StateFlow<AiFillState> = _aiFill.asStateFlow()

    private val _excludedByMember = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    private val eventChannel = Channel<String>(Channel.BUFFERED)
    val events: Flow<String> = eventChannel.receiveAsFlow()

    private var aiJob: Job? = null
    private var importJob: Job? = null
    private var orderEnrichCancelRequested = false
    private var aiFillCancelRequested = false

    private data class BoardRaw(
        val prefs: AppPrefs = AppPrefs(),
        val activeMembers: List<MemberEntity> = emptyList(),
        val allMembers: List<MemberEntity> = emptyList(),
        val wardrobeItems: List<ItemEntity> = emptyList(),
        val photos: List<ItemPhotoEntity> = emptyList(),
        val captures: List<CaptureEntity> = emptyList(),
        val messages: List<ChatMessageEntity> = emptyList(),
        val invocations: Map<String, ToolInvocationEntity> = emptyMap(),
        val excludedByMember: Map<String, Set<String>> = emptyMap()
    )

    private val rawFlow: Flow<BoardRaw> = run {
        val base = combine(prefsFlow, activeFlow) { prefs, active ->
            BoardRaw(prefs = prefs, activeMembers = active)
        }
        val withAll = combine(base, allFlow) { raw, all -> raw.copy(allMembers = all) }
        val withItems = combine(withAll, itemsFlow) { raw, items -> raw.copy(wardrobeItems = items) }
        val withPhotos = combine(withItems, photosFlow) { raw, photos -> raw.copy(photos = photos) }
        val withCaptures = combine(withPhotos, capturesFlow) { raw, captures -> raw.copy(captures = captures) }
        val withMessages = combine(withCaptures, messagesFlow) { raw, messages -> raw.copy(messages = messages) }
        val withInvocations = combine(withMessages, invocationsFlow) { raw, invocations ->
            raw.copy(invocations = invocations.associateBy { it.id })
        }
        combine(withInvocations, _excludedByMember) { raw, excluded -> raw.copy(excludedByMember = excluded) }
    }

    val uiState: StateFlow<MainUiState> = rawFlow
        .mapLatest { buildState(it) }
        .catch { error ->
            emit(MainUiState(loading = false, errorMessage = error.message ?: "读取本地数据失败"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    init {
        viewModelScope.launch {
            combine(prefsFlow, activeFlow) { prefs, active -> prefs to active }.collect { (prefs, active) ->
                val selection = resolveMemberSelection(active.map { it.id }, prefs.lastSelectedMemberId)
                if (selection.repaired && selection.selectedId != null) {
                    container.memberRepository.setSelectedMember(selection.selectedId)
                }
            }
        }
        viewModelScope.launch {
            prefsFlow.collectLatest { prefs ->
                val city = prefs.weatherCity ?: return@collectLatest
                val cache = prefs.weatherCache
                val stale = cache == null || cache.city.id != city.id ||
                    System.currentTimeMillis() - cache.fetchedAt >= WEATHER_STALE_MILLIS
                if (stale) {
                    runCatching { container.weatherRepository.fetch(city) }
                        .onSuccess { container.preferences.setWeatherCache(it) }
                }
            }
        }
    }

    private suspend fun buildState(raw: BoardRaw): MainUiState {
        val selection = resolveMemberSelection(raw.activeMembers.map { it.id }, raw.prefs.lastSelectedMemberId)
        val activeIds = raw.activeMembers.map { it.id }.toSet()
        val activeItems = raw.wardrobeItems.filter {
            it.memberId in activeIds && it.status in ItemStatus.inWardrobe
        }
        val photoMap = raw.photos.groupBy { it.itemId }.mapValues { (_, list) ->
            list.firstOrNull { it.isPrimary }?.localPath ?: list.first().localPath
        }
        val activeModules = container.skillRegistry.activeModules(raw.prefs.disabledSkillIds).map { it.id }.toSet()
        val weather = raw.prefs.weatherCache?.takeIf { cache ->
            raw.prefs.weatherCity?.let { cache.city.id == it.id } == true
        }
        val targetWarmth = weather?.let { targetWarmthForTemperature(it.feelsLikeC) }
        val now = System.currentTimeMillis()
        val epochDay = todayEpochDay()
        val targetMembers = when (selection.selectedId) {
            null -> emptyList()
            ALL_MEMBERS_ID -> raw.activeMembers
            else -> raw.activeMembers.filter { it.id == selection.selectedId }
        }
        val targetMemberIds = targetMembers.map { it.id }.toSet()
        val targetItems = activeItems.filter { it.memberId in targetMemberIds }
        val rawInsights = services.insightEngine.generate(
            members = targetMembers,
            items = targetItems,
            nowMillis = now,
            epochDay = epochDay,
            targetWarmth = targetWarmth
        )
        val visibleInsights = if ("insights" in activeModules) {
            rawInsights.filter { it.id !in raw.prefs.dismissedInsightKeys }
        } else emptyList()
        val weatherForEngine = weather?.let {
            OutfitWeatherSnapshot(
                cityName = it.city.name,
                feelsLikeC = it.feelsLikeC,
                targetWarmth = targetWarmthForTemperature(it.feelsLikeC),
                label = weatherLabel(it.weatherCode)
            )
        }
        val suggestions = if ("today_outfits" in activeModules) {
            targetMembers.mapNotNull { member ->
                services.suggestOutfit(
                    member = member,
                    nowMillis = now,
                    excludeItemIds = raw.excludedByMember[member.id] ?: emptySet(),
                    weather = weatherForEngine,
                    useDefaultWeather = false,
                    items = raw.wardrobeItems
                )
            }
        } else emptyList()
        val idleCount = rawInsights.firstOrNull { it.rule == "IDLE_30" }?.itemIds?.size ?: 0
        return MainUiState(
            loading = false,
            prefs = raw.prefs,
            activeMembers = raw.activeMembers,
            allMembers = raw.allMembers,
            wardrobeItems = raw.wardrobeItems,
            photosByItem = photoMap,
            captures = raw.captures,
            messages = raw.messages,
            invocations = raw.invocations,
            selectedId = selection.selectedId,
            suggestions = suggestions,
            insights = visibleInsights,
            activeModuleIds = activeModules,
            overview = buildOverviewSummary(
                members = targetMembers,
                items = targetItems,
                idleCount = idleCount,
                epochDay = epochDay
            ),
            weather = weather,
            targetWarmth = targetWarmth,
            aiCapability = decodeJsonOrNull<AiCapabilityResult>(raw.prefs.aiCapabilitiesJson)
        )
    }

    // ---------- Navigation ----------

    fun navigate(screen: AppScreen) {
        _screens.update { it + screen }
    }

    fun back() {
        _screens.update { if (it.size > 1) it.dropLast(1) else it }
    }

    fun resetToHome() {
        _screens.value = listOf(AppScreen.Home)
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            container.preferences.setOnboardingCompleted(true)
            _screens.value = listOf(AppScreen.Home)
        }
    }

    // ---------- Member ----------

    suspend fun createMember(draft: MemberDraft): Result<MemberEntity> =
        runCatching { container.memberRepository.createMember(draft) }

    suspend fun updateMember(draft: MemberDraft): Result<MemberEntity> =
        runCatching { container.memberRepository.updateMember(draft) }

    suspend fun archiveMember(id: String): Result<Unit> =
        runCatching { container.memberRepository.archiveMember(id) }

    suspend fun restoreMember(id: String): Result<Unit> =
        runCatching { container.memberRepository.restoreMember(id) }

    suspend fun deleteFact(id: String): Result<Unit> =
        runCatching { container.memberRepository.deleteFact(id) }

    suspend fun editFact(id: String, category: String, key: String, value: String): Result<Unit> =
        runCatching { container.memberRepository.editFact(id, category, key, value) }

    suspend fun addFact(memberId: String, category: String, key: String, value: String): Result<Unit> =
        runCatching {
            container.memberRepository.upsertFact(
                memberId = memberId,
                category = category,
                key = key.ifBlank { "备注" },
                value = value,
                source = "FORM"
            )
        }.map { }

    fun facts(memberId: String): Flow<List<MemberFactEntity>> = container.memberRepository.facts(memberId)

    fun selectMember(memberId: String) {
        viewModelScope.launch {
            if (memberId == ALL_MEMBERS_ID || container.memberRepository.getMember(memberId)?.archivedAt == null) {
                container.memberRepository.setSelectedMember(memberId)
            }
        }
    }

    // ---------- Composer / AI input ----------

    fun updateComposerText(text: String) {
        _composer.update { it.copy(text = text) }
    }

    fun openConversation() {
        _composer.update { it.copy(conversationOpen = true) }
    }

    fun closeConversation() {
        _composer.update { it.copy(conversationOpen = false) }
    }

    fun addImageUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val state = _composer.value
        if (state.busy || state.importing) {
            eventChannel.trySend("正在处理上一步，请稍候")
            return
        }
        val remaining = (MAX_ATTACHMENTS - state.attachments.size).coerceAtLeast(0)
        if (remaining == 0) {
            eventChannel.trySend("一次最多放 $MAX_ATTACHMENTS 张图片")
            return
        }
        val selected = uris.take(remaining)
        if (uris.size > remaining) eventChannel.trySend("一次最多放 $MAX_ATTACHMENTS 张图片，多出的已忽略")
        _composer.update { it.copy(importing = true) }
        importJob = viewModelScope.launch {
            var failed = 0
            try {
                for (uri in selected) {
                    val rel = container.photoStore.importToUploads(uri)
                    if (rel == null) {
                        failed += 1
                    } else {
                        val attachment = MessageAttachment(
                            id = UUID.randomUUID().toString(),
                            path = rel,
                            mimeType = "image/jpeg"
                        )
                        _composer.update { it.copy(attachments = it.attachments + attachment) }
                    }
                }
            } finally {
                _composer.update { it.copy(importing = false) }
            }
            if (failed > 0) eventChannel.trySend("有 $failed 张图片读取失败，请换一张试试")
        }
    }

    fun removeAttachment(id: String) {
        val removed = _composer.value.attachments.firstOrNull { it.id == id }
        _composer.update { state -> state.copy(attachments = state.attachments.filterNot { it.id == id }) }
        if (removed != null && !_composer.value.busy) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { container.photoStore.absolutePath(removed.path).delete() }
            }
        }
    }

    fun attachSharedPayload(text: String?, imageUris: List<Uri>) {
        if (!text.isNullOrBlank()) {
            _composer.update { state ->
                val combined = listOf(state.text.trim(), text.trim()).filter { it.isNotEmpty() }.joinToString("\n")
                state.copy(text = combined, conversationOpen = true)
            }
        } else {
            openConversation()
        }
        if (imageUris.isNotEmpty()) addImageUris(imageUris)
    }

    fun sendDraft() {
        val snapshot = _composer.value
        if (snapshot.busy || snapshot.importing) return
        if (snapshot.text.isBlank() && snapshot.attachments.isEmpty()) {
            eventChannel.trySend("拍张照、选张图，或者说一句话")
            return
        }
        _composer.update {
            it.copy(text = "", attachments = emptyList(), busy = true, progress = "正在准备…", conversationOpen = true)
        }
        aiJob = viewModelScope.launch {
            var restoreOnFailure = true
            try {
                container.agent.sendMessage(snapshot.text, snapshot.attachments) { progress ->
                    _composer.update { it.copy(progress = progress) }
                }
                restoreOnFailure = false
            } catch (e: CancellationException) {
                restoreOnFailure = false
            } catch (e: Exception) {
                eventChannel.trySend(e.message ?: "发送失败，请稍后再试")
            } finally {
                if (restoreOnFailure) {
                    _composer.update { state ->
                        state.copy(
                            text = state.text.ifBlank { snapshot.text },
                            attachments = if (state.attachments.isEmpty()) snapshot.attachments else state.attachments
                        )
                    }
                }
                _composer.update { it.copy(busy = false, progress = null) }
                aiJob = null
            }
        }
    }

    fun retryTurn(userMessageId: String) {
        if (_composer.value.busy) return
        _composer.update { it.copy(busy = true, progress = "正在重试…", conversationOpen = true) }
        aiJob = viewModelScope.launch {
            try {
                val result = container.agent.retryTurn(userMessageId) { progress ->
                    _composer.update { it.copy(progress = progress) }
                }
                if (result == null) eventChannel.trySend("找不到要重试的消息")
            } catch (e: CancellationException) {
                // cancelled message is persisted by the orchestrator
            } catch (e: Exception) {
                eventChannel.trySend(e.message ?: "重试失败")
            } finally {
                _composer.update { it.copy(busy = false, progress = null) }
                aiJob = null
            }
        }
    }

    fun cancelAi() {
        aiJob?.cancel()
        _composer.update { if (it.busy) it.copy(progress = "正在取消…") else it }
    }

    fun newCameraFile(): File = container.photoStore.createCameraFile()

    fun absolutePhotoPath(relativePath: String): String =
        container.photoStore.absolutePath(relativePath).absolutePath

    // ---------- Manual wardrobe / capture ----------

    suspend fun saveItem(existingId: String?, input: ManualItemInput, photoUri: Uri?): Result<ItemEntity> =
        runCatching {
            val newPhoto = if (photoUri != null) {
                container.photoStore.importForItemPhoto(photoUri) ?: error("图片读取失败，请换一张")
            } else null
            container.wardrobeRepository.saveManualItem(existingId, input, newPhoto)
        }

    suspend fun archiveItem(itemId: String): Result<Boolean> =
        runCatching { container.wardrobeRepository.archiveItem(itemId) }

    // ---------- Permanent deletion ----------

    /** Number of items (any status) owned by a member; shown in the delete-member confirmation. */
    suspend fun countMemberItems(memberId: String): Int =
        runCatching { container.deletionRepository.countItemsOfMember(memberId) }.getOrDefault(0)

    private suspend fun deletePhotoFiles(paths: List<String>) {
        if (paths.isEmpty()) return
        withContext(Dispatchers.IO) {
            paths.distinct().forEach { path ->
                runCatching { container.photoStore.absolutePath(path).delete() }
            }
        }
    }

    /** Permanently deletes one item and its photos; outfit/wear references are cleaned in the DB. */
    suspend fun deleteItemPermanently(itemId: String): Result<Unit> = runCatching {
        val deleted = container.deletionRepository.deleteItem(itemId)
            ?: error("衣物不存在或已被删除")
        deletePhotoFiles(deleted.photoPaths)
        _excludedByMember.update { map -> map.mapValues { it.value - itemId } }
        eventChannel.trySend("已删除「${deleted.itemName.take(14)}」")
        Unit
    }

    /** Permanently deletes a member, all of their items/photos, facts and outfit/wear records. */
    suspend fun deleteMemberPermanently(memberId: String): Result<Unit> = runCatching {
        val deleted = container.deletionRepository.deleteMember(memberId)
            ?: error("成员不存在或已被删除")
        deletePhotoFiles(deleted.photoPaths)
        _excludedByMember.update { it - memberId }
        val extra = if (deleted.deletedItems > 0) "及其 ${deleted.deletedItems} 件衣物" else ""
        eventChannel.trySend("已删除成员「${deleted.memberName}」$extra")
        Unit
    }

    // ---------- Order CSV import ----------

    private suspend fun isAiEnrichmentReady(): Boolean {
        val key = runCatching { container.secretStore.loadApiKey() }.getOrNull() ?: return false
        if (key.isBlank()) return false
        val prefs = container.preferences.prefs.first()
        if (providerConfigError(prefs.aiConfig) != null) return false
        return decodeJsonOrNull<AiCapabilityResult>(prefs.aiCapabilitiesJson)?.ok == true
    }

    private fun fatalEnrichmentError(e: Exception): String? {
        if (e !is AiException) return null
        return when (e.code) {
            "NO_API_KEY", "INVALID_CONFIG", "AUTH_ERROR", "MODEL_NOT_FOUND" -> e.message ?: "AI 配置不可用"
            else -> null
        }
    }

    fun loadOrderCsv(fileName: String, bytes: ByteArray) {
        val displayName = fileName.substringAfterLast('/').substringAfterLast('\\').take(120).ifBlank { "订单文件" }
        if (bytes.isEmpty()) {
            _orderImport.value = OrderImportState(fileName = displayName, parseError = "文件为空，请选择有效的订单 CSV 或 XLSX")
            return
        }
        if (bytes.size > MAX_ORDER_CSV_BYTES) {
            _orderImport.value = OrderImportState(fileName = displayName, parseError = "文件超过 20 MB，请拆分后再导入")
            return
        }
        _orderImport.value = OrderImportState(fileName = displayName, parsing = true)
        viewModelScope.launch {
            val parsedResult = withContext(Dispatchers.IO) { runCatching { OrderCsvParser.parse(bytes) } }
            val parsed = parsedResult.getOrElse { error ->
                _orderImport.value = OrderImportState(
                    fileName = displayName,
                    parseError = error.message ?: "文件解析失败，请检查格式（支持 CSV 与 XLSX）"
                )
                return@launch
            }
            val existingItems = runCatching { container.orderEnrichmentService.existingItemsByFingerprint() }.getOrDefault(emptyMap())
            val aiReady = runCatching { isAiEnrichmentReady() }.getOrDefault(false)
            val activeMembers = runCatching { container.memberRepository.activeMembers.first() }.getOrDefault(emptyList())
            val activeMemberIds = activeMembers.map { it.id }.toSet()
            val selectedId = container.preferences.prefs.first().lastSelectedMemberId
            val defaultMember = activeMembers.firstOrNull { it.id == selectedId }?.id ?: activeMembers.firstOrNull()?.id
            val rows = parsed.rows.map { row ->
                val existingItem = existingItems[row.fingerprint]
                val already = existingItem != null
                // 默认只勾选“疑似衣物且非交易关闭”的新行；非衣物/关闭订单仍可手动勾选。
                OrderImportRowUi(
                    row = row,
                    alreadyImported = already,
                    selected = OrderCsvParser.isDefaultSelected(row, already),
                    enriched = existingItem?.let { container.orderEnrichmentService.isEnriched(it) } == true,
                    itemId = existingItem?.id,
                    enrichable = existingItem != null && existingItem.memberId in activeMemberIds
                )
            }
            _orderImport.value = OrderImportState(
                fileName = displayName,
                rows = rows,
                headers = parsed.headers,
                mappedColumns = parsed.mappedColumns,
                totalDataRows = parsed.totalDataRows,
                duplicateRows = parsed.duplicateRows,
                invalidRows = parsed.invalidRows,
                blankRows = parsed.blankRows,
                warnings = parsed.warnings,
                encoding = parsed.encoding,
                memberId = defaultMember,
                aiAvailable = aiReady,
                enrichWithAi = aiReady,
                message = if (activeMembers.isEmpty()) "请先添加家庭成员后再导入订单" else null
            )
        }
    }

    fun setOrderImportError(message: String, fileName: String? = null) {
        _orderImport.value = OrderImportState(fileName = fileName, parseError = message)
    }

    fun selectOrderImportMember(memberId: String) {
        _orderImport.update { if (it.busy) it else it.copy(memberId = memberId, message = null) }
    }

    fun setOrderImportAi(enabled: Boolean) {
        _orderImport.update { state ->
            if (state.busy || !state.aiAvailable) state else state.copy(enrichWithAi = enabled)
        }
    }

    fun cancelOrderImportEnrichment() {
        orderEnrichCancelRequested = true
        if (_orderImport.value.enriching) {
            _orderImport.update { it.copy(progress = "正在停止 AI 补全（当前这件完成后停止）…") }
        }
    }

    fun toggleOrderImportRow(key: String) {
        _orderImport.update { state ->
            if (state.busy) return@update state
            state.copy(rows = state.rows.map { row ->
                if (row.key == key && !row.alreadyImported) row.copy(selected = !row.selected) else row
            })
        }
    }

    fun selectAllOrderImportRows(select: Boolean) {
        _orderImport.update { state ->
            if (state.busy) return@update state
            state.copy(rows = state.rows.map { row ->
                when {
                    row.alreadyImported -> row
                    !select -> row.copy(selected = false)
                    // 批量只勾选“疑似衣物且非交易关闭”的行，避免把零食/数码误批量入库；
                    // 被误判的衣物可在列表里逐行手动勾选。
                    row.row.categoryGuess != null && !row.row.orderClosed -> row.copy(selected = true)
                    else -> row
                }
            })
        }
    }

    fun resetOrderImport() {
        if (_orderImport.value.busy) return
        _orderImport.value = OrderImportState()
    }

    fun importSelectedOrders() {
        val state = _orderImport.value
        if (state.busy) return
        val memberId = state.memberId
        if (memberId.isNullOrBlank()) {
            eventChannel.trySend("请先选择归属成员")
            return
        }
        val targets = state.rows.filter { it.selected && !it.alreadyImported }
        if (targets.isEmpty()) {
            eventChannel.trySend("请先勾选要导入的新商品")
            return
        }
        val enrichEnabled = state.enrichWithAi && state.aiAvailable
        orderEnrichCancelRequested = false
        _orderImport.update {
            it.copy(
                importing = true,
                enriching = false,
                progress = "准备导入…",
                importedCount = 0,
                failedCount = 0,
                imageFailedCount = 0,
                enrichedCount = 0,
                enrichFailedCount = 0,
                done = false,
                message = null
            )
        }
        viewModelScope.launch {
            var imported = 0
            var failed = 0
            var imageFailed = 0
            var enriched = 0
            var enrichFailed = 0
            var aiStoppedMessage: String? = null
            val succeededKeys = mutableSetOf<String>()
            val enrichedKeys = mutableSetOf<String>()
            val itemIds = mutableMapOf<String, String>()
            try {
                targets.forEachIndexed { index, rowUi ->
                    _orderImport.update { it.copy(progress = "正在导入 ${index + 1}/${targets.size}：${rowUi.row.title.take(18)}…") }
                    try {
                        val outcome = container.orderImportService.importRow(memberId, rowUi.row)
                        imported++
                        if (outcome.imageFailed) imageFailed++
                        succeededKeys += rowUi.key
                        itemIds[rowUi.key] = outcome.item.id
                        if (enrichEnabled && aiStoppedMessage == null && !orderEnrichCancelRequested) {
                            _orderImport.update {
                                it.copy(
                                    enriching = true,
                                    progress = "AI 补全 ${enriched + enrichFailed + 1}/${targets.size}：${rowUi.row.title.take(18)}…"
                                )
                            }
                            try {
                                container.orderEnrichmentService.enrich(rowUi.row, outcome.item.id)
                                enriched++
                                enrichedKeys += rowUi.key
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                enrichFailed++
                                aiStoppedMessage = fatalEnrichmentError(e)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed++
                    }
                    _orderImport.update { current ->
                        current.copy(
                            importedCount = imported,
                            failedCount = failed,
                            imageFailedCount = imageFailed,
                            enrichedCount = enriched,
                            enrichFailedCount = enrichFailed,
                            rows = current.rows.map { row ->
                                if (row.key in succeededKeys) row.copy(
                                    alreadyImported = true,
                                    selected = false,
                                    enriched = row.enriched || row.key in enrichedKeys,
                                    itemId = itemIds[row.key] ?: row.itemId,
                                    enrichable = true
                                ) else row
                            }
                        )
                    }
                }
            } finally {
                val parts = mutableListOf("导入完成：成功 $imported 件")
                if (failed > 0) parts += "失败 $failed 件"
                if (imageFailed > 0) parts += "其中 $imageFailed 件主图下载失败（商品已入库）"
                if (enrichEnabled) {
                    if (enriched > 0) parts += "AI 已补全 $enriched 件"
                    if (enrichFailed > 0) parts += "AI 补全失败 $enrichFailed 件（可稍后重试）"
                    if (orderEnrichCancelRequested) parts += "AI 补全已手动停止"
                }
                aiStoppedMessage?.let { parts += "AI 已停止：$it" }
                val message = parts.joinToString("，")
                _orderImport.update {
                    it.copy(
                        importing = false,
                        enriching = false,
                        progress = null,
                        done = true,
                        importedCount = imported,
                        failedCount = failed,
                        imageFailedCount = imageFailed,
                        enrichedCount = enriched,
                        enrichFailedCount = enrichFailed,
                        message = message
                    )
                }
                eventChannel.trySend(message)
            }
        }
    }

    /** Retry or supplement AI enrichment for rows of this file that are already in the wardrobe. */
    fun enrichAlreadyImportedOrders() {
        val state = _orderImport.value
        if (state.busy) return
        if (!state.aiAvailable) {
            eventChannel.trySend("请先在设置里配置 AI 并完成能力检查")
            return
        }
        val targets = state.rows.filter { it.alreadyImported && !it.enriched && it.itemId != null && it.enrichable }
        if (targets.isEmpty()) {
            val archived = state.rows.count { it.alreadyImported && !it.enriched && it.itemId != null && !it.enrichable }
            eventChannel.trySend(
                if (archived > 0) "没有可补全的已导入衣物（其中 $archived 件归属成员已归档，恢复成员后可补全）"
                else "没有需要 AI 补全的已导入衣物"
            )
            return
        }
        orderEnrichCancelRequested = false
        _orderImport.update {
            it.copy(
                enriching = true,
                progress = "准备 AI 补全…",
                enrichedCount = 0,
                enrichFailedCount = 0,
                done = false,
                message = null
            )
        }
        viewModelScope.launch {
            var enriched = 0
            var failed = 0
            var aiStoppedMessage: String? = null
            val enrichedKeys = mutableSetOf<String>()
            try {
                targets.forEachIndexed { index, rowUi ->
                    if (orderEnrichCancelRequested || aiStoppedMessage != null) return@forEachIndexed
                    _orderImport.update { it.copy(progress = "AI 补全 ${index + 1}/${targets.size}：${rowUi.row.title.take(18)}…") }
                    try {
                        container.orderEnrichmentService.enrich(rowUi.row, rowUi.itemId!!)
                        enriched++
                        enrichedKeys += rowUi.key
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed++
                        aiStoppedMessage = fatalEnrichmentError(e)
                    }
                    _orderImport.update { current ->
                        current.copy(
                            enrichedCount = enriched,
                            enrichFailedCount = failed,
                            rows = current.rows.map { row ->
                                if (row.key in enrichedKeys) row.copy(enriched = true) else row
                            }
                        )
                    }
                }
            } finally {
                val parts = mutableListOf("AI 补全完成：成功 $enriched 件")
                if (failed > 0) parts += "失败 $failed 件（可稍后重试）"
                if (orderEnrichCancelRequested) parts += "已手动停止"
                aiStoppedMessage?.let { parts += "AI 已停止：$it" }
                val message = parts.joinToString("，")
                _orderImport.update {
                    it.copy(
                        enriching = false,
                        progress = null,
                        done = true,
                        enrichedCount = enriched,
                        enrichFailedCount = failed,
                        message = message
                    )
                }
                eventChannel.trySend(message)
            }
        }
    }

    // ---------- AI 补全（已保存衣物：单件 / 一键） ----------

    /** Shows a global snackbar message from screens that handle their own operations. */
    fun notify(message: String) {
        eventChannel.trySend(message)
    }

    /**
     * Saves a product-page image picked in the in-app browser as the item's cover photo.
     * Used when the store page needs login/human verification, so automatic fetching could not
     * obtain the picture. Existing fields and notes are preserved.
     */
    suspend fun setItemPhotoFromUrl(itemId: String, imageUrl: String): Result<Unit> {
        var savedPath: String? = null
        return runCatching {
            val item = container.wardrobeRepository.getItem(itemId) ?: error("衣物不存在或已被删除")
            require(item.memberId in activeMemberIds()) { "这件衣物的成员已归档，恢复成员后才能补图" }
            val bytes = withContext(Dispatchers.IO) { container.linkPreviewFetcher.downloadImage(imageUrl) }
                ?: error("图片下载失败，请换一张候选或检查网络")
            require(bytes.isNotEmpty()) { "图片内容为空，请换一张候选" }
            val path = container.photoStore.importBytesToItemPhoto(bytes)
                ?: error("图片无法保存，请换一张候选")
            savedPath = path
            container.wardrobeRepository.saveManualItem(item.id, manualInputOf(item), path)
            Unit
        }.onFailure {
            savedPath?.let { path -> runCatching { container.photoStore.absolutePath(path).delete() } }
        }
    }

    /** Snapshot used when only the notes (off-shelf mark) or the cover photo changes. */
    private fun manualInputOf(item: ItemEntity, notes: String? = item.notes): ManualItemInput =
        ManualItemInput(
            memberId = item.memberId,
            name = item.name,
            category = item.category,
            colors = parseStringList(item.colorsJson),
            seasons = parseStringList(item.seasonsJson),
            warmth = item.warmth,
            formality = item.formality,
            brand = item.brand,
            size = item.size,
            priceFen = item.priceFen,
            purchasedAt = item.purchasedAt,
            location = item.location,
            status = item.status,
            notes = notes
        )

    /**
     * Marks the item's product as delisted (`商品状态:已下架`) or clears that mark, keeping all
     * other fields and notes. Auto-called when the in-app product browser detects an off-shelf
     * page, and available as a manual toggle in the item detail screen.
     */
    suspend fun setItemOffShelf(itemId: String, offShelf: Boolean): Result<Unit> = runCatching {
        val item = container.wardrobeRepository.getItem(itemId) ?: error("衣物不存在或已被删除")
        require(item.memberId in activeMemberIds()) { "这件衣物的成员已归档，恢复成员后才能修改" }
        container.wardrobeRepository.saveManualItem(
            item.id,
            manualInputOf(item, OrderNotes.withOffShelf(item.notes, offShelf)),
            null
        )
        Unit
    }

    /**
     * Downloads and decodes a small bitmap for candidate-cover previews. Coil in this app has no
     * network fetcher (it only loads local files), so browser thumbnails use the same bounded
     * image downloader as saving the cover.
     */
    suspend fun loadImagePreview(imageUrl: String): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = container.linkPreviewFetcher.downloadImage(imageUrl) ?: return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (bounds.outWidth / sample > 480 || bounds.outHeight / sample > 480) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        }.getOrNull()
    }

    private suspend fun activeMemberIds(): Set<String> =
        runCatching { container.memberRepository.activeMembers.first().map { it.id }.toSet() }.getOrDefault(emptySet())

    private fun aiEnrichmentMessage(e: Exception): String =
        e.message?.takeIf { it.isNotBlank() } ?: "AI 补全失败，请稍后重试"

    fun enrichItemWithAi(itemId: String) {
        if (_aiFill.value.running) {
            eventChannel.trySend("AI 补全正在进行中，请稍候")
            return
        }
        viewModelScope.launch {
            if (!isAiEnrichmentReady()) {
                eventChannel.trySend("请先在设置里配置 AI 并完成能力检查")
                return@launch
            }
            val item = runCatching { container.wardrobeRepository.getItem(itemId) }.getOrNull()
            if (item == null) {
                eventChannel.trySend("衣物不存在或已被删除")
                return@launch
            }
            if (item.memberId !in activeMemberIds()) {
                eventChannel.trySend("这件衣物的成员已归档，恢复成员后可补全")
                return@launch
            }
            if (container.orderEnrichmentService.isEnriched(item)) {
                eventChannel.trySend("这件衣物已 AI 补全")
                return@launch
            }
            if (!container.orderEnrichmentService.isAiEligible(item)) {
                eventChannel.trySend("备注里没有商品链接，暂时无法自动补全")
                return@launch
            }
            _aiFill.value = AiFillState(
                running = true,
                current = 0,
                total = 1,
                runningItemId = itemId,
                progress = "AI 补全中：${item.name.take(18)}…"
            )
            try {
                container.orderEnrichmentService.enrichItem(itemId)
                val hasPhoto = runCatching { container.wardrobeRepository.photosOf(itemId).isNotEmpty() }.getOrDefault(true)
                eventChannel.trySend(
                    "已为「${item.name.take(14)}」补全衣物信息" +
                        if (hasPhoto) "" else "；封面图未获取，可在详情页「补封面图」"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                eventChannel.trySend(aiEnrichmentMessage(e))
            } finally {
                _aiFill.value = AiFillState()
            }
        }
    }

    /** [memberId] limits the batch to that active member; null means all active members. */
    fun enrichAllItemsWithAi(memberId: String? = null) {
        if (_aiFill.value.running) {
            eventChannel.trySend("AI 补全正在进行中，请稍候")
            return
        }
        viewModelScope.launch {
            if (!isAiEnrichmentReady()) {
                eventChannel.trySend("请先在设置里配置 AI 并完成能力检查")
                return@launch
            }
            val activeIds = activeMemberIds()
            val targets = runCatching {
                container.wardrobeRepository.wardrobeItems.first().filter { item ->
                    item.memberId in activeIds &&
                        (memberId == null || item.memberId == memberId) &&
                        container.orderEnrichmentService.isAiEligible(item)
                }
            }.getOrDefault(emptyList())
            if (targets.isEmpty()) {
                eventChannel.trySend("没有需要 AI 补全的已导入衣物（备注含商品链接且未补全的才会处理）")
                return@launch
            }
            aiFillCancelRequested = false
            var success = 0
            var failed = 0
            var missingPhoto = 0
            var fatalMessage: String? = null
            _aiFill.value = AiFillState(running = true, current = 0, total = targets.size, progress = "准备 AI 补全…")
            try {
                for ((index, item) in targets.withIndex()) {
                    if (aiFillCancelRequested || fatalMessage != null) break
                    _aiFill.value = AiFillState(
                        running = true,
                        current = index + 1,
                        total = targets.size,
                        runningItemId = item.id,
                        progress = "AI 补全 ${index + 1}/${targets.size}：${item.name.take(16)}…"
                    )
                    try {
                        container.orderEnrichmentService.enrichItem(item.id)
                        success++
                        if (runCatching { container.wardrobeRepository.photosOf(item.id).isEmpty() }.getOrDefault(false)) {
                            missingPhoto++
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed++
                        fatalMessage = fatalEnrichmentError(e)
                    }
                }
            } finally {
                val parts = mutableListOf("AI 补全完成：成功 $success 件")
                if (failed > 0) parts += "失败 $failed 件"
                if (missingPhoto > 0) parts += "$missingPhoto 件缺封面图（详情页可补图）"
                if (aiFillCancelRequested) parts += "已手动停止"
                fatalMessage?.let { parts += "AI 已停止：$it" }
                val message = parts.joinToString("，")
                _aiFill.value = AiFillState(running = false, current = success + failed, total = targets.size)
                eventChannel.trySend(message)
            }
        }
    }

    fun cancelAiFill() {
        aiFillCancelRequested = true
        if (_aiFill.value.running) {
            _aiFill.value = _aiFill.value.copy(progress = "正在停止 AI 补全（当前这件完成后停止）…")
        }
    }

    suspend fun confirmReview(captureId: String, draft: ItemDraft?): Result<ItemEntity> =
        runCatching {
            val capture = container.wardrobeRepository.getCapture(captureId) ?: error("待确认项不存在")
            val base = draft ?: capture.aiResultJson?.let { decodeJsonOrNull<ItemDraft>(it) } ?: ItemDraft()
            val memberId = base.memberId ?: capture.memberId ?: error("请先选择归属成员")
            if (base.name.isBlank()) error("请先填写衣物名称")
            val photo = container.photoStore.copyToItemPhotos(capture.mediaUri) ?: error("图片处理失败，请重新发送")
            container.wardrobeRepository.confirmCapture(
                captureId = captureId,
                memberId = memberId,
                draftOverride = base.copy(memberId = memberId),
                itemPhotoPath = photo
            ) ?: error("确认入库失败，请稍后重试")
        }

    suspend fun discardReview(captureId: String): Result<Unit> =
        runCatching { container.wardrobeRepository.discardCapture(captureId) }

    fun confirmReviewNow(captureId: String, draft: ItemDraft?) {
        viewModelScope.launch {
            confirmReview(captureId, draft)
                .onSuccess { eventChannel.trySend("已确认入库") }
                .onFailure { eventChannel.trySend(it.message ?: "确认入库失败") }
        }
    }

    fun discardReviewNow(captureId: String) {
        viewModelScope.launch {
            discardReview(captureId)
                .onSuccess { eventChannel.trySend("已丢弃这张待确认图片") }
                .onFailure { eventChannel.trySend(it.message ?: "丢弃失败") }
        }
    }

    fun undoInvocation(invocationId: String) {
        viewModelScope.launch {
            val ok = runCatching { container.toolRuntime.undo(invocationId) }.getOrDefault(false)
            eventChannel.trySend(
                if (ok) "已撤销，这件回到待确认，可修改后重新入库" else "无法撤销：可能已经产生穿着记录，或已经撤销过了"
            )
        }
    }

    // ---------- Today / feedback / insights ----------

    fun acceptSuggestion(suggestion: OutfitSuggestion) {
        viewModelScope.launch {
            val result = runCatching {
                container.wardrobeRepository.acceptOutfit(
                    memberId = suggestion.memberId,
                    itemIds = suggestion.items.map { it.id },
                    weatherJson = suggestion.weather?.let { AppJson.encodeToString(it) }
                )
            }
            result.onSuccess {
                _excludedByMember.update { it - suggestion.memberId }
                eventChannel.trySend("已为${suggestion.memberName}记录今天这套")
            }.onFailure { eventChannel.trySend(it.message ?: "记录失败") }
        }
    }

    fun swapSuggestion(suggestion: OutfitSuggestion) {
        viewModelScope.launch {
            val ids = suggestion.items.map { it.id }
            val result = runCatching {
                container.wardrobeRepository.recordOutfitFeedback(
                    memberId = suggestion.memberId,
                    itemIds = ids,
                    weatherJson = suggestion.weather?.let { AppJson.encodeToString(it) },
                    feedback = Feedback.REJECTED
                )
            }
            result.onSuccess {
                _excludedByMember.update { it + (suggestion.memberId to ids.toSet()) }
            }.onFailure { eventChannel.trySend(it.message ?: "换一套失败") }
        }
    }

    fun feedbackSuggestion(suggestion: OutfitSuggestion, feedback: String) {
        viewModelScope.launch {
            val ids = suggestion.items.map { it.id }
            val result = runCatching {
                container.wardrobeRepository.recordOutfitFeedback(
                    memberId = suggestion.memberId,
                    itemIds = ids,
                    weatherJson = suggestion.weather?.let { AppJson.encodeToString(it) },
                    feedback = feedback
                )
            }
            result.onSuccess {
                _excludedByMember.update { it + (suggestion.memberId to ids.toSet()) }
                eventChannel.trySend("已记下反馈，下次推荐会参考")
            }.onFailure { eventChannel.trySend(it.message ?: "反馈保存失败") }
        }
    }

    fun acceptOutfitCard(memberId: String, itemIds: List<String>) {
        viewModelScope.launch {
            val result = runCatching {
                container.wardrobeRepository.acceptOutfit(
                    memberId = memberId,
                    itemIds = itemIds,
                    weatherJson = services.currentOutfitWeatherJson()
                )
            }
            result.onSuccess {
                _excludedByMember.update { it - memberId }
                eventChannel.trySend("已记录今天这套")
            }.onFailure { eventChannel.trySend(it.message ?: "记录失败") }
        }
    }

    fun feedbackOutfitCard(memberId: String, itemIds: List<String>, feedback: String) {
        viewModelScope.launch {
            val result = runCatching {
                container.wardrobeRepository.recordOutfitFeedback(
                    memberId = memberId,
                    itemIds = itemIds,
                    weatherJson = services.currentOutfitWeatherJson(),
                    feedback = feedback
                )
            }
            result.onSuccess {
                eventChannel.trySend("已记下反馈，下次推荐会参考")
            }.onFailure { eventChannel.trySend(it.message ?: "反馈保存失败") }
        }
    }

    fun swapOutfitCard(memberId: String, itemIds: List<String>) {
        viewModelScope.launch {
            val member = container.memberRepository.getMember(memberId)
            if (member == null || member.archivedAt != null) {
                eventChannel.trySend("成员不存在或已归档")
                return@launch
            }
            val previous = runCatching {
                container.wardrobeRepository.recordOutfitFeedback(
                    memberId = memberId,
                    itemIds = itemIds,
                    weatherJson = services.currentOutfitWeatherJson(),
                    feedback = Feedback.REJECTED
                )
            }
            if (previous.isFailure) {
                eventChannel.trySend(previous.exceptionOrNull()?.message ?: "换一套失败")
                return@launch
            }
            _excludedByMember.update { it + (memberId to itemIds.toSet()) }
            val now = System.currentTimeMillis()
            val next = container.services.suggestOutfit(
                member = member,
                nowMillis = now,
                excludeItemIds = itemIds.toSet()
            )
            if (next == null) {
                eventChannel.trySend("目前没有别的搭配了，可以丢几件新衣服进来")
                return@launch
            }
            val card = suggestionToCard(next)
            runCatching {
                container.conversationRepository.createMessage(
                    role = MessageRole.ACTION,
                    text = "换了一套供${member.name}参考。",
                    cards = listOf(card),
                    refs = EntityRefs(
                        itemIds = next.items.map { it.id },
                        memberIds = listOf(memberId)
                    )
                )
            }.onFailure { eventChannel.trySend(it.message ?: "生成新搭配失败") }
        }
    }

    private suspend fun suggestionToCard(suggestion: OutfitSuggestion): OutfitCard {
        val briefs = suggestion.items.map { item ->
            val photos = container.wardrobeRepository.photosOf(item.id)
            OutfitItemBrief(
                itemId = item.id,
                name = item.name,
                imagePath = photos.firstOrNull { it.isPrimary }?.localPath ?: photos.firstOrNull()?.localPath,
                category = item.category
            )
        }
        val weatherSummary = suggestion.weather?.let {
            listOfNotNull(it.cityName, it.feelsLikeC?.let { temp -> "体感 ${temp.toInt()}℃" }, it.label).joinToString(" · ")
        }
        return OutfitCard(
            memberId = suggestion.memberId,
            memberName = suggestion.memberName,
            items = briefs,
            reason = suggestion.reason,
            weatherSummary = weatherSummary,
            targetWarmth = suggestion.targetWarmth,
            complete = suggestion.complete
        )
    }

    fun dismissInsight(id: String) {
        viewModelScope.launch { container.preferences.dismissInsight(id) }
    }

    fun clearDismissedInsights() {
        viewModelScope.launch { container.preferences.clearDismissedInsights() }
    }

    // ---------- Weather ----------

    fun setCity(city: City) {
        viewModelScope.launch {
            container.preferences.setWeatherCity(city)
        }
    }

    fun refreshWeather(showSuccess: Boolean = false) {
        viewModelScope.launch {
            val city = container.preferences.prefs.first().weatherCity
            if (city == null) {
                eventChannel.trySend("请先选择城市")
                return@launch
            }
            runCatching { container.weatherRepository.fetch(city) }
                .onSuccess {
                    container.preferences.setWeatherCache(it)
                    if (showSuccess) eventChannel.trySend("天气已更新")
                }
                .onFailure { eventChannel.trySend(it.message ?: "天气暂时取不到，先用已有数据") }
        }
    }

    // ---------- AI settings ----------

    suspend fun hasApiKey(): Boolean = container.secretStore.loadApiKey() != null

    suspend fun saveAndTestAi(config: AiProviderConfig, keyInput: String): Result<AiCapabilityResult> =
        runCatching {
            com.familywardrobe.app.ai.providerConfigError(config)?.let { error(it) }
            val key = keyInput.trim().ifBlank {
                container.secretStore.loadApiKey() ?: error("请填写 API Key")
            }
            container.preferences.setAiConfig(config)
            if (keyInput.isNotBlank()) container.secretStore.saveApiKey(keyInput.trim())
            container.preferences.setAiCapabilities(null)
            val result = container.llmClient.testCapabilities(config, key)
            container.preferences.setAiCapabilities(AppJson.encodeToString(result))
            result
        }

    suspend fun clearApiKey(): Result<Unit> = runCatching {
        container.secretStore.clearApiKey()
        container.preferences.setAiCapabilities(null)
    }

    // ---------- Skills ----------

    suspend fun setSkillDisabled(skillId: String, disabled: Boolean) {
        container.preferences.setSkillDisabled(skillId, disabled)
    }

    fun skillPackages() = container.skillRegistry.allSkills()

    companion object {
        const val WEATHER_STALE_MILLIS = 60L * 60 * 1000
        const val MAX_ATTACHMENTS = 6
        const val MAX_ORDER_CSV_BYTES = 20 * 1024 * 1024

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(container) as T
            }
    }
}
