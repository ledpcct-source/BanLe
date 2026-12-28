package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.CheDoVanHanh
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.D_FOOD_HDON_CTIET
import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.model.D_PHIEU_THU
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.model.StaffPermission
import com.kitsoft.quanlysan.model.TinhTrangSan
import com.kitsoft.quanlysan.model.formatSo
import com.kitsoft.quanlysan.printer.ReceiptData
import com.kitsoft.quanlysan.printer.ReceiptItem
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.components.BottomSheetMoSan
import com.kitsoft.quanlysan.ui.components.DialogHuyMon
import com.kitsoft.quanlysan.ui.components.DialogInPhieuPos58
import com.kitsoft.quanlysan.ui.components.DialogSuaGiaMon
import com.kitsoft.quanlysan.ui.components.DialogThemMonDichVu
import com.kitsoft.quanlysan.ui.components.EmptyInvoiceCloseDialog
import com.kitsoft.quanlysan.ui.components.PosEntityThumbnail
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.components.resolveCustomGuestText
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.containsVietnamese
import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import com.kitsoft.quanlysan.voice.PosVoiceOrderParser
import com.kitsoft.quanlysan.voice.VoiceMatchedOrderItem
import com.kitsoft.quanlysan.voice.VoiceOrderPlatform
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuQuickSelectScreen(
    repository: SanRepository,
    targetSan: SanModel? = null,
    onShowFlash: (title: String, sub: String) -> Unit = { _, _ -> },
    onDismiss: (() -> Unit)? = null,
    onOpenThanhToan: ((SanModel) -> Unit)? = null,
    onOrderConfirmed: ((idBan: Long, items: Map<Long, Int>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val menuList by repository.menuList.collectAsState()
    val sanList by repository.sanList.collectAsState()

    val isProMode = OperatingMode.cheDo == CheDoVanHanh.CHUYEN_NGHIEP || OperatingMode.cheDo == CheDoVanHanh.DON_GIAN
    // Quy tắc hoạt động bắt buộc toàn phần mềm: khi bàn đã mở, chạm chọn / chỉnh món sẽ TỰ ĐỘNG ghi trực tiếp vào hóa đơn, tuyệt đối không làm nút "Ghi món"
    val isAutoSaveMode = true
    val isDesktopSplit = !windowInfo.isPhone && windowInfo.widthDp >= 680.dp

    // Kiểu hiển thị danh sách món bên trái dùng chung cho cả Chế độ Đơn giản & Chuyên nghiệp: mặc định 1 = DS (Danh sách bảng gọn), 2..4 = Lưới cột
    var columnCount by remember(windowInfo.isPhone, windowInfo.isFoldableCover) {
        val saved = AppConfig.proQuickOrderColumnCount
        mutableStateOf(
            when {
                windowInfo.isFoldableCover -> saved.coerceIn(1, 2)
                windowInfo.isPhone -> saved.coerceIn(1, 3)
                else -> saved.coerceIn(1, 4)
            }
        )
    }

    var selectedSanId by remember(targetSan?.idBan) {
        mutableStateOf(
            targetSan?.idBan
                ?: sanList.firstOrNull { it.tinhTrang == TinhTrangSan.DANG_THUE }?.idBan
                ?: sanList.firstOrNull()?.idBan
                ?: 0L
        )
    }
    LaunchedEffect(sanList, targetSan?.idBan) {
        if (targetSan != null) {
            selectedSanId = targetSan.idBan
        } else if (selectedSanId <= 0L || sanList.none { it.idBan == selectedSanId }) {
            selectedSanId = sanList.firstOrNull { it.tinhTrang == TinhTrangSan.DANG_THUE }?.idBan
                ?: sanList.firstOrNull()?.idBan
                ?: 0L
        }
    }
    var locallyOpenedSan by remember(selectedSanId) { mutableStateOf<SanModel?>(null) }
    val selectedSan = remember(selectedSanId, targetSan, sanList, locallyOpenedSan) {
        val fromRepo = sanList.firstOrNull { it.idBan == selectedSanId }
        when {
            fromRepo != null && fromRepo.tinhTrang == TinhTrangSan.DANG_THUE -> fromRepo
            locallyOpenedSan != null && locallyOpenedSan?.idBan == selectedSanId -> locallyOpenedSan
            fromRepo != null -> fromRepo
            else -> targetSan
        }
    }
    val isTableOpened = selectedSan?.tinhTrang == TinhTrangSan.DANG_THUE
    val canOpenTable = SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)
    var isOpeningTable by remember { mutableStateOf(false) }
    var showMoBanSheetForSan by remember { mutableStateOf<SanModel?>(null) }

    var showSanDropdown by remember { mutableStateOf(false) }
    var showDialogThemMon by remember { mutableStateOf(false) }
    var showMobileSelectedSheet by remember { mutableStateOf(false) }

    // Trạng thái món chọn nguyên tử (atomic) — an toàn tuyệt đối khi gõ nhanh xen kẽ giọng nói
    val selectedQuantitiesFlow = remember { MutableStateFlow<Map<Long, Int>>(emptyMap()) }
    val selectedQuantities by selectedQuantitiesFlow.collectAsState()
    var initialQuantities by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var persistedQuantities by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }

    val customPricesFlow = remember { MutableStateFlow<Map<Long, Long>>(emptyMap()) }
    val customPrices by customPricesFlow.collectAsState()
    var initialPrices by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    var persistedPrices by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }

    var editingPriceMon by remember { mutableStateOf<D_FOOD_MON?>(null) }
    var cancellingSavedItem by remember { mutableStateOf<D_FOOD_HDON_CTIET?>(null) }
    var cancellingDefaultQty by remember { mutableStateOf(1.0) }
    var isCancellingSaved by remember { mutableStateOf(false) }
    var serverChiTietMon by remember { mutableStateOf<List<D_FOOD_HDON_CTIET>>(emptyList()) }
    var daChotTinhTien by remember(selectedSan?.idBan) { mutableStateOf(selectedSan?.daChotTinhTien == 1) }
    var tienGioServer by remember(selectedSan?.idBan) { mutableStateOf(0L) }
    var soPhutChoiServer by remember(selectedSan?.idBan) { mutableStateOf(0L) }
    var daTamThuServer by remember(selectedSan?.idBan) { mutableStateOf(selectedSan?.daTamThu ?: 0L) }
    var danhSachTamThuServer by remember(selectedSan?.idBan) { mutableStateOf<List<D_PHIEU_THU>>(emptyList()) }
    var showTamThuDialog by remember { mutableStateOf(false) }
    val canTamThu = SessionManager.hasPermission(StaffPermission.TAM_THU)
    var selectedKmIds by remember(selectedSan?.idBan) { mutableStateOf<List<Long>>(emptyList()) }
    var tenKhuyenMaiServer by remember(selectedSan?.idBan) { mutableStateOf("") }
    var giamGiaKmServer by remember(selectedSan?.idBan) { mutableStateOf(0L) }
    var isApplyingPromo by remember(selectedSan?.idBan) { mutableStateOf(false) }
    var showPromoPickerDialog by remember { mutableStateOf(false) }
    var tenMonTinhGioServer by remember(selectedSan?.idBan) { mutableStateOf("") }

    val khuyenMaiList by repository.khuyenMaiList.collectAsState()
    val activePromos = remember(khuyenMaiList, selectedKmIds) {
        khuyenMaiList.filter { it.isApDungHomNay() || it.idKm in selectedKmIds }
    }
    LaunchedEffect(Unit) {
        runCatching { repository.refreshKhuyenMai() }
    }

    var isLoadingChiTiet by remember { mutableStateOf(false) }
    var isAutoSaving by remember { mutableStateOf(false) }
    var highlightZeroPriceRows by remember { mutableStateOf(false) }
    var showCloseEmptyInvoiceDialog by remember { mutableStateOf(false) }
    var showClearAllConfirmDialog by remember { mutableStateOf(false) }
    var showNeedOpenTableWarningDialog by remember { mutableStateOf(false) }

    val autoSaveSignal = remember { Channel<Unit>(Channel.CONFLATED) }
    val invoiceSyncMutex = remember { Mutex() }

    val useVoiceInput = ThemePreferences.enableVoiceOrderInput
    val canManageCatalog = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
    val voiceState by VoiceOrderPlatform.stateFlow.collectAsState()
    var voiceStatusBanner by remember { mutableStateOf("") }
    var lastVoiceOrderedMonId by remember { mutableStateOf<Long?>(null) }
    val voiceMutex = remember { Mutex() }

    val latestPersistedQtyState = rememberUpdatedState(persistedQuantities)
    val latestPersistedPricesState = rememberUpdatedState(persistedPrices)
    val latestServerCtState = rememberUpdatedState(serverChiTietMon)
    val latestLoadingState = rememberUpdatedState(isLoadingChiTiet)
    val latestIsTableOpenedState = rememberUpdatedState(isTableOpened)

    DisposableEffect(selectedSan?.idBan, isAutoSaveMode) {
        val disposeSanId = selectedSan?.idBan ?: 0L
        onDispose {
            VoiceOrderPlatform.stopContinuousListening()
            if (isAutoSaveMode && latestIsTableOpenedState.value && disposeSanId > 0L && !latestLoadingState.value) {
                val finalQty = selectedQuantitiesFlow.value
                val finalPrices = customPricesFlow.value
                val baseQty = latestPersistedQtyState.value
                val basePrices = latestPersistedPricesState.value
                if (finalQty != baseQty || finalPrices != basePrices) {
                    repository.flushChiTietMonAsync(
                        idBan = disposeSanId,
                        selectedQuantities = finalQty,
                        initialQuantities = baseQty,
                        serverChiTietMon = latestServerCtState.value,
                        menuList = repository.menuList.value.ifEmpty { menuList },
                        customPrices = finalPrices
                    )
                }
            }
        }
    }

    LaunchedEffect(useVoiceInput) {
        if (!useVoiceInput && voiceState.isListening) {
            VoiceOrderPlatform.stopContinuousListening()
        }
    }

    // Nạp dữ liệu hóa đơn hiện tại của bàn khi mở màn hình / đổi bàn / vừa bấm Mở bàn
    LaunchedEffect(selectedSan?.idBan, isTableOpened) {
        val san = selectedSan ?: return@LaunchedEffect
        val idBan = san.idBan
        daChotTinhTien = san.daChotTinhTien == 1
        daTamThuServer = san.daTamThu
        danhSachTamThuServer = emptyList()
        tienGioServer = 0L
        soPhutChoiServer = 0L
        selectedKmIds = emptyList()
        tenKhuyenMaiServer = ""
        giamGiaKmServer = 0L
        tenMonTinhGioServer = ""

        val localOrders = repository.currentOrders.value[idBan] ?: emptyList()
        if (localOrders.isNotEmpty()) {
            val localMap = localOrders.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                val fid = if (item.idFood > 0) item.idFood else item.idHdct
                if (fid > 0) fid to item.soLuongInt else null
            }.toMap()
            val localPriceMap = localOrders.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                val fid = if (item.idFood > 0) item.idFood else item.idHdct
                if (fid > 0) fid to item.donGia else null
            }.toMap()
            selectedQuantitiesFlow.value = localMap
            initialQuantities = localMap
            persistedQuantities = localMap
            customPricesFlow.value = localPriceMap
            initialPrices = localPriceMap
            persistedPrices = localPriceMap
            serverChiTietMon = localOrders
        } else {
            selectedQuantitiesFlow.value = emptyMap()
            initialQuantities = emptyMap()
            persistedQuantities = emptyMap()
            customPricesFlow.value = emptyMap()
            initialPrices = emptyMap()
            persistedPrices = emptyMap()
            serverChiTietMon = emptyList()
        }

        if (idBan > 0 && (san.idHdonHienTai > 0 || san.tinhTrang == TinhTrangSan.DANG_THUE)) {
            isLoadingChiTiet = true
            try {
                val res = repository.getChiTietSan(idBan)
                res.onSuccess { data ->
                    daChotTinhTien = data.daChotTinhTien == 1
                    tienGioServer = data.tienGio
                    soPhutChoiServer = data.soPhutChoi
                    daTamThuServer = data.daTamThu
                    danhSachTamThuServer = data.danhSachTamThu
                    selectedKmIds = data.appliedKmIds.ifEmpty { if (data.idKmai > 0L) listOf(data.idKmai) else emptyList() }
                    tenKhuyenMaiServer = data.tenKhuyenMai
                    giamGiaKmServer = data.giamGiaKm
                    tenMonTinhGioServer = data.tenMonTinhGio
                    if (data.chiTietMon.isNotEmpty() || localOrders.isEmpty()) {
                        serverChiTietMon = data.chiTietMon
                        val serverMap = data.chiTietMon.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                            val fid = if (item.idFood > 0) item.idFood else item.idHdct
                            if (fid > 0) fid to item.soLuongInt else null
                        }.toMap()
                        val serverPriceMap = data.chiTietMon.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                            val fid = if (item.idFood > 0) item.idFood else item.idHdct
                            if (fid > 0) fid to item.donGia else null
                        }.toMap()
                        selectedQuantitiesFlow.value = serverMap
                        initialQuantities = serverMap
                        persistedQuantities = serverMap
                        customPricesFlow.value = serverPriceMap
                        initialPrices = serverPriceMap
                        persistedPrices = serverPriceMap
                    }
                }
            } catch (e: Exception) {
                KitLog.e("MenuQuickSelectScreen", "Lỗi nạp chi tiết món bàn $idBan", e)
            } finally {
                isLoadingChiTiet = false
            }
        }
    }

    val menuById = remember(menuList) { menuList.associateBy { it.idFood } }

    /**
     * Đồng bộ tuần tự nguyên tử (Atomic Coalescing Write):
     * Ghi trực tiếp thay đổi món/giá vào hóa đơn của bàn ngay lập tức mà không bao giờ gây đơ UI hay đè dữ liệu khi chạm liên tiếp.
     */
    suspend fun syncPendingInvoiceChangesNow(): Boolean {
        if (!isAutoSaveMode) return true
        val sanSnapshot = selectedSan ?: return true
        return invoiceSyncMutex.withLock {
            var allOk = true
            try {
                while (true) {
                    val liveSan = repository.sanList.value.firstOrNull { it.idBan == sanSnapshot.idBan } ?: sanSnapshot
                    val targetQty = selectedQuantitiesFlow.value
                    val targetPrices = customPricesFlow.value
                    if (targetQty == persistedQuantities && targetPrices == persistedPrices) {
                        break
                    }
                    // Nếu bàn đang trống hoàn toàn và cũng chưa chọn món nào thì không mở hóa đơn rỗng
                    if (liveSan.idHdonHienTai <= 0L && targetQty.isEmpty() && persistedQuantities.isEmpty()) {
                        break
                    }
                    isAutoSaving = true
                    val res = repository.capNhatChiTietMon(
                        idBan = liveSan.idBan,
                        selectedQuantities = targetQty,
                        initialQuantities = persistedQuantities,
                        serverChiTietMon = serverChiTietMon,
                        menuList = repository.menuList.value.ifEmpty { menuList },
                        customPrices = targetPrices
                    )
                    if (res.isSuccess) {
                        persistedQuantities = targetQty
                        persistedPrices = targetPrices
                        initialQuantities = targetQty
                        initialPrices = targetPrices

                        repository.getChiTietSan(liveSan.idBan).onSuccess { detail ->
                            serverChiTietMon = detail.chiTietMon
                            daChotTinhTien = detail.daChotTinhTien == 1
                            tienGioServer = detail.tienGio
                            soPhutChoiServer = detail.soPhutChoi
                            daTamThuServer = detail.daTamThu
                            danhSachTamThuServer = detail.danhSachTamThu
                            selectedKmIds = detail.appliedKmIds.ifEmpty { if (detail.idKmai > 0L) listOf(detail.idKmai) else emptyList() }
                            tenKhuyenMaiServer = detail.tenKhuyenMai
                            giamGiaKmServer = detail.giamGiaKm
                            tenMonTinhGioServer = detail.tenMonTinhGio
                        }
                    } else {
                        allOk = false
                        val errMsg = res.exceptionOrNull()?.message ?: "Không thể lưu món vào hóa đơn!"
                        // Hoàn tác UI về trạng thái đã ghi thành công gần nhất để không lệch với DB
                        selectedQuantitiesFlow.value = persistedQuantities
                        customPricesFlow.value = persistedPrices
                        onShowFlash("LỖI GHI HÓA ĐƠN", errMsg)
                        break
                    }
                }
            } catch (e: Exception) {
                allOk = false
                KitLog.e("MenuQuickSelectScreen", "Lỗi tự động ghi hóa đơn", e)
                onShowFlash("LỖI GHI HÓA ĐƠN", e.message ?: "Không thể lưu món vào hóa đơn!")
            } finally {
                isAutoSaving = false
            }
            allOk
        }
    }

    // Tự động kích hoạt ghi hóa đơn mỗi khi danh sách món chọn hoặc giá tùy chỉnh thay đổi ở Chế độ chuyên nghiệp (CHỈ khi bàn đã bấm Mở bàn)
    LaunchedEffect(isAutoSaveMode, isTableOpened, selectedQuantities, customPrices, isLoadingChiTiet) {
        if (isAutoSaveMode && isTableOpened && !isLoadingChiTiet) {
            if (selectedQuantities != persistedQuantities || customPrices != persistedPrices) {
                autoSaveSignal.trySend(Unit)
            }
        }
    }

    LaunchedEffect(selectedSan?.idBan, isAutoSaveMode, isTableOpened) {
        if (!isAutoSaveMode || !isTableOpened) return@LaunchedEffect
        for (sig in autoSaveSignal) {
            if (!isLoadingChiTiet) {
                syncPendingInvoiceChangesNow()
            }
        }
    }

    fun executeMoBanNow(san: SanModel, tenKhach: String, sdt: String, gioVao: String) {
        if (isOpeningTable) return
        if (!canOpenTable) {
            onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền mở ${ThemePreferences.tenDonViThuong}!")
            return
        }
        isOpeningTable = true
        scope.launch {
            try {
                val resMo = repository.moSanSync(
                    idBan = san.idBan,
                    tenKhach = tenKhach,
                    sdt = sdt,
                    tgVao = gioVao
                )
                resMo.onSuccess { realHdonId ->
                    locallyOpenedSan = san.copy(
                        tinhTrangStr = "DANG_THUE",
                        idHdonHienTai = realHdonId,
                        khachDangThue = tenKhach,
                        sdtKhach = sdt,
                        tgBatDau = gioVao
                    )
                    onShowFlash(
                        "ĐÃ MỞ ${san.tenBan.uppercase()}",
                        "Bắt đầu tính giờ lúc $gioVao — chạm vào món để gọi món!"
                    )
                }.onFailure { err ->
                    onShowFlash(
                        "KHÔNG THỂ MỞ ${san.tenBan.uppercase()}",
                        err.message ?: "Vui lòng kiểm tra kết nối hoặc quyền mở bàn!"
                    )
                }
            } finally {
                isOpeningTable = false
            }
        }
    }

    fun handleMoBanBatDau() {
        val san = selectedSan ?: return
        if (isTableOpened || isOpeningTable) return
        if (!canOpenTable) {
            onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền mở ${ThemePreferences.tenDonViThuong}!")
            return
        }
        val shouldInstantOpen = san.tinhTrang == TinhTrangSan.TRONG &&
            (isProMode || san.isMangVe == 1 || !san.isBanTinhGio(menuList))
        if (shouldInstantOpen) {
            val guestLabel = if (san.isMangVe == 1) {
                if (AppConfig.isShopMode) "Khách mua lẻ" else "Khách mang về"
            } else "Khách lẻ"
            val startTime = LocalSqliteService.currentTimeHHmm()
            executeMoBanNow(san, guestLabel, "", startTime)
        } else {
            showMoBanSheetForSan = san
        }
    }

    var searchKey by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("TAT_CA") }

    val filteredMenu = remember(menuList, searchKey, selectedCategory) {
        menuList
            .filter { item ->
                val matchSearch = searchKey.isBlank() ||
                    item.tenFood.containsVietnamese(searchKey) ||
                    item.loai.containsVietnamese(searchKey) ||
                    item.dviTinh.containsVietnamese(searchKey) ||
                    item.tagNhom.containsVietnamese(searchKey) ||
                    item.maFood.equals(searchKey.trim(), ignoreCase = true) ||
                    (item.maVach.isNotBlank() && item.maVach.contains(searchKey.trim()))
                val matchCategory = when (selectedCategory) {
                    "TAT_CA" -> true
                    "FAVOURITE" -> item.favourite == 1
                    "DO_UONG" -> item.loai.containsVietnamese("uong") || item.loai.containsVietnamese("nuoc") || item.tagNhom.containsVietnamese("CAFE")
                    "DO_AN" -> item.loai.containsVietnamese("an") || item.loai.containsVietnamese("mi") || item.loai.containsVietnamese("banh")
                    "DUNG_CU" -> item.loai.containsVietnamese("dung cu") || item.loai.containsVietnamese("thue") || item.loai.containsVietnamese("cau") || item.loai.containsVietnamese("bong") || item.loai.containsVietnamese("dich vu")
                    else -> item.loai.equals(selectedCategory, ignoreCase = true)
                }
                matchSearch && matchCategory
            }
            .sortedWith(
                compareByDescending<D_FOOD_MON> { it.favourite }
                    .thenBy { it.tenFood }
            )
    }

    LaunchedEffect(selectedQuantities, customPrices, menuById) {
        if (selectedQuantities.keys.none { fid -> (customPrices[fid] ?: menuById[fid]?.donGia ?: 0L) <= 0L }) {
            highlightZeroPriceRows = false
        }
    }
    val serverItemByFood = remember(serverChiTietMon) {
        serverChiTietMon.filter { !it.isKhuyenMaiLine }.associateBy { if (it.idFood > 0L) it.idFood else it.idHdct }
    }
    val promoLines = remember(serverChiTietMon) {
        serverChiTietMon.filter { it.isKhuyenMaiLine }
    }
    val totalCount = remember(selectedQuantities) { selectedQuantities.values.sum() }
    val totalMoney = remember(selectedQuantities, menuById, customPrices) {
        selectedQuantities.entries.sumOf { (idFood, qty) ->
            (customPrices[idFood] ?: menuById[idFood]?.donGia ?: 0L) * qty
        }
    }
    val netEstimatedInvoice = remember(totalMoney, tienGioServer, giamGiaKmServer, daTamThuServer) {
        (totalMoney + tienGioServer - giamGiaKmServer - daTamThuServer).coerceAtLeast(0L)
    }
    val isModified = selectedQuantities != initialQuantities || customPrices != initialPrices
    val hasExistingOrders = initialQuantities.isNotEmpty()

    val isOrderLocked = selectedSan == null || !isTableOpened

    fun notifyNeedOpenTableFirst() {
        showNeedOpenTableWarningDialog = true
    }

    fun updateQuantity(idFood: Long, delta: Int, autoPromptZeroPrice: Boolean = false) {
        if (isOrderLocked) {
            notifyNeedOpenTableFirst()
            return
        }
        if (autoPromptZeroPrice) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
        val liveMenuById = repository.menuList.value.associateBy { it.idFood }.ifEmpty { menuById }
        val current = selectedQuantitiesFlow.value[idFood] ?: 0
        val baselineQty = if (isAutoSaveMode) (persistedQuantities[idFood] ?: 0) else (initialQuantities[idFood] ?: 0)
        val next = (current + delta).coerceAtLeast(0)

        if (delta > 0) {
            if (!SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)) {
                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền thêm món/hàng!")
                return
            }
            val checkDirectStock = OperatingMode.demTon &&
                (AppConfig.isShopMode || !OperatingMode.dinhLuong)
            if (checkDirectStock) {
                val mon = liveMenuById[idFood]
                val chanBan = OperatingMode.chanBanHetHang
                if (mon != null && mon.coQuanLyTon) {
                    if (mon.slTon <= 0.0) {
                        if (chanBan) {
                            onShowFlash("HẾT HÀNG • KHÓA BÁN", "Mặt hàng '${mon.tenFood}' đã hết hàng trong kho, không cho phép bán!")
                            return
                        } else if (current == 0) {
                            onShowFlash("⚠️ HẾT HÀNG TRONG KHO", "'${mon.tenFood}' đang hết tồn, vẫn cho bán (nhớ nhập thêm hàng)")
                        }
                    } else if (next.toDouble() > mon.slTon + 1e-6) {
                        if (chanBan) {
                            onShowFlash("VƯỢT QUÁ TỒN KHO", "Kho chỉ còn ${formatSo(mon.slTon)} ${mon.dviTinh} '${mon.tenFood}'!")
                            return
                        } else {
                            onShowFlash("⚠️ VƯỢT TỒN KHO", "Kho chỉ còn ${formatSo(mon.slTon)} ${mon.dviTinh}, vẫn cho bán")
                        }
                    }
                }
            }
        } else if (delta < 0 && next < baselineQty) {
            if (!SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được phép giảm hoặc xóa món đã gọi!")
                return
            }
            // Nếu bàn/đơn ĐÃ CHỐT TÍNH TIỀN: giảm số lượng món đã chốt tính là Hủy món (bắt buộc nhập lý do)
            if (daChotTinhTien) {
                val savedCt = serverItemByFood[idFood]
                if (savedCt != null && savedCt.idHdct > 0L) {
                    cancellingDefaultQty = (-delta).coerceAtLeast(1).toDouble().coerceAtMost(savedCt.soLuong)
                    cancellingSavedItem = savedCt
                    return
                }
            }
        }

        var removedZero = false
        selectedQuantitiesFlow.update { curMap ->
            val liveCur = curMap[idFood] ?: 0
            val liveNext = (liveCur + delta).coerceAtLeast(0)
            curMap.toMutableMap().apply {
                if (liveNext > 0) {
                    put(idFood, liveNext)
                } else {
                    remove(idFood)
                    removedZero = true
                }
            }
        }
        if (removedZero) {
            customPricesFlow.update { cur -> if (idFood in cur) cur - idFood else cur }
        } else if (autoPromptZeroPrice && delta > 0) {
            val mon = liveMenuById[idFood]
            val effectiveGia = customPricesFlow.value[idFood] ?: mon?.donGia ?: 0L
            if (mon != null && effectiveGia <= 0L) {
                editingPriceMon = mon
            }
        }
    }

    /** Quét mã vạch (Camera hoặc súng quét USB) -> tự cộng 1 mặt hàng vào hóa đơn */
    fun addByBarcode(code: String): Boolean {
        val c = code.trim()
        if (c.isBlank()) return false
        val mon = menuList.firstOrNull { (it.maVach.isNotBlank() && it.maVach == c) || (it.maFood.isNotBlank() && it.maFood.equals(c, ignoreCase = true)) }
            ?: return false
        if (isOrderLocked) {
            notifyNeedOpenTableFirst()
            return true
        }
        updateQuantity(mon.idFood, 1)
        onShowFlash("ĐÃ QUÉT MÃ", "+1 ${mon.dviTinh} ${mon.tenFood}")
        return true
    }

    LaunchedEffect(searchKey, OperatingMode.maVach) {
        if (!OperatingMode.maVach) return@LaunchedEffect
        val k = searchKey.trim()
        if (k.length >= 6 && k.all { it.isLetterOrDigit() } && menuList.any { it.maVach == k }) {
            if (addByBarcode(k)) searchKey = ""
        }
    }

    val onScanBarcode: () -> Unit = {
        if (isOrderLocked) {
            notifyNeedOpenTableFirst()
        } else {
            com.kitsoft.quanlysan.data.lan.LanHostPlatform.startBarcodeScan(
                onResult = { code ->
                    if (!addByBarcode(code)) {
                        searchKey = code
                        onShowFlash("KHÔNG TÌM THẤY MÃ", "Chưa có mặt hàng mang mã $code")
                    }
                },
                onError = { msg -> onShowFlash("QUÉT MÃ VẠCH", msg) }
            )
        }
    }

    fun handleVoiceUtterance(rawText: String) {
        val clean = rawText.trim()
        if (clean.isBlank()) return
        if (isOrderLocked) {
            notifyNeedOpenTableFirst()
            return
        }
        scope.launch {
            voiceMutex.withLock {
                val latestMenu = repository.menuList.value.ifEmpty { menuList }
                val parsed = PosVoiceOrderParser.parse(clean, latestMenu)

                if (parsed.isClearCartCommand && !daChotTinhTien) {
                    if (selectedQuantitiesFlow.value.isEmpty()) {
                        return@withLock
                    }
                    if (persistedQuantities.isNotEmpty() && !SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                        onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền xóa món đã gọi!")
                    } else {
                        showClearAllConfirmDialog = true
                        voiceStatusBanner = "⚠️ Xác nhận xóa tất cả món đã chọn..."
                    }
                    return@withLock
                }

                val effectiveMatched = buildList {
                    addAll(parsed.matchedItems)
                    if (parsed.repeatLastQuantity > 0) {
                        val lastMon = lastVoiceOrderedMonId?.let { id -> latestMenu.firstOrNull { it.idFood == id } }
                        if (lastMon != null) {
                            add(
                                VoiceMatchedOrderItem(
                                    mon = lastMon,
                                    quantity = parsed.repeatLastQuantity,
                                    isRemove = false,
                                    rawSpokenPhrase = clean
                                )
                            )
                        }
                    }
                }

                val summaries = mutableListOf<String>()
                for (item in effectiveMatched) {
                    val mon = item.mon
                    if (item.isRemove) {
                        val curr = selectedQuantitiesFlow.value[mon.idFood] ?: 0
                        if (curr > 0) {
                            updateQuantity(mon.idFood, -item.quantity.coerceAtMost(curr))
                            summaries += "-${item.quantity.coerceAtMost(curr)} ${mon.tenFood}"
                        }
                    } else {
                        val prevQty = selectedQuantitiesFlow.value[mon.idFood] ?: 0
                        updateQuantity(mon.idFood, item.quantity)
                        val newQty = selectedQuantitiesFlow.value[mon.idFood] ?: (prevQty + item.quantity)
                        lastVoiceOrderedMonId = mon.idFood
                        summaries += if (newQty > item.quantity) "+${item.quantity} ${mon.tenFood} → $newQty" else "+${item.quantity} ${mon.tenFood}"
                    }
                }

                val unmatchedToCreate = parsed.unmatchedPhrases.filter { !it.isRemove && it.rawPhrase.isNotBlank() }
                if (unmatchedToCreate.isNotEmpty() && canManageCatalog) {
                    val defaultUnit = if (AppConfig.isShopMode) "Cái" else "Phần"
                    val defaultCategory = if (AppConfig.isShopMode) "Hàng hóa bán lẻ" else "Món / Dịch vụ"
                    for (u in unmatchedToCreate) {
                        val cleanName = u.rawPhrase.trim().replaceFirstChar { ch ->
                            if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                        }
                        if (cleanName.isBlank()) continue
                        val targetNorm = cleanName.removeVietnameseAccents().lowercase().trim()
                        val targetCanonical = PosVoiceOrderParser.canonicalItemKey(cleanName)
                        val qty = u.suggestedQuantity.coerceIn(1, 999)

                        val curCatalog = repository.menuList.value
                        var targetMon = curCatalog.firstOrNull {
                            it.tenFood.removeVietnameseAccents().lowercase().trim() == targetNorm
                        } ?: if (targetCanonical.isNotBlank()) {
                            curCatalog.firstOrNull { PosVoiceOrderParser.canonicalItemKey(it.tenFood) == targetCanonical }
                        } else null

                        if (targetMon == null) {
                            val res = repository.themMonDichVu(
                                tenFood = cleanName,
                                dviTinh = u.suggestedUnit.ifBlank { defaultUnit },
                                donGia = 0L,
                                loai = defaultCategory,
                                ghiChu = "Tạo tự động từ giọng nói",
                                quanLyTon = 0,
                                giaDong = false
                            )
                            if (res.isSuccess) {
                                val refreshed = repository.menuList.value
                                targetMon = refreshed.firstOrNull {
                                    it.tenFood.removeVietnameseAccents().lowercase().trim() == targetNorm
                                } ?: refreshed.maxByOrNull { it.idFood }
                            }
                        }

                        if (targetMon != null) {
                            val prevQty = selectedQuantitiesFlow.value[targetMon.idFood] ?: 0
                            updateQuantity(targetMon.idFood, qty)
                            val newQty = selectedQuantitiesFlow.value[targetMon.idFood] ?: (prevQty + qty)
                            lastVoiceOrderedMonId = targetMon.idFood
                            summaries += if (newQty > qty) "+$qty ${targetMon.tenFood} → $newQty" else "✨ +$qty ${targetMon.tenFood}"
                        }
                    }
                }

                if (summaries.isNotEmpty()) {
                    val text = summaries.joinToString(", ")
                    voiceStatusBanner = "✅ $text"
                    onShowFlash("🎙️ ĐÃ GỌI MÓN", text)
                } else {
                    voiceStatusBanner = "💬 Nghe: \"$clean\""
                }
            }
        }
    }

    val latestVoiceHandler by rememberUpdatedState(newValue = { spoken: String -> handleVoiceUtterance(spoken) })

    val onToggleVoice: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        if (isOrderLocked && !voiceState.isListening) {
            notifyNeedOpenTableFirst()
        } else if (useVoiceInput) {
            if (voiceState.isListening) {
                VoiceOrderPlatform.stopContinuousListening()
            } else if (VoiceOrderPlatform.isSupported) {
                voiceStatusBanner = ""
                com.kitsoft.quanlysan.voice.VoicePlatformBridge.updateCatalogHotwordsHint(menuList)
                VoiceOrderPlatform.startContinuousListening { utterance ->
                    latestVoiceHandler(utterance)
                }
            } else {
                onShowFlash("MICRO GIỌNG NÓI", "Thiết bị hiện tại chưa bật hoặc chưa hỗ trợ thu âm giọng nói liên tục!")
            }
        }
    }

    fun refreshAllData() {
        scope.launch {
            if (isAutoSaveMode) {
                syncPendingInvoiceChangesNow()
            }
            isLoadingChiTiet = true
            try {
                repository.refreshData()
                val san = selectedSan
                if (san != null && san.idBan > 0 && (san.idHdonHienTai > 0 || san.tinhTrang == TinhTrangSan.DANG_THUE)) {
                    val res = repository.getChiTietSan(san.idBan)
                    res.onSuccess { data ->
                        daChotTinhTien = data.daChotTinhTien == 1
                        tienGioServer = data.tienGio
                        soPhutChoiServer = data.soPhutChoi
                        daTamThuServer = data.daTamThu
                        danhSachTamThuServer = data.danhSachTamThu
                        selectedKmIds = data.appliedKmIds.ifEmpty { if (data.idKmai > 0L) listOf(data.idKmai) else emptyList() }
                        tenKhuyenMaiServer = data.tenKhuyenMai
                        giamGiaKmServer = data.giamGiaKm
                        tenMonTinhGioServer = data.tenMonTinhGio
                        serverChiTietMon = data.chiTietMon
                        val serverMap = data.chiTietMon.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                            val fid = if (item.idFood > 0) item.idFood else item.idHdct
                            if (fid > 0) fid to item.soLuongInt else null
                        }.toMap()
                        val serverPriceMap = data.chiTietMon.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                            val fid = if (item.idFood > 0) item.idFood else item.idHdct
                            if (fid > 0) fid to item.donGia else null
                        }.toMap()
                        selectedQuantitiesFlow.value = serverMap
                        initialQuantities = serverMap
                        persistedQuantities = serverMap
                        customPricesFlow.value = serverPriceMap
                        initialPrices = serverPriceMap
                        persistedPrices = serverPriceMap
                        onShowFlash("ĐÃ LÀM MỚI", "Đã đồng bộ hóa đơn ${san.tenBan}!")
                    }
                } else {
                    onShowFlash("ĐÃ LÀM MỚI", "Đã cập nhật danh mục thực đơn!")
                }
            } finally {
                isLoadingChiTiet = false
            }
        }
    }

    fun handleSelectPromos(targetKmIds: List<Long>) {
        val san = selectedSan ?: return
        if (!isTableOpened) {
            notifyNeedOpenTableFirst()
            return
        }
        if (isApplyingPromo) return
        val cleanIds = targetKmIds.filter { it > 0L }.distinct()
        scope.launch {
            if (isAutoSaveMode) {
                val synced = syncPendingInvoiceChangesNow()
                if (!synced) return@launch
            }
            isApplyingPromo = true
            try {
                val res = if (cleanIds.isEmpty()) {
                    repository.huyKhuyenMaiBan(san.idBan)
                } else {
                    repository.apNhieuKhuyenMaiChoBan(san.idBan, cleanIds)
                }
                res.onSuccess { data ->
                    serverChiTietMon = data.chiTietMon
                    daChotTinhTien = data.daChotTinhTien == 1
                    tienGioServer = data.tienGio
                    soPhutChoiServer = data.soPhutChoi
                    daTamThuServer = data.daTamThu
                    danhSachTamThuServer = data.danhSachTamThu
                    selectedKmIds = data.appliedKmIds.ifEmpty { if (data.idKmai > 0L) listOf(data.idKmai) else emptyList() }
                    tenKhuyenMaiServer = data.tenKhuyenMai
                    giamGiaKmServer = data.giamGiaKm
                    tenMonTinhGioServer = data.tenMonTinhGio
                    if (cleanIds.isEmpty()) {
                        onShowFlash("ĐÃ GỠ KHUYẾN MÃI", "Đã hủy khuyến mãi khỏi ${san.tenBan}.")
                    } else {
                        val appliedTitle = data.tenKhuyenMai.ifBlank {
                            cleanIds.mapNotNull { id -> khuyenMaiList.firstOrNull { it.idKm == id }?.tenKm }.joinToString(" + ").ifBlank { "Khuyến mãi" }
                        }
                        onShowFlash(
                            if (selectedKmIds.size >= 2) "ĐÃ ÁP KHUYẾN MÃI 2 TẦNG" else "ĐÃ ÁP KHUYẾN MÃI",
                            "$appliedTitle (-${formatMoney(data.giamGiaKm)})"
                        )
                    }
                }.onFailure { err ->
                    onShowFlash("KHÔNG THỂ ÁP KHUYẾN MÃI", err.message ?: "Không thể áp dụng chương trình khuyến mãi!")
                }
            } finally {
                isApplyingPromo = false
            }
        }
    }

    fun handleBackNavigation() {
        if (onDismiss == null) return
        if (isAutoSaveMode && (selectedQuantitiesFlow.value != persistedQuantities || customPricesFlow.value != persistedPrices)) {
            scope.launch {
                syncPendingInvoiceChangesNow()
                onDismiss()
            }
        } else {
            onDismiss()
        }
    }

    fun handleOpenCheckoutScreen() {
        val san = selectedSan ?: return
        val navigateAction = onOpenThanhToan ?: return
        scope.launch {
            if (isAutoSaveMode) {
                val ok = syncPendingInvoiceChangesNow()
                if (!ok) return@launch
            }
            val latestSan = repository.sanList.value.firstOrNull { it.idBan == san.idBan } ?: san
            navigateAction(latestSan)
        }
    }

    fun handleClearDraftSelection() {
        if (daChotTinhTien) return
        if (selectedQuantitiesFlow.value.isEmpty()) return
        if (persistedQuantities.isNotEmpty() && !SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
            onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được phép xóa món đã ghi trong hóa đơn!")
            return
        }
        showClearAllConfirmDialog = true
    }

    fun executeClearAllDishesConfirmed() {
        if (daChotTinhTien) return
        selectedQuantitiesFlow.value = emptyMap()
        customPricesFlow.value = emptyMap()
        lastVoiceOrderedMonId = null
        showClearAllConfirmDialog = false
    }

    // ==================== CHỐT TÍNH TIỀN ====================
    val canChotTinhTienNhanh = (SessionManager.hasPermission(StaffPermission.TINH_TIEN) ||
        SessionManager.hasPermission(StaffPermission.THU_TIEN)) &&
        (!daChotTinhTien || isModified)
    var isSubmittingTinhTien by remember { mutableStateOf(false) }
    var tamTinhPreviewReceipt by remember { mutableStateOf<ReceiptData?>(null) }
    var tamTinhPreviewTargetSan by remember { mutableStateOf<SanModel?>(null) }
    var tamTinhPreviewStayOrGoCheckout by remember { mutableStateOf(false) }

    fun buildQuickOrderPreviewReceipt(san: SanModel): ReceiptData {
        val dt = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val printNow = "${dt.dayOfMonth.toString().padStart(2, '0')}/${dt.monthNumber.toString().padStart(2, '0')}/${dt.year} " +
            "${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}"
        val receiptItems = selectedQuantitiesFlow.value.entries
            .filter { it.value > 0 }
            .map { (fid, qty) ->
                val mon = menuById[fid]
                val srv = serverItemByFood[fid]
                val unitPrice = customPricesFlow.value[fid] ?: mon?.donGia ?: srv?.donGia ?: 0L
                val name = mon?.tenFood ?: srv?.tenFood ?: "Món #$fid"
                val unit = mon?.dviTinh ?: srv?.dviTinh ?: "Phần"
                ReceiptItem(
                    tenFood = name,
                    dviTinh = unit,
                    soLuong = qty,
                    donGia = unitPrice,
                    thanhTien = unitPrice * qty
                )
            }
        val tongTienMon = receiptItems.sumOf { it.thanhTien }
        val tongSauKm = (tongTienMon + tienGioServer - giamGiaKmServer).coerceAtLeast(0L)
        val conPhaiThu = (tongSauKm - daTamThuServer).coerceAtLeast(0L)
        val wifiNote = if (ShopPreferences.wifiName.isNotBlank()) {
            "Wifi: ${ShopPreferences.wifiName} - Pass: ${ShopPreferences.wifiPass}"
        } else ""
        val thoiLuong = if (soPhutChoiServer > 0L) {
            "${soPhutChoiServer / 60}h ${soPhutChoiServer % 60}m"
        } else {
            san.thoiGianDaChoi
        }
        val activeFmt = ShopPreferences.invoicePaperFormat
        return ReceiptData(
            tieuDe = "PHIẾU TẠM TÍNH",
            tenQuan = ShopPreferences.shopName.ifBlank { "QUẢN LÝ QUÁN POS" },
            diaChi = ShopPreferences.shopAddress,
            sdtHotline = ShopPreferences.shopHotline,
            tenSan = san.tenBan,
            tenKhach = if (com.kitsoft.quanlysan.ui.components.isGenericTableGuestName(san.khachDangThue, san.tenBan)) {
                "Khách lẻ"
            } else {
                san.khachDangThue
            },
            sdtKhach = san.sdtKhach,
            idBan = san.idBan,
            idHdon = san.idHdonHienTai,
            ngayIn = printNow,
            gioVao = san.tgBatDau,
            gioRa = "",
            thoiLuongChoi = thoiLuong,
            tienGio = tienGioServer,
            items = receiptItems,
            tongTienMon = tongTienMon,
            giamGia = giamGiaKmServer,
            tenKhuyenMai = if (giamGiaKmServer > 0L) tenKhuyenMaiServer else "",
            tongCong = tongSauKm,
            daTamThu = daTamThuServer,
            conPhaiThu = conPhaiThu,
            thuNgan = SessionManager.currentUser?.tenNhanVien.orEmpty(),
            hinhThucThanhToan = "Tiền mặt",
            daThuTien = false,
            ghiChu = wifiNote,
            loiChao = ShopPreferences.greeting.ifBlank { "Cảm ơn Quý khách & Hẹn gặp lại!" },
            logoPath = ShopPreferences.shopLogoPath,
            isTabularInvoiceLayout = ShopPreferences.isTabularLayoutPreferred(),
            paperFormatCode = activeFmt.code,
            maThietBi = com.kitsoft.quanlysan.data.DeviceIdentity.code
        )
    }

    fun submitAndChotTinhTien(stayOnOrGoCheckout: Boolean = false) {
        val san = selectedSan
        if (san == null) {
            onShowFlash("CHƯA CHỌN BÀN", "Vui lòng chọn ${ThemePreferences.tenDonViThuong} để tạm tính!")
            return
        }
        if (!isTableOpened) {
            notifyNeedOpenTableFirst()
            return
        }
        if (totalCount == 0 && tienGioServer <= 0L) {
            showCloseEmptyInvoiceDialog = true
            return
        }
        val zeroPriceCount = selectedQuantitiesFlow.value.keys.count { fid ->
            (customPricesFlow.value[fid] ?: menuById[fid]?.donGia ?: 0L) <= 0L
        }
        if (zeroPriceCount > 0) {
            highlightZeroPriceRows = true
            onShowFlash("⚠ MÓN CHƯA CÓ GIÁ", "Có $zeroPriceCount món chưa có đơn giá (đã tô đỏ)! Vui lòng nhập giá trước khi Tạm tính.")
            return
        }
        if (isSubmittingTinhTien) return
        isSubmittingTinhTien = true
        scope.launch {
            try {
                val ok = syncPendingInvoiceChangesNow()
                if (!ok) return@launch
                tamTinhPreviewTargetSan = san
                tamTinhPreviewStayOrGoCheckout = stayOnOrGoCheckout
                tamTinhPreviewReceipt = buildQuickOrderPreviewReceipt(san)
            } catch (e: Exception) {
                onShowFlash("LỖI TẠM TÍNH", e.message ?: "Không thể chuẩn bị phiếu tạm tính!")
            } finally {
                isSubmittingTinhTien = false
            }
        }
    }

    if (isLoadingChiTiet) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            PosCard {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                    Text("Đang đồng bộ hóa đơn...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        text = "Đang tải chi tiết món của ${selectedSan?.tenBan ?: ThemePreferences.tenDonViThuong}...",
                        fontSize = 12.sp,
                        color = PosColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 1. HEADER TỔNG QUAN BÀN CHỌN (DUY NHẤT 1 VỊ TRÍ HIỂN THỊ THÔNG TIN BÀN — TUÂN THỦ AGENTS.MD RULE 1)
        TableOrderOverviewHeader(
            selectedSan = selectedSan,
            menuList = menuList,
            daChotTinhTien = daChotTinhTien,
            soPhutChoiServer = soPhutChoiServer,
            tenMonTinhGioServer = tenMonTinhGioServer,
            tenKhuyenMaiServer = tenKhuyenMaiServer,
            isAutoSaveMode = isAutoSaveMode,
            isAutoSaving = isAutoSaving,
            columnCount = columnCount,
            allowPickTable = targetSan == null,
            onBack = if (onDismiss != null) ({ handleBackNavigation() }) else null,
            onToggleTableDropdown = { showSanDropdown = !showSanDropdown },
            onSelectColumnCount = { cols ->
                columnCount = cols
                AppConfig.saveQuickOrderColumns(cols, isProMode)
            },
            onCreateDish = { showDialogThemMon = true },
            onRefresh = { refreshAllData() }
        )

        if (showSanDropdown && targetSan == null) {
            PosCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                val sanPickerGridState = rememberLazyGridState()
                LazyVerticalGrid(
                    state = sanPickerGridState,
                    columns = GridCells.Fixed(if (windowInfo.isPhone) 3 else 5),
                    modifier = Modifier
                        .heightIn(max = 170.dp)
                        .padding(8.dp)
                        .smartphoneVerticalDrag(sanPickerGridState),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(sanList, key = { it.idBan }) { san ->
                        val isSel = san.idBan == selectedSan?.idBan
                        val active = san.tinhTrang == TinhTrangSan.DANG_THUE
                        Surface(
                            onClick = {
                                selectedSanId = san.idBan
                                showSanDropdown = false
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                isSel -> MaterialTheme.colorScheme.primary
                                active -> PosColors.EmeraldBg
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = san.tenBan,
                                    fontSize = 11.5.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (active) "Đang mở" else "Trống",
                                    fontSize = 10.sp,
                                    color = if (isSel) Color.White.copy(alpha = 0.85f) else PosColors.TextMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Thanh trạng thái Micro thu âm gọi món (chỉ hiện khi đang nghe hoặc có kết quả giọng nói)
        if (useVoiceInput && (voiceState.isListening || voiceStatusBanner.isNotBlank() || !voiceState.errorMessage.isNullOrBlank())) {
            Surface(
                color = if (voiceState.isListening) PosColors.RoseBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, if (voiceState.isListening) PosColors.Rose.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (voiceState.isListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                        contentDescription = null,
                        tint = if (voiceState.isListening) PosColors.Rose else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = when {
                            !voiceState.errorMessage.isNullOrBlank() -> "⚠️ ${voiceState.errorMessage}"
                            voiceState.partialTranscript.isNotBlank() -> "🗣️ \"${voiceState.partialTranscript}...\""
                            voiceStatusBanner.isNotBlank() -> voiceStatusBanner
                            else -> "Đang nghe — đọc tên món & số lượng..."
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (voiceState.isListening) PosColors.Rose else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (voiceState.isListening) {
                        Surface(
                            onClick = { VoiceOrderPlatform.stopContinuousListening() },
                            shape = RoundedCornerShape(8.dp),
                            color = PosColors.Rose
                        ) {
                            Text(
                                text = "Dừng",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { voiceStatusBanner = "" },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Ẩn", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }

        // 2. BỐ CỤC DANH SÁCH 2 BÊN: TRÁI (DANH SÁCH MÓN) | PHẢI (DANH SÁCH MÓN CHỌN)
        if (isDesktopSplit) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // BÊN TRÁI: DANH SÁCH MÓN
                PosCard(
                    modifier = Modifier
                        .weight(1.22f)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SearchAndCategoryBar(
                            searchKey = searchKey,
                            onSearchChange = { searchKey = it },
                            selectedCategory = selectedCategory,
                            onSelectCategory = { selectedCategory = it },
                            totalFilteredCount = filteredMenu.size,
                            onScanBarcode = onScanBarcode,
                            isVoiceListening = voiceState.isListening,
                            onToggleVoice = if (useVoiceInput) onToggleVoice else null
                        )

                        DishCatalogArea(
                            filteredMenu = filteredMenu,
                            selectedQuantities = selectedQuantities,
                            customPrices = customPrices,
                            savedFoodIds = if (daChotTinhTien) serverItemByFood.keys else emptySet(),
                            columnCount = columnCount,
                            searchKey = searchKey,
                            isOrderLocked = isOrderLocked,
                            onBlockedNotOpened = { notifyNeedOpenTableFirst() },
                            onUpdateQuantity = { id, d -> updateQuantity(id, d, autoPromptZeroPrice = d > 0) },
                            onEditPrice = { mon -> editingPriceMon = mon },
                            onCancelSaved = { idFood ->
                                serverItemByFood[idFood]?.let {
                                    cancellingDefaultQty = it.soLuong
                                    cancellingSavedItem = it
                                }
                            },
                            onCreateDish = { showDialogThemMon = true },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }

                // BÊN PHẢI: DANH SÁCH MÓN CHỌN (TRỰC TIẾP TRONG HÓA ĐƠN BÀN — KHÔNG LẶP LẠI THÔNG TIN HEADER)
                PosCard(
                    modifier = Modifier
                        .weight(if (windowInfo.widthDp >= 1160.dp) 0.80f else 0.88f)
                        .widthIn(min = 320.dp, max = 500.dp)
                        .fillMaxHeight()
                ) {
                    SelectedOrderListPanel(
                        isTableOpened = selectedSan == null || isTableOpened,
                        canOpenTable = canOpenTable,
                        isOpeningTable = isOpeningTable,
                        onOpenTable = { handleMoBanBatDau() },
                        selectedQuantities = selectedQuantities,
                        customPrices = customPrices,
                        menuById = menuById,
                        serverItemByFood = serverItemByFood,
                        promoLines = promoLines,
                        totalCount = totalCount,
                        totalMoney = totalMoney,
                        tienGioServer = tienGioServer,
                        selectedKmIds = selectedKmIds,
                        tenKhuyenMaiServer = tenKhuyenMaiServer,
                        giamGiaKmServer = giamGiaKmServer,
                        isApplyingPromo = isApplyingPromo,
                        daTamThuServer = daTamThuServer,
                        canTamThu = canTamThu,
                        netEstimatedInvoice = netEstimatedInvoice,
                        daChotTinhTien = daChotTinhTien,
                        highlightZeroPriceRows = highlightZeroPriceRows,
                        isAutoSaveMode = isAutoSaveMode,
                        isModified = isModified,
                        hasExistingOrders = hasExistingOrders,
                        canChotTinhTienNhanh = canChotTinhTienNhanh,
                        isSubmittingTinhTien = isSubmittingTinhTien,
                        canOpenCheckout = onOpenThanhToan != null,
                        canCloseEmptyTable = selectedSan != null &&
                            selectedSan.tinhTrang == TinhTrangSan.DANG_THUE &&
                            totalCount == 0 &&
                            tienGioServer <= 0L &&
                            daTamThuServer <= 0L,
                        onClearAll = { handleClearDraftSelection() },
                        onUpdateQuantity = { id, d -> updateQuantity(id, d) },
                        onRemoveLine = { idFood, qty ->
                            if (daChotTinhTien) {
                                serverItemByFood[idFood]?.let {
                                    cancellingDefaultQty = it.soLuong
                                    cancellingSavedItem = it
                                }
                            } else {
                                updateQuantity(idFood, -qty)
                            }
                        },
                        onEditPrice = { mon -> editingPriceMon = mon },
                        onOpenPromoPicker = { showPromoPickerDialog = true },
                        onClearPromo = { handleSelectPromos(emptyList()) },
                        onOpenTamThu = { showTamThuDialog = true },
                        onChotTinhTien = { submitAndChotTinhTien(stayOnOrGoCheckout = false) },
                        onOpenCheckout = { handleOpenCheckoutScreen() },
                        onCloseEmptyTable = { showCloseEmptyInvoiceDialog = true }
                    )
                }
            }
        } else {
            // ĐIỆN THOẠI / MÀN HÌNH HẸP: DANH SÁCH MÓN + THANH ĐÁY MỞ NHANH MÓN ĐÃ CHỌN & THANH TOÁN
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchAndCategoryBar(
                    searchKey = searchKey,
                    onSearchChange = { searchKey = it },
                    selectedCategory = selectedCategory,
                    onSelectCategory = { selectedCategory = it },
                    totalFilteredCount = filteredMenu.size,
                    onScanBarcode = onScanBarcode,
                    isVoiceListening = voiceState.isListening,
                    onToggleVoice = if (useVoiceInput) onToggleVoice else null
                )

                DishCatalogArea(
                    filteredMenu = filteredMenu,
                    selectedQuantities = selectedQuantities,
                    customPrices = customPrices,
                    savedFoodIds = if (daChotTinhTien) serverItemByFood.keys else emptySet(),
                    columnCount = columnCount,
                    searchKey = searchKey,
                    isOrderLocked = isOrderLocked,
                    onBlockedNotOpened = { notifyNeedOpenTableFirst() },
                    onUpdateQuantity = { id, d -> updateQuantity(id, d, autoPromptZeroPrice = d > 0) },
                    onEditPrice = { mon -> editingPriceMon = mon },
                    onCancelSaved = { idFood ->
                        serverItemByFood[idFood]?.let {
                            cancellingDefaultQty = it.soLuong
                            cancellingSavedItem = it
                        }
                    },
                    onCreateDish = { showDialogThemMon = true },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 0.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = if (windowInfo.isFoldableCover) 9.dp else 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showMobileSelectedSheet = true }
                                .padding(vertical = 2.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (totalCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.size(if (windowInfo.isFoldableCover) 32.dp else 36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "$totalCount",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (totalCount > 0) Color.White else PosColors.TextMuted,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        selectedSan != null && !isTableOpened -> "Chưa mở ${ThemePreferences.tenDonViThuong}"
                                        totalCount > 0 || tienGioServer > 0L -> formatMoney(netEstimatedInvoice)
                                        else -> "Chưa chọn món"
                                    },
                                    fontSize = if (windowInfo.isFoldableCover) 14.5.sp else 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isTableOpened && (totalCount > 0 || tienGioServer > 0L)) PosColors.Rose else PosColors.TextMuted,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        selectedSan != null && !isTableOpened -> "Bấm 'Mở ${ThemePreferences.tenDonViThuong}' để bắt đầu tính giờ"
                                        (giamGiaKmServer > 0L || selectedKmIds.isNotEmpty()) && daTamThuServer > 0L -> {
                                            val kmName = tenKhuyenMaiServer.ifBlank { "KM" }
                                            "🎁 $kmName • Cọc -${formatMoney(daTamThuServer)}"
                                        }
                                        giamGiaKmServer > 0L || selectedKmIds.isNotEmpty() -> {
                                            val kmName = tenKhuyenMaiServer.ifBlank {
                                                selectedKmIds.mapNotNull { id -> khuyenMaiList.firstOrNull { it.idKm == id }?.tenKm }.joinToString(" + ").ifBlank { "Khuyến mãi" }
                                            }
                                            "🎁 $kmName (-${formatMoney(giamGiaKmServer)})"
                                        }
                                        daTamThuServer > 0L -> "💵 Đã đặt cọc -${formatMoney(daTamThuServer)}"
                                        totalCount > 0 -> "Chạm xem danh sách món chọn"
                                        else -> "Chạm món để thêm vào đơn"
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = if (giamGiaKmServer > 0L || selectedKmIds.isNotEmpty() || daTamThuServer > 0L) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        giamGiaKmServer > 0L || selectedKmIds.isNotEmpty() -> PosColors.Amber
                                        daTamThuServer > 0L -> PosColors.EmeraldDark
                                        else -> PosColors.TextSecondary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (selectedSan != null && !isTableOpened) {
                                Button(
                                    onClick = { handleMoBanBatDau() },
                                    enabled = canOpenTable && !isOpeningTable,
                                    shape = RoundedCornerShape(11.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = PosColors.Navy,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                    modifier = Modifier.height(42.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (isOpeningTable) "Đang mở..." else "Mở ${ThemePreferences.tenDonViThuong}",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            } else {
                                if (totalCount > 0 || tienGioServer > 0L) {
                                    val hasPromo = selectedKmIds.isNotEmpty() || giamGiaKmServer > 0L
                                    Surface(
                                        onClick = { if (!isApplyingPromo) showPromoPickerDialog = true },
                                        shape = RoundedCornerShape(11.dp),
                                        color = if (hasPromo) PosColors.AmberBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (hasPromo) PosColors.Amber else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            if (isApplyingPromo) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PosColors.Amber)
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.CardGiftcard,
                                                    contentDescription = "Chọn khuyến mãi",
                                                    tint = if (hasPromo) PosColors.Amber else MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                if (canTamThu && isTableOpened) {
                                    val hasDeposit = daTamThuServer > 0L
                                    Surface(
                                        onClick = { showTamThuDialog = true },
                                        shape = RoundedCornerShape(11.dp),
                                        color = if (hasDeposit) PosColors.EmeraldBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (hasDeposit) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.AccountBalanceWallet,
                                                contentDescription = "Đặt cọc / Tạm thu",
                                                tint = if (hasDeposit) PosColors.EmeraldDark else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                if (totalCount == 0 && tienGioServer <= 0L && daTamThuServer <= 0L && selectedSan?.tinhTrang == TinhTrangSan.DANG_THUE) {
                                    OutlinedButton(
                                        onClick = { showCloseEmptyInvoiceDialog = true },
                                        shape = RoundedCornerShape(11.dp),
                                        border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.55f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier.height(42.dp)
                                    ) {
                                        Text(
                                            text = "Đóng trống",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PosColors.Rose,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                } else if (!daChotTinhTien && canChotTinhTienNhanh) {
                                    Button(
                                        onClick = { submitAndChotTinhTien(stayOnOrGoCheckout = false) },
                                        enabled = !isSubmittingTinhTien && (totalCount > 0 || tienGioServer > 0L),
                                        shape = RoundedCornerShape(11.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Navy),
                                        contentPadding = PaddingValues(horizontal = 14.dp),
                                        modifier = Modifier.height(42.dp)
                                    ) {
                                        Text(
                                            text = if (isSubmittingTinhTien) "Đang tính..." else "Tạm tính",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                } else if (onOpenThanhToan != null) {
                                    Button(
                                        onClick = { handleOpenCheckoutScreen() },
                                        shape = RoundedCornerShape(11.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (daChotTinhTien) PosColors.Crimson else PosColors.Navy
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp),
                                        modifier = Modifier.height(42.dp)
                                    ) {
                                        Text(
                                            text = if (daChotTinhTien) "Thu tiền" else "Tạm tính",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Hộp thoại xem & chỉnh Danh sách món chọn trên Điện thoại hẹp (tuân thủ giới hạn <= 95% chiều cao màn hình)
    if (showMobileSelectedSheet && !isDesktopSplit) {
        Dialog(
            onDismissRequest = { showMobileSelectedSheet = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showMobileSelectedSheet = false },
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = windowInfo.heightDp * 0.88f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                    SelectedOrderListPanel(
                        isTableOpened = selectedSan == null || isTableOpened,
                        canOpenTable = canOpenTable,
                        isOpeningTable = isOpeningTable,
                        onOpenTable = { handleMoBanBatDau() },
                        selectedQuantities = selectedQuantities,
                        customPrices = customPrices,
                        menuById = menuById,
                        serverItemByFood = serverItemByFood,
                        promoLines = promoLines,
                        totalCount = totalCount,
                        totalMoney = totalMoney,
                        tienGioServer = tienGioServer,
                        selectedKmIds = selectedKmIds,
                        tenKhuyenMaiServer = tenKhuyenMaiServer,
                        giamGiaKmServer = giamGiaKmServer,
                        isApplyingPromo = isApplyingPromo,
                        daTamThuServer = daTamThuServer,
                        canTamThu = canTamThu,
                        netEstimatedInvoice = netEstimatedInvoice,
                        daChotTinhTien = daChotTinhTien,
                        highlightZeroPriceRows = highlightZeroPriceRows,
                        isAutoSaveMode = isAutoSaveMode,
                        isModified = isModified,
                        hasExistingOrders = hasExistingOrders,
                        canChotTinhTienNhanh = canChotTinhTienNhanh,
                        isSubmittingTinhTien = isSubmittingTinhTien,
                        canOpenCheckout = onOpenThanhToan != null,
                        canCloseEmptyTable = selectedSan != null &&
                            selectedSan.tinhTrang == TinhTrangSan.DANG_THUE &&
                            totalCount == 0 &&
                            tienGioServer <= 0L &&
                            daTamThuServer <= 0L,
                        onClearAll = { handleClearDraftSelection() },
                        onUpdateQuantity = { id, d -> updateQuantity(id, d) },
                        onRemoveLine = { idFood, qty ->
                            if (daChotTinhTien) {
                                serverItemByFood[idFood]?.let {
                                    cancellingDefaultQty = it.soLuong
                                    cancellingSavedItem = it
                                }
                            } else {
                                updateQuantity(idFood, -qty)
                            }
                        },
                        onEditPrice = { mon -> editingPriceMon = mon },
                        onOpenPromoPicker = { showPromoPickerDialog = true },
                        onClearPromo = { handleSelectPromos(emptyList()) },
                        onOpenTamThu = { showTamThuDialog = true },
                        onChotTinhTien = {
                            submitAndChotTinhTien(stayOnOrGoCheckout = false)
                        },
                        onOpenCheckout = {
                            showMobileSelectedSheet = false
                            handleOpenCheckoutScreen()
                        },
                        onCloseEmptyTable = {
                            showMobileSelectedSheet = false
                            showCloseEmptyInvoiceDialog = true
                        },
                        onClosePanel = { showMobileSelectedSheet = false }
                    )
                }
            }
        }
    }

    if (showMoBanSheetForSan != null) {
        val targetMo = showMoBanSheetForSan!!
        BottomSheetMoSan(
            san = targetMo,
            menuList = menuList,
            onDismiss = { showMoBanSheetForSan = null },
            onConfirmMoSan = { _, tenKhach, sdt, gioVao ->
                showMoBanSheetForSan = null
                executeMoBanNow(targetMo, tenKhach, sdt, gioVao)
            }
        )
    }

    if (showCloseEmptyInvoiceDialog && selectedSan != null) {
        val targetCloseSan = selectedSan
        EmptyInvoiceCloseDialog(
            targetName = targetCloseSan.tenBan,
            isBusy = isSubmittingTinhTien,
            onDismiss = { showCloseEmptyInvoiceDialog = false },
            onConfirmClose = {
                showCloseEmptyInvoiceDialog = false
                isSubmittingTinhTien = true
                scope.launch {
                    try {
                        val res = repository.huyMoSan(targetCloseSan.idBan)
                        if (res.isSuccess) {
                            selectedQuantitiesFlow.value = emptyMap()
                            customPricesFlow.value = emptyMap()
                            persistedQuantities = emptyMap()
                            persistedPrices = emptyMap()
                            onShowFlash("ĐÃ ĐÓNG HÓA ĐƠN", "Đã đóng '${targetCloseSan.tenBan}' (không đưa vào doanh thu).")
                            onDismiss?.invoke()
                        } else {
                            onShowFlash("KHÔNG THỂ ĐÓNG", res.exceptionOrNull()?.message ?: "Có lỗi xảy ra!")
                        }
                    } finally {
                        isSubmittingTinhTien = false
                    }
                }
            }
        )
    }

    if (showDialogThemMon) {
        DialogThemMonDichVu(
            repository = repository,
            onDismissRequest = { showDialogThemMon = false },
            onMonCreated = { tenMon ->
                onShowFlash("ĐÃ THÊM MÓN MỚI", "Món '$tenMon' đã được tạo thành công!")
                scope.launch { repository.refreshMenu() }
            }
        )
    }

    if (editingPriceMon != null) {
        val target = editingPriceMon!!
        val qty = selectedQuantitiesFlow.value[target.idFood] ?: 1
        val currentGia = customPricesFlow.value[target.idFood] ?: target.donGia
        val isSettingFixedPrice = !target.isGiaDong
        DialogSuaGiaMon(
            tenFood = target.tenFood,
            dviTinh = target.dviTinh,
            soLuong = qty.toDouble(),
            currentDonGia = currentGia,
            defaultDonGia = target.donGia,
            isFixedCatalogPrice = isSettingFixedPrice,
            editingFoodId = target.idFood,
            catalogCandidates = menuList,
            onMapToCatalogMon = { selectedMon ->
                editingPriceMon = null
                val learnRes = com.kitsoft.quanlysan.voice.VoiceDictionaryManager.upsertPhraseCorrection(
                    wrongPhrase = target.tenFood,
                    correctPhrase = selectedMon.tenFood
                )
                selectedQuantitiesFlow.update { curr ->
                    val next = curr.toMutableMap()
                    val movedQty = (next.remove(target.idFood) ?: qty).coerceAtLeast(1)
                    next[selectedMon.idFood] = (next[selectedMon.idFood] ?: 0) + movedQty
                    next
                }
                customPricesFlow.update { curr ->
                    val next = curr.toMutableMap()
                    next.remove(target.idFood)
                    if (selectedMon.isGiaDong && !next.containsKey(selectedMon.idFood)) {
                        next[selectedMon.idFood] = selectedMon.donGia
                    }
                    next
                }
                scope.launch {
                    if (isAutoSaveMode) {
                        syncPendingInvoiceChangesNow()
                    }
                    if (target.donGia == 0L && !target.isGiaDong && target.idFood != selectedMon.idFood && canManageCatalog) {
                        repository.xoaMonDichVu(target.idFood)
                    }
                }
                onShowFlash(
                    if (learnRes?.syncedToDevRepoJson == true) "🧠 ĐÃ HỌC & GHI FILE JSON DỰ ÁN" else "🧠 ĐÃ GÁN MÓN & HỌC TỪ ĐIỂN",
                    "\"${target.tenFood}\" ➔ ${selectedMon.tenFood} (${formatMoney(selectedMon.donGia)})"
                )
            },
            onReportWrongRecognition = if ((target.donGia == 0L || currentGia == 0L) && !target.isGiaDong) {
                {
                    editingPriceMon = null
                    val wrongName = target.tenFood
                    val wrongId = target.idFood
                    val rejectRes = com.kitsoft.quanlysan.voice.VoiceDictionaryManager.addRejectedPhrase(wrongName)

                    selectedQuantitiesFlow.update { it - wrongId }
                    customPricesFlow.update { it - wrongId }

                    scope.launch {
                        if (isAutoSaveMode) {
                            syncPendingInvoiceChangesNow()
                        } else {
                            val san = selectedSan
                            val savedCt = serverChiTietMon.firstOrNull { !it.isKhuyenMaiLine && it.idFood == wrongId }
                            if (san != null && savedCt != null) {
                                repository.xoaMon(
                                    idHdCt = savedCt.idHdct,
                                    idHdon = savedCt.idHdon,
                                    idBan = san.idBan,
                                    idFood = wrongId
                                )
                                serverChiTietMon = serverChiTietMon.filterNot { it.idFood == wrongId }
                                initialQuantities = initialQuantities - wrongId
                                initialPrices = initialPrices - wrongId
                            }
                        }
                        if (wrongId > 0L && canManageCatalog) {
                            repository.xoaMonDichVu(wrongId)
                        }
                        onShowFlash(
                            if (rejectRes?.syncedToDevRepoJson == true) "🚫 ĐÃ CHẶN VÀO JSON & XÓA MÓN" else "🚫 ĐÃ BÁO SAI & XÓA MÓN",
                            "Đã xóa \"$wrongName\" khỏi đơn + Thực đơn và đưa vào nhóm từ sai"
                        )
                    }
                }
            } else null,
            onDismiss = { editingPriceMon = null },
            onConfirm = { newGia ->
                editingPriceMon = null
                if (newGia > 0L && canManageCatalog && isSettingFixedPrice) {
                    customPricesFlow.update { it + (target.idFood to newGia) }
                    scope.launch {
                        repository.suaMonDichVu(
                            idFood = target.idFood,
                            maFood = target.maFood,
                            tenFood = target.tenFood,
                            dviTinh = target.dviTinh,
                            donGia = newGia,
                            loai = target.loai,
                            ghiChu = target.ghiChu,
                            khungGio = target.khungGio == 1,
                            giaVon = target.giaVon,
                            slToiThieu = target.slToiThieu,
                            tenNcc = target.tenNcc,
                            quanLyTon = target.quanLyTon,
                            giaDong = target.isGiaDong,
                            hinhAnh = target.hinhAnh
                        ).onSuccess {
                            if (isAutoSaveMode) {
                                syncPendingInvoiceChangesNow()
                            } else {
                                customPricesFlow.update { it - target.idFood }
                            }
                            onShowFlash(
                                if (isSettingFixedPrice) "ĐÃ CẬP NHẬT GIÁ MÓN" else "ĐÃ CẬP NHẬT GIÁ",
                                "${target.tenFood}: ${formatMoney(newGia)}"
                            )
                        }
                    }
                } else {
                    customPricesFlow.update { it + (target.idFood to newGia) }
                }
            }
        )
    }

    if (cancellingSavedItem != null) {
        val targetCt = cancellingSavedItem!!
        val sanId = selectedSan?.idBan ?: 0L
        DialogHuyMon(
            tenFood = targetCt.tenFood,
            dviTinh = targetCt.dviTinh,
            soLuong = targetCt.soLuong,
            thanhTien = targetCt.thanhTien,
            defaultCancelQty = cancellingDefaultQty,
            isSubmitting = isCancellingSaved,
            onDismiss = { cancellingSavedItem = null },
            onConfirm = { lyDo, soLuongHuy ->
                isCancellingSaved = true
                scope.launch {
                    val res = repository.huyMon(
                        idHdCt = targetCt.idHdct,
                        idHdon = if (targetCt.idHdon > 0L) targetCt.idHdon else (selectedSan?.idHdonHienTai ?: 0L),
                        idBan = sanId,
                        idFood = targetCt.idFood,
                        lyDoHuy = lyDo,
                        soLuongHuy = soLuongHuy,
                        tenFood = targetCt.tenFood,
                        dviTinh = targetCt.dviTinh,
                        donGia = targetCt.donGia,
                        soLuong = targetCt.soLuong,
                        tenBan = selectedSan?.tenBan.orEmpty()
                    )
                    isCancellingSaved = false
                    res.onSuccess {
                        cancellingSavedItem = null
                        onShowFlash("ĐÃ HỦY MÓN", "Đã hủy '${targetCt.tenFood}' (Lý do: $lyDo) và lưu vào Thống kê Hủy món!")
                        refreshAllData()
                    }.onFailure { err ->
                        cancellingSavedItem = null
                        onShowFlash("KHÔNG THỂ HỦY", err.message ?: "Lỗi hủy món!")
                    }
                }
            }
        )
    }

    if (showPromoPickerDialog) {
        val subtotalBeforePromo = (totalMoney + tienGioServer).coerceAtLeast(0L)
        val previewItemsForPromo = remember(selectedQuantities, customPrices, menuById, serverItemByFood) {
            selectedQuantities.entries
                .filter { it.value > 0 }
                .mapNotNull { (idFood, qty) ->
                    val mon = menuById[idFood]
                    val srv = serverItemByFood[idFood]
                    val unitPrice = customPrices[idFood] ?: mon?.donGia ?: srv?.donGia ?: 0L
                    val resolvedMon = mon?.copy(donGia = unitPrice) ?: srv?.let {
                        D_FOOD_MON(
                            idFood = it.idFood,
                            tenFood = it.tenFood,
                            dviTinh = it.dviTinh,
                            donGia = unitPrice
                        )
                    }
                    resolvedMon?.let { it to qty }
                }
        }
        com.kitsoft.quanlysan.ui.components.KhuyenMaiPickerDialog(
            activePromos = activePromos,
            selectedKmIds = selectedKmIds,
            subtotalBeforePromo = subtotalBeforePromo,
            repository = repository,
            menuList = menuList,
            previewDiscountForPromo = { km -> km.tinhTienGiam(previewItemsForPromo, subtotalBeforePromo) },
            previewStacked = { promos ->
                com.kitsoft.quanlysan.model.computeStackedPromosFromMonChon(
                    selectedPromos = promos,
                    items = previewItemsForPromo,
                    tongTruocGiam = subtotalBeforePromo
                )
            },
            onSelectPromos = { ids ->
                showPromoPickerDialog = false
                handleSelectPromos(ids)
            },
            onDismiss = { showPromoPickerDialog = false }
        )
    }

    if (tamTinhPreviewReceipt != null) {
        val previewRec = tamTinhPreviewReceipt!!
        val targetSanForConfirm = tamTinhPreviewTargetSan ?: selectedSan
        val initialTamTinhCopies = if (ShopPreferences.usePrinter) ShopPreferences.printCopiesTinhTien else 0
        DialogInPhieuPos58(
            receipt = previewRec,
            initialCopies = initialTamTinhCopies,
            isTamTinhConfirmMode = true,
            hostAutoPrintsOnConfirm = true,
            onConfirmTamTinh = { selectedCopies, printOnHost ->
                val san = targetSanForConfirm
                    ?: return@DialogInPhieuPos58 Result.failure(Exception("Không xác định được bàn cần tạm tính!"))
                val chotRes = repository.chotTinhTien(
                    idBan = san.idBan,
                    printCopiesOverride = selectedCopies,
                    skipHostAutoPrint = !printOnHost || selectedCopies <= 0
                )
                chotRes.map {
                    daChotTinhTien = true
                    val displayRemaining = if (previewRec.daTamThu > 0L) previewRec.conPhaiThu else previewRec.tongCong
                    val depositSuffix = if (previewRec.daTamThu > 0L) " (đã trừ cọc ${formatMoney(previewRec.daTamThu)})" else ""
                    onShowFlash(
                        "ĐÃ TẠM TÍNH",
                        "${san.tenBan}: ${formatMoney(displayRemaining)}$depositSuffix • Tiếp theo bấm 'Thu tiền' (Bước 2)"
                    )
                    previewRec
                }
            },
            onPrintSuccess = {
                val san = targetSanForConfirm
                if (tamTinhPreviewStayOrGoCheckout && san != null && onOpenThanhToan != null) {
                    val latestSan = repository.sanList.value.firstOrNull { it.idBan == san.idBan } ?: san
                    onOpenThanhToan(latestSan)
                }
            },
            onDismissRequest = {
                tamTinhPreviewReceipt = null
                tamTinhPreviewTargetSan = null
                tamTinhPreviewStayOrGoCheckout = false
            }
        )
    }

    if (showTamThuDialog && selectedSan != null && isTableOpened) {
        val targetBan = selectedSan
        val grossAfterPromo = (totalMoney + tienGioServer - giamGiaKmServer).coerceAtLeast(0L)
        val isHourlyQuickOrder = targetBan.donGiaGio > 0L || targetBan.resolveMonMacDinh(menuList)?.isTinhGio == true
        QuickOrderTamThuDialog(
            tenBan = targetBan.tenBan,
            grossTotal = grossAfterPromo,
            daTamThuHienTai = daTamThuServer,
            danhSachTamThu = danhSachTamThuServer,
            isHourlyTable = isHourlyQuickOrder,
            onDismiss = { showTamThuDialog = false },
            onConfirmTamThu = { soTien, hinhThuc, ghiChu ->
                if (isAutoSaveMode) {
                    syncPendingInvoiceChangesNow()
                }
                val res = repository.tamThu(
                    idBan = targetBan.idBan,
                    soTien = soTien,
                    hinhThuc = hinhThuc,
                    ghiChu = ghiChu.trim().ifBlank { "Đặt cọc / Tạm thu tại ${targetBan.tenBan}" }
                )
                res.onSuccess { pt ->
                    repository.getChiTietSan(targetBan.idBan).onSuccess { detail ->
                        daTamThuServer = detail.daTamThu
                        danhSachTamThuServer = detail.danhSachTamThu
                        tienGioServer = detail.tienGio
                        soPhutChoiServer = detail.soPhutChoi
                        daChotTinhTien = detail.daChotTinhTien == 1
                        serverChiTietMon = detail.chiTietMon
                    }.onFailure {
                        daTamThuServer += pt.soTien
                    }
                    val newRemaining = (grossAfterPromo - daTamThuServer).coerceAtLeast(0L)
                    showTamThuDialog = false
                    onShowFlash(
                        "ĐÃ GHI NHẬN ĐẶT CỌC",
                        "${targetBan.tenBan}: +${formatMoney(pt.soTien)} (Tổng cọc: ${formatMoney(daTamThuServer)} • Còn tạm tính: ${formatMoney(newRemaining)})"
                    )
                }
                res
            }
        )
    }

    if (showClearAllConfirmDialog) {
        val targetName = selectedSan?.tenBan ?: "đơn hiện tại"
        AlertDialog(
            onDismissRequest = { showClearAllConfirmDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = null,
                    tint = PosColors.Rose,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = "Xóa tất cả món đã chọn?",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
            },
            text = {
                Text(
                    text = "Bạn có chắc chắn muốn xóa toàn bộ $totalCount phần món (${formatMoney(totalMoney)}) khỏi $targetName? Thao tác này sẽ cập nhật trực tiếp vào hóa đơn.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = { executeClearAllDishesConfirmed() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PosColors.Rose,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Text("Xóa tất cả", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showClearAllConfirmDialog = false },
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Text("Hủy", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (showNeedOpenTableWarningDialog) {
        val unitLabel = ThemePreferences.tenDonViThuong
        val targetName = selectedSan?.tenBan
        PosAlertDialog(
            title = "Chưa mở $unitLabel!",
            subtitle = targetName,
            icon = Icons.Default.Lock,
            accentColor = PosColors.Amber,
            size = PosDialogSize.COMPACT,
            message = if (targetName != null) {
                "Bạn chưa mở $targetName (chưa tạo hóa đơn) nên không thể chọn món. Vui lòng mở $unitLabel trước để bắt đầu tính giờ & gọi món."
            } else {
                "Chưa chọn và mở $unitLabel (chưa tạo hóa đơn) nên không thể chọn món!"
            },
            note = if (selectedSan != null && !canOpenTable) {
                "Tài khoản của bạn không có quyền mở $unitLabel."
            } else null,
            confirmText = if (selectedSan != null && canOpenTable) {
                if (isOpeningTable) "Đang mở..." else "Mở $unitLabel ngay"
            } else null,
            confirmIcon = Icons.Default.PlayArrow,
            confirmEnabled = !isOpeningTable,
            dismissText = "Đóng",
            isBusy = isOpeningTable,
            listener = object : PosDialogListener {
                override fun onConfirm() {
                    showNeedOpenTableWarningDialog = false
                    handleMoBanBatDau()
                }
                override fun onDismiss() {
                    showNeedOpenTableWarningDialog = false
                }
            }
        )
    }
}

// =============================================================================
// HEADER TỔNG QUAN BÀN CHỌN (HIỂN THỊ TRỌN VẸN & DUY NHẤT THÔNG TIN BÀN)
// =============================================================================

@Composable
private fun TableOrderOverviewHeader(
    selectedSan: SanModel?,
    menuList: List<D_FOOD_MON>,
    daChotTinhTien: Boolean,
    soPhutChoiServer: Long,
    tenMonTinhGioServer: String,
    tenKhuyenMaiServer: String,
    isAutoSaveMode: Boolean,
    isAutoSaving: Boolean,
    columnCount: Int,
    allowPickTable: Boolean,
    onBack: (() -> Unit)?,
    onToggleTableDropdown: () -> Unit,
    onSelectColumnCount: (Int) -> Unit,
    onCreateDish: () -> Unit,
    onRefresh: () -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val isUltraCompact = windowInfo.isFoldableCover

    val isDangMo = selectedSan?.tinhTrang == TinhTrangSan.DANG_THUE
    val defaultMon = remember(selectedSan, menuList) { selectedSan?.resolveMonMacDinh(menuList) }
    val isHourlyTable = defaultMon?.isTinhGio == true || (selectedSan?.donGiaGio ?: 0L) > 0L
    val effGiaGio = if (defaultMon?.isTinhGio == true) defaultMon.donGiaGioHienTai() else (selectedSan?.donGiaGio ?: 0L)

    val statusText = when {
        selectedSan == null -> "CHƯA CHỌN"
        daChotTinhTien -> "CHỜ THU TIỀN"
        selectedSan.isMangVe == 1 && isDangMo -> "MANG VỀ"
        isDangMo && isHourlyTable -> "ĐANG CHƠI"
        isDangMo -> "ĐANG PHỤC VỤ"
        selectedSan.tinhTrang == TinhTrangSan.DAT_TRUOC -> "ĐẶT TRƯỚC"
        else -> "ĐANG TRỐNG"
    }
    val statusColor = when {
        daChotTinhTien -> PosColors.Orange
        isDangMo -> PosColors.Emerald
        selectedSan?.tinhTrang == TinhTrangSan.DAT_TRUOC -> PosColors.Amber
        else -> PosColors.Slate
    }

    val overviewSubtitle = remember(selectedSan, soPhutChoiServer, tenMonTinhGioServer, tenKhuyenMaiServer, isHourlyTable, effGiaGio) {
        if (selectedSan == null) {
            "Chọn ${ThemePreferences.tenDonViThuong} để bắt đầu gọi món"
        } else {
            val parts = mutableListOf<String>()
            val zone = selectedSan.tenKvuc.trim().ifBlank { selectedSan.loaiSan.tenHienThi }
            if (zone.isNotBlank()) parts += zone

            if (isHourlyTable && effGiaGio > 0L) {
                val hourlyLabel = tenMonTinhGioServer.takeIf { it.isNotBlank() } ?: "${formatMoney(effGiaGio)}/h"
                parts += "⏱ $hourlyLabel"
            } else if (selectedSan.soCho > 1 && selectedSan.isMangVe != 1) {
                parts += "${selectedSan.soCho} chỗ"
            }

            if (selectedSan.tinhTrang == TinhTrangSan.DANG_THUE) {
                val durationLabel = when {
                    soPhutChoiServer >= 60L -> "${soPhutChoiServer / 60}h${(soPhutChoiServer % 60).let { if (it > 0) "${it}p" else "" }}"
                    soPhutChoiServer > 0L -> "${soPhutChoiServer}p"
                    selectedSan.thoiGianDaChoi.isNotBlank() -> selectedSan.thoiGianDaChoi.trim()
                    else -> ""
                }
                val timeMeta = listOf(
                    selectedSan.tgBatDau.trim().takeIf { it.isNotBlank() }?.let { "Vào $it" },
                    durationLabel.takeIf { it.isNotBlank() }
                ).filterNotNull().joinToString(" • ")
                if (timeMeta.isNotBlank()) parts += timeMeta

                val guestLabel = resolveCustomGuestText(selectedSan) ?: selectedSan.khachDangThue.trim().ifBlank { "Khách lẻ" }
                parts += "👤 $guestLabel"
            } else {
                parts += "Chưa tạo hóa đơn • Bấm 'Mở ${ThemePreferences.tenDonViThuong}' để bắt đầu"
            }

            parts.joinToString("  •  ")
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shadowElevation = 2.dp,
        tonalElevation = 0.dp,
        color = PosColors.HeaderBg
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(
                        horizontal = if (isUltraCompact) 10.dp else 14.dp,
                        vertical = if (isUltraCompact) 7.dp else 9.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(if (isUltraCompact) 32.dp else 34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Quay lại sơ đồ",
                            tint = Color.White,
                            modifier = Modifier.size(if (isUltraCompact) 17.dp else 18.dp)
                        )
                    }
                }

                // Khối Thông tin tổng quan bàn chọn trên thanh Header Vinschool Navy
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = if (selectedSan != null) "Chọn món • ${selectedSan.tenBan}" else "Chọn món nhanh",
                            color = Color.White,
                            fontSize = if (isUltraCompact) 14.5.sp else 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = when {
                                daChotTinhTien -> PosColors.Crimson
                                isDangMo -> PosColors.Emerald
                                selectedSan?.tinhTrang == TinhTrangSan.DAT_TRUOC -> PosColors.Amber
                                else -> Color.White.copy(alpha = 0.16f)
                            }
                        ) {
                            Text(
                                text = statusText,
                                fontSize = if (isUltraCompact) 9.5.sp else 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (!windowInfo.isPhone && (selectedSan?.idHdonHienTai ?: 0L) > 0L) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.White.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = "#${selectedSan!!.idHdonHienTai}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = overviewSubtitle,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = if (isUltraCompact) 10.5.sp else 11.5.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Các nút điều khiển bán trong suốt bên phải Header Navy
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (allowPickTable) {
                        Surface(
                            onClick = onToggleTableDropdown,
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Đổi ${ThemePreferences.tenDonViThuong}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }

                    if (isAutoSaveMode && isDangMo && !windowInfo.isPhone) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                        ) {
                            Text(
                                text = if (isAutoSaving) "Đang lưu..." else "Tự ghi HĐ",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF6EE7B7),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Bộ chọn kiểu hiển thị Danh sách món bên trái: DS (1 cột bảng) | 2C | 3C | 4C
                    if (!isUltraCompact) {
                        val colOptions = if (windowInfo.isPhone) listOf(1, 2, 3) else listOf(1, 2, 3, 4)
                        colOptions.forEach { cols ->
                            val sel = columnCount == cols
                            val label = if (cols == 1) "DS" else "${cols}C"
                            Surface(
                                onClick = { onSelectColumnCount(cols) },
                                shape = RoundedCornerShape(8.dp),
                                color = if (sel) Color.White else Color.White.copy(alpha = 0.10f),
                                border = BorderStroke(
                                    1.dp,
                                    if (sel) Color.White else Color.White.copy(alpha = 0.16f)
                                )
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) PosColors.Navy else Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    HeaderIconButton(
                        icon = Icons.Default.AddCircleOutline,
                        contentDescription = "Thêm món mới",
                        onClick = onCreateDish
                    )
                    HeaderIconButton(
                        icon = Icons.Default.Refresh,
                        contentDescription = "Làm mới",
                        onClick = onRefresh
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.08f))
        }
    }
}

// =============================================================================
// BÊN PHẢI: KHUNG DANH SÁCH MÓN CHỌN (TRỰC TIẾP TRONG HÓA ĐƠN)
// =============================================================================

@Composable
private fun SelectedOrderListPanel(
    isTableOpened: Boolean,
    canOpenTable: Boolean,
    isOpeningTable: Boolean,
    onOpenTable: () -> Unit,
    selectedQuantities: Map<Long, Int>,
    customPrices: Map<Long, Long>,
    menuById: Map<Long, D_FOOD_MON>,
    serverItemByFood: Map<Long, D_FOOD_HDON_CTIET>,
    promoLines: List<D_FOOD_HDON_CTIET>,
    totalCount: Int,
    totalMoney: Long,
    tienGioServer: Long,
    selectedKmIds: List<Long>,
    tenKhuyenMaiServer: String,
    giamGiaKmServer: Long,
    isApplyingPromo: Boolean,
    daTamThuServer: Long,
    canTamThu: Boolean,
    netEstimatedInvoice: Long,
    daChotTinhTien: Boolean,
    highlightZeroPriceRows: Boolean,
    isAutoSaveMode: Boolean,
    isModified: Boolean,
    hasExistingOrders: Boolean,
    canChotTinhTienNhanh: Boolean,
    isSubmittingTinhTien: Boolean,
    canOpenCheckout: Boolean,
    canCloseEmptyTable: Boolean,
    onClearAll: () -> Unit,
    onUpdateQuantity: (Long, Int) -> Unit,
    onRemoveLine: (Long, Int) -> Unit,
    onEditPrice: (D_FOOD_MON) -> Unit,
    onOpenPromoPicker: () -> Unit,
    onClearPromo: () -> Unit,
    onOpenTamThu: () -> Unit,
    onChotTinhTien: () -> Unit,
    onOpenCheckout: () -> Unit,
    onCloseEmptyTable: () -> Unit,
    onClosePanel: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Thanh tiêu đề khung bên phải chuẩn VinschoolOne Demo (không lặp lại tên bàn / khách / trạng thái đã có trên Header)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MÓN ĐÃ CHỌN ($totalCount)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                color = PosColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!daChotTinhTien && totalCount > 0) {
                    Text(
                        text = "Xóa hết",
                        fontSize = 12.sp,
                        color = PosColors.Crimson,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onClearAll() }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
                if (onClosePanel != null) {
                    IconButton(onClick = onClosePanel, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Thanh tiêu đề cột cố định chuẩn bảng dữ liệu POS (AGENTS.md Rule 4)
        if (selectedQuantities.isNotEmpty() || promoLines.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TÊN MÓN",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "SỐ LƯỢNG",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(92.dp)
                )
                Text(
                    text = "THÀNH TIỀN",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.TextSecondary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(86.dp)
                )
                Spacer(Modifier.width(26.dp))
            }
        }

        if (selectedQuantities.isEmpty() && promoLines.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(if (!isTableOpened) "🪑" else "🍽️", fontSize = 32.sp)
                    Text(
                        text = when {
                            !isTableOpened -> "${ThemePreferences.tenDonVi} đang trống — chưa tạo hóa đơn.\nBấm 'Mở ${ThemePreferences.tenDonViThuong} (Bắt đầu)' bên dưới để tính giờ & gọi món."
                            isAutoSaveMode -> "Chạm vào món ở danh sách bên trái\nđể ghi trực tiếp vào hóa đơn"
                            else -> "Chạm vào món ở danh sách bên trái\nđể thêm vào đơn"
                        },
                        fontSize = 13.sp,
                        color = PosColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val quickCartListState = rememberLazyListState()
            val cartEntries = remember(selectedQuantities) { selectedQuantities.entries.toList() }
            LazyColumn(
                state = quickCartListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .smartphoneVerticalDrag(quickCartListState),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                itemsIndexed(cartEntries, key = { _, e -> e.key }) { index, (idFood, qty) ->
                    val mon = menuById[idFood]
                    val savedCt = serverItemByFood[idFood]
                    val tenMon = mon?.tenFood ?: savedCt?.tenFood ?: "Món #$idFood"
                    val dvt = mon?.dviTinh?.ifBlank { savedCt?.dviTinh.orEmpty() } ?: savedCt?.dviTinh.orEmpty()
                    val gia = customPrices[idFood] ?: savedCt?.donGia ?: mon?.donGia ?: 0L
                    val isDynamicPrice = mon?.isGiaDong == true
                    val isFixedZeroPrice = mon != null && !mon.isGiaDong && gia == 0L
                    val canEditRowPrice = (isDynamicPrice || isFixedZeroPrice) && mon != null
                    val isMissingPriceRow = highlightZeroPriceRows && gia <= 0L
                    val rowBg = when {
                        isMissingPriceRow -> PosColors.Rose.copy(alpha = 0.12f)
                        index % 2 == 1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f)
                        else -> Color.Transparent
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .then(if (canEditRowPrice && mon != null) Modifier.clickable { onEditPrice(mon) } else Modifier),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                EntityNameText(text = tenMon, compact = true, maxLines = 2)
                                if (isFixedZeroPrice && mon != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text("0 đ", fontSize = 11.sp, color = PosColors.TextMuted, maxLines = 1, softWrap = false)
                                        Surface(
                                            onClick = { onEditPrice(mon) },
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Sửa giá", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(11.dp))
                                                Text("Sửa giá", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                } else if (isDynamicPrice && mon != null) {
                                    Surface(
                                        onClick = { onEditPrice(mon) },
                                        shape = RoundedCornerShape(6.dp),
                                        color = PosColors.Amber.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.45f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Đổi giá", tint = PosColors.Amber, modifier = Modifier.size(11.dp))
                                            Text(
                                                text = if (gia > 0L) formatMoney(gia) else "Nhập giá",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PosColors.Amber,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = if (dvt.isNotBlank()) "${formatMoney(gia)} / $dvt" else formatMoney(gia),
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            QuantityStepper(
                                qty = qty,
                                compact = true,
                                onMinus = { onUpdateQuantity(idFood, -1) },
                                onPlus = { onUpdateQuantity(idFood, +1) },
                                modifier = Modifier.width(92.dp)
                            )

                            Text(
                                text = formatMoney(gia * qty),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isMissingPriceRow) PosColors.Rose else PosColors.EmeraldDark,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(86.dp)
                            )

                            val canDeleteLine = !daChotTinhTien || SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)
                            IconButton(
                                onClick = { if (canDeleteLine) onRemoveLine(idFood, qty) },
                                enabled = canDeleteLine,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = if (daChotTinhTien) Icons.Default.Close else Icons.Default.DeleteOutline,
                                    contentDescription = if (daChotTinhTien) "Hủy món" else "Xóa món",
                                    tint = if (canDeleteLine) PosColors.Rose else PosColors.TextMuted.copy(alpha = 0.35f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                }

                // Hiển thị dòng quà tặng / khuyến mãi tự động trên hóa đơn (nếu có)
                items(promoLines, key = { "km_${it.idHdct}_${it.idFood}" }) { kmItem ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PosColors.EmeraldBg.copy(alpha = 0.35f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val kmLineLabel = kmItem.tenFood.trim().let { raw ->
                            if (raw.startsWith("🎁") || raw.startsWith("🎟") || raw.startsWith("🏷")) raw else "🎁 $raw"
                        }
                        Text(
                            text = kmLineLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.EmeraldDark,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "×${kmItem.soLuongInt} • ${formatMoney(kmItem.thanhTien)}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.EmeraldDark,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        HorizontalDivider()

        // Nếu hóa đơn đã áp dụng khuyến mãi -> hiển thị rõ Tên khuyến mãi + Số tiền giảm để thu ngân nhận biết & đổi/gỡ nhanh
        val hasAppliedPromo = selectedKmIds.isNotEmpty() || giamGiaKmServer > 0L
        if (hasAppliedPromo && isTableOpened) {
            val promoTitle = tenKhuyenMaiServer.ifBlank { "Khuyến mãi đã áp" }
            Surface(
                onClick = { if (!isApplyingPromo) onOpenPromoPicker() },
                shape = RoundedCornerShape(9.dp),
                color = PosColors.AmberBg.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CardGiftcard,
                        contentDescription = "Khuyến mãi",
                        tint = PosColors.Amber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = promoTitle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF92400E),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "-${formatMoney(giamGiaKmServer)}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.Amber,
                        maxLines = 1,
                        softWrap = false
                    )
                    IconButton(
                        onClick = { if (!isApplyingPromo) onClearPromo() },
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Hủy khuyến mãi",
                            tint = PosColors.Rose,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        // Khối tổng kết tiền gọn gàng (chỉ hiển thị các dòng phụ khi thực sự phát sinh > 0, không lặp lại dòng KM đã hiện ở trên)
        val grossAfterPromo = (totalMoney + tienGioServer - giamGiaKmServer).coerceAtLeast(0L)
        val overpaidDeposit = (daTamThuServer - grossAfterPromo).coerceAtLeast(0L)
        val hasExtraFeeOrDiscount = tienGioServer > 0L || daTamThuServer > 0L
        if (hasExtraFeeOrDiscount) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Tiền món:", fontSize = 12.sp, color = PosColors.TextSecondary)
                    Text(formatMoney(totalMoney), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
                if (tienGioServer > 0L) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tiền giờ tạm tính:", fontSize = 12.sp, color = PosColors.TextSecondary)
                        Text(formatMoney(tienGioServer), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PosColors.EmeraldDark, maxLines = 1, softWrap = false)
                    }
                }
                if (daTamThuServer > 0L) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Đã đặt cọc / tạm thu:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PosColors.Orange)
                        Text("-${formatMoney(daTamThuServer)}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = PosColors.Orange, maxLines = 1, softWrap = false)
                    }
                }
                if (overpaidDeposit > 0L) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Dư cọc (trả lại khách):", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PosColors.EmeraldDark)
                        Text(formatMoney(overpaidDeposit), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (daTamThuServer > 0L) "Còn tạm tính:" else "Tổng hóa đơn:",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = PosColors.TextSecondary,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = formatMoney(netEstimatedInvoice),
                style = PosText.moneyLarge,
                color = PosColors.Rose,
                maxLines = 1,
                softWrap = false
            )
        }

        // Khu vực nút hành động dưới chân khung phải:
        // - Khi bàn chưa mở: hiển thị 1 nút duy nhất "Mở bàn (Bắt đầu)" (không tự tạo hóa đơn khi chỉ click xem bàn)
        // - Khi bàn đã mở: Bước 1 bấm Tạm tính -> Bước 2 bấm Thu tiền (tuyệt đối không dùng nút "Chốt bill" gây hiểu lầm)
        if (!isTableOpened) {
            Button(
                onClick = onOpenTable,
                enabled = canOpenTable && !isOpeningTable,
                shape = RoundedCornerShape(11.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PosColors.Navy,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isOpeningTable) "Đang mở ${ThemePreferences.tenDonViThuong}..." else "Mở ${ThemePreferences.tenDonViThuong} (Bắt đầu)",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!canCloseEmptyTable && (totalCount > 0 || tienGioServer > 0L)) {
                    Surface(
                        onClick = { if (!isApplyingPromo) onOpenPromoPicker() },
                        shape = RoundedCornerShape(11.dp),
                        color = if (hasAppliedPromo) PosColors.AmberBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            1.dp,
                            if (hasAppliedPromo) PosColors.Amber else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isApplyingPromo) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = PosColors.Amber
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CardGiftcard,
                                    contentDescription = "Chọn khuyến mãi",
                                    tint = if (hasAppliedPromo) PosColors.Amber else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
                if (canTamThu) {
                    val hasDeposit = daTamThuServer > 0L
                    val compactDepositBtn = LocalWindowSizeInfo.current.isFoldableCover
                    Surface(
                        onClick = onOpenTamThu,
                        shape = RoundedCornerShape(11.dp),
                        color = if (hasDeposit) PosColors.EmeraldBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            1.dp,
                            if (hasDeposit) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = if (compactDepositBtn) Modifier.size(46.dp) else Modifier.height(46.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (compactDepositBtn) 0.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = "Đặt cọc / Tạm thu",
                                tint = if (hasDeposit) PosColors.EmeraldDark else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            if (!compactDepositBtn) {
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (hasDeposit) "Cọc thêm" else "Đặt cọc",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasDeposit) PosColors.EmeraldDark else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                if (canCloseEmptyTable) {
                    OutlinedButton(
                        onClick = onCloseEmptyTable,
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = PosColors.Rose, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Đóng ${ThemePreferences.tenDonViThuong} trống",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = PosColors.Rose,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (!daChotTinhTien && canChotTinhTienNhanh) {
                    Button(
                        onClick = onChotTinhTien,
                        enabled = !isSubmittingTinhTien && (totalCount > 0 || tienGioServer > 0L),
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Navy),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isSubmittingTinhTien) "Đang tạm tính..." else "Bước 1: Tạm tính",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (canOpenCheckout) {
                    Button(
                        onClick = onOpenCheckout,
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (daChotTinhTien) PosColors.Crimson else PosColors.Navy
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Icon(
                            imageVector = if (daChotTinhTien) Icons.Default.Payments else Icons.Default.ReceiptLong,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (daChotTinhTien) "Bước 2: Thu tiền" else "Bước 1: Tạm tính",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// BÊN TRÁI: THANH TÌM KIẾM GỌN 38DP CÙNG HÀNG NÚT CHỨC NĂNG + DANH SÁCH MÓN
// =============================================================================

@Composable
private fun SearchAndCategoryBar(
    searchKey: String,
    onSearchChange: (String) -> Unit,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    totalFilteredCount: Int,
    onScanBarcode: (() -> Unit)? = null,
    isVoiceListening: Boolean = false,
    onToggleVoice: (() -> Unit)? = null
) {
    val windowInfo = LocalWindowSizeInfo.current
    val categories = remember {
        listOf(
            "TAT_CA" to "Tất cả",
            "FAVOURITE" to "Bán chạy",
            "DO_UONG" to "Đồ uống",
            "DO_AN" to "Đồ ăn",
            "DUNG_CU" to "Dịch vụ"
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // AGENTS.md Rule 4 + Demo Mới: Ô tìm kiếm 38.dp + Quét mã 38.dp + Micro Navy 38.dp trên cùng 1 hàng
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val useMaVach = OperatingMode.maVach
            val useGiongNoi = OperatingMode.giongNoi
            PosSearchField(
                value = searchKey,
                onValueChange = onSearchChange,
                placeholder = "Tìm tên món, mã hàng ($totalFilteredCount)...",
                modifier = Modifier.weight(1f)
            )
            if (onScanBarcode != null && useMaVach) {
                Surface(
                    onClick = onScanBarcode,
                    shape = RoundedCornerShape(11.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = "Quét mã vạch",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (onToggleVoice != null && useGiongNoi) {
                Surface(
                    onClick = onToggleVoice,
                    shape = RoundedCornerShape(11.dp),
                    color = if (isVoiceListening) PosColors.Crimson else PosColors.Navy,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isVoiceListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                            contentDescription = "Gọi món bằng giọng nói",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        val catRowState = rememberLazyListState()
        LazyRow(
            state = catRowState,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.smartphoneHorizontalDrag(catRowState)
        ) {
            items(categories, key = { it.first }) { (code, label) ->
                FilterPill(
                    label = label,
                    selected = selectedCategory == code,
                    onClick = { onSelectCategory(code) }
                )
            }
        }
    }
}

@Composable
private fun DishCatalogArea(
    filteredMenu: List<D_FOOD_MON>,
    selectedQuantities: Map<Long, Int>,
    customPrices: Map<Long, Long>,
    savedFoodIds: Set<Long>,
    columnCount: Int,
    searchKey: String,
    isOrderLocked: Boolean = false,
    onBlockedNotOpened: () -> Unit = {},
    onUpdateQuantity: (Long, Int) -> Unit,
    onEditPrice: (D_FOOD_MON) -> Unit,
    onCancelSaved: (Long) -> Unit,
    onCreateDish: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (filteredMenu.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            EmptyStateView(
                title = if (searchKey.isBlank()) "Thực đơn đang trống" else "Không tìm thấy \"$searchKey\"",
                subtitle = "Bạn có thể tạo nhanh món mới ngay tại đây để bán hàng.",
                emoji = "🍽️",
                actionLabel = "+ Tạo món mới",
                onActionClick = onCreateDish
            )
        }
        return
    }

    val isShop = OperatingMode.demTon && (AppConfig.isShopMode || OperatingMode.chanBanHetHang)
    val chanBan = OperatingMode.chanBanHetHang

    // CHẾ ĐỘ DANH SÁCH BẢNG GỌN (DS - 1 CỘT CHUẨN AGENTS.MD RULE 4)
    if (columnCount <= 1) {
        Column(modifier = modifier) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "DANH SÁCH MÓN",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "ĐVT",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(62.dp)
                )
                Text(
                    text = "ĐƠN GIÁ",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.TextSecondary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(96.dp)
                )
                Text(
                    text = "CHỌN",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(104.dp)
                )
            }

            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .smartphoneVerticalDrag(listState)
            ) {
                itemsIndexed(filteredMenu, key = { _, it -> it.idFood }) { index, item ->
                    val qty = selectedQuantities[item.idFood] ?: 0
                    val isSelected = qty > 0
                    val effectiveGia = customPrices[item.idFood] ?: item.donGia
                    val isOutOfStock = isShop && item.hetHangShop
                    val isMaxStock = isShop && chanBan && item.coQuanLyTon && qty.toDouble() >= item.slTon
                    val plusDisabled = (isOutOfStock && chanBan) || isMaxStock
                    val rowInteraction = remember { MutableInteractionSource() }
                    val isHovered by rowInteraction.collectIsHoveredAsState()

                    val rowBg = when {
                        isOrderLocked && index % 2 == 1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f)
                        isOrderLocked -> Color.Transparent
                        isOutOfStock -> PosColors.RoseBg.copy(alpha = 0.30f)
                        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
                        isHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
                        index % 2 == 1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
                        else -> Color.Transparent
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg)
                            .hoverable(rowInteraction, enabled = !isOrderLocked)
                            .clickable(
                                enabled = isOrderLocked || !plusDisabled,
                                interactionSource = rowInteraction,
                                indication = if (isOrderLocked) null else LocalIndication.current
                            ) {
                                if (isOrderLocked) onBlockedNotOpened()
                                else onUpdateQuantity(item.idFood, +1)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Icon / Thumbnail + Tên món
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (item.hinhAnh.isNotBlank()) {
                                    PosEntityThumbnail(
                                        imagePath = item.hinhAnh,
                                        fallbackEmoji = item.icon,
                                        size = 32.dp,
                                        cornerRadius = 8.dp,
                                        fallbackFontSize = 15.sp
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isOrderLocked) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(item.icon, fontSize = 15.sp)
                                    }
                                }

                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    EntityNameText(
                                        text = if (item.favourite == 1) "⭐ ${item.tenFood}" else item.tenFood,
                                        compact = true,
                                        maxLines = 1,
                                        color = if (isOutOfStock || isOrderLocked) PosColors.TextMuted else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (isShop && item.coQuanLyTon && (isOutOfStock || item.sapHetShop)) {
                                        Text(
                                            text = if (isOutOfStock) {
                                                if (chanBan) "⛔ Hết hàng" else "⚠️ Hết tồn"
                                            } else {
                                                "⚠️ Còn ${formatSo(item.slTon)}"
                                            },
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isOutOfStock) PosColors.Rose else PosColors.Amber,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            // Đơn vị tính
                            Text(
                                text = item.dviTinh.ifBlank { "—" },
                                fontSize = 12.sp,
                                color = if (isOrderLocked) PosColors.TextMuted else PosColors.TextSecondary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(62.dp)
                            )

                            // Đơn giá (hoặc nút đổi giá chỉ hiện khi món đã được chọn — AGENTS.md Rule 2)
                            val showFixedZeroEdit = !item.isGiaDong && effectiveGia == 0L && isSelected && SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
                            Box(
                                modifier = Modifier.width(96.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                if (!isOrderLocked && ((item.isGiaDong && isSelected) || showFixedZeroEdit)) {
                                    val accent = if (showFixedZeroEdit) MaterialTheme.colorScheme.primary else PosColors.Amber
                                    Surface(
                                        onClick = { onEditPrice(item) },
                                        shape = RoundedCornerShape(6.dp),
                                        color = accent.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = if (effectiveGia > 0L) formatMoney(effectiveGia) else "Sửa giá",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                } else {
                                    Text(
                                        text = formatMoney(effectiveGia),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isOutOfStock || isOrderLocked) PosColors.TextMuted else PosColors.EmeraldDark,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            // Bộ chọn số lượng / Nút + Chọn nhanh (khi chưa mở đơn hiển thị khóa mờ, bấm vào bật cảnh báo ngay)
                            Box(
                                modifier = Modifier.width(104.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected && !isOrderLocked) {
                                    QuantityStepper(
                                        qty = qty,
                                        compact = true,
                                        plusDisabled = plusDisabled,
                                        onMinus = { onUpdateQuantity(item.idFood, -1) },
                                        onPlus = { onUpdateQuantity(item.idFood, +1) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    val btnInteraction = remember { MutableInteractionSource() }
                                    val isMuted = isOrderLocked || plusDisabled
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isMuted) PosColors.Slate.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isMuted) PosColors.Border else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(
                                                enabled = isOrderLocked || !plusDisabled,
                                                interactionSource = btnInteraction,
                                                indication = if (isOrderLocked) null else LocalIndication.current
                                            ) {
                                                if (isOrderLocked) onBlockedNotOpened()
                                                else onUpdateQuantity(item.idFood, +1)
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = when {
                                                    isOrderLocked -> Icons.Default.Lock
                                                    plusDisabled -> Icons.Default.Block
                                                    else -> Icons.Default.Add
                                                },
                                                contentDescription = if (isOrderLocked) "Cần mở đơn trước" else "Chọn món",
                                                tint = if (isMuted) PosColors.TextMuted else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Chọn",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isMuted) PosColors.TextMuted else MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                }
            }
        }
        return
    }

    // CHẾ ĐỘ LƯỚI THẺ MÓN (2C / 3C / 4C — CHẠM VÀO THẺ LÀ CHỌN NGAY +1)
    val dishGridState = rememberLazyGridState()
    LazyVerticalGrid(
        state = dishGridState,
        columns = GridCells.Fixed(columnCount),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
        modifier = modifier.smartphoneVerticalDrag(dishGridState)
    ) {
        items(filteredMenu, key = { it.idFood }) { item ->
            val qty = selectedQuantities[item.idFood] ?: 0
            val isSelected = qty > 0
            val effectiveGia = customPrices[item.idFood] ?: item.donGia
            val isCompact = columnCount >= 3
            val isOutOfStock = isShop && item.hetHangShop
            val isMaxStock = isShop && chanBan && item.coQuanLyTon && qty.toDouble() >= item.slTon
            val plusDisabled = (isOutOfStock && chanBan) || isMaxStock
            val cardInteraction = remember { MutableInteractionSource() }
            val isCardHovered by cardInteraction.collectIsHoveredAsState()

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = when {
                    isOrderLocked -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
                    isOutOfStock -> PosColors.RoseBg.copy(alpha = 0.35f)
                    isCardHovered -> PosColors.Primary.copy(alpha = 0.04f)
                    else -> MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    width = if (isSelected && !isOrderLocked) 1.4.dp else 1.dp,
                    color = when {
                        isOrderLocked -> PosColors.Border
                        isOutOfStock -> PosColors.Rose.copy(alpha = 0.50f)
                        isSelected -> PosColors.Accent
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                shadowElevation = if (isOrderLocked) 0.dp else 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = if (isCompact) 92.dp else 100.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .hoverable(cardInteraction, enabled = !isOrderLocked)
                    .clickable(
                        enabled = isOrderLocked || !plusDisabled || isSelected,
                        interactionSource = cardInteraction,
                        indication = if (isOrderLocked) null else LocalIndication.current
                    ) {
                        if (isOrderLocked) onBlockedNotOpened()
                        else if (!plusDisabled) onUpdateQuantity(item.idFood, +1)
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Phần trên: Tên món in đậm (kèm ảnh thật nếu có) + Badge Đỏ đô "xN" khi đã chọn
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                if (item.hinhAnh.isNotBlank()) {
                                    PosEntityThumbnail(
                                        imagePath = item.hinhAnh,
                                        fallbackEmoji = item.icon,
                                        size = if (isCompact) 30.dp else 34.dp,
                                        cornerRadius = 8.dp,
                                        fallbackFontSize = 15.sp
                                    )
                                }
                                EntityNameText(
                                    text = item.tenFood,
                                    compact = isCompact,
                                    maxLines = 2,
                                    color = if (isOutOfStock || isOrderLocked) PosColors.TextMuted else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (isSelected && !isOrderLocked) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = PosColors.Accent
                                ) {
                                    Text(
                                        text = "x$qty",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        if (isShop && item.coQuanLyTon && (isOutOfStock || item.sapHetShop)) {
                            StatusPill(
                                text = if (isOutOfStock) {
                                    if (chanBan) "Hết hàng" else "Hết tồn"
                                } else {
                                    "Còn ${formatSo(item.slTon)} ${item.dviTinh}"
                                },
                                color = if (isOutOfStock) PosColors.Rose else PosColors.Amber,
                                filled = isOutOfStock
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Phần dưới: Đơn giá in đậm bên trái + Nút "+" (hoặc khóa mờ khi chưa mở đơn)
                    val showFixedZeroEdit = !item.isGiaDong && effectiveGia == 0L && isSelected && SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                text = formatMoney(effectiveGia),
                                fontSize = if (isCompact) 12.5.sp else 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isOutOfStock || isOrderLocked) PosColors.TextMuted else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!isOrderLocked && ((item.isGiaDong && isSelected) || showFixedZeroEdit)) {
                                Text(
                                    text = if (showFixedZeroEdit) "Sửa giá" else "Đổi giá",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.Accent,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .clickable { onEditPrice(item) }
                                        .padding(vertical = 1.dp)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isSelected && !isOrderLocked) {
                                Surface(
                                    onClick = { onUpdateQuantity(item.idFood, -1) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.background,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Remove,
                                            contentDescription = "Giảm",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            val plusInteraction = remember { MutableInteractionSource() }
                            val isMuted = isOrderLocked || plusDisabled
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = when {
                                    isMuted -> PosColors.Slate.copy(alpha = 0.16f)
                                    isSelected -> PosColors.Primary
                                    else -> MaterialTheme.colorScheme.background
                                },
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(
                                        enabled = isOrderLocked || !plusDisabled,
                                        interactionSource = plusInteraction,
                                        indication = if (isOrderLocked) null else LocalIndication.current
                                    ) {
                                        if (isOrderLocked) onBlockedNotOpened()
                                        else onUpdateQuantity(item.idFood, +1)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when {
                                            isOrderLocked -> Icons.Default.Lock
                                            plusDisabled -> Icons.Default.Block
                                            else -> Icons.Default.Add
                                        },
                                        contentDescription = if (isOrderLocked) "Cần mở đơn trước" else "Thêm món",
                                        tint = when {
                                            isMuted -> PosColors.TextMuted
                                            isSelected -> Color.White
                                            else -> PosColors.Primary
                                        },
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuantityStepper(
    qty: Int,
    compact: Boolean,
    plusDisabled: Boolean = false,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val btnSize = if (compact) 27.dp else 30.dp
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .size(btnSize)
                .clickable(enabled = qty > 0) { onMinus() }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = "Giảm",
                    tint = if (qty > 0) MaterialTheme.colorScheme.onSurface else PosColors.TextMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        Text(
            text = "$qty",
            fontSize = if (compact) 12.5.sp else 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (plusDisabled) PosColors.Slate.copy(alpha = 0.35f) else PosColors.Navy,
            modifier = Modifier
                .size(btnSize)
                .clickable(enabled = !plusDisabled) { onPlus() }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (plusDisabled) Icons.Default.Block else Icons.Default.Add,
                    contentDescription = "Tăng",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun QuickOrderTamThuDialog(
    tenBan: String,
    grossTotal: Long,
    daTamThuHienTai: Long,
    danhSachTamThu: List<D_PHIEU_THU>,
    isHourlyTable: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmTamThu: suspend (soTien: Long, hinhThuc: String, ghiChu: String) -> Result<D_PHIEU_THU>
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)
    val remainingNow = (grossTotal - daTamThuHienTai).coerceAtLeast(0L)

    var soTienInput by remember(tenBan, remainingNow, isHourlyTable) {
        val defaultAmt = when {
            remainingNow >= 50_000L -> ((remainingNow / 10_000L) * 10_000L).coerceAtMost(remainingNow)
            remainingNow > 0L -> remainingNow
            isHourlyTable -> 50_000L
            else -> 0L
        }
        mutableStateOf(if (defaultAmt > 0L) defaultAmt.toString() else "")
    }
    var htTamThu by remember { mutableStateOf("TIEN_MAT") }
    var ghiChuTamThu by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsedAmount = soTienInput.toLongOrNull() ?: 0L
    val projectedTotalDeposit = daTamThuHienTai + parsedAmount.coerceAtLeast(0L)
    val projectedRemaining = (grossTotal - projectedTotalDeposit).coerceAtLeast(0L)
    val projectedOverpaid = (projectedTotalDeposit - grossTotal).coerceAtLeast(0L)
    val overLimitNonHourly = !isHourlyTable && grossTotal > 0L && parsedAmount > remainingNow
    val quickAmounts = remember { listOf(50_000L, 100_000L, 200_000L, 500_000L) }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.COMPACT.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .heightIn(max = maxDialogHeight),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = PosColors.EmeraldBg,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = PosColors.EmeraldDark,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Đặt cọc / Tạm thu",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$tenBan • Người thu: ${SessionManager.currentUser?.tenNhanVien ?: "Nhân viên"}",
                                fontSize = 11.5.sp,
                                color = PosColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = !isSubmitting,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Body cuộn được
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (errorMsg != null) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = PosColors.RoseBg,
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMsg!!,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = PosColors.Rose,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }

                    // Các khoản đã đặt cọc trước đó (nếu có)
                    if (danhSachTamThu.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Đã ghi nhận (${danhSachTamThu.size} lần):",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PosColors.TextSecondary
                                    )
                                    Text(
                                        text = formatMoney(daTamThuHienTai),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.Orange,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                danhSachTamThu.forEach { pt ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${if (pt.hinhThuc == "CHUYEN_KHOAN") "CK" else "Tiền mặt"} • ${pt.tenNhanVien.ifBlank { "NV" }}${if (pt.ngay.isNotBlank()) " • ${pt.ngay}" else ""}",
                                            fontSize = 11.sp,
                                            color = PosColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                                        )
                                        Text(
                                            text = "+${formatMoney(pt.soTien)}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PosColors.EmeraldDark,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Nhập số tiền đặt cọc / tạm thu
                    OutlinedTextField(
                        value = soTienInput,
                        onValueChange = {
                            soTienInput = it.filter { ch -> ch.isDigit() }.take(11)
                            errorMsg = null
                        },
                        visualTransformation = com.kitsoft.quanlysan.ui.components.MoneyThousandVisualTransformation,
                        label = { Text("Số tiền khách đưa trước (*)") },
                        placeholder = { Text("VD: 100.000") },
                        suffix = { Text("đ", fontWeight = FontWeight.Bold) },
                        supportingText = if (parsedAmount > 0L) {
                            {
                                Text(
                                    text = if (overLimitNonHourly) {
                                        "Vượt quá số tiền còn phải thu (${formatMoney(remainingNow)})!"
                                    } else {
                                        "Còn lại sau tạm thu: ${formatMoney(projectedRemaining)}"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    color = if (overLimitNonHourly) PosColors.Rose else PosColors.EmeraldDark
                                )
                            }
                        } else null,
                        isError = overLimitNonHourly,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Mệnh giá chọn nhanh 1 chạm
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        quickAmounts.forEach { amt ->
                            val isSel = parsedAmount == amt
                            Surface(
                                onClick = {
                                    soTienInput = amt.toString()
                                    errorMsg = null
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSel) PosColors.Emerald else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "${amt / 1000}k",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(vertical = 7.dp)
                                )
                            }
                        }
                        if (remainingNow > 0L) {
                            val isSelFull = parsedAmount == remainingNow
                            Surface(
                                onClick = {
                                    soTienInput = remainingNow.toString()
                                    errorMsg = null
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSelFull) MaterialTheme.colorScheme.primary else PosColors.BlueBg,
                                modifier = Modifier.weight(1.1f)
                            ) {
                                Text(
                                    text = "Đủ đơn",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelFull) Color.White else MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(vertical = 7.dp)
                                )
                            }
                        }
                    }

                    // Hình thức nhận tiền
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf("TIEN_MAT" to "💵 Tiền mặt", "CHUYEN_KHOAN" to "📲 Chuyển khoản").forEach { (code, label) ->
                            val isSel = htTamThu == code
                            Surface(
                                onClick = { htTamThu = code },
                                shape = RoundedCornerShape(9.dp),
                                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(vertical = 9.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = ghiChuTamThu,
                        onValueChange = { ghiChuTamThu = it },
                        label = { Text("Ghi chú (tùy chọn)") },
                        placeholder = { Text("VD: Khách đưa trước 100k...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Khung mô phỏng trừ tiền khi tạm tính
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = PosColors.EmeraldBg.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Tổng đơn hiện tại:", fontSize = 12.sp, color = PosColors.TextSecondary)
                                Text(formatMoney(grossTotal), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Tổng đặt cọc sau thu:", fontSize = 12.sp, color = PosColors.Orange)
                                Text("-${formatMoney(projectedTotalDeposit)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Orange, maxLines = 1, softWrap = false)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = if (projectedOverpaid > 0L) "Dư cọc (sẽ trừ khi gọi thêm / trả khách):" else "Còn phải thu khi tạm tính:",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.EmeraldDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                                )
                                Text(
                                    text = formatMoney(if (projectedOverpaid > 0L) projectedOverpaid else projectedRemaining),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (projectedOverpaid > 0L) PosColors.EmeraldDark else PosColors.Rose,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Footer nút hành động
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(0.62f).height(42.dp)
                    ) {
                        Text("Hủy", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            if (parsedAmount <= 0L) {
                                errorMsg = "Vui lòng nhập số tiền đặt cọc lớn hơn 0 đ!"
                                return@Button
                            }
                            isSubmitting = true
                            errorMsg = null
                            scope.launch {
                                val res = onConfirmTamThu(parsedAmount, htTamThu, ghiChuTamThu)
                                isSubmitting = false
                                res.onFailure { err ->
                                    errorMsg = err.message ?: "Không thể lưu khoản đặt cọc / tạm thu!"
                                }
                            }
                        },
                        enabled = !isSubmitting && parsedAmount > 0L && !overLimitNonHourly,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PosColors.Emerald,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1.38f).height(42.dp)
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text("Đang lưu...", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        } else {
                            Text(
                                text = "Xác nhận cọc ${if (parsedAmount > 0L) formatMoney(parsedAmount) else ""}".trim(),
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
