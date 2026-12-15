package com.kitsoft.quanlysan.data.local

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
actual object LocalImagePlatform {

    private fun imagesDir(): String {
        val paths = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        val docs = (paths.firstOrNull() as? String) ?: NSTemporaryDirectory()
        val dir = "$docs/images"
        val fm = NSFileManager.defaultManager
        if (!fm.fileExistsAtPath(dir)) {
            fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        }
        return dir
    }

    actual fun getImagesDirectoryPath(): String = imagesDir()

    actual fun pickImageFileDialog(title: String, onPicked: (String?) -> Unit) {
        onPicked(null)
    }

    actual fun importAndSaveImage(
        sourcePathOrUri: String,
        prefix: String,
        entityIdHint: Long
    ): Result<String> = runCatching {
        val clean = sourcePathOrUri.trim().trim('"')
        if (clean.isBlank()) return@runCatching ""
        val fm = NSFileManager.defaultManager
        val folder = imagesDir()
        val fileName = clean.substringAfterLast('/')
        val resolved = if (fm.fileExistsAtPath(clean)) clean else "$folder/$fileName"
        if (!fm.fileExistsAtPath(resolved)) {
            throw IllegalArgumentException("Không tìm thấy tệp hình ảnh: $clean")
        }
        if (resolved.startsWith("$folder/")) return@runCatching resolved
        val ext = fileName.substringAfterLast('.', "jpg").lowercase()
        val ts = (NSDate().timeIntervalSince1970 * 1000.0).toLong()
        val idTag = if (entityIdHint > 0L) entityIdHint.toString() else "new"
        val dest = "$folder/${prefix}_${idTag}_$ts.$ext"
        fm.copyItemAtPath(resolved, toPath = dest, error = null)
        dest
    }

    actual fun loadImageBitmap(path: String): ImageBitmap? {
        val clean = path.trim().trim('"')
        if (clean.isBlank()) return null
        val fm = NSFileManager.defaultManager
        val folder = imagesDir()
        val target = if (fm.fileExistsAtPath(clean)) clean else "$folder/${clean.substringAfterLast('/')}"
        if (!fm.fileExistsAtPath(target)) return null
        val data = NSData.dataWithContentsOfFile(target) ?: return null
        val len = data.length.toInt()
        if (len <= 0) return null
        val bytes = ByteArray(len)
        bytes.usePinned { pinned ->
            memcpy(pinned.addressOf(0), data.bytes, data.length)
        }
        return runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
    }

    actual fun loadPreviewBitmapForEdit(sourcePathOrUri: String, maxDimension: Int): ImageBitmap? {
        return loadImageBitmap(sourcePathOrUri)
    }

    actual fun saveArgbPixelsAsPng(
        argbPixels: IntArray,
        width: Int,
        height: Int,
        prefix: String
    ): Result<String> = runCatching {
        require(width > 0 && height > 0 && argbPixels.size >= width * height) {
            "Dữ liệu ảnh Logo không hợp lệ!"
        }
        val bytes = ByteArray(width * height * 4)
        for (i in 0 until width * height) {
            val c = argbPixels[i]
            val a = (c ushr 24) and 0xFF
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val base = i * 4
            bytes[base] = b.toByte()
            bytes[base + 1] = g.toByte()
            bytes[base + 2] = r.toByte()
            bytes[base + 3] = a.toByte()
        }
        val skiaBmp = Bitmap()
        skiaBmp.allocPixels(ImageInfo.makeN32(width, height, ColorAlphaType.UNPREMUL))
        skiaBmp.installPixels(bytes)
        val encoded = Image.makeFromBitmap(skiaBmp).encodeToData(EncodedImageFormat.PNG, 100)
            ?: throw IllegalStateException("Không thể mã hóa ảnh PNG!")
        val pngBytes = encoded.bytes
        val safePrefix = prefix.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "shop_logo" }
        val ts = (NSDate().timeIntervalSince1970 * 1000.0).toLong()
        val dest = "${imagesDir()}/${safePrefix}_${ts}.png"
        pngBytes.usePinned { pinned ->
            val nsData = NSData.dataWithBytes(pinned.addressOf(0), pngBytes.size.toULong())
            nsData.writeToFile(dest, atomically = true)
        }
        dest
    }

    actual fun clearBitmapCache(path: String?) {
        // Không cache tĩnh trên iOS
    }
}
