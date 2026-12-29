package com.familywardrobe.app.ai

import com.familywardrobe.app.domain.ai.AiCapabilityResult
import com.familywardrobe.app.domain.ai.AiProviderConfig
import com.familywardrobe.app.skills.ToolSpec
import com.familywardrobe.app.skills.jsonSchema
import com.familywardrobe.app.skills.stringProp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class OpenAiCompatibleClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()
) : LlmClient {
    override suspend fun complete(
        config: AiProviderConfig,
        apiKey: String,
        messages: List<LlmMessage>,
        tools: List<ToolSpec>
    ): LlmResponse = withContext(Dispatchers.IO) {
        providerConfigError(config)?.let { throw AiException(it, "INVALID_CONFIG") }
        if (apiKey.isBlank()) throw AiException("还没有配置 API Key", "NO_API_KEY")
        val body = buildJsonObject {
            put("model", config.model.trim())
            put("messages", buildJsonArray { messages.forEach { add(encodeMessage(it)) } })
            if (tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    tools.forEach { tool ->
                        add(buildJsonObject {
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", tool.parameters)
                            }
                        })
                    }
                })
                put("tool_choice", "auto")
            }
        }
        val url = config.baseUrl.trim().trimEnd('/') + "/chat/completions"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        http.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                // Some gateways echo the submitted credential in their error text; never surface it to the UI.
                val safeText = responseText.replace(apiKey.trim(), "***")
                throw mapHttpError(response.code, safeText)
            }
            parseCompletion(responseText)
        }
    }

    override suspend fun testCapabilities(config: AiProviderConfig, apiKey: String): AiCapabilityResult {
        val probeTool = ToolSpec(
            name = "report_color",
            description = "报告图片主色的工具，必须调用它来回答问题。",
            parameters = jsonSchema(
                properties = mapOf(
                    "color" to stringProp("图片主色", listOf("red", "green", "blue"))
                ),
                required = listOf("color")
            )
        )
        val messages = listOf(
            LlmMessage(
                role = "system",
                text = "你是一个视觉能力探针。必须根据图片真实内容调用 report_color 工具，只报告 red、green 或 blue 之一。"
            ),
            LlmMessage(
                role = "user",
                text = "请看这张图片的主色是什么，并调用 report_color 报告。",
                images = listOf(LlmImage("image/png", PROBE_PNG_BASE64))
            )
        )
        val response = complete(config, apiKey, messages, listOf(probeTool))
        val call = response.toolCalls.firstOrNull { it.name == "report_color" }
        val tools = call != null
        val color = call?.arguments?.let { raw ->
            runCatching {
                Json.parseToJsonElement(raw).jsonObject["color"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
        }
        val vision = color == "red"
        val now = System.currentTimeMillis()
        val message = when {
            tools && vision -> "连接成功：模型能够看图，也能正确调用工具。"
            tools && !vision -> "连接成功，也能调用工具，但图片颜色识别不正确；请确认模型支持图像输入。"
            !tools -> "连接成功，但模型没有调用工具；请换用支持函数/工具调用的模型。"
            else -> "模型能力未验证通过。"
        }
        return AiCapabilityResult(ok = tools && vision, vision = vision, tools = tools, message = message, testedAt = now)
    }

    private fun encodeMessage(message: LlmMessage): JsonObject = buildJsonObject {
        put("role", message.role)
        if (message.role == "assistant") {
            message.reasoningContent?.takeIf { it.isNotBlank() }?.let { put("reasoning_content", it) }
        }
        when {
            message.role == "tool" -> {
                put("tool_call_id", message.toolCallId ?: "")
                put("content", message.text ?: "")
            }
            message.toolCalls.isNotEmpty() -> {
                if (message.text.isNullOrBlank()) put("content", JsonNull) else put("content", message.text)
                put("tool_calls", buildJsonArray {
                    message.toolCalls.forEach { call ->
                        add(buildJsonObject {
                            put("id", call.id)
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", call.name)
                                put("arguments", call.arguments)
                            }
                        })
                    }
                })
            }
            message.images.isNotEmpty() -> {
                put("content", buildJsonArray {
                    message.text?.takeIf { it.isNotBlank() }?.let { text ->
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", text)
                        })
                    }
                    message.images.forEach { image ->
                        add(buildJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put("url", "data:${image.mimeType};base64,${image.base64}")
                            }
                        })
                    }
                })
            }
            else -> put("content", message.text ?: "")
        }
    }

    private fun parseCompletion(raw: String): LlmResponse {
        val root = runCatching { Json.parseToJsonElement(raw).jsonObject }
            .getOrElse { throw AiException("模型返回的内容不是合法 JSON，请检查接口是否兼容", "INVALID_RESPONSE") }
        val choices = root["choices"] as? JsonArray
        val choice = choices?.firstOrNull()?.let { runCatching { it.jsonObject }.getOrNull() }
            ?: throw AiException("模型没有返回 choices，请确认接口是 OpenAI Chat Completions 兼容格式", "INVALID_RESPONSE")
        val message = choice["message"]?.let { runCatching { it.jsonObject }.getOrNull() }
            ?: throw AiException("模型返回缺少 message", "INVALID_RESPONSE")
        val text = parseContent(message["content"])
        val reasoning = (message["reasoning_content"] as? JsonPrimitive)
            ?.contentOrNull?.takeIf { it.isNotBlank() }
        val calls = mutableListOf<LlmToolCall>()
        val rawCalls = message["tool_calls"] as? JsonArray
        rawCalls?.forEachIndexed { index, element ->
            val call = runCatching { element.jsonObject }.getOrNull() ?: return@forEachIndexed
            val function = call["function"]?.let { runCatching { it.jsonObject }.getOrNull() } ?: return@forEachIndexed
            val name = function["name"]?.jsonPrimitive?.contentOrNull ?: return@forEachIndexed
            val arguments = when (val args = function["arguments"]) {
                null -> "{}"
                is JsonPrimitive -> args.content
                else -> args.toString()
            }
            calls += LlmToolCall(
                id = call["id"]?.jsonPrimitive?.contentOrNull ?: "call_$index",
                name = name,
                arguments = arguments
            )
        }
        return LlmResponse(text = text, toolCalls = calls, reasoningContent = reasoning)
    }

    private fun parseContent(content: JsonElement?): String? {
        if (content == null || content is JsonNull) return null
        return when (content) {
            is JsonPrimitive -> content.contentOrNull?.takeIf { it.isNotBlank() }
            is JsonArray -> content.mapNotNull { part ->
                val obj = part as? JsonObject ?: return@mapNotNull null
                val type = obj["type"]?.jsonPrimitive?.contentOrNull
                if (type == "text" || type == "output_text") obj["text"]?.jsonPrimitive?.contentOrNull else null
            }.joinToString("").takeIf { it.isNotBlank() }
            else -> null
        }
    }

    private fun mapHttpError(status: Int, raw: String): AiException {
        val serverMessage = runCatching {
            val root = Json.parseToJsonElement(raw).jsonObject
            root["error"]?.let { error ->
                (error as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: (error as? JsonPrimitive)?.contentOrNull
            }
        }.getOrNull()?.take(300)
        val detail = serverMessage?.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: ""
        return when (status) {
            401, 403 -> AiException("API Key 无效，或没有访问该模型的权限$detail", "AUTH_ERROR")
            404 -> AiException("没有找到接口或模型，请检查 Base URL 与模型名称$detail", "MODEL_NOT_FOUND")
            429 -> AiException("请求太频繁或额度不足，请稍后再试$detail", "RATE_LIMITED", retryable = true)
            in 500..599 -> AiException("模型服务暂时不可用，请稍后重试$detail", "SERVICE_ERROR", retryable = true)
            400, 422 -> AiException("模型拒绝了请求，请检查模型是否支持图像和工具调用$detail", "BAD_REQUEST")
            else -> AiException("模型请求失败（HTTP $status）$detail", "HTTP_ERROR", retryable = status >= 500)
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        // 64x64 solid red PNG generated for the capability probe.
        const val PROBE_PNG_BASE64 =
            "iVBORw0KGgoAAAANSUhEUgAAAEAAAABACAIAAAAlC+aJAAAAUElEQVR42u3PQQkAAAgEsEvi2/55DGME38JgBZbpei0CAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICApcFsWchDxLO6CMAAAAASUVORK5CYII="
    }
}
