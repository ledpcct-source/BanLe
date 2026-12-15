package com.kitsoft.quanlysan.utils

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Trạng thái ứng dụng đang hiển thị (foreground) hay chạy nền.
 * Dùng để đóng kết nối SSE tới Máy quầy khi app chạy nền nhằm tiết kiệm pin.
 */
object AppLifecycle {
    private val _isForeground = MutableStateFlow(true)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    fun onForeground() {
        _isForeground.value = true
    }

    fun onBackground() {
        _isForeground.value = false
    }
}
