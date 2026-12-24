package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.NhanSuRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.printer.ReceiptData
import com.kitsoft.quanlysan.printer.ReceiptItem
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.components.DialogHuyMon
import com.kitsoft.quanlysan.ui.components.DialogInPhieuPos58
import com.kitsoft.quanlysan.ui.components.DialogSuaGiaMon
import com.kitsoft.quanlysan.ui.components.DialogThemMonDichVu
import com.kitsoft.quanlysan.ui.components.MoneyThousandVisualTransformation
import com.kitsoft.quanlysan.ui.components.buildSmartPriceCompletions
import com.kitsoft.quanlysan.ui.components.EmptyInvoiceCloseDialog
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.components.EmptyInvoiceCloseDialog
import com.kitsoft.quanlysan.ui.components.formatMoneyDots
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.containsVietnamese
import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import com.kitsoft.quanlysan.voice.PosVoiceOrderParser
import com.kitsoft.quanlysan.voice.VoiceEngineState
import com.kitsoft.quanlysan.voice.VoiceOrderPlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

/**
 * Giao diện bán hàng riêng cho chế độ "Chỉ bán hàng (Tính doanh thu)":
 * - Mặc định 1 bàn/đơn duy nhất "Khách vãng lai" (cho phép đổi tên trực tiếp, không nút thêm bàn, không khu vực/bố cục).
 * - Chỉ gồm Mở bán và Thu tiền (có Dialog xác nhận trước khi thu tiền để tránh thu nhầm).
 * - Khi mở bán: chia 2 khung — Bên trái hiển thị dạng Table mỗi hàng 1 món (có icon '+' thêm +1), Bên phải là các món đã chọn.
 * - Rà chuột vào từng dòng món sẽ đổi màu nền nhẹ toàn card/dòng, giữ nguyên màu border.
 * - Sau khi thu tiền: vẫn hiển thị đầy đủ danh sách món lịch sử cuối cùng vừa thu + người được tính doanh thu.
 */
@Composable
fun ChiBanHangScreen(
    repository: SanRepository,
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val sans by repository.sanList.collectAsState()
    val menuList by repository.menuList.collectAsState()
    val khuyenMaiList by repository.khuyenMaiList.collectAsState()
    val cartQuantities by repository.chiBanHangCart.collectAsState()
    val cartPrices by repository.chiBanHangPrices.collectAsState()
    val lastPaidReceipt by repository.lastPaidReceipt.collectAsState()
    val staffSummaries by NhanSuRepository.staffSummaries.collectAsState()

    val walkInNameFallback = remember { LocalSqliteService.getWalkInDefaultName() }
    val walkInSan = remember(sans, walkInNameFallback) {
        sans.firstOrNull { it.idBan == 900L }
            ?: sans.firstOrNull { it.tenBan.equals(walkInNameFallback, ignoreCase = true) }
            ?: sans.firstOrNull { it.tenBan.equals("Khách vãng lai", ignoreCase = true) }
            ?: sans.firstOrNull()
    }
    val walkInBan = walkInSan
    val isSellingOpen = walkInSan?.tinhTrangStr == "DANG_THUE"

    val canOpenAndOrder = SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)
    val canTinhTien = SessionManager.hasPermission(StaffPermission.TINH_TIEN) || SessionManager.hasPermission(StaffPermission.THU_TIEN)
    val canCollectMoney = SessionManager.hasPermission(StaffPermission.THU_TIEN)
    val canManageCatalog = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
    val useVoiceInput = com.kitsoft.quanlysan.theme.ThemePreferences.enableVoiceOrderInput
    val useBarcodeInput = com.kitsoft.quanlysan.theme.ThemePreferences.enableBarcodeOrderInput

    var searchKey by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("TAT_CA") }
    var paymentMethod by remember { mutableStateOf("TIEN_MAT") }
    var selectedKmId by remember { mutableStateOf(0L) }
    var isProcessing by remember { mutableStateOf(false) }
    var daChotTinhTien by remember(walkInSan?.idBan, isSellingOpen) {
        mutableStateOf(isSellingOpen && walkInSan?.daChotTinhTien == 1)
    }
    var serverItems by remember { mutableStateOf<List<D_FOOD_HDON_CTIET>>(emptyList()) }

    var showConfirmPayDialog by remember { mutableStateOf(false) }
    var showCloseEmptyInvoiceDialog by remember { mutableStateOf(false) }
    var highlightZeroPriceRows by remember { mutableStateOf(false) }
    var khachDuaStr by remember { mutableStateOf("") }
    var confirmPayError by remember { mutableStateOf<String?>(null) }

    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var showAddDishDialog by remember { mutableStateOf(false) }
    var prefillAddDishName by remember { mutableStateOf("") }
    var pendingAutoAddQtyAfterCreate by remember { mutableStateOf(0) }
    var editingCatalogMon by remember { mutableStateOf<D_FOOD_MON?>(null) }
    var editingPriceMon by remember { mutableStateOf<D_FOOD_MON?>(null) }
    var cancellingCartItem by remember { mutableStateOf<Pair<D_FOOD_MON, Int>?>(null) }
    var cancellingDefaultQty by remember { mutableStateOf(1.0) }
    var isCancellingCartItem by remember { mutableStateOf(false) }
    var isOpeningSaleInFlight by remember { mutableStateOf(false) }
    var phoneSaleTab by remember { mutableStateOf(if (repository.chiBanHangCart.value.isNotEmpty()) 1 else 0) } // 0: Chọn món | 1: Hóa đơn
    var activePrintReceipt by remember { mutableStateOf<ReceiptData?>(null) }
    var activePrintCopies by remember { mutableStateOf(1) }

    // Trạng thái Micro thu âm liên tục gọi món Tiếng Việt
    val voiceState by VoiceOrderPlatform.stateFlow.collectAsState()
    var voiceLogs by remember { mutableStateOf<List<VoiceOrderLogChip>>(emptyList()) }
    var voiceChipSeq by remember { mutableStateOf(1L) }
    var manualVoiceInput by remember { mutableStateOf("") }
    var showManualVoiceBar by remember { mutableStateOf(false) }
    var lastVoiceOrderedMonId by remember { mutableStateOf<Long?>(null) }
    val voiceAutoCreateMutex = remember { Mutex() }

    DisposableEffect(Unit) {
        onDispose {
            VoiceOrderPlatform.stopContinuousListening()
        }
    }

    LaunchedEffect(useVoiceInput) {
        if (!useVoiceInput) {
            if (voiceState.isListening) {
                VoiceOrderPlatform.stopContinuousListening()
            }
            showManualVoiceBar = false
        }
    }

    suspend fun syncFromServerDetail(idBan: Long) {
        repository.getChiTietSan(idBan).onSuccess { detail ->
            serverItems = detail.chiTietMon
            daChotTinhTien = detail.daChotTinhTien == 1
            val regular = detail.chiTietMon.filter { !it.isKhuyenMaiLine }
            val map = regular.mapNotNull { ct ->
                val fid = if (ct.idFood > 0) ct.idFood else ct.idHdct
                if (fid > 0) fid to ct.soLuongInt else null
            }.toMap()
            val priceMap = regular.mapNotNull { ct ->
                val fid = if (ct.idFood > 0) ct.idFood else ct.idHdct
                if (fid > 0) fid to ct.donGia else null
            }.toMap()
            repository.updateChiBanHangCart(map)
            repository.updateChiBanHangPrices(priceMap)
        }
    }

    fun todayStartEpoch(): Long {
        val now = Clock.System.now()
        val tz = TimeZone.currentSystemDefault()
        return now.toLocalDateTime(tz).date.atStartOfDayIn(tz).toEpochMilliseconds()
    }

    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(6_000L) {
                    val banRes = repository.ensureWalkInTable()
                    val targetId = banRes.getOrNull()?.idBan ?: (walkInSan?.idBan ?: 0L)
                    if (repository.menuList.value.isEmpty()) {
                        runCatching { repository.refreshMenu() }
                    }
                    runCatching { repository.refreshLastPaidReceipt(targetId) }
                    runCatching { repository.refreshKhuyenMai() }
                    runCatching { NhanSuRepository.refreshAll(todayStartEpoch(), Long.MAX_VALUE) }
                    val openBan = repository.sanList.value.firstOrNull { it.idBan == targetId && it.tinhTrangStr == "DANG_THUE" }
                    val savedDraftCart = repository.chiBanHangCart.value
                    val savedDraftHdon = repository.getChiBanHangDraftHdonId()
                    if (openBan != null) {
                        if (openBan.daChotTinhTien == 1 || (savedDraftCart.isEmpty() && openBan.soLuongMon > 0)) {
                            syncFromServerDetail(openBan.idBan)
                        } else if (savedDraftCart.isNotEmpty()) {
                            // Giữ nguyên danh sách món nháp đã khôi phục từ bộ nhớ máy và gắn với phiên mở bán hiện tại
                            repository.setChiBanHangDraftHdonId(openBan.idHdonHienTai)
                        }
                    } else if (savedDraftCart.isNotEmpty()) {
                        val lastPaidHdon = repository.lastPaidReceipt.value?.idHdon ?: 0L
                        if (savedDraftHdon > 0L && lastPaidHdon == savedDraftHdon) {
                            // Hóa đơn nháp này đã được thu tiền xong trước đó -> xóa nháp cũ
                            repository.updateChiBanHangCart(emptyMap())
                        } else if (canOpenAndOrder && targetId > 0L) {
                            // Người dùng đã chọn món nhưng tắt hẳn app trước khi phiên mở kịp ghi -> tự mở lại bàn giữ nguyên các món đã chọn
                            val reopenRes = repository.moSanSync(
                                idBan = targetId,
                                tenKhach = (walkInSan?.tenBan ?: walkInNameFallback).ifBlank { "Khách vãng lai" },
                                sdt = "",
                                tgVao = ""
                            )
                            reopenRes.onSuccess { newHdonId ->
                                repository.setChiBanHangDraftHdonId(newHdonId)
                            }
                        }
                    }
                }
            }
            if (repository.chiBanHangCart.value.isNotEmpty()) {
                phoneSaleTab = 1
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AppDiagnosticLogger.error("CHI_BAN_HANG_INIT", "Lỗi nạp dữ liệu khởi tạo màn hình Chỉ bán hàng", t)
        }
    }

    val kpi = remember(sans) { repository.getKpiReport() }
    val currentUser = SessionManager.currentUser
    val currentUserTk = currentUser?.tenDangNhap.orEmpty()
    val myTodayRevenue = remember(staffSummaries, currentUserTk) {
        staffSummaries.firstOrNull { it.taiKhoanNv.equals(currentUserTk, ignoreCase = true) }?.tongDaThu ?: 0L
    }

    val menuMap = remember(menuList) { menuList.associateBy { it.idFood } }
    val selectedEntries = remember(cartQuantities, menuMap, cartPrices) {
        cartQuantities.entries
            .filter { it.value > 0 }
            .mapNotNull { (idFood, qty) ->
                val mon = menuMap[idFood] ?: return@mapNotNull null
                val effectiveGia = when {
                    mon.isGiaDong -> cartPrices[idFood] ?: mon.donGia
                    mon.donGia == 0L -> cartPrices[idFood] ?: mon.donGia
                    else -> mon.donGia
                }
                (if (effectiveGia != mon.donGia) mon.copy(donGia = effectiveGia) else mon) to qty
            }
    }
    val totalQty = remember(selectedEntries) { selectedEntries.sumOf { it.second } }
    val subtotalMoney = remember(selectedEntries) { selectedEntries.sumOf { (m, qty) -> m.donGia * qty } }
    LaunchedEffect(selectedEntries) {
        if (selectedEntries.none { it.first.donGia <= 0L }) {
            highlightZeroPriceRows = false
        }
    }

    val activePromos = remember(khuyenMaiList) { khuyenMaiList.filter { it.isApDungHomNay() } }
    val selectedPromo = remember(activePromos, selectedKmId) { activePromos.firstOrNull { it.idKm == selectedKmId } }
    val previewKmLines = remember(selectedPromo, selectedEntries) {
        selectedPromo?.tachDongKhuyenMaiTuMonChon(selectedEntries) ?: emptyList()
    }
    val discountMoney = remember(previewKmLines, subtotalMoney) {
        previewKmLines.sumOf { -it.thanhTien }.coerceIn(0L, subtotalMoney)
    }
    val finalTotalMoney = (subtotalMoney - discountMoney).coerceAtLeast(0L)

    val dynamicCategories = remember(menuList) {
        buildList {
            add("TAT_CA" to "Tất cả")
            add("FAVOURITE" to "⭐ Bán chạy")
            menuList.mapNotNull { it.loai.trim().takeIf { l -> l.isNotBlank() } }
                .distinct()
                .forEach { cat -> add(cat to cat) }
        }
    }

    val filteredMenu = remember(menuList, searchKey, selectedCategory) {
        menuList
            .filter { item ->
                when (selectedCategory) {
                    "TAT_CA" -> true
                    "FAVOURITE" -> item.favourite == 1
                    else -> item.loai.trim().equals(selectedCategory, ignoreCase = true)
                }
            }
            .filter { item ->
                searchKey.isBlank() ||
                    item.tenFood.containsVietnamese(searchKey) ||
                    item.maFood.containsVietnamese(searchKey) ||
                    (useBarcodeInput && item.maVach.isNotBlank() && item.maVach.contains(searchKey.trim())) ||
                    item.loai.containsVietnamese(searchKey)
            }
            .sortedWith(compareByDescending<D_FOOD_MON> { it.favourite }.thenBy { it.tenFood })
    }

    fun updateCartItem(idFood: Long, delta: Int) {
        val liveMenuMap = repository.menuList.value.associateBy { it.idFood }.ifEmpty { menuMap }
        val liveCart = repository.chiBanHangCart.value
        val livePrices = repository.chiBanHangPrices.value
        if (delta > 0 && !canOpenAndOrder) {
            onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền gọi thêm món!")
            return
        }
        if (delta > 0) {
            val checkDirectStock = com.kitsoft.quanlysan.config.OperatingMode.demTon &&
                (com.kitsoft.quanlysan.config.AppConfig.isShopMode || !com.kitsoft.quanlysan.config.OperatingMode.dinhLuong)
            if (checkDirectStock) {
                val mon = liveMenuMap[idFood]
                val chanBan = com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang
                val currQty = liveCart[idFood] ?: 0
                val nextQty = currQty + delta
                if (mon != null && mon.coQuanLyTon) {
                    if (mon.slTon <= 0.0) {
                        if (chanBan) {
                            onShowFlash("HẾT HÀNG • KHÓA BÁN", "Mặt hàng '${mon.tenFood}' đã hết hàng trong kho, không cho phép bán!")
                            return
                        } else if (currQty == 0) {
                            onShowFlash("⚠️ HẾT HÀNG TRONG KHO", "'${mon.tenFood}' đang hết tồn, vẫn cho bán (nhớ nhập thêm hàng)")
                        }
                    } else if (nextQty.toDouble() > mon.slTon + 1e-6) {
                        if (chanBan) {
                            onShowFlash("VƯỢT QUÁ TỒN KHO", "Kho chỉ còn ${formatSo(mon.slTon)} ${mon.dviTinh} '${mon.tenFood}'!")
                            return
                        } else {
                            onShowFlash("⚠️ VƯỢT TỒN KHO", "Kho chỉ còn ${formatSo(mon.slTon)} ${mon.dviTinh}, vẫn cho bán")
                        }
                    }
                }
            }
        }
        if (delta < 0 && daChotTinhTien) {
            // Sau khi đã Tính tiền: bấm giảm (-) tính là Hủy món (yêu cầu nhập lý do nhầm/sai/dư món)
            if (!SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền hủy món!")
                return
            }
            val curr = liveCart[idFood] ?: 0
            val mon = liveMenuMap[idFood] ?: return
            if (curr > 0) {
                val effectiveGia = if (mon.isGiaDong || mon.donGia == 0L) (livePrices[idFood] ?: mon.donGia) else mon.donGia
                cancellingDefaultQty = 1.0
                cancellingCartItem = (if (effectiveGia != mon.donGia) mon.copy(donGia = effectiveGia) else mon) to curr
            }
            return
        }
        if (delta > 0 && daChotTinhTien) {
            // Khách gọi thêm món sau khi đã Tính tiền -> thêm món vào DB và tự mở lại bước Tính tiền
            val targetBan = walkInSan ?: return
            val mon = liveMenuMap[idFood] ?: return
            val effectiveGia = if (mon.isGiaDong || mon.donGia == 0L) (livePrices[idFood] ?: mon.donGia) else mon.donGia
            isProcessing = true
            scope.launch {
                try {
                    val initialServerMap = serverItems.filter { !it.isKhuyenMaiLine }.mapNotNull { ct ->
                        val fid = if (ct.idFood > 0) ct.idFood else ct.idHdct
                        if (fid > 0) fid to ct.soLuongInt else null
                    }.toMap()
                    val nextMap = repository.chiBanHangCart.value.toMutableMap().apply {
                        put(idFood, (get(idFood) ?: 0) + delta)
                    }
                    val pricesMap = repository.chiBanHangPrices.value.toMutableMap().apply {
                        if (mon.isGiaDong) put(idFood, effectiveGia)
                    }
                    repository.capNhatChiTietMon(
                        idBan = targetBan.idBan,
                        selectedQuantities = nextMap,
                        initialQuantities = initialServerMap,
                        serverChiTietMon = serverItems,
                        menuList = repository.menuList.value.ifEmpty { menuList },
                        customPrices = pricesMap
                    ).onSuccess {
                        syncFromServerDetail(targetBan.idBan)
                        onShowFlash("ĐÃ THÊM MÓN", "Đã thêm +$delta ${mon.tenFood} • Vui lòng bấm '🧾 Tính tiền' lại trước khi thu!")
                    }.onFailure { err ->
                        onShowFlash("LỖI THÊM MÓN", err.message ?: "Không thể thêm món!")
                    }
                } finally {
                    isProcessing = false
                }
            }
            return
        }
        // Cập nhật nguyên tử trực tiếp trên live StateFlow (không đọc biến Compose snapshot có thể bị cũ khi xen kẽ giọng nói & chọn thủ công)
        repository.mutateChiBanHangCart { current ->
            val curr = current[idFood] ?: 0
            val next = (curr + delta).coerceAtLeast(0)
            current.toMutableMap().apply {
                if (next > 0) put(idFood, next) else remove(idFood)
            }
        }
    }

    fun startOpeningSale(initialCart: Map<Long, Int> = emptyMap(), silentFlash: Boolean = false) {
        if (!canOpenAndOrder) {
            onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền Mở bán!")
            return
        }
        if (isOpeningSaleInFlight) {
            if (initialCart.isNotEmpty()) {
                repository.mutateChiBanHangCart { current ->
                    current.toMutableMap().apply {
                        initialCart.forEach { (id, qty) ->
                            val next = (get(id) ?: 0) + qty
                            if (next > 0) put(id, next)
                        }
                    }
                }
            }
            return
        }
        isOpeningSaleInFlight = true
        isProcessing = true
        if (initialCart.isNotEmpty()) {
            repository.mutateChiBanHangCart { current ->
                current.toMutableMap().apply {
                    initialCart.forEach { (id, qty) ->
                        val next = (get(id) ?: 0) + qty
                        if (next > 0) put(id, next)
                    }
                }
            }
        }
        scope.launch {
            try {
                val targetBan = walkInSan ?: repository.ensureWalkInTable().getOrNull()
                if (targetBan == null) {
                    onShowFlash("LỖI KHỞI TẠO", "Không tìm thấy bàn mặc định Khách vãng lai!")
                    return@launch
                }
                val res = repository.moSanSync(
                    idBan = targetBan.idBan,
                    tenKhach = targetBan.tenBan.ifBlank { "Khách vãng lai" },
                    sdt = "",
                    tgVao = ""
                )
                if (res.isSuccess) {
                    res.getOrNull()?.let { repository.setChiBanHangDraftHdonId(it) }
                    daChotTinhTien = false
                    serverItems = emptyList()
                    selectedKmId = 0L
                    if (!silentFlash) {
                        onShowFlash("ĐÃ MỞ BÁN", "Sẵn sàng lên đơn cho '${targetBan.tenBan}'!")
                    }
                } else {
                    onShowFlash("LỖI MỞ BÁN", res.exceptionOrNull()?.message ?: "Không thể mở bán!")
                }
            } finally {
                isOpeningSaleInFlight = false
                isProcessing = false
            }
        }
    }

    fun cancelOpenSale() {
        val targetBan = walkInSan ?: return
        if (daChotTinhTien && totalQty > 0) {
            onShowFlash("ĐƠN ĐÃ TÍNH TIỀN", "Đơn đã chốt Tính tiền! Nếu khách báo sai/hủy món, vui lòng bấm [Hủy] trên từng món và nhập lý do.")
            return
        }
        isProcessing = true
        scope.launch {
            try {
                val res = repository.huyMoSan(targetBan.idBan)
                if (res.isSuccess) {
                    daChotTinhTien = false
                    serverItems = emptyList()
                    selectedKmId = 0L
                    onShowFlash("ĐÃ ĐÓNG LƯỢT BÁN", "Đã đóng lượt bán của '${targetBan.tenBan}'.")
                } else {
                    onShowFlash("KHÔNG THỂ ĐÓNG", res.exceptionOrNull()?.message ?: "Có lỗi xảy ra!")
                }
            } finally {
                isProcessing = false
            }
        }
    }

    fun nowPrintTimestamp(): String {
        val dt = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val d = dt.dayOfMonth.toString().padStart(2, '0')
        val m = dt.monthNumber.toString().padStart(2, '0')
        val hh = dt.hour.toString().padStart(2, '0')
        val mm = dt.minute.toString().padStart(2, '0')
        return "$d/$m/${dt.year} $hh:$mm"
    }

    fun buildReceiptGreeting(): String =
        ShopPreferences.greeting.ifBlank { "Cảm ơn Quý khách & Hẹn gặp lại!" }

    fun buildReceiptWifiNote(): String =
        if (ShopPreferences.wifiName.isNotBlank()) "Wifi: ${ShopPreferences.wifiName} - Pass: ${ShopPreferences.wifiPass}" else ""

    fun buildChiBanHangReceipt(
        daThuTien: Boolean,
        tableName: String,
        entries: List<Pair<D_FOOD_MON, Int>>,
        subtotal: Long,
        discount: Long,
        kmName: String,
        total: Long,
        methodLabel: String,
        cashierName: String,
        customerPaid: Long = 0L
    ): ReceiptData {
        val cleanPaid = if (daThuTien && customerPaid > 0L) customerPaid else 0L
        val cleanChange = if (daThuTien && customerPaid > total) (customerPaid - total) else 0L
        val activeFmt = ShopPreferences.invoicePaperFormat
        return ReceiptData(
            tieuDe = if (daThuTien) "HOÁ ĐƠN THANH TOÁN" else "PHIẾU TẠM TÍNH",
            tenQuan = ShopPreferences.shopName.ifBlank { "QUẢN LÝ QUÁN POS" },
            diaChi = ShopPreferences.shopAddress,
            sdtHotline = ShopPreferences.shopHotline,
            tenSan = tableName,
            tenKhach = "Khách lẻ",
            idBan = walkInSan?.idBan ?: 0L,
            idHdon = walkInSan?.idHdonHienTai ?: 0L,
            ngayIn = nowPrintTimestamp(),
            items = entries.map { (mon, qty) ->
                ReceiptItem(
                    tenFood = mon.tenFood,
                    dviTinh = mon.dviTinh,
                    soLuong = qty,
                    donGia = mon.donGia,
                    thanhTien = mon.donGia * qty
                )
            },
            tongTienMon = subtotal,
            giamGia = discount,
            tenKhuyenMai = kmName,
            tongCong = total,
            tienKhachDua = cleanPaid,
            tienThua = cleanChange,
            daTamThu = 0L,
            conPhaiThu = if (daThuTien) 0L else total,
            thuNgan = cashierName,
            hinhThucThanhToan = methodLabel,
            daThuTien = daThuTien,
            ghiChu = buildReceiptWifiNote(),
            loiChao = buildReceiptGreeting(),
            logoPath = ShopPreferences.shopLogoPath,
            isTabularInvoiceLayout = ShopPreferences.isTabularLayoutPreferred(),
            paperFormatCode = activeFmt.code,
            maThietBi = com.kitsoft.quanlysan.data.DeviceIdentity.code
        )
    }

    fun buildReceiptFromLastPaid(rec: LastPaidReceiptInfo): ReceiptData {
        val regularItems = rec.items.filter { !it.isKhuyenMaiLine }
        val subtotal = regularItems.sumOf { it.thanhTien }
        val activeFmt = ShopPreferences.invoicePaperFormat
        return ReceiptData(
            tieuDe = "HÓA ĐƠN THANH TOÁN",
            tenQuan = ShopPreferences.shopName.ifBlank { "QUẢN LÝ QUÁN POS" },
            diaChi = ShopPreferences.shopAddress,
            sdtHotline = ShopPreferences.shopHotline,
            tenSan = rec.tenBan,
            tenKhach = rec.tenBan.ifBlank { "Khách lẻ" },
            idHdon = rec.idHdon,
            ngayIn = "${rec.ngayDat} ${rec.gioKetThuc}".trim().ifBlank { nowPrintTimestamp() },
            items = regularItems.map { item ->
                ReceiptItem(
                    tenFood = item.tenFood,
                    dviTinh = item.dviTinh,
                    soLuong = item.soLuong.toInt().coerceAtLeast(1),
                    donGia = item.donGia,
                    thanhTien = item.thanhTien
                )
            },
            tongTienMon = subtotal,
            giamGia = rec.giamGia,
            tenKhuyenMai = rec.tenKhuyenMai,
            tongCong = rec.tongTien,
            daTamThu = 0L,
            conPhaiThu = 0L,
            thuNgan = rec.nguoiThuTien,
            hinhThucThanhToan = if (rec.hinhThucTt == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt",
            daThuTien = true,
            ghiChu = buildReceiptWifiNote(),
            loiChao = buildReceiptGreeting(),
            logoPath = ShopPreferences.shopLogoPath,
            isTabularInvoiceLayout = ShopPreferences.isTabularLayoutPreferred(),
            paperFormatCode = activeFmt.code,
            maThietBi = com.kitsoft.quanlysan.data.DeviceIdentity.code
        )
    }

    fun executeChotTinhTien(openPayImmediately: Boolean = false) {
        if (!canTinhTien) {
            onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền Tính tiền!")
            return
        }
        if (openPayImmediately && !canCollectMoney) {
            onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền Thu tiền!")
            return
        }
        val targetBan = walkInSan
        if (targetBan == null || !isSellingOpen) {
            onShowFlash("CHƯA MỞ BÁN", "Vui lòng bấm Mở bán trước khi Tính tiền!")
            return
        }
        if (selectedEntries.isEmpty()) {
            showCloseEmptyInvoiceDialog = true
            return
        }
        val zeroPriceCount = selectedEntries.count { (m, _) -> m.donGia <= 0L }
        if (zeroPriceCount > 0) {
            highlightZeroPriceRows = true
            onShowFlash("⚠ MÓN CHƯA CÓ GIÁ", "Có $zeroPriceCount món chưa có đơn giá (đã tô đỏ)! Vui lòng bấm vào dòng đỏ để nhập giá trước khi Tính tiền.")
            return
        }
        isProcessing = true
        val previewEntriesSnapshot = selectedEntries.toList()
        val previewSubtotal = subtotalMoney
        val previewDiscount = discountMoney
        val previewKmName = if (discountMoney > 0L) (selectedPromo?.tenKm ?: "") else ""
        val previewTotal = finalTotalMoney
        val previewMethod = if (paymentMethod == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt"
        val cashier = currentUser?.tenNhanVien ?: currentUser?.tenDangNhap ?: ""
        val snapshotItems = selectedEntries.associate { (m, q) -> m.idFood to q }
        val initialServerMap = serverItems.filter { !it.isKhuyenMaiLine }.mapNotNull { ct ->
            val fid = if (ct.idFood > 0) ct.idFood else ct.idHdct
            if (fid > 0) fid to ct.soLuongInt else null
        }.toMap()
        scope.launch {
            try {
                val saveRes = repository.capNhatChiTietMon(
                    idBan = targetBan.idBan,
                    selectedQuantities = snapshotItems,
                    initialQuantities = initialServerMap,
                    serverChiTietMon = serverItems,
                    menuList = menuList,
                    customPrices = cartPrices
                )
                if (saveRes.isFailure) {
                    onShowFlash("LỖI LƯU ĐƠN", saveRes.exceptionOrNull()?.message ?: "Không thể lưu chi tiết món!")
                    return@launch
                }
                val isMayQuayClient = AppConfig.serverType == ServerType.MAY_QUAY
                val shouldOpenLocalPrint = if (isMayQuayClient) ShopPreferences.resolveShouldPrintLocallyOnClient() else true
                val chotRes = repository.chotTinhTien(targetBan.idBan)
                if (chotRes.isSuccess) {
                    syncFromServerDetail(targetBan.idBan)
                    daChotTinhTien = true
                    if (openPayImmediately) {
                        confirmPayError = null
                        khachDuaStr = ""
                        showConfirmPayDialog = true
                    } else {
                        val tinhTienCopies = if (ShopPreferences.usePrinter && shouldOpenLocalPrint) ShopPreferences.printCopiesTinhTien else 0
                        if (tinhTienCopies > 0) {
                            activePrintCopies = tinhTienCopies
                            activePrintReceipt = buildChiBanHangReceipt(
                                daThuTien = false,
                                tableName = targetBan.tenBan.ifBlank { "Khách vãng lai" },
                                entries = previewEntriesSnapshot,
                                subtotal = previewSubtotal,
                                discount = previewDiscount,
                                kmName = previewKmName,
                                total = previewTotal,
                                methodLabel = previewMethod,
                                cashierName = cashier
                            )
                        }
                        onShowFlash(
                            "🧾 ĐÃ TÍNH TIỀN • ${formatMoney(previewTotal)}",
                            if (isMayQuayClient && !shouldOpenLocalPrint)
                                "Đã gửi lệnh Tính tiền về Máy chủ (${targetBan.tenBan})"
                            else
                                "Đã chốt phiếu tạm tính cho ${targetBan.tenBan}"
                        )
                    }
                } else {
                    onShowFlash("LỖI TÍNH TIỀN", chotRes.exceptionOrNull()?.message ?: "Không thể chốt Tính tiền!")
                }
            } finally {
                isProcessing = false
            }
        }
    }

    fun openConfirmCollectDialog() {
        if (!canCollectMoney) {
            onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền Thu tiền!")
            return
        }
        if (walkInSan == null || !isSellingOpen) {
            onShowFlash("CHƯA MỞ BÁN", "Vui lòng bấm Mở bán trước khi thu tiền!")
            return
        }
        if (!daChotTinhTien) {
            onShowFlash("CHƯA TÍNH TIỀN", "Vui lòng bấm '🧾 Tính tiền' để chốt hóa đơn trước khi Thu tiền!")
            return
        }
        if (selectedEntries.isEmpty()) {
            showCloseEmptyInvoiceDialog = true
            return
        }
        val zeroPriceCount = selectedEntries.count { (m, _) -> m.donGia <= 0L }
        if (zeroPriceCount > 0) {
            highlightZeroPriceRows = true
            onShowFlash("⚠ MÓN CHƯA CÓ GIÁ", "Có $zeroPriceCount món chưa có đơn giá (đã tô đỏ)! Vui lòng bấm vào dòng đỏ để nhập giá trước khi Thu tiền.")
            return
        }
        confirmPayError = null
        khachDuaStr = ""
        showConfirmPayDialog = true
    }

    fun executeCollectPayment() {
        val targetBan = walkInSan ?: return
        isProcessing = true
        confirmPayError = null
        val collectorName = currentUser?.tenNhanVien ?: currentUser?.tenDangNhap ?: "Nhân viên"
        val paidEntriesSnapshot = selectedEntries.toList()
        val paidSubtotalSnapshot = subtotalMoney
        val paidTotalSnapshot = finalTotalMoney
        val appliedDiscount = discountMoney
        val appliedKmId = if (discountMoney > 0L && selectedPromo != null) selectedPromo.idKm else 0L
        val appliedKmName = if (discountMoney > 0L) (selectedPromo?.tenKm ?: "") else ""
        val methodLabel = if (paymentMethod == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt"
        val rawCustomerPaid = khachDuaStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
        val paidReceiptSnapshot = buildChiBanHangReceipt(
            daThuTien = true,
            tableName = targetBan.tenBan.ifBlank { "Khách vãng lai" },
            entries = paidEntriesSnapshot,
            subtotal = paidSubtotalSnapshot,
            discount = appliedDiscount,
            kmName = appliedKmName,
            total = paidTotalSnapshot,
            methodLabel = methodLabel,
            cashierName = collectorName,
            customerPaid = rawCustomerPaid
        )

        scope.launch {
            try {
                // Đảm bảo nếu chưa đồng bộ món thì đồng bộ, còn đã Tính tiền rồi thì giữ nguyên chi_tiet_mon (kể cả dòng đã hủy)
                if (serverItems.isEmpty()) {
                    val paidItemsSnapshot = selectedEntries.associate { (m, q) -> m.idFood to q }
                    val saveRes = repository.capNhatChiTietMon(
                        idBan = targetBan.idBan,
                        selectedQuantities = paidItemsSnapshot,
                        initialQuantities = emptyMap(),
                        serverChiTietMon = emptyList(),
                        menuList = menuList,
                        customPrices = cartPrices
                    )
                    if (saveRes.isFailure) {
                        confirmPayError = saveRes.exceptionOrNull()?.message ?: "Không thể lưu danh sách món!"
                        return@launch
                    }
                    repository.chotTinhTien(targetBan.idBan)
                }
                val isMayQuayClient = AppConfig.serverType == ServerType.MAY_QUAY
                val shouldOpenLocalPrint = if (isMayQuayClient) ShopPreferences.resolveShouldPrintLocallyOnClient() else true
                val payRes = repository.thanhToanAnToan(
                    idBan = targetBan.idBan,
                    hinhThuc = paymentMethod,
                    ghiChu = buildString {
                        append("Chỉ bán hàng • ${targetBan.tenBan}")
                        if (appliedKmName.isNotBlank() && appliedDiscount > 0L) {
                            append(" • KM: $appliedKmName (-${formatMoney(appliedDiscount)})")
                        }
                    },
                    giamGia = appliedDiscount,
                    tenKhuyenMai = appliedKmName,
                    idKm = appliedKmId
                )
                if (payRes.isSuccess) {
                    showConfirmPayDialog = false
                    daChotTinhTien = false
                    serverItems = emptyList()
                    selectedKmId = 0L
                    voiceLogs = emptyList()
                    lastVoiceOrderedMonId = null
                    repository.updateChiBanHangCart(emptyMap())
                    repository.refreshLastPaidReceipt(targetBan.idBan)
                    repository.refreshMenu()
                    repository.refreshKhuyenMai()
                    com.kitsoft.quanlysan.data.KhoRepository.refreshAll()
                    NhanSuRepository.refreshAll(todayStartEpoch(), Long.MAX_VALUE)
                    val thuTienCopies = if (ShopPreferences.usePrinter && shouldOpenLocalPrint) ShopPreferences.printCopiesThuTien else 0
                    if (thuTienCopies > 0) {
                        val resolvedPaidIdHdon = if (paidReceiptSnapshot.idHdon > 0L) {
                            paidReceiptSnapshot.idHdon
                        } else {
                            repository.lastPaidReceipt.value?.idHdon ?: targetBan.idHdonHienTai
                        }
                        activePrintCopies = thuTienCopies
                        activePrintReceipt = paidReceiptSnapshot.copy(idHdon = resolvedPaidIdHdon)
                    }
                    onShowFlash(
                        "ĐÃ THU TIỀN • ${formatMoney(paidTotalSnapshot)}",
                        "$methodLabel • Tính doanh thu cho: $collectorName"
                    )
                } else {
                    confirmPayError = payRes.exceptionOrNull()?.message ?: "Không thể thu tiền!"
                }
            } finally {
                isProcessing = false
            }
        }
    }

    fun handleVoiceUtterance(rawText: String) {
        val cleanUtterance = rawText.trim()
        if (cleanUtterance.isBlank()) return

        // Chạy tuần tự trong khóa Mutex để đảm bảo 2 câu nói liên tiếp (VD: "một ly cà phê" rồi "thêm một ly cà phê nữa")
        // luôn đọc đúng danh mục & giỏ hàng mới nhất và cộng dồn thành 2 thay vì tạo trùng hoặc ghi đè nhau.
        scope.launch {
            voiceAutoCreateMutex.withLock {
                val latestMenu = repository.menuList.value.ifEmpty { menuList }
                val parsed = PosVoiceOrderParser.parse(cleanUtterance, latestMenu)
                val targetBanId = walkInSan?.idBan ?: 900L
                val currentlyOpen = isSellingOpen || repository.sanList.value.any {
                    it.idBan == targetBanId && it.tinhTrangStr == "DANG_THUE"
                }

                if (parsed.isClearCartCommand) {
                    if (currentlyOpen && !daChotTinhTien) {
                        selectedKmId = 0L
                        lastVoiceOrderedMonId = null
                        repository.updateChiBanHangCart(emptyMap())
                        val chip = VoiceOrderLogChip(
                            id = voiceChipSeq++,
                            text = "🗑️ Đã xóa toàn bộ món nháp"
                        )
                        voiceLogs = (listOf(chip) + voiceLogs).take(12)
                        onShowFlash("🎙️ ĐÃ XÓA GIỎ HÀNG", "Đã làm trống các món nháp theo lệnh giọng nói.")
                    } else if (daChotTinhTien) {
                        onShowFlash("ĐƠN ĐÃ TÍNH TIỀN", "Đơn đã chốt Tính tiền, vui lòng bấm [Hủy] trên từng món nếu cần hủy.")
                    }
                    if (parsed.matchedItems.isEmpty() && parsed.unmatchedPhrases.isEmpty() && !parsed.isCheckoutCommand && parsed.repeatLastQuantity <= 0) {
                        return@withLock
                    }
                }

                // Nếu người dùng nói câu lặp ngắn (VD: "thêm một ly nữa", "1 cái nữa") -> cộng dồn vào món vừa gọi gần nhất
                val effectiveMatchedItems = buildList {
                    addAll(parsed.matchedItems)
                    if (parsed.repeatLastQuantity > 0) {
                        val lastMon = lastVoiceOrderedMonId?.let { id -> latestMenu.firstOrNull { it.idFood == id } }
                        if (lastMon != null) {
                            add(
                                com.kitsoft.quanlysan.voice.VoiceMatchedOrderItem(
                                    mon = lastMon,
                                    quantity = parsed.repeatLastQuantity,
                                    isRemove = false,
                                    rawSpokenPhrase = cleanUtterance
                                )
                            )
                        }
                    }
                }

                if (effectiveMatchedItems.any { !it.isRemove } && !canOpenAndOrder) {
                    onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền mở bán / gọi món!")
                    return@withLock
                }

                val checkDirectStock = com.kitsoft.quanlysan.config.OperatingMode.demTon &&
                    (com.kitsoft.quanlysan.config.AppConfig.isShopMode || !com.kitsoft.quanlysan.config.OperatingMode.dinhLuong)
                val chanBan = com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang

                val baseCart = repository.chiBanHangCart.value
                val workingCart = baseCart.toMutableMap()
                val voiceDeltas = mutableMapOf<Long, Int>()
                val positiveAdditions = mutableMapOf<Long, Int>()
                val newChips = mutableListOf<VoiceOrderLogChip>()
                val actionSummaries = mutableListOf<String>()
                var anyAutoCreated = false

                for (item in effectiveMatchedItems) {
                    val mon = item.mon
                    val currQty = workingCart[mon.idFood] ?: 0
                    if (item.isRemove) {
                        if (!currentlyOpen && !isOpeningSaleInFlight) {
                            newChips += VoiceOrderLogChip(
                                id = voiceChipSeq++,
                                text = "⚠️ Chưa mở đơn để bỏ ${mon.tenFood}",
                                isWarning = true
                            )
                        } else if (daChotTinhTien) {
                            if (!SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền hủy món!")
                            } else if (currQty > 0) {
                                val effectiveGia = if (mon.isGiaDong || mon.donGia == 0L) (repository.chiBanHangPrices.value[mon.idFood] ?: mon.donGia) else mon.donGia
                                cancellingDefaultQty = item.quantity.coerceAtMost(currQty).toDouble()
                                cancellingCartItem = (if (effectiveGia != mon.donGia) mon.copy(donGia = effectiveGia) else mon) to currQty
                            }
                        } else {
                            val removeActual = item.quantity.coerceAtMost(currQty)
                            if (removeActual > 0) {
                                val next = currQty - removeActual
                                if (next > 0) workingCart[mon.idFood] = next else workingCart.remove(mon.idFood)
                                voiceDeltas[mon.idFood] = (voiceDeltas[mon.idFood] ?: 0) - removeActual
                                newChips += VoiceOrderLogChip(
                                    id = voiceChipSeq++,
                                    text = "🗑️ -$removeActual ${mon.tenFood}"
                                )
                                actionSummaries += "-$removeActual ${mon.tenFood}"
                            }
                        }
                    } else {
                        var allowedAdd = item.quantity
                        if (checkDirectStock && mon.coQuanLyTon) {
                            if (mon.slTon <= 0.0) {
                                if (chanBan) {
                                    newChips += VoiceOrderLogChip(
                                        id = voiceChipSeq++,
                                        text = "⛔ Hết hàng: ${mon.tenFood}",
                                        isWarning = true
                                    )
                                    onShowFlash("HẾT HÀNG • KHÓA BÁN", "Mặt hàng '${mon.tenFood}' đã hết hàng trong kho!")
                                    allowedAdd = 0
                                }
                            } else if ((currQty + allowedAdd).toDouble() > mon.slTon + 1e-6) {
                                if (chanBan) {
                                    val maxRem = (mon.slTon.toInt() - currQty).coerceAtLeast(0)
                                    if (maxRem <= 0) {
                                        newChips += VoiceOrderLogChip(
                                            id = voiceChipSeq++,
                                            text = "⛔ Vượt tồn kho: ${mon.tenFood}",
                                            isWarning = true
                                        )
                                        onShowFlash("VƯỢT QUÁ TỒN KHO", "Kho chỉ còn ${formatSo(mon.slTon)} ${mon.dviTinh} '${mon.tenFood}'!")
                                        allowedAdd = 0
                                    } else {
                                        allowedAdd = maxRem
                                        onShowFlash("⚠️ GIỚI HẠN TỒN KHO", "Chỉ thêm tối đa +$maxRem '${mon.tenFood}' theo tồn kho còn lại.")
                                    }
                                }
                            }
                        }

                        if (allowedAdd > 0) {
                            val newTotal = currQty + allowedAdd
                            workingCart[mon.idFood] = newTotal
                            voiceDeltas[mon.idFood] = (voiceDeltas[mon.idFood] ?: 0) + allowedAdd
                            positiveAdditions[mon.idFood] = (positiveAdditions[mon.idFood] ?: 0) + allowedAdd
                            lastVoiceOrderedMonId = mon.idFood
                            newChips += VoiceOrderLogChip(
                                id = voiceChipSeq++,
                                text = if (newTotal > allowedAdd) "✅ +$allowedAdd ${mon.tenFood} (SL: $newTotal)" else "✅ +$allowedAdd ${mon.tenFood}",
                                idFood = mon.idFood,
                                deltaQty = allowedAdd
                            )
                            actionSummaries += if (newTotal > allowedAdd) "+$allowedAdd ${mon.tenFood} → $newTotal" else "+$allowedAdd ${mon.tenFood}"
                        }
                    }
                }

                val unmatchedToAutoCreate = parsed.unmatchedPhrases.filter { !it.isRemove && it.rawPhrase.isNotBlank() }
                val unmatchedRemove = parsed.unmatchedPhrases.filter { it.isRemove && it.rawPhrase.isNotBlank() }

                for (rem in unmatchedRemove) {
                    newChips += VoiceOrderLogChip(
                        id = voiceChipSeq++,
                        text = "⚠️ Chưa có món để bỏ: \"${rem.rawPhrase}\"",
                        isWarning = true
                    )
                }

                if (unmatchedToAutoCreate.isNotEmpty() && !canManageCatalog) {
                    for (unmatched in unmatchedToAutoCreate) {
                        newChips += VoiceOrderLogChip(
                            id = voiceChipSeq++,
                            text = "❓ Chưa có món: \"${unmatched.rawPhrase}\" (thiếu quyền tạo món)",
                            isWarning = true
                        )
                    }
                }

                // Tự động khớp lại hoặc tạo món dịch vụ mới cho các món chưa có trong thực đơn (ngay trong cùng khóa Mutex)
                if (unmatchedToAutoCreate.isNotEmpty() && canManageCatalog && canOpenAndOrder) {
                    val defaultUnit = if (com.kitsoft.quanlysan.config.AppConfig.isShopMode) "Cái" else "Phần"
                    val defaultCategory = if (com.kitsoft.quanlysan.config.AppConfig.isShopMode) "Hàng hóa bán lẻ" else "Món / Dịch vụ"

                    for (u in unmatchedToAutoCreate) {
                        val cleanName = u.rawPhrase.trim().replaceFirstChar { ch ->
                            if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                        }
                        if (cleanName.isBlank()) continue
                        val targetNorm = cleanName.removeVietnameseAccents().lowercase().trim()
                        val targetCanonical = PosVoiceOrderParser.canonicalItemKey(cleanName)
                        val qty = u.suggestedQuantity.coerceIn(1, 999)

                        val currentCatalog = repository.menuList.value
                        var targetMon = currentCatalog.firstOrNull {
                            it.tenFood.removeVietnameseAccents().lowercase().trim() == targetNorm
                        } ?: if (targetCanonical.isNotBlank()) {
                            currentCatalog.firstOrNull {
                                PosVoiceOrderParser.canonicalItemKey(it.tenFood) == targetCanonical
                            }
                        } else null

                        var newlyCreated = false
                        if (targetMon == null) {
                            val dvt = u.suggestedUnit.ifBlank { defaultUnit }
                            // Món tạo mới bằng giọng nói mặc định giá cố định 0đ (không phải giá động) -> đặt giá 1 lần dùng lâu dài
                            val createRes = repository.themMonDichVu(
                                tenFood = cleanName,
                                dviTinh = dvt,
                                donGia = 0L,
                                loai = defaultCategory,
                                ghiChu = "Tạo tự động từ giọng nói",
                                quanLyTon = 0,
                                giaDong = false
                            )
                            if (createRes.isSuccess) {
                                val refreshed = repository.menuList.value
                                targetMon = refreshed.firstOrNull {
                                    it.tenFood.removeVietnameseAccents().lowercase().trim() == targetNorm
                                } ?: refreshed.maxByOrNull { it.idFood }
                                newlyCreated = targetMon != null
                                if (newlyCreated) anyAutoCreated = true
                            } else {
                                newChips += VoiceOrderLogChip(
                                    id = voiceChipSeq++,
                                    text = "⚠️ Không tạo được: \"$cleanName\"",
                                    isWarning = true,
                                    unmatchedRawName = cleanName,
                                    unmatchedSuggestedQty = qty
                                )
                            }
                        }

                        if (targetMon != null) {
                            val currQty = workingCart[targetMon.idFood] ?: 0
                            val newTotal = currQty + qty
                            workingCart[targetMon.idFood] = newTotal
                            voiceDeltas[targetMon.idFood] = (voiceDeltas[targetMon.idFood] ?: 0) + qty
                            positiveAdditions[targetMon.idFood] = (positiveAdditions[targetMon.idFood] ?: 0) + qty
                            lastVoiceOrderedMonId = targetMon.idFood
                            actionSummaries += if (newTotal > qty) "+$qty ${targetMon.tenFood} → $newTotal" else "+$qty ${targetMon.tenFood}"
                            newChips += VoiceOrderLogChip(
                                id = voiceChipSeq++,
                                text = when {
                                    newlyCreated -> "✨ Mới +$qty ${targetMon.tenFood}"
                                    newTotal > qty -> "✅ +$qty ${targetMon.tenFood} (SL: $newTotal)"
                                    else -> "✅ +$qty ${targetMon.tenFood}"
                                },
                                idFood = targetMon.idFood,
                                deltaQty = qty,
                                isAutoCreated = newlyCreated
                            )
                        }
                    }
                }

                if (!parsed.hasAnyAction || (parsed.repeatLastQuantity > 0 && effectiveMatchedItems.isEmpty())) {
                    val prettyName = cleanUtterance.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                    }
                    newChips += VoiceOrderLogChip(
                        id = voiceChipSeq++,
                        text = if (parsed.repeatLastQuantity > 0) "💬 Chưa có món trước đó để lặp lại" else "💬 Nghe: \"$cleanUtterance\"",
                        isWarning = true,
                        unmatchedRawName = if (parsed.repeatLastQuantity > 0) "" else prettyName,
                        unmatchedSuggestedQty = 1
                    )
                }

                if (newChips.isNotEmpty()) {
                    voiceLogs = (newChips + voiceLogs).take(12)
                }

                val hasValidVoiceOrder = positiveAdditions.isNotEmpty()
                val latestCatalogAfter = repository.menuList.value.ifEmpty { latestMenu }

                when {
                    !currentlyOpen && hasValidVoiceOrder -> {
                        startOpeningSale(initialCart = positiveAdditions, silentFlash = true)
                        phoneSaleTab = 1
                        if (actionSummaries.isNotEmpty()) {
                            onShowFlash(
                                if (anyAutoCreated) "✨ ĐÃ MỞ BÁN & TẠO MÓN MỚI" else "🎙️ ĐÃ MỞ BÁN & ĐƯA LÊN ĐƠN",
                                actionSummaries.joinToString(", ")
                            )
                        }
                    }

                    currentlyOpen && daChotTinhTien -> {
                        if (positiveAdditions.isNotEmpty()) {
                            phoneSaleTab = 1
                            val targetBan = walkInSan
                            if (targetBan != null) {
                                isProcessing = true
                                try {
                                    val initialServerMap = serverItems.filter { !it.isKhuyenMaiLine }.mapNotNull { ct ->
                                        val fid = if (ct.idFood > 0) ct.idFood else ct.idHdct
                                        if (fid > 0) fid to ct.soLuongInt else null
                                    }.toMap()
                                    val mergedCartNow = repository.chiBanHangCart.value.toMutableMap().apply {
                                        positiveAdditions.forEach { (fid, addQty) ->
                                            put(fid, (get(fid) ?: 0) + addQty)
                                        }
                                    }
                                    val pricesMap = repository.chiBanHangPrices.value.toMutableMap()
                                    positiveAdditions.keys.forEach { fid ->
                                        val m = latestCatalogAfter.firstOrNull { it.idFood == fid }
                                        if (m != null && m.isGiaDong && !pricesMap.containsKey(fid)) {
                                            pricesMap[fid] = m.donGia
                                        }
                                    }
                                    repository.capNhatChiTietMon(
                                        idBan = targetBan.idBan,
                                        selectedQuantities = mergedCartNow,
                                        initialQuantities = initialServerMap,
                                        serverChiTietMon = serverItems,
                                        menuList = latestCatalogAfter,
                                        customPrices = pricesMap
                                    ).onSuccess {
                                        syncFromServerDetail(targetBan.idBan)
                                        onShowFlash(
                                            "🎙️ ĐÃ THÊM MÓN GIỌNG NÓI",
                                            "${actionSummaries.joinToString(", ")} • Vui lòng bấm '🧾 Tính tiền' lại trước khi thu!"
                                        )
                                    }.onFailure { err ->
                                        onShowFlash("LỖI THÊM MÓN", err.message ?: "Không thể thêm món vào hóa đơn!")
                                    }
                                } finally {
                                    isProcessing = false
                                }
                            }
                        }
                    }

                    currentlyOpen -> {
                        if (voiceDeltas.isNotEmpty()) {
                            repository.mutateChiBanHangCart { current ->
                                current.toMutableMap().apply {
                                    voiceDeltas.forEach { (fid, d) ->
                                        val next = ((get(fid) ?: 0) + d).coerceAtLeast(0)
                                        if (next > 0) put(fid, next) else remove(fid)
                                    }
                                }
                            }
                            if (positiveAdditions.isNotEmpty()) {
                                phoneSaleTab = 1
                            }
                            if (actionSummaries.isNotEmpty()) {
                                onShowFlash(
                                    if (anyAutoCreated) "✨ ĐÃ TẠO MÓN MỚI & THÊM VÀO ĐƠN" else "🎙️ ĐÃ ĐƯA VÀO HÓA ĐƠN",
                                    actionSummaries.joinToString(", ")
                                )
                            }
                        }
                    }
                }

                if (parsed.isCheckoutCommand) {
                    val totalNow = repository.chiBanHangCart.value.values.sum()
                    if (currentlyOpen && !daChotTinhTien && totalNow > 0 && canTinhTien) {
                        executeChotTinhTien(false)
                    }
                }
            }
        }
    }

    val latestVoiceHandler by rememberUpdatedState(newValue = { spoken: String -> handleVoiceUtterance(spoken) })

    fun toggleContinuousVoiceListening() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        if (!useVoiceInput) return
        if (voiceState.isListening) {
            VoiceOrderPlatform.stopContinuousListening()
        } else {
            if (!canOpenAndOrder) {
                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền gọi món!")
                return
            }
            // Tự động mở bàn/đơn bán trước nếu chưa mở khi bắt đầu ghi âm nhập hóa đơn
            if (!isSellingOpen && !isOpeningSaleInFlight) {
                startOpeningSale(silentFlash = true)
                onShowFlash("🎙️ ĐÃ MỞ BÁN & BẬT MICRO", "Hãy đọc tên món & số lượng — món chưa có sẽ tự thêm vào dịch vụ!")
            }
            if (VoiceOrderPlatform.isSupported) {
                showManualVoiceBar = true
                com.kitsoft.quanlysan.voice.VoicePlatformBridge.updateCatalogHotwordsHint(menuList)
                VoiceOrderPlatform.startContinuousListening { utterance ->
                    latestVoiceHandler(utterance)
                }
            } else {
                showManualVoiceBar = !showManualVoiceBar
            }
        }
    }

    fun addByBarcode(code: String): Boolean {
        val c = code.trim()
        if (c.isBlank()) return false
        val mon = menuList.firstOrNull {
            (it.maVach.isNotBlank() && it.maVach == c) ||
                (it.maFood.isNotBlank() && it.maFood.equals(c, ignoreCase = true))
        } ?: return false
        if (!isSellingOpen && !isOpeningSaleInFlight) {
            startOpeningSale(initialCart = mapOf(mon.idFood to 1), silentFlash = true)
        } else {
            updateCartItem(mon.idFood, +1)
        }
        phoneSaleTab = 1
        onShowFlash("🔖 ĐÃ QUÉT MÃ", "+1 ${mon.tenFood}")
        return true
    }

    LaunchedEffect(searchKey, useBarcodeInput) {
        if (!useBarcodeInput) return@LaunchedEffect
        val k = searchKey.trim()
        if (k.length >= 6 && k.all { it.isLetterOrDigit() } && menuList.any { it.maVach == k }) {
            if (addByBarcode(k)) searchKey = ""
        }
    }

    val onScanBarcodeAction: () -> Unit = {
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

    fun undoVoiceLogChip(chip: VoiceOrderLogChip) {
        if (chip.idFood <= 0L || chip.deltaQty <= 0) {
            voiceLogs = voiceLogs.filterNot { it.id == chip.id }
            return
        }
        if (daChotTinhTien) {
            onShowFlash("ĐƠN ĐÃ TÍNH TIỀN", "Vui lòng bấm [Hủy] trên dòng món để hủy sau khi đã chốt Tính tiền.")
            return
        }
        repository.mutateChiBanHangCart { current ->
            val prev = current[chip.idFood] ?: 0
            val next = (prev - chip.deltaQty).coerceAtLeast(0)
            current.toMutableMap().apply {
                if (next > 0) put(chip.idFood, next) else remove(chip.idFood)
            }
        }
        voiceLogs = voiceLogs.filterNot { it.id == chip.id }
        val dishName = menuMap[chip.idFood]?.tenFood ?: "món"
        onShowFlash("↩ ĐÃ HOÀN TÁC", "Đã bớt -${chip.deltaQty} $dishName khỏi hóa đơn.")
    }

    val currentName = walkInBan?.tenBan?.ifBlank { walkInNameFallback } ?: walkInNameFallback
    val useTwoColumns = windowInfo.canSplitTwoPanes
    val useCompactTopBar = windowInfo.isPhone || windowInfo.widthDp < 920.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = windowInfo.screenPadding, vertical = if (windowInfo.isFoldableCover) 6.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (windowInfo.isFoldableCover) 6.dp else 8.dp)
    ) {
        // 1. THANH ĐIỀU KHIỂN CHỈ BÁN HÀNG: KHÁCH VÃNG LAI (ĐỔI TÊN) + DOANH THU + MICRO + MỞ BÁN / THU TIỀN
        PosCard(
            containerColor = MaterialTheme.colorScheme.surface,
            borderWidth = 0.dp,
            elevation = 3.5.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(
                    horizontal = if (windowInfo.isFoldableCover) 10.dp else 13.dp,
                    vertical = if (windowInfo.isFoldableCover) 8.dp else 10.dp
                ),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (useCompactTopBar) {
                    // ĐIỆN THOẠI / GẬP: Hàng 1 gồm Tên bàn (weight 1f) + Hủy lượt (nếu đang mở) + Nút Micro gọn
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = {
                                renameText = currentName
                                showRenameDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("🏷️", fontSize = 15.sp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = currentName,
                                        fontSize = if (windowInfo.isFoldableCover) 13.5.sp else 14.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            !isSellingOpen -> "⚪ Chưa mở bán"
                                            daChotTinhTien -> "🟠 Đã Tính tiền • Chờ thu"
                                            else -> "🟢 Đang lên đơn ($totalQty món)"
                                        },
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when {
                                            !isSellingOpen -> PosColors.TextMuted
                                            daChotTinhTien -> PosColors.Orange
                                            else -> PosColors.EmeraldDark
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Đổi tên bàn",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        if (isSellingOpen && (!daChotTinhTien || totalQty == 0)) {
                            OutlinedButton(
                                onClick = { cancelOpenSale() },
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp),
                                modifier = Modifier.height(38.dp)
                            ) {
                                Text(
                                    text = if (daChotTinhTien) "Đóng" else "Hủy",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.TextSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        // Nút Micro gọi món liên tục gọn gàng không bị ép giãn (chỉ hiện khi bật trong Cài đặt)
                        if (useVoiceInput) {
                            if (voiceState.isListening) {
                                Button(
                                    onClick = { toggleContinuousVoiceListening() },
                                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = if (windowInfo.isFoldableCover) 8.dp else 11.dp, vertical = 6.dp),
                                    modifier = Modifier.height(38.dp)
                                ) {
                                    Icon(Icons.Default.GraphicEq, contentDescription = "Đang nghe", modifier = Modifier.size(17.dp))
                                    if (!windowInfo.isFoldableCover) {
                                        Spacer(Modifier.width(4.dp))
                                        Text("Dừng", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { toggleContinuousVoiceListening() },
                                    enabled = canOpenAndOrder,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                                    ),
                                    contentPadding = PaddingValues(horizontal = if (windowInfo.isFoldableCover) 8.dp else 11.dp, vertical = 6.dp),
                                    modifier = Modifier.height(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = "Micro gọi món",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    if (!windowInfo.isFoldableCover) {
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Micro",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Hàng 2 gọn: Doanh thu hôm nay + nút MỞ BÁN khi chưa mở (khi đang mở đã có thanh đáy / khung phải)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Hôm nay: ${formatMoney(kpi.daThuHomNay)} (${kpi.soDonDaThu} đơn)",
                            fontSize = if (windowInfo.isFoldableCover) 11.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.EmeraldDark,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Bạn thu: ${formatMoney(myTodayRevenue)}",
                            fontSize = if (windowInfo.isFoldableCover) 11.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.Blue,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    if (!isSellingOpen && canOpenAndOrder) {
                        Button(
                            onClick = { startOpeningSale() },
                            enabled = !isProcessing,
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("MỞ BÁN ĐƠN MỚI", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                        }
                    }
                } else {
                    // MÁY TÍNH / TABLET NGANG RỘNG (>= 920dp): Đầy đủ trên 1 hàng ngang
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = {
                                renameText = currentName
                                showRenameDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text("🏷️", fontSize = 17.sp)
                                Column {
                                    Text(
                                        text = currentName,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            !isSellingOpen -> "⚪ Chưa mở bán • Chạm để đổi tên"
                                            daChotTinhTien -> "🟠 Đã Tính tiền • Chờ khách kiểm đơn & Thu tiền"
                                            else -> "🟢 Đang gọi món nháp"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when {
                                            !isSellingOpen -> PosColors.TextMuted
                                            daChotTinhTien -> PosColors.Orange
                                            else -> PosColors.EmeraldDark
                                        }
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Đổi tên bàn",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                    Text("Doanh thu hôm nay", fontSize = 10.5.sp, color = PosColors.TextMuted)
                                    Text(
                                        text = "${formatMoney(kpi.daThuHomNay)} (${kpi.soDonDaThu} đơn)",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.EmeraldDark
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = PosColors.BlueBg.copy(alpha = 0.5f)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                    Text("Doanh thu của bạn (${currentUser?.tenNhanVien ?: "NV"})", fontSize = 10.5.sp, color = PosColors.TextMuted)
                                    Text(
                                        text = formatMoney(myTodayRevenue),
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.Blue
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (useVoiceInput) {
                                if (voiceState.isListening) {
                                    Button(
                                        onClick = { toggleContinuousVoiceListening() },
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                                    ) {
                                        Icon(Icons.Default.GraphicEq, contentDescription = "Đang thu âm liên tục", modifier = Modifier.size(19.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Đang nghe (Dừng)", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { toggleContinuousVoiceListening() },
                                        enabled = canOpenAndOrder,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Mic,
                                            contentDescription = "Micro gọi món liên tục",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Micro gọi món",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            if (!isSellingOpen) {
                                Button(
                                    onClick = { startOpeningSale() },
                                    enabled = !isProcessing && canOpenAndOrder,
                                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("MỞ BÁN", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                }
                            } else {
                                if (!daChotTinhTien || totalQty == 0) {
                                    OutlinedButton(
                                        onClick = { cancelOpenSale() },
                                        enabled = !isProcessing,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
                                    ) {
                                        Text(
                                            text = if (daChotTinhTien) "Đóng lượt" else "Hủy lượt",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PosColors.TextSecondary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                if (!daChotTinhTien) {
                                    Button(
                                        onClick = { executeChotTinhTien(false) },
                                        enabled = !isProcessing && totalQty > 0 && canTinhTien,
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Orange),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                                    ) {
                                        Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (totalQty > 0 && !com.kitsoft.quanlysan.config.OperatingMode.thuTienNhanh)
                                                "TÍNH TIỀN • ${formatMoney(finalTotalMoney)}" else "TÍNH TIỀN",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    if (com.kitsoft.quanlysan.config.OperatingMode.thuTienNhanh && canTinhTien && canCollectMoney) {
                                        Button(
                                            onClick = { executeChotTinhTien(true) },
                                            enabled = !isProcessing && totalQty > 0,
                                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.EmeraldDark),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                                        ) {
                                            Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = if (totalQty > 0) "THU NHANH • ${formatMoney(finalTotalMoney)}" else "THU NHANH",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = { openConfirmCollectDialog() },
                                        enabled = !isProcessing && totalQty > 0 && canCollectMoney,
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.EmeraldDark),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                                    ) {
                                        Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (totalQty > 0) "THU TIỀN • ${formatMoney(finalTotalMoney)}" else "THU TIỀN",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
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

        // 1B. THANH TRẠNG THÁI MICRO THU ÂM LIÊN TỤC & KẾT QUẢ PHÂN TÍCH GIỌNG NÓI
        if (useVoiceInput && (voiceState.isListening || showManualVoiceBar || voiceLogs.isNotEmpty() || !voiceState.errorMessage.isNullOrBlank())) {
            VoiceOrderLiveStrip(
                voiceState = voiceState,
                voiceLogs = voiceLogs,
                manualVoiceInput = manualVoiceInput,
                showManualInput = voiceState.isListening || showManualVoiceBar,
                canManageCatalog = canManageCatalog,
                daChotTinhTien = daChotTinhTien,
                onManualInputChange = { manualVoiceInput = it },
                onSubmitManualInput = {
                    val text = manualVoiceInput.trim()
                    if (text.isNotEmpty()) {
                        manualVoiceInput = ""
                        handleVoiceUtterance(text)
                    }
                },
                onToggleMic = { toggleContinuousVoiceListening() },
                onToggleManualBox = { showManualVoiceBar = !showManualVoiceBar },
                onUndoChip = { chip -> undoVoiceLogChip(chip) },
                onEditDishFromChip = { chip ->
                    val target = menuMap[chip.idFood] ?: repository.menuList.value.firstOrNull { it.idFood == chip.idFood }
                    if (target != null && canManageCatalog) {
                        editingCatalogMon = target
                    }
                },
                onCreateDishFromChip = { chip ->
                    prefillAddDishName = chip.unmatchedRawName
                    pendingAutoAddQtyAfterCreate = chip.unmatchedSuggestedQty.coerceAtLeast(1)
                    voiceLogs = voiceLogs.filterNot { it.id == chip.id }
                    showAddDishDialog = true
                },
                onClearLogs = { voiceLogs = emptyList() },
                onCloseStrip = {
                    if (voiceState.isListening) {
                        VoiceOrderPlatform.stopContinuousListening()
                    }
                    showManualVoiceBar = false
                    voiceLogs = emptyList()
                }
            )
        }

        // 2. KHI MỞ BÁN: CHIA 2 BẢNG (TRÁI = BẢNG MÓN BÁN MỖI HÀNG 1 MÓN CÓ ICON '+' | PHẢI = MÓN ĐÃ CHỌN)
        if (isSellingOpen) {
            val leftTablePane: @Composable (Modifier) -> Unit = { m ->
                ChiBanHangMenuTablePane(
                    menuList = filteredMenu,
                    categories = dynamicCategories,
                    selectedCategory = selectedCategory,
                    onSelectCategory = { selectedCategory = it },
                    searchKey = searchKey,
                    onSearchChange = { searchKey = it },
                    cartQuantities = cartQuantities,
                    canManageCatalog = canManageCatalog,
                    useVoiceInput = useVoiceInput,
                    useBarcodeInput = useBarcodeInput,
                    isVoiceListening = voiceState.isListening,
                    onToggleVoice = { toggleContinuousVoiceListening() },
                    onScanBarcode = onScanBarcodeAction,
                    onAddOne = { mon ->
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        val qtyBefore = repository.chiBanHangCart.value[mon.idFood] ?: 0
                        updateCartItem(mon.idFood, +1)
                        val qtyAfter = repository.chiBanHangCart.value[mon.idFood] ?: 0
                        if (qtyAfter > qtyBefore) {
                            val effectiveGia = repository.chiBanHangPrices.value[mon.idFood] ?: mon.donGia
                            if (effectiveGia <= 0L) {
                                editingPriceMon = mon.copy(donGia = 0L)
                            }
                        }
                    },
                    onCreateDish = {
                        prefillAddDishName = ""
                        pendingAutoAddQtyAfterCreate = 0
                        showAddDishDialog = true
                    },
                    modifier = m
                )
            }

            val rightSelectedPane: @Composable (Modifier) -> Unit = { m ->
                ChiBanHangSelectedTablePane(
                    tableName = currentName,
                    daChotTinhTien = daChotTinhTien,
                    selectedEntries = selectedEntries,
                    highlightZeroPriceRows = highlightZeroPriceRows,
                    previewKmLines = previewKmLines,
                    totalQty = totalQty,
                    subtotalMoney = subtotalMoney,
                    discountMoney = discountMoney,
                    finalTotalMoney = finalTotalMoney,
                    activePromos = activePromos,
                    selectedKmId = selectedKmId,
                    onSelectPromo = { selectedKmId = it },
                    paymentMethod = paymentMethod,
                    onSelectPaymentMethod = { paymentMethod = it },
                    isProcessing = isProcessing,
                    canTinhTien = canTinhTien,
                    canCollectMoney = canCollectMoney,
                    canManageCatalog = canManageCatalog,
                    lastPaidReceipt = lastPaidReceipt,
                    onUpdateQty = { idFood, delta -> updateCartItem(idFood, delta) },
                    onEditPrice = { mon -> editingPriceMon = mon },
                    onEditCatalogMon = { mon ->
                        val originalMon = menuMap[mon.idFood] ?: mon
                        editingCatalogMon = originalMon
                    },
                    onRemoveOrCancelItem = { mon, qty ->
                        if (daChotTinhTien) {
                            // Chỉ khi đã Tính tiền mới yêu cầu lý do hủy và ghi vào Thống kê Hủy món
                            if (!SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền hủy món!")
                            } else {
                                cancellingDefaultQty = qty.toDouble()
                                cancellingCartItem = mon to qty
                            }
                        } else {
                            // Trước khi Tính tiền: xóa món nháp bình thường
                            updateCartItem(mon.idFood, -qty)
                        }
                    },
                    onClearCart = {
                        if (!daChotTinhTien) {
                            selectedKmId = 0L
                            repository.updateChiBanHangCart(emptyMap())
                        }
                    },
                    onRequestChotTinhTien = { executeChotTinhTien(false) },
                    onRequestQuickCollect = { executeChotTinhTien(true) },
                    onRequestCollectMoney = { openConfirmCollectDialog() },
                    onPrintCurrentReceipt = {
                        activePrintCopies = ShopPreferences.printCopiesTinhTien.coerceAtLeast(1)
                        activePrintReceipt = buildChiBanHangReceipt(
                            daThuTien = false,
                            tableName = currentName,
                            entries = selectedEntries.toList(),
                            subtotal = subtotalMoney,
                            discount = discountMoney,
                            kmName = if (discountMoney > 0L) (selectedPromo?.tenKm ?: "") else "",
                            total = finalTotalMoney,
                            methodLabel = if (paymentMethod == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt",
                            cashierName = currentUser?.tenNhanVien ?: currentUser?.tenDangNhap ?: ""
                        )
                    },
                    onPrintLastPaidReceipt = { rec ->
                        activePrintCopies = ShopPreferences.printCopiesThuTien.coerceAtLeast(1)
                        activePrintReceipt = buildReceiptFromLastPaid(rec)
                    },
                    hideBottomActionRow = !useTwoColumns,
                    modifier = m
                )
            }

            if (useTwoColumns) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    leftTablePane(Modifier.weight(0.53f).fillMaxHeight())
                    rightSelectedPane(Modifier.weight(0.47f).fillMaxHeight())
                }
            } else {
                // ĐIỆN THOẠI & MÀN HÌNH GẬP NGOÀI: Chuyển tab toàn màn hình (Chọn món | Hóa đơn) + Thanh chốt đơn cố định đáy
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val tabs = listOf(
                            0 to "🍽️ Chọn món (${filteredMenu.size})",
                            1 to if (totalQty > 0) "🛒 Hóa đơn ($totalQty)" else "🛒 Hóa đơn"
                        )
                        tabs.forEach { (idx, label) ->
                            val sel = phoneSaleTab == idx
                            Surface(
                                onClick = { phoneSaleTab = idx },
                                shape = RoundedCornerShape(8.dp),
                                color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = if (windowInfo.isFoldableCover) 12.sp else 13.sp,
                                    fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (sel) Color.White else PosColors.TextSecondary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (phoneSaleTab == 0) {
                        leftTablePane(Modifier.fillMaxSize())
                    } else {
                        rightSelectedPane(Modifier.fillMaxSize())
                    }
                }

                // Thanh chốt đơn cố định đáy dành cho Điện thoại & Điện thoại gập ngoài (không bao giờ bị che hay kéo giãn)
                PosCard(
                    containerColor = MaterialTheme.colorScheme.surface,
                    borderColor = if (daChotTinhTien) PosColors.Orange.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
                    elevation = 3.dp
                ) {
                    val showQuickCollect = !daChotTinhTien && com.kitsoft.quanlysan.config.OperatingMode.thuTienNhanh && canTinhTien && canCollectMoney
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(
                            horizontal = if (windowInfo.isFoldableCover) 9.dp else 11.dp,
                            vertical = 8.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f).clickable { phoneSaleTab = if (phoneSaleTab == 0) 1 else 0 }
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (totalQty > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "$totalQty",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (totalQty > 0) Color.White else PosColors.TextMuted
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = if (discountMoney > 0L) "Tổng (đã giảm -${formatMoney(discountMoney)})" else if (phoneSaleTab == 0) "Chạm xem hóa đơn" else "Tổng thanh toán",
                                        fontSize = 10.5.sp,
                                        color = if (discountMoney > 0L) PosColors.Amber else PosColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = formatMoney(finalTotalMoney),
                                        fontSize = if (windowInfo.isFoldableCover) 16.sp else 18.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.Rose,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (!showQuickCollect) {
                                if (!daChotTinhTien) {
                                    Button(
                                        onClick = { executeChotTinhTien(false) },
                                        enabled = !isProcessing && totalQty > 0 && canTinhTien,
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Orange),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.height(44.dp)
                                    ) {
                                        Text(
                                            text = if (isProcessing) "..." else "🧾 TÍNH TIỀN",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedIconButton(
                                            onClick = {
                                                activePrintCopies = ShopPreferences.printCopiesTinhTien.coerceAtLeast(1)
                                                activePrintReceipt = buildChiBanHangReceipt(
                                                    daThuTien = false,
                                                    tableName = currentName,
                                                    entries = selectedEntries.toList(),
                                                    subtotal = subtotalMoney,
                                                    discount = discountMoney,
                                                    kmName = if (discountMoney > 0L) (selectedPromo?.tenKm ?: "") else "",
                                                    total = finalTotalMoney,
                                                    methodLabel = if (paymentMethod == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt",
                                                    cashierName = currentUser?.tenNhanVien ?: currentUser?.tenDangNhap ?: ""
                                                )
                                            },
                                            enabled = !isProcessing && totalQty > 0,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, PosColors.Orange.copy(alpha = 0.6f)),
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(Icons.Default.Print, contentDescription = "Xem & In phiếu", tint = PosColors.Orange, modifier = Modifier.size(19.dp))
                                        }
                                        Button(
                                            onClick = { openConfirmCollectDialog() },
                                            enabled = !isProcessing && totalQty > 0 && canCollectMoney,
                                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.EmeraldDark),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                            modifier = Modifier.height(44.dp)
                                        ) {
                                            Text(
                                                text = if (isProcessing) "..." else "💵 THU TIỀN",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (showQuickCollect) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { executeChotTinhTien(false) },
                                    enabled = !isProcessing && totalQty > 0 && canTinhTien,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.2.dp, PosColors.Orange),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Orange),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f).height(44.dp)
                                ) {
                                    Text(
                                        text = if (isProcessing) "..." else "🧾 TÍNH TIỀN",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = { executeChotTinhTien(true) },
                                    enabled = !isProcessing && totalQty > 0,
                                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.EmeraldDark),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f).height(44.dp)
                                ) {
                                    Text(
                                        text = if (isProcessing) "..." else "⚡ THU NHANH",
                                        fontSize = 12.5.sp,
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
        } else {
            ChiBanHangIdleAndLastReceiptView(
                tableName = currentName,
                lastPaidReceipt = lastPaidReceipt,
                isProcessing = isProcessing,
                canOpenAndOrder = canOpenAndOrder,
                useVoiceInput = useVoiceInput,
                isVoiceListening = voiceState.isListening,
                onOpenSale = { startOpeningSale() },
                onStartVoiceSale = { toggleContinuousVoiceListening() },
                onRepeatLastOrder = { rec ->
                    val map = rec.items
                        .filter { !it.isKhuyenMaiLine }
                        .associate { it.idFood to it.soLuong.toInt().coerceAtLeast(1) }
                        .filterKeys { it > 0L }
                    val priceMap = rec.items
                        .filter { !it.isKhuyenMaiLine && it.idFood > 0L }
                        .filter { menuMap[it.idFood]?.isGiaDong == true || it.donGia != (menuMap[it.idFood]?.donGia ?: it.donGia) }
                        .associate { it.idFood to it.donGia }
                    startOpeningSale(map)
                    if (priceMap.isNotEmpty()) repository.updateChiBanHangPrices(priceMap)
                },
                onPrintLastPaidReceipt = { rec ->
                    activePrintCopies = ShopPreferences.printCopiesThuTien.coerceAtLeast(1)
                    activePrintReceipt = buildReceiptFromLastPaid(rec)
                },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
    }

    // ==================== DIALOG XÁC NHẬN THU TIỀN (GIỚI HẠN 95% MÀN HÌNH + CUỘN MƯỢT) ====================
    if (showConfirmPayDialog) {
        val khachDua = khachDuaStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
        val tienThoi = (khachDua - finalTotalMoney).coerceAtLeast(0L)
        val collectorName = currentUser?.tenNhanVien ?: currentUser?.tenDangNhap ?: "Nhân viên"
        val smartCashSuggestions = remember(khachDuaStr) { buildSmartPriceCompletions(khachDuaStr) }
        val maxPayDialogHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)

        Dialog(
            onDismissRequest = { if (!isProcessing) showConfirmPayDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .systemBarsPadding()
                    .imePadding()
                    .fillMaxWidth(0.95f)
                    .widthIn(max = 500.dp)
                    .heightIn(max = maxPayDialogHeight),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header cố định trên cùng
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = PosColors.EmeraldDark)
                            Text("Xác nhận thu tiền", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        IconButton(
                            onClick = { if (!isProcessing) showConfirmPayDialog = false },
                            enabled = !isProcessing,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Đóng", tint = PosColors.TextMuted)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Nội dung cuộn mượt trong giới hạn 95% chiều cao màn hình
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PosColors.BlueBg.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Bàn / Đơn: $currentName", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "Tính doanh thu cho: $collectorName",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.Blue
                                )
                            }
                        }

                        // Tóm tắt các món đang thu + các dòng khuyến mãi tách theo từng món
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Chi tiết hóa đơn ($totalQty món):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary)
                                selectedEntries.forEach { (m, q) ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            text = "${m.tenFood} × $q",
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(formatMoney(m.donGia * q), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                if (previewKmLines.isNotEmpty()) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), color = PosColors.Amber.copy(alpha = 0.35f))
                                    previewKmLines.forEach { kmLine ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(
                                                text = "${kmLine.tenFood} × ${kmLine.soLuongHienThi}",
                                                fontSize = 12.sp,
                                                color = PosColors.Amber,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = formatMoney(kmLine.thanhTien),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PosColors.Amber
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (activePromos.isNotEmpty() || selectedKmId > 0L) {
                            com.kitsoft.quanlysan.ui.components.KhuyenMaiPickerButton(
                                activePromos = activePromos,
                                selectedKmId = selectedKmId,
                                subtotalBeforePromo = subtotalMoney,
                                currentDiscountMoney = discountMoney,
                                appliedKmLabel = selectedPromo?.tenKm.orEmpty(),
                                previewDiscountForPromo = { km -> km.tinhTienGiam(selectedEntries, subtotalMoney) },
                                onSelectPromo = { selectedKmId = it }
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterPill(
                                label = "💵 Tiền mặt",
                                selected = paymentMethod == "TIEN_MAT",
                                color = PosColors.Amber,
                                onClick = { paymentMethod = "TIEN_MAT" }
                            )
                            FilterPill(
                                label = "📲 Chuyển khoản",
                                selected = paymentMethod == "CHUYEN_KHOAN",
                                color = PosColors.Blue,
                                onClick = { paymentMethod = "CHUYEN_KHOAN" }
                            )
                        }

                        if (paymentMethod == "TIEN_MAT") {
                            OutlinedTextField(
                                value = khachDuaStr,
                                onValueChange = { khachDuaStr = it.filter { c -> c.isDigit() }.take(10) },
                                visualTransformation = MoneyThousandVisualTransformation,
                                label = { Text("Tiền khách đưa (tùy chọn tính thối)", fontSize = 12.sp) },
                                placeholder = { Text("VD: 100.000") },
                                suffix = { Text("đ", fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (smartCashSuggestions.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    smartCashSuggestions.forEach { suggested ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = PosColors.EmeraldBg,
                                            border = BorderStroke(1.dp, PosColors.Emerald),
                                            modifier = Modifier.clickable { khachDuaStr = suggested.toString() }
                                        ) {
                                            Text(
                                                text = formatMoneyDots(suggested),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PosColors.EmeraldDark,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (khachDua > 0L) {
                                Text(
                                    text = if (khachDua >= finalTotalMoney) "Tiền thối lại: ${formatMoney(tienThoi)}"
                                    else "Còn thiếu: ${formatMoney(finalTotalMoney - khachDua)}",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (khachDua >= finalTotalMoney) PosColors.EmeraldDark else PosColors.Rose
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        if (ShopPreferences.usePrinter) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "🖨️ Số phiếu in sau thu:",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val curCopies = ShopPreferences.printCopiesThuTien
                                    Surface(
                                        onClick = { if (curCopies > 0) ShopPreferences.savePrintCopiesThuTien(curCopies - 1) },
                                        shape = RoundedCornerShape(7.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("−", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = if (curCopies > 0) PosColors.EmeraldBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                        border = BorderStroke(1.dp, if (curCopies > 0) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Text(
                                            text = if (curCopies <= 0) "0 (Không in)" else "$curCopies phiếu",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (curCopies > 0) PosColors.EmeraldDark else PosColors.TextSecondary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Surface(
                                        onClick = { if (curCopies < 5) ShopPreferences.savePrintCopiesThuTien(curCopies + 1) },
                                        shape = RoundedCornerShape(7.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("+", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                        }
                                    }
                                }
                            }
                        }

                        if (discountMoney > 0L) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Tạm tính:", fontSize = 12.5.sp, color = PosColors.TextMuted)
                                Text(formatMoney(subtotalMoney), fontSize = 12.5.sp)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Khuyến mãi (${selectedPromo?.tenKm.orEmpty()}):", fontSize = 12.5.sp, color = PosColors.Amber)
                                Text("-${formatMoney(discountMoney)}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = PosColors.Amber)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("SỐ TIỀN THỰC THU:", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            Text(formatMoney(finalTotalMoney), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.Rose)
                        }

                        if (confirmPayError != null) {
                            Text(confirmPayError!!, color = PosColors.Rose, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Chân Dialog cố định không bao giờ bị đẩy ra ngoài màn hình
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { showConfirmPayDialog = false },
                            enabled = !isProcessing,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(0.9f).height(44.dp)
                        ) {
                            Text("Kiểm tra lại", fontSize = 12.5.sp, maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = { executeCollectPayment() },
                            enabled = !isProcessing,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.EmeraldDark),
                            modifier = Modifier.weight(1.3f).height(44.dp)
                        ) {
                            Text(
                                text = if (isProcessing) "Đang lưu..." else "✅ Xác nhận thu tiền",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            modifier = Modifier.systemBarsPadding().imePadding(),
            title = { Text("✏️ Đổi tên bàn bán hàng", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Mặc định là \"Khách vãng lai\". Bạn có thể đặt tên tùy ý (VD: Quầy chính, Khách lẻ, Bàn thu tiền...).",
                        fontSize = 12.5.sp,
                        color = PosColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { if (it.length <= 50) renameText = it },
                        label = { Text("Tên hiển thị") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = renameText.trim()
                        if (clean.isNotBlank()) {
                            val targetId = walkInSan?.idBan ?: 900L
                            scope.launch {
                                repository.renameBan(targetId, clean).onSuccess {
                                    showRenameDialog = false
                                    onShowFlash("ĐÃ ĐỔI TÊN", "Đổi tên bàn mặc định thành \"$clean\"")
                                }.onFailure { err ->
                                    onShowFlash("LỖI ĐỔI TÊN", err.message ?: "Không thể đổi tên!")
                                }
                            }
                        }
                    }
                ) { Text("Lưu tên", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showRenameDialog = false }) { Text("Hủy") }
            }
        )
    }

    if (showAddDishDialog) {
        DialogThemMonDichVu(
            repository = repository,
            initialTenMon = prefillAddDishName,
            onDismissRequest = {
                showAddDishDialog = false
                prefillAddDishName = ""
                pendingAutoAddQtyAfterCreate = 0
            },
            onMonCreated = { tenMon ->
                val autoQty = pendingAutoAddQtyAfterCreate
                prefillAddDishName = ""
                pendingAutoAddQtyAfterCreate = 0
                scope.launch {
                    repository.refreshMenu()
                    val created = repository.menuList.value.firstOrNull { it.tenFood.equals(tenMon, ignoreCase = true) }
                    if (created != null && autoQty > 0 && canOpenAndOrder && !daChotTinhTien) {
                        if (!isSellingOpen) {
                            startOpeningSale(mapOf(created.idFood to autoQty), silentFlash = true)
                        } else {
                            repository.mutateChiBanHangCart { current ->
                                current.toMutableMap().apply {
                                    put(created.idFood, (get(created.idFood) ?: 0) + autoQty)
                                }
                            }
                        }
                        onShowFlash("ĐÃ TẠO & ĐƯA VÀO ĐƠN", "Đã thêm món '$tenMon' và cộng +$autoQty vào hóa đơn!")
                    } else {
                        onShowFlash("ĐÃ THÊM MÓN", "Món '$tenMon' đã sẵn sàng để bán!")
                    }
                }
            }
        )
    }

    if (activePrintReceipt != null) {
        DialogInPhieuPos58(
            receipt = activePrintReceipt!!,
            initialCopies = activePrintCopies,
            onDismissRequest = { activePrintReceipt = null }
        )
    }

    if (editingCatalogMon != null) {
        val targetEdit = editingCatalogMon!!
        DialogThemMonDichVu(
            repository = repository,
            monToEdit = targetEdit,
            onDismissRequest = { editingCatalogMon = null },
            onMonCreated = { tenMon ->
                editingCatalogMon = null
                scope.launch {
                    repository.refreshMenu()
                    val refreshed = repository.menuList.value.firstOrNull { it.idFood == targetEdit.idFood }
                    if (refreshed != null && refreshed.donGia > 0L) {
                        val updatedPrices = repository.chiBanHangPrices.value.toMutableMap()
                        updatedPrices[refreshed.idFood] = refreshed.donGia
                        repository.updateChiBanHangPrices(updatedPrices)
                    }
                    onShowFlash("ĐÃ CẬP NHẬT MÓN", "Đã hiệu chỉnh món '$tenMon' vào thực đơn và hóa đơn!")
                }
            }
        )
    }

    if (editingPriceMon != null) {
        val target = editingPriceMon!!
        val qty = repository.chiBanHangCart.value[target.idFood] ?: 1
        val catalogMon = menuMap[target.idFood] ?: repository.menuList.value.firstOrNull { it.idFood == target.idFood }
        val catalogGia = catalogMon?.donGia ?: target.donGia
        val isSettingFixedPrice = catalogMon != null && !catalogMon.isGiaDong
        DialogSuaGiaMon(
            tenFood = target.tenFood,
            dviTinh = target.dviTinh,
            soLuong = qty.toDouble(),
            currentDonGia = target.donGia,
            defaultDonGia = catalogGia,
            isFixedCatalogPrice = isSettingFixedPrice,
            editingFoodId = target.idFood,
            catalogCandidates = menuList,
            onMapToCatalogMon = { selectedMon ->
                editingPriceMon = null
                val learnRes = com.kitsoft.quanlysan.voice.VoiceDictionaryManager.upsertPhraseCorrection(
                    wrongPhrase = target.tenFood,
                    correctPhrase = selectedMon.tenFood
                )
                repository.mutateChiBanHangCart { curr ->
                    val next = curr.toMutableMap()
                    val movedQty = (next.remove(target.idFood) ?: qty).coerceAtLeast(1)
                    next[selectedMon.idFood] = (next[selectedMon.idFood] ?: 0) + movedQty
                    next
                }
                repository.mutateChiBanHangPrices { curr ->
                    val next = curr.toMutableMap()
                    next.remove(target.idFood)
                    if (selectedMon.isGiaDong && !next.containsKey(selectedMon.idFood)) {
                        next[selectedMon.idFood] = selectedMon.donGia
                    }
                    next
                }
                lastVoiceOrderedMonId = selectedMon.idFood
                voiceLogs = voiceLogs.map { chip ->
                    if (chip.idFood == target.idFood) {
                        chip.copy(
                            idFood = selectedMon.idFood,
                            text = "🧠 \"${target.tenFood}\" ➔ +$qty ${selectedMon.tenFood}",
                            isAutoCreated = false
                        )
                    } else chip
                }
                scope.launch {
                    if (daChotTinhTien && walkInSan != null) {
                        val initialServerMap = serverItems.filter { !it.isKhuyenMaiLine }.mapNotNull { ct ->
                            val fid = if (ct.idFood > 0) ct.idFood else ct.idHdct
                            if (fid > 0) fid to ct.soLuongInt else null
                        }.toMap()
                        val latestCatalog = repository.menuList.value.ifEmpty { menuList }
                        repository.capNhatChiTietMon(
                            idBan = walkInSan.idBan,
                            selectedQuantities = repository.chiBanHangCart.value,
                            initialQuantities = initialServerMap,
                            serverChiTietMon = serverItems,
                            menuList = latestCatalog,
                            customPrices = repository.chiBanHangPrices.value
                        ).onSuccess {
                            syncFromServerDetail(walkInSan.idBan)
                        }
                    }
                    // Dọn sạch món tạm 0đ vừa bị tạo nhầm khỏi danh mục Thực đơn để không làm bẩn menu quán
                    if (catalogMon != null && catalogMon.donGia == 0L && !catalogMon.isGiaDong &&
                        catalogMon.idFood != selectedMon.idFood && canManageCatalog
                    ) {
                        repository.xoaMonDichVu(catalogMon.idFood)
                    }
                    onShowFlash(
                        if (learnRes?.syncedToDevRepoJson == true) "🧠 ĐÃ HỌC & GHI FILE JSON DỰ ÁN" else "🧠 ĐÃ GÁN MÓN & HỌC TỪ ĐIỂN",
                        "Lần sau đọc \"${target.tenFood}\" sẽ nhận ngay ${selectedMon.tenFood} (${formatMoney(selectedMon.donGia)})"
                    )
                }
            },
            onReportWrongRecognition = if ((catalogGia == 0L || target.donGia == 0L) && !(catalogMon?.isGiaDong ?: target.isGiaDong)) {
                {
                    editingPriceMon = null
                    val wrongName = target.tenFood
                    val wrongId = target.idFood
                    val rejectRes = com.kitsoft.quanlysan.voice.VoiceDictionaryManager.addRejectedPhrase(wrongName)

                    // 1. Gỡ ngay khỏi danh sách món đã chọn trên đơn hiện tại
                    repository.mutateChiBanHangCart { curr -> curr - wrongId }
                    repository.mutateChiBanHangPrices { curr -> curr - wrongId }
                    if (lastVoiceOrderedMonId == wrongId) lastVoiceOrderedMonId = 0L
                    voiceLogs = voiceLogs.filterNot { it.idFood == wrongId }

                    scope.launch {
                        // 2. Nếu đơn đã từng lưu tạm lên bảng chi_tiet_mon thì xóa dòng đó trước để mở khóa xóa Thực đơn
                        if (walkInSan != null) {
                            val savedCt = serverItems.firstOrNull { !it.isKhuyenMaiLine && it.idFood == wrongId }
                            if (savedCt != null) {
                                repository.xoaMon(
                                    idHdCt = savedCt.idHdct,
                                    idHdon = savedCt.idHdon,
                                    idBan = walkInSan.idBan,
                                    idFood = wrongId
                                )
                                syncFromServerDetail(walkInSan.idBan)
                            }
                        }
                        // 3. Xóa luôn món nhận diện sai khỏi danh sách Thực đơn của quán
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
                if (catalogMon != null && !catalogMon.isGiaDong && newGia > 0L && canManageCatalog) {
                    val isFixedUpdate = !catalogMon.isGiaDong
                    repository.mutateChiBanHangPrices { it + (target.idFood to newGia) }
                    scope.launch {
                        repository.suaMonDichVu(
                            idFood = catalogMon.idFood,
                            maFood = catalogMon.maFood,
                            tenFood = catalogMon.tenFood,
                            dviTinh = catalogMon.dviTinh,
                            donGia = newGia,
                            loai = catalogMon.loai,
                            ghiChu = catalogMon.ghiChu,
                            khungGio = catalogMon.khungGio == 1,
                            giaVon = catalogMon.giaVon,
                            slToiThieu = catalogMon.slToiThieu,
                            tenNcc = catalogMon.tenNcc,
                            quanLyTon = catalogMon.quanLyTon,
                            giaDong = catalogMon.isGiaDong,
                            hinhAnh = catalogMon.hinhAnh
                        ).onSuccess {
                            repository.mutateChiBanHangPrices { it - target.idFood }
                            onShowFlash(
                                if (isFixedUpdate) "ĐÃ CẬP NHẬT GIÁ MÓN" else "ĐÃ CẬP NHẬT GIÁ",
                                "${catalogMon.tenFood}: ${formatMoney(newGia)} / ${catalogMon.dviTinh.ifBlank { "Phần" }}"
                            )
                        }
                    }
                } else {
                    repository.mutateChiBanHangPrices { it + (target.idFood to newGia) }
                }
                if (daChotTinhTien && walkInSan != null) {
                    val savedCt = serverItems.firstOrNull { !it.isKhuyenMaiLine && it.idFood == target.idFood }
                    if (savedCt != null) {
                        scope.launch {
                            repository.capNhatGiaMon(
                                idHdCt = savedCt.idHdct,
                                idHdon = savedCt.idHdon,
                                donGia = newGia,
                                idBan = walkInSan.idBan,
                                idFood = target.idFood,
                                tenFood = target.tenFood,
                                dviTinh = target.dviTinh,
                                soLuong = savedCt.soLuong
                            ).onSuccess {
                                syncFromServerDetail(walkInSan.idBan)
                                onShowFlash("ĐÃ ĐỔI ĐƠN GIÁ", "Vui lòng bấm '🧾 Tính tiền' lại trước khi Thu tiền!")
                            }
                        }
                    }
                }
            }
        )
    }

    if (showCloseEmptyInvoiceDialog && walkInSan != null) {
        val targetBan = walkInSan
        EmptyInvoiceCloseDialog(
            targetName = targetBan.tenBan,
            isBusy = isProcessing,
            onDismiss = { showCloseEmptyInvoiceDialog = false },
            onConfirmClose = {
                showCloseEmptyInvoiceDialog = false
                isProcessing = true
                scope.launch {
                    try {
                        val res = repository.huyMoSan(targetBan.idBan)
                        if (res.isSuccess) {
                            daChotTinhTien = false
                            serverItems = emptyList()
                            selectedKmId = 0L
                            repository.updateChiBanHangCart(emptyMap())
                            onShowFlash("ĐÃ ĐÓNG HÓA ĐƠN", "Đã đóng hóa đơn trống của '${targetBan.tenBan}' (không đưa vào doanh thu).")
                        } else {
                            onShowFlash("KHÔNG THỂ ĐÓNG", res.exceptionOrNull()?.message ?: "Có lỗi xảy ra!")
                        }
                    } finally {
                        isProcessing = false
                    }
                }
            }
        )
    }

    if (cancellingCartItem != null) {
        val (mon, qty) = cancellingCartItem!!
        DialogHuyMon(
            tenFood = mon.tenFood,
            dviTinh = mon.dviTinh,
            soLuong = qty.toDouble(),
            thanhTien = mon.donGia * qty,
            defaultCancelQty = cancellingDefaultQty,
            isSubmitting = isCancellingCartItem,
            onDismiss = { cancellingCartItem = null },
            onConfirm = { lyDo, soLuongHuy ->
                val targetBan = walkInSan
                if (targetBan == null) {
                    cancellingCartItem = null
                    return@DialogHuyMon
                }
                isCancellingCartItem = true
                scope.launch {
                    val savedCt = serverItems.firstOrNull { !it.isKhuyenMaiLine && it.idFood == mon.idFood }
                    val res = repository.huyMon(
                        idHdCt = savedCt?.idHdct ?: 0L,
                        idHdon = savedCt?.idHdon ?: targetBan.idHdonHienTai,
                        idBan = targetBan.idBan,
                        idFood = mon.idFood,
                        lyDoHuy = lyDo,
                        soLuongHuy = soLuongHuy,
                        tenFood = mon.tenFood,
                        dviTinh = mon.dviTinh,
                        donGia = mon.donGia,
                        soLuong = qty.toDouble(),
                        tenBan = currentName
                    )
                    isCancellingCartItem = false
                    res.onSuccess {
                        cancellingCartItem = null
                        syncFromServerDetail(targetBan.idBan)
                        onShowFlash("ĐÃ HỦY MÓN", "Đã hủy ${formatQuantity(soLuongHuy)} ${mon.tenFood} (Lý do: $lyDo) • Đã lưu Thống kê Hủy món!")
                    }.onFailure { err ->
                        cancellingCartItem = null
                        onShowFlash("LỖI HỦY MÓN", err.message ?: "Không thể hủy món!")
                    }
                }
            }
        )
    }
}

/**
 * Bảng danh sách món bán bên trái (dạng Table: mỗi hàng 1 món, rà chuột đổi màu nền nhẹ toàn card, giữ nguyên border).
 */
@Composable
private fun ChiBanHangMenuTablePane(
    menuList: List<D_FOOD_MON>,
    categories: List<Pair<String, String>>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    searchKey: String,
    onSearchChange: (String) -> Unit,
    cartQuantities: Map<Long, Int>,
    canManageCatalog: Boolean,
    useVoiceInput: Boolean = true,
    useBarcodeInput: Boolean = false,
    isVoiceListening: Boolean,
    onToggleVoice: () -> Unit,
    onScanBarcode: () -> Unit = {},
    onAddOne: (D_FOOD_MON) -> Unit,
    onCreateDish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val priceColWidth = when {
        windowInfo.isFoldableCover -> 64.dp
        windowInfo.isNarrowPhone -> 74.dp
        else -> 88.dp
    }
    val addColWidth = if (windowInfo.isFoldableCover) 38.dp else 44.dp
    PosCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxSize().padding(if (windowInfo.isFoldableCover) 9.dp else 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🍽️ Bảng món bán (${menuList.size})", style = PosText.sectionTitle, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (canManageCatalog) {
                    TextButton(onClick = onCreateDish, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Thêm món", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PosSearchField(
                    value = searchKey,
                    onValueChange = onSearchChange,
                    placeholder = if (useBarcodeInput) "Tìm món / quét mã vạch..." else "Tìm nhanh tên món (không dấu)...",
                    modifier = Modifier.weight(1f)
                )
                if (useBarcodeInput) {
                    Surface(
                        onClick = onScanBarcode,
                        shape = RoundedCornerShape(10.dp),
                        color = PosColors.BlueBg,
                        border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.45f)),
                        modifier = Modifier.height(42.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = "Quét mã vạch",
                                tint = PosColors.Blue,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (useVoiceInput) {
                    Surface(
                        onClick = onToggleVoice,
                        shape = RoundedCornerShape(10.dp),
                        color = if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(
                            1.dp,
                            if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.height(42.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (windowInfo.isFoldableCover) 9.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isVoiceListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                                contentDescription = "Micro gọi món liên tục",
                                tint = if (isVoiceListening) Color.White else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            if (!windowInfo.isFoldableCover) {
                                Text(
                                    text = if (isVoiceListening) "Nghe" else "Nói",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isVoiceListening) Color.White else MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categories.forEach { (code, label) ->
                    FilterPill(
                        label = label,
                        selected = selectedCategory == code,
                        onClick = { onSelectCategory(code) }
                    )
                }
            }

            // Tiêu đề cột bảng (dạng Table)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("TÊN MÓN / HÀNG", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.TextMuted, maxLines = 1, modifier = Modifier.weight(1f))
                    Text("GIÁ", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.TextMuted, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(priceColWidth))
                    Text("THÊM", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.TextMuted, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(addColWidth))
                }
            }

            if (menuList.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyStateView(
                        title = "Không có món phù hợp",
                        subtitle = "Chạm Thêm món để tạo món bán mới.",
                        emoji = "☕",
                        actionLabel = if (canManageCatalog) "+ Thêm món" else null,
                        onActionClick = if (canManageCatalog) onCreateDish else null
                    )
                }
            } else {
                val menuListState = rememberLazyListState()
                LazyColumn(
                    state = menuListState,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .smartphoneVerticalDrag(menuListState)
                ) {
                    itemsIndexed(menuList, key = { _, it -> it.idFood }) { _, mon ->
                        val qty = cartQuantities[mon.idFood] ?: 0
                        val interactionSource = remember { MutableInteractionSource() }
                        val isHovered by interactionSource.collectIsHoveredAsState()
                        val cardBg = when {
                            isHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                            qty > 0 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                            else -> MaterialTheme.colorScheme.surface
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .hoverable(interactionSource)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (mon.hinhAnh.isNotBlank()) {
                                        com.kitsoft.quanlysan.ui.components.PosEntityThumbnail(
                                            imagePath = mon.hinhAnh,
                                            fallbackEmoji = mon.icon,
                                            size = 32.dp,
                                            cornerRadius = 8.dp,
                                            fallbackFontSize = 16.sp
                                        )
                                    } else {
                                        Text(mon.icon, fontSize = 18.sp)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = if (mon.favourite == 1) "⭐ ${mon.tenFood}" else mon.tenFood,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (qty > 0) {
                                                StatusPill(text = "x$qty", color = MaterialTheme.colorScheme.primary, filled = true, fontSize = 10f)
                                            }
                                        }
                                        val showStockOnRow = com.kitsoft.quanlysan.config.OperatingMode.demTon &&
                                            (com.kitsoft.quanlysan.config.AppConfig.isShopMode || !com.kitsoft.quanlysan.config.OperatingMode.dinhLuong) &&
                                            mon.coQuanLyTon
                                        Text(
                                            text = buildString {
                                                append(mon.dviTinh.ifBlank { "Phần" })
                                                append(" • ")
                                                append(mon.loai.ifBlank { "Hàng bán" })
                                                if (showStockOnRow) {
                                                    if (mon.slTon <= 0.0) append(" • ⛔ Hết hàng")
                                                    else append(" • Tồn: ${formatSo(mon.slTon)}")
                                                }
                                            },
                                            fontSize = 11.sp,
                                            color = when {
                                                showStockOnRow && mon.slTon <= 0.0 -> PosColors.Rose
                                                showStockOnRow && mon.sapHetShop -> PosColors.Amber
                                                else -> PosColors.TextMuted
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Text(
                                    text = formatMoney(mon.donGia),
                                    fontSize = if (windowInfo.isFoldableCover) 12.sp else 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.EmeraldDark,
                                    textAlign = TextAlign.End,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(priceColWidth).padding(end = 4.dp)
                                )

                                Box(modifier = Modifier.width(addColWidth), contentAlignment = Alignment.Center) {
                                    Surface(
                                        onClick = { onAddOne(mon) },
                                        shape = CircleShape,
                                        color = PosColors.Emerald,
                                        modifier = Modifier.size(if (windowInfo.isFoldableCover) 30.dp else 32.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = "Thêm +1 ${mon.tenFood}",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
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
    }
}

/**
 * Bảng món đã chọn bên phải (mỗi hàng 1 món, rà chuột đổi màu nền nhẹ toàn card, giữ nguyên border).
 */
@Composable
private fun ChiBanHangSelectedTablePane(
    tableName: String,
    daChotTinhTien: Boolean,
    selectedEntries: List<Pair<D_FOOD_MON, Int>>,
    highlightZeroPriceRows: Boolean = false,
    previewKmLines: List<D_FOOD_HDON_CTIET>,
    totalQty: Int,
    subtotalMoney: Long,
    discountMoney: Long,
    finalTotalMoney: Long,
    activePromos: List<D_KHUYEN_MAI>,
    selectedKmId: Long,
    onSelectPromo: (Long) -> Unit,
    paymentMethod: String,
    onSelectPaymentMethod: (String) -> Unit,
    isProcessing: Boolean,
    canTinhTien: Boolean,
    canCollectMoney: Boolean,
    canManageCatalog: Boolean = false,
    lastPaidReceipt: LastPaidReceiptInfo?,
    onUpdateQty: (Long, Int) -> Unit,
    onEditPrice: (D_FOOD_MON) -> Unit,
    onEditCatalogMon: (D_FOOD_MON) -> Unit = {},
    onRemoveOrCancelItem: (D_FOOD_MON, Int) -> Unit,
    onClearCart: () -> Unit,
    onRequestChotTinhTien: () -> Unit,
    onRequestQuickCollect: () -> Unit = {},
    onRequestCollectMoney: () -> Unit,
    onPrintCurrentReceipt: () -> Unit = {},
    onPrintLastPaidReceipt: (LastPaidReceiptInfo) -> Unit = {},
    hideBottomActionRow: Boolean = false,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val useTwoLineCartItem = windowInfo.isNarrowPhone || windowInfo.widthDp < 860.dp
    PosCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (daChotTinhTien) "🧾 Hóa đơn đã Tính tiền" else "🛒 Món đã chọn",
                        style = PosText.sectionTitle,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (totalQty > 0) {
                        Text(
                            text = "$totalQty món",
                            fontSize = 11.5.sp,
                            color = if (daChotTinhTien) PosColors.Orange else PosColors.TextMuted
                        )
                    }
                }
                if (daChotTinhTien) {
                    StatusPill(text = "ĐÃ TÍNH TIỀN", color = PosColors.Orange, filled = true)
                } else if (totalQty > 0) {
                    TextButton(onClick = onClearCart) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = PosColors.Rose, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Xóa hết", color = PosColors.Rose, fontSize = 12.sp)
                    }
                }
            }

            if (selectedEntries.isEmpty()) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.weight(if (lastPaidReceipt != null) 0.40f else 1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyStateView(
                            title = "Chưa có món nào trong đơn",
                            subtitle = "",
                            emoji = "🛒"
                        )
                    }
                    if (lastPaidReceipt != null) {
                        LastPaidReceiptCard(
                            receipt = lastPaidReceipt,
                            onPrintReceipt = { onPrintLastPaidReceipt(lastPaidReceipt) },
                            modifier = Modifier.weight(0.60f).fillMaxWidth()
                        )
                    }
                }
            } else {
                val selectedListState = rememberLazyListState()
                LaunchedEffect(selectedEntries.size) {
                    if (selectedEntries.isNotEmpty()) {
                        runCatching { selectedListState.animateScrollToItem(selectedEntries.lastIndex) }
                    }
                }
                LazyColumn(
                    state = selectedListState,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .smartphoneVerticalDrag(selectedListState)
                ) {
                    items(selectedEntries, key = { it.first.idFood }) { (mon, qty) ->
                        val interactionSource = remember { MutableInteractionSource() }
                        val isHovered by interactionSource.collectIsHoveredAsState()
                        val isMissingPriceRow = highlightZeroPriceRows && mon.donGia <= 0L
                        val cardBg = when {
                            isMissingPriceRow -> PosColors.Rose.copy(alpha = 0.12f)
                            isHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                            else -> MaterialTheme.colorScheme.surface
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cardBg,
                            border = BorderStroke(
                                if (isMissingPriceRow) 1.5.dp else 1.dp,
                                if (isMissingPriceRow) PosColors.Rose else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth().hoverable(interactionSource)
                        ) {
                            if (useTwoLineCartItem) {
                                // Bố cục 2 dòng thoáng sạch cho Điện thoại & Điện thoại gập (tên món và nút không bao giờ bị ép)
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = mon.tenFood,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = formatMoney(mon.donGia * qty),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PosColors.EmeraldDark,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        val isFixedZeroPrice = !mon.isGiaDong && mon.donGia == 0L
                                        val canEditRowPrice = mon.isGiaDong || isFixedZeroPrice
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp)
                                                .then(if (canEditRowPrice) Modifier.clickable { onEditPrice(mon) } else Modifier)
                                        ) {
                                            if (isFixedZeroPrice) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = "0 đ",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = PosColors.TextMuted,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                    Surface(
                                                        onClick = { onEditPrice(mon) },
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                        ) {
                                                            Icon(Icons.Default.Edit, contentDescription = "Sửa giá", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(11.dp))
                                                            Text(
                                                                text = "Sửa giá",
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.primary,
                                                                maxLines = 1,
                                                                softWrap = false
                                                            )
                                                        }
                                                    }
                                                }
                                            } else if (mon.isGiaDong) {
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
                                                            text = if (mon.donGia > 0L) formatMoney(mon.donGia) else "Nhập giá",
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
                                                    text = "${formatMoney(mon.donGia)} / ${mon.dviTinh.ifBlank { "Phần" }}",
                                                    fontSize = 11.sp,
                                                    color = PosColors.TextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(
                                                shape = RoundedCornerShape(7.dp),
                                                color = PosColors.RoseBg,
                                                modifier = Modifier.size(30.dp).clickable { onUpdateQty(mon.idFood, -1) }
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Default.Remove, contentDescription = "Giảm", tint = PosColors.Rose, modifier = Modifier.size(15.dp))
                                                }
                                            }
                                            Text(
                                                text = "$qty",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.widthIn(min = 24.dp)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(7.dp),
                                                color = PosColors.Emerald,
                                                modifier = Modifier.size(30.dp).clickable { onUpdateQty(mon.idFood, +1) }
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Default.Add, contentDescription = "Tăng", tint = Color.White, modifier = Modifier.size(15.dp))
                                                }
                                            }

                                            if (daChotTinhTien) {
                                                Surface(
                                                    onClick = { onRemoveOrCancelItem(mon, qty) },
                                                    shape = RoundedCornerShape(7.dp),
                                                    color = PosColors.RoseBg,
                                                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.4f))
                                                ) {
                                                    Text(
                                                        text = "Hủy",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = PosColors.Rose,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                    )
                                                }
                                            } else {
                                                IconButton(
                                                    onClick = { onRemoveOrCancelItem(mon, qty) },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa nháp", tint = PosColors.TextSecondary, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val isFixedZeroPriceDesktop = !mon.isGiaDong && mon.donGia == 0L
                                    val canEditDesktopPrice = mon.isGiaDong || isFixedZeroPriceDesktop
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(if (canEditDesktopPrice) Modifier.clickable { onEditPrice(mon) } else Modifier)
                                    ) {
                                        Text(
                                            text = mon.tenFood,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isFixedZeroPriceDesktop) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(top = 3.dp)
                                            ) {
                                                Text(
                                                    text = "0 đ / ${mon.dviTinh.ifBlank { "Phần" }}",
                                                    fontSize = 11.sp,
                                                    color = PosColors.TextMuted,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                                Surface(
                                                    onClick = { onEditPrice(mon) },
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Edit,
                                                            contentDescription = "Sửa giá",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Text(
                                                            text = "Sửa giá",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                }
                                            }
                                        } else if (mon.isGiaDong) {
                                            Surface(
                                                onClick = { onEditPrice(mon) },
                                                shape = RoundedCornerShape(6.dp),
                                                color = PosColors.Amber.copy(alpha = 0.14f),
                                                border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.45f)),
                                                modifier = Modifier.padding(top = 3.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Edit,
                                                        contentDescription = "Đổi giá",
                                                        tint = PosColors.Amber,
                                                        modifier = Modifier.size(11.dp)
                                                    )
                                                    Text(
                                                        text = if (mon.donGia > 0L) {
                                                            "${formatMoney(mon.donGia)} / ${mon.dviTinh.ifBlank { "Phần" }}"
                                                        } else {
                                                            "Nhập giá / ${mon.dviTinh.ifBlank { "Phần" }}"
                                                        },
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
                                                text = "${formatMoney(mon.donGia)} / ${mon.dviTinh.ifBlank { "Phần" }}",
                                                fontSize = 11.sp,
                                                color = PosColors.TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Surface(
                                            shape = RoundedCornerShape(7.dp),
                                            color = PosColors.RoseBg,
                                            modifier = Modifier.size(28.dp).clickable { onUpdateQty(mon.idFood, -1) }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.Remove, contentDescription = "Giảm", tint = PosColors.Rose, modifier = Modifier.size(15.dp))
                                            }
                                        }
                                        Text(
                                            text = "$qty",
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.widthIn(min = 24.dp)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(7.dp),
                                            color = PosColors.Emerald,
                                            modifier = Modifier.size(28.dp).clickable { onUpdateQty(mon.idFood, +1) }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.Add, contentDescription = "Tăng", tint = Color.White, modifier = Modifier.size(15.dp))
                                            }
                                        }
                                    }

                                    Text(
                                        text = formatMoney(mon.donGia * qty),
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.EmeraldDark,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.widthIn(min = 82.dp)
                                    )

                                    if (daChotTinhTien) {
                                        Surface(
                                            onClick = { onRemoveOrCancelItem(mon, qty) },
                                            shape = RoundedCornerShape(7.dp),
                                            color = PosColors.RoseBg,
                                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.4f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Hủy món", tint = PosColors.Rose, modifier = Modifier.size(13.dp))
                                                Text("Hủy", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose)
                                            }
                                        }
                                    } else {
                                        IconButton(
                                            onClick = { onRemoveOrCancelItem(mon, qty) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa nháp", tint = PosColors.TextSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    items(previewKmLines, key = { "km_line_${it.idFood}" }) { kmLine ->
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = PosColors.Amber.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = kmLine.tenFood,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PosColors.Amber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${kmLine.soLuongHienThi} ${kmLine.dviTinh.ifBlank { "Phần" }} × ${formatMoney(kmLine.donGia)}",
                                        fontSize = 11.sp,
                                        color = PosColors.TextMuted
                                    )
                                }
                                Text(
                                    text = formatMoney(kmLine.thanhTien),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.Amber
                                )
                            }
                        }
                    }
                }
            }

            if ((activePromos.isNotEmpty() || selectedKmId > 0L) && selectedEntries.isNotEmpty()) {
                val appliedKmName = remember(activePromos, selectedKmId) {
                    activePromos.firstOrNull { it.idKm == selectedKmId }?.tenKm.orEmpty()
                }
                com.kitsoft.quanlysan.ui.components.KhuyenMaiPickerButton(
                    activePromos = activePromos,
                    selectedKmId = selectedKmId,
                    subtotalBeforePromo = subtotalMoney,
                    currentDiscountMoney = discountMoney,
                    appliedKmLabel = appliedKmName,
                    previewDiscountForPromo = { km -> km.tinhTienGiam(selectedEntries, subtotalMoney) },
                    onSelectPromo = onSelectPromo
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterPill(
                    label = "💵 Tiền mặt",
                    selected = paymentMethod == "TIEN_MAT",
                    color = PosColors.Amber,
                    onClick = { onSelectPaymentMethod("TIEN_MAT") }
                )
                FilterPill(
                    label = "📲 Chuyển khoản",
                    selected = paymentMethod == "CHUYEN_KHOAN",
                    color = PosColors.Blue,
                    onClick = { onSelectPaymentMethod("CHUYEN_KHOAN") }
                )
            }
            if (!hideBottomActionRow) {
                val stackActions = windowInfo.widthDp < 960.dp
                if (stackActions) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (discountMoney > 0L) "Tổng (giảm -${formatMoney(discountMoney)})" else "Tổng cộng",
                                fontSize = 12.sp,
                                color = if (discountMoney > 0L) PosColors.Amber else PosColors.TextMuted,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatMoney(finalTotalMoney),
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PosColors.Rose,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (!daChotTinhTien) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onRequestChotTinhTien,
                                    enabled = !isProcessing && totalQty > 0 && canTinhTien,
                                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Orange),
                                    shape = RoundedCornerShape(11.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f).height(46.dp)
                                ) {
                                    Text(if (isProcessing) "..." else "🧾 TÍNH TIỀN", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                }
                                if (com.kitsoft.quanlysan.config.OperatingMode.thuTienNhanh && canTinhTien && canCollectMoney) {
                                    Button(
                                        onClick = onRequestQuickCollect,
                                        enabled = !isProcessing && totalQty > 0,
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.EmeraldDark),
                                        shape = RoundedCornerShape(11.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                        modifier = Modifier.weight(1f).height(46.dp)
                                    ) {
                                        Text(if (isProcessing) "..." else "⚡ THU NHANH", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        } else {
                            Button(
                                onClick = onRequestCollectMoney,
                                enabled = !isProcessing && totalQty > 0 && canCollectMoney,
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.EmeraldDark),
                                shape = RoundedCornerShape(11.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Text(if (isProcessing) "Đang thu..." else "💵 THU TIỀN", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            if (discountMoney > 0L) {
                                Text(
                                    text = "Tạm tính ${formatMoney(subtotalMoney)} • Giảm -${formatMoney(discountMoney)}",
                                    fontSize = 11.5.sp,
                                    color = PosColors.Amber,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Text("Tổng cộng", fontSize = 12.sp, color = PosColors.TextMuted)
                            }
                            Text(
                                text = formatMoney(finalTotalMoney),
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PosColors.Rose
                            )
                        }
                        if (!daChotTinhTien) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onRequestChotTinhTien,
                                    enabled = !isProcessing && totalQty > 0 && canTinhTien,
                                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Orange),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(if (isProcessing) "Đang chốt..." else "🧾 TÍNH TIỀN", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                }
                                if (com.kitsoft.quanlysan.config.OperatingMode.thuTienNhanh && canTinhTien && canCollectMoney) {
                                    Button(
                                        onClick = onRequestQuickCollect,
                                        enabled = !isProcessing && totalQty > 0,
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.EmeraldDark),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(if (isProcessing) "..." else "⚡ THU NHANH", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    onClick = onPrintCurrentReceipt,
                                    enabled = !isProcessing && totalQty > 0,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.2.dp, PosColors.Orange),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Orange),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("In phiếu", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = onRequestCollectMoney,
                                    enabled = !isProcessing && totalQty > 0 && canCollectMoney,
                                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.EmeraldDark),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(if (isProcessing) "Đang thu..." else "💵 THU TIỀN", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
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
private fun ChiBanHangIdleAndLastReceiptView(
    tableName: String,
    lastPaidReceipt: LastPaidReceiptInfo?,
    isProcessing: Boolean,
    canOpenAndOrder: Boolean,
    useVoiceInput: Boolean = true,
    isVoiceListening: Boolean,
    onOpenSale: () -> Unit,
    onStartVoiceSale: () -> Unit,
    onRepeatLastOrder: (LastPaidReceiptInfo) -> Unit,
    onPrintLastPaidReceipt: (LastPaidReceiptInfo) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    if (lastPaidReceipt == null) {
        PosCard(modifier = modifier) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                EmptyStateView(
                    title = "Sẵn sàng mở bán • $tableName",
                    subtitle = "",
                    emoji = "💰",
                    actionLabel = if (canOpenAndOrder) "🟢 Mở bán ngay" else null,
                    onActionClick = if (canOpenAndOrder) onOpenSale else null
                )
                if (canOpenAndOrder && useVoiceInput) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onStartVoiceSale,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isVoiceListening) PosColors.RoseBg else Color.Transparent
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        )
                    ) {
                        Icon(
                            imageVector = if (isVoiceListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                            contentDescription = null,
                            tint = if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isVoiceListening) "🔴 Đang nghe giọng nói (Chạm để dừng)" else "🎙️ Bật Micro đọc tên món mở bán tự động",
                            fontWeight = FontWeight.Bold,
                            color = if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
        return
    }

    if (windowInfo.canSplitTwoPanes) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PosCard(modifier = Modifier.weight(0.42f).fillMaxHeight()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("💰", fontSize = 44.sp)
                    Spacer(Modifier.height(10.dp))
                    Text("Bán hàng siêu nhanh • $tableName", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onOpenSale,
                        enabled = !isProcessing && canOpenAndOrder,
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("MỞ BÁN ĐƠN MỚI", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    if (canOpenAndOrder && useVoiceInput) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onStartVoiceSale,
                            enabled = !isProcessing,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.2.dp,
                                if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isVoiceListening) PosColors.RoseBg else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
                            ),
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Icon(
                                imageVector = if (isVoiceListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                                contentDescription = null,
                                tint = if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isVoiceListening) "Đang nghe liên tục (Bấm để dừng)" else "🎙️ Micro đọc món liên tục",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (lastPaidReceipt.items.isNotEmpty() && canOpenAndOrder) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { onRepeatLastOrder(lastPaidReceipt) },
                            enabled = !isProcessing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Bán lại món giống đơn cuối", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            LastPaidReceiptCard(
                receipt = lastPaidReceipt,
                onPrintReceipt = { onPrintLastPaidReceipt(lastPaidReceipt) },
                modifier = Modifier.weight(0.58f).fillMaxHeight()
            )
        }
    } else {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (lastPaidReceipt.items.isNotEmpty() && canOpenAndOrder) {
                OutlinedButton(
                    onClick = { onRepeatLastOrder(lastPaidReceipt) },
                    enabled = !isProcessing,
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.fillMaxWidth().height(42.dp)
                ) {
                    Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Bán lại món giống đơn cuối", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            LastPaidReceiptCard(
                receipt = lastPaidReceipt,
                onPrintReceipt = { onPrintLastPaidReceipt(lastPaidReceipt) },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
    }
}

@Composable
private fun LastPaidReceiptCard(
    receipt: LastPaidReceiptInfo,
    onPrintReceipt: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    PosCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        borderColor = PosColors.Emerald.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(text = "✅ ĐÃ THU • ĐƠN CUỐI", color = PosColors.Emerald, filled = true, fontSize = 10.5f)
                        Text(
                            text = "${receipt.tenBan} • ${receipt.gioKetThuc} (${receipt.ngayDat})",
                            fontSize = 12.sp,
                            color = PosColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val htLabel = if (receipt.hinhThucTt == "CHUYEN_KHOAN") "📲 Chuyển khoản" else "💵 Tiền mặt"
                        StatusPill(text = htLabel, color = if (receipt.hinhThucTt == "CHUYEN_KHOAN") PosColors.Blue else PosColors.Amber, fontSize = 10.5f)
                        if (receipt.nguoiThuTien.isNotBlank()) {
                            Text(
                                text = "👤 Doanh thu của: ${receipt.nguoiThuTien}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (receipt.giamGia > 0L) {
                        Text(
                            text = "🎁 Đã giảm ${formatMoney(receipt.giamGia)} (${receipt.tenKhuyenMai.ifBlank { "Khuyến mãi" }})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.Amber
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Tổng đã thu", fontSize = 11.sp, color = PosColors.TextMuted)
                    Text(
                        text = formatMoney(receipt.tongTien),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.EmeraldDark
                    )
                    if (onPrintReceipt != null) {
                        OutlinedButton(
                            onClick = onPrintReceipt,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("In / PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                text = "🧾 Danh sách món lịch sử cuối cùng (${receipt.items.size} dòng)",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (receipt.items.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Đơn này không có chi tiết món.", fontSize = 12.5.sp, color = PosColors.TextMuted)
                }
            } else {
                val receiptListState = rememberLazyListState()
                LazyColumn(
                    state = receiptListState,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .smartphoneVerticalDrag(receiptListState)
                ) {
                    items(receipt.items) { it ->
                        val isKm = it.isKhuyenMaiLine
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isKm) PosColors.Amber.copy(alpha = 0.11f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                            border = if (isKm) BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.3f)) else null
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = it.tenFood,
                                        fontSize = if (isKm) 12.5.sp else 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isKm) PosColors.Amber else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${formatSo(it.soLuong)} ${it.dviTinh.ifBlank { "Phần" }} × ${formatMoney(it.donGia)}",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted
                                    )
                                }
                                Text(
                                    text = formatMoney(it.thanhTien),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isKm) PosColors.Amber else PosColors.EmeraldDark
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class VoiceOrderLogChip(
    val id: Long,
    val text: String,
    val idFood: Long = 0L,
    val deltaQty: Int = 0,
    val isWarning: Boolean = false,
    val isAutoCreated: Boolean = false,
    val unmatchedRawName: String = "",
    val unmatchedSuggestedQty: Int = 1
)

/**
 * Thanh điều khiển trực tiếp Micro thu âm gọi món liên tục:
 *  - Hiển thị tín hiệu âm lượng Micro, lời nói thời gian thực (partial transcript),
 *    các thẻ món vừa được phân tích đưa vào hóa đơn (hỗ trợ Hoàn tác 1 chạm hoặc ✏️ Sửa món / + Tạo món),
 *    cùng ô nhập / đọc câu tự nhiên dự phòng.
 */
@Composable
private fun VoiceOrderLiveStrip(
    voiceState: VoiceEngineState,
    voiceLogs: List<VoiceOrderLogChip>,
    manualVoiceInput: String,
    showManualInput: Boolean,
    canManageCatalog: Boolean,
    daChotTinhTien: Boolean,
    onManualInputChange: (String) -> Unit,
    onSubmitManualInput: () -> Unit,
    onToggleMic: () -> Unit,
    onToggleManualBox: () -> Unit,
    onUndoChip: (VoiceOrderLogChip) -> Unit,
    onEditDishFromChip: (VoiceOrderLogChip) -> Unit = {},
    onCreateDishFromChip: (VoiceOrderLogChip) -> Unit,
    onClearLogs: () -> Unit,
    onCloseStrip: () -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val isCompactVoice = windowInfo.isCompactScreen
    PosCard(
        containerColor = MaterialTheme.colorScheme.surface,
        borderColor = if (voiceState.isListening) PosColors.Rose.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
        borderWidth = if (voiceState.isListening) 1.5.dp else 1.dp,
        elevation = 2.5.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (windowInfo.isFoldableCover) 9.dp else 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = onToggleMic,
                    shape = RoundedCornerShape(999.dp),
                    color = if (voiceState.isListening) PosColors.Rose else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val dotSize = if (voiceState.isListening) {
                            (7f + voiceState.rmsLevel.coerceIn(0f, 1f) * 4f).dp
                        } else 7.dp
                        Box(
                            modifier = Modifier
                                .size(dotSize)
                                .background(
                                    color = if (voiceState.isListening) Color.White else MaterialTheme.colorScheme.primary,
                                    shape = CircleShape
                                )
                        )
                        Text(
                            text = if (voiceState.isListening) {
                                if (isCompactVoice) "ĐANG NGHE" else "ĐANG THU ÂM LIÊN TỤC"
                            } else "BẬT MICRO",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (voiceState.isListening) Color.White else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (!isCompactVoice) {
                    Column(modifier = Modifier.weight(1f)) {
                        if (voiceState.partialTranscript.isNotBlank()) {
                            Text(
                                text = "🗣️ \"${voiceState.partialTranscript}...\"",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PosColors.Rose,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = voiceState.statusText.ifBlank {
                                    "Đọc tên món & số lượng tự nhiên (VD: \"năm gói mì 1 bịch xà bông 1 kg\", \"bỏ 1 gói mì\", \"tính tiền\")"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (voiceState.isListening) MaterialTheme.colorScheme.onSurface else PosColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                TextButton(
                    onClick = onToggleManualBox,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text(
                        text = if (showManualInput) (if (isCompactVoice) "Ẩn ô" else "Ẩn ô nhập") else "⌨️ Nhập",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (voiceLogs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearLogs,
                        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("Xóa", fontSize = 11.sp, color = PosColors.TextMuted, maxLines = 1, softWrap = false)
                    }
                }

                IconButton(onClick = onCloseStrip, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Đóng thanh giọng nói",
                        tint = PosColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (isCompactVoice) {
                if (voiceState.partialTranscript.isNotBlank()) {
                    Text(
                        text = "🗣️ \"${voiceState.partialTranscript}...\"",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.Rose,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = voiceState.statusText.ifBlank {
                            "Đọc tự nhiên: \"năm gói mì 1 bịch xà bông 1 kg\" hoặc \"tính tiền\""
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (voiceState.isListening) MaterialTheme.colorScheme.onSurface else PosColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!voiceState.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PosColors.RoseBg,
                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "⚠️ ${voiceState.errorMessage}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PosColors.Rose,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (showManualInput) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualVoiceInput,
                        onValueChange = onManualInputChange,
                        placeholder = {
                            Text(
                                "Đọc (Win+H / mic bàn phím) hoặc gõ nhanh: VD \"năm gói mì 1 bịch xà bông 1 kg\" rồi nhấn Enter...",
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = { onSubmitManualInput() },
                            onDone = { onSubmitManualInput() }
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.key == Key.Enter || ev.key == Key.NumPadEnter)) {
                                    onSubmitManualInput()
                                    true
                                } else {
                                    false
                                }
                            }
                    )
                    if (isCompactVoice) {
                        FilledIconButton(
                            onClick = onSubmitManualInput,
                            enabled = manualVoiceInput.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = PosColors.Emerald,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Icon(Icons.Default.Send, contentDescription = "Thêm vào đơn", modifier = Modifier.size(18.dp))
                        }
                    } else {
                        Button(
                            onClick = onSubmitManualInput,
                            enabled = manualVoiceInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Icon(Icons.Default.Send, contentDescription = "Phân tích vào hóa đơn", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Thêm vào đơn", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            if (voiceLogs.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    voiceLogs.forEach { chip ->
                        val bg = if (chip.isWarning) PosColors.Amber.copy(alpha = 0.13f) else PosColors.Emerald.copy(alpha = 0.13f)
                        val borderCol = if (chip.isWarning) PosColors.Amber.copy(alpha = 0.45f) else PosColors.Emerald.copy(alpha = 0.45f)
                        val textCol = if (chip.isWarning) PosColors.Orange else PosColors.EmeraldDark

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = bg,
                            border = BorderStroke(1.dp, borderCol)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = chip.text,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textCol
                                )
                                if (chip.isAutoCreated && chip.idFood > 0L && canManageCatalog) {
                                    Surface(
                                        onClick = { onEditDishFromChip(chip) },
                                        shape = RoundedCornerShape(5.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            text = "✏️ Sửa",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                        )
                                    }
                                }
                                if (chip.idFood > 0L && chip.deltaQty > 0 && !daChotTinhTien) {
                                    Surface(
                                        onClick = { onUndoChip(chip) },
                                        shape = RoundedCornerShape(5.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                    ) {
                                        Text(
                                            text = "↩ Hoàn tác",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PosColors.Rose,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                        )
                                    }
                                } else if (chip.unmatchedRawName.isNotBlank() && canManageCatalog) {
                                    Surface(
                                        onClick = { onCreateDishFromChip(chip) },
                                        shape = RoundedCornerShape(5.dp),
                                        color = PosColors.Emerald
                                    ) {
                                        Text(
                                            text = "+ Tạo món",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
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
}
