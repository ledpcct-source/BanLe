package com.kitsoft.quanlysan.data.lan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.KitStorage
import com.kitsoft.quanlysan.utils.kmpSynchronized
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
    val label: String = "",
    val actorUsername: String = ""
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
    private val stateLock = Any()

    var items: List<PosOutboxItem> by mutableStateOf(load())
        private set

    var lastFlushError: String by mutableStateOf("")
        private set

    @kotlin.concurrent.Volatile
    var lastBatchHadRejections: Boolean = false
        private set

    /** Lưu lại tối đa 20 cảnh báo thao tác offline bị Máy quầy từ chối (VD: đơn khách cũ đã thu tiền xong) để không mất dấu */
    var rejectedHistory: List<String> by mutableStateOf(emptyList())
        private set

    fun dismissRejectedHistory() {
        lastBatchHadRejections = false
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
        val currentActor = SessionManager.currentUser?.tenDangNhap.orEmpty().trim()
        val taggedItem = if (item.actorUsername.isBlank() && currentActor.isNotBlank()) {
            item.copy(actorUsername = currentActor)
        } else item
        val nextCount = kmpSynchronized(stateLock) {
            val next = items + taggedItem
            Snapshot.withMutableSnapshot {
                items = next
            }
            persist(next)
            next.size
        }
        KitLog.w("PosOutbox", "Mất kết nối Máy quầy -> lưu tạm '${taggedItem.m}' (${taggedItem.label}), hàng đợi: $nextCount")
    }

    fun clear() {
        lastBatchHadRejections = false
        kmpSynchronized(stateLock) {
            Snapshot.withMutableSnapshot {
                items = emptyList()
            }
            persist(emptyList())
        }
    }

    suspend fun flush(): Result<Int> = mutex.withLock {
        var sent = 0
        var hadRejectionInBatch = false
        while (true) {
            val first = kmpSynchronized(stateLock) { items.firstOrNull() } ?: break
            val activeActor = SessionManager.currentUser?.tenDangNhap.orEmpty().trim()
            if (first.actorUsername.isNotBlank() &&
                activeActor.isNotBlank() &&
                !first.actorUsername.equals(activeActor, ignoreCase = true)
            ) {
                val warnMsg = "Hàng đợi có thao tác của '${first.actorUsername}' ('${first.label.ifBlank { first.m }}'). Vui lòng đăng nhập lại tài khoản '${first.actorUsername}' để đồng bộ!"
                Snapshot.withMutableSnapshot {
                    lastFlushError = warnMsg
                }
                return@withLock Result.failure(PosServerException(warnMsg, isRetryable = true))
            }
            try {
                PosLanClient.call(first.m, first.a, first.rid, fromOutbox = true)
                sent++
            } catch (e: PosOfflineException) {
                Snapshot.withMutableSnapshot {
                    lastFlushError = e.message.orEmpty()
                }
                return@withLock Result.failure(e)
            } catch (e: PosServerException) {
                if (e.isRetryable) {
                    val warnMsg = "Tạm dừng đồng bộ hàng đợi '${first.label.ifBlank { first.m }}': ${e.message}"
                    KitLog.w("PosOutbox", warnMsg)
                    Snapshot.withMutableSnapshot {
                        lastFlushError = warnMsg
                    }
                    return@withLock Result.failure(e)
                }
                hadRejectionInBatch = true
                val warnMsg = "Từ chối thao tác lưu tạm '${first.label.ifBlank { first.m }}': ${e.message}"
                KitLog.e("PosOutbox", warnMsg, e)
                Snapshot.withMutableSnapshot {
                    lastFlushError = warnMsg
                    rejectedHistory = (listOf(warnMsg) + rejectedHistory).take(20)
                }
            }
            kmpSynchronized(stateLock) {
                val remaining = if (items.firstOrNull()?.rid == first.rid) items.drop(1) else items.filterNot { it.rid == first.rid }
                Snapshot.withMutableSnapshot {
                    items = remaining
                }
                persist(remaining)
            }
        }
        lastBatchHadRejections = hadRejectionInBatch
        if (sent > 0 && !hadRejectionInBatch) {
            Snapshot.withMutableSnapshot {
                lastFlushError = ""
            }
        }
        Result.success(sent)
    }
}
