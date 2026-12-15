package com.kitsoft.quanlysan.data.local

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.kitsoft.quanlysan.utils.DesktopRuntimeEnv
import org.jetbrains.skia.Image
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Collections
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.filechooser.FileNameExtensionFilter

actual object LocalImagePlatform {

    private val allowedExts = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    private var lastPickedDirectory: File? = null
    private val bitmapCache: MutableMap<String, ImageBitmap> =
        Collections.synchronizedMap(object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 180
        })

    private fun imagesDir(): File {
        return File(DesktopRuntimeEnv.resolveAppDataDir(), "images").apply {
            if (!exists()) runCatching { mkdirs() }
        }
    }

    actual fun getImagesDirectoryPath(): String = imagesDir().absolutePath

    actual fun pickImageFileDialog(
        title: String,
        onPicked: (String?) -> Unit
    ) {
        SwingUtilities.invokeLater {
            var pickedPath: String? = null
            runCatching {
                runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
                val chooser = JFileChooser(lastPickedDirectory?.takeIf { it.exists() && it.isDirectory }).apply {
                    dialogTitle = title
                    isMultiSelectionEnabled = false
                    fileSelectionMode = JFileChooser.FILES_ONLY
                    isAcceptAllFileFilterUsed = false
                    val imageFilter = FileNameExtensionFilter(
                        "Tệp hình ảnh (*.png, *.jpg, *.jpeg, *.webp, *.gif, *.bmp)",
                        "png", "jpg", "jpeg", "webp", "gif", "bmp"
                    )
                    addChoosableFileFilter(imageFilter)
                    fileFilter = imageFilter
                }
                val result = chooser.showOpenDialog(null)
                if (result == JFileChooser.APPROVE_OPTION) {
                    val selected = chooser.selectedFile
                    if (selected != null && selected.isFile && selected.extension.lowercase() in allowedExts) {
                        lastPickedDirectory = selected.parentFile
                        pickedPath = selected.absolutePath
                    }
                }
            }
            onPicked(pickedPath)
        }
    }

    actual fun importAndSaveImage(
        sourcePathOrUri: String,
        prefix: String,
        entityIdHint: Long
    ): Result<String> = runCatching {
        val raw = sourcePathOrUri.trim().trim('"')
        if (raw.isBlank()) return@runCatching ""
        val cleanPath = if (raw.startsWith("file://", ignoreCase = true)) {
            runCatching { File(java.net.URI(raw)).absolutePath }.getOrDefault(raw)
        } else {
            raw
        }

        val targetFolder = imagesDir()
        val srcFile = File(cleanPath)
        val resolvedSource = when {
            srcFile.exists() && srcFile.isFile -> srcFile
            else -> {
                val inside = File(targetFolder, srcFile.name)
                if (inside.exists() && inside.isFile) inside
                else throw IllegalArgumentException("Không tìm thấy tệp hình ảnh: $cleanPath")
            }
        }

        val srcParentCanonical = runCatching { resolvedSource.parentFile?.canonicalPath }.getOrNull()
        val dirCanonical = runCatching { targetFolder.canonicalPath }.getOrNull()
        if (srcParentCanonical != null && srcParentCanonical == dirCanonical) {
            return@runCatching resolvedSource.absolutePath
        }

        val ext = resolvedSource.extension.lowercase()
        if (ext !in allowedExts) {
            throw IllegalArgumentException("Chỉ hỗ trợ định dạng ảnh (${allowedExts.joinToString(", ").uppercase()})")
        }
        val safePrefix = prefix.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "item" }
        val idTag = if (entityIdHint > 0L) entityIdHint.toString() else "new"
        val ts = System.currentTimeMillis()
        val destFile = File(targetFolder, "${safePrefix}_${idTag}_${ts}.$ext")

        resolvedSource.copyTo(destFile, overwrite = true)
        bitmapCache.remove(destFile.absolutePath)
        destFile.absolutePath
    }

    actual fun loadImageBitmap(path: String): ImageBitmap? {
        val clean = path.trim().trim('"')
        if (clean.isBlank()) return null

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
            val rawBytes = targetFile.readBytes()
            val maxDim = 480
            val buffered = runCatching { ImageIO.read(targetFile) }.getOrNull()
            if (buffered != null && (buffered.width > maxDim || buffered.height > maxDim)) {
                val scale = minOf(maxDim.toDouble() / buffered.width, maxDim.toDouble() / buffered.height)
                val w = (buffered.width * scale).toInt().coerceAtLeast(1)
                val h = (buffered.height * scale).toInt().coerceAtLeast(1)
                val scaled = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                val g = scaled.createGraphics()
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g.drawImage(buffered, 0, 0, w, h, null)
                g.dispose()
                val out = ByteArrayOutputStream()
                ImageIO.write(scaled, "png", out)
                Image.makeFromEncoded(out.toByteArray()).toComposeImageBitmap()
            } else {
                Image.makeFromEncoded(rawBytes).toComposeImageBitmap()
            }
        }.getOrNull()

        if (decoded != null) {
            bitmapCache[cacheKey] = decoded
        }
        return decoded
    }

    actual fun loadPreviewBitmapForEdit(sourcePathOrUri: String, maxDimension: Int): ImageBitmap? {
        val clean = sourcePathOrUri.trim().trim('"')
        if (clean.isBlank()) return null
        val resolvedPath = if (clean.startsWith("file://", ignoreCase = true)) {
            runCatching { File(java.net.URI(clean)).absolutePath }.getOrDefault(clean)
        } else clean
        val directFile = File(resolvedPath)
        val targetFile = when {
            directFile.exists() && directFile.isFile -> directFile
            else -> File(imagesDir(), directFile.name).takeIf { it.exists() && it.isFile } ?: return null
        }
        val maxDim = maxDimension.coerceIn(256, 2048)
        return runCatching {
            val rawBytes = targetFile.readBytes()
            val buffered = runCatching { ImageIO.read(targetFile) }.getOrNull()
            if (buffered != null && (buffered.width > maxDim || buffered.height > maxDim)) {
                val scale = minOf(maxDim.toDouble() / buffered.width, maxDim.toDouble() / buffered.height)
                val w = (buffered.width * scale).toInt().coerceAtLeast(1)
                val h = (buffered.height * scale).toInt().coerceAtLeast(1)
                val scaled = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                val g = scaled.createGraphics()
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                g.drawImage(buffered, 0, 0, w, h, null)
                g.dispose()
                val out = ByteArrayOutputStream()
                ImageIO.write(scaled, "png", out)
                Image.makeFromEncoded(out.toByteArray()).toComposeImageBitmap()
            } else {
                Image.makeFromEncoded(rawBytes).toComposeImageBitmap()
            }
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
        val buffered = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        buffered.setRGB(0, 0, width, height, argbPixels, 0, width)
        check(ImageIO.write(buffered, "png", destFile)) {
            "Không thể ghi tệp PNG!"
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
