package com.familywardrobe.app.ui.wardrobe

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.familywardrobe.app.data.repo.ManualItemInput
import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.ItemStatus
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.PhotoImage
import com.familywardrobe.app.ui.components.ScreenTopBar
import com.familywardrobe.app.ui.components.splitTags
import com.familywardrobe.app.ui.navigation.AppScreen
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemFormScreen(state: MainUiState, viewModel: MainViewModel, screen: AppScreen.ItemForm) {
    val existing = screen.itemId?.let { id -> state.wardrobeItems.firstOrNull { it.id == id } }
    if (screen.itemId != null && existing == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("编辑衣物", onBack = viewModel::back)
            Text("没有找到这件衣物，可能已经归档。", modifier = Modifier.padding(24.dp))
        }
        return
    }
    val initialMember = existing?.memberId ?: screen.memberId
        ?: state.selectedId?.takeIf { it != ALL_MEMBERS_ID }
        ?: state.activeMembers.singleOrNull()?.id
    var memberId by remember(screen.itemId, initialMember) { mutableStateOf(initialMember) }
    var name by remember(screen.itemId) { mutableStateOf(existing?.name.orEmpty()) }
    var category by remember(screen.itemId) { mutableStateOf(existing?.category) }
    var colorsText by remember(screen.itemId) { mutableStateOf(existing?.let { parseStringList(it.colorsJson).joinToString("、") }.orEmpty()) }
    var seasons by remember(screen.itemId) { mutableStateOf(existing?.let { parseStringList(it.seasonsJson).toSet() } ?: emptySet()) }
    var warmth by remember(screen.itemId) { mutableStateOf(existing?.warmth) }
    var formality by remember(screen.itemId) { mutableStateOf(existing?.formality) }
    var status by remember(screen.itemId) { mutableStateOf(existing?.status ?: ItemStatus.IN_USE) }
    var brand by remember(screen.itemId) { mutableStateOf(existing?.brand.orEmpty()) }
    var size by remember(screen.itemId) { mutableStateOf(existing?.size.orEmpty()) }
    var priceText by remember(screen.itemId) {
        mutableStateOf(existing?.priceFen?.let { BigDecimal(it).divide(BigDecimal(100)).stripTrailingZeros().toPlainString() }.orEmpty())
    }
    var purchasedText by remember(screen.itemId) {
        mutableStateOf(existing?.purchasedAt?.let { dateText(it) }.orEmpty())
    }
    var location by remember(screen.itemId) { mutableStateOf(existing?.location.orEmpty()) }
    var notes by remember(screen.itemId) { mutableStateOf(existing?.notes.orEmpty()) }
    var selectedPhoto by remember(screen.itemId) { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) selectedPhoto = uri
    }
    val existingPhoto = existing?.let { state.photosByItem[it.id] }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (existing == null) "手动录入衣物" else "编辑衣物", onBack = viewModel::back)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Text(
                "这一步是备用入口，也可以用来补充或修正 AI 整理好的资料。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                contentAlignment = Alignment.Center
            ) {
                val uri = selectedPhoto
                if (uri != null) {
                    AsyncImage(
                        model = uri,
                        contentDescription = "新选择的衣物照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    PhotoImage(existingPhoto, Modifier.fillMaxSize())
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                OutlinedButton(onClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(if (selectedPhoto != null || existingPhoto != null) "更换照片" else "添加照片（可选）") }
            }
            if (selectedPhoto != null) {
                Text(
                    "保存时会压缩并只保存在本机；取消不会改动现有照片。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = null },
                label = { Text("名称 *") },
                placeholder = { Text("例如：米白色针织开衫") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Text("归属成员 *", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.activeMembers.forEach { member ->
                    FilterChip(
                        selected = memberId == member.id,
                        onClick = { memberId = member.id; error = null },
                        label = { Text(member.name) }
                    )
                }
            }
            if (state.activeMembers.isEmpty()) {
                Text("还没有有效成员，请先去“家庭成员”添加。", color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(10.dp))
            Text("品类", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = category == null, onClick = { category = null }, label = { Text("未分类") })
                Categories.all.forEach { code ->
                    FilterChip(selected = category == code, onClick = { category = code }, label = { Text(Categories.label(code)) })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = colorsText,
                onValueChange = { colorsText = it },
                label = { Text("颜色（用逗号或顿号分隔，例如：米白、浅灰）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Text("适合季节", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Seasons.all.forEach { season ->
                    FilterChip(
                        selected = season in seasons,
                        onClick = { seasons = if (season in seasons) seasons - season else seasons + season },
                        label = { Text(Seasons.label(season)) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("厚薄（1 薄 → 5 厚）", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = warmth == null, onClick = { warmth = null }, label = { Text("未设") })
                        (1..5).forEach { value ->
                            FilterChip(selected = warmth == value, onClick = { warmth = value }, label = { Text("$value") })
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Column {
                Text("正式度（1 休闲 → 5 正式）", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = formality == null, onClick = { formality = null }, label = { Text("未设") })
                    (1..5).forEach { value ->
                        FilterChip(selected = formality == value, onClick = { formality = value }, label = { Text("$value") })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ItemStatus.IN_USE, ItemStatus.STORAGE, ItemStatus.LAUNDRY, ItemStatus.SOLD).forEach { code ->
                    FilterChip(selected = status == code, onClick = { status = code }, label = { Text(ItemStatus.label(code)) })
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    label = { Text("品牌（可选）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = size,
                    onValueChange = { if (it.length <= 24) size = it },
                    label = { Text("尺码（可选）") },
                    placeholder = { Text("如 M、XL、42") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("价格（元）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = purchasedText,
                    onValueChange = { purchasedText = it },
                    label = { Text("购买日期") },
                    placeholder = { Text("yyyy-MM-dd") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = location,
                onValueChange = { location = it },
                label = { Text("放在哪里（可选）") },
                placeholder = { Text("例如：主卧衣柜第二层") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("备注（可选）") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (busy) return@Button
                    val cleanName = name.trim()
                    if (cleanName.isEmpty()) {
                        error = "请填写衣物名称"
                        return@Button
                    }
                    val member = memberId
                    if (member == null) {
                        error = "请选择归属成员"
                        return@Button
                    }
                    val price = priceText.trim().takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()
                    if (priceText.isNotBlank() && (price == null || price < BigDecimal.ZERO)) {
                        error = "价格请填写非负数字，或者留空"
                        return@Button
                    }
                    val priceFen = price?.multiply(BigDecimal(100))?.setScale(0, RoundingMode.HALF_UP)?.longValueExact()
                    val purchasedAt = purchasedText.trim().takeIf { it.isNotEmpty() }?.let { text ->
                        runCatching {
                            LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE)
                                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        }.getOrNull()
                    }
                    if (purchasedText.isNotBlank() && purchasedAt == null) {
                        error = "购买日期请用 yyyy-MM-dd 格式，或者留空"
                        return@Button
                    }
                    busy = true
                    error = null
                    val input = ManualItemInput(
                        memberId = member,
                        name = cleanName,
                        category = category,
                        colors = splitTags(colorsText),
                        seasons = seasons.toList(),
                        warmth = warmth,
                        formality = formality,
                        brand = brand.trim().takeIf { it.isNotEmpty() },
                        size = size.trim().takeIf { it.isNotEmpty() },
                        priceFen = priceFen,
                        purchasedAt = purchasedAt,
                        location = location.trim().takeIf { it.isNotEmpty() },
                        status = status,
                        notes = notes.trim().takeIf { it.isNotEmpty() }
                    )
                    scope.launch {
                        viewModel.saveItem(existing?.id, input, selectedPhoto)
                            .onSuccess { viewModel.back() }
                            .onFailure { error = it.message ?: "保存失败" }
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "正在保存…" else if (existing == null) "保存衣物" else "保存修改") }
            Spacer(Modifier.height(28.dp))
        }
    }
}

private fun dateText(millis: Long): String =
    DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate())
