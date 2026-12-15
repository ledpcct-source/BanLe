package com.kitsoft.quanlysan.utils

actual fun <T> kmpSynchronized(lock: Any, block: () -> T): T = kotlin.synchronized(lock, block)
