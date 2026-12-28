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
import androidx.compose.ui.text.style.TextOverflow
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
import com.kitsoft.quanlysan.ui.components.CashTenderPanel
import com.kitsoft.quanlysan.ui.components.DialogHuyMon
import com.kitsoft.quanlysan.ui.components.DialogInPhieuPos58
import com.kitsoft.quanlysan.ui.components.DialogSuaGiaMon
import com.kitsoft.quanlysan.ui.components.EmptyInvoiceCloseDialog
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.components.resolveCustomGuestText
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.KitStorage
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
    var selectedKmIds by remember(san.idBan) { mutableStateOf<List<Long>>(emptyList()) }
    var serverKmName by remember(san.idBan) { mutableStateOf("") }
    var isApplyingPromo by remember(san.idBan) { mutableStateOf(false) }
    var isPaymentGuideDismissed by remember {
        mutableStateOf(KitStorage.getBoolean("UI_HINT_THANH_TOAN_GUIDE_DISMISSED_V1", false))
    }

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
            selectedKmIds = data.appliedKmIds.ifEmpty { if (data.idKmai > 0L) listOf(data.idKmai) else emptyList() }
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
    val activePromos = remember(khuyenMaiList, selectedKmIds) {
        khuyenMaiList.filter { it.isApDungHomNay() || it.idKm in selectedKmIds }
    }
    val selectedPromos = remember(khuyenMaiList, selectedKmIds) {
        selectedKmIds.mapNotNull { id -> khuyenMaiList.firstOrNull { it.idKm == id } }
    }

    fun handleSelectPromos(targetKmIds: List<Long>) {
        checkoutError = null
        checkoutSuccessNote = null
        val cleanIds = targetKmIds.filter { it > 0L }.distinct()
        val repo = repository
        if (repo == null) {
            selectedKmIds = cleanIds
            return
        }
        isApplyingPromo = true
        coroutineScope.launch {
            val res = if (cleanIds.isEmpty()) {
                repo.huyKhuyenMaiBan(san.idBan)
            } else {
                repo.apNhieuKhuyenMaiChoBan(san.idBan, cleanIds)
            }
            isApplyingPromo = false
            res.onSuccess { data ->
                orderList = data.chiTietMon
                daChotTinhTien = data.daChotTinhTien == 1
                daTamThuServer = data.daTamThu
                selectedKmIds = data.appliedKmIds.ifEmpty { if (data.idKmai > 0L) listOf(data.idKmai) else emptyList() }
                serverKmName = data.tenKhuyenMai
                checkoutSuccessNote = if (cleanIds.isEmpty()) {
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
    val giamGia = remember(selectedPromos, regularItems, giamGiaTuDong, tongTruocGiam) {
        if (giamGiaTuDong > 0L) {
            giamGiaTuDong.coerceIn(0L, tongTruocGiam)
        } else {
            com.kitsoft.quanlysan.model.computeStackedPromosFromOrder(selectedPromos, regularItems, tongTruocGiam).tongGiam
        }
    }
    val tienDichVu = (tienDichVuGoc - giamGia).coerceAtLeast(0L)
    val tongThanhToan = (tongTruocGiam - giamGia).coerceAtLeast(0L)
    val daTamThu = daTamThuServer
    val conPhaiThu = (tongThanhToan - daTamThu).coerceAtLeast(0L)
    val appliedKmLabel = serverKmName.ifBlank { selectedPromos.joinToString(" + ") { it.tenKm } }

    var hinhThucThanhToan by remember(san.idBan) { mutableStateOf("TIEN_MAT") }
    var khachDuaStr by remember(san.idBan) { mutableStateOf("") }
    val khachDua = khachDuaStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
    // Bước 2 (Thu tiền) là thao tác quan trọng: luôn yêu cầu tích dấu check xác nhận đúng số tiền cần thu (tự reset khi số tiền đổi)
    var isConfirmed by remember(san.idBan, daChotTinhTien, conPhaiThu) { mutableStateOf(false) }
    var showPrintDialog by remember(san.idBan) { mutableStateOf(false) }
    var isConfirmingTamTinhDialog by remember(san.idBan) { mutableStateOf(false) }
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
        val validExtraPaid = if (daThuTien && hinhThucThanhToan == "TIEN_MAT" && khachDua > 0L && khachDua >= conPhaiThu) khachDua else 0L
        val receiptKhachDua = if (validExtraPaid > 0L) daTamThu + validExtraPaid else 0L
        val receiptTienThua = if (validExtraPaid > conPhaiThu) validExtraPaid - conPhaiThu else 0L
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
            tienKhachDua = receiptKhachDua,
            tienThua = receiptTienThua,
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
    val isCashShort = hinhThucThanhToan == "TIEN_MAT" && khachDua > 0L && conPhaiThu > 0L && khachDua < conPhaiThu
    val canProceedCheckout = canThuTien && daChotTinhTien && isConfirmed && !isCashShort && isMayQuayOnline && !isPaying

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
        if (!forceManualPrint && !daChotTinhTien) {
            // Bước 1: Mở hộp thoại Xem trước hóa đơn để người dùng chọn số lượng phiếu in rồi bấm Tạm tính
            printDialogCopies = if (usePrinter) ShopPreferences.printCopiesTinhTien else 0
            isConfirmingTamTinhDialog = true
            showPrintDialog = true
            return
        }
        // Khi đã Tạm tính rồi và bấm "In tạm tính" -> mở hộp thoại xem trước & in lại
        printDialogCopies = ShopPreferences.printCopiesTinhTien.coerceAtLeast(1)
        isConfirmingTamTinhDialog = false
        showPrintDialog = true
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
                idKm = if (giamGia > 0L) (selectedKmIds.firstOrNull() ?: 0L) else 0L,
                tienKhachDua = if (hinhThucThanhToan == "TIEN_MAT" && khachDua > 0L) khachDua else 0L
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
        val customGuestNote = com.kitsoft.quanlysan.ui.components.resolveCustomGuestText(san)
            ?.takeIf { !it.equals(san.tenBan, ignoreCase = true) }
        val billCode = if (san.idHdonHienTai > 0L) "#HD-${san.idHdonHienTai}" else "#HD-${san.idBan}"
        val tongPhan = regularItems.sumOf { it.soLuong }

        // Gộp toàn bộ thông tin phiếu + giờ phục vụ + chi tiết món vào 1 Card gọn gàng duy nhất
        PosCard(elevation = 2.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // 1. Thanh tiêu đề phiếu gọn (không lặp lại tên bàn/khách đã hiện trên AppHeader)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Phiếu $billCode",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isLoadingChiTiet || isApplyingPromo) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                            }
                        }
                        Text(
                            text = buildString {
                                if (!customGuestNote.isNullOrBlank()) append("$customGuestNote • ")
                                if (san.sdtKhach.isNotBlank()) append("${san.sdtKhach} • ")
                                append("Vào ${san.tgBatDau.ifBlank { "Đang mở" }} • $thoiGianHienThi")
                                if (nguoiTinhTien.isNotBlank() && daChotTinhTien) append(" • Tạm tính: $nguoiTinhTien")
                            },
                            fontSize = 12.sp,
                            color = PosColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusPill(
                            text = buildString {
                                append("${regularItems.size} món (${formatQuantity(tongPhan)})")
                                if (kmSplitItems.isNotEmpty()) append(" +${kmSplitItems.size} KM")
                            },
                            color = MaterialTheme.colorScheme.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (daChotTinhTien) PosColors.Amber.copy(alpha = 0.14f) else PosColors.Emerald.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = if (daChotTinhTien) "Chờ thu tiền" else "Đang phục vụ",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (daChotTinhTien) PosColors.Amber else PosColors.Emerald,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp)
                            )
                        }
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

                // 2. Dòng hướng dẫn lần đầu (có dấu X để đóng vĩnh viễn sau khi đã xem)
                if (!isPaymentGuideDismissed) {
                    val hintColor = if (daChotTinhTien) PosColors.Amber else PosColors.Navy
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(hintColor.copy(alpha = 0.08f))
                            .padding(start = 14.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (daChotTinhTien) Icons.Default.ReceiptLong else Icons.Default.Info,
                            contentDescription = null,
                            tint = hintColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (daChotTinhTien) {
                                "Bước 2/2: Tích dấu check xác nhận số tiền rồi bấm Thu tiền. Đổi/hủy món bấm (-) để ghi lý do."
                            } else {
                                "Bước 1/2: Kiểm tra món & khuyến mãi rồi bấm \"Tạm tính\" trước khi chuyển sang Thu tiền."
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                isPaymentGuideDismissed = true
                                KitStorage.putBoolean("UI_HINT_THANH_TOAN_GUIDE_DISMISSED_V1", true)
                            },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Đóng hướng dẫn",
                                tint = PosColors.TextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                // 3. Tiền giờ phục vụ (chỉ hiển thị khi bàn/sân thực sự có tính giờ)
                if (isHourlyTable || tienGio > 0L) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PosColors.Emerald.copy(alpha = 0.05f))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (activeHourlyMonLabel.isNotBlank()) {
                                    "⏱️ Tiền giờ theo ca ($activeHourlyMonLabel)"
                                } else {
                                    "⏱️ Tiền giờ $unitLower (${san.loaiSan.tenHienThi})"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    moTaTienGioServer.isNotBlank() -> moTaTienGioServer
                                    defaultHourlyMon != null -> "${formatMoney(defaultHourlyMon.donGiaGioHienTai())} / giờ (theo ca)"
                                    else -> "${formatMoney(san.donGiaGio)} / giờ"
                                },
                                fontSize = 11.5.sp,
                                color = PosColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = formatMoney(tienGio),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PosColors.EmeraldDark
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

                // 4. Danh sách món & dịch vụ gọn gàng trong cùng Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (orderList.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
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
                                                fontSize = 12.5.sp,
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
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PosColors.Amber,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.widthIn(min = 80.dp)
                                        )
                                        if (canRemoveOrder && item.idHdct > 0L) {
                                            IconButton(
                                                onClick = { handleRemoveSingleKmLine(item) },
                                                modifier = Modifier.size(24.dp)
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
                                    if (!windowInfo.isPhone || windowInfo.widthDp >= 520.dp) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(
                                                    horizontal = if (isMissingPriceRow || isDuplicateItemRow) 8.dp else 0.dp,
                                                    vertical = 8.dp
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            // Tên món + đơn giá gọn trên cột trái
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = item.tenFood,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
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
                                                            Icon(Icons.Default.Edit, contentDescription = "Đổi giá", tint = PosColors.Amber, modifier = Modifier.size(11.dp))
                                                            Text(
                                                                text = buildString {
                                                                    append(if (item.donGia > 0L) formatMoney(item.donGia) else "Nhập giá")
                                                                    if (item.dviTinh.isNotBlank()) append(" / ${item.dviTinh}")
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
                                                        text = buildString {
                                                            append(formatMoney(item.donGia))
                                                            if (item.dviTinh.isNotBlank()) append(" / ${item.dviTinh}")
                                                        },
                                                        fontSize = 11.5.sp,
                                                        color = PosColors.TextMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            // Bộ tăng/giảm SL
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Surface(
                                                    onClick = { handleThayDoiSoLuong(item, -1) },
                                                    shape = CircleShape,
                                                    color = PosColors.RoseBg,
                                                    modifier = Modifier.size(26.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(Icons.Default.Remove, contentDescription = "Giảm", tint = PosColors.Rose, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                                Text(
                                                    text = item.soLuongHienThi,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.widthIn(min = 20.dp)
                                                )
                                                Surface(
                                                    onClick = { handleThayDoiSoLuong(item, 1) },
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    modifier = Modifier.size(26.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(Icons.Default.Add, contentDescription = "Tăng", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                            }

                                            // Thành tiền
                                            Text(
                                                text = formatMoney(item.thanhTien),
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = PosColors.EmeraldDark,
                                                textAlign = TextAlign.End,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.widthIn(min = 72.dp)
                                            )

                                            // Trước Tính tiền: Xóa nháp | Sau Tính tiền: Hủy món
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
                                                    shape = RoundedCornerShape(7.dp),
                                                    color = PosColors.RoseBg,
                                                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.35f))
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Icon(Icons.Default.Close, contentDescription = "Hủy món", tint = PosColors.Rose, modifier = Modifier.size(12.dp))
                                                        Text("Hủy", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose, maxLines = 1, softWrap = false)
                                                    }
                                                }
                                            } else {
                                                Surface(
                                                    onClick = { handleXoaMonNhap(item) },
                                                    shape = RoundedCornerShape(7.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa nháp", tint = PosColors.TextSecondary, modifier = Modifier.size(12.dp))
                                                        Text("Xóa", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = PosColors.TextSecondary, maxLines = 1, softWrap = false)
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        // Điện thoại hẹp: 2 dòng gọn gàng để tên món không bị bó hẹp
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(
                                                    horizontal = if (isMissingPriceRow || isDuplicateItemRow) 8.dp else 0.dp,
                                                    vertical = 6.dp
                                                ),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = item.tenFood,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                                )
                                                Text(
                                                    text = formatMoney(item.thanhTien),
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
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(modifier = Modifier.weight(1f)) {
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
                                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                            ) {
                                                                Icon(Icons.Default.Edit, contentDescription = "Đổi giá", tint = PosColors.Amber, modifier = Modifier.size(11.dp))
                                                                Text(
                                                                    text = buildString {
                                                                        append(if (item.donGia > 0L) formatMoney(item.donGia) else "Nhập giá")
                                                                        if (item.dviTinh.isNotBlank()) append(" / ${item.dviTinh}")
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
                                                            text = buildString {
                                                                append(formatMoney(item.donGia))
                                                                if (item.dviTinh.isNotBlank()) append(" / ${item.dviTinh}")
                                                            },
                                                            fontSize = 11.5.sp,
                                                            color = PosColors.TextMuted,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Surface(
                                                        onClick = { handleThayDoiSoLuong(item, -1) },
                                                        shape = CircleShape,
                                                        color = PosColors.RoseBg,
                                                        modifier = Modifier.size(26.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(Icons.Default.Remove, contentDescription = "Giảm", tint = PosColors.Rose, modifier = Modifier.size(14.dp))
                                                        }
                                                    }
                                                    Text(
                                                        text = item.soLuongHienThi,
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        textAlign = TextAlign.Center,
                                                        modifier = Modifier.widthIn(min = 20.dp)
                                                    )
                                                    Surface(
                                                        onClick = { handleThayDoiSoLuong(item, 1) },
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.primaryContainer,
                                                        modifier = Modifier.size(26.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(Icons.Default.Add, contentDescription = "Tăng", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                        }
                                                    }
                                                }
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
                                                        shape = RoundedCornerShape(7.dp),
                                                        color = PosColors.RoseBg,
                                                        border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.35f))
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                        ) {
                                                            Icon(Icons.Default.Close, contentDescription = "Hủy món", tint = PosColors.Rose, modifier = Modifier.size(12.dp))
                                                            Text("Hủy", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose, maxLines = 1, softWrap = false)
                                                        }
                                                    }
                                                } else {
                                                    Surface(
                                                        onClick = { handleXoaMonNhap(item) },
                                                        shape = RoundedCornerShape(7.dp),
                                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                        ) {
                                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa nháp", tint = PosColors.TextSecondary, modifier = Modifier.size(12.dp))
                                                            Text("Xóa", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = PosColors.TextSecondary, maxLines = 1, softWrap = false)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (idx < orderList.size - 1 && !item.isKhuyenMaiLine) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(top = 4.dp),
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cộng tiền món:",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PosColors.TextSecondary
                            )
                            Text(formatMoney(tienDichVuGoc), fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.EmeraldDark)
                        }
                    }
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
        val isCash = hinhThucThanhToan == "TIEN_MAT"
        val isQr = hinhThucThanhToan == "CHUYEN_KHOAN"
        val hasDetailedBreakdown = tienGio > 0L || isHourlyTable || giamGia > 0L || daTamThu > 0L

        // Gộp toàn bộ khối Thanh toán (Hình thức + Tạm thu/KM + Tổng tiền + In + Xác nhận + Nút thao tác) vào 1 Card gọn duy nhất
        PosCard(
            containerColor = MaterialTheme.colorScheme.surface,
            borderWidth = 0.dp,
            elevation = 2.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Hình thức thanh toán (Segmented Switcher gọn)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.background)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        onClick = { hinhThucThanhToan = "CHUYEN_KHOAN" },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isQr) PosColors.Navy else Color.Transparent,
                        modifier = Modifier.weight(1.1f).height(36.dp)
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
                            Spacer(Modifier.width(5.dp))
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
                        shape = RoundedCornerShape(8.dp),
                        color = if (isCash) PosColors.Navy else Color.Transparent,
                        modifier = Modifier.weight(0.9f).height(36.dp)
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
                            Spacer(Modifier.width(5.dp))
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

                if (isQr) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.QrCode2, contentDescription = null, tint = PosColors.Navy, modifier = Modifier.size(24.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = "VIETQR TỰ ĐỘNG ĐIỀN SỐ TIỀN",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 11.sp,
                                    color = PosColors.Navy
                                )
                                Text(
                                    text = "${formatMoney(conPhaiThu)} • ND: ${san.tenBan}",
                                    fontSize = 11.5.sp,
                                    color = PosColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // 2. Tạm thu / Đặt cọc & Khuyến mãi (gộp gọn 1 dòng tiêu đề, không tạo card rỗng)
                if (OperatingMode.tamThu || danhSachTamThu.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (daTamThu > 0L) "💵 Tạm thu (${danhSachTamThu.size} lần)" else "💵 Tạm thu / Đặt cọc",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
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
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, PosColors.Emerald),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(Icons.Default.AddCard, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("+ Tạm thu", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (danhSachTamThu.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.background)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            danhSachTamThu.forEach { pt ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${if (pt.isTienMat) "💵" else "📲"} ${pt.tenNhanVien} • ${pt.ngay}${if (pt.ghiChu.isNotBlank()) " (${pt.ghiChu})" else ""}",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Text(
                                        text = "-${formatMoney(pt.soTien)}",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.EmeraldDark,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                if (activePromos.isNotEmpty() || selectedKmIds.isNotEmpty()) {
                    com.kitsoft.quanlysan.ui.components.KhuyenMaiPickerButton(
                        activePromos = activePromos,
                        selectedKmIds = selectedKmIds,
                        subtotalBeforePromo = tongTruocGiam,
                        currentDiscountMoney = giamGia,
                        appliedKmLabel = appliedKmLabel,
                        enabled = !isApplyingPromo,
                        repository = repository,
                        menuList = menuList,
                        previewDiscountForPromo = { km -> km.tinhTienGiamTuOrder(regularItems, tongTruocGiam) },
                        previewStacked = { promos ->
                            com.kitsoft.quanlysan.model.computeStackedPromosFromOrder(promos, regularItems, tongTruocGiam)
                        },
                        onSelectPromos = { kmIds -> if (!isApplyingPromo) handleSelectPromos(kmIds) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

                // 3. Chi tiết cộng tiền (chỉ hiện các dòng phụ khi có tiền giờ / khuyến mãi / tạm thu để không lặp số tiền)
                if (hasDetailedBreakdown) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (tienGio > 0L || isHourlyTable) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = if (activeHourlyMonLabel.isNotBlank()) "Tiền giờ (theo ca):" else "Tiền giờ $unitLower:",
                                    fontSize = 12.5.sp,
                                    color = PosColors.TextSecondary
                                )
                                Text(formatMoney(tienGio), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (AppConfig.isShopMode) "Tiền hàng hóa:" else "Tiền món / dịch vụ:", fontSize = 12.5.sp, color = PosColors.TextSecondary)
                            Text(formatMoney(tienDichVuGoc), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (giamGia > 0L) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("🎁 Khuyến mãi ($appliedKmLabel):", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = PosColors.Amber)
                                Text("-${formatMoney(giamGia)}", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.Amber)
                            }
                        }
                        if (daTamThu > 0L) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Tổng hóa đơn:", fontSize = 12.5.sp, color = PosColors.TextSecondary)
                                Text(formatMoney(tongThanhToan), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Đã tạm thu:", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark)
                                Text("-${formatMoney(daTamThu)}", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.EmeraldDark)
                            }
                        }
                    }
                }

                // Khối số tiền cần thu nổi bật
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (daTamThu > 0L) "Cần thanh toán thêm" else "Cần thanh toán",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = formatMoney(conPhaiThu),
                            style = PosText.moneyLarge,
                            color = PosColors.Crimson
                        )
                    }
                }

                // 3b. Hỗ trợ nhập "Khách đưa", chọn nhanh mệnh giá cao hơn tổng tiền & tự trừ tiền thối lại
                if (isCash && conPhaiThu > 0L) {
                    CashTenderPanel(
                        amountDue = conPhaiThu,
                        khachDuaRaw = khachDuaStr,
                        onKhachDuaChange = { khachDuaStr = it }
                    )
                }

                // 4. Số phiếu in tự động gọn 1 hàng
                if (usePrinter) {
                    @Composable
                    fun MiniCopyBox(
                        label: String,
                        copies: Int,
                        onUpdate: (Int) -> Unit,
                        modifier: Modifier = Modifier
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = modifier
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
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
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("−", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                        }
                                    }
                                    Text(
                                        text = "$copies",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (copies > 0) PosColors.EmeraldDark else PosColors.TextMuted,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 2.dp)
                                    )
                                    Surface(
                                        onClick = { if (copies < 5) onUpdate(copies + 1) },
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("+", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!windowInfo.isNarrowPhone) {
                            Text(
                                text = "🖨️ Phiếu in:",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PosColors.TextSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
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

                // 5. Các cảnh báo / thông báo trạng thái (gọn dạng dải màu trong cùng Card)
                if (isMayQuay && !isMayQuayOnline) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = PosColors.Rose.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.WifiOff, contentDescription = null, tint = PosColors.Rose, modifier = Modifier.size(16.dp))
                                Text("MẤT KẾT NỐI MÁY QUẦY — TẠM KHÓA THU TIỀN", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, color = PosColors.Rose)
                            }
                            Text(
                                text = "Kết nối Wi-Fi tới Máy quầy (${AppConfig.mayQuayHost}:${AppConfig.mayQuayPort}) trước khi thu tiền.",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    checkoutError = null
                                    repository?.reconnectMayQuayNow()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth().height(36.dp)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Kết nối & Đồng bộ ngay", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else if (isMayQuay && pendingOutboxCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = PosColors.Amber.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, tint = PosColors.Amber, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Đang có $pendingOutboxCount thao tác lưu tạm chờ đồng bộ về Máy quầy.",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (checkoutSuccessNote != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = PosColors.Emerald.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = PosColors.Emerald, modifier = Modifier.size(16.dp))
                            Text(checkoutSuccessNote!!, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PosColors.EmeraldDark)
                        }
                    }
                }

                if (!canThuTien) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = PosColors.Amber.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.LockPerson, contentDescription = null, tint = PosColors.Amber, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Tài khoản chưa có quyền Thu tiền. Hãy bấm Tạm tính rồi nhờ Thu ngân / Quản lý chốt thu.",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (checkoutError != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = PosColors.Rose.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = PosColors.Rose, modifier = Modifier.size(16.dp))
                            Text(checkoutError!!, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PosColors.Rose)
                        }
                    }
                }

                // 6. Bước 2 — Dấu check bắt buộc xác nhận thu đủ số tiền
                if (daChotTinhTien) {
                    Surface(
                        onClick = { if (!isCashShort) isConfirmed = !isConfirmed },
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            isCashShort -> PosColors.RoseBg
                            isConfirmed -> PosColors.CrimsonLight
                            else -> MaterialTheme.colorScheme.background
                        },
                        border = BorderStroke(1.2.dp, when {
                            isCashShort -> PosColors.Rose
                            isConfirmed -> PosColors.Crimson
                            else -> PosColors.Amber.copy(alpha = 0.65f)
                        }),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = isConfirmed && !isCashShort,
                                enabled = !isCashShort,
                                onCheckedChange = { if (!isCashShort) isConfirmed = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = PosColors.Crimson,
                                    uncheckedColor = PosColors.Slate
                                ),
                                modifier = Modifier.size(32.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = "Xác nhận thu đủ ${formatMoney(conPhaiThu)}",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.5.sp,
                                    color = when {
                                        isCashShort -> PosColors.Rose
                                        isConfirmed -> PosColors.Crimson
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                if (isCashShort) {
                                    Text(
                                        text = "Tiền khách đưa chưa đủ (còn thiếu ${formatMoney(conPhaiThu - khachDua)})!",
                                        fontSize = 11.sp,
                                        color = PosColors.Rose
                                    )
                                }
                            }
                        }
                    }
                }

                // 7. Hàng nút thao tác chính (Desktop nằm gọn cuối Card phải)
                if (includeInlineActions) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!daChotTinhTien) {
                            Button(
                                onClick = { handleChotTinhTienVaIn(forceManualPrint = false) },
                                enabled = canTinhTien && !isChotting,
                                shape = RoundedCornerShape(11.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Navy),
                                modifier = Modifier.weight(1.05f).height(46.dp)
                            ) {
                                Icon(
                                    imageVector = if (autoTinhTienCopies > 0) Icons.Default.Print else Icons.Default.ReceiptLong,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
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
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { handleChotTinhTienVaIn(forceManualPrint = true) },
                                enabled = canTinhTien && !isChotting,
                                shape = RoundedCornerShape(11.dp),
                                border = BorderStroke(1.dp, PosColors.Navy),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Navy),
                                modifier = Modifier.height(46.dp)
                            ) {
                                Icon(
                                    imageVector = if (usePrinter) Icons.Default.Print else Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(5.dp))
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
                            shape = RoundedCornerShape(11.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (daChotTinhTien) PosColors.Crimson else PosColors.Slate),
                            modifier = Modifier.weight(1.15f).height(46.dp)
                        ) {
                            if (isPaying) {
                                CircularProgressIndicator(modifier = Modifier.size(17.dp), color = Color.White, strokeWidth = 2.dp)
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
                                    modifier = Modifier.size(18.dp)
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
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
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
        var soTienInput by remember(conPhaiThu, isHourlyTable) {
            val defaultAmt = when {
                conPhaiThu >= 50_000L -> (conPhaiThu / 2L).coerceAtLeast(50_000L).coerceAtMost(conPhaiThu)
                conPhaiThu > 0L -> conPhaiThu
                isHourlyTable -> 50_000L
                else -> 0L
            }
            mutableStateOf(if (defaultAmt > 0L) defaultAmt.toString() else "")
        }
        var htTamThu by remember { mutableStateOf("TIEN_MAT") }
        var ghiChuTamThu by remember { mutableStateOf("") }
        var isSubmittingTamThu by remember { mutableStateOf(false) }
        var errTamThu by remember { mutableStateOf<String?>(null) }
        val quickTamThu = listOf(50_000L, 100_000L, 200_000L, 500_000L)
        val parsedTamThu = soTienInput.filter { it.isDigit() }.toLongOrNull() ?: 0L
        val overLimitNonHourly = !isHourlyTable && tienDichVuGoc > 0L && parsedTamThu > conPhaiThu
        val projectedRemain = (conPhaiThu - parsedTamThu).coerceAtLeast(0L)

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
                        onValueChange = {
                            soTienInput = it.filter { ch -> ch.isDigit() }.take(11)
                            errTamThu = null
                        },
                        visualTransformation = com.kitsoft.quanlysan.ui.components.MoneyThousandVisualTransformation,
                        label = { Text("Số tiền tạm thu (*)") },
                        suffix = { Text("đ", fontWeight = FontWeight.Bold) },
                        supportingText = if (parsedTamThu > 0L) {
                            {
                                Text(
                                    text = if (overLimitNonHourly) {
                                        "Vượt quá số tiền còn phải thu (${formatMoney(conPhaiThu)})!"
                                    } else {
                                        "Còn lại sau tạm thu: ${formatMoney(projectedRemain)}"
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
                    enabled = !isSubmittingTamThu && parsedTamThu > 0L && !overLimitNonHourly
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
            isTamTinhConfirmMode = isConfirmingTamTinhDialog,
            hostAutoPrintsOnConfirm = true,
            onConfirmTamTinh = if (isConfirmingTamTinhDialog) {
                { selectedCopies, printOnHost ->
                    isChotting = true
                    try {
                        val repo = repository
                        if (repo != null) {
                            val chotRes = repo.chotTinhTien(
                                idBan = san.idBan,
                                printCopiesOverride = selectedCopies,
                                skipHostAutoPrint = !printOnHost || selectedCopies <= 0
                            )
                            if (chotRes.isFailure) {
                                Result.failure(chotRes.exceptionOrNull() ?: Exception("Không thể tạm tính hóa đơn!"))
                            } else {
                                daChotTinhTien = true
                                nguoiTinhTien = SessionManager.currentUser?.tenNhanVien.orEmpty()
                                checkoutSuccessNote = if (isMayQuay && printOnHost) {
                                    if (selectedCopies <= 0) {
                                        "Đã gửi lệnh Tạm tính (${formatMoney(conPhaiThu)}) về Máy chủ (không in)."
                                    } else {
                                        "Đã gửi lệnh Tạm tính (${formatMoney(conPhaiThu)}) về Máy chủ! Máy chủ tự in $selectedCopies phiếu."
                                    }
                                } else {
                                    "Đã hoàn tất Bước 1 Tạm tính (${formatMoney(conPhaiThu)})! Tích dấu check xác nhận số tiền để thực hiện Bước 2 Thu tiền."
                                }
                                onInTamTinh?.invoke()
                                Result.success(receiptToPrint)
                            }
                        } else {
                            daChotTinhTien = true
                            onInTamTinh?.invoke()
                            Result.success(receiptToPrint)
                        }
                    } finally {
                        isChotting = false
                    }
                }
            } else {
                null
            },
            onDismissRequest = {
                showPrintDialog = false
                isConfirmingTamTinhDialog = false
            }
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
