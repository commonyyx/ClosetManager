package com.familywardrobe.app.ui.wardrobe

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.order.OrderNotes
import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.domain.outfit.currentSeason
import com.familywardrobe.app.domain.outfit.todayEpochDay
import com.familywardrobe.app.domain.wardrobe.isSeasonSuitable
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.EmptyHint
import com.familywardrobe.app.ui.components.PhotoImage
import com.familywardrobe.app.ui.components.ScreenTopBar
import com.familywardrobe.app.ui.components.SoftCard
import com.familywardrobe.app.ui.components.formatPriceYuan
import com.familywardrobe.app.ui.navigation.AppScreen
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WardrobeScreen(state: MainUiState, viewModel: MainViewModel, screen: AppScreen.Wardrobe) {
    val activeIds = state.activeMembers.map { it.id }.toSet()
    val aiFill by viewModel.aiFill.collectAsStateWithLifecycle()
    val memberNames = state.activeMembers.associate { it.id to it.name }
    var memberFilter by remember(screen) { mutableStateOf(screen.memberId) }
    val aiScopeIds = if (memberFilter == null) activeIds else setOf(memberFilter)
    val aiEligibleCount = remember(state.wardrobeItems, aiScopeIds) {
        state.wardrobeItems.count { it.memberId in aiScopeIds && OrderNotes.isAiEligible(it.notes) }
    }
    var categoryFilter by remember(screen) { mutableStateOf(screen.category) }
    var notWornOnly by remember(screen) { mutableStateOf(screen.notWornForDays != null) }
    var onlyIds by remember(screen) { mutableStateOf(screen.onlyItemIds?.toSet()) }
    var seasonOnly by remember(screen) { mutableStateOf(screen.season != null) }
    var query by remember(screen) { mutableStateOf("") }
    val seasonCode = remember { currentSeason(todayEpochDay()) }
    val now = System.currentTimeMillis()
    val items = state.wardrobeItems.asSequence()
        .filter { it.memberId in activeIds }
        .filter { memberFilter == null || it.memberId == memberFilter }
        .filter { categoryFilter == null || it.category == categoryFilter }
        .filter { onlyIds == null || it.id in onlyIds!! }
        .filter { item ->
            if (!notWornOnly) true else {
                val window = 30L * 24 * 60 * 60 * 1000
                val last = item.lastWornAt
                if (last != null) now - last >= window else now - item.createdAt >= window
            }
        }
        .filter { item -> !seasonOnly || isSeasonSuitable(item.seasonsJson, seasonCode) }
        .filter { item ->
            val q = query.trim().lowercase()
            q.isEmpty() || listOfNotNull(item.name, item.brand, item.location, item.notes).any { it.lowercase().contains(q) }
        }
        .sortedWith(
            if (notWornOnly) compareBy<ItemEntity> { it.lastWornAt ?: Long.MIN_VALUE }.thenBy { it.createdAt }
            else compareByDescending<ItemEntity> { it.createdAt }
        )
        .toList()

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(screen.title, onBack = viewModel::back) {
            IconButton(onClick = {
                viewModel.navigate(
                    AppScreen.ItemForm(
                        memberId = memberFilter ?: state.selectedId?.takeIf { it != ALL_MEMBERS_ID }
                    )
                )
            }) {
                Icon(Icons.Outlined.Add, contentDescription = "手动添加衣物")
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜名称、位置、品牌…（不使用 AI 也能找）") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = memberFilter == null,
                    onClick = { memberFilter = null },
                    label = { Text("全部成员") }
                )
                state.activeMembers.forEach { member ->
                    FilterChip(
                        selected = memberFilter == member.id,
                        onClick = { memberFilter = member.id },
                        label = { Text(member.name) }
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = categoryFilter == null,
                    onClick = { categoryFilter = null },
                    label = { Text("全部品类") }
                )
                Categories.all.forEach { code ->
                    FilterChip(
                        selected = categoryFilter == code,
                        onClick = { categoryFilter = code },
                        label = { Text(Categories.label(code)) }
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = notWornOnly,
                    onClick = { notWornOnly = !notWornOnly },
                    label = { Text("30 天没穿") }
                )
                FilterChip(
                    selected = seasonOnly,
                    onClick = { seasonOnly = !seasonOnly },
                    label = { Text("当季可穿 · ${Seasons.label(seasonCode)}") }
                )
                if (onlyIds != null) {
                    FilterChip(
                        selected = true,
                        onClick = { onlyIds = null },
                        label = { Text("只看洞察相关 · 点此清除") }
                    )
                }
            }
            Text(
                "共 ${items.size} 件" + (if (items.size == 200) "（已截断显示）" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 2.dp)
            )
            if (aiFill.running) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        aiFill.progress ?: "AI 补全中…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(top = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(onClick = viewModel::cancelAiFill) { Text("停止") }
                }
            } else if (aiEligibleCount > 0) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("有 $aiEligibleCount 件衣物的备注含商品链接", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "可一键让 AI 补全季节/厚薄/尺码等（约 $aiEligibleCount 次请求）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { viewModel.enrichAllItemsWithAi(memberFilter) }) { Text("一键 AI 补全") }
                }
            }
        }
        if (items.isEmpty()) {
            EmptyHint(
                icon = Icons.Outlined.Sell,
                title = if (state.wardrobeItems.isEmpty()) "衣橱还是空的" else "没有符合条件的衣物",
                message = if (state.wardrobeItems.isEmpty()) "把一张衣服照片或购物截图丢进输入台，或者点右上角手动录入第一件。" else "换个筛选条件，或者在底部输入台直接问“女儿有什么厚外套”。",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                actionLabel = if (state.wardrobeItems.isEmpty()) "手动添加" else null,
                onAction = if (state.wardrobeItems.isEmpty()) {
                    { viewModel.navigate(AppScreen.ItemForm(memberId = memberFilter)) }
                } else null
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items.take(200), key = { it.id }) { item ->
                    ItemGridCard(
                        item = item,
                        photo = state.photosByItem[item.id],
                        memberName = memberNames[item.memberId] ?: "未知成员",
                        aiEligible = OrderNotes.isAiEligible(item.notes),
                        aiRunning = aiFill.running && aiFill.runningItemId == item.id,
                        aiEnabled = !aiFill.running,
                        onAiClick = { viewModel.enrichItemWithAi(item.id) },
                        onClick = { viewModel.navigate(AppScreen.ItemDetail(item.id)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ItemGridCard(
    item: ItemEntity,
    photo: String?,
    memberName: String,
    aiEligible: Boolean,
    aiRunning: Boolean,
    aiEnabled: Boolean,
    onAiClick: () -> Unit,
    onClick: () -> Unit
) {
    SoftCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column {
            Box {
                PhotoImage(
                    path = photo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                    corner = 22.dp
                )
                if (aiEligible || aiRunning) {
                    Surface(
                        onClick = onAiClick,
                        enabled = aiEnabled && !aiRunning,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (aiRunning) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (aiRunning) "补全中…" else "AI 补全",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "$memberName · ${Categories.label(item.category)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                item.location?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        "放在 $it",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.status != ItemStatus.IN_USE) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        ItemStatus.label(item.status),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                if (OrderNotes.isOffShelf(item.notes)) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "商品已下架",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun ItemDetailScreen(state: MainUiState, viewModel: MainViewModel, itemId: String) {
    val item = state.wardrobeItems.firstOrNull { it.id == itemId }
    if (item == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("衣物详情", onBack = viewModel::back)
            Text("没有找到这件衣物，可能已经归档。", modifier = Modifier.padding(24.dp))
        }
        return
    }
    val member = state.allMembers.firstOrNull { it.id == item.memberId }
    val offShelf = OrderNotes.isOffShelf(item.notes)
    val goodsStatus = OrderNotes.field(item.notes, OrderNotes.GOODS_STATUS_LABEL)
    val aiFill by viewModel.aiFill.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var confirmArchive by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var opError by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("衣物详情", onBack = viewModel::back) {
            IconButton(onClick = { viewModel.navigate(AppScreen.ItemForm(item.id, item.memberId)) }) {
                Icon(Icons.Outlined.Edit, contentDescription = "编辑衣物")
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            PhotoImage(
                path = state.photosByItem[item.id],
                modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f),
                corner = 26.dp
            )
            Spacer(Modifier.height(14.dp))
            Text(item.name, style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailTag(member?.name ?: "未知成员")
                DetailTag(Categories.label(item.category))
                DetailTag(ItemStatus.label(item.status))
                if (offShelf) DetailTag("商品已下架", error = true)
            }
            val coverLink = OrderNotes.extractLink(item.notes)
            if (state.photosByItem[item.id].isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                SoftCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("补封面图", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when {
                                coverLink == null -> "这件衣物还没有封面图，可以点右上角编辑，从相册选一张照片。"
                                offShelf -> "这件衣物还没有封面图。该商品已标记为「已下架」，商品页可能无法查看或取图；仍可打开商品页确认，或点右上角编辑从相册选一张照片。"
                                else -> "这件衣物还没有封面图。订单的商品页可能需要登录或验证，自动取图未能成功；可以在应用内打开商品页，登录/验证后选一张商品图设为封面。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (coverLink != null) {
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = { viewModel.navigate(AppScreen.ProductImage(item.id, coverLink)) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("打开商品页取图") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SoftCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    val colors = parseStringList(item.colorsJson)
                    val seasons = parseStringList(item.seasonsJson)
                    DetailRow("颜色", colors.joinToString("、").ifBlank { "未填写" })
                    DetailRow("季节", seasons.joinToString("、") { Seasons.label(it) }.ifBlank { "未填写" })
                    DetailRow("厚薄", item.warmth?.let { "$it / 5" } ?: "未填写")
                    DetailRow("正式度", item.formality?.let { "$it / 5" } ?: "未填写")
                    DetailRow("品牌", item.brand ?: "未填写")
                    DetailRow("尺码", item.size ?: "未填写")
                    DetailRow("价格", formatPriceYuan(item.priceFen) ?: "未填写")
                    DetailRow("购买日期", item.purchasedAt?.let { dateText(it) } ?: "未填写")
                    DetailRow("位置", item.location ?: "未填写")
                    if (!goodsStatus.isNullOrBlank()) {
                        DetailRow("商品状态", if (offShelf) "已下架（商品页显示失效或下架）" else goodsStatus)
                    }
                    item.notes?.takeIf { it.isNotBlank() }?.let { DetailRow("备注", it) }
                }
            }
            val aiEnriched = OrderNotes.isAiEnriched(item.notes)
            val aiEligible = OrderNotes.isAiEligible(item.notes)
            if (aiEligible) {
                Spacer(Modifier.height(10.dp))
                SoftCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("AI 补全", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "这件衣物的备注含商品链接。AI 可补全季节、厚薄、正式度、品牌、尺码、颜色等（约 1 次请求）；已有值不会被覆盖。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        if (aiFill.running && aiFill.runningItemId == item.id) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Spacer(Modifier.height(4.dp))
                            Text(
                                aiFill.progress ?: "AI 补全中…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Button(
                                onClick = { viewModel.enrichItemWithAi(item.id) },
                                enabled = !aiFill.running,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(if (aiFill.running) "其他衣物正在 AI 补全…" else "AI 补全信息") }
                        }
                    }
                }
            } else if (aiEnriched) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "本件已由 AI 补全过，可在上方字段中修改。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            SoftCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("穿着记录", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "已穿 ${item.wearCount} 次" + (item.lastWornAt?.let { " · 上次 ${dateText(it)}" } ?: " · 还没有穿过"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!opError.isNullOrBlank()) {
                Text(opError!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
            TextButton(
                onClick = {
                    scope.launch {
                        viewModel.setItemOffShelf(item.id, !offShelf)
                            .onSuccess {
                                viewModel.notify(if (offShelf) "已取消「已下架」标记" else "已标记为已下架")
                            }
                            .onFailure { opError = it.message ?: "操作失败" }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (offShelf) "取消「已下架」标记" else "标记商品为已下架") }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { confirmArchive = true },
                modifier = Modifier.fillMaxWidth()
            ) { Text("归档这件衣物") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("删除这件衣物") }
            Spacer(Modifier.height(30.dp))
        }
    }
    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text("归档“${item.name}”？") },
            text = { Text("归档后不会出现在看板、衣橱列表和推荐里，但穿着历史仍会保留。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmArchive = false
                    scope.launch {
                        viewModel.archiveItem(item.id)
                            .onSuccess { viewModel.back() }
                            .onFailure { opError = it.message ?: "归档失败" }
                    }
                }) { Text("归档") }
            },
            dismissButton = { TextButton(onClick = { confirmArchive = false }) { Text("取消") } }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这件衣物？") },
            text = {
                Text("将永久删除「${item.name.take(24)}」及其照片，并移除它与搭配、穿着记录的关联；不会影响其他衣物。此操作不可恢复。")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        viewModel.deleteItemPermanently(item.id)
                            .onSuccess { viewModel.back() }
                            .onFailure { opError = it.message ?: "删除失败" }
                    }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun DetailTag(text: String, error: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Text(text, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            label,
            modifier = Modifier.width(76.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

private fun dateText(millis: Long): String =
    DateTimeFormatter.ofPattern("yyyy-MM-dd").format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
