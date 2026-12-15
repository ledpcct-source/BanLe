package com.kitsoft.quanlysan.printer

actual object PosPrinterService {
    actual fun getPairedPrinters(): List<BluetoothPrinter> = emptyList()

    actual fun hasBluetoothPermission(): Boolean = true

    actual fun isBluetoothEnabled(): Boolean = false

    actual fun requestBluetoothPermission() {}

    actual fun openBluetoothSettings() {}

    actual fun openAppSettings() {}

    actual fun getLastConnectedPrinterAddress(): String? = null

    actual fun saveLastConnectedPrinterAddress(address: String) {}

    actual suspend fun printReceipt(
        deviceAddress: String,
        receipt: ReceiptData,
        printMode: PrintMode,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> {
        return Result.failure(UnsupportedOperationException("In Bluetooth POS hiện tại được hỗ trợ trên thiết bị Android & Windows."))
    }

    actual suspend fun printQuickTest(
        deviceAddress: String,
        printMode: PrintMode,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> {
        return Result.failure(UnsupportedOperationException("In Bluetooth POS hiện tại được hỗ trợ trên thiết bị Android & Windows."))
    }

    actual fun supportsSystemPdfPrint(): Boolean = false

    actual suspend fun printOrExportPdf(receipt: ReceiptData): Result<String> {
        return Result.failure(UnsupportedOperationException("Xuất PDF hiện hỗ trợ trên Android và Windows Desktop."))
    }

    actual suspend fun printByPaperFormat(
        receipt: ReceiptData,
        paperFormat: InvoicePaperFormat,
        printMode: PrintMode
    ): Result<String> {
        return Result.failure(UnsupportedOperationException("In hóa đơn hiện hỗ trợ trên Android và Windows Desktop."))
    }
}
