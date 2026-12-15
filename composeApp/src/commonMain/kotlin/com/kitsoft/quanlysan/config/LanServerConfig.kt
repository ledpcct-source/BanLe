package com.kitsoft.quanlysan.config

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kitsoft.quanlysan.utils.KitStorage

/**
 * Cấu hình chế độ "Máy quầy" - máy tính thu ngân làm máy chủ nội bộ cho điện thoại kết nối qua Wi-Fi.
 * Cổng và mã PIN có thể thay đổi trong Cài đặt của máy chủ.
 */
object LanServerConfig {
    private const val KEY_ENABLED = "LAN_SERVER_ENABLED"
    private const val KEY_PORT = "LAN_SERVER_PORT"
    private const val KEY_PIN = "LAN_SERVER_PIN"
    private const val KEY_NAME = "LAN_SERVER_NAME"

    var enabled: Boolean by mutableStateOf(false)
    var port: Int by mutableStateOf(AppConfig.DEFAULT_MAY_QUAY_PORT)
    var pin: String by mutableStateOf("")
    var serverName: String by mutableStateOf("")

    /** Tên hiển thị của máy chủ khi điện thoại tìm thấy (mặc định theo tên quán) */
    val displayName: String
        get() = serverName.ifBlank { ShopPreferences.shopName.ifBlank { "Máy quầy POS" } }

    fun generatePin(): String = (100000..999999).random().toString()

    fun save(enabled: Boolean, port: Int, pin: String, serverName: String) {
        this.enabled = enabled
        this.port = if (port in 1024..65535) port else AppConfig.DEFAULT_MAY_QUAY_PORT
        this.pin = pin.trim().ifBlank { generatePin() }
        this.serverName = serverName.trim()
        KitStorage.putBoolean(KEY_ENABLED, this.enabled)
        KitStorage.putInt(KEY_PORT, this.port)
        KitStorage.putString(KEY_PIN, this.pin)
        KitStorage.putString(KEY_NAME, this.serverName)
    }

    fun loadFromStorage() {
        enabled = KitStorage.getBoolean(KEY_ENABLED, false)
        port = KitStorage.getInt(KEY_PORT, AppConfig.DEFAULT_MAY_QUAY_PORT)
            .let { if (it in 1024..65535) it else AppConfig.DEFAULT_MAY_QUAY_PORT }
        serverName = KitStorage.getString(KEY_NAME, "")
        pin = KitStorage.getString(KEY_PIN, "")
        if (pin.isBlank()) {
            // Lần đầu: tự sinh mã PIN 6 số để điện thoại lạ cùng Wi-Fi không ghi được dữ liệu
            pin = generatePin()
            KitStorage.putString(KEY_PIN, pin)
        }
    }

    init {
        loadFromStorage()
    }
}
