package com.kitsoft.quanlysan.utils

actual object KitLog {
    actual var isEnabled: Boolean = true

    actual fun d(tag: String, msg: String) {
        if (isEnabled) {
            println("[DEBUG/$tag] $msg")
        }
    }

    actual fun i(tag: String, msg: String) {
        if (isEnabled) {
            println("[INFO/$tag] $msg")
        }
        AppDiagnosticLogger.info(tag, msg)
    }

    actual fun w(tag: String, msg: String) {
        if (isEnabled) {
            println("[WARN/$tag] $msg")
        }
        AppDiagnosticLogger.warn(tag, msg)
    }

    actual fun e(tag: String, msg: String, tr: Throwable?) {
        if (isEnabled) {
            System.err.println("[ERROR/$tag] $msg")
            tr?.printStackTrace()
        }
        AppDiagnosticLogger.error(tag, msg, tr)
    }
}
