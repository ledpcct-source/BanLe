package com.kitsoft.quanlysan.config

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kitsoft.quanlysan.printer.ClientPrintTarget
import com.kitsoft.quanlysan.printer.InvoicePaperFormat
import com.kitsoft.quanlysan.printer.PrintMode
import com.kitsoft.quanlysan.printer.ReceiptTemplateStyle
import com.kitsoft.quanlysan.utils.KitStorage

/**
 * Quản lý thông tin quán / cửa hàng và cấu hình khổ giấy in hóa đơn (lưu bền vững vào bộ nhớ thiết bị).
 */
object ShopPreferences {
    private const val KEY_SHOP_NAME = "KEY_SHOP_NAME"
    private const val KEY_SHOP_NAME_CUSTOM = "KEY_SHOP_NAME_CUSTOM"
    private const val KEY_SHOP_ADDRESS = "KEY_SHOP_ADDRESS"
    private const val KEY_SHOP_HOTLINE = "KEY_SHOP_HOTLINE"
    private const val KEY_SHOP_LOGO_PATH = "KEY_SHOP_LOGO_PATH"
    private const val KEY_SHOP_WIFI_NAME = "KEY_SHOP_WIFI_NAME"
    private const val KEY_SHOP_WIFI_PASS = "KEY_SHOP_WIFI_PASS"
    private const val KEY_SHOP_GREETING = "KEY_SHOP_GREETING"
    private const val KEY_USE_PRINTER = "KEY_SHOP_USE_PRINTER"
    private const val KEY_INVOICE_PAPER_FORMAT = "KEY_SHOP_INVOICE_PAPER_FMT"
    private const val KEY_HAS_CHOSEN_PAPER_FMT_ONCE = "KEY_SHOP_CHOSEN_PAPER_FMT_ONCE"
    private const val KEY_CHECKOUT_PRINT_CHECKED = "KEY_SHOP_CHECKOUT_PRINT_CHECKED"
    private const val KEY_THERMAL_PRINT_MODE = "KEY_SHOP_THERMAL_PRINT_MODE"
    private const val KEY_RECEIPT_TEMPLATE_STYLE = "KEY_SHOP_RECEIPT_TEMPLATE_STYLE"
    private const val KEY_PRINT_COPIES_TINH_TIEN = "KEY_SHOP_PRINT_COPIES_TINH_TIEN"
    private const val KEY_PRINT_COPIES_THU_TIEN = "KEY_SHOP_PRINT_COPIES_THU_TIEN"
    private const val KEY_CLIENT_PRINT_TARGET = "KEY_SHOP_CLIENT_PRINT_TARGET"
    private const val KEY_HAS_CHOSEN_CLIENT_PRINT_TARGET = "KEY_SHOP_CHOSEN_CLIENT_PRINT_TARGET"

    var shopName by mutableStateOf("CLB SÂN THỂ THAO")
    var hasCustomShopName by mutableStateOf(false)
    var shopAddress by mutableStateOf("")
    var shopHotline by mutableStateOf("")
    var shopLogoPath by mutableStateOf("")
    var wifiName by mutableStateOf("SanTheThao")
    var wifiPass by mutableStateOf("88888888")
    var greeting by mutableStateOf("Cảm ơn Quý khách & Hẹn gặp lại!")
    var usePrinter by mutableStateOf(true)

    var invoicePaperFormat by mutableStateOf(InvoicePaperFormat.A4)
    var hasChosenPaperFormatOnce by mutableStateOf(false)
    var checkoutPrintChecked by mutableStateOf(false)
    var thermalPrintMode by mutableStateOf(PrintMode.TEXT_NO_ACCENTS)
    var receiptTemplateStyle by mutableStateOf(ReceiptTemplateStyle.POS_BILL)
    var printCopiesTinhTien by mutableStateOf(1)
    var printCopiesThuTien by mutableStateOf(1)
    var clientPrintTarget by mutableStateOf(ClientPrintTarget.HOST_SERVER)
    var hasChosenClientPrintTarget by mutableStateOf(false)

    private fun notifyHostPrintConfigChanged() {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            runCatching {
                com.kitsoft.quanlysan.data.lan.PosChangeBus.bump(
                    com.kitsoft.quanlysan.data.lan.PosChangeBus.SCOPE_CONFIG,
                    remote = false
                )
            }
        }
    }

    fun updateUsePrinter(enabled: Boolean) {
        usePrinter = enabled
        KitStorage.putBoolean(KEY_USE_PRINTER, enabled)
        notifyHostPrintConfigChanged()
    }

    fun updateCheckoutPrintChecked(checked: Boolean) {
        checkoutPrintChecked = checked
        KitStorage.putBoolean(KEY_CHECKOUT_PRINT_CHECKED, checked)
    }

    fun savePrintCopiesTinhTien(copies: Int) {
        val safe = copies.coerceIn(0, 5)
        printCopiesTinhTien = safe
        KitStorage.putInt(KEY_PRINT_COPIES_TINH_TIEN, safe)
        notifyHostPrintConfigChanged()
    }

    fun savePrintCopiesThuTien(copies: Int) {
        val safe = copies.coerceIn(0, 5)
        printCopiesThuTien = safe
        KitStorage.putInt(KEY_PRINT_COPIES_THU_TIEN, safe)
        updateCheckoutPrintChecked(safe > 0)
        notifyHostPrintConfigChanged()
    }

    fun saveInvoicePaperFormat(format: InvoicePaperFormat, markChosenOnce: Boolean = true) {
        invoicePaperFormat = format
        KitStorage.putString(KEY_INVOICE_PAPER_FORMAT, format.code)
        if (markChosenOnce) {
            hasChosenPaperFormatOnce = true
            KitStorage.putBoolean(KEY_HAS_CHOSEN_PAPER_FMT_ONCE, true)
        }
        notifyHostPrintConfigChanged()
    }

    fun saveThermalPrintMode(mode: PrintMode) {
        val safeMode = if (mode == PrintMode.IMAGE_CANVAS) PrintMode.TEXT_NO_ACCENTS else mode
        thermalPrintMode = safeMode
        KitStorage.putString(KEY_THERMAL_PRINT_MODE, safeMode.name)
    }

    fun saveReceiptTemplateStyle(style: ReceiptTemplateStyle) {
        receiptTemplateStyle = style
        KitStorage.putString(KEY_RECEIPT_TEMPLATE_STYLE, style.code)
    }

    fun saveClientPrintTarget(target: ClientPrintTarget, markChosen: Boolean = true) {
        clientPrintTarget = target
        KitStorage.putString(KEY_CLIENT_PRINT_TARGET, target.code)
        if (markChosen) {
            hasChosenClientPrintTarget = true
            KitStorage.putBoolean(KEY_HAS_CHOSEN_CLIENT_PRINT_TARGET, true)
        }
    }

    /**
     * Xác định trên Máy con (MAY_QUAY) có mở hộp thoại in Bluetooth trực tiếp trên điện thoại hay không:
     * - Đã chọn & nhớ `HOST_SERVER` -> false (chỉ gửi lệnh Tính tiền / Thu tiền về Máy chủ, Máy chủ tự in nếu số phiếu > 0).
     * - Đã chọn & nhớ `LOCAL_BLUETOOTH` -> true (chủ động in Bluetooth trên máy con).
     * - Lần đầu chưa từng chọn: nếu điện thoại đang bật Bluetooth và đã ghép đôi máy in -> true (mở hộp thoại 1 lần để chọn & ghi nhớ);
     *   ngược lại tự động lưu `HOST_SERVER` và trả về false.
     */
    fun resolveShouldPrintLocallyOnClient(): Boolean {
        if (hasChosenClientPrintTarget) {
            return clientPrintTarget == ClientPrintTarget.LOCAL_BLUETOOTH
        }
        val hasReadyBtPrinter = !com.kitsoft.quanlysan.printer.PosPrinterService.getLastConnectedPrinterAddress().isNullOrBlank() &&
            com.kitsoft.quanlysan.printer.PosPrinterService.hasBluetoothPermission() &&
            com.kitsoft.quanlysan.printer.PosPrinterService.isBluetoothEnabled()
        if (hasReadyBtPrinter) {
            return true
        }
        saveClientPrintTarget(ClientPrintTarget.HOST_SERVER, markChosen = true)
        return false
    }

    fun isTabularLayoutPreferred(): Boolean =
        receiptTemplateStyle == ReceiptTemplateStyle.INVOICE_TABLE

    fun updateShopLogoPath(path: String) {
        shopLogoPath = path.trim()
        KitStorage.putString(KEY_SHOP_LOGO_PATH, shopLogoPath)
    }

    fun updateInvoiceShopHeader(name: String, address: String, hotline: String) {
        shopName = name
        hasCustomShopName = true
        shopAddress = address
        shopHotline = hotline
        KitStorage.putString(KEY_SHOP_NAME, shopName)
        KitStorage.putBoolean(KEY_SHOP_NAME_CUSTOM, true)
        KitStorage.putString(KEY_SHOP_ADDRESS, shopAddress)
        KitStorage.putString(KEY_SHOP_HOTLINE, shopHotline)
    }

    fun save(
        name: String,
        address: String,
        hotline: String,
        wifi: String,
        pass: String,
        greet: String,
        printerEnabled: Boolean = usePrinter
    ) {
        shopName = name.trim().ifBlank { "CLB SÂN THỂ THAO" }
        hasCustomShopName = true
        shopAddress = address.trim()
        shopHotline = hotline.trim()
        wifiName = wifi.trim()
        wifiPass = pass.trim()
        greeting = greet.trim().ifBlank { "Cảm ơn Quý khách & Hẹn gặp lại!" }
        usePrinter = printerEnabled

        KitStorage.putString(KEY_SHOP_NAME, shopName)
        KitStorage.putBoolean(KEY_SHOP_NAME_CUSTOM, true)
        KitStorage.putString(KEY_SHOP_ADDRESS, shopAddress)
        KitStorage.putString(KEY_SHOP_HOTLINE, shopHotline)
        KitStorage.putString(KEY_SHOP_WIFI_NAME, wifiName)
        KitStorage.putString(KEY_SHOP_WIFI_PASS, wifiPass)
        KitStorage.putString(KEY_SHOP_GREETING, greeting)
        KitStorage.putBoolean(KEY_USE_PRINTER, usePrinter)
    }

    fun loadFromStorage() {
        hasCustomShopName = KitStorage.getBoolean(KEY_SHOP_NAME_CUSTOM, false)
        val sName = KitStorage.getString(KEY_SHOP_NAME, "")
        if (hasCustomShopName || sName.isNotBlank()) {
            shopName = sName
            if (sName.isNotBlank()) hasCustomShopName = true
        }

        val sAddr = KitStorage.getString(KEY_SHOP_ADDRESS, "")
        if (sAddr.isNotBlank()) shopAddress = sAddr

        val sHot = KitStorage.getString(KEY_SHOP_HOTLINE, "")
        if (sHot.isNotBlank()) shopHotline = sHot

        val sLogo = KitStorage.getString(KEY_SHOP_LOGO_PATH, "")
        if (sLogo.isNotBlank()) shopLogoPath = sLogo

        val sWifi = KitStorage.getString(KEY_SHOP_WIFI_NAME, "")
        if (sWifi.isNotBlank()) wifiName = sWifi

        val sPass = KitStorage.getString(KEY_SHOP_WIFI_PASS, "")
        if (sPass.isNotBlank()) wifiPass = sPass

        val sGreet = KitStorage.getString(KEY_SHOP_GREETING, "")
        if (sGreet.isNotBlank()) greeting = sGreet

        usePrinter = KitStorage.getBoolean(KEY_USE_PRINTER, true)
        invoicePaperFormat = InvoicePaperFormat.fromCode(KitStorage.getString(KEY_INVOICE_PAPER_FORMAT, "A4"))
        hasChosenPaperFormatOnce = KitStorage.getBoolean(KEY_HAS_CHOSEN_PAPER_FMT_ONCE, false)
        checkoutPrintChecked = KitStorage.getBoolean(KEY_CHECKOUT_PRINT_CHECKED, false)
        printCopiesTinhTien = KitStorage.getInt(KEY_PRINT_COPIES_TINH_TIEN, 1).coerceIn(0, 5)
        val defaultThuCopies = if (KitStorage.getString(KEY_INVOICE_PAPER_FORMAT, "").isNotBlank() && !checkoutPrintChecked) {
            KitStorage.getInt(KEY_PRINT_COPIES_THU_TIEN, 1)
        } else {
            KitStorage.getInt(KEY_PRINT_COPIES_THU_TIEN, 1)
        }
        printCopiesThuTien = defaultThuCopies.coerceIn(0, 5)
        val rawMode = KitStorage.getString(KEY_THERMAL_PRINT_MODE, PrintMode.TEXT_NO_ACCENTS.name)
        val parsedMode = PrintMode.entries.firstOrNull { it.name == rawMode } ?: PrintMode.TEXT_NO_ACCENTS
        thermalPrintMode = if (parsedMode == PrintMode.IMAGE_CANVAS) PrintMode.TEXT_NO_ACCENTS else parsedMode
        val rawTemplate = KitStorage.getString(KEY_RECEIPT_TEMPLATE_STYLE, "")
        receiptTemplateStyle = if (rawTemplate.isNotBlank()) {
            ReceiptTemplateStyle.fromCode(rawTemplate)
        } else {
            if (invoicePaperFormat.isThermalRoll) ReceiptTemplateStyle.POS_BILL else ReceiptTemplateStyle.INVOICE_TABLE
        }
        hasChosenClientPrintTarget = KitStorage.getBoolean(KEY_HAS_CHOSEN_CLIENT_PRINT_TARGET, false)
        clientPrintTarget = ClientPrintTarget.fromCode(
            KitStorage.getString(KEY_CLIENT_PRINT_TARGET, ClientPrintTarget.HOST_SERVER.code)
        )
    }

    init {
        loadFromStorage()
    }
}
