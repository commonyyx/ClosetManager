package com.familywardrobe.app.data.order

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.familywardrobe.app.ai.AiException
import com.familywardrobe.app.ai.LlmClient
import com.familywardrobe.app.ai.LlmMessage
import com.familywardrobe.app.ai.LlmResponse
import com.familywardrobe.app.ai.OpenAiCompatibleClient
import com.familywardrobe.app.core.security.SecretStore
import com.familywardrobe.app.data.link.LinkPreview
import com.familywardrobe.app.data.link.LinkPreviewFetcher
import com.familywardrobe.app.data.local.AppDatabase
import com.familywardrobe.app.data.photo.PhotoStore
import com.familywardrobe.app.data.prefs.AppPreferences
import com.familywardrobe.app.data.repo.ManualItemInput
import com.familywardrobe.app.data.repo.MemberRepository
import com.familywardrobe.app.data.repo.WardrobeRepository
import com.familywardrobe.app.domain.ai.AiCapabilityResult
import com.familywardrobe.app.domain.ai.AiProviderConfig
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.MemberDraft
import com.familywardrobe.app.domain.model.Seasons
import com.familywardrobe.app.domain.model.parseStringList
import com.familywardrobe.app.skills.ToolSpec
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
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OrderEnrichmentServiceTest {
    private lateinit var db: AppDatabase
    private lateinit var context: Context
    private lateinit var wardrobe: WardrobeRepository
    private lateinit var photos: PhotoStore
    private lateinit var memberId: String
    private lateinit var preferences: AppPreferences
    private val png: ByteArray by lazy { Base64.getDecoder().decode(OpenAiCompatibleClient.PROBE_PNG_BASE64) }

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        preferences = AppPreferences(context)
        val members = MemberRepository(db.memberDao(), db.memberFactDao(), preferences)
        memberId = members.createMember(MemberDraft(name = "测试成员", avatarColor = "#B45638")).id
        wardrobe = WardrobeRepository(db)
        photos = PhotoStore(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun row(fingerprint: String = "aaaa1234567890123456") = ParsedOrderRow(
        index = 1,
        fingerprint = fingerprint,
        title = "女装 摇粒绒开衫, 米白色",
        orderId = "order-1",
        subOrderId = "sub-1",
        unitPriceFen = 19900L,
        quantity = 1,
        purchasedAt = 1_700_000_000_000L,
        imageUrl = "https://img.example.test/item.png",
        productUrl = "https://item.example.test/1",
        shop = "示例旗舰店",
        spec = "米白色 M",
        status = "交易成功",
        platform = "淘宝",
        categoryGuess = Categories.TOP,
        orderClosed = false,
        sizeGuess = "M"
    )

    private fun enrichment(
        llm: FakeLlm,
        fetcher: FakeFetcher,
        key: String? = "sk-test-key"
    ): Pair<OrderEnrichmentService, OrderImportService> {
        val importService = OrderImportService(wardrobe, photos, fetcher)
        val service = OrderEnrichmentService(wardrobe, photos, importService, llm, FakeSecretStore(key), preferences)
        return service to importService
    }

    @Test
    fun enrichesItemFromExistingPhotoAndOrderText() = runBlocking {
        val fetcher = FakeFetcher(png, previewImageUrl = null)
        val llm = FakeLlm(
            """{"category":"OUTERWEAR","colors":["米白","卡其"],"seasons":["AUTUMN","WINTER","bogus"],"warmth":3,"formality":2,"brand":"示例品牌","size":"M","material":"摇粒绒","notes":"柔软保暖的开衫","confidence":0.86,"uncertainties":[]}"""
        )
        val (service, importService) = enrichment(llm, fetcher)
        val source = row()
        val imported = importService.importRow(memberId, source).item
        assertEquals("M", imported.size)
        val fingerprint = OrderCsvParser.extractFingerprint(imported.notes)!!
        val photoBefore = wardrobe.photosOf(imported.id).single().localPath

        val outcome = service.enrich(source, imported.id)

        assertTrue(outcome.usedImage)
        assertFalse(outcome.photoSaved)
        val saved = wardrobe.getItem(imported.id)!!
        assertEquals(imported.name, saved.name)
        assertEquals(Categories.OUTERWEAR, saved.category)
        assertEquals(listOf("米白", "卡其"), parseStringList(saved.colorsJson))
        assertEquals(listOf(Seasons.AUTUMN, Seasons.WINTER), parseStringList(saved.seasonsJson))
        assertEquals(3, saved.warmth)
        assertEquals(2, saved.formality)
        assertEquals("示例品牌", saved.brand)
        assertEquals("M", saved.size)
        assertEquals(19900L, saved.priceFen)
        assertEquals(1_700_000_000_000L, saved.purchasedAt)
        assertEquals(memberId, saved.memberId)
        val notes = saved.notes!!
        assertTrue(notes.contains("订单指纹:$fingerprint"))
        assertTrue(notes.contains("材质:摇粒绒"))
        assertTrue(notes.contains("柔软保暖的开衫"))
        assertTrue(notes.contains("AI补全:0.86"))
        assertTrue(service.isEnriched(saved))
        assertEquals(photoBefore, wardrobe.photosOf(saved.id).single().localPath)
        assertEquals(saved.id, service.existingItemsByFingerprint()[fingerprint]?.id)

        val sent = llm.calls.single()
        assertEquals("system", sent.first().role)
        val user = sent.last { it.role == "user" }
        assertTrue(user.text!!.contains("女装 摇粒绒开衫, 米白色"))
        assertTrue(user.text!!.contains("规格/型号：米白色 M"))
        assertTrue(user.text!!.contains("https://item.example.test/1"))
        assertTrue(user.text!!.contains("示例旗舰店"))
        assertTrue(user.text!!.contains("已附带商品图片"))
        assertEquals(1, user.images.size)
        assertTrue(user.images.single().base64.isNotEmpty())
        assertTrue("enrichment must not use tools", llm.toolsSeen.single().isEmpty())
        assertFalse("member name must not be sent to the model", user.text!!.contains("测试成员"))
    }

    @Test
    fun textOnlyEnrichmentWhenLinkIsLoginWalledAndNoPhoto() = runBlocking {
        val fetcher = FakeFetcher(png, previewImageUrl = null)
        val llm = FakeLlm(
            """{"category":null,"colors":["黑色"],"seasons":["WINTER"],"warmth":4,"formality":2,"brand":"","size":"","material":"","notes":"","confidence":0.7,"uncertainties":["材质未知"]}"""
        )
        val (service, importService) = enrichment(llm, fetcher)
        val source = row("bbbb1234567890123456").copy(
            imageUrl = null,
            productUrl = "https://item.taobao.com/item.htm?id=1",
            spec = "黑色 XL",
            sizeGuess = "XL"
        )
        val imported = importService.importRow(memberId, source).item
        assertTrue(wardrobe.photosOf(imported.id).isEmpty())
        assertTrue("login-walled taobao link must not be requested", fetcher.fetchedUrls.isEmpty())
        assertTrue(wardrobe.getItem(imported.id)!!.size == "XL")

        val outcome = service.enrich(source, imported.id)

        assertFalse(outcome.usedImage)
        assertFalse(outcome.photoSaved)
        assertTrue(wardrobe.photosOf(imported.id).isEmpty())
        assertTrue(fetcher.fetchedUrls.isEmpty())
        val saved = wardrobe.getItem(imported.id)!!
        assertEquals(listOf("黑色"), parseStringList(saved.colorsJson))
        assertEquals(listOf(Seasons.WINTER), parseStringList(saved.seasonsJson))
        assertEquals(4, saved.warmth)
        assertEquals(2, saved.formality)
        assertEquals("XL", saved.size)
        assertEquals(Categories.TOP, saved.category)
        assertTrue(saved.notes!!.contains("AI补全:0.70"))
        assertTrue(saved.notes!!.contains("待核对:材质未知"))
        val user = llm.calls.single().last { it.role == "user" }
        assertTrue(user.images.isEmpty())
        assertTrue(user.text!!.contains("没有可用的商品图片"))
        assertTrue(user.text!!.contains("平台：淘宝"))
    }

    @Test
    fun fetchesImageFromPublicLinkWhenExistingItemHasNoPhoto() = runBlocking {
        val source = row("cccc1234567890123456").copy(
            imageUrl = null,
            productUrl = "https://item.example.test/product/9",
            categoryGuess = Categories.OUTERWEAR,
            spec = null,
            sizeGuess = null
        )
        val item = wardrobe.saveManualItem(
            null,
            ManualItemInput(
                memberId = memberId,
                name = "示例防风夹克",
                category = Categories.OUTERWEAR,
                notes = "订单指纹:${source.fingerprint} · 来源:订单导入 · 示例用户备注"
            ),
            null
        )
        assertTrue(wardrobe.photosOf(item.id).isEmpty())
        val fetcher = FakeFetcher(png, previewImageUrl = "https://img.example.test/from-link.jpg")
        val llm = FakeLlm(
            """```json
{"category":"OUTERWEAR","colors":["军绿"],"seasons":["AUTUMN","SPRING"],"warmth":4,"formality":2,"brand":"示例户外","size":"L","material":"锦纶","notes":"防风夹克","confidence":0.82,"uncertainties":[]}
```"""
        )
        val (service, _) = enrichment(llm, fetcher)

        val outcome = service.enrich(source, item.id)

        assertTrue(outcome.photoSaved)
        assertTrue(outcome.usedImage)
        assertTrue(fetcher.fetchedUrls.contains("https://item.example.test/product/9"))
        assertTrue(fetcher.downloadedUrls.contains("https://img.example.test/from-link.jpg"))
        val saved = wardrobe.getItem(item.id)!!
        assertEquals(listOf("军绿"), parseStringList(saved.colorsJson))
        assertEquals(listOf(Seasons.AUTUMN, Seasons.SPRING), parseStringList(saved.seasonsJson))
        assertEquals(4, saved.warmth)
        assertEquals("L", saved.size)
        assertEquals("示例户外", saved.brand)
        assertTrue(saved.notes!!.contains("材质:锦纶"))
        assertTrue(saved.notes!!.contains("示例用户备注"))
        assertTrue(saved.notes!!.contains("AI补全:0.82"))
        val photo = wardrobe.photosOf(item.id).single()
        assertTrue(File(context.filesDir, photo.localPath).isFile)
        assertEquals(1, llm.calls.single().last { it.role == "user" }.images.size)
    }

    @Test
    fun dropsInvalidValuesAndPreservesFieldsAlreadyFilledByTheUser() = runBlocking {
        val source = row("dddd1234567890123456").copy(
            imageUrl = null,
            productUrl = "https://item.taobao.com/item.htm?id=2",
            categoryGuess = Categories.TOP,
            spec = null,
            sizeGuess = null
        )
        val item = wardrobe.saveManualItem(
            null,
            ManualItemInput(
                memberId = memberId,
                name = "用户命名外套",
                category = Categories.OUTERWEAR,
                colors = listOf("黑色"),
                seasons = listOf(Seasons.SPRING),
                warmth = 5,
                brand = "自有品牌",
                size = "L",
                notes = "订单指纹:${source.fingerprint} · 用户备注"
            ),
            null
        )
        val fetcher = FakeFetcher(png, previewImageUrl = null)
        val llm = FakeLlm(
            """```json
{"category":"DRESS","colors":["米白"],"seasons":["SUMMER","INVALID"],"warmth":1,"formality":3,"brand":"别的品牌","size":"M","material":"未知","notes":"版型偏宽松","confidence":1.7,"uncertainties":["颜色以实物为准"]}
```"""
        )
        val (service, _) = enrichment(llm, fetcher)

        service.enrich(source, item.id)

        val saved = wardrobe.getItem(item.id)!!
        assertEquals("user category must win over AI when it differs from the importer guess", Categories.OUTERWEAR, saved.category)
        assertEquals(listOf("黑色"), parseStringList(saved.colorsJson))
        assertEquals(listOf(Seasons.SPRING), parseStringList(saved.seasonsJson))
        assertEquals(5, saved.warmth)
        assertEquals(3, saved.formality)
        assertEquals("自有品牌", saved.brand)
        assertEquals("L", saved.size)
        val notes = saved.notes!!
        assertTrue(notes.contains("用户备注"))
        assertTrue(notes.contains("版型偏宽松"))
        assertTrue(notes.contains("AI补全:1.00"))
        assertTrue(notes.contains("待核对:颜色以实物为准"))
        assertFalse("未知材质 must not be written", notes.contains("材质:"))
        assertTrue(wardrobe.photosOf(item.id).isEmpty())
    }

    @Test
    fun fallsBackToTextOnlyWhenProviderRejectsTheImagePayload() = runBlocking {
        val fetcher = FakeFetcher(png, previewImageUrl = null)
        val llm = FakeLlm(
            """{"category":"OUTERWEAR","colors":["米白"],"seasons":["WINTER"],"warmth":4,"formality":2,"brand":"","size":"M","material":"","notes":"","confidence":0.75,"uncertainties":[]}""",
            rejectImageOnce = true
        )
        val (service, importService) = enrichment(llm, fetcher)
        val source = row("eeee1234567890123456")
        val imported = importService.importRow(memberId, source).item

        val outcome = service.enrich(source, imported.id)

        assertFalse(outcome.usedImage)
        assertEquals(2, llm.calls.size)
        assertEquals(1, llm.calls[0].last { it.role == "user" }.images.size)
        assertTrue(llm.calls[1].last { it.role == "user" }.images.isEmpty())
        val saved = wardrobe.getItem(imported.id)!!
        assertEquals(4, saved.warmth)
        assertEquals(listOf(Seasons.WINTER), parseStringList(saved.seasonsJson))
        assertTrue(saved.notes!!.contains("AI补全:0.75"))
    }

    @Test
    fun missingApiKeyFailsWithoutChangingItemOrCallingModel() = runBlocking {
        val fetcher = FakeFetcher(png, previewImageUrl = null)
        val llm = FakeLlm("""{"category":"TOP","colors":["米白"],"seasons":["SPRING"],"warmth":2,"formality":2,"brand":"","size":"M","material":"","notes":"","confidence":0.9,"uncertainties":[]}""")
        val (service, importService) = enrichment(llm, fetcher, key = null)
        val source = row("ffff1234567890123456")
        val imported = importService.importRow(memberId, source).item

        val error = runCatching { service.enrich(source, imported.id) }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals("NO_API_KEY", (error as AiException).code)
        assertTrue(llm.calls.isEmpty())
        val unchanged = wardrobe.getItem(imported.id)!!
        assertFalse(service.isEnriched(unchanged))
        assertTrue(parseStringList(unchanged.colorsJson).isEmpty())
        assertTrue(parseStringList(unchanged.seasonsJson).isEmpty())
    }

    @Test
    fun nonJsonAnswerFailsWithoutMarkingTheItemEnriched() = runBlocking {
        val fetcher = FakeFetcher(png, previewImageUrl = null)
        val llm = FakeLlm("抱歉，我暂时无法判断。")
        val (service, importService) = enrichment(llm, fetcher)
        val source = row("aaaa2234567890123456").copy(imageUrl = null, productUrl = "https://item.taobao.com/item.htm?id=3")
        val imported = importService.importRow(memberId, source).item
        val notesBefore = wardrobe.getItem(imported.id)!!.notes

        val error = runCatching { service.enrich(source, imported.id) }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals("BAD_RESPONSE", (error as AiException).code)
        val unchanged = wardrobe.getItem(imported.id)!!
        assertFalse(service.isEnriched(unchanged))
        assertEquals(notesBefore, unchanged.notes)
        assertTrue(wardrobe.photosOf(unchanged.id).isEmpty())
    }

    @Test
    fun enrichItemUsesNotesLinkShopSpecAndPreservesExistingCategory() = runBlocking {
        val item = wardrobe.saveManualItem(
            null,
            ManualItemInput(
                memberId = memberId,
                name = "已导入但未补全的夹克",
                category = Categories.OUTERWEAR,
                priceFen = 29900L,
                purchasedAt = 1_700_000_000_000L,
                notes = "订单指纹:abcdef12345678901234 · 来源:订单导入 · 平台:淘宝 · 店铺:示例店铺 · " +
                    "规格:军绿 XL · 状态:交易成功 · 链接:https://item.example.test/product/77"
            ),
            null
        )
        val fetcher = FakeFetcher(png, previewImageUrl = "https://img.example.test/from-notes-link.jpg")
        val llm = FakeLlm(
            """{"category":"TOP","colors":["军绿"],"seasons":["SPRING","AUTUMN"],"warmth":3,"formality":2,"brand":"示例户外","size":"XL","material":"涤纶","notes":"立领夹克","confidence":0.9,"uncertainties":[]}"""
        )
        val (service, _) = enrichment(llm, fetcher)
        assertTrue(service.isAiEligible(item))
        assertFalse(service.isEnriched(item))

        val outcome = service.enrichItem(item.id)

        assertTrue(outcome.photoSaved)
        assertTrue(outcome.usedImage)
        assertTrue(fetcher.fetchedUrls.contains("https://item.example.test/product/77"))
        val saved = wardrobe.getItem(item.id)!!
        assertEquals("existing category must not be replaced for generic item enrichment", Categories.OUTERWEAR, saved.category)
        assertEquals(listOf("军绿"), parseStringList(saved.colorsJson))
        assertEquals(listOf(Seasons.SPRING, Seasons.AUTUMN), parseStringList(saved.seasonsJson))
        assertEquals(3, saved.warmth)
        assertEquals(2, saved.formality)
        assertEquals("示例户外", saved.brand)
        assertEquals("XL", saved.size)
        assertEquals(29900L, saved.priceFen)
        assertTrue(saved.notes!!.contains("订单指纹:abcdef12345678901234"))
        assertTrue(saved.notes!!.contains("材质:涤纶"))
        assertTrue(saved.notes!!.contains("AI补全:0.90"))
        assertTrue(service.isEnriched(saved))
        assertFalse(service.isAiEligible(saved))
        val user = llm.calls.single().last { it.role == "user" }
        assertTrue(user.text!!.contains("店铺：示例店铺"))
        assertTrue(user.text!!.contains("规格/型号：军绿 XL"))
        assertTrue(user.text!!.contains("平台：淘宝"))
        assertTrue(user.text!!.contains("商品链接：https://item.example.test/product/77"))
    }

    private class FakeLlm(
        private val response: String,
        private val rejectImageOnce: Boolean = false
    ) : LlmClient {
        val calls = mutableListOf<List<LlmMessage>>()
        val toolsSeen = mutableListOf<List<ToolSpec>>()

        override suspend fun complete(
            config: AiProviderConfig,
            apiKey: String,
            messages: List<LlmMessage>,
            tools: List<ToolSpec>
        ): LlmResponse {
            calls += messages.toList()
            toolsSeen += tools.toList()
            if (rejectImageOnce && calls.size == 1 && messages.any { it.images.isNotEmpty() }) {
                throw AiException("模型拒绝了请求", "BAD_REQUEST")
            }
            return LlmResponse(text = response, toolCalls = emptyList())
        }

        override suspend fun testCapabilities(config: AiProviderConfig, apiKey: String): AiCapabilityResult =
            error("not used")
    }

    private class FakeSecretStore(private val key: String? = "sk-test-key") : SecretStore {
        override suspend fun saveApiKey(value: String) = Unit
        override suspend fun loadApiKey(): String? = key
        override suspend fun clearApiKey() = Unit
    }

    private class FakeFetcher(
        private val image: ByteArray?,
        private val previewImageUrl: String?
    ) : LinkPreviewFetcher {
        val fetchedUrls = mutableListOf<String>()
        val downloadedUrls = mutableListOf<String>()

        override suspend fun fetch(url: String): LinkPreview {
            fetchedUrls += url
            return LinkPreview(url = url, imageUrl = previewImageUrl)
        }

        override suspend fun downloadImage(imageUrl: String): ByteArray? {
            downloadedUrls += imageUrl
            return image
        }
    }
}
