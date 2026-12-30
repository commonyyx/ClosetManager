package com.familywardrobe.app.data.order

import com.familywardrobe.app.data.link.LinkPreviewFetcher
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.photo.PhotoStore
import com.familywardrobe.app.data.repo.ManualItemInput
import com.familywardrobe.app.data.repo.WardrobeRepository
import kotlinx.coroutines.flow.first

data class OrderImportOutcome(
    val item: ItemEntity,
    val photoSaved: Boolean,
    val imageFailed: Boolean
)

/**
 * Imports one parsed order row as a normal manual wardrobe item. It deliberately does not run
 * the AI pipeline here: order metadata is deterministic and bulk AI calls on hundreds of orders
 * would be slow/costly. Category is a conservative title-based guess and can be edited later.
 */
class OrderImportService(
    private val wardrobe: WardrobeRepository,
    private val photos: PhotoStore,
    private val linkFetcher: LinkPreviewFetcher
) {
    suspend fun existingFingerprints(): Set<String> = existingItemsByFingerprint().keys

    /** Active wardrobe items keyed by the order fingerprint stored in their notes. */
    suspend fun existingItemsByFingerprint(): Map<String, ItemEntity> =
        wardrobe.wardrobeItems.first()
            .mapNotNull { item -> OrderCsvParser.extractFingerprint(item.notes)?.let { it to item } }
            .toMap()

    /**
     * Best-effort product image acquisition for a row: explicit image URL first, then the product
     * link for public pages. Known login-walled shops (Taobao/Tmall/1688) are not requested.
     */
    suspend fun fetchImageBytes(row: ParsedOrderRow): ByteArray? {
        val imageUrl = OrderNotes.normalizeProductUrl(row.imageUrl)
        if (imageUrl != null) {
            return runCatching { linkFetcher.downloadImage(imageUrl) }.getOrNull()
        }
        val productUrl = OrderNotes.normalizeProductUrl(row.productUrl) ?: return null
        if (isLoginWalled(productUrl)) return null
        return runCatching {
            val preview = linkFetcher.fetch(productUrl)
            preview.imageUrl?.takeIf { it.isNotBlank() }?.let { linkFetcher.downloadImage(it) }
        }.getOrNull()
    }

    suspend fun importRow(memberId: String, row: ParsedOrderRow): OrderImportOutcome {
        require(memberId.isNotBlank()) { "请选择归属成员" }
        var photoPath: String? = null
        var imageFailed = false
        val imageUrl = OrderNotes.normalizeProductUrl(row.imageUrl)
        val productUrl = OrderNotes.normalizeProductUrl(row.productUrl)
        val attemptLink = imageUrl == null && !productUrl.isNullOrBlank() && !isLoginWalled(productUrl)
        val bytes = fetchImageBytes(row)
        if (imageUrl != null || attemptLink) {
            val saved = bytes?.takeIf { it.isNotEmpty() }?.let { photos.importBytesToItemPhoto(it) }
            if (saved != null) {
                photoPath = saved
            } else {
                imageFailed = true
            }
        }
        val input = ManualItemInput(
            memberId = memberId,
            name = row.title.trim().take(80),
            category = row.categoryGuess,
            size = row.sizeGuess ?: OrderCsvParser.extractSize(row.spec, row.title),
            priceFen = row.unitPriceFen,
            purchasedAt = row.purchasedAt,
            notes = OrderCsvParser.buildNotes(row.copy(imageUrl = imageUrl, productUrl = productUrl))
        )
        val item = try {
            wardrobe.saveManualItem(null, input, photoPath)
        } catch (e: Exception) {
            photoPath?.let { runCatching { photos.absolutePath(it).delete() } }
            throw e
        }
        return OrderImportOutcome(item = item, photoSaved = photoPath != null, imageFailed = imageFailed)
    }

    /** Taobao/Tmall/1688 product pages require login/anti-bot JS; do not waste a request there. */
    private fun isLoginWalled(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull() ?: return false
        return listOf("taobao.com", "tmall.com", "tb.cn", "1688.com", "alipay.com").any { host == it || host.endsWith(".$it") }
    }
}
