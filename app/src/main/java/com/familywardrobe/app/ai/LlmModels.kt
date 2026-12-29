package com.familywardrobe.app.ai

data class LlmImage(
    val mimeType: String,
    val base64: String
)

data class LlmToolCall(
    val id: String,
    val name: String,
    val arguments: String
)

data class LlmMessage(
    val role: String,
    val text: String? = null,
    val images: List<LlmImage> = emptyList(),
    val toolCalls: List<LlmToolCall> = emptyList(),
    val toolCallId: String? = null,
    val name: String? = null,
    /** Thinking-model output that OpenAI-compatible gateways (e.g. Hunyuan) require echoing
     *  back on the assistant tool-call message within the same turn. Never persisted or shown. */
    val reasoningContent: String? = null
)

data class LlmResponse(
    val text: String?,
    val toolCalls: List<LlmToolCall>,
    val reasoningContent: String? = null
)

class AiException(
    message: String,
    val code: String,
    val retryable: Boolean = false
) : Exception(message)

interface LlmClient {
    suspend fun complete(
        config: com.familywardrobe.app.domain.ai.AiProviderConfig,
        apiKey: String,
        messages: List<LlmMessage>,
        tools: List<com.familywardrobe.app.skills.ToolSpec>
    ): LlmResponse

    suspend fun testCapabilities(
        config: com.familywardrobe.app.domain.ai.AiProviderConfig,
        apiKey: String
    ): com.familywardrobe.app.domain.ai.AiCapabilityResult
}

fun providerConfigError(config: com.familywardrobe.app.domain.ai.AiProviderConfig): String? {
    if (config.baseUrl.isBlank()) return "请填写 Base URL"
    if (!config.baseUrl.trim().startsWith("https://")) return "只支持 HTTPS 的 API 地址"
    if (config.model.isBlank()) return "请填写模型名称"
    val url = config.baseUrl.trimEnd('/')
    if (url.endsWith("/chat/completions")) return "Base URL 填到 /v1 这一级即可，不要包含 /chat/completions"
    return null
}
