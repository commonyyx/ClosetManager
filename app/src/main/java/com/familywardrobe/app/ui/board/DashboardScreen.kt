package com.familywardrobe.app.ui.board

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.familywardrobe.app.data.local.CaptureEntity
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.domain.insight.Insight
import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import com.familywardrobe.app.domain.model.CaptureStatus
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.Feedback
import com.familywardrobe.app.domain.model.ItemDraft
import com.familywardrobe.app.domain.model.ReviewCard
import com.familywardrobe.app.domain.outfit.OutfitSuggestion
import com.familywardrobe.app.domain.outfit.targetWarmthForTemperature
import com.familywardrobe.app.domain.weather.weatherLabel
import com.familywardrobe.app.ui.ComposerState
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.EmptyHint
import com.familywardrobe.app.ui.components.InitialAvatar
import com.familywardrobe.app.ui.components.PhotoImage
import com.familywardrobe.app.ui.components.SectionHeader
import com.familywardrobe.app.ui.components.SoftCard
import com.familywardrobe.app.ui.navigation.AppScreen
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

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
            contentPadding = PaddingValues(bottom = 18.dp)
        ) {
            item(key = "header") {
                DashboardHeader(state, viewModel)
            }
            if ("family_chips" in activeModules) {
                item(key = "member_chips") {
                    MemberChips(state, viewModel)
                }
            }
            item(key = "weather") {
                WeatherStrip(state, viewModel)
            }
            if (state.aiCapability?.ok != true) {
                item(key = "ai_banner") {
                    AiSetupBanner(viewModel, tested = state.aiCapability != null)
                }
            }

            if ("today_outfits" in activeModules) {
                item(key = "today_header") {
                    SectionHeader(
                        title = "今日穿搭",
                        subtitle = if (selectedMember != null) "给${selectedMember.name}的一套建议，点开看细节" else "全家每人一套，点开卡片看细节",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                item(key = "today") {
                    if (state.suggestions.isEmpty()) {
                        EmptyHint(
                            icon = Icons.Outlined.Checkroom,
                            title = "还没有可以搭配的衣服",
                            message = "把衣服照片或购物截图丢进底部输入台，或者点“手动录入”先放几件进来。",
                            modifier = Modifier.padding(horizontal = 12.dp),
                            actionLabel = "手动录入一件",
                            onAction = { viewModel.navigate(AppScreen.ItemForm(memberId = memberFilter)) }
                        )
                    } else if (state.suggestions.size == 1) {
                        val suggestion = state.suggestions.first()
                        TodayOutfitCard(
                            suggestion = suggestion,
                            photoFor = { state.photosByItem[it] },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            onDetails = { selectedSuggestion = suggestion },
                            onAccept = { viewModel.acceptSuggestion(suggestion) },
                            onSwap = { viewModel.swapSuggestion(suggestion) },
                            onFeedback = { feedback -> viewModel.feedbackSuggestion(suggestion, feedback) }
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(state.suggestions, key = { it.memberId }) { suggestion ->
                                TodayOutfitCard(
                                    suggestion = suggestion,
                                    photoFor = { state.photosByItem[it] },
                                    modifier = Modifier.width(310.dp),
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

            if ("pending_review" in activeModules && pending.isNotEmpty()) {
                item(key = "pending_header") {
                    SectionHeader(
                        title = "待确认",
                        subtitle = "AI 拿不准的地方，只需要回答一个问题",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                items(pending, key = { "capture_${it.id}" }) { capture ->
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
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if ("insights" in activeModules) {
                item(key = "insights_header") {
                    SectionHeader(
                        title = "衣橱观察",
                        subtitle = "根据已有衣物算出来的结构、闲置和更新提醒",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                item(key = "insights") {
                    if (state.insights.isEmpty()) {
                        SoftCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                                Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("暂时没有要提醒的", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (state.overview.totalItems < 5) "衣橱里的数据还不多。先放几件衣服进来，我会持续观察结构、闲置和高龄单品。"
                                        else "当前没发现明显的结构偏科、长期闲置或高龄更新候选。",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(state.insights, key = { it.id }) { insight ->
                                InsightPreviewCard(insight, onClick = { selectedInsight = insight })
                            }
                        }
                    }
                }
            }

            if ("wardrobe_overview" in activeModules) {
                item(key = "overview_header") {
                    SectionHeader(
                        title = "衣橱数据",
                        subtitle = "$scopeLabel · 点数字或品类查看明细",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                item(key = "overview") {
                    OverviewModule(
                        state = state,
                        scopeMemberId = memberFilter,
                        scopeLabel = scopeLabel,
                        onOpen = { viewModel.navigate(it) }
                    )
                }
            }

            if ("recent_items" in activeModules && recentItems.isNotEmpty()) {
                item(key = "recent_header") {
                    SectionHeader(
                        title = "最近入库",
                        subtitle = "刚放进来的衣服",
                        actionLabel = "全部",
                        onAction = {
                            viewModel.navigate(
                                AppScreen.Wardrobe(
                                    title = if (selectedMember != null) "${selectedMember.name}的衣物" else "全部衣物",
                                    memberId = memberFilter
                                )
                            )
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                item(key = "recent") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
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

            item(key = "bottom_space") { Spacer(Modifier.height(12.dp)) }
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

@Composable
private fun DashboardHeader(state: MainUiState, viewModel: MainViewModel) {
    val now = LocalDate.now()
    val dateText = now.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE))
    val hour = java.time.LocalTime.now().hour
    val greeting = when (hour) {
        in 5..10 -> "早上好"
        in 11..17 -> "下午好"
        else -> "晚上好"
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text("$greeting · $dateText", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Text("今天，穿点什么？", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "看看全家的衣橱，或者把刚买的那件丢给我。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = { viewModel.navigate(AppScreen.MemberList) }) {
            Icon(Icons.Outlined.Groups, contentDescription = "家庭成员")
        }
        IconButton(onClick = { viewModel.navigate(AppScreen.Settings) }) {
            Icon(Icons.Outlined.Settings, contentDescription = "设置")
        }
    }
}

@Composable
private fun MemberChips(state: MainUiState, viewModel: MainViewModel) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "all") {
            FilterChip(
                selected = state.selectedId == ALL_MEMBERS_ID || state.selectedId == null,
                onClick = { viewModel.selectMember(ALL_MEMBERS_ID) },
                label = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("全家")
                    }
                }
            )
        }
        items(state.activeMembers, key = { it.id }) { member ->
            FilterChip(
                selected = state.selectedId == member.id,
                onClick = { viewModel.selectMember(member.id) },
                label = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InitialAvatar(member.name, member.avatarColor, size = 22.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(member.name)
                    }
                }
            )
        }
    }
}

@Composable
private fun WeatherStrip(state: MainUiState, viewModel: MainViewModel) {
    val weather = state.weather
    val city = state.prefs.weatherCity
    val text = when {
        weather != null -> {
            "${city?.name.orEmpty()} · ${weather.currentTempC.toInt()}℃ ${weatherLabel(weather.weatherCode)} · 体感 ${weather.feelsLikeC.toInt()}℃"
        }
        city != null -> "${city.name} · 天气暂时还没取到，点这里刷新或换城市"
        else -> "设置城市，看看今天的天气和体感"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable { viewModel.navigate(AppScreen.Weather) }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (weather != null && weather.weatherCode in listOf(0, 1, 2)) Icons.Outlined.WbSunny else Icons.Outlined.Cloud,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AiSetupBanner(viewModel: MainViewModel, tested: Boolean) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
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
                    .height(166.dp)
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
                        InitialAvatar(suggestion.memberName, "#B45638", size = 20.dp)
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
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            suggestion.reason,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (suggestion.weather?.let { it.cityName != null } == true) {
                            Text(
                                listOfNotNull(
                                    suggestion.weather.cityName,
                                    suggestion.weather.label,
                                    "点卡片看搭配详情"
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                    Icon(Icons.Outlined.Checkroom, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = 8.dp, top = 2.dp))
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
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
private fun InsightPreviewCard(insight: Insight, onClick: () -> Unit) {
    SoftCard(modifier = Modifier.width(264.dp), onClick = onClick) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f)) {
                    Icon(
                        Icons.Outlined.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(7.dp).size(18.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    when (insight.rule) {
                        "STRUCTURE" -> "结构观察"
                        "IDLE_30" -> "闲置提醒"
                        "OLD_UPDATE" -> "更新参考"
                        "SEASON_GAP" -> "当季缺口"
                        else -> "衣橱观察"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(insight.title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                insight.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Text("点开看依据和衣物 →", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun OverviewModule(
    state: MainUiState,
    scopeMemberId: String?,
    scopeLabel: String,
    onOpen: (AppScreen.Wardrobe) -> Unit
) {
    val overview = state.overview
    SoftCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(16.dp)) {
            if (overview.totalItems == 0) {
                Text("还没有衣物数据", style = MaterialTheme.typography.titleMedium)
                Text(
                    "先放一件衣服进来，这里会开始显示数量、品类分布和没穿提醒。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DashboardMetric(
                        value = "${overview.totalItems}",
                        label = "件衣物",
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onOpen(AppScreen.Wardrobe(title = "${scopeLabel}的衣物", memberId = scopeMemberId))
                            }
                    )
                    DashboardMetric(
                        value = "${overview.idleCount}",
                        label = "30 天未穿",
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onOpen(AppScreen.Wardrobe(title = "$scopeLabel · 30 天没穿", memberId = scopeMemberId, notWornForDays = 30))
                            }
                    )
                    DashboardMetric(
                        value = "${overview.memberCount}",
                        label = "位成员",
                        modifier = Modifier.weight(1f)
                    )
                }
                val counts = overview.categoryCounts.filterValues { it > 0 }.entries.sortedByDescending { it.value }
                if (counts.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    val max = counts.maxOf { it.value }.coerceAtLeast(1)
                    counts.forEach { (code, count) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onOpen(
                                        AppScreen.Wardrobe(
                                            title = "$scopeLabel · ${Categories.label(code)}",
                                            memberId = scopeMemberId,
                                            category = code
                                        )
                                    )
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(Categories.label(code), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Text("$count 件", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(3.dp))
                            LinearProgressIndicator(
                                progress = { count.toFloat() / max },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardMetric(value: String, label: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RecentItemCard(item: ItemEntity, photo: String?, memberName: String, onClick: () -> Unit) {
    SoftCard(modifier = Modifier.width(126.dp), onClick = onClick) {
        Column {
            PhotoImage(photo, Modifier.fillMaxWidth().height(114.dp), corner = 22.dp)
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(memberName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
