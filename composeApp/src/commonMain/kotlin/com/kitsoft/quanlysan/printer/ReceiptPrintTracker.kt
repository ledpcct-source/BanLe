package com.kitsoft.quanlysan.printer

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.PosJson
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.HoaDonPrintLogRow
import com.kitsoft.quanlysan.utils.KitLog
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Điều phối ghi nhận lịch sử in theo ID_HDON và gắn nhãn "Liên 1", "Liên 2"... (theo STT in)
 * dùng chung cho mọi luồng in trên Desktop, Android và iOS.
 */
object ReceiptPrintTracker {

    /**
     * Ghi nhận lượt in cho `copies` phiếu và trả về danh sách `ReceiptData` đã gắn `sttIn` + `lienText`.
     * Nếu bản gốc `receipt` đã được gắn `sttIn > 0` từ tầng gọi ngoài, không ghi trùng thêm lần nữa.
     */
    suspend fun prepareCopiesAndLog(
        receipt: ReceiptData,
        copies: Int,
        hinhThucIn: String,
        targetLabel: String = ""
    ): List<ReceiptData> {
        val safeCopies = copies.coerceIn(1, 10)
        if (receipt.sttIn > 0) {
            return if (safeCopies <= 1) {
                listOf(receipt)
            } else {
                (0 until safeCopies).map { idx ->
                    val stt = receipt.sttIn + idx
                    receipt.copy(sttIn = stt, lienText = if (receipt.lienText.isNotBlank() && idx == 0) receipt.lienText else "Liên $stt")
                }
            }
        }

        val loaiPhieu = if (receipt.daThuTien) "THANH_TOAN" else "TAM_TINH"
        val cleanFormat = hinhThucIn.trim().ifBlank { receipt.paperFormatCode.ifBlank { "POS" } }
        val banLabel = targetLabel.trim().ifBlank { receipt.tenSan.trim() }
        val currentUser = SessionManager.currentUser
        val actorUsername = currentUser?.tenDangNhap.orEmpty()
        val actorName = receipt.thuNgan.trim().ifBlank { currentUser?.tenNhanVien.orEmpty() }

        val logs: List<HoaDonPrintLogRow> = runCatching {
            when (AppConfig.serverType) {
                ServerType.SQLITE_LOCAL -> {
                    LocalSqliteService.recordHoaDonPrintBatch(
                        idHdon = receipt.idHdon,
                        idBan = receipt.idBan,
                        copies = safeCopies,
                        loaiPhieu = loaiPhieu,
                        hinhThucIn = cleanFormat,
                        soBanMayIn = banLabel,
                        actorUsername = actorUsername,
                        actorName = actorName
                    )
                }
                ServerType.MAY_QUAY -> {
                    val elem = PosLanClient.call(
                        method = "recordHoaDonPrintBatch",
                        args = buildJsonObject {
                            put("idHdon", receipt.idHdon)
                            put("idBan", receipt.idBan)
                            put("copies", safeCopies)
                            put("loaiPhieu", loaiPhieu)
                            put("hinhThucIn", cleanFormat)
                            put("soBanMayIn", banLabel)
                            put("actorUsername", actorUsername)
                            put("actorName", actorName)
                        }
                    )
                    PosJson.decodeFromString(
                        ListSerializer(HoaDonPrintLogRow.serializer()),
                        elem.toString()
                    )
                }
                else -> emptyList()
            }
        }.onFailure { err ->
            KitLog.e("ReceiptPrintTracker", "Lỗi ghi lịch sử in hóa đơn #${receipt.idHdon}: ${err.message}", err)
        }.getOrDefault(emptyList())

        if (logs.size == safeCopies) {
            return logs.map { row ->
                receipt.copy(
                    sttIn = row.sttIn,
                    lienText = row.lienLabel
                )
            }
        }

        return (1..safeCopies).map { idx ->
            receipt.copy(
                sttIn = idx,
                lienText = if (safeCopies > 1) "Liên $idx" else ""
            )
        }
    }
}
