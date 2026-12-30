package com.familywardrobe.app.ui.members

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.data.local.MemberFactEntity
import com.familywardrobe.app.data.repo.toDraft
import com.familywardrobe.app.domain.model.FactCategory
import com.familywardrobe.app.domain.model.MemberDraft
import com.familywardrobe.app.domain.model.WarmthPreference
import com.familywardrobe.app.domain.model.parseMemberPreferences
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.domain.model.parseStringMap
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.InitialAvatar
import com.familywardrobe.app.ui.components.ScreenTopBar
import com.familywardrobe.app.ui.components.SectionHeader
import com.familywardrobe.app.ui.components.SoftCard
import com.familywardrobe.app.ui.navigation.AppScreen
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun MemberFormScreen(state: MainUiState, viewModel: MainViewModel, screen: AppScreen.MemberForm) {
    val existing = screen.memberId?.let { id -> state.allMembers.firstOrNull { it.id == id } }
    if (screen.memberId != null && existing == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("编辑成员", onBack = viewModel::back)
            Text("没有找到这位成员", modifier = Modifier.padding(24.dp))
        }
        return
    }
    val initial = existing?.toDraft() ?: MemberDraft()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (existing == null) "添加成员" else "编辑成员", onBack = viewModel::back)
        MemberForm(
            initial = initial,
            submitLabel = if (existing == null) "保存成员" else "保存修改",
            modifier = Modifier.fillMaxWidth().weight(1f),
            busy = busy,
            serverError = error,
            onCancel = viewModel::back,
            onSubmit = { draft ->
                if (!busy) {
                    busy = true
                    error = null
                    scope.launch {
                        val result = if (existing == null) viewModel.createMember(draft) else viewModel.updateMember(draft)
                        result.onSuccess { viewModel.back() }
                            .onFailure { error = it.message ?: "保存失败" }
                        busy = false
                    }
                }
            }
        )
    }
}

@Composable
fun MemberListScreen(state: MainUiState, viewModel: MainViewModel) {
    val active = state.allMembers.filter { it.archivedAt == null }
    val archived = state.allMembers.filter { it.archivedAt != null }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("家庭成员", onBack = viewModel::back) {
            IconButton(onClick = { viewModel.navigate(AppScreen.MemberForm()) }) {
                Icon(Icons.Outlined.Add, contentDescription = "添加成员")
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.allMembers.isEmpty()) {
                item {
                    SoftCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("还没有家庭成员", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "先添加一位，衣橱和今日推荐才有归属。",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { viewModel.navigate(AppScreen.MemberForm()) }) { Text("添加成员") }
                        }
                    }
                }
            }
            if (active.isNotEmpty()) {
                item { SectionHeader("当前成员", subtitle = "点开可以编辑资料、查看对话里记下的偏好") }
                items(active, key = { it.id }) { member ->
                    MemberRow(member) { viewModel.navigate(AppScreen.MemberDetail(member.id)) }
                }
            }
            if (archived.isNotEmpty()) {
                item { SectionHeader("已归档", subtitle = "恢复后会重新出现在成员切换和推荐里") }
                items(archived, key = { it.id }) { member ->
                    MemberRow(member, archived = true) { viewModel.navigate(AppScreen.MemberDetail(member.id)) }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun MemberRow(member: MemberEntity, archived: Boolean = false, onClick: () -> Unit) {
    SoftCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InitialAvatar(member.name, member.avatarColor, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(member.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    member.relation?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.width(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val detail = listOfNotNull(
                    member.heightCm?.let { "身高 $it cm" },
                    member.weightKg?.let { "体重 ${it.toDisplay()} kg" }
                ).joinToString(" · ")
                Text(
                    when {
                        archived -> "已归档"
                        detail.isNotBlank() -> detail
                        else -> "资料可随时补充"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Outlined.Person, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemberDetailScreen(state: MainUiState, viewModel: MainViewModel, memberId: String) {
    val member = state.allMembers.firstOrNull { it.id == memberId }
    if (member == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("成员详情", onBack = viewModel::back)
            Text("没有找到这位成员", modifier = Modifier.padding(24.dp))
        }
        return
    }
    val factsFlow = remember(member.id) { viewModel.facts(member.id) }
    val facts by factsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var editingFact by remember { mutableStateOf<MemberFactEntity?>(null) }
    var addingFact by remember { mutableStateOf(false) }
    var deletingFact by remember { mutableStateOf<MemberFactEntity?>(null) }
    var confirmArchive by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var memberItemCount by remember { mutableStateOf<Int?>(null) }
    var opError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(member.id) {
        memberItemCount = viewModel.countMemberItems(member.id)
    }
    val prefs = parseMemberPreferences(member.preferencesJson)
    val sizes = parseStringMap(member.sizesJson)
    val avoidances = parseStringList(member.avoidancesJson)

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("成员详情", onBack = viewModel::back) {
            IconButton(onClick = { viewModel.navigate(AppScreen.MemberForm(member.id)) }) {
                Icon(Icons.Outlined.Edit, contentDescription = "编辑成员")
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SoftCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InitialAvatar(member.name, member.avatarColor, size = 58.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(member.name, style = MaterialTheme.typography.headlineMedium)
                            Text(
                                listOfNotNull(
                                    member.relation,
                                    member.heightCm?.let { "$it cm" },
                                    member.weightKg?.let { "${it.toDisplay()} kg" }
                                ).joinToString(" · ").ifBlank { "资料还没补充" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (member.archivedAt != null) {
                        Spacer(Modifier.height(12.dp))
                        Text("已归档。恢复后会重新出现在成员切换和推荐里。", color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            scope.launch {
                                viewModel.restoreMember(member.id)
                                    .onFailure { opError = it.message ?: "恢复失败" }
                            }
                        }) { Text("恢复成员") }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (sizes.isNotEmpty()) {
                        InfoLine("尺码", sizes.entries.joinToString(" · ") { "${it.key} ${it.value}" })
                    }
                    if (prefs.warmthPreference != null) {
                        InfoLine("体感", WarmthPreference.label(prefs.warmthPreference))
                    }
                    if (prefs.favoriteColors.isNotEmpty()) InfoLine("喜欢的颜色", prefs.favoriteColors.joinToString("、"))
                    if (prefs.avoidedColors.isNotEmpty()) InfoLine("避雷的颜色", prefs.avoidedColors.joinToString("、"))
                    if (prefs.styles.isNotEmpty()) InfoLine("风格偏好", prefs.styles.joinToString("、"))
                    if (avoidances.isNotEmpty()) InfoLine("其他避雷", avoidances.joinToString("、"))
                    if (sizes.isEmpty() && prefs.warmthPreference == null && prefs.favoriteColors.isEmpty() &&
                        prefs.avoidedColors.isEmpty() && prefs.styles.isEmpty() && avoidances.isEmpty()
                    ) {
                        Text(
                            "身高、尺码、偏好都可以点右上角慢慢补。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            SectionHeader(
                title = "从对话和其他渠道记下的事实",
                subtitle = "只有明确陈述才会记在这里；可以编辑或删除",
                actionLabel = "添加一条",
                onAction = { addingFact = true }
            )
            Spacer(Modifier.height(6.dp))
            if (facts.isEmpty()) {
                SoftCard(Modifier.fillMaxWidth()) {
                    Text(
                        "还没有额外事实。可以在底部输入台说“女儿不喜欢高领”，或在看板里把一句话丢进来。",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                facts.forEach { fact ->
                    SoftCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${FactCategory.label(fact.category)} · ${fact.key}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(fact.value, style = MaterialTheme.typography.bodyLarge)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "${sourceLabel(fact.source)} · ${formatDate(fact.updatedAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { editingFact = fact }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "编辑事实")
                                }
                                IconButton(onClick = { deletingFact = fact }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "删除事实")
                                }
                            }
                        }
                    }
                }
            }
            if (!opError.isNullOrBlank()) {
                Text(opError!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp))
            }
            Spacer(Modifier.height(12.dp))
            if (member.archivedAt == null) {
                OutlinedButton(
                    onClick = { confirmArchive = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("归档这位成员") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("删除这位成员") }
            Spacer(Modifier.height(30.dp))
        }
    }

    if (addingFact) {
        FactDialog(
            title = "添加一条事实",
            initial = null,
            onDismiss = { addingFact = false },
            onSubmit = { category, key, value ->
                scope.launch {
                    viewModel.addFact(member.id, category, key, value)
                        .onSuccess { addingFact = false; opError = null }
                        .onFailure { opError = it.message ?: "保存失败" }
                }
            }
        )
    }
    editingFact?.let { fact ->
        FactDialog(
            title = "编辑事实",
            initial = fact,
            onDismiss = { editingFact = null },
            onSubmit = { category, key, value ->
                scope.launch {
                    viewModel.editFact(fact.id, category, key, value)
                        .onSuccess { editingFact = null; opError = null }
                        .onFailure { opError = it.message ?: "保存失败" }
                }
            }
        )
    }
    deletingFact?.let { fact ->
        AlertDialog(
            onDismissRequest = { deletingFact = null },
            title = { Text("删除这条事实？") },
            text = { Text("“${fact.key}：${fact.value}”会从${member.name}的档案里移除。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        viewModel.deleteFact(fact.id)
                            .onSuccess { deletingFact = null; opError = null }
                            .onFailure { opError = it.message ?: "删除失败" }
                    }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deletingFact = null }) { Text("取消") } }
        )
    }
    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text("归档${member.name}？") },
            text = { Text("归档后不再出现在成员切换和今日推荐里，衣物和历史记录仍会保留。之后可以在“家庭成员”的已归档里恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmArchive = false
                    scope.launch {
                        viewModel.archiveMember(member.id)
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
            title = { Text("删除${member.name}？") },
            text = {
                val warning = when (val count = memberItemCount) {
                    null -> "将永久删除成员「${member.name}」及其名下全部衣物，以及这些衣物的照片、相关搭配与穿着记录、成员档案事实和偏好设置；不会影响其他成员。此操作不可恢复。"
                    0 -> "将永久删除成员「${member.name}」及其成员档案事实和偏好设置；名下没有衣物，不会影响其他成员。此操作不可恢复。"
                    else -> "将永久删除成员「${member.name}」、其名下 $count 件衣物（含已归档/已出售），以及这些衣物的照片、相关搭配与穿着记录、成员档案事实和偏好设置；不会影响其他成员。此操作不可恢复。"
                }
                Text(warning)
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        viewModel.deleteMemberPermanently(member.id)
                            .onSuccess { viewModel.back() }
                            .onFailure { opError = it.message ?: "删除失败" }
                    }
                }) { Text("删除成员", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, modifier = Modifier.width(80.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FactDialog(
    title: String,
    initial: MemberFactEntity?,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String) -> Unit
) {
    var category by remember { mutableStateOf(initial?.category ?: FactCategory.PREFERENCE) }
    var key by remember { mutableStateOf(initial?.key ?: "") }
    var value by remember { mutableStateOf(initial?.value ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FactCategory.all.forEach { code ->
                        FilterChip(
                            selected = category == code,
                            onClick = { category = code },
                            label = { Text(FactCategory.label(code)) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("主题（例如：领型、上班着装）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("内容，例如：不喜欢高领") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                if (!error.isNullOrBlank()) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (value.trim().isEmpty()) {
                    error = "请填写内容"
                } else {
                    onSubmit(category, key.trim(), value.trim())
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private fun Double.toDisplay(): String = if (this % 1.0 == 0.0) toInt().toString() else String.format(Locale.CHINA, "%.1f", this)

private fun sourceLabel(source: String): String = when (source) {
    "DIALOG" -> "来自对话"
    "FORM" -> "手动填写"
    else -> source
}

private fun formatDate(millis: Long): String =
    DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
