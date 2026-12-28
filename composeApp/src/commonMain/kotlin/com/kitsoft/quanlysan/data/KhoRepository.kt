package com.kitsoft.quanlysan.data

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.lan.PosChangeBus
import com.kitsoft.quanlysan.data.lan.PosJson
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.data.local.LocalKhoService
import com.kitsoft.quanlysan.data.local.LocalNccService
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.utils.KitLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Repository Kho Vật Liệu & Định Lượng Món:
 *  - Chế độ SQLITE_LOCAL / LAN / Firebase: đọc ghi SQLite cục bộ (nếu là Máy quầy thì phát SSE cho điện thoại)
 *  - Chế độ MAY_QUAY (Điện thoại nối Máy quầy): đọc ghi trực tiếp vào SQLite của Máy quầy qua RPC
 */
object KhoRepository {

    private val _vatTuList = MutableStateFlow<List<D_VATTU>>(emptyList())
    val vatTuList: StateFlow<List<D_VATTU>> = _vatTuList.asStateFlow()

    private val _phieuKho = MutableStateFlow<List<D_PHIEU_KHO>>(emptyList())
    val phieuKho: StateFlow<List<D_PHIEU_KHO>> = _phieuKho.asStateFlow()

    private val _summary = MutableStateFlow<Map<Long, DinhLuongSummary>>(emptyMap())
    val dinhLuongSummary: StateFlow<Map<Long, DinhLuongSummary>> = _summary.asStateFlow()

    private val _shopXntRows = MutableStateFlow<List<ShopXntRow>>(emptyList())
    val shopXntRows: StateFlow<List<ShopXntRow>> = _shopXntRows.asStateFlow()

    private val _nccList = MutableStateFlow<List<D_NHA_CUNG_CAP>>(emptyList())
    val nccList: StateFlow<List<D_NHA_CUNG_CAP>> = _nccList.asStateFlow()

    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    private val isMayQuayClient: Boolean
        get() = AppConfig.serverType == ServerType.MAY_QUAY

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.Default) { block() }

    private fun bump() {
        _version.value = _version.value + 1
    }

    suspend fun refreshAll() {
        runCatching {
            val isDirectOnlyMode = AppConfig.isShopMode || !com.kitsoft.quanlysan.config.OperatingMode.dinhLuong
            val loadDirectStockData = isDirectOnlyMode || com.kitsoft.quanlysan.config.OperatingMode.demTon
            io {
                if (isMayQuayClient) {
                    val vtElem = PosLanClient.call("getVatTuList", buildJsonObject {})
                    val sumElem = PosLanClient.call("getDinhLuongSummary", buildJsonObject {})
                    val pkElem = PosLanClient.call("getPhieuKho", buildJsonObject {
                        put("limit", 400)
                        put("shopOnly", isDirectOnlyMode)
                    })
                    _vatTuList.value = PosJson.decodeFromJsonElement(ListSerializer(D_VATTU.serializer()), vtElem)
                    _summary.value = PosJson.decodeFromJsonElement(
                        MapSerializer(Long.serializer(), DinhLuongSummary.serializer()),
                        sumElem
                    )
                    _phieuKho.value = PosJson.decodeFromJsonElement(ListSerializer(D_PHIEU_KHO.serializer()), pkElem)
                    if (loadDirectStockData) {
                        val xntElem = PosLanClient.call("getShopXntReport", buildJsonObject {})
                        _shopXntRows.value = PosJson.decodeFromJsonElement(ListSerializer(ShopXntRow.serializer()), xntElem)
                        val nccElem = PosLanClient.call("getNccList", buildJsonObject {})
                        _nccList.value = PosJson.decodeFromJsonElement(ListSerializer(D_NHA_CUNG_CAP.serializer()), nccElem)
                    }
                } else {
                    _vatTuList.value = LocalKhoService.getVatTuList()
                    _summary.value = LocalKhoService.getDinhLuongSummary()
                    _phieuKho.value = LocalKhoService.getPhieuKho(shopOnly = isDirectOnlyMode)
                    if (loadDirectStockData) {
                        _shopXntRows.value = LocalKhoService.getShopXntReport()
                        _nccList.value = LocalNccService.getNccList()
                    }
                }
            }
        }.onFailure { KitLog.e("KhoRepository", "Lỗi tải dữ liệu kho", it) }
    }

    private suspend fun afterChange(notifyBus: Boolean = true) {
        refreshAll()
        bump()
        if (notifyBus && AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            PosChangeBus.bump(PosChangeBus.SCOPE_KHO, remote = false)
        }
    }

    suspend fun getThanhPhanMon(idFood: Long): List<D_FOOD_THANHPHAN_MON> =
        runCatching {
            io {
                if (isMayQuayClient) {
                    val elem = PosLanClient.call("getThanhPhanMon", buildJsonObject { put("idFood", idFood) })
                    PosJson.decodeFromJsonElement(ListSerializer(D_FOOD_THANHPHAN_MON.serializer()), elem)
                } else {
                    LocalKhoService.getThanhPhanMon(idFood)
                }
            }
        }.getOrDefault(emptyList())

    suspend fun saveDinhLuong(idFood: Long, idVtu: Long, dinhLuong: Double): Result<Long> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC) &&
            !SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)
        ) {
            throw Exception("Tài khoản của bạn không được cấp quyền cấu hình định lượng món!")
        }
        if (dinhLuong < 0.0) throw Exception("Định lượng không được nhỏ hơn 0!")
        val giaVon = io {
            if (isMayQuayClient) {
                PosLanClient.call(
                    "saveDinhLuong",
                    buildJsonObject {
                        put("idFood", idFood)
                        put("idVtu", idVtu)
                        put("dinhLuong", dinhLuong)
                    }
                ).jsonPrimitive.longOrNull ?: 0L
            } else {
                LocalKhoService.saveDinhLuong(idFood, idVtu, dinhLuong)
            }
        }
        afterChange()
        giaVon
    }

    suspend fun deleteThanhPhan(idTpm: Long, idFood: Long): Result<Long> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC) &&
            !SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)
        ) {
            throw Exception("Tài khoản của bạn không được cấp quyền sửa định lượng món!")
        }
        val giaVon = io {
            if (isMayQuayClient) {
                PosLanClient.call(
                    "deleteThanhPhan",
                    buildJsonObject {
                        put("idTpm", idTpm)
                        put("idFood", idFood)
                    }
                ).jsonPrimitive.longOrNull ?: 0L
            } else {
                LocalKhoService.deleteThanhPhan(idTpm, idFood)
            }
        }
        afterChange()
        giaVon
    }

    suspend fun copyDinhLuong(targetFood: Long, sourceFood: Long): Result<Int> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC) &&
            !SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)
        ) {
            throw Exception("Tài khoản của bạn không được cấp quyền sao chép định lượng!")
        }
        val n = io {
            if (isMayQuayClient) {
                PosLanClient.call(
                    "copyDinhLuong",
                    buildJsonObject {
                        put("targetFood", targetFood)
                        put("sourceFood", sourceFood)
                    }
                ).jsonPrimitive.intOrNull ?: 0
            } else {
                LocalKhoService.copyDinhLuong(targetFood, sourceFood)
            }
        }
        afterChange()
        n
    }

    suspend fun saveVatTu(vt: D_VATTU, tonDauKy: Double = 0.0): Result<D_VATTU> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO) &&
            !SessionManager.hasPermission(StaffPermission.NHAP_KHO)
        ) {
            throw Exception("Tài khoản của bạn không được cấp quyền thêm / sửa vật liệu kho!")
        }
        if (vt.tenVtu.isBlank()) throw Exception("Vui lòng nhập tên vật liệu!")
        if (vt.dviTinh.isBlank()) throw Exception("Vui lòng nhập đơn vị tính!")
        val saved = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call(
                    "saveVatTu",
                    buildJsonObject {
                        put("vt", PosJson.encodeToJsonElement(D_VATTU.serializer(), vt))
                        put("tonDauKy", tonDauKy)
                    }
                )
                PosJson.decodeFromJsonElement(D_VATTU.serializer(), elem)
            } else {
                LocalKhoService.saveVatTu(vt, tonDauKy)
            }
        }
        afterChange()
        saved
    }

    suspend fun deleteVatTu(idVtu: Long): Result<String> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)) {
            throw Exception("Tài khoản của bạn không được cấp quyền xóa / ngưng sử dụng vật liệu!")
        }
        val r = io {
            if (isMayQuayClient) {
                PosLanClient.call("deleteVatTu", buildJsonObject { put("idVtu", idVtu) }).jsonPrimitive.content
            } else {
                LocalKhoService.deleteVatTu(idVtu)
            }
        }
        afterChange()
        r
    }

    suspend fun nhapKho(
        idVtu: Long,
        soLuong: Double,
        donGiaNhap: Double,
        capNhatGiaVon: Boolean,
        soChungTu: String,
        ghiChu: String
    ): Result<Double> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.NHAP_KHO)) {
            throw Exception("Tài khoản của bạn không được cấp quyền Nhập kho!")
        }
        val ton = io {
            if (isMayQuayClient) {
                PosLanClient.call(
                    "nhapKho",
                    buildJsonObject {
                        put("idVtu", idVtu)
                        put("soLuong", soLuong)
                        put("donGiaNhap", donGiaNhap)
                        put("capNhatGiaVon", capNhatGiaVon)
                        put("soChungTu", soChungTu)
                        put("ghiChu", ghiChu)
                    }
                ).jsonPrimitive.doubleOrNull ?: 0.0
            } else {
                LocalKhoService.nhapKho(idVtu, soLuong, donGiaNhap, capNhatGiaVon, soChungTu, ghiChu)
            }
        }
        afterChange()
        ton
    }

    suspend fun xuatHuy(
        idVtu: Long,
        soLuong: Double,
        ghiChu: String,
        loaiXuat: String = LoaiPhieuKho.XUAT_HUY.code
    ): Result<Double> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)) {
            throw Exception("Tài khoản của bạn không được cấp quyền Xuất kho!")
        }
        val ton = io {
            if (isMayQuayClient) {
                PosLanClient.call(
                    "xuatHuy",
                    buildJsonObject {
                        put("idVtu", idVtu)
                        put("soLuong", soLuong)
                        put("ghiChu", ghiChu)
                        put("loaiXuat", loaiXuat)
                    }
                ).jsonPrimitive.doubleOrNull ?: 0.0
            } else {
                LocalKhoService.xuatHuy(idVtu, soLuong, ghiChu, loaiXuat)
            }
        }
        afterChange()
        ton
    }

    suspend fun kiemKe(idVtu: Long, slThucTe: Double, ghiChu: String): Result<Double> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)) {
            throw Exception("Tài khoản của bạn không được cấp quyền Kiểm kê kho!")
        }
        val ton = io {
            if (isMayQuayClient) {
                PosLanClient.call(
                    "kiemKe",
                    buildJsonObject {
                        put("idVtu", idVtu)
                        put("slThucTe", slThucTe)
                        put("ghiChu", ghiChu)
                    }
                ).jsonPrimitive.doubleOrNull ?: 0.0
            } else {
                LocalKhoService.kiemKe(idVtu, slThucTe, ghiChu)
            }
        }
        afterChange()
        ton
    }

    suspend fun truKhoTheoDanhSach(items: List<Pair<Long, Double>>, idHdon: Long, tenBan: String) {
        if (isMayQuayClient) return // Máy quầy đã tự trừ kho trong giao dịch traSan
        runCatching {
            val n = io { LocalKhoService.truKhoTheoDanhSach(items, idHdon, tenBan) }
            if (n > 0) afterChange()
        }
    }

    suspend fun notifyExternalChange() {
        afterChange(notifyBus = false)
    }

    // ==================== XUẤT - NHẬP - TỒN MÔ HÌNH SHOP (KHÔNG ĐỊNH LƯỢNG) ====================

    suspend fun getPhieuKhoTheoMon(idFood: Long, limit: Int = 100): List<D_PHIEU_KHO> = runCatching {
        io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("getPhieuKho", buildJsonObject {
                    put("idFood", idFood)
                    put("limit", limit)
                })
                PosJson.decodeFromJsonElement(ListSerializer(D_PHIEU_KHO.serializer()), elem)
            } else {
                LocalKhoService.getPhieuKho(limit = limit, idFood = idFood)
            }
        }
    }.getOrDefault(emptyList())

    suspend fun loadShopXntReport(fromEpochMs: Long = 0L, toEpochMs: Long = Long.MAX_VALUE): Result<List<ShopXntRow>> =
        runCatching {
            val rows = io {
                if (isMayQuayClient) {
                    val elem = PosLanClient.call("getShopXntReport", buildJsonObject {
                        put("fromEpochMs", fromEpochMs)
                        put("toEpochMs", toEpochMs)
                    })
                    PosJson.decodeFromJsonElement(ListSerializer(ShopXntRow.serializer()), elem)
                } else {
                    LocalKhoService.getShopXntReport(fromEpochMs, toEpochMs)
                }
            }
            _shopXntRows.value = rows
            rows
        }

    suspend fun nhapHangShop(
        idFood: Long,
        soLuong: Double,
        donGiaNhap: Double,
        giaBanMoi: Long = 0L,
        soChungTu: String = "",
        ghiChu: String = ""
    ): Result<D_FOOD_MON> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.NHAP_KHO)) {
            throw Exception("Tài khoản của bạn không được cấp quyền Nhập kho / Nhập hàng!")
        }
        val user = SessionManager.currentUser
        val saved = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("nhapHangShop", buildJsonObject {
                    put("idFood", idFood)
                    put("soLuong", soLuong)
                    put("donGiaNhap", donGiaNhap)
                    put("giaBanMoi", giaBanMoi)
                    put("soChungTu", soChungTu)
                    put("ghiChu", ghiChu)
                    put("actorUsername", user?.tenDangNhap.orEmpty())
                    put("actorName", user?.tenNhanVien.orEmpty())
                })
                PosJson.decodeFromJsonElement(D_FOOD_MONSerializer, elem)
            } else {
                LocalKhoService.nhapHangShop(
                    idFood = idFood,
                    soLuong = soLuong,
                    donGiaNhap = donGiaNhap,
                    giaBanMoi = giaBanMoi,
                    soChungTu = soChungTu,
                    ghiChu = ghiChu,
                    actorUsername = user?.tenDangNhap.orEmpty(),
                    actorName = user?.tenNhanVien.orEmpty()
                )
            }
        }
        afterChange()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
        }
        saved
    }

    suspend fun xuatHuyHangShop(
        idFood: Long,
        soLuong: Double,
        ghiChu: String,
        idPhieuLo: Long = 0L,
        loaiXuat: String = LoaiPhieuKho.XUAT_HUY.code,
        idNcc: Long = 0L
    ): Result<Double> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)) {
            throw Exception("Tài khoản của bạn không được cấp quyền Xuất kho!")
        }
        val user = SessionManager.currentUser
        val ton = io {
            if (isMayQuayClient) {
                PosLanClient.call("xuatHuyHangShop", buildJsonObject {
                    put("idFood", idFood)
                    put("soLuong", soLuong)
                    put("ghiChu", ghiChu)
                    put("idPhieuLo", idPhieuLo)
                    put("loaiXuat", loaiXuat)
                    put("idNcc", idNcc)
                    put("actorUsername", user?.tenDangNhap.orEmpty())
                    put("actorName", user?.tenNhanVien.orEmpty())
                }).jsonPrimitive.doubleOrNull ?: 0.0
            } else {
                LocalKhoService.xuatHuyHangShop(
                    idFood = idFood,
                    soLuong = soLuong,
                    ghiChu = ghiChu,
                    actorUsername = user?.tenDangNhap.orEmpty(),
                    actorName = user?.tenNhanVien.orEmpty(),
                    idPhieuLo = idPhieuLo,
                    loaiXuat = loaiXuat,
                    idNcc = idNcc
                )
            }
        }
        afterChange()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
        }
        ton
    }

    suspend fun huyPhieuKho(idPhieu: Long, lyDo: String = ""): Result<String> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.NHAP_KHO) &&
            !SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO) &&
            !SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
        ) {
            throw Exception("Tài khoản của bạn không được cấp quyền Hủy phiếu kho!")
        }
        val user = SessionManager.currentUser
        val msg = io {
            if (isMayQuayClient) {
                PosLanClient.call("huyPhieuKho", buildJsonObject {
                    put("idPhieu", idPhieu)
                    put("lyDo", lyDo)
                    put("actorUsername", user?.tenDangNhap.orEmpty())
                    put("actorName", user?.tenNhanVien.orEmpty())
                }).jsonPrimitive.content
            } else {
                LocalKhoService.huyPhieuKho(
                    idPhieu = idPhieu,
                    lyDo = lyDo,
                    actorUsername = user?.tenDangNhap.orEmpty(),
                    actorName = user?.tenNhanVien.orEmpty()
                )
            }
        }
        afterChange()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
        }
        msg
    }

    suspend fun kiemKeHangShop(idFood: Long, slThucTe: Double, ghiChu: String): Result<Double> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)) {
            throw Exception("Tài khoản của bạn không được cấp quyền Kiểm kê kho!")
        }
        val user = SessionManager.currentUser
        val ton = io {
            if (isMayQuayClient) {
                PosLanClient.call("kiemKeHangShop", buildJsonObject {
                    put("idFood", idFood)
                    put("slThucTe", slThucTe)
                    put("ghiChu", ghiChu)
                    put("actorUsername", user?.tenDangNhap.orEmpty())
                    put("actorName", user?.tenNhanVien.orEmpty())
                }).jsonPrimitive.doubleOrNull ?: 0.0
            } else {
                LocalKhoService.kiemKeHangShop(
                    idFood = idFood,
                    slThucTe = slThucTe,
                    ghiChu = ghiChu,
                    actorUsername = user?.tenDangNhap.orEmpty(),
                    actorName = user?.tenNhanVien.orEmpty()
                )
            }
        }
        afterChange()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
        }
        ton
    }

    // ==================== SHOP MỞ RỘNG: NHÀ CUNG CẤP & CÔNG NỢ ====================

    private fun actorName(): String = SessionManager.currentUser?.tenNhanVien.orEmpty()
    private fun actorUser(): String = SessionManager.currentUser?.tenDangNhap.orEmpty()

    private fun requireNhapKho() {
        if (!SessionManager.hasPermission(StaffPermission.NHAP_KHO)) {
            throw Exception("Tài khoản của bạn không được cấp quyền Nhập kho / Quản lý nhà cung cấp!")
        }
    }

    private fun requireDanhMuc() {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)) {
            throw Exception("Tài khoản của bạn không được cấp quyền tạo / sửa mặt hàng!")
        }
    }

    private suspend fun afterShopChange() {
        afterChange()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
        }
    }

    suspend fun refreshNcc(): Result<List<D_NHA_CUNG_CAP>> = runCatching {
        val list = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("getNccList", buildJsonObject {})
                PosJson.decodeFromJsonElement(ListSerializer(D_NHA_CUNG_CAP.serializer()), elem)
            } else {
                LocalNccService.getNccList()
            }
        }
        _nccList.value = list
        list
    }

    suspend fun saveNcc(ncc: D_NHA_CUNG_CAP): Result<D_NHA_CUNG_CAP> = runCatching {
        requireNhapKho()
        if (ncc.tenNcc.isBlank()) throw Exception("Vui lòng nhập tên nhà cung cấp!")
        val saved = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("saveNcc", buildJsonObject {
                    put("ncc", PosJson.encodeToJsonElement(D_NHA_CUNG_CAP.serializer(), ncc))
                    put("actorUsername", actorUser())
                })
                PosJson.decodeFromJsonElement(D_NHA_CUNG_CAP.serializer(), elem)
            } else {
                LocalNccService.saveNcc(ncc, actorUser())
            }
        }
        afterChange()
        saved
    }

    suspend fun deleteNcc(idNcc: Long): Result<String> = runCatching {
        requireNhapKho()
        val r = io {
            if (isMayQuayClient) {
                PosLanClient.call("deleteNcc", buildJsonObject {
                    put("idNcc", idNcc)
                    put("actorUsername", actorUser())
                }).jsonPrimitive.content
            } else {
                LocalNccService.deleteNcc(idNcc, actorUser())
            }
        }
        afterChange()
        r
    }

    suspend fun togglePinNcc(idNcc: Long, pin: Boolean): Result<Boolean> = runCatching {
        val r = io {
            if (isMayQuayClient) {
                PosLanClient.call("togglePinNcc", buildJsonObject {
                    put("idNcc", idNcc)
                    put("pin", pin)
                }).jsonPrimitive.content.toBoolean()
            } else {
                LocalNccService.togglePinNcc(idNcc, pin)
            }
        }
        afterChange()
        r
    }

    suspend fun getPhieuChiNcc(idNcc: Long): List<D_PHIEU_CHI_NCC> = runCatching {
        io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("getPhieuChiNcc", buildJsonObject { put("idNcc", idNcc) })
                PosJson.decodeFromJsonElement(ListSerializer(D_PHIEU_CHI_NCC.serializer()), elem)
            } else {
                LocalNccService.getPhieuChiNcc(idNcc)
            }
        }
    }.getOrDefault(emptyList())

    suspend fun getPhieuNhapTheoNcc(idNcc: Long, limit: Int = 300): List<D_PHIEU_KHO> = runCatching {
        io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("getPhieuKho", buildJsonObject {
                    put("idNcc", idNcc)
                    put("limit", limit)
                })
                PosJson.decodeFromJsonElement(ListSerializer(D_PHIEU_KHO.serializer()), elem)
            } else {
                LocalKhoService.getPhieuKho(limit = limit, idNcc = idNcc)
            }
        }
    }.getOrDefault(emptyList())

    suspend fun traNoNcc(idNcc: Long, soTien: Long, hinhThuc: String, noiDung: String): Result<D_PHIEU_CHI_NCC> = runCatching {
        requireNhapKho()
        val pc = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("traNoNcc", buildJsonObject {
                    put("idNcc", idNcc)
                    put("soTien", soTien)
                    put("hinhThuc", hinhThuc)
                    put("noiDung", noiDung)
                    put("actorUsername", actorUser())
                    put("actorName", actorName())
                })
                PosJson.decodeFromJsonElement(D_PHIEU_CHI_NCC.serializer(), elem)
            } else {
                LocalNccService.traNoNcc(idNcc, soTien, hinhThuc, noiDung, actorUser(), actorName())
            }
        }
        afterChange()
        pc
    }

    suspend fun deletePhieuChi(idPhieuChi: Long): Result<Boolean> = runCatching {
        requireNhapKho()
        val ok = io {
            if (isMayQuayClient) {
                PosLanClient.call("deletePhieuChi", buildJsonObject {
                    put("idPhieuChi", idPhieuChi)
                    put("actorUsername", actorUser())
                }).jsonPrimitive.content.toBoolean()
            } else {
                LocalNccService.deletePhieuChi(idPhieuChi, actorUser())
            }
        }
        afterChange()
        ok
    }

    // ==================== PHIẾU NHẬP NHIỀU DÒNG & MẶT HÀNG SHOP ====================

    suspend fun luuPhieuNhapShop(req: PhieuNhapShopRequest): Result<PhieuNhapShopResult> = runCatching {
        requireNhapKho()
        if (req.lines.any { it.idFood <= 0L }) requireDanhMuc()
        val fullReq = req.copy(actorUsername = actorUser(), actorName = actorName())
        val result = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("luuPhieuNhapShop", buildJsonObject {
                    put("req", PosJson.encodeToJsonElement(PhieuNhapShopRequest.serializer(), fullReq))
                })
                PosJson.decodeFromJsonElement(PhieuNhapShopResult.serializer(), elem)
            } else {
                LocalNccService.luuPhieuNhapShop(fullReq)
            }
        }
        afterShopChange()
        result
    }

    suspend fun taoMatHangShop(mon: D_FOOD_MON, tonDauKy: Double): Result<D_FOOD_MON> = runCatching {
        requireDanhMuc()
        val created = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("taoMatHangShop", buildJsonObject {
                    put("mon", PosJson.encodeToJsonElement(D_FOOD_MONSerializer, mon))
                    put("tonDauKy", tonDauKy)
                    put("actorUsername", actorUser())
                    put("actorName", actorName())
                })
                PosJson.decodeFromJsonElement(D_FOOD_MONSerializer, elem)
            } else {
                LocalNccService.taoMatHangShop(mon, tonDauKy, actorUser(), actorName())
            }
        }
        afterShopChange()
        created
    }

    suspend fun capNhatThongTinShop(idFood: Long, maVach: String, baoHanhThang: Int, coHsd: Int, idNcc: Long): Result<D_FOOD_MON> = runCatching {
        requireDanhMuc()
        val mon = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("capNhatThongTinShop", buildJsonObject {
                    put("idFood", idFood)
                    put("maVach", maVach)
                    put("baoHanhThang", baoHanhThang)
                    put("coHsd", coHsd)
                    put("idNcc", idNcc)
                    put("actorUsername", actorUser())
                })
                PosJson.decodeFromJsonElement(D_FOOD_MONSerializer, elem)
            } else {
                LocalNccService.capNhatThongTinShop(idFood, maVach, baoHanhThang, coHsd, idNcc, actorUser())
            }
        }
        afterShopChange()
        mon
    }

    /** Tra mặt hàng theo mã vạch / mã hàng (ưu tiên danh sách đã tải, sau đó hỏi Máy quầy) */
    suspend fun timMatHangTheoMa(code: String, cached: List<D_FOOD_MON> = emptyList()): D_FOOD_MON? {
        val c = code.trim()
        if (c.isBlank()) return null
        cached.firstOrNull { (it.maVach.isNotBlank() && it.maVach == c) || (it.maFood.isNotBlank() && it.maFood.equals(c, ignoreCase = true)) }
            ?.let { return it }
        return runCatching {
            io {
                if (isMayQuayClient) {
                    val elem = PosLanClient.call("timMatHangTheoMa", buildJsonObject { put("code", c) })
                    if (elem is kotlinx.serialization.json.JsonNull) null else PosJson.decodeFromJsonElement(D_FOOD_MONSerializer, elem)
                } else {
                    LocalNccService.timMatHangTheoMa(c)
                }
            }
        }.getOrNull()
    }

    // ==================== HẠN SỬ DỤNG & BẢO HÀNH ====================

    suspend fun loadLoHsd(includeEmpty: Boolean = false): Result<List<ShopLoHsdRow>> = runCatching {
        io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("getLoHsdList", buildJsonObject { put("includeEmpty", includeEmpty) })
                PosJson.decodeFromJsonElement(ListSerializer(ShopLoHsdRow.serializer()), elem)
            } else {
                LocalNccService.getLoHsdList(includeEmpty)
            }
        }
    }

    suspend fun loadBaoHanh(limit: Int = 500): Result<List<ShopBaoHanhRow>> = runCatching {
        io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("getBaoHanhList", buildJsonObject { put("limit", limit) })
                PosJson.decodeFromJsonElement(ListSerializer(ShopBaoHanhRow.serializer()), elem)
            } else {
                LocalNccService.getBaoHanhList(limit)
            }
        }
    }
}
