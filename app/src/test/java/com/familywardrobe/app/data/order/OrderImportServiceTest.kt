package com.familywardrobe.app.data.order

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.familywardrobe.app.ai.OpenAiCompatibleClient
import com.familywardrobe.app.data.link.LinkPreview
import com.familywardrobe.app.data.link.LinkPreviewFetcher
import com.familywardrobe.app.data.local.AppDatabase
import com.familywardrobe.app.data.photo.PhotoStore
import com.familywardrobe.app.data.prefs.AppPreferences
import com.familywardrobe.app.data.repo.MemberRepository
import com.familywardrobe.app.data.repo.WardrobeRepository
import com.familywardrobe.app.domain.model.Categories
import com.familywardrobe.app.domain.model.MemberDraft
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
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OrderImportServiceTest {
    private lateinit var db: AppDatabase
    private lateinit var context: Context
    private lateinit var wardrobe: WardrobeRepository
    private lateinit var photos: PhotoStore
    private lateinit var memberId: String

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val prefs = AppPreferences(context)
        val members = MemberRepository(db.memberDao(), db.memberFactDao(), prefs)
        memberId = members.createMember(MemberDraft(name = "测试成员", avatarColor = "#B45638")).id
        wardrobe = WardrobeRepository(db)
        photos = PhotoStore(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun row(fingerprint: String = "abc12345678901234567") = ParsedOrderRow(
        index = 1,
        fingerprint = fingerprint,
        title = "测试针织开衫",
        orderId = "order-1",
        subOrderId = "sub-1",
        unitPriceFen = 19900L,
        quantity = 2,
        purchasedAt = 1_700_000_000_000L,
        imageUrl = "https://img.example.test/item.png",
        productUrl = "https://item.example.test/1",
        shop = "测试店铺",
        spec = "米白色 M",
        status = "交易成功",
        platform = "淘宝",
        categoryGuess = Categories.TOP
    )

    @Test
    fun importsRowWithImagePriceDateNotesAndDetectsExistingFingerprint() = runBlocking {
        val png = Base64.getDecoder().decode(OpenAiCompatibleClient.PROBE_PNG_BASE64)
        val service = OrderImportService(wardrobe, photos, FakeFetcher(png))
        val source = row()

        val outcome = service.importRow(memberId, source)

        assertTrue(outcome.photoSaved)
        assertFalse(outcome.imageFailed)
        val saved = wardrobe.getItem(outcome.item.id)!!
        assertEquals("测试针织开衫", saved.name)
        assertEquals(Categories.TOP, saved.category)
        assertEquals("M", saved.size)
        assertEquals(19900L, saved.priceFen)
        assertEquals(1_700_000_000_000L, saved.purchasedAt)
        assertEquals(memberId, saved.memberId)
        assertTrue(saved.notes!!.contains("订单指纹:${source.fingerprint}"))
        assertTrue(saved.notes!!.contains("店铺:测试店铺"))
        assertTrue(saved.notes!!.contains("平台:淘宝"))
        val photo = db.itemPhotoDao().getByItem(saved.id).single()
        assertTrue(File(context.filesDir, photo.localPath).isFile)
        assertEquals(setOf(source.fingerprint), service.existingFingerprints())
        assertEquals(1, wardrobe.wardrobeItems.first().size)
    }

    @Test
    fun imageDownloadFailureStillImportsTheOrderWithoutPhoto() = runBlocking {
        val service = OrderImportService(wardrobe, photos, FakeFetcher(null))
        val outcome = service.importRow(memberId, row("def12345678901234567"))
        assertFalse(outcome.photoSaved)
        assertTrue(outcome.imageFailed)
        val saved = wardrobe.getItem(outcome.item.id)!!
        assertEquals("测试针织开衫", saved.name)
        assertTrue(db.itemPhotoDao().getByItem(saved.id).isEmpty())
        assertTrue(service.existingFingerprints().contains("def12345678901234567"))
    }

    @Test
    fun missingImageColumnFallsBackToTheProductLinkForPublicShops() = runBlocking {
        val png = Base64.getDecoder().decode(OpenAiCompatibleClient.PROBE_PNG_BASE64)
        val fetcher = FakeFetcher(png, previewImageUrl = "https://img.example.test/discovered.png")
        val service = OrderImportService(wardrobe, photos, fetcher)
        val source = row("aa112345678901234567").copy(
            imageUrl = null,
            productUrl = "https://item.example.test/product/1",
            platform = null
        )

        val outcome = service.importRow(memberId, source)

        assertTrue(outcome.photoSaved)
        assertFalse(outcome.imageFailed)
        assertTrue(fetcher.fetchedUrls.contains("https://item.example.test/product/1"))
        assertEquals(listOf("https://img.example.test/discovered.png"), fetcher.downloadedUrls)
    }

    @Test
    fun taobaoLinkWithoutImageColumnSkipsLoginWalledFetchAndStillImports() = runBlocking {
        val fetcher = FakeFetcher(null)
        val service = OrderImportService(wardrobe, photos, fetcher)
        val source = row("bb112345678901234567").copy(
            imageUrl = null,
            productUrl = "https://item.taobao.com/item.htm?id=1",
            platform = "淘宝"
        )

        val outcome = service.importRow(memberId, source)

        assertFalse(outcome.photoSaved)
        assertFalse("not attempting a known login-walled page is not a download failure", outcome.imageFailed)
        assertTrue(fetcher.fetchedUrls.isEmpty())
        assertTrue(fetcher.downloadedUrls.isEmpty())
        val saved = wardrobe.getItem(outcome.item.id)!!
        assertEquals("测试针织开衫", saved.name)
        assertEquals("淘宝", saved.notes!!.substringAfter("平台:").substringBefore(" ·"))
        assertTrue(service.existingFingerprints().contains("bb112345678901234567"))
    }

    @Test
    fun protocolRelativeJdLinkIsNormalizedAndFetchedThroughThePublicPage() = runBlocking {
        val png = Base64.getDecoder().decode(OpenAiCompatibleClient.PROBE_PNG_BASE64)
        val fetcher = FakeFetcher(png, previewImageUrl = "https://img.example.test/jd-main.jpg")
        val service = OrderImportService(wardrobe, photos, fetcher)
        val source = row("cc112345678901234567").copy(
            imageUrl = null,
            productUrl = "//item.jd.com/10121177952487.html?pcdk=abc",
            platform = null
        )

        val outcome = service.importRow(memberId, source)

        assertTrue(outcome.photoSaved)
        assertEquals(listOf("https://item.jd.com/10121177952487.html?pcdk=abc"), fetcher.fetchedUrls)
        assertEquals(listOf("https://img.example.test/jd-main.jpg"), fetcher.downloadedUrls)
        val saved = wardrobe.getItem(outcome.item.id)!!
        assertTrue(saved.notes!!.contains("链接:https://item.jd.com/10121177952487.html?pcdk=abc"))
        assertEquals(1, db.itemPhotoDao().getByItem(saved.id).size)
    }

    private class FakeFetcher(
        private val image: ByteArray?,
        private val previewImageUrl: String? = null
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
