package com.kitsoft.quanlysan.utils

/**
 * Triển khai ghi log trên nền tảng iOS.
 */
actual object KitLog {
    actual var isEnabled: Boolean = true

    actual fun d(tag: String, msg: String) {
        if (isEnabled) println("[$tag][DEBUG] $msg")
    }

    actual fun i(tag: String, msg: String) {
        if (isEnabled) println("[$tag][INFO] $msg")
    }

    actual fun w(tag: String, msg: String) {
        if (isEnabled) println("[$tag][WARN] $msg")
    }

    actual fun e(tag: String, msg: String, tr: Throwable?) {
        if (isEnabled) {
            println("[$tag][ERROR] $msg")
            tr?.printStackTrace()
        }
    }
}
