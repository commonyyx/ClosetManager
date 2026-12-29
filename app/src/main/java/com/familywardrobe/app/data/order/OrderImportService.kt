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
 * the AI pipeline: order metadata is deterministic and bulk AI calls on hundreds of orders would
 * be slow/costly. Category is a conservative title-based guess and can be edited later.
 */
class OrderImportService(
    private val wardrobe: WardrobeRepository,
    private val photos: PhotoStore,
    private val linkFetcher: LinkPreviewFetcher
) {
    suspend fun existingFingerprints(): Set<String> =
        wardrobe.wardrobeItems.first().mapNotNull { OrderCsvParser.extractFingerprint(it.notes) }.toSet()

    suspend fun importRow(memberId: String, row: ParsedOrderRow): OrderImportOutcome {
        require(memberId.isNotBlank()) { "请选择归属成员" }
        var photoPath: String? = null
        var imageFailed = false
        val imageUrl = row.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
        val attemptLink = imageUrl == null && !row.productUrl.isNullOrBlank() && !isLoginWalled(row.productUrl)
        val bytes = when {
            imageUrl != null -> runCatching { linkFetcher.downloadImage(imageUrl) }.getOrNull()
            attemptLink -> runCatching {
                val preview = linkFetcher.fetch(row.productUrl!!)
                preview.imageUrl?.takeIf { it.isNotBlank() }?.let { linkFetcher.downloadImage(it) }
            }.getOrNull()
            else -> null
        }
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
            priceFen = row.unitPriceFen,
            purchasedAt = row.purchasedAt,
            notes = OrderCsvParser.buildNotes(row)
        )
        val item = try {
            wardrobe.saveManualItem(null, input, photoPath)
        } catch (e: Exception) {
            photoPath?.let { runCatching { photos.absolutePath(it).delete() } }
            throw e
        }
        return OrderImportOutcome(item = item, photoSaved = photoPath != null, imageFailed = imageFailed)
    }

    /** Taobao/Tmall/1688 product pages require login/JS; do not waste a request there. */
    private fun isLoginWalled(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull() ?: return false
        return listOf("taobao.com", "tmall.com", "tb.cn", "1688.com", "alipay.com").any { host == it || host.endsWith(".$it") }
    }
}
