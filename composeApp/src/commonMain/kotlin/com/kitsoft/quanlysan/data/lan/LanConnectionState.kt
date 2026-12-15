package com.kitsoft.quanlysan.data.lan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.datetime.Clock

/**
 * Trạng thái kết nối của điện thoại tới Máy quầy (hiển thị trên header & chặn tính tiền khi mất kết nối).
 * Mọi cập nhật từ luồng mạng nền đều bọc trong `Snapshot.withMutableSnapshot` để an toàn đa luồng Compose.
 */
object LanConnectionState {
    enum class Status(val label: String, val icon: String) {
        CHUA_KET_NOI("Chưa kết nối", "⚪"),
        DANG_KET_NOI("Đang kết nối...", "🟡"),
        DA_KET_NOI("Đã kết nối", "🟢"),
        MAT_KET_NOI("Mất kết nối", "🔴"),
        TAM_DUNG("Tạm dừng (chạy nền)", "⏸️")
    }

    var status: Status by mutableStateOf(Status.CHUA_KET_NOI)
        private set
    var lastError: String by mutableStateOf("")
        private set
    var serverVersion: Long by mutableStateOf(0L)
        private set
    var lastOnlineAt: Long by mutableStateOf(0L)
        private set

    val isOnline: Boolean get() = status == Status.DA_KET_NOI

    fun markConnecting() {
        Snapshot.withMutableSnapshot {
            if (status != Status.DA_KET_NOI) status = Status.DANG_KET_NOI
        }
    }

    fun markOnline(version: Long = 0L) {
        val now = Clock.System.now().toEpochMilliseconds()
        Snapshot.withMutableSnapshot {
            status = Status.DA_KET_NOI
            lastError = ""
            lastOnlineAt = now
            if (version > 0) serverVersion = version
        }
    }

    fun markOffline(error: String?) {
        val clean = error.orEmpty()
        Snapshot.withMutableSnapshot {
            status = Status.MAT_KET_NOI
            lastError = clean
        }
    }

    fun markPaused() {
        Snapshot.withMutableSnapshot {
            status = Status.TAM_DUNG
        }
    }

    fun reset() {
        Snapshot.withMutableSnapshot {
            status = Status.CHUA_KET_NOI
            lastError = ""
        }
    }
}
