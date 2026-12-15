package com.kitsoft.quanlysan.data.lan

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.datetime.Clock

/**
 * Bộ đếm phiên bản dữ liệu + kênh phát sự kiện thay đổi của Máy quầy.
 * Mỗi lần ghi dữ liệu (từ máy quầy hoặc từ điện thoại) -> version tăng 1 -> SSE đẩy {v, s} tới các điện thoại.
 */
object PosChangeBus {
    const val SCOPE_SAN = "SAN"
    const val SCOPE_MENU = "MENU"
    const val SCOPE_KHO = "KHO"
    const val SCOPE_NHAN_SU = "NHAN_SU"
    const val SCOPE_ALL = "ALL"
    /** Máy quầy đổi Chế độ vận hành / cấu hình kinh doanh -> điện thoại tải lại cấu hình */
    const val SCOPE_CONFIG = "CONFIG"

    // Bắt đầu bằng thời điểm khởi động để điện thoại nhận biết máy chủ vừa khởi động lại
    private val _version = MutableStateFlow(Clock.System.now().toEpochMilliseconds())
    val version: StateFlow<Long> = _version.asStateFlow()

    private val _events = MutableSharedFlow<PosChangeEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<PosChangeEvent> = _events.asSharedFlow()

    /**
     * @param remote true khi thay đổi đến từ điện thoại (máy quầy cần nạp lại giao diện)
     */
    fun bump(scope: String, remote: Boolean = false) {
        val v = _version.updateAndGet { it + 1 }
        _events.tryEmit(PosChangeEvent(v = v, s = scope, remote = remote))
    }
}
