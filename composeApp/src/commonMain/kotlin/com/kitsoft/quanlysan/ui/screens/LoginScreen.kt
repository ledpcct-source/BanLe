package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import banle.composeapp.generated.resources.Res
import banle.composeapp.generated.resources.icon_app
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessPresetLoader
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.data.network.AuthApiClient
import com.kitsoft.quanlysan.license.AccountAuthSyncOutcome
import com.kitsoft.quanlysan.license.LicenseCloudService
import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.components.FirstLoginSampleOnboardingDialog
import com.kitsoft.quanlysan.ui.components.MayQuayConnectFields
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.painterResource

/**
 * Màn hình Đăng nhập B2B chuẩn chính sách App Store & Google Play:
 *  - Hiển thị logo ứng dụng `icon_app`.
 *  - Xác thực tài khoản chủ cửa hàng (SĐT / Email + Mật khẩu) và hỗ trợ đổi mật khẩu lần đầu.
 *  - Trên ứng dụng điện thoại (`!LanHostPlatform.canHostServer`): hỗ trợ tài khoản con (mã nhân viên nội bộ,
 *    không bắt buộc là SĐT/Email) kèm nút "Đăng nhập với tư cách Máy con" để mở ngay quét mã vạch / QR kết nối Máy chủ.
 */
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val isMobileApp = !LanHostPlatform.canHostServer
    val rememberedAccount by LicenseCloudService.accountStateFlow.collectAsState()
    val licenseStatus by LicenseManager.statusFlow.collectAsState()

    var accountInput by remember {
        mutableStateOf(
            if (isMobileApp && AppConfig.serverType == ServerType.MAY_QUAY && SessionManager.savedUsername.isNotBlank()) {
                SessionManager.savedUsername
            } else {
                rememberedAccount?.displayIdentifier.orEmpty()
            }
        )
    }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var rememberAutoLogin by remember { mutableStateOf(true) }

    var isSubmitting by remember { mutableStateOf(false) }
    var isTransferringDevice by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pendingTransferPrompt by remember {
        mutableStateOf<AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation?>(null)
    }

    // Trạng thái hộp thoại Đổi mật khẩu lần đầu & Đề xuất tải dữ liệu mẫu lần đầu
    var showFirstTimePwdDialog by remember { mutableStateOf(false) }
    var firstLoginCurrentPwd by remember { mutableStateOf("") }
    var showFirstLoginSampleDialog by remember { mutableStateOf(false) }

    // Hộp thoại kết nối Máy chủ với tư cách Máy con trên điện thoại
    var showLanClientDialog by remember {
        mutableStateOf(isMobileApp && AppConfig.serverType == ServerType.MAY_QUAY && AppConfig.mayQuayHost.isNotBlank())
    }
    var autoScanWhenClientDialogOpens by remember { mutableStateOf(false) }

    suspend fun enterWorkspaceAsOwner(accountLabel: String, displayName: String) {
        if (AppConfig.serverType != ServerType.SQLITE_LOCAL) {
            AppConfig.switchServerType(ServerType.SQLITE_LOCAL)
            ThemePreferences.serverBaseUrl = AppConfig.baseUrl
        }
        val localUser = LocalSqliteService.loginOrProvisionOwnerSession(
            accountIdentifier = accountLabel,
            displayName = displayName
        )
        SessionManager.apiToken = null
        SessionManager.loginSuccess(localUser, "QUAN01")
        onLoginSuccess()
    }

    suspend fun checkSampleOnboardingOrEnterOwner() {
        val acc = LicenseCloudService.currentAccount
        val slotId = acc?.accountSlotId.orEmpty()
        if (acc != null && AppConfig.serverType != ServerType.MAY_QUAY && !BusinessPresetLoader.hasCompletedSampleOnboarding(slotId)) {
            val stats = runCatching { LocalSqliteService.getDatabaseStats() }.getOrNull()
            if ((stats?.paidInvoiceCount ?: 0) == 0) {
                showFirstLoginSampleDialog = true
                return
            } else {
                BusinessPresetLoader.markSampleOnboardingCompleted(slotId)
            }
        }
        enterWorkspaceAsOwner(
            accountLabel = acc?.displayIdentifier ?: accountInput.trim(),
            displayName = acc?.shopName.orEmpty()
        )
    }

    // Tự động khôi phục phiên chủ cửa hàng nếu đã bật "Tự động đăng nhập lần sau"
    LaunchedEffect(rememberedAccount?.accountSlotId, rememberedAccount?.autoLoginEnabled, licenseStatus.isPaidActive) {
        val acc = rememberedAccount
        if (acc != null && acc.autoLoginEnabled && licenseStatus.isPaidActive && !acc.mustChangePassword && AppConfig.serverType != ServerType.MAY_QUAY) {
            if (BusinessPresetLoader.hasCompletedSampleOnboarding(acc.accountSlotId)) {
                enterWorkspaceAsOwner(
                    accountLabel = acc.displayIdentifier,
                    displayName = acc.shopName
                )
            } else {
                checkSampleOnboardingOrEnterOwner()
            }
        }
    }

    fun proceedAfterAccountVerified(rawEnteredPwd: String) {
        val acc = LicenseCloudService.currentAccount
        if (acc != null && acc.mustChangePassword && rawEnteredPwd.isNotBlank()) {
            firstLoginCurrentPwd = rawEnteredPwd
            showFirstTimePwdDialog = true
        } else {
            scope.launch {
                checkSampleOnboardingOrEnterOwner()
            }
        }
    }

    fun openClientModeScannerDialog(triggerCameraImmediately: Boolean) {
        errorMessage = null
        autoScanWhenClientDialogOpens = triggerCameraImmediately && LanHostPlatform.canScanQr
        showLanClientDialog = true
    }

    fun submitAccountAuth() {
        val cleanAcc = accountInput.trim()
        val cleanPwd = passwordInput.trim()
        if (cleanAcc.isBlank()) {
            errorMessage = if (isMobileApp) {
                "Vui lòng nhập SĐT / Email hoặc Tài khoản con!"
            } else {
                "Vui lòng nhập Số điện thoại hoặc Email!"
            }
            return
        }

        // Trên điện thoại: nếu người dùng nhập tài khoản con nội bộ (không phải SĐT hay Email), chuyển thẳng sang luồng kết nối Máy con
        if (isMobileApp && LicenseManager.normalizeAccountIdentifier(cleanAcc) == null) {
            openClientModeScannerDialog(triggerCameraImmediately = AppConfig.mayQuayHost.isBlank())
            return
        }

        if (cleanPwd.length < 6) {
            errorMessage = "Mật khẩu phải từ 6 ký tự trở lên!"
            return
        }
        errorMessage = null
        isSubmitting = true
        scope.launch {
            try {
                val res = LicenseCloudService.loginB2bAccount(
                    rawIdentifier = cleanAcc,
                    password = cleanPwd,
                    rememberAutoLogin = rememberAutoLogin
                )
                res.onSuccess { outcome ->
                    when (outcome) {
                        is AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation -> {
                            pendingTransferPrompt = outcome
                        }
                        is AccountAuthSyncOutcome.ActivatedProOnThisDevice -> {
                            proceedAfterAccountVerified(cleanPwd)
                        }
                        is AccountAuthSyncOutcome.LoggedInFreeTier -> {
                            errorMessage = "Tài khoản hiện chưa được kích hoạt gói sử dụng."
                        }
                    }
                }.onFailure { err ->
                    errorMessage = err.message ?: "Không thể xác thực tài khoản!"
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                errorMessage = t.message ?: "Đã xảy ra lỗi khi đăng nhập!"
            } finally {
                isSubmitting = false
            }
        }
    }

    val accentCircleColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.055f)
    val secondaryCircleColor = PosColors.Emerald.copy(alpha = 0.045f)
    val logoSize = if (windowInfo.isFoldableCover) 76.dp else 94.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = accentCircleColor,
                radius = size.minDimension * 0.40f,
                center = Offset(size.width * 0.88f, size.height * 0.14f)
            )
            drawCircle(
                color = secondaryCircleColor,
                radius = size.minDimension * 0.35f,
                center = Offset(size.width * 0.12f, size.height * 0.86f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = if (windowInfo.isFoldableCover) 10.dp else 18.dp,
                    vertical = 20.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            @OptIn(ExperimentalResourceApi::class)
            val hasBundledIcon by produceState(initialValue = false) {
                value = runCatching { Res.readBytes("drawable/icon_app.png").isNotEmpty() }.getOrDefault(false)
            }
            if (hasBundledIcon) {
                Image(
                    painter = painterResource(Res.drawable.icon_app),
                    contentDescription = "BanLe Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(logoSize)
                        .shadow(elevation = 4.dp, shape = RoundedCornerShape(22.dp), clip = false)
                        .clip(RoundedCornerShape(22.dp))
                )
            } else {
                Surface(
                    modifier = Modifier
                        .size(logoSize)
                        .shadow(elevation = 4.dp, shape = RoundedCornerShape(22.dp), clip = false),
                    shape = RoundedCornerShape(22.dp),
                    color = PosColors.Accent
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "BL",
                            color = Color.White,
                            fontSize = if (windowInfo.isFoldableCover) 24.sp else 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "ĐĂNG NHẬP HỆ THỐNG",
                fontSize = if (windowInfo.isFoldableCover) 17.sp else 19.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(16.dp))

            Card(
                modifier = Modifier
                    .widthIn(max = 410.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = if (windowInfo.isFoldableCover) 14.dp else 20.dp,
                        vertical = if (windowInfo.isFoldableCover) 16.dp else 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = accountInput,
                        onValueChange = {
                            accountInput = it
                            errorMessage = null
                        },
                        label = {
                            Text(
                                text = if (isMobileApp) "SĐT / Email hoặc Tài khoản con" else "Số điện thoại hoặc Email",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        placeholder = {
                            Text(
                                text = if (isMobileApp) "0909..., email hoặc mã NV (VD: nv01)" else "0909123456 hoặc shop@gmail.com",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (isMobileApp) KeyboardType.Text else KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it
                            errorMessage = null
                        },
                        label = { Text("Mật khẩu") },
                        leadingIcon = {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPassword) "Ẩn mật khẩu" else "Hiện mật khẩu"
                                )
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitAccountAuth() }),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { rememberAutoLogin = !rememberAutoLogin }
                    ) {
                        Checkbox(
                            checked = rememberAutoLogin,
                            onCheckedChange = { rememberAutoLogin = it },
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Tự động đăng nhập lần sau",
                            fontSize = 12.5.sp,
                            color = PosColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (errorMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PosColors.RoseBg,
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.38f)),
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
                                    tint = PosColors.Rose,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = errorMessage!!,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PosColors.Rose
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { submitAccountAuth() },
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Đang đăng nhập...", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        } else {
                            Icon(
                                imageVector = Icons.Default.Login,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Đăng nhập",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Trên ứng dụng điện thoại: nút riêng để đăng nhập tài khoản con & mở ngay quét mã vạch/QR kết nối Máy chủ
                    if (isMobileApp) {
                        OutlinedButton(
                            onClick = { openClientModeScannerDialog(triggerCameraImmediately = true) },
                            enabled = !isSubmitting,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.3.dp, PosColors.Emerald),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (windowInfo.isFoldableCover) "Đăng nhập Máy con" else "Đăng nhập với tư cách Máy con",
                                fontSize = 13.sp,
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

    // Hộp thoại xác nhận chuyển phiên thiết bị
    val transferInfo = pendingTransferPrompt
    if (transferInfo != null) {
        val remainTransfers = (transferInfo.maxTransfersPerMonth - transferInfo.usedTransfersThisMonth).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { if (!isTransferringDevice) pendingTransferPrompt = null },
            title = {
                Text("Chuyển phiên sử dụng sang máy này?", fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tài khoản '${transferInfo.displayIdentifier}' hiện đang đăng nhập trên thiết bị: ${transferInfo.currentActiveDeviceLabel}.",
                        fontSize = 13.5.sp
                    )
                    Text(
                        text = "• Khi chuyển sang máy này, thiết bị cũ sẽ tự động đăng xuất.\n" +
                            "• Lượt đổi thiết bị còn lại trong tháng: $remainTransfers/${transferInfo.maxTransfersPerMonth}.",
                        fontSize = 12.5.sp,
                        color = PosColors.TextSecondary,
                        lineHeight = 18.sp
                    )
                    if (remainTransfers <= 0) {
                        Text(
                            text = "Tài khoản đã hết lượt đổi thiết bị trong tháng này. Vui lòng liên hệ Quản trị viên để đặt lại hoặc cấp thêm lượt đổi máy.",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.Rose,
                            lineHeight = 17.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isTransferringDevice) return@Button
                        isTransferringDevice = true
                        scope.launch {
                            val res = LicenseCloudService.confirmTransferLicenseToThisDevice()
                            isTransferringDevice = false
                            res.onSuccess {
                                pendingTransferPrompt = null
                                proceedAfterAccountVerified(passwordInput.trim())
                            }.onFailure { err ->
                                pendingTransferPrompt = null
                                errorMessage = err.message ?: "Không thể chuyển phiên sang thiết bị này!"
                            }
                        }
                    },
                    enabled = !isTransferringDevice && remainTransfers > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald)
                ) {
                    Text(
                        text = if (isTransferringDevice) "Đang chuyển..." else "Chuyển sang máy này",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        if (!isTransferringDevice) {
                            pendingTransferPrompt = null
                            LicenseCloudService.logoutCloudAccount()
                        }
                    }
                ) {
                    Text("Hủy", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // Hộp thoại đổi mật khẩu lần đầu ngay sau khi đăng nhập bằng mật khẩu cấp phát
    if (showFirstTimePwdDialog) {
        FirstLoginChangePasswordDialog(
            currentPassword = firstLoginCurrentPwd,
            onCompletedOrSkipped = {
                showFirstTimePwdDialog = false
                scope.launch {
                    checkSampleOnboardingOrEnterOwner()
                }
            }
        )
    }

    // Hộp thoại đề xuất tải danh sách Món / Dịch vụ, Giá mẫu & Bàn mẫu từ Firebase theo loại hình kinh doanh
    if (showFirstLoginSampleDialog) {
        val acc = LicenseCloudService.currentAccount
        FirstLoginSampleOnboardingDialog(
            accountSlotId = acc?.accountSlotId.orEmpty(),
            assignedBusinessCode = acc?.assignedBusinessCode.orEmpty(),
            assignedBusinessTitle = acc?.assignedBusinessTitle.orEmpty(),
            allowedLicenseModels = licenseStatus.allowedModels,
            onFinished = {
                showFirstLoginSampleDialog = false
                val latestAcc = LicenseCloudService.currentAccount
                scope.launch {
                    enterWorkspaceAsOwner(
                        accountLabel = latestAcc?.displayIdentifier ?: accountInput.trim(),
                        displayName = latestAcc?.shopName.orEmpty()
                    )
                }
            }
        )
    }

    // Hộp thoại đăng nhập tài khoản con & quét mã vạch/QR kết nối Máy chủ trên điện thoại
    if (showLanClientDialog) {
        LanClientSubAccountDialog(
            initialSubAccount = accountInput.trim(),
            initialPassword = passwordInput,
            autoStartScan = autoScanWhenClientDialogOpens,
            onDismiss = {
                showLanClientDialog = false
                autoScanWhenClientDialogOpens = false
            },
            onConnected = {
                showLanClientDialog = false
                autoScanWhenClientDialogOpens = false
                onLoginSuccess()
            }
        )
    }
}

@Composable
private fun FirstLoginChangePasswordDialog(
    currentPassword: String,
    onCompletedOrSkipped: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogH = (windowInfo.heightDp * 0.95f).coerceAtLeast(320.dp)

    var newPwd by remember { mutableStateOf("") }
    var confirmPwd by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errText by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = {
            if (!isSaving) {
                LicenseCloudService.dismissMustChangePasswordLocally()
                onCompletedOrSkipped()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.COMPACT.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .heightIn(max = maxDialogH),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Đổi mật khẩu mới",
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Thiết lập mật khẩu riêng để bảo mật tài khoản cửa hàng của bạn.",
                    fontSize = 12.5.sp,
                    color = PosColors.TextSecondary
                )

                OutlinedTextField(
                    value = newPwd,
                    onValueChange = {
                        newPwd = it
                        errText = null
                    },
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
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = confirmPwd,
                    onValueChange = {
                        confirmPwd = it
                        errText = null
                    },
                    label = { Text("Nhập lại mật khẩu mới") },
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (errText != null) {
                    Text(
                        text = errText!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PosColors.Rose
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    OutlinedButton(
                        onClick = {
                            LicenseCloudService.dismissMustChangePasswordLocally()
                            onCompletedOrSkipped()
                        },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Để sau", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            val p1 = newPwd.trim()
                            val p2 = confirmPwd.trim()
                            when {
                                p1.length < 6 -> errText = "Mật khẩu mới phải từ 6 ký tự trở lên!"
                                p1 != p2 -> errText = "Mật khẩu nhập lại không khớp!"
                                p1 == currentPassword.trim() -> errText = "Mật khẩu mới phải khác mật khẩu ban đầu!"
                                else -> {
                                    isSaving = true
                                    errText = null
                                    scope.launch {
                                        val res = LicenseCloudService.changeAccountPassword(currentPassword, p1)
                                        isSaving = false
                                        res.onSuccess {
                                            onCompletedOrSkipped()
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

@Composable
private fun LanClientSubAccountDialog(
    initialSubAccount: String,
    initialPassword: String,
    autoStartScan: Boolean,
    onDismiss: () -> Unit,
    onConnected: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogH = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)

    var hostInput by remember { mutableStateOf(AppConfig.mayQuayHost) }
    var portInput by remember { mutableStateOf(AppConfig.mayQuayPort.toString()) }
    var pinInput by remember { mutableStateOf(AppConfig.mayQuayPin) }
    var staffUser by remember {
        mutableStateOf(
            initialSubAccount.ifBlank {
                SessionManager.savedUsername.ifBlank { "admin" }
            }
        )
    }
    var staffPwd by remember { mutableStateOf(initialPassword) }
    var showStaffPwd by remember { mutableStateOf(false) }
    var isConnecting by remember { mutableStateOf(false) }
    var errText by remember { mutableStateOf<String?>(null) }

    fun connectAndLoginToHost(targetHost: String, targetPort: Int, targetPin: String, serverDisplayName: String = "") {
        if (isConnecting) return
        val cleanHost = targetHost.trim()
        val cleanUser = staffUser.trim()
        if (cleanHost.isBlank()) {
            errText = "Vui lòng quét mã hoặc nhập IP Máy chủ!"
            return
        }
        if (cleanUser.isBlank()) {
            errText = "Vui lòng nhập Tài khoản con (tên đăng nhập nhân viên trên Máy chủ)!"
            return
        }
        isConnecting = true
        errText = null
        scope.launch {
            val pingRes = PosLanClient.testConnection(cleanHost, targetPort, targetPin.trim())
            pingRes.onSuccess { info ->
                val resolvedName = serverDisplayName.ifBlank { info.name }
                AppConfig.updateMayQuayConfig(cleanHost, targetPort, targetPin.trim(), resolvedName)
                AppConfig.switchServerType(ServerType.MAY_QUAY)
                ThemePreferences.serverBaseUrl = AppConfig.baseUrl
                val authRes = AuthApiClient().login("QUAN01", cleanUser, staffPwd)
                isConnecting = false
                authRes.onSuccess {
                    onConnected()
                }.onFailure { err ->
                    errText = err.message ?: "Sai tài khoản con hoặc mật khẩu trên Máy chủ!"
                }
            }.onFailure { err ->
                isConnecting = false
                errText = err.message ?: "Không kết nối được Máy chủ ($cleanHost:$targetPort)!"
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isConnecting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.COMPACT.desktopMaxWidth)
                .fillMaxWidth(0.95f)
                .heightIn(max = maxDialogH),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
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
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Đăng nhập Máy con • Kết nối Máy chủ",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { if (!isConnecting) onDismiss() },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val myDeviceCode = remember { com.kitsoft.quanlysan.data.DeviceIdentity.code }
                    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
                    var copiedDeviceCode by remember { mutableStateOf(false) }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Mã thiết bị: $myDeviceCode",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = {
                                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(myDeviceCode))
                                    copiedDeviceCode = true
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(26.dp)
                            ) {
                                Text(
                                    text = if (copiedDeviceCode) "Đã chép" else "Sao chép",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    MayQuayConnectFields(
                        host = hostInput,
                        onHostChange = { hostInput = it; errText = null },
                        portStr = portInput,
                        onPortChange = { portInput = it; errText = null },
                        pin = pinInput,
                        onPinChange = { pinInput = it; errText = null },
                        autoStartScanOnOpen = autoStartScan,
                        onScannedAndApplied = { scanned ->
                            val effectivePin = scanned.pin.ifBlank { pinInput }
                            if (staffUser.trim().isNotBlank() && effectivePin.isNotBlank()) {
                                connectAndLoginToHost(
                                    targetHost = scanned.host,
                                    targetPort = scanned.port,
                                    targetPin = effectivePin,
                                    serverDisplayName = scanned.name
                                )
                            }
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    OutlinedTextField(
                        value = staffUser,
                        onValueChange = { staffUser = it; errText = null },
                        label = { Text("Tài khoản con trên Máy chủ") },
                        placeholder = { Text("VD: nv01, thungan, admin...") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = staffPwd,
                        onValueChange = { staffPwd = it; errText = null },
                        label = { Text("Mật khẩu tài khoản con") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        trailingIcon = {
                            IconButton(onClick = { showStaffPwd = !showStaffPwd }) {
                                Icon(
                                    imageVector = if (showStaffPwd) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        visualTransformation = if (showStaffPwd) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errText != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PosColors.RoseBg,
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.38f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errText!!,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PosColors.Rose,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !isConnecting,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Đóng", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = {
                                val port = portInput.toIntOrNull() ?: AppConfig.DEFAULT_MAY_QUAY_PORT
                                connectAndLoginToHost(hostInput, port, pinInput)
                            },
                            enabled = !isConnecting,
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Đang kết nối...", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            } else {
                                Text(
                                    text = "Kết nối & Đăng nhập",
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
