package com.familywardrobe.app

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.TextView
import com.familywardrobe.app.ai.AiException
import com.familywardrobe.app.ai.LlmImage
import com.familywardrobe.app.ai.LlmMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.Base64

/**
 * Debug-only real-model evaluation harness for the checked-in sample manifest.
 *
 * It deliberately does NOT execute wardrobe_ingest or touch Room tables: it only records the
 * arguments the configured model produces for the same tool schema used by the real app.
 * Launch with:
 *   adb shell am start -n com.familywardrobe.app/.DebugEvalActivity --ei limit 2
 *   adb shell am start -n com.familywardrobe.app/.DebugEvalActivity --es mode screenshots
 * Results: files/eval-results-{links,screenshots}.json and files/eval-progress-{links,screenshots}.log
 * (pull with run-as).
 */
class DebugEvalActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prettyJson = Json { prettyPrint = true }
    private var mode = "links"
    private val progressFile: File get() = File(filesDir, "eval-progress-$mode.log")
    private val resultFile: File get() = File(filesDir, "eval-results-$mode.json")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(TextView(this).apply {
            text = "正在运行真实模型样本评测…\n请保持 USB 连接"
            textSize = 20f
            setPadding(48, 180, 48, 48)
        })
        mode = if (intent.getStringExtra("mode") == "screenshots") "screenshots" else "links"
        val limit = intent.getIntExtra("limit", 0)
        scope.launch {
            try {
                runEvaluation(limit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("FATAL ${e.message}")
            } finally {
                withContext(Dispatchers.Main) { finish() }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runEvaluation(limit: Int) = coroutineScope {
        val container = (application as WardrobeApp).container
        val apiKey = container.services.secrets.loadApiKey()
        if (apiKey == null) {
            log("STOP no API key configured")
            return@coroutineScope
        }
        val prefs = container.services.prefs.prefs.first()
        val config = prefs.aiConfig
        val ingestSpec = container.skillRegistry.activeToolSpecs(emptySet())
            .firstOrNull { it.name == "wardrobe_ingest" }
        if (ingestSpec == null) {
            log("STOP wardrobe_ingest tool missing")
            return@coroutineScope
        }
        val manifestName = if (mode == "screenshots") "screenshot-samples.json" else "links.json"
        val manifest = prettyJson.parseToJsonElement(
            assets.open(manifestName).bufferedReader().use { it.readText() }
        ).jsonObject
        val allItems = manifest["items"]!!.jsonArray.map { it.jsonObject }
        val items = if (limit > 0) allItems.take(limit) else allItems
        val results = mutableListOf<JsonObject>()
        val startedAt = System.currentTimeMillis()
        log("START model=${config.model} count=${items.size}")
        var okCount = 0
        for ((position, item) in items.withIndex()) {
            val index = item["index"]?.jsonPrimitive?.intOrNull ?: (position + 1)
            val url = item.stringOrEmpty("url")
            val expectedCategory = item.stringOrEmpty("category")
            val expectedTitle = item.stringOrEmpty("title")
            val itemStarted = System.currentTimeMillis()
            log("ITEM $index start ${item.stringOrEmpty("itemId")} $expectedCategory mode=$mode")
            var previewError: String? = null
            var preview: com.familywardrobe.app.data.link.LinkPreview? = null
            if (mode != "screenshots") {
                try {
                    preview = container.linkPreviewFetcher.fetch(url)
                } catch (e: Exception) {
                    previewError = e.message ?: e.javaClass.simpleName
                }
            }
            val imageUrl = if (mode == "screenshots") {
                item["image"]?.jsonPrimitive?.contentOrNull
            } else {
                preview?.imageUrl ?: item["imageUrl"]?.jsonPrimitive?.contentOrNull
            }
            var uploadRelative: String? = null
            var modelArgs: JsonObject? = null
            var rawText: String? = null
            var error: String? = previewError
            try {
                if (imageUrl.isNullOrBlank()) {
                    error = error ?: preview?.error ?: "no product image"
                } else {
                    val bytes = if (mode == "screenshots") {
                        runCatching { assets.open(imageUrl).use { it.readBytes() } }.getOrNull()
                    } else {
                        container.linkPreviewFetcher.downloadImage(imageUrl)
                    }
                    if (bytes == null || bytes.isEmpty()) {
                        error = "image download failed"
                    } else {
                        uploadRelative = container.photoStore.importBytesToUploads(bytes)
                        if (uploadRelative == null) {
                            error = "image decode failed"
                        } else {
                            val jpeg = container.photoStore.absolutePath(uploadRelative).readBytes()
                            val base64 = Base64.getEncoder().encodeToString(jpeg)
                            val messages = listOf(
                                LlmMessage(
                                    role = "system",
                                    text = "你是衣橱管家里的服饰识别器。请只根据图片里这件主要服饰填写 wardrobe_ingest 的参数，只调用一次 wardrobe_ingest，不要输出正文或提问。attachmentId 填 eval-$index，memberId 不填。品类、颜色、季节使用工具 schema 允许的值；颜色写简短颜色名；价格未知不填；不确定的内容放进 uncertainties；confidence 是你对名称+品类等关键信息的总体置信度（0-1）。这是一次字段抽取评测，工具不会被执行。"
                                ),
                                LlmMessage(
                                    role = "user",
                                    text = "请识别图片中的这件服饰并调用 wardrobe_ingest。",
                                    images = listOf(LlmImage("image/jpeg", base64))
                                )
                            )
                            val response = try {
                                container.llmClient.complete(config, apiKey, messages, listOf(ingestSpec))
                            } catch (e: AiException) {
                                if (e.retryable) {
                                    delay(3000)
                                    container.llmClient.complete(config, apiKey, messages, listOf(ingestSpec))
                                } else {
                                    throw e
                                }
                            }
                            val call = response.toolCalls.firstOrNull { it.name == "wardrobe_ingest" }
                            if (call == null) {
                                error = "no wardrobe_ingest tool call"
                                rawText = response.text
                            } else {
                                modelArgs = runCatching {
                                    prettyJson.parseToJsonElement(call.arguments).jsonObject
                                }.getOrNull()
                                if (modelArgs == null) error = "invalid arguments JSON"
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                uploadRelative?.let { runCatching { container.photoStore.absolutePath(it).delete() } }
            }
            val elapsed = System.currentTimeMillis() - itemStarted
            val result = buildJsonObject {
                put("index", JsonPrimitive(index))
                put("itemId", JsonPrimitive(item.stringOrEmpty("itemId")))
                put("expectedCategory", JsonPrimitive(expectedCategory))
                put("expectedTitle", JsonPrimitive(expectedTitle))
                put("url", JsonPrimitive(url))
                put("fetchTitle", (if (mode == "screenshots") item["title"]?.jsonPrimitive?.contentOrNull else preview?.title).jsonOrNull())
                put("fetchError", (if (mode == "screenshots") null else preview?.error).jsonOrNull())
                put("imageUrl", imageUrl.jsonOrNull())
                put("modelToolCalled", JsonPrimitive(modelArgs != null))
                put("arguments", modelArgs?.toString().jsonOrNull())
                put("rawText", rawText.jsonOrNull())
                put("error", error.jsonOrNull())
                put("elapsedMs", JsonPrimitive(elapsed))
            }
            results += result
            if (error == null) okCount++
            val name = modelArgs?.get("name")?.jsonPrimitive?.contentOrNull
            val category = modelArgs?.get("category")?.jsonPrimitive?.contentOrNull
            log("ITEM $index done ok=${error == null} elapsed=${elapsed}ms name=$name category=$category error=${error ?: "-"}")
            writeResults(results, startedAt, config.model, items.size)
        }
        log("DONE ok=$okCount/${items.size} results=${resultFile.absolutePath}")
    }

    private fun writeResults(results: List<JsonObject>, startedAt: Long, model: String, total: Int) {
        val root = buildJsonObject {
            put("startedAt", JsonPrimitive(startedAt))
            put("model", JsonPrimitive(model))
            put("total", JsonPrimitive(total))
            put("completed", JsonPrimitive(results.size))
            put("items", JsonArray(results.toList()))
        }
        resultFile.writeText(prettyJson.encodeToString(JsonObject.serializer(), root))
    }

    private fun JsonObject.stringOrEmpty(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

    private fun String?.jsonOrNull(): JsonElement = this?.let { JsonPrimitive(it) } ?: JsonNull

    private fun log(line: String) {
        Log.i("WardrobeEval", line)
        runCatching { progressFile.appendText("${System.currentTimeMillis()} $line\n") }
    }
}
