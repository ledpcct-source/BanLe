package com.kitsoft.quanlysan.model

import kotlinx.datetime.Clock
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.math.roundToLong

fun JsonElement?.asLong(default: Long = 0L): Long {
    val prim = this?.jsonPrimitive ?: return default
    return prim.longOrNull
        ?: prim.doubleOrNull?.toLong()
        ?: prim.contentOrNull?.toDoubleOrNull()?.toLong()
        ?: default
}

fun JsonElement?.asDouble(default: Double = 0.0): Double {
    val prim = this?.jsonPrimitive ?: return default
    return prim.doubleOrNull
        ?: prim.contentOrNull?.toDoubleOrNull()
        ?: default
}

fun JsonElement?.asInt(default: Int = 0): Int {
    val prim = this?.jsonPrimitive ?: return default
    return prim.intOrNull
        ?: prim.doubleOrNull?.toInt()
        ?: prim.contentOrNull?.toDoubleOrNull()?.toInt()
        ?: default
}

fun JsonElement?.asString(default: String = ""): String {
    val prim = this?.jsonPrimitive ?: return default
    return prim.contentOrNull ?: default
}

/**
 * Hiển thị số lượng: nếu kết thúc bằng .0 thì hiển thị số nguyên, ngược lại hiển thị số thập phân
 */
fun formatQuantity(soLuong: Double): String {
    return if (soLuong % 1.0 == 0.0) {
        "${soLuong.toLong()}"
    } else {
        val s = soLuong.toString()
        if (s.endsWith(".0")) s.substringBefore(".0") else s
    }
}

enum class LoaiSan(val code: String, val tenHienThi: String, val icon: String, val donGiaDefault: Long) {
    TAT_CA("TAT_CA", "Tất cả danh mục", "🏟️", 0),
    SHOP_BAN_LE("SHOP_BAN_LE", "Quầy / Đơn bán hàng", "🛍️", 0),
    CAFE("CAFE", "Bàn Cà phê / Giải khát", "☕", 0),
    QUAN_AN("QUAN_AN", "Bàn Quán ăn / Nhà hàng", "🍽️", 0),
    CAU_LONG("CAU_LONG", "Cầu lông", "🏸", 80000),
    PICKLEBALL("PICKLEBALL", "Pickleball", "🏓", 120000),
    BONG_DA("BONG_DA", "Bóng đá mini", "⚽", 250000),
    TENNIS("TENNIS", "Quần vợt / Tennis", "🎾", 180000),
    BONG_BAN("BONG_BAN", "Bóng bàn", "🏓", 60000),
    BONG_RO("BONG_RO", "Bóng rổ", "🏀", 150000),
    BOI_LOI("BOI_LOI", "Bơi lội", "🏊", 50000),
    GYM_FITNESS("GYM_FITNESS", "Gym & Fitness", "🏋️", 70000),
    BIDA("BIDA", "Bida / Billiards", "🎱", 60000);

    companion object {
        fun fromCode(code: String): LoaiSan = entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: CAU_LONG
    }
}

enum class TinhTrangSan(val code: String, val ten: String, val badgeColorHex: Long) {
    TRONG("TRONG", "TRỐNG", 0xFF64748B),
    DANG_THUE("DANG_THUE", "ĐANG CHƠI", 0xFF10B981),
    DAT_TRUOC("DAT_TRUOC", "ĐẶT TRƯỚC", 0xFFF59E0B),
    BAO_TRI("BAO_TRI", "BẢO TRÌ", 0xFFEF4444)
}

/**
 * Model Danh Mục Sân Thể Thao / Bàn (Đồng bộ tên class D_FOOD_BAN với máy chủ)
 */
@Serializable(with = D_FOOD_BANSerializer::class)
data class D_FOOD_BAN(
    @SerialName("id_BAN") val idBan: Long = 0,
    @SerialName("ten_BAN") val tenBan: String = "",
    @SerialName("loai_SAN") val loaiSanStr: String = "BONG_DA",
    @SerialName("don_GIA_GIO") val donGiaGio: Long = 0,
    @SerialName("tinh_TRANG") val tinhTrangStr: String = "TRONG",
    @SerialName("id_HDON_HIEN_TAI") val idHdonHienTai: Long = 0,
    @SerialName("khach_DANG_THUE") val khachDangThue: String = "",
    @SerialName("sdt_KHACH_HIEN_TAI") val sdtKhach: String = "",
    @SerialName("tg_BAT_DAU_HIEN_TAI") val tgBatDau: String = "",
    @SerialName("thoi_GIAN_DA_CHOI") val thoiGianDaChoi: String = "",
    @SerialName("so_LUONG_MON") val soLuongMon: Int = 0,
    @SerialName("tong_TIEN_TAM_TINH") val tongTienTamTinh: Long = 0,
    @SerialName("ten_KVUC") val tenKvuc: String = "",
    @SerialName("id_MON_MDINH") val idMonMdinh: Long = 0L,
    @SerialName("ten_MON_MDINH") val monMacDinh: String = "",
    @SerialName("is_MANGVE") val isMangVe: Int = 0,
    @SerialName("stt") val stt: Int = 0,
    @SerialName("kich_THUOC") val kichThuoc: String = "",
    @SerialName("so_CHO") val soCho: Int = 4,
    @SerialName("vi_TRI") val viTri: String = "",
    @SerialName("ghi_CHU") val ghiChu: String = "",
    val daTamThu: Long = 0,
    val daChotTinhTien: Int = 0
) {
    // Thuộc tính chuẩn máy chủ (UPPERCASE)
    val ID_BAN: Long get() = idBan
    val TEN_BAN: String get() = tenBan
    val LOAI_SAN: String get() = loaiSanStr
    val DON_GIA_GIO: Long get() = donGiaGio
    val TINH_TRANG: String get() = tinhTrangStr
    val ID_HDON_HIEN_TAI: Long get() = idHdonHienTai
    val KHACH_DANG_THUE: String get() = khachDangThue
    val SDT_KHACH_HIEN_TAI: String get() = sdtKhach
    val TG_BAT_DAU_HIEN_TAI: String get() = tgBatDau
    val THOI_GIAN_DA_CHOI: String get() = thoiGianDaChoi
    val SO_LUONG_MON: Int get() = soLuongMon
    val TONG_TIEN_TAM_TINH: Long get() = tongTienTamTinh
    val TEN_KVUC: String get() = tenKvuc
    val ID_MON_MDINH: Long get() = idMonMdinh
    val TEN_MON_MDINH: String get() = monMacDinh
    val IS_MANGVE: Int get() = isMangVe
    val STT: Int get() = stt
    val KICH_THUOC: String get() = kichThuoc
    val SO_CHO: Int get() = soCho
    val VI_TRI: String get() = viTri
    val GHI_CHU: String get() = ghiChu

    val loaiSan: LoaiSan get() = LoaiSan.fromCode(loaiSanStr)
    val tinhTrang: TinhTrangSan get() = when (tinhTrangStr) {
        "DANG_THUE" -> TinhTrangSan.DANG_THUE
        "DAT_TRUOC" -> TinhTrangSan.DAT_TRUOC
        "BAO_TRI" -> TinhTrangSan.BAO_TRI
        else -> TinhTrangSan.TRONG
    }

    /**
     * Tra cứu món mặc định đã gán cho bàn/sân (ưu tiên theo idMonMdinh, fallback theo tên món)
     */
    fun resolveMonMacDinh(menuList: List<D_FOOD_MON>): D_FOOD_MON? {
        if (idMonMdinh > 0L) {
            menuList.firstOrNull { it.idFood == idMonMdinh }?.let { return it }
        }
        val cleanName = monMacDinh.trim()
        if (cleanName.isNotEmpty()) {
            return menuList.firstOrNull { it.tenFood.trim().equals(cleanName, ignoreCase = true) }
        }
        return null
    }

    /**
     * Kiểm tra bàn/sân có đang ưu tiên tính giờ theo món mặc định (món có tính giờ theo ca) không
     */
    fun hasHourlyDefaultMon(menuList: List<D_FOOD_MON>): Boolean =
        resolveMonMacDinh(menuList)?.isTinhGio == true

    /**
     * Bàn/sân có tính tiền theo giờ (theo món mặc định tính giờ theo ca hoặc đơn giá giờ cố định của bàn)
     */
    fun isBanTinhGio(menuList: List<D_FOOD_MON>): Boolean =
        hasHourlyDefaultMon(menuList) || donGiaGio > 0L

    /**
     * Đơn giá giờ hiệu lực tại thời điểm hiện tại (ưu tiên món mặc định tính giờ theo ca nếu có)
     */
    fun effectiveDonGiaGioHienTai(menuList: List<D_FOOD_MON>): Long {
        val defaultMon = resolveMonMacDinh(menuList)
        if (defaultMon != null && defaultMon.isTinhGio) {
            return defaultMon.donGiaGioHienTai()
        }
        return donGiaGio
    }
}

object D_FOOD_BANSerializer : KSerializer<D_FOOD_BAN> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("D_FOOD_BAN")

    override fun deserialize(decoder: Decoder): D_FOOD_BAN {
        val jsonInput = decoder as? JsonDecoder ?: return D_FOOD_BAN()
        val jo = jsonInput.decodeJsonElement().jsonObject

        fun findLong(vararg keys: String): Long {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asLong()
            }
            return 0L
        }

        fun findInt(vararg keys: String): Int {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asInt()
            }
            return 0
        }

        fun findString(vararg keys: String, default: String = ""): String {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asString(default)
            }
            return default
        }

        return D_FOOD_BAN(
            idBan = findLong("ID_BAN", "id_BAN", "idBan", "id_ban"),
            tenBan = findString("TEN_BAN", "ten_BAN", "tenBan", "ten_ban"),
            loaiSanStr = findString("LOAI_SAN", "loai_SAN", "loaiSan", default = "BONG_DA"),
            donGiaGio = findLong("DON_GIA_GIO", "don_GIA_GIO", "donGiaGio", "don_gia_gio"),
            tinhTrangStr = findString("TINH_TRANG", "tinh_TRANG", "tinhTrang", default = "TRONG"),
            idHdonHienTai = findLong("ID_HDON_HIEN_TAI", "id_HDON_HIEN_TAI", "idHdonHienTai", "id_hdon_hien_tai"),
            khachDangThue = findString("KHACH_DANG_THUE", "khach_DANG_THUE", "khachDangThue", "khach_dang_thue"),
            sdtKhach = findString("SDT_KHACH_HIEN_TAI", "sdt_KHACH_HIEN_TAI", "sdtKhach", "sdt_khach_hien_tai"),
            tgBatDau = findString("TG_BAT_DAU_HIEN_TAI", "tg_BAT_DAU_HIEN_TAI", "tgBatDau", "tg_bat_dau_hien_tai"),
            thoiGianDaChoi = findString("THOI_GIAN_DA_CHOI", "thoi_GIAN_DA_CHOI", "thoiGianDaChoi", "thoi_gian_da_choi"),
            soLuongMon = findInt("SO_LUONG_MON", "so_LUONG_MON", "soLuongMon", "so_luong_mon"),
            tongTienTamTinh = findLong("TONG_TIEN_TAM_TINH", "tong_TIEN_TAM_TINH", "tongTienTamTinh", "tong_tien_tam_tinh"),
            tenKvuc = findString("TEN_KVUC", "ten_KVUC", "tenKvuc", "ten_kvuc"),
            idMonMdinh = findLong("ID_MON_MDINH", "id_MON_MDINH", "idMonMdinh", "id_mon_mdinh"),
            monMacDinh = findString("TEN_MON_MDINH", "ten_MON_MDINH", "monMacDinh", "ten_mon_mdinh", "tenMonMdinh"),
            isMangVe = findInt("IS_MANGVE", "is_MANGVE", "isMangVe", "is_mangve"),
            stt = findInt("STT", "stt"),
            kichThuoc = findString("KICH_THUOC", "kich_THUOC", "kichThuoc", "kich_thuoc"),
            soCho = findInt("SO_CHO", "so_CHO", "soCho", "so_cho").let { if (it == 0) 4 else it },
            viTri = findString("VI_TRI", "vi_TRI", "viTri", "vi_tri"),
            ghiChu = findString("GHI_CHU", "ghi_CHU", "ghiChu", "ghi_chu"),
            daTamThu = findLong("daTamThu", "DA_TAM_THU", "da_tam_thu"),
            daChotTinhTien = findInt("daChotTinhTien", "DA_CHOT_TINH_TIEN", "da_chot_tinh_tien")
        )
    }

    override fun serialize(encoder: Encoder, value: D_FOOD_BAN) {
        val jsonOutput = encoder as? JsonEncoder ?: return
        val jo = buildJsonObject {
            put("id_BAN", value.idBan)
            put("ID_BAN", value.idBan)
            put("idBan", value.idBan)
            put("ten_BAN", value.tenBan)
            put("tenBan", value.tenBan)
            put("loai_SAN", value.loaiSanStr)
            put("loaiSan", value.loaiSanStr)
            put("don_GIA_GIO", value.donGiaGio)
            put("donGiaGio", value.donGiaGio)
            put("tinh_TRANG", value.tinhTrangStr)
            put("tinhTrang", value.tinhTrangStr)
            put("id_HDON_HIEN_TAI", value.idHdonHienTai)
            put("idHdonHienTai", value.idHdonHienTai)
            put("khach_DANG_THUE", value.khachDangThue)
            put("khachDangThue", value.khachDangThue)
            put("sdt_KHACH_HIEN_TAI", value.sdtKhach)
            put("sdtKhach", value.sdtKhach)
            put("tg_BAT_DAU_HIEN_TAI", value.tgBatDau)
            put("tgBatDau", value.tgBatDau)
            put("thoi_GIAN_DA_CHOI", value.thoiGianDaChoi)
            put("thoiGianDaChoi", value.thoiGianDaChoi)
            put("so_LUONG_MON", value.soLuongMon)
            put("soLuongMon", value.soLuongMon)
            put("tong_TIEN_TAM_TINH", value.tongTienTamTinh)
            put("tongTienTamTinh", value.tongTienTamTinh)
            put("ten_KVUC", value.tenKvuc)
            put("tenKvuc", value.tenKvuc)
            put("id_MON_MDINH", value.idMonMdinh)
            put("idMonMdinh", value.idMonMdinh)
            put("ten_MON_MDINH", value.monMacDinh)
            put("tenMonMdinh", value.monMacDinh)
            put("monMacDinh", value.monMacDinh)
            put("is_MANGVE", value.isMangVe)
            put("IS_MANGVE", value.isMangVe)
            put("isMangVe", value.isMangVe)
            put("stt", value.stt)
            put("STT", value.stt)
            put("kichThuoc", value.kichThuoc)
            put("soCho", value.soCho)
            put("viTri", value.viTri)
            put("ghiChu", value.ghiChu)
            put("daTamThu", value.daTamThu)
            put("daChotTinhTien", value.daChotTinhTien)
        }
        jsonOutput.encodeJsonElement(jo)
    }
}

/**
 * Khung giờ / Ca tính tiền cho món dịch vụ tính theo giờ (VD: Ca sáng 06:00-17:00, Ca tối 17:00-22:00)
 */
@Serializable
data class D_FOOD_MON_CA(
    val idCa: Long = 0L,
    val idFood: Long = 0L,
    val tenCa: String = "",
    val gioBatDau: String = "06:00",
    val gioKetThuc: String = "17:00",
    val donGiaGio: Long = 0L,
    val thuApDung: String = "ALL" // "ALL" hoặc "2,3,4,5,6", "7,CN"
) {
    fun matchesMinuteOfDay(minuteOfDay: Int, thuCode: String): Boolean {
        val startMin = parseHHmmToMinuteOfDay(gioBatDau, isEnd = false) ?: return false
        val endMin = parseHHmmToMinuteOfDay(gioKetThuc, isEnd = true) ?: return false
        val m = ((minuteOfDay % 1440) + 1440) % 1440
        val effectiveThu = if (startMin > endMin && m < endMin) {
            // Phút sau nửa đêm của ca qua đêm (VD: 02:00 T7 thuộc ca 22:00-06:00 T6) -> xét theo Thứ của ngày hôm trước
            advanceDayOfWeekKmCode(thuCode, 6)
        } else {
            thuCode
        }
        val rawThu = thuApDung.trim().uppercase()
        if (rawThu.isNotEmpty() && rawThu != "ALL") {
            val allowed = rawThu.split(",").map {
                val t = it.trim()
                if (t == "8" || t == "1") "CN" else t
            }.toSet()
            if (effectiveThu !in allowed) return false
        }
        return when {
            startMin == endMin -> true
            startMin < endMin -> m in startMin until endMin
            else -> m >= startMin || m < endMin // Ca qua đêm (VD: 22:00 -> 06:00)
        }
    }

    val moTaKhungGio: String
        get() = buildString {
            if (tenCa.isNotBlank()) append("$tenCa (")
            append("$gioBatDau-$gioKetThuc")
            if (tenCa.isNotBlank()) append(")")
        }
}

fun parseHHmmToMinuteOfDay(hhmm: String, isEnd: Boolean = false): Int? {
    val clean = hhmm.trim()
    if (clean == "24:00" || (isEnd && clean == "23:59")) return 1440
    val parts = clean.split(":")
    if (parts.size < 2) return null
    val h = parts[0].trim().toIntOrNull() ?: return null
    val m = parts[1].trim().take(2).toIntOrNull() ?: return null
    if (h !in 0..24 || m !in 0..59) return null
    if (h == 24) return if (m == 0) 1440 else null
    return h * 60 + m
}

fun advanceDayOfWeekKmCode(startCode: String, dayOffset: Int): String {
    if (dayOffset <= 0) return startCode
    val cycle = listOf("2", "3", "4", "5", "6", "7", "CN")
    val idx = cycle.indexOf(startCode.uppercase()).let { if (it < 0) 0 else it }
    return cycle[(idx + (dayOffset % 7)) % 7]
}

/**
 * Tính tiền giờ theo từng phút thực tế (kể cả dưới 60 phút, VD: 60.000đ/h -> 1 phút = 1.000đ).
 * Tự động bóc tách từng phút khi thời gian chơi vắt qua nhiều ca (VD: 16:30 -> 18:00 = 30p Ca sáng + 60p Ca tối).
 */
fun computeHourlyFeeByMinutes(donGiaGio: Long, elapsedMinutes: Long): Long {
    if (donGiaGio <= 0L) return 0L
    val billedMinutes = elapsedMinutes.coerceAtLeast(1L)
    if (billedMinutes == 60L) return donGiaGio
    val raw = ((donGiaGio * billedMinutes) + 30L) / 60L
    return ((raw + 500L) / 1000L) * 1000L
}

fun computeShiftHourlyBilling(
    mon: D_FOOD_MON,
    startMinuteOfDay: Int,
    elapsedMinutes: Long,
    startThuCode: String = currentDayOfWeekKmCode()
): Pair<Long, String> {
    val billedMinutes = elapsedMinutes.coerceAtLeast(1L)
    if (mon.danhSachCa.isEmpty()) {
        val baseRate = mon.donGia.coerceAtLeast(0L)
        if (baseRate <= 0L) return 0L to "${mon.tenFood} (0 đ/h)"
        return computeHourlyFeeByMinutes(baseRate, billedMinutes) to mon.tenFood
    }

    data class ShiftBucket(val label: String, val rate: Long, var minutes: Long)
    val buckets = linkedMapOf<String, ShiftBucket>()
    var totalNumerator = 0L // Đơn vị: VND * phút (chia 60 ở cuối để tránh sai số số thực)

    val minutesPerWeek = 7L * 1440L
    val fullWeeks = billedMinutes / minutesPerWeek
    val remMinutes = billedMinutes % minutesPerWeek

    if (fullWeeks > 0L) {
        val weekBuckets = linkedMapOf<String, ShiftBucket>()
        var weekNumerator = 0L
        for (offset in 0L until minutesPerWeek) {
            val absMin = startMinuteOfDay + offset.toInt()
            val dayDelta = if (absMin >= 0) absMin / 1440 else 0
            val minInDay = ((absMin % 1440) + 1440) % 1440
            val thuCode = advanceDayOfWeekKmCode(startThuCode, dayDelta)
            val matchedCa = mon.danhSachCa.firstOrNull { it.matchesMinuteOfDay(minInDay, thuCode) }
            val rate = (matchedCa?.donGiaGio ?: mon.donGia).coerceAtLeast(0L)
            val label = matchedCa?.moTaKhungGio ?: "Ngoài khung ca"
            val bucketKey = "$label|$rate"
            val b = weekBuckets.getOrPut(bucketKey) { ShiftBucket(label, rate, 0L) }
            b.minutes++
            weekNumerator += rate
        }
        weekBuckets.forEach { (k, wb) ->
            val b = buckets.getOrPut(k) { ShiftBucket(wb.label, wb.rate, 0L) }
            b.minutes += wb.minutes * fullWeeks
        }
        totalNumerator += weekNumerator * fullWeeks
    }

    val remStartOffset = fullWeeks * minutesPerWeek
    for (offset in 0L until remMinutes) {
        val absMin = startMinuteOfDay + (remStartOffset % minutesPerWeek).toInt() + offset.toInt()
        val dayDelta = if (absMin >= 0) absMin / 1440 else 0
        val minInDay = ((absMin % 1440) + 1440) % 1440
        val thuCode = advanceDayOfWeekKmCode(startThuCode, dayDelta)
        val matchedCa = mon.danhSachCa.firstOrNull { it.matchesMinuteOfDay(minInDay, thuCode) }
        val rate = (matchedCa?.donGiaGio ?: mon.donGia).coerceAtLeast(0L)
        val label = matchedCa?.moTaKhungGio ?: "Ngoài khung ca"
        val bucketKey = "$label|$rate"
        val b = buckets.getOrPut(bucketKey) { ShiftBucket(label, rate, 0L) }
        b.minutes++
        totalNumerator += rate
    }

    val rounded = if (totalNumerator <= 0L) {
        0L
    } else {
        val raw = (totalNumerator + 30L) / 60L
        ((raw + 500L) / 1000L) * 1000L
    }
    val breakdown = if (buckets.size == 1) {
        val only = buckets.values.first()
        "${mon.tenFood} • ${only.label}"
    } else {
        val parts = buckets.values.joinToString(" + ") { b ->
            val h = b.minutes / 60L
            val m = b.minutes % 60L
            val dur = when {
                h > 0L && m > 0L -> "${h}h${m}p"
                h > 0L -> "${h}h"
                else -> "${m}p"
            }
            "${b.label}: $dur"
        }
        "${mon.tenFood} ($parts)"
    }
    return rounded to breakdown
}

/**
 * Model Danh Mục Món & Dịch Vụ (Đồng bộ tên class D_FOOD_MON với máy chủ)
 * Hỗ trợ linh hoạt cả Gson (ID_FOOD hoa) và Jackson (id_FOOD) từ máy chủ
 */
@Serializable(with = D_FOOD_MONSerializer::class)
data class D_FOOD_MON(
    @SerialName("ID_FOOD") val idFood: Long = 0,
    @SerialName("TEN_FOOD") val tenFood: String = "",
    @SerialName("DVI_TINH") val dviTinh: String = "",
    @SerialName("DON_GIA") val donGia: Long = 0,
    @SerialName("LOAI") val loai: String = "Đồ uống",
    @SerialName("GHI_CHU") val ghiChu: String = "",
    @SerialName("TAG_NHOM") val tagNhom: String = "CAFE",
    @SerialName("KHUNG_GIO") val khungGio: Int = 0,
    @SerialName("FAVOURITE") val favourite: Int = 0,
    val giaVon: Long = 0,
    val maFood: String = "",
    val slTon: Double = 0.0,
    val slToiThieu: Double = 0.0,
    val tenNcc: String = "",
    val quanLyTon: Int = 1,
    val maVach: String = "",
    val baoHanhThang: Int = 0,
    val coHsd: Int = 0,
    val idNcc: Long = 0,
    val giaDong: Int = 0,
    val hinhAnh: String = "",
    val danhSachCa: List<D_FOOD_MON_CA> = emptyList()
) {
    // Thuộc tính chuẩn máy chủ (UPPERCASE)
    val ID_FOOD: Long get() = idFood
    val TEN_FOOD: String get() = tenFood
    val DVI_TINH: String get() = dviTinh
    val DON_GIA: Long get() = donGia
    val LOAI: String get() = loai
    val GHI_CHU: String get() = ghiChu
    val TAG_NHOM: String get() = tagNhom
    val KHUNG_GIO: Int get() = khungGio
    val FAVOURITE: Int get() = favourite
    val GIA_DONG: Int get() = giaDong

    val isTinhGio: Boolean get() = khungGio != 0
    val isGiaDong: Boolean get() = giaDong != 0

    fun resolveCaHienTai(
        minuteOfDay: Int = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).let { it.hour * 60 + it.minute },
        thuCode: String = currentDayOfWeekKmCode()
    ): D_FOOD_MON_CA? = danhSachCa.firstOrNull { it.matchesMinuteOfDay(minuteOfDay, thuCode) }

    fun donGiaGioHienTai(): Long = resolveCaHienTai()?.donGiaGio ?: donGia
    val coQuanLyTon: Boolean get() = quanLyTon != 0
    val isMuaBanTrucTiep: Boolean get() = quanLyTon == QUAN_LY_TON_MUA_BAN_TRUC_TIEP
    val coBaoHanh: Boolean get() = baoHanhThang > 0
    val quanLyHsd: Boolean get() = coHsd != 0
    val hetHangShop: Boolean get() = coQuanLyTon && slTon <= 0.0
    val sapHetShop: Boolean get() = coQuanLyTon && slTon > 0.0 && slToiThieu > 0.0 && slTon <= slToiThieu
    val laiGopDonVi: Long get() = donGia - giaVon

    companion object {
        /** Không quản lý tồn trực tiếp trên món (dùng công thức định lượng NVL hoặc là dịch vụ) */
        const val QUAN_LY_TON_KHONG = 0
        /** Quản lý tồn kho 1-1 kiểu Shop / legacy (ở chế độ F&B chỉ trừ khi có tồn hoặc đã từng nhập kho) */
        const val QUAN_LY_TON_MAC_DINH = 1
        /** Đánh dấu rõ là món "Mua về bán luôn (Trừ tồn 1-1)" — luôn hiện trong tab Món bán sẵn & trừ tồn kể cả khi bắt đầu từ 0 */
        const val QUAN_LY_TON_MUA_BAN_TRUC_TIEP = 2
    }

    val icon: String get() = when {
        tenFood.contains("Cà phê", ignoreCase = true) || tenFood.contains("Bạc xỉu", ignoreCase = true) -> "☕"
        tenFood.contains("Trà sữa", ignoreCase = true) -> "🧋"
        tenFood.contains("Trà", ignoreCase = true) -> "🍋"
        tenFood.contains("Ép", ignoreCase = true) || tenFood.contains("Sinh tố", ignoreCase = true) -> "🧃"
        tenFood.contains("Điện giải", ignoreCase = true) || tenFood.contains("Khoáng", ignoreCase = true) || tenFood.contains("Tăng lực", ignoreCase = true) -> "⚡"
        tenFood.contains("Nước", ignoreCase = true) || tenFood.contains("Suối", ignoreCase = true) -> "💧"
        tenFood.contains("Cơm", ignoreCase = true) -> "🍚"
        tenFood.contains("Mì", ignoreCase = true) || tenFood.contains("Bún", ignoreCase = true) || tenFood.contains("Phở", ignoreCase = true) -> "🍜"
        tenFood.contains("Khoai", ignoreCase = true) || tenFood.contains("Chiên", ignoreCase = true) -> "🍟"
        tenFood.contains("Bánh", ignoreCase = true) || tenFood.contains("Kẹo", ignoreCase = true) -> "🥟"
        tenFood.contains("Giày", ignoreCase = true) || tenFood.contains("Dép", ignoreCase = true) -> "👟"
        tenFood.contains("Áo", ignoreCase = true) -> "👕"
        tenFood.contains("Quần", ignoreCase = true) -> "🩳"
        tenFood.contains("Vớ", ignoreCase = true) || tenFood.contains("Tất", ignoreCase = true) -> "🧦"
        tenFood.contains("Balo", ignoreCase = true) || tenFood.contains("Túi", ignoreCase = true) -> "🎒"
        tenFood.contains("Cầu", ignoreCase = true) -> "🏸"
        tenFood.contains("Bóng", ignoreCase = true) -> "🏓"
        tenFood.contains("Vợt", ignoreCase = true) || tenFood.contains("Cước", ignoreCase = true) -> "🎾"
        tagNhom.equals("SHOP", ignoreCase = true) -> "🛍️"
        else -> "🥤"
    }
}

object D_FOOD_MONSerializer : KSerializer<D_FOOD_MON> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("D_FOOD_MON")

    override fun deserialize(decoder: Decoder): D_FOOD_MON {
        val jsonInput = decoder as? JsonDecoder ?: return D_FOOD_MON()
        val jo = jsonInput.decodeJsonElement().jsonObject

        fun findLong(vararg keys: String): Long {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asLong()
            }
            return 0L
        }

        fun findString(vararg keys: String, default: String = ""): String {
            for (k in keys) {
                jo[k]?.jsonPrimitive?.contentOrNull?.let { return it }
            }
            return default
        }

        fun findInt(vararg keys: String, default: Int = 0): Int {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asInt(default)
            }
            return default
        }

        fun findDouble(vararg keys: String, default: Double = 0.0): Double {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asDouble(default)
            }
            return default
        }

        val idFood = findLong("ID_FOOD", "id_FOOD", "idFood", "id_food")
        val tenFood = findString("TEN_FOOD", "ten_FOOD", "tenFood", "ten_food")
        val dviTinh = findString("DVI_TINH", "dvi_TINH", "dviTinh", "dvi_tinh")
        val donGia = findLong("DON_GIA", "don_GIA", "donGia", "don_gia")
        val loai = findString("LOAI", "loai", default = "Đồ uống")
        val ghiChu = findString("GHI_CHU", "ghi_CHU", "ghiChu", "ghi_chu")
        val tagNhom = findString("TAG_NHOM", "tag_NHOM", "tagNhom", "tag_nhom", default = "CAFE")
        val khungGio = findInt("KHUNG_GIO", "khung_GIO", "khungGio", "khung_gio")
        val favourite = findInt("FAVOURITE", "favourite", "Favourite", "fAVOURITE")
        val giaVon = findLong("giaVon", "GIA_VON", "gia_VON", "gia_von")
        val maFood = findString("maFood", "MA_FOOD", "ma_food")
        val slTon = findDouble("slTon", "SL_TON", "sl_ton")
        val slToiThieu = findDouble("slToiThieu", "SL_TOI_THIEU", "sl_toi_thieu")
        val tenNcc = findString("tenNcc", "TEN_NCC", "ten_ncc")
        val quanLyTon = findInt("quanLyTon", "QUAN_LY_TON", "quan_ly_ton", default = 1)
        val maVach = findString("maVach", "MA_VACH", "ma_vach")
        val baoHanhThang = findInt("baoHanhThang", "BAO_HANH_THANG", "bao_hanh_thang")
        val coHsd = findInt("coHsd", "CO_HSD", "co_hsd")
        val idNcc = findLong("idNcc", "ID_NCC", "id_ncc")
        val giaDong = findInt("giaDong", "GIA_DONG", "gia_DONG", "gia_dong")
        val hinhAnh = findString("hinhAnh", "HINH_ANH", "hinh_anh")
        val danhSachCa = (jo["danhSachCa"] ?: jo["danh_sach_ca"])?.let { elem ->
            if (elem is JsonArray) {
                elem.mapNotNull { item ->
                    if (item is JsonObject) runCatching {
                        jsonInput.json.decodeFromJsonElement(D_FOOD_MON_CA.serializer(), item)
                    }.getOrNull() else null
                }
            } else emptyList()
        } ?: emptyList()

        return D_FOOD_MON(
            idFood = idFood,
            tenFood = tenFood,
            dviTinh = dviTinh,
            donGia = donGia,
            loai = loai,
            ghiChu = ghiChu,
            tagNhom = tagNhom,
            khungGio = khungGio,
            favourite = favourite,
            giaVon = giaVon,
            maFood = maFood,
            slTon = slTon,
            slToiThieu = slToiThieu,
            tenNcc = tenNcc,
            quanLyTon = quanLyTon,
            maVach = maVach,
            baoHanhThang = baoHanhThang,
            coHsd = coHsd,
            idNcc = idNcc,
            giaDong = giaDong,
            hinhAnh = hinhAnh,
            danhSachCa = danhSachCa
        )
    }

    override fun serialize(encoder: Encoder, value: D_FOOD_MON) {
        val jsonOutput = encoder as? JsonEncoder ?: return
        val jo = buildJsonObject {
            put("ID_FOOD", value.idFood)
            put("TEN_FOOD", value.tenFood)
            put("DVI_TINH", value.dviTinh)
            put("DON_GIA", value.donGia)
            put("LOAI", value.loai)
            put("GHI_CHU", value.ghiChu)
            put("TAG_NHOM", value.tagNhom)
            put("KHUNG_GIO", value.khungGio)
            put("FAVOURITE", value.favourite)
            put("favourite", value.favourite)
            put("giaVon", value.giaVon)
            put("maFood", value.maFood)
            put("slTon", value.slTon)
            put("slToiThieu", value.slToiThieu)
            put("tenNcc", value.tenNcc)
            put("quanLyTon", value.quanLyTon)
            put("maVach", value.maVach)
            put("baoHanhThang", value.baoHanhThang)
            put("coHsd", value.coHsd)
            put("idNcc", value.idNcc)
            put("giaDong", value.giaDong)
            put("GIA_DONG", value.giaDong)
            put("hinhAnh", value.hinhAnh)
            put("HINH_ANH", value.hinhAnh)
            if (value.danhSachCa.isNotEmpty()) {
                put("danhSachCa", buildJsonArray {
                    value.danhSachCa.forEach { ca ->
                        add(jsonOutput.json.encodeToJsonElement(D_FOOD_MON_CA.serializer(), ca))
                    }
                })
            }
            // Đồng bộ cả format id_FOOD và camelCase
            put("id_FOOD", value.idFood)
            put("ten_FOOD", value.tenFood)
            put("dvi_TINH", value.dviTinh)
            put("don_GIA", value.donGia)
        }
        jsonOutput.encodeJsonElement(jo)
    }
}

/**
 * Model Hóa Đơn & Đặt Sân (Đồng bộ tên class D_FOOD_HDON với máy chủ)
 */
@Serializable(with = D_FOOD_HDONSerializer::class)
data class D_FOOD_HDON(
    @SerialName("id_HDON") val idHdon: Long = 0,
    @SerialName("id_BAN") val idBan: Long = 0,
    @SerialName("ten_BAN") val tenBan: String = "",
    @SerialName("ngay_Q") val ngayDat: String = "",
    @SerialName("tg_BDAU") val gioBatDau: String = "",
    @SerialName("tg_KTHUC") val gioKetThuc: String = "",
    @SerialName("ten_HSINH") val tenKhach: String = "",
    @SerialName("ten_LOP") val sdt: String = "",
    @SerialName("tong_TIEN") val tienCoc: Long = 0,
    @SerialName("ghi_CHU") val ghiChu: String = "",
    @SerialName("tinh_TRANG") val tinhTrang: String = "DAT_TRUOC"
) {
    // Thuộc tính chuẩn máy chủ (UPPERCASE)
    val ID_HDON: Long get() = idHdon
    val ID_BAN: Long get() = idBan
    val TEN_BAN: String get() = tenBan
    val NGAY_Q: String get() = ngayDat
    val TG_BDAU: String get() = gioBatDau
    val TG_KTHUC: String get() = gioKetThuc
    val TEN_HSINH: String get() = tenKhach
    val TEN_LOP: String get() = sdt
    val TONG_TIEN: Long get() = tienCoc
    val GHI_CHU: String get() = ghiChu
    val TINH_TRANG: String get() = tinhTrang
}

object D_FOOD_HDONSerializer : KSerializer<D_FOOD_HDON> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("D_FOOD_HDON")

    override fun deserialize(decoder: Decoder): D_FOOD_HDON {
        val jsonInput = decoder as? JsonDecoder ?: return D_FOOD_HDON()
        val jo = jsonInput.decodeJsonElement().jsonObject

        fun findLong(vararg keys: String): Long {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asLong()
            }
            return 0L
        }

        fun findString(vararg keys: String, default: String = ""): String {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asString(default)
            }
            return default
        }

        return D_FOOD_HDON(
            idHdon = findLong("ID_HDON", "id_HDON", "idHdon"),
            idBan = findLong("ID_BAN", "id_BAN", "idBan"),
            tenBan = findString("TEN_BAN", "ten_BAN", "tenBan"),
            ngayDat = findString("NGAY_Q", "ngay_Q", "ngayDat"),
            gioBatDau = findString("TG_BDAU", "tg_BDAU", "gioBatDau"),
            gioKetThuc = findString("TG_KTHUC", "tg_KTHUC", "gioKetThuc"),
            tenKhach = findString("TEN_HSINH", "ten_HSINH", "tenKhach"),
            sdt = findString("TEN_LOP", "ten_LOP", "sdt"),
            tienCoc = findLong("TONG_TIEN", "tong_TIEN", "tienCoc"),
            ghiChu = findString("GHI_CHU", "ghi_CHU", "ghiChu"),
            tinhTrang = findString("TINH_TRANG", "tinh_TRANG", "tinhTrang", default = "DAT_TRUOC")
        )
    }

    override fun serialize(encoder: Encoder, value: D_FOOD_HDON) {
        val jsonOutput = encoder as? JsonEncoder ?: return
        val jo = buildJsonObject {
            put("id_HDON", value.idHdon)
            put("ID_HDON", value.idHdon)
            put("id_BAN", value.idBan)
            put("ID_BAN", value.idBan)
            put("ten_BAN", value.tenBan)
            put("ngay_Q", value.ngayDat)
            put("tg_BDAU", value.gioBatDau)
            put("tg_KTHUC", value.gioKetThuc)
            put("ten_HSINH", value.tenKhach)
            put("ten_LOP", value.sdt)
            put("tong_TIEN", value.tienCoc)
            put("ghi_CHU", value.ghiChu)
            put("tinh_TRANG", value.tinhTrang)
        }
        jsonOutput.encodeJsonElement(jo)
    }
}

/**
 * Model Chi Tiết Hóa Đơn Món / Dịch Vụ (Đồng bộ tên class D_FOOD_HDON_CTIET với máy chủ)
 */
@Serializable(with = D_FOOD_HDON_CTIETSerializer::class)
data class D_FOOD_HDON_CTIET(
    @SerialName("id_HDON_CTIET") val idHdct: Long = 0,
    @SerialName("id_HDON") val idHdon: Long = 0,
    @SerialName("id_FOOD") val idFood: Long = 0,
    @SerialName("ten_FOOD") val tenFood: String = "",
    @SerialName("dvi_TINH") val dviTinh: String = "",
    @SerialName("don_GIA") val donGia: Long = 0,
    @SerialName("so_LUONG") var soLuong: Double = 1.0,
    @SerialName("thanh_TIEN") val thanhTienDb: Long = 0,
    @SerialName("ghi_CHU") val ghiChu: String = "",
    @SerialName("is_KMAI") val isKmai: Int = 0,
    @SerialName("id_KMAI") val idKmai: Long = 0L,
    @SerialName("ptram_KMAI") val ptramKmai: Double = 0.0,
    @SerialName("id_NVIEN_HUY") val idNvienHuy: Long = 0L,
    val tenNvienHuy: String = "",
    val tgHuy: String = "",
    val huyLucMs: Long = 0L,
    val lyDoHuy: String = "",
    val giaVonLucBan: Long = 0L,
    val baoHanhThang: Int = 0
) {
    constructor(idFood: Long, tenFood: String, dviTinh: String, donGia: Long, soLuong: Int) : this(
        idHdct = 0,
        idHdon = 0,
        idFood = idFood,
        tenFood = tenFood,
        dviTinh = dviTinh,
        donGia = donGia,
        soLuong = soLuong.toDouble()
    )

    constructor(idFood: Long, tenFood: String, dviTinh: String, donGia: Long, soLuong: Double) : this(
        idHdct = 0,
        idHdon = 0,
        idFood = idFood,
        tenFood = tenFood,
        dviTinh = dviTinh,
        donGia = donGia,
        soLuong = soLuong
    )

    val thanhTien: Long get() = if (thanhTienDb != 0L) thanhTienDb else (donGia * soLuong).roundToLong()
    val isKhuyenMaiLine: Boolean get() = isKmai != 0 || donGia < 0L || tenFood.startsWith("🎁 KM")
    val isDaHuy: Boolean get() = idNvienHuy > 0L

    val soLuongHienThi: String get() = formatQuantity(soLuong)
    val soLuongInt: Int get() = soLuong.toInt()

    val ID_HDON_CTIET: Long get() = idHdct
    val ID_HDON: Long get() = idHdon
    val ID_FOOD: Long get() = idFood
    val TEN_FOOD: String get() = tenFood
    val DVI_TINH: String get() = dviTinh
    val DON_GIA: Long get() = donGia
    var SO_LUONG: Double
        get() = soLuong
        set(value) { soLuong = value }
    val THANH_TIEN: Long get() = thanhTien
    val GHI_CHU: String get() = ghiChu
    val ID_NVIEN_HUY: Long get() = idNvienHuy
}

object D_FOOD_HDON_CTIETSerializer : KSerializer<D_FOOD_HDON_CTIET> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("D_FOOD_HDON_CTIET")

    override fun deserialize(decoder: Decoder): D_FOOD_HDON_CTIET {
        val jsonInput = decoder as? JsonDecoder ?: return D_FOOD_HDON_CTIET()
        val jo = jsonInput.decodeJsonElement().jsonObject

        fun findLong(vararg keys: String): Long {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asLong()
            }
            return 0L
        }

        fun findInt(vararg keys: String): Int {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asInt()
            }
            return 0
        }

        fun findDouble(vararg keys: String, default: Double = 1.0): Double {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asDouble(default)
            }
            return default
        }

        fun findString(vararg keys: String, default: String = ""): String {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asString(default)
            }
            return default
        }

        return D_FOOD_HDON_CTIET(
            idHdct = findLong("ID_HDCT", "id_HDCT", "id_HDON_CTIET", "idHdct", "idHdonCtiet", "ID_HDON_CTIET", "idChitiet", "id_CHITIET", "id_chitiet", "ID_CHITIET"),
            idHdon = findLong("ID_HDON", "id_HDON", "idHdon", "id_hdon"),
            idFood = findLong("ID_FOOD", "id_FOOD", "idFood", "id_food", "idHanghoa", "id_hanghoa", "id_HANGHOA", "ID_HANGHOA"),
            tenFood = findString("TEN_FOOD", "ten_FOOD", "tenFood", "ten_food", "tenHanghoa", "ten_hanghoa", "TEN_HANGHOA"),
            dviTinh = findString("DVI_TINH", "dvi_TINH", "dviTinh", "dvi_tinh", "dvt", "DVT"),
            donGia = findLong("DON_GIA", "don_GIA", "donGia", "don_gia"),
            soLuong = findDouble("SO_LUONG", "so_LUONG", "soLuong", "so_luong", default = 1.0),
            thanhTienDb = findLong("THANH_TIEN", "thanh_TIEN", "thanhTien", "thanh_tien"),
            ghiChu = findString("GHI_CHU", "ghi_CHU", "ghiChu", "ghi_chu"),
            isKmai = findInt("isKmai", "is_KMAI", "IS_KMAI", "is_kmai"),
            idKmai = findLong("idKmai", "id_KMAI", "ID_KMAI", "id_kmai"),
            ptramKmai = findDouble("ptramKmai", "ptram_KMAI", "PTRAM_KMAI", "ptram_kmai", default = 0.0),
            idNvienHuy = findLong("idNvienHuy", "id_NVIEN_HUY", "ID_NVIEN_HUY", "id_nvien_huy"),
            tenNvienHuy = findString("tenNvienHuy", "ten_NVIEN_HUY", "TEN_NVIEN_HUY", "ten_nvien_huy"),
            tgHuy = findString("tgHuy", "tg_HUY", "TG_HUY", "tg_huy"),
            huyLucMs = findLong("huyLucMs", "huy_LUC_MS", "huy_luc_ms"),
            lyDoHuy = findString("lyDoHuy", "ly_DO_HUY", "LY_DO_HUY", "ly_do_huy"),
            giaVonLucBan = findLong("giaVonLucBan", "gia_von_luc_ban", "GIA_VON_LUC_BAN"),
            baoHanhThang = findInt("baoHanhThang", "bao_hanh_thang", "BAO_HANH_THANG")
        )
    }

    override fun serialize(encoder: Encoder, value: D_FOOD_HDON_CTIET) {
        val jsonOutput = encoder as? JsonEncoder ?: return
        val jo = buildJsonObject {
            put("id_HDON_CTIET", value.idHdct)
            put("idHdCt", value.idHdct)
            put("idChitiet", value.idHdct)
            put("id_HDON", value.idHdon)
            put("idHdon", value.idHdon)
            put("id_FOOD", value.idFood)
            put("idFood", value.idFood)
            put("idHanghoa", value.idFood)
            put("ten_FOOD", value.tenFood)
            put("tenFood", value.tenFood)
            put("tenHanghoa", value.tenFood)
            put("dvi_TINH", value.dviTinh)
            put("dviTinh", value.dviTinh)
            put("dvt", value.dviTinh)
            put("don_GIA", value.donGia)
            put("donGia", value.donGia)
            put("so_LUONG", value.soLuong)
            put("soLuong", value.soLuong)
            put("thanh_TIEN", value.thanhTien)
            put("thanhTien", value.thanhTien)
            put("ghi_CHU", value.ghiChu)
            put("ghiChu", value.ghiChu)
            put("is_KMAI", value.isKmai)
            put("isKmai", value.isKmai)
            put("id_KMAI", value.idKmai)
            put("idKmai", value.idKmai)
            put("ptram_KMAI", value.ptramKmai)
            put("ptramKmai", value.ptramKmai)
            put("id_NVIEN_HUY", value.idNvienHuy)
            put("ID_NVIEN_HUY", value.idNvienHuy)
            put("idNvienHuy", value.idNvienHuy)
            put("tenNvienHuy", value.tenNvienHuy)
            put("tgHuy", value.tgHuy)
            put("huyLucMs", value.huyLucMs)
            put("lyDoHuy", value.lyDoHuy)
            put("giaVonLucBan", value.giaVonLucBan)
            put("baoHanhThang", value.baoHanhThang)
        }
        jsonOutput.encodeJsonElement(jo)
    }
}

// Typealiases đảm bảo tương thích 100% với code UI hiện có
typealias SanModel = D_FOOD_BAN
typealias MonDichVu = D_FOOD_MON
typealias DatSanItem = D_FOOD_HDON
typealias OrderItem = D_FOOD_HDON_CTIET

/**
 * Danh sách quyền thao tác chi tiết gán riêng cho từng nhân viên
 */
enum class StaffPermission(
    val code: String,
    val title: String,
    val subtitle: String,
    val icon: String,
    val group: String
) {
    MO_BAN_GOI_MON("MO_BAN_GOI_MON", "Mở bàn / Tạo đơn & Gọi món", "Mở bàn/sân/đơn mới và thêm mặt hàng vào đơn", "🛒", "Bán hàng & Phục vụ"),
    GIAM_XOA_MON("GIAM_XOA_MON", "Giảm / Xóa món đã gọi", "Giảm số lượng hoặc xóa mặt hàng khỏi hóa đơn đang mở", "🗑️", "Bán hàng & Phục vụ"),
    TAM_THU("TAM_THU", "Tạm thu / Nhận tiền cọc", "Thu trước một phần tiền trên bàn/sân đang mở và ghi vào sổ thu nhân viên", "💵", "Thu ngân & Thanh toán"),
    TINH_TIEN("TINH_TIEN", "Tính tiền & In phiếu tạm tính", "Kiểm tra hóa đơn, chốt tiền báo khách và in phiếu tạm tính", "🧾", "Thu ngân & Thanh toán"),
    THU_TIEN("THU_TIEN", "Thu tiền & Hoàn tất hóa đơn", "Thu tiền thanh toán cuối cùng, đóng hóa đơn và trả bàn/đơn", "✅", "Thu ngân & Thanh toán"),
    NHAP_KHO("NHAP_KHO", "Nhập kho / Nhập hàng hóa", "Lập phiếu nhập thêm nguyên liệu hoặc nhập hàng vào Shop", "📥", "Kho & Hàng hóa"),
    KIEM_KE_SUA_KHO("KIEM_KE_SUA_KHO", "Kiểm kê & Xuất hủy kho", "Điều chỉnh kiểm kê thực tế, xuất hủy hao hụt và sửa danh mục vật tư", "📋", "Kho & Hàng hóa"),
    QUAN_LY_DANH_MUC("QUAN_LY_DANH_MUC", "Quản lý Bàn/Sân & Hàng hóa", "Thêm, sửa, xóa bàn/sân, món/hàng hóa, giá bán và định lượng", "🏷️", "Danh mục & Hệ thống"),
    XEM_BAO_CAO_CHUNG("XEM_BAO_CAO_CHUNG", "Xem Báo cáo doanh thu chung", "Xem tổng doanh thu, lợi nhuận và thống kê toàn cửa hàng", "📊", "Quản trị & Đối soát"),
    QUAN_LY_THU_NHAN_VIEN("QUAN_LY_THU_NHAN_VIEN", "Quản lý Thu nhân viên & Nhận bàn giao", "Xem số tiền mọi nhân viên đã thu và xác nhận thu lại tiền mặt cuối ca", "🤝", "Quản trị & Đối soát"),
    QUAN_LY_NHAN_SU("QUAN_LY_NHAN_SU", "Quản lý Nhân viên, Phân quyền & Cài đặt", "Tạo/khóa nhân viên, đặt mật khẩu, phân quyền chi tiết và cấu hình hệ thống", "🔐", "Quản trị & Đối soát");

    companion object {
        fun fromCode(code: String): StaffPermission? =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) }

        fun parseSet(raw: String, fallbackRole: StaffRole): Set<StaffPermission> {
            val trimmed = raw.trim()
            if (trimmed == "ALL") return entries.toSet()
            if (trimmed == "NONE") return emptySet()
            if (trimmed.isBlank()) return fallbackRole.defaultPermissions
            return trimmed.split(",").mapNotNull { fromCode(it) }.toSet()
        }

        fun encodeSet(set: Set<StaffPermission>): String {
            if (set.isEmpty()) return "NONE"
            if (set.size == entries.size) return "ALL"
            return entries.filter { it in set }.joinToString(",") { it.code }
        }
    }
}

enum class StaffRole(
    val code: String,
    val label: String,
    val icon: String,
    val badgeColorHex: Long,
    val defaultPermissions: Set<StaffPermission>
) {
    ADMIN(
        "ADMIN",
        "Chủ cửa hàng / Admin",
        "👑",
        0xFFDC2626,
        StaffPermission.entries.toSet()
    ),
    QUAN_LY(
        "QUAN_LY",
        "Quản lý",
        "🛡️",
        0xFF7C3AED,
        StaffPermission.entries.toSet()
    ),
    THU_NGAN(
        "THU_NGAN",
        "Thu ngân",
        "💼",
        0xFF059669,
        setOf(
            StaffPermission.MO_BAN_GOI_MON,
            StaffPermission.GIAM_XOA_MON,
            StaffPermission.TAM_THU,
            StaffPermission.TINH_TIEN,
            StaffPermission.THU_TIEN
        )
    ),
    NHAN_VIEN(
        "NHAN_VIEN",
        "Nhân viên phục vụ / Bán hàng",
        "🧑‍💼",
        0xFF2563EB,
        setOf(
            StaffPermission.MO_BAN_GOI_MON,
            StaffPermission.TAM_THU,
            StaffPermission.TINH_TIEN
        )
    ),
    THU_KHO(
        "THU_KHO",
        "Thủ kho / Nhập hàng",
        "📦",
        0xFFD97706,
        setOf(
            StaffPermission.NHAP_KHO,
            StaffPermission.KIEM_KE_SUA_KHO,
            StaffPermission.QUAN_LY_DANH_MUC
        )
    );

    companion object {
        fun fromCode(code: String): StaffRole =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: NHAN_VIEN
    }
}

/**
 * Model Nhân Viên / Người Dùng (Đồng bộ tên class D_NHANVIEN với máy chủ + Phân quyền chi tiết)
 */
@Serializable
data class D_NHANVIEN(
    @SerialName("id_NHANVIEN") val idNhanVien: Long = 1,
    @SerialName("ten_DANGNHAP") val tenDangNhap: String = "admin",
    @SerialName("ten_NHANVIEN") val tenNhanVien: String = "Quản lý",
    @SerialName("loai_NHANVIEN") val loaiNhanVien: String = "ADMIN",
    @SerialName("ma_QUAN") val maQuan: String = "QUAN01",
    @SerialName("phone_1") val phone: String = "",
    val quyenHan: String = "",
    val trangThai: Int = 1,
    val lastLogin: Long = 0,
    val matKhau: String = "",
    val luongThang: Long = 0L
) {
    val ID_NHANVIEN: Long get() = idNhanVien
    val TEN_DANGNHAP: String get() = tenDangNhap
    val TEN_NHANVIEN: String get() = tenNhanVien
    val LOAI_NHANVIEN: String get() = loaiNhanVien
    val MA_QUAN: String get() = maQuan

    val role: StaffRole get() = StaffRole.fromCode(loaiNhanVien)
    val dangHoatDong: Boolean get() = trangThai != 0

    val permissionSet: Set<StaffPermission>
        get() {
            if (loaiNhanVien.equals("ADMIN", ignoreCase = true)) {
                return StaffPermission.entries.toSet()
            }
            return StaffPermission.parseSet(quyenHan, role)
        }

    fun hasPermission(perm: StaffPermission): Boolean = perm in permissionSet
}

/**
 * Phiếu Thu chi tiết (Tạm thu / Thu thanh toán) gắn trực tiếp với nhân viên thực hiện thu
 */
@Serializable
data class D_PHIEU_THU(
    val idPhieuThu: Long = 0,
    val idHdon: Long = 0,
    val idBan: Long = 0,
    val tenBan: String = "",
    val loaiThu: String = "THU_THANH_TOAN", // "TAM_THU" | "THU_THANH_TOAN"
    val soTien: Long = 0,
    val hinhThuc: String = "TIEN_MAT", // "TIEN_MAT" | "CHUYEN_KHOAN"
    val idNhanVien: Long = 0,
    val taiKhoanNv: String = "",
    val tenNhanVien: String = "",
    val ghiChu: String = "",
    val ngay: String = "",
    val createdAt: Long = 0,
    val daBanGiao: Int = 0,
    val idBanGiao: Long = 0,
    val maThietBi: String = "",
    val tenThietBi: String = "",
    val canhBaoTb: String = ""
) {
    val isTamThu: Boolean get() = loaiThu == "TAM_THU"
    val isTienMat: Boolean get() = hinhThuc != "CHUYEN_KHOAN"
}

/**
 * Tổng hợp số tiền thu của một nhân viên (phục vụ Quản lý Thu Nhân Viên & Bàn giao ca)
 */
@Serializable
data class StaffCollectionSummary(
    val idNhanVien: Long = 0,
    val taiKhoanNv: String = "",
    val tenNhanVien: String = "",
    val vaiTro: String = "NHAN_VIEN",
    val soPhieuTamThu: Int = 0,
    val tienTamThu: Long = 0,
    val soPhieuThanhToan: Int = 0,
    val tienThanhToan: Long = 0,
    val tongDaThu: Long = 0,
    val tienMatChuaNop: Long = 0,
    val tienChuyenKhoan: Long = 0,
    val tienMatDaBanGiao: Long = 0,
    val soPhieuChuaBanGiao: Int = 0
)

/**
 * Lịch sử Quản lý xác nhận nhận bàn giao tiền mặt từ nhân viên
 */
@Serializable
data class D_BAN_GIAO_THU(
    val idBanGiao: Long = 0,
    val idNhanVien: Long = 0,
    val taiKhoanNv: String = "",
    val tenNhanVien: String = "",
    val soPhieu: Int = 0,
    val tienMatHeThong: Long = 0,
    val tienChuyenKhoan: Long = 0,
    val tienThucNop: Long = 0,
    val chenhLech: Long = 0,
    val nguoiNhanId: Long = 0,
    val nguoiNhanTen: String = "",
    val ghiChu: String = "",
    val ngay: String = "",
    val createdAt: Long = 0
)

/**
 * Đối tượng gói yêu cầu ObjectClient gửi lên máy chủ
 */
@Serializable
data class ObjectClientPayload(
    val oUS: D_NHANVIEN? = null,
    val oD_FOOD_MON: D_FOOD_MON? = null
)

@Serializable
data class EncryptedEnvelope(
    val encrypted: Boolean = true,
    val data: String = ""
)

@Serializable
data class KpiReport(
    val tongDoanhThu: Long,
    val tienGio: Long,
    val tienDichVu: Long,
    val soLuotChoi: Int,
    val soSanDangChoi: Int,
    val soSanTrong: Int,
    val daThuHomNay: Long = 0L,
    val soDonDaThu: Int = 0,
    val dangMoTamTinh: Long = 0L,
    val daTinhTienChuaThu: Long = 0L,
    val soDonTinhTienChuaThu: Int = 0,
    val dangPhucVuChuaTinhTien: Long = 0L,
    val soDonDangPhucVu: Int = 0
)

@Serializable
data class LastPaidReceiptItem(
    val idFood: Long = 0L,
    val tenFood: String = "",
    val dviTinh: String = "",
    val donGia: Long = 0L,
    val soLuong: Double = 1.0,
    val thanhTien: Long = 0L,
    val isKmai: Int = 0,
    val idKmai: Long = 0L,
    val ptramKmai: Double = 0.0
) {
    val isKhuyenMaiLine: Boolean get() = isKmai != 0 || donGia < 0L || tenFood.startsWith("🎁 KM")
}

@Serializable
data class LastPaidReceiptInfo(
    val idHdon: Long = 0L,
    val idBan: Long = 0L,
    val tenBan: String = "",
    val tienTruocKm: Long = 0L,
    val tongTien: Long = 0L,
    val giamGia: Long = 0L,
    val idKmai: Long = 0L,
    val appliedKmIds: List<Long> = emptyList(),
    val tenKhuyenMai: String = "",
    val hinhThucTt: String = "TIEN_MAT",
    val nguoiThuTien: String = "",
    val taiKhoanThu: String = "",
    val gioKetThuc: String = "",
    val ngayDat: String = "",
    val tienKhachDua: Long = 0L,
    val tienThoi: Long = 0L,
    val items: List<LastPaidReceiptItem> = emptyList()
)

fun formatPhanTramKm(pt: Double): String {
    return if (pt % 1.0 == 0.0) pt.toLong().toString() else {
        val s = ((pt * 100.0).roundToLong() / 100.0).toString()
        if (s.endsWith(".0")) s.substringBefore(".0") else s
    }
}

fun currentDayOfWeekKmCode(): String {
    val dow = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.dayOfWeek
    return when (dow) {
        DayOfWeek.MONDAY -> "2"
        DayOfWeek.TUESDAY -> "3"
        DayOfWeek.WEDNESDAY -> "4"
        DayOfWeek.THURSDAY -> "5"
        DayOfWeek.FRIDAY -> "6"
        DayOfWeek.SATURDAY -> "7"
        DayOfWeek.SUNDAY -> "CN"
        else -> "2"
    }
}

/**
 * Chi tiết món trong Chương trình Khuyến mãi (CTKM theo từng món).
 * Cho phép mỗi món trong cùng 1 CTKM có % giảm riêng (VD: Rượu/Bia 5%, Món ăn 10%).
 */
@Serializable
data class D_KHUYEN_MAI_CTIET(
    val idKmCtiet: Long = 0L,
    val idKm: Long = 0L,
    val idFood: Long = 0L,
    val phanTram: Double = 0.0,
    val ghiChu: String = "",
    val maFood: String = "",
    val tenFood: String = "",
    val loaiFood: String = "",
    val dviTinh: String = "",
    val donGiaGoc: Long = 0L
) {
    val tienGiamMotDonVi: Long
        get() = if (donGiaGoc > 0L && phanTram > 0.0) {
            ((donGiaGoc * phanTram) / 100.0).roundToLong().coerceAtMost(donGiaGoc)
        } else 0L

    val giaSauGiam: Long
        get() = (donGiaGoc - tienGiamMotDonVi).coerceAtLeast(0L)

    val nhanPhanTram: String
        get() = "-${formatPhanTramKm(phanTram)}%"
}

/**
 * Chương trình Khuyến mãi / Giảm giá bán hàng (kèm Quản lý lượt KM)
 */
@Serializable
data class D_KHUYEN_MAI(
    val idKm: Long = 0L,
    val maKm: String = "",
    val tenKm: String = "",
    val ngayBatDau: String = "",
    val ngayKetThuc: String = "",
    val khongThoiHan: Int = 1,          // 1: Vô thời hạn, 0: Theo khoảng ngày
    val thuApDung: String = "ALL",      // "ALL" hoặc "2,3,4,5,6,7,CN"
    val phanTramMacDinh: Double = 10.0, // % gợi ý mặc định khi gán món (hoặc áp toàn đơn khi chưa gán món lẻ)
    val soLuotToiDa: Int = 0,           // 0 = Không giới hạn số lượt, > 0 = Giới hạn số hóa đơn được hưởng KM
    val soLuotDaDung: Int = 0,          // Số lượt hóa đơn đã áp dụng thành công
    val donToiThieu: Long = 0L,
    val trangThai: Int = 1,             // 1: Đang áp dụng, 0: Tạm tắt
    val ghiChu: String = "",
    val soMonApDung: Int = 0,
    val chiTietMon: List<D_KHUYEN_MAI_CTIET> = emptyList(),
    // Các trường tương thích ngược
    val loaiGiam: String = "PHAN_TRAM",
    val giaTri: Double = 0.0,
    val phamVi: String = "THEO_MON",
    val dsIdMon: String = "",
    /** 0 = Không cộng dồn (mặc định an toàn), 1 = Cho phép cộng dồn 2 tầng (Tầng 1 Theo món + Tầng 2 Toàn đơn/Voucher) */
    val choPhepCongDon: Int = 0
) {
    val dangBat: Boolean get() = trangThai != 0
    val isPhanTram: Boolean get() = !loaiGiam.equals("SO_TIEN", ignoreCase = true)
    val isChoPhepCongDon: Boolean get() = choPhepCongDon != 0
    /**
     * Phân tầng khuyến mãi 2 tầng (Waterfall):
     *  - Tầng 1 (`1`): Khuyến mãi cấp Món (`THEO_MON` - giảm % theo từng món/nhóm món).
     *  - Tầng 2 (`2`): Khuyến mãi cấp Hóa đơn (`TOAN_DON` / Phiếu giảm tiền mặt `SO_TIEN` / % toàn đơn).
     */
    val tangKhuyenMai: Int get() = if (isGiamTienHoaDon || !isTheoMon) 2 else 1
    val isTangMon: Boolean get() = tangKhuyenMai == 1
    val isTangHoaDon: Boolean get() = tangKhuyenMai == 2
    val nhanTangKhuyenMai: String get() = if (isTangMon) "Tầng 1 • Theo món" else "Tầng 2 • Toàn đơn"
    val isKhongThoiHan: Boolean get() = khongThoiHan != 0 || (ngayBatDau.isBlank() && ngayKetThuc.isBlank())
    val isGioiHanLuot: Boolean get() = soLuotToiDa > 0
    val soLuotConLai: Int get() = if (soLuotToiDa <= 0) -1 else (soLuotToiDa - soLuotDaDung).coerceAtLeast(0)
    val conLuotApDung: Boolean get() = soLuotToiDa <= 0 || soLuotDaDung < soLuotToiDa

    val effectiveDefaultPercent: Double
        get() = when {
            phanTramMacDinh > 0.0 -> phanTramMacDinh
            giaTri > 0.0 && isPhanTram -> giaTri
            else -> 0.0
        }

    val soMonHieuLuc: Int
        get() = if (chiTietMon.isNotEmpty()) chiTietMon.size else soMonApDung

    val mapPhanTramTheoMon: Map<Long, Double>
        get() = chiTietMon.associate { it.idFood to it.phanTram }

    val idMonSet: Set<Long>
        get() = if (chiTietMon.isNotEmpty()) {
            chiTietMon.map { it.idFood }.toSet()
        } else {
            dsIdMon.split(",").mapNotNull { it.trim().toLongOrNull() }.toSet()
        }

    val isTheoMon: Boolean
        get() = chiTietMon.isNotEmpty() || soMonApDung > 0 || (phamVi.equals("THEO_MON", ignoreCase = true) && dsIdMon.isNotBlank())

    val isGiamTienHoaDon: Boolean get() = !isPhanTram

    val nhanMucGiam: String
        get() {
            if (!isPhanTram && giaTri > 0.0) {
                return "-${formatTien(giaTri)} / HĐ"
            }
            if (chiTietMon.isNotEmpty()) {
                val pts = chiTietMon.map { it.phanTram }.filter { it > 0.0 }.distinct().sorted()
                if (pts.size == 1) return "-${formatPhanTramKm(pts.first())}% (${chiTietMon.size} món)"
                if (pts.size > 1) return "-${formatPhanTramKm(pts.first())}% → -${formatPhanTramKm(pts.last())}% (${chiTietMon.size} món)"
            }
            val pt = effectiveDefaultPercent
            return if (soMonApDung > 0) {
                "-${formatPhanTramKm(pt)}% ($soMonApDung món)"
            } else {
                "-${formatPhanTramKm(pt)}% toàn đơn"
            }
        }

    val moTaThuApDung: String
        get() {
            val raw = thuApDung.trim().uppercase()
            if (raw.isEmpty() || raw == "ALL") return "Tất cả các ngày"
            val parts = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 7) return "Tất cả các ngày"
            return parts.joinToString(", ") { p ->
                if (p == "CN" || p == "8" || p == "1") "Chủ Nhật" else "Thứ $p"
            }
        }

    val moTaThoiHan: String
        get() {
            if (isKhongThoiHan) return "Vô thời hạn"
            val bd = parseNgayVnToIso(ngayBatDau)?.let { formatNgayVn(it) } ?: ngayBatDau.ifBlank { "..." }
            val kt = parseNgayVnToIso(ngayKetThuc)?.let { formatNgayVn(it) } ?: ngayKetThuc.ifBlank { "..." }
            return "$bd → $kt"
        }

    val moTaLuotApDung: String
        get() = when {
            soLuotToiDa <= 0 -> "Không giới hạn (${soLuotDaDung} lượt đã dùng)"
            soLuotConLai <= 0 -> "Hết lượt (${soLuotDaDung}/${soLuotToiDa})"
            else -> "Còn ${soLuotConLai}/${soLuotToiDa} lượt"
        }

    fun isApDungHomNay(
        todayIso: String = todayIsoDate(),
        thuHomNay: String = currentDayOfWeekKmCode()
    ): Boolean {
        if (!dangBat || !conLuotApDung) return false
        val rawThu = thuApDung.trim().uppercase()
        if (rawThu.isNotEmpty() && rawThu != "ALL") {
            val allowed = rawThu.split(",").map {
                val t = it.trim()
                if (t == "8" || t == "1") "CN" else t
            }.toSet()
            if (thuHomNay !in allowed) return false
        }
        if (!isKhongThoiHan) {
            val bdIso = parseNgayVnToIso(ngayBatDau)
            val ktIso = parseNgayVnToIso(ngayKetThuc)
            if (bdIso != null && todayIso < bdIso) return false
            if (ktIso != null && todayIso > ktIso) return false
        }
        return true
    }

    /**
     * Tách dòng khuyến mãi cho danh sách món đang chọn:
     * - Loại `SO_TIEN` (phiếu giảm 50k/100k...): tạo 1 dòng giảm trực tiếp trên toàn hóa đơn (idFood = 0).
     * - Loại `PHAN_TRAM` theo món: chạy vòng lặp `for` tách dòng khuyến mãi riêng cho từng món.
     */
    fun tachDongKhuyenMaiTuMonChon(
        items: List<Pair<D_FOOD_MON, Int>>,
        idHdon: Long = 0L,
        tienGio: Long = 0L
    ): List<D_FOOD_HDON_CTIET> {
        if (!dangBat || !conLuotApDung) return emptyList()
        val tongMon = items.sumOf { (m, qty) -> if (qty > 0) m.donGia * qty else 0L }
        val tongTruocGiam = (tienGio.coerceAtLeast(0L) + tongMon)
        if (tongTruocGiam <= 0L || tongTruocGiam < donToiThieu) return emptyList()

        if (!isPhanTram) {
            val giamTien = giaTri.roundToLong().coerceIn(0L, tongTruocGiam)
            if (giamTien <= 0L) return emptyList()
            return listOf(
                D_FOOD_HDON_CTIET(
                    idHdct = -idKm.coerceAtLeast(1L),
                    idHdon = idHdon,
                    idFood = 0L,
                    tenFood = "🎟️ Giảm HĐ: $tenKm",
                    dviTinh = "Phiếu",
                    donGia = -giamTien,
                    soLuong = 1.0,
                    thanhTienDb = -giamTien,
                    ghiChu = tenKm,
                    isKmai = 1,
                    idKmai = idKm,
                    ptramKmai = 0.0
                )
            )
        }

        val mapPt = mapPhanTramTheoMon
        val legacyIds = idMonSet
        val result = mutableListOf<D_FOOD_HDON_CTIET>()

        for ((mon, qty) in items) {
            if (qty <= 0 || mon.donGia <= 0L) continue
            val pt = when {
                mapPt.isNotEmpty() -> mapPt[mon.idFood] ?: 0.0
                legacyIds.isNotEmpty() -> if (mon.idFood in legacyIds) effectiveDefaultPercent else 0.0
                else -> effectiveDefaultPercent
            }.coerceIn(0.0, 100.0)
            if (pt <= 0.0) continue
            val lineTotal = mon.donGia * qty.toLong()
            val thanhTienGiam = ((lineTotal * pt) / 100.0).roundToLong().coerceIn(0L, lineTotal)
            val donGiaGiam = (thanhTienGiam.toDouble() / qty.toDouble()).roundToLong()
            if (thanhTienGiam <= 0L) continue
            result.add(
                D_FOOD_HDON_CTIET(
                    idHdct = -(mon.idFood.coerceAtLeast(1L)),
                    idHdon = idHdon,
                    idFood = mon.idFood,
                    tenFood = "🎁 KM: ${mon.tenFood} (-${formatPhanTramKm(pt)}%)",
                    dviTinh = mon.dviTinh,
                    donGia = -donGiaGiam,
                    soLuong = qty.toDouble(),
                    thanhTienDb = -thanhTienGiam,
                    ghiChu = tenKm,
                    isKmai = 1,
                    idKmai = idKm,
                    ptramKmai = pt
                )
            )
        }
        return result
    }

    /**
     * Tách dòng khuyến mãi cho chi tiết hóa đơn:
     * - Loại `SO_TIEN` (phiếu giảm 50k/100k...): tạo 1 dòng giảm trực tiếp trên toàn hóa đơn (idFood = 0).
     * - Loại `PHAN_TRAM` theo món: chạy vòng lặp `for` tách dòng khuyến mãi riêng cho từng món.
     */
    fun tachDongKhuyenMaiTuOrder(
        items: List<D_FOOD_HDON_CTIET>,
        idHdonOverride: Long = 0L,
        tienGio: Long = 0L
    ): List<D_FOOD_HDON_CTIET> {
        if (!dangBat || !conLuotApDung) return emptyList()
        val regularItems = items.filter { !it.isKhuyenMaiLine && it.soLuong > 0.0 && it.donGia > 0L }
        val tongMon = regularItems.sumOf { it.thanhTien }
        val tongTruocGiam = (tienGio.coerceAtLeast(0L) + tongMon)
        if (tongTruocGiam <= 0L || tongTruocGiam < donToiThieu) return emptyList()

        if (!isPhanTram) {
            val giamTien = giaTri.roundToLong().coerceIn(0L, tongTruocGiam)
            if (giamTien <= 0L) return emptyList()
            val targetHdon = if (idHdonOverride > 0L) idHdonOverride else (regularItems.firstOrNull()?.idHdon ?: 0L)
            return listOf(
                D_FOOD_HDON_CTIET(
                    idHdct = 0L,
                    idHdon = targetHdon,
                    idFood = 0L,
                    tenFood = "🎟️ Giảm HĐ: $tenKm",
                    dviTinh = "Phiếu",
                    donGia = -giamTien,
                    soLuong = 1.0,
                    thanhTienDb = -giamTien,
                    ghiChu = tenKm,
                    isKmai = 1,
                    idKmai = idKm,
                    ptramKmai = 0.0
                )
            )
        }

        val mapPt = mapPhanTramTheoMon
        val legacyIds = idMonSet
        val result = mutableListOf<D_FOOD_HDON_CTIET>()

        for (mon in regularItems) {
            val pt = when {
                mapPt.isNotEmpty() -> mapPt[mon.idFood] ?: 0.0
                legacyIds.isNotEmpty() -> if (mon.idFood in legacyIds) effectiveDefaultPercent else 0.0
                else -> effectiveDefaultPercent
            }.coerceIn(0.0, 100.0)
            if (pt <= 0.0) continue
            val lineTotal = mon.thanhTien
            val thanhTienGiam = ((lineTotal * pt) / 100.0).roundToLong().coerceIn(0L, lineTotal)
            val donGiaGiam = (thanhTienGiam.toDouble() / mon.soLuong.coerceAtLeast(0.001)).roundToLong()
            if (thanhTienGiam <= 0L) continue
            result.add(
                D_FOOD_HDON_CTIET(
                    idHdct = 0L,
                    idHdon = if (idHdonOverride > 0L) idHdonOverride else mon.idHdon,
                    idFood = mon.idFood,
                    tenFood = "🎁 KM: ${mon.tenFood} (-${formatPhanTramKm(pt)}%)",
                    dviTinh = mon.dviTinh,
                    donGia = -donGiaGiam,
                    soLuong = mon.soLuong,
                    thanhTienDb = -thanhTienGiam,
                    ghiChu = tenKm,
                    isKmai = 1,
                    idKmai = idKm,
                    ptramKmai = pt
                )
            )
        }
        return result
    }

    fun tinhTienGiam(items: List<Pair<D_FOOD_MON, Int>>, tongTruocGiam: Long): Long {
        if (!dangBat || !conLuotApDung || tongTruocGiam <= 0L || tongTruocGiam < donToiThieu) return 0L
        if (!isPhanTram && giaTri > 0.0) {
            return giaTri.roundToLong().coerceIn(0L, tongTruocGiam)
        }
        val tongMon = items.sumOf { (m, qty) -> if (qty > 0) m.donGia * qty else 0L }
        val tienGioInferred = (tongTruocGiam - tongMon).coerceAtLeast(0L)
        val lines = tachDongKhuyenMaiTuMonChon(items, tienGio = tienGioInferred)
        return lines.sumOf { -it.thanhTien }.coerceIn(0L, tongTruocGiam)
    }

    fun tinhTienGiamTuOrder(items: List<D_FOOD_HDON_CTIET>, tongTruocGiam: Long): Long {
        if (!dangBat || !conLuotApDung || tongTruocGiam <= 0L || tongTruocGiam < donToiThieu) return 0L
        if (!isPhanTram && giaTri > 0.0) {
            return giaTri.roundToLong().coerceIn(0L, tongTruocGiam)
        }
        val tongMon = items.filter { !it.isKhuyenMaiLine && it.soLuong > 0.0 && it.donGia > 0L }.sumOf { it.thanhTien }
        val tienGioInferred = (tongTruocGiam - tongMon).coerceAtLeast(0L)
        val lines = tachDongKhuyenMaiTuOrder(items, tienGio = tienGioInferred)
        return lines.sumOf { -it.thanhTien }.coerceIn(0L, tongTruocGiam)
    }

    /**
     * Tính dòng khuyến mãi Tầng 2 (Toàn hóa đơn / Voucher) trên số tiền còn lại sau Tầng 1 (Waterfall).
     */
    fun tachDongKhuyenMaiTang2(
        conLaiSauTang1: Long,
        idHdon: Long = 0L,
        isStackedAfterTier1: Boolean = false
    ): List<D_FOOD_HDON_CTIET> {
        if (!dangBat || !conLuotApDung || conLaiSauTang1 <= 0L || conLaiSauTang1 < donToiThieu) return emptyList()
        if (!isPhanTram) {
            val giamTien = giaTri.roundToLong().coerceIn(0L, conLaiSauTang1)
            if (giamTien <= 0L) return emptyList()
            return listOf(
                D_FOOD_HDON_CTIET(
                    idHdct = -idKm.coerceAtLeast(1L),
                    idHdon = idHdon,
                    idFood = 0L,
                    tenFood = "🎟️ Giảm HĐ: $tenKm",
                    dviTinh = "Phiếu",
                    donGia = -giamTien,
                    soLuong = 1.0,
                    thanhTienDb = -giamTien,
                    ghiChu = tenKm,
                    isKmai = 1,
                    idKmai = idKm,
                    ptramKmai = 0.0
                )
            )
        }
        val pt = effectiveDefaultPercent.coerceIn(0.0, 100.0)
        if (pt <= 0.0) return emptyList()
        val giamTien = ((conLaiSauTang1 * pt) / 100.0).roundToLong().coerceIn(0L, conLaiSauTang1)
        if (giamTien <= 0L) return emptyList()
        val suffix = if (isStackedAfterTier1) " (-${formatPhanTramKm(pt)}% sau KM món)" else " (-${formatPhanTramKm(pt)}%)"
        return listOf(
            D_FOOD_HDON_CTIET(
                idHdct = -idKm.coerceAtLeast(1L),
                idHdon = idHdon,
                idFood = 0L,
                tenFood = "🏷️ Giảm HĐ: $tenKm$suffix",
                dviTinh = "HĐ",
                donGia = -giamTien,
                soLuong = 1.0,
                thanhTienDb = -giamTien,
                ghiChu = tenKm,
                isKmai = 1,
                idKmai = idKm,
                ptramKmai = pt
            )
        )
    }

    fun tinhTienGiamTang2TrenNen(conLaiSauTang1: Long): Long {
        if (!dangBat || !conLuotApDung || conLaiSauTang1 <= 0L || conLaiSauTang1 < donToiThieu) return 0L
        return if (!isPhanTram) {
            giaTri.roundToLong().coerceIn(0L, conLaiSauTang1)
        } else {
            val pt = effectiveDefaultPercent.coerceIn(0.0, 100.0)
            ((conLaiSauTang1 * pt) / 100.0).roundToLong().coerceIn(0L, conLaiSauTang1)
        }
    }
}

/**
 * Kết quả tính khuyến mãi cộng dồn 2 tầng (Waterfall):
 *  - Tầng 1: Khuyến mãi theo món tính trên giá gốc từng món.
 *  - Tầng 2: Khuyến mãi toàn hóa đơn / Voucher tính trên số tiền còn lại sau Tầng 1.
 */
data class StackedPromoCalculation(
    val tier1Km: D_KHUYEN_MAI? = null,
    val tier2Km: D_KHUYEN_MAI? = null,
    val tier1Lines: List<D_FOOD_HDON_CTIET> = emptyList(),
    val tier2Lines: List<D_FOOD_HDON_CTIET> = emptyList(),
    val giamTang1: Long = 0L,
    val giamTang2: Long = 0L
) {
    val allLines: List<D_FOOD_HDON_CTIET> get() = tier1Lines + tier2Lines
    val tongGiam: Long get() = (giamTang1 + giamTang2).coerceAtLeast(0L)
    val appliedIds: List<Long>
        get() = listOfNotNull(
            tier1Km?.takeIf { giamTang1 > 0L }?.idKm,
            tier2Km?.takeIf { giamTang2 > 0L }?.idKm
        )
    val combinedLabel: String
        get() = listOfNotNull(
            tier1Km?.takeIf { giamTang1 > 0L }?.tenKm,
            tier2Km?.takeIf { giamTang2 > 0L }?.tenKm
        ).joinToString(" + ")
}

fun canStackTwoPromos(kmA: D_KHUYEN_MAI, kmB: D_KHUYEN_MAI): Boolean {
    if (kmA.idKm == kmB.idKm) return false
    if (kmA.tangKhuyenMai == kmB.tangKhuyenMai) return false
    return kmA.isChoPhepCongDon && kmB.isChoPhepCongDon
}

fun computeStackedPromosFromMonChon(
    selectedPromos: List<D_KHUYEN_MAI>,
    items: List<Pair<D_FOOD_MON, Int>>,
    tongTruocGiam: Long,
    idHdon: Long = 0L
): StackedPromoCalculation {
    val cleanPromos = selectedPromos.distinctBy { it.idKm }
    if (cleanPromos.isEmpty() || tongTruocGiam <= 0L) return StackedPromoCalculation()
    val rawTier1 = cleanPromos.firstOrNull { it.isTangMon }
    val rawTier2 = cleanPromos.firstOrNull { it.isTangHoaDon }
    val allowBoth = rawTier1 != null && rawTier2 != null && canStackTwoPromos(rawTier1, rawTier2)
    val effTier1 = if (allowBoth || rawTier2 == null) rawTier1 else null
    val effTier2 = if (allowBoth || rawTier1 == null) rawTier2 else rawTier2

    val tongMon = items.sumOf { (m, qty) -> if (qty > 0) m.donGia * qty else 0L }
    val tienGio = (tongTruocGiam - tongMon).coerceAtLeast(0L)

    val t1Lines = if (effTier1 != null) effTier1.tachDongKhuyenMaiTuMonChon(items, idHdon = idHdon, tienGio = tienGio) else emptyList()
    val giam1 = t1Lines.sumOf { -it.thanhTien }.coerceIn(0L, tongTruocGiam)
    val conSauT1 = (tongTruocGiam - giam1).coerceAtLeast(0L)

    val t2Lines = if (effTier2 != null && conSauT1 > 0L) {
        effTier2.tachDongKhuyenMaiTang2(conLaiSauTang1 = conSauT1, idHdon = idHdon, isStackedAfterTier1 = giam1 > 0L)
    } else emptyList()
    val giam2 = t2Lines.sumOf { -it.thanhTien }.coerceIn(0L, conSauT1)

    return StackedPromoCalculation(
        tier1Km = effTier1,
        tier2Km = effTier2,
        tier1Lines = t1Lines,
        tier2Lines = t2Lines,
        giamTang1 = giam1,
        giamTang2 = giam2
    )
}

fun computeStackedPromosFromOrder(
    selectedPromos: List<D_KHUYEN_MAI>,
    items: List<D_FOOD_HDON_CTIET>,
    tongTruocGiam: Long,
    idHdon: Long = 0L
): StackedPromoCalculation {
    val cleanPromos = selectedPromos.distinctBy { it.idKm }
    if (cleanPromos.isEmpty() || tongTruocGiam <= 0L) return StackedPromoCalculation()
    val rawTier1 = cleanPromos.firstOrNull { it.isTangMon }
    val rawTier2 = cleanPromos.firstOrNull { it.isTangHoaDon }
    val allowBoth = rawTier1 != null && rawTier2 != null && canStackTwoPromos(rawTier1, rawTier2)
    val effTier1 = if (allowBoth || rawTier2 == null) rawTier1 else null
    val effTier2 = if (allowBoth || rawTier1 == null) rawTier2 else rawTier2

    val regularItems = items.filter { !it.isKhuyenMaiLine && it.soLuong > 0.0 && it.donGia > 0L }
    val tongMon = regularItems.sumOf { it.thanhTien }
    val tienGio = (tongTruocGiam - tongMon).coerceAtLeast(0L)

    val t1Lines = if (effTier1 != null) effTier1.tachDongKhuyenMaiTuOrder(regularItems, idHdonOverride = idHdon, tienGio = tienGio) else emptyList()
    val giam1 = t1Lines.sumOf { -it.thanhTien }.coerceIn(0L, tongTruocGiam)
    val conSauT1 = (tongTruocGiam - giam1).coerceAtLeast(0L)

    val t2Lines = if (effTier2 != null && conSauT1 > 0L) {
        effTier2.tachDongKhuyenMaiTang2(conLaiSauTang1 = conSauT1, idHdon = idHdon, isStackedAfterTier1 = giam1 > 0L)
    } else emptyList()
    val giam2 = t2Lines.sumOf { -it.thanhTien }.coerceIn(0L, conSauT1)

    return StackedPromoCalculation(
        tier1Km = effTier1,
        tier2Km = effTier2,
        tier1Lines = t1Lines,
        tier2Lines = t2Lines,
        giamTang1 = giam1,
        giamTang2 = giam2
    )
}

/**
 * Dòng thống kê hiệu quả & số lượt còn lại của từng Chương trình Khuyến mãi trong Báo cáo chi tiết
 */
@Serializable
data class KhuyenMaiProgramReportRow(
    val idKm: Long = 0L,
    val maKm: String = "",
    val tenKm: String = "",
    val trangThai: Int = 1,
    val soMonApDung: Int = 0,
    val nhanMucGiam: String = "",
    val moTaThoiHan: String = "",
    val moTaThuApDung: String = "",
    val soLuotToiDa: Int = 0,
    val soLuotDaDung: Int = 0,
    val soLuotConLai: Int = -1, // -1 = Không giới hạn
    val soDonTrongKy: Int = 0,
    val doanhThuGocTrongKy: Long = 0L,
    val tienDaKhuyenMaiTrongKy: Long = 0L,
    val doanhThuThucThuTrongKy: Long = 0L,
    val tongTienDaGiamLuyKe: Long = 0L
)

/**
 * Dòng hóa đơn đã thanh toán kèm danh sách món + dòng tách KM từng món (phục vụ Báo cáo chi tiết)
 */
@Serializable
data class PaidInvoiceReportRow(
    val idHdon: Long = 0L,
    val idBan: Long = 0L,
    val tenBan: String = "",
    val tenKhach: String = "",
    val ngayDat: String = "",
    val gioBatDau: String = "",
    val gioKetThuc: String = "",
    val paidAt: Long = 0L,
    val tienGio: Long = 0L,
    val tienDichVuGoc: Long = 0L,
    val tienTruocKm: Long = 0L,
    val giamGia: Long = 0L,
    val tongTien: Long = 0L,
    val idKmai: Long = 0L,
    val appliedKmIds: List<Long> = emptyList(),
    val tenKhuyenMai: String = "",
    val hinhThucTt: String = "TIEN_MAT",
    val nguoiThuTien: String = "",
    val taiKhoanThu: String = "",
    val daThuTien: Boolean = true,
    val daChotTinhTien: Boolean = true,
    val nguoiTinhTien: String = "",
    val daTamThu: Long = 0L,
    val tienMatDaThu: Long = 0L,
    val chuyenKhoanDaThu: Long = 0L,
    val tienKhachDua: Long = 0L,
    val tienThoi: Long = 0L,
    val soLanIn: Int = 0,
    val lanInCuoiLuc: String = "",
    val maThietBi: String = "",
    val tenThietBi: String = "",
    val canhBaoTb: String = "",
    val items: List<LastPaidReceiptItem> = emptyList()
)

/**
 * Bản ghi từng lần in phiếu/hóa đơn trong bảng hoa_don_lich_su_in (theo ID_HDON & STT in)
 */
@Serializable
data class HoaDonPrintLogRow(
    val idIn: Long = 0L,
    val idHdon: Long = 0L,
    val sttIn: Int = 1,
    val lienLabel: String = "",
    val loaiPhieu: String = "TAM_TINH",
    val hinhThucIn: String = "",
    val soBanMayIn: String = "",
    val nguoiIn: String = "",
    val taiKhoanIn: String = "",
    val thoiGianIn: String = "",
    val inLucMs: Long = 0L,
    val maThietBi: String = "",
    val tenThietBi: String = "",
    val canhBaoTb: String = ""
)

/**
 * Tổng hợp Báo cáo Doanh thu & Khuyến mãi chi tiết theo khoảng thời gian
 */
@Serializable
data class DoanhThuKhuyenMaiReport(
    val fromEpochMs: Long = 0L,
    val toEpochMs: Long = 0L,
    val soHoaDonDaThu: Int = 0,
    val soHoaDonCoKhuyenMai: Int = 0,
    val tongDoanhThuGoc: Long = 0L,
    val tongTienDaKhuyenMai: Long = 0L,
    val tongDoanhThuThucThu: Long = 0L,
    val tienMatThucThu: Long = 0L,
    val chuyenKhoanThucThu: Long = 0L,
    val soHoaDonTinhTienChuaThu: Int = 0,
    val tongTienTinhTienChuaThu: Long = 0L,
    val danhSachHoaDonChuaThu: List<PaidInvoiceReportRow> = emptyList(),
    val theoChuongTrinhKm: List<KhuyenMaiProgramReportRow> = emptyList(),
    val danhSachHoaDon: List<PaidInvoiceReportRow> = emptyList()
)

/**
 * Dòng thống kê chi tiết món đã hủy trước khi thu tiền (gắn ID_NVIEN_HUY)
 */
@Serializable
data class CancelledItemReportRow(
    val idHdct: Long = 0L,
    val idHdon: Long = 0L,
    val idBan: Long = 0L,
    val tenBan: String = "",
    val tinhTrangHdon: String = "",
    val idFood: Long = 0L,
    val tenFood: String = "",
    val dviTinh: String = "",
    val donGia: Long = 0L,
    val soLuong: Double = 0.0,
    val thanhTien: Long = 0L,
    val idNvienHuy: Long = 0L,
    val tenNvienHuy: String = "",
    val vaiTroHuy: String = "",
    val tgHuy: String = "",
    val huyLucMs: Long = 0L,
    val lyDoHuy: String = ""
)

@Serializable
data class CancelledByStaffSummary(
    val idNvienHuy: Long = 0L,
    val tenNvienHuy: String = "",
    val vaiTro: String = "",
    val soLanHuy: Int = 0,
    val tongSoLuongHuy: Double = 0.0,
    val tongTienHuy: Long = 0L
)

@Serializable
data class ThongKeHuyMonReport(
    val fromEpochMs: Long = 0L,
    val toEpochMs: Long = Long.MAX_VALUE,
    val tongSoLanHuy: Int = 0,
    val tongSoLuongHuy: Double = 0.0,
    val tongTienHuy: Long = 0L,
    val theoNhanVien: List<CancelledByStaffSummary> = emptyList(),
    val danhSachHuy: List<CancelledItemReportRow> = emptyList()
)

// =============================================================================
// SỔ CHI PHÍ VẬN HÀNH (LƯƠNG NV, MẶT BẰNG, ĐIỆN NƯỚC...) & BÁO CÁO LỢI NHUẬN RÒNG
// =============================================================================

enum class LoaiChiPhiVanHanh(
    val code: String,
    val title: String,
    val shortTitle: String,
    val icon: String,
    val macDinhPhanBoThang: Boolean
) {
    LUONG_NHAN_VIEN("LUONG_NHAN_VIEN", "Lương, Thưởng & Chi phí nhân viên", "Chi phí NV", "👥", true),
    THUE_MAT_BANG("THUE_MAT_BANG", "Tiền thuê mặt bằng", "Mặt bằng", "🏠", true),
    DIEN_NUOC_NET("DIEN_NUOC_NET", "Điện • Nước • Internet / Gas", "Điện nước", "⚡", true),
    MUA_VAT_TU_LE("MUA_VAT_TU_LE", "Mua vặt (đá, ly, túi, vệ sinh...)", "Mua vặt", "🧊", false),
    HAO_HUT_BAO_TRI("HAO_HUT_BAO_TRI", "Sửa chữa • Bảo trì • Hao hụt", "Bảo trì", "🔧", false),
    CHI_PHI_KHAC("CHI_PHI_KHAC", "Chi phí vận hành khác", "Chi khác", "📝", false);

    companion object {
        fun fromCode(code: String): LoaiChiPhiVanHanh =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: CHI_PHI_KHAC
    }
}

@Serializable
data class D_CHI_PHI_VAN_HANH(
    val idChiPhi: Long = 0L,
    val loaiChiPhi: String = LoaiChiPhiVanHanh.CHI_PHI_KHAC.code,
    val tenKhoanChi: String = "",
    val soTien: Long = 0L,
    /** "PHAN_BO_NGAY" (chia đều theo soNgayPhanBo), "PHAN_BO_THANG" (tương thích cũ), hoặc "MOT_LAN" (1 ngày) */
    val chuKyPhanBo: String = "MOT_LAN",
    val kyThangNam: String = "", // VD: "12/2026"
    val idNhanVienNhan: Long = 0L,
    val tenNhanVienNhan: String = "",
    val hinhThucChi: String = "TIEN_MAT",
    val ngayChi: String = "",
    val ghiChu: String = "",
    val nguoiTao: String = "",
    val createdAt: Long = 0L,
    /** Tổng số ngày phân bổ chi phí (>= 1). VD: 1 tháng = 30, 1.5 tháng = 45, 6 tháng = 180, chi lẻ trong ngày = 1 */
    val soNgayPhanBo: Int = 1,
    /** Ngày bắt đầu phân bổ (LocalDate.toEpochDays()) */
    val tuNgayEpochDay: Int = 0,
    /** Ngày kết thúc phân bổ (bao gồm ngày cuối = tuNgayEpochDay + soNgayPhanBo - 1) */
    val denNgayEpochDay: Int = 0,
    /** Nhãn mô tả khoảng thời gian người dùng đã chọn: VD "1 tháng (30 ngày)", "6 tháng (180 ngày)", "1.5 tháng (45 ngày)" */
    val nhanKhoangThoiGian: String = ""
) {
    val isPhanBoThang: Boolean
        get() = chuKyPhanBo.equals("PHAN_BO_THANG", ignoreCase = true)

    val isPhanBoNhieuNgay: Boolean
        get() = soNgayPhanBo > 1 || chuKyPhanBo.equals("PHAN_BO_NGAY", ignoreCase = true) || isPhanBoThang

    val effectiveDays: Int
        get() = when {
            soNgayPhanBo > 0 -> soNgayPhanBo
            isPhanBoThang -> 30
            else -> 1
        }

    /** Mức chi phí trung bình mỗi ngày (tự động lấy tổng tiền chia số ngày) */
    val chiPhiMoiNgay: Long
        get() = kotlin.math.round(soTien.toDouble() / effectiveDays.toDouble()).toLong()

    fun isHieuLucVaoNgay(epochDay: Int): Boolean {
        if (tuNgayEpochDay > 0 && soNgayPhanBo > 0) {
            val endDay = if (denNgayEpochDay >= tuNgayEpochDay) denNgayEpochDay else (tuNgayEpochDay + soNgayPhanBo - 1)
            return epochDay in tuNgayEpochDay..endDay
        }
        return false
    }
}

@Serializable
data class LoiNhuanNgayRow(
    val epochDay: Int = 0,
    val ngayDisplay: String = "",
    val soHoaDon: Int = 0,
    val doanhThuThuan: Long = 0L,
    val giaVon: Long = 0L,
    val laiGop: Long = 0L,
    val chiPhiPhanBoNgay: Long = 0L,
    val haoHutKhoNgay: Long = 0L,
    val loiNhuanRongNgay: Long = 0L
)

@Serializable
data class LoiNhuanRongReport(
    val fromEpochMs: Long = 0L,
    val toEpochMs: Long = Long.MAX_VALUE,
    val soNgayTrongKy: Int = 1,
    val soHoaDonDaThu: Int = 0,
    val doanhThuGop: Long = 0L,
    val tongKhuyenMai: Long = 0L,
    val doanhThuThuan: Long = 0L,
    val giaVonHangBan: Long = 0L,
    val soDongChuaCoGiaVon: Int = 0,
    val laiGop: Long = 0L,
    val chiPhiLuongNhanVien: Long = 0L,
    val chiPhiLuongDinhMucChuaChi: Long = 0L,
    val chiPhiMatBang: Long = 0L,
    val chiPhiDienNuocNet: Long = 0L,
    val chiPhiKhac: Long = 0L,
    /** Hao hụt xuất hủy / xuất nội bộ / kiểm kê thiếu kho phát sinh trong kỳ */
    val chiPhiHaoHutKho: Long = 0L,
    /** Tổng tiền vốn nhập hàng/nguyên liệu qua phiếu nhập kho trong kỳ (tham chiếu dòng tiền) */
    val tongTienNhapKhoTrongKy: Long = 0L,
    /** Tổng chi phí vận hành tính vào kỳ này (đã tự động chia ngày theo từng khoảng thời gian sử dụng + hao hụt kho) */
    val tongChiPhiTinhLoiNhuan: Long = 0L,
    /** Tổng tiền thực xuất chi phát sinh trong khoảng thời gian chọn */
    val tongThucChiTrongKy: Long = 0L,
    val loiNhuanRong: Long = 0L,
    val tySuatLoiNhuanRongPct: Double = 0.0,
    /** Tổng mức chi phí chia ngày đang áp dụng cho riêng ngày Hôm nay */
    val chiPhiMoiNgayHomNay: Long = 0L,
    /** Số khoản chi đang còn hiệu lực phân bổ trong ngày Hôm nay */
    val soKhoanDangPhanBoHomNay: Int = 0,
    val danhSachChiPhi: List<D_CHI_PHI_VAN_HANH> = emptyList(),
    /** Bảng bóc tách doanh thu - chi phí chia ngày - lợi nhuận ròng theo từng ngày (tối đa 31 ngày gần nhất trong kỳ) */
    val theoTungNgay: List<LoiNhuanNgayRow> = emptyList()
)

@Serializable
data class InitialStockInputItem(
    val idTarget: Long,
    val ten: String,
    val dviTinh: String,
    val slTonMoi: Double,
    val giaVonMoi: Long
)

@Serializable(with = ChiTietSanResponseSerializer::class)
data class ChiTietSanResponse(
    val san: D_FOOD_BAN? = null,
    val hdon: D_FOOD_HDON? = null,
    val chiTietMon: List<D_FOOD_HDON_CTIET> = emptyList(),
    val soPhutChoi: Long = 0,
    val tienGio: Long = 0,
    val tienDichVu: Long = 0,
    val tongTien: Long = 0,
    val daTamThu: Long = 0,
    val conPhaiThu: Long = 0,
    val daChotTinhTien: Int = 0,
    val nguoiTinhTien: String = "",
    val danhSachTamThu: List<D_PHIEU_THU> = emptyList(),
    val idKmai: Long = 0L,
    val appliedKmIds: List<Long> = emptyList(),
    val tenKhuyenMai: String = "",
    val tienDichVuGoc: Long = 0L,
    val giamGiaKm: Long = 0L,
    val idMonTinhGio: Long = 0L,
    val tenMonTinhGio: String = "",
    val moTaTienGio: String = ""
)

object ChiTietSanResponseSerializer : KSerializer<ChiTietSanResponse> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("ChiTietSanResponse")

    override fun deserialize(decoder: Decoder): ChiTietSanResponse {
        val jsonInput = decoder as? JsonDecoder ?: return ChiTietSanResponse()
        val jo = jsonInput.decodeJsonElement().jsonObject

        fun findLong(vararg keys: String): Long {
            for (k in keys) {
                if (jo.containsKey(k)) return jo[k].asLong()
            }
            return 0L
        }

        val san = jo["san"]?.let {
            if (it is JsonObject) jsonInput.json.decodeFromJsonElement(D_FOOD_BANSerializer, it) else null
        }
        val hdon = jo["hdon"]?.let {
            if (it is JsonObject) jsonInput.json.decodeFromJsonElement(D_FOOD_HDONSerializer, it) else null
        }
        val chiTietMon = jo["chiTietMon"]?.let {
            if (it is JsonArray) {
                it.mapNotNull { item ->
                    if (item is JsonObject) jsonInput.json.decodeFromJsonElement(D_FOOD_HDON_CTIETSerializer, item) else null
                }
            } else emptyList()
        } ?: emptyList()

        val danhSachTamThu = jo["danhSachTamThu"]?.let {
            if (it is JsonArray) {
                it.mapNotNull { item ->
                    if (item is JsonObject) runCatching { jsonInput.json.decodeFromJsonElement(D_PHIEU_THU.serializer(), item) }.getOrNull() else null
                }
            } else emptyList()
        } ?: emptyList()

        val soPhutChoi = findLong("soPhutChoi", "SO_PHUT_CHOI", "so_phut_choi")
        val tienGio = findLong("tienGio", "TIEN_GIO", "tien_gio")
        val tienDichVu = findLong("tienDichVu", "TIEN_DICH_VU", "tien_dich_vu")
        val tongTien = findLong("tongTien", "TONG_TIEN", "tong_tien")
        val daTamThu = findLong("daTamThu", "DA_TAM_THU", "da_tam_thu")
        val conPhaiThu = jo["conPhaiThu"]?.asLong() ?: (tongTien - daTamThu).coerceAtLeast(0L)
        val daChotTinhTien = jo["daChotTinhTien"]?.asInt() ?: 0
        val nguoiTinhTien = jo["nguoiTinhTien"]?.asString() ?: ""
        val idKmai = findLong("idKmai", "id_kmai", "ID_KMAI")
        val appliedKmIds = jo["appliedKmIds"]?.let { elem ->
            if (elem is JsonArray) elem.mapNotNull { it.asLong().takeIf { id -> id > 0L } }.distinct()
            else emptyList()
        }?.ifEmpty { if (idKmai > 0L) listOf(idKmai) else emptyList() }
            ?: (if (idKmai > 0L) listOf(idKmai) else emptyList())
        val tenKhuyenMai = jo["tenKhuyenMai"]?.asString() ?: ""
        val tienDichVuGoc = findLong("tienDichVuGoc", "tien_dich_vu_goc")
        val giamGiaKm = findLong("giamGiaKm", "giam_gia_km")
        val idMonTinhGio = findLong("idMonTinhGio", "id_mon_tinh_gio")
        val tenMonTinhGio = jo["tenMonTinhGio"]?.asString() ?: ""
        val moTaTienGio = jo["moTaTienGio"]?.asString() ?: ""

        return ChiTietSanResponse(
            san = san,
            hdon = hdon,
            chiTietMon = chiTietMon,
            soPhutChoi = soPhutChoi,
            tienGio = tienGio,
            tienDichVu = tienDichVu,
            tongTien = tongTien,
            daTamThu = daTamThu,
            conPhaiThu = conPhaiThu,
            daChotTinhTien = daChotTinhTien,
            nguoiTinhTien = nguoiTinhTien,
            danhSachTamThu = danhSachTamThu,
            idKmai = idKmai,
            appliedKmIds = appliedKmIds,
            tenKhuyenMai = tenKhuyenMai,
            tienDichVuGoc = tienDichVuGoc,
            giamGiaKm = giamGiaKm,
            idMonTinhGio = idMonTinhGio,
            tenMonTinhGio = tenMonTinhGio,
            moTaTienGio = moTaTienGio
        )
    }

    override fun serialize(encoder: Encoder, value: ChiTietSanResponse) {
        val jsonOutput = encoder as? JsonEncoder ?: return
        val jo = buildJsonObject {
            value.san?.let { put("san", jsonOutput.json.encodeToJsonElement(D_FOOD_BANSerializer, it)) }
            value.hdon?.let { put("hdon", jsonOutput.json.encodeToJsonElement(D_FOOD_HDONSerializer, it)) }
            put("chiTietMon", buildJsonArray {
                value.chiTietMon.forEach { add(jsonOutput.json.encodeToJsonElement(D_FOOD_HDON_CTIETSerializer, it)) }
            })
            put("soPhutChoi", value.soPhutChoi)
            put("tienGio", value.tienGio)
            put("tienDichVu", value.tienDichVu)
            put("tongTien", value.tongTien)
            put("daTamThu", value.daTamThu)
            put("conPhaiThu", value.conPhaiThu)
            put("daChotTinhTien", value.daChotTinhTien)
            put("nguoiTinhTien", value.nguoiTinhTien)
            put("idKmai", value.idKmai)
            put("appliedKmIds", buildJsonArray {
                val ids = value.appliedKmIds.ifEmpty { if (value.idKmai > 0L) listOf(value.idKmai) else emptyList() }
                ids.forEach { add(JsonPrimitive(it)) }
            })
            put("tenKhuyenMai", value.tenKhuyenMai)
            put("tienDichVuGoc", value.tienDichVuGoc)
            put("giamGiaKm", value.giamGiaKm)
            put("idMonTinhGio", value.idMonTinhGio)
            put("tenMonTinhGio", value.tenMonTinhGio)
            put("moTaTienGio", value.moTaTienGio)
            put("danhSachTamThu", buildJsonArray {
                value.danhSachTamThu.forEach { add(jsonOutput.json.encodeToJsonElement(D_PHIEU_THU.serializer(), it)) }
            })
        }
        jsonOutput.encodeJsonElement(jo)
    }
}

/**
 * Trạng thái phê duyệt thiết bị nhân viên (dùng để gắn tài khoản với điện thoại/máy tính chống dùng chung user).
 */
object StaffDeviceStatus {
    const val CHO_DUYET = "CHO_DUYET"
    const val DA_DUYET = "DA_DUYET"
    const val DA_KHOA = "DA_KHOA"
}

/**
 * Chính sách kiểm tra mã thiết bị khi đăng nhập / Tính tiền / Tạm thu / Thu tiền.
 */
object DeviceBindingPolicy {
    const val CANH_BAO = "CANH_BAO"
    const val CHAN_NGHIEM = "CHAN_NGHIEM"
}

@Serializable
data class StaffDeviceRecord(
    val maThietBi: String = "",
    val tenThietBi: String = "",
    val idNhanVienGan: Long = 0L,
    val taiKhoanGan: String = "",
    val tenNvienGan: String = "",
    val trangThai: String = StaffDeviceStatus.CHO_DUYET,
    val isMayChu: Boolean = false,
    val lastUser: String = "",
    val lastIp: String = "",
    val lastSeenMs: Long = 0L,
    val createdAt: Long = 0L,
    val ghiChu: String = "",
    val soLanLech: Int = 0
) {
    val isApproved: Boolean get() = trangThai == StaffDeviceStatus.DA_DUYET
    val isPending: Boolean get() = trangThai == StaffDeviceStatus.CHO_DUYET
    val isLocked: Boolean get() = trangThai == StaffDeviceStatus.DA_KHOA
}

@Serializable
data class DeviceRegistrySnapshot(
    val policy: String = DeviceBindingPolicy.CANH_BAO,
    val devices: List<StaffDeviceRecord> = emptyList()
)
