package com.kitsoft.quanlysan.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.license.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.PosCard
import com.kitsoft.quanlysan.ui.design.StatusPill
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class FreeAdSlide(
    val badge: String,
    val headline: String,
    val subline: String,
    val accent: Color
)

private val freeAdSlides = listOf(
    FreeAdSlide(
        badge = "QUẢNG CÁO",
        headline = "Nâng cấp KitSoft POS Pro — Bán hàng KHÔNG GIỚI HẠN hóa đơn & Tắt quảng cáo!",
        subline = "Linh hoạt gói Theo Tháng • Theo Năm • Vĩnh Viễn • Mặc định 1 Máy chủ + 2 Máy con (tùy chọn mở rộng không giới hạn)",
        accent = Color(0xFF1D4ED8)
    ),
    FreeAdSlide(
        badge = "THIẾT BỊ POS",
        headline = "Trọn bộ Máy in hóa đơn nhiệt K58/K80, Ngăn kéo tiền & Súng mã vạch KitSoft",
        subline = "Tương thích 100% Windows & Điện thoại • Cắm là in ngay chỉ 0.5 giây • Bảo hành 1 đổi 1",
        accent = Color(0xFF047857)
    ),
    FreeAdSlide(
        badge = "QUẢN TRỊ QUÁN",
        headline = "Kiểm soát chặt Kho Xuất-Nhập-Tồn, Định lượng nguyên liệu & Lợi nhuận ròng thực tế",
        subline = "Chống thất thoát doanh thu & nguyên vật liệu • Hỗ trợ chuyển đổi mô hình Shop <-> Cafe / Sân bãi dễ dàng",
        accent = Color(0xFFB45309)
    )
)

/**
 * Thanh cảnh báo Lùi giờ hệ thống + Quảng cáo Bản Free (kèm đếm 20 HĐ/ngày) + Nhắc hạn Dùng thử / Gia hạn.
 */
@Composable
fun LicenseStatusAndAdBanner(
    onOpenLicenseDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Máy con nối vào Máy quầy phụ thuộc bản quyền của Máy chủ nên không hiển thị banner riêng
    if (AppConfig.serverType == ServerType.MAY_QUAY) return

    val status by LicenseManager.statusFlow.collectAsState()
    val scope = rememberCoroutineScope()
    var isSyncingClock by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        // 1. Cảnh báo đỏ nếu phát hiện vặn lùi đồng hồ máy tính
        if (status.isClockTampered) {
            Surface(
                color = PosColors.Rose,
                contentColor = Color.White,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.HistoryToggleOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "⛔ PHÁT HIỆN LÙI GIỜ HỆ THỐNG — TẠM KHÓA TẠO HÓA ĐƠN MỚI",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = "${status.clockTamperReason} Hãy chỉnh lại đúng Ngày/Giờ thực tế trên thiết bị.",
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.92f)
                        )
                    }
                    Button(
                        onClick = {
                            if (!isSyncingClock) {
                                isSyncingClock = true
                                scope.launch {
                                    LicenseManager.syncHttpsNetworkTimeSilently()
                                    LicenseManager.refreshStatus()
                                    isSyncingClock = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = PosColors.Rose),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(if (isSyncingClock) "Đang kiểm..." else "Kiểm tra lại", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 2. Banner Quảng cáo + Bộ đếm 20 HĐ/ngày trên Bản FREE
        if (status.showAds) {
            var adIdx by remember { mutableStateOf(0) }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(8_000L)
                    adIdx = (adIdx + 1) % freeAdSlides.size
                }
            }
            val slide = freeAdSlides[adIdx]
            val limitReached = status.maxPaidInvoicesPerDay > 0 && status.todayPaidInvoices >= status.maxPaidInvoicesPerDay

            Surface(
                color = if (limitReached) PosColors.RoseBg else slide.accent.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, if (limitReached) PosColors.Rose.copy(alpha = 0.5f) else slide.accent.copy(alpha = 0.30f)),
                modifier = Modifier.fillMaxWidth().clickable { onOpenLicenseDialog() }
            ) {
                val isFoldableCover = com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo.current.isFoldableCover
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = if (isFoldableCover) 8.dp else 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isFoldableCover) 6.dp else 10.dp)
                ) {
                    if (!isFoldableCover) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (limitReached) PosColors.Rose else slide.accent
                        ) {
                            Text(
                                text = if (limitReached) "HẾT LƯỢT FREE" else slide.badge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (limitReached) {
                                "Đã hết ${status.todayPaidInvoices}/${status.maxPaidInvoicesPerDay} hóa đơn miễn phí hôm nay — Bấm đăng ký Bản Pro!"
                            } else {
                                "Bản Free: ${status.todayPaidInvoices}/${status.maxPaidInvoicesPerDay} hóa đơn hôm nay • Nâng cấp Pro bán không giới hạn"
                            },
                            fontSize = if (isFoldableCover) 11.5.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (limitReached) PosColors.Rose else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Surface(
                        onClick = onOpenLicenseDialog,
                        shape = RoundedCornerShape(8.dp),
                        color = PosColors.Orange
                    ) {
                        Text(
                            text = if (isFoldableCover) "🔑 Pro" else "🔑 Mở Pro",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = if (isFoldableCover) 8.dp else 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        } else if (status.isTrialActive && status.trialDaysRemaining <= 5) {
            // Nhắc nhẹ khi Dùng thử Pro 14 ngày sắp hết (<= 5 ngày cuối)
            Surface(
                color = PosColors.BlueBg,
                border = BorderStroke(0.8.dp, PosColors.Blue.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth().clickable { onOpenLicenseDialog() }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "🚀 Bạn đang Dùng thử Pro 14 ngày (còn ${status.trialDaysRemaining} ngày). Hết hạn sẽ chuyển về Bản Free (${LicenseManager.FREE_MAX_INVOICES_PER_DAY} HĐ/ngày).",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PosColors.Blue,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Nhập Key Pro →",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.Orange,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        } else if (status.isInGracePeriod || (status.isPaidActive && status.daysRemaining in 1..7)) {
            Surface(
                color = PosColors.AmberBg,
                border = BorderStroke(0.8.dp, PosColors.Amber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().clickable { onOpenLicenseDialog() }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (status.isInGracePeriod) {
                            "⚠️ Bản quyền ${status.effectivePlan.title} đã đến hạn (đang trong ${status.graceDaysRemaining} ngày ân hạn). Vui lòng gia hạn để không bị giới hạn ${LicenseManager.FREE_MAX_INVOICES_PER_DAY} HĐ/ngày!"
                        } else {
                            "🔔 Bản quyền ${status.effectivePlan.title} còn ${status.daysRemaining} ngày sử dụng. Bấm để nhập mã gia hạn sớm."
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF92400E),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Gia hạn ngay →",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.Rose,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

/**
 * Hộp thoại Quản lý & Kích hoạt Bản quyền mở nhanh từ thanh Header hoặc Banner.
 */
@Composable
fun LicenseActivationDialog(
    onDismiss: () -> Unit,
    onShowFlash: (String, String) -> Unit
) {
    if (OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
        ProRegistrationDialog(
            isQuotaReachedPrompt = !LicenseManager.currentStatus.canCreateNewInvoiceToday,
            defaultStoreName = ShopPreferences.shopName,
            defaultPhone = ShopPreferences.shopHotline,
            onDismiss = onDismiss,
            onShowFlash = onShowFlash
        )
        return
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth(0.94f)
                .heightIn(max = 720.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("🔑", fontSize = 18.sp)
                        Column {
                            Text(
                                text = "Bản quyền Thiết bị & Máy chủ Pro",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = "Mã hóa ID CPU • Kích hoạt Tháng / Năm / Vĩnh viễn • Quản lý Máy con",
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LicenseManagementSection(onShowFlash = onShowFlash)
                }
            }
        }
    }
}

/**
 * Khu vực Quản lý Bản quyền đầy đủ (dùng chung cho Tab Bản quyền trong SettingScreen và Hộp thoại nhanh).
 */
@Composable
fun LicenseManagementSection(
    onShowFlash: (String, String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val status by LicenseManager.statusFlow.collectAsState()
    val registeredClients by LicenseManager.registeredClientsFlow.collectAsState()

    if (OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
        ProRegistrationContentCard(
            isQuotaReachedPrompt = !status.canCreateNewInvoiceToday,
            defaultStoreName = ShopPreferences.shopName,
            defaultPhone = ShopPreferences.shopHotline,
            onActivatedSuccess = {},
            onShowFlash = onShowFlash
        )
        return
    }

    var keyInput by remember { mutableStateOf("") }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }
    var isFeedbackError by remember { mutableStateOf(false) }
    var showQrDeviceDialog by remember { mutableStateOf(false) }
    var showTransferConfirmDialog by remember { mutableStateOf(false) }
    var showTransferSection by remember { mutableStateOf(false) }
    var generatedDeactivationCode by remember { mutableStateOf<String?>(null) }

    // 1. Tóm tắt Gói hiện tại (Material Design Card nền surface sạch, đổ bóng tự nhiên)
    val cardAccent = when {
        status.isClockTampered -> PosColors.Rose
        status.isPaidActive -> PosColors.Emerald
        status.isTrialActive -> PosColors.Blue
        else -> PosColors.Amber
    }

    PosCard(
        containerColor = MaterialTheme.colorScheme.surface,
        borderWidth = 0.dp,
        elevation = 3.5.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(cardAccent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(status.effectivePlan.emoji, fontSize = 22.sp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = status.effectivePlan.title,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            status.isPaidActive && status.effectivePlan == LicensePlan.LIFETIME ->
                                "Kích hoạt vĩnh viễn theo máy • Khách hàng: ${status.activePayload?.customer?.ifBlank { "Chính chủ" } ?: "Chính chủ"}"
                            status.isPaidActive && status.isInGracePeriod ->
                                "Đang trong thời gian ân hạn (còn ${status.graceDaysRemaining} ngày) • Mã: ${status.activePayload?.licId.orEmpty()}"
                            status.isPaidActive ->
                                "Còn ${status.daysRemaining} ngày sử dụng • Mã: ${status.activePayload?.licId.orEmpty()}"
                            status.isTrialActive ->
                                "Trải nghiệm đầy đủ tính năng Pro còn ${status.trialDaysRemaining}/14 ngày"
                            else ->
                                "Chỉ dùng SQLite trong máy • Giới hạn ${LicenseManager.FREE_MAX_INVOICES_PER_DAY} hóa đơn/ngày (Hôm nay: ${status.todayPaidInvoices}/${LicenseManager.FREE_MAX_INVOICES_PER_DAY} HĐ) • Mở Pro để bán không giới hạn"
                        },
                        fontSize = 12.sp,
                        color = PosColors.TextMuted
                    )
                }

                StatusPill(
                    text = when {
                        status.isPaidActive -> "ĐÃ KÍCH HOẠT PRO"
                        status.isTrialActive -> "TRIAL PRO 14 NGÀY"
                        else -> "GÓI FREE"
                    },
                    color = cardAccent,
                    filled = false
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LicenseMetricChip(
                    label = "Cấp quyền Máy chủ",
                    value = if (status.canSelectServer) "1 Chủ + ${LicenseRuntimeStatus.formatClientCap(status.maxClientDevices)}" else "Khóa (Chỉ SQLite máy)",
                    modifier = Modifier.weight(1f)
                )
                LicenseMetricChip(
                    label = "Hóa đơn / ngày",
                    value = if (status.maxPaidInvoicesPerDay <= 0) "Không giới hạn" else "${status.todayPaidInvoices}/${status.maxPaidInvoicesPerDay} HĐ",
                    modifier = Modifier.weight(1f)
                )
                LicenseMetricChip(
                    label = "Quảng cáo",
                    value = if (status.showAds) "Đang bật (Free)" else "Đã tắt 100%",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 2. Gom gọn Mã Thiết Bị CPU (HWID) + Kích hoạt Mã Bản Quyền (.klic) + Đổi máy vào 1 thẻ Material
    PosCard(
        containerColor = MaterialTheme.colorScheme.surface,
        borderWidth = 0.dp,
        elevation = 3.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "🖥️ Mã định danh Thiết bị / CPU & Kích hoạt Bản quyền",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Gửi mã thiết bị dưới đây cho KitSoft để nhận Key hoặc tệp .klic (cài lại Windows không mất bản quyền):",
                fontSize = 11.5.sp,
                color = PosColors.TextMuted
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(
                            text = status.deviceRequestCode,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(status.deviceRequestCode))
                        onShowFlash("ĐÃ SAO CHÉP MÃ MÁY", status.deviceRequestCode)
                    },
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Copy Mã máy", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        val reqToken = LicenseManager.buildActivationRequestToken()
                        clipboard.setText(AnnotatedString(reqToken))
                        onShowFlash("ĐÃ COPY GÓI YÊU CẦU", "Gửi chuỗi KSR1... qua Zalo để tự điền tên quán & mã máy!")
                    },
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Copy Gói .kreq", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = { showQrDeviceDialog = true },
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("QR", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            OutlinedTextField(
                value = keyInput,
                onValueChange = {
                    keyInput = it
                    feedbackMsg = null
                },
                label = { Text("Dán mã bản quyền (KSL1....) vào đây") },
                placeholder = { Text("KSL1.eyJ2IjoxLCJsaWNJZCI6...") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (feedbackMsg != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = (if (isFeedbackError) PosColors.Rose else PosColors.Emerald).copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, (if (isFeedbackError) PosColors.Rose else PosColors.Emerald).copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = feedbackMsg!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isFeedbackError) PosColors.Rose else PosColors.EmeraldDark,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val clipText = clipboard.getText()?.text.orEmpty().trim()
                        if (clipText.isNotBlank()) {
                            keyInput = clipText
                            feedbackMsg = null
                        }
                    },
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Dán", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        val content = LicensePlatform.pickLicenseFileContent()
                        if (!content.isNullOrBlank()) {
                            keyInput = content.trim()
                            LicenseManager.activateLicense(content).onSuccess { p ->
                                isFeedbackError = false
                                val planTitle = LicensePlan.fromCode(p.plan).title
                                feedbackMsg = "✅ Đã import tệp bản quyền thành công: $planTitle (1 Chủ + ${p.maxClients} Máy con)!"
                                keyInput = ""
                                onShowFlash("KÍCH HOẠT THÀNH CÔNG", planTitle)
                            }.onFailure { err ->
                                isFeedbackError = true
                                feedbackMsg = err.message ?: "Tệp bản quyền không hợp lệ!"
                            }
                        }
                    },
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Chọn file .klic", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        LicenseManager.activateLicense(keyInput).onSuccess { p ->
                            isFeedbackError = false
                            val planTitle = LicensePlan.fromCode(p.plan).title
                            feedbackMsg = "✅ Kích hoạt thành công gói $planTitle • 1 Máy chủ + ${p.maxClients} Máy con!"
                            keyInput = ""
                            onShowFlash("ĐÃ KÍCH HOẠT PRO", "$planTitle • Mã: ${p.licId}")
                        }.onFailure { err ->
                            isFeedbackError = true
                            feedbackMsg = err.message ?: "Mã bản quyền không hợp lệ!"
                        }
                    },
                    enabled = keyInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Kích hoạt Bản quyền", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            if (status.isPaidActive || generatedDeactivationCode != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                TextButton(
                    onClick = { showTransferSection = !showTransferSection },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = if (showTransferSection || generatedDeactivationCode != null) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "🔄 Đổi máy tính chủ / Chuyển Bản quyền sang máy khác",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                AnimatedVisibility(visible = showTransferSection || generatedDeactivationCode != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Khi nâng cấp sang máy tính mới: Sao lưu dữ liệu xong, bấm nút dưới đây để thu hồi bản quyền trên máy cũ và lấy 'Mã Xác Nhận Đã Hủy (KSD1...)' gửi kèm Mã máy mới cho KitSoft cấp lại miễn phí.",
                            fontSize = 11.5.sp,
                            color = PosColors.TextMuted
                        )
                        if (generatedDeactivationCode != null) {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = PosColors.Amber.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("✅ Đã hủy bản quyền trên máy cũ. Gửi mã dưới đây cho Admin để cấp sang máy mới:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Amber)
                                    SelectionContainer {
                                        Text(generatedDeactivationCode!!, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp)
                                    }
                                    Button(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(generatedDeactivationCode!!))
                                            onShowFlash("ĐÃ COPY MÃ THU HỒI", "Hãy lưu lại và gửi mã KSD1... cho nhà cung cấp!")
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Amber),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("Sao chép Mã Thu Hồi (KSD1)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = { showTransferConfirmDialog = true },
                                border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                                shape = RoundedCornerShape(9.dp)
                            ) {
                                Icon(Icons.Default.PhonelinkErase, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Hủy bản quyền trên máy này để chuyển sang máy mới", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    // 3. Quản lý Danh sách Thiết bị Máy con đã đăng ký vào Máy chủ
    PosCard(
        containerColor = MaterialTheme.colorScheme.surface,
        borderWidth = 0.dp,
        elevation = 3.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "📱 Máy con nhân viên đã đăng ký (${registeredClients.size}/${if (status.maxClientDevices >= 999) "∞" else status.maxClientDevices})",
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Khi nhân viên đổi điện thoại mới, bấm 'Gỡ máy' trên thiết bị cũ để giải phóng slot cho máy mới.",
                fontSize = 11.5.sp,
                color = PosColors.TextMuted
            )

            if (registeredClients.isEmpty()) {
                Text(
                    text = "Chưa có điện thoại máy con nào đăng ký vào Máy chủ này.",
                    fontSize = 12.sp,
                    color = PosColors.TextMuted
                )
            } else {
                registeredClients.forEach { dev ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(shape = CircleShape, color = PosColors.Emerald.copy(alpha = 0.12f), modifier = Modifier.size(32.dp)) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Smartphone, contentDescription = null, tint = PosColors.Emerald, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.deviceName, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("ID: ${dev.clientId} • IP gần nhất: ${dev.lastIp}", fontSize = 11.sp, color = PosColors.TextMuted)
                                }
                            }
                            TextButton(
                                onClick = {
                                    LicenseManager.removeRegisteredClient(dev.clientId)
                                    onShowFlash("ĐÃ GỠ MÁY CON", "Đã giải phóng slot của '${dev.deviceName}'")
                                }
                            ) {
                                Text("Gỡ máy", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQrDeviceDialog) {
        val reqToken = remember { LicenseManager.buildActivationRequestToken() }
        val qrBitmap = remember(reqToken) { LanHostPlatform.generateQrImageBitmap(reqToken, 360) }
        AlertDialog(
            onDismissRequest = { showQrDeviceDialog = false },
            title = { Text("📱 QR Yêu cầu Cấp Bản quyền", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (qrBitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = qrBitmap,
                            contentDescription = "QR HWID",
                            modifier = Modifier.size(220.dp)
                        )
                    }
                    Text(status.deviceRequestCode, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    Text("Chụp màn hình mã này gửi Zalo cho KitSoft để nhận file/mã kích hoạt.", fontSize = 12.sp, color = PosColors.TextMuted)
                }
            },
            confirmButton = {
                Button(onClick = { showQrDeviceDialog = false }) { Text("Đóng") }
            }
        )
    }

    if (showTransferConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showTransferConfirmDialog = false },
            title = { Text("⚠️ Xác nhận hủy để chuyển máy?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Sau khi xác nhận, mã bản quyền hiện tại sẽ bị khóa vĩnh viễn trên máy tính cũ này (chuyển về gói Free) và hệ thống sẽ xuất Mã Thu Hồi KSD1... để cấp sang máy tính mới của bạn.",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTransferConfirmDialog = false
                        LicenseManager.deactivateForMachineTransfer().onSuccess { code ->
                            generatedDeactivationCode = code
                            clipboard.setText(AnnotatedString(code))
                            onShowFlash("ĐÃ XUẤT MÃ CHUYỂN MÁY", "Đã tự động copy Mã Thu Hồi KSD1 vào bộ nhớ tạm!")
                        }.onFailure { err ->
                            isFeedbackError = true
                            feedbackMsg = err.message
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) {
                    Text("Xác nhận Hủy & Lấy Mã", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showTransferConfirmDialog = false }) { Text("Giữ lại") }
            }
        )
    }
}

@Composable
private fun LicenseMetricChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 10.5.sp, color = PosColors.TextMuted)
            Text(value, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Hộp thoại Đăng ký Bản Pro & Tự động Khôi phục Bản quyền từ Firebase Cloud:
 *  - Bật tự động khi người dùng chạm giới hạn 10 hóa đơn/ngày của Bản Free (hoặc mở từ Banner / Cài đặt).
 *  - Gửi kèm Tên đăng ký + SĐT + Mã thiết bị tự sinh (mã hóa đầu-cuối ECIES P-256) về Firebase.
 *  - Hỗ trợ kiểm tra & tự động khôi phục License Pro kể cả sau khi gỡ ứng dụng ra cài lại trên cùng thiết bị.
 */
@Composable
fun ProRegistrationDialog(
    isQuotaReachedPrompt: Boolean = false,
    defaultStoreName: String = "",
    defaultPhone: String = "",
    onDismiss: () -> Unit,
    onShowFlash: (String, String) -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogH = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)
    val status by LicenseManager.statusFlow.collectAsState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = 540.dp)
                .fillMaxWidth(0.95f)
                .heightIn(max = maxDialogH),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val headerBg = when {
                    status.isPaidActive -> PosColors.Emerald
                    isQuotaReachedPrompt -> PosColors.Rose
                    else -> Color(0xFF1E3A8A)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerBg)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = when {
                                status.isPaidActive -> "👑"
                                isQuotaReachedPrompt -> "🔒"
                                else -> "🚀"
                            },
                            fontSize = 20.sp
                        )
                        Column {
                            Text(
                                text = when {
                                    status.isPaidActive -> "Đã kích hoạt Bản quyền Pro"
                                    isQuotaReachedPrompt -> "Đã hết 10 hóa đơn miễn phí hôm nay"
                                    else -> "Đăng ký Bản Pro — Bán không giới hạn"
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (status.isPaidActive) {
                                    "Bán & in không giới hạn • Tự khôi phục khi cài lại trên máy này"
                                } else {
                                    "Nâng cấp Bản Pro để tạo & in hóa đơn không giới hạn mỗi ngày"
                                },
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ProRegistrationContentCard(
                        isQuotaReachedPrompt = isQuotaReachedPrompt,
                        defaultStoreName = defaultStoreName,
                        defaultPhone = defaultPhone,
                        onActivatedSuccess = onDismiss,
                        onShowFlash = onShowFlash
                    )
                }
            }
        }
    }
}

@Composable
fun ProRegistrationContentCard(
    isQuotaReachedPrompt: Boolean,
    defaultStoreName: String,
    defaultPhone: String,
    onActivatedSuccess: () -> Unit,
    onShowFlash: (String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val status by LicenseManager.statusFlow.collectAsState()
    val loggedInAccount by LicenseCloudService.accountStateFlow.collectAsState()

    // Nếu người dùng vào thẳng chế độ Khách (chưa đăng nhập Email/SĐT), hỗ trợ Đăng nhập / Tạo tài khoản ngay tại đây
    var authIsRegister by remember { mutableStateOf(true) }
    var accountInput by remember(loggedInAccount?.displayIdentifier) {
        mutableStateOf(loggedInAccount?.displayIdentifier?.ifBlank { null } ?: defaultPhone.trim())
    }
    var passwordInput by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }

    var customerName by remember(loggedInAccount?.shopName) {
        mutableStateOf(
            loggedInAccount?.shopName?.ifBlank { null }
                ?: defaultStoreName.trim().ifBlank {
                    if (ShopPreferences.hasCustomShopName) ShopPreferences.shopName.trim() else ""
                }
        )
    }
    var preferredPlan by remember(loggedInAccount?.preferredPlan) {
        mutableStateOf(loggedInAccount?.preferredPlan?.ifBlank { "YEARLY" } ?: "YEARLY")
    }

    var isBusy by remember { mutableStateOf(false) }
    var cloudMessage by remember { mutableStateOf<String?>(null) }
    var isCloudError by remember { mutableStateOf(false) }
    var pendingTransferInfo by remember {
        mutableStateOf<AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation?>(null)
    }

    // 1. Thẻ tóm tắt trạng thái Bản quyền hiện tại
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            status.isPaidActive -> PosColors.Emerald.copy(alpha = 0.10f)
            isQuotaReachedPrompt -> PosColors.Rose.copy(alpha = 0.08f)
            else -> Color(0xFFEFF6FF)
        },
        border = BorderStroke(
            1.dp,
            when {
                status.isPaidActive -> PosColors.Emerald.copy(alpha = 0.45f)
                isQuotaReachedPrompt -> PosColors.Rose.copy(alpha = 0.45f)
                else -> Color(0xFF93C5FD)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (status.isPaidActive) {
                Text(
                    text = "👑 ${status.effectivePlan.title}",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PosColors.EmeraldDark
                )
                Text(
                    text = buildString {
                        if (status.effectivePlan == LicensePlan.LIFETIME) {
                            append("Kích hoạt Vĩnh viễn")
                        } else {
                            append("Còn ${status.daysRemaining} ngày sử dụng")
                        }
                        if (loggedInAccount != null) {
                            append(" • Tài khoản: ${loggedInAccount!!.displayIdentifier}")
                        }
                    },
                    fontSize = 12.sp,
                    color = PosColors.TextSecondary
                )
            } else {
                Text(
                    text = "Hôm nay đã dùng: ${status.todayPaidInvoices}/${LicenseManager.FREE_MAX_INVOICES_PER_DAY} hóa đơn miễn phí",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isQuotaReachedPrompt) PosColors.Rose else Color(0xFF1E3A8A)
                )
                Text(
                    text = "• Bán & in hóa đơn KHÔNG GIỚI HẠN mỗi ngày\n" +
                        "• Quản lý bằng Số điện thoại / Email — dễ dàng chuyển sang máy khác khi đổi điện thoại\n" +
                        "• Tắt dòng quảng cáo bản miễn phí trên chân phiếu in",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = PosColors.TextSecondary
                )
            }
        }
    }

    // 2. Thẻ Tài khoản Email / Số điện thoại đang liên kết
    if (loggedInAccount != null) {
        val acc = loggedInAccount!!
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "👤 Tài khoản: ${acc.displayIdentifier}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Thiết bị này: ${LicensePlatform.deviceDisplayLabel} • Đổi máy tháng này: ${acc.transferCountThisMonth}/${LicenseManager.MAX_DEVICE_TRANSFERS_PER_MONTH}",
                        fontSize = 11.sp,
                        color = PosColors.TextMuted
                    )
                }
                TextButton(
                    onClick = {
                        if (!isBusy) {
                            LicenseCloudService.logoutCloudAccount()
                            passwordInput = ""
                            pendingTransferInfo = null
                            cloudMessage = null
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Đổi TK", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose, maxLines = 1, softWrap = false)
                }
            }
        }

        // Khối xác nhận chuyển thiết bị nếu tài khoản đang giữ Pro ở máy khác
        val transferPrompt = pendingTransferInfo
        if (transferPrompt != null) {
            val remain = (transferPrompt.maxTransfersPerMonth - transferPrompt.usedTransfersThisMonth).coerceAtLeast(0)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PosColors.Amber.copy(alpha = 0.12f),
                border = BorderStroke(1.2.dp, PosColors.Amber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "🔄 Tài khoản đang kích hoạt trên: ${transferPrompt.currentActiveDeviceLabel}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF92400E)
                    )
                    Text(
                        text = "Chuyển bản quyền sang thiết bị này sẽ tự động đưa máy cũ về bản Free (Còn $remain/${transferPrompt.maxTransfersPerMonth} lượt chuyển tháng này).",
                        fontSize = 12.sp,
                        color = PosColors.TextSecondary
                    )
                    Button(
                        onClick = {
                            if (isBusy) return@Button
                            isBusy = true
                            cloudMessage = null
                            scope.launch {
                                val res = LicenseCloudService.confirmTransferLicenseToThisDevice()
                                isBusy = false
                                res.onSuccess { p ->
                                    pendingTransferInfo = null
                                    val planTitle = LicensePlan.fromCode(p.plan).title
                                    onShowFlash("🎉 ĐÃ CHUYỂN BẢN QUYỀN", "$planTitle đã kích hoạt trên thiết bị này!")
                                    onActivatedSuccess()
                                }.onFailure { err ->
                                    isCloudError = true
                                    cloudMessage = err.message ?: "Không thể chuyển thiết bị!"
                                }
                            }
                        },
                        enabled = !isBusy && remain > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(42.dp)
                    ) {
                        Icon(Icons.Default.PhonelinkSetup, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Chuyển Bản quyền Pro sang máy này", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        if (!status.isPaidActive && pendingTransferInfo == null) {
            PosCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderWidth = 1.dp,
                elevation = 2.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "📝 Gửi yêu cầu kích hoạt Bản Pro",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    OutlinedTextField(
                        value = customerName,
                        onValueChange = {
                            customerName = it
                            cloudMessage = null
                        },
                        label = { Text("Tên cửa hàng / Người đăng ký (*)") },
                        placeholder = { Text("VD: Cửa hàng Minh Phát") },
                        leadingIcon = { Icon(Icons.Default.Storefront, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    PlanChoiceRow(
                        preferredPlan = preferredPlan,
                        onSelect = { preferredPlan = it }
                    )

                    Button(
                        onClick = {
                            if (isBusy) return@Button
                            isBusy = true
                            cloudMessage = null
                            scope.launch {
                                val res = LicenseCloudService.submitProRegistrationForCurrentAccount(
                                    customerName = customerName,
                                    contactPhone = if (!acc.displayIdentifier.contains("@")) acc.displayIdentifier else defaultPhone,
                                    preferredPlan = preferredPlan
                                )
                                isBusy = false
                                res.onSuccess {
                                    isCloudError = false
                                    cloudMessage = "✅ Đã gửi đăng ký Pro cho tài khoản '${acc.displayIdentifier}'! Sau khi được kích hoạt, bấm 'Kiểm tra & Nhận Bản quyền' bên dưới."
                                    onShowFlash("ĐÃ GỬI ĐĂNG KÝ PRO", "Tài khoản: ${acc.displayIdentifier}")
                                }.onFailure { err ->
                                    isCloudError = true
                                    cloudMessage = err.message ?: "Không gửi được đăng ký. Vui lòng kiểm tra Internet!"
                                }
                            }
                        },
                        enabled = !isBusy && customerName.trim().length >= 2,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (acc.hasSubmittedProRequest) "Gửi lại yêu cầu đăng ký Pro" else "Gửi đăng ký Bản Pro",
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Nút Kiểm tra / Nhận bản quyền hoặc Chuyển máy cho tài khoản đang đăng nhập
        OutlinedButton(
            onClick = {
                if (isBusy) return@OutlinedButton
                isBusy = true
                cloudMessage = null
                scope.launch {
                    val res = LicenseCloudService.refreshCurrentAccountLicenseStatus()
                    isBusy = false
                    res.onSuccess { outcome ->
                        when (outcome) {
                            is AccountAuthSyncOutcome.ActivatedProOnThisDevice -> {
                                isCloudError = false
                                cloudMessage = "🎉 Đã kích hoạt ${outcome.planTitle} trên thiết bị này!"
                                onShowFlash("🎉 ĐÃ KÍCH HOẠT BẢN PRO", outcome.planTitle)
                                onActivatedSuccess()
                            }
                            is AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation -> {
                                pendingTransferInfo = outcome
                            }
                            is AccountAuthSyncOutcome.LoggedInFreeTier -> {
                                isCloudError = true
                                cloudMessage = "Tài khoản '${outcome.displayIdentifier}' hiện chưa có gói Pro nào được duyệt. Vui lòng gửi đăng ký hoặc chờ Quản trị viên kích hoạt!"
                            }
                        }
                    }.onFailure { err ->
                        isCloudError = true
                        cloudMessage = err.message ?: "Không kiểm tra được trạng thái tài khoản."
                    }
                }
            },
            enabled = !isBusy,
            border = BorderStroke(1.3.dp, PosColors.Emerald),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
            Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Kiểm tra & Nhận Bản quyền Pro", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
        }
    } else {
        // Người dùng chưa đăng nhập tài khoản (vào bằng chế độ Free nhanh) -> Đăng ký hoặc Đăng nhập ngay tại chỗ
        PosCard(
            containerColor = MaterialTheme.colorScheme.surface,
            borderWidth = 1.dp,
            elevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = {
                            authIsRegister = true
                            cloudMessage = null
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (authIsRegister) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.weight(1f).height(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text(
                                text = "Đăng ký Pro mới",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (authIsRegister) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            authIsRegister = false
                            cloudMessage = null
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (!authIsRegister) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.weight(1f).height(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text(
                                text = "Đã có TK Pro / Đổi máy",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!authIsRegister) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (authIsRegister) {
                    OutlinedTextField(
                        value = customerName,
                        onValueChange = {
                            customerName = it
                            cloudMessage = null
                        },
                        label = { Text("Tên cửa hàng / Người đăng ký (*)") },
                        placeholder = { Text("VD: Cửa hàng Minh Phát") },
                        leadingIcon = { Icon(Icons.Default.Storefront, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = accountInput,
                    onValueChange = {
                        accountInput = it
                        cloudMessage = null
                    },
                    label = { Text("Số điện thoại hoặc Email (*)") },
                    placeholder = { Text("0909123456 hoặc email@gmail.com") },
                    leadingIcon = { Icon(Icons.Default.AccountCircle, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = {
                        passwordInput = it
                        cloudMessage = null
                    },
                    label = { Text("Mật khẩu quản lý bản quyền (>= 6 ký tự)") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPwd = !showPwd }) {
                            Icon(
                                imageVector = if (showPwd) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (authIsRegister) {
                    PlanChoiceRow(
                        preferredPlan = preferredPlan,
                        onSelect = { preferredPlan = it }
                    )
                }

                Button(
                    onClick = {
                        if (isBusy) return@Button
                        isBusy = true
                        cloudMessage = null
                        scope.launch {
                            val authRes = LicenseCloudService.authenticateOrRegisterAccount(
                                rawIdentifier = accountInput,
                                password = passwordInput,
                                shopNameInput = customerName,
                                isRegisterMode = authIsRegister
                            )
                            authRes.onSuccess { outcome ->
                                when (outcome) {
                                    is AccountAuthSyncOutcome.ActivatedProOnThisDevice -> {
                                        isBusy = false
                                        onShowFlash("🎉 ĐÃ KÍCH HOẠT PRO", outcome.planTitle)
                                        onActivatedSuccess()
                                    }
                                    is AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation -> {
                                        isBusy = false
                                        pendingTransferInfo = outcome
                                    }
                                    is AccountAuthSyncOutcome.LoggedInFreeTier -> {
                                        if (authIsRegister) {
                                            val cleanName = customerName.trim().ifBlank { outcome.displayIdentifier }
                                            val regRes = LicenseCloudService.submitProRegistrationForCurrentAccount(
                                                customerName = cleanName,
                                                contactPhone = if (!outcome.displayIdentifier.contains("@")) outcome.displayIdentifier else defaultPhone,
                                                preferredPlan = preferredPlan
                                            )
                                            isBusy = false
                                            regRes.onSuccess {
                                                isCloudError = false
                                                cloudMessage = "✅ Đã tạo tài khoản '${outcome.displayIdentifier}' & gửi đăng ký Pro! Sau khi được duyệt, bấm 'Kiểm tra & Nhận Bản quyền Pro' ở trên."
                                                onShowFlash("ĐÃ GỬI ĐĂNG KÝ PRO", "Tài khoản: ${outcome.displayIdentifier}")
                                            }.onFailure { err ->
                                                isCloudError = true
                                                cloudMessage = err.message ?: "Đã tạo tài khoản nhưng chưa gửi được yêu cầu nâng cấp."
                                            }
                                        } else {
                                            isBusy = false
                                            isCloudError = true
                                            cloudMessage = "Tài khoản '${outcome.displayIdentifier}' hiện đang ở gói Free (chưa kích hoạt gói Pro)."
                                        }
                                    }
                                }
                            }.onFailure { err ->
                                isBusy = false
                                isCloudError = true
                                cloudMessage = err.message ?: "Không thể xác thực tài khoản!"
                            }
                        }
                    },
                    enabled = !isBusy && accountInput.trim().length >= 5 && passwordInput.trim().length >= 6 && (!authIsRegister || customerName.trim().length >= 2),
                    colors = ButtonDefaults.buttonColors(containerColor = if (authIsRegister) Color(0xFF2563EB) else PosColors.Emerald),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(17.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Đang xử lý...", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    } else {
                        Icon(
                            imageVector = if (authIsRegister) Icons.Default.Send else Icons.Default.Login,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (authIsRegister) "Tạo Tài khoản & Gửi đăng ký Pro" else "Đăng nhập & Nhận Bản quyền",
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }

    if (cloudMessage != null) {
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = (if (isCloudError) PosColors.Rose else PosColors.Emerald).copy(alpha = 0.10f),
            border = BorderStroke(1.dp, (if (isCloudError) PosColors.Rose else PosColors.Emerald).copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = cloudMessage!!,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (isCloudError) PosColors.Rose else PosColors.EmeraldDark,
                modifier = Modifier.padding(10.dp)
            )
        }
    }
}

@Composable
private fun PlanChoiceRow(
    preferredPlan: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val planChoices = listOf(
            "MONTHLY" to "📅 Tháng",
            "YEARLY" to "⭐ Năm",
            "LIFETIME" to "👑 Vĩnh viễn"
        )
        planChoices.forEach { (code, title) ->
            val selected = preferredPlan == code
            Surface(
                onClick = { onSelect(code) },
                shape = RoundedCornerShape(8.dp),
                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.weight(1f).height(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(
                        text = title,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
