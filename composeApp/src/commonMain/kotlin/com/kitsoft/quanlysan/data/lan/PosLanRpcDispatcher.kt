package com.kitsoft.quanlysan.data.lan

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.local.LocalKhoService
import com.kitsoft.quanlysan.data.local.LocalNccService
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.SystemLogEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.*

/**
 * Bộ điều phối RPC trên Máy quầy: nhận yêu cầu từ điện thoại qua HTTP POST /pos/rpc,
 * thực thi trực tiếp vào SQLite của máy chủ (1 nơi ghi duy nhất), chống ghi trùng bằng requestId,
 * và phát tín hiệu SSE siêu nhẹ qua PosChangeBus.
 */
object PosLanRpcDispatcher {

    private val dedupMutex = Mutex()
    private val recentResponses = LinkedHashMap<String, PosRpcResponse>(256)
    private const val MAX_DEDUP_ENTRIES = 500
    private val hostAutoPrintScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + AppDiagnosticLogger.coroutineExceptionHandler("HostAutoPrint")
    )

    private fun hostNowPrintTimestamp(): String {
        val dt = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val d = dt.dayOfMonth.toString().padStart(2, '0')
        val m = dt.monthNumber.toString().padStart(2, '0')
        val hh = dt.hour.toString().padStart(2, '0')
        val mm = dt.minute.toString().padStart(2, '0')
        return "$d/$m/${dt.year} $hh:$mm"
    }

    private fun triggerHostAutoPrintOnTinhTien(idBan: Long, cashierName: String, copies: Int) {
        if (idBan <= 0L || copies <= 0) return
        hostAutoPrintScope.launch {
            runCatching {
                val detail = LocalSqliteService.getChiTietSan(idBan)
                val regularItems = detail.chiTietMon.filter { !it.isKhuyenMaiLine }
                if (regularItems.isEmpty() && detail.tienGio <= 0L) return@runCatching

                val sanInfo = detail.san
                val phut = detail.soPhutChoi
                val durationLabel = if (phut > 0L) "${phut / 60}h ${phut % 60}m" else sanInfo?.thoiGianDaChoi.orEmpty()
                val wifiNote = if (ShopPreferences.wifiName.isNotBlank()) {
                    "Wifi: ${ShopPreferences.wifiName} - Pass: ${ShopPreferences.wifiPass}"
                } else ""
                val activeFmt = ShopPreferences.invoicePaperFormat
                val receipt = com.kitsoft.quanlysan.printer.ReceiptData(
                    tieuDe = "PHIẾU TẠM TÍNH",
                    tenQuan = ShopPreferences.shopName.ifBlank { "QUẢN LÝ QUÁN POS" },
                    diaChi = ShopPreferences.shopAddress,
                    sdtHotline = ShopPreferences.shopHotline,
                    tenSan = sanInfo?.tenBan.orEmpty(),
                    tenKhach = sanInfo?.khachDangThue?.ifBlank { "Khách lẻ" } ?: "Khách lẻ",
                    sdtKhach = sanInfo?.sdtKhach.orEmpty(),
                    idBan = idBan,
                    idHdon = sanInfo?.idHdonHienTai ?: 0L,
                    ngayIn = hostNowPrintTimestamp(),
                    gioVao = sanInfo?.tgBatDau.orEmpty(),
                    thoiLuongChoi = durationLabel,
                    tienGio = detail.tienGio,
                    items = regularItems.map {
                        com.kitsoft.quanlysan.printer.ReceiptItem(
                            tenFood = it.tenFood,
                            dviTinh = it.dviTinh,
                            soLuong = it.soLuongInt,
                            donGia = it.donGia,
                            thanhTien = it.thanhTien
                        )
                    },
                    tongTienMon = detail.tienDichVuGoc,
                    giamGia = detail.giamGiaKm,
                    tenKhuyenMai = detail.tenKhuyenMai,
                    tongCong = detail.tongTien,
                    daTamThu = detail.daTamThu,
                    conPhaiThu = detail.conPhaiThu,
                    thuNgan = cashierName.ifBlank { detail.nguoiTinhTien },
                    hinhThucThanhToan = "Tiền mặt",
                    daThuTien = false,
                    ghiChu = wifiNote,
                    loiChao = ShopPreferences.greeting.ifBlank { "Cảm ơn Quý khách & Hẹn gặp lại!" },
                    logoPath = ShopPreferences.shopLogoPath,
                    isTabularInvoiceLayout = ShopPreferences.isTabularLayoutPreferred(),
                    paperFormatCode = activeFmt.code
                )
                val printMsg = com.kitsoft.quanlysan.printer.PosPrinterService.printSilentlyOnLocalHost(
                    receipt = receipt,
                    clientPaperFormatCode = activeFmt.code,
                    copies = copies
                ).getOrThrow()
                AppDiagnosticLogger.info("HOST_AUTO_PRINT", "Tự in Phiếu tạm tính bàn #$idBan ($copies phiếu): $printMsg")
            }.onFailure { err ->
                AppDiagnosticLogger.warn("HOST_AUTO_PRINT", "Chưa tự in được Phiếu tạm tính bàn #$idBan trên Máy chủ: ${err.message}", err)
            }
        }
    }

    private fun triggerHostAutoPrintOnThuTien(
        idBan: Long,
        prePayDetail: ChiTietSanResponse?,
        fallbackCashier: String,
        fallbackMethod: String,
        copies: Int
    ) {
        if (idBan <= 0L || copies <= 0) return
        hostAutoPrintScope.launch {
            runCatching {
                val paidInfo = LocalSqliteService.getLastPaidReceipt(idBan) ?: return@runCatching
                val regularItems = paidInfo.items.filter { !it.isKhuyenMaiLine }
                val tienGio = prePayDetail?.tienGio ?: 0L
                if (regularItems.isEmpty() && tienGio <= 0L) return@runCatching

                val phut = prePayDetail?.soPhutChoi ?: 0L
                val durationLabel = if (phut > 0L) "${phut / 60}h ${phut % 60}m" else prePayDetail?.san?.thoiGianDaChoi.orEmpty()
                val wifiNote = if (ShopPreferences.wifiName.isNotBlank()) {
                    "Wifi: ${ShopPreferences.wifiName} - Pass: ${ShopPreferences.wifiPass}"
                } else ""
                val printNow = hostNowPrintTimestamp()
                val activeFmt = ShopPreferences.invoicePaperFormat
                val methodCode = paidInfo.hinhThucTt.ifBlank { fallbackMethod }
                val receipt = com.kitsoft.quanlysan.printer.ReceiptData(
                    tieuDe = "HOÁ ĐƠN THANH TOÁN",
                    tenQuan = ShopPreferences.shopName.ifBlank { "QUẢN LÝ QUÁN POS" },
                    diaChi = ShopPreferences.shopAddress,
                    sdtHotline = ShopPreferences.shopHotline,
                    tenSan = paidInfo.tenBan.ifBlank { prePayDetail?.san?.tenBan.orEmpty() },
                    tenKhach = prePayDetail?.san?.khachDangThue?.ifBlank { "Khách lẻ" } ?: "Khách lẻ",
                    sdtKhach = prePayDetail?.san?.sdtKhach.orEmpty(),
                    idBan = idBan,
                    idHdon = paidInfo.idHdon,
                    ngayIn = "${paidInfo.ngayDat} ${paidInfo.gioKetThuc}".trim().ifBlank { printNow },
                    gioVao = prePayDetail?.san?.tgBatDau.orEmpty(),
                    gioRa = if (!prePayDetail?.san?.tgBatDau.isNullOrBlank()) printNow else "",
                    thoiLuongChoi = durationLabel,
                    tienGio = tienGio,
                    items = regularItems.map { item ->
                        com.kitsoft.quanlysan.printer.ReceiptItem(
                            tenFood = item.tenFood,
                            dviTinh = item.dviTinh,
                            soLuong = item.soLuong.toInt().coerceAtLeast(1),
                            donGia = item.donGia,
                            thanhTien = item.thanhTien
                        )
                    },
                    tongTienMon = regularItems.sumOf { it.thanhTien },
                    giamGia = paidInfo.giamGia,
                    tenKhuyenMai = paidInfo.tenKhuyenMai,
                    tongCong = paidInfo.tongTien,
                    daTamThu = 0L,
                    conPhaiThu = 0L,
                    thuNgan = paidInfo.nguoiThuTien.ifBlank { fallbackCashier },
                    hinhThucThanhToan = if (methodCode == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt",
                    daThuTien = true,
                    ghiChu = wifiNote,
                    loiChao = ShopPreferences.greeting.ifBlank { "Cảm ơn Quý khách & Hẹn gặp lại!" },
                    logoPath = ShopPreferences.shopLogoPath,
                    isTabularInvoiceLayout = ShopPreferences.isTabularLayoutPreferred(),
                    paperFormatCode = activeFmt.code
                )
                val printMsg = com.kitsoft.quanlysan.printer.PosPrinterService.printSilentlyOnLocalHost(
                    receipt = receipt,
                    clientPaperFormatCode = activeFmt.code,
                    copies = copies
                ).getOrThrow()
                AppDiagnosticLogger.info("HOST_AUTO_PRINT", "Tự in Hóa đơn thanh toán bàn #$idBan ($copies phiếu): $printMsg")
            }.onFailure { err ->
                AppDiagnosticLogger.warn("HOST_AUTO_PRINT", "Chưa tự in được Hóa đơn thanh toán bàn #$idBan trên Máy chủ: ${err.message}", err)
            }
        }
    }

    private fun JsonObject.str(key: String, default: String = ""): String =
        this[key]?.jsonPrimitive?.contentOrNull ?: default

    private fun JsonObject.lng(key: String, default: Long = 0L): Long =
        this[key]?.jsonPrimitive?.longOrNull
            ?: this[key]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            ?: default

    private fun JsonObject.int(key: String, default: Int = 0): Int =
        this[key]?.jsonPrimitive?.intOrNull
            ?: this[key]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: default

    private fun JsonObject.dbl(key: String, default: Double = 0.0): Double =
        this[key]?.jsonPrimitive?.doubleOrNull
            ?: this[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            ?: default

    private fun JsonObject.bool(key: String, default: Boolean = false): Boolean =
        this[key]?.jsonPrimitive?.booleanOrNull
            ?: this[key]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
            ?: default

    private suspend fun ensureOfflineInvoiceNotAlreadyPaid(
        fromOutbox: Boolean,
        requestedHdon: Long,
        currentActiveHdon: Long
    ) {
        if (!fromOutbox || requestedHdon <= 0L || requestedHdon == currentActiveHdon) return
        val status = LocalSqliteService.getInvoiceStatus(requestedHdon)
        if (status == "DA_THANH_TOAN") {
            throw IllegalStateException(
                "Hóa đơn cũ #$requestedHdon đã thanh toán xong trong lúc điện thoại mất Wi-Fi — đã chặn gộp nhầm món vào lượt khách sau!"
            )
        }
    }

    private suspend fun requireAnyStaffPermission(actorUsername: String, vararg perms: StaffPermission) {
        if (actorUsername.isBlank() || perms.isEmpty()) return
        var lastErr: Throwable? = null
        for (p in perms) {
            val res = runCatching { LocalSqliteService.requireStaffPermission(actorUsername, p) }
            if (res.isSuccess) return
            lastErr = res.exceptionOrNull()
        }
        throw (lastErr ?: IllegalStateException("Nhân viên '$actorUsername' không đủ quyền thực hiện thao tác này!"))
    }

    suspend fun dispatch(req: PosRpcRequest): PosRpcResponse {
        val rid = req.rid.trim()
        if (rid.isNotEmpty()) {
            val cached = dedupMutex.withLock {
                recentResponses.remove(rid)?.also { recentResponses[rid] = it }
            }
            if (cached != null) return cached
        }

        val response = try {
            val a = req.a
            var mutatedScope: String? = null
            val verifiedActor = if (req.m != "login" && req.m != "getServerBusinessConfig" && req.st.isNotBlank()) {
                LocalSqliteService.verifyLanSessionTokenOrThrow(req.st)
            } else ""
            val actor = verifiedActor.ifBlank { a.str("actorUsername") }

            val resultElement: JsonElement = when (req.m) {
                // ==================== XÁC THỰC & CẤU HÌNH MÁY CHỦ ====================
                "login" -> {
                    val user = LocalSqliteService.login(
                        maQuan = a.str("maQuan", "QUAN01"),
                        taiKhoan = a.str("taiKhoan", "admin"),
                        matKhau = a.str("matKhau", "123456")
                    )
                    val token = LocalSqliteService.issueLanSessionToken(user.tenDangNhap)
                    val baseObj = PosJson.encodeToJsonElement(D_NHANVIEN.serializer(), user.copy(matKhau = "")).jsonObject
                    JsonObject(baseObj + ("lanSessionToken" to JsonPrimitive(token)))
                }

                "getServerBusinessConfig" -> {
                    buildJsonObject {
                        put("businessModel", AppConfig.businessModel.name)
                        put("unitTitle", ThemePreferences.tenDonVi)
                        put("unitLower", ThemePreferences.tenDonViThuong)
                        put("shopName", ShopPreferences.shopName)
                        put("cheDo", com.kitsoft.quanlysan.config.OperatingMode.cheDo.code)
                        put("flags", com.kitsoft.quanlysan.config.OperatingMode.encodeFlags())
                        put("usePrinter", ShopPreferences.usePrinter)
                        put("printCopiesTinhTien", ShopPreferences.printCopiesTinhTien)
                        put("printCopiesThuTien", ShopPreferences.printCopiesThuTien)
                        put("paperFormat", ShopPreferences.invoicePaperFormat.code)
                    }
                }

                "setServerOperatingMode" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.QUAN_LY_NHAN_SU)
                    val modeStr = a.str("cheDo")
                    val bmStr = a.str("businessModel")
                    if (bmStr.isNotBlank()) {
                        runCatching { AppConfig.updateBusinessModel(com.kitsoft.quanlysan.config.BusinessModel.valueOf(bmStr)) }
                    }
                    if (modeStr.isNotBlank()) {
                        val mode = com.kitsoft.quanlysan.config.CheDoVanHanh.fromCode(modeStr)
                        com.kitsoft.quanlysan.config.OperatingMode.applyPreset(mode)
                    }
                    val flagCode = a.str("flagCode")
                    if (flagCode.isNotBlank()) {
                        com.kitsoft.quanlysan.config.TinhNang.fromCode(flagCode)?.let { f ->
                            com.kitsoft.quanlysan.config.OperatingMode.setFlag(f, a.bool("flagOn", false))
                        }
                    }
                    mutatedScope = PosChangeBus.SCOPE_CONFIG
                    buildJsonObject {
                        put("businessModel", AppConfig.businessModel.name)
                        put("cheDo", com.kitsoft.quanlysan.config.OperatingMode.cheDo.code)
                        put("flags", com.kitsoft.quanlysan.config.OperatingMode.encodeFlags())
                    }
                }

                // ==================== NHÂN VIÊN, PHÂN QUYỀN & SỔ THU QUỸ ====================
                "getDanhSachNhanVien" -> {
                    val list = LocalSqliteService.getDanhSachNhanVien()
                    PosJson.encodeToJsonElement(ListSerializer(D_NHANVIEN.serializer()), list)
                }

                "saveNhanVien" -> {
                    val nvElem = a["nv"] ?: throw IllegalArgumentException("Thiếu dữ liệu nhân viên")
                    val nv = PosJson.decodeFromJsonElement(D_NHANVIEN.serializer(), nvElem)
                    val saved = LocalSqliteService.saveNhanVien(
                        nv = nv,
                        matKhauMoi = a.str("matKhauMoi"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_NHAN_SU
                    PosJson.encodeToJsonElement(D_NHANVIEN.serializer(), saved)
                }

                "deleteOrToggleNhanVien" -> {
                    val mode = LocalSqliteService.deleteOrToggleNhanVien(
                        idNhanVien = a.lng("idNhanVien"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_NHAN_SU
                    JsonPrimitive(mode)
                }

                "doiMatKhauCaNhan" -> {
                    val targetTk = verifiedActor.ifBlank { a.str("taiKhoan") }
                    val ok = LocalSqliteService.doiMatKhauCaNhan(
                        taiKhoan = targetTk,
                        matKhauCu = a.str("matKhauCu"),
                        matKhauMoi = a.str("matKhauMoi")
                    )
                    val refreshedToken = if (ok) LocalSqliteService.issueLanSessionToken(targetTk) else ""
                    if (refreshedToken.isNotBlank()) JsonPrimitive(refreshedToken) else JsonPrimitive(ok)
                }

                "getPhieuThuList" -> {
                    val list = LocalSqliteService.getPhieuThuList(
                        fromEpochMs = a.lng("fromEpochMs", 0L),
                        toEpochMs = a.lng("toEpochMs", Long.MAX_VALUE),
                        taiKhoanNv = a.str("taiKhoanNv"),
                        chuaBanGiaoOnly = a.bool("chuaBanGiaoOnly"),
                        limit = a.int("limit", 500)
                    )
                    PosJson.encodeToJsonElement(ListSerializer(D_PHIEU_THU.serializer()), list)
                }

                "getStaffCollectionSummaries" -> {
                    val list = LocalSqliteService.getStaffCollectionSummaries(
                        fromEpochMs = a.lng("fromEpochMs", 0L),
                        toEpochMs = a.lng("toEpochMs", Long.MAX_VALUE)
                    )
                    PosJson.encodeToJsonElement(ListSerializer(StaffCollectionSummary.serializer()), list)
                }

                "xacNhanBanGiaoThu" -> {
                    val bg = LocalSqliteService.xacNhanBanGiaoThu(
                        taiKhoanNv = a.str("taiKhoanNv"),
                        tienThucNop = a.lng("tienThucNop"),
                        ghiChu = a.str("ghiChu"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_NHAN_SU
                    PosJson.encodeToJsonElement(D_BAN_GIAO_THU.serializer(), bg)
                }

                "getLichSuBanGiaoThu" -> {
                    val list = LocalSqliteService.getLichSuBanGiaoThu(a.int("limit", 200))
                    PosJson.encodeToJsonElement(ListSerializer(D_BAN_GIAO_THU.serializer()), list)
                }

                // ==================== BÀN / SÂN & HÓA ĐƠN ====================
                "getDanhSachSan" -> {
                    val list = LocalSqliteService.getDanhSachSan(
                        loaiSan = a.str("loaiSan", "TAT_CA"),
                        tinhTrang = a.str("tinhTrang", "TAT_CA"),
                        search = a.str("search", "")
                    )
                    PosJson.encodeToJsonElement(ListSerializer(D_FOOD_BANSerializer), list)
                }

                "themSan" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC)
                    val ok = LocalSqliteService.themSan(
                        tenBan = a.str("tenBan"),
                        loaiSan = a.str("loaiSan", "CAFE"),
                        kichThuoc = a.str("kichThuoc"),
                        soCho = a.int("soCho", 4),
                        donGiaGio = a.lng("donGiaGio"),
                        idMonMdinh = a.lng("idMonMdinh"),
                        tenMonMdinh = a.str("tenMonMdinh"),
                        tenKvuc = a.str("tenKvuc"),
                        viTri = a.str("viTri"),
                        stt = a.int("stt"),
                        isMangVe = a.int("isMangVe"),
                        ghiChu = a.str("ghiChu")
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "suaSan" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC)
                    val ok = LocalSqliteService.suaSan(
                        idBan = a.lng("idBan"),
                        tenBan = a.str("tenBan"),
                        loaiSan = a.str("loaiSan", "CAFE"),
                        kichThuoc = a.str("kichThuoc"),
                        soCho = a.int("soCho", 4),
                        donGiaGio = a.lng("donGiaGio"),
                        idMonMdinh = a.lng("idMonMdinh"),
                        tenMonMdinh = a.str("tenMonMdinh"),
                        tenKvuc = a.str("tenKvuc"),
                        viTri = a.str("viTri"),
                        stt = a.int("stt"),
                        isMangVe = a.int("isMangVe"),
                        ghiChu = a.str("ghiChu"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "xoaSan" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC)
                    val ok = LocalSqliteService.xoaSan(
                        idBan = a.lng("idBan"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "ensureWalkInTable" -> {
                    val ban = LocalSqliteService.ensureWalkInTableChiBanHang()
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    PosJson.encodeToJsonElement(D_FOOD_BANSerializer, ban)
                }

                "renameSan" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC)
                    val ok = LocalSqliteService.renameSan(a.lng("idBan"), a.str("newName"))
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "huyMoSan" -> {
                    requireAnyStaffPermission(actor, StaffPermission.GIAM_XOA_MON, StaffPermission.MO_BAN_GOI_MON)
                    val ok = LocalSqliteService.huyMoSan(a.lng("idBan"))
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "getLastPaidReceipt" -> {
                    val rec = LocalSqliteService.getLastPaidReceipt(a.lng("idBan", 0L))
                    if (rec == null) JsonNull else PosJson.encodeToJsonElement(LastPaidReceiptInfo.serializer(), rec)
                }

                "updateSanOrder" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC)
                    val ids = a["orderedIds"]?.jsonArray?.mapNotNull { it.jsonPrimitive.longOrNull } ?: emptyList()
                    val ok = LocalSqliteService.updateSanOrder(ids)
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "moSan" -> {
                    val idBan = a.lng("idBan")
                    val current = LocalSqliteService.getChiTietSan(idBan).san
                    // Nếu bàn đã mở trước đó (do gửi lại từ hàng đợi offline), trả về ngay idHdon hiện tại để không mở trùng
                    val hdonId = if (current != null && current.tinhTrangStr == "DANG_THUE" && current.idHdonHienTai > 0L) {
                        current.idHdonHienTai
                    } else {
                        val created = LocalSqliteService.moSan(
                            idBan = idBan,
                            tenKhach = a.str("tenKhach"),
                            sdt = a.str("sdt"),
                            gioBd = a.str("gioBd"),
                            actorUsername = actor,
                            actorName = a.str("actorName")
                        )
                        mutatedScope = PosChangeBus.SCOPE_SAN
                        created
                    }
                    JsonPrimitive(hdonId)
                }

                "themMon" -> {
                    val idBan = a.lng("idBan")
                    val requestedHdon = a.lng("idHdon")
                    val currentSan = if (idBan > 0L) LocalSqliteService.getChiTietSan(idBan).san else null
                    val currentActiveHdon = currentSan?.idHdonHienTai ?: 0L
                    ensureOfflineInvoiceNotAlreadyPaid(req.q, requestedHdon, currentActiveHdon)
                    val realHdon = currentActiveHdon.takeIf { it > 0L } ?: requestedHdon
                    if (idBan > 0L && currentSan != null && currentSan.tinhTrangStr != "DANG_THUE") {
                        // Tự mở bàn nếu điện thoại vừa tạo đơn nhanh trong lúc chập chờn mạng (đã chặn trường hợp đơn cũ đã thanh toán)
                        val openedHdon = LocalSqliteService.moSan(
                            idBan = idBan,
                            tenKhach = "",
                            sdt = "",
                            gioBd = "",
                            actorUsername = actor,
                            actorName = a.str("actorName")
                        )
                        LocalSqliteService.themMon(
                            idHdon = openedHdon,
                            idFood = a.lng("idFood"),
                            tenFood = a.str("tenFood"),
                            dviTinh = a.str("dviTinh"),
                            donGia = a.lng("donGia"),
                            soLuong = a.int("soLuong", 1),
                            idBan = idBan,
                            ghiChu = a.str("ghiChu"),
                            actorUsername = actor
                        )
                    } else {
                        LocalSqliteService.themMon(
                            idHdon = realHdon,
                            idFood = a.lng("idFood"),
                            tenFood = a.str("tenFood"),
                            dviTinh = a.str("dviTinh"),
                            donGia = a.lng("donGia"),
                            soLuong = a.int("soLuong", 1),
                            idBan = idBan,
                            ghiChu = a.str("ghiChu"),
                            actorUsername = actor
                        )
                    }
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(true)
                }

                "getChiTietSan" -> {
                    val detail = LocalSqliteService.getChiTietSan(a.lng("idBan"))
                    PosJson.encodeToJsonElement(ChiTietSanResponseSerializer, detail)
                }

                "thayDoiSoLuong" -> {
                    val idBan = a.lng("idBan")
                    val requestedHdon = a.lng("idHdon")
                    val currentActiveHdon = if (idBan > 0L) LocalSqliteService.getChiTietSan(idBan).san?.idHdonHienTai ?: 0L else 0L
                    ensureOfflineInvoiceNotAlreadyPaid(req.q, requestedHdon, currentActiveHdon)
                    val realHdon = currentActiveHdon.takeIf { it > 0L } ?: requestedHdon
                    val ok = LocalSqliteService.thayDoiSoLuong(
                        idHdCt = a.lng("idHdCt"),
                        idHdon = realHdon,
                        delta = a.int("delta"),
                        thanhTien = a.lng("thanhTien"),
                        idBan = idBan,
                        idFood = a.lng("idFood"),
                        newSoLuong = a.dbl("newSoLuong", -1.0),
                        donGia = a.lng("donGia", -1L),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "capNhatGiaMon" -> {
                    val idBan = a.lng("idBan")
                    val requestedHdon = a.lng("idHdon")
                    val currentActiveHdon = if (idBan > 0L) LocalSqliteService.getChiTietSan(idBan).san?.idHdonHienTai ?: 0L else 0L
                    ensureOfflineInvoiceNotAlreadyPaid(req.q, requestedHdon, currentActiveHdon)
                    val realHdon = currentActiveHdon.takeIf { it > 0L } ?: requestedHdon
                    val ok = LocalSqliteService.capNhatGiaMon(
                        idHdCt = a.lng("idHdCt"),
                        idHdon = realHdon,
                        donGia = a.lng("donGia"),
                        idBan = idBan,
                        idFood = a.lng("idFood"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "xoaMon" -> {
                    val idBan = a.lng("idBan")
                    val requestedHdon = a.lng("idHdon")
                    val currentActiveHdon = if (idBan > 0L) LocalSqliteService.getChiTietSan(idBan).san?.idHdonHienTai ?: 0L else 0L
                    ensureOfflineInvoiceNotAlreadyPaid(req.q, requestedHdon, currentActiveHdon)
                    val realHdon = currentActiveHdon.takeIf { it > 0L } ?: requestedHdon
                    val ok = LocalSqliteService.xoaMon(
                        idHdCt = a.lng("idHdCt"),
                        idHdon = realHdon,
                        idBan = idBan,
                        idFood = a.lng("idFood"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "huyMon" -> {
                    val idBan = a.lng("idBan")
                    val requestedHdon = a.lng("idHdon")
                    val currentActiveHdon = if (idBan > 0L) LocalSqliteService.getChiTietSan(idBan).san?.idHdonHienTai ?: 0L else 0L
                    ensureOfflineInvoiceNotAlreadyPaid(req.q, requestedHdon, currentActiveHdon)
                    val realHdon = currentActiveHdon.takeIf { it > 0L } ?: requestedHdon
                    val ok = LocalSqliteService.huyMon(
                        idHdCt = a.lng("idHdCt"),
                        idHdon = realHdon,
                        idBan = idBan,
                        idFood = a.lng("idFood"),
                        lyDoHuy = a.str("lyDoHuy"),
                        soLuongHuy = a.dbl("soLuongHuy", -1.0),
                        actorId = a.lng("actorId"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "ghiNhanHuyMonNhanh" -> {
                    val idBan = a.lng("idBan")
                    val requestedHdon = a.lng("idHdon")
                    val currentActiveHdon = if (idBan > 0L) LocalSqliteService.getChiTietSan(idBan).san?.idHdonHienTai ?: 0L else 0L
                    ensureOfflineInvoiceNotAlreadyPaid(req.q, requestedHdon, currentActiveHdon)
                    val realHdon = currentActiveHdon.takeIf { it > 0L } ?: requestedHdon
                    val ok = LocalSqliteService.ghiNhanHuyMonNhanh(
                        idBan = idBan,
                        idHdon = realHdon,
                        idFood = a.lng("idFood"),
                        tenFood = a.str("tenFood"),
                        dviTinh = a.str("dviTinh"),
                        donGia = a.lng("donGia"),
                        soLuong = a.dbl("soLuong", 1.0),
                        lyDoHuy = a.str("lyDoHuy"),
                        actorId = a.lng("actorId"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "tamThu" -> {
                    val pt = LocalSqliteService.tamThu(
                        idBan = a.lng("idBan"),
                        soTien = a.lng("soTien"),
                        hinhThuc = a.str("hinhThuc", "TIEN_MAT"),
                        ghiChu = a.str("ghiChu"),
                        actorId = a.lng("actorId"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    PosJson.encodeToJsonElement(D_PHIEU_THU.serializer(), pt)
                }

                "chotTinhTien" -> {
                    val idBan = a.lng("idBan")
                    val actorName = a.str("actorName")
                    val skipHostPrint = a.bool("skipHostAutoPrint", false)
                    val ok = LocalSqliteService.chotTinhTien(
                        idBan = idBan,
                        actorUsername = actor,
                        actorName = actorName
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    // Máy chủ nhận lệnh Tính tiền từ Máy con: nếu số lượng phiếu in > 0 và Máy con không tự in Bluetooth thì Máy chủ tự in
                    if (ok) {
                        when {
                            skipHostPrint -> {
                                AppDiagnosticLogger.info("HOST_AUTO_PRINT", "Bỏ qua tự in khi Tính tiền bàn #$idBan: Máy con đã chọn in Bluetooth tại chỗ")
                            }
                            !ShopPreferences.usePrinter -> {
                                AppDiagnosticLogger.info("HOST_AUTO_PRINT", "Bỏ qua tự in khi Tính tiền bàn #$idBan: Máy chủ đang tắt máy in")
                            }
                            ShopPreferences.printCopiesTinhTien <= 0 -> {
                                AppDiagnosticLogger.info("HOST_AUTO_PRINT", "Bỏ qua tự in khi Tính tiền bàn #$idBan: Số phiếu khi Tính tiền trên Máy chủ = 0")
                            }
                            else -> {
                                triggerHostAutoPrintOnTinhTien(
                                    idBan = idBan,
                                    cashierName = actorName.ifBlank { actor },
                                    copies = ShopPreferences.printCopiesTinhTien
                                )
                            }
                        }
                    }
                    JsonPrimitive(ok)
                }

                "traSan" -> {
                    val idBan = a.lng("idBan")
                    val hinhThuc = a.str("hinhThuc", "TIEN_MAT")
                    val actorName = a.str("actorName")
                    val skipHostPrint = a.bool("skipHostAutoPrint", false)
                    val shouldAutoPrintPaid = !skipHostPrint && ShopPreferences.usePrinter && ShopPreferences.printCopiesThuTien > 0
                    val prePayDetail = if (shouldAutoPrintPaid) {
                        runCatching { LocalSqliteService.getChiTietSan(idBan) }.getOrNull()
                    } else null
                    val ok = LocalSqliteService.traSan(
                        idBan = idBan,
                        hinhThuc = hinhThuc,
                        actorId = a.lng("actorId"),
                        actorUsername = actor,
                        actorName = actorName,
                        ghiChu = a.str("ghiChu"),
                        giamGia = a.lng("giamGia", 0L),
                        tenKhuyenMai = a.str("tenKhuyenMai"),
                        idKm = a.lng("idKm", 0L)
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL // Vừa trả bàn, ghi sổ thu, vừa trừ kho
                    if (ok) {
                        when {
                            skipHostPrint -> {
                                AppDiagnosticLogger.info("HOST_AUTO_PRINT", "Bỏ qua tự in khi Thu tiền bàn #$idBan: Máy con đã chọn in Bluetooth tại chỗ")
                            }
                            !ShopPreferences.usePrinter -> {
                                AppDiagnosticLogger.info("HOST_AUTO_PRINT", "Bỏ qua tự in khi Thu tiền bàn #$idBan: Máy chủ đang tắt máy in")
                            }
                            ShopPreferences.printCopiesThuTien <= 0 -> {
                                AppDiagnosticLogger.info("HOST_AUTO_PRINT", "Bỏ qua tự in khi Thu tiền bàn #$idBan: Số phiếu khi Thu tiền trên Máy chủ = 0")
                            }
                            else -> {
                                triggerHostAutoPrintOnThuTien(
                                    idBan = idBan,
                                    prePayDetail = prePayDetail,
                                    fallbackCashier = actorName.ifBlank { actor },
                                    fallbackMethod = hinhThuc,
                                    copies = ShopPreferences.printCopiesThuTien
                                )
                            }
                        }
                    }
                    JsonPrimitive(ok)
                }

                "getLichDatSan" -> {
                    val list = LocalSqliteService.getLichDatSan(
                        idBan = a.lng("idBan"),
                        ngay = a.str("ngay")
                    )
                    PosJson.encodeToJsonElement(ListSerializer(D_FOOD_HDONSerializer), list)
                }

                "datSanTruoc" -> {
                    val ok = LocalSqliteService.datSanTruoc(
                        idBan = a.lng("idBan"),
                        tenKhach = a.str("tenKhach"),
                        sdt = a.str("sdt"),
                        ngay = a.str("ngay"),
                        gioBd = a.str("gioBd"),
                        gioKt = a.str("gioKt"),
                        ghiChu = a.str("ghiChu")
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    JsonPrimitive(ok)
                }

                "getTodayPaidSummary" -> {
                    val (gio, dv, count) = LocalSqliteService.getTodayPaidSummaryBlocking()
                    buildJsonObject {
                        put("paidGio", gio)
                        put("paidDv", dv)
                        put("paidCount", count)
                    }
                }

                // ==================== THỰC ĐƠN MÓN ====================
                "getListMonDichVu" -> {
                    val list = LocalSqliteService.getListMonDichVu(a.str("search"))
                    PosJson.encodeToJsonElement(ListSerializer(D_FOOD_MONSerializer), list)
                }

                "themMonDichVu" -> {
                    val caList = (a["danhSachCa"] as? JsonArray)?.let {
                        runCatching { PosJson.decodeFromJsonElement(ListSerializer(D_FOOD_MON_CA.serializer()), it) }.getOrNull()
                    } ?: emptyList()
                    val ok = LocalSqliteService.themMonDichVu(
                        maFood = a.str("maFood"),
                        tenFood = a.str("tenFood"),
                        dviTinh = a.str("dviTinh"),
                        donGia = a.lng("donGia"),
                        loai = a.str("loai", "Nước uống / Giải khát"),
                        ghiChu = a.str("ghiChu"),
                        khungGio = a.bool("khungGio"),
                        giaVon = a.lng("giaVon"),
                        slTonDauKy = a.dbl("slTonDauKy"),
                        slToiThieu = a.dbl("slToiThieu"),
                        tenNcc = a.str("tenNcc"),
                        quanLyTon = a.int("quanLyTon", 1),
                        giaDong = a.bool("giaDong"),
                        hinhAnh = a.str("hinhAnh"),
                        danhSachCa = caList,
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    JsonPrimitive(ok)
                }

                "suaMonDichVu" -> {
                    val caList = if (a.containsKey("danhSachCa")) {
                        (a["danhSachCa"] as? JsonArray)?.let {
                            runCatching { PosJson.decodeFromJsonElement(ListSerializer(D_FOOD_MON_CA.serializer()), it) }.getOrNull()
                        } ?: emptyList()
                    } else null
                    val ok = LocalSqliteService.suaMonDichVu(
                        idFood = a.lng("idFood"),
                        maFood = a.str("maFood"),
                        tenFood = a.str("tenFood"),
                        dviTinh = a.str("dviTinh"),
                        donGia = a.lng("donGia"),
                        loai = a.str("loai", "Nước uống / Giải khát"),
                        ghiChu = a.str("ghiChu"),
                        khungGio = a.bool("khungGio"),
                        giaVon = a.lng("giaVon", -1L),
                        slToiThieu = a.dbl("slToiThieu", -1.0),
                        tenNcc = if (a.containsKey("tenNcc")) a.str("tenNcc") else null,
                        quanLyTon = a.int("quanLyTon", -1),
                        giaDong = a.bool("giaDong"),
                        hinhAnh = if (a.containsKey("hinhAnh")) a.str("hinhAnh") else null,
                        danhSachCa = caList,
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    JsonPrimitive(ok)
                }

                "xoaMonDichVu" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC)
                    val ok = LocalSqliteService.xoaMonDichVu(a.lng("idFood"))
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    JsonPrimitive(ok)
                }

                "updateMonFavourite" -> {
                    requireAnyStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC, StaffPermission.MO_BAN_GOI_MON)
                    val ok = LocalSqliteService.updateMonFavourite(a.lng("idFood"), a.int("favourite"))
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    JsonPrimitive(ok)
                }

                "getKhuyenMaiList" -> {
                    val list = LocalSqliteService.getKhuyenMaiList()
                    PosJson.encodeToJsonElement(ListSerializer(D_KHUYEN_MAI.serializer()), list)
                }

                "saveKhuyenMai" -> {
                    val kmElem = a["km"] ?: throw IllegalArgumentException("Thiếu dữ liệu khuyến mãi")
                    val km = PosJson.decodeFromJsonElement(D_KHUYEN_MAI.serializer(), kmElem)
                    val saved = LocalSqliteService.saveKhuyenMai(km, actor)
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    PosJson.encodeToJsonElement(D_KHUYEN_MAI.serializer(), saved)
                }

                "toggleKhuyenMai" -> {
                    val ok = LocalSqliteService.toggleKhuyenMai(a.lng("idKm"), a.bool("active", true), actor)
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    JsonPrimitive(ok)
                }

                "deleteKhuyenMai" -> {
                    val ok = LocalSqliteService.deleteKhuyenMai(a.lng("idKm"), actor)
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    JsonPrimitive(ok)
                }

                "ganMonVaoKhuyenMai" -> {
                    val ids = (a["idFoods"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.longOrNull } ?: emptyList()
                    val km = LocalSqliteService.ganMonVaoKhuyenMai(
                        idKm = a.lng("idKm"),
                        idFoods = ids,
                        phanTram = a.dbl("phanTram", 10.0),
                        ghiChu = a.str("ghiChu"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    PosJson.encodeToJsonElement(D_KHUYEN_MAI.serializer(), km)
                }

                "capNhatPhanTramMonKm" -> {
                    val km = LocalSqliteService.capNhatPhanTramMonKm(
                        idKm = a.lng("idKm"),
                        idFood = a.lng("idFood"),
                        phanTram = a.dbl("phanTram", 0.0),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    PosJson.encodeToJsonElement(D_KHUYEN_MAI.serializer(), km)
                }

                "capNhatPhanTramTatCaMonKm" -> {
                    val km = LocalSqliteService.capNhatPhanTramTatCaMonKm(
                        idKm = a.lng("idKm"),
                        phanTram = a.dbl("phanTram", 10.0),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    PosJson.encodeToJsonElement(D_KHUYEN_MAI.serializer(), km)
                }

                "xoaMonKhoiKhuyenMai" -> {
                    val ids = (a["idFoods"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.longOrNull } ?: emptyList()
                    val km = LocalSqliteService.xoaMonKhoiKhuyenMai(
                        idKm = a.lng("idKm"),
                        idFoods = ids,
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_MENU
                    PosJson.encodeToJsonElement(D_KHUYEN_MAI.serializer(), km)
                }

                "apKhuyenMaiChoBan" -> {
                    val detail = LocalSqliteService.apKhuyenMaiChoBan(
                        idBan = a.lng("idBan"),
                        idKm = a.lng("idKm"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    PosJson.encodeToJsonElement(ChiTietSanResponseSerializer, detail)
                }

                "huyKhuyenMaiBan" -> {
                    val detail = LocalSqliteService.huyKhuyenMaiBan(
                        idBan = a.lng("idBan"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_SAN
                    PosJson.encodeToJsonElement(ChiTietSanResponseSerializer, detail)
                }

                "getDoanhThuVaKhuyenMaiReport" -> {
                    val report = LocalSqliteService.getDoanhThuVaKhuyenMaiReport(
                        fromEpochMs = a.lng("fromEpochMs", 0L),
                        toEpochMs = a.lng("toEpochMs", Long.MAX_VALUE)
                    )
                    PosJson.encodeToJsonElement(DoanhThuKhuyenMaiReport.serializer(), report)
                }

                "getThongKeHuyMonReport" -> {
                    val report = LocalSqliteService.getThongKeHuyMonReport(
                        fromEpochMs = a.lng("fromEpochMs", 0L),
                        toEpochMs = a.lng("toEpochMs", Long.MAX_VALUE)
                    )
                    PosJson.encodeToJsonElement(ThongKeHuyMonReport.serializer(), report)
                }

                "recordHoaDonPrintBatch" -> {
                    val logs = LocalSqliteService.recordHoaDonPrintBatch(
                        idHdon = a.lng("idHdon", 0L),
                        idBan = a.lng("idBan", 0L),
                        copies = a.int("copies", 1),
                        loaiPhieu = a.str("loaiPhieu", "TAM_TINH"),
                        hinhThucIn = a.str("hinhThucIn"),
                        soBanMayIn = a.str("soBanMayIn"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    PosJson.encodeToJsonElement(ListSerializer(HoaDonPrintLogRow.serializer()), logs)
                }

                "getLichSuInHoaDon" -> {
                    val logs = LocalSqliteService.getLichSuInHoaDon(
                        idHdon = a.lng("idHdon", 0L),
                        fromEpochMs = a.lng("fromEpochMs", 0L),
                        toEpochMs = a.lng("toEpochMs", Long.MAX_VALUE),
                        limit = a.int("limit", 300)
                    )
                    PosJson.encodeToJsonElement(ListSerializer(HoaDonPrintLogRow.serializer()), logs)
                }

                // ==================== KHO VẬT LIỆU & ĐỊNH LƯỢNG ====================
                "getVatTuList" -> {
                    val list = LocalKhoService.getVatTuList()
                    PosJson.encodeToJsonElement(ListSerializer(D_VATTU.serializer()), list)
                }

                "getDinhLuongSummary" -> {
                    val map = LocalKhoService.getDinhLuongSummary()
                    PosJson.encodeToJsonElement(MapSerializer(Long.serializer(), DinhLuongSummary.serializer()), map)
                }

                "getPhieuKho" -> {
                    val list = LocalKhoService.getPhieuKho(
                        limit = a.int("limit", 400),
                        idVtu = a.lng("idVtu"),
                        idFood = a.lng("idFood"),
                        shopOnly = a.bool("shopOnly"),
                        idNcc = a.lng("idNcc")
                    )
                    PosJson.encodeToJsonElement(ListSerializer(D_PHIEU_KHO.serializer()), list)
                }

                // ==================== SHOP MỞ RỘNG: NCC, PHIẾU NHẬP NHIỀU DÒNG, HSD & BẢO HÀNH ====================
                "getNccList" -> {
                    PosJson.encodeToJsonElement(ListSerializer(D_NHA_CUNG_CAP.serializer()), LocalNccService.getNccList())
                }

                "saveNcc" -> {
                    val nccElem = a["ncc"] ?: throw IllegalArgumentException("Thiếu dữ liệu nhà cung cấp")
                    val saved = LocalNccService.saveNcc(
                        ncc = PosJson.decodeFromJsonElement(D_NHA_CUNG_CAP.serializer(), nccElem),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    PosJson.encodeToJsonElement(D_NHA_CUNG_CAP.serializer(), saved)
                }

                "deleteNcc" -> {
                    val mode = LocalNccService.deleteNcc(a.lng("idNcc"), actor)
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(mode)
                }

                "togglePinNcc" -> {
                    requireAnyStaffPermission(actor, StaffPermission.NHAP_KHO, StaffPermission.KIEM_KE_SUA_KHO)
                    val ok = LocalNccService.togglePinNcc(a.lng("idNcc"), a.bool("pin"))
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(ok)
                }

                "getPhieuChiNcc" -> {
                    val list = LocalNccService.getPhieuChiNcc(a.lng("idNcc"), a.int("limit", 300))
                    PosJson.encodeToJsonElement(ListSerializer(D_PHIEU_CHI_NCC.serializer()), list)
                }

                "traNoNcc" -> {
                    val pc = LocalNccService.traNoNcc(
                        idNcc = a.lng("idNcc"),
                        soTien = a.lng("soTien"),
                        hinhThuc = a.str("hinhThuc", "TIEN_MAT"),
                        noiDung = a.str("noiDung"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    PosJson.encodeToJsonElement(D_PHIEU_CHI_NCC.serializer(), pc)
                }

                "deletePhieuChi" -> {
                    val ok = LocalNccService.deletePhieuChi(a.lng("idPhieuChi"), actor)
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(ok)
                }

                "luuPhieuNhapShop" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.NHAP_KHO)
                    val reqElem = a["req"] ?: throw IllegalArgumentException("Thiếu dữ liệu phiếu nhập")
                    val result = LocalNccService.luuPhieuNhapShop(
                        PosJson.decodeFromJsonElement(PhieuNhapShopRequest.serializer(), reqElem)
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    PosJson.encodeToJsonElement(PhieuNhapShopResult.serializer(), result)
                }

                "taoMatHangShop" -> {
                    val monElem = a["mon"] ?: throw IllegalArgumentException("Thiếu dữ liệu mặt hàng")
                    val mon = LocalNccService.taoMatHangShop(
                        mon = PosJson.decodeFromJsonElement(D_FOOD_MONSerializer, monElem),
                        tonDauKy = a.dbl("tonDauKy"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    PosJson.encodeToJsonElement(D_FOOD_MONSerializer, mon)
                }

                "capNhatThongTinShop" -> {
                    val mon = LocalNccService.capNhatThongTinShop(
                        idFood = a.lng("idFood"),
                        maVach = a.str("maVach"),
                        baoHanhThang = a.int("baoHanhThang"),
                        coHsd = a.int("coHsd"),
                        idNcc = a.lng("idNcc"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    PosJson.encodeToJsonElement(D_FOOD_MONSerializer, mon)
                }

                "timMatHangTheoMa" -> {
                    val mon = LocalNccService.timMatHangTheoMa(a.str("code"))
                    if (mon != null) PosJson.encodeToJsonElement(D_FOOD_MONSerializer, mon) else JsonNull
                }

                "getLoHsdList" -> {
                    val list = LocalNccService.getLoHsdList(a.bool("includeEmpty"))
                    PosJson.encodeToJsonElement(ListSerializer(ShopLoHsdRow.serializer()), list)
                }

                "getBaoHanhList" -> {
                    val list = LocalNccService.getBaoHanhList(a.int("limit", 500))
                    PosJson.encodeToJsonElement(ListSerializer(ShopBaoHanhRow.serializer()), list)
                }

                "nhapHangShop" -> {
                    val saved = LocalKhoService.nhapHangShop(
                        idFood = a.lng("idFood"),
                        soLuong = a.dbl("soLuong"),
                        donGiaNhap = a.dbl("donGiaNhap"),
                        giaBanMoi = a.lng("giaBanMoi"),
                        soChungTu = a.str("soChungTu"),
                        ghiChu = a.str("ghiChu"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    PosJson.encodeToJsonElement(D_FOOD_MONSerializer, saved)
                }

                "xuatHuyHangShop" -> {
                    val ton = LocalKhoService.xuatHuyHangShop(
                        idFood = a.lng("idFood"),
                        soLuong = a.dbl("soLuong"),
                        ghiChu = a.str("ghiChu"),
                        actorUsername = actor,
                        actorName = a.str("actorName"),
                        idPhieuLo = a.lng("idPhieuLo"),
                        loaiXuat = a.str("loaiXuat", LoaiPhieuKho.XUAT_HUY.code),
                        idNcc = a.lng("idNcc")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    JsonPrimitive(ton)
                }

                "huyPhieuKho" -> {
                    val msg = LocalKhoService.huyPhieuKho(
                        idPhieu = a.lng("idPhieu"),
                        lyDo = a.str("lyDo"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    JsonPrimitive(msg)
                }

                "kiemKeHangShop" -> {
                    val ton = LocalKhoService.kiemKeHangShop(
                        idFood = a.lng("idFood"),
                        slThucTe = a.dbl("slThucTe"),
                        ghiChu = a.str("ghiChu"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    JsonPrimitive(ton)
                }

                "getShopXntReport" -> {
                    val rows = LocalKhoService.getShopXntReport(
                        fromEpochMs = a.lng("fromEpochMs", 0L),
                        toEpochMs = a.lng("toEpochMs", Long.MAX_VALUE)
                    )
                    PosJson.encodeToJsonElement(ListSerializer(ShopXntRow.serializer()), rows)
                }

                "getThanhPhanMon" -> {
                    val list = LocalKhoService.getThanhPhanMon(a.lng("idFood"))
                    PosJson.encodeToJsonElement(ListSerializer(D_FOOD_THANHPHAN_MON.serializer()), list)
                }

                "saveDinhLuong" -> {
                    requireAnyStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC, StaffPermission.KIEM_KE_SUA_KHO)
                    val giaVon = LocalKhoService.saveDinhLuong(
                        idFood = a.lng("idFood"),
                        idVtu = a.lng("idVtu"),
                        dinhLuong = a.dbl("dinhLuong")
                    )
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(giaVon)
                }

                "deleteThanhPhan" -> {
                    requireAnyStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC, StaffPermission.KIEM_KE_SUA_KHO)
                    val giaVon = LocalKhoService.deleteThanhPhan(
                        idTpm = a.lng("idTpm"),
                        idFood = a.lng("idFood")
                    )
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(giaVon)
                }

                "copyDinhLuong" -> {
                    requireAnyStaffPermission(actor, StaffPermission.QUAN_LY_DANH_MUC, StaffPermission.KIEM_KE_SUA_KHO)
                    val count = LocalKhoService.copyDinhLuong(
                        targetFood = a.lng("targetFood"),
                        sourceFood = a.lng("sourceFood")
                    )
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(count)
                }

                "saveVatTu" -> {
                    requireAnyStaffPermission(actor, StaffPermission.KIEM_KE_SUA_KHO, StaffPermission.NHAP_KHO)
                    val vtElem = a["vt"] ?: throw IllegalArgumentException("Thiếu thông tin vật tư")
                    val vt = PosJson.decodeFromJsonElement(D_VATTU.serializer(), vtElem)
                    val saved = LocalKhoService.saveVatTu(vt, a.dbl("tonDauKy"))
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    PosJson.encodeToJsonElement(D_VATTU.serializer(), saved)
                }

                "deleteVatTu" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.KIEM_KE_SUA_KHO)
                    val mode = LocalKhoService.deleteVatTu(a.lng("idVtu"))
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(mode)
                }

                "nhapKho" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.NHAP_KHO)
                    val ton = LocalKhoService.nhapKho(
                        idVtu = a.lng("idVtu"),
                        soLuong = a.dbl("soLuong"),
                        donGiaNhap = a.dbl("donGiaNhap"),
                        capNhatGiaVon = a.bool("capNhatGiaVon"),
                        soChungTu = a.str("soChungTu"),
                        ghiChu = a.str("ghiChu")
                    )
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(ton)
                }

                "xuatHuy" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.KIEM_KE_SUA_KHO)
                    val ton = LocalKhoService.xuatHuy(
                        idVtu = a.lng("idVtu"),
                        soLuong = a.dbl("soLuong"),
                        ghiChu = a.str("ghiChu"),
                        loaiXuat = a.str("loaiXuat", LoaiPhieuKho.XUAT_HUY.code)
                    )
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(ton)
                }

                "kiemKe" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.KIEM_KE_SUA_KHO)
                    val ton = LocalKhoService.kiemKe(
                        idVtu = a.lng("idVtu"),
                        slThucTe = a.dbl("slThucTe"),
                        ghiChu = a.str("ghiChu")
                    )
                    mutatedScope = PosChangeBus.SCOPE_KHO
                    JsonPrimitive(ton)
                }

                "getSystemLogs" -> {
                    val logs = LocalSqliteService.getSystemLogs(
                        limit = a.int("limit", 150),
                        onlyErrors = a.bool("onlyErrors", false)
                    )
                    PosJson.encodeToJsonElement(ListSerializer(SystemLogEntry.serializer()), logs)
                }

                "getDanhSachChiPhiVanHanh" -> {
                    val list = LocalSqliteService.getDanhSachChiPhiVanHanh()
                    PosJson.encodeToJsonElement(ListSerializer(D_CHI_PHI_VAN_HANH.serializer()), list)
                }

                "getBaoCaoLoiNhuanRong" -> {
                    val rep = LocalSqliteService.getBaoCaoLoiNhuanRong(
                        fromEpochMs = a.lng("fromEpochMs", 0L),
                        toEpochMs = a.lng("toEpochMs", Long.MAX_VALUE)
                    )
                    PosJson.encodeToJsonElement(LoiNhuanRongReport.serializer(), rep)
                }

                "themChiPhiVanHanh" -> {
                    requireAnyStaffPermission(actor, StaffPermission.THU_TIEN, StaffPermission.XEM_BAO_CAO_CHUNG, StaffPermission.QUAN_LY_NHAN_SU)
                    val created = LocalSqliteService.themChiPhiVanHanh(
                        loaiChiPhi = a.str("loaiChiPhi"),
                        tenKhoanChi = a.str("tenKhoanChi"),
                        soTien = a.lng("soTien"),
                        chuKyPhanBo = a.str("chuKyPhanBo", "MOT_LAN"),
                        kyThangNam = a.str("kyThangNam"),
                        idNhanVienNhan = a.lng("idNhanVienNhan"),
                        tenNhanVienNhan = a.str("tenNhanVienNhan"),
                        hinhThucChi = a.str("hinhThucChi", "TIEN_MAT"),
                        ghiChu = a.str("ghiChu"),
                        soNgayPhanBo = a.int("soNgayPhanBo", 0),
                        tuNgayEpochDay = a.int("tuNgayEpochDay", 0),
                        nhanKhoangThoiGian = a.str("nhanKhoangThoiGian"),
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    PosJson.encodeToJsonElement(D_CHI_PHI_VAN_HANH.serializer(), created)
                }

                "capNhatChiPhiVanHanh" -> {
                    requireAnyStaffPermission(actor, StaffPermission.XEM_BAO_CAO_CHUNG, StaffPermission.QUAN_LY_NHAN_SU, StaffPermission.THU_TIEN)
                    val updated = LocalSqliteService.capNhatChiPhiVanHanh(
                        idChiPhi = a.lng("idChiPhi"),
                        loaiChiPhi = a.str("loaiChiPhi"),
                        tenKhoanChi = a.str("tenKhoanChi"),
                        soTien = a.lng("soTien"),
                        chuKyPhanBo = a.str("chuKyPhanBo", "PHAN_BO_NGAY"),
                        kyThangNam = a.str("kyThangNam"),
                        idNhanVienNhan = a.lng("idNhanVienNhan"),
                        tenNhanVienNhan = a.str("tenNhanVienNhan"),
                        hinhThucChi = a.str("hinhThucChi", "TIEN_MAT"),
                        ghiChu = a.str("ghiChu"),
                        soNgayPhanBo = a.int("soNgayPhanBo", 1),
                        tuNgayEpochDay = a.int("tuNgayEpochDay", 0),
                        nhanKhoangThoiGian = a.str("nhanKhoangThoiGian")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    PosJson.encodeToJsonElement(D_CHI_PHI_VAN_HANH.serializer(), updated)
                }

                "xoaChiPhiVanHanh" -> {
                    requireAnyStaffPermission(actor, StaffPermission.XEM_BAO_CAO_CHUNG, StaffPermission.QUAN_LY_NHAN_SU)
                    val ok = LocalSqliteService.xoaChiPhiVanHanh(a.lng("idChiPhi"))
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    JsonPrimitive(ok)
                }

                "dongBoGiaVonHoiTo" -> {
                    requireAnyStaffPermission(actor, StaffPermission.XEM_BAO_CAO_CHUNG, StaffPermission.QUAN_LY_NHAN_SU)
                    val cnt = LocalSqliteService.dongBoGiaVonHoiTo()
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    JsonPrimitive(cnt)
                }

                "doiHinhThucThanhToanHoaDon" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.THU_TIEN)
                    val ok = LocalSqliteService.doiHinhThucThanhToanHoaDon(
                        idHdon = a.lng("idHdon"),
                        hinhThucMoi = a.str("hinhThucMoi", "TIEN_MAT"),
                        actorUsername = actor
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    JsonPrimitive(ok)
                }

                "huyHoaDonDaThu" -> {
                    LocalSqliteService.requireStaffPermission(actor, StaffPermission.QUAN_LY_NHAN_SU)
                    val ok = LocalSqliteService.huyHoaDonDaThu(
                        idHdon = a.lng("idHdon"),
                        lyDo = a.str("lyDo"),
                        actorId = a.lng("actorId"),
                        actorUsername = actor,
                        actorName = a.str("actorName")
                    )
                    mutatedScope = PosChangeBus.SCOPE_ALL
                    JsonPrimitive(ok)
                }

                "printReceiptOnHost" -> {
                    val receiptJson = a.str("receiptJson")
                    require(receiptJson.isNotBlank()) { "Thiếu dữ liệu hóa đơn cần in!" }
                    val rawReceipt = PosJson.decodeFromString(
                        com.kitsoft.quanlysan.printer.ReceiptData.serializer(),
                        receiptJson
                    )
                    val enrichedReceipt = rawReceipt.copy(
                        tenQuan = rawReceipt.tenQuan.ifBlank { ShopPreferences.shopName },
                        diaChi = rawReceipt.diaChi.ifBlank { ShopPreferences.shopAddress },
                        sdtHotline = rawReceipt.sdtHotline.ifBlank { ShopPreferences.shopHotline },
                        logoPath = rawReceipt.logoPath.ifBlank { ShopPreferences.shopLogoPath }
                    )
                    val copies = a.int("copies", 1).coerceIn(1, 5)
                    val clientFmtCode = a.str("paperFormatCode")
                    val msg = com.kitsoft.quanlysan.printer.PosPrinterService
                        .printSilentlyOnLocalHost(
                            receipt = enrichedReceipt,
                            clientPaperFormatCode = clientFmtCode,
                            copies = copies
                        )
                        .getOrThrow()
                    JsonPrimitive(msg)
                }

                else -> throw IllegalArgumentException("Phương thức không được hỗ trợ: ${req.m}")
            }

            if (mutatedScope != null) {
                PosChangeBus.bump(mutatedScope, remote = true)
            }

            PosRpcResponse(
                ok = true,
                r = resultElement,
                v = PosChangeBus.version.value
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = AppDiagnosticLogger.rootCauseMessage(t)
            AppDiagnosticLogger.warn("RPC_DISPATCH", "Từ chối / Lỗi RPC '${req.m}': $msg", t)
            PosRpcResponse(
                ok = false,
                e = msg,
                v = PosChangeBus.version.value
            )
        }

        if (rid.isNotEmpty() && response.ok) {
            dedupMutex.withLock {
                recentResponses[rid] = response
                while (recentResponses.size > MAX_DEDUP_ENTRIES) {
                    val eldest = recentResponses.entries.iterator().next().key
                    recentResponses.remove(eldest)
                }
            }
        }
        return response
    }
}
