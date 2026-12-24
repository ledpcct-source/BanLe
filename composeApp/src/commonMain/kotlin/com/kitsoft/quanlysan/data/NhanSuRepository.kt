package com.kitsoft.quanlysan.data

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.lan.PosChangeBus
import com.kitsoft.quanlysan.data.lan.PosJson
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.utils.KitLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Repository Quản lý Nhân sự, Phân quyền cá nhân & Đối soát Sổ thu Nhân viên (Tạm thu / Thu thanh toán / Bàn giao ca).
 * Hoạt động đồng nhất trên cả Máy chủ SQLite cục bộ và Điện thoại kết nối Máy quầy qua mạng LAN.
 */
object NhanSuRepository {

    private val _nhanVienList = MutableStateFlow<List<D_NHANVIEN>>(emptyList())
    val nhanVienList: StateFlow<List<D_NHANVIEN>> = _nhanVienList.asStateFlow()

    private val _staffSummaries = MutableStateFlow<List<StaffCollectionSummary>>(emptyList())
    val staffSummaries: StateFlow<List<StaffCollectionSummary>> = _staffSummaries.asStateFlow()

    private val _phieuThuList = MutableStateFlow<List<D_PHIEU_THU>>(emptyList())
    val phieuThuList: StateFlow<List<D_PHIEU_THU>> = _phieuThuList.asStateFlow()

    private val _banGiaoList = MutableStateFlow<List<D_BAN_GIAO_THU>>(emptyList())
    val banGiaoList: StateFlow<List<D_BAN_GIAO_THU>> = _banGiaoList.asStateFlow()

    private val _deviceRegistry = MutableStateFlow(DeviceRegistrySnapshot())
    val deviceRegistry: StateFlow<DeviceRegistrySnapshot> = _deviceRegistry.asStateFlow()

    private val isMayQuayClient: Boolean
        get() = AppConfig.serverType == ServerType.MAY_QUAY

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.Default) { block() }

    suspend fun refreshAll(fromEpochMs: Long = 0L, toEpochMs: Long = Long.MAX_VALUE) {
        runCatching {
            io {
                if (isMayQuayClient) {
                    val nvElem = PosLanClient.call("getDanhSachNhanVien", buildJsonObject {})
                    val sumElem = PosLanClient.call("getStaffCollectionSummaries", buildJsonObject {
                        put("fromEpochMs", fromEpochMs)
                        put("toEpochMs", toEpochMs)
                    })
                    val ptElem = PosLanClient.call("getPhieuThuList", buildJsonObject {
                        put("fromEpochMs", fromEpochMs)
                        put("toEpochMs", toEpochMs)
                        put("limit", 400)
                    })
                    val bgElem = PosLanClient.call("getLichSuBanGiaoThu", buildJsonObject { put("limit", 150) })

                    _nhanVienList.value = PosJson.decodeFromJsonElement(ListSerializer(D_NHANVIEN.serializer()), nvElem)
                    _staffSummaries.value = PosJson.decodeFromJsonElement(ListSerializer(StaffCollectionSummary.serializer()), sumElem)
                    _phieuThuList.value = PosJson.decodeFromJsonElement(ListSerializer(D_PHIEU_THU.serializer()), ptElem)
                    _banGiaoList.value = PosJson.decodeFromJsonElement(ListSerializer(D_BAN_GIAO_THU.serializer()), bgElem)
                } else {
                    _nhanVienList.value = LocalSqliteService.getDanhSachNhanVien()
                    _staffSummaries.value = LocalSqliteService.getStaffCollectionSummaries(fromEpochMs, toEpochMs)
                    _phieuThuList.value = LocalSqliteService.getPhieuThuList(fromEpochMs = fromEpochMs, toEpochMs = toEpochMs, limit = 400)
                    _banGiaoList.value = LocalSqliteService.getLichSuBanGiaoThu(150)
                }

                // Cập nhật lại quyền mới nhất cho phiên đăng nhập hiện tại nếu Quản lý vừa thay đổi quyền
                val curr = SessionManager.currentUser
                if (curr != null) {
                    val fresh = _nhanVienList.value.firstOrNull { it.tenDangNhap.equals(curr.tenDangNhap, ignoreCase = true) }
                    if (fresh != null) {
                        SessionManager.currentUser = fresh.copy(matKhau = "")
                    }
                }
                refreshDevicesInternal()
            }
        }.onFailure { KitLog.e("NhanSuRepository", "Lỗi tải dữ liệu nhân sự & sổ thu", it) }
    }

    private suspend fun refreshDevicesInternal() {
        val includeAll = SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
        val snap = runCatching {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("getDeviceRegistry", buildJsonObject {
                    put("includeAll", includeAll)
                })
                PosJson.decodeFromJsonElement(DeviceRegistrySnapshot.serializer(), elem)
            } else {
                LocalSqliteService.getDeviceRegistrySnapshot(
                    actorUsername = if (includeAll) SessionManager.currentUser?.tenDangNhap.orEmpty() else "",
                    includeAll = includeAll
                )
            }
        }.getOrNull()
        if (snap != null) {
            _deviceRegistry.value = snap
        }
    }

    suspend fun refreshDevices() {
        runCatching { io { refreshDevicesInternal() } }
            .onFailure { KitLog.e("NhanSuRepository", "Lỗi tải danh sách thiết bị", it) }
    }

    suspend fun registerMyDevice(customName: String = ""): Result<StaffDeviceRecord> = runCatching {
        if (customName.isNotBlank()) DeviceIdentity.saveCustomDisplayName(customName)
        val user = SessionManager.currentUser
        val devName = customName.trim().ifBlank { DeviceIdentity.displayName }
        val dev = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("registerMyDevice", buildJsonObject {
                    put("maThietBi", DeviceIdentity.code)
                    put("tenThietBi", devName)
                    put("actorName", user?.tenNhanVien.orEmpty())
                })
                PosJson.decodeFromJsonElement(StaffDeviceRecord.serializer(), elem)
            } else {
                val r = LocalSqliteService.registerOrRequestDevice(
                    rawDeviceCode = DeviceIdentity.code,
                    rawDeviceName = devName,
                    actorUsername = user?.tenDangNhap.orEmpty(),
                    actorName = user?.tenNhanVien.orEmpty(),
                    clientIp = "local",
                    isHostDevice = true
                )
                PosChangeBus.bump(PosChangeBus.SCOPE_NHAN_SU, remote = false)
                r
            }
        }
        refreshDevices()
        dev
    }

    suspend fun approveOrBindDevice(
        maThietBi: String,
        tenThietBi: String,
        idNhanVienGan: Long,
        trangThai: String = StaffDeviceStatus.DA_DUYET,
        ghiChu: String = ""
    ): Result<StaffDeviceRecord> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)) {
            throw Exception("Bạn không có quyền quản lý & gắn thiết bị nhân viên!")
        }
        val actor = SessionManager.currentUser?.tenDangNhap.orEmpty()
        val saved = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("approveOrBindDevice", buildJsonObject {
                    put("maThietBi", maThietBi)
                    put("tenThietBi", tenThietBi)
                    put("idNhanVienGan", idNhanVienGan)
                    put("trangThai", trangThai)
                    put("ghiChu", ghiChu)
                })
                PosJson.decodeFromJsonElement(StaffDeviceRecord.serializer(), elem)
            } else {
                val r = LocalSqliteService.approveOrBindDevice(
                    maThietBi = maThietBi,
                    tenThietBi = tenThietBi,
                    idNhanVienGan = idNhanVienGan,
                    trangThai = trangThai,
                    ghiChu = ghiChu,
                    actorUsername = actor
                )
                PosChangeBus.bump(PosChangeBus.SCOPE_NHAN_SU, remote = false)
                r
            }
        }
        refreshDevices()
        saved
    }

    suspend fun deleteDevice(maThietBi: String): Result<Boolean> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)) {
            throw Exception("Bạn không có quyền xóa thiết bị!")
        }
        val actor = SessionManager.currentUser?.tenDangNhap.orEmpty()
        val ok = io {
            if (isMayQuayClient) {
                PosLanClient.call("deleteDevice", buildJsonObject {
                    put("maThietBi", maThietBi)
                }).jsonPrimitive.booleanOrNull ?: true
            } else {
                val r = LocalSqliteService.deleteDevice(maThietBi, actor)
                PosChangeBus.bump(PosChangeBus.SCOPE_NHAN_SU, remote = false)
                r
            }
        }
        refreshDevices()
        ok
    }

    suspend fun setDeviceBindingPolicy(policy: String): Result<String> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)) {
            throw Exception("Bạn không có quyền đổi chính sách kiểm soát thiết bị!")
        }
        val actor = SessionManager.currentUser?.tenDangNhap.orEmpty()
        val updated = io {
            if (isMayQuayClient) {
                PosLanClient.call("setDeviceBindingPolicy", buildJsonObject {
                    put("policy", policy)
                }).jsonPrimitive.content
            } else {
                val r = LocalSqliteService.setDeviceBindingPolicy(policy, actor)
                PosChangeBus.bump(PosChangeBus.SCOPE_NHAN_SU, remote = false)
                r
            }
        }
        refreshDevices()
        updated
    }

    suspend fun saveNhanVien(nv: D_NHANVIEN, matKhauMoi: String = ""): Result<D_NHANVIEN> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)) {
            throw Exception("Bạn không có quyền quản lý tài khoản & phân quyền nhân viên!")
        }
        val actor = SessionManager.currentUser?.tenDangNhap.orEmpty()
        val saved = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("saveNhanVien", buildJsonObject {
                    put("nv", PosJson.encodeToJsonElement(D_NHANVIEN.serializer(), nv))
                    put("matKhauMoi", matKhauMoi)
                    put("actorUsername", actor)
                })
                PosJson.decodeFromJsonElement(D_NHANVIEN.serializer(), elem)
            } else {
                val r = LocalSqliteService.saveNhanVien(nv, matKhauMoi, actor)
                PosChangeBus.bump(PosChangeBus.SCOPE_NHAN_SU, remote = false)
                r
            }
        }
        refreshAll()
        saved
    }

    suspend fun deleteOrToggleNhanVien(idNhanVien: Long): Result<String> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)) {
            throw Exception("Bạn không có quyền khóa/xóa tài khoản nhân viên!")
        }
        val actor = SessionManager.currentUser?.tenDangNhap.orEmpty()
        val res = io {
            if (isMayQuayClient) {
                PosLanClient.call("deleteOrToggleNhanVien", buildJsonObject {
                    put("idNhanVien", idNhanVien)
                    put("actorUsername", actor)
                }).jsonPrimitive.content
            } else {
                val mode = LocalSqliteService.deleteOrToggleNhanVien(idNhanVien, actor)
                PosChangeBus.bump(PosChangeBus.SCOPE_NHAN_SU, remote = false)
                mode
            }
        }
        refreshAll()
        res
    }

    suspend fun doiMatKhauCaNhan(matKhauCu: String, matKhauMoi: String): Result<Boolean> = runCatching {
        val tk = SessionManager.currentUser?.tenDangNhap ?: throw Exception("Chưa đăng nhập!")
        io {
            if (isMayQuayClient) {
                val prim = PosLanClient.call("doiMatKhauCaNhan", buildJsonObject {
                    put("taiKhoan", tk)
                    put("matKhauCu", matKhauCu)
                    put("matKhauMoi", matKhauMoi)
                }).jsonPrimitive
                val raw = prim.content
                if (raw.contains('.')) {
                    SessionManager.updateLanSessionToken(raw)
                    true
                } else {
                    prim.booleanOrNull ?: true
                }
            } else {
                LocalSqliteService.doiMatKhauCaNhan(tk, matKhauCu, matKhauMoi)
            }
        }
    }

    suspend fun xacNhanBanGiaoThu(
        taiKhoanNv: String,
        tienThucNop: Long,
        ghiChu: String = ""
    ): Result<D_BAN_GIAO_THU> = runCatching {
        if (!SessionManager.hasPermission(StaffPermission.QUAN_LY_THU_NHAN_VIEN)) {
            throw Exception("Bạn không có quyền xác nhận thu lại tiền từ nhân viên!")
        }
        val user = SessionManager.currentUser
        val bg = io {
            if (isMayQuayClient) {
                val elem = PosLanClient.call("xacNhanBanGiaoThu", buildJsonObject {
                    put("taiKhoanNv", taiKhoanNv)
                    put("tienThucNop", tienThucNop)
                    put("ghiChu", ghiChu)
                    put("actorUsername", user?.tenDangNhap.orEmpty())
                    put("actorName", user?.tenNhanVien.orEmpty())
                })
                PosJson.decodeFromJsonElement(D_BAN_GIAO_THU.serializer(), elem)
            } else {
                val r = LocalSqliteService.xacNhanBanGiaoThu(
                    taiKhoanNv = taiKhoanNv,
                    tienThucNop = tienThucNop,
                    ghiChu = ghiChu,
                    actorUsername = user?.tenDangNhap.orEmpty(),
                    actorName = user?.tenNhanVien.orEmpty()
                )
                PosChangeBus.bump(PosChangeBus.SCOPE_NHAN_SU, remote = false)
                r
            }
        }
        refreshAll()
        bg
    }
}
