package com.kitsoft.quanlysan.printer

/**
 * Các chế độ in hỗ trợ cho máy in nhiệt Bluetooth POS 58 / POS 80
 */
enum class PrintMode(val label: String, val shortLabel: String, val description: String) {
    TEXT_NO_ACCENTS("Lệnh ESC/POS Không dấu (Chuẩn)", "📄 Không dấu (Chuẩn)", "Truyền lệnh máy in trực tiếp, siêu nhanh, rõ nét 100% trên mọi máy POS 58 / POS 80"),
    TEXT_WITH_ACCENTS("Lệnh ESC/POS Có dấu", "📝 Có dấu", "Dành riêng cho máy in có nạp sẵn bảng mã tiếng Việt trong phần cứng"),
    IMAGE_CANVAS("Lệnh ESC/POS Không dấu (Tương thích)", "📄 Lệnh chuẩn", "Tự động chuyển về truyền lệnh văn bản tương thích mọi máy in")
}

/**
 * Service quản lý giao tiếp máy in nhiệt POS 58 / POS 80 & in hóa đơn A4 / A5 đa nền tảng
 */
expect object PosPrinterService {
    /**
     * Lấy danh sách máy in đã ghép đôi / cài đặt trên thiết bị
     */
    fun getPairedPrinters(): List<BluetoothPrinter>

    /**
     * Kiểm tra quyền kết nối Bluetooth (BLUETOOTH_CONNECT trên Android 12+) đã được cấp chưa
     */
    fun hasBluetoothPermission(): Boolean

    /**
     * Kiểm tra sóng Bluetooth trên thiết bị có đang được Bật hay không
     */
    fun isBluetoothEnabled(): Boolean

    /**
     * Yêu cầu hệ điều hành hiển thị hộp thoại xin cấp quyền Bluetooth
     */
    fun requestBluetoothPermission()

    /**
     * Mở màn hình Cài đặt Bluetooth / Máy in của hệ điều hành
     */
    fun openBluetoothSettings()

    /**
     * Mở màn hình Cài đặt Ứng dụng
     */
    fun openAppSettings()

    /**
     * Lấy địa chỉ / tên máy in đã chọn lần cuối từ bộ nhớ máy
     */
    fun getLastConnectedPrinterAddress(): String?

    /**
     * Lưu địa chỉ / tên máy in đã chọn để tự kết nối lại lần sau
     */
    fun saveLastConnectedPrinterAddress(address: String)

    /**
     * Gửi in hóa đơn tới máy in nhiệt chỉ định với cơ chế chống treo (watchdog timeout)
     */
    suspend fun printReceipt(
        deviceAddress: String,
        receipt: ReceiptData,
        printMode: PrintMode = PrintMode.TEXT_WITH_ACCENTS,
        copies: Int = 1,
        onLog: ((String) -> Unit)? = null
    ): Result<Boolean>

    /**
     * In thử một phiếu kiểm tra ngắn để test ngay kết nối và đầu in
     */
    suspend fun printQuickTest(
        deviceAddress: String,
        printMode: PrintMode = PrintMode.TEXT_WITH_ACCENTS,
        paperFormat: InvoicePaperFormat = InvoicePaperFormat.POS_58,
        onLog: ((String) -> Unit)? = null
    ): Result<Boolean>

    /**
     * Thiết bị có hỗ trợ xem trước / xuất PDF / in qua hộp thoại hệ thống không
     */
    fun supportsSystemPdfPrint(): Boolean

    /**
     * Mở trình xem trước in & xuất file PDF gốc của hệ điều hành (chạy bất đồng bộ an toàn, không khóa luồng UI)
     */
    suspend fun printOrExportPdf(receipt: ReceiptData, copies: Int = 1): Result<String>

    /**
     * In hóa đơn tự động theo khổ thương mại đã chọn (A4, A5, POS 80mm, POS 58mm) với cơ chế chống treo tuyệt đối.
     */
    suspend fun printByPaperFormat(
        receipt: ReceiptData,
        paperFormat: InvoicePaperFormat,
        printMode: PrintMode = PrintMode.TEXT_NO_ACCENTS,
        copies: Int = 1
    ): Result<String>

    /**
     * Kết xuất hóa đơn thành hình ảnh PNG sắc nét (100% tiếng Việt có dấu) và mở bảng Chia sẻ qua mạng xã hội
     * (Zalo, Messenger, Facebook, AirDrop, Lưu ảnh... trên iOS/Android; trên Máy tính tự chép ảnh vào Clipboard + lưu PNG).
     */
    suspend fun shareReceiptAsImage(receipt: ReceiptData): Result<String>

    /**
     * Xử lý lệnh in im lặng trực tiếp trên Máy chủ khi Máy con gửi phiếu qua mạng nội bộ LAN (không mở hộp thoại chặn màn hình).
     */
    suspend fun printSilentlyOnLocalHost(
        receipt: ReceiptData,
        clientPaperFormatCode: String = "",
        copies: Int = 1
    ): Result<String>
}
