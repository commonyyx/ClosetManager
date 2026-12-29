package com.familywardrobe.app.ai

import com.familywardrobe.app.domain.ai.AiProviderConfig
import com.familywardrobe.app.skills.ToolSpec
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
                              "name": "wardrobe.search",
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
            name = "wardrobe.search",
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
        assertEquals("wardrobe.search", response.toolCalls.single().name)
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
        assertEquals("wardrobe.search", tools[0].jsonObject["function"]!!.jsonObject["name"]!!.jsonPrimitive.content)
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
    fun providerConfigMustBeHttpsAndPointToTheApiRoot() {
        assertTrue(providerConfigError(AiProviderConfig(baseUrl = "http://example.com/v1", model = "m"))!!.contains("HTTPS"))
        assertTrue(providerConfigError(AiProviderConfig(baseUrl = "https://example.com/v1/chat/completions", model = "m"))!!.contains("/chat/completions"))
        assertTrue(providerConfigError(AiProviderConfig(baseUrl = "https://example.com/v1", model = ""))!!.contains("模型"))
        assertEquals(null, providerConfigError(AiProviderConfig(baseUrl = "https://example.com/v1", model = "m")))
    }
}
