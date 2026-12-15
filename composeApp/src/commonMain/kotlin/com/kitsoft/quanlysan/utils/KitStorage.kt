package com.kitsoft.quanlysan.utils

/**
 * Tiện ích lưu trữ Key-Value đa nền tảng (Android SharedPreferences, iOS NSUserDefaults).
 * Lưu trữ cấu hình cục bộ bền vững trên bộ nhớ máy (kích cỡ chữ, thông tin phiên, cài đặt...).
 */
expect object KitStorage {
    fun getString(key: String, default: String = ""): String
    fun putString(key: String, value: String)
    fun getInt(key: String, default: Int = 0): Int
    fun putInt(key: String, value: Int)
    fun getBoolean(key: String, default: Boolean = false): Boolean
    fun putBoolean(key: String, value: Boolean)
}
