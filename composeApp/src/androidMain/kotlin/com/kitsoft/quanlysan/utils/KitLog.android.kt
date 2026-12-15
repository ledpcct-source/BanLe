package com.kitsoft.quanlysan.utils

import android.util.Log

/**
 * Triển khai ghi logcat gốc trên nền tảng Android kết hợp lưu tệp `.log` & bảng SQLite `system_logs`.
 */
actual object KitLog {
    actual var isEnabled: Boolean = true

    actual fun d(tag: String, msg: String) {
        if (isEnabled) Log.d(tag, msg)
    }

    actual fun i(tag: String, msg: String) {
        if (isEnabled) Log.i(tag, msg)
        AppDiagnosticLogger.info(tag, msg)
    }

    actual fun w(tag: String, msg: String) {
        if (isEnabled) Log.w(tag, msg)
        AppDiagnosticLogger.warn(tag, msg)
    }

    actual fun e(tag: String, msg: String, tr: Throwable?) {
        if (isEnabled) {
            if (tr != null) {
                Log.e(tag, msg, tr)
            } else {
                Log.e(tag, msg)
            }
        }
        AppDiagnosticLogger.error(tag, msg, tr)
    }
}
