package com.kitsoft.quanlysan.data

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.lan.*
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.data.network.MenuApiClient
import com.kitsoft.quanlysan.data.network.SanApiClient
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.AppLifecycle
import com.kitsoft.quanlysan.utils.KitStorage
import io.ktor.client.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import com.kitsoft.quanlysan.utils.KitLog
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.datetime.Clock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot

class SanRepository(
    val apiClient: SanApiClient = SanApiClient(),
    val menuApiClient: MenuApiClient = MenuApiClient(),
    private val scope: CoroutineScope = CoroutineScope(
        Dispatchers.Default + SupervisorJob() + AppDiagnosticLogger.coroutineExceptionHandler("SanRepository")
    )
) {

    private val _sanList = MutableStateFlow<List<SanModel>>(emptyList())
    val sanList: StateFlow<List<SanModel>> = _sanList.asStateFlow()

    private val _menuList = MutableStateFlow<List<MonDichVu>>(emptyList())
    val menuList: StateFlow<List<MonDichVu>> = _menuList.asStateFlow()

    private val _datSanList = MutableStateFlow<List<DatSanItem>>(emptyList())
    val datSanList: StateFlow<List<DatSanItem>> = _datSanList.asStateFlow()

    private val _currentOrders = MutableStateFlow<Map<Long, List<OrderItem>>>(emptyMap())
    val currentOrders: StateFlow<Map<Long, List<OrderItem>>> = _currentOrders.asStateFlow()

    private val _isLoading = MutableStateFlow<Boolean>(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isOnline = MutableStateFlow<Boolean>(false)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _isConnectingAction = MutableStateFlow(false)
    val isConnectingAction: StateFlow<Boolean> = _isConnectingAction.asStateFlow()

    private val _connectingActionMessage = MutableStateFlow("")
    val connectingActionMessage: StateFlow<String> = _connectingActionMessage.asStateFlow()

    val lastDebugSql: String get() = menuApiClient.lastDebugSql
    val lastCbResult: String get() = menuApiClient.lastCbResult
    val lastMenuCount: Int get() = menuApiClient.lastCount
    val lastSanDebugResponse: String get() = apiClient.lastDebugResponse
    var lastFetchDurationMs by mutableStateOf(0L)

    private val _realtimeNotification = MutableSharedFlow<String>(extraBufferCapacity = 5)
    val realtimeNotification: SharedFlow<String> = _realtimeNotification.asSharedFlow()

    private val _lastPaidReceipt = MutableStateFlow<LastPaidReceiptInfo?>(null)
    val lastPaidReceipt: StateFlow<LastPaidReceiptInfo?> = _lastPaidReceipt.asStateFlow()

    private val _chiBanHangCart = MutableStateFlow<Map<Long, Int>>(loadPersistedChiBanHangCart())
    val chiBanHangCart: StateFlow<Map<Long, Int>> = _chiBanHangCart.asStateFlow()

    private val _chiBanHangPrices = MutableStateFlow<Map<Long, Long>>(loadPersistedChiBanHangPrices())
    val chiBanHangPrices: StateFlow<Map<Long, Long>> = _chiBanHangPrices.asStateFlow()

    private val _khuyenMaiList = MutableStateFlow<List<D_KHUYEN_MAI>>(emptyList())
    val khuyenMaiList: StateFlow<List<D_KHUYEN_MAI>> = _khuyenMaiList.asStateFlow()

    suspend fun refreshKhuyenMai() {
        apiClient.getKhuyenMaiList().onSuccess { list ->
            _khuyenMaiList.value = list
        }
    }

    suspend fun saveKhuyenMai(km: D_KHUYEN_MAI): Result<D_KHUYEN_MAI> {
        val res = apiClient.saveKhuyenMai(km)
        if (res.isSuccess) refreshKhuyenMai()
        return res
    }

    suspend fun toggleKhuyenMai(idKm: Long, active: Boolean): Result<Boolean> {
        val res = apiClient.toggleKhuyenMai(idKm, active)
        if (res.isSuccess) refreshKhuyenMai()
        return res
    }

    suspend fun deleteKhuyenMai(idKm: Long): Result<Boolean> {
        val res = apiClient.deleteKhuyenMai(idKm)
        if (res.isSuccess) refreshKhuyenMai()
        return res
    }

    suspend fun ganMonVaoKhuyenMai(idKm: Long, idFoods: List<Long>, phanTram: Double, ghiChu: String = ""): Result<D_KHUYEN_MAI> {
        val res = apiClient.ganMonVaoKhuyenMai(idKm, idFoods, phanTram, ghiChu)
        if (res.isSuccess) refreshKhuyenMai()
        return res
    }

    suspend fun capNhatPhanTramMonKm(idKm: Long, idFood: Long, phanTram: Double): Result<D_KHUYEN_MAI> {
        val res = apiClient.capNhatPhanTramMonKm(idKm, idFood, phanTram)
        if (res.isSuccess) refreshKhuyenMai()
        return res
    }

    suspend fun capNhatPhanTramTatCaMonKm(idKm: Long, phanTram: Double): Result<D_KHUYEN_MAI> {
        val res = apiClient.capNhatPhanTramTatCaMonKm(idKm, phanTram)
        if (res.isSuccess) refreshKhuyenMai()
        return res
    }

    suspend fun xoaMonKhoiKhuyenMai(idKm: Long, idFoods: List<Long>): Result<D_KHUYEN_MAI> {
        val res = apiClient.xoaMonKhoiKhuyenMai(idKm, idFoods)
        if (res.isSuccess) refreshKhuyenMai()
        return res
    }

    suspend fun apKhuyenMaiChoBan(idBan: Long, idKm: Long): Result<ChiTietSanResponse> =
        apNhieuKhuyenMaiChoBan(idBan, if (idKm > 0L) listOf(idKm) else emptyList())

    suspend fun apNhieuKhuyenMaiChoBan(idBan: Long, idKms: List<Long>): Result<ChiTietSanResponse> {
        val res = apiClient.apNhieuKhuyenMaiChoBan(idBan, idKms)
        if (res.isSuccess) {
            val detail = res.getOrNull()
            if (detail != null) {
                val map = _currentOrders.value.toMutableMap()
                map[idBan] = detail.chiTietMon
                _currentOrders.value = map
            }
            refreshSansAndBookingsOnly()
        }
        return res
    }

    suspend fun huyKhuyenMaiBan(idBan: Long): Result<ChiTietSanResponse> {
        val res = apiClient.huyKhuyenMaiBan(idBan)
        if (res.isSuccess) {
            val detail = res.getOrNull()
            if (detail != null) {
                val map = _currentOrders.value.toMutableMap()
                map[idBan] = detail.chiTietMon
                _currentOrders.value = map
            }
            refreshSansAndBookingsOnly()
        }
        return res
    }

    suspend fun getDoanhThuVaKhuyenMaiReport(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE
    ): Result<DoanhThuKhuyenMaiReport> {
        return apiClient.getDoanhThuVaKhuyenMaiReport(fromEpochMs, toEpochMs)
    }

    suspend fun getThongKeHuyMonReport(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE
    ): Result<ThongKeHuyMonReport> {
        return apiClient.getThongKeHuyMonReport(fromEpochMs, toEpochMs)
    }

    suspend fun getLichSuInHoaDon(
        idHdon: Long = 0L,
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE,
        limit: Int = 300
    ): Result<List<HoaDonPrintLogRow>> {
        return apiClient.getLichSuInHoaDon(idHdon, fromEpochMs, toEpochMs, limit)
    }

    companion object {
        private const val KEY_CBH_DRAFT_CART = "KS_CBH_DRAFT_CART_V1"
        private const val KEY_CBH_DRAFT_PRICES = "KS_CBH_DRAFT_PRICES_V1"
        private const val KEY_CBH_DRAFT_HDON = "KS_CBH_DRAFT_HDON_V1"

        private fun loadPersistedChiBanHangCart(): Map<Long, Int> {
            val raw = KitStorage.getString(KEY_CBH_DRAFT_CART, "").trim()
            if (raw.isBlank()) return emptyMap()
            return buildMap {
                raw.split(",").forEach { token ->
                    val parts = token.split(":")
                    if (parts.size == 2) {
                        val id = parts[0].toLongOrNull() ?: return@forEach
                        val qty = parts[1].toIntOrNull() ?: return@forEach
                        if (id > 0L && qty > 0) put(id, qty)
                    }
                }
            }
        }

        private fun loadPersistedChiBanHangPrices(): Map<Long, Long> {
            val raw = KitStorage.getString(KEY_CBH_DRAFT_PRICES, "").trim()
            if (raw.isBlank()) return emptyMap()
            return buildMap {
                raw.split(",").forEach { token ->
                    val parts = token.split(":")
                    if (parts.size == 2) {
                        val id = parts[0].toLongOrNull() ?: return@forEach
                        val gia = parts[1].toLongOrNull() ?: return@forEach
                        if (id > 0L && gia >= 0L) put(id, gia)
                    }
                }
            }
        }
    }

    private fun persistChiBanHangDraft(
        cart: Map<Long, Int> = _chiBanHangCart.value,
        prices: Map<Long, Long> = _chiBanHangPrices.value
    ) {
        if (cart.isEmpty()) {
            KitStorage.putString(KEY_CBH_DRAFT_CART, "")
            KitStorage.putString(KEY_CBH_DRAFT_PRICES, "")
            KitStorage.putString(KEY_CBH_DRAFT_HDON, "")
            return
        }
        val cartEncoded = cart.entries
            .filter { it.key > 0L && it.value > 0 }
            .joinToString(",") { "${it.key}:${it.value}" }
        val pricesEncoded = prices.entries
            .filter { it.key in cart && it.value >= 0L }
            .joinToString(",") { "${it.key}:${it.value}" }
        KitStorage.putString(KEY_CBH_DRAFT_CART, cartEncoded)
        KitStorage.putString(KEY_CBH_DRAFT_PRICES, pricesEncoded)
    }

    fun getChiBanHangDraftHdonId(): Long =
        KitStorage.getString(KEY_CBH_DRAFT_HDON, "").toLongOrNull() ?: 0L

    fun setChiBanHangDraftHdonId(idHdon: Long) {
        KitStorage.putString(KEY_CBH_DRAFT_HDON, if (idHdon > 0L) idHdon.toString() else "")
    }

    fun updateChiBanHangCart(map: Map<Long, Int>) {
        val cleaned = map.filterValues { it > 0 }
        _chiBanHangCart.value = cleaned
        val nextPrices = if (cleaned.isEmpty()) {
            _chiBanHangPrices.value = emptyMap()
            emptyMap()
        } else {
            _chiBanHangPrices.updateAndGet { prices ->
                val remaining = prices.filterKeys { it in cleaned }
                if (remaining.size != prices.size) remaining else prices
            }
        }
        persistChiBanHangDraft(cleaned, nextPrices)
    }

    /**
     * Cập nhật giỏ hàng nguyên tử (atomic) trên live StateFlow và lưu bền xuống bộ nhớ máy
     * để chống mất món khi chọn thủ công xen kẽ giọng nói hoặc khi người dùng tắt hẳn ứng dụng mở lại.
     */
    fun mutateChiBanHangCart(transform: (Map<Long, Int>) -> Map<Long, Int>): Map<Long, Int> {
        val next = _chiBanHangCart.updateAndGet { current ->
            transform(current).filterValues { it > 0 }
        }
        val nextPrices = if (next.isEmpty()) {
            _chiBanHangPrices.value = emptyMap()
            emptyMap()
        } else {
            _chiBanHangPrices.updateAndGet { prices ->
                val remaining = prices.filterKeys { it in next }
                if (remaining.size != prices.size) remaining else prices
            }
        }
        persistChiBanHangDraft(next, nextPrices)
        return next
    }

    fun updateChiBanHangPrices(map: Map<Long, Long>) {
        _chiBanHangPrices.value = map
        persistChiBanHangDraft(_chiBanHangCart.value, map)
    }

    fun mutateChiBanHangPrices(transform: (Map<Long, Long>) -> Map<Long, Long>) {
        val next = _chiBanHangPrices.updateAndGet(transform)
        persistChiBanHangDraft(_chiBanHangCart.value, next)
    }

    suspend fun ensureWalkInTable(): Result<D_FOOD_BAN> {
        val res = apiClient.ensureWalkInTable()
        if (res.isSuccess) {
            refreshSansAndBookingsOnly()
        }
        return res
    }

    suspend fun renameBan(idBan: Long, newName: String): Result<Boolean> {
        val res = apiClient.renameSan(idBan, newName)
        if (res.isSuccess) {
            refreshSansAndBookingsOnly()
        }
        return res
    }

    suspend fun huyMoSan(idBan: Long): Result<Boolean> {
        val res = apiClient.huyMoSan(idBan)
        if (res.isSuccess) {
            updateChiBanHangCart(emptyMap())
            val current = _currentOrders.value.toMutableMap()
            current.remove(idBan)
            _currentOrders.value = current
            refreshSansAndBookingsOnly()
        }
        return res
    }

    suspend fun refreshLastPaidReceipt(idBan: Long = 0L) {
        apiClient.getLastPaidReceipt(idBan).onSuccess { rec ->
            if (rec != null) _lastPaidReceipt.value = rec
        }
    }

    private var realtimeJob: Job? = null
    private var lastKnownTimestamp: Long = 0L

    init {
        scope.launch {
            refreshData()
            startRealtimeListener()
        }
        // Khi máy tính này đang làm Máy quầy (SQLITE_LOCAL), tự làm mới giao diện mỗi khi Điện thoại ghi dữ liệu
        scope.launch {
            PosChangeBus.events.collect { ev ->
                if (ev.remote && AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                    when (ev.s) {
                        PosChangeBus.SCOPE_SAN -> refreshSansAndBookingsOnly()
                        PosChangeBus.SCOPE_MENU -> refreshMenu()
                        PosChangeBus.SCOPE_KHO -> KhoRepository.notifyExternalChange()
                        PosChangeBus.SCOPE_NHAN_SU -> NhanSuRepository.refreshAll()
                        else -> {
                            refreshData()
                            KhoRepository.notifyExternalChange()
                            NhanSuRepository.refreshAll()
                        }
                    }
                    _realtimeNotification.tryEmit("📡 Đã cập nhật thao tác mới từ Điện thoại!")
                }
            }
        }
    }

    private suspend fun refreshSansAndBookingsOnly(baseUrl: String = AppConfig.baseUrl) {
        apiClient.baseUrl = baseUrl
        apiClient.getDanhSachSan().onSuccess { remoteSans ->
            _sanList.value = remoteSans.sortedWith(
                compareBy<SanModel> { it.stt }
                    .thenByDescending { it.isMangVe == 1 }
                    .thenBy { it.idBan }
            )
            _isOnline.value = true
        }
        apiClient.getLichDatSan().onSuccess { _datSanList.value = it }
    }

    suspend fun refreshData(baseUrl: String = AppConfig.baseUrl) {
        _isLoading.value = true
        _lastError.value = null
        apiClient.baseUrl = baseUrl
        menuApiClient.baseUrl = baseUrl

        val startTime = Clock.System.now().toEpochMilliseconds()

        // 1. Tải danh sách sân từ máy chủ (GET /api/san/danh-sach)
        val sanResult = apiClient.getDanhSachSan()
        sanResult.onSuccess { remoteSans ->
            _sanList.value = remoteSans.sortedWith(
                compareBy<SanModel> { it.stt }
                    .thenByDescending { it.isMangVe == 1 }
                    .thenBy { it.idBan }
            )
            _isOnline.value = true
        }.onFailure { err ->
            _isOnline.value = false
            _lastError.value = err.message ?: "Không thể kết nối máy chủ"
        }

        // 2. Tải danh mục món/dịch vụ từ máy chủ qua MenuApiClient (GET /api/san/mon-dich-vu)
        val menuResult = menuApiClient.getListMonDichVu()
        menuResult.onSuccess { remoteMenus ->
            _menuList.value = remoteMenus
        }
        refreshKhuyenMai()

        // 3. Tải lịch đặt sân từ máy chủ (GET /api/san/lich-dat)
        val datSanResult = apiClient.getLichDatSan()
        datSanResult.onSuccess { remoteDatSan ->
            _datSanList.value = remoteDatSan
        }

        val elapsed = Clock.System.now().toEpochMilliseconds() - startTime
        Snapshot.withMutableSnapshot {
            lastFetchDurationMs = elapsed
        }
        _isLoading.value = false
    }

    suspend fun refreshMenu(filter: D_FOOD_MON = D_FOOD_MON(tagNhom = "CAFE")) {
        val result = menuApiClient.getListMonDichVu(filter)
        result.onSuccess { remoteMenus ->
            _menuList.value = remoteMenus
        }
        refreshKhuyenMai()
    }

    suspend fun refreshMenu(search: String) {
        refreshMenu(D_FOOD_MON(tenFood = search, tagNhom = "CAFE"))
    }

    /**
     * Thêm món / dịch vụ mới và tự động cập nhật danh sách thực đơn
     */
    suspend fun themMonDichVu(
        maFood: String = "",
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        loai: String = "Nước uống / Giải khát",
        ghiChu: String = "",
        khungGio: Boolean = false,
        giaVon: Long = 0L,
        slTonDauKy: Double = 0.0,
        slToiThieu: Double = 0.0,
        tenNcc: String = "",
        quanLyTon: Int = 1,
        giaDong: Boolean = false,
        hinhAnh: String = "",
        danhSachCa: List<D_FOOD_MON_CA> = emptyList()
    ): Result<Boolean> {
        val res = menuApiClient.themMonDichVu(
            maFood = maFood,
            tenFood = tenFood,
            dviTinh = dviTinh,
            donGia = donGia,
            loai = loai,
            ghiChu = ghiChu,
            khungGio = khungGio,
            giaVon = giaVon,
            slTonDauKy = slTonDauKy,
            slToiThieu = slToiThieu,
            tenNcc = tenNcc,
            quanLyTon = quanLyTon,
            giaDong = giaDong,
            hinhAnh = hinhAnh,
            danhSachCa = danhSachCa
        )
        if (res.isSuccess) {
            refreshMenu()
            if (AppConfig.isShopMode) KhoRepository.refreshAll()
        }
        return res
    }

    /**
     * Cập nhật thông tin món / dịch vụ đã có
     */
    suspend fun suaMonDichVu(
        idFood: Long,
        maFood: String = "",
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        loai: String = "Nước uống / Giải khát",
        ghiChu: String = "",
        khungGio: Boolean = false,
        giaVon: Long = -1L,
        slToiThieu: Double = -1.0,
        tenNcc: String? = null,
        quanLyTon: Int = -1,
        giaDong: Boolean = false,
        hinhAnh: String? = null,
        danhSachCa: List<D_FOOD_MON_CA>? = null
    ): Result<Boolean> {
        val res = menuApiClient.suaMonDichVu(
            idFood = idFood,
            maFood = maFood,
            tenFood = tenFood,
            dviTinh = dviTinh,
            donGia = donGia,
            loai = loai,
            ghiChu = ghiChu,
            khungGio = khungGio,
            giaVon = giaVon,
            slToiThieu = slToiThieu,
            tenNcc = tenNcc,
            quanLyTon = quanLyTon,
            giaDong = giaDong,
            hinhAnh = hinhAnh,
            danhSachCa = danhSachCa
        )
        if (res.isSuccess) {
            refreshMenu()
            if (AppConfig.isShopMode) KhoRepository.refreshAll()
        }
        return res
    }

    /**
     * Xóa món / dịch vụ khỏi thực đơn (có kiểm tra ràng buộc xem món đã được sử dụng chưa)
     */
    suspend fun xoaMonDichVu(idFood: Long): Result<Boolean> {
        if ((_chiBanHangCart.value[idFood] ?: 0) > 0) {
            val ten = _menuList.value.firstOrNull { it.idFood == idFood }?.tenFood ?: "Món #$idFood"
            return Result.failure(Exception("Món [$ten] đang nằm trong đơn bán hàng chưa chốt, tuyệt đối không thể xóa!"))
        }
        val res = menuApiClient.xoaMonDichVu(idFood)
        if (res.isSuccess) {
            refreshMenu()
        }
        return res
    }

    /**
     * Thêm mới hoặc cập nhật sân / bàn từ Mobile POS
     */
    suspend fun themSan(
        tenBan: String,
        loaiSan: String,
        kichThuoc: String = "",
        soCho: Int = 4,
        donGiaGio: Long = 0,
        idMonMdinh: Long = 0,
        tenMonMdinh: String = "",
        tenKvuc: String = "",
        viTri: String = "",
        stt: Int = 0,
        isMangVe: Int = 0,
        ghiChu: String = ""
    ): Result<Boolean> {
        val res = apiClient.themSan(
            tenBan = tenBan,
            loaiSan = loaiSan,
            kichThuoc = kichThuoc,
            soCho = soCho,
            donGiaGio = donGiaGio,
            idMonMdinh = idMonMdinh,
            tenMonMdinh = tenMonMdinh,
            tenKvuc = tenKvuc,
            viTri = viTri,
            stt = stt,
            isMangVe = isMangVe,
            ghiChu = ghiChu
        )
        if (res.isSuccess) {
            refreshData()
        }
        return res
    }

    suspend fun suaSan(
        idBan: Long,
        tenBan: String,
        loaiSan: String,
        kichThuoc: String = "",
        soCho: Int = 4,
        donGiaGio: Long = 0,
        idMonMdinh: Long = 0,
        tenMonMdinh: String = "",
        tenKvuc: String = "",
        viTri: String = "",
        stt: Int = 0,
        isMangVe: Int = 0,
        ghiChu: String = ""
    ): Result<Boolean> {
        val res = apiClient.suaSan(
            idBan = idBan,
            tenBan = tenBan,
            loaiSan = loaiSan,
            kichThuoc = kichThuoc,
            soCho = soCho,
            donGiaGio = donGiaGio,
            idMonMdinh = idMonMdinh,
            tenMonMdinh = tenMonMdinh,
            tenKvuc = tenKvuc,
            viTri = viTri,
            stt = stt,
            isMangVe = isMangVe,
            ghiChu = ghiChu
        )
        if (res.isSuccess) {
            refreshData()
        }
        return res
    }

    suspend fun xoaSan(idBan: Long): Result<Boolean> {
        val res = apiClient.xoaSan(idBan)
        if (res.isSuccess) {
            refreshData()
        }
        return res
    }

    /**
     * Chuyển đổi trạng thái FAVOURITE (ghim/bỏ ghim món yêu thích lên đầu)
     */
    fun toggleFavourite(idFood: Long, currentFav: Int) {
        val newFav = if (currentFav == 1) 0 else 1
        // Optimistic UI update ngay lập tức
        _menuList.value = _menuList.value.map {
            if (it.idFood == idFood) it.copy(favourite = newFav) else it
        }
        scope.launch {
            val res = menuApiClient.updateMonFavourite(idFood, newFav)
            if (res.isFailure) {
                // Hoàn tác nếu máy chủ trả về lỗi
                _menuList.value = _menuList.value.map {
                    if (it.idFood == idFood) it.copy(favourite = currentFav) else it
                }
            }
        }
    }

    /**
     * Lắng nghe sự kiện thời gian thực (SSE Stream + Version Fallback) từ máy chủ Spring Boot
     */
    fun startRealtimeListener(baseUrl: String = AppConfig.baseUrl) {
        realtimeJob?.cancel()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            _isOnline.value = true
            _lastError.value = null
            LanConnectionState.reset()
            return
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            startMayQuaySseListener()
            return
        }
        realtimeJob = scope.launch(Dispatchers.Default) {
            val sseClient = HttpClient()
            try {
                while (isActive) {
                    try {
                        val sseUrl = AppConfig.Endpoints.streamEvents(baseUrl)
                        sseClient.prepareGet(sseUrl) {
                            header(HttpHeaders.Accept, "text/event-stream")
                            header(HttpHeaders.CacheControl, "no-cache")
                            SessionManager.applyAuthHeader(this)
                        }.execute { response ->
                            if (response.status.isSuccess()) {
                                _isOnline.value = true
                                val channel: ByteReadChannel = response.bodyAsChannel()
                                while (!channel.isClosedForRead && isActive) {
                                    val line = channel.readUTF8Line() ?: break
                                    if (line.startsWith("data:")) {
                                        val data = line.removePrefix("data:").trim()
                                        handleRealtimeEvent(data, baseUrl)
                                    }
                                }
                            }
                        }
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        // Nếu mạng không hỗ trợ SSE stream dài, fallback kiểm tra timestamp
                        fallbackPollVersion(baseUrl)
                    }
                    delay(3000)
                }
            } finally {
                runCatching { sseClient.close() }
            }
        }
    }

    /**
     * Luồng SSE chuyên biệt cho chế độ Kết nối Máy quầy (MAY_QUAY) tối ưu pin:
     *  - Tự động ĐÓNG kết nối khi ứng dụng chuyển xuống chạy nền (0% hao pin ngầm)
     *  - Khi mở lại ứng dụng: kiểm tra & đẩy hàng đợi lưu tạm rồi mở lại 1 kết nối SSE duy nhất
     *  - Heartbeat 25 giây, thử lại giãn dần 1s -> 2s -> 5s -> 15s -> 30s khi mất mạng
     */
    private fun startMayQuaySseListener() {
        realtimeJob = scope.launch(Dispatchers.Default) {
            val sseClient = HttpClient {
                install(HttpTimeout) {
                    connectTimeoutMillis = 5_000
                    socketTimeoutMillis = PosLan.CLIENT_IDLE_TIMEOUT_MS
                    requestTimeoutMillis = Long.MAX_VALUE
                }
                expectSuccess = false
            }
            try {
                AppLifecycle.isForeground.collectLatest { isForeground ->
                    if (!isForeground) {
                        LanConnectionState.markPaused()
                        return@collectLatest
                    }
                    var backoffMs = 1_000L
                    while (isActive && AppConfig.serverType == ServerType.MAY_QUAY) {
                        val host = AppConfig.mayQuayHost.trim()
                        val port = AppConfig.mayQuayPort
                        if (host.isBlank()) {
                            LanConnectionState.markOffline("Chưa nhập địa chỉ IP Máy quầy")
                            _isOnline.value = false
                            delay(4_000)
                            continue
                        }
                        LanConnectionState.markConnecting()
                        try {
                            val sseUrl = "http://$host:$port${PosLan.PATH_EVENTS}"
                            sseClient.prepareGet(sseUrl) {
                                header(HttpHeaders.Accept, "text/event-stream")
                                header(HttpHeaders.CacheControl, "no-cache")
                                header(PosLan.HEADER_PIN, AppConfig.mayQuayPin)
                                header(PosLan.HEADER_DEVICE, PosLanClient.deviceLabel())
                                header(PosLan.HEADER_CLIENT_ID, com.kitsoft.quanlysan.license.LicenseManager.getOrCreateClientDeviceId())
                            }.execute { response ->
                                if (response.status == HttpStatusCode.Unauthorized) {
                                    LanConnectionState.markOffline("Sai mã PIN Máy quầy!")
                                    _isOnline.value = false
                                    backoffMs = 10_000L
                                    return@execute
                                }
                                if (response.status == HttpStatusCode.Forbidden) {
                                    LanConnectionState.markOffline("Máy chủ đã đủ số lượng máy con theo gói bản quyền!")
                                    _isOnline.value = false
                                    backoffMs = 15_000L
                                    return@execute
                                }
                                if (!response.status.isSuccess()) {
                                    LanConnectionState.markOffline("Máy quầy lỗi HTTP ${response.status.value}")
                                    _isOnline.value = false
                                    return@execute
                                }

                                backoffMs = 1_000L
                                _isOnline.value = true
                                _lastError.value = null
                                LanConnectionState.markOnline()

                                if (PosOutbox.count > 0) {
                                    PosOutbox.flush().onSuccess { sent ->
                                        if (sent > 0) {
                                            _realtimeNotification.tryEmit("✅ Đã đồng bộ $sent thao tác lưu tạm lên Máy quầy!")
                                            refreshData()
                                        }
                                    }
                                }

                                val channel: ByteReadChannel = response.bodyAsChannel()
                                while (!channel.isClosedForRead && isActive) {
                                    val line = channel.readUTF8Line() ?: break
                                    if (line.startsWith(":")) {
                                        LanConnectionState.markOnline()
                                    } else if (line.startsWith("data:")) {
                                        val payload = line.removePrefix("data:").trim()
                                        val ev = runCatching {
                                            PosJson.decodeFromString(PosChangeEvent.serializer(), payload)
                                        }.getOrNull()
                                        if (ev != null) {
                                            val prevVer = LanConnectionState.serverVersion
                                            LanConnectionState.markOnline(ev.v)
                                            if (ev.s == "INIT") {
                                                if (prevVer == 0L || prevVer != ev.v) {
                                                    scope.launch(Dispatchers.Default) {
                                                        ServerConfigSync.refreshFromMayQuay()
                                                        refreshData()
                                                        KhoRepository.refreshAll()
                                                        NhanSuRepository.refreshAll()
                                                    }
                                                }
                                            } else {
                                                val eventScope = ev.s
                                                scope.launch(Dispatchers.Default) {
                                                    when (eventScope) {
                                                        PosChangeBus.SCOPE_CONFIG -> {
                                                            ServerConfigSync.refreshFromMayQuay()
                                                            _realtimeNotification.tryEmit("⚙️ Máy quầy vừa đổi chế độ: ${com.kitsoft.quanlysan.config.OperatingMode.cheDo.title}")
                                                        }
                                                        PosChangeBus.SCOPE_SAN -> refreshSansAndBookingsOnly()
                                                        PosChangeBus.SCOPE_MENU -> refreshMenu()
                                                        PosChangeBus.SCOPE_KHO -> KhoRepository.refreshAll()
                                                        PosChangeBus.SCOPE_NHAN_SU -> NhanSuRepository.refreshAll()
                                                        else -> {
                                                            refreshData()
                                                            KhoRepository.notifyExternalChange()
                                                            NhanSuRepository.refreshAll()
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            _isOnline.value = false
                            LanConnectionState.markOffline("Mất kết nối Máy quầy ($host:$port)")
                        }

                        delay(backoffMs)
                        backoffMs = when {
                            backoffMs < 2_000L -> 2_000L
                            backoffMs < 5_000L -> 5_000L
                            backoffMs < 15_000L -> 15_000L
                            else -> 30_000L
                        }
                    }
                }
            } finally {
                runCatching { sseClient.close() }
            }
        }
    }

    /** Thử kết nối lại ngay lập tức (hiển thị Dialog Loading kết nối) và đồng bộ hàng đợi lưu tạm */
    fun reconnectMayQuayNow() {
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            scope.launch {
                _isConnectingAction.value = true
                _connectingActionMessage.value = "Đang kết nối lại tới Máy quầy ${AppConfig.mayQuayHost}:${AppConfig.mayQuayPort}..."
                try {
                    val pingRes = PosLanClient.testConnection(
                        host = AppConfig.mayQuayHost,
                        port = AppConfig.mayQuayPort,
                        pin = AppConfig.mayQuayPin
                    )
                    pingRes.onFailure { err ->
                        _realtimeNotification.tryEmit("⚠️ Không kết nối được Máy quầy: ${err.message}")
                        return@launch
                    }
                    if (PosOutbox.count > 0) {
                        _connectingActionMessage.value = "Đang đồng bộ ${PosOutbox.count} thao tác lưu tạm lên Máy quầy..."
                        PosOutbox.flush().onSuccess { sent ->
                            if (sent > 0) {
                                _realtimeNotification.tryEmit("✅ Đã đồng bộ $sent thao tác lưu tạm lên Máy quầy!")
                            }
                        }
                    }
                    _connectingActionMessage.value = "Đang tải dữ liệu mới nhất từ Máy quầy..."
                    refreshData()
                    startRealtimeListener()
                    _realtimeNotification.tryEmit("🟢 Đã kết nối ổn định với Máy quầy!")
                } catch (t: Throwable) {
                    if (t is kotlinx.coroutines.CancellationException) throw t
                    AppDiagnosticLogger.connection("Lỗi khi kết nối lại Máy quầy", t.message.orEmpty(), isError = true, tr = t)
                    _realtimeNotification.tryEmit("⚠️ Lỗi kết nối: ${AppDiagnosticLogger.rootCauseMessage(t)}")
                } finally {
                    _isConnectingAction.value = false
                    _connectingActionMessage.value = ""
                }
            }
        } else {
            scope.launch { refreshData() }
        }
    }

    private suspend fun handleRealtimeEvent(data: String, baseUrl: String) {
        println("📩 [Realtime Mobile] Nhận sự kiện từ máy chủ: $data")
        if (AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.FIREBASE) {
            if (data.isNotBlank() && data != "null") {
                refreshData(baseUrl)
            }
            return
        }
        // 1. Cập nhật thực đơn món & dịch vụ
        if (data.contains("MENU_UPDATED") || data.contains("FOOD_UPDATED")) {
            println("🔄 [Realtime Mobile] Máy chủ vừa cập nhật món mới! Đang tải lại danh mục...")
            refreshMenu()
            _realtimeNotification.tryEmit("🔔 Có món mới vừa được cập nhật từ máy chủ!")
        }
        // 2. Cập nhật trạng thái sân bãi
        if (data.contains("SAN_CLOSED") || data.contains("SAN_OPENED") ||
            data.contains("ORDER_ITEM_ADDED") || data.contains("ORDER_ITEM_REMOVED") ||
            data.contains("SAN_BOOKED") || data.contains("SAN_UPDATED")
        ) {
            println("🔄 [Realtime Mobile] Trạng thái sân vừa thay đổi! Đang cập nhật lại...")
            refreshData(baseUrl)
            if (data.contains("SAN_CLOSED")) {
                _realtimeNotification.tryEmit("🔔 Có sân/bàn vừa được thanh toán & trả sân!")
            } else if (data.contains("SAN_OPENED")) {
                _realtimeNotification.tryEmit("🔔 Có sân/bàn vừa được mở sử dụng!")
            }
        }
    }

    private suspend fun fallbackPollVersion(baseUrl: String) {
        if (AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.FIREBASE) {
            return
        }
        try {
            val versionUrl = AppConfig.Endpoints.version(baseUrl)
            val client = apiClient.client
            val res: String = client.get(versionUrl).bodyAsText()
            val match = """"lastChangeTimestamp"\s*:\s*(\d+)""".toRegex().find(res)
            val ts = match?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            if (lastKnownTimestamp > 0 && ts > lastKnownTimestamp) {
                println("🔄 [Realtime Fallback] Phát hiện thay đổi từ server timestamp: $ts > $lastKnownTimestamp")
                refreshData(baseUrl)
                refreshMenu()
                _realtimeNotification.tryEmit("🔔 Dữ liệu vừa được đồng bộ từ máy chủ!")
            }
            if (ts > 0) {
                lastKnownTimestamp = ts
            }
            _isOnline.value = true
        } catch (ignored: Exception) {
            _isOnline.value = false
        }
    }

    fun moSan(idBan: Long, tenKhach: String, sdt: String, tgVao: String) {
        val previousSnapshot = _sanList.value.firstOrNull { it.idBan == idBan }
        val tempHdonId = Clock.System.now().toEpochMilliseconds()
        val menus = _menuList.value
        _sanList.value = _sanList.value.map { san ->
            if (san.idBan == idBan) {
                val defaultMon = san.resolveMonMacDinh(menus)
                val normalDefault = defaultMon?.takeIf { !it.isTinhGio }
                san.copy(
                    tinhTrangStr = "DANG_THUE",
                    idHdonHienTai = tempHdonId,
                    khachDangThue = tenKhach.ifBlank { "Khách chơi" },
                    sdtKhach = sdt,
                    tgBatDau = tgVao.ifBlank { "Vừa vào" },
                    thoiGianDaChoi = "0h 01m",
                    soLuongMon = if (normalDefault != null) 1 else 0,
                    tongTienTamTinh = san.effectiveDonGiaGioHienTai(menus) + (normalDefault?.donGia ?: 0L)
                )
            } else san
        }
        scope.launch {
            val res = apiClient.moSan(idBan, tenKhach, sdt, tgVao)
            if (res.isSuccess) {
                val realHdonId = res.getOrNull() ?: tempHdonId
                _sanList.value = _sanList.value.map { san ->
                    if (san.idBan == idBan) san.copy(idHdonHienTai = realHdonId) else san
                }
                refreshData()
            } else {
                // Hoàn tác trạng thái hiển thị về Trống/cũ nếu lệnh mở bàn dưới DB/Server thất bại
                if (previousSnapshot != null) {
                    _sanList.value = _sanList.value.map { san ->
                        if (san.idBan == idBan) previousSnapshot else san
                    }
                }
                _realtimeNotification.emit("Không thể mở bàn: ${res.exceptionOrNull()?.message ?: "Lỗi kết nối"}")
                refreshSansAndBookingsOnly()
            }
        }
    }

    suspend fun moSanSync(idBan: Long, tenKhach: String, sdt: String, tgVao: String): Result<Long> {
        val previousSnapshot = _sanList.value.firstOrNull { it.idBan == idBan }
        val tempHdonId = Clock.System.now().toEpochMilliseconds()
        val menus = _menuList.value
        _sanList.value = _sanList.value.map { san ->
            if (san.idBan == idBan) {
                val defaultMon = san.resolveMonMacDinh(menus)
                val normalDefault = defaultMon?.takeIf { !it.isTinhGio }
                san.copy(
                    tinhTrangStr = "DANG_THUE",
                    idHdonHienTai = tempHdonId,
                    khachDangThue = tenKhach.ifBlank { "Khách chơi" },
                    sdtKhach = sdt,
                    tgBatDau = tgVao.ifBlank { "Vừa vào" },
                    thoiGianDaChoi = "0h 01m",
                    soLuongMon = if (normalDefault != null) 1 else 0,
                    tongTienTamTinh = san.effectiveDonGiaGioHienTai(menus) + (normalDefault?.donGia ?: 0L)
                )
            } else san
        }
        val res = apiClient.moSan(idBan, tenKhach, sdt, tgVao)
        if (res.isSuccess) {
            val realHdonId = res.getOrNull() ?: tempHdonId
            _sanList.value = _sanList.value.map { san ->
                if (san.idBan == idBan) san.copy(idHdonHienTai = realHdonId) else san
            }
            refreshData()
            return Result.success(realHdonId)
        }
        if (previousSnapshot != null) {
            _sanList.value = _sanList.value.map { san ->
                if (san.idBan == idBan) previousSnapshot else san
            }
        }
        return res
    }

    suspend fun tamThu(
        idBan: Long,
        soTien: Long,
        hinhThuc: String = "TIEN_MAT",
        ghiChu: String = ""
    ): Result<D_PHIEU_THU> {
        val res = apiClient.tamThu(idBan, soTien, hinhThuc, ghiChu)
        if (res.isSuccess) {
            refreshSansAndBookingsOnly()
            NhanSuRepository.refreshAll()
        }
        return res
    }

    suspend fun chotTinhTien(
        idBan: Long,
        printCopiesOverride: Int? = null,
        skipHostAutoPrint: Boolean? = null
    ): Result<Boolean> {
        val res = apiClient.chotTinhTien(
            idBan = idBan,
            printCopiesOverride = printCopiesOverride,
            skipHostAutoPrint = skipHostAutoPrint
        )
        if (res.isSuccess) {
            _sanList.value = _sanList.value.map { s ->
                if (s.idBan == idBan) s.copy(daChotTinhTien = 1) else s
            }
            refreshSansAndBookingsOnly()
        }
        return res
    }

    /**
     * Thanh toán có kiểm chứng kết nối máy chủ & quyền Thu tiền:
     *  - Ở chế độ Máy quầy (MAY_QUAY): bắt buộc kết nối thông suốt + đẩy hết món lưu tạm lên máy chủ thành công
     *    mới trả bàn về Trống, tuyệt đối không cho thanh toán giả khi tắt mạng.
     */
    suspend fun thanhToanAnToan(
        idBan: Long,
        hinhThuc: String = "TIEN_MAT",
        ghiChu: String = "",
        giamGia: Long = 0L,
        tenKhuyenMai: String = "",
        idKm: Long = 0L,
        tienKhachDua: Long = 0L
    ): Result<Boolean> {
        val tenBanTra = _sanList.value.firstOrNull { it.idBan == idBan }?.tenBan ?: "Bàn $idBan"
        val chiTietTruocKhiTra = if (AppConfig.serverType != ServerType.SQLITE_LOCAL && AppConfig.serverType != ServerType.MAY_QUAY) {
            apiClient.getChiTietSan(idBan).getOrNull()
        } else null

        val res = apiClient.traSan(
            idBan = idBan,
            hinhThuc = hinhThuc,
            ghiChu = ghiChu,
            giamGia = giamGia,
            tenKhuyenMai = tenKhuyenMai,
            idKm = idKm,
            tienKhachDua = tienKhachDua
        )
        if (res.isSuccess) {
            _sanList.value = _sanList.value.map { san ->
                if (san.idBan == idBan) {
                    san.copy(
                        tinhTrangStr = "TRONG",
                        idHdonHienTai = 0L,
                        khachDangThue = "",
                        sdtKhach = "",
                        tgBatDau = "",
                        thoiGianDaChoi = "",
                        soLuongMon = 0,
                        tongTienTamTinh = 0,
                        daTamThu = 0,
                        daChotTinhTien = 0
                    )
                } else san
            }
            val current = _currentOrders.value.toMutableMap()
            current.remove(idBan)
            _currentOrders.value = current

            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                KhoRepository.notifyExternalChange()
                NhanSuRepository.refreshAll()
            } else if (AppConfig.serverType == ServerType.MAY_QUAY) {
                KhoRepository.refreshAll()
                NhanSuRepository.refreshAll()
            } else if (chiTietTruocKhiTra != null) {
                val items = chiTietTruocKhiTra.chiTietMon.filter { !it.isKhuyenMaiLine }.map { it.idFood to it.soLuong }
                val hdonId = chiTietTruocKhiTra.san?.idHdonHienTai?.takeIf { it > 0 } ?: 0L
                KhoRepository.truKhoTheoDanhSach(items, hdonId, tenBanTra)
            }
            refreshLastPaidReceipt(idBan)
            refreshData()
        }
        return res
    }

    fun traSan(idBan: Long) {
        _sanList.value = _sanList.value.map { san ->
            if (san.idBan == idBan) {
                san.copy(
                    tinhTrangStr = "TRONG",
                    idHdonHienTai = 0L,
                    khachDangThue = "",
                    sdtKhach = "",
                    tgBatDau = "",
                    thoiGianDaChoi = "",
                    soLuongMon = 0,
                    tongTienTamTinh = 0
                )
            } else san
        }
        val current = _currentOrders.value.toMutableMap()
        current.remove(idBan)
        _currentOrders.value = current

        val tenBanTra = _sanList.value.firstOrNull { it.idBan == idBan }?.tenBan ?: "Bàn $idBan"
        scope.launch {
            // Chế độ máy chủ LAN / Firebase: lấy chi tiết món trước khi trả sân để trừ kho định lượng cục bộ
            val chiTietTruocKhiTra = if (AppConfig.serverType != ServerType.SQLITE_LOCAL) {
                apiClient.getChiTietSan(idBan).getOrNull()
            } else null

            val res = apiClient.traSan(idBan)
            if (res.isSuccess) {
                if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                    KhoRepository.notifyExternalChange()
                    NhanSuRepository.refreshAll()
                } else if (AppConfig.serverType == ServerType.MAY_QUAY) {
                    NhanSuRepository.refreshAll()
                } else if (chiTietTruocKhiTra != null) {
                    val items = chiTietTruocKhiTra.chiTietMon.filter { !it.isKhuyenMaiLine }.map { it.idFood to it.soLuong }
                    val hdonId = chiTietTruocKhiTra.san?.idHdonHienTai?.takeIf { it > 0 } ?: 0L
                    KhoRepository.truKhoTheoDanhSach(items, hdonId, tenBanTra)
                }
                refreshLastPaidReceipt(idBan)
                refreshData()
            }
        }
    }

    fun datSanTruoc(idBan: Long, tenKhach: String, sdt: String, gioVao: String, gioRa: String, coc: Long) {
        val targetSan = _sanList.value.firstOrNull { it.idBan == idBan } ?: return
        val newItem = DatSanItem(
            idHdon = Clock.System.now().toEpochMilliseconds() % 10000,
            idBan = idBan,
            tenBan = targetSan.tenBan,
            ngayDat = "Hôm nay",
            gioBatDau = gioVao,
            gioKetThuc = gioRa,
            tenKhach = tenKhach,
            sdt = sdt,
            tienCoc = coc
        )
        _datSanList.value = listOf(newItem) + _datSanList.value
        _sanList.value = _sanList.value.map { san ->
            if (san.idBan == idBan && san.tinhTrang == TinhTrangSan.TRONG) {
                san.copy(
                    tinhTrangStr = "DAT_TRUOC",
                    khachDangThue = tenKhach,
                    sdtKhach = sdt,
                    tgBatDau = gioVao
                )
            } else san
        }
        scope.launch {
            val res = apiClient.datSanTruoc(
                idBan = idBan,
                tenKhach = tenKhach,
                sdt = sdt,
                ngay = "",
                gioBd = gioVao,
                gioKt = gioRa,
                ghiChu = "Đặt từ Mobile POS"
            )
            if (res.isSuccess) {
                refreshData()
            }
        }
    }

    suspend fun huyLichDatSan(idHdon: Long): Result<Boolean> = runCatching {
        val ok = when (AppConfig.serverType) {
            ServerType.SQLITE_LOCAL -> LocalSqliteService.huyLichDatSan(idHdon)
            ServerType.MAY_QUAY -> {
                com.kitsoft.quanlysan.data.lan.PosLanClient.call(
                    "huyLichDatSan",
                    kotlinx.serialization.json.buildJsonObject {
                        put("idHdon", kotlinx.serialization.json.JsonPrimitive(idHdon))
                    }
                ).let { true }
            }
            else -> throw UnsupportedOperationException("Hủy lịch đặt trước hiện chỉ hỗ trợ ở chế độ SQLite cục bộ và Máy quầy LAN.")
        }
        if (ok) {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
            }
            refreshData()
        }
        ok
    }

    fun addOrder(idBan: Long, item: MonDichVu, quantity: Int = 1) {
        val targetSan = _sanList.value.firstOrNull { it.idBan == idBan }
        val unitLabel = com.kitsoft.quanlysan.theme.ThemePreferences.tenDonViThuong
        if (targetSan == null || targetSan.tinhTrang != TinhTrangSan.DANG_THUE || targetSan.idHdonHienTai <= 0L) {
            KitLog.w("SanRepository", "[addOrder] Từ chối thêm món vì $unitLabel idBan=$idBan chưa mở hóa đơn hợp lệ")
            return
        }

        val map = _currentOrders.value.toMutableMap()
        val list = (map[idBan] ?: emptyList()).toMutableList()
        val existingIndex = list.indexOfFirst { it.idFood == item.idFood }
        if (existingIndex >= 0) {
            val existing = list[existingIndex]
            existing.soLuong += quantity
        } else {
            list.add(OrderItem(item.idFood, item.tenFood, item.dviTinh, item.donGia, quantity))
        }
        map[idBan] = list
        _currentOrders.value = map

        // Cập nhật lại số lượng món trên sân
        val menus = _menuList.value
        _sanList.value = _sanList.value.map { san ->
            if (san.idBan == idBan) {
                val totalMon = list.sumOf { it.soLuong }.toInt()
                val totalTienMon = list.sumOf { it.thanhTien }
                san.copy(
                    soLuongMon = totalMon,
                    tongTienTamTinh = san.effectiveDonGiaGioHienTai(menus) + totalTienMon
                )
            } else san
        }

        val hdonId = targetSan.idHdonHienTai
        scope.launch {
            apiClient.themMon(
                idHdon = hdonId,
                idFood = item.idFood,
                tenFood = item.tenFood,
                dviTinh = item.dviTinh,
                donGia = item.donGia,
                soLuong = quantity,
                idBan = idBan
            )
            refreshData()
        }
    }

    /**
     * Ghi nốt các thay đổi món còn đang chờ trên luồng nền của Repository (an toàn tuyệt đối khi người dùng vuốt Back / nhấn ESC thoát nhanh).
     */
    fun flushChiTietMonAsync(
        idBan: Long,
        selectedQuantities: Map<Long, Int>,
        initialQuantities: Map<Long, Int>,
        serverChiTietMon: List<D_FOOD_HDON_CTIET>,
        menuList: List<D_FOOD_MON>,
        customPrices: Map<Long, Long> = emptyMap()
    ) {
        if (idBan <= 0L) return
        scope.launch {
            capNhatChiTietMon(
                idBan = idBan,
                selectedQuantities = selectedQuantities,
                initialQuantities = initialQuantities,
                serverChiTietMon = serverChiTietMon,
                menuList = menuList,
                customPrices = customPrices
            )
        }
    }

    /**
     * Cập nhật toàn diện chi tiết món đã chọn cho bàn/sân (thêm mới, tăng số lượng, giảm hoặc xóa)
     * Đảm bảo tuần tự các yêu cầu mạng và đồng bộ chính xác dữ liệu từ server.
     */
    suspend fun capNhatChiTietMon(
        idBan: Long,
        selectedQuantities: Map<Long, Int>,
        initialQuantities: Map<Long, Int>,
        serverChiTietMon: List<D_FOOD_HDON_CTIET>,
        menuList: List<D_FOOD_MON>,
        customPrices: Map<Long, Long> = emptyMap()
    ): Result<Int> {
        val targetSan = _sanList.value.firstOrNull { it.idBan == idBan }
        val idHdon = targetSan?.idHdonHienTai ?: 0L
        val unitLabel = com.kitsoft.quanlysan.theme.ThemePreferences.tenDonViThuong
        KitLog.d("SanRepository", "[capNhatChiTietMon] Bắt đầu cho bàn idBan=$idBan, idHdon=$idHdon, tên='${targetSan?.tenBan}'")

        // Quy tắc toàn vẹn dữ liệu: TUYỆT ĐỐI không tự mở bàn ngầm và không tự bịa idHdon khi cập nhật món
        if (targetSan == null || targetSan.tinhTrang != TinhTrangSan.DANG_THUE || idHdon <= 0L) {
            val targetLabel = targetSan?.tenBan ?: unitLabel
            KitLog.w("SanRepository", "[capNhatChiTietMon] Từ chối ghi món vì '$targetLabel' chưa mở hóa đơn hợp lệ (tinhTrang=${targetSan?.tinhTrang}, idHdon=$idHdon)")
            return Result.failure(
                IllegalStateException("$targetLabel chưa mở! Vui lòng bấm nút 'Mở $unitLabel' trước khi chọn món.")
            )
        }

        val itemMap = menuList.associateBy { it.idFood }
        val serverItemMap = serverChiTietMon.filter { !it.isKhuyenMaiLine }.associateBy { if (it.idFood > 0) it.idFood else it.idHdct }
        var changeCount = 0

        val allFoodIds = (initialQuantities.keys + selectedQuantities.keys).toSet()
        KitLog.d("SanRepository", "[capNhatChiTietMon] Xử lý ${allFoodIds.size} món: initial=$initialQuantities, selected=$selectedQuantities")

        for (idFood in allFoodIds) {
            val oldQty = initialQuantities[idFood] ?: 0
            val newQty = selectedQuantities[idFood] ?: 0
            val delta = newQty - oldQty
            val mon = itemMap[idFood]
            val serverCt = serverItemMap[idFood]

            val tenFood = mon?.tenFood ?: serverCt?.tenFood ?: "Món $idFood"
            val dviTinh = mon?.dviTinh ?: serverCt?.dviTinh ?: ""
            val donGia = customPrices[idFood] ?: serverCt?.donGia ?: mon?.donGia ?: 0L
            val priceChanged = serverCt != null && newQty > 0 && customPrices.containsKey(idFood) && donGia != serverCt.donGia

            if (delta == 0 && !priceChanged) continue

            if (delta == 0 && priceChanged) {
                val targetServerCt = serverCt!!
                KitLog.d("SanRepository", "[capNhatChiTietMon] Đổi đơn giá món '$tenFood' (idHdct=${targetServerCt.idHdct}): ${targetServerCt.donGia} -> $donGia")
                apiClient.capNhatGiaMon(
                    idHdCt = targetServerCt.idHdct,
                    idHdon = idHdon,
                    donGia = donGia,
                    idBan = idBan,
                    idFood = idFood,
                    tenFood = tenFood,
                    dviTinh = dviTinh,
                    soLuong = newQty.toDouble()
                ).onFailure { return Result.failure(it) }
                changeCount++
            } else if (delta > 0) {
                if (serverCt != null && serverCt.idHdct > 0) {
                    KitLog.d("SanRepository", "[capNhatChiTietMon] Tăng số lượng món '$tenFood' (idHdct=${serverCt.idHdct}): $oldQty -> $newQty (delta=+$delta)")
                    apiClient.thayDoiSoLuong(
                        idHdCt = serverCt.idHdct,
                        idHdon = idHdon,
                        delta = delta,
                        thanhTien = donGia * newQty,
                        idBan = idBan,
                        idFood = idFood,
                        newSoLuong = newQty.toDouble(),
                        donGia = if (priceChanged) donGia else -1L
                    ).onFailure { return Result.failure(it) }
                    changeCount++
                } else {
                    KitLog.d("SanRepository", "[capNhatChiTietMon] Thêm mới món '$tenFood' (idFood=$idFood), sl=$delta, đơn giá=$donGia")
                    apiClient.themMon(
                        idHdon = idHdon,
                        idFood = idFood,
                        tenFood = tenFood,
                        dviTinh = dviTinh,
                        donGia = donGia,
                        soLuong = delta,
                        idBan = idBan
                    ).onFailure { return Result.failure(it) }
                    changeCount++
                }
            } else {
                // delta < 0
                if (newQty <= 0) {
                    // Trước khi Tính tiền (chỉnh sửa đơn nháp): xóa bình thường, không tính là hủy món
                    KitLog.d("SanRepository", "[capNhatChiTietMon] Xóa món nháp '$tenFood' khỏi bàn (newQty=0)")
                    apiClient.xoaMon(
                        idHdCt = serverCt?.idHdct ?: idFood,
                        idHdon = idHdon,
                        thanhTien = 0L,
                        idBan = idBan,
                        idFood = idFood
                    ).onFailure { return Result.failure(it) }
                    changeCount++
                } else {
                    KitLog.d("SanRepository", "[capNhatChiTietMon] Giảm món '$tenFood': $oldQty -> $newQty (delta=$delta)")
                    val idHdct = serverCt?.idHdct ?: idFood
                    apiClient.thayDoiSoLuong(
                        idHdCt = idHdct,
                        idHdon = idHdon,
                        delta = delta,
                        thanhTien = donGia * newQty,
                        idBan = idBan,
                        idFood = idFood,
                        newSoLuong = newQty.toDouble(),
                        donGia = if (priceChanged) donGia else -1L
                    ).onFailure { return Result.failure(it) }
                    changeCount++
                }
            }
        }

        // Cập nhật state local ngay tức thì
        val newOrderItems = selectedQuantities.filter { it.value > 0 }.map { (foodId, qty) ->
            val m = itemMap[foodId]
            val ct = serverItemMap[foodId]
            val dg = customPrices[foodId] ?: ct?.donGia ?: m?.donGia ?: 0L
            OrderItem(
                idHdct = ct?.idHdct ?: foodId,
                idHdon = idHdon,
                idFood = foodId,
                tenFood = m?.tenFood ?: ct?.tenFood ?: "Món $foodId",
                dviTinh = m?.dviTinh ?: ct?.dviTinh ?: "",
                donGia = dg,
                soLuong = qty.toDouble(),
                thanhTienDb = dg * qty
            )
        }
        val mapOrders = _currentOrders.value.toMutableMap()
        mapOrders[idBan] = newOrderItems
        _currentOrders.value = mapOrders

        val totalMon = newOrderItems.sumOf { it.soLuong }.toInt()
        val totalTienMon = newOrderItems.sumOf { it.thanhTien }
        _sanList.value = _sanList.value.map { san ->
            if (san.idBan == idBan) {
                san.copy(
                    soLuongMon = totalMon,
                    tongTienTamTinh = san.effectiveDonGiaGioHienTai(menuList) + totalTienMon,
                    idHdonHienTai = idHdon
                )
            } else san
        }

        if (changeCount > 0) {
            refreshData()
        }
        KitLog.i("SanRepository", "[capNhatChiTietMon] Hoàn tất $changeCount thay đổi cho bàn $idBan!")
        return Result.success(changeCount)
    }

    suspend fun getChiTietSan(idBan: Long): Result<ChiTietSanResponse> {
        return apiClient.getChiTietSan(idBan)
    }

    suspend fun thayDoiSoLuong(
        idHdCt: Long,
        idHdon: Long,
        delta: Int,
        thanhTien: Long = 0L,
        idBan: Long = 0L,
        idFood: Long = 0L,
        newSoLuong: Double = -1.0,
        donGia: Long = -1L
    ): Result<Boolean> {
        val res = apiClient.thayDoiSoLuong(idHdCt, idHdon, delta, thanhTien, idBan, idFood, newSoLuong, donGia)
        if (res.isSuccess) {
            refreshData()
        }
        return res
    }

    suspend fun capNhatGiaMon(
        idHdCt: Long,
        idHdon: Long,
        donGia: Long,
        idBan: Long = 0L,
        idFood: Long = 0L,
        tenFood: String = "",
        dviTinh: String = "",
        soLuong: Double = 1.0
    ): Result<Boolean> {
        val res = apiClient.capNhatGiaMon(
            idHdCt = idHdCt,
            idHdon = idHdon,
            donGia = donGia,
            idBan = idBan,
            idFood = idFood,
            tenFood = tenFood,
            dviTinh = dviTinh,
            soLuong = soLuong
        )
        if (res.isSuccess) {
            refreshData()
        }
        return res
    }

    suspend fun xoaMon(
        idHdCt: Long,
        idHdon: Long,
        thanhTien: Long = 0L,
        idBan: Long = 0L,
        idFood: Long = 0L
    ): Result<Boolean> {
        val res = apiClient.xoaMon(idHdCt, idHdon, thanhTien, idBan, idFood)
        if (res.isSuccess) {
            refreshData()
        }
        return res
    }

    suspend fun huyMon(
        idHdCt: Long,
        idHdon: Long,
        idBan: Long = 0L,
        idFood: Long = 0L,
        lyDoHuy: String = "",
        soLuongHuy: Double = -1.0,
        tenFood: String = "",
        dviTinh: String = "",
        donGia: Long = 0L,
        soLuong: Double = 1.0,
        tenBan: String = ""
    ): Result<Boolean> {
        val res = apiClient.huyMon(
            idHdCt = idHdCt,
            idHdon = idHdon,
            idBan = idBan,
            idFood = idFood,
            lyDoHuy = lyDoHuy,
            soLuongHuy = soLuongHuy,
            tenFood = tenFood,
            dviTinh = dviTinh,
            donGia = donGia,
            soLuong = soLuong,
            tenBan = tenBan
        )
        if (res.isSuccess) {
            refreshData()
        }
        return res
    }

    suspend fun ghiNhanHuyMonNhanh(
        idBan: Long,
        idHdon: Long,
        idFood: Long,
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        soLuong: Double,
        lyDoHuy: String = "",
        tenBan: String = ""
    ): Result<Boolean> {
        return apiClient.ghiNhanHuyMonNhanh(
            idBan = idBan,
            idHdon = idHdon,
            idFood = idFood,
            tenFood = tenFood,
            dviTinh = dviTinh,
            donGia = donGia,
            soLuong = soLuong,
            lyDoHuy = lyDoHuy,
            tenBan = tenBan
        )
    }

    fun updateSanOrder(orderedIds: List<Long>) {
        val rankMap = orderedIds.withIndex().associate { (index, id) -> id to index }
        var nextRank = orderedIds.size
        val updatedList = _sanList.value.map { san ->
            val newStt = rankMap[san.idBan] ?: (nextRank++)
            san.copy(stt = newStt)
        }.sortedWith(
            compareBy<SanModel> { it.stt }
                .thenByDescending { it.isMangVe == 1 }
                .thenBy { it.idBan }
        )
        _sanList.value = updatedList
        scope.launch {
            apiClient.updateSanOrder(orderedIds)
        }
    }

    fun getKpiReport(): KpiReport {
        val sans = _sanList.value
        val activeList = sans.filter { it.tinhTrang == TinhTrangSan.DANG_THUE }
        val dangChoi = activeList.size
        val trong = sans.count { it.tinhTrang == TinhTrangSan.TRONG }
        val daTinhTienChuaThuList = activeList.filter { it.daChotTinhTien == 1 }
        val dangPhucVuList = activeList.filter { it.daChotTinhTien != 1 }
        val daTinhTienChuaThuAmt = daTinhTienChuaThuList.sumOf { it.tongTienTamTinh }
        val dangPhucVuAmt = dangPhucVuList.sumOf { it.tongTienTamTinh }
        val activeTamTinh = daTinhTienChuaThuAmt + dangPhucVuAmt

        // QUY TẮC TÀI CHÍNH: Chỉ hóa đơn đã THU TIỀN (DA_THANH_TOAN) mới cộng vào Tổng doanh thu.
        // Các hóa đơn đã bấm Tính tiền nhưng chưa thu tiền được tách riêng hoàn toàn.
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val (paidGio, paidDv, paidCount) = LocalSqliteService.getTodayPaidSummaryBlocking()
            val paidTotal = paidGio + paidDv
            return KpiReport(
                tongDoanhThu = paidTotal,
                tienGio = paidGio,
                tienDichVu = paidDv,
                soLuotChoi = paidCount,
                soSanDangChoi = dangChoi,
                soSanTrong = trong,
                daThuHomNay = paidTotal,
                soDonDaThu = paidCount,
                dangMoTamTinh = activeTamTinh,
                daTinhTienChuaThu = daTinhTienChuaThuAmt,
                soDonTinhTienChuaThu = daTinhTienChuaThuList.size,
                dangPhucVuChuaTinhTien = dangPhucVuAmt,
                soDonDangPhucVu = dangPhucVuList.size
            )
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val (paidGio, paidDv, paidCount) = PosLanOfflineCache.loadPaidSummary()
            val paidTotal = paidGio + paidDv
            return KpiReport(
                tongDoanhThu = paidTotal,
                tienGio = paidGio,
                tienDichVu = paidDv,
                soLuotChoi = paidCount,
                soSanDangChoi = dangChoi,
                soSanTrong = trong,
                daThuHomNay = paidTotal,
                soDonDaThu = paidCount,
                dangMoTamTinh = activeTamTinh,
                daTinhTienChuaThu = daTinhTienChuaThuAmt,
                soDonTinhTienChuaThu = daTinhTienChuaThuList.size,
                dangPhucVuChuaTinhTien = dangPhucVuAmt,
                soDonDangPhucVu = dangPhucVuList.size
            )
        }

        return KpiReport(
            tongDoanhThu = 0L,
            tienGio = 0L,
            tienDichVu = 0L,
            soLuotChoi = 0,
            soSanDangChoi = dangChoi,
            soSanTrong = trong,
            daThuHomNay = 0L,
            soDonDaThu = 0,
            dangMoTamTinh = activeTamTinh,
            daTinhTienChuaThu = daTinhTienChuaThuAmt,
            soDonTinhTienChuaThu = daTinhTienChuaThuList.size,
            dangPhucVuChuaTinhTien = dangPhucVuAmt,
            soDonDangPhucVu = dangPhucVuList.size
        )
    }

    suspend fun getDanhSachChiPhiVanHanh(): Result<List<D_CHI_PHI_VAN_HANH>> =
        apiClient.getDanhSachChiPhiVanHanh()

    suspend fun getBaoCaoLoiNhuanRong(fromEpochMs: Long = 0L, toEpochMs: Long = Long.MAX_VALUE): Result<LoiNhuanRongReport> =
        apiClient.getBaoCaoLoiNhuanRong(fromEpochMs, toEpochMs)

    suspend fun themChiPhiVanHanh(
        loaiChiPhi: String,
        tenKhoanChi: String,
        soTien: Long,
        chuKyPhanBo: String = "MOT_LAN",
        kyThangNam: String = "",
        idNhanVienNhan: Long = 0L,
        tenNhanVienNhan: String = "",
        hinhThucChi: String = "TIEN_MAT",
        ghiChu: String = "",
        soNgayPhanBo: Int = 0,
        tuNgayEpochDay: Int = 0,
        nhanKhoangThoiGian: String = ""
    ): Result<D_CHI_PHI_VAN_HANH> = apiClient.themChiPhiVanHanh(
        loaiChiPhi = loaiChiPhi,
        tenKhoanChi = tenKhoanChi,
        soTien = soTien,
        chuKyPhanBo = chuKyPhanBo,
        kyThangNam = kyThangNam,
        idNhanVienNhan = idNhanVienNhan,
        tenNhanVienNhan = tenNhanVienNhan,
        hinhThucChi = hinhThucChi,
        ghiChu = ghiChu,
        soNgayPhanBo = soNgayPhanBo,
        tuNgayEpochDay = tuNgayEpochDay,
        nhanKhoangThoiGian = nhanKhoangThoiGian
    )

    suspend fun capNhatChiPhiVanHanh(
        idChiPhi: Long,
        loaiChiPhi: String,
        tenKhoanChi: String,
        soTien: Long,
        chuKyPhanBo: String = "PHAN_BO_NGAY",
        kyThangNam: String = "",
        idNhanVienNhan: Long = 0L,
        tenNhanVienNhan: String = "",
        hinhThucChi: String = "TIEN_MAT",
        ghiChu: String = "",
        soNgayPhanBo: Int = 1,
        tuNgayEpochDay: Int = 0,
        nhanKhoangThoiGian: String = ""
    ): Result<D_CHI_PHI_VAN_HANH> = apiClient.capNhatChiPhiVanHanh(
        idChiPhi = idChiPhi,
        loaiChiPhi = loaiChiPhi,
        tenKhoanChi = tenKhoanChi,
        soTien = soTien,
        chuKyPhanBo = chuKyPhanBo,
        kyThangNam = kyThangNam,
        idNhanVienNhan = idNhanVienNhan,
        tenNhanVienNhan = tenNhanVienNhan,
        hinhThucChi = hinhThucChi,
        ghiChu = ghiChu,
        soNgayPhanBo = soNgayPhanBo,
        tuNgayEpochDay = tuNgayEpochDay,
        nhanKhoangThoiGian = nhanKhoangThoiGian
    )

    suspend fun xoaChiPhiVanHanh(idChiPhi: Long): Result<Boolean> =
        apiClient.xoaChiPhiVanHanh(idChiPhi)

    suspend fun dongBoGiaVonHoiTo(): Result<Int> =
        apiClient.dongBoGiaVonHoiTo()

    suspend fun doiHinhThucThanhToanHoaDon(idHdon: Long, hinhThucMoi: String): Result<Boolean> {
        val res = apiClient.doiHinhThucThanhToanHoaDon(idHdon, hinhThucMoi)
        if (res.isSuccess) {
            refreshData()
        }
        return res
    }

    suspend fun huyHoaDonDaThu(idHdon: Long, lyDo: String): Result<Boolean> {
        val res = apiClient.huyHoaDonDaThu(idHdon, lyDo)
        if (res.isSuccess) {
            refreshData()
            refreshMenu()
            refreshKhuyenMai()
            KhoRepository.refreshAll()
        }
        return res
    }

    suspend fun getFloorPlan2D(zoneKey: String): Result<ZoneFloorPlan2D?> = runCatching {
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = com.kitsoft.quanlysan.data.lan.PosLanClient.call(
                "getFloorPlan2D",
                kotlinx.serialization.json.buildJsonObject {
                    put("zoneKey", kotlinx.serialization.json.JsonPrimitive(zoneKey.ifBlank { "TAT_CA" }))
                }
            )
            if (elem == kotlinx.serialization.json.JsonNull) null
            else com.kitsoft.quanlysan.data.lan.PosJson.decodeFromJsonElement(ZoneFloorPlan2D.serializer(), elem)
        } else {
            LocalSqliteService.getFloorPlan2D(zoneKey)
        }
    }

    suspend fun saveFloorPlan2D(plan: ZoneFloorPlan2D): Result<ZoneFloorPlan2D> = runCatching {
        val actor = SessionManager.currentUser?.tenDangNhap.orEmpty()
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = com.kitsoft.quanlysan.data.lan.PosLanClient.call(
                "saveFloorPlan2D",
                kotlinx.serialization.json.buildJsonObject {
                    put("plan", com.kitsoft.quanlysan.data.lan.PosJson.encodeToJsonElement(ZoneFloorPlan2D.serializer(), plan))
                }
            )
            com.kitsoft.quanlysan.data.lan.PosJson.decodeFromJsonElement(ZoneFloorPlan2D.serializer(), elem)
        } else {
            val saved = LocalSqliteService.saveFloorPlan2D(plan, actor)
            com.kitsoft.quanlysan.data.lan.PosChangeBus.bump(com.kitsoft.quanlysan.data.lan.PosChangeBus.SCOPE_SAN, remote = false)
            saved
        }
    }
}
