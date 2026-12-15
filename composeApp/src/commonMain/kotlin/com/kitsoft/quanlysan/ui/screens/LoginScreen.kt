package com.kitsoft.quanlysan.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.license.AccountAuthSyncOutcome
import com.kitsoft.quanlysan.license.LicenseCloudService
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Màn hình Đăng nhập tinh gọn cho phiên bản Public:
 *  - Chỉ tập trung vào Số điện thoại hoặc Email + Mật khẩu (quản lý Bản quyền & chuyển máy không dùng ID phần cứng).
 *  - Loại bỏ hoàn toàn các tùy chọn phức tạp (Mã quán, chọn mô hình Quán/Sân/Shop, cấu hình máy chủ LAN).
 *  - Hỗ trợ nút "Vào bán ngay (Bản miễn phí)" không cần mạng để trải nghiệm tức thì.
 */
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val rememberedAccount by LicenseCloudService.accountStateFlow.collectAsState()

    var isRegisterMode by remember { mutableStateOf(false) }
    var accountInput by remember {
        mutableStateOf(rememberedAccount?.displayIdentifier.orEmpty())
    }
    var passwordInput by remember { mutableStateOf("") }
    var shopNameInput by remember {
        mutableStateOf(rememberedAccount?.shopName.orEmpty())
    }
    var showPassword by remember { mutableStateOf(false) }

    var isSubmitting by remember { mutableStateOf(false) }
    var isTransferringDevice by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pendingTransferPrompt by remember {
        mutableStateOf<AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation?>(null)
    }

    LaunchedEffect(Unit) {
        if (AppConfig.serverType != ServerType.SQLITE_LOCAL) {
            AppConfig.switchServerType(ServerType.SQLITE_LOCAL)
            ThemePreferences.serverBaseUrl = AppConfig.baseUrl
        }
    }

    suspend fun enterWorkspaceAsOwner(accountLabel: String, displayName: String) {
        val localUser = LocalSqliteService.loginOrProvisionOwnerSession(
            accountIdentifier = accountLabel,
            displayName = displayName
        )
        SessionManager.apiToken = null
        SessionManager.loginSuccess(localUser, "QUAN01")
        onLoginSuccess()
    }

    fun submitAccountAuth() {
        val cleanAcc = accountInput.trim()
        val cleanPwd = passwordInput.trim()
        if (cleanAcc.isBlank()) {
            errorMessage = "Vui lòng nhập Số điện thoại hoặc Email!"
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
                val res = LicenseCloudService.authenticateOrRegisterAccount(
                    rawIdentifier = cleanAcc,
                    password = cleanPwd,
                    shopNameInput = if (isRegisterMode) shopNameInput.trim() else "",
                    isRegisterMode = isRegisterMode
                )
                res.onSuccess { outcome ->
                    when (outcome) {
                        is AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation -> {
                            pendingTransferPrompt = outcome
                        }
                        is AccountAuthSyncOutcome.ActivatedProOnThisDevice,
                        is AccountAuthSyncOutcome.LoggedInFreeTier -> {
                            val acc = LicenseCloudService.currentAccount
                            enterWorkspaceAsOwner(
                                accountLabel = acc?.displayIdentifier ?: cleanAcc,
                                displayName = acc?.shopName?.ifBlank { null } ?: shopNameInput.trim()
                            )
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

    fun startFreeGuestImmediately() {
        if (isSubmitting) return
        errorMessage = null
        isSubmitting = true
        scope.launch {
            try {
                val remembered = LicenseCloudService.currentAccount
                enterWorkspaceAsOwner(
                    accountLabel = remembered?.displayIdentifier?.ifBlank { "admin" } ?: "admin",
                    displayName = remembered?.shopName.orEmpty()
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                errorMessage = t.message ?: "Không thể khởi tạo dữ liệu cục bộ!"
            } finally {
                isSubmitting = false
            }
        }
    }

    val accentCircleColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.055f)
    val secondaryCircleColor = PosColors.Emerald.copy(alpha = 0.045f)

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
            Surface(
                modifier = Modifier.size(68.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("🧾", fontSize = 34.sp)
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "HÓA ĐƠN BÁN HÀNG POS",
                fontSize = if (windowInfo.isFoldableCover) 18.sp else 21.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = "Ghi hóa đơn nhanh • Nhập giọng nói • In phiếu",
                fontSize = 12.5.sp,
                color = PosColors.TextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(18.dp))

            Card(
                modifier = Modifier
                    .widthIn(max = 420.dp)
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
                    // Thanh chuyển gọn: Đăng nhập <-> Tạo tài khoản
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AuthModeTabButton(
                                title = "Đăng nhập",
                                selected = !isRegisterMode,
                                onClick = {
                                    isRegisterMode = false
                                    errorMessage = null
                                },
                                modifier = Modifier.weight(1f)
                            )
                            AuthModeTabButton(
                                title = "Tạo tài khoản",
                                selected = isRegisterMode,
                                onClick = {
                                    isRegisterMode = true
                                    errorMessage = null
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    AnimatedVisibility(visible = isRegisterMode) {
                        OutlinedTextField(
                            value = shopNameInput,
                            onValueChange = {
                                shopNameInput = it
                                errorMessage = null
                            },
                            label = { Text("Tên cửa hàng (không bắt buộc)") },
                            placeholder = { Text("VD: Cửa hàng Minh Phát") },
                            leadingIcon = {
                                Icon(Icons.Default.Storefront, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = accountInput,
                        onValueChange = {
                            accountInput = it
                            errorMessage = null
                        },
                        label = { Text("Số điện thoại hoặc Email") },
                        placeholder = { Text("0909123456 hoặc email@gmail.com") },
                        leadingIcon = {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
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
                        label = { Text("Mật khẩu (tối thiểu 6 ký tự)") },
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
                            .height(48.dp)
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(19.dp),
                                color = Color.White,
                                strokeWidth = 2.2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Đang xác thực...", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        } else {
                            Icon(
                                imageVector = if (isRegisterMode) Icons.Default.PersonAdd else Icons.Default.Login,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = if (isRegisterMode) "Tạo tài khoản & Vào bán" else "Đăng nhập",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                        Text("hoặc", fontSize = 11.5.sp, color = PosColors.TextMuted, maxLines = 1, softWrap = false)
                        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    OutlinedButton(
                        onClick = { startFreeGuestImmediately() },
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.2.dp, PosColors.Emerald.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (windowInfo.isFoldableCover) "Vào bán ngay (Free)" else "Vào bán ngay (Miễn phí 10 đơn/ngày)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    // Hộp thoại hỏi Chuyển Bản quyền Pro sang máy mới khi phát hiện tài khoản đang kích hoạt ở máy cũ
    val transferInfo = pendingTransferPrompt
    if (transferInfo != null) {
        val remainTransfers = (transferInfo.maxTransfersPerMonth - transferInfo.usedTransfersThisMonth).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { if (!isTransferringDevice) pendingTransferPrompt = null },
            title = {
                Text("Chuyển Bản quyền Pro sang máy này?", fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tài khoản '${transferInfo.displayIdentifier}' hiện đang kích hoạt Bản Pro trên thiết bị: ${transferInfo.currentActiveDeviceLabel}.",
                        fontSize = 13.5.sp
                    )
                    Text(
                        text = "• Nếu chuyển sang máy này, thiết bị cũ sẽ tự động chuyển về Bản Miễn phí.\n" +
                            "• Lượt đổi thiết bị còn lại trong tháng: $remainTransfers/${transferInfo.maxTransfersPerMonth} lần.",
                        fontSize = 12.5.sp,
                        color = PosColors.TextSecondary,
                        lineHeight = 18.sp
                    )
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
                                val acc = LicenseCloudService.currentAccount
                                enterWorkspaceAsOwner(
                                    accountLabel = acc?.displayIdentifier ?: transferInfo.displayIdentifier,
                                    displayName = acc?.shopName.orEmpty()
                                )
                            }.onFailure { err ->
                                pendingTransferPrompt = null
                                errorMessage = err.message ?: "Không thể chuyển bản quyền sang thiết bị này!"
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
                        if (isTransferringDevice) return@OutlinedButton
                        pendingTransferPrompt = null
                        scope.launch {
                            val acc = LicenseCloudService.currentAccount
                            enterWorkspaceAsOwner(
                                accountLabel = acc?.displayIdentifier ?: transferInfo.displayIdentifier,
                                displayName = acc?.shopName.orEmpty()
                            )
                        }
                    }
                ) {
                    Text("Dùng bản Free trên máy này", maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@Composable
private fun AuthModeTabButton(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        shadowElevation = if (selected) 1.5.dp else 0.dp,
        modifier = modifier.height(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
