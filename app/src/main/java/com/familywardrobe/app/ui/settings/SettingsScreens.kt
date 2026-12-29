package com.familywardrobe.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.familywardrobe.app.domain.weather.BuiltInCities
import com.familywardrobe.app.domain.weather.weatherLabel
import com.familywardrobe.app.ui.MainUiState
import com.familywardrobe.app.ui.MainViewModel
import com.familywardrobe.app.ui.ai.AiSettingsContent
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
fun SettingsScreen(state: MainUiState, viewModel: MainViewModel) {
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("设置", onBack = viewModel::back)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SettingsRow("家庭成员", "添加、编辑、身高尺码偏好、已归档", onClick = { viewModel.navigate(AppScreen.MemberList) })
            SettingsRow(
                "AI 输入设置",
                if (state.aiCapability?.ok == true) "已通过视觉与工具能力检查" else "配置支持看图+工具调用的模型",
                onClick = { viewModel.navigate(AppScreen.AiSettings) }
            )
            SettingsRow(
                "天气与城市",
                state.prefs.weatherCity?.name?.let { "当前：$it" } ?: "设置城市后显示天气与预报",
                onClick = { viewModel.navigate(AppScreen.Weather) }
            )
            SettingsRow(
                "订单导入（CSV）",
                "从电商历史订单导出文件批量添加衣物（本机解析）",
                onClick = { viewModel.navigate(AppScreen.OrderImport) }
            )
            SettingsRow(
                "手动录入一件衣服",
                "没有 AI 或识别失败时的备用入口",
                onClick = { viewModel.navigate(AppScreen.ItemForm()) }
            )
            SettingsRow(
                "全部衣物",
                "搜索、筛选、手动编辑",
                onClick = { viewModel.navigate(AppScreen.Wardrobe(title = "全部衣物")) }
            )
            Spacer(Modifier.height(18.dp))
            SectionHeader("能力管理", subtitle = "关掉后，它对应的 AI 工具和看板模块一起隐藏；核心数据仍保留。")
            Spacer(Modifier.height(6.dp))
            viewModel.skillPackages().forEach { skill ->
                val enabled = skill.manifest.id !in state.prefs.disabledSkillIds
                SoftCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(skill.manifest.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                skill.manifest.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "可以这样说：" + skill.manifest.examples.take(3).joinToString(" / "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { checked ->
                                scope.launch { viewModel.setSkillDisabled(skill.manifest.id, !checked) }
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = {
                viewModel.clearDismissedInsights()
            }) {
                Text("把暂不提醒的衣橱洞察恢复显示")
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "关于数据：衣物、对话、成员资料都保存在本机 Room 数据库。配置 AI 后，相关照片与文字会直接发送给你选择的模型服务；API Key 用 Android Keystore 加密保存，不写入日志。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun SettingsRow(title: String, subtitle: String, onClick: () -> Unit) {
    SoftCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = onClick) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
fun AiSettingsScreen(state: MainUiState, viewModel: MainViewModel) {
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("AI 输入设置", onBack = viewModel::back)
        AiSettingsContent(
            state = state,
            viewModel = viewModel,
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeatherScreen(state: MainUiState, viewModel: MainViewModel) {
    val selectedCity = state.prefs.weatherCity
    val weather = state.weather
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("天气与城市", onBack = viewModel::back)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SoftCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    if (weather == null) {
                        Text(
                            when {
                                selectedCity == null -> "先选一个城市，看板和穿搭推荐会用当地天气做参考。"
                                else -> "还没有取到 ${selectedCity.name} 的天气。请检查网络后刷新；没有天气时，穿搭仍会按季节推荐。"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(weather.city.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(4.dp))
                        Text("${weather.currentTempC.toInt()}℃", style = MaterialTheme.typography.displayLarge)
                        Text(
                            "${weatherLabel(weather.weatherCode)} · 体感 ${weather.feelsLikeC.toInt()}℃",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "更新于 ${formatTime(weather.fetchedAt)} · Open-Meteo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (weather.daily.isNotEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            weather.daily.forEach { day ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(day.date.substringAfter("-", day.date), modifier = Modifier.weight(1f))
                                    Text(
                                        weatherLabel(day.weatherCode),
                                        modifier = Modifier.weight(1f),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text("${day.minC.toInt()}° / ${day.maxC.toInt()}°", modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { viewModel.refreshWeather(showSuccess = true) },
                        enabled = selectedCity != null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("刷新天气") }
                }
            }
            Spacer(Modifier.height(16.dp))
            SectionHeader("选择城市", subtitle = "手动选择，不申请定位权限；选完会自动获取天气")
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BuiltInCities.forEach { city ->
                    FilterChip(
                        selected = selectedCity?.id == city.id,
                        onClick = { viewModel.setCity(city) },
                        label = { Text(city.name) }
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun formatTime(millis: Long): String =
    DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
