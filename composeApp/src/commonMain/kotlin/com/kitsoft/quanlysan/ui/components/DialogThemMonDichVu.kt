package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.model.D_FOOD_MON_CA
import com.kitsoft.quanlysan.model.filterDecimalInput
import com.kitsoft.quanlysan.model.formatSo
import com.kitsoft.quanlysan.model.parseHHmmToMinuteOfDay
import com.kitsoft.quanlysan.model.toSoDouble
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.ui.design.smartphoneHorizontalScroll
import com.kitsoft.quanlysan.ui.design.smartphoneVerticalScroll
import com.kitsoft.quanlysan.utils.KitStorage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Bảng màu chuẩn xanh ngọc lục bảo đồng bộ với Web Vaadin (#059669)
private val EmeraldPrimary = Color(0xFF059669)
private val EmeraldDark = Color(0xFF065F46)
private val EmeraldLight = Color(0xFFECFDF5)
private val EmeraldBorder = Color(0xFFA7F3D0)

/**
 * Dialog thêm món / dịch vụ mới từ điện thoại,
 * Thiết kế và cấu trúc trường dữ liệu đồng bộ 100% với Web (DialogThemSuaMonDichVu).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogThemMonDichVu(
    repository: SanRepository,
    monToEdit: com.kitsoft.quanlysan.model.D_FOOD_MON? = null,
    initialTenMon: String = "",
    initialDviTinh: String = "",
    initialLoai: String = "",
    initialDonGia: String? = null,
    autoFocusPrice: Boolean = false,
    dvtHint: String = "",
    onDismissRequest: () -> Unit,
    onMonCreated: (tenMon: String) -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val fontScale = ThemePreferences.fontScale
    val isEditMode = monToEdit != null
    val isShopMode = AppConfig.isShopMode
    val priceFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val formScrollState = rememberScrollState()

    // Các trường dữ liệu chuẩn theo Web + mở rộng cho Shop bán lẻ
    var maFood by remember(monToEdit) { mutableStateOf(monToEdit?.maFood ?: "") }
    var tenFood by remember(monToEdit, initialTenMon) { mutableStateOf(monToEdit?.tenFood ?: initialTenMon) }
    var loai by remember(monToEdit, isShopMode, initialLoai) {
        mutableStateOf(
            monToEdit?.loai?.ifBlank { if (isShopMode) "Hàng hóa bán lẻ" else "Nước uống / Giải khát" }
                ?: initialLoai.ifBlank { if (isShopMode) "Hàng hóa bán lẻ" else "Nước uống / Giải khát" }
        )
    }
    var dviTinh by remember(monToEdit, isShopMode, initialDviTinh) {
        mutableStateOf(
            monToEdit?.dviTinh?.ifBlank { if (isShopMode) "Cái" else "Chai" }
                ?: initialDviTinh.ifBlank { if (isShopMode) "Cái" else "Chai" }
        )
    }
    var giaNhapStr by remember(monToEdit) {
        mutableStateOf((monToEdit?.giaVon ?: 0L).let { if (it > 0L) it.toString() else "" })
    }
    var donGiaStr by remember(monToEdit, initialDonGia) {
        mutableStateOf(
            when {
                monToEdit != null -> monToEdit.donGia.toString()
                initialDonGia != null -> initialDonGia
                else -> "15000"
            }
        )
    }

    LaunchedEffect(autoFocusPrice, initialTenMon) {
        if (autoFocusPrice && !isEditMode) {
            delay(180L)
            runCatching {
                priceFocusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }
    var slTonDauKyStr by remember(monToEdit) {
        mutableStateOf(if (monToEdit != null) formatSo(monToEdit.slTon).replace(",", "") else "0")
    }
    var slToiThieuStr by remember(monToEdit) {
        mutableStateOf(formatSo(monToEdit?.slToiThieu ?: if (isShopMode) 3.0 else 0.0).replace(",", ""))
    }
    var tenNcc by remember(monToEdit) { mutableStateOf(monToEdit?.tenNcc ?: "") }
    val hasDinhLuongFeature = !isShopMode &&
        com.kitsoft.quanlysan.config.OperatingMode.dinhLuong &&
        com.kitsoft.quanlysan.config.OperatingMode.demTon
    val initialRecipeCount = remember(monToEdit?.idFood) {
        if (monToEdit != null) {
            com.kitsoft.quanlysan.data.KhoRepository.dinhLuongSummary.value[monToEdit.idFood]?.soThanhPhan ?: 0
        } else 0
    }
    // 0: Pha chế (Định lượng NVL), 1: Mua về bán luôn (Trừ tồn 1-1), 2: Dịch vụ / Không trừ kho
    var fnbStockMode by remember(monToEdit) {
        mutableStateOf(
            when {
                monToEdit == null -> 0
                monToEdit.isMuaBanTrucTiep -> 1
                initialRecipeCount > 0 -> 0
                monToEdit.coQuanLyTon && monToEdit.slTon != 0.0 -> 1
                monToEdit.isTinhGio -> 2
                else -> 0
            }
        )
    }
    var quanLyTon by remember(monToEdit) { mutableStateOf((monToEdit?.quanLyTon ?: 1) != 0) }
    var khungGio by remember(monToEdit) { mutableStateOf(monToEdit?.khungGio == 1) }
    var danhSachCa by remember(monToEdit) { mutableStateOf(monToEdit?.danhSachCa ?: emptyList()) }
    var giaDong by remember(monToEdit) { mutableStateOf(monToEdit?.isGiaDong ?: false) }
    var ghiChu by remember(monToEdit) { mutableStateOf(monToEdit?.ghiChu ?: "") }
    var hinhAnh by remember(monToEdit) { mutableStateOf(monToEdit?.hinhAnh ?: "") }
    // Thuộc tính Shop mở rộng: Mã vạch, Bảo hành, Hạn sử dụng, Nhà cung cấp
    var maVach by remember(monToEdit) { mutableStateOf(monToEdit?.maVach ?: "") }
    var baoHanhThang by remember(monToEdit) { mutableStateOf(monToEdit?.baoHanhThang ?: 0) }
    var coHsd by remember(monToEdit) { mutableStateOf(monToEdit?.quanLyHsd ?: false) }
    var idNcc by remember(monToEdit) { mutableStateOf(monToEdit?.idNcc ?: 0L) }
    val nccList by com.kitsoft.quanlysan.data.KhoRepository.nccList.collectAsState()
    LaunchedEffect(isShopMode) {
        if (isShopMode) com.kitsoft.quanlysan.data.KhoRepository.refreshNcc()
    }

    // Trạng thái giao diện
    var showLoaiDropdown by remember { mutableStateOf(false) }
    var showDvtDropdown by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Danh sách phân loại nhóm từ Web + các nhóm hiện có trong thực đơn
    val existingCategories by remember(repository.menuList) {
        derivedStateOf {
            val defaults = if (isShopMode) {
                listOf(
                    "Hàng hóa bán lẻ",
                    "Vợt & Dụng cụ",
                    "Giày & Trang phục",
                    "Phụ kiện tiêu hao",
                    "Túi & Balo",
                    "Đồ uống đóng gói",
                    "Dịch vụ kỹ thuật"
                )
            } else {
                listOf(
                    "Nước uống / Giải khát",
                    "Thức ăn / Đồ ăn nhanh",
                    "Phụ kiện thể thao",
                    "Dịch vụ thuê sân / Thiết bị",
                    "Dịch vụ khác"
                )
            }
            val fromMenu = repository.menuList.value.mapNotNull { it.loai.takeIf { l -> l.isNotBlank() } }.distinct()
            (defaults + fromMenu).distinct()
        }
    }

    // Danh sách đơn vị tính chuẩn Web + phổ biến tại quán
    val danhSachDVT = remember(initialDviTinh) {
        (listOf(
            "Giờ", "Ly", "Chai", "Lon", "Tô", "Phần", "Đĩa", "Ổ", "Gói", "Bịch",
            "Cái", "Hộp", "Đôi", "Bộ", "Cây", "Ống", "Áo", "Túi", "Quả", "Kg", "Lần"
        ) + listOfNotNull(initialDviTinh.trim().takeIf { it.isNotBlank() })).distinct()
    }

    // Gợi ý mức giá bán nhanh (ưu tiên các mức giá người dùng vừa nhập gần đây lên đầu)
    val recentPriceSet = RecentPriceHistory.recentPrices.toSet()
    val quickPrices = remember(isShopMode, RecentPriceHistory.recentPrices) {
        val defaults = if (isShopMode) listOf(20_000L, 50_000L, 100_000L, 150_000L, 200_000L, 500_000L)
        else listOf(10_000L, 15_000L, 20_000L, 25_000L, 30_000L, 50_000L)
        RecentPriceHistory.mergedQuickPrices(defaults)
    }
    val smartPriceCompletions = remember(donGiaStr) { buildSmartPriceCompletions(donGiaStr) }
    val hasKhoOrCost = com.kitsoft.quanlysan.config.OperatingMode.hienKho ||
        com.kitsoft.quanlysan.config.OperatingMode.baoCaoNangCao
    val isDirectStockConfig = isShopMode ||
        (com.kitsoft.quanlysan.config.OperatingMode.demTon && !com.kitsoft.quanlysan.config.OperatingMode.dinhLuong)

    fun handleSave() {
        val tenTrimmed = tenFood.trim()
        if (tenTrimmed.isBlank()) {
            errorMessage = "Vui lòng nhập tên món / dịch vụ!"
            return
        }
        val donGia = donGiaStr.replace(".", "").replace(",", "").toLongOrNull() ?: 0L
        val giaNhap = giaNhapStr.replace(".", "").replace(",", "").toLongOrNull() ?: 0L
        val slTonDauKy = slTonDauKyStr.toSoDouble() ?: 0.0
        val slToiThieu = slToiThieuStr.toSoDouble() ?: 0.0
        val isHybridDirectSelected = hasDinhLuongFeature && !khungGio && fnbStockMode == 1
        val qltInt = when {
            isHybridDirectSelected -> com.kitsoft.quanlysan.model.D_FOOD_MON.QUAN_LY_TON_MUA_BAN_TRUC_TIEP
            hasDinhLuongFeature -> com.kitsoft.quanlysan.model.D_FOOD_MON.QUAN_LY_TON_KHONG
            quanLyTon -> 1
            else -> 0
        }
        if (donGia < 0) {
            errorMessage = "Đơn giá không được âm!"
            return
        }
        val cleanedCaList = if (khungGio) {
            danhSachCa.mapIndexed { idx, ca ->
                val bd = ca.gioBatDau.trim()
                val kt = ca.gioKetThuc.trim()
                if (parseHHmmToMinuteOfDay(bd, isEnd = false) == null || parseHHmmToMinuteOfDay(kt, isEnd = true) == null) {
                    errorMessage = "Khung giờ ở ca #${idx + 1} không hợp lệ! Vui lòng nhập định dạng HH:mm (VD: 06:00, 17:00, 23:00)."
                    return
                }
                ca.copy(
                    tenCa = ca.tenCa.trim().ifBlank { "Ca ${idx + 1}" },
                    gioBatDau = bd,
                    gioKetThuc = kt,
                    donGiaGio = ca.donGiaGio.coerceAtLeast(0L),
                    thuApDung = ca.thuApDung.trim().ifBlank { "ALL" }
                )
            }
        } else emptyList()

        if (donGia > 0L) {
            RecentPriceHistory.recordPrice(donGia)
        }

        errorMessage = null
        isSubmitting = true

        coroutineScope.launch {
            try {
                val res = if (isShopMode && !isEditMode) {
                    com.kitsoft.quanlysan.data.KhoRepository.taoMatHangShop(
                        mon = com.kitsoft.quanlysan.model.D_FOOD_MON(
                            maFood = maFood.trim(),
                            tenFood = tenTrimmed,
                            dviTinh = dviTinh.trim().ifBlank { "Cái" },
                            donGia = donGia,
                            loai = loai.trim().ifBlank { "Hàng hóa bán lẻ" },
                            ghiChu = ghiChu.trim(),
                            tagNhom = "SHOP",
                            giaVon = giaNhap,
                            slToiThieu = slToiThieu,
                            tenNcc = tenNcc.trim(),
                            quanLyTon = qltInt,
                            maVach = maVach.trim(),
                            baoHanhThang = baoHanhThang,
                            coHsd = if (coHsd) 1 else 0,
                            idNcc = idNcc,
                            giaDong = if (giaDong) 1 else 0,
                            hinhAnh = if (AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.SQLITE_LOCAL) hinhAnh.trim() else ""
                        ),
                        tonDauKy = if (quanLyTon && com.kitsoft.quanlysan.config.OperatingMode.demTon) slTonDauKy else 0.0
                    ).map { true }.also { repository.refreshMenu() }
                } else if (isEditMode) {
                    repository.suaMonDichVu(
                        idFood = monToEdit!!.idFood,
                        maFood = maFood.trim(),
                        tenFood = tenTrimmed,
                        dviTinh = dviTinh.trim().ifBlank { if (isShopMode) "Cái" else "Chai" },
                        donGia = donGia,
                        loai = loai.trim().ifBlank { if (isShopMode) "Hàng hóa bán lẻ" else "Nước uống / Giải khát" },
                        ghiChu = ghiChu.trim(),
                        khungGio = khungGio,
                        giaVon = if (isDirectStockConfig || isHybridDirectSelected || hasKhoOrCost) giaNhap else -1L,
                        slToiThieu = if (isDirectStockConfig || isHybridDirectSelected) slToiThieu else -1.0,
                        tenNcc = if (isDirectStockConfig) tenNcc.trim() else null,
                        quanLyTon = if (isDirectStockConfig || hasDinhLuongFeature) qltInt else -1,
                        giaDong = giaDong,
                        hinhAnh = if (AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.SQLITE_LOCAL) hinhAnh.trim() else null,
                        danhSachCa = cleanedCaList
                    ).let { r ->
                        if (r.isSuccess && (isShopMode || com.kitsoft.quanlysan.config.OperatingMode.maVach)) {
                            com.kitsoft.quanlysan.data.KhoRepository.capNhatThongTinShop(
                                idFood = monToEdit!!.idFood,
                                maVach = maVach.trim(),
                                baoHanhThang = baoHanhThang,
                                coHsd = if (coHsd) 1 else 0,
                                idNcc = idNcc
                            ).also { repository.refreshMenu() }.map { true }
                        } else r
                    }
                } else {
                    repository.themMonDichVu(
                        maFood = maFood.trim(),
                        tenFood = tenTrimmed,
                        dviTinh = dviTinh.trim().ifBlank { if (isShopMode) "Cái" else "Chai" },
                        donGia = donGia,
                        loai = loai.trim().ifBlank { if (isShopMode) "Hàng hóa bán lẻ" else "Nước uống / Giải khát" },
                        ghiChu = ghiChu.trim(),
                        khungGio = khungGio,
                        giaVon = if (hasKhoOrCost) giaNhap else 0L,
                        slTonDauKy = if ((isDirectStockConfig && quanLyTon && com.kitsoft.quanlysan.config.OperatingMode.demTon) || isHybridDirectSelected) slTonDauKy else 0.0,
                        slToiThieu = if (isDirectStockConfig || isHybridDirectSelected) slToiThieu else 0.0,
                        tenNcc = tenNcc.trim(),
                        quanLyTon = if (isDirectStockConfig || hasDinhLuongFeature) qltInt else 1,
                        giaDong = giaDong,
                        hinhAnh = if (AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.SQLITE_LOCAL) hinhAnh.trim() else "",
                        danhSachCa = cleanedCaList
                    ).also {
                        if (it.isSuccess && (isDirectStockConfig || isHybridDirectSelected)) {
                            com.kitsoft.quanlysan.data.KhoRepository.refreshAll()
                        }
                    }
                }

                if (res.isSuccess) {
                    onMonCreated(tenTrimmed)
                    onDismissRequest()
                } else {
                    errorMessage = res.exceptionOrNull()?.message ?: "Không thể lưu món lên máy chủ!"
                }
            } catch (ex: Exception) {
                errorMessage = "Lỗi khi lưu món: ${ex.message}"
            } finally {
                isSubmitting = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismissRequest() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val maxDialogHeight = (com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo.current.heightDp * 0.95f).coerceAtLeast(360.dp)
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.STANDARD.desktopMaxWidth)
                .fillMaxWidth(0.95f)
                .heightIn(max = maxDialogHeight),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .smartphoneVerticalScroll(formScrollState)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Tiêu đề H3 chuẩn Web
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = EmeraldLight,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(if (isEditMode) "✏️" else "➕", fontSize = (18 * fontScale).sp)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    isShopMode && isEditMode -> "CẬP NHẬT MẶT HÀNG SHOP"
                                    isShopMode -> "THÊM MỚI MẶT HÀNG SHOP"
                                    isEditMode -> "HIỆU CHỈNH MÓN / DỊCH VỤ"
                                    else -> "THÊM MỚI MÓN / DỊCH VỤ"
                                },
                                fontSize = (16.5 * fontScale).sp,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            DismissibleHintRow(
                                hintKey = "MON_HEADER_SUB_${if (isShopMode) "SHOP" else if (!hasKhoOrCost) "NO_KHO" else "STD"}",
                                text = when {
                                    !hasKhoOrCost -> "Chỉ cần nhập tên & đơn giá bán để tính doanh thu nhanh"
                                    isShopMode -> "Thiết lập giá nhập, giá bán (+5%, +10%...) & quản lý tồn trực tiếp"
                                    isEditMode -> "Chỉnh sửa giá bán, tên gọi, phân loại dịch vụ"
                                    else -> "Đồng bộ dữ liệu bảng giá, dịch vụ bán tại quán"
                                },
                                fontSize = 11.5f * fontScale,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismissRequest,
                        enabled = !isSubmitting,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Đóng",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Báo lỗi nếu có
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = errorMessage ?: "",
                                fontSize = (12.5 * fontScale).sp,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Trường 1: Tên món / dịch vụ (*)
                OutlinedTextField(
                    value = tenFood,
                    onValueChange = {
                        tenFood = it
                        if (errorMessage != null) errorMessage = null
                    },
                    label = {
                        Text(
                            text = "Tên món / dịch vụ (*)",
                            fontSize = (13 * fontScale).sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    placeholder = {
                        Text(
                            text = "VD: Trà đào cam sả, Nước suối 500ml...",
                            fontSize = (12.5 * fontScale).sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Fastfood,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldPrimary,
                        focusedLabelColor = EmeraldPrimary
                    )
                )

                // Trường 2: Mã món / mã hàng
                OutlinedTextField(
                    value = maFood,
                    onValueChange = { maFood = it.uppercase() },
                    label = {
                        Text(
                            text = "Mã món / mã hàng",
                            fontSize = (13 * fontScale).sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = "Hệ thống tự tạo nếu để trống (VD: NUOC_01, CAFE_01...)",
                            fontSize = (12 * fontScale).sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Tag,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldPrimary,
                        focusedLabelColor = EmeraldPrimary
                    )
                )

                // Hàng 3: Phân loại nhóm & Đơn vị tính (trên Web là 2 ComboBox ngang hàng)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Phân loại nhóm
                    Box(modifier = Modifier.weight(1.3f)) {
                        OutlinedTextField(
                            value = loai,
                            onValueChange = { loai = it },
                            label = {
                                Text(
                                    text = "Phân loại nhóm",
                                    fontSize = (12.5 * fontScale).sp
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { showLoaiDropdown = !showLoaiDropdown }) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Chọn nhóm"
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmeraldPrimary,
                                focusedLabelColor = EmeraldPrimary
                            )
                        )

                        DropdownMenu(
                            expanded = showLoaiDropdown,
                            onDismissRequest = { showLoaiDropdown = false }
                        ) {
                            existingCategories.forEach { category ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = category,
                                            fontSize = (13 * fontScale).sp,
                                            fontWeight = if (category == loai) FontWeight.Bold else FontWeight.Normal,
                                            color = if (category == loai) EmeraldPrimary else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        loai = category
                                        showLoaiDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    // Đơn vị tính (*)
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = dviTinh,
                            onValueChange = { dviTinh = it },
                            label = {
                                Text(
                                    text = "ĐVT (*)",
                                    fontSize = (12.5 * fontScale).sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { showDvtDropdown = !showDvtDropdown }) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Chọn ĐVT"
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmeraldPrimary,
                                focusedLabelColor = EmeraldPrimary
                            )
                        )

                        DropdownMenu(
                            expanded = showDvtDropdown,
                            onDismissRequest = { showDvtDropdown = false }
                        ) {
                            danhSachDVT.forEach { dvt ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = dvt,
                                            fontSize = (13 * fontScale).sp,
                                            fontWeight = if (dvt == dviTinh) FontWeight.Bold else FontWeight.Normal,
                                            color = if (dvt == dviTinh) EmeraldPrimary else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        dviTinh = dvt
                                        showDvtDropdown = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Gợi ý ĐVT thông minh từ AI (khi mở từ Chatbot)
                if (dvtHint.isNotBlank() && !isEditMode) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = EmeraldLight,
                        border = BorderStroke(1.dp, EmeraldBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "✨ $dvtHint • ĐVT đề xuất: $dviTinh",
                            fontSize = (11.5 * fontScale).sp,
                            fontWeight = FontWeight.SemiBold,
                            color = EmeraldDark,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // Trường 4: Giá nhập & Giá bán (Khi ở chế độ Chỉ bán hàng: chỉ hiện Đơn giá bán gọn nhẹ)
                if (isDirectStockConfig && hasKhoOrCost) {
                    GiaNhapVaGiaBanSelector(
                        giaNhapStr = giaNhapStr,
                        onGiaNhapChange = { giaNhapStr = it },
                        giaBanStr = donGiaStr,
                        onGiaBanChange = { donGiaStr = it },
                        giaBanFocusRequester = priceFocusRequester
                    )

                    if (com.kitsoft.quanlysan.config.OperatingMode.maVach) MaVachField(
                        value = maVach,
                        onChange = { maVach = it },
                        onScanError = { errorMessage = it }
                    )

                    if (isShopMode && com.kitsoft.quanlysan.config.OperatingMode.baoHanh) BaoHanhSelector(thang = baoHanhThang, onChange = { baoHanhThang = it })

                    if (isShopMode && com.kitsoft.quanlysan.config.OperatingMode.khoNangCao) NccPickerField(
                        nccList = nccList,
                        selectedId = idNcc,
                        onSelect = { n ->
                            idNcc = n?.idNcc ?: 0L
                            tenNcc = n?.tenNcc ?: ""
                        },
                        label = "Nhà cung cấp mặc định"
                    )

                    // Cấu hình quản lý tồn kho trực tiếp (ẩn khi tắt Đếm tồn)
                    if (com.kitsoft.quanlysan.config.OperatingMode.demTon) Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("📦 Quản lý tồn kho mặt hàng này", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    DismissibleHintRow(
                                        hintKey = "MON_DIRECT_STOCK_DESC",
                                        text = if (quanLyTon) {
                                            if (com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang)
                                                "Tự động trừ tồn khi bán • Khóa bán khi hết hàng"
                                            else
                                                "Tự động trừ tồn 1-1 khi bán • Cảnh báo khi sắp hết"
                                        } else {
                                            "Mục dịch vụ (VD: Thuê vợt, phí phụ thu, công dịch vụ) — không trừ tồn kho"
                                        },
                                        fontSize = 11.5f,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = quanLyTon, onCheckedChange = { quanLyTon = it })
                            }

                            if (quanLyTon) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!isEditMode) {
                                        OutlinedTextField(
                                            value = slTonDauKyStr,
                                            onValueChange = { slTonDauKyStr = filterDecimalInput(it) },
                                            label = { Text("Tồn đầu kỳ (mặc định 0)", fontSize = 12.sp) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = slToiThieuStr,
                                        onValueChange = { slToiThieuStr = filterDecimalInput(it) },
                                        label = { Text("Cảnh báo sắp hết", fontSize = 12.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (!isEditMode) {
                                    DismissibleHintRow(
                                        hintKey = "MON_TON_DAU_KY_NOTE",
                                        text = "💡 Để Tồn đầu kỳ = 0 nếu bạn muốn tạo Phiếu nhập kho chính thức trong menu Tồn kho.",
                                        fontSize = 11f,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isShopMode && com.kitsoft.quanlysan.config.OperatingMode.khoNangCao) Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("⏳ Quản lý hạn sử dụng", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        DismissibleHintRow(
                                            hintKey = "MON_HSD_DESC",
                                            text = if (coHsd) "Bắt buộc nhập HSD mỗi lần nhập • Bán lô hết hạn trước • Cảnh báo sắp hết hạn" else "Dành cho bánh mứt, thực phẩm, mỹ phẩm...",
                                            fontSize = 11.5f,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(checked = coHsd, onCheckedChange = { coHsd = it })
                                }
                            }
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = donGiaStr,
                            onValueChange = { input ->
                                val clean = input.filter { it.isDigit() }.take(10)
                                donGiaStr = clean
                            },
                            visualTransformation = MoneyThousandVisualTransformation,
                            label = {
                                Text(
                                    text = "Đơn giá bán (*)",
                                    fontSize = (13 * fontScale).sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            placeholder = { Text("VD: 13.000", fontSize = (12.5 * fontScale).sp) },
                            suffix = {
                                Text(
                                    text = "đ",
                                    fontSize = (13 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.AttachMoney,
                                    contentDescription = null,
                                    tint = EmeraldPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (!isSubmitting && tenFood.isNotBlank()) handleSave()
                                }
                            ),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(priceFocusRequester),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmeraldPrimary,
                                focusedLabelColor = EmeraldPrimary
                            )
                        )

                        // Đề xuất nhanh khi gõ số ngắn (VD: gõ "13" -> đề xuất 13.000, 130.000)
                        if (smartPriceCompletions.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Chọn nhanh:",
                                    fontSize = (11.5 * fontScale).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = EmeraldPrimary
                                )
                                smartPriceCompletions.forEach { suggested ->
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = EmeraldLight,
                                        border = BorderStroke(1.2.dp, EmeraldPrimary),
                                        modifier = Modifier.clickable { donGiaStr = suggested.toString() }
                                    ) {
                                        Text(
                                            text = formatMoneyDots(suggested),
                                            fontSize = (12 * fontScale).sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = EmeraldPrimary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Thanh chọn nhanh các mức giá đề xuất (ưu tiên mức giá vừa nhập lên đầu)
                        Row(
                            modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Mức giá:",
                                fontSize = (11 * fontScale).sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (giaDong) {
                                val isZero = (donGiaStr.toLongOrNull() ?: 0L) == 0L
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isZero) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = if (isZero) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.clickable { donGiaStr = "0" }
                                ) {
                                    Text(
                                        text = "0đ",
                                        fontSize = (11 * fontScale).sp,
                                        fontWeight = if (isZero) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isZero) Color.White else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            quickPrices.forEach { price ->
                                val isSelected = donGiaStr == price.toString()
                                val isRecent = price in recentPriceSet
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = when {
                                        isSelected -> EmeraldPrimary
                                        isRecent -> Color(0xFFFFFBEB)
                                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    },
                                    border = when {
                                        isSelected -> null
                                        isRecent -> BorderStroke(1.dp, Color(0xFFD97706).copy(alpha = 0.55f))
                                        else -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                    },
                                    modifier = Modifier
                                        .clickable { donGiaStr = price.toString() }
                                ) {
                                    Text(
                                        text = formatPriceChipLabel(price),
                                        fontSize = (11 * fontScale).sp,
                                        fontWeight = if (isSelected || isRecent) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            isSelected -> Color.White
                                            isRecent -> Color(0xFFB45309)
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        if (hasDinhLuongFeature && !khungGio) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "📦 Chế độ quản lý tồn kho",
                                        fontSize = (12.5 * fontScale).sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilterPill(
                                            label = "🧪 Pha chế (Định lượng)",
                                            selected = fnbStockMode == 0,
                                            color = PosColors.Blue,
                                            onClick = { fnbStockMode = 0 }
                                        )
                                        FilterPill(
                                            label = "📦 Mua bán luôn (1-1)",
                                            selected = fnbStockMode == 1,
                                            color = PosColors.EmeraldDark,
                                            onClick = { fnbStockMode = 1 }
                                        )
                                        FilterPill(
                                            label = "🏷️ Dịch vụ (Ko trừ kho)",
                                            selected = fnbStockMode == 2,
                                            color = PosColors.Slate,
                                            onClick = { fnbStockMode = 2 }
                                        )
                                    }
                                    DismissibleHintRow(
                                        hintKey = "MON_FNB_STOCK_MODE_DESC",
                                        text = when (fnbStockMode) {
                                            1 -> "VD: Bánh bao, bánh tráng bịch, nước đóng chai... Trừ tồn trực tiếp 1-1 trên món, không cần lập định lượng NVL."
                                            2 -> "VD: Phụ thu, thuê dụng cụ, phí dịch vụ — không trừ kho khi bán."
                                            else -> "VD: Cà phê, trà sữa, món ăn chế biến — trừ nguyên vật liệu theo công thức định lượng."
                                        },
                                        fontSize = 11.5f * fontScale,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (fnbStockMode == 1) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(
                                                value = giaNhapStr,
                                                onValueChange = { input -> giaNhapStr = input.filter { it.isDigit() }.take(10) },
                                                visualTransformation = MoneyThousandVisualTransformation,
                                                label = { Text("Giá vốn nhập", fontSize = 12.sp) },
                                                suffix = { Text("đ", fontSize = 12.sp) },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                singleLine = true,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (!isEditMode) {
                                                OutlinedTextField(
                                                    value = slTonDauKyStr,
                                                    onValueChange = { slTonDauKyStr = filterDecimalInput(it) },
                                                    label = { Text("Tồn đầu kỳ", fontSize = 12.sp) },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.weight(0.85f)
                                                )
                                            }
                                            OutlinedTextField(
                                                value = slToiThieuStr,
                                                onValueChange = { slToiThieuStr = filterDecimalInput(it) },
                                                label = { Text("Báo sắp hết", fontSize = 12.sp) },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                singleLine = true,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.weight(0.85f)
                                            )
                                        }
                                        if (initialRecipeCount > 0 && isEditMode) {
                                            Text(
                                                text = "⚠️ Món đang có $initialRecipeCount dòng công thức định lượng — hãy xóa công thức trong bảng Định lượng để kích hoạt trừ tồn 1-1.",
                                                fontSize = (11 * fontScale).sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PosColors.Amber
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (hasKhoOrCost) {
                            OutlinedTextField(
                                value = giaNhapStr,
                                onValueChange = { input -> giaNhapStr = input.filter { it.isDigit() }.take(10) },
                                visualTransformation = MoneyThousandVisualTransformation,
                                label = {
                                    Text(
                                        text = "Giá vốn mặc định (cho món mua sẵn không định lượng)",
                                        fontSize = (12 * fontScale).sp
                                    )
                                },
                                suffix = { Text("đ", fontSize = (12 * fontScale).sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                    }

                    if (com.kitsoft.quanlysan.config.OperatingMode.maVach) {
                        MaVachField(
                            value = maVach,
                            onChange = { maVach = it },
                            onScanError = { errorMessage = it }
                        )
                    }
                }

                // Trường 5: Checkbox Tính tiền theo giờ / theo ca (hiện ở mọi chế độ có Sơ đồ bàn/sân)
                if (!isShopMode && !com.kitsoft.quanlysan.config.OperatingMode.isSingleOrderMode) Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (khungGio) EmeraldLight else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    border = BorderStroke(1.dp, if (khungGio) EmeraldBorder else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val next = !khungGio
                                    khungGio = next
                                    if (next) {
                                        if (dviTinh == "Chai" || dviTinh == "Ly") dviTinh = "Giờ"
                                        quanLyTon = false
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Checkbox(
                                checked = khungGio,
                                onCheckedChange = { next ->
                                    khungGio = next
                                    if (next) {
                                        if (dviTinh == "Chai" || dviTinh == "Ly") dviTinh = "Giờ"
                                        quanLyTon = false
                                    }
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = EmeraldPrimary,
                                    checkmarkColor = Color.White
                                )
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Tính tiền theo giờ / theo ca",
                                    fontSize = (13.5 * fontScale).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (khungGio) EmeraldDark else MaterialTheme.colorScheme.onSurface
                                )
                                DismissibleHintRow(
                                    hintKey = "MON_KHUNG_GIO_DESC",
                                    text = "Dùng gán làm món mặc định cho Bàn/Sân để tự động tính tiền giờ linh hoạt theo từng ca",
                                    fontSize = 11.5f * fontScale,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                        }

                        if (khungGio) {
                            HorizontalDivider(color = EmeraldBorder.copy(alpha = 0.7f))
                            Row(
                                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "⏱️ Bảng giá theo ca (${danhSachCa.size}):",
                                    fontSize = (12 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldDark,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = EmeraldPrimary,
                                    modifier = Modifier.clickable {
                                        val basePrice = donGiaStr.filter { it.isDigit() }.toLongOrNull() ?: 80_000L
                                        danhSachCa = danhSachCa + D_FOOD_MON_CA(
                                            tenCa = "Ca ${danhSachCa.size + 1}",
                                            gioBatDau = if (danhSachCa.isEmpty()) "06:00" else "17:00",
                                            gioKetThuc = if (danhSachCa.isEmpty()) "17:00" else "23:00",
                                            donGiaGio = basePrice,
                                            thuApDung = "ALL"
                                        )
                                    }
                                ) {
                                    Text(
                                        text = "+ Thêm ca",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                                if (danhSachCa.isEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, EmeraldPrimary),
                                        modifier = Modifier.clickable {
                                            val basePrice = (donGiaStr.filter { it.isDigit() }.toLongOrNull() ?: 100_000L).coerceAtLeast(10_000L)
                                            val peakPrice = ((basePrice * 13L) / 10L / 1000L) * 1000L
                                            danhSachCa = listOf(
                                                D_FOOD_MON_CA(tenCa = "Ca ngày", gioBatDau = "06:00", gioKetThuc = "17:00", donGiaGio = basePrice, thuApDung = "ALL"),
                                                D_FOOD_MON_CA(tenCa = "Ca tối", gioBatDau = "17:00", gioKetThuc = "23:00", donGiaGio = peakPrice, thuApDung = "ALL")
                                            )
                                        }
                                    ) {
                                        Text(
                                            text = "⚡ Tạo mẫu Ca ngày / Ca tối",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = EmeraldDark,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }

                            if (danhSachCa.isEmpty()) {
                                DismissibleHintRow(
                                    hintKey = "MON_NO_CA_DESC",
                                    text = "Chưa chia ca riêng — hệ thống sẽ tính đồng giá theo Đơn giá bán ở trên cho mọi khung giờ.",
                                    fontSize = 11f,
                                    color = EmeraldDark.copy(alpha = 0.85f)
                                )
                            } else {
                                danhSachCa.forEachIndexed { idx, ca ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, EmeraldBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = ca.tenCa,
                                                    onValueChange = { v ->
                                                        danhSachCa = danhSachCa.toMutableList().also { it[idx] = ca.copy(tenCa = v) }
                                                    },
                                                    label = { Text("Tên ca", fontSize = 11.sp) },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                OutlinedTextField(
                                                    value = if (ca.donGiaGio == 0L) "" else ca.donGiaGio.toString(),
                                                    onValueChange = { raw ->
                                                        val num = raw.filter { it.isDigit() }.take(10).toLongOrNull() ?: 0L
                                                        danhSachCa = danhSachCa.toMutableList().also { it[idx] = ca.copy(donGiaGio = num) }
                                                    },
                                                    visualTransformation = MoneyThousandVisualTransformation,
                                                    label = { Text("Giá/giờ", fontSize = 11.sp) },
                                                    suffix = { Text("đ/h", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = EmeraldPrimary) },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1.1f)
                                                )
                                                IconButton(
                                                    onClick = {
                                                        danhSachCa = danhSachCa.filterIndexed { i, _ -> i != idx }
                                                    },
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa ca", tint = Color(0xFFDC2626), modifier = Modifier.size(18.dp))
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = ca.gioBatDau,
                                                    onValueChange = { v ->
                                                        danhSachCa = danhSachCa.toMutableList().also { it[idx] = ca.copy(gioBatDau = v.take(5)) }
                                                    },
                                                    label = { Text("Từ giờ", fontSize = 11.sp) },
                                                    placeholder = { Text("06:00", fontSize = 11.sp) },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                OutlinedTextField(
                                                    value = ca.gioKetThuc,
                                                    onValueChange = { v ->
                                                        danhSachCa = danhSachCa.toMutableList().also { it[idx] = ca.copy(gioKetThuc = v.take(5)) }
                                                    },
                                                    label = { Text("Đến giờ", fontSize = 11.sp) },
                                                    placeholder = { Text("17:00", fontSize = 11.sp) },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                val dayPresets = listOf(
                                                    "ALL" to "Mọi ngày",
                                                    "2,3,4,5,6" to "T2 – T6",
                                                    "7,CN" to "T7 – CN"
                                                )
                                                dayPresets.forEach { (code, label) ->
                                                    val sel = ca.thuApDung.trim().equals(code, ignoreCase = true) ||
                                                        (code == "ALL" && ca.thuApDung.isBlank())
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = if (sel) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                        modifier = Modifier.clickable {
                                                            danhSachCa = danhSachCa.toMutableList().also { it[idx] = ca.copy(thuApDung = code) }
                                                        }
                                                    ) {
                                                        Text(
                                                            text = label,
                                                            fontSize = 11.sp,
                                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                                            color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                DismissibleHintRow(
                                    hintKey = "MON_OUTSIDE_CA_NOTE",
                                    text = "💡 Các khung giờ ngoài ca sẽ tự động áp dụng Đơn giá bán mặc định ở trên.",
                                    fontSize = 11f,
                                    color = EmeraldDark.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }

                // Checkbox Món giá động (dùng được ở mọi chế độ: quán, sân, shop, chỉ bán hàng)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (giaDong) Color(0xFFFFFBEB) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    border = BorderStroke(
                        1.dp,
                        if (giaDong) Color(0xFFF59E0B) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { giaDong = !giaDong }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Checkbox(
                            checked = giaDong,
                            onCheckedChange = { giaDong = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = Color(0xFFD97706),
                                checkmarkColor = Color.White
                            )
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Món giá động (nhập / đổi giá khi bán)",
                                fontSize = (13.5 * fontScale).sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (giaDong) Color(0xFF92400E) else MaterialTheme.colorScheme.onSurface
                            )
                            DismissibleHintRow(
                                hintKey = "MON_GIA_DONG_DESC",
                                text = "Sau khi chọn món vào đơn, có thể bấm để nhập hoặc thay đổi giá bán (VD: mua dùm, hàng theo thời giá)",
                                fontSize = 11.5f * fontScale,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                    }
                }

                // Trường 6: Ghi chú
                OutlinedTextField(
                    value = ghiChu,
                    onValueChange = { if (it.length <= 250) ghiChu = it },
                    label = {
                        Text(
                            text = "Ghi chú",
                            fontSize = (13 * fontScale).sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = "Thông tin ghi chú thêm (ướp lạnh, thương hiệu, lưu ý...)",
                            fontSize = (12 * fontScale).sp
                        )
                    },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldPrimary,
                        focusedLabelColor = EmeraldPrimary
                    )
                )

                if (AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.SQLITE_LOCAL) {
                    LocalImageSelectorSection(
                        imagePath = hinhAnh,
                        fallbackEmoji = monToEdit?.icon ?: if (isShopMode) "📦" else "🍽️",
                        prefix = "mon",
                        entityIdHint = monToEdit?.idFood ?: 0L,
                        onImagePathChanged = { hinhAnh = it },
                        accentColor = EmeraldPrimary
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Footer Buttons (Hủy bỏ & Lưu món mới)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismissRequest,
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Text(
                            text = "Hủy bỏ",
                            fontSize = (13.5 * fontScale).sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Button(
                        onClick = { handleSave() },
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(44.dp)
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Đang lưu...",
                                fontSize = (13.5 * fontScale).sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isEditMode) "Lưu thay đổi" else "Lưu món mới",
                                fontSize = (13.5 * fontScale).sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dòng giải thích ban đầu kèm nút × gọn gàng; sau khi người dùng tắt sẽ lưu vào KitStorage
 * để các lần mở sau không hiển thị lại nữa.
 */
@Composable
private fun DismissibleHintRow(
    hintKey: String,
    text: String,
    fontSize: Float,
    color: Color,
    maxLines: Int = 3,
    modifier: Modifier = Modifier
) {
    val storageKey = "DISMISSED_HINT_$hintKey"
    var dismissed by remember(storageKey) {
        mutableStateOf(KitStorage.getBoolean(storageKey, false))
    }
    if (dismissed) return

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = text,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.38f).sp,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(20.dp)
                .clickable {
                    dismissed = true
                    KitStorage.putBoolean(storageKey, true)
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Ẩn giải thích",
                tint = color.copy(alpha = 0.72f),
                modifier = Modifier.size(13.dp)
            )
        }
    }
}
