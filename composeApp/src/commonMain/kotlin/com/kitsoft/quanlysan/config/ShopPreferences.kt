package com.kitsoft.quanlysan.config

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kitsoft.quanlysan.printer.InvoicePaperFormat
import com.kitsoft.quanlysan.printer.PrintMode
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

    fun updateUsePrinter(enabled: Boolean) {
        usePrinter = enabled
        KitStorage.putBoolean(KEY_USE_PRINTER, enabled)
    }

    fun updateCheckoutPrintChecked(checked: Boolean) {
        checkoutPrintChecked = checked
        KitStorage.putBoolean(KEY_CHECKOUT_PRINT_CHECKED, checked)
    }

    fun saveInvoicePaperFormat(format: InvoicePaperFormat, markChosenOnce: Boolean = true) {
        invoicePaperFormat = format
        KitStorage.putString(KEY_INVOICE_PAPER_FORMAT, format.code)
        if (markChosenOnce) {
            hasChosenPaperFormatOnce = true
            KitStorage.putBoolean(KEY_HAS_CHOSEN_PAPER_FMT_ONCE, true)
        }
    }

    fun saveThermalPrintMode(mode: PrintMode) {
        thermalPrintMode = mode
        KitStorage.putString(KEY_THERMAL_PRINT_MODE, mode.name)
    }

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
        val rawMode = KitStorage.getString(KEY_THERMAL_PRINT_MODE, PrintMode.TEXT_NO_ACCENTS.name)
        thermalPrintMode = PrintMode.entries.firstOrNull { it.name == rawMode } ?: PrintMode.TEXT_NO_ACCENTS
    }

    init {
        loadFromStorage()
    }
}
