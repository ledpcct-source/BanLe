package com.kitsoft.quanlysan.utils

import platform.Foundation.NSRecursiveLock

private val iosGlobalSyncLock = NSRecursiveLock()

actual fun <T> kmpSynchronized(lock: Any, block: () -> T): T {
    iosGlobalSyncLock.lock()
    try {
        return block()
    } finally {
        iosGlobalSyncLock.unlock()
    }
}
