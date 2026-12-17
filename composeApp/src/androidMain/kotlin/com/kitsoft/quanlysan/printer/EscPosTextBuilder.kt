package com.kitsoft.quanlysan.printer

/**
 * Trình dựng lệnh ESC/POS văn bản cho Android (đồng bộ 100% cùng bộ dựng chuẩn đa nền tảng `CommonEscPosBuilder`
 * để hóa đơn in qua Bluetooth từ Điện thoại Android, iPhone/iPad và Máy tính Windows giống hệt nhau).
 */
object EscPosTextBuilder {
    const val COLUMNS_K58 = CommonEscPosBuilder.COLUMNS_K58
    const val COLUMNS_K80 = CommonEscPosBuilder.COLUMNS_K80

    fun clean(text: String): String = CommonEscPosBuilder.cleanAscii(text)

    fun wrapText(text: String, maxLen: Int = COLUMNS_K58): List<String> =
        CommonEscPosBuilder.wrapText(text, maxLen)

    fun buildReceiptTextBytes(
        receipt: ReceiptData,
        withAccents: Boolean = false,
        columns: Int = COLUMNS_K58
    ): ByteArray = CommonEscPosBuilder.buildReceiptTextBytes(
        receipt = receipt,
        withAccents = withAccents,
        columns = columns
    )

    fun buildQuickTestBytes(
        deviceName: String,
        mac: String,
        withAccents: Boolean = false,
        columns: Int = COLUMNS_K58
    ): ByteArray = CommonEscPosBuilder.buildQuickTestBytes(
        deviceName = deviceName,
        address = mac,
        withAccents = withAccents,
        columns = columns
    )
}
