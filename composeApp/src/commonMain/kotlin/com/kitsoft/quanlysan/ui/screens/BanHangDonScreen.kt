package com.kitsoft.quanlysan.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.NhanSuRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.local.LocalImagePlatform
import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.printer.BluetoothPrinter
import com.kitsoft.quanlysan.printer.InvoicePaperFormat
import com.kitsoft.quanlysan.printer.PosPrinterService
import com.kitsoft.quanlysan.printer.PrintMode
import com.kitsoft.quanlysan.printer.ReceiptData
import com.kitsoft.quanlysan.printer.ReceiptItem
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.components.DialogChonMayInBluetooth
import com.kitsoft.quanlysan.ui.components.HoaDonPrintTrackingTableCard
import com.kitsoft.quanlysan.ui.components.MoneyThousandVisualTransformation
import com.kitsoft.quanlysan.ui.components.RecentPriceHistory
import com.kitsoft.quanlysan.ui.components.buildSmartPriceCompletions
import com.kitsoft.quanlysan.ui.components.EmptyInvoiceCloseDialog
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.components.formatMoneyDots
import com.kitsoft.quanlysan.ui.components.formatPriceChipLabel
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.PosCard
import com.kitsoft.quanlysan.ui.design.PosDialogSize
import com.kitsoft.quanlysan.ui.design.StatusPill
import com.kitsoft.quanlysan.ui.design.dismissKeyboardOnUnhandledTap
import com.kitsoft.quanlysan.ui.design.smartphoneHorizontalScroll
import com.kitsoft.quanlysan.ui.design.smartphoneVerticalScroll
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.KitStorage
import com.kitsoft.quanlysan.utils.containsVietnamese
import com.kitsoft.quanlysan.utils.docSoTienBangChu
import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import com.kitsoft.quanlysan.voice.PosVoiceOrderParser
import com.kitsoft.quanlysan.voice.VoiceEngineState
import com.kitsoft.quanlysan.voice.VoiceOrderPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Bảng màu cố định cho tờ giấy Hóa đơn thực tế (luôn hiển thị chuẩn giấy trắng mực đen như bản in)
private val PaperWhite = Color(0xFFFFFFFF)
private val PaperWorkspaceBg = Color(0xFFF5F7FA)
private val PaperInk = Color(0xFF111827)
private val PaperSecondary = Color(0xFF334155)
private val PaperPlaceholder = Color(0xFF94A3B8)
private val PaperGridBorder = Color(0xFF475569)
private val PaperHeaderFill = Color(0xFFF1F5F9)
private val BtnAddRowGreen: Color get() = PosColors.Emerald
private val BtnResetRed: Color get() = PosColors.Accent
private val BtnPrintBlue: Color get() = PosColors.Primary
private val BtnSaveTeal: Color get() = PosColors.Emerald

private const val DEFAULT_INVOICE_ROW_COUNT = 15
private const val KEY_BHD_DRAFT_V1 = "KS_BAN_HANG_DON_DRAFT_V1"
private const val KEY_BHD_SEQ_V1 = "KS_BAN_HANG_DON_SEQ_V1"
private const val KEY_BHD_LAST_SAVED_SEQ_V1 = "KS_BAN_HANG_DON_LAST_SAVED_SEQ_V1"
private const val KEY_BHD_META_HISTORY_V1 = "KS_BAN_HANG_DON_META_HISTORY_V1"
private const val KEY_BHD_VOICE_GUIDE_DISMISSED_V1 = "KS_BHD_VOICE_GUIDE_DISMISSED_V1"

private val bhdJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
private data class InvoiceFormRowState(
    val uid: Long,
    val idFood: Long = 0L,
    val tenHang: String = "",
    val dvt: String = "",
    val soLuongStr: String = "",
    val donGiaDigits: String = ""
) {
    val soLuongDouble: Double
        get() = soLuongStr.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

    val effectiveQty: Double
        get() = if (soLuongStr.isBlank() && tenHang.isNotBlank() && donGiaLong > 0L) 1.0 else soLuongDouble

    val donGiaLong: Long
        get() = donGiaDigits.filter { it.isDigit() }.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

    val thanhTien: Long
        get() = (effectiveQty * donGiaLong.toDouble()).roundToLong().coerceAtLeast(0L)

    val hasAnyContent: Boolean
        get() = tenHang.isNotBlank() || dvt.isNotBlank() || soLuongStr.isNotBlank() || donGiaDigits.isNotBlank()

    val isBillable: Boolean
        get() = tenHang.isNotBlank() || thanhTien > 0L
}

@Serializable
private data class InvoiceDraftStorage(
    val soHoaDon: String = "0001",
    val ngayHoaDon: String = "",
    val tenKhach: String = "",
    val sdtKhach: String = "",
    val diaChiKhach: String = "",
    val savedHdonId: Long = 0L,
    val rows: List<InvoiceFormRowState> = emptyList()
)

@Serializable
private data class SavedInvoiceExtraMeta(
    val idHdon: Long,
    val soHoaDon: String = "",
    val ngayHoaDon: String = "",
    val tenKhach: String = "",
    val sdtKhach: String = "",
    val diaChiKhach: String = ""
)

private data class AggregatedProductSummaryRow(
    val tenHang: String,
    val dvt: String,
    val tongSoLuong: Double,
    val soLanBan: Int,
    val tongThanhTien: Long
)

/**
 * Cầu nối điều khiển đưa các thao tác Hóa đơn (Tổng hợp, Thêm dòng, Làm mới, Tính Tiền)
 * lên 1 góc riêng trên thanh Top Bar (AppHeader) khi ở chế độ Bán hàng đơn.
 * (Nút Micro được đưa xuống nút nổi FAB góc phải bên dưới màn hình để tiện thao tác 1 tay).
 */
class BanHangDonHeaderController {
    var hasBillableRows by mutableStateOf(false)
    var isTamTinh by mutableStateOf(false)
    var isSaved by mutableStateOf(false)
    var isSaving by mutableStateOf(false)
    var isListening by mutableStateOf(false)
    var todayInvoiceCount by mutableStateOf(0)

    var onToggleVoice: (() -> Unit)? = null
    var onOpenTongHop: (() -> Unit)? = null
    var onAddRow: (() -> Unit)? = null
    var onResetForm: (() -> Unit)? = null
    var onCheckoutInvoice: (() -> Unit)? = null

    fun clearBindings() {
        onToggleVoice = null
        onOpenTongHop = null
        onAddRow = null
        onResetForm = null
        onCheckoutInvoice = null
    }
}

/**
 * Góc thao tác Hóa đơn gọn gàng trên thanh Top Bar:
 *  - Tổng hợp (📊), Thêm dòng (+), Làm mới (↻), và nút chính "Tính Tiền".
 */
@Composable
fun BanHangDonTopBarCorner(
    controller: BanHangDonHeaderController,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val btnSize = if (windowInfo.isFoldableCover) 28.dp else if (compact) 30.dp else 32.dp
    val iconSize = if (windowInfo.isFoldableCover) 16.dp else if (compact) 17.dp else 18.dp

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(11.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (windowInfo.isFoldableCover) {
                        Modifier.widthIn(max = (windowInfo.widthDp - 132.dp).coerceAtLeast(140.dp))
                            .horizontalScroll(rememberScrollState())
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 5.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp)
        ) {
            // 1. Tổng hợp (kèm số lượng hóa đơn hôm nay)
            Box(contentAlignment = Alignment.TopEnd) {
                Surface(
                    onClick = { controller.onOpenTongHop?.invoke() },
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF334155).copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color(0xFF334155).copy(alpha = 0.30f))
                ) {
                    Box(
                        modifier = Modifier.size(btnSize),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.BarChart,
                            contentDescription = "Tổng hợp hóa đơn",
                            tint = Color(0xFF334155),
                            modifier = Modifier.size(iconSize)
                        )
                    }
                }
                if (controller.todayInvoiceCount > 0) {
                    Box(
                        modifier = Modifier
                            .offset(x = 2.dp, y = (-2).dp)
                            .clip(CircleShape)
                            .background(BtnSaveTeal)
                            .padding(horizontal = 3.5.dp, vertical = 0.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (controller.todayInvoiceCount > 99) "99+" else "${controller.todayInvoiceCount}",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            // 2. Thêm dòng (Chỉ icon)
            Surface(
                onClick = { controller.onAddRow?.invoke() },
                shape = RoundedCornerShape(8.dp),
                color = BtnAddRowGreen,
                modifier = Modifier.size(btnSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Thêm dòng",
                        tint = Color.White,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }

            // 3. Làm mới (Chỉ icon)
            Surface(
                onClick = { controller.onResetForm?.invoke() },
                shape = RoundedCornerShape(8.dp),
                color = BtnResetRed,
                modifier = Modifier.size(btnSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Làm mới",
                        tint = Color.White,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            // 4. Nút chính theo quy trình 2 bước: Bước 1 "Tạm tính" -> Bước 2 "Thu tiền" (hoặc "In lại" khi đã thu)
            val ctaColor = when {
                controller.isSaved -> BtnSaveTeal
                controller.isTamTinh -> PosColors.Crimson
                else -> BtnPrintBlue
            }
            val ctaLabel = when {
                controller.isSaved -> "In lại"
                controller.isTamTinh -> "Thu tiền"
                else -> "Tạm tính"
            }
            val ctaIcon = when {
                controller.isSaved -> Icons.Default.Print
                controller.isTamTinh -> Icons.Default.Payments
                else -> Icons.Default.ReceiptLong
            }
            Surface(
                onClick = { if (!controller.isSaving) controller.onCheckoutInvoice?.invoke() },
                shape = RoundedCornerShape(8.dp),
                color = ctaColor
            ) {
                Row(
                    modifier = Modifier
                        .height(btnSize)
                        .padding(horizontal = if (windowInfo.isFoldableCover) 7.dp else if (compact) 9.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = ctaIcon,
                        contentDescription = ctaLabel,
                        tint = Color.White,
                        modifier = Modifier.size(iconSize)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = ctaLabel,
                        fontSize = if (windowInfo.isFoldableCover) 11.sp else 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Giao diện chế độ "Bán hàng đơn (Phiếu Hóa Đơn)":
 *  - Hiển thị trực tiếp mẫu giấy HÓA ĐƠN BÁN HÀNG 15+ dòng thực tế (không có cột danh sách món bên trái).
 *  - Tự động thêm dòng khi nhập quá 15 dòng hoặc bấm nút icon Thêm dòng (+) trên thanh Top bar.
 *  - Tích hợp Micro giọng nói nhập liệu liên tục (nhận diện tên hàng, ĐVT, số lượng, đơn giá đọc bằng lời, tên/SĐT/địa chỉ khách).
 *  - Hỗ trợ Lưu đơn & Tổng hợp doanh thu / mặt hàng / lịch sử hóa đơn + In Hóa đơn thực tế (A4/PDF & POS 58).
 */
@Composable
fun BanHangDonScreen(
    repository: SanRepository,
    onShowFlash: (title: String, sub: String) -> Unit,
    headerController: BanHangDonHeaderController? = null,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val scope = rememberCoroutineScope()

    val menuList by repository.menuList.collectAsState()
    val sans by repository.sanList.collectAsState()

    val canOpenAndOrder = SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)
    val canCollectMoney = SessionManager.hasPermission(StaffPermission.THU_TIEN)
    val canManageCatalog = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)

    fun currentDateFormatted(): String {
        val dt = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val d = dt.dayOfMonth.toString().padStart(2, '0')
        val m = dt.monthNumber.toString().padStart(2, '0')
        return "$d/$m/${dt.year}"
    }

    fun todayStartEpoch(): Long {
        val tz = TimeZone.currentSystemDefault()
        return Clock.System.now().toLocalDateTime(tz).date.atStartOfDayIn(tz).toEpochMilliseconds()
    }

    /**
     * Lấy số thứ tự Hóa đơn lớn nhất ĐÃ ĐƯỢC LƯU thực tế.
     * Chỉ cập nhật tại 1 nơi duy nhất khi lưu hóa đơn thành công (tránh cộng kép +2 giữa bước Lưu và bước Làm mới).
     */
    fun getLastSavedSequenceNumber(): Int {
        val storedLast = KitStorage.getInt(KEY_BHD_LAST_SAVED_SEQ_V1, 0).coerceAtLeast(0)
        val historyMax = loadSavedInvoiceMetaList()
            .mapNotNull { it.soHoaDon.trim().filter { ch -> ch.isDigit() }.toIntOrNull() }
            .maxOrNull() ?: 0
        val resolved = maxOf(storedLast, historyMax)
        if (resolved != storedLast) {
            KitStorage.putInt(KEY_BHD_LAST_SAVED_SEQ_V1, resolved)
        }
        return resolved
    }

    fun nextSequenceCode(): String {
        val nextNum = (getLastSavedSequenceNumber() + 1).coerceAtLeast(1)
        return nextNum.toString().padStart(4, '0')
    }

    fun recordSavedSequenceFrom(savedSoHd: String) {
        val currentLast = getLastSavedSequenceNumber()
        val parsed = savedSoHd.trim().filter { it.isDigit() }.toIntOrNull()
        val effectiveSaved = parsed ?: (currentLast + 1)
        val nextLastSaved = maxOf(currentLast, effectiveSaved)
        KitStorage.putInt(KEY_BHD_LAST_SAVED_SEQ_V1, nextLastSaved)
        KitStorage.putInt(KEY_BHD_SEQ_V1, nextLastSaved + 1)
    }

    var rowUidSeed by remember { mutableStateOf(Clock.System.now().toEpochMilliseconds()) }
    fun nextRowUid(): Long {
        rowUidSeed += 1L
        return rowUidSeed
    }

    fun buildInitialBlankRows(count: Int = DEFAULT_INVOICE_ROW_COUNT): List<InvoiceFormRowState> {
        return List(count) { InvoiceFormRowState(uid = nextRowUid()) }
    }

    // Khôi phục bản nháp Hóa đơn đang nhập dở (chỉ khôi phục đơn CHƯA tính tiền; đơn đã tính tiền không nạp lại làm nháp để tránh cộng dồn)
    val initialDraft = remember {
        val raw = KitStorage.getString(KEY_BHD_DRAFT_V1, "").trim()
        if (raw.isNotBlank()) {
            runCatching { bhdJson.decodeFromString(InvoiceDraftStorage.serializer(), raw) }
                .getOrNull()
                ?.takeIf { it.savedHdonId <= 0L }
        } else null
    }

    // Thông tin cửa hàng trên đầu tờ Hóa đơn
    var storeName by remember {
        val initName = if (!ShopPreferences.hasCustomShopName && ShopPreferences.shopName == "CLB SÂN THỂ THAO") {
            ""
        } else {
            ShopPreferences.shopName
        }
        mutableStateOf(initName)
    }
    var storeAddress by remember { mutableStateOf(ShopPreferences.shopAddress) }
    var storePhone by remember { mutableStateOf(ShopPreferences.shopHotline) }
    val logoPath = ShopPreferences.shopLogoPath
    val logoBitmap by produceState<ImageBitmap?>(initialValue = null, logoPath) {
        value = if (logoPath.isBlank()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                LocalImagePlatform.loadImageBitmap(logoPath)
            }
        }
    }

    // Thông tin tờ Hóa đơn hiện tại (nếu bản nháp đang rỗng và chưa lưu thì luôn đồng bộ đúng Số HĐ kế tiếp chưa dùng)
    var soHoaDon by remember {
        val draftHasActiveData = initialDraft != null && (
            initialDraft.savedHdonId > 0L ||
                initialDraft.rows.any { it.hasAnyContent } ||
                initialDraft.tenKhach.isNotBlank() ||
                initialDraft.sdtKhach.isNotBlank() ||
                initialDraft.diaChiKhach.isNotBlank()
            )
        val initSoHd = if (draftHasActiveData) {
            initialDraft?.soHoaDon?.ifBlank { nextSequenceCode() } ?: nextSequenceCode()
        } else {
            nextSequenceCode()
        }
        mutableStateOf(initSoHd)
    }
    var ngayHoaDon by remember { mutableStateOf(initialDraft?.ngayHoaDon?.ifBlank { currentDateFormatted() } ?: currentDateFormatted()) }
    var tenKhach by remember { mutableStateOf(initialDraft?.tenKhach.orEmpty()) }
    var sdtKhach by remember { mutableStateOf(initialDraft?.sdtKhach.orEmpty()) }
    var diaChiKhach by remember { mutableStateOf(initialDraft?.diaChiKhach.orEmpty()) }
    var savedHdonId by remember { mutableStateOf(initialDraft?.savedHdonId ?: 0L) }
    var daTamTinh by remember { mutableStateOf(false) }

    var rows by remember {
        val loaded = initialDraft?.rows.orEmpty()
        val padded = if (loaded.size >= DEFAULT_INVOICE_ROW_COUNT) {
            loaded
        } else {
            loaded + List(DEFAULT_INVOICE_ROW_COUNT - loaded.size) { InvoiceFormRowState(uid = nextRowUid()) }
        }
        mutableStateOf(padded)
    }

    var focusedNameRowUid by remember { mutableStateOf<Long?>(null) }
    var focusedPriceRowUid by remember { mutableStateOf<Long?>(null) }
    var nameBlurJob by remember { mutableStateOf<Job?>(null) }
    var priceBlurJob by remember { mutableStateOf<Job?>(null) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val priceFocusRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    var pendingFocusPriceRequest by remember { mutableStateOf<Pair<Long, Int>?>(null) }

    fun requestPriceFocusForRow(rowUid: Long) {
        pendingFocusPriceRequest = rowUid to ((pendingFocusPriceRequest?.second ?: 0) + 1)
    }

    LaunchedEffect(pendingFocusPriceRequest) {
        val req = pendingFocusPriceRequest ?: return@LaunchedEffect
        delay(75L)
        runCatching { priceFocusRequesters[req.first]?.requestFocus() }
        keyboardController?.show()
    }

    var isSavingInvoice by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var showCloseEmptyInvoiceDialog by remember { mutableStateOf(false) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var pendingTamTinhPreviewReceipt by remember { mutableStateOf<ReceiptData?>(null) }
    var showTongHopDialog by remember { mutableStateOf(false) }
    var showLogoEditorDialog by remember { mutableStateOf(false) }
    var showProUpgradeDialog by remember { mutableStateOf(false) }
    var pendingBtPickerReceipt by remember { mutableStateOf<ReceiptData?>(null) }
    var pendingBtPickerFormat by remember { mutableStateOf(InvoicePaperFormat.POS_58) }
    var pendingBtPickerCopies by remember { mutableStateOf(1) }
    var pendingBtPickerError by remember { mutableStateOf<String?>(null) }
    var paymentMethod by remember { mutableStateOf("TIEN_MAT") }
    var todayInvoiceCountBadge by remember { mutableStateOf(0) }

    // Trạng thái Micro giọng nói nhập liệu (chỉ hiện thẻ hướng dẫn ở lần đầu cho đến khi người dùng bấm Đóng thẻ)
    val voiceState by VoiceOrderPlatform.stateFlow.collectAsState()
    var voiceGuideDismissed by remember {
        mutableStateOf(KitStorage.getBoolean(KEY_BHD_VOICE_GUIDE_DISMISSED_V1, false))
    }
    var showVoiceGuideCard by remember { mutableStateOf(false) }
    var lastVoiceRowUid by remember { mutableStateOf<Long?>(null) }
    val voiceMutex = remember { Mutex() }

    DisposableEffect(Unit) {
        onDispose {
            VoiceOrderPlatform.stopContinuousListening()
        }
    }

    // Đảm bảo tự động thêm dòng trống khi người dùng nhập tới dòng cuối cùng (>= 15 dòng)
    fun ensureTrailingRows(list: List<InvoiceFormRowState>): List<InvoiceFormRowState> {
        var result = list
        if (result.size < DEFAULT_INVOICE_ROW_COUNT) {
            result = result + List(DEFAULT_INVOICE_ROW_COUNT - result.size) { InvoiceFormRowState(uid = nextRowUid()) }
        }
        if (result.size >= DEFAULT_INVOICE_ROW_COUNT && result.last().hasAnyContent) {
            result = result + InvoiceFormRowState(uid = nextRowUid())
        }
        return result
    }

    // Rút gọn các dòng trống xen giữa khi xóa/bớt hết món để danh sách đôn lên trên và đánh lại STT 1, 2, 3... liên tục
    fun compactRowsAndEnsureTrailing(list: List<InvoiceFormRowState>): List<InvoiceFormRowState> {
        val activeOnly = list.filter { it.hasAnyContent }
        return ensureTrailingRows(activeOnly)
    }

    fun persistDraftNow() {
        runCatching {
            val trimmedRows = rows.dropLastWhile { !it.hasAnyContent }
            val payload = InvoiceDraftStorage(
                soHoaDon = soHoaDon,
                ngayHoaDon = ngayHoaDon,
                tenKhach = tenKhach,
                sdtKhach = sdtKhach,
                diaChiKhach = diaChiKhach,
                savedHdonId = savedHdonId,
                rows = trimmedRows
            )
            KitStorage.putString(KEY_BHD_DRAFT_V1, bhdJson.encodeToString(InvoiceDraftStorage.serializer(), payload))
        }
    }

    LaunchedEffect(soHoaDon, ngayHoaDon, tenKhach, sdtKhach, diaChiKhach, savedHdonId, rows) {
        persistDraftNow()
    }

    suspend fun refreshTodayCount() {
        runCatching {
            repository.getDoanhThuVaKhuyenMaiReport(todayStartEpoch(), Long.MAX_VALUE).onSuccess { rep ->
                todayInvoiceCountBadge = rep.soHoaDonDaThu
            }
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            runCatching { repository.ensureWalkInTable() }
            if (repository.menuList.value.isEmpty()) {
                runCatching { repository.refreshMenu() }
            }
            runCatching { NhanSuRepository.refreshAll(todayStartEpoch(), Long.MAX_VALUE) }
            refreshTodayCount()
        }
    }

    LaunchedEffect(sans) {
        refreshTodayCount()
    }

    val billableRows = remember(rows) { rows.filter { it.isBillable } }
    val totalAmount = remember(rows) { rows.sumOf { it.thanhTien } }
    val totalInWords = remember(totalAmount) { docSoTienBangChu(totalAmount) }

    val missingPriceRowUids = remember(rows) {
        rows.filter { it.tenHang.isNotBlank() && it.donGiaLong <= 0L }.map { it.uid }.toSet()
    }
    val missingNameRowUids = remember(rows) {
        rows.filter { it.tenHang.isBlank() && it.donGiaLong > 0L }.map { it.uid }.toSet()
    }
    val duplicateRowUids = remember(rows) {
        val namedRows = rows.filter { it.tenHang.isNotBlank() }
        val dupNormNames = namedRows
            .map { it.tenHang.trim().removeVietnameseAccents().lowercase() }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
        val dupFoodIds = namedRows
            .filter { it.idFood > 0L }
            .groupingBy { it.idFood }
            .eachCount()
            .filterValues { it > 1 }
            .keys
        namedRows.filter { r ->
            (r.idFood > 0L && r.idFood in dupFoodIds) ||
                r.tenHang.trim().removeVietnameseAccents().lowercase() in dupNormNames
        }.map { it.uid }.toSet()
    }
    var highlightPriceConstraint by remember { mutableStateOf(false) }
    LaunchedEffect(missingPriceRowUids, missingNameRowUids) {
        if (missingPriceRowUids.isEmpty() && missingNameRowUids.isEmpty()) {
            highlightPriceConstraint = false
        }
    }

    fun markUnsavedIfEdited() {
        daTamTinh = false
        if (savedHdonId > 0L) {
            savedHdonId = 0L
        }
    }

    fun resetInvoiceForm(showFlashNotice: Boolean = true) {
        val nextSoHd = nextSequenceCode()
        soHoaDon = nextSoHd
        ngayHoaDon = currentDateFormatted()
        tenKhach = ""
        sdtKhach = ""
        diaChiKhach = ""
        savedHdonId = 0L
        daTamTinh = false
        lastVoiceRowUid = null
        showCheckoutDialog = false
        rows = buildInitialBlankRows(DEFAULT_INVOICE_ROW_COUNT)
        persistDraftNow()
        if (showFlashNotice) {
            onShowFlash("ĐÃ LÀM MỚI HÓA ĐƠN", "Sẵn sàng nhập liệu Số HĐ: $nextSoHd")
        }
    }

    /**
     * Khi hóa đơn trên màn hình ĐÃ TÍNH TIỀN (savedHdonId > 0L), bất kỳ lệnh giọng nói thêm món / điền khách mới nào
     * sẽ tự động khởi tạo tờ hóa đơn mới tinh (Số HĐ kế tiếp, bảng trống) thay vì cộng dồn vào hóa đơn cũ.
     */
    fun startFreshInvoiceIfCurrentPaid(): Boolean {
        if (savedHdonId <= 0L) return false
        resetInvoiceForm(showFlashNotice = false)
        return true
    }

    fun updateRow(uid: Long, transform: (InvoiceFormRowState) -> InvoiceFormRowState) {
        daTamTinh = false
        if (savedHdonId > 0L) {
            // Đơn cũ đã thu tiền -> khởi tạo luôn hóa đơn mới với dòng vừa gõ (giữ nguyên uid để không mất con trỏ bàn phím)
            val nextSoHd = nextSequenceCode()
            soHoaDon = nextSoHd
            ngayHoaDon = currentDateFormatted()
            tenKhach = ""
            sdtKhach = ""
            diaChiKhach = ""
            savedHdonId = 0L
            lastVoiceRowUid = null
            val firstRow = transform(InvoiceFormRowState(uid = uid))
            rows = ensureTrailingRows(listOf(firstRow) + buildInitialBlankRows(DEFAULT_INVOICE_ROW_COUNT - 1))
            return
        }
        val updated = rows.map { if (it.uid == uid) transform(it) else it }
        rows = ensureTrailingRows(updated)
    }

    fun clearRow(uid: Long) {
        if (savedHdonId > 0L) return
        daTamTinh = false
        if (lastVoiceRowUid == uid) lastVoiceRowUid = null
        val remaining = rows.filterNot { it.uid == uid }
        rows = compactRowsAndEnsureTrailing(remaining)
    }

    fun addNewRowManual() {
        if (savedHdonId > 0L) {
            resetInvoiceForm()
            return
        }
        daTamTinh = false
        rows = rows + InvoiceFormRowState(uid = nextRowUid())
    }

    fun requestResetForm() {
        val hasUnsavedData = savedHdonId == 0L && (billableRows.isNotEmpty() || tenKhach.isNotBlank() || sdtKhach.isNotBlank())
        if (hasUnsavedData) {
            showResetConfirmDialog = true
        } else {
            resetInvoiceForm()
        }
    }

    fun saveInvoiceExtraMeta(meta: SavedInvoiceExtraMeta) {
        runCatching {
            val existing = loadSavedInvoiceMetaList().filterNot { it.idHdon == meta.idHdon }
            val next = (listOf(meta) + existing).take(300)
            KitStorage.putString(
                KEY_BHD_META_HISTORY_V1,
                bhdJson.encodeToString(ListSerializer(SavedInvoiceExtraMeta.serializer()), next)
            )
        }
    }

    fun buildCurrentReceiptData(
        daThu: Boolean,
        methodCode: String = paymentMethod,
        paperFormat: InvoicePaperFormat = ShopPreferences.invoicePaperFormat,
        tienKhachDua: Long = 0L
    ): ReceiptData {
        val methodLabel = if (methodCode == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt"
        val validPaid = if (daThu && methodCode == "TIEN_MAT" && tienKhachDua >= totalAmount && tienKhachDua > 0L) tienKhachDua else 0L
        val validChange = if (validPaid > totalAmount) validPaid - totalAmount else 0L
        val cashier = SessionManager.currentUser?.tenNhanVien ?: SessionManager.currentUser?.tenDangNhap ?: ""
        return ReceiptData(
            tieuDe = "HÓA ĐƠN BÁN HÀNG",
            tenQuan = storeName.trim().ifBlank { ShopPreferences.shopName.ifBlank { "CỬA HÀNG" } },
            diaChi = storeAddress.trim(),
            sdtHotline = storePhone.trim(),
            tenSan = "HĐ ${soHoaDon.trim().ifBlank { "0001" }}",
            tenKhach = tenKhach.trim(),
            sdtKhach = sdtKhach.trim(),
            diaChiKhach = diaChiKhach.trim(),
            idHdon = savedHdonId,
            soHoaDonText = soHoaDon.trim().ifBlank { "0001" },
            ngayIn = ngayHoaDon.trim().ifBlank { currentDateFormatted() },
            items = billableRows.map { r ->
                val qtyD = r.effectiveQty.coerceAtLeast(1.0)
                ReceiptItem(
                    tenFood = r.tenHang.trim().ifBlank { "Hàng hóa / Dịch vụ" },
                    dviTinh = r.dvt.trim(),
                    soLuong = qtyD.roundToInt().coerceAtLeast(1),
                    donGia = r.donGiaLong,
                    thanhTien = r.thanhTien,
                    soLuongDisplay = formatInvoiceQty(r.effectiveQty)
                )
            },
            tongTienMon = totalAmount,
            giamGia = 0L,
            tongCong = totalAmount,
            tienKhachDua = validPaid,
            tienThua = validChange,
            soTienBangChu = totalInWords,
            conPhaiThu = if (daThu) 0L else totalAmount,
            thuNgan = cashier,
            hinhThucThanhToan = methodLabel,
            daThuTien = daThu,
            ghiChu = if (diaChiKhach.isNotBlank()) "ĐC khách: ${diaChiKhach.trim()}" else "",
            loiChao = ShopPreferences.greeting.ifBlank { "Cảm ơn Quý khách & Hẹn gặp lại!" },
            logoPath = logoPath,
            isTabularInvoiceLayout = ShopPreferences.isTabularLayoutPreferred(),
            paperFormatCode = paperFormat.code,
            maThietBi = com.kitsoft.quanlysan.data.DeviceIdentity.code
        )
    }

    /**
     * Ghi nhận Hóa đơn hiện tại vào cơ sở dữ liệu POS (hoa_don + chi_tiet_mon) để đưa vào Tổng hợp doanh thu & Báo cáo.
     */
    suspend fun commitInvoiceToDatabase(methodCode: String, tienKhachDua: Long = 0L): Result<Long> {
        if (!canCollectMoney) {
            return Result.failure(IllegalStateException("Tài khoản của bạn không có quyền Thu tiền / Lưu hóa đơn!"))
        }
        val activeRows = rows.filter { it.isBillable }
        if (activeRows.isEmpty()) {
            return Result.failure(IllegalStateException("Hóa đơn chưa có món nào! Hãy đóng hóa đơn nếu không phát sinh doanh thu."))
        }
        if (activeRows.any { it.tenHang.isBlank() || it.donGiaLong <= 0L }) {
            return Result.failure(IllegalStateException("Có dòng món chưa nhập đầy đủ Tên hoặc Đơn giá (> 0)!"))
        }
        if (savedHdonId > 0L) {
            return Result.success(savedHdonId)
        }
        val licCheck = runCatching { LicenseManager.ensureCanProcessSale() }
        if (licCheck.isFailure) {
            val st = LicenseManager.currentStatus
            if (!st.isClockTampered && !st.canCreateNewInvoiceToday) {
                showProUpgradeDialog = true
            }
            return Result.failure(licCheck.exceptionOrNull() ?: IllegalStateException("Đã đạt giới hạn hóa đơn miễn phí hôm nay!"))
        }

        return withContext(Dispatchers.Default) {
            runCatching {
                val walkInBan = repository.ensureWalkInTable().getOrElse {
                    sans.firstOrNull { s -> s.idBan == 900L } ?: sans.firstOrNull()
                        ?: throw IllegalStateException("Không khởi tạo được bàn hóa đơn mặc định!")
                }

            // Nếu bàn 900 đang treo phiên cũ rỗng thì đóng gọn trước khi tạo hóa đơn mới; tuyệt đối không hủy phiên đang có món/tạm thu
            val liveBan = repository.sanList.value.firstOrNull { it.idBan == walkInBan.idBan }
            if (liveBan != null && liveBan.tinhTrangStr == "DANG_THUE") {
                if (liveBan.soLuongMon > 0 || liveBan.tongTienTamTinh > 0L || liveBan.daTamThu > 0L) {
                    throw IllegalStateException(
                        "Bàn mặc định '${liveBan.tenBan}' đang có đơn chưa thu (${liveBan.soLuongMon} món • ${formatMoney(liveBan.tongTienTamTinh)}). Vui lòng thanh toán hoặc hủy đơn đó trước!"
                    )
                }
                runCatching { repository.huyMoSan(walkInBan.idBan) }
            }

            val cleanCustomer = tenKhach.trim().ifBlank { "Khách lẻ" }
            val hdonId = repository.moSanSync(
                idBan = walkInBan.idBan,
                tenKhach = cleanCustomer,
                sdt = sdtKhach.trim(),
                tgVao = ""
            ).getOrThrow()

            var adHocNegativeSeed = -1001L
            val defaultCategory = if (AppConfig.isShopMode) "Hàng hóa bán lẻ" else "Hàng bán"
            val defaultUnitFallback = if (AppConfig.isShopMode) "Cái" else "Phần"

            for (row in activeRows) {
                val cleanName = row.tenHang.trim().ifBlank { "Hàng hóa" }
                val cleanUnit = row.dvt.trim().ifBlank { defaultUnitFallback }
                val unitPrice = row.donGiaLong
                val qtyDouble = row.effectiveQty.coerceAtLeast(0.01)
                val qtyInt = qtyDouble.roundToInt().coerceAtLeast(1)
                val isFractionalQty = kotlin.math.abs(qtyDouble - qtyInt.toDouble()) > 1e-4

                // Tự động liên kết hoặc thêm vào danh mục món để giữ đúng idFood, giá vốn & báo cáo XNT
                val normName = cleanName.removeVietnameseAccents().lowercase()
                var matchedMon = repository.menuList.value.firstOrNull {
                    it.idFood == row.idFood && it.tenFood.removeVietnameseAccents().lowercase() == normName
                } ?: repository.menuList.value.firstOrNull {
                    it.tenFood.removeVietnameseAccents().lowercase() == normName
                }

                if (matchedMon == null && canManageCatalog && !isFractionalQty) {
                    val createRes = repository.themMonDichVu(
                        tenFood = cleanName,
                        dviTinh = cleanUnit,
                        donGia = unitPrice,
                        loai = defaultCategory,
                        ghiChu = "Tự lưu từ Bán hàng đơn",
                        quanLyTon = 0,
                        giaDong = false
                    )
                    if (createRes.isSuccess) {
                        matchedMon = repository.menuList.value.firstOrNull {
                            it.tenFood.removeVietnameseAccents().lowercase() == normName
                        }
                    }
                }

                if (unitPrice > 0L) {
                    RecentPriceHistory.recordPrice(unitPrice)
                }

                // Luôn giữ idFood thật của danh mục món (kể cả dòng trùng tên hay số lượng lẻ 1.5)
                // để không làm mất gia_von_luc_ban và không biến mất khỏi báo cáo XNT!
                val lineFoodId = if (matchedMon != null && matchedMon.idFood > 0L) {
                    matchedMon.idFood
                } else {
                    val neg = adHocNegativeSeed
                    adHocNegativeSeed -= 1L
                    neg
                }

                repository.apiClient.themMon(
                    idHdon = hdonId,
                    idFood = lineFoodId,
                    tenFood = cleanName,
                    dviTinh = cleanUnit,
                    donGia = unitPrice,
                    soLuong = qtyInt,
                    idBan = walkInBan.idBan,
                    soLuongDouble = qtyDouble
                ).getOrThrow()
            }

            repository.chotTinhTien(walkInBan.idBan).getOrThrow()

            val noteSummary = buildString {
                append("Bán hàng đơn • Số HĐ: ${soHoaDon.trim().ifBlank { "0001" }}")
                if (tenKhach.isNotBlank()) append(" • KH: ${tenKhach.trim()}")
                if (sdtKhach.isNotBlank()) append(" (${sdtKhach.trim()})")
                if (diaChiKhach.isNotBlank()) append(" • ĐC: ${diaChiKhach.trim()}")
            }

            repository.thanhToanAnToan(
                idBan = walkInBan.idBan,
                hinhThuc = methodCode,
                ghiChu = noteSummary,
                tienKhachDua = if (methodCode == "TIEN_MAT" && tienKhachDua > 0L) tienKhachDua else 0L
            ).getOrThrow()

            val cleanSavedSoHd = soHoaDon.trim().ifBlank { nextSequenceCode() }
            recordSavedSequenceFrom(cleanSavedSoHd)

            saveInvoiceExtraMeta(
                SavedInvoiceExtraMeta(
                    idHdon = hdonId,
                    soHoaDon = cleanSavedSoHd,
                    ngayHoaDon = ngayHoaDon.trim().ifBlank { currentDateFormatted() },
                    tenKhach = tenKhach.trim(),
                    sdtKhach = sdtKhach.trim(),
                    diaChiKhach = diaChiKhach.trim()
                )
            )

                savedHdonId = hdonId
                daTamTinh = false
                LicenseManager.recordPaidInvoiceCreatedNow()
                scope.launch(Dispatchers.Default) {
                    runCatching { repository.refreshMenu() }
                    runCatching { KhoRepository.refreshAll() }
                    runCatching { NhanSuRepository.refreshAll(todayStartEpoch(), Long.MAX_VALUE) }
                    refreshTodayCount()
                }
                hdonId
            }
        }
    }

    // =========================================================================
    // XỬ LÝ MICRO GIỌNG NÓI NHẬP LIỆU TRỰC TIẾP TRÊN BẢNG HÓA ĐƠN
    // =========================================================================
    var pendingVoiceCheckoutTrigger by remember { mutableStateOf(false) }

    fun handleVoiceUtterance(rawUtterance: String) {
        val text = rawUtterance.trim()
        if (text.isBlank()) return

        scope.launch {
            voiceMutex.withLock {
                val normWhole = text.removeVietnameseAccents().lowercase().trim().replace(Regex("\\s+"), " ")

                // 1. Lệnh điều khiển nhanh bằng giọng nói
                if (normWhole in setOf("lam moi", "lam moi hoa don", "xoa het", "xoa hoa don")) {
                    requestResetForm()
                    return@withLock
                }
                if (normWhole in setOf("them dong", "them 1 dong", "them mot dong")) {
                    if (savedHdonId > 0L) {
                        startFreshInvoiceIfCurrentPaid()
                        onShowFlash("🎙️ HÓA ĐƠN MỚI #$soHoaDon", "Hóa đơn cũ đã tính tiền — đã khởi tạo hóa đơn mới.")
                    } else {
                        addNewRowManual()
                        onShowFlash("🎙️ ĐÃ THÊM DÒNG", "Đã thêm dòng mới vào bảng hóa đơn.")
                    }
                    return@withLock
                }
                if (normWhole in setOf("tong hop", "xem tong hop", "bao cao tong hop")) {
                    showTongHopDialog = true
                    return@withLock
                }
                if (normWhole in setOf("in hoa don", "xuat hoa don", "in phieu", "luu hoa don", "luu don", "thanh toan", "thu tien", "tinh tien")) {
                    if (billableRows.isEmpty()) {
                        onShowFlash("CHƯA CÓ HÀNG HÓA", "Vui lòng nhập hàng hóa trước khi tính tiền!")
                    } else {
                        pendingVoiceCheckoutTrigger = true
                    }
                    return@withLock
                }

                // 2. Nhập thông tin Khách hàng / SĐT / Địa chỉ bằng giọng nói
                val custMatch = Regex("^(?:ten khach hang|khach hang|ten khach)\\s+(.+)$", RegexOption.IGNORE_CASE)
                    .find(normWhole)
                if (custMatch != null) {
                    val prefixWordCount = normWhole.substring(0, custMatch.range.first).split(" ").count { it.isNotBlank() } +
                        when {
                            normWhole.startsWith("ten khach hang ") -> 3
                            else -> 2
                        }
                    val spokenName = text.split(Regex("\\s+")).drop(prefixWordCount).joinToString(" ").trim()
                    if (spokenName.isNotBlank()) {
                        val startedNew = startFreshInvoiceIfCurrentPaid()
                        markUnsavedIfEdited()
                        tenKhach = titleCaseWords(spokenName)
                        onShowFlash(
                            if (startedNew) "🎙️ HÓA ĐƠN MỚI #$soHoaDon" else "🎙️ ĐÃ ĐIỀN KHÁCH HÀNG",
                            "Khách hàng: $tenKhach"
                        )
                        return@withLock
                    }
                }

                val phoneMatch = Regex("^(?:so dien thoai khach|so dien thoai|dien thoai khach|dien thoai|sdt)\\s+(.+)$", RegexOption.IGNORE_CASE)
                    .find(normWhole)
                if (phoneMatch != null) {
                    val digits = convertSpokenDigits(phoneMatch.groupValues[1])
                    if (digits.isNotBlank()) {
                        val startedNew = startFreshInvoiceIfCurrentPaid()
                        markUnsavedIfEdited()
                        sdtKhach = digits
                        onShowFlash(
                            if (startedNew) "🎙️ HÓA ĐƠN MỚI #$soHoaDon" else "🎙️ ĐÃ ĐIỀN SỐ ĐIỆN THOẠI",
                            "SĐT: $sdtKhach"
                        )
                        return@withLock
                    }
                }

                val addrMatch = Regex("^(?:dia chi khach hang|dia chi khach|dia chi)\\s+(.+)$", RegexOption.IGNORE_CASE)
                    .find(normWhole)
                if (addrMatch != null) {
                    val prefixWords = when {
                        normWhole.startsWith("dia chi khach hang ") -> 4
                        normWhole.startsWith("dia chi khach ") -> 3
                        else -> 2
                    }
                    val spokenAddr = text.split(Regex("\\s+")).drop(prefixWords).joinToString(" ").trim()
                    if (spokenAddr.isNotBlank()) {
                        val startedNew = startFreshInvoiceIfCurrentPaid()
                        markUnsavedIfEdited()
                        diaChiKhach = spokenAddr.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                        onShowFlash(
                            if (startedNew) "🎙️ HÓA ĐƠN MỚI #$soHoaDon" else "🎙️ ĐÃ ĐIỀN ĐỊA CHỈ",
                            diaChiKhach
                        )
                        return@withLock
                    }
                }

                // 3. Phân tích danh sách mặt hàng + số lượng + ĐVT + đơn giá đọc kèm bằng giọng nói
                val catalog = repository.menuList.value.ifEmpty { menuList }
                val parsedVoiceLines = parseSpokenInvoiceItems(text, catalog)

                if (parsedVoiceLines.repeatLastQty > 0 && parsedVoiceLines.items.isEmpty()) {
                    val lastUid = lastVoiceRowUid
                    val targetRow = rows.firstOrNull { it.uid == lastUid && it.tenHang.isNotBlank() }
                        ?: rows.lastOrNull { it.tenHang.isNotBlank() }
                    if (targetRow != null) {
                        val addQ = parsedVoiceLines.repeatLastQty.toDouble()
                        if (savedHdonId > 0L) {
                            // Hóa đơn cũ đã tính tiền -> khởi tạo hóa đơn mới tinh chỉ chứa số lượng vừa gọi, tuyệt đối không cộng dồn đơn cũ
                            val templateFoodId = targetRow.idFood
                            val templateName = targetRow.tenHang
                            val templateDvt = targetRow.dvt
                            val templatePrice = targetRow.donGiaDigits
                            startFreshInvoiceIfCurrentPaid()
                            val freshRows = buildInitialBlankRows(DEFAULT_INVOICE_ROW_COUNT).toMutableList()
                            val firstUid = freshRows.first().uid
                            freshRows[0] = InvoiceFormRowState(
                                uid = firstUid,
                                idFood = templateFoodId,
                                tenHang = templateName,
                                dvt = templateDvt,
                                soLuongStr = formatInvoiceQty(addQ),
                                donGiaDigits = templatePrice
                            )
                            lastVoiceRowUid = firstUid
                            rows = ensureTrailingRows(freshRows)
                            persistDraftNow()
                            onShowFlash("🎙️ HÓA ĐƠN MỚI #$soHoaDon", "+${formatInvoiceQty(addQ)} $templateName")
                        } else {
                            val nextQ = targetRow.effectiveQty + addQ
                            markUnsavedIfEdited()
                            rows = ensureTrailingRows(
                                rows.map {
                                    if (it.uid == targetRow.uid) it.copy(soLuongStr = formatInvoiceQty(nextQ)) else it
                                }
                            )
                            onShowFlash("🎙️ ĐÃ CỘNG THÊM", "+${formatInvoiceQty(addQ)} ${targetRow.tenHang}")
                        }
                        return@withLock
                    }
                }

                if (parsedVoiceLines.items.isEmpty()) {
                    return@withLock
                }

                // Nếu hóa đơn hiện tại ĐÃ TÍNH TIỀN:
                // - Lệnh bớt/xóa món: không sửa hóa đơn đã thu tiền.
                // - Lệnh thêm món: tự động khởi tạo hóa đơn mới tinh (Số HĐ mới, xóa sạch dòng cũ) rồi mới thêm món mới vào!
                val hasAddItems = parsedVoiceLines.items.any { !it.isRemove }
                if (savedHdonId > 0L && !hasAddItems) {
                    onShowFlash(
                        "HÓA ĐƠN ĐÃ TÍNH TIỀN",
                        "Hóa đơn #$soHoaDon đã thu tiền. Hãy đọc tên món để tự khởi tạo hóa đơn mới!"
                    )
                    return@withLock
                }
                val startedNewInvoiceFromPaid = if (savedHdonId > 0L && hasAddItems) {
                    startFreshInvoiceIfCurrentPaid()
                } else {
                    false
                }

                var workingRows = rows.toMutableList()
                val summaryParts = mutableListOf<String>()
                val defaultUnit = if (AppConfig.isShopMode) "Cái" else "Phần"
                var hadAnyRowRemoved = false

                for (vItem in parsedVoiceLines.items) {
                    val itemNorm = vItem.tenHang.removeVietnameseAccents().lowercase().trim()
                    if (vItem.isRemove) {
                        fun findMatchingIndex(): Int {
                            val exactIdx = workingRows.indexOfLast {
                                it.hasAnyContent && (
                                    it.tenHang.removeVietnameseAccents().lowercase().trim() == itemNorm ||
                                        (vItem.idFood > 0L && it.idFood == vItem.idFood)
                                    )
                            }
                            if (exactIdx >= 0) return exactIdx
                            return if (vItem.tenHang.trim().length >= 2) {
                                workingRows.indexOfLast {
                                    it.hasAnyContent && it.tenHang.containsVietnamese(vItem.tenHang)
                                }
                            } else -1
                        }

                        val firstMatchIdx = findMatchingIndex()
                        if (firstMatchIdx < 0) {
                            onShowFlash("⚠ KHÔNG TÌM THẤY MÓN", "Chưa có \"${vItem.tenHang}\" trên bảng để bớt.")
                        } else {
                            val matchedDisplayName = workingRows[firstMatchIdx].tenHang
                            var remainingToDeduct = vItem.soLuong.coerceAtLeast(1.0)
                            var totalDeducted = 0.0
                            var removedCompletely = false

                            while (remainingToDeduct > 0.0001) {
                                val idx = findMatchingIndex()
                                if (idx < 0) break
                                val curr = workingRows[idx]
                                val currQty = curr.effectiveQty.coerceAtLeast(1.0)
                                if (remainingToDeduct + 0.0001 >= currQty) {
                                    // Số lượng bớt >= số lượng đang chọn trên dòng -> bỏ hẳn dòng đó ra khỏi danh sách (không để dòng trống giữa bảng)
                                    totalDeducted += currQty
                                    remainingToDeduct -= currQty
                                    if (lastVoiceRowUid == curr.uid) {
                                        lastVoiceRowUid = null
                                    }
                                    workingRows.removeAt(idx)
                                    hadAnyRowRemoved = true
                                    removedCompletely = true
                                } else {
                                    val nextQ = currQty - remainingToDeduct
                                    totalDeducted += remainingToDeduct
                                    remainingToDeduct = 0.0
                                    workingRows[idx] = curr.copy(soLuongStr = formatInvoiceQty(nextQ))
                                }
                            }

                            val stillExists = workingRows.any {
                                it.hasAnyContent && it.tenHang.removeVietnameseAccents().lowercase().trim() ==
                                    matchedDisplayName.removeVietnameseAccents().lowercase().trim()
                            }
                            summaryParts += if (removedCompletely && !stillExists) {
                                "Đã bỏ $matchedDisplayName"
                            } else {
                                "-${formatInvoiceQty(totalDeducted)} $matchedDisplayName"
                            }
                        }
                    } else {
                        val resolvedPrice = vItem.spokenPrice ?: vItem.catalogPrice
                        val resolvedUnit = vItem.dvt.ifBlank { defaultUnit }
                        // Kiểm tra xem dòng món này đã có trên bảng chưa (cùng tên & cùng giá hoặc dòng cũ chưa có giá)
                        val existingIdx = workingRows.indexOfFirst { r ->
                            r.tenHang.removeVietnameseAccents().lowercase().trim() == itemNorm &&
                                (vItem.spokenPrice == null || r.donGiaLong == 0L || r.donGiaLong == resolvedPrice)
                        }

                        if (existingIdx >= 0) {
                            val prev = workingRows[existingIdx]
                            val nextQ = prev.effectiveQty + vItem.soLuong
                            val nextPriceDigits = when {
                                vItem.spokenPrice != null && vItem.spokenPrice > 0L -> vItem.spokenPrice.toString()
                                prev.donGiaLong > 0L -> prev.donGiaDigits
                                resolvedPrice > 0L -> resolvedPrice.toString()
                                else -> prev.donGiaDigits
                            }
                            workingRows[existingIdx] = prev.copy(
                                idFood = if (prev.idFood > 0L) prev.idFood else vItem.idFood,
                                dvt = prev.dvt.ifBlank { resolvedUnit },
                                soLuongStr = formatInvoiceQty(nextQ),
                                donGiaDigits = nextPriceDigits
                            )
                            lastVoiceRowUid = prev.uid
                            summaryParts += "+${formatInvoiceQty(vItem.soLuong)} ${prev.tenHang}"
                        } else {
                            val emptyIdx = workingRows.indexOfFirst { !it.hasAnyContent }
                            val targetUid = if (emptyIdx >= 0) workingRows[emptyIdx].uid else nextRowUid()
                            val newRow = InvoiceFormRowState(
                                uid = targetUid,
                                idFood = vItem.idFood,
                                tenHang = vItem.tenHang,
                                dvt = resolvedUnit,
                                soLuongStr = formatInvoiceQty(vItem.soLuong),
                                donGiaDigits = if (resolvedPrice > 0L) resolvedPrice.toString() else ""
                            )
                            if (emptyIdx >= 0) {
                                workingRows[emptyIdx] = newRow
                            } else {
                                workingRows.add(newRow)
                            }
                            lastVoiceRowUid = targetUid
                            summaryParts += "${formatInvoiceQty(vItem.soLuong)} $resolvedUnit ${vItem.tenHang}"
                        }
                    }
                }

                markUnsavedIfEdited()
                rows = if (hadAnyRowRemoved) {
                    compactRowsAndEnsureTrailing(workingRows)
                } else {
                    ensureTrailingRows(workingRows)
                }
                persistDraftNow()
                if (summaryParts.isNotEmpty()) {
                    onShowFlash(
                        if (startedNewInvoiceFromPaid) "🎙️ HÓA ĐƠN MỚI #$soHoaDon" else "🎙️ ĐÃ NHẬP VÀO HÓA ĐƠN",
                        summaryParts.joinToString(", ")
                    )
                }
            }
        }
    }

    val latestVoiceCallback by rememberUpdatedState(newValue = { u: String -> handleVoiceUtterance(u) })

    fun toggleVoiceInput() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        if (voiceState.isListening) {
            VoiceOrderPlatform.stopContinuousListening()
        } else {
            if (!canOpenAndOrder) {
                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền nhập đơn bán hàng!")
                return
            }
            if (!voiceGuideDismissed) {
                showVoiceGuideCard = true
                KitStorage.putBoolean(KEY_BHD_VOICE_GUIDE_DISMISSED_V1, true)
            }
            if (VoiceOrderPlatform.isSupported) {
                com.kitsoft.quanlysan.voice.VoicePlatformBridge.updateCatalogHotwordsHint(menuList)
                VoiceOrderPlatform.startContinuousListening { utterance ->
                    latestVoiceCallback(utterance)
                }
            }
        }
    }

    fun pickShopLogo() {
        showLogoEditorDialog = true
    }

    val isCompact = windowInfo.isCompactScreen

    fun validateRowsBeforeSettle(): Boolean {
        if (billableRows.isEmpty()) {
            showCloseEmptyInvoiceDialog = true
            return false
        }
        if (missingPriceRowUids.isNotEmpty() || missingNameRowUids.isNotEmpty()) {
            highlightPriceConstraint = true
            if (missingPriceRowUids.isNotEmpty()) {
                requestPriceFocusForRow(missingPriceRowUids.first())
            }
            val msg = buildString {
                if (missingPriceRowUids.isNotEmpty()) {
                    append("Có ${missingPriceRowUids.size} dòng món chưa có đơn giá (đã cảnh báo đỏ)")
                }
                if (missingNameRowUids.isNotEmpty()) {
                    if (isNotEmpty()) append(" • ")
                    append("Có ${missingNameRowUids.size} dòng thiếu tên hàng hóa")
                }
                append(". Vui lòng nhập đầy đủ trước khi tính tiền!")
            }
            onShowFlash("⚠ MÓN CHƯA CÓ GIÁ", msg)
            return false
        }
        return true
    }

    fun dispatchPrintNonBlocking(receipt: ReceiptData, format: InvoicePaperFormat, copies: Int = 1) {
        if (copies <= 0) return
        val safeCopies = copies.coerceIn(1, 5)
        val taggedReceipt = receipt.copy(
            paperFormatCode = format.code,
            isTabularInvoiceLayout = receipt.isTabularInvoiceLayout || ShopPreferences.isTabularLayoutPreferred()
        )

        // Khi đang là Máy con (MAY_QUAY): nếu chưa chọn mà có Bluetooth sẵn thì hỏi 1 lần để ghi nhớ; nếu chọn Máy chủ thì lệnh Thu tiền / Tính tiền đã tự kích hoạt in trên Máy chủ
        if (AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.MAY_QUAY) {
            val shouldPrintLocally = ShopPreferences.resolveShouldPrintLocallyOnClient()
            if (!ShopPreferences.hasChosenClientPrintTarget && shouldPrintLocally) {
                pendingBtPickerFormat = format
                pendingBtPickerCopies = safeCopies
                pendingBtPickerError = null
                pendingBtPickerReceipt = taggedReceipt
                return
            }
            if (!shouldPrintLocally) {
                if (!taggedReceipt.daThuTien && taggedReceipt.idBan > 0L) {
                    scope.launch {
                        com.kitsoft.quanlysan.data.lan.PosLanClient.sendTinhTienCommandToHost(taggedReceipt.idBan)
                            .onSuccess { msg -> onShowFlash("🖥️ ĐÃ GỬI TÍNH TIỀN", msg) }
                            .onFailure { err -> onShowFlash("⚠ LỖI KẾT NỐI MÁY CHỦ", err.message ?: "Không gửi được lệnh về Máy chủ") }
                    }
                } else {
                    onShowFlash("🖥️ ĐÃ CHUYỂN VỀ MÁY CHỦ", "Máy chủ sẽ tự động in theo số lượng phiếu cài đặt (> 0).")
                }
                return
            }
        }

        val isMobileThermal = format.isThermalRoll && !com.kitsoft.quanlysan.data.lan.LanHostPlatform.canHostServer
        if (isMobileThermal) {
            val savedPrinterAddr = PosPrinterService.getLastConnectedPrinterAddress()
            val canAutoPrintDefault = !savedPrinterAddr.isNullOrBlank() &&
                PosPrinterService.hasBluetoothPermission() &&
                PosPrinterService.isBluetoothEnabled()

            if (!canAutoPrintDefault) {
                // Lần đầu chưa có máy in mặc định hoặc chưa bật/cấp quyền Bluetooth -> mở hộp thoại hỏi quyền & chọn máy in
                pendingBtPickerFormat = format
                pendingBtPickerCopies = safeCopies
                pendingBtPickerError = null
                pendingBtPickerReceipt = taggedReceipt
                return
            }

            // Đã có máy in mặc định từ lần trước -> tự động kết nối & in thẳng không hỏi lại
            scope.launch {
                val btRes = PosPrinterService.printReceipt(
                    deviceAddress = savedPrinterAddr!!,
                    receipt = taggedReceipt,
                    printMode = ShopPreferences.thermalPrintMode,
                    copies = safeCopies
                )
                btRes.onSuccess {
                    val copyLabel = if (safeCopies > 1) " ($safeCopies phiếu)" else ""
                    onShowFlash("🖨️ ${format.badgeLabel.uppercase()}$copyLabel", "Đã tự động in qua máy in Bluetooth mặc định!")
                }.onFailure { err ->
                    // Nếu máy in mặc định đang tắt nguồn hoặc đổi máy in khác -> mở hộp thoại chọn lại để không mất phiếu in
                    pendingBtPickerFormat = format
                    pendingBtPickerCopies = safeCopies
                    pendingBtPickerError = err.message
                    pendingBtPickerReceipt = taggedReceipt
                }
            }
            return
        }

        scope.launch {
            val res = PosPrinterService.printByPaperFormat(
                receipt = taggedReceipt,
                paperFormat = format,
                printMode = ShopPreferences.thermalPrintMode,
                copies = safeCopies
            )
            res.onSuccess { msg ->
                onShowFlash("🖨️ ${format.badgeLabel.uppercase()}", msg)
            }.onFailure { err ->
                onShowFlash("⚠ CHƯA IN ĐƯỢC (${format.badgeLabel})", err.message ?: "Kiểm tra lại kết nối máy in trong Cài đặt!")
            }
        }
    }

    fun triggerCheckoutAction() {
        if (!validateRowsBeforeSettle()) return
        if (savedHdonId == 0L) {
            val licSt = LicenseManager.refreshStatus()
            if (licSt.isClockTampered) {
                onShowFlash("⛔ LỆCH GIỜ HỆ THỐNG", licSt.clockTamperReason.ifBlank { "Vui lòng chỉnh lại đúng ngày giờ thực tế trên thiết bị!" })
                return
            }
            if (!licSt.canCreateNewInvoiceToday) {
                showProUpgradeDialog = true
                return
            }
            // Bước 1: Mở hộp thoại xem trước hóa đơn để chọn số lượng phiếu in rồi bấm Tạm tính
            if (!daTamTinh) {
                pendingTamTinhPreviewReceipt = buildCurrentReceiptData(
                    daThu = false,
                    methodCode = paymentMethod,
                    paperFormat = ShopPreferences.invoicePaperFormat
                )
                return
            }
        }
        showCheckoutDialog = true
    }

    LaunchedEffect(pendingVoiceCheckoutTrigger) {
        if (pendingVoiceCheckoutTrigger) {
            pendingVoiceCheckoutTrigger = false
            triggerCheckoutAction()
        }
    }

    if (headerController != null) {
        SideEffect {
            headerController.hasBillableRows = billableRows.isNotEmpty()
            headerController.isTamTinh = daTamTinh && savedHdonId == 0L
            headerController.isSaved = savedHdonId > 0L
            headerController.isSaving = isSavingInvoice
            headerController.isListening = voiceState.isListening
            headerController.todayInvoiceCount = todayInvoiceCountBadge
            headerController.onToggleVoice = { toggleVoiceInput() }
            headerController.onOpenTongHop = { showTongHopDialog = true }
            headerController.onAddRow = { addNewRowManual() }
            headerController.onResetForm = { requestResetForm() }
            headerController.onCheckoutInvoice = { triggerCheckoutAction() }
        }
        DisposableEffect(headerController) {
            onDispose {
                headerController.clearBindings()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PaperWorkspaceBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = if (windowInfo.isFoldableCover) 4.dp else if (isCompact) 6.dp else 14.dp,
                    vertical = if (windowInfo.isFoldableCover) 6.dp else 10.dp
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Khi không gắn vào góc Top Bar (trường hợp dùng độc lập), giữ thanh công cụ gọn gàng (Tổng hợp, +, ↻, Tính Tiền)
            if (headerController == null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = PaperWhite),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Bảng nhập liệu Hóa Đơn",
                            fontSize = if (isCompact) 14.sp else 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PaperInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ToolbarActionButton(
                                text = if (todayInvoiceCountBadge > 0) "📊 ($todayInvoiceCountBadge)" else "📊",
                                containerColor = Color(0xFF334155),
                                compact = isCompact,
                                onClick = { showTongHopDialog = true }
                            )
                            IconButton(
                                onClick = { addNewRowManual() },
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(BtnAddRowGreen)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Thêm dòng", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { requestResetForm() },
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(BtnResetRed)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Làm mới", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            ToolbarActionButton(
                                text = when {
                                    savedHdonId > 0L -> "In lại"
                                    daTamTinh -> "Thu tiền"
                                    else -> "Tạm tính"
                                },
                                containerColor = when {
                                    savedHdonId > 0L -> BtnSaveTeal
                                    daTamTinh -> PosColors.Crimson
                                    else -> BtnPrintBlue
                                },
                                compact = isCompact,
                                enabled = !isSavingInvoice,
                                onClick = { triggerCheckoutAction() }
                            )
                        }
                    }
                }
            }

        // =====================================================================
        // 1B. THẺ HƯỚNG DẪN GHI ÂM MÓN (CHỈ HIỆN LẦN ĐẦU, ĐÓNG LÀ NHỚ VĨNH VIỄN)
        // =====================================================================
        AnimatedVisibility(
            visible = (showVoiceGuideCard && !voiceGuideDismissed) || !voiceState.errorMessage.isNullOrBlank()
        ) {
            InvoiceVoiceFirstTimeGuideCard(
                showGuide = showVoiceGuideCard && !voiceGuideDismissed,
                errorMessage = voiceState.errorMessage,
                onDismissGuideForever = {
                    showVoiceGuideCard = false
                    voiceGuideDismissed = true
                    KitStorage.putBoolean(KEY_BHD_VOICE_GUIDE_DISMISSED_V1, true)
                }
            )
        }

        // =====================================================================
        // 2. TỜ GIẤY HÓA ĐƠN BÁN HÀNG THỰC TẾ (KHÔNG CÓ KHUNG MÓN BÊN TRÁI)
        // =====================================================================
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .smartphoneVerticalScroll(),
            contentAlignment = Alignment.TopCenter
        ) {
            Card(
                modifier = Modifier
                    .widthIn(max = 960.dp)
                    .fillMaxWidth()
                    .padding(bottom = 86.dp),
                shape = RoundedCornerShape(6.dp),
                colors = CardDefaults.cardColors(containerColor = PaperWhite),
                border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (windowInfo.isFoldableCover) 6.dp else if (isCompact) 8.dp else 30.dp,
                            vertical = if (isCompact) 14.dp else 26.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // ---------------------------------------------------------
                    // A. HEADER CỬA HÀNG / CÔNG TY + VỊ TRÍ CHÈN LOGO
                    // ---------------------------------------------------------
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isCompact) 12.dp else 20.dp)
                    ) {
                        val currentBmp = logoBitmap
                        Box(
                            modifier = Modifier
                                .width(if (currentBmp != null) (if (isCompact) 72.dp else 86.dp) else (if (isCompact) 88.dp else 112.dp))
                                .height(if (currentBmp != null) (if (isCompact) 72.dp else 86.dp) else (if (isCompact) 66.dp else 80.dp))
                                .clip(RoundedCornerShape(6.dp))
                                .drawBehind {
                                    if (currentBmp == null) {
                                        drawRoundRect(
                                            color = Color(0xFF94A3B8),
                                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                                            style = Stroke(
                                                width = 1.2.dp.toPx(),
                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                                            )
                                        )
                                    }
                                }
                                .clickable { pickShopLogo() },
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = currentBmp
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Logo cửa hàng",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(4.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f))
                                        .clickable { ShopPreferences.updateShopLogoPath("") },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Gỡ Logo",
                                        tint = Color.White,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            } else {
                                Text(
                                    text = "(Vị trí chèn\nLogo)",
                                    fontSize = 11.5.sp,
                                    color = PaperPlaceholder,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 15.sp
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            PaperCleanInput(
                                value = storeName,
                                onValueChange = {
                                    storeName = it
                                    ShopPreferences.updateInvoiceShopHeader(it, storeAddress, storePhone)
                                },
                                placeholder = "TÊN CỬA HÀNG / CÔNG TY CỦA BẠN",
                                textStyle = TextStyle(
                                    fontSize = if (isCompact) 14.5.sp else 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF475569)
                                ),
                                placeholderColor = Color(0xFF64748B),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Địa chỉ: ",
                                    fontSize = 12.5.sp,
                                    color = Color(0xFF64748B),
                                    maxLines = 1,
                                    softWrap = false
                                )
                                PaperCleanInput(
                                    value = storeAddress,
                                    onValueChange = {
                                        storeAddress = it
                                        ShopPreferences.updateInvoiceShopHeader(storeName, it, storePhone)
                                    },
                                    placeholder = "Nhập địa chỉ cửa hàng...",
                                    textStyle = TextStyle(fontSize = 12.5.sp, color = PaperSecondary),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Điện thoại: ",
                                    fontSize = 12.5.sp,
                                    color = Color(0xFF64748B),
                                    maxLines = 1,
                                    softWrap = false
                                )
                                PaperCleanInput(
                                    value = storePhone,
                                    onValueChange = {
                                        storePhone = it
                                        ShopPreferences.updateInvoiceShopHeader(storeName, storeAddress, it)
                                    },
                                    placeholder = "Nhập số điện thoại liên hệ...",
                                    textStyle = TextStyle(fontSize = 12.5.sp, color = PaperSecondary),
                                    keyboardType = KeyboardType.Phone,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = Color(0xFFE2E8F0))

                    // ---------------------------------------------------------
                    // B. TIÊU ĐỀ HÓA ĐƠN BÁN HÀNG + SỐ HĐ & NGÀY
                    // ---------------------------------------------------------
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "HÓA ĐƠN BÁN HÀNG",
                            fontSize = if (isCompact) 19.sp else 23.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.8.sp,
                            color = PaperInk,
                            textAlign = TextAlign.Center
                        )

                        if (savedHdonId > 0L) {
                            StatusPill(
                                text = "✓ ĐÃ THU TIỀN",
                                color = PosColors.Emerald,
                                filled = false
                            )
                        } else if (daTamTinh) {
                            StatusPill(
                                text = "ĐÃ TẠM TÍNH • CHỜ THU TIỀN",
                                color = PosColors.Amber,
                                filled = true
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 12.dp else 22.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Số HĐ: ",
                                    fontSize = 13.sp,
                                    color = PaperInk,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                PaperDottedField(
                                    value = soHoaDon,
                                    onValueChange = {
                                        markUnsavedIfEdited()
                                        soHoaDon = it
                                    },
                                    placeholder = "0001",
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(if (isCompact) 74.dp else 104.dp)
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Ngày: ",
                                    fontSize = 13.sp,
                                    color = PaperInk,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                PaperDottedField(
                                    value = ngayHoaDon,
                                    onValueChange = {
                                        markUnsavedIfEdited()
                                        ngayHoaDon = it
                                    },
                                    placeholder = currentDateFormatted(),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(if (isCompact) 96.dp else 120.dp)
                                )
                            }
                        }
                    }

                    // ---------------------------------------------------------
                    // C. THÔNG TIN KHÁCH HÀNG, SĐT, ĐỊA CHỈ (GẠCH CHẤM DƯỚI)
                    // ---------------------------------------------------------
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (windowInfo.isFoldableCover) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text("Khách hàng: ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PaperInk, maxLines = 1, softWrap = false)
                                PaperDottedField(
                                    value = tenKhach,
                                    onValueChange = {
                                        markUnsavedIfEdited()
                                        tenKhach = it
                                    },
                                    placeholder = "Nhập tên khách hàng...",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text("SĐT: ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PaperInk, maxLines = 1, softWrap = false)
                                PaperDottedField(
                                    value = sdtKhach,
                                    onValueChange = {
                                        markUnsavedIfEdited()
                                        sdtKhach = it
                                    },
                                    placeholder = "Số điện thoại...",
                                    keyboardType = KeyboardType.Phone,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(0.62f)
                                ) {
                                    Text(
                                        text = "Khách hàng: ",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PaperInk,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    PaperDottedField(
                                        value = tenKhach,
                                        onValueChange = {
                                            markUnsavedIfEdited()
                                            tenKhach = it
                                        },
                                        placeholder = "Nhập tên khách hàng...",
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(0.38f)
                                ) {
                                    Text(
                                        text = "SĐT: ",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PaperInk,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    PaperDottedField(
                                        value = sdtKhach,
                                        onValueChange = {
                                            markUnsavedIfEdited()
                                            sdtKhach = it
                                        },
                                        placeholder = "Số điện thoại...",
                                        keyboardType = KeyboardType.Phone,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Địa chỉ: ",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PaperInk,
                                maxLines = 1,
                                softWrap = false
                            )
                            PaperDottedField(
                                value = diaChiKhach,
                                onValueChange = {
                                    markUnsavedIfEdited()
                                    diaChiKhach = it
                                },
                                placeholder = "Nhập địa chỉ khách hàng...",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // ---------------------------------------------------------
                    // GỢI Ý NHANH MẶT HÀNG HOẶC MỨC GIÁ CHO Ô ĐANG NHẬP
                    // (Chỉ hiển thị tên, ĐVT, giá bán - tuyệt đối không hiển thị nhãn quản trị theo AGENTS.md)
                    // ---------------------------------------------------------
                    val activeNameRow = remember(focusedNameRowUid, rows) {
                        rows.firstOrNull { it.uid == focusedNameRowUid }
                    }
                    val catalogSuggestions = remember(activeNameRow?.tenHang, activeNameRow?.idFood, activeNameRow?.donGiaDigits, menuList) {
                        val q = activeNameRow?.tenHang?.trim().orEmpty()
                        if (q.isEmpty() || menuList.isEmpty()) {
                            emptyList()
                        } else {
                            val substringHits = menuList
                                .filter { m ->
                                    m.tenFood.containsVietnamese(q) &&
                                        (!m.tenFood.equals(q, ignoreCase = true) || activeNameRow?.idFood != m.idFood)
                                }
                                .sortedByDescending { it.favourite }
                                .take(8)
                            if (substringHits.isNotEmpty()) {
                                substringHits
                            } else if (activeNameRow?.idFood == 0L || (activeNameRow?.donGiaLong ?: 0L) == 0L) {
                                PosVoiceOrderParser.suggestPhoneticCandidates(
                                    spokenPhrase = q,
                                    catalog = menuList,
                                    limit = 8
                                ).map { it.mon }
                            } else {
                                emptyList()
                            }
                        }
                    }
                    val canReportActiveRowWrong = activeNameRow != null &&
                        activeNameRow.idFood == 0L &&
                        activeNameRow.donGiaLong == 0L &&
                        activeNameRow.tenHang.trim().length >= 2
                    if (activeNameRow != null && (catalogSuggestions.isNotEmpty() || canReportActiveRowWrong)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (canReportActiveRowWrong) {
                                Surface(
                                    onClick = {
                                        nameBlurJob?.cancel()
                                        val wrongText = activeNameRow.tenHang.trim()
                                        val rejectRes = com.kitsoft.quanlysan.voice.VoiceDictionaryManager.addRejectedPhrase(wrongText)
                                        updateRow(activeNameRow.uid) { curr ->
                                            curr.copy(
                                                idFood = 0L,
                                                tenHang = "",
                                                dvt = "",
                                                soLuongStr = "",
                                                donGiaDigits = ""
                                            )
                                        }
                                        focusedNameRowUid = null
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                        val strayZeroMon = menuList.firstOrNull {
                                            it.donGia == 0L && !it.isGiaDong && it.tenFood.equals(wrongText, ignoreCase = true)
                                        }
                                        if (strayZeroMon != null && canManageCatalog) {
                                            scope.launch { repository.xoaMonDichVu(strayZeroMon.idFood) }
                                        }
                                        onShowFlash(
                                            if (rejectRes?.syncedToDevRepoJson == true) "🚫 ĐÃ CHẶN VÀO JSON & XÓA DÒNG" else "🚫 ĐÃ BÁO SAI & XÓA DÒNG",
                                            "Đã xóa \"$wrongText\" và đưa vào nhóm từ nhận diện sai"
                                        )
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    color = PosColors.RoseBg,
                                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.5f)),
                                    modifier = Modifier.focusProperties { canFocus = false }
                                ) {
                                    Text(
                                        text = "🚫 Báo nhận diện sai & Xóa",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PosColors.Rose,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            if (catalogSuggestions.isNotEmpty()) {
                                Text(
                                    text = "Gợi ý:",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BtnPrintBlue,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            catalogSuggestions.forEach { mon ->
                                Surface(
                                    onClick = {
                                        nameBlurJob?.cancel()
                                        val oldRawPhrase = activeNameRow.tenHang.trim()
                                        val wasUnmatchedZeroRow = activeNameRow.idFood == 0L && activeNameRow.donGiaLong == 0L &&
                                            oldRawPhrase.length >= 2 && !mon.tenFood.containsVietnamese(oldRawPhrase)
                                        if (wasUnmatchedZeroRow) {
                                            val learnRes = com.kitsoft.quanlysan.voice.VoiceDictionaryManager.upsertPhraseCorrection(
                                                wrongPhrase = oldRawPhrase,
                                                correctPhrase = mon.tenFood
                                            )
                                            if (learnRes != null) {
                                                onShowFlash(
                                                    if (learnRes.syncedToDevRepoJson) "🧠 ĐÃ HỌC & GHI FILE JSON DỰ ÁN" else "🧠 ĐÃ HỌC TỪ ĐIỂN GIỌNG NÓI",
                                                    "\"$oldRawPhrase\" ➔ ${mon.tenFood}"
                                                )
                                            }
                                        }
                                        val targetRowUid = activeNameRow.uid
                                        updateRow(targetRowUid) { curr ->
                                            curr.copy(
                                                idFood = mon.idFood,
                                                tenHang = mon.tenFood,
                                                dvt = mon.dviTinh.ifBlank { curr.dvt },
                                                soLuongStr = curr.soLuongStr.ifBlank { "1" },
                                                donGiaDigits = if (mon.donGia > 0L) mon.donGia.toString() else curr.donGiaDigits
                                            )
                                        }
                                        focusedNameRowUid = null
                                        val hasExistingPrice = activeNameRow.donGiaLong > 0L
                                        if (mon.donGia <= 0L && !hasExistingPrice) {
                                            requestPriceFocusForRow(targetRowUid)
                                        } else {
                                            focusManager.clearFocus(force = true)
                                            keyboardController?.hide()
                                        }
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFEFF6FF),
                                    border = BorderStroke(1.dp, BtnPrintBlue.copy(alpha = 0.35f)),
                                    modifier = Modifier.focusProperties { canFocus = false }
                                ) {
                                    Text(
                                        text = buildString {
                                            append(mon.tenFood)
                                            if (mon.dviTinh.isNotBlank()) append(" (${mon.dviTinh})")
                                            if (mon.donGia > 0L) append(" • ${formatMoneyDots(mon.donGia)}đ")
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = BtnPrintBlue,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    val activePriceRow = remember(focusedPriceRowUid, rows) {
                        rows.firstOrNull { it.uid == focusedPriceRowUid }
                    }
                    val smartPriceSuggestions = remember(activePriceRow?.donGiaDigits) {
                        val digits = activePriceRow?.donGiaDigits.orEmpty()
                        buildSmartPriceCompletions(digits)
                    }
                    val activeRowPriceVal = activePriceRow?.donGiaLong ?: 0L
                    val activeRowCleanName = activePriceRow?.tenHang?.trim().orEmpty()
                    val activeMatchedCatalogMon = remember(activePriceRow?.idFood, activeRowCleanName, menuList) {
                        if (activeRowCleanName.length < 2) null
                        else {
                            val norm = activeRowCleanName.removeVietnameseAccents().lowercase()
                            menuList.firstOrNull {
                                (activePriceRow?.idFood ?: 0L) > 0L && it.idFood == activePriceRow?.idFood
                            } ?: menuList.firstOrNull {
                                it.tenFood.removeVietnameseAccents().lowercase() == norm
                            }
                        }
                    }
                    val canUpdateActiveCatalogPrice = activePriceRow != null &&
                        canManageCatalog &&
                        activeRowCleanName.isNotBlank() &&
                        activeRowPriceVal > 0L &&
                        (activeMatchedCatalogMon == null || activeMatchedCatalogMon.donGia != activeRowPriceVal)

                    if (activePriceRow != null && (smartPriceSuggestions.isNotEmpty() || canUpdateActiveCatalogPrice)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (canUpdateActiveCatalogPrice) {
                                Surface(
                                    onClick = {
                                        priceBlurJob?.cancel()
                                        val rowTarget = activePriceRow
                                        val unitText = rowTarget.dvt.trim().ifBlank { activeMatchedCatalogMon?.dviTinh ?: "Phần" }
                                        scope.launch {
                                            if (activeMatchedCatalogMon != null) {
                                                repository.suaMonDichVu(
                                                    idFood = activeMatchedCatalogMon.idFood,
                                                    maFood = activeMatchedCatalogMon.maFood,
                                                    tenFood = activeMatchedCatalogMon.tenFood,
                                                    dviTinh = unitText,
                                                    donGia = activeRowPriceVal,
                                                    loai = activeMatchedCatalogMon.loai,
                                                    ghiChu = activeMatchedCatalogMon.ghiChu,
                                                    khungGio = activeMatchedCatalogMon.khungGio == 1,
                                                    giaVon = activeMatchedCatalogMon.giaVon,
                                                    slToiThieu = activeMatchedCatalogMon.slToiThieu,
                                                    tenNcc = activeMatchedCatalogMon.tenNcc,
                                                    quanLyTon = activeMatchedCatalogMon.quanLyTon,
                                                    giaDong = activeMatchedCatalogMon.isGiaDong,
                                                    hinhAnh = activeMatchedCatalogMon.hinhAnh
                                                ).onSuccess {
                                                    updateRow(rowTarget.uid) { it.copy(idFood = activeMatchedCatalogMon.idFood) }
                                                    onShowFlash(
                                                        "ĐÃ CẬP NHẬT GIÁ",
                                                        "${activeMatchedCatalogMon.tenFood}: ${formatMoneyDots(activeRowPriceVal)} đ/$unitText"
                                                    )
                                                }.onFailure { err ->
                                                    onShowFlash("LỖI CẬP NHẬT GIÁ", err.message ?: "Không thể lưu giá món")
                                                }
                                            } else {
                                                val defaultCat = repository.menuList.value.firstOrNull()?.loai?.ifBlank { null }
                                                    ?: "Nước uống / Giải khát"
                                                repository.themMonDichVu(
                                                    tenFood = activeRowCleanName,
                                                    dviTinh = unitText,
                                                    donGia = activeRowPriceVal,
                                                    loai = defaultCat,
                                                    ghiChu = "Tạo nhanh từ Bán hàng đơn",
                                                    quanLyTon = 0,
                                                    giaDong = false
                                                ).onSuccess {
                                                    val normNewName = activeRowCleanName.removeVietnameseAccents().lowercase()
                                                    val createdMon = repository.menuList.value.firstOrNull {
                                                        it.tenFood.removeVietnameseAccents().lowercase() == normNewName
                                                    }
                                                    if (createdMon != null) {
                                                        updateRow(rowTarget.uid) { it.copy(idFood = createdMon.idFood) }
                                                    }
                                                    onShowFlash(
                                                        "ĐÃ LƯU MÓN MỚI",
                                                        "$activeRowCleanName: ${formatMoneyDots(activeRowPriceVal)} đ/$unitText"
                                                    )
                                                }.onFailure { err ->
                                                    onShowFlash("LỖI LƯU MÓN", err.message ?: "Không thể lưu món mới")
                                                }
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    color = BtnPrintBlue.copy(alpha = 0.1f),
                                    border = BorderStroke(1.dp, BtnPrintBlue.copy(alpha = 0.45f)),
                                    modifier = Modifier.focusProperties { canFocus = false }
                                ) {
                                    Text(
                                        text = if (activeMatchedCatalogMon != null) {
                                            "💾 Cập nhật giá món (${formatMoneyDots(activeRowPriceVal)}đ)"
                                        } else {
                                            "➕ Lưu món vào DS (${formatMoneyDots(activeRowPriceVal)}đ)"
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BtnPrintBlue,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            if (smartPriceSuggestions.isNotEmpty()) {
                                Text(
                                    text = "Chọn nhanh đơn giá:",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BtnSaveTeal,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                smartPriceSuggestions.forEach { suggestedPrice ->
                                    Surface(
                                        onClick = {
                                            priceBlurJob?.cancel()
                                            updateRow(activePriceRow.uid) { curr ->
                                                curr.copy(
                                                    soLuongStr = curr.soLuongStr.ifBlank { "1" },
                                                    donGiaDigits = suggestedPrice.toString()
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFFF0FDFA),
                                        border = BorderStroke(1.dp, BtnSaveTeal.copy(alpha = 0.4f)),
                                        modifier = Modifier.focusProperties { canFocus = false }
                                    ) {
                                        Text(
                                            text = "${formatMoneyDots(suggestedPrice)} đ (${formatPriceChipLabel(suggestedPrice)})",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = BtnSaveTeal,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ---------------------------------------------------------
                    // D. CẢNH BÁO THIẾU GIÁ / TRÙNG MÓN + BẢNG KẺ Ô HÓA ĐƠN
                    // ---------------------------------------------------------
                    if (highlightPriceConstraint && (missingPriceRowUids.isNotEmpty() || missingNameRowUids.isNotEmpty())) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFEE2E2),
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "⚠ Có ${missingPriceRowUids.size} dòng món chưa có đơn giá${if (missingNameRowUids.isNotEmpty()) " và ${missingNameRowUids.size} dòng thiếu tên" else ""} (tô đỏ bên dưới). Vui lòng nhập đủ giá trước khi tính tiền!",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFB91C1C),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    if (duplicateRowUids.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFFF3E0),
                            border = BorderStroke(1.dp, Color(0xFFFB923C).copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "🟠 Có món đang nhập ở nhiều dòng khác nhau (đã đánh dấu màu cam nhạt để dễ kiểm tra).",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF9A3412),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    val needHorizontalTableScroll = windowInfo.widthDp < 330.dp
                    val tableContainerModifier = if (needHorizontalTableScroll) {
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    } else {
                        Modifier.fillMaxWidth()
                    }
                    val sttColWidth = if (isCompact) 24.dp else 36.dp
                    val tenColWeight = if (isCompact) 1.42f else 1.85f
                    val dvtColWeight = if (isCompact) 0.46f else 0.50f
                    val slColWeight = if (isCompact) 0.42f else 0.52f
                    val giaColWeight = if (isCompact) 0.88f else 0.85f
                    val tienColWeight = if (isCompact) 1.02f else 0.98f

                    Box(modifier = tableContainerModifier) {
                        val tableInnerModifier = if (needHorizontalTableScroll) {
                            Modifier.width(340.dp)
                        } else {
                            Modifier.fillMaxWidth()
                        }

                        Column(
                            modifier = tableInnerModifier.border(1.dp, PaperGridBorder)
                        ) {
                            // Hàng tiêu đề cột (tỷ lệ co giãn cân đối theo chiều ngang màn hình)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .background(PaperHeaderFill),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                InvoiceHeaderCell(if (isCompact) "TT" else "STT", width = sttColWidth, compact = isCompact, showRightBorder = true)
                                InvoiceHeaderCell(if (isCompact) "Tên hàng" else "Tên hàng hóa / Dịch vụ", weight = tenColWeight, compact = isCompact, showRightBorder = true)
                                InvoiceHeaderCell("ĐVT", weight = dvtColWeight, compact = isCompact, showRightBorder = true)
                                InvoiceHeaderCell(if (isCompact) "SL" else "Số lượng", weight = slColWeight, compact = isCompact, showRightBorder = true)
                                InvoiceHeaderCell("Đơn giá", weight = giaColWeight, compact = isCompact, showRightBorder = true)
                                InvoiceHeaderCell(if (isCompact) "T.Tiền" else "Thành tiền", weight = tienColWeight, compact = isCompact, showRightBorder = false)
                            }

                            // Các dòng nhập liệu 1..15 (tự động mở rộng khi nhập quá 15 dòng)
                            rows.forEachIndexed { idx, row ->
                                key(row.uid) {
                                    val rowPriceFocusRequester = remember(row.uid) {
                                        FocusRequester().also { priceFocusRequesters[row.uid] = it }
                                    }
                                    DisposableEffect(row.uid) {
                                        priceFocusRequesters[row.uid] = rowPriceFocusRequester
                                        onDispose {
                                            if (priceFocusRequesters[row.uid] === rowPriceFocusRequester) {
                                                priceFocusRequesters.remove(row.uid)
                                            }
                                        }
                                    }
                                    val isRowPriceError = highlightPriceConstraint && (row.uid in missingPriceRowUids)
                                    val isRowNameError = highlightPriceConstraint && (row.uid in missingNameRowUids)
                                    val isRowDuplicate = row.uid in duplicateRowUids
                                    val rowBackgroundColor = when {
                                        isRowPriceError || isRowNameError -> Color(0xFFFEE2E2)
                                        isRowDuplicate -> Color(0xFFFFF3E0)
                                        else -> Color.Transparent
                                    }
                                    HorizontalDivider(thickness = 0.8.dp, color = PaperGridBorder)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(rowBackgroundColor)
                                            .height(IntrinsicSize.Min)
                                            .defaultMinSize(minHeight = 33.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // 1. STT
                                        Box(
                                            modifier = Modifier
                                                .width(sttColWidth)
                                                .fillMaxHeight()
                                                .padding(vertical = 5.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${idx + 1}",
                                                fontSize = if (isCompact) 11.5.sp else 12.5.sp,
                                                color = when {
                                                    isRowPriceError || isRowNameError -> PosColors.Rose
                                                    isRowDuplicate -> Color(0xFFC2410C)
                                                    else -> PaperSecondary
                                                },
                                                fontWeight = if (isRowPriceError || isRowNameError || isRowDuplicate) FontWeight.Bold else FontWeight.Normal,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        TableVerticalLine()

                                        // 2. Tên hàng hóa / Dịch vụ
                                        Box(
                                            modifier = Modifier
                                                .weight(tenColWeight)
                                                .fillMaxHeight()
                                                .then(
                                                    if (isRowNameError) Modifier.border(1.2.dp, PosColors.Rose)
                                                    else Modifier
                                                )
                                                .padding(horizontal = if (isCompact) 5.dp else 8.dp, vertical = 5.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            BasicTextField(
                                                value = row.tenHang,
                                                onValueChange = { newText ->
                                                    nameBlurJob?.cancel()
                                                    focusedNameRowUid = row.uid
                                                    focusedPriceRowUid = null
                                                    val exactMatch = if (newText.trim().length >= 2) {
                                                        menuList.firstOrNull {
                                                            it.tenFood.equals(newText.trim(), ignoreCase = true)
                                                        }
                                                    } else null
                                                    updateRow(row.uid) { curr ->
                                                        curr.copy(
                                                            idFood = exactMatch?.idFood ?: if (newText != curr.tenHang) 0L else curr.idFood,
                                                            tenHang = newText,
                                                            dvt = if (curr.dvt.isBlank() && exactMatch != null) exactMatch.dviTinh else curr.dvt,
                                                            soLuongStr = if (curr.soLuongStr.isBlank() && exactMatch != null) "1" else curr.soLuongStr,
                                                            donGiaDigits = if (curr.donGiaDigits.isBlank() && exactMatch != null && exactMatch.donGia > 0L) {
                                                                exactMatch.donGia.toString()
                                                            } else curr.donGiaDigits
                                                        )
                                                    }
                                                },
                                                singleLine = false,
                                                maxLines = 4,
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                                keyboardActions = KeyboardActions(
                                                    onNext = {
                                                        if (row.tenHang.isNotBlank() && row.donGiaLong <= 0L) {
                                                            requestPriceFocusForRow(row.uid)
                                                        } else {
                                                            focusManager.clearFocus()
                                                            keyboardController?.hide()
                                                        }
                                                    }
                                                ),
                                                textStyle = TextStyle(
                                                    fontSize = if (isCompact) 12.sp else 13.sp,
                                                    lineHeight = if (isCompact) 15.5.sp else 17.sp,
                                                    color = PaperInk,
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                cursorBrush = SolidColor(BtnPrintBlue),
                                                decorationBox = { innerTextField ->
                                                    if (isRowNameError && row.tenHang.isEmpty()) {
                                                        Text(
                                                            text = "Thiếu tên!",
                                                            fontSize = if (isCompact) 11.sp else 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = PosColors.Rose
                                                        )
                                                    }
                                                    innerTextField()
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .onFocusChanged { st ->
                                                        if (st.isFocused) {
                                                            nameBlurJob?.cancel()
                                                            focusedNameRowUid = row.uid
                                                            focusedPriceRowUid = null
                                                        } else if (focusedNameRowUid == row.uid) {
                                                            nameBlurJob?.cancel()
                                                            nameBlurJob = scope.launch {
                                                                delay(450L)
                                                                if (focusedNameRowUid == row.uid) {
                                                                    focusedNameRowUid = null
                                                                }
                                                            }
                                                        }
                                                    }
                                            )
                                        }
                                        TableVerticalLine()

                                        // 3. ĐVT
                                        Box(
                                            modifier = Modifier
                                                .weight(dvtColWeight)
                                                .fillMaxHeight()
                                                .padding(horizontal = if (isCompact) 2.dp else 4.dp, vertical = 5.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            BasicTextField(
                                                value = row.dvt,
                                                onValueChange = { newUnit ->
                                                    updateRow(row.uid) { it.copy(dvt = newUnit) }
                                                },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                                keyboardActions = KeyboardActions(
                                                    onNext = {
                                                        if (row.donGiaLong <= 0L) {
                                                            requestPriceFocusForRow(row.uid)
                                                        } else {
                                                            focusManager.clearFocus()
                                                            keyboardController?.hide()
                                                        }
                                                    }
                                                ),
                                                textStyle = TextStyle(
                                                    fontSize = if (isCompact) 11.5.sp else 12.5.sp,
                                                    color = PaperInk,
                                                    textAlign = TextAlign.Center
                                                ),
                                                cursorBrush = SolidColor(BtnPrintBlue),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        TableVerticalLine()

                                        // 4. Số lượng
                                        Box(
                                            modifier = Modifier
                                                .weight(slColWeight)
                                                .fillMaxHeight()
                                                .padding(horizontal = if (isCompact) 2.dp else 4.dp, vertical = 5.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            BasicTextField(
                                                value = row.soLuongStr,
                                                onValueChange = { rawQ ->
                                                    val filtered = rawQ.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }
                                                    updateRow(row.uid) { it.copy(soLuongStr = filtered) }
                                                },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(
                                                    keyboardType = KeyboardType.Decimal,
                                                    imeAction = ImeAction.Next
                                                ),
                                                keyboardActions = KeyboardActions(
                                                    onNext = {
                                                        if (row.donGiaLong <= 0L) {
                                                            requestPriceFocusForRow(row.uid)
                                                        } else {
                                                            focusManager.clearFocus()
                                                            keyboardController?.hide()
                                                        }
                                                    }
                                                ),
                                                textStyle = TextStyle(
                                                    fontSize = if (isCompact) 12.sp else 13.sp,
                                                    color = PaperInk,
                                                    textAlign = TextAlign.Center,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                cursorBrush = SolidColor(BtnPrintBlue),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        TableVerticalLine()

                                        // 5. Đơn giá
                                        Box(
                                            modifier = Modifier
                                                .weight(giaColWeight)
                                                .fillMaxHeight()
                                                .then(
                                                    if (isRowPriceError) Modifier.border(1.2.dp, PosColors.Rose)
                                                    else Modifier
                                                )
                                                .padding(horizontal = if (isCompact) 3.dp else 6.dp, vertical = 5.dp),
                                            contentAlignment = Alignment.CenterEnd
                                        ) {
                                            BasicTextField(
                                                value = row.donGiaDigits,
                                                onValueChange = { rawP ->
                                                    priceBlurJob?.cancel()
                                                    focusedPriceRowUid = row.uid
                                                    focusedNameRowUid = null
                                                    val digits = rawP.filter { it.isDigit() }.trimStart('0').take(12)
                                                    updateRow(row.uid) { curr ->
                                                        curr.copy(
                                                            soLuongStr = if (digits.isNotEmpty() && curr.soLuongStr.isBlank() && curr.tenHang.isNotBlank()) "1" else curr.soLuongStr,
                                                            donGiaDigits = digits
                                                        )
                                                    }
                                                },
                                                singleLine = true,
                                                visualTransformation = MoneyThousandVisualTransformation,
                                                keyboardOptions = KeyboardOptions(
                                                    keyboardType = KeyboardType.Number,
                                                    imeAction = ImeAction.Done
                                                ),
                                                keyboardActions = KeyboardActions(
                                                    onDone = {
                                                        focusManager.clearFocus()
                                                        keyboardController?.hide()
                                                    }
                                                ),
                                                textStyle = TextStyle(
                                                    fontSize = if (isCompact) 11.5.sp else 13.sp,
                                                    color = if (isRowPriceError) PosColors.Rose else PaperInk,
                                                    textAlign = TextAlign.End
                                                ),
                                                cursorBrush = SolidColor(BtnPrintBlue),
                                                decorationBox = { innerTextField ->
                                                    if (isRowPriceError && row.donGiaDigits.isEmpty()) {
                                                        Text(
                                                            text = if (isCompact) "Nhập giá" else "Chưa có giá!",
                                                            fontSize = if (isCompact) 10.5.sp else 11.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = PosColors.Rose,
                                                            textAlign = TextAlign.End,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                    innerTextField()
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(rowPriceFocusRequester)
                                                    .onFocusChanged { st ->
                                                        if (st.isFocused) {
                                                            priceBlurJob?.cancel()
                                                            focusedPriceRowUid = row.uid
                                                            focusedNameRowUid = null
                                                        } else if (focusedPriceRowUid == row.uid) {
                                                            priceBlurJob?.cancel()
                                                            priceBlurJob = scope.launch {
                                                                delay(450L)
                                                                if (focusedPriceRowUid == row.uid) {
                                                                    focusedPriceRowUid = null
                                                                }
                                                            }
                                                        }
                                                    }
                                            )
                                        }
                                        TableVerticalLine()

                                        // 6. Thành tiền (tự động tính + nút xóa dòng gọn khi có dữ liệu)
                                        Row(
                                            modifier = Modifier
                                                .weight(tienColWeight)
                                                .fillMaxHeight()
                                                .padding(
                                                    start = if (isCompact) 3.dp else 6.dp,
                                                    end = if (isCompact) 2.dp else 4.dp,
                                                    top = 5.dp,
                                                    bottom = 5.dp
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            val showAmount = row.hasAnyContent && (row.thanhTien > 0L || (row.tenHang.isNotBlank() && row.donGiaDigits.isNotBlank()))
                                            Text(
                                                text = if (showAmount) formatMoneyDots(row.thanhTien) else "",
                                                fontSize = if (isCompact) 11.5.sp else 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PaperInk,
                                                textAlign = TextAlign.End,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (row.hasAnyContent) {
                                                Spacer(Modifier.width(if (isCompact) 1.dp else 3.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(if (isCompact) 14.dp else 16.dp)
                                                        .clip(CircleShape)
                                                        .clickable { clearRow(row.uid) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Xóa dòng",
                                                        tint = PaperPlaceholder,
                                                        modifier = Modifier.size(if (isCompact) 10.5.dp else 12.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ---------------------------------------------------------
                    // E. TỔNG CỘNG THANH TOÁN & SỐ TIỀN VIẾT BẰNG CHỮ
                    // ---------------------------------------------------------
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = "TỔNG CỘNG THANH TOÁN:",
                                fontSize = if (isCompact) 14.sp else 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PaperInk,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(end = 14.dp, bottom = 3.dp)
                            )

                            Box(
                                modifier = Modifier
                                    .widthIn(min = if (isCompact) 130.dp else 175.dp)
                                    .drawBehind {
                                        drawLine(
                                            color = PaperInk,
                                            start = Offset(0f, size.height),
                                            end = Offset(size.width, size.height),
                                            strokeWidth = 1.8.dp.toPx()
                                        )
                                    }
                                    .padding(bottom = 4.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Text(
                                    text = "${formatMoneyDots(totalAmount)} đ",
                                    fontSize = if (isCompact) 15.5.sp else 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = PaperInk,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Số tiền viết bằng chữ: ",
                                fontSize = 13.sp,
                                fontStyle = FontStyle.Italic,
                                color = PaperInk,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = totalInWords,
                                fontSize = 13.sp,
                                fontStyle = FontStyle.Italic,
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.Underline,
                                color = PaperInk
                            )
                        }
                    }
                }
            }
        }
        }

        // =====================================================================
        // NÚT MICRO NỔI GÓC PHẢI BÊN DƯỚI (TỰ ĐẨY LÊN THEO BÀN PHÍM)
        // =====================================================================
        if (ThemePreferences.enableVoiceOrderInput) {
            FloatingVoiceMicButton(
                isListening = voiceState.isListening,
                partialTranscript = voiceState.partialTranscript,
                onClick = { toggleVoiceInput() },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(
                        end = if (isCompact) 14.dp else 22.dp,
                        bottom = if (isCompact) 14.dp else 20.dp
                    )
            )
        }
    }

    // =========================================================================
    // HỘP THOẠI XÁC NHẬN LÀM MỚI KHI CHƯA LƯU
    // =========================================================================
    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text("Làm mới Hóa đơn hiện tại?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Hóa đơn hiện tại chưa được lưu vào Tổng hợp. Bạn muốn xóa trắng để nhập đơn mới?",
                    fontSize = 13.5.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmDialog = false
                        resetInvoiceForm()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BtnResetRed)
                ) {
                    Text("Làm mới ngay", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showResetConfirmDialog = false }) {
                    Text("Quay lại", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // =========================================================================
    // HỘP THOẠI ĐÓNG HÓA ĐƠN KHI CHƯA CÓ MÓN (KHÔNG ĐƯA VÀO DOANH THU)
    // =========================================================================
    if (showCloseEmptyInvoiceDialog) {
        EmptyInvoiceCloseDialog(
            targetName = "Phiếu bán hàng đơn",
            isBusy = isSavingInvoice,
            onDismiss = { showCloseEmptyInvoiceDialog = false },
            onConfirmClose = {
                showCloseEmptyInvoiceDialog = false
                resetInvoiceForm()
                onShowFlash("ĐÃ ĐÓNG HÓA ĐƠN", "Hóa đơn chưa có món đã đóng và không đưa vào doanh thu.")
            }
        )
    }

    // =========================================================================
    // HỘP THOẠI TÍNH TIỀN (GỘP THU TIỀN + CHECK IN HÓA ĐƠN & NHỚ KHỔ GIẤY THƯƠNG MẠI)
    // =========================================================================
    if (showCheckoutDialog) {
        DialogTinhTienBanHangDon(
            soHoaDon = soHoaDon.ifBlank { "0001" },
            itemCount = billableRows.size,
            tenKhach = tenKhach.trim(),
            totalAmount = totalAmount,
            alreadySaved = savedHdonId > 0L,
            isProcessing = isSavingInvoice,
            paymentMethod = paymentMethod,
            onPaymentMethodChange = { paymentMethod = it },
            onDismiss = { if (!isSavingInvoice) showCheckoutDialog = false },
            onShareBillImage = { paidCash ->
                if (savedHdonId > 0L) {
                    val receiptSnap = buildCurrentReceiptData(
                        daThu = true,
                        methodCode = paymentMethod,
                        paperFormat = ShopPreferences.invoicePaperFormat,
                        tienKhachDua = paidCash
                    )
                    showCheckoutDialog = false
                    scope.launch {
                        PosPrinterService.shareReceiptAsImage(receiptSnap).onSuccess { msg ->
                            onShowFlash("📤 CHIA SẺ HÓA ĐƠN", msg)
                        }.onFailure { err ->
                            onShowFlash("⚠ CHƯA THỂ CHIA SẺ", err.message ?: "Không tạo được ảnh hóa đơn!")
                        }
                    }
                    return@DialogTinhTienBanHangDon
                }

                isSavingInvoice = true
                scope.launch {
                    voiceMutex.withLock {
                        val res = try {
                            commitInvoiceToDatabase(paymentMethod, paidCash)
                        } finally {
                            isSavingInvoice = false
                        }
                        res.onSuccess {
                            val receiptSnap = buildCurrentReceiptData(
                                daThu = true,
                                methodCode = paymentMethod,
                                paperFormat = ShopPreferences.invoicePaperFormat,
                                tienKhachDua = paidCash
                            )
                            showCheckoutDialog = false
                            lastVoiceRowUid = null
                            persistDraftNow()
                            PosPrinterService.shareReceiptAsImage(receiptSnap).onSuccess { msg ->
                                onShowFlash("📤 ĐÃ TÍNH TIỀN & CHIA SẺ", msg)
                            }.onFailure { err ->
                                onShowFlash("⚠ ĐÃ TÍNH TIỀN (CHƯA CHIA SẺ)", err.message ?: "Không mở được bảng chia sẻ!")
                            }
                        }.onFailure { err ->
                            onShowFlash("CHƯA THỂ TÍNH TIỀN", err.message ?: "Không thể lưu hóa đơn!")
                        }
                    }
                }
            },
            onConfirmCheckout = { chosenCopies, chosenFormat, paidCash ->
                val safeCopies = chosenCopies.coerceIn(0, 5)
                if (savedHdonId > 0L) {
                    // Trường hợp đang xem lại hóa đơn đã thu tiền -> In lại ngay không cộng trùng doanh thu
                    if (safeCopies <= 0) {
                        showCheckoutDialog = false
                        return@DialogTinhTienBanHangDon
                    }
                    ShopPreferences.saveInvoicePaperFormat(chosenFormat, markChosenOnce = true)
                    val receiptSnap = buildCurrentReceiptData(
                        daThu = true,
                        methodCode = paymentMethod,
                        paperFormat = chosenFormat,
                        tienKhachDua = paidCash
                    )
                    // Đóng hộp thoại Compose TRƯỚC khi gọi In để chống xung đột cửa sổ modal trên Windows/Android
                    showCheckoutDialog = false
                    dispatchPrintNonBlocking(receiptSnap, chosenFormat, safeCopies)
                    return@DialogTinhTienBanHangDon
                }

                isSavingInvoice = true
                scope.launch {
                    voiceMutex.withLock {
                        val res = try {
                            commitInvoiceToDatabase(paymentMethod, paidCash)
                        } finally {
                            isSavingInvoice = false
                        }
                        res.onSuccess {
                            val savedCode = soHoaDon.ifBlank { "0001" }
                            val savedTotal = totalAmount
                            ShopPreferences.savePrintCopiesThuTien(safeCopies)
                            if (safeCopies > 0) {
                                ShopPreferences.saveInvoicePaperFormat(chosenFormat, markChosenOnce = true)
                            }
                            val receiptSnap = if (safeCopies > 0) {
                                buildCurrentReceiptData(
                                    daThu = true,
                                    methodCode = paymentMethod,
                                    paperFormat = chosenFormat,
                                    tienKhachDua = paidCash
                                )
                            } else null

                            // Giữ hóa đơn vừa Tính Tiền hiển thị trên màn hình ở trạng thái ĐÃ TÍNH TIỀN (savedHdonId > 0L, nút trên thành "In lại");
                            // ngay khi người dùng ra lệnh giọng nói thêm món mới hoặc bấm Làm mới, hệ thống tự động khởi tạo hóa đơn mới không cộng dồn!
                            showCheckoutDialog = false
                            lastVoiceRowUid = null
                            persistDraftNow()

                            if (receiptSnap != null && safeCopies > 0) {
                                dispatchPrintNonBlocking(receiptSnap, chosenFormat, safeCopies)
                            } else {
                                onShowFlash(
                                    "ĐÃ TÍNH TIỀN HĐ #$savedCode",
                                    "Đã ghi nhận ${formatMoney(savedTotal)} (không in phiếu) • Đọc món tiếp theo sẽ tự tạo hóa đơn mới!"
                                )
                            }
                        }.onFailure { err ->
                            onShowFlash("CHƯA THỂ TÍNH TIỀN", err.message ?: "Không thể lưu hóa đơn!")
                        }
                    }
                }
            }
        )
    }

    // =========================================================================
    // HỘP THOẠI TỔNG HỢP DOANH THU, MẶT HÀNG ĐÃ BÁN & LỊCH SỬ HÓA ĐƠN
    // =========================================================================
    if (showTongHopDialog) {
        DialogTongHopBanHangDon(
            repository = repository,
            storeName = storeName,
            storeAddress = storeAddress,
            storePhone = storePhone,
            logoPath = logoPath,
            onLoadInvoiceOntoSheet = { inv, meta ->
                soHoaDon = meta?.soHoaDon?.ifBlank { inv.idHdon.toString().padStart(4, '0') }
                    ?: inv.idHdon.toString().padStart(4, '0')
                ngayHoaDon = meta?.ngayHoaDon?.ifBlank { inv.ngayDat.ifBlank { currentDateFormatted() } }
                    ?: inv.ngayDat.ifBlank { currentDateFormatted() }
                tenKhach = meta?.tenKhach?.ifBlank { inv.tenKhach } ?: inv.tenKhach
                sdtKhach = meta?.sdtKhach.orEmpty()
                diaChiKhach = meta?.diaChiKhach.orEmpty()
                savedHdonId = inv.idHdon
                val loadedRows = inv.items.filter { !it.isKhuyenMaiLine }.map { item ->
                    InvoiceFormRowState(
                        uid = nextRowUid(),
                        idFood = item.idFood,
                        tenHang = item.tenFood,
                        dvt = item.dviTinh,
                        soLuongStr = formatInvoiceQty(item.soLuong),
                        donGiaDigits = if (item.donGia > 0L) item.donGia.toString() else ""
                    )
                }
                rows = ensureTrailingRows(loadedRows)
                showTongHopDialog = false
                onShowFlash("ĐÃ NẠP HÓA ĐƠN #$soHoaDon", "Bạn có thể xem chi tiết hoặc bấm In lại.")
            },
            onReprintReceipt = { rec ->
                showTongHopDialog = false
                dispatchPrintNonBlocking(rec, ShopPreferences.invoicePaperFormat, ShopPreferences.printCopiesThuTien.coerceAtLeast(1))
            },
            onShareReceiptImage = { rec ->
                scope.launch {
                    PosPrinterService.shareReceiptAsImage(rec).onSuccess { msg ->
                        onShowFlash("📤 CHIA SẺ HÓA ĐƠN", msg)
                    }.onFailure { err ->
                        onShowFlash("⚠ CHƯA THỂ CHIA SẺ", err.message ?: "Không tạo được ảnh hóa đơn!")
                    }
                }
            },
            onDismiss = { showTongHopDialog = false }
        )
    }

    if (showLogoEditorDialog) {
        com.kitsoft.quanlysan.ui.components.LogoEditorAndPresetDialog(
            currentLogoPath = logoPath,
            storeNamePreview = storeName,
            onDismiss = { showLogoEditorDialog = false },
            onLogoSaved = { savedPath ->
                showLogoEditorDialog = false
                ShopPreferences.updateShopLogoPath(savedPath)
                onShowFlash("ĐÃ CẬP NHẬT LOGO", "Đã cập nhật Logo cửa hàng lên mẫu Hóa đơn bán hàng.")
            },
            onLogoRemoved = {
                ShopPreferences.updateShopLogoPath("")
                onShowFlash("ĐÃ GỠ LOGO", "Đã xóa Logo khỏi mẫu Hóa đơn bán hàng.")
            }
        )
    }

    if (pendingTamTinhPreviewReceipt != null) {
        val previewRec = pendingTamTinhPreviewReceipt!!
        val initialTamTinhCopies = if (ShopPreferences.usePrinter) ShopPreferences.printCopiesTinhTien else 0
        com.kitsoft.quanlysan.ui.components.DialogInPhieuPos58(
            receipt = previewRec,
            initialCopies = initialTamTinhCopies,
            isTamTinhConfirmMode = true,
            hostAutoPrintsOnConfirm = false,
            onConfirmTamTinh = { _, _ ->
                daTamTinh = true
                onShowFlash(
                    "ĐÃ TẠM TÍNH • ${formatMoney(totalAmount)}",
                    "Bước 1 hoàn tất (${billableRows.size} mặt hàng) • Bấm 'Thu tiền' (Bước 2) để xác nhận số tiền cần thu."
                )
                Result.success(previewRec)
            },
            onDismissRequest = {
                pendingTamTinhPreviewReceipt = null
            }
        )
    }

    if (showProUpgradeDialog) {
        com.kitsoft.quanlysan.ui.components.ProRegistrationDialog(
            isQuotaReachedPrompt = !LicenseManager.currentStatus.canCreateNewInvoiceToday,
            defaultStoreName = storeName,
            defaultPhone = storePhone,
            onDismiss = { showProUpgradeDialog = false },
            onShowFlash = onShowFlash
        )
    }

    if (pendingBtPickerReceipt != null) {
        DialogChonMayInBluetooth(
            paperFormat = pendingBtPickerFormat,
            pendingReceipt = pendingBtPickerReceipt,
            copies = pendingBtPickerCopies,
            initialErrorMessage = pendingBtPickerError,
            onDismiss = {
                pendingBtPickerReceipt = null
                pendingBtPickerError = null
            },
            onPrintCompleted = { msg ->
                onShowFlash("🖨️ ${pendingBtPickerFormat.badgeLabel.uppercase()}", msg)
            }
        )
    }
}

// =============================================================================
// CÁC THÀNH PHẦN GIAO DIỆN TRÊN TỜ GIẤY HÓA ĐƠN & THANH CÔNG CỤ
// =============================================================================

@Composable
private fun ToolbarActionButton(
    text: String,
    containerColor: Color,
    compact: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color.White
        ),
        shape = RoundedCornerShape(7.dp),
        contentPadding = PaddingValues(
            horizontal = if (compact) 10.dp else 13.dp,
            vertical = if (compact) 7.dp else 9.dp
        ),
        modifier = Modifier.height(if (compact) 36.dp else 40.dp)
    ) {
        Text(
            text = text,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FloatingVoiceMicButton(
    isListening: Boolean,
    partialTranscript: String = "",
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = if (isListening) RoundedCornerShape(28.dp) else CircleShape,
        color = if (isListening) PosColors.Rose else BtnPrintBlue,
        shadowElevation = 6.dp,
        border = BorderStroke(
            width = 1.5.dp,
            color = Color.White.copy(alpha = 0.85f)
        ),
        modifier = modifier.focusProperties { canFocus = false }
    ) {
        if (isListening) {
            val liveLabel = partialTranscript.trim().let { p ->
                if (p.isNotEmpty()) "\"$p...\"" else "Đang nghe"
            }
            Row(
                modifier = Modifier
                    .height(52.dp)
                    .widthIn(max = 260.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = "Dừng Micro",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = liveLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Box(
                modifier = Modifier.size(54.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Micro giọng nói",
                    tint = Color.White,
                    modifier = Modifier.size(25.dp)
                )
            }
        }
    }
}

@Composable
private fun PaperCleanInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    textStyle: TextStyle,
    placeholderColor: Color = PaperPlaceholder,
    keyboardType: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = textStyle.copy(color = placeholderColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = textStyle,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            cursorBrush = SolidColor(BtnPrintBlue),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PaperDottedField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    textAlign: TextAlign = TextAlign.Start,
    keyboardType: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .drawBehind {
                val y = size.height - 1.dp.toPx()
                drawLine(
                    color = Color(0xFF94A3B8),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.5f, 3.5f), 0f)
                )
            }
            .padding(bottom = 3.dp, start = 3.dp, end = 3.dp),
        contentAlignment = when (textAlign) {
            TextAlign.Center -> Alignment.Center
            TextAlign.End -> Alignment.CenterEnd
            else -> Alignment.CenterStart
        }
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                fontSize = 13.sp,
                color = PaperPlaceholder,
                textAlign = textAlign,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            textStyle = TextStyle(
                fontSize = 13.sp,
                color = PaperInk,
                textAlign = textAlign,
                fontWeight = FontWeight.Medium
            ),
            cursorBrush = SolidColor(BtnPrintBlue),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun RowScope.InvoiceHeaderCell(
    title: String,
    width: Dp? = null,
    weight: Float? = null,
    compact: Boolean = false,
    showRightBorder: Boolean
) {
    val baseMod = when {
        weight != null -> Modifier.weight(weight)
        width != null -> Modifier.width(width)
        else -> Modifier
    }
    Box(
        modifier = baseMod
            .fillMaxHeight()
            .padding(horizontal = if (compact) 2.dp else 4.dp, vertical = if (compact) 7.dp else 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            fontSize = if (compact) 11.5.sp else 12.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = PaperInk,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
    if (showRightBorder) {
        TableVerticalLine()
    }
}

@Composable
private fun TableVerticalLine() {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(0.8.dp)
            .background(PaperGridBorder)
    )
}

@Composable
private fun InvoiceVoiceFirstTimeGuideCard(
    showGuide: Boolean,
    errorMessage: String?,
    onDismissGuideForever: () -> Unit
) {
    PosCard(
        containerColor = PaperWhite,
        borderColor = if (!errorMessage.isNullOrBlank()) PosColors.Rose.copy(alpha = 0.55f) else BtnPrintBlue.copy(alpha = 0.38f),
        borderWidth = 1.dp,
        elevation = 2.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = "⚠️ $errorMessage",
                    fontSize = 12.sp,
                    color = PosColors.Rose,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (showGuide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "🎙️ Hướng dẫn đọc ghi âm món",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = BtnPrintBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismissGuideForever,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Đóng hướng dẫn",
                            tint = PaperSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Text(
                    text = "• Đọc món & giá: \"2 ly cà phê sữa 25 nghìn, 1 trà đào 30k\" hoặc \"5 bao xi măng 95 nghìn\"",
                    fontSize = 12.sp,
                    color = PaperInk
                )
                Text(
                    text = "• Sửa / Điền khách: \"bớt 1 trà đào\", \"khách hàng Anh Minh\", \"tính tiền\"",
                    fontSize = 12.sp,
                    color = PaperSecondary
                )
            }
        }
    }
}

// =============================================================================
// HỘP THOẠI TÍNH TIỀN GỌN GÀNG (TÍCH CHỌN IN HÓA ĐƠN & NHỚ KHỔ GIẤY LẦN ĐẦU)
// =============================================================================

@Composable
private fun DialogTinhTienBanHangDon(
    soHoaDon: String,
    itemCount: Int,
    tenKhach: String,
    totalAmount: Long,
    alreadySaved: Boolean,
    isProcessing: Boolean,
    paymentMethod: String,
    onPaymentMethodChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onShareBillImage: (tienKhachDua: Long) -> Unit,
    onConfirmCheckout: (copies: Int, chosenFormat: InvoicePaperFormat, tienKhachDua: Long) -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(320.dp)

    var selectedCopies by remember(alreadySaved) {
        mutableStateOf(
            if (alreadySaved) ShopPreferences.printCopiesThuTien.coerceAtLeast(1)
            else if (ShopPreferences.usePrinter) ShopPreferences.printCopiesThuTien
            else 0
        )
    }
    var selectedPaperFormat by remember { mutableStateOf(ShopPreferences.invoicePaperFormat) }

    Dialog(
        onDismissRequest = { if (!isProcessing) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = PosDialogSize.COMPACT.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .heightIn(max = maxDialogHeight)
                .dismissKeyboardOnUnhandledTap(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                var isAmountConfirmed by remember(totalAmount, alreadySaved) { mutableStateOf(alreadySaved) }
                var khachDuaStr by remember(soHoaDon, alreadySaved) { mutableStateOf("") }
                val khachDua = khachDuaStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
                val validPaidCash = if (paymentMethod == "TIEN_MAT" && khachDua >= totalAmount && khachDua > 0L) khachDua else 0L

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (alreadySaved) "In lại Hóa đơn" else "Bước 2: Xác nhận Thu tiền",
                        fontSize = 17.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { if (!isProcessing) onDismiss() },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                // Tóm tắt tổng thanh toán
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PosColors.EmeraldBg.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = buildString {
                                append("Số HĐ: $soHoaDon • $itemCount mặt hàng")
                                if (tenKhach.isNotBlank()) append(" • $tenKhach")
                            },
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatMoney(totalAmount),
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Black,
                            color = PosColors.EmeraldDark,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Hình thức thanh toán (chỉ hiện khi chưa chốt doanh thu)
                if (!alreadySaved) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        InvoiceOptionChip(
                            label = "💵 Tiền mặt",
                            selected = paymentMethod == "TIEN_MAT",
                            onClick = { onPaymentMethodChange("TIEN_MAT") },
                            modifier = Modifier.weight(1f)
                        )
                        InvoiceOptionChip(
                            label = "🏦 Chuyển khoản",
                            selected = paymentMethod == "CHUYEN_KHOAN",
                            onClick = { onPaymentMethodChange("CHUYEN_KHOAN") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (paymentMethod == "TIEN_MAT" && totalAmount > 0L) {
                        com.kitsoft.quanlysan.ui.components.CashTenderPanel(
                            amountDue = totalAmount,
                            khachDuaRaw = khachDuaStr,
                            onKhachDuaChange = { khachDuaStr = it }
                        )
                    }
                }

                // Cấu hình số lượng phiếu in (0 = Không in) + chọn khổ giấy trước khi bấm in
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                    border = BorderStroke(
                        1.dp,
                        if (selectedCopies > 0) BtnPrintBlue.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Print,
                                    contentDescription = null,
                                    tint = if (selectedCopies > 0) BtnPrintBlue else PosColors.Slate,
                                    modifier = Modifier.padding(end = 8.dp).size(19.dp)
                                )
                                Text(
                                    text = "Số phiếu in:",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            val minCopies = if (alreadySaved) 1 else 0
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    onClick = {
                                        if (selectedCopies > minCopies) {
                                            selectedCopies -= 1
                                            if (!alreadySaved) ShopPreferences.savePrintCopiesThuTien(selectedCopies)
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("−", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selectedCopies > 0) BtnPrintBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (selectedCopies > 0) BtnPrintBlue else MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = if (selectedCopies <= 0) "0 (Không in)" else "$selectedCopies phiếu",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (selectedCopies > 0) BtnPrintBlue else PosColors.TextSecondary,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    onClick = {
                                        if (selectedCopies < 5) {
                                            selectedCopies += 1
                                            if (!alreadySaved) ShopPreferences.savePrintCopiesThuTien(selectedCopies)
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("+", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = selectedCopies > 0) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    InvoicePaperFormat.entries.forEach { fmt ->
                                        InvoiceOptionChip(
                                            label = fmt.shortLabel,
                                            selected = selectedPaperFormat == fmt,
                                            onClick = {
                                                selectedPaperFormat = fmt
                                                ShopPreferences.saveInvoicePaperFormat(fmt, markChosenOnce = true)
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                Text(
                                    text = selectedPaperFormat.fullTitle,
                                    fontSize = 11.sp,
                                    color = PosColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Bước 2: Dấu check xác nhận đúng số tiền cần thu (bắt buộc trước khi Thu tiền)
                val isCashShort = !alreadySaved && paymentMethod == "TIEN_MAT" && khachDua > 0L && khachDua < totalAmount
                if (!alreadySaved) {
                    Surface(
                        onClick = { if (!isCashShort) isAmountConfirmed = !isAmountConfirmed },
                        shape = RoundedCornerShape(11.dp),
                        color = when {
                            isCashShort -> PosColors.RoseBg
                            isAmountConfirmed -> PosColors.CrimsonLight
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)
                        },
                        border = BorderStroke(1.3.dp, when {
                            isCashShort -> PosColors.Rose
                            isAmountConfirmed -> PosColors.Crimson
                            else -> PosColors.Amber.copy(alpha = 0.6f)
                        }),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = isAmountConfirmed && !isCashShort,
                                enabled = !isCashShort,
                                onCheckedChange = { if (!isCashShort) isAmountConfirmed = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = PosColors.Crimson,
                                    uncheckedColor = PosColors.Slate
                                )
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Xác nhận thu đủ ${formatMoney(totalAmount)}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = when {
                                        isCashShort -> PosColors.Rose
                                        isAmountConfirmed -> PosColors.Crimson
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = if (isCashShort) {
                                        "Tiền khách đưa chưa đủ (còn thiếu ${formatMoney(totalAmount - khachDua)})!"
                                    } else {
                                        "Tích dấu check xác nhận số tiền cần thu để mở khóa Thu tiền"
                                    },
                                    fontSize = 11.sp,
                                    color = if (isCashShort) PosColors.Rose else if (isAmountConfirmed) PosColors.Crimson else PosColors.TextMuted
                                )
                            }
                        }
                    }
                }

                // Nút chia sẻ ảnh Bill qua mạng xã hội (Zalo, Messenger, Facebook...)
                OutlinedButton(
                    onClick = { onShareBillImage(validPaidCash) },
                    enabled = !isProcessing && (alreadySaved || (isAmountConfirmed && !isCashShort)),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.2.dp, BtnPrintBlue),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BtnPrintBlue),
                    modifier = Modifier.fillMaxWidth().height(42.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (alreadySaved) "Chia sẻ ảnh Hóa đơn" else "Thu tiền & Chia sẻ ảnh Hóa đơn",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Nút Hủy & Nút chính "Thu tiền"
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isProcessing,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(0.95f).height(46.dp)
                    ) {
                        Text("Hủy", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { onConfirmCheckout(selectedCopies, selectedPaperFormat, validPaidCash) },
                        enabled = !isProcessing && (alreadySaved || (isAmountConfirmed && !isCashShort)),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (alreadySaved) BtnSaveTeal else PosColors.Crimson
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.5f).height(46.dp)
                    ) {
                        if (isProcessing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (selectedCopies > 0) Icons.Default.Print else Icons.Default.Payments,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    alreadySaved && selectedCopies > 1 -> "In $selectedCopies phiếu (${selectedPaperFormat.shortLabel})"
                                    alreadySaved -> "In ${selectedPaperFormat.badgeLabel}"
                                    !isAmountConfirmed -> "Tích xác nhận số tiền"
                                    selectedCopies > 1 -> "Thu tiền & In ${selectedCopies}p (${selectedPaperFormat.shortLabel})"
                                    selectedCopies == 1 -> "Thu tiền & In (${selectedPaperFormat.shortLabel})"
                                    else -> "Thu tiền ${formatMoney(totalAmount)}"
                                },
                                fontSize = 13.5.sp,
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

// =============================================================================
// HỘP THOẠI TỔNG HỢP BÁN HÀNG ĐƠN (DOANH THU, LỊCH SỬ HÓA ĐƠN & TỔNG HỢP MẶT HÀNG)
// =============================================================================

@Composable
private fun DialogTongHopBanHangDon(
    repository: SanRepository,
    storeName: String,
    storeAddress: String,
    storePhone: String,
    logoPath: String,
    onLoadInvoiceOntoSheet: (PaidInvoiceReportRow, SavedInvoiceExtraMeta?) -> Unit,
    onReprintReceipt: (ReceiptData) -> Unit,
    onShareReceiptImage: (ReceiptData) -> Unit,
    onDismiss: () -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)

    var rangeIdx by remember { mutableStateOf(0) } // 0: Hôm nay, 1: 7 ngày, 2: 30 ngày, 3: Tất cả
    var subTab by remember { mutableStateOf(0) }   // 0: Danh sách Hóa đơn, 1: Tổng hợp Mặt hàng, 2: Theo dõi in
    var report by remember { mutableStateOf(DoanhThuKhuyenMaiReport()) }
    var printLogs by remember { mutableStateOf<List<HoaDonPrintLogRow>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val metaByHdon = remember(report.danhSachHoaDon) {
        loadSavedInvoiceMetaList().associateBy { it.idHdon }
    }

    fun computeRange(idx: Int): Pair<Long, Long> {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val from = when (idx) {
            0 -> today.atStartOfDayIn(tz).toEpochMilliseconds()
            1 -> today.minus(DatePeriod(days = 6)).atStartOfDayIn(tz).toEpochMilliseconds()
            2 -> today.minus(DatePeriod(days = 29)).atStartOfDayIn(tz).toEpochMilliseconds()
            else -> 0L
        }
        return from to Long.MAX_VALUE
    }

    LaunchedEffect(rangeIdx) {
        isLoading = true
        val (fromMs, toMs) = computeRange(rangeIdx)
        repository.getDoanhThuVaKhuyenMaiReport(fromMs, toMs).onSuccess { rep ->
            report = rep
        }
        repository.getLichSuInHoaDon(idHdon = 0L, fromEpochMs = fromMs, toEpochMs = toMs, limit = 300).onSuccess { logs ->
            printLogs = logs
        }
        isLoading = false
    }

    val productSummaries = remember(report.danhSachHoaDon) {
        val grouped = linkedMapOf<String, AggregatedProductSummaryRow>()
        for (inv in report.danhSachHoaDon) {
            for (it in inv.items) {
                if (it.isKhuyenMaiLine) continue
                val key = "${it.tenFood.trim().lowercase()}|${it.dviTinh.trim().lowercase()}"
                val prev = grouped[key]
                if (prev == null) {
                    grouped[key] = AggregatedProductSummaryRow(
                        tenHang = it.tenFood.ifBlank { "Hàng hóa" },
                        dvt = it.dviTinh,
                        tongSoLuong = it.soLuong,
                        soLanBan = 1,
                        tongThanhTien = it.thanhTien
                    )
                } else {
                    grouped[key] = prev.copy(
                        tongSoLuong = prev.tongSoLuong + it.soLuong,
                        soLanBan = prev.soLanBan + 1,
                        tongThanhTien = prev.tongThanhTien + it.thanhTien
                    )
                }
            }
        }
        grouped.values.sortedByDescending { it.tongThanhTien }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = PosDialogSize.WIDE.desktopMaxWidth)
                .fillMaxWidth(0.95f)
                .heightIn(max = maxDialogHeight)
                .dismissKeyboardOnUnhandledTap(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header cố định
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "📊 Tổng hợp Hóa đơn & Hàng bán",
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Bộ lọc thời gian
                    Row(
                        modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val ranges = listOf("Hôm nay", "7 ngày", "30 ngày", "Tất cả")
                        ranges.forEachIndexed { idx, label ->
                            FilterPill(
                                label = label,
                                selected = rangeIdx == idx,
                                onClick = { rangeIdx = idx }
                            )
                        }
                    }

                    // Thẻ KPI tổng hợp doanh thu
                    if (windowInfo.isCompactScreen) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryMetricBox(
                                label = "Tổng doanh thu (${report.soHoaDonDaThu} HĐ)",
                                value = formatMoney(report.tongDoanhThuThucThu),
                                accent = PosColors.EmeraldDark,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                SummaryMetricBox(
                                    label = "💵 Tiền mặt",
                                    value = formatMoney(report.tienMatThucThu),
                                    accent = BtnSaveTeal,
                                    modifier = Modifier.weight(1f)
                                )
                                SummaryMetricBox(
                                    label = "🏦 Chuyển khoản",
                                    value = formatMoney(report.chuyenKhoanThucThu),
                                    accent = BtnPrintBlue,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            SummaryMetricBox(
                                label = "Tổng doanh thu (${report.soHoaDonDaThu} HĐ)",
                                value = formatMoney(report.tongDoanhThuThucThu),
                                accent = PosColors.EmeraldDark,
                                modifier = Modifier.weight(1.25f)
                            )
                            SummaryMetricBox(
                                label = "💵 Tiền mặt",
                                value = formatMoney(report.tienMatThucThu),
                                accent = BtnSaveTeal,
                                modifier = Modifier.weight(1f)
                            )
                            SummaryMetricBox(
                                label = "🏦 Chuyển khoản",
                                value = formatMoney(report.chuyenKhoanThucThu),
                                accent = BtnPrintBlue,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Chuyển chế độ xem: Theo Hóa đơn vs Tổng hợp theo Hàng hóa vs Theo dõi in
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        InvoiceOptionChip(
                            label = "🧾 Hóa đơn (${report.danhSachHoaDon.size})",
                            selected = subTab == 0,
                            onClick = { subTab = 0 },
                            modifier = Modifier.weight(1f)
                        )
                        InvoiceOptionChip(
                            label = "📦 Mặt hàng (${productSummaries.size})",
                            selected = subTab == 1,
                            onClick = { subTab = 1 },
                            modifier = Modifier.weight(1f)
                        )
                        InvoiceOptionChip(
                            label = "🖨️ Theo dõi in (${printLogs.size})",
                            selected = subTab == 2,
                            onClick = { subTab = 2 },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (isLoading) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    } else if (subTab == 2) {
                        HoaDonPrintTrackingTableCard(printLogs = printLogs)
                    } else if (subTab == 0) {
                        if (report.danhSachHoaDon.isEmpty()) {
                            EmptySummaryPlaceholder("Chưa có hóa đơn nào được lưu trong khoảng thời gian này.")
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                report.danhSachHoaDon.forEach { inv ->
                                    val meta = metaByHdon[inv.idHdon]
                                    val displayCode = meta?.soHoaDon?.ifBlank { inv.idHdon.toString().padStart(4, '0') }
                                        ?: inv.idHdon.toString().padStart(4, '0')
                                    val displayCustomer = meta?.tenKhach?.ifBlank { inv.tenKhach }
                                        ?: inv.tenKhach.ifBlank { "Khách lẻ" }
                                    val regularItems = inv.items.filter { !it.isKhuyenMaiLine }

                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "HĐ #$displayCode • $displayCustomer",
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = formatMoney(inv.tongTien),
                                                    fontSize = 14.5.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = PosColors.EmeraldDark,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }

                                            Text(
                                                text = buildString {
                                                    append("${inv.ngayDat} ${inv.gioKetThuc}".trim())
                                                    append(" • ${regularItems.size} mặt hàng")
                                                    append(" • ")
                                                    append(if (inv.hinhThucTt == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt")
                                                    if (inv.nguoiThuTien.isNotBlank()) append(" • NV: ${inv.nguoiThuTien}")
                                                    if (inv.soLanIn > 0) append(" • 🖨️ ${inv.soLanIn} lần (${inv.lanInCuoiLuc})")
                                                },
                                                fontSize = 11.5.sp,
                                                color = PosColors.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            fun buildHistoryReceipt(): ReceiptData {
                                                val fmt = ShopPreferences.invoicePaperFormat
                                                return ReceiptData(
                                                    tieuDe = "HÓA ĐƠN BÁN HÀNG",
                                                    tenQuan = storeName.trim().ifBlank { ShopPreferences.shopName.ifBlank { "CỬA HÀNG" } },
                                                    diaChi = storeAddress.trim(),
                                                    sdtHotline = storePhone.trim(),
                                                    tenSan = "HĐ $displayCode",
                                                    tenKhach = displayCustomer,
                                                    sdtKhach = meta?.sdtKhach.orEmpty(),
                                                    diaChiKhach = meta?.diaChiKhach.orEmpty(),
                                                    idHdon = inv.idHdon,
                                                    soHoaDonText = displayCode,
                                                    ngayIn = meta?.ngayHoaDon?.ifBlank { inv.ngayDat } ?: inv.ngayDat,
                                                    items = regularItems.map { item ->
                                                        ReceiptItem(
                                                            tenFood = item.tenFood,
                                                            dviTinh = item.dviTinh,
                                                            soLuong = item.soLuong.roundToInt().coerceAtLeast(1),
                                                            donGia = item.donGia,
                                                            thanhTien = item.thanhTien,
                                                            soLuongDisplay = formatInvoiceQty(item.soLuong)
                                                        )
                                                    },
                                                    tongTienMon = inv.tongTien,
                                                    tongCong = inv.tongTien,
                                                    soTienBangChu = docSoTienBangChu(inv.tongTien),
                                                    daThuTien = true,
                                                    hinhThucThanhToan = if (inv.hinhThucTt == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt",
                                                    thuNgan = inv.nguoiThuTien,
                                                    logoPath = logoPath,
                                                    isTabularInvoiceLayout = ShopPreferences.isTabularLayoutPreferred(),
                                                    paperFormatCode = fmt.code
                                                )
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                OutlinedButton(
                                                    onClick = { onLoadInvoiceOntoSheet(inv, meta) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                    modifier = Modifier.height(34.dp)
                                                ) {
                                                    Text("📄 Xem", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                }
                                                OutlinedButton(
                                                    onClick = { onReprintReceipt(buildHistoryReceipt()) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                    modifier = Modifier.height(34.dp)
                                                ) {
                                                    Text("🖨️ In (${ShopPreferences.invoicePaperFormat.shortLabel})", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                }
                                                OutlinedButton(
                                                    onClick = { onShareReceiptImage(buildHistoryReceipt()) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    border = BorderStroke(1.dp, BtnPrintBlue),
                                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BtnPrintBlue),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                    modifier = Modifier.height(34.dp)
                                                ) {
                                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Gửi ảnh", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        if (productSummaries.isEmpty()) {
                            EmptySummaryPlaceholder("Chưa có dữ liệu hàng hóa bán ra trong khoảng thời gian này.")
                        } else {
                            val isSummaryCompact = windowInfo.isCompactScreen
                            val sumSttWidth = if (isSummaryCompact) 26.dp else 34.dp
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                        .padding(horizontal = if (isSummaryCompact) 8.dp else 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(if (isSummaryCompact) "TT" else "STT", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.width(sumSttWidth))
                                    Text(if (isSummaryCompact) "Tên hàng" else "Tên hàng hóa / Dịch vụ", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.25f))
                                    Text("Tổng SL", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.weight(0.58f))
                                    Text("Thành tiền", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.weight(0.85f))
                                }
                                productSummaries.forEachIndexed { i, p ->
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = if (isSummaryCompact) 8.dp else 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${i + 1}", fontSize = 12.sp, color = PosColors.TextMuted, maxLines = 1, softWrap = false, modifier = Modifier.width(sumSttWidth))
                                        Column(modifier = Modifier.weight(1.25f).padding(end = 4.dp)) {
                                            Text(p.tenHang, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = "${p.soLanBan} lượt bán" + if (p.dvt.isNotBlank()) " • ${p.dvt}" else "",
                                                fontSize = 11.sp,
                                                color = PosColors.TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = "${formatInvoiceQty(p.tongSoLuong)} ${p.dvt}".trim(),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.End,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(0.58f)
                                        )
                                        Text(
                                            text = formatMoney(p.tongThanhTien),
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PosColors.EmeraldDark,
                                            textAlign = TextAlign.End,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(0.85f)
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

@Composable
private fun InvoiceOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(38.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SummaryMetricBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 11.5.sp, color = PosColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Black, color = accent, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun EmptySummaryPlaceholder(message: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            fontSize = 13.sp,
            color = PosColors.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(24.dp)
        )
    }
}

// =============================================================================
// TIỆN ÍCH ĐỊNH DẠNG & BỘ PHÂN TÍCH GIỌNG NÓI CHUYÊN DỤNG CHO BẢNG HÓA ĐƠN
// =============================================================================

private fun loadSavedInvoiceMetaList(): List<SavedInvoiceExtraMeta> {
    val raw = KitStorage.getString(KEY_BHD_META_HISTORY_V1, "").trim()
    if (raw.isBlank()) return emptyList()
    return runCatching {
        bhdJson.decodeFromString(ListSerializer(SavedInvoiceExtraMeta.serializer()), raw)
    }.getOrElse {
        AppDiagnosticLogger.warn("BAN_HANG_DON_META", "Không đọc được lịch sử meta hóa đơn: ${it.message}")
        emptyList()
    }
}

private fun formatInvoiceQty(q: Double): String {
    if (q <= 0.0) return ""
    val asLong = q.roundToLong()
    return if (kotlin.math.abs(q - asLong.toDouble()) < 1e-4) {
        asLong.toString()
    } else {
        val rounded2 = (q * 100.0).roundToLong() / 100.0
        rounded2.toString().trimEnd('0').trimEnd('.')
    }
}

private fun titleCaseWords(input: String): String {
    return input.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ") { w ->
        w.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
    }
}

private fun convertSpokenDigits(raw: String): String {
    val map = mapOf(
        "khong" to "0", "mot" to "1", "hai" to "2", "ba" to "3", "bon" to "4", "tu" to "4",
        "nam" to "5", "sau" to "6", "bay" to "7", "tam" to "8", "chin" to "9"
    )
    val sb = StringBuilder()
    raw.trim().split(Regex("\\s+")).forEach { tok ->
        val norm = tok.removeVietnameseAccents().lowercase()
        val mapped = map[norm]
        if (mapped != null) {
            sb.append(mapped)
        } else {
            tok.filter { it.isDigit() || it == '+' }.forEach { sb.append(it) }
        }
    }
    return sb.toString()
}

private data class SpokenInvoiceLineItem(
    val idFood: Long,
    val tenHang: String,
    val dvt: String,
    val soLuong: Double,
    val catalogPrice: Long,
    val spokenPrice: Long?,
    val isRemove: Boolean
)

private data class SpokenInvoiceParseBundle(
    val items: List<SpokenInvoiceLineItem>,
    val repeatLastQty: Int = 0
)

/**
 * Tách thông minh câu đọc Hóa đơn có thể kèm đơn giá Tiếng Việt:
 *  - VD: "5 bao xi măng giá 95 nghìn, 2 cuộn băng keo 15k"
 *  - VD: "1 máy bơm 1 triệu 250 nghìn và 3 bóng đèn led 45 ngàn"
 *  - VD: "2 ly cà phê sữa đá, 3 chai nước suối" (tự lấy đơn giá từ danh mục nếu không đọc giá)
 */
private fun parseSpokenInvoiceItems(
    transcript: String,
    catalog: List<D_FOOD_MON>
): SpokenInvoiceParseBundle {
    // 1. Tự động chèn dấu ngắt mệnh đề ngay sau cụm tiền tệ nếu người nói đọc liền nhiều món kèm giá
    //    (VD: "5 bao xi măng 95 nghìn 2 cuộn băng keo 15 nghìn")
    val preSegmented = insertClauseBreakAfterMoneyUnit(transcript)

    val rawSegments = preSegmented
        .split(Regex("[,;\\n]+|\\s+(?:và|với|kèm|rồi|va|voi|kem|roi)\\s+", RegexOption.IGNORE_CASE))
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val results = mutableListOf<SpokenInvoiceLineItem>()
    var detectedRepeat = 0

    for (seg in rawSegments) {
        val (itemPart, extractedPrice) = splitTrailingSpokenPrice(seg)
        val cleanItemPhrase = itemPart.trim()
        if (cleanItemPhrase.isEmpty()) continue

        val parsed = PosVoiceOrderParser.parse(cleanItemPhrase, catalog)
        if (parsed.repeatLastQuantity > 0 && parsed.matchedItems.isEmpty() && parsed.unmatchedPhrases.isEmpty()) {
            detectedRepeat += parsed.repeatLastQuantity
            continue
        }

        for (m in parsed.matchedItems) {
            results += SpokenInvoiceLineItem(
                idFood = m.mon.idFood,
                tenHang = m.mon.tenFood,
                dvt = m.mon.dviTinh,
                soLuong = m.quantity.toDouble(),
                catalogPrice = m.mon.donGia,
                spokenPrice = if (m.isRemove) null else extractedPrice,
                isRemove = m.isRemove
            )
        }

        for (u in parsed.unmatchedPhrases) {
            results += SpokenInvoiceLineItem(
                idFood = 0L,
                tenHang = u.rawPhrase,
                dvt = u.suggestedUnit,
                soLuong = u.suggestedQuantity.toDouble(),
                catalogPrice = 0L,
                spokenPrice = if (u.isRemove) null else extractedPrice,
                isRemove = u.isRemove
            )
        }
    }

    return SpokenInvoiceParseBundle(items = results, repeatLastQty = detectedRepeat)
}

private val MONEY_UNIT_NORMS = setOf("nghin", "ngan", "k", "trieu", "cu", "dong", "vnd")

private fun insertClauseBreakAfterMoneyUnit(raw: String): String {
    // Chuẩn hóa số dính liền chữ "95k" -> "95 k", "120nghin" -> "120 nghin"
    val spaced = raw.replace(Regex("(\\d+(?:[.,]\\d+)?)(k|K|nghìn|ngàn|nghin|ngan|triệu|trieu|đồng|dong)\\b"), "$1 $2")
    val words = spaced.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.size < 4) return spaced

    val out = StringBuilder()
    var i = 0
    while (i < words.size) {
        val w = words[i]
        val norm = w.trim('.', ',', ';').removeVietnameseAccents().lowercase()
        out.append(w)

        val nextNorm = words.getOrNull(i + 1)?.trim('.', ',', ';')?.removeVietnameseAccents()?.lowercase().orEmpty()
        val afterNextNorm = words.getOrNull(i + 2)?.trim('.', ',', ';')?.removeVietnameseAccents()?.lowercase().orEmpty()

        val isEndOfThousandOrDong = norm in setOf("nghin", "ngan", "k", "dong", "vnd") && nextNorm != "ruoi" && nextNorm !in setOf("dong", "vnd")
        val isMillionWithNoSubPart = norm in setOf("trieu", "cu") &&
            nextNorm.isNotEmpty() &&
            nextNorm != "ruoi" &&
            parseSmallVietnameseNumberToken(nextNorm) == null &&
            nextNorm.toDoubleOrNull() == null
        val isRuoiAfterMoney = norm == "ruoi" &&
            i >= 1 &&
            words[i - 1].trim('.', ',', ';').removeVietnameseAccents().lowercase() in setOf("nghin", "ngan", "k", "trieu", "cu", "tram")

        if ((isEndOfThousandOrDong || isMillionWithNoSubPart || isRuoiAfterMoney) && i < words.lastIndex) {
            // Tránh ngắt nếu từ kế tiếp là "đồng" (VD: "95 nghìn đồng")
            if (nextNorm !in setOf("dong", "vnd") && !(norm in setOf("trieu", "cu") && afterNextNorm in setOf("nghin", "ngan", "tram"))) {
                out.append(" , ")
            } else {
                out.append(' ')
            }
        } else if (i < words.lastIndex) {
            out.append(' ')
        }
        i++
    }
    return out.toString()
}

private fun splitTrailingSpokenPrice(clause: String): Pair<String, Long?> {
    val spaced = clause
        .replace(Regex("(\\d+(?:[.,]\\d+)?)(k|K|nghìn|ngàn|nghin|ngan|triệu|trieu|đồng|dong)\\b"), "$1 $2")
        .trim()
    val rawTokens = spaced.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (rawTokens.size < 2) return clause to null
    val norms = rawTokens.map { it.trim('.', ',').removeVietnameseAccents().lowercase() }

    // TH1: Có từ khóa tường minh "giá ..." hoặc "đơn giá ..."
    for (idx in norms.indices) {
        if (norms[idx] == "gia" && idx >= 1) {
            val startKeyword = if (idx >= 2 && norms[idx - 1] == "don") idx - 1 else idx
            val priceTokens = norms.subList(idx + 1, norms.size)
            val parsed = parseVietnameseMoneyTokens(priceTokens)
            if (parsed != null && parsed > 0L && startKeyword >= 1) {
                return rawTokens.subList(0, startKeyword).joinToString(" ") to parsed
            }
        }
    }

    // TH2: Đuôi câu kết thúc bằng đơn vị tiền tệ ("95 nghìn", "15 k", "1 triệu 250 nghìn", "1 triệu rưỡi", "hai trăm ngàn")
    val hasTrailingMoneyCue = norms.last() in MONEY_UNIT_NORMS ||
        (norms.size >= 2 && norms.last() == "ruoi" && norms[norms.size - 2] in (MONEY_UNIT_NORMS + "tram"))
    if (hasTrailingMoneyCue) {
        // Dò điểm bắt đầu ngắn nhất hợp lệ của cụm số tiền ở cuối câu sao cho phần tên món phía trước vẫn còn ít nhất 1 danh từ
        for (startIdx in 1 until norms.size) {
            val candidateMoney = norms.subList(startIdx, norms.size)
            if (!isAllMoneyExpressionTokens(candidateMoney)) continue
            val parsed = parseVietnameseMoneyTokens(candidateMoney)
            if (parsed != null && parsed > 0L) {
                val leftPart = rawTokens.subList(0, startIdx).joinToString(" ")
                if (leftPart.any { it.isLetter() }) {
                    return leftPart to parsed
                }
            }
        }
    }

    // TH3: Đuôi câu là con số nguyên lớn >= 1000 (VD: "5 bao xi măng 95000" hoặc "95.000")
    val lastDigitsOnly = rawTokens.last().replace(".", "").replace(",", "")
    val rawBigNum = lastDigitsOnly.toLongOrNull()
    if (rawBigNum != null && rawBigNum >= 1_000L && rawTokens.size >= 2) {
        val leftPart = rawTokens.dropLast(1).joinToString(" ")
        if (leftPart.any { it.isLetter() }) {
            return leftPart to rawBigNum
        }
    }

    return clause to null
}

private val ALLOWED_MONEY_WORDS = setOf(
    "khong", "mot", "hai", "ba", "bon", "tu", "nam", "lam", "nham", "sau", "bay", "tam", "chin",
    "muoi", "chuc", "tram", "nghin", "ngan", "k", "trieu", "cu", "ruoi", "le", "linh", "dong", "vnd"
)

private fun isAllMoneyExpressionTokens(tokens: List<String>): Boolean {
    if (tokens.isEmpty()) return false
    return tokens.all { tok ->
        tok in ALLOWED_MONEY_WORDS || tok.replace(".", "").replace(",", "").toDoubleOrNull() != null
    }
}

private fun parseSmallVietnameseNumberToken(norm: String): Int? = when (norm) {
    "khong" -> 0
    "mot" -> 1
    "hai" -> 2
    "ba" -> 3
    "bon", "tu" -> 4
    "nam", "lam", "nham" -> 5
    "sau" -> 6
    "bay" -> 7
    "tam" -> 8
    "chin" -> 9
    "muoi", "chuc" -> 10
    else -> null
}

private fun parseVietnameseNumberSublist(tokens: List<String>): Double? {
    if (tokens.isEmpty()) return null
    if (tokens.size == 1) {
        val cleanNum = tokens[0].replace(".", "").replace(",", ".")
        cleanNum.toDoubleOrNull()?.let { return it }
        parseSmallVietnameseNumberToken(tokens[0])?.let { return it.toDouble() }
    }
    var total = 0.0
    var current = 0.0
    var sawAny = false
    var prevWasSingleDigit = false
    var i = 0
    while (i < tokens.size) {
        val t = tokens[i]
        if (t in setOf("le", "linh")) {
            prevWasSingleDigit = false
            i++
            continue
        }
        val numVal = t.replace(".", "").replace(",", ".").toDoubleOrNull()
        if (numVal != null) {
            current += numVal
            prevWasSingleDigit = false
            sawAny = true
            i++
            continue
        }
        val digit = parseSmallVietnameseNumberToken(t)
        if (digit != null) {
            if (t in setOf("muoi", "chuc")) {
                current = if (current == 0.0) 10.0 else current * 10.0
                prevWasSingleDigit = false
            } else if (prevWasSingleDigit && current in 2.0..9.0 && digit in 1..9) {
                // Dạng nói rút gọn không có chữ "mươi": "hai lăm" (25), "ba tư" (34), "hai mốt" (21)
                current = current * 10.0 + digit.toDouble()
                prevWasSingleDigit = false
            } else {
                current += digit.toDouble()
                prevWasSingleDigit = digit in 1..9
            }
            sawAny = true
            i++
            continue
        }
        if (t == "tram") {
            val h = if (current == 0.0) 1.0 else current
            total += h * 100.0
            current = 0.0
            prevWasSingleDigit = false
            sawAny = true
            i++
            continue
        }
        return null
    }
    return if (sawAny) total + current else null
}

private fun parseVietnameseMoneyTokens(rawNorms: List<String>): Long? {
    val tokens = rawNorms.filterNot { it in setOf("dong", "vnd") }
    if (tokens.isEmpty()) return null

    // Nếu chỉ là 1 con số thuần (VD: "giá 95000" hoặc "giá 95")
    if (tokens.size == 1) {
        val clean = tokens[0].replace(".", "").replace(",", "")
        val n = clean.toLongOrNull() ?: return null
        return if (n in 1L..999L) n * 1_000L else n
    }

    var totalVnd = 0.0
    val millionIdx = tokens.indexOfFirst { it in setOf("trieu", "cu") }
    var cursor = 0

    if (millionIdx >= 0) {
        val mVal = parseVietnameseNumberSublist(tokens.subList(0, millionIdx)) ?: return null
        totalVnd += mVal * 1_000_000.0
        cursor = millionIdx + 1
        if (cursor < tokens.size && tokens[cursor] == "ruoi") {
            totalVnd += 500_000.0
            cursor++
        } else if (cursor == tokens.lastIndex) {
            // Dạng rút gọn "1 triệu 2" -> 1.200.000, "1 triệu 250" -> 1.250.000
            val tailNum = parseVietnameseNumberSublist(tokens.subList(cursor, tokens.size))
            if (tailNum != null) {
                totalVnd += when {
                    tailNum < 10.0 -> tailNum * 100_000.0
                    tailNum < 100.0 -> tailNum * 10_000.0
                    tailNum < 1000.0 -> tailNum * 1_000.0
                    else -> tailNum
                }
                cursor = tokens.size
            }
        }
    }

    if (cursor < tokens.size) {
        val rem = tokens.subList(cursor, tokens.size)
        val thousandIdx = rem.indexOfFirst { it in setOf("nghin", "ngan", "k") }
        if (thousandIdx >= 0) {
            val kVal = parseVietnameseNumberSublist(rem.subList(0, thousandIdx)) ?: return null
            totalVnd += kVal * 1_000.0
            val afterK = thousandIdx + 1
            if (afterK < rem.size && rem[afterK] == "ruoi") {
                totalVnd += 500.0
            }
        } else if (rem.last() == "ruoi" && rem.size >= 2 && rem[rem.size - 2] == "tram") {
            // VD: "hai trăm rưỡi" -> 250.000đ
            val hVal = parseVietnameseNumberSublist(rem.subList(0, rem.size - 2)) ?: 1.0
            totalVnd += (hVal * 100_000.0) + 50_000.0
        } else if (rem.last() == "tram" && rem.size >= 2) {
            // VD: "giá ba trăm" -> 300.000đ
            val hVal = parseVietnameseNumberSublist(rem.subList(0, rem.size - 1)) ?: return null
            totalVnd += hVal * 100_000.0
        } else {
            val plain = parseVietnameseNumberSublist(rem) ?: return null
            totalVnd += if (plain < 1000.0 && millionIdx < 0) plain * 1_000.0 else plain
        }
    }

    val rounded = totalVnd.roundToLong()
    return if (rounded > 0L) rounded else null
}
