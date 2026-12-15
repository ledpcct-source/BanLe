package com.kitsoft.quanlysan.data.local

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.kitsoft.quanlysan.MainActivity
import com.kitsoft.quanlysan.utils.KitStorage
import java.io.File
import java.util.Collections

actual object LocalImagePlatform {

    private val allowedExts = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    private val bitmapCache: MutableMap<String, ImageBitmap> =
        Collections.synchronizedMap(object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 120
        })

    private fun imagesDir(): File {
        val ctx = KitStorage.appContext
        val dir = ctx?.getExternalFilesDir("images")
            ?: ctx?.filesDir?.let { File(it, "images") }
            ?: File(System.getProperty("java.io.tmpdir") ?: ".", "images")
        if (!dir.exists()) runCatching { dir.mkdirs() }
        return dir
    }

    actual fun getImagesDirectoryPath(): String = imagesDir().absolutePath

    actual fun pickImageFileDialog(
        title: String,
        onPicked: (String?) -> Unit
    ) {
        val launched = MainActivity.launchImagePicker(onPicked)
        if (!launched) {
            onPicked(null)
        }
    }

    actual fun importAndSaveImage(
        sourcePathOrUri: String,
        prefix: String,
        entityIdHint: Long
    ): Result<String> = runCatching {
        val raw = sourcePathOrUri.trim().trim('"')
        if (raw.isBlank()) return@runCatching ""

        val targetFolder = imagesDir()
        val safePrefix = prefix.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "item" }
        val idTag = if (entityIdHint > 0L) entityIdHint.toString() else "new"
        val ts = System.currentTimeMillis()

        if (raw.startsWith("content://", ignoreCase = true) || raw.startsWith("file://", ignoreCase = true)) {
            val ctx = KitStorage.appContext ?: throw IllegalStateException("Chưa khởi tạo ngữ cảnh Android")
            val uri = Uri.parse(raw)
            val mime = ctx.contentResolver.getType(uri)
            if (mime != null && !mime.startsWith("image/", ignoreCase = true)) {
                throw IllegalArgumentException("Chỉ hỗ trợ tệp hình ảnh (${allowedExts.joinToString(", ").uppercase()})")
            }
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase()
                ?.takeIf { it in allowedExts }
                ?: raw.substringAfterLast('.', "").substringBefore('?').lowercase().takeIf { it in allowedExts }
                ?: "jpg"
            val destFile = File(targetFolder, "${safePrefix}_${idTag}_${ts}.$ext")
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalArgumentException("Không đọc được tệp ảnh đã chọn")
            bitmapCache.remove(destFile.absolutePath)
            return@runCatching destFile.absolutePath
        }

        val srcFile = File(raw)
        val resolved = when {
            srcFile.exists() && srcFile.isFile -> srcFile
            else -> {
                val inside = File(targetFolder, srcFile.name)
                if (inside.exists() && inside.isFile) inside
                else throw IllegalArgumentException("Không tìm thấy tệp hình ảnh: $raw")
            }
        }
        if (resolved.parentFile?.canonicalPath == targetFolder.canonicalPath) {
            return@runCatching resolved.absolutePath
        }
        val ext = resolved.extension.lowercase()
        if (ext !in allowedExts) {
            throw IllegalArgumentException("Chỉ hỗ trợ định dạng ảnh (${allowedExts.joinToString(", ").uppercase()})")
        }
        val destFile = File(targetFolder, "${safePrefix}_${idTag}_${ts}.$ext")
        resolved.copyTo(destFile, overwrite = true)
        bitmapCache.remove(destFile.absolutePath)
        destFile.absolutePath
    }

    actual fun loadImageBitmap(path: String): ImageBitmap? {
        val clean = path.trim().trim('"')
        if (clean.isBlank()) return null

        if (clean.startsWith("content://", ignoreCase = true)) {
            bitmapCache[clean]?.let { return it }
            val ctx = KitStorage.appContext ?: return null
            val uri = Uri.parse(clean)
            val bmp = runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                ctx.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                }
            }.getOrNull()
            if (bmp != null) bitmapCache[clean] = bmp
            return bmp
        }

        val directFile = File(clean)
        val targetFile = when {
            directFile.exists() && directFile.isFile -> directFile
            else -> {
                val fallback = File(imagesDir(), directFile.name)
                if (fallback.exists() && fallback.isFile) fallback else return null
            }
        }
        val cacheKey = "${targetFile.absolutePath}_${targetFile.lastModified()}"
        bitmapCache[cacheKey]?.let { return it }

        val decoded = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(targetFile.absolutePath, bounds)
            var sample = 1
            while ((bounds.outWidth / sample) > 480 || (bounds.outHeight / sample) > 480) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(targetFile.absolutePath, opts)?.asImageBitmap()
        }.getOrNull()

        if (decoded != null) {
            bitmapCache[cacheKey] = decoded
        }
        return decoded
    }

    actual fun loadPreviewBitmapForEdit(sourcePathOrUri: String, maxDimension: Int): ImageBitmap? {
        val clean = sourcePathOrUri.trim().trim('"')
        if (clean.isBlank()) return null
        val targetMax = maxDimension.coerceIn(256, 2048)

        return runCatching {
            val ctx = KitStorage.appContext
            val rawBmp: Bitmap?
            var exifOrientation = ExifInterface.ORIENTATION_NORMAL

            if (clean.startsWith("content://", ignoreCase = true) || clean.startsWith("file://", ignoreCase = true)) {
                if (ctx == null) return null
                val uri = Uri.parse(clean)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while ((bounds.outWidth / sample) > targetMax || (bounds.outHeight / sample) > targetMax) {
                    sample *= 2
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                    runCatching {
                        ctx.contentResolver.openInputStream(uri)?.use { s ->
                            exifOrientation = ExifInterface(s).getAttributeInt(
                                ExifInterface.TAG_ORIENTATION,
                                ExifInterface.ORIENTATION_NORMAL
                            )
                        }
                    }
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                rawBmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            } else {
                val direct = File(clean)
                val f = when {
                    direct.exists() && direct.isFile -> direct
                    else -> File(imagesDir(), direct.name).takeIf { it.exists() && it.isFile } ?: return null
                }
                runCatching {
                    exifOrientation = ExifInterface(f.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bounds)
                var sample = 1
                while ((bounds.outWidth / sample) > targetMax || (bounds.outHeight / sample) > targetMax) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                rawBmp = BitmapFactory.decodeFile(f.absolutePath, opts)
            }

            val bmp = rawBmp ?: return null
            val matrix = Matrix()
            when (exifOrientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            }
            val oriented = if (!matrix.isIdentity) {
                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            } else {
                bmp
            }
            oriented.asImageBitmap()
        }.getOrNull()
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
        val safePrefix = prefix.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "shop_logo" }
        val ts = System.currentTimeMillis()
        val destFile = File(imagesDir(), "${safePrefix}_${ts}.png")
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.setPixels(argbPixels, 0, width, 0, 0, width, height)
        destFile.outputStream().use { out ->
            check(bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                "Không thể ghi tệp ảnh PNG!"
            }
        }
        clearBitmapCache(destFile.absolutePath)
        destFile.absolutePath
    }

    actual fun clearBitmapCache(path: String?) {
        if (path.isNullOrBlank()) {
            bitmapCache.clear()
        } else {
            val prefix = path.trim()
            synchronized(bitmapCache) {
                val keys = bitmapCache.keys.filter { it.startsWith(prefix) }
                keys.forEach { bitmapCache.remove(it) }
            }
        }
    }
}
