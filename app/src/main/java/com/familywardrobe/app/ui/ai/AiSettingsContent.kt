package com.familywardrobe.app.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.familywardrobe.app.ai.providerConfigError
import com.familywardrobe.app.domain.ai.AiCapabilityResult
import com.familywardrobe.app.domain.ai.AiProviderConfig
import com.familywardrobe.app.domain.ai.AiProviderPresets
import com.familywardrobe.app.domain.ai.presetFor
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSettingsContent(
    state: MainUiState,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
    onFinished: (() -> Unit)? = null,
    onSkip: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val initial = state.prefs.aiConfig
    var providerId by remember { mutableStateOf(initial.providerId) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var model by remember { mutableStateOf(initial.model) }
    var keyInput by remember { mutableStateOf("") }
    var hasStoredKey by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<AiCapabilityResult?>(state.aiCapability) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        hasStoredKey = viewModel.hasApiKey()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Text(
            "配置一个能看图、会调用工具的模型。配好后，照片、截图和一句话都可以从底部输入台丢进来。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        Text("供应商", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiProviderPresets.forEach { preset ->
                FilterChip(
                    selected = providerId == preset.id,
                    onClick = {
                        providerId = preset.id
                        if (preset.id != "custom") {
                            baseUrl = preset.baseUrl
                            model = preset.defaultModel
                        }
                        result = null
                        error = null
                    },
                    label = { Text(preset.label) }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            presetFor(providerId).hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it; result = null; error = null },
            label = { Text("Base URL（HTTPS，到 /v1 这一级）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = model,
            onValueChange = { model = it; result = null; error = null },
            label = { Text("模型名称") },
            supportingText = { Text("必须同时支持图像输入和工具调用（function calling）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = keyInput,
            onValueChange = { keyInput = it; result = null; error = null },
            label = { Text(if (hasStoredKey) "API Key（已保存，留空保持不变）" else "API Key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "API Key 只存在这台手机的 Android Keystore 加密保护里，不写日志、不上传到我们的服务器；图片和对话会直接发给你选择的模型服务。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        val shownResult = result
        if (shownResult != null) {
            AiResultBanner(shownResult)
            Spacer(Modifier.height(10.dp))
        }
        val shownError = error
        if (!shownError.isNullOrBlank()) {
            Text(shownError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = {
                if (busy) return@Button
                val config = AiProviderConfig(providerId = providerId, baseUrl = baseUrl.trim(), model = model.trim())
                providerConfigError(config)?.let {
                    error = it
                    return@Button
                }
                if (keyInput.isBlank() && !hasStoredKey) {
                    error = "请先填写 API Key"
                    return@Button
                }
                busy = true
                error = null
                scope.launch {
                    viewModel.saveAndTestAi(config, keyInput)
                        .onSuccess { capability ->
                            result = capability
                            keyInput = ""
                            hasStoredKey = viewModel.hasApiKey()
                            error = null
                        }
                        .onFailure { e ->
                            result = null
                            error = e.message ?: "测试失败，请检查网络和配置"
                            hasStoredKey = viewModel.hasApiKey()
                        }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "正在连接并检查视觉/工具能力…" else "保存并测试连接")
        }
        if (result != null && onFinished != null) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onFinished,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("完成，进入看板") }
        }
        if (onSkip != null) {
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                Text("先跳过，使用手动模式（稍后可在设置里配置）")
            }
        }
        if (hasStoredKey) {
            TextButton(
                onClick = {
                    scope.launch {
                        viewModel.clearApiKey()
                        keyInput = ""
                        result = null
                        hasStoredKey = viewModel.hasApiKey()
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("清除这台设备上的 API Key") }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AiResultBanner(result: AiCapabilityResult) {
    val ok = result.ok
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
        contentColor = if (ok) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.Warning, contentDescription = null)
            Spacer(Modifier.height(0.dp))
            Column(Modifier.padding(start = 10.dp)) {
                Text(if (ok) "能力检查通过" else "还需要检查", style = MaterialTheme.typography.titleMedium)
                Text(result.message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
