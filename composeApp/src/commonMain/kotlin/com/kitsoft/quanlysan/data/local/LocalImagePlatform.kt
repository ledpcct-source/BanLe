package com.kitsoft.quanlysan.data.local

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Tiện ích quản lý thư mục hình ảnh cục bộ trong phần mềm (dùng khi chọn ServerType.SQLITE_LOCAL):
 *  - Tự động tạo thư mục `images/` trong thư mục dữ liệu phần mềm.
 *  - Sao chép / lưu ảnh được chọn hoặc dán đường dẫn vào thư mục `images/` map với ID/loại món hoặc vật liệu.
 *  - Giải mã và bộ đệm `ImageBitmap` để hiển thị mượt trên danh sách món, lưới chọn món nhanh và kho vật liệu.
 */
expect object LocalImagePlatform {
    /** Trả về đường dẫn thư mục `images` được tự động tạo trong phần mềm. */
    fun getImagesDirectoryPath(): String

    /** Mở hộp thoại chọn tệp ảnh từ máy tính / thư viện ảnh điện thoại. */
    fun pickImageFileDialog(
        title: String = "Chọn hình ảnh sản phẩm / vật liệu",
        onPicked: (String?) -> Unit
    )

    /**
     * Đưa ảnh từ `sourcePathOrUri` vào lưu gọn trong thư mục `images/` của phần mềm,
     * đặt tên theo `[prefix]_[entityIdHint]_[timestamp].[ext]` để không bị mất khi xóa file gốc bên ngoài.
     * Trả về đường dẫn file đã lưu trong thư mục ảnh của phần mềm.
     */
    fun importAndSaveImage(
        sourcePathOrUri: String,
        prefix: String = "item",
        entityIdHint: Long = 0L
    ): Result<String>

    /** Giải mã `ImageBitmap` từ đường dẫn ảnh (tự tra cứu fallback trong thư mục `images/` nếu di chuyển máy). */
    fun loadImageBitmap(path: String): ImageBitmap?

    /** Giải mã `ImageBitmap` độ phân giải cao (tối đa `maxDimension`, tự xử lý xoay EXIF trên điện thoại) để cắt & xoay Logo. */
    fun loadPreviewBitmapForEdit(sourcePathOrUri: String, maxDimension: Int = 1280): ImageBitmap?

    /** Lưu mảng điểm ảnh ARGB (`width * height`) thành tệp PNG sắc nét trong thư mục `images/` của phần mềm. */
    fun saveArgbPixelsAsPng(
        argbPixels: IntArray,
        width: Int,
        height: Int,
        prefix: String = "shop_logo"
    ): Result<String>

    /** Xóa cache ảnh trong RAM (hoặc làm mới một đường dẫn cụ thể). */
    fun clearBitmapCache(path: String? = null)
}
