package com.familywardrobe.app.ui.orderimport

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.components.ScreenTopBar
import com.familywardrobe.app.ui.components.SoftCard
import com.familywardrobe.app.ui.components.formatPriceYuan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OrderImportScreen(state: MainUiState, viewModel: MainViewModel) {
    val orderState by viewModel.orderImport.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("无法读取文件")
                        val name = queryFileName(context, uri) ?: "订单文件"
                        name to bytes
                    }
                }
                result.onSuccess { (name, bytes) -> viewModel.loadOrderCsv(name, bytes) }
                    .onFailure { viewModel.setOrderImportError(it.message ?: "读取文件失败") }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("订单导入", onBack = viewModel::back)
        if (orderState.rows.isEmpty()) {
            EmptyOrderImportContent(
                state = orderState,
                onPick = {
                    picker.launch(
                        arrayOf(
                            "text/csv",
                            "text/comma-separated-values",
                            "application/csv",
                            "application/vnd.ms-excel",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "text/plain",
                            "*/*"
                        )
                    )
                }
            )
        } else {
            OrderImportPreview(
                state = state,
                orderState = orderState,
                viewModel = viewModel
            )
        }
    }
}

@Composable
private fun EmptyOrderImportContent(state: OrderImportState, onPick: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        SoftCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Text("从历史订单批量添加衣物", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "选择电商买家订单导出的 CSV 或 XLSX 文件。App 只在本机解析文件、不上传原始文件；只读取商品名称、价格、数量、下单日期、商品主图/商品链接、店铺、规格、订单编号等用于衣橱记录的列，收件人、电话、地址等列会被忽略且不会发送给 AI。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "支持 CSV（UTF-8 含 BOM / GBK·GB18030）与 Excel .xlsx。淘宝/天猫订单导出常见的「订单号、订单提交时间、订单状态、店铺名称、商品名称、商品链接、型号款式、商品数量、商品金额、实付金额」会自动识别；也兼容京东、拼多多及本地导出工具（如 BuyerOrdersExport）的常见列。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "默认先按表格字段保存（不调用 AI），并根据标题粗略猜测品类、从规格中提取尺码。配置 AI 后可在预览页开启「AI 补全」：把该商品的标题、规格、链接与主图发送给你在 App 内配置的模型，自动找主图并补全品类/颜色/季节/厚薄/正式度/品牌/尺码/材质；淘宝/天猫等需登录的商品页无法免登录取图。订单里常混有零食、数码等非衣物，默认只勾选「疑似衣物且未关闭」的行，其余需手动勾选。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        if (state.fileName != null) {
            Text("文件：${state.fileName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
        }
        Button(
            onClick = onPick,
            enabled = !state.parsing,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(if (state.parsing) "正在解析…" else "选择订单文件（CSV / XLSX）")
        }
        if (state.parsing) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (!state.parseError.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(state.parseError, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "提示：本地浏览器订单导出脚本/扩展属于第三方工具，请只使用你信任的版本并在本机完成导出；不要向任何工具提供账号密码。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun OrderImportPreview(state: MainUiState, orderState: OrderImportState, viewModel: MainViewModel) {
    val activeMembers = state.activeMembers
    var onlyLikely by remember { mutableStateOf(false) }
    val visibleRows = if (onlyLikely) {
        orderState.rows.filter { it.row.categoryGuess != null || it.alreadyImported }
    } else {
        orderState.rows
    }
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        SoftCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(orderState.fileName ?: "订单 CSV", style = MaterialTheme.typography.titleMedium)
                Text(
                    "唯一商品 ${orderState.rows.size} 条（疑似衣物 ${orderState.likelyWardrobeCount} 条，疑似非衣物 ${orderState.nonClothingCount} 条，交易关闭 ${orderState.closedOrderCount} 条）；文件内重复 ${orderState.duplicateRows} 条已忽略；已在衣橱 ${orderState.alreadyImportedCount} 条（其中已 AI 补全 ${orderState.enrichedRowCount} 条）；格式 ${orderState.encoding ?: "?"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (orderState.mappedColumns.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "识别列：" + orderState.mappedColumns.entries.joinToString("、") { "${columnLabel(it.key)}←${it.value}" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (orderState.warnings.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "提示：" + orderState.warnings.joinToString("；"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                if (!orderState.message.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        orderState.message.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("AI 补全", style = MaterialTheme.typography.labelLarge)
                Text(
                    if (orderState.aiAvailable) {
                        "对勾选的衣物逐件调用 AI（每件约 1 次）：从已有图/公开商品链接找主图，补全品类、颜色、季节、厚薄、正式度、品牌、尺码、材质；已有值不会被覆盖。"
                    } else {
                        "配置 AI 并完成能力检查后可用：自动找主图并补全季节、厚薄、尺码、品牌等。当前仅按表格字段保存。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = orderState.enrichWithAi && orderState.aiAvailable,
                onCheckedChange = { viewModel.setOrderImportAi(it) },
                enabled = orderState.aiAvailable && !orderState.busy
            )
        }
        if (orderState.aiAvailable && orderState.pendingEnrichCount > 0) {
            TextButton(
                onClick = { viewModel.enrichAlreadyImportedOrders() },
                enabled = !orderState.busy
            ) { Text("AI 补全已导入的 ${orderState.pendingEnrichCount} 件") }
        }
        Spacer(Modifier.height(4.dp))
        Text("归属成员（整批导入）", style = MaterialTheme.typography.labelLarge)
        if (activeMembers.isEmpty()) {
            Text("还没有家庭成员，请先在“家庭成员”中添加。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activeMembers.forEach { member ->
                    FilterChip(
                        selected = orderState.memberId == member.id,
                        onClick = { viewModel.selectOrderImportMember(member.id) },
                        label = { Text(member.name) },
                        enabled = !orderState.busy
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "待导入 ${orderState.selectedCount} / ${orderState.selectableCount}",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = { viewModel.selectAllOrderImportRows(true) },
                enabled = !orderState.busy && orderState.selectableCount > 0
            ) { Text("选疑似衣物") }
            TextButton(
                onClick = { viewModel.selectAllOrderImportRows(false) },
                enabled = !orderState.busy && orderState.selectableCount > 0
            ) { Text("全不选") }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = onlyLikely,
                onClick = { onlyLikely = !onlyLikely },
                label = { Text(if (onlyLikely) "只看疑似衣物（${visibleRows.size}/${orderState.rows.size}）" else "只看疑似衣物（${orderState.likelyWardrobeCount}/${orderState.rows.size}）") },
                enabled = !orderState.busy
            )
            if (orderState.done) {
                Text("已导入 ${orderState.importedCount} 件", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        Text(
            "默认已勾选疑似衣物且未关闭的新订单；零食/数码等行默认不勾选，如被误判可逐行手动勾选。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        LazyColumn(Modifier.weight(1f)) {
            items(visibleRows, key = { it.key }) { row ->
                OrderImportRowCard(
                    row = row,
                    enabled = !orderState.busy,
                    onToggle = { viewModel.toggleOrderImportRow(row.key) }
                )
            }
        }
        if (orderState.importing || orderState.enriching) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    orderState.progress.orEmpty().ifBlank { "处理中…" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (orderState.enriching) {
                    TextButton(
                        onClick = viewModel::cancelOrderImportEnrichment,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("停止 AI") }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.resetOrderImport() },
                enabled = !orderState.busy,
                modifier = Modifier.weight(1f)
            ) { Text("重新选择") }
            Button(
                onClick = { viewModel.importSelectedOrders() },
                enabled = !orderState.busy && orderState.selectedCount > 0 &&
                    orderState.memberId != null && activeMembers.any { it.id == orderState.memberId },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    when {
                        orderState.enriching -> "AI 补全中…"
                        orderState.importing -> "导入中…"
                        else -> "导入所选 ${orderState.selectedCount} 件"
                    }
                )
            }
        }
    }
}

@Composable
private fun OrderImportRowCard(row: OrderImportRowUi, enabled: Boolean, onToggle: () -> Unit) {
    val canToggle = enabled && !row.alreadyImported
    SoftCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        onClick = { if (canToggle) onToggle() }
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Checkbox(
                checked = row.selected && !row.alreadyImported,
                onCheckedChange = { if (canToggle) onToggle() },
                enabled = canToggle
            )
            Column(Modifier.weight(1f)) {
                Text(
                    row.row.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    formatPriceYuan(row.row.unitPriceFen)?.let { add(it) }
                    row.row.purchasedAt?.let { add(formatOrderDate(it)) }
                    row.row.shop?.takeIf { it.isNotBlank() }?.let { add(it) }
                    row.row.spec?.takeIf { it.isNotBlank() }?.let { add(it.take(18)) }
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val tags = buildList {
                    row.row.categoryGuess?.let { add("猜测品类：${Categories.label(it)}") } ?: add("疑似非衣物")
                    row.row.sizeGuess?.let { add("尺码 $it") }
                    if (row.row.orderClosed) add("交易关闭")
                    if (row.row.imageUrl.isNullOrBlank()) add("无主图链接") else add("含主图链接")
                    if (row.row.quantity > 1) add("数量×${row.row.quantity}")
                    when {
                        row.enriched -> add("AI 已补全")
                        row.alreadyImported && !row.enrichable -> add("成员已归档 · 未补全")
                        row.alreadyImported -> add("可 AI 补全 · 已导入过")
                    }
                }.joinToString(" · ")
                Text(
                    tags,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        row.enriched -> MaterialTheme.colorScheme.primary
                        row.alreadyImported -> MaterialTheme.colorScheme.tertiary
                        row.row.categoryGuess == null || row.row.orderClosed -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

private fun queryFileName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()

private fun formatOrderDate(epochMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(epochMillis))

private fun columnLabel(key: String): String = when (key) {
    "title" -> "商品名称"
    "price" -> "价格"
    "quantity" -> "数量"
    "date" -> "下单时间"
    "imageUrl" -> "主图链接"
    "productUrl" -> "商品链接"
    "orderId" -> "订单号"
    "subOrderId" -> "子订单"
    "shop" -> "店铺"
    "spec" -> "规格"
    "status" -> "订单状态"
    "platform" -> "平台"
    else -> key
}
