package com.familywardrobe.app.data.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

/**
 * Owns all uploaded and item photos in app-private storage. The database only stores relative paths.
 */
class PhotoStore(private val context: Context) {
    private val filesDir: File get() = context.filesDir

    fun absolutePath(relativePath: String): File = File(filesDir, relativePath)

    fun exists(relativePath: String): Boolean = absolutePath(relativePath).isFile

    fun createCameraFile(): File {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        return File(dir, "capture-${UUID.randomUUID()}.jpg")
    }

    suspend fun importToUploads(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decode(uri) ?: return@runCatching null
            val relative = "uploads/${UUID.randomUUID()}.jpg"
            saveJpeg(bitmap, absolutePath(relative))
            relative
        }.getOrNull()
    }

    /** Saves a product image fetched from a user-provided link, applying the same size/JPEG limits as pasted images. */
    suspend fun importBytesToUploads(bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        runCatching {
            if (bytes.isEmpty()) return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_EDGE * 2) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@runCatching null
            val longest = max(decoded.width, decoded.height)
            val bitmap = if (longest <= MAX_EDGE) decoded else {
                val scale = MAX_EDGE.toFloat() / longest
                val scaled = Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== decoded) decoded.recycle()
                scaled
            }
            val relative = "uploads/${UUID.randomUUID()}.jpg"
            saveJpeg(bitmap, absolutePath(relative))
            relative
        }.getOrNull()
    }

    /** Decodes/compresses a remote order-product image and stores it under photos/ for an item. */
    suspend fun importBytesToItemPhoto(bytes: ByteArray): String? {
        val upload = importBytesToUploads(bytes) ?: return null
        val photo = copyToItemPhotos(upload)
        runCatching { absolutePath(upload).delete() }
        return photo
    }

    suspend fun copyToItemPhotos(uploadRelative: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val source = absolutePath(uploadRelative)
            require(source.isFile) { "源图片不存在" }
            val relative = "photos/${UUID.randomUUID()}.jpg"
            val target = absolutePath(relative)
            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = true)
            relative
        }.getOrNull()
    }

    suspend fun importForItemPhoto(uri: Uri): String? = withContext(Dispatchers.IO) {
        val upload = importToUploads(uri) ?: return@withContext null
        val photo = copyToItemPhotos(upload)
        runCatching { absolutePath(upload).delete() }
        photo
    }

    private fun decode(uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            var s = 1
            while (max(bounds.outWidth, bounds.outHeight) / s > MAX_EDGE * 2) s *= 2
            s
        } else 1
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val oriented = applyOrientation(decoded, orientation)
        val w = oriented.width
        val h = oriented.height
        val longest = max(w, h)
        if (longest <= MAX_EDGE) return oriented
        val scale = MAX_EDGE.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(oriented, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
        if (scaled !== oriented) oriented.recycle()
        return scaled
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f); matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f); matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val result = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (result !== bitmap) bitmap.recycle()
        return result
    }

    private fun saveJpeg(bitmap: Bitmap, target: File) {
        target.parentFile?.mkdirs()
        FileOutputStream(target).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        }
        bitmap.recycle()
    }

    companion object {
        const val MAX_EDGE = 1600
        const val JPEG_QUALITY = 86
    }
}
