package com.kitsoft.quanlysan.config

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.KitStorage

/**
 * Chế độ vận hành của cửa hàng:
 *  - BAN_HANG_DON: Giao diện Bảng nhập liệu Hóa Đơn bán hàng thực tế (15+ dòng, không khung món bên trái, có Micro giọng nói nhập liệu & Tổng hợp)
 *  - CHI_BAN_HANG: Chỉ bán hàng để tính toán doanh thu • Hoàn toàn không quan tâm trong kho có gì (không trừ tồn, không khóa bán, ẩn mọi tính năng kho)
 *  - DON_GIAN: Bấm "Thu tiền" là vào doanh thu ngay, có đếm tồn cơ bản 1-1 (hết hàng vẫn cho bán), ẩn định lượng / bảo hành / HSD / NCC
 *  - CHUYEN_NGHIEP: Đầy đủ tính năng quản trị như hiện tại
 */
enum class CheDoVanHanh(val code: String, val title: String, val icon: String, val shortTitle: String, val description: String) {
    BAN_HANG_DON(
        "BAN_HANG_DON", "Bán hàng đơn (Phiếu Hóa Đơn)", "🧾", "Bán hàng đơn",
        "Bảng nhập liệu Hóa đơn thực tế (15+ dòng) • Micro giọng nói nhập liệu • In Hóa đơn & Tổng hợp doanh thu"
    ),
    CHI_BAN_HANG(
        "CHI_BAN_HANG", "Chỉ bán hàng (Tính doanh thu)", "💰", "Chỉ bán hàng",
        "Lên đơn -> Tính tiền (khách kiểm đơn) -> Thu tiền • Không quản lý kho, không trừ tồn, không hỏi giá vốn hay bảo hành"
    ),
    DON_GIAN(
        "DON_GIAN", "Chế độ Đơn giản", "🟢", "Đơn giản",
        "Giữ bước Tính tiền -> Thu tiền gọn nhẹ • Đếm tồn cơ bản 1-1 (hết tồn vẫn cho bán) • Không định lượng, không bảo hành"
    ),
    CHUYEN_NGHIEP(
        "CHUYEN_NGHIEP", "Chế độ Chuyên nghiệp", "🔵", "Chuyên nghiệp",
        "Tạm thu, chốt tính tiền, định lượng, kho XNT, lô / hạn dùng, nhà cung cấp & công nợ, bảo hành, bàn giao ca"
    );

    companion object {
        fun fromCode(code: String): CheDoVanHanh =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: CHUYEN_NGHIEP
    }
}

/**
 * Các tính năng có thể bật / tắt độc lập. Mỗi chế độ là 1 bộ giá trị mặc định (preset).
 */
enum class TinhNang(
    val code: String,
    val title: String,
    val description: String,
    val icon: String,
    val macDinhChiBanHang: Boolean,
    val macDinhDonGian: Boolean,
    val macDinhChuyenNghiep: Boolean
) {
    THU_TIEN_NHANH("THU_TIEN_NHANH", "Thu nhanh sau Tính tiền", "Sau khi đã bấm Tính tiền (báo khách), cho phép Thu tiền ngay không cần tích xác nhận phụ", "⚡", true, true, false),
    TAM_THU("TAM_THU", "Tạm thu / Đặt cọc", "Thu trước một phần tiền trên bàn / đơn đang mở", "💵", false, false, true),
    DINH_LUONG("DINH_LUONG", "Trừ kho theo định lượng", "Quán: trừ nguyên vật liệu theo công thức món khi thu tiền", "⚖️", false, false, true),
    DEM_TON("DEM_TON", "Đếm tồn theo mặt hàng", "Trừ tồn 1-1 theo mặt hàng đã bán, nhập thêm & kiểm kê đơn giản", "📦", false, true, true),
    CHAN_BAN_HET_HANG("CHAN_BAN_HET_HANG", "Chặn bán khi hết hàng", "Tắt: chỉ cảnh báo, vẫn cho bán (tồn có thể âm)", "⛔", false, false, true),
    KHO_NANG_CAO("KHO_NANG_CAO", "Kho nâng cao", "Phiếu nhập nhiều dòng, lô & hạn sử dụng, nhà cung cấp & công nợ, báo cáo XNT", "🏭", false, false, true),
    BAO_HANH("BAO_HANH", "Bảo hành sản phẩm", "Thiết lập thời hạn bảo hành & tra cứu bảo hành theo hóa đơn", "🛡️", false, false, true),
    MA_VACH("MA_VACH", "Mã vạch / Quét mã", "Gán mã vạch cho mặt hàng, quét Camera hoặc súng quét USB khi bán & nhập", "🔖", false, false, false),
    DAT_TRUOC("DAT_TRUOC", "Đặt trước / Lịch hẹn", "Đặt bàn / sân trước theo giờ hẹn", "📅", false, false, true),
    SO_THU_BAN_GIAO("SO_THU_BAN_GIAO", "Sổ thu & Bàn giao ca", "Theo dõi tiền từng nhân viên đã thu và xác nhận bàn giao tiền mặt", "🤝", false, false, true),
    BAO_CAO_NANG_CAO("BAO_CAO_NANG_CAO", "Báo cáo nâng cao", "Lãi gộp, giá vốn, phân tích chi tiết", "📊", false, false, true);

    fun macDinh(mode: CheDoVanHanh): Boolean = when (mode) {
        CheDoVanHanh.BAN_HANG_DON, CheDoVanHanh.CHI_BAN_HANG -> macDinhChiBanHang
        CheDoVanHanh.DON_GIAN -> macDinhDonGian
        CheDoVanHanh.CHUYEN_NGHIEP -> macDinhChuyenNghiep
    }

    companion object {
        fun fromCode(code: String): TinhNang? = entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) }
    }
}

/**
 * Cấu hình Chế độ vận hành dùng chung toàn ứng dụng.
 * Trên Máy quầy / SQLite cục bộ: là nguồn sự thật (lưu KitStorage) và được kiểm tra khi ghi dữ liệu.
 * Trên Điện thoại nối Máy quầy: nhận cấu hình từ máy chủ (không tự đổi được).
 */
object OperatingMode {
    /**
     * Tự động đồng bộ theo biến `AppConfig.IS_PRODUCTION_BUILD` (`AppConfig.IS_PRODUCTION_MODE`):
     * - Khi `true` (Build Production): Khóa cố định chỉ cho dùng chế độ cực đơn giản "Bán hàng đơn (Phiếu Hóa Đơn)" (`BAN_HANG_DON`),
     *   không hiển thị hộp thoại hỏi chế độ lần đầu và không cho phép chuyển sang chế độ khác.
     * - Khi `false` (Build Test): Mở đầy đủ cả 4 chế độ vận hành để chọn và test.
     */
    val LOCK_PUBLIC_SINGLE_INVOICE_MODE: Boolean
        get() = AppConfig.IS_PRODUCTION_MODE

    private const val KEY_MODE = "APP_OPERATING_MODE_V1"
    private const val KEY_FLAGS = "APP_OPERATING_FLAGS_V1"
    private const val KEY_CHOSEN = "APP_OPERATING_MODE_USER_CHOSEN_V2"

    var cheDo by mutableStateOf(CheDoVanHanh.BAN_HANG_DON)
        private set
    var flags by mutableStateOf(presetFlags(CheDoVanHanh.BAN_HANG_DON))
        private set
    /** Đã chọn chế độ lần đầu chưa (để hiện hộp thoại hỏi khi mở máy mới) */
    var daChonCheDo by mutableStateOf(true)
        private set

    init {
        loadFromStorage()
    }

    fun presetFlags(mode: CheDoVanHanh): Map<TinhNang, Boolean> = TinhNang.entries.associateWith { it.macDinh(mode) }

    fun isOn(f: TinhNang): Boolean = flags[f] ?: f.macDinh(cheDo)

    val isSingleOrderMode: Boolean get() = cheDo == CheDoVanHanh.CHI_BAN_HANG || cheDo == CheDoVanHanh.BAN_HANG_DON
    val isSimple: Boolean get() = cheDo == CheDoVanHanh.DON_GIAN || isSingleOrderMode
    val isRevenueOnly: Boolean get() = !hienKho

    // ---- Truy cập nhanh ----
    val thuTienNhanh: Boolean get() = isOn(TinhNang.THU_TIEN_NHANH)
    val tamThu: Boolean get() = isOn(TinhNang.TAM_THU)
    val dinhLuong: Boolean get() = isOn(TinhNang.DINH_LUONG)
    val demTon: Boolean get() = isOn(TinhNang.DEM_TON)
    val chanBanHetHang: Boolean get() = isOn(TinhNang.CHAN_BAN_HET_HANG)
    val khoNangCao: Boolean get() = isOn(TinhNang.KHO_NANG_CAO)
    val baoHanh: Boolean get() = isOn(TinhNang.BAO_HANH)
    val maVach: Boolean get() = isOn(TinhNang.MA_VACH) && com.kitsoft.quanlysan.theme.ThemePreferences.enableBarcodeOrderInput
    val giongNoi: Boolean get() = com.kitsoft.quanlysan.theme.ThemePreferences.enableVoiceOrderInput
    val datTruoc: Boolean get() = isOn(TinhNang.DAT_TRUOC)
    val soThuBanGiao: Boolean get() = isOn(TinhNang.SO_THU_BAN_GIAO)
    val baoCaoNangCao: Boolean get() = isOn(TinhNang.BAO_CAO_NANG_CAO)

    /** Có hiển thị khu vực Kho không (Quán: định lượng hoặc đếm tồn; Shop: đếm tồn) */
    val hienKho: Boolean get() = dinhLuong || demTon || khoNangCao

    data class ModeSnapshot(
        val cheDo: CheDoVanHanh,
        val flags: Map<TinhNang, Boolean>,
        val daChonCheDo: Boolean
    )

    fun captureSnapshot(): ModeSnapshot = ModeSnapshot(
        cheDo = cheDo,
        flags = flags.toMap(),
        daChonCheDo = daChonCheDo
    )

    fun buildPresetSnapshot(mode: CheDoVanHanh): ModeSnapshot = ModeSnapshot(
        cheDo = mode,
        flags = presetFlags(mode),
        daChonCheDo = true
    )

    /** Cập nhật đồng bộ trạng thái Compose trong 1 Snapshot duy nhất để tránh recompose trung gian gây đơ UI */
    fun applySnapshotInMemory(snap: ModeSnapshot) {
        Snapshot.withMutableSnapshot {
            cheDo = snap.cheDo
            flags = snap.flags
            daChonCheDo = snap.daChonCheDo
        }
    }

    /** Lưu bền vững cấu hình ra bộ nhớ thiết bị (có thể gọi trên luồng nền để không chặn Main Thread) */
    fun persistSnapshot(snap: ModeSnapshot = captureSnapshot()) {
        val encodedFlags = TinhNang.entries.joinToString(",") {
            "${it.code}=${if (snap.flags[it] ?: it.macDinh(snap.cheDo)) 1 else 0}"
        }
        KitStorage.putString(KEY_MODE, snap.cheDo.code)
        KitStorage.putString(KEY_FLAGS, encodedFlags)
        KitStorage.putBoolean(KEY_CHOSEN, snap.daChonCheDo)
    }

    /** Số tính năng đang khác preset của chế độ hiện tại */
    val soTuyChinh: Int get() = TinhNang.entries.count { isOn(it) != it.macDinh(cheDo) }

    fun encodeFlags(map: Map<TinhNang, Boolean> = flags): String =
        TinhNang.entries.joinToString(",") { "${it.code}=${if (map[it] ?: it.macDinh(cheDo)) 1 else 0}" }

    fun decodeFlags(raw: String, mode: CheDoVanHanh): Map<TinhNang, Boolean> {
        val result = presetFlags(mode).toMutableMap()
        raw.split(",").forEach { pair ->
            val parts = pair.split("=")
            if (parts.size == 2) {
                val f = TinhNang.fromCode(parts[0]) ?: return@forEach
                result[f] = parts[1].trim() == "1"
            }
        }
        return result
    }

    private fun persistSafe(snap: ModeSnapshot) {
        runCatching {
            persistSnapshot(snap)
        }.onFailure { err ->
            AppDiagnosticLogger.error("OPERATING_MODE", "Lỗi lưu cấu hình chế độ vận hành xuống bộ nhớ", err)
        }
    }

    /** Chọn chế độ và áp nguyên bộ tính năng mặc định của chế độ đó */
    fun applyPreset(mode: CheDoVanHanh) {
        val targetMode = if (LOCK_PUBLIC_SINGLE_INVOICE_MODE) CheDoVanHanh.BAN_HANG_DON else mode
        val snap = buildPresetSnapshot(targetMode)
        applySnapshotInMemory(snap)
        persistSafe(snap)
        com.kitsoft.quanlysan.theme.ThemePreferences.saveBarcodeOrderInput(snap.flags[TinhNang.MA_VACH] == true)
    }

    /** Bật / tắt riêng 1 tính năng (giữ nguyên chế độ nền) */
    fun setFlag(f: TinhNang, on: Boolean) {
        if (f == TinhNang.MA_VACH) {
            com.kitsoft.quanlysan.theme.ThemePreferences.saveBarcodeOrderInput(on)
        }
        val updatedFlags = flags.toMutableMap().apply { put(f, on) }
        val snap = ModeSnapshot(cheDo = cheDo, flags = updatedFlags, daChonCheDo = true)
        applySnapshotInMemory(snap)
        persistSafe(snap)
    }

    fun markChosen() {
        val snap = ModeSnapshot(cheDo = cheDo, flags = flags.toMap(), daChonCheDo = true)
        applySnapshotInMemory(snap)
        persistSafe(snap)
    }

    /** Áp cấu hình nhận từ Máy quầy (điện thoại Máy con đi theo chế độ vận hành của Máy chủ) */
    fun applyFromServer(modeCode: String, flagsRaw: String) {
        if (LOCK_PUBLIC_SINGLE_INVOICE_MODE && AppConfig.serverType != ServerType.MAY_QUAY) {
            val snap = buildPresetSnapshot(CheDoVanHanh.BAN_HANG_DON)
            applySnapshotInMemory(snap)
            persistSafe(snap)
            com.kitsoft.quanlysan.theme.ThemePreferences.saveBarcodeOrderInput(snap.flags[TinhNang.MA_VACH] == true)
            return
        }
        if (modeCode.isBlank()) return
        val mode = CheDoVanHanh.fromCode(modeCode)
        val resolvedFlags = if (flagsRaw.isBlank()) presetFlags(mode) else decodeFlags(flagsRaw, mode)
        val snap = ModeSnapshot(cheDo = mode, flags = resolvedFlags, daChonCheDo = true)
        applySnapshotInMemory(snap)
        persistSafe(snap)
        com.kitsoft.quanlysan.theme.ThemePreferences.saveBarcodeOrderInput(resolvedFlags[TinhNang.MA_VACH] == true)
    }

    fun loadFromStorage() {
        runCatching {
            if (LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
                val fixedMode = CheDoVanHanh.BAN_HANG_DON
                val rawFlags = KitStorage.getString(KEY_FLAGS, "")
                val loadedFlags = if (rawFlags.isNotBlank()) decodeFlags(rawFlags, fixedMode) else presetFlags(fixedMode)
                val snap = ModeSnapshot(cheDo = fixedMode, flags = loadedFlags, daChonCheDo = true)
                applySnapshotInMemory(snap)
                return@runCatching
            }
            val savedMode = KitStorage.getString(KEY_MODE, "")
            val mode = if (savedMode.isNotBlank()) CheDoVanHanh.fromCode(savedMode) else CheDoVanHanh.BAN_HANG_DON
            val rawFlags = KitStorage.getString(KEY_FLAGS, "")
            val loadedFlags = if (rawFlags.isNotBlank()) decodeFlags(rawFlags, mode) else presetFlags(mode)
            val chosen = KitStorage.getBoolean(KEY_CHOSEN, false)
            applySnapshotInMemory(ModeSnapshot(cheDo = mode, flags = loadedFlags, daChonCheDo = chosen))
        }.onFailure { err ->
            AppDiagnosticLogger.error("OPERATING_MODE", "Lỗi nạp cấu hình chế độ vận hành khi khởi động", err)
        }
    }
}
