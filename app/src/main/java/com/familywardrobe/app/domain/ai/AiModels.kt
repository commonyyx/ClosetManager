package com.familywardrobe.app.domain.ai

import kotlinx.serialization.Serializable

@Serializable
data class AiProviderConfig(
    val providerId: String = "qwen",
    val baseUrl: String = "https://dashscope.aliyuncs.com/compatible-mode/v1",
    val model: String = "qwen-vl-max-latest"
)

data class AiProviderPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val hint: String
)

val AiProviderPresets: List<AiProviderPreset> = listOf(
    AiProviderPreset(
        id = "qwen",
        label = "阿里云百炼 · 通义千问 VL",
        baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        defaultModel = "qwen-vl-max-latest",
        hint = "需要选择同时支持图像输入和工具调用的 VL 模型"
    ),
    AiProviderPreset(
        id = "zhipu",
        label = "智谱开放平台 · GLM 视觉模型",
        baseUrl = "https://open.bigmodel.cn/api/paas/v4",
        defaultModel = "glm-4v-plus",
        hint = "模型需支持视觉与函数调用，具体名称以控制台为准"
    ),
    AiProviderPreset(
        id = "openai",
        label = "OpenAI 兼容服务",
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        hint = "需自行确认账号可访问且模型支持视觉与工具调用"
    ),
    AiProviderPreset(
        id = "custom",
        label = "自定义 OpenAI 兼容接口",
        baseUrl = "",
        defaultModel = "",
        hint = "只填写 HTTPS 的 /v1 根地址，不要包含 /chat/completions"
    )
)

fun presetFor(id: String): AiProviderPreset =
    AiProviderPresets.firstOrNull { it.id == id } ?: AiProviderPresets.last()

@Serializable
data class AiCapabilityResult(
    val ok: Boolean,
    val vision: Boolean,
    val tools: Boolean,
    val message: String,
    val testedAt: Long
)
