package com.kitsoft.quanlysan.utils

expect fun <T> kmpSynchronized(lock: Any, block: () -> T): T
