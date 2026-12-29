package com.familywardrobe.app.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.familywardrobe.app.core.security.InMemorySecretStore
import com.familywardrobe.app.data.local.AppDatabase
import com.familywardrobe.app.data.photo.PhotoStore
import com.familywardrobe.app.data.prefs.AppPreferences
import com.familywardrobe.app.data.repo.ConversationRepository
import com.familywardrobe.app.data.repo.MemberRepository
import com.familywardrobe.app.data.repo.WardrobeRepository
import com.familywardrobe.app.data.repo.WeatherRepository
import com.familywardrobe.app.domain.ai.AiCapabilityResult
import com.familywardrobe.app.domain.ai.AiProviderConfig
import com.familywardrobe.app.domain.insight.InsightEngine
import com.familywardrobe.app.domain.model.CaptureStatus
import com.familywardrobe.app.domain.model.FactReceiptCard
import com.familywardrobe.app.domain.model.IngestReceiptCard
import com.familywardrobe.app.domain.model.InfoCard
import com.familywardrobe.app.domain.model.MemberDraft
import com.familywardrobe.app.domain.model.MessageAttachment
import com.familywardrobe.app.domain.model.MessageRole
import com.familywardrobe.app.domain.model.MessageStatus
import com.familywardrobe.app.domain.model.ToolStatus
import com.familywardrobe.app.domain.outfit.OutfitEngine
import com.familywardrobe.app.services.AppServices
import com.familywardrobe.app.skills.SkillRegistry
import com.familywardrobe.app.skills.ToolRuntime
import com.familywardrobe.app.skills.builtin.FamilySkill
import com.familywardrobe.app.skills.builtin.OutfitSkill
import com.familywardrobe.app.skills.builtin.WardrobeSkill
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AgentOrchestratorTest {
    private lateinit var db: AppDatabase
    private lateinit var context: Context
    private lateinit var services: AppServices
    private lateinit var prefs: AppPreferences
    private lateinit var secrets: InMemorySecretStore

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = AppPreferences(context)
        secrets = InMemorySecretStore("sk-fake-for-test")
        services = AppServices(
            members = MemberRepository(db.memberDao(), db.memberFactDao(), prefs),
            wardrobe = WardrobeRepository(db),
            conversation = ConversationRepository(db),
            weather = WeatherRepository(),
            photos = PhotoStore(context),
            prefs = prefs,
            secrets = secrets,
            outfitEngine = OutfitEngine(),
            insightEngine = InsightEngine()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun userImageTextIsProcessedThroughToolCallsIntoDurableReceiptWithUndo() = runBlocking {
        val member = services.members.createMember(MemberDraft(name = "女儿", avatarColor = "#B45638"))
        prefs.setAiConfig(AiProviderConfig(baseUrl = "https://example.test/v1", model = "fake-vision"))
        prefs.setLastSelectedMemberId(member.id)

        val upload = File(context.filesDir, "uploads").apply { mkdirs() }.resolve("agent-test.jpg")
        upload.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        val attachment = MessageAttachment(id = "att-1", path = "uploads/agent-test.jpg")

        val args = """
            {"attachmentId":"att-1","name":"米白针织开衫","memberId":"${member.id}","category":"TOP",
             "colors":["米白"],"seasons":["WINTER"],"warmth":3,"confidence":0.95}
        """.trimIndent()
        val fake = FakeLlmClient(
            mutableListOf(
                LlmResponse(
                    text = null,
                    toolCalls = listOf(LlmToolCall("call_1", "wardrobe_ingest", args)),
                    reasoningContent = "先识别这件外套"
                ),
                LlmResponse(text = "已经帮你放进女儿的衣橱了，点卡片可以撤销。", toolCalls = emptyList())
            )
        )
        val registry = SkillRegistry(listOf(WardrobeSkill(), FamilySkill(), OutfitSkill()))
        val runtime = ToolRuntime(registry, services)
        val agent = AgentOrchestrator(
            services = services,
            registry = registry,
            runtime = runtime,
            llm = fake
        )

        val progress = mutableListOf<String>()
        val result = agent.sendMessage("给女儿记一件新开衫", listOf(attachment)) { step -> progress += step }

        assertEquals(MessageRole.USER, result.userMessage.role)
        assertEquals(MessageRole.ASSISTANT, result.assistantMessage.role)
        assertEquals(MessageStatus.COMPLETE, result.assistantMessage.status)
        assertTrue(result.assistantMessage.text.contains("女儿的衣橱"))
        assertTrue(progress.any { it.contains("识别衣物") })

        val saved = db.itemDao().observeInWardrobe().first()
        assertEquals(1, saved.size)
        assertEquals("米白针织开衫", saved.single().name)
        assertEquals(member.id, saved.single().memberId)
        val itemPhoto = db.itemPhotoDao().getByItem(saved.single().id).single()
        assertTrue(File(context.filesDir, itemPhoto.localPath).isFile)
        val capture = db.captureDao().findBySourceAttachment("att-1")
        assertNotNull(capture)
        assertEquals(CaptureStatus.SAVED, capture!!.status)
        assertEquals(saved.single().id, capture.resultItemId)
        assertEquals("uploads/agent-test.jpg", capture.mediaUri)

        val invocation = db.toolInvocationDao().observeAll().first().single()
        assertEquals("wardrobe_ingest", invocation.toolName)
        assertEquals(ToolStatus.OK, invocation.status)
        assertTrue(invocation.undoJson!!.contains("ingest"))

        val messages = services.conversation.messages.first()
        assertEquals(2, messages.size)
        assertTrue(ConversationRepository.decodeCards(messages.last().cardsJson).single() is IngestReceiptCard)
        val cards = ConversationRepository.decodeCards(messages.last().cardsJson)
        assertEquals(
            invocation.id,
            (cards.single() as IngestReceiptCard).invocationId
        )
        assertEquals(2, fake.calls.size)
        assertEquals("tool", fake.calls[1].last().role)
        assertTrue(fake.calls[1].last().text!!.contains("saved"))
        assertTrue(fake.calls[0].last().images.isNotEmpty())
        assertEquals(1, fake.calls[0].last().images.size)
        val assistantRound = fake.calls[1].first { it.role == "assistant" && it.toolCalls.isNotEmpty() }
        assertEquals("先识别这件外套", assistantRound.reasoningContent)
        assertTrue(fake.toolSpecsSeen.first().any { it.name == "wardrobe_ingest" })

        assertTrue(runtime.undo(invocation.id))
        assertEquals(0, db.itemDao().observeInWardrobe().first().size)
        assertEquals(CaptureStatus.NEEDS_CONFIRM, db.captureDao().getById(capture.id)?.status)
        assertEquals(ToolStatus.UNDONE, db.toolInvocationDao().getById(invocation.id)?.status)
        assertFalse(runtime.undo(invocation.id))

        // A second turn records an explicit member fact and can undo it.
        fake.enqueue(
            LlmResponse(
                null,
                listOf(
                    LlmToolCall(
                        "call_2",
                        "family_remember_fact",
                        """{"memberId":"${member.id}","category":"PREFERENCE","key":"领型","value":"不喜欢高领"}"""
                    )
                )
            )
        )
        fake.enqueue(LlmResponse("记好了，女儿的偏好里多了一条。", emptyList()))
        val factTurn = agent.sendMessage("女儿不喜欢高领", emptyList())
        val facts = db.memberFactDao().getByMember(member.id)
        assertEquals(1, facts.size)
        assertEquals("不喜欢高领", facts.single().value)
        assertEquals("DIALOG", facts.single().source)
        assertEquals(factTurn.userMessage.id, facts.single().sourceMessageId)
        assertTrue(ConversationRepository.decodeCards(factTurn.assistantMessage.cardsJson).single() is FactReceiptCard)
        val factInvocation = db.toolInvocationDao().observeAll().first().first { it.toolName == "family_remember_fact" }
        assertEquals(ToolStatus.OK, factInvocation.status)
        assertTrue(runtime.undo(factInvocation.id))
        assertTrue(db.memberFactDao().getByMember(member.id).isEmpty())
        assertEquals(ToolStatus.UNDONE, db.toolInvocationDao().getById(factInvocation.id)?.status)
        assertFalse(runtime.undo(factInvocation.id))

        // A natural-language city mention updates the preference; it never invents a temperature.
        fake.enqueue(
            LlmResponse(
                null,
                listOf(LlmToolCall("call_3", "weather_set_city", """{"cityName":"杭州市"}"""))
            )
        )
        fake.enqueue(LlmResponse("天气城市改成杭州了。", emptyList()))
        val weatherTurn = agent.sendMessage("我在杭州", emptyList())
        assertEquals("杭州", prefs.prefs.first().weatherCity?.name)
        val infoCards = ConversationRepository.decodeCards(weatherTurn.assistantMessage.cardsJson).filterIsInstance<InfoCard>()
        assertTrue(infoCards.any { it.title.contains("杭州") })
        val cityInvocation = db.toolInvocationDao().observeAll().first().first { it.toolName == "weather_set_city" }
        assertEquals(ToolStatus.OK, cityInvocation.status)
    }

    @Test
    fun promptTellsTheModelNotToIngestLinkOnlyMessages() = runBlocking {
        prefs.setAiConfig(AiProviderConfig(baseUrl = "https://example.test/v1", model = "fake-vision"))
        val fake = FakeLlmClient(
            mutableListOf(
                LlmResponse("这个链接我暂时打不开。你可以把商品图保存后发给我，或者先用手动录入。", emptyList())
            )
        )
        val registry = SkillRegistry(listOf(WardrobeSkill(), FamilySkill(), OutfitSkill()))
        val agent = AgentOrchestrator(
            services = services,
            registry = registry,
            runtime = ToolRuntime(registry, services),
            llm = fake
        )
        val result = agent.sendMessage(
            "【淘宝】https://e.tb.cn/h.example 「加厚羽绒服」 入库这件衣服",
            emptyList()
        )
        assertEquals(MessageStatus.COMPLETE, result.assistantMessage.status)
        val system = fake.calls.single().first { it.role == "system" }.text.orEmpty()
        assertTrue(system.contains("首轮不抓取链接"))
        assertTrue(system.contains("不要调用 wardrobe_ingest"))
        assertTrue(system.contains("手动录入"))
    }

    private class FakeLlmClient(
        private val responses: MutableList<LlmResponse>
    ) : LlmClient {
        val calls = mutableListOf<List<LlmMessage>>()
        val toolSpecsSeen = mutableListOf<List<com.familywardrobe.app.skills.ToolSpec>>()

        fun enqueue(response: LlmResponse) {
            responses += response
        }

        override suspend fun complete(
            config: AiProviderConfig,
            apiKey: String,
            messages: List<LlmMessage>,
            tools: List<com.familywardrobe.app.skills.ToolSpec>
        ): LlmResponse {
            calls += messages.toList()
            toolSpecsSeen += tools.toList()
            check(responses.isNotEmpty()) { "unexpected extra model call" }
            return responses.removeAt(0)
        }

        override suspend fun testCapabilities(config: AiProviderConfig, apiKey: String): AiCapabilityResult {
            error("not used")
        }
    }
}
