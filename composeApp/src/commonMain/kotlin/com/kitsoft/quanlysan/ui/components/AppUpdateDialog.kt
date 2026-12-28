package com.kitsoft.quanlysan.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.AppDistributionPlatform
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.update.AppUpdatePlatform
import com.kitsoft.quanlysan.update.AppUpdateService
import com.kitsoft.quanlysan.update.UpdateCheckStatus
import kotlinx.coroutines.launch

@Composable
fun AppUpdateDialog(
    onDismissRequest: () -> Unit,
    onShowFlash: (title: String, subtitle: String) -> Unit = { _, _ -> }
) {
    LaunchedEffect(Unit) {
        AppUpdateService.ensureLoaded()
        if (AppUpdateService.lastResult.status == UpdateCheckStatus.IDLE) {
            AppUpdateService.checkForUpdates()
        }
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.STANDARD.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .padding(vertical = 12.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Phiên bản & Cập nhật phần mềm",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tự động kiểm tra theo đúng nền tảng đang cài đặt",
                            fontSize = 12.sp,
                            color = PosColors.TextMuted
                        )
                    }
                    IconButton(onClick = onDismissRequest, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                AppUpdateManagementContent(
                    compactMode = false,
                    onShowFlash = onShowFlash
                )
            }
        }
    }
}

/**
 * Nội dung kiểm tra cập nhật & cấu hình kênh Store dùng chung cho Dialog trên Toolbar và màn hình Cài đặt.
 */
@Composable
fun AppUpdateManagementContent(
    compactMode: Boolean = false,
    onShowFlash: (title: String, subtitle: String) -> Unit = { _, _ -> }
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { AppUpdateService.ensureLoaded() }

    val result = AppUpdateService.lastResult
    val activePlatform = result.platform
    val isChecking = result.status == UpdateCheckStatus.CHECKING

    var showChannelConfig by remember { mutableStateOf(false) }
    var winProductId by remember(AppUpdateService.windowsMsProductId) { mutableStateOf(AppUpdateService.windowsMsProductId) }
    var winMarket by remember(AppUpdateService.windowsMsMarket) { mutableStateOf(AppUpdateService.windowsMsMarket) }
    var winManifestUrl by remember(AppUpdateService.windowsManifestUrl) { mutableStateOf(AppUpdateService.windowsManifestUrl) }
    var androidPkg by remember(AppUpdateService.androidPackageId) { mutableStateOf(AppUpdateService.androidPackageId) }
    var androidFeed by remember(AppUpdateService.androidManifestUrl) { mutableStateOf(AppUpdateService.androidManifestUrl) }
    var iosStoreId by remember(AppUpdateService.iosAppStoreId) { mutableStateOf(AppUpdateService.iosAppStoreId) }
    var iosFeed by remember(AppUpdateService.iosManifestUrl) { mutableStateOf(AppUpdateService.iosManifestUrl) }
    var otherFeed by remember(AppUpdateService.otherDesktopManifestUrl) { mutableStateOf(AppUpdateService.otherDesktopManifestUrl) }

    val statusColor = when (result.status) {
        UpdateCheckStatus.UPDATE_AVAILABLE -> PosColors.Emerald
        UpdateCheckStatus.UP_TO_DATE -> Color(0xFF0284C7)
        UpdateCheckStatus.NOT_PUBLISHED_YET -> PosColors.Amber
        UpdateCheckStatus.ERROR -> PosColors.Rose
        UpdateCheckStatus.CHECKING -> MaterialTheme.colorScheme.primary
        UpdateCheckStatus.IDLE -> PosColors.Slate
    }

    val statusBadgeText = when (result.status) {
        UpdateCheckStatus.IDLE -> "Chưa kiểm tra"
        UpdateCheckStatus.CHECKING -> "Đang kiểm tra..."
        UpdateCheckStatus.UP_TO_DATE -> "Đã cập nhật mới nhất"
        UpdateCheckStatus.UPDATE_AVAILABLE -> "Có bản cập nhật mới"
        UpdateCheckStatus.NOT_PUBLISHED_YET -> "Chưa xuất bản trên Store"
        UpdateCheckStatus.ERROR -> "Lỗi kết nối"
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 1. Thẻ tóm tắt phiên bản hiện tại + trạng thái kết nối Store
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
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
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${activePlatform.displayName} • v${result.currentVersion}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Kênh đối chiếu: ${activePlatform.storeName} (Build ${AppUpdateService.currentBuildCode})",
                            fontSize = 11.5.sp,
                            color = PosColors.TextMuted
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = statusColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = statusBadgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }

                if (!result.remoteVersion.isNullOrBlank()) {
                    Text(
                        text = "Phiên bản trên ${activePlatform.storeName}: v${result.remoteVersion}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                }

                if (result.message.isNotBlank()) {
                    Text(
                        text = result.message,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (result.releaseNotes.isNotBlank()) {
                    Text(
                        text = result.releaseNotes,
                        fontSize = 11.5.sp,
                        color = PosColors.TextMuted,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (result.checkedEndpoint.isNotBlank()) {
                    Text(
                        text = "Đã kết nối: ${result.checkedEndpoint}",
                        fontSize = 10.5.sp,
                        color = PosColors.TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 2. Hàng nút hành động: Kiểm tra ngay + Mở Microsoft Store / Play Store
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    scope.launch { AppUpdateService.checkForUpdates() }
                },
                enabled = !isChecking,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(42.dp)
            ) {
                if (isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isChecking) "Đang kiểm tra..." else "Kiểm tra bản mới",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            OutlinedButton(
                onClick = {
                    val opened = AppUpdateService.openPlatformStorePage(preferNativeApp = true)
                    if (!opened) {
                        onShowFlash("CHƯA MỞ ĐƯỢC TRANG STORE", result.storeWebUrl)
                    }
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(42.dp)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when (activePlatform) {
                        AppDistributionPlatform.WINDOWS -> "Mở Microsoft Store"
                        AppDistributionPlatform.ANDROID -> "Mở Google Play"
                        AppDistributionPlatform.IOS -> "Mở App Store"
                        else -> "Mở trang tải"
                    },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        val canShowChannelConfig = activePlatform != AppDistributionPlatform.IOS &&
            !com.kitsoft.quanlysan.config.AppConfig.HIDE_DEV_DIAGNOSTICS_UI

        if (activePlatform == AppDistributionPlatform.WINDOWS && result.storeWebUrl.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { AppUpdatePlatform.openExternalUrl(result.storeWebUrl) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "🌐 Mở trang web Microsoft Store trên trình duyệt",
                        fontSize = 11.5.sp
                    )
                }

                if (canShowChannelConfig) {
                    TextButton(
                        onClick = { showChannelConfig = !showChannelConfig },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (showChannelConfig) "Thu gọn cấu hình ▲" else "⚙️ Cấu hình mã Store ▼",
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        } else if (canShowChannelConfig) {
            TextButton(
                onClick = { showChannelConfig = !showChannelConfig },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (showChannelConfig) "Thu gọn cấu hình kênh cập nhật ▲" else "⚙️ Cấu hình sẵn Store ID / URL cho từng phiên bản ▼",
                    fontSize = 11.5.sp
                )
            }
        }

        // 3. Form chuẩn bị sẵn dữ liệu cho từng nền tảng (ẩn hoàn toàn trên iOS để tuân thủ App Store Guideline 2.3.10 & 2.5.2)
        AnimatedVisibility(visible = canShowChannelConfig && showChannelConfig) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Cấu hình nguồn kiểm tra cho từng phiên bản nền tảng",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Khi phát hành lên Store hoặc host tệp phiên bản, bạn dán mã Product ID / URL tương ứng vào đây:",
                        fontSize = 11.sp,
                        color = PosColors.TextMuted
                    )

                    // Nhánh Windows (Microsoft Store)
                    Text(
                        text = "🪟 Phiên bản Windows (Microsoft Store / AppInstaller)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = winProductId,
                            onValueChange = { winProductId = it },
                            label = { Text("Microsoft Product ID", fontSize = 11.5.sp) },
                            placeholder = { Text("VD: 9N...", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(2f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        OutlinedTextField(
                            value = winMarket,
                            onValueChange = { winMarket = it.uppercase().take(5) },
                            label = { Text("Vùng", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(0.8f),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                    OutlinedTextField(
                        value = winManifestUrl,
                        onValueChange = { winManifestUrl = it },
                        label = { Text("URL .appinstaller hoặc JSON Windows (tùy chọn)", fontSize = 11.5.sp) },
                        placeholder = { Text("https://.../QuanLySanCafePOS.appinstaller", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    // Nhánh Android
                    Text(
                        text = "🤖 Phiên bản Android (Google Play / JSON APK)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PosColors.EmeraldDark
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = androidPkg,
                            onValueChange = { androidPkg = it },
                            label = { Text("Package ID", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        OutlinedTextField(
                            value = androidFeed,
                            onValueChange = { androidFeed = it },
                            label = { Text("URL JSON APK (tùy chọn)", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    // Nhánh iOS & Desktop khác
                    Text(
                        text = "🍎 Phiên bản iOS & macOS/Linux",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PosColors.Slate
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = iosStoreId,
                            onValueChange = { iosStoreId = it },
                            label = { Text("iOS App Store ID", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        OutlinedTextField(
                            value = iosFeed,
                            onValueChange = { iosFeed = it },
                            label = { Text("URL JSON iOS (tùy chọn)", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1.2f),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                    OutlinedTextField(
                        value = otherFeed,
                        onValueChange = { otherFeed = it },
                        label = { Text("URL JSON macOS / Linux (tùy chọn)", fontSize = 11.5.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = {
                                AppUpdateService.saveChannelConfig(
                                    winProductId = winProductId,
                                    winMarket = winMarket,
                                    winManifestUrl = winManifestUrl,
                                    androidPkg = androidPkg,
                                    androidFeedUrl = androidFeed,
                                    iosStoreId = iosStoreId,
                                    iosFeedUrl = iosFeed,
                                    otherFeedUrl = otherFeed
                                )
                                onShowFlash("ĐÃ LƯU KÊNH CẬP NHẬT", "Đang kiểm tra lại phiên bản theo cấu hình mới...")
                                scope.launch { AppUpdateService.checkForUpdates() }
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Lưu cấu hình & Kiểm tra lại", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
