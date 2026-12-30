package com.familywardrobe.app.ui.board

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.familywardrobe.app.core.decodeJsonOrNull
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.domain.insight.Insight
import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import com.familywardrobe.app.domain.model.CaptureStatus
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.ItemDraft
import com.familywardrobe.app.domain.model.ReviewCard
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.outfit.OutfitSuggestion
import com.familywardrobe.app.domain.weather.weatherLabel
import com.familywardrobe.app.ui.ComposerState
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.EmptyHint
import com.familywardrobe.app.ui.components.InitialAvatar
import com.familywardrobe.app.ui.components.PhotoImage
import com.familywardrobe.app.ui.components.SoftCard
import com.familywardrobe.app.ui.navigation.AppScreen
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardScreen(
    state: MainUiState,
    composer: ComposerState,
    viewModel: MainViewModel,
    onCamera: () -> Unit,
    onPickImages: () -> Unit
) {
    val activeModules = state.activeModuleIds
    val selectedId = state.selectedId
    val selectedMember = state.activeMembers.firstOrNull { it.id == selectedId }
    val scopeLabel = selectedMember?.name ?: "全家"
    val memberFilter = selectedMember?.id
    val pending = remember(state.captures, selectedId) {
        state.captures.filter { capture ->
            (capture.status == CaptureStatus.NEEDS_CONFIRM || capture.status == CaptureStatus.FAILED) &&
                capture.aiResultJson != null &&
                (selectedId == null || selectedId == ALL_MEMBERS_ID || capture.memberId == null || capture.memberId == selectedId)
        }
    }
    val recentItems = remember(state.wardrobeItems, state.activeMembers, selectedId) {
        val activeIds = state.activeMembers.map { it.id }.toSet()
        state.wardrobeItems
            .filter { it.memberId in activeIds && (selectedId == null || selectedId == ALL_MEMBERS_ID || it.memberId == selectedId) }
            .sortedByDescending { it.createdAt }
            .take(8)
    }
    val pendingCaptureIds = remember(state.captures) { state.captures.map { it.id }.toSet() }
    val cardActions = remember(viewModel) {
        CardActions(
            onUndo = viewModel::undoInvocation,
            onOpenItem = { viewModel.navigate(AppScreen.ItemDetail(it)) },
            onOpenWardrobe = { viewModel.navigate(it) },
            onConfirmCapture = { id, draft -> viewModel.confirmReviewNow(id, draft) },
            onDiscardCapture = viewModel::discardReviewNow,
            onAcceptOutfit = viewModel::acceptOutfitCard,
            onSwapOutfit = viewModel::swapOutfitCard,
            onFeedbackOutfit = viewModel::feedbackOutfitCard
        )
    }
    var selectedSuggestion by remember { mutableStateOf<OutfitSuggestion?>(null) }
    var selectedInsight by remember { mutableStateOf<Insight?>(null) }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            // 顶栏：品牌 + 日期/问候 + 三个全局入口；不再占用大面积做口号式标题。
            item(key = "top_bar") {
                DashboardTopBar(viewModel)
            }
            if ("family_chips" in activeModules) {
                item(key = "scope") {
                    MemberScopeBar(state, viewModel)
                }
            }
            if (state.aiCapability?.ok != true) {
                item(key = "ai_banner") {
                    AiSetupBanner(viewModel, tested = state.aiCapability != null)
                }
            }

            if ("today_outfits" in activeModules) {
                item(key = "today") {
                    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        DashboardSectionHeader(
                            title = "今日穿搭",
                            modifier = Modifier.padding(horizontal = 20.dp),
                            trailing = { WeatherChip(state, viewModel) }
                        )
                        Spacer(Modifier.height(10.dp))
                        if (state.suggestions.isEmpty()) {
                            EmptyHint(
                                icon = Icons.Outlined.Checkroom,
                                title = "还没有可以搭配的衣服",
                                message = "把衣服照片、购物截图或一句话丢进底部输入栏，或者先手动录入几件。",
                                modifier = Modifier.padding(horizontal = 4.dp),
                                actionLabel = "手动录入一件",
                                onAction = { viewModel.navigate(AppScreen.ItemForm(memberId = memberFilter)) }
                            )
                        } else if (state.suggestions.size == 1) {
                            val suggestion = state.suggestions.first()
                            TodayOutfitCard(
                                suggestion = suggestion,
                                memberColor = memberColorOf(state, suggestion.memberId),
                                photoFor = { state.photosByItem[it] },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                                onDetails = { selectedSuggestion = suggestion },
                                onAccept = { viewModel.acceptSuggestion(suggestion) },
                                onSwap = { viewModel.swapSuggestion(suggestion) },
                                onFeedback = { feedback -> viewModel.feedbackSuggestion(suggestion, feedback) }
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(state.suggestions, key = { it.memberId }) { suggestion ->
                                    TodayOutfitCard(
                                        suggestion = suggestion,
                                        memberColor = memberColorOf(state, suggestion.memberId),
                                        photoFor = { state.photosByItem[it] },
                                        modifier = Modifier.width(300.dp),
                                        onDetails = { selectedSuggestion = suggestion },
                                        onAccept = { viewModel.acceptSuggestion(suggestion) },
                                        onSwap = { viewModel.swapSuggestion(suggestion) },
                                        onFeedback = { feedback -> viewModel.feedbackSuggestion(suggestion, feedback) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if ("pending_review" in activeModules && pending.isNotEmpty()) {
                item(key = "pending_header") {
                    DashboardSectionHeader(
                        title = "待确认（${pending.size}）",
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp)
                    )
                }
                item(key = "pending_cards") {
                    Column(Modifier.padding(top = 10.dp)) {
                        pending.forEach { capture ->
                            val draft = remember(capture.id, capture.aiResultJson) {
                                decodeJsonOrNull<ItemDraft>(capture.aiResultJson) ?: ItemDraft()
                            }
                            val card = ReviewCard(
                                captureId = capture.id,
                                imagePath = capture.mediaUri,
                                draft = draft,
                                question = draft.reviewQuestion ?: "确认一下再入库，可以吗？",
                                memberName = state.activeMembers.firstOrNull { it.id == draft.memberId }?.name
                            )
                            CardView(
                                card = card,
                                invocationStatus = null,
                                actions = cardActions,
                                members = state.activeMembers,
                                pendingCaptureIds = pendingCaptureIds,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if ("wardrobe_overview" in activeModules) {
                item(key = "overview") {
                    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
                        DashboardSectionHeader(
                            title = "衣橱概览",
                            modifier = Modifier.padding(horizontal = 20.dp),
                            actionLabel = "全部衣物",
                            onAction = {
                                viewModel.navigate(
                                    AppScreen.Wardrobe(title = "${scopeLabel}的衣物", memberId = memberFilter)
                                )
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        OverviewModule(
                            state = state,
                            scopeMemberId = memberFilter,
                            scopeLabel = scopeLabel,
                            onOpen = { viewModel.navigate(it) }
                        )
                    }
                }
            }

            if ("insights" in activeModules) {
                item(key = "insights") {
                    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
                        DashboardSectionHeader(
                            title = "衣橱洞察",
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        if (state.insights.isEmpty()) {
                            SoftCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Outlined.Lightbulb,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text("暂时没有新的洞察", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            if (state.overview.totalItems < 5) {
                                                "先放几件衣服进来，我会持续观察结构、闲置和高龄单品。"
                                            } else {
                                                "当前没发现明显的结构偏科、长期闲置或高龄更新候选。"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else if (state.insights.size == 1) {
                            InsightPreviewCard(
                                insight = state.insights.first(),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                                onClick = { selectedInsight = state.insights.first() }
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(state.insights, key = { it.id }) { insight ->
                                    InsightPreviewCard(
                                        insight = insight,
                                        modifier = Modifier.width(280.dp),
                                        onClick = { selectedInsight = insight }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if ("recent_items" in activeModules && recentItems.isNotEmpty()) {
                item(key = "recent") {
                    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
                        DashboardSectionHeader(
                            title = "最近入库",
                            modifier = Modifier.padding(horizontal = 20.dp),
                            actionLabel = "全部",
                            onAction = {
                                viewModel.navigate(
                                    AppScreen.Wardrobe(
                                        title = if (selectedMember != null) "${selectedMember.name}的衣物" else "全部衣物",
                                        memberId = memberFilter
                                    )
                                )
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(recentItems, key = { it.id }) { item ->
                                RecentItemCard(
                                    item = item,
                                    photo = state.photosByItem[item.id],
                                    memberName = state.allMembers.firstOrNull { it.id == item.memberId }?.name ?: "未知成员",
                                    onClick = { viewModel.navigate(AppScreen.ItemDetail(item.id)) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "bottom_space") { Spacer(Modifier.height(8.dp)) }
        }
        InputDock(
            composer = composer,
            viewModel = viewModel,
            onCamera = onCamera,
            onPickImages = onPickImages
        )
    }

    selectedSuggestion?.let { suggestion ->
        OutfitDetailSheet(
            suggestion = suggestion,
            photoFor = { state.photosByItem[it] },
            onDismiss = { selectedSuggestion = null },
            onAccept = {
                selectedSuggestion = null
                viewModel.acceptSuggestion(suggestion)
            },
            onSwap = {
                selectedSuggestion = null
                viewModel.swapSuggestion(suggestion)
            },
            onFeedback = { feedback ->
                selectedSuggestion = null
                viewModel.feedbackSuggestion(suggestion, feedback)
            }
        )
    }
    selectedInsight?.let { insight ->
        InsightDetailSheet(
            insight = insight,
            state = state,
            onDismiss = { selectedInsight = null },
            onOpenWardrobe = {
                selectedInsight = null
                viewModel.navigate(
                    AppScreen.Wardrobe(
                        title = insight.title,
                        memberId = insight.memberId,
                        onlyItemIds = insight.itemIds
                    )
                )
            },
            onDismissInsight = {
                selectedInsight = null
                viewModel.dismissInsight(insight.id)
            }
        )
    }
}

private fun memberColorOf(state: MainUiState, memberId: String): String =
    state.activeMembers.firstOrNull { it.id == memberId }?.avatarColor ?: "#B45638"

/** Compact top bar: brand + date/greeting on the left, global entries on the right. */
@Composable
private fun DashboardTopBar(viewModel: MainViewModel) {
    val now = LocalDate.now()
    val dateText = now.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE))
    val greeting = when (java.time.LocalTime.now().hour) {
        in 5..10 -> "早上好"
        in 11..17 -> "下午好"
        else -> "晚上好"
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("衣橱管家", style = MaterialTheme.typography.headlineMedium)
            Text(
                "$greeting · $dateText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = viewModel::openConversation) {
            Icon(Icons.Outlined.Forum, contentDescription = "最近对话")
        }
        IconButton(onClick = { viewModel.navigate(AppScreen.MemberList) }) {
            Icon(Icons.Outlined.Groups, contentDescription = "家庭成员")
        }
        IconButton(onClick = { viewModel.navigate(AppScreen.Settings) }) {
            Icon(Icons.Outlined.Settings, contentDescription = "设置")
        }
    }
}

/** Single-choice scope switcher; compact enough that 全家 + 3 members fit on one line. */
@Composable
private fun MemberScopeBar(state: MainUiState, viewModel: MainViewModel) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "all") {
            ScopePill(
                selected = state.selectedId == ALL_MEMBERS_ID || state.selectedId == null,
                onClick = { viewModel.selectMember(ALL_MEMBERS_ID) }
            ) {
                Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("全家", style = MaterialTheme.typography.labelLarge)
            }
        }
        items(state.activeMembers, key = { it.id }) { member ->
            ScopePill(
                selected = state.selectedId == member.id,
                onClick = { viewModel.selectMember(member.id) }
            ) {
                InitialAvatar(member.name, member.avatarColor, size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text(member.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ScopePill(
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/** Section title used on the home board: compact sans-serif label with optional trailing chip/action. */
@Composable
private fun DashboardSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f)
        )
        when {
            actionLabel != null && onAction != null -> TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) { Text(actionLabel, style = MaterialTheme.typography.labelLarge) }
            trailing != null -> trailing()
        }
    }
}

/** Weather lives in the Today section header instead of its own strip. */
@Composable
private fun WeatherChip(state: MainUiState, viewModel: MainViewModel) {
    val weather = state.weather
    val city = state.prefs.weatherCity
    val text = when {
        weather != null -> listOfNotNull(
            city?.name,
            "${weather.currentTempC.toInt()}℃ ${weatherLabel(weather.weatherCode)}"
        ).joinToString(" · ")
        city != null -> "${city.name} · 更新天气"
        else -> "设置天气"
    }
    Surface(
        onClick = { viewModel.navigate(AppScreen.Weather) },
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (weather != null && weather.weatherCode in listOf(0, 1, 2)) Icons.Outlined.WbSunny else Icons.Outlined.Cloud,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AiSetupBanner(viewModel: MainViewModel, tested: Boolean) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { viewModel.navigate(AppScreen.AiSettings) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (tested) "AI 能力检查没有通过，点这里重新配置或换模型" else "配置 AI 后，照片和一句话就能自动整理；点这里开始",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            Text("配置", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun TodayOutfitCard(
    suggestion: OutfitSuggestion,
    memberColor: String,
    photoFor: (String) -> String?,
    modifier: Modifier = Modifier,
    onDetails: () -> Unit,
    onAccept: () -> Unit,
    onSwap: () -> Unit,
    onFeedback: (String) -> Unit
) {
    var showFeedback by remember(suggestion.memberId, suggestion.items.map { it.id }) { mutableStateOf(false) }
    SoftCard(modifier = modifier, onClick = onDetails) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    suggestion.items.forEach { item ->
                        PhotoImage(
                            path = photoFor(item.id),
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            corner = 18.dp
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InitialAvatar(suggestion.memberName, memberColor, size = 20.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(suggestion.memberName, style = MaterialTheme.typography.labelLarge)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                ) {
                    Text(
                        "厚薄 ${suggestion.targetWarmth}/5",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp)) {
                Text(
                    suggestion.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAccept,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) { Text("就这套", maxLines = 1) }
                    OutlinedButton(
                        onClick = onSwap,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) { Text("换一套", maxLines = 1) }
                    TextButton(
                        onClick = { showFeedback = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                    ) { Text("不合适", maxLines = 1) }
                }
            }
        }
    }
    if (showFeedback) {
        FeedbackDialog(
            onDismiss = { showFeedback = false },
            onSelect = { feedback ->
                showFeedback = false
                onFeedback(feedback)
            }
        )
    }
}

@Composable
private fun InsightPreviewCard(
    insight: Insight,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    SoftCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)) {
                Icon(
                    Icons.Outlined.Lightbulb,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(8.dp).size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when (insight.rule) {
                        "STRUCTURE" -> "结构观察"
                        "IDLE_30" -> "闲置提醒"
                        "OLD_UPDATE" -> "更新参考"
                        "SEASON_GAP" -> "当季缺口"
                        else -> "衣橱洞察"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(2.dp))
                Text(insight.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    insight.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewModule(
    state: MainUiState,
    scopeMemberId: String?,
    scopeLabel: String,
    onOpen: (AppScreen.Wardrobe) -> Unit
) {
    val overview = state.overview
    SoftCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            if (overview.totalItems == 0) {
                Text("还没有衣物数据", style = MaterialTheme.typography.titleMedium)
                Text(
                    "添加第一件衣服后，这里会显示数量、品类分布、常见颜色、品牌和 30 天未穿提醒。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OverviewMetric(
                        value = "${overview.totalItems}",
                        label = "件衣物",
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onOpen(AppScreen.Wardrobe(title = "${scopeLabel}的衣物", memberId = scopeMemberId))
                            }
                    )
                    VerticalDivider(
                        modifier = Modifier.height(34.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    OverviewMetric(
                        value = "${overview.memberCount}",
                        label = "位成员",
                        modifier = Modifier.weight(1f)
                    )
                    VerticalDivider(
                        modifier = Modifier.height(34.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    OverviewMetric(
                        value = "${overview.idleCount}",
                        label = "30 天未穿",
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onOpen(
                                    AppScreen.Wardrobe(
                                        title = "$scopeLabel · 30 天没穿",
                                        memberId = scopeMemberId,
                                        notWornForDays = 30
                                    )
                                )
                            }
                    )
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    OverviewFact(
                        label = "${Seasons.label(overview.seasonCode)}季可穿",
                        value = "${overview.seasonCount} 件",
                        trailingChevron = true,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onOpen(
                                    AppScreen.Wardrobe(
                                        title = "$scopeLabel · 当季可穿",
                                        memberId = scopeMemberId,
                                        season = overview.seasonCode
                                    )
                                )
                            }
                    )
                    OverviewFact(
                        label = "已穿过",
                        value = if (overview.wornItemCount > 0) {
                            "${overview.wornItemCount} 件 · 累计 ${overview.wearCountTotal} 次"
                        } else {
                            "还没有记录"
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                val categories = overview.categoryCounts.filterValues { it > 0 }.entries.sortedByDescending { it.value }
                if (categories.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "品类分布",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(50))
                    ) {
                        categories.forEach { (code, count) ->
                            Box(
                                Modifier
                                    .weight(count.toFloat())
                                    .fillMaxHeight()
                                    .background(categoryColor(code))
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { (code, count) ->
                            Surface(
                                onClick = {
                                    onOpen(
                                        AppScreen.Wardrobe(
                                            title = "$scopeLabel · ${Categories.label(code)}",
                                            memberId = scopeMemberId,
                                            category = code
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(categoryColor(code))
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(Categories.label(code), style = MaterialTheme.typography.labelMedium)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "$count",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                if (overview.topColors.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "常见颜色",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        overview.topColors.forEach { (name, count) ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(colorSwatchOf(name) ?: MaterialTheme.colorScheme.outlineVariant)
                                            .border(
                                                1.dp,
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                                                CircleShape
                                            )
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(name, style = MaterialTheme.typography.labelMedium)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "$count",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                if (overview.brandCount > 0) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "品牌",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        val topNames = overview.topBrands.joinToString(" · ") { it.first }
                        Text(
                            "${overview.brandCount} 个" + if (topNames.isNotEmpty()) " · $topNames" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewFact(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    trailingChevron: Boolean = false
) {
    Column(modifier = modifier.padding(vertical = 2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (trailingChevron) {
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun OverviewMetric(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.headlineMedium)
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Muted, theme-friendly colors for category dots and the proportion bar. */
private fun categoryColor(code: String): Color = when (code) {
    Categories.TOP -> Color(0xFFC46A4A)
    Categories.BOTTOM -> Color(0xFF6E8F72)
    Categories.DRESS -> Color(0xFFD9A04A)
    Categories.OUTERWEAR -> Color(0xFF8C7BB0)
    Categories.SHOES -> Color(0xFF5B8FA0)
    Categories.ACCESSORY -> Color(0xFFC98AA0)
    else -> Color(0xFFA99A8D)
}

/** Best-effort swatch for a free-form color name produced by AI or the user. */
private fun colorSwatchOf(name: String): Color? {
    val n = name.trim().lowercase()
    fun has(vararg keys: String) = keys.any { n.contains(it) }
    return when {
        has("黑") -> Color(0xFF2E2A28)
        has("白", "米") -> Color(0xFFF3EFE7)
        has("银", "灰") -> Color(0xFF9AA0A6)
        has("粉") -> Color(0xFFE7A7B5)
        has("红", "酒", "玫", "砖") -> Color(0xFFB4463B)
        has("藏青", "牛仔", "蓝") -> Color(0xFF4C6FA5)
        has("绿") -> Color(0xFF5F8A63)
        has("紫") -> Color(0xFF8B6FA8)
        has("金", "黄", "橙", "橘", "驼", "卡其") -> Color(0xFFD6A244)
        has("棕", "咖", "褐", "栗") -> Color(0xFF8B5E3C)
        else -> null
    }
}

@Composable
private fun RecentItemCard(item: ItemEntity, photo: String?, memberName: String, onClick: () -> Unit) {
    SoftCard(modifier = Modifier.width(112.dp), onClick = onClick) {
        Column(Modifier.padding(8.dp)) {
            PhotoImage(photo, Modifier.fillMaxWidth().height(92.dp), corner = 16.dp)
            Spacer(Modifier.height(6.dp))
            Text(
                item.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                memberName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OutfitDetailSheet(
    suggestion: OutfitSuggestion,
    photoFor: (String) -> String?,
    onDismiss: () -> Unit,
    onAccept: () -> Unit,
    onSwap: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showFeedback by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Text("${suggestion.memberName}的今日搭配", style = MaterialTheme.typography.headlineMedium)
            if (suggestion.weather != null) {
                Text(
                    listOfNotNull(
                        suggestion.weather.cityName,
                        suggestion.weather.feelsLikeC?.let { "体感 ${it.toInt()}℃" },
                        suggestion.weather.label
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))
            suggestion.items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PhotoImage(photoFor(item.id), Modifier.size(70.dp), corner = 16.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(Categories.label(item.category), item.location).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("为什么这样搭", style = MaterialTheme.typography.titleMedium)
            Text(
                suggestion.reason + if (!suggestion.complete) " 目前还组不成完整一套，先把合适的单品列出来。" else "",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAccept, modifier = Modifier.weight(1f)) { Text("就这套") }
                OutlinedButton(onClick = onSwap, modifier = Modifier.weight(1f)) { Text("换一套") }
                TextButton(onClick = { showFeedback = true }) { Text("不合适") }
            }
            Spacer(Modifier.height(22.dp))
        }
    }
    if (showFeedback) {
        FeedbackDialog(
            onDismiss = { showFeedback = false },
            onSelect = { feedback ->
                showFeedback = false
                onFeedback(feedback)
            }
        )
    }
}

@Composable
private fun InsightDetailSheet(
    insight: Insight,
    state: MainUiState,
    onDismiss: () -> Unit,
    onOpenWardrobe: () -> Unit,
    onDismissInsight: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val items = insight.itemIds.mapNotNull { id -> state.wardrobeItems.firstOrNull { it.id == id } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text(insight.title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Text(insight.summary, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(6.dp))
            Text(insight.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            if (items.isNotEmpty()) {
                Text("涉及的衣物（${items.size}）", style = MaterialTheme.typography.titleMedium)
                items.take(20).forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PhotoImage(state.photosByItem[item.id], Modifier.size(54.dp), corner = 12.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOfNotNull(
                                    state.allMembers.firstOrNull { it.id == item.memberId }?.name,
                                    Categories.label(item.category),
                                    item.location
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (items.size > 20) {
                    Text("还有 ${items.size - 20} 件，点下方按钮查看全部。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenWardrobe, modifier = Modifier.weight(1f)) { Text("查看相关衣物") }
                OutlinedButton(onClick = onDismissInsight, modifier = Modifier.weight(1f)) { Text("暂不提醒") }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("关闭") }
            Spacer(Modifier.height(18.dp))
        }
    }
}
