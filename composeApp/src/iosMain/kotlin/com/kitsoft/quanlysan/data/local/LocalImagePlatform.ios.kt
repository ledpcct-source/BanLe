@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.kitsoft.quanlysan.data.local

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSLock
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusDenied
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHAuthorizationStatusNotDetermined
import platform.Photos.PHAuthorizationStatusRestricted
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIAdaptivePresentationControllerDelegateProtocol
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleCancel
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIDevice
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImageOrientation
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerEditedImage
import platform.UIKit.UIImagePickerControllerImageURL
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UIModalPresentationFormSheet
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIPresentationController
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIUserInterfaceIdiomPad
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.UIKit.presentationController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy
import kotlin.math.min
import kotlin.math.roundToInt

actual object LocalImagePlatform {

    private const val MAX_CACHE_ENTRIES = 120
    private val cacheLock = NSLock()
    private val bitmapCache = LinkedHashMap<String, ImageBitmap>()

    // Giữ tham chiếu mạnh (strong reference) cho delegate của trình chọn ảnh để ARC không thu hồi khi hộp thoại đang mở
    private var activePickerDelegate: NSObject? = null

    private fun runOnMain(block: () -> Unit) {
        dispatch_async(dispatch_get_main_queue()) {
            block()
        }
    }

    private fun nowEpochMs(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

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

    internal fun findTopViewController(): UIViewController? {
        val app = UIApplication.sharedApplication
        val scenes = app.connectedScenes.filterIsInstance<UIWindowScene>()
        val activeScene = scenes.firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
            ?: scenes.firstOrNull()
        val candidateWindows = (activeScene?.windows?.filterIsInstance<UIWindow>().orEmpty() +
            app.windows.filterIsInstance<UIWindow>())
            .distinct()
            .filter { !it.hidden && it.alpha > 0.01 && it.rootViewController != null }

        // Ưu tiên UIWindow có windowLevel cao nhất (bao gồm cửa sổ Dialog của Compose Multiplatform trên iOS)
        // để trình chọn ảnh (UIImagePickerController) và bảng Chia sẻ (UIActivityViewController) luôn nổi lên trên Dialog
        val bestWindow = candidateWindows.maxWithOrNull(
            compareBy<UIWindow> { it.windowLevel }
                .thenBy { if (it.isKeyWindow()) 1 else 0 }
        ) ?: app.keyWindow

        var top = bestWindow?.rootViewController ?: return null
        while (true) {
            val next = top.presentedViewController ?: break
            if (next.isBeingDismissed()) break
            top = next
        }
        return top
    }

    actual fun getImagesDirectoryPath(): String = imagesDir()

    actual fun pickImageFileDialog(title: String, onPicked: (String?) -> Unit) {
        runOnMain {
            val status = PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite)
            when (status) {
                PHAuthorizationStatusAuthorized,
                PHAuthorizationStatusLimited -> {
                    presentPhotoLibraryPicker(onPicked)
                }

                PHAuthorizationStatusNotDetermined -> {
                    PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelReadWrite) { newStatus ->
                        runOnMain {
                            if (newStatus == PHAuthorizationStatusAuthorized ||
                                newStatus == PHAuthorizationStatusLimited
                            ) {
                                presentPhotoLibraryPicker(onPicked)
                            } else {
                                showPhotoPermissionDeniedAlert(onPicked)
                            }
                        }
                    }
                }

                PHAuthorizationStatusDenied,
                PHAuthorizationStatusRestricted -> {
                    showPhotoPermissionDeniedAlert(onPicked)
                }

                else -> {
                    onPicked(null)
                }
            }
        }
    }

    private fun showPhotoPermissionDeniedAlert(onPicked: (String?) -> Unit) {
        val presenter = findTopViewController()
        if (presenter == null) {
            onPicked(null)
            return
        }
        val alert = UIAlertController.alertControllerWithTitle(
            title = "Cần quyền Thư viện ảnh",
            message = "Vui lòng bật quyền Ảnh cho ứng dụng BanLe trong Cài đặt iOS để chọn ảnh sản phẩm và logo cửa hàng.",
            preferredStyle = UIAlertControllerStyleAlert
        )
        alert.addAction(
            UIAlertAction.actionWithTitle(
                title = "Đóng",
                style = UIAlertActionStyleCancel
            ) { _ ->
                onPicked(null)
            }
        )
        alert.addAction(
            UIAlertAction.actionWithTitle(
                title = "Mở Cài đặt",
                style = UIAlertActionStyleDefault
            ) { _ ->
                val settingsUrl = NSURL.URLWithString(UIApplicationOpenSettingsURLString)
                if (settingsUrl != null) {
                    UIApplication.sharedApplication.openURL(
                        settingsUrl,
                        options = emptyMap<Any?, Any>(),
                        completionHandler = null
                    )
                }
                onPicked(null)
            }
        )
        presenter.presentViewController(alert, animated = true, completion = null)
    }

    private fun presentPhotoLibraryPicker(onPicked: (String?) -> Unit) {
        val presenter = findTopViewController()
        val sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary
        if (presenter == null || !UIImagePickerController.isSourceTypeAvailable(sourceType)) {
            onPicked(null)
            return
        }

        val picker = UIImagePickerController()
        picker.sourceType = sourceType
        picker.allowsEditing = false

        var completed = false
        fun finishSelection(tempFilePath: String?) {
            if (completed) return
            completed = true
            activePickerDelegate = null
            onPicked(tempFilePath)
        }

        val delegate = object :
            NSObject(),
            UIImagePickerControllerDelegateProtocol,
            UINavigationControllerDelegateProtocol,
            UIAdaptivePresentationControllerDelegateProtocol {

            override fun imagePickerController(
                picker: UIImagePickerController,
                didFinishPickingMediaWithInfo: Map<Any?, *>
            ) {
                val uiImage = (didFinishPickingMediaWithInfo[UIImagePickerControllerEditedImage] as? UIImage)
                    ?: (didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage)
                val imgUrl = didFinishPickingMediaWithInfo[UIImagePickerControllerImageURL] as? NSURL
                val origExt = imgUrl?.pathExtension?.lowercase().orEmpty()
                val keepPng = origExt == "png" || origExt == "webp" || origExt == "gif"

                val savedTempPath = if (uiImage != null) {
                    writeNormalizedUiImageToTemp(uiImage, maxDimension = 1600, preferPng = keepPng)
                } else {
                    imgUrl?.path
                }

                picker.dismissViewControllerAnimated(true) {
                    finishSelection(savedTempPath)
                }
            }

            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                picker.dismissViewControllerAnimated(true) {
                    finishSelection(null)
                }
            }

            override fun presentationControllerDidDismiss(presentationController: UIPresentationController) {
                finishSelection(null)
            }
        }

        activePickerDelegate = delegate
        picker.delegate = delegate
        picker.presentationController?.delegate = delegate

        if (UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad) {
            picker.modalPresentationStyle = UIModalPresentationFormSheet
            picker.popoverPresentationController?.let { pop ->
                pop.sourceView = presenter.view
                val (midX, midY) = presenter.view.bounds.useContents {
                    (size.width / 2.0) to (size.height / 2.0)
                }
                pop.sourceRect = CGRectMake(midX, midY, 1.0, 1.0)
                pop.permittedArrowDirections = 0uL
            }
        }

        presenter.presentViewController(picker, animated = true, completion = null)
    }

    /**
     * Chuẩn hóa chiều xoay EXIF về thẳng đứng (`UIImageOrientationUp`) và thu phóng mượt về tối đa `maxDimension` px.
     */
    internal fun normalizeAndResizeUiImage(image: UIImage, maxDimension: Int): UIImage {
        val (ptW, ptH) = image.size.useContents { width to height }
        val imgScale = image.scale.takeIf { it > 0.0 } ?: 1.0
        val pxW = ptW * imgScale
        val pxH = ptH * imgScale
        if (pxW <= 0.0 || pxH <= 0.0) return image

        val cap = maxDimension.coerceIn(128, 2400).toDouble()
        val ratio = min(1.0, min(cap / pxW, cap / pxH))
        val targetW = (pxW * ratio).roundToInt().coerceAtLeast(1).toDouble()
        val targetH = (pxH * ratio).roundToInt().coerceAtLeast(1).toDouble()

        if (ratio >= 0.999 &&
            image.imageOrientation == UIImageOrientation.UIImageOrientationUp &&
            imgScale == 1.0
        ) {
            return image
        }

        UIGraphicsBeginImageContextWithOptions(CGSizeMake(targetW, targetH), false, 1.0)
        return try {
            image.drawInRect(CGRectMake(0.0, 0.0, targetW, targetH))
            UIGraphicsGetImageFromCurrentImageContext() ?: image
        } finally {
            UIGraphicsEndImageContext()
        }
    }

    private fun writeNormalizedUiImageToTemp(
        image: UIImage,
        maxDimension: Int,
        preferPng: Boolean
    ): String? {
        val normalized = normalizeAndResizeUiImage(image, maxDimension)
        val (data, ext) = if (preferPng) {
            val png = UIImagePNGRepresentation(normalized)
            if (png != null) png to "png" else UIImageJPEGRepresentation(normalized, 0.90) to "jpg"
        } else {
            val jpg = UIImageJPEGRepresentation(normalized, 0.90)
            if (jpg != null) jpg to "jpg" else UIImagePNGRepresentation(normalized) to "png"
        }
        val validData = data ?: return null
        val tempBase = NSTemporaryDirectory().trimEnd('/')
        val destPath = "$tempBase/banle_picked_${nowEpochMs()}.$ext"
        return if (validData.writeToFile(destPath, atomically = true)) destPath else null
    }

    private fun resolveExistingImagePath(rawInput: String): String? {
        val clean = rawInput.trim().trim('"')
        if (clean.isBlank()) return null
        val candidate = if (clean.startsWith("file://", ignoreCase = true)) {
            NSURL.URLWithString(clean)?.path ?: clean.removePrefix("file://")
        } else {
            clean
        }
        val fm = NSFileManager.defaultManager
        if (fm.fileExistsAtPath(candidate)) return candidate
        val fallback = "${imagesDir()}/${candidate.substringAfterLast('/')}"
        return if (fm.fileExistsAtPath(fallback)) fallback else null
    }

    actual fun importAndSaveImage(
        sourcePathOrUri: String,
        prefix: String,
        entityIdHint: Long
    ): Result<String> = runCatching {
        val clean = sourcePathOrUri.trim().trim('"')
        if (clean.isBlank()) return@runCatching ""
        val resolved = resolveExistingImagePath(clean)
            ?: throw IllegalArgumentException("Không tìm thấy tệp hình ảnh: $clean")

        val folder = imagesDir()
        if (resolved.startsWith("$folder/")) {
            return@runCatching resolved
        }

        val safePrefix = prefix.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "item" }
        val idTag = if (entityIdHint > 0L) entityIdHint.toString() else "new"
        val ts = nowEpochMs()
        val origExt = resolved.substringAfterLast('.', "jpg").lowercase()
        val keepPng = origExt == "png" || origExt == "webp" || origExt == "gif"

        // Giải mã qua UIImage để hỗ trợ đầy đủ cả ảnh HEIC/HEIF từ iPhone và xoay chuẩn EXIF trước khi lưu bền vững
        val uiImage = UIImage.imageWithContentsOfFile(resolved)
        if (uiImage != null) {
            val normalized = normalizeAndResizeUiImage(uiImage, maxDimension = 1600)
            val (encoded, outExt) = if (keepPng) {
                val png = UIImagePNGRepresentation(normalized)
                if (png != null) png to "png" else UIImageJPEGRepresentation(normalized, 0.90) to "jpg"
            } else {
                val jpg = UIImageJPEGRepresentation(normalized, 0.90)
                if (jpg != null) jpg to "jpg" else UIImagePNGRepresentation(normalized) to "png"
            }
            if (encoded != null) {
                val dest = "$folder/${safePrefix}_${idTag}_$ts.$outExt"
                if (encoded.writeToFile(dest, atomically = true)) {
                    clearBitmapCache(dest)
                    return@runCatching dest
                }
            }
        }

        val fallbackExt = if (origExt in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")) origExt else "jpg"
        val dest = "$folder/${safePrefix}_${idTag}_$ts.$fallbackExt"
        val fm = NSFileManager.defaultManager
        if (fm.fileExistsAtPath(dest)) {
            fm.removeItemAtPath(dest, error = null)
        }
        val copied = fm.copyItemAtPath(resolved, toPath = dest, error = null)
        if (!copied) {
            throw IllegalStateException("Không thể sao chép ảnh vào thư mục ứng dụng.")
        }
        clearBitmapCache(dest)
        dest
    }

    private fun nsDataToByteArray(data: NSData): ByteArray? {
        val len = data.length.toInt()
        if (len <= 0) return null
        val ptr = data.bytes ?: return null
        val bytes = ByteArray(len)
        bytes.usePinned { pinned ->
            memcpy(pinned.addressOf(0), ptr, data.length)
        }
        return bytes
    }

    private fun decodeScaledComposeBitmap(targetPath: String, maxDimension: Int): ImageBitmap? {
        val uiImage = UIImage.imageWithContentsOfFile(targetPath)
        if (uiImage != null) {
            val normalized = normalizeAndResizeUiImage(uiImage, maxDimension = maxDimension)
            val pngData = UIImagePNGRepresentation(normalized)
                ?: UIImageJPEGRepresentation(normalized, 0.92)
            if (pngData != null) {
                val bytes = nsDataToByteArray(pngData)
                if (bytes != null) {
                    val decoded = runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
                    if (decoded != null) return decoded
                }
            }
        }
        // Fallback đọc trực tiếp qua Skia nếu là PNG/JPEG thuần
        val rawData = NSData.dataWithContentsOfFile(targetPath) ?: return null
        val rawBytes = nsDataToByteArray(rawData) ?: return null
        return runCatching { Image.makeFromEncoded(rawBytes).toComposeImageBitmap() }.getOrNull()
    }

    private fun buildFileCacheKey(targetPath: String): String {
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(targetPath, error = null)
        val modTs = (attrs?.get(NSFileModificationDate) as? NSDate)?.timeIntervalSince1970?.toLong() ?: 0L
        val sizeVal = (attrs?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
        return "${targetPath}_${modTs}_$sizeVal"
    }

    actual fun loadImageBitmap(path: String): ImageBitmap? {
        val target = resolveExistingImagePath(path) ?: return null
        val cacheKey = buildFileCacheKey(target)

        cacheLock.lock()
        try {
            bitmapCache[cacheKey]?.let { return it }
        } finally {
            cacheLock.unlock()
        }

        val decoded = decodeScaledComposeBitmap(target, maxDimension = 480) ?: return null

        cacheLock.lock()
        try {
            if (bitmapCache.size >= MAX_CACHE_ENTRIES) {
                val firstKey = bitmapCache.keys.firstOrNull()
                if (firstKey != null) bitmapCache.remove(firstKey)
            }
            bitmapCache[cacheKey] = decoded
        } finally {
            cacheLock.unlock()
        }
        return decoded
    }

    actual fun loadPreviewBitmapForEdit(sourcePathOrUri: String, maxDimension: Int): ImageBitmap? {
        val target = resolveExistingImagePath(sourcePathOrUri) ?: return null
        val clampedMax = maxDimension.coerceIn(256, 2048)
        return decodeScaledComposeBitmap(target, maxDimension = clampedMax)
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
        val ts = nowEpochMs()
        val dest = "${imagesDir()}/${safePrefix}_${ts}.png"
        val wrote = pngBytes.usePinned { pinned ->
            val nsData = NSData.dataWithBytes(pinned.addressOf(0), pngBytes.size.toULong())
            nsData.writeToFile(dest, atomically = true)
        }
        if (!wrote) {
            throw IllegalStateException("Không thể ghi tệp ảnh PNG vào bộ nhớ thiết bị!")
        }
        clearBitmapCache(dest)
        dest
    }

    actual fun clearBitmapCache(path: String?) {
        cacheLock.lock()
        try {
            if (path.isNullOrBlank()) {
                bitmapCache.clear()
            } else {
                val prefix = path.trim()
                val keys = bitmapCache.keys.filter { it.startsWith(prefix) }
                keys.forEach { bitmapCache.remove(it) }
            }
        } finally {
            cacheLock.unlock()
        }
    }
}
