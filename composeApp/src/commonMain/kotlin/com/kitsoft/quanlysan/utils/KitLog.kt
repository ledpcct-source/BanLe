package com.kitsoft.quanlysan.utils

/**
 * Tiện ích in Logcat / Console đa nền tảng (Android Logcat, iOS Console).
 * Có thể bật / tắt toàn cục qua biến [isEnabled] khi đóng gói xuất bản Production.
 */
expect object KitLog {
    var isEnabled: Boolean

    fun d(tag: String, msg: String)
    fun i(tag: String, msg: String)
    fun w(tag: String, msg: String)
    fun e(tag: String, msg: String, tr: Throwable? = null)
}
