package com.familywardrobe.app.ui.members

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.familywardrobe.app.domain.model.MemberDraft
import com.familywardrobe.app.domain.model.MemberPreferences
import com.familywardrobe.app.domain.model.WarmthPreference
import com.familywardrobe.app.ui.components.AvatarPalette
import com.familywardrobe.app.ui.components.parseHexColor
import com.familywardrobe.app.ui.components.splitTags

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemberForm(
    initial: MemberDraft,
    submitLabel: String,
    onSubmit: (MemberDraft) -> Unit,
    modifier: Modifier = Modifier,
    onCancel: (() -> Unit)? = null,
    busy: Boolean = false,
    serverError: String? = null
) {
    val key = initial.id ?: "new"
    var name by remember(key) { mutableStateOf(initial.name) }
    var relation by remember(key) { mutableStateOf(initial.relation.orEmpty()) }
    var avatarColor by remember(key) { mutableStateOf(initial.avatarColor) }
    var showMore by remember(key) { mutableStateOf(false) }
    var heightText by remember(key) { mutableStateOf(initial.heightCm?.toString().orEmpty()) }
    var weightText by remember(key) { mutableStateOf(initial.weightKg?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }.orEmpty()) }
    var topSize by remember(key) { mutableStateOf(initial.sizes["上衣"].orEmpty()) }
    var bottomSize by remember(key) { mutableStateOf(initial.sizes["裤装"].orEmpty()) }
    var shoeSize by remember(key) { mutableStateOf(initial.sizes["鞋子"].orEmpty()) }
    var favoriteColors by remember(key) { mutableStateOf(initial.preferences.favoriteColors.joinToString("、")) }
    var avoidedColors by remember(key) { mutableStateOf(initial.preferences.avoidedColors.joinToString("、")) }
    var styles by remember(key) { mutableStateOf(initial.preferences.styles.joinToString("、")) }
    var avoidances by remember(key) { mutableStateOf(initial.avoidances.joinToString("、")) }
    var warmthPreference by remember(key) { mutableStateOf(initial.preferences.warmthPreference) }
    var localError by remember(key) { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; localError = null },
            label = { Text("称呼 *") },
            placeholder = { Text("比如：妈妈、女儿、小宝") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Text("关系（可选）", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("妈妈", "爸爸", "孩子").forEach { quick ->
                FilterChip(
                    selected = relation == quick,
                    onClick = { relation = if (relation == quick) "" else quick },
                    label = { Text(quick) }
                )
            }
        }
        OutlinedTextField(
            value = relation,
            onValueChange = { relation = it },
            label = { Text("也可以自己写，例如：奶奶、外公") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(14.dp))
        Text("头像颜色", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AvatarPalette.forEach { hex ->
                val selected = hex == avatarColor
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(parseHexColor(hex))
                        .then(
                            if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            else Modifier
                        )
                        .clickable { avatarColor = hex }
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = { showMore = !showMore }) {
            Text(if (showMore) "收起选填资料" else "更多资料（身高、体重、尺码、偏好…，都是选填）")
        }
        if (showMore) {
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = heightText,
                    onValueChange = { heightText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("身高 cm") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = weightText,
                    onValueChange = { weightText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("体重 kg") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("尺码（选填）", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(topSize, { topSize = it }, label = { Text("上衣") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(bottomSize, { bottomSize = it }, label = { Text("裤装") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(shoeSize, { shoeSize = it }, label = { Text("鞋码") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = favoriteColors,
                onValueChange = { favoriteColors = it },
                label = { Text("喜欢的颜色（用逗号或顿号分隔）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = avoidedColors,
                onValueChange = { avoidedColors = it },
                label = { Text("避雷的颜色") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = styles,
                onValueChange = { styles = it },
                label = { Text("风格偏好，例如：宽松、简约") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = avoidances,
                onValueChange = { avoidances = it },
                label = { Text("其他避雷，例如：高领、羊毛、亮片") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Text("体感偏好", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = listOf(null) + WarmthPreference.all
                options.forEach { option ->
                    FilterChip(
                        selected = warmthPreference == option,
                        onClick = { warmthPreference = option },
                        label = {
                            Text(
                                when (option) {
                                    null -> "未设置"
                                    WarmthPreference.COLD_SENSITIVE -> "怕冷"
                                    WarmthPreference.HOT_SENSITIVE -> "怕热"
                                    else -> "适中"
                                }
                            )
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val error = localError ?: serverError
        if (!error.isNullOrBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = {
                val cleanName = name.trim()
                if (cleanName.isEmpty()) {
                    localError = "请先填写称呼"
                    return@Button
                }
                val height = heightText.takeIf { it.isNotBlank() }?.toIntOrNull()
                if (heightText.isNotBlank() && (height == null || height !in 40..250)) {
                    localError = "身高请填 40–250 之间的整数，或者留空"
                    return@Button
                }
                val weight = weightText.takeIf { it.isNotBlank() }?.toDoubleOrNull()
                if (weightText.isNotBlank() && (weight == null || weight !in 3.0..400.0)) {
                    localError = "体重请填合理数字（kg），或者留空"
                    return@Button
                }
                val sizes = buildMap {
                    topSize.trim().takeIf { it.isNotEmpty() }?.let { put("上衣", it) }
                    bottomSize.trim().takeIf { it.isNotEmpty() }?.let { put("裤装", it) }
                    shoeSize.trim().takeIf { it.isNotEmpty() }?.let { put("鞋子", it) }
                }
                localError = null
                onSubmit(
                    MemberDraft(
                        id = initial.id,
                        name = cleanName,
                        relation = relation.trim().takeIf { it.isNotEmpty() },
                        avatarColor = avatarColor,
                        heightCm = height,
                        weightKg = weight,
                        sizes = sizes,
                        preferences = MemberPreferences(
                            favoriteColors = splitTags(favoriteColors),
                            avoidedColors = splitTags(avoidedColors),
                            styles = splitTags(styles),
                            warmthPreference = warmthPreference
                        ),
                        avoidances = splitTags(avoidances)
                    )
                )
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "正在保存…" else submitLabel)
        }
        if (onCancel != null) {
            OutlinedButton(
                onClick = onCancel,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("取消") }
        }
        Spacer(Modifier.height(28.dp))
    }
}
