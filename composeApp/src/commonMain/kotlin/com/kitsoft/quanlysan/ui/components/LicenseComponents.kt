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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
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
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.license.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.PosCard
import com.kitsoft.quanlysan.ui.design.StatusPill
import kotlinx.coroutines.launch

/**
 * Thanh thông báo vận hành tài khoản & đồng hồ hệ thống (không chứa quảng cáo hay lời mời mua gói trong ứng dụng).
 */
@Composable
fun LicenseStatusAndAdBanner(
    onOpenLicenseDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (AppConfig.serverType == ServerType.MAY_QUAY) return

    val status by LicenseManager.statusFlow.collectAsState()
    val scope = rememberCoroutineScope()
    var isSyncingClock by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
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
                            text = "⛔ SAI LỆCH NGÀY GIỜ HỆ THỐNG — TẠM KHÓA TẠO HÓA ĐƠN MỚI",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${status.clockTamperReason} Vui lòng chỉnh lại đúng Ngày/Giờ thực tế trên thiết bị.",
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
                        Text(
                            text = if (isSyncingClock) "Đang kiểm..." else "Kiểm tra lại",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        } else if (status.isInGracePeriod || (status.isPaidActive && status.daysRemaining in 1..5)) {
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
                            "⚠️ Tài khoản đang trong thời gian ân hạn (${status.graceDaysRemaining} ngày). Bấm để đồng bộ trạng thái tài khoản."
                        } else {
                            "🔔 Thời hạn sử dụng còn ${status.daysRemaining} ngày. Bấm để kiểm tra & đồng bộ tài khoản."
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF92400E),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Đồng bộ →",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.EmeraldDark,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

/**
 * Hộp thoại Quản lý Tài khoản & Thiết bị mở nhanh từ Header.
 */
@Composable
fun LicenseActivationDialog(
    onDismiss: () -> Unit,
    onShowFlash: (String, String) -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogH = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.STANDARD.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .heightIn(max = maxDialogH)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Text(
                            text = "Tài khoản & Thiết bị",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LicenseManagementSection(
                        onShowFlash = onShowFlash,
                        onLoggedOut = onDismiss
                    )
                }
            }
        }
    }
}

/**
 * Tương thích ngược với các điểm gọi cũ (chuyển toàn bộ về hộp thoại Tài khoản & Thiết bị chuẩn B2B).
 */
@Composable
fun ProRegistrationDialog(
    isQuotaReachedPrompt: Boolean = false,
    defaultStoreName: String = "",
    defaultPhone: String = "",
    onDismiss: () -> Unit,
    onShowFlash: (String, String) -> Unit
) {
    LicenseActivationDialog(
        onDismiss = onDismiss,
        onShowFlash = onShowFlash
    )
}

@Composable
fun ProRegistrationContentCard(
    isQuotaReachedPrompt: Boolean,
    defaultStoreName: String,
    defaultPhone: String,
    onActivatedSuccess: () -> Unit,
    onShowFlash: (String, String) -> Unit
) {
    LicenseManagementSection(
        onShowFlash = onShowFlash,
        onLoggedOut = onActivatedSuccess
    )
}

/**
 * Khu vực Quản lý Tài khoản & Thiết bị (dùng trong Cài đặt -> Hệ thống và Hộp thoại tài khoản).
 */
@Composable
fun LicenseManagementSection(
    onShowFlash: (String, String) -> Unit,
    onLoggedOut: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val status by LicenseManager.statusFlow.collectAsState()
    val loggedInAccount by LicenseCloudService.accountStateFlow.collectAsState()
    val registeredClients by LicenseManager.registeredClientsFlow.collectAsState()

    var isSyncing by remember { mutableStateOf(false) }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    var isSyncError by remember { mutableStateOf(false) }
    var pendingTransferInfo by remember {
        mutableStateOf<AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation?>(null)
    }
    var showChangePasswordDialog by remember { mutableStateOf(false) }

    val cardAccent = when {
        status.isClockTampered -> PosColors.Rose
        status.isPaidActive -> PosColors.Emerald
        else -> MaterialTheme.colorScheme.primary
    }

    // 1. Thẻ thông tin Tài khoản & Trạng thái sử dụng
    PosCard(
        containerColor = MaterialTheme.colorScheme.surface,
        borderWidth = 0.dp,
        elevation = 3.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = cardAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val rawAccountLabel = loggedInAccount?.displayIdentifier?.ifBlank { null }
                        ?: SessionManager.currentUser?.tenDangNhap?.ifBlank { null }
                        ?: "Tài khoản nội bộ"
                    val accountLabel = AppConfig.maskSensitivePhoneForDisplay(rawAccountLabel)
                    Text(
                        text = accountLabel,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val shopTitle = loggedInAccount?.shopName?.trim().orEmpty()
                    if (shopTitle.isNotBlank() && !shopTitle.equals(accountLabel, ignoreCase = true)) {
                        Text(
                            text = shopTitle,
                            fontSize = 12.5.sp,
                            color = PosColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                StatusPill(
                    text = when {
                        status.isClockTampered -> "LỆCH GIỜ"
                        status.isPaidActive && status.effectivePlan == LicensePlan.LIFETIME -> "VĨNH VIỄN"
                        status.isPaidActive -> "CÒN ${status.daysRemaining} NGÀY"
                        else -> "ĐANG KẾT NỐI"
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
                AccountMetricChip(
                    label = "Thiết bị hiện tại",
                    value = LicensePlatform.deviceDisplayLabel,
                    modifier = Modifier.weight(1.2f)
                )
                if (!OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
                    AccountMetricChip(
                        label = "Máy con nội bộ",
                        value = "1 Chủ + ${LicenseRuntimeStatus.formatClientCap(status.maxClientDevices)}",
                        modifier = Modifier.weight(1f)
                    )
                }
                if (loggedInAccount != null) {
                    val maxQuota = loggedInAccount!!.maxTransfersPerMonth.takeIf { it > 0 }
                        ?: LicenseManager.MAX_DEVICE_TRANSFERS_PER_MONTH
                    AccountMetricChip(
                        label = "Đổi máy tháng này",
                        value = "${loggedInAccount!!.transferCountThisMonth}/$maxQuota",
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }

            val transferPrompt = pendingTransferInfo
            if (transferPrompt != null) {
                val remain = (transferPrompt.maxTransfersPerMonth - transferPrompt.usedTransfersThisMonth).coerceAtLeast(0)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = PosColors.Amber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, PosColors.Amber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Tài khoản đang đăng nhập trên: ${transferPrompt.currentActiveDeviceLabel}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF92400E)
                        )
                        Text(
                            text = "Chuyển phiên sang máy này sẽ tự động đăng xuất thiết bị cũ (Còn $remain/${transferPrompt.maxTransfersPerMonth} lượt trong tháng).",
                            fontSize = 12.sp,
                            color = PosColors.TextSecondary
                        )
                        if (remain <= 0) {
                            Text(
                                text = "Tài khoản đã hết lượt đổi thiết bị tháng này. Vui lòng liên hệ Quản trị viên để đặt lại hoặc tăng thêm lượt.",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PosColors.Rose
                            )
                        }
                        Button(
                            onClick = {
                                if (isSyncing) return@Button
                                isSyncing = true
                                syncMessage = null
                                scope.launch {
                                    val res = LicenseCloudService.confirmTransferLicenseToThisDevice()
                                    isSyncing = false
                                    res.onSuccess {
                                        pendingTransferInfo = null
                                        isSyncError = false
                                        syncMessage = "✅ Đã chuyển phiên sử dụng sang thiết bị này!"
                                        onShowFlash("ĐÃ CHUYỂN THIẾT BỊ", "Tài khoản đã đồng bộ trên thiết bị này.")
                                    }.onFailure { err ->
                                        isSyncError = true
                                        syncMessage = err.message ?: "Không thể chuyển thiết bị!"
                                    }
                                }
                            },
                            enabled = !isSyncing && remain > 0,
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.fillMaxWidth().height(40.dp)
                        ) {
                            Text("Chuyển sang máy này", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            if (syncMessage != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = (if (isSyncError) PosColors.Rose else PosColors.Emerald).copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, (if (isSyncError) PosColors.Rose else PosColors.Emerald).copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = syncMessage!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSyncError) PosColors.Rose else PosColors.EmeraldDark,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (loggedInAccount != null) {
                    OutlinedButton(
                        onClick = {
                            if (isSyncing) return@OutlinedButton
                            isSyncing = true
                            syncMessage = null
                            scope.launch {
                                val res = LicenseCloudService.refreshCurrentAccountLicenseStatus()
                                isSyncing = false
                                res.onSuccess { outcome ->
                                    when (outcome) {
                                        is AccountAuthSyncOutcome.ActivatedProOnThisDevice -> {
                                            isSyncError = false
                                            syncMessage = "✅ Đã đồng bộ trạng thái tài khoản thành công!"
                                            onShowFlash("ĐỒNG BỘ THÀNH CÔNG", outcome.planTitle)
                                        }
                                        is AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation -> {
                                            pendingTransferInfo = outcome
                                        }
                                        is AccountAuthSyncOutcome.LoggedInFreeTier -> {
                                            isSyncError = true
                                            syncMessage = "Tài khoản hiện chưa có gói sử dụng đang hoạt động hoặc đã hết hạn."
                                        }
                                    }
                                }.onFailure { err ->
                                    isSyncError = true
                                    syncMessage = err.message ?: "Không đồng bộ được tài khoản."
                                }
                            }
                        },
                        enabled = !isSyncing,
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f).height(38.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (isSyncing) "Đang đồng bộ..." else "Đồng bộ",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    OutlinedButton(
                        onClick = { showChangePasswordDialog = true },
                        enabled = !isSyncing,
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f).height(38.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Đổi mật khẩu",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        LicenseCloudService.logoutCloudAccount()
                        SessionManager.logout()
                        onLoggedOut?.invoke()
                    },
                    enabled = !isSyncing,
                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.weight(0.95f).height(38.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Đăng xuất",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    // 2. Danh sách Máy con nhân viên (chỉ hiển thị trên Máy quầy hỗ trợ LAN Server)
    if (!OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE && LanHostPlatform.canHostServer) {
        PosCard(
            containerColor = MaterialTheme.colorScheme.surface,
            borderWidth = 0.dp,
            elevation = 2.5.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "📱 Máy con nhân viên đã kết nối (${registeredClients.size}/${if (status.maxClientDevices >= 999) "∞" else status.maxClientDevices})",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                if (registeredClients.isEmpty()) {
                    Text(
                        text = "Chưa có điện thoại máy con nào đăng ký vào Máy quầy này.",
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
                                    Surface(shape = CircleShape, color = PosColors.Emerald.copy(alpha = 0.12f), modifier = Modifier.size(30.dp)) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Smartphone, contentDescription = null, tint = PosColors.Emerald, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dev.deviceName, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("IP: ${dev.lastIp}", fontSize = 11.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        LicenseManager.removeRegisteredClient(dev.clientId)
                                        onShowFlash("ĐÃ GỠ MÁY CON", "Đã giải phóng thiết bị '${dev.deviceName}'")
                                    }
                                ) {
                                    Text("Gỡ máy", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 2b. Chính sách Quyền riêng tư & Quản lý dữ liệu tài khoản trên thiết bị (tuân thủ Apple App Store 5.1.1)
    var showDataAndPrivacyDialog by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(
            onClick = {
                com.kitsoft.quanlysan.update.AppUpdatePlatform.openExternalUrl(
                    "https://ledpcct-source.github.io/BanLe/privacy/"
                )
            },
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = "Chính sách Quyền riêng tư",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(
            onClick = { showDataAndPrivacyDialog = true },
            colors = ButtonDefaults.textButtonColors(contentColor = PosColors.TextSecondary),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = "Dữ liệu & Hủy tài khoản",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (showDataAndPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showDataAndPrivacyDialog = false },
            title = {
                Text("Quản lý dữ liệu & Hủy tài khoản", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "• Toàn bộ hóa đơn, thực đơn và tồn kho của cửa hàng được lưu cục bộ (SQLite Offline) ngay trên thiết bị này.",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                    Text(
                        text = "• Bạn có thể bấm 'Đăng xuất & Gỡ phiên trên máy này' để xóa ngay phiên đăng nhập tài khoản khỏi thiết bị.",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                    Text(
                        text = "• Đối với tài khoản doanh nghiệp (B2B) đã cấp phát, nếu muốn hủy vĩnh viễn hồ sơ tài khoản trên đám mây xác thực, vui lòng gửi yêu cầu tới Quản trị viên hệ thống hoặc email hỗ trợ: support@kitsoft.vn (xử lý trong tối đa 72 giờ làm việc).",
                        fontSize = 12.sp,
                        color = PosColors.TextSecondary,
                        lineHeight = 17.5.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDataAndPrivacyDialog = false
                        LicenseCloudService.logoutCloudAccount()
                        SessionManager.logout()
                        onLoggedOut?.invoke()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) {
                    Text("Đăng xuất & Gỡ phiên", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDataAndPrivacyDialog = false }) {
                    Text("Đóng", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // 3. Cấu hình tệp Offline dành riêng cho kỹ thuật viên ở môi trường Dev/Test (ẩn hoàn toàn trên iOS & Production)
    if (!AppConfig.HIDE_DEV_DIAGNOSTICS_UI) {
        var showOfflineTechBox by remember { mutableStateOf(false) }
        var offlineKeyInput by remember { mutableStateOf("") }
        var offlineMsg by remember { mutableStateOf<String?>(null) }

        PosCard(
            containerColor = MaterialTheme.colorScheme.surface,
            borderWidth = 0.dp,
            elevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { showOfflineTechBox = !showOfflineTechBox },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🛠️ Cấu hình tệp Offline kỹ thuật (.klic)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = PosColors.TextSecondary
                    )
                    Icon(
                        imageVector = if (showOfflineTechBox) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = PosColors.TextSecondary
                    )
                }

                AnimatedVisibility(visible = showOfflineTechBox) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SelectionContainer(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = status.deviceRequestCode,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(status.deviceRequestCode))
                                    onShowFlash("ĐÃ SAO CHÉP MÃ THIẾT BỊ", status.deviceRequestCode)
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("Copy mã", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }

                        OutlinedTextField(
                            value = offlineKeyInput,
                            onValueChange = { offlineKeyInput = it; offlineMsg = null },
                            label = { Text("Chuỗi cấu hình Offline") },
                            maxLines = 3,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (offlineMsg != null) {
                            Text(offlineMsg!!, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val content = LicensePlatform.pickLicenseFileContent()
                                    if (!content.isNullOrBlank()) {
                                        LicenseManager.activateLicense(content).onSuccess { p ->
                                            offlineMsg = "✅ Đã nạp tệp thành công (${p.licId})"
                                            onShowFlash("ĐÃ NẠP CẤU HÌNH", p.licId)
                                        }.onFailure { err ->
                                            offlineMsg = "⛔ ${err.message}"
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Chọn file .klic", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = {
                                    LicenseManager.activateLicense(offlineKeyInput).onSuccess { p ->
                                        offlineKeyInput = ""
                                        offlineMsg = "✅ Đã nạp cấu hình (${p.licId})"
                                        onShowFlash("ĐÃ NẠP CẤU HÌNH", p.licId)
                                    }.onFailure { err ->
                                        offlineMsg = "⛔ ${err.message}"
                                    }
                                },
                                enabled = offlineKeyInput.isNotBlank(),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Áp dụng", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChangePasswordDialog) {
        AccountChangePasswordDialog(
            onDismiss = { showChangePasswordDialog = false },
            onSuccess = {
                showChangePasswordDialog = false
                onShowFlash("ĐÃ ĐỔI MẬT KHẨU", "Mật khẩu tài khoản đã được cập nhật.")
            }
        )
    }
}

@Composable
private fun AccountMetricChip(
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
            Text(label, fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AccountChangePasswordDialog(
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogH = (windowInfo.heightDp * 0.95f).coerceAtLeast(320.dp)

    var currentPwd by remember { mutableStateOf("") }
    var newPwd by remember { mutableStateOf("") }
    var confirmPwd by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errText by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            modifier = Modifier
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.COMPACT.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .heightIn(max = maxDialogH)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Đổi mật khẩu tài khoản",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = currentPwd,
                    onValueChange = { currentPwd = it; errText = null },
                    label = { Text("Mật khẩu hiện tại") },
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = newPwd,
                    onValueChange = { newPwd = it; errText = null },
                    label = { Text("Mật khẩu mới (>= 6 ký tự)") },
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPwd = !showPwd }) {
                            Icon(
                                imageVector = if (showPwd) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = confirmPwd,
                    onValueChange = { confirmPwd = it; errText = null },
                    label = { Text("Nhập lại mật khẩu mới") },
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (errText != null) {
                    Text(errText!!, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Hủy", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            val oldClean = currentPwd.trim()
                            val p1 = newPwd.trim()
                            val p2 = confirmPwd.trim()
                            when {
                                oldClean.length < 6 -> errText = "Vui lòng nhập mật khẩu hiện tại!"
                                p1.length < 6 -> errText = "Mật khẩu mới phải từ 6 ký tự trở lên!"
                                p1 != p2 -> errText = "Mật khẩu nhập lại không khớp!"
                                p1 == oldClean -> errText = "Mật khẩu mới phải khác mật khẩu hiện tại!"
                                else -> {
                                    isSaving = true
                                    errText = null
                                    scope.launch {
                                        val res = LicenseCloudService.changeAccountPassword(oldClean, p1)
                                        isSaving = false
                                        res.onSuccess {
                                            onSuccess()
                                        }.onFailure { err ->
                                            errText = err.message ?: "Không thể đổi mật khẩu!"
                                        }
                                    }
                                }
                            }
                        },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (isSaving) "Đang lưu..." else "Lưu mật khẩu",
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
