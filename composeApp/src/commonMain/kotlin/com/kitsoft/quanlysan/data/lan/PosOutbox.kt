package com.kitsoft.quanlysan.data.lan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.KitStorage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject

@Serializable
data class PosOutboxItem(
    val rid: String,
    val m: String,
    val a: JsonObject,
    val idBan: Long = 0,
    val createdAt: Long = 0,
    val label: String = ""
)

/**
 * Hàng đợi lưu tạm trên điện thoại khi mất kết nối Máy quầy.
 *  - Chỉ cho phép lưu tạm các thao tác gọi món / mở bàn / đặt trước
 *  - Tự gửi lại đúng thứ tự khi có kết nối (kèm requestId -> máy quầy không ghi trùng)
 *  - Tính tiền / Tạm thu / Nhập kho KHÔNG được lưu tạm, bắt buộc phải có kết nối
 */
object PosOutbox {
    private const val KEY = "POS_OUTBOX_V1"
    private val mutex = Mutex()

    var items: List<PosOutboxItem> by mutableStateOf(load())
        private set

    var lastFlushError: String by mutableStateOf("")
        private set

    /** Lưu lại tối đa 20 cảnh báo thao tác offline bị Máy quầy từ chối (VD: đơn khách cũ đã thu tiền xong) để không mất dấu */
    var rejectedHistory: List<String> by mutableStateOf(emptyList())
        private set

    fun dismissRejectedHistory() {
        Snapshot.withMutableSnapshot {
            rejectedHistory = emptyList()
            lastFlushError = ""
        }
    }

    val count: Int get() = items.size

    fun countForBan(idBan: Long): Int = items.count { it.idBan == idBan }

    private fun load(): List<PosOutboxItem> = runCatching {
        val raw = KitStorage.getString(KEY, "")
        if (raw.isBlank()) emptyList()
        else PosJson.decodeFromString(ListSerializer(PosOutboxItem.serializer()), raw)
    }.getOrDefault(emptyList())

    private fun persist(snapshotItems: List<PosOutboxItem>) {
        KitStorage.putString(KEY, PosJson.encodeToString(ListSerializer(PosOutboxItem.serializer()), snapshotItems))
    }

    fun enqueue(item: PosOutboxItem) {
        val next = items + item
        Snapshot.withMutableSnapshot {
            items = next
        }
        persist(next)
        KitLog.w("PosOutbox", "Mất kết nối Máy quầy -> lưu tạm '${item.m}' (${item.label}), hàng đợi: ${next.size}")
    }

    fun clear() {
        Snapshot.withMutableSnapshot {
            items = emptyList()
        }
        persist(emptyList())
    }

    suspend fun flush(): Result<Int> = mutex.withLock {
        var sent = 0
        var hadRejectionInBatch = false
        while (items.isNotEmpty()) {
            val first = items.first()
            try {
                PosLanClient.call(first.m, first.a, first.rid, fromOutbox = true)
                sent++
            } catch (e: PosOfflineException) {
                Snapshot.withMutableSnapshot {
                    lastFlushError = e.message.orEmpty()
                }
                return@withLock Result.failure(e)
            } catch (e: PosServerException) {
                hadRejectionInBatch = true
                val warnMsg = "Từ chối thao tác lưu tạm '${first.label.ifBlank { first.m }}': ${e.message}"
                KitLog.e("PosOutbox", warnMsg, e)
                Snapshot.withMutableSnapshot {
                    lastFlushError = warnMsg
                    rejectedHistory = (listOf(warnMsg) + rejectedHistory).take(20)
                }
            }
            val remaining = items.drop(1)
            Snapshot.withMutableSnapshot {
                items = remaining
            }
            persist(remaining)
        }
        if (sent > 0 && !hadRejectionInBatch) {
            Snapshot.withMutableSnapshot {
                lastFlushError = ""
            }
        }
        Result.success(sent)
    }
}
