package com.familywardrobe.app.ai

import com.familywardrobe.app.domain.ai.AiProviderConfig
import com.familywardrobe.app.skills.SkillRegistry
import com.familywardrobe.app.skills.ToolSpec
import com.familywardrobe.app.skills.builtin.FamilySkill
import com.familywardrobe.app.skills.builtin.OutfitSkill
import com.familywardrobe.app.skills.builtin.OverviewSkill
import com.familywardrobe.app.skills.builtin.WardrobeSkill
import com.familywardrobe.app.skills.builtin.WearSkill
import com.familywardrobe.app.skills.jsonSchema
import com.familywardrobe.app.skills.stringProp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import java.util.concurrent.TimeUnit

class OpenAiCompatibleClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OpenAiCompatibleClient
    private lateinit var config: AiProviderConfig

    @Before
    fun setUp() {
        val held = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(held).build()
        val clientCertificates = HandshakeCertificates.Builder().addTrustedCertificate(held.certificate).build()
        server = MockWebServer()
        server.useHttps(serverCertificates.sslSocketFactory(), false)
        server.start()
        val http = OkHttpClient.Builder()
            .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager)
            .hostnameVerifier { _, _ -> true }
            .build()
        client = OpenAiCompatibleClient(http)
        config = AiProviderConfig(
            providerId = "custom",
            baseUrl = server.url("/v1").toString().trimEnd('/'),
            model = "test-vision-model"
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun requestCarriesImageAndToolsAndParsesToolCalls() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [{
                        "message": {
                          "role": "assistant",
                          "content": "找到了 2 件",
                          "tool_calls": [{
                            "id": "call_1",
                            "type": "function",
                            "function": {
                              "name": "wardrobe_search",
                              "arguments": "{\"text\":\"厚外套\"}"
                            }
                          }]
                        }
                      }]
                    }
                    """.trimIndent()
                )
        )
        val tool = ToolSpec(
            name = "wardrobe_search",
            description = "查衣橱",
            parameters = jsonSchema(properties = mapOf("text" to stringProp("关键词")))
        )
        val image = Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3, 4))
        val response = client.complete(
            config = config,
            apiKey = "sk-test-only",
            messages = listOf(
                LlmMessage(role = "system", text = "你是衣橱管家"),
                LlmMessage(role = "user", text = "看看这件", images = listOf(LlmImage("image/jpeg", image)))
            ),
            tools = listOf(tool)
        )
        assertEquals("找到了 2 件", response.text)
        assertEquals(1, response.toolCalls.size)
        assertEquals("wardrobe_search", response.toolCalls.single().name)
        assertEquals("{\"text\":\"厚外套\"}", response.toolCalls.single().arguments)

        val recorded = server.takeRequest(5, TimeUnit.SECONDS) ?: throw AssertionError("server received no request")
        assertEquals("/v1/chat/completions", recorded.path)
        assertEquals("Bearer sk-test-only", recorded.getHeader("Authorization"))
        val body = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertEquals("test-vision-model", body["model"]!!.jsonPrimitive.content)
        val messages = body["messages"]!!.jsonArray
        val userContent = messages[1].jsonObject["content"]!!.jsonArray
        assertEquals("text", userContent[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("image_url", userContent[1].jsonObject["type"]!!.jsonPrimitive.content)
        assertTrue(
            userContent[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content
                .startsWith("data:image/jpeg;base64,")
        )
        val tools = body["tools"]!!.jsonArray
        assertEquals("wardrobe_search", tools[0].jsonObject["function"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("auto", body["tool_choice"]!!.jsonPrimitive.content)
    }

    @Test
    fun mapsHttpErrorsWithoutLeakingTheKey() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("{\"error\":{\"message\":\"invalid api key\"}}"))
        try {
            client.complete(config, "sk-secret-value", listOf(LlmMessage(role = "user", text = "hi")), emptyList())
            throw AssertionError("expected AiException")
        } catch (e: AiException) {
            assertEquals("AUTH_ERROR", e.code)
            assertFalse(e.message!!.contains("sk-secret-value"))
            assertTrue(e.message!!.contains("API Key"))
        }
        server.enqueue(MockResponse().setResponseCode(429).setBody("{\"error\":{\"message\":\"rate limited\"}}"))
        try {
            client.complete(config, "sk-secret-value", listOf(LlmMessage(role = "user", text = "hi")), emptyList())
            throw AssertionError("expected AiException")
        } catch (e: AiException) {
            assertEquals("RATE_LIMITED", e.code)
            assertTrue(e.retryable)
        }
    }

    @Test
    fun capabilityProbeRequiresASeenColorAndAToolCall() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[
                  {"id":"probe_1","type":"function","function":{"name":"report_color","arguments":"{\"color\":\"red\"}"}}
                ]}}]}
                """.trimIndent()
            )
        )
        val result = client.testCapabilities(config, "sk-test")
        assertTrue(result.ok)
        assertTrue(result.vision)
        assertTrue(result.tools)
        val recorded = server.takeRequest(5, TimeUnit.SECONDS) ?: throw AssertionError("server received no request")
        val body = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        val toolName = body["tools"]!!.jsonArray[0].jsonObject["function"]!!.jsonObject["name"]!!.jsonPrimitive.content
        assertEquals("report_color", toolName)
        val content = body["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonArray
        assertTrue(content.any { it.jsonObject["type"]!!.jsonPrimitive.content == "image_url" })
    }

    @Test
    fun everyBuiltInToolIsSentWithAValidOpenAiFunctionNameAndObjectSchema() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"ok"}}]}""")
        )
        val registry = SkillRegistry(
            listOf(FamilySkill(), WardrobeSkill(), OutfitSkill(), WearSkill(), OverviewSkill())
        )
        val tools = registry.activeToolSpecs(emptySet())
        assertEquals(13, tools.size)
        val response = client.complete(config, "sk-test", listOf(LlmMessage(role = "user", text = "hi")), tools)
        assertEquals("ok", response.text)

        val recorded = server.takeRequest(5, TimeUnit.SECONDS) ?: throw AssertionError("server received no request")
        val body = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        val wireTools = body["tools"]!!.jsonArray
        assertEquals(tools.size, wireTools.size)
        val names = wireTools.map { it.jsonObject["function"]!!.jsonObject["name"]!!.jsonPrimitive.content }
        assertEquals(tools.map { it.name }, names)
        val pattern = Regex("^[a-zA-Z0-9_-]{1,64}$")
        wireTools.forEachIndexed { index, element ->
            val tool = element.jsonObject
            assertEquals("function", tool["type"]!!.jsonPrimitive.content)
            val function = tool["function"]!!.jsonObject
            val name = function["name"]!!.jsonPrimitive.content
            assertTrue("invalid OpenAI function name: $name", pattern.matches(name))
            assertFalse("function name must not contain a dot: $name", name.contains('.'))
            assertTrue(function["description"]!!.jsonPrimitive.content.isNotBlank())
            val parameters = function["parameters"]!!.jsonObject
            assertEquals("object", parameters["type"]!!.jsonPrimitive.content)
            val properties = parameters["properties"]!!.jsonObject
            (parameters["required"] as? kotlinx.serialization.json.JsonArray)?.forEach { required ->
                assertTrue(required.jsonPrimitive.content in properties)
            }
            assertTrue("tool $index ($name) must declare a schema", parameters.isNotEmpty())
        }
        assertEquals("auto", body["tool_choice"]!!.jsonPrimitive.content)
    }

    @Test
    fun toolFollowUpRoundKeepsReasoningContentAndUsesStandardToolMessageShape() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """
                {
                  "choices": [{
                    "message": {
                      "role": "assistant",
                      "content": null,
                      "reasoning_content": "先查库存再回答",
                      "tool_calls": [{
                        "id": "call_9",
                        "type": "function",
                        "function": {"name": "wardrobe_search", "arguments": "{\"limit\":1}"}
                      }]
                    }
                  }]
                }
                """.trimIndent()
            )
        )
        val tool = ToolSpec(
            name = "wardrobe_search",
            description = "查衣橱",
            parameters = jsonSchema(properties = mapOf("limit" to stringProp("上限")))
        )
        val first = client.complete(
            config = config,
            apiKey = "sk-test-only",
            messages = listOf(LlmMessage(role = "user", text = "有几件")),
            tools = listOf(tool)
        )
        assertEquals("先查库存再回答", first.reasoningContent)
        assertEquals("wardrobe_search", first.toolCalls.single().name)
        server.takeRequest(5, TimeUnit.SECONDS) ?: throw AssertionError("server received no first request")

        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"共 1 件"}}]}""")
        )
        val second = client.complete(
            config = config,
            apiKey = "sk-test-only",
            messages = listOf(
                LlmMessage(role = "user", text = "有几件"),
                LlmMessage(
                    role = "assistant",
                    text = first.text,
                    toolCalls = first.toolCalls,
                    reasoningContent = first.reasoningContent
                ),
                LlmMessage(
                    role = "tool",
                    name = "wardrobe_search",
                    toolCallId = "call_9",
                    text = """{"items":[]}"""
                )
            ),
            tools = listOf(tool)
        )
        assertEquals("共 1 件", second.text)

        val recorded = server.takeRequest(5, TimeUnit.SECONDS) ?: throw AssertionError("server received no second request")
        val body = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        val wireMessages = body["messages"]!!.jsonArray
        val assistant = wireMessages[1].jsonObject
        assertEquals("assistant", assistant["role"]!!.jsonPrimitive.content)
        assertEquals("先查库存再回答", assistant["reasoning_content"]!!.jsonPrimitive.content)
        val assistantCall = assistant["tool_calls"]!!.jsonArray.single().jsonObject
        assertEquals("call_9", assistantCall["id"]!!.jsonPrimitive.content)
        assertEquals("wardrobe_search", assistantCall["function"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        val toolMessage = wireMessages[2].jsonObject
        assertEquals("tool", toolMessage["role"]!!.jsonPrimitive.content)
        assertEquals("call_9", toolMessage["tool_call_id"]!!.jsonPrimitive.content)
        assertEquals("""{"items":[]}""", toolMessage["content"]!!.jsonPrimitive.content)
        assertFalse("tool message must not send non-standard name", toolMessage.containsKey("name"))
    }

    @Test
    fun providerErrorEchoingTheApiKeyIsRedacted() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("""{"error":{"message":"invalid credential sk-secret-value for request"}}""")
        )
        try {
            client.complete(
                config,
                "sk-secret-value",
                listOf(LlmMessage(role = "user", text = "hi")),
                emptyList()
            )
            throw AssertionError("expected AiException")
        } catch (e: AiException) {
            assertEquals("BAD_REQUEST", e.code)
            assertFalse("provider error must not echo the API key", e.message!!.contains("sk-secret-value"))
            assertTrue(e.message!!.contains("***"))
        }
    }

    @Test
    fun providerConfigMustBeHttpsAndPointToTheApiRoot() {
        assertTrue(providerConfigError(AiProviderConfig(baseUrl = "http://example.com/v1", model = "m"))!!.contains("HTTPS"))
        assertTrue(providerConfigError(AiProviderConfig(baseUrl = "https://example.com/v1/chat/completions", model = "m"))!!.contains("/chat/completions"))
        assertTrue(providerConfigError(AiProviderConfig(baseUrl = "https://example.com/v1", model = ""))!!.contains("模型"))
        assertEquals(null, providerConfigError(AiProviderConfig(baseUrl = "https://example.com/v1", model = "m")))
    }
}
