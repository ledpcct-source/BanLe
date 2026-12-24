package com.kitsoft.quanlysan.data.lan

import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.utils.KitStorage
import kotlinx.datetime.Clock
import kotlinx.serialization.builtins.ListSerializer

/**
 * Bộ nhớ đệm cục bộ trên điện thoại khi kết nối chế độ Máy quầy (MAY_QUAY).
 * Giúp điện thoại vẫn xem được sơ đồ bàn, thực đơn và ghi/sửa món tạm thời ngay cả khi rớt Wi-Fi,
 * tách biệt hoàn toàn với cơ sở dữ liệu SQLite độc lập của máy.
 */
object PosLanOfflineCache {
    private const val KEY_SANS = "POS_LAN_CACHE_SANS_V1"
    private const val KEY_MENUS = "POS_LAN_CACHE_MENUS_V1"
    private const val KEY_LICH_DAT = "POS_LAN_CACHE_LICHDAT_V1"
    private const val KEY_CHITIET_PREFIX = "POS_LAN_CACHE_CT_"
    private const val KEY_PAID_SUMMARY = "POS_LAN_CACHE_PAID_V1"

    fun saveSans(list: List<D_FOOD_BAN>) {
        runCatching {
            KitStorage.putString(KEY_SANS, PosJson.encodeToString(ListSerializer(D_FOOD_BANSerializer), list))
        }
    }

    fun loadSans(): List<D_FOOD_BAN> = runCatching {
        val raw = KitStorage.getString(KEY_SANS, "")
        if (raw.isBlank()) emptyList()
        else PosJson.decodeFromString(ListSerializer(D_FOOD_BANSerializer), raw)
    }.getOrDefault(emptyList())

    fun saveMenus(list: List<D_FOOD_MON>) {
        runCatching {
            KitStorage.putString(KEY_MENUS, PosJson.encodeToString(ListSerializer(D_FOOD_MONSerializer), list))
        }
    }

    fun loadMenus(): List<D_FOOD_MON> = runCatching {
        val raw = KitStorage.getString(KEY_MENUS, "")
        if (raw.isBlank()) emptyList()
        else PosJson.decodeFromString(ListSerializer(D_FOOD_MONSerializer), raw)
    }.getOrDefault(emptyList())

    fun saveLichDat(list: List<D_FOOD_HDON>) {
        runCatching {
            KitStorage.putString(KEY_LICH_DAT, PosJson.encodeToString(ListSerializer(D_FOOD_HDONSerializer), list))
        }
    }

    fun loadLichDat(): List<D_FOOD_HDON> = runCatching {
        val raw = KitStorage.getString(KEY_LICH_DAT, "")
        if (raw.isBlank()) emptyList()
        else PosJson.decodeFromString(ListSerializer(D_FOOD_HDONSerializer), raw)
    }.getOrDefault(emptyList())

    fun saveChiTiet(idBan: Long, resp: ChiTietSanResponse) {
        if (idBan <= 0L) return
        runCatching {
            KitStorage.putString("$KEY_CHITIET_PREFIX$idBan", PosJson.encodeToString(ChiTietSanResponseSerializer, resp))
        }
    }

    fun loadChiTiet(idBan: Long): ChiTietSanResponse? = runCatching {
        val raw = KitStorage.getString("$KEY_CHITIET_PREFIX$idBan", "")
        if (raw.isBlank()) null
        else PosJson.decodeFromString(ChiTietSanResponseSerializer, raw)
    }.getOrNull()

    fun clearChiTiet(idBan: Long) {
        if (idBan <= 0L) return
        KitStorage.putString("$KEY_CHITIET_PREFIX$idBan", "")
    }

    fun savePaidSummary(gio: Long, dv: Long, count: Int) {
        KitStorage.putString(KEY_PAID_SUMMARY, "$gio|$dv|$count")
    }

    fun loadPaidSummary(): Triple<Long, Long, Int> {
        val raw = KitStorage.getString(KEY_PAID_SUMMARY, "")
        val parts = raw.split("|")
        if (parts.size < 3) return Triple(0L, 0L, 0)
        return Triple(
            parts[0].toLongOrNull() ?: 0L,
            parts[1].toLongOrNull() ?: 0L,
            parts[2].toIntOrNull() ?: 0
        )
    }

    // ==================== CẬP NHẬT TẠM THỜI KHI MẤT MẠNG ====================

    fun applyOfflineMoSan(idBan: Long, tenKhach: String, sdt: String, gioBd: String): Long {
        val tempHdon = Clock.System.now().toEpochMilliseconds()
        val menus = loadMenus()
        var targetDefaultMon: D_FOOD_MON? = null
        val sans = loadSans().map { s ->
            if (s.idBan == idBan) {
                targetDefaultMon = s.resolveMonMacDinh(menus)
                val effGio = s.effectiveDonGiaGioHienTai(menus)
                val normalDefault = targetDefaultMon?.takeIf { !it.isTinhGio }
                s.copy(
                    tinhTrangStr = "DANG_THUE",
                    idHdonHienTai = if (s.idHdonHienTai > 0L) s.idHdonHienTai else tempHdon,
                    khachDangThue = tenKhach.ifBlank { "Khách lẻ" },
                    sdtKhach = sdt,
                    tgBatDau = gioBd.ifBlank { "Vừa mở" },
                    thoiGianDaChoi = "0h 01m",
                    soLuongMon = if (normalDefault != null) 1 else 0,
                    tongTienTamTinh = effGio + (normalDefault?.donGia ?: 0L)
                )
            } else s
        }
        saveSans(sans)
        val updatedSan = sans.firstOrNull { it.idBan == idBan }
        val effGio = updatedSan?.effectiveDonGiaGioHienTai(menus) ?: 0L
        val normalDefault = targetDefaultMon?.takeIf { !it.isTinhGio }
        val initItems = if (normalDefault != null) {
            listOf(
                D_FOOD_HDON_CTIET(
                    idHdct = tempHdon + 1L,
                    idHdon = updatedSan?.idHdonHienTai ?: tempHdon,
                    idFood = normalDefault.idFood,
                    tenFood = normalDefault.tenFood,
                    dviTinh = normalDefault.dviTinh,
                    donGia = normalDefault.donGia,
                    soLuong = 1.0,
                    thanhTienDb = normalDefault.donGia
                )
            )
        } else (loadChiTiet(idBan)?.chiTietMon ?: emptyList())
        val initDv = initItems.sumOf { it.thanhTien }
        saveChiTiet(
            idBan,
            ChiTietSanResponse(
                san = updatedSan,
                chiTietMon = initItems,
                tienGio = effGio,
                tienDichVu = initDv,
                tongTien = effGio + initDv
            )
        )
        return updatedSan?.idHdonHienTai ?: tempHdon
    }

    fun applyOfflineThemMon(
        idBan: Long,
        idHdon: Long,
        idFood: Long,
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        soLuong: Int,
        ghiChu: String
    ) {
        val cachedSan = loadSans().firstOrNull { it.idBan == idBan }
        if (cachedSan == null || cachedSan.tinhTrangStr != "DANG_THUE" || cachedSan.idHdonHienTai <= 0L) {
            val unitLabel = com.kitsoft.quanlysan.theme.ThemePreferences.tenDonViThuong
            throw IllegalStateException("${cachedSan?.tenBan ?: unitLabel} chưa mở! Không thể thêm món khi chưa mở $unitLabel.")
        }
        val current = loadChiTiet(idBan) ?: ChiTietSanResponse(san = cachedSan)
        val effectiveHdon = if (idHdon > 0L) idHdon else cachedSan.idHdonHienTai
        val list = current.chiTietMon.toMutableList()
        val idx = list.indexOfFirst { !it.isKhuyenMaiLine && it.idFood == idFood }
        if (idx >= 0) {
            val old = list[idx]
            val nextQty = old.soLuong + soLuong
            val nextGia = if (donGia >= 0L) donGia else old.donGia
            list[idx] = old.copy(soLuong = nextQty, donGia = nextGia, thanhTienDb = kotlin.math.round(nextQty * nextGia).toLong())
        } else {
            list.add(
                D_FOOD_HDON_CTIET(
                    idHdct = Clock.System.now().toEpochMilliseconds() + (idFood % 997),
                    idHdon = effectiveHdon,
                    idFood = idFood,
                    tenFood = tenFood,
                    dviTinh = dviTinh,
                    donGia = donGia,
                    soLuong = soLuong.toDouble(),
                    thanhTienDb = donGia * soLuong,
                    ghiChu = ghiChu
                )
            )
        }
        recalcAndSave(idBan, list)
    }

    fun applyOfflineThayDoiSoLuong(idBan: Long, idHdCt: Long, idFood: Long, delta: Int, newSoLuong: Double, donGia: Long = -1L) {
        val cachedSan = loadSans().firstOrNull { it.idBan == idBan }
        if (cachedSan == null || cachedSan.tinhTrangStr != "DANG_THUE" || cachedSan.idHdonHienTai <= 0L) return
        val current = loadChiTiet(idBan) ?: return
        val list = current.chiTietMon.mapNotNull { item ->
            val match = !item.isKhuyenMaiLine && ((idFood > 0L && item.idFood == idFood) || (idHdCt > 0L && item.idHdct == idHdCt))
            if (!match) item
            else {
                val targetQty = if (newSoLuong >= 0.0) newSoLuong else (item.soLuong + delta)
                val targetGia = if (donGia >= 0L) donGia else item.donGia
                if (targetQty <= 0.0) null
                else item.copy(soLuong = targetQty, donGia = targetGia, thanhTienDb = kotlin.math.round(targetQty * targetGia).toLong())
            }
        }
        recalcAndSave(idBan, list)
    }

    fun applyOfflineCapNhatGiaMon(idBan: Long, idHdCt: Long, idFood: Long, donGia: Long) {
        val cachedSan = loadSans().firstOrNull { it.idBan == idBan }
        if (cachedSan == null || cachedSan.tinhTrangStr != "DANG_THUE" || cachedSan.idHdonHienTai <= 0L) return
        val current = loadChiTiet(idBan) ?: return
        val cleanGia = donGia.coerceAtLeast(0L)
        val list = current.chiTietMon.map { item ->
            val match = !item.isKhuyenMaiLine && ((idFood > 0L && item.idFood == idFood) || (idHdCt > 0L && item.idHdct == idHdCt))
            if (!match) item
            else item.copy(donGia = cleanGia, thanhTienDb = kotlin.math.round(item.soLuong * cleanGia).toLong())
        }
        recalcAndSave(idBan, list)
    }

    fun applyOfflineXoaMon(idBan: Long, idHdCt: Long, idFood: Long) {
        val current = loadChiTiet(idBan) ?: return
        val list = current.chiTietMon.filterNot { item ->
            !item.isKhuyenMaiLine && ((idFood > 0L && item.idFood == idFood) || (idHdCt > 0L && item.idHdct == idHdCt))
        }
        recalcAndSave(idBan, list)
    }

    private fun recalcAndSave(idBan: Long, items: List<D_FOOD_HDON_CTIET>) {
        val sans = loadSans()
        val menus = loadMenus()
        val san = sans.firstOrNull { it.idBan == idBan }
        val tienDv = items.sumOf { it.thanhTien }
        val sumQty = items.sumOf { it.soLuong }.toInt()
        val tienGio = san?.effectiveDonGiaGioHienTai(menus) ?: 0L
        val updatedSans = sans.map { s ->
            if (s.idBan == idBan) {
                s.copy(
                    soLuongMon = sumQty,
                    tongTienTamTinh = (tienGio + tienDv).coerceAtLeast(0L)
                )
            } else s
        }
        saveSans(updatedSans)
        saveChiTiet(
            idBan,
            ChiTietSanResponse(
                san = updatedSans.firstOrNull { it.idBan == idBan },
                chiTietMon = items,
                tienGio = tienGio,
                tienDichVu = tienDv,
                tongTien = tienGio + tienDv
            )
        )
    }
}
