package com.kitsoft.quanlysan.data

import androidx.compose.runtime.snapshots.Snapshot
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.config.CheDoVanHanh
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.config.TinhNang
import com.kitsoft.quanlysan.data.lan.PosChangeBus
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.data.local.SqliteDbStats
import com.kitsoft.quanlysan.theme.GridColumnCount
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.KitLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.Clock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Điều phối chuyển đổi 3 Chế độ vận hành (Chỉ bán hàng / Đơn giản / Chuyên nghiệp) & 3 Mô hình kinh doanh,
 * kèm đồng bộ giữa Máy quầy và Điện thoại:
 *  - Chạy bất đồng bộ trên luồng nền (không bao giờ chặn Main/UI Thread khi đóng Dialog hay ghi ổ đĩa/SQLite).
 *  - Có khóa Mutex chống bấm đúp liên tiếp gây xung đột trạng thái.
 *  - Hiển thị Dialog Loading trực quan trong suốt quá trình thực thi.
 *  - Có cơ chế Hard-Timeout tự ngắt tác vụ quá hạn, tự khôi phục trạng thái cũ và báo lỗi rõ ràng để không bao giờ treo phần mềm.
 */
object ServerConfigSync {

    const val DEFAULT_MODE_SWITCH_TIMEOUT_MS = 8_000L
    const val DEFAULT_FLAG_SWITCH_TIMEOUT_MS = 5_000L
    const val DEFAULT_BUSINESS_PRESET_TIMEOUT_MS = 10_000L

    private val coordinatorScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + AppDiagnosticLogger.coroutineExceptionHandler("ModeSwitchCoordinator")
    )
    private val workerScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + AppDiagnosticLogger.coroutineExceptionHandler("ModeSwitchWorker")
    )
    private val switchMutex = Mutex()

    @kotlin.concurrent.Volatile
    private var activeSwitchJob: Job? = null

    private val _isSwitching = MutableStateFlow(false)
    val isSwitchingFlow: StateFlow<Boolean> = _isSwitching.asStateFlow()

    private val _switchingTitle = MutableStateFlow("Đang chuyển chế độ...")
    val switchingTitleFlow: StateFlow<String> = _switchingTitle.asStateFlow()

    private val _switchingMessage = MutableStateFlow("")
    val switchingMessageFlow: StateFlow<String> = _switchingMessage.asStateFlow()

    private val _switchingTimeoutSec = MutableStateFlow(8)
    val switchingTimeoutSecFlow: StateFlow<Int> = _switchingTimeoutSec.asStateFlow()

    private val _lastSwitchError = MutableStateFlow<String?>(null)
    val lastSwitchErrorFlow: StateFlow<String?> = _lastSwitchError.asStateFlow()

    /** Máy quầy / máy dùng SQLite cục bộ có quyền đổi chế độ; điện thoại nối Máy quầy chỉ đi theo */
    val canChangeModeOnThisDevice: Boolean
        get() = AppConfig.serverType != ServerType.MAY_QUAY

    fun dismissSwitchError() {
        _lastSwitchError.value = null
    }

    /** Cho phép người dùng chủ động hủy ngay nếu tác vụ mạng/ổ đĩa phản hồi chậm */
    fun cancelCurrentSwitch() {
        activeSwitchJob?.cancel(CancellationException("Người dùng đã hủy thao tác chuyển chế độ."))
    }

    /**
     * Thực thi tác vụ nặng trên `workerScope` độc lập và giới hạn bằng `withTimeout`.
     * Nhờ tách `Deferred.await()`, kể cả khi I/O hệ điều hành hoặc mạng bị kẹt cứng trên 1 thread nền,
     * bộ đếm timeout vẫn giải phóng giao diện đúng hạn 100%, không bao giờ treo ứng dụng.
     */
    private suspend fun <T> runBoundedOnWorker(
        timeoutMs: Long,
        block: suspend CoroutineScope.() -> T
    ): T {
        val deferred = workerScope.async {
            block()
        }
        return try {
            withTimeout(timeoutMs) {
                deferred.await()
            }
        } catch (ce: CancellationException) {
            deferred.cancel(ce)
            throw ce
        }
    }

    /** Áp dụng cấu hình máy chủ trả về từ RPC getServerBusinessConfig */
    fun applyServerConfig(cfgObj: JsonObject) {
        runCatching {
            Snapshot.withMutableSnapshot {
                val bmStr = cfgObj["businessModel"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (bmStr.isNotBlank()) {
                    runCatching {
                        val bm = BusinessModel.valueOf(bmStr)
                        AppConfig.updateBusinessModel(bm)
                        val uTitle = cfgObj["unitTitle"]?.jsonPrimitive?.contentOrNull?.ifBlank { bm.unitTitle } ?: bm.unitTitle
                        val uLower = cfgObj["unitLower"]?.jsonPrimitive?.contentOrNull?.ifBlank { bm.unitLower } ?: bm.unitLower
                        ThemePreferences.saveLayoutAndUnit(ThemePreferences.gridColumns, uTitle, uLower)
                    }
                }
                val hostShopName = cfgObj["shopName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (hostShopName.isNotBlank()) ShopPreferences.shopName = hostShopName
                val modeCode = cfgObj["cheDo"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val flagsRaw = cfgObj["flags"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (modeCode.isNotBlank()) OperatingMode.applyFromServer(modeCode, flagsRaw)
                val isClientUsingHostPrinter = AppConfig.serverType == ServerType.MAY_QUAY &&
                    (!ShopPreferences.hasChosenClientPrintTarget ||
                        ShopPreferences.clientPrintTarget == com.kitsoft.quanlysan.printer.ClientPrintTarget.HOST_SERVER)
                if (isClientUsingHostPrinter) {
                    cfgObj["usePrinter"]?.jsonPrimitive?.booleanOrNull?.let { ShopPreferences.updateUsePrinter(it) }
                    cfgObj["printCopiesTinhTien"]?.jsonPrimitive?.intOrNull?.let { ShopPreferences.savePrintCopiesTinhTien(it) }
                    cfgObj["printCopiesThuTien"]?.jsonPrimitive?.intOrNull?.let { ShopPreferences.savePrintCopiesThuTien(it) }
                    cfgObj["paperFormat"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { code ->
                        ShopPreferences.saveInvoicePaperFormat(
                            com.kitsoft.quanlysan.printer.InvoicePaperFormat.fromCode(code),
                            markChosenOnce = false
                        )
                    }
                }
            }
        }.onFailure { err ->
            AppDiagnosticLogger.error("SERVER_CONFIG_SYNC", "Lỗi áp dụng cấu hình nhận từ Máy quầy", err)
        }
    }

    /** Điện thoại: tải lại cấu hình từ Máy quầy (có giới hạn thời gian 5s tránh treo luồng SSE) */
    suspend fun refreshFromMayQuay() {
        if (AppConfig.serverType != ServerType.MAY_QUAY) return
        runCatching {
            val cfgObj = withTimeout(5_000L) {
                PosLanClient.call("getServerBusinessConfig", buildJsonObject {}).jsonObject
            }
            applyServerConfig(cfgObj)
        }.onFailure {
            KitLog.w("ServerConfigSync", "Không tải được cấu hình Máy quầy: ${it.message}")
        }
    }

    /**
     * Chuyển giữa 3 Chế độ vận hành (Chỉ bán hàng / Đơn giản / Chuyên nghiệp) an toàn:
     *  - Hiển thị Dialog Loading thực thi
     *  - Chờ nhịp đóng hộp thoại cũ để tránh xung đột cửa sổ AWT/Skiko/Android
     *  - Chuẩn bị sẵn dữ liệu bàn mặc định nếu vào chế độ Chỉ bán hàng
     *  - Giới hạn thời gian `timeoutMs` (mặc định 8 giây) và tự động khôi phục nếu có lỗi
     */
    suspend fun doiCheDoAnToan(
        mode: CheDoVanHanh,
        repository: SanRepository? = null,
        timeoutMs: Long = DEFAULT_MODE_SWITCH_TIMEOUT_MS
    ): Result<CheDoVanHanh> {
        if (OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE && mode != CheDoVanHanh.BAN_HANG_DON) {
            val msg = "Bản Production chỉ hỗ trợ chế độ ${CheDoVanHanh.BAN_HANG_DON.title}."
            _lastSwitchError.value = msg
            return Result.failure(IllegalStateException(msg))
        }
        if (!canChangeModeOnThisDevice) {
            val msg = "Điện thoại đang đi theo cấu hình của Máy quầy. Vui lòng đổi chế độ trực tiếp trên Máy quầy."
            _lastSwitchError.value = msg
            return Result.failure(IllegalStateException(msg))
        }
        if (!switchMutex.tryLock()) {
            return Result.failure(IllegalStateException("Hệ thống đang chuyển chế độ, vui lòng đợi thao tác hiện tại hoàn tất."))
        }

        val previousSnap = OperatingMode.captureSnapshot()
        val targetSnap = OperatingMode.buildPresetSnapshot(mode)
        var committedInMemory = false
        val startedAt = Clock.System.now().toEpochMilliseconds()
        val timeoutSec = (timeoutMs / 1000L).toInt().coerceAtLeast(1)

        _lastSwitchError.value = null
        _switchingTimeoutSec.value = timeoutSec
        _switchingTitle.value = "Đang chuyển sang ${mode.shortTitle}"
        _switchingMessage.value = "Đang chuẩn bị cấu hình & giao diện ${mode.icon} ${mode.title}..."
        _isSwitching.value = true

        return try {
            // Nhường 1 nhịp ngắn để Dialog chọn chế độ đóng hẳn cửa sổ native trước khi hoán đổi cây giao diện chính
            delay(85L)

            runBoundedOnWorker(timeoutMs) {
                ensureActive()

                val isTargetSingleOrder = mode == CheDoVanHanh.CHI_BAN_HANG || mode == CheDoVanHanh.BAN_HANG_DON
                val wasSingleOrder = previousSnap.cheDo == CheDoVanHanh.CHI_BAN_HANG || previousSnap.cheDo == CheDoVanHanh.BAN_HANG_DON
                if (isTargetSingleOrder && !wasSingleOrder) {
                    if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                        val openTables = LocalSqliteService.getOpenNonWalkInTableNames()
                        if (openTables.isNotEmpty()) {
                            val preview = openTables.take(4).joinToString(", ") +
                                if (openTables.size > 4) " (+${openTables.size - 4} bàn khác)" else ""
                            throw IllegalStateException(
                                "Đang có ${openTables.size} bàn/đơn đang mở dở dang ($preview). " +
                                    "Vui lòng Thu tiền hoặc Hủy mở bàn cho các bàn này trước khi chuyển sang chế độ ${mode.shortTitle}!"
                            )
                        }
                    }
                }

                _switchingMessage.value = "Đang lưu cấu hình chế độ ${mode.shortTitle}..."
                OperatingMode.persistSnapshot(targetSnap)

                if (isTargetSingleOrder) {
                    _switchingMessage.value = "Đang khởi tạo bàn mặc định cho chế độ ${mode.shortTitle}..."
                    when (AppConfig.serverType) {
                        ServerType.SQLITE_LOCAL -> {
                            withTimeout(4_000L) {
                                LocalSqliteService.ensureWalkInTableChiBanHang()
                            }
                        }
                        ServerType.MAY_QUAY -> {
                            withTimeoutOrNull(3_000L) {
                                runCatching { PosLanClient.call("ensureWalkInTable", buildJsonObject {}) }
                            }
                        }
                        else -> Unit
                    }
                }

                ensureActive()
                _switchingMessage.value = "Đang áp dụng giao diện ${mode.shortTitle}..."
                OperatingMode.applySnapshotInMemory(targetSnap)
                committedInMemory = true

                if (repository != null) {
                    _switchingMessage.value = "Đang đồng bộ danh sách bàn/đơn..."
                    withTimeoutOrNull(3_500L) {
                        runCatching {
                            if (isTargetSingleOrder) {
                                repository.ensureWalkInTable()
                            } else if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                                repository.refreshData()
                            }
                        }.onFailure { refreshErr ->
                            AppDiagnosticLogger.warn(
                                "MODE_SWITCH_REFRESH",
                                "Làm mới dữ liệu phụ trợ sau khi đổi chế độ gặp cảnh báo: ${refreshErr.message}",
                                refreshErr
                            )
                        }
                    }
                }

                PosChangeBus.bump(PosChangeBus.SCOPE_CONFIG, remote = false)
            }

            val elapsed = Clock.System.now().toEpochMilliseconds() - startedAt
            if (elapsed < 220L) {
                delay(220L - elapsed)
            }

            AppDiagnosticLogger.record(
                level = AppDiagnosticLogger.LEVEL_INFO,
                source = "MODE_SWITCH",
                message = "Chuyển chế độ vận hành thành công: ${previousSnap.cheDo.shortTitle} -> ${mode.shortTitle} (${Clock.System.now().toEpochMilliseconds() - startedAt}ms)",
                persistToDb = true
            )
            Result.success(mode)
        } catch (tce: TimeoutCancellationException) {
            if (!committedInMemory) {
                OperatingMode.applySnapshotInMemory(previousSnap)
                workerScope.launch { runCatching { OperatingMode.persistSnapshot(previousSnap) } }
            }
            val msg = "Quá thời gian chờ (${timeoutSec}s) khi chuyển sang '${mode.title}'. Hệ thống đã tự ngắt tác vụ để tránh treo phần mềm. Vui lòng thử lại!"
            AppDiagnosticLogger.error("MODE_SWITCH_TIMEOUT", msg, tce)
            _lastSwitchError.value = msg
            Result.failure(Exception(msg, tce))
        } catch (ce: CancellationException) {
            if (!committedInMemory) {
                OperatingMode.applySnapshotInMemory(previousSnap)
                workerScope.launch { runCatching { OperatingMode.persistSnapshot(previousSnap) } }
            }
            AppDiagnosticLogger.warn("MODE_SWITCH_CANCEL", "Đã hủy thao tác chuyển sang chế độ ${mode.shortTitle}", ce)
            Result.failure(ce)
        } catch (t: Throwable) {
            OperatingMode.applySnapshotInMemory(previousSnap)
            workerScope.launch { runCatching { OperatingMode.persistSnapshot(previousSnap) } }
            val rootMsg = AppDiagnosticLogger.rootCauseMessage(t)
            val msg = "Không thể chuyển sang '${mode.title}': $rootMsg"
            AppDiagnosticLogger.error("MODE_SWITCH_ERROR", msg, t)
            _lastSwitchError.value = msg
            Result.failure(Exception(msg, t))
        } finally {
            activeSwitchJob = null
            _isSwitching.value = false
            _switchingMessage.value = ""
            switchMutex.unlock()
        }
    }

    /**
     * Phiên bản bất đồng bộ gọi trực tiếp từ nút bấm UI (không bị hủy khi Dialog gọi nó đóng lại).
     */
    fun doiCheDoAsync(
        mode: CheDoVanHanh,
        repository: SanRepository? = null,
        timeoutMs: Long = DEFAULT_MODE_SWITCH_TIMEOUT_MS,
        onSuccess: ((CheDoVanHanh) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        if (_isSwitching.value) return
        val job = coordinatorScope.launch {
            val res = doiCheDoAnToan(mode = mode, repository = repository, timeoutMs = timeoutMs)
            res.onSuccess { applied ->
                if (onSuccess != null) {
                    withContext(Dispatchers.Main) {
                        runCatching { onSuccess(applied) }
                    }
                }
            }.onFailure { err ->
                if (err !is CancellationException && onError != null) {
                    withContext(Dispatchers.Main) {
                        runCatching { onError(err.message ?: "Lỗi chuyển chế độ") }
                    }
                }
            }
        }
        activeSwitchJob = job
    }

    /** Máy quầy: đổi chế độ (áp preset) và báo cho toàn bộ điện thoại */
    fun doiCheDo(mode: CheDoVanHanh) {
        doiCheDoAsync(mode = mode)
    }

    /** Máy quầy: bật / tắt riêng 1 tính năng an toàn trên luồng nền có bắt lỗi & timeout */
    fun doiTinhNangAsync(
        f: TinhNang,
        on: Boolean,
        timeoutMs: Long = DEFAULT_FLAG_SWITCH_TIMEOUT_MS,
        onSuccess: (() -> Unit)? = null
    ) {
        if (!canChangeModeOnThisDevice) return
        coordinatorScope.launch {
            val prevSnap = OperatingMode.captureSnapshot()
            try {
                val updatedFlags = prevSnap.flags.toMutableMap().apply { put(f, on) }
                val targetSnap = OperatingMode.ModeSnapshot(
                    cheDo = prevSnap.cheDo,
                    flags = updatedFlags,
                    daChonCheDo = true
                )
                OperatingMode.applySnapshotInMemory(targetSnap)
                runBoundedOnWorker(timeoutMs) {
                    OperatingMode.persistSnapshot(targetSnap)
                    PosChangeBus.bump(PosChangeBus.SCOPE_CONFIG, remote = false)
                }
                if (onSuccess != null) {
                    withContext(Dispatchers.Main) {
                        runCatching { onSuccess() }
                    }
                }
            } catch (t: Throwable) {
                if (t !is CancellationException) {
                    OperatingMode.applySnapshotInMemory(prevSnap)
                    val msg = "Không thể cập nhật tính năng '${f.title}': ${AppDiagnosticLogger.rootCauseMessage(t)}"
                    AppDiagnosticLogger.error("FEATURE_TOGGLE_ERROR", msg, t)
                    _lastSwitchError.value = msg
                }
            }
        }
    }

    /** Máy quầy: bật / tắt riêng 1 tính năng và báo cho toàn bộ điện thoại */
    fun doiTinhNang(f: TinhNang, on: Boolean) {
        doiTinhNangAsync(f = f, on = on)
    }

    /**
     * Chuyển đổi giữa 3 Mô hình kinh doanh (Quán Cà phê / Sân thể thao / Shop bán lẻ) kèm khởi tạo dữ liệu mẫu SQLite
     * có Dialog Loading, bắt lỗi khôi phục và giới hạn thời gian `timeoutMs`.
     */
    suspend fun doiMoHinhKinhDoanhAnToan(
        model: BusinessModel,
        columns: GridColumnCount = ThemePreferences.gridColumns,
        resetExistingData: Boolean = false,
        onlyResetIfEmpty: Boolean = false,
        repository: SanRepository? = null,
        timeoutMs: Long = DEFAULT_BUSINESS_PRESET_TIMEOUT_MS
    ): Result<SqliteDbStats?> {
        if (!switchMutex.tryLock()) {
            return Result.failure(IllegalStateException("Hệ thống đang xử lý chuyển đổi, vui lòng đợi trong giây lát."))
        }

        val prevModel = AppConfig.businessModel
        val prevUnitTitle = ThemePreferences.tenDonVi
        val prevUnitLower = ThemePreferences.tenDonViThuong
        val prevCols = ThemePreferences.gridColumns
        var configCommitted = false
        val startedAt = Clock.System.now().toEpochMilliseconds()
        val timeoutSec = (timeoutMs / 1000L).toInt().coerceAtLeast(1)

        _lastSwitchError.value = null
        _switchingTimeoutSec.value = timeoutSec
        _switchingTitle.value = "Đang chuyển sang ${model.title}"
        _switchingMessage.value = if (resetExistingData) {
            "Đang khởi tạo dữ liệu mẫu cho mô hình ${model.icon} ${model.title}..."
        } else {
            "Đang thiết lập mô hình ${model.icon} ${model.title}..."
        }
        _isSwitching.value = true

        return try {
            delay(65L)

            val statsResult = runBoundedOnWorker(timeoutMs) {
                ensureActive()
                Snapshot.withMutableSnapshot {
                    AppConfig.updateBusinessModel(model)
                    ThemePreferences.saveLayoutAndUnit(columns, model.unitTitle, model.unitLower)
                }
                configCommitted = true

                var finalStats: SqliteDbStats? = null
                if (AppConfig.serverType == ServerType.SQLITE_LOCAL || resetExistingData || onlyResetIfEmpty) {
                    val shouldSeed = if (onlyResetIfEmpty) {
                        val currentStats = LocalSqliteService.getDatabaseStats()
                        finalStats = currentStats
                        currentStats.activeSanCount == 0 && currentStats.paidInvoiceCount == 0
                    } else {
                        resetExistingData
                    }

                    if (shouldSeed) {
                        _switchingMessage.value = "Đang nạp bàn/đơn & thực đơn mẫu cho ${model.title}..."
                        finalStats = LocalSqliteService.applyBusinessPreset(model, resetExistingData = true).getOrThrow()
                    } else if (finalStats == null) {
                        finalStats = runCatching { LocalSqliteService.getDatabaseStats() }.getOrNull()
                    }
                }

                if (repository != null) {
                    _switchingMessage.value = "Đang làm mới dữ liệu hiển thị..."
                    withTimeoutOrNull(4_000L) {
                        runCatching { repository.refreshData() }
                    }
                }
                withTimeoutOrNull(3_000L) {
                    runCatching { KhoRepository.refreshAll() }
                }

                PosChangeBus.bump(PosChangeBus.SCOPE_CONFIG, remote = false)
                finalStats
            }

            val elapsed = Clock.System.now().toEpochMilliseconds() - startedAt
            if (elapsed < 220L) {
                delay(220L - elapsed)
            }

            AppDiagnosticLogger.record(
                level = AppDiagnosticLogger.LEVEL_INFO,
                source = "BUSINESS_MODEL_SWITCH",
                message = "Đã áp dụng mô hình kinh doanh: ${prevModel.name} -> ${model.name} (reset=$resetExistingData)",
                persistToDb = true
            )
            Result.success(statsResult)
        } catch (tce: TimeoutCancellationException) {
            if (!configCommitted) {
                Snapshot.withMutableSnapshot {
                    AppConfig.updateBusinessModel(prevModel)
                    ThemePreferences.saveLayoutAndUnit(prevCols, prevUnitTitle, prevUnitLower)
                }
            }
            val msg = "Quá thời gian chờ (${timeoutSec}s) khi thiết lập mô hình '${model.title}'. Hệ thống đã tự ngắt để tránh treo phần mềm."
            AppDiagnosticLogger.error("BUSINESS_MODEL_TIMEOUT", msg, tce)
            _lastSwitchError.value = msg
            Result.failure(Exception(msg, tce))
        } catch (ce: CancellationException) {
            AppDiagnosticLogger.warn("BUSINESS_MODEL_CANCEL", "Đã hủy thao tác đổi mô hình ${model.title}", ce)
            Result.failure(ce)
        } catch (t: Throwable) {
            Snapshot.withMutableSnapshot {
                AppConfig.updateBusinessModel(prevModel)
                ThemePreferences.saveLayoutAndUnit(prevCols, prevUnitTitle, prevUnitLower)
            }
            val rootMsg = AppDiagnosticLogger.rootCauseMessage(t)
            val msg = "Lỗi khi chuyển sang mô hình '${model.title}': $rootMsg"
            AppDiagnosticLogger.error("BUSINESS_MODEL_ERROR", msg, t)
            _lastSwitchError.value = msg
            Result.failure(Exception(msg, t))
        } finally {
            activeSwitchJob = null
            _isSwitching.value = false
            _switchingMessage.value = ""
            switchMutex.unlock()
        }
    }

    fun doiMoHinhKinhDoanhAsync(
        model: BusinessModel,
        columns: GridColumnCount = ThemePreferences.gridColumns,
        resetExistingData: Boolean = false,
        onlyResetIfEmpty: Boolean = false,
        repository: SanRepository? = null,
        timeoutMs: Long = DEFAULT_BUSINESS_PRESET_TIMEOUT_MS,
        onSuccess: ((SqliteDbStats?) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        if (_isSwitching.value) return
        val job = coordinatorScope.launch {
            val res = doiMoHinhKinhDoanhAnToan(
                model = model,
                columns = columns,
                resetExistingData = resetExistingData,
                onlyResetIfEmpty = onlyResetIfEmpty,
                repository = repository,
                timeoutMs = timeoutMs
            )
            res.onSuccess { stats ->
                if (onSuccess != null) {
                    withContext(Dispatchers.Main) {
                        runCatching { onSuccess(stats) }
                    }
                }
            }.onFailure { err ->
                if (err !is CancellationException && onError != null) {
                    withContext(Dispatchers.Main) {
                        runCatching { onError(err.message ?: "Lỗi đổi mô hình kinh doanh") }
                    }
                }
            }
        }
        activeSwitchJob = job
    }
}
