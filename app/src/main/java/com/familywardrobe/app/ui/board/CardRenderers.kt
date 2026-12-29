package com.familywardrobe.app.ui.board

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.domain.model.CardSpec
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.FactCategory
import com.familywardrobe.app.domain.model.FactReceiptCard
import com.familywardrobe.app.domain.model.Feedback
import com.familywardrobe.app.domain.model.InfoCard
import com.familywardrobe.app.domain.model.IngestReceiptCard
import com.familywardrobe.app.domain.model.InsightListCard
import com.familywardrobe.app.domain.model.ItemDraft
import com.familywardrobe.app.domain.model.ItemListCard
import com.familywardrobe.app.domain.model.OutfitCard
import com.familywardrobe.app.domain.model.OverviewCard
import com.familywardrobe.app.domain.model.ReviewCard
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.ToolStatus
import com.familywardrobe.app.ui.components.PhotoImage
import com.familywardrobe.app.ui.components.SoftCard
import com.familywardrobe.app.ui.components.splitTags
import com.familywardrobe.app.ui.navigation.AppScreen
import kotlinx.coroutines.launch

data class CardActions(
    val onUndo: (String) -> Unit = {},
    val onOpenItem: (String) -> Unit = {},
    val onOpenWardrobe: (AppScreen.Wardrobe) -> Unit = {},
    val onConfirmCapture: (String, ItemDraft) -> Unit = { _, _ -> },
    val onDiscardCapture: (String) -> Unit = {},
    val onAcceptOutfit: (String, List<String>) -> Unit = { _, _ -> },
    val onSwapOutfit: (String, List<String>) -> Unit = { _, _ -> },
    val onFeedbackOutfit: (String, List<String>, String) -> Unit = { _, _, _ -> }
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardView(
    card: CardSpec,
    invocationStatus: String?,
    actions: CardActions,
    members: List<MemberEntity>,
    pendingCaptureIds: Set<String>? = null,
    modifier: Modifier = Modifier
) {
    when (card) {
        is IngestReceiptCard -> ReceiptCard(card, invocationStatus, actions, modifier)
        is ReviewCard -> ReviewCardView(card, actions, members, pendingCaptureIds, modifier)
        is ItemListCard -> ItemListCardView(card, actions, modifier)
        is FactReceiptCard -> FactReceiptCardView(card, invocationStatus, actions, modifier)
        is OutfitCard -> OutfitCardView(card, actions, modifier)
        is OverviewCard -> OverviewCardView(card, actions, modifier)
        is InsightListCard -> InsightListCardView(card, actions, modifier)
        is InfoCard -> InfoCardView(card, modifier)
    }
}

@Composable
private fun ReceiptCard(
    card: IngestReceiptCard,
    invocationStatus: String?,
    actions: CardActions,
    modifier: Modifier
) {
    SoftCard(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (card.undoable) "已自动入库" else "衣物已入库",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (card.undoable && card.invocationId != null) {
                    val canUndo = invocationStatus == ToolStatus.OK
                    TextButton(
                        onClick = { actions.onUndo(card.invocationId) },
                        enabled = canUndo
                    ) {
                        Icon(Icons.Outlined.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (invocationStatus == ToolStatus.UNDONE) "已撤销" else "撤销")
                    }
                }
            }
            card.items.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { actions.onOpenItem(item.id) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PhotoImage(item.imagePath, Modifier.size(54.dp), corner = 12.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(item.memberName, Categories.label(item.category), item.location).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewCardView(
    card: ReviewCard,
    actions: CardActions,
    members: List<MemberEntity>,
    pendingCaptureIds: Set<String>?,
    modifier: Modifier
) {
    val alreadyHandled = pendingCaptureIds != null && card.captureId !in pendingCaptureIds
    var showEditor by remember(card.captureId) { mutableStateOf(false) }
    var showDiscardConfirm by remember(card.captureId) { mutableStateOf(false) }
    SoftCard(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (alreadyHandled) "这张图片已处理" else "想确认一下",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row {
                PhotoImage(card.imagePath, Modifier.size(108.dp), corner = 16.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        card.draft.name.ifBlank { "还没认出名字" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        listOfNotNull(
                            card.memberName ?: members.firstOrNull { it.id == card.draft.memberId }?.name,
                            card.draft.category?.let { Categories.label(it) },
                            card.draft.colors.take(3).joinToString("、").takeIf { it.isNotBlank() }
                        ).joinToString(" · ").ifBlank { "信息还不完整" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        card.question,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (alreadyHandled) {
                Text(
                    "可以在看板的待确认模块或衣橱里继续操作。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val ready = card.draft.name.isNotBlank() && card.draft.memberId != null
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { actions.onConfirmCapture(card.captureId, card.draft) },
                        enabled = ready,
                        modifier = Modifier.weight(1f)
                    ) { Text("确认入库") }
                    OutlinedButton(
                        onClick = { showEditor = true },
                        modifier = Modifier.weight(1f)
                    ) { Text("改一下") }
                    TextButton(onClick = { showDiscardConfirm = true }) { Text("丢弃") }
                }
                if (!ready) {
                    Text(
                        "还缺归属成员或名称，点“改一下”补上就能入库。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
    if (showEditor) {
        ReviewEditDialog(
            card = card,
            members = members,
            onDismiss = { showEditor = false },
            onConfirm = { draft ->
                showEditor = false
                actions.onConfirmCapture(card.captureId, draft)
            }
        )
    }
    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("丢弃这张待确认图片？") },
            text = { Text("不会入库，原图会留在本地。以后要添加可以重新发送。") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardConfirm = false
                    actions.onDiscardCapture(card.captureId)
                }) { Text("丢弃") }
            },
            dismissButton = { TextButton(onClick = { showDiscardConfirm = false }) { Text("取消") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewEditDialog(
    card: ReviewCard,
    members: List<MemberEntity>,
    onDismiss: () -> Unit,
    onConfirm: (ItemDraft) -> Unit
) {
    val initial = card.draft
    var name by remember { mutableStateOf(initial.name) }
    var memberId by remember { mutableStateOf(initial.memberId) }
    var category by remember { mutableStateOf(initial.category) }
    var colorsText by remember { mutableStateOf(initial.colors.joinToString("、")) }
    var seasons by remember { mutableStateOf(initial.seasons.toSet()) }
    var warmth by remember { mutableStateOf(initial.warmth) }
    var formality by remember { mutableStateOf(initial.formality) }
    var location by remember { mutableStateOf(initial.location.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("改一下再入库") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("名称 *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text("归属成员 *", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    members.forEach { member ->
                        FilterChip(
                            selected = memberId == member.id,
                            onClick = { memberId = member.id; error = null },
                            label = { Text(member.name) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("品类", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Categories.all.forEach { code ->
                        FilterChip(
                            selected = category == code,
                            onClick = { category = code },
                            label = { Text(Categories.label(code)) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = colorsText,
                    onValueChange = { colorsText = it },
                    label = { Text("颜色") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text("季节", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Seasons.all.forEach { season ->
                        FilterChip(
                            selected = season in seasons,
                            onClick = { seasons = if (season in seasons) seasons - season else seasons + season },
                            label = { Text(Seasons.label(season)) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("厚薄", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = warmth == null, onClick = { warmth = null }, label = { Text("未设") })
                    (1..5).forEach { v ->
                        FilterChip(selected = warmth == v, onClick = { warmth = v }, label = { Text("$v") })
                    }
                }
                Text("正式度", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = formality == null, onClick = { formality = null }, label = { Text("未设") })
                    (1..5).forEach { v ->
                        FilterChip(selected = formality == v, onClick = { formality = v }, label = { Text("$v") })
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("位置") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!error.isNullOrBlank()) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.trim().isEmpty()) {
                    error = "请填写衣物名称"
                } else if (memberId == null) {
                    error = "请选择归属成员"
                } else {
                    onConfirm(
                        initial.copy(
                            name = name.trim(),
                            memberId = memberId,
                            category = category,
                            colors = splitTags(colorsText),
                            seasons = seasons.toList(),
                            warmth = warmth,
                            formality = formality,
                            location = location.trim().takeIf { it.isNotEmpty() },
                            reviewQuestion = null
                        )
                    )
                }
            }) { Text("确认入库") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun ItemListCardView(card: ItemListCard, actions: CardActions, modifier: Modifier) {
    SoftCard(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(card.title, style = MaterialTheme.typography.titleLarge)
            if (card.summary.isNotBlank()) {
                Text(
                    card.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            if (card.items.isEmpty()) {
                Text("没有符合条件的衣物。可以换个问法，或者告诉我新的筛选条件。", style = MaterialTheme.typography.bodyMedium)
            } else {
                card.items.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { actions.onOpenItem(item.id) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PhotoImage(item.imagePath, Modifier.size(54.dp), corner = 12.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(item.memberName, Categories.label(item.category), item.location).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (index < card.items.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
                if (card.total > card.items.size) {
                    Text(
                        "共 ${card.total} 件，这里显示 ${card.items.size} 件。可以让我继续缩小范围或查看更多。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FactReceiptCardView(
    card: FactReceiptCard,
    invocationStatus: String?,
    actions: CardActions,
    modifier: Modifier
) {
    SoftCard(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text(
                    "已记到${card.memberName}的档案",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (card.undoable && card.invocationId != null) {
                    TextButton(
                        onClick = { actions.onUndo(card.invocationId) },
                        enabled = invocationStatus == ToolStatus.OK
                    ) { Text(if (invocationStatus == ToolStatus.UNDONE) "已撤销" else "撤销") }
                }
            }
            Text(
                "${FactCategory.label(card.category)} · ${card.key}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp)
            )
            Text(card.value, style = MaterialTheme.typography.bodyLarge)
            Text(
                "可以在“家庭成员 → ${card.memberName}”里修改或删除。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OutfitCardView(card: OutfitCard, actions: CardActions, modifier: Modifier) {
    var showFeedback by remember(card.memberId, card.items.map { it.itemId }) { mutableStateOf(false) }
    SoftCard(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("给${card.memberName}的今日搭配", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            }
            if (!card.weatherSummary.isNullOrBlank()) {
                Text(
                    card.weatherSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                card.items.forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { actions.onOpenItem(item.itemId) }
                    ) {
                        PhotoImage(
                            item.imagePath,
                            Modifier.fillMaxWidth().height(96.dp),
                            corner = 14.dp
                        )
                        Text(
                            item.name,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(card.reason, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val ids = card.items.map { it.itemId }
                Button(
                    onClick = { actions.onAcceptOutfit(card.memberId, ids) },
                    modifier = Modifier.weight(1f)
                ) { Text("就这套") }
                OutlinedButton(
                    onClick = { actions.onSwapOutfit(card.memberId, ids) },
                    modifier = Modifier.weight(1f)
                ) { Text("换一套") }
                TextButton(onClick = { showFeedback = true }) { Text("不合适") }
            }
        }
    }
    if (showFeedback) {
        FeedbackDialog(
            onDismiss = { showFeedback = false },
            onSelect = { feedback ->
                showFeedback = false
                actions.onFeedbackOutfit(card.memberId, card.items.map { it.itemId }, feedback)
            }
        )
    }
}

@Composable
fun FeedbackDialog(onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("哪里不合适？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("选一个最接近的原因，下次推荐会避开类似的组合。", style = MaterialTheme.typography.bodyMedium)
                listOf(
                    Feedback.TOO_HOT to "太热了",
                    Feedback.TOO_COLD to "太冷了",
                    Feedback.NOT_SUITABLE to "不太喜欢 / 不适合"
                ).forEach { (code, label) ->
                    OutlinedButton(
                        onClick = { onSelect(code) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(label) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("再想想") } }
    )
}

@Composable
private fun OverviewCardView(card: OverviewCard, actions: CardActions, modifier: Modifier) {
    SoftCard(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(card.heading, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill("衣物", "${card.totalItems}", Modifier.weight(1f))
                StatPill("成员", "${card.memberCount}", Modifier.weight(1f))
                StatPill("30天未穿", "${card.idleCount}", Modifier.weight(1f))
            }
            if (card.categoryCounts.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    card.categoryCounts.entries.sortedByDescending { it.value }.forEach { (code, count) ->
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text(
                                "${Categories.label(code)} $count",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { actions.onOpenWardrobe(AppScreen.Wardrobe(title = "全部衣物")) },
                    modifier = Modifier.weight(1f)
                ) { Text("看看全部衣物") }
                if (card.idleCount > 0) {
                    OutlinedButton(
                        onClick = { actions.onOpenWardrobe(AppScreen.Wardrobe(title = "30 天没穿", notWornForDays = 30)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("看看没穿的") }
                }
            }
        }
    }
}

@Composable
private fun InsightListCardView(card: InsightListCard, actions: CardActions, modifier: Modifier) {
    SoftCard(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text(card.heading, style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(6.dp))
            card.insights.forEach { insight ->
                Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    Text(insight.title, style = MaterialTheme.typography.titleMedium)
                    Text(insight.summary, style = MaterialTheme.typography.bodyMedium)
                    if (insight.detail.isNotBlank()) {
                        Text(
                            insight.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    if (insight.itemIds.isNotEmpty()) {
                        Text(
                            "查看相关衣物",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    actions.onOpenWardrobe(
                                        AppScreen.Wardrobe(
                                            title = "相关衣物",
                                            memberId = insight.memberId,
                                            onlyItemIds = insight.itemIds
                                        )
                                    )
                                }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun InfoCardView(card: InfoCard, modifier: Modifier) {
    val success = card.tone == "SUCCESS"
    val error = card.tone == "ERROR"
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = when {
            success -> MaterialTheme.colorScheme.secondaryContainer
            error -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        contentColor = when {
            success -> MaterialTheme.colorScheme.onSecondaryContainer
            error -> MaterialTheme.colorScheme.onErrorContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Icon(
                if (error) Icons.Outlined.Warning else Icons.Outlined.Info,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(card.title, style = MaterialTheme.typography.titleMedium)
                if (card.message.isNotBlank()) Text(card.message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}
