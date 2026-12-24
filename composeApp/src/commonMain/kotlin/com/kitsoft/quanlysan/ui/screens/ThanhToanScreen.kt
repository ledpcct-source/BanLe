package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.LanConnectionState
import com.kitsoft.quanlysan.data.lan.PosOutbox
import com.kitsoft.quanlysan.model.D_PHIEU_THU
import com.kitsoft.quanlysan.model.OrderItem
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.model.StaffPermission
import com.kitsoft.quanlysan.model.computeHourlyFeeByMinutes
import com.kitsoft.quanlysan.model.formatQuantity
import com.kitsoft.quanlysan.printer.ReceiptData
import com.kitsoft.quanlysan.printer.ReceiptItem
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.components.DialogHuyMon
import com.kitsoft.quanlysan.ui.components.DialogInPhieuPos58
import com.kitsoft.quanlysan.ui.components.DialogSuaGiaMon
import com.kitsoft.quanlysan.ui.components.EmptyInvoiceCloseDialog
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.components.resolveCustomGuestText
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.KitLog
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
fun ThanhToanScreen(
    san: SanModel,
    orders: List<OrderItem> = emptyList(),
    repository: SanRepository? = null,
    onDismiss: () -> Unit,
    onConfirmThanhToan: (idBan: Long) -> Unit,
    onInTamTinh: (() -> Unit)? = null,
    onOpenQuickOrder: ((SanModel) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val coroutineScope = rememberCoroutineScope()
    val isDesktopSplit = !windowInfo.isPhone && windowInfo.widthDp >= 740.dp

    var orderList by remember(san.idBan) { mutableStateOf(orders) }
    var tienGioServer by remember(san.idBan) { mutableStateOf<Long?>(null) }
    var soPhutChoiServer by remember(san.idBan) { mutableStateOf<Long?>(null) }
    var tenMonTinhGioServer by remember(san.idBan) { mutableStateOf("") }
    var moTaTienGioServer by remember(san.idBan) { mutableStateOf("") }
    var daTamThuServer by remember(san.idBan) { mutableStateOf(san.daTamThu) }
    var danhSachTamThu by remember(san.idBan) { mutableStateOf<List<D_PHIEU_THU>>(emptyList()) }
    var daChotTinhTien by remember(san.idBan) { mutableStateOf(san.daChotTinhTien == 1) }
    var nguoiTinhTien by remember(san.idBan) { mutableStateOf("") }
    var isLoadingChiTiet by remember { mutableStateOf(false) }

    val canAddOrder = SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)
    val canRemoveOrder = SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)
    val quickMode = OperatingMode.thuTienNhanh
    val canTamThu = SessionManager.hasPermission(StaffPermission.TAM_THU) && OperatingMode.tamThu
    val canTinhTien = SessionManager.hasPermission(StaffPermission.TINH_TIEN) || SessionManager.hasPermission(StaffPermission.THU_TIEN)
    val canThuTien = SessionManager.hasPermission(StaffPermission.THU_TIEN)

    var debugResponseText by remember { mutableStateOf("") }
    var isDebugVisible by remember { mutableStateOf(false) }
    var checkoutError by remember(san.idBan) { mutableStateOf<String?>(null) }
    var checkoutSuccessNote by remember(san.idBan) { mutableStateOf<String?>(null) }
    var showTamThuDialog by remember(san.idBan) { mutableStateOf(false) }
    var editingPriceItem by remember(san.idBan) { mutableStateOf<OrderItem?>(null) }
    var highlightZeroPriceRows by remember(san.idBan) { mutableStateOf(false) }
    var showCloseEmptyInvoiceDialog by remember(san.idBan) { mutableStateOf(false) }
    var cancellingItem by remember(san.idBan) { mutableStateOf<OrderItem?>(null) }
    var cancellingDefaultQty by remember(san.idBan) { mutableStateOf(1.0) }
    var isCancellingItem by remember(san.idBan) { mutableStateOf(false) }
    var isChotting by remember(san.idBan) { mutableStateOf(false) }
    var selectedKmId by remember(san.idBan) { mutableStateOf(0L) }
    var serverKmName by remember(san.idBan) { mutableStateOf("") }
    var isApplyingPromo by remember(san.idBan) { mutableStateOf(false) }

    val currentBanIdRef = rememberUpdatedState(san.idBan)
    suspend fun reloadDetail() {
        val repo = repository ?: return
        val reqBanId = san.idBan
        val res = repo.getChiTietSan(reqBanId)
        if (currentBanIdRef.value != reqBanId) return
        debugResponseText = repo.lastSanDebugResponse
        res.onSuccess { data ->
            orderList = data.chiTietMon
            tienGioServer = data.tienGio
            if (data.soPhutChoi > 0) soPhutChoiServer = data.soPhutChoi
            tenMonTinhGioServer = data.tenMonTinhGio
            moTaTienGioServer = data.moTaTienGio
            daTamThuServer = data.daTamThu
            danhSachTamThu = data.danhSachTamThu
            daChotTinhTien = data.daChotTinhTien == 1
            nguoiTinhTien = data.nguoiTinhTien
            selectedKmId = data.idKmai
            serverKmName = data.tenKhuyenMai
        }.onFailure { err ->
            debugResponseText = repo.lastSanDebugResponse.ifBlank { "Lỗi kết nối máy chủ: ${err.message}" }
            KitLog.e("ThanhToanScreen", "[API getChiTietSan] Lỗi: ${err.message}", err)
        }
    }

    LaunchedEffect(san.idBan) {
        if (repository != null) {
            isLoadingChiTiet = true
            reloadDetail()
            repository.refreshKhuyenMai()
            isLoadingChiTiet = false
        }
    }

    fun handleXoaMonNhap(item: OrderItem) {
        if (!canRemoveOrder) {
            checkoutError = "Tài khoản của bạn không có quyền xóa món nháp!"
            return
        }
        checkoutError = null
        val prevOrders = orderList
        orderList = orderList.filter { it != item }
        val repo = repository ?: return
        coroutineScope.launch {
            val res = repo.xoaMon(
                idHdCt = item.idHdct,
                idHdon = if (item.idHdon > 0L) item.idHdon else san.idHdonHienTai,
                thanhTien = item.thanhTien,
                idBan = san.idBan,
                idFood = item.idFood
            )
            if (res.isSuccess) {
                reloadDetail()
            } else {
                orderList = prevOrders
                checkoutError = res.exceptionOrNull()?.message ?: "Không thể xóa món nháp!"
            }
        }
    }

    fun handleThayDoiSoLuong(item: OrderItem, delta: Int) {
        if (delta > 0 && !canAddOrder) {
            checkoutError = "Tài khoản của bạn không có quyền gọi thêm món/hàng!"
            return
        }
        if (delta < 0 && !canRemoveOrder) {
            checkoutError = "Tài khoản của bạn không có quyền giảm hoặc xóa món đã gọi!"
            return
        }
        // Sau khi khách kêu Tính tiền (daChotTinhTien == true): giảm món / hủy món bắt buộc nhập lý do và tính vào Thống kê Hủy món
        if (delta < 0 && daChotTinhTien) {
            cancellingDefaultQty = 1.0
            cancellingItem = item
            return
        }
        val currentQty = item.soLuong
        val newQty = currentQty + delta
        if (newQty <= 0.0) {
            handleXoaMonNhap(item)
            return
        }
        checkoutError = null

        val prevOrders = orderList
        orderList = orderList.map { if (it == item) it.copy(soLuong = newQty) else it }

        if (repository != null) {
            coroutineScope.launch {
                val res = repository.thayDoiSoLuong(
                    idHdCt = item.idHdct,
                    idHdon = if (item.idHdon > 0) item.idHdon else san.idHdonHienTai,
                    delta = delta,
                    thanhTien = (item.donGia * newQty).toLong(),
                    idBan = san.idBan,
                    idFood = item.idFood,
                    newSoLuong = newQty
                )
                debugResponseText = repository.lastSanDebugResponse
                if (res.isSuccess) {
                    reloadDetail()
                } else {
                    orderList = prevOrders
                    checkoutError = res.exceptionOrNull()?.message ?: "Không thể thay đổi số lượng!"
                }
            }
        }
    }

    val menuList by (repository?.menuList ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())).collectAsState()
    val menuById = remember(menuList) { menuList.associateBy { it.idFood } }
    val khuyenMaiList by (repository?.khuyenMaiList ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())).collectAsState()
    val activePromos = remember(khuyenMaiList, selectedKmId) {
        khuyenMaiList.filter { it.isApDungHomNay() || it.idKm == selectedKmId }
    }
    val selectedPromo = remember(khuyenMaiList, selectedKmId) { khuyenMaiList.firstOrNull { it.idKm == selectedKmId } }

    fun handleSelectPromo(targetKmId: Long) {
        checkoutError = null
        checkoutSuccessNote = null
        val repo = repository
        if (repo == null) {
            selectedKmId = targetKmId
            return
        }
        isApplyingPromo = true
        coroutineScope.launch {
            val res = if (targetKmId <= 0L) {
                repo.huyKhuyenMaiBan(san.idBan)
            } else {
                repo.apKhuyenMaiChoBan(san.idBan, targetKmId)
            }
            isApplyingPromo = false
            res.onSuccess { data ->
                orderList = data.chiTietMon
                daChotTinhTien = data.daChotTinhTien == 1
                daTamThuServer = data.daTamThu
                selectedKmId = data.idKmai
                serverKmName = data.tenKhuyenMai
                val kmLinesCount = data.chiTietMon.count { it.isKhuyenMaiLine }
                checkoutSuccessNote = if (targetKmId <= 0L) {
                    "Đã gỡ khuyến mãi • Vui lòng bấm 'Tạm tính' lại trước khi Thu tiền!"
                } else {
                    "Đã áp khuyến mãi (-${formatMoney(data.giamGiaKm)}) • Vui lòng bấm 'Tạm tính' lại trước khi Thu tiền!"
                }
            }.onFailure { err ->
                checkoutError = err.message ?: "Không thể áp dụng khuyến mãi!"
            }
        }
    }

    fun handleRemoveSingleKmLine(kmItem: OrderItem) {
        val repo = repository ?: return
        coroutineScope.launch {
            repo.xoaMon(
                idHdCt = kmItem.idHdct,
                idHdon = if (kmItem.idHdon > 0) kmItem.idHdon else san.idHdonHienTai,
                idBan = san.idBan,
                idFood = 0L
            ).onSuccess {
                reloadDetail()
            }
        }
    }

    val regularItems = remember(orderList) { orderList.filter { !it.isKhuyenMaiLine } }
    val kmSplitItems = remember(orderList) { orderList.filter { it.isKhuyenMaiLine } }
    val duplicateFoodNames = remember(regularItems) {
        regularItems.mapNotNull { it.tenFood.trim().takeIf { s -> s.isNotBlank() }?.lowercase() }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    }
    LaunchedEffect(regularItems) {
        if (regularItems.none { it.donGia <= 0L }) {
            highlightZeroPriceRows = false
        }
    }

    val defaultHourlyMon = remember(san, menuList) { san.resolveMonMacDinh(menuList)?.takeIf { it.isTinhGio } }
    val activeHourlyMonLabel = remember(tenMonTinhGioServer, defaultHourlyMon) {
        tenMonTinhGioServer.ifBlank { defaultHourlyMon?.tenFood.orEmpty() }
    }
    val isHourlyTable = defaultHourlyMon != null || tenMonTinhGioServer.isNotBlank() || san.donGiaGio > 0L || (tienGioServer ?: 0L) > 0L
    val tienGio = tienGioServer ?: run {
        val fallbackMins = (soPhutChoiServer ?: 1L).coerceAtLeast(1L)
        when {
            defaultHourlyMon != null -> computeHourlyFeeByMinutes(defaultHourlyMon.donGiaGioHienTai(), fallbackMins)
            san.donGiaGio <= 0L -> 0L
            else -> computeHourlyFeeByMinutes(san.donGiaGio, fallbackMins)
        }
    }
    val tienDichVuGoc = regularItems.sumOf { it.thanhTien }
    val giamGiaTuDong = kmSplitItems.sumOf { -it.thanhTien }.coerceAtLeast(0L)
    val tongTruocGiam = tienGio + tienDichVuGoc
    val giamGia = remember(selectedPromo, regularItems, giamGiaTuDong, tongTruocGiam) {
        if (giamGiaTuDong > 0L) {
            giamGiaTuDong.coerceIn(0L, tongTruocGiam)
        } else {
            selectedPromo?.tinhTienGiamTuOrder(regularItems, tongTruocGiam) ?: 0L
        }
    }
    val tienDichVu = (tienDichVuGoc - giamGia).coerceAtLeast(0L)
    val tongThanhToan = (tongTruocGiam - giamGia).coerceAtLeast(0L)
    val daTamThu = daTamThuServer
    val conPhaiThu = (tongThanhToan - daTamThu).coerceAtLeast(0L)
    val appliedKmLabel = serverKmName.ifBlank { selectedPromo?.tenKm.orEmpty() }

    var hinhThucThanhToan by remember(san.idBan) { mutableStateOf("TIEN_MAT") }
    // Bước 2 (Thu tiền) là thao tác quan trọng: luôn yêu cầu tích dấu check xác nhận đúng số tiền cần thu (tự reset khi số tiền đổi)
    var isConfirmed by remember(san.idBan, daChotTinhTien, conPhaiThu) { mutableStateOf(false) }
    var showPrintDialog by remember(san.idBan) { mutableStateOf(false) }
    var printDialogCopies by remember(san.idBan) { mutableStateOf(1) }
    var paidReceiptToPreview by remember(san.idBan) { mutableStateOf<ReceiptData?>(null) }
    var paidPrintCopies by remember(san.idBan) { mutableStateOf(1) }
    var isPaying by remember(san.idBan) { mutableStateOf(false) }
    val usePrinter = ShopPreferences.usePrinter
    val autoTinhTienCopies = if (usePrinter) ShopPreferences.printCopiesTinhTien else 0
    val autoThuTienCopies = if (usePrinter) ShopPreferences.printCopiesThuTien else 0

    val unitTitle = ThemePreferences.tenDonVi
    val unitLower = ThemePreferences.tenDonViThuong
    val thoiGianHienThi = if (soPhutChoiServer != null && soPhutChoiServer!! > 0) {
        val phut = soPhutChoiServer!!
        "${phut / 60}h ${phut % 60}m"
    } else {
        san.thoiGianDaChoi.ifBlank { "0h 01m" }
    }

    fun nowPrintTimestamp(): String {
        val dt = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val d = dt.dayOfMonth.toString().padStart(2, '0')
        val m = dt.monthNumber.toString().padStart(2, '0')
        val hh = dt.hour.toString().padStart(2, '0')
        val mm = dt.minute.toString().padStart(2, '0')
        return "$d/$m/${dt.year} $hh:$mm"
    }

    fun buildThanhToanReceipt(daThuTien: Boolean): ReceiptData {
        val wifiNote = if (ShopPreferences.wifiName.isNotBlank()) {
            "Wifi: ${ShopPreferences.wifiName} - Pass: ${ShopPreferences.wifiPass}"
        } else ""

        val printNow = nowPrintTimestamp()
        val activeFmt = ShopPreferences.invoicePaperFormat
        return ReceiptData(
            tieuDe = if (daThuTien) "HOÁ ĐƠN THANH TOÁN" else "PHIẾU TẠM TÍNH",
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
            gioRa = if (daThuTien && san.tgBatDau.isNotBlank()) printNow else "",
            thoiLuongChoi = thoiGianHienThi,
            tienGio = tienGio,
            items = regularItems.map {
                ReceiptItem(
                    tenFood = it.tenFood,
                    dviTinh = it.dviTinh,
                    soLuong = it.soLuongInt,
                    donGia = it.donGia,
                    thanhTien = it.thanhTien
                )
            },
            tongTienMon = tienDichVuGoc,
            giamGia = giamGia,
            tenKhuyenMai = appliedKmLabel,
            tongCong = tongThanhToan,
            daTamThu = if (daThuTien) 0L else daTamThu,
            conPhaiThu = if (daThuTien) 0L else conPhaiThu,
            thuNgan = SessionManager.currentUser?.tenNhanVien.orEmpty(),
            hinhThucThanhToan = if (hinhThucThanhToan == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt",
            daThuTien = daThuTien,
            ghiChu = wifiNote,
            loiChao = ShopPreferences.greeting.ifBlank { "Cảm ơn Quý khách & Hẹn gặp lại!" },
            logoPath = ShopPreferences.shopLogoPath,
            isTabularInvoiceLayout = ShopPreferences.isTabularLayoutPreferred(),
            paperFormatCode = activeFmt.code,
            maThietBi = com.kitsoft.quanlysan.data.DeviceIdentity.code
        )
    }

    val isMayQuay = AppConfig.serverType == ServerType.MAY_QUAY
    val isMayQuayOnline = !isMayQuay || LanConnectionState.isOnline
    val pendingOutboxCount = if (isMayQuay) PosOutbox.items.size else 0
    val canProceedCheckout = canThuTien && daChotTinhTien && isConfirmed && isMayQuayOnline && !isPaying

    fun handleChotTinhTienVaIn(forceManualPrint: Boolean = false) {
        if (isChotting) return
        if (!canTinhTien) {
            checkoutError = if (usePrinter) {
                "Tài khoản của bạn không có quyền Tính tiền / In tạm tính!"
            } else {
                "Tài khoản của bạn không có quyền Tính tiền!"
            }
            return
        }
        if (regularItems.isEmpty() && tienGio <= 0L) {
            showCloseEmptyInvoiceDialog = true
            return
        }
        val zeroPriceCount = regularItems.count { it.donGia <= 0L }
        if (zeroPriceCount > 0) {
            highlightZeroPriceRows = true
            checkoutError = "Có $zeroPriceCount món chưa có đơn giá (đã tô đỏ)! Vui lòng nhập giá cho món trước khi Tính tiền."
            return
        }
        checkoutError = null
        isChotting = true
        val shouldOpenLocalPrint = if (isMayQuay) ShopPreferences.resolveShouldPrintLocallyOnClient() else true
        coroutineScope.launch {
            try {
                if (repository != null) {
                    val chotRes = repository.chotTinhTien(san.idBan)
                    if (chotRes.isFailure) {
                        checkoutError = chotRes.exceptionOrNull()?.message ?: "Không thể tạm tính hóa đơn!"
                        return@launch
                    }
                    daChotTinhTien = true
                    nguoiTinhTien = SessionManager.currentUser?.tenNhanVien.orEmpty()
                    checkoutSuccessNote = if (isMayQuay && !shouldOpenLocalPrint) {
                        when {
                            !ShopPreferences.usePrinter ->
                                "Đã gửi lệnh Tạm tính (${formatMoney(conPhaiThu)}) về Máy chủ."
                            ShopPreferences.printCopiesTinhTien <= 0 ->
                                "Đã gửi lệnh Tạm tính (${formatMoney(conPhaiThu)}) về Máy chủ (không tự in)."
                            else ->
                                "Đã gửi lệnh Tạm tính (${formatMoney(conPhaiThu)}) về Máy chủ! Máy chủ tự in ${ShopPreferences.printCopiesTinhTien} phiếu."
                        }
                    } else {
                        "Đã hoàn tất Bước 1 Tạm tính (${formatMoney(conPhaiThu)})! Tích dấu check xác nhận số tiền để thực hiện Bước 2 Thu tiền."
                    }
                } else {
                    daChotTinhTien = true
                }
                onInTamTinh?.invoke()
                val copiesToUse = if (forceManualPrint) {
                    ShopPreferences.printCopiesTinhTien.coerceAtLeast(1)
                } else {
                    if (usePrinter) ShopPreferences.printCopiesTinhTien else 0
                }
                val shouldOpenDialogNow = if (isMayQuay) {
                    shouldOpenLocalPrint || (forceManualPrint && (!usePrinter || ShopPreferences.printCopiesTinhTien <= 0))
                } else {
                    forceManualPrint || true
                }
                if (shouldOpenDialogNow && usePrinter && copiesToUse > 0) {
                    printDialogCopies = copiesToUse
                    showPrintDialog = true
                }
            } finally {
                isChotting = false
            }
        }
    }

    fun executeSafeCheckout() {
        if (!canProceedCheckout) return
        if (regularItems.isEmpty() && tienGio <= 0L) {
            showCloseEmptyInvoiceDialog = true
            return
        }
        val zeroPriceCount = regularItems.count { it.donGia <= 0L }
        if (zeroPriceCount > 0) {
            highlightZeroPriceRows = true
            checkoutError = "Có $zeroPriceCount món chưa có đơn giá (đã tô đỏ)! Vui lòng nhập giá trước khi Thu tiền."
            return
        }
        val paidReceiptSnapshot = buildThanhToanReceipt(daThuTien = true)
        val shouldOpenLocalPrint = if (isMayQuay) ShopPreferences.resolveShouldPrintLocallyOnClient() else true
        val copiesOnCollect = if (usePrinter && shouldOpenLocalPrint) ShopPreferences.printCopiesThuTien else 0
        if (repository == null) {
            if (copiesOnCollect > 0) {
                paidPrintCopies = copiesOnCollect
                paidReceiptToPreview = paidReceiptSnapshot
            } else {
                onConfirmThanhToan(san.idBan)
                onDismiss()
            }
            return
        }
        isPaying = true
        checkoutError = null
        coroutineScope.launch {
            val res = repository.thanhToanAnToan(
                idBan = san.idBan,
                hinhThuc = hinhThucThanhToan,
                giamGia = giamGia,
                tenKhuyenMai = if (giamGia > 0L) appliedKmLabel else "",
                idKm = if (giamGia > 0L) selectedKmId else 0L
            )
            isPaying = false
            res.onSuccess {
                repository.refreshKhuyenMai()
                if (copiesOnCollect > 0) {
                    paidPrintCopies = copiesOnCollect
                    paidReceiptToPreview = paidReceiptSnapshot
                } else {
                    onConfirmThanhToan(san.idBan)
                    onDismiss()
                }
            }.onFailure { err ->
                checkoutError = err.message ?: "Không thể kết nối Máy quầy để thanh toán!"
            }
        }
    }

    @Composable
    fun LeftInvoiceDetailsColumn() {
        // Khối tiêu đề Phiếu thanh toán chuẩn VinschoolOne Demo (không lặp lại tên bàn đã hiển thị trên AppHeader Navy)
        val customGuestNote = com.kitsoft.quanlysan.ui.components.resolveCustomGuestText(san)
        val billCode = if (san.idHdonHienTai > 0L) "#HD-${san.idHdonHienTai}" else "#HD-${san.idBan}"
        PosCard(elevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "Phiếu thanh toán $billCode",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(customGuestNote ?: if (san.isMangVe == 1) "Khách mang về" else "Khách lẻ")
                            append(" • Vào lúc ${san.tgBatDau.ifBlank { "Đang mở" }} • $thoiGianHienThi")
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (daChotTinhTien) PosColors.Amber.copy(alpha = 0.14f) else PosColors.Emerald.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = if (daChotTinhTien) "Chờ thu tiền" else "Đang phục vụ",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (daChotTinhTien) PosColors.Amber else PosColors.Emerald,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        PosCard(
            containerColor = MaterialTheme.colorScheme.surface,
            borderWidth = 0.dp,
            elevation = 2.dp
        ) {
            val hintColor = if (daChotTinhTien) PosColors.Amber else PosColors.Navy
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(hintColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (daChotTinhTien) Icons.Default.ReceiptLong else Icons.Default.Info,
                        contentDescription = null,
                        tint = hintColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = if (daChotTinhTien) {
                        buildString {
                            append("Bước 2/2 — Đã tạm tính")
                            if (nguoiTinhTien.isNotBlank()) append(" ($nguoiTinhTien)")
                            append(": Tích dấu check xác nhận số tiền cần thu bên dưới rồi bấm Thu tiền. Nếu khách đổi/hủy món, bấm (-) để ghi lý do.")
                        }
                    } else {
                        "Bước 1/2 — Chưa tạm tính: Kiểm tra danh sách món, khuyến mãi và bấm \"Tạm tính\" trước khi chuyển sang Bước 2 Thu tiền."
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Khối 1: Thông tin giờ phục vụ / tiền giờ sân (tự động ưu tiên món tính giờ theo ca nếu có)
        SectionCard(
            title = when {
                activeHourlyMonLabel.isNotBlank() -> "Tiền giờ theo ca ($activeHourlyMonLabel)"
                !isHourlyTable -> "Thông tin phục vụ $unitLower"
                else -> "Tiền giờ $unitLower (${san.loaiSan.tenHienThi})"
            },
            icon = if (!isHourlyTable) "☕" else "⏱️",
            trailingContent = {
                Text(
                    text = if (!isHourlyTable && tienGio <= 0L) "Không tính giờ" else formatMoney(tienGio),
                    style = PosText.moneyValue,
                    color = PosColors.EmeraldDark
                )
            }
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = if (!isHourlyTable) "Thời gian ngồi:" else "Thời lượng đã chơi:",
                    fontSize = 13.sp,
                    color = PosColors.TextSecondary
                )
                Text(thoiGianHienThi, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = when {
                        activeHourlyMonLabel.isNotBlank() -> "Tính theo món mặc định:"
                        !isHourlyTable -> "Chế độ tính phí:"
                        else -> "Đơn giá giờ:"
                    },
                    fontSize = 13.sp,
                    color = PosColors.TextSecondary
                )
                Text(
                    text = when {
                        moTaTienGioServer.isNotBlank() -> moTaTienGioServer
                        defaultHourlyMon != null -> "${formatMoney(defaultHourlyMon.donGiaGioHienTai())} / giờ (theo ca)"
                        !isHourlyTable -> "Chỉ tính tiền món gọi"
                        else -> "${formatMoney(san.donGiaGio)} / giờ"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (activeHourlyMonLabel.isNotBlank()) PosColors.EmeraldDark else PosColors.TextSecondary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.padding(start = 12.dp)
                )
            }
            if (san.sdtKhach.isNotBlank()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("SĐT khách hàng:", fontSize = 13.sp, color = PosColors.TextSecondary)
                    Text(san.sdtKhach, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Khối 2: Chi tiết món / dịch vụ (QUY TẮC 1: Tên món to rõ)
        SectionCard(
            title = "Chi tiết món & dịch vụ",
            icon = "🥤",
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isLoadingChiTiet || isApplyingPromo) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    }
                    val tongPhan = regularItems.sumOf { it.soLuong }
                    StatusPill(
                        text = buildString {
                            append("${regularItems.size} món (${formatQuantity(tongPhan)} phần)")
                            if (kmSplitItems.isNotEmpty()) append(" • +${kmSplitItems.size} dòng KM")
                        },
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (AppConfig.isDebugMode) {
                        Surface(
                            onClick = { isDebugVisible = !isDebugVisible },
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "🛠️",
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        ) {
            if (orderList.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isLoadingChiTiet) "Đang tải danh sách món..." else "Chưa gọi món hoặc dịch vụ nào",
                        fontSize = 13.sp,
                        fontStyle = FontStyle.Italic,
                        color = PosColors.TextMuted
                    )
                }
            } else {
                orderList.forEachIndexed { idx, item ->
                    if (item.isKhuyenMaiLine) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PosColors.Amber.copy(alpha = 0.11f),
                            border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.tenFood,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PosColors.Amber,
                                        maxLines = 2
                                    )
                                    Text(
                                        text = buildString {
                                            append("${item.soLuongHienThi} ")
                                            append(item.dviTinh.ifBlank { "phần" })
                                            append(" × ${formatMoney(item.donGia)}")
                                            if (item.ghiChu.isNotBlank()) append(" • ${item.ghiChu}")
                                        },
                                        fontSize = 11.sp,
                                        color = PosColors.TextMuted
                                    )
                                }
                                Text(
                                    text = formatMoney(item.thanhTien),
                                    style = PosText.moneyValue,
                                    color = PosColors.Amber,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.widthIn(min = 84.dp)
                                )
                                if (canRemoveOrder && item.idHdct > 0L) {
                                    IconButton(
                                        onClick = { handleRemoveSingleKmLine(item) },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Gỡ dòng KM",
                                            tint = PosColors.Rose,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val catalogMon = menuById[item.idFood]
                        val isMissingPriceRow = highlightZeroPriceRows && item.donGia <= 0L
                        val isDuplicateItemRow = item.tenFood.trim().lowercase() in duplicateFoodNames
                        val canEditFixedZero = (catalogMon?.isGiaDong != true) && item.donGia == 0L
                        val canEditItemPrice = ((catalogMon?.isGiaDong == true) || canEditFixedZero) && (canAddOrder || canThuTien)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = when {
                                isMissingPriceRow -> PosColors.Rose.copy(alpha = 0.12f)
                                isDuplicateItemRow -> Color(0xFFFFF3E0)
                                else -> Color.Transparent
                            },
                            border = if (isMissingPriceRow) BorderStroke(1.5.dp, PosColors.Rose) else null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = if (isMissingPriceRow || isDuplicateItemRow) 8.dp else 0.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                // QUY TẮC 1: Tên món hiển thị to, đậm, dễ kiểm hóa đơn
                                EntityNameText(
                                    text = item.tenFood,
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                // Thành tiền của món
                                Text(
                                    text = formatMoney(item.thanhTien),
                                    style = PosText.moneyValue,
                                    color = PosColors.EmeraldDark,
                                    textAlign = TextAlign.End
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(if (canEditItemPrice) Modifier.clickable { editingPriceItem = item } else Modifier)
                                ) {
                                    if (canEditItemPrice) {
                                        Surface(
                                            onClick = { editingPriceItem = item },
                                            shape = RoundedCornerShape(6.dp),
                                            color = PosColors.Amber.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.45f))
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
                                                    text = buildString {
                                                        append(if (item.donGia > 0L) formatMoney(item.donGia) else "Nhập giá")
                                                        if (item.dviTinh.isNotBlank()) append(" / ${item.dviTinh}")
                                                    },
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = PosColors.Amber
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = buildString {
                                                append(formatMoney(item.donGia))
                                                if (item.dviTinh.isNotBlank()) append(" / ${item.dviTinh}")
                                            },
                                            style = PosText.entitySub
                                        )
                                    }
                                }

                                // Nút tăng/giảm số lượng trực tiếp
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        onClick = { handleThayDoiSoLuong(item, -1) },
                                        shape = CircleShape,
                                        color = PosColors.RoseBg,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Remove, contentDescription = "Giảm", tint = PosColors.Rose, modifier = Modifier.size(15.dp))
                                        }
                                    }

                                    Text(
                                        text = item.soLuongHienThi,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.widthIn(min = 24.dp)
                                    )

                                    Surface(
                                        onClick = { handleThayDoiSoLuong(item, 1) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Add, contentDescription = "Tăng", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }

                                // Trước Tính tiền: nút Xóa nháp (không tính hủy món) | Sau Tính tiền: nút Hủy món (nhập lý do + lưu ID_NVIEN_HUY)
                                if (daChotTinhTien) {
                                    Surface(
                                        onClick = {
                                            if (!canRemoveOrder) {
                                                checkoutError = "Tài khoản của bạn không có quyền hủy món đã gọi!"
                                            } else {
                                                cancellingDefaultQty = item.soLuong
                                                cancellingItem = item
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = PosColors.RoseBg,
                                        border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.4f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Hủy món",
                                                tint = PosColors.Rose,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Hủy",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PosColors.Rose
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        onClick = { handleXoaMonNhap(item) },
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Xóa nháp",
                                                tint = PosColors.TextSecondary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Xóa",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PosColors.TextSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }

                    if (idx < orderList.size - 1 && !item.isKhuyenMaiLine) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

                if (giamGia > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Tiền món trước khuyến mãi:", fontSize = 12.5.sp, color = PosColors.TextMuted)
                        Text(formatMoney(tienDichVuGoc), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PosColors.TextSecondary)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🎁 Tổng khuyến mãi tách dòng:", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = PosColors.Amber)
                        Text("-${formatMoney(giamGia)}", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.Amber)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Cộng tiền món sau KM:", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = PosColors.TextSecondary)
                    Text(formatMoney(tienDichVu), style = PosText.moneyValue, color = PosColors.EmeraldDark)
                }
            }
        }

        if (isDebugVisible && debugResponseText.isNotBlank()) {
            PosCard(containerColor = Color(0xFF0F172A), borderColor = Color(0xFF334155)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("🛠️ SERVER DEBUG", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))
                        Text(
                            text = "Ẩn",
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.clickable { isDebugVisible = false }
                        )
                    }
                    SelectionContainer {
                        Text(
                            text = debugResponseText,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFFE2E8F0)
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun RightPaymentSummaryColumn(includeInlineActions: Boolean) {
        // Khối 3: Hình thức thanh toán dạng Segmented Switcher chuẩn VinschoolOne Demo
        SectionCard(title = "Hình thức thanh toán") {
            val isCash = hinhThucThanhToan == "TIEN_MAT"
            val isQr = hinhThucThanhToan == "CHUYEN_KHOAN"

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    onClick = { hinhThucThanhToan = "CHUYEN_KHOAN" },
                    shape = RoundedCornerShape(9.dp),
                    color = if (isQr) PosColors.Navy else Color.Transparent,
                    modifier = Modifier.weight(1.15f).height(38.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode2,
                            contentDescription = null,
                            tint = if (isQr) Color.White else PosColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "VietQR Ngân hàng",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isQr) Color.White else PosColors.TextMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Surface(
                    onClick = { hinhThucThanhToan = "TIEN_MAT" },
                    shape = RoundedCornerShape(9.dp),
                    color = if (isCash) PosColors.Navy else Color.Transparent,
                    modifier = Modifier.weight(0.85f).height(38.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Payments,
                            contentDescription = null,
                            tint = if (isCash) Color.White else PosColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Tiền mặt",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isCash) Color.White else PosColors.TextMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (hinhThucThanhToan == "CHUYEN_KHOAN") {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, tint = PosColors.Navy, modifier = Modifier.size(30.dp))
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "VIETQR TỰ ĐỘNG ĐIỀN SỐ TIỀN",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.5.sp,
                                color = PosColors.Navy
                            )
                            Text(
                                text = "Số tiền: ${formatMoney(conPhaiThu)} • Nội dung: ${san.tenBan}",
                                fontSize = 12.sp,
                                color = PosColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // Khối 3B: TẠM THU / NHẬN TIỀN TRƯỚC (ghi vào Sổ thu Nhân viên) - ẩn ở Chế độ Đơn giản
        if (OperatingMode.tamThu || danhSachTamThu.isNotEmpty()) SectionCard(
            title = "Tạm thu / Đặt cọc trước",
            icon = "💵",
            trailingContent = {
                if (canTamThu) {
                    OutlinedButton(
                        onClick = {
                            if (!isMayQuayOnline) {
                                checkoutError = "Cần kết nối Wi-Fi tới Máy quầy trước khi thực hiện Tạm thu!"
                            } else {
                                showTamThuDialog = true
                            }
                        },
                        enabled = isMayQuayOnline,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, PosColors.Emerald),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Icon(Icons.Default.AddCard, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("+ Tạm thu", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    StatusPill("Không có quyền Tạm thu", PosColors.Slate)
                }
            }
        ) {
            if (danhSachTamThu.isEmpty()) {
                Text(
                    text = if (isMayQuay && !isMayQuayOnline) "⚠️ Đang mất kết nối Máy quầy — tạm khóa Tạm thu để tránh sai lệch quỹ."
                    else "Chưa có khoản tạm thu nào trên hóa đơn này.",
                    fontSize = 12.sp,
                    color = if (isMayQuay && !isMayQuayOnline) PosColors.Rose else PosColors.TextMuted
                )
            } else {
                danhSachTamThu.forEach { pt ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${if (pt.isTienMat) "💵 Tiền mặt" else "📲 Chuyển khoản"} • NV: ${pt.tenNhanVien}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${pt.ngay} • ${pt.ghiChu}",
                                fontSize = 11.sp,
                                color = PosColors.TextMuted,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = "-${formatMoney(pt.soTien)}",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PosColors.EmeraldDark
                        )
                    }
                }
            }
        }

        // Khối 4: Tổng kết tài chính nổi bật (Material Design Elevated Card)
        PosCard(
            containerColor = MaterialTheme.colorScheme.surface,
            borderWidth = 0.dp,
            elevation = 4.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (tienGio > 0L || isHourlyTable) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = if (activeHourlyMonLabel.isNotBlank()) "Tiền giờ (theo ca):" else "Tiền giờ $unitLower:",
                            fontSize = 13.sp,
                            color = PosColors.TextSecondary
                        )
                        Text(formatMoney(tienGio), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (AppConfig.isShopMode) "Tiền hàng hóa (trước KM):" else "Tiền món / dịch vụ (trước KM):", fontSize = 13.sp, color = PosColors.TextSecondary)
                    Text(formatMoney(tienDichVuGoc), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                }
                if (activePromos.isNotEmpty() || selectedKmId > 0L) {
                    com.kitsoft.quanlysan.ui.components.KhuyenMaiPickerButton(
                        activePromos = activePromos,
                        selectedKmId = selectedKmId,
                        subtotalBeforePromo = tongTruocGiam,
                        currentDiscountMoney = giamGia,
                        appliedKmLabel = appliedKmLabel,
                        enabled = !isApplyingPromo,
                        previewDiscountForPromo = { km -> km.tinhTienGiamTuOrder(regularItems, tongTruocGiam) },
                        onSelectPromo = { kmId -> if (!isApplyingPromo) handleSelectPromo(kmId) }
                    )
                }
                if (giamGia > 0L) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("🎁 Khuyến mãi ($appliedKmLabel):", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PosColors.Amber)
                        Text("-${formatMoney(giamGia)}", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.Amber)
                    }
                }
                if (daTamThu > 0L) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tổng cộng hóa đơn:", fontSize = 13.sp, color = PosColors.TextSecondary)
                        Text(formatMoney(tongThanhToan), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Đã tạm thu (${danhSachTamThu.size} lần):", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark)
                        Text("-${formatMoney(daTamThu)}", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.EmeraldDark)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), thickness = 1.dp)

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (daTamThu > 0L) "Cần thanh toán thêm" else "Cần thanh toán",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = buildString {
                                    append("${regularItems.size} mặt hàng")
                                    if (kmSplitItems.isNotEmpty()) append(" (+${kmSplitItems.size} KM)")
                                    append(" • ${if (hinhThucThanhToan == "CHUYEN_KHOAN") "VietQR" else "Tiền mặt"}")
                                },
                                fontSize = 11.5.sp,
                                color = PosColors.TextMuted
                            )
                        }
                        Text(
                            text = formatMoney(conPhaiThu),
                            style = PosText.moneyLarge,
                            color = PosColors.Crimson
                        )
                    }
                }
            }
        }

        // Khối cảnh báo bắt buộc kết nối Máy quầy trước khi tính tiền (chống ăn gian / sai lệch tiền mặt)
        if (isMayQuay && !isMayQuayOnline) {
            PosCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderColor = PosColors.Rose.copy(alpha = 0.45f),
                borderWidth = 1.dp,
                elevation = 3.5.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(PosColors.Rose.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.WifiOff, contentDescription = null, tint = PosColors.Rose, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = "MẤT KẾT NỐI MÁY QUẦY — TẠM KHÓA TÍNH TIỀN",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = PosColors.Rose
                        )
                    }
                    Text(
                        text = "Để chống thất thoát và đảm bảo hóa đơn được ghi vào SQLite tại quầy thu ngân (${AppConfig.mayQuayHost}:${AppConfig.mayQuayPort}), bạn cần kết nối Wi-Fi với Máy quầy trước khi thu tiền. Các món đã gọi vẫn được lưu an toàn trên máy.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            checkoutError = null
                            repository?.reconnectMayQuayNow()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(40.dp)
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Thử kết nối & Đồng bộ ngay", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }
                }
            }
        } else if (isMayQuay && pendingOutboxCount > 0) {
            PosCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderWidth = 0.dp,
                elevation = 3.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, tint = PosColors.Amber, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Đang có $pendingOutboxCount thao tác lưu tạm — hệ thống sẽ tự gửi lên Máy quầy trước khi chốt tiền.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (checkoutSuccessNote != null) {
            PosCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderWidth = 0.dp,
                elevation = 3.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = PosColors.Emerald, modifier = Modifier.size(19.dp))
                    Text(checkoutSuccessNote!!, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PosColors.EmeraldDark)
                }
            }
        }

        if (!canThuTien) {
            PosCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderWidth = 0.dp,
                elevation = 3.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(PosColors.Amber.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.LockPerson, contentDescription = null, tint = PosColors.Amber, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        text = if (usePrinter) {
                            "Tài khoản của bạn chưa được cấp quyền Thu tiền hoàn tất. Bạn có thể bấm \"Tính tiền & In phiếu\" hoặc \"Tạm thu\", sau đó nhờ Thu ngân / Quản lý chốt thu."
                        } else {
                            "Tài khoản của bạn chưa được cấp quyền Thu tiền hoàn tất. Bạn có thể bấm \"Tính tiền\" hoặc \"Tạm thu\", sau đó nhờ Thu ngân / Quản lý chốt thu."
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (checkoutError != null) {
            PosCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderColor = PosColors.Rose.copy(alpha = 0.45f),
                borderWidth = 1.dp,
                elevation = 3.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = PosColors.Rose, modifier = Modifier.size(19.dp))
                    Text(checkoutError!!, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PosColors.Rose)
                }
            }
        }

        // Cấu hình nhanh số lượng phiếu in khi Tính tiền và Thu tiền (0 = Không in)
        if (usePrinter) {
            PosCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderWidth = 0.dp,
                elevation = 3.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "🖨️ Số phiếu in tự động (0 = Không in)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        @Composable
                        fun MiniCopyBox(
                            label: String,
                            copies: Int,
                            onUpdate: (Int) -> Unit,
                            modifier: Modifier = Modifier
                        ) {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = modifier
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 4.dp)
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Surface(
                                            onClick = { if (copies > 0) onUpdate(copies - 1) },
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("−", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                                            }
                                        }
                                        Text(
                                            text = "$copies",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (copies > 0) PosColors.EmeraldDark else PosColors.TextMuted,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 3.dp)
                                        )
                                        Surface(
                                            onClick = { if (copies < 5) onUpdate(copies + 1) },
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("+", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        MiniCopyBox(
                            label = "Tạm tính",
                            copies = ShopPreferences.printCopiesTinhTien,
                            onUpdate = { ShopPreferences.savePrintCopiesTinhTien(it) },
                            modifier = Modifier.weight(1f)
                        )
                        MiniCopyBox(
                            label = "Thu tiền",
                            copies = ShopPreferences.printCopiesThuTien,
                            onUpdate = { ShopPreferences.savePrintCopiesThuTien(it) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Khối 5: Bước 2 — Dấu check bắt buộc xác nhận đúng số tiền cần thu (luôn hiển thị ở mọi chế độ sau Bước 1 Tạm tính)
        if (daChotTinhTien) {
            PosCard(
                onClick = { isConfirmed = !isConfirmed },
                containerColor = if (isConfirmed) PosColors.CrimsonLight else MaterialTheme.colorScheme.surface,
                borderColor = if (isConfirmed) PosColors.Crimson else PosColors.Amber.copy(alpha = 0.55f),
                borderWidth = 1.4.dp,
                elevation = 2.5.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Checkbox(
                        checked = isConfirmed,
                        onCheckedChange = { isConfirmed = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = PosColors.Crimson,
                            uncheckedColor = PosColors.Slate
                        )
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Xác nhận thu đủ ${formatMoney(conPhaiThu)}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = if (isConfirmed) PosColors.Crimson else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                daTamThu > 0L ->
                                    "Tổng đơn ${formatMoney(tongThanhToan)} • Đã tạm thu ${formatMoney(daTamThu)} • Còn thu ${formatMoney(conPhaiThu)}"
                                isConfirmed ->
                                    "Đã xác nhận đúng số tiền cần thu — sẵn sàng bấm Thu tiền để hoàn tất"
                                else ->
                                    "Thao tác quan trọng: Tích dấu check xác nhận số tiền cần thu để mở khóa nút Thu tiền"
                            },
                            fontSize = 11.5.sp,
                            color = if (isConfirmed) PosColors.Crimson else PosColors.TextMuted
                        )
                    }
                }
            }
        }

        if (includeInlineActions) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!daChotTinhTien) {
                    Button(
                        onClick = { handleChotTinhTienVaIn(forceManualPrint = false) },
                        enabled = canTinhTien && !isChotting,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Navy),
                        modifier = Modifier.weight(1.05f).height(50.dp)
                    ) {
                        Icon(
                            imageVector = if (autoTinhTienCopies > 0) Icons.Default.Print else Icons.Default.ReceiptLong,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                isChotting -> "Đang tạm tính..."
                                autoTinhTienCopies <= 0 -> "Bước 1: Tạm tính"
                                autoTinhTienCopies == 1 -> "Tạm tính & In (${ShopPreferences.invoicePaperFormat.shortLabel})"
                                else -> "Tạm tính & In ${autoTinhTienCopies}p (${ShopPreferences.invoicePaperFormat.shortLabel})"
                            },
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { handleChotTinhTienVaIn(forceManualPrint = true) },
                        enabled = canTinhTien && !isChotting,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, PosColors.Navy),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Navy),
                        modifier = Modifier.height(50.dp)
                    ) {
                        Icon(
                            imageVector = if (usePrinter) Icons.Default.Print else Icons.Default.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (usePrinter) "In tạm tính (${ShopPreferences.invoicePaperFormat.shortLabel})" else "Đã tạm tính",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Button(
                    onClick = { executeSafeCheckout() },
                    enabled = canProceedCheckout,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (daChotTinhTien) PosColors.Crimson else PosColors.Slate),
                    modifier = Modifier.weight(1.15f).height(50.dp)
                ) {
                    if (isPaying) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Đang thu tiền...", fontWeight = FontWeight.ExtraBold, fontSize = 13.5.sp, maxLines = 1, softWrap = false)
                    } else {
                        Icon(
                            imageVector = when {
                                !daChotTinhTien -> Icons.Default.Lock
                                !canThuTien -> Icons.Default.LockPerson
                                !isMayQuayOnline -> Icons.Default.WifiOff
                                isConfirmed -> Icons.Default.CheckCircle
                                else -> Icons.Default.Lock
                            },
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                !daChotTinhTien -> "Bước 2: Thu tiền"
                                !canThuTien -> "Chưa có quyền Thu tiền"
                                !isMayQuayOnline -> "Cần kết nối Máy quầy"
                                isConfirmed -> "Thu tiền ${formatMoney(conPhaiThu)}"
                                else -> "Tích xác nhận số tiền"
                            },
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // HEADER NAVY CHUẨN VINSCHOOLONE DEMO
        AppHeader(
            title = "Thanh toán • ${san.tenBan}",
            onBack = onDismiss,
            actions = {
                if (onOpenQuickOrder != null && canAddOrder) {
                    Surface(
                        onClick = { onOpenQuickOrder(san) },
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (AppConfig.isShopMode) "+ Chọn hàng" else "+ Gọi món",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                if (canTinhTien && (regularItems.isNotEmpty() || tienGio > 0L)) {
                    Surface(
                        onClick = {
                            val snap = buildThanhToanReceipt(daThuTien = false)
                            coroutineScope.launch {
                                com.kitsoft.quanlysan.printer.PosPrinterService.shareReceiptAsImage(snap).onSuccess { msg ->
                                    checkoutSuccessNote = msg
                                }.onFailure { err ->
                                    checkoutError = err.message ?: "Không thể chia sẻ ảnh hóa đơn!"
                                }
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Chia sẻ ảnh bill", tint = Color.White, modifier = Modifier.size(15.dp))
                            if (!windowInfo.isPhone) {
                                Spacer(Modifier.width(5.dp))
                                Text("Gửi bill", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        )

        if (isDesktopSplit) {
            // MÁY TÍNH: CHIA 2 CỘT RÕ RÀNG (CHI TIẾT HÓA ĐƠN TRÁI | THU TIỀN PHẢI)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight()
                        .smartphoneVerticalScroll(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LeftInvoiceDetailsColumn()
                }

                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                        .smartphoneVerticalScroll(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    RightPaymentSummaryColumn(includeInlineActions = true)
                }
            }
        } else {
            // ĐIỆN THOẠI: CUỘN DỌC + THANH XÁC NHẬN DƯỚI CÙNG SÁT ĐÁY MÀN HÌNH
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .smartphoneVerticalScroll()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LeftInvoiceDetailsColumn()
                RightPaymentSummaryColumn(includeInlineActions = false)
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 0.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val checkoutBtnLabel = when {
                    !daChotTinhTien -> "Bước 2: Thu tiền"
                    !canThuTien -> "Khóa Thu tiền"
                    !isMayQuayOnline -> "Mất kết nối Quầy"
                    isConfirmed -> "Thu tiền ${formatMoney(conPhaiThu)}"
                    else -> if (windowInfo.isNarrowPhone) "Tích xác nhận" else "Tích xác nhận số tiền"
                }

                if (windowInfo.isFoldableCover) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 9.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (!daChotTinhTien) {
                            Button(
                                onClick = { handleChotTinhTienVaIn(forceManualPrint = false) },
                                enabled = canTinhTien && !isChotting,
                                shape = RoundedCornerShape(11.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Navy),
                                modifier = Modifier.fillMaxWidth().height(44.dp)
                            ) {
                                Text(
                                    text = when {
                                        isChotting -> "Đang tạm tính..."
                                        autoTinhTienCopies > 0 -> "Tạm tính & In (${ShopPreferences.invoicePaperFormat.shortLabel})"
                                        else -> "Bước 1: Tạm tính"
                                    },
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { handleChotTinhTienVaIn(forceManualPrint = true) },
                                enabled = canTinhTien && !isChotting,
                                shape = RoundedCornerShape(11.dp),
                                border = BorderStroke(1.dp, PosColors.Navy),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Navy),
                                modifier = Modifier.fillMaxWidth().height(40.dp)
                            ) {
                                Text(
                                    text = if (usePrinter) "In tạm tính (${ShopPreferences.invoicePaperFormat.shortLabel})" else "✓ Đã tạm tính",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Button(
                            onClick = { executeSafeCheckout() },
                            enabled = canProceedCheckout,
                            shape = RoundedCornerShape(11.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (daChotTinhTien) PosColors.Crimson else PosColors.Slate),
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            if (isPaying) {
                                CircularProgressIndicator(modifier = Modifier.size(17.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Đang thu tiền...", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                            } else {
                                Text(
                                    text = checkoutBtnLabel,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!daChotTinhTien) {
                            Button(
                                onClick = { handleChotTinhTienVaIn(forceManualPrint = false) },
                                enabled = canTinhTien && !isChotting,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Navy),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (autoTinhTienCopies > 0) Icons.Default.Print else Icons.Default.ReceiptLong,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = when {
                                        isChotting -> "Đang tạm tính..."
                                        autoTinhTienCopies > 0 && !windowInfo.isNarrowPhone -> "Tạm tính (${ShopPreferences.invoicePaperFormat.shortLabel})"
                                        else -> "Bước 1: Tạm tính"
                                    },
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { handleChotTinhTienVaIn(forceManualPrint = true) },
                                enabled = canTinhTien && !isChotting,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, PosColors.Navy),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Navy),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (usePrinter) Icons.Default.Print else Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (usePrinter) "In (${ShopPreferences.invoicePaperFormat.shortLabel})" else "Đã tạm tính",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Button(
                            onClick = { executeSafeCheckout() },
                            enabled = canProceedCheckout,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (daChotTinhTien) PosColors.Crimson else PosColors.Slate),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            if (isPaying) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Đang thu tiền...", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                            } else {
                                Icon(
                                    imageVector = when {
                                        !daChotTinhTien -> Icons.Default.Lock
                                        !canThuTien -> Icons.Default.LockPerson
                                        !isMayQuayOnline -> Icons.Default.WifiOff
                                        isConfirmed -> Icons.Default.CheckCircle
                                        else -> Icons.Default.Lock
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = checkoutBtnLabel,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingPriceItem != null) {
        val targetItem = editingPriceItem!!
        val catalogMon = menuById[targetItem.idFood]
        val catalogGia = catalogMon?.donGia ?: targetItem.donGia
        val isSettingFixedPrice = catalogMon != null && !catalogMon.isGiaDong && targetItem.donGia == 0L
        DialogSuaGiaMon(
            tenFood = targetItem.tenFood,
            dviTinh = targetItem.dviTinh,
            soLuong = targetItem.soLuong,
            currentDonGia = targetItem.donGia,
            defaultDonGia = catalogGia,
            isFixedCatalogPrice = isSettingFixedPrice,
            onDismiss = { editingPriceItem = null },
            onConfirm = { newGia ->
                editingPriceItem = null
                val prevOrders = orderList
                orderList = orderList.map {
                    if (it == targetItem) it.copy(donGia = newGia, thanhTienDb = (newGia * it.soLuong).toLong())
                    else it
                }
                if (repository != null) {
                    coroutineScope.launch {
                        if (catalogMon != null && !catalogMon.isGiaDong && newGia > 0L && SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)) {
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
                            )
                        }
                        val res = repository.capNhatGiaMon(
                            idHdCt = targetItem.idHdct,
                            idHdon = if (targetItem.idHdon > 0L) targetItem.idHdon else san.idHdonHienTai,
                            donGia = newGia,
                            idBan = san.idBan,
                            idFood = targetItem.idFood,
                            tenFood = targetItem.tenFood,
                            dviTinh = targetItem.dviTinh,
                            soLuong = targetItem.soLuong
                        )
                        if (res.isSuccess) {
                            reloadDetail()
                        } else {
                            orderList = prevOrders
                            checkoutError = res.exceptionOrNull()?.message ?: "Không thể cập nhật đơn giá!"
                        }
                    }
                }
            }
        )
    }

    if (showCloseEmptyInvoiceDialog) {
        EmptyInvoiceCloseDialog(
            targetName = san.tenBan,
            isBusy = isPaying,
            onDismiss = { showCloseEmptyInvoiceDialog = false },
            onConfirmClose = {
                showCloseEmptyInvoiceDialog = false
                val repo = repository
                if (repo == null) {
                    onDismiss()
                    return@EmptyInvoiceCloseDialog
                }
                isPaying = true
                coroutineScope.launch {
                    val res = repo.huyMoSan(san.idBan)
                    isPaying = false
                    res.onSuccess {
                        onDismiss()
                    }.onFailure { err ->
                        checkoutError = err.message ?: "Không thể đóng hóa đơn trống!"
                    }
                }
            }
        )
    }

    if (cancellingItem != null) {
        val targetItem = cancellingItem!!
        DialogHuyMon(
            tenFood = targetItem.tenFood,
            dviTinh = targetItem.dviTinh,
            soLuong = targetItem.soLuong,
            thanhTien = targetItem.thanhTien,
            defaultCancelQty = cancellingDefaultQty,
            isSubmitting = isCancellingItem,
            onDismiss = { cancellingItem = null },
            onConfirm = { lyDo, soLuongHuy ->
                val repo = repository
                if (repo == null) {
                    if (soLuongHuy >= targetItem.soLuong - 1e-6) {
                        orderList = orderList.filter { it != targetItem }
                    } else {
                        val remain = targetItem.soLuong - soLuongHuy
                        orderList = orderList.map {
                            if (it == targetItem) it.copy(soLuong = remain, thanhTienDb = (it.donGia * remain).toLong()) else it
                        }
                    }
                    cancellingItem = null
                    return@DialogHuyMon
                }
                isCancellingItem = true
                checkoutError = null
                checkoutSuccessNote = null
                coroutineScope.launch {
                    val res = repo.huyMon(
                        idHdCt = targetItem.idHdct,
                        idHdon = if (targetItem.idHdon > 0L) targetItem.idHdon else san.idHdonHienTai,
                        idBan = san.idBan,
                        idFood = targetItem.idFood,
                        lyDoHuy = lyDo,
                        soLuongHuy = soLuongHuy,
                        tenFood = targetItem.tenFood,
                        dviTinh = targetItem.dviTinh,
                        donGia = targetItem.donGia,
                        soLuong = targetItem.soLuong,
                        tenBan = san.tenBan
                    )
                    isCancellingItem = false
                    res.onSuccess {
                        cancellingItem = null
                        checkoutSuccessNote = "Đã hủy ${formatQuantity(soLuongHuy)} ${targetItem.tenFood} • Lý do: $lyDo (đã ghi Thống kê Hủy món)."
                        reloadDetail()
                    }.onFailure { err ->
                        cancellingItem = null
                        checkoutError = err.message ?: "Không thể hủy món!"
                    }
                }
            }
        )
    }

    if (showTamThuDialog) {
        var soTienInput by remember(conPhaiThu) {
            mutableStateOf(if (conPhaiThu > 0L) (conPhaiThu / 2L).coerceAtLeast(50_000L).coerceAtMost(conPhaiThu).toString() else "100000")
        }
        var htTamThu by remember { mutableStateOf("TIEN_MAT") }
        var ghiChuTamThu by remember { mutableStateOf("") }
        var isSubmittingTamThu by remember { mutableStateOf(false) }
        var errTamThu by remember { mutableStateOf<String?>(null) }
        val quickTamThu = listOf(50_000L, 100_000L, 200_000L, 500_000L)

        AlertDialog(
            onDismissRequest = { if (!isSubmittingTamThu) showTamThuDialog = false },
            title = {
                Text("💵 Tạm thu • ${san.tenBan}", fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Người thu: ${SessionManager.currentUser?.tenNhanVien ?: "Nhân viên"} • Còn phải thu: ${formatMoney(conPhaiThu)}",
                        fontSize = 12.5.sp,
                        color = PosColors.TextSecondary
                    )
                    if (errTamThu != null) {
                        Text(errTamThu!!, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = soTienInput,
                        onValueChange = { soTienInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Số tiền tạm thu (*)") },
                        suffix = { Text("đ", fontWeight = FontWeight.Bold) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        quickTamThu.forEach { amt ->
                            Surface(
                                onClick = { soTienInput = amt.toString() },
                                shape = RoundedCornerShape(7.dp),
                                color = if (soTienInput == amt.toString()) PosColors.Emerald else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "${amt / 1000}k",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (soTienInput == amt.toString()) Color.White else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                        }
                        if (conPhaiThu > 0L) {
                            Surface(
                                onClick = { soTienInput = conPhaiThu.toString() },
                                shape = RoundedCornerShape(7.dp),
                                color = if (soTienInput == conPhaiThu.toString()) PosColors.Blue else PosColors.BlueBg,
                                modifier = Modifier.weight(1.1f)
                            ) {
                                Text(
                                    text = "100%",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (soTienInput == conPhaiThu.toString()) Color.White else PosColors.Blue,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("TIEN_MAT" to "💵 Tiền mặt", "CHUYEN_KHOAN" to "📲 Chuyển khoản").forEach { (code, label) ->
                            val sel = htTamThu == code
                            Surface(
                                onClick = { htTamThu = code },
                                shape = RoundedCornerShape(9.dp),
                                color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 9.dp)
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = ghiChuTamThu,
                        onValueChange = { ghiChuTamThu = it },
                        label = { Text("Ghi chú (tùy chọn)") },
                        placeholder = { Text("VD: Khách cọc trước 2 giờ...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = soTienInput.toLongOrNull() ?: 0L
                        if (amt <= 0L) {
                            errTamThu = "Vui lòng nhập số tiền lớn hơn 0!"
                            return@Button
                        }
                        if (repository == null) return@Button
                        isSubmittingTamThu = true
                        errTamThu = null
                        coroutineScope.launch {
                            val res = repository.tamThu(
                                idBan = san.idBan,
                                soTien = amt,
                                hinhThuc = htTamThu,
                                ghiChu = ghiChuTamThu
                            )
                            isSubmittingTamThu = false
                            res.onSuccess { pt ->
                                showTamThuDialog = false
                                checkoutSuccessNote = "Đã ghi nhận Tạm thu ${formatMoney(pt.soTien)} vào sổ thu của ${pt.tenNhanVien}!"
                                reloadDetail()
                            }.onFailure { err ->
                                errTamThu = err.message ?: "Không thể lưu phiếu tạm thu!"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                    enabled = !isSubmittingTamThu
                ) {
                    Text(if (isSubmittingTamThu) "Đang lưu..." else "Xác nhận Tạm thu", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showTamThuDialog = false }, enabled = !isSubmittingTamThu) {
                    Text("Hủy")
                }
            }
        )
    }

    if (showPrintDialog) {
        val activePaperFmt = ShopPreferences.invoicePaperFormat
        val receiptToPrint = remember(san, regularItems, tienGio, tienDichVuGoc, giamGia, tongThanhToan, daTamThu, conPhaiThu, hinhThucThanhToan, activePaperFmt) {
            buildThanhToanReceipt(daThuTien = false)
        }

        DialogInPhieuPos58(
            receipt = receiptToPrint,
            initialCopies = printDialogCopies,
            onDismissRequest = { showPrintDialog = false }
        )
    }

    if (paidReceiptToPreview != null) {
        DialogInPhieuPos58(
            receipt = paidReceiptToPreview!!,
            initialCopies = paidPrintCopies,
            onDismissRequest = {
                paidReceiptToPreview = null
                onConfirmThanhToan(san.idBan)
                onDismiss()
            }
        )
    }
}
