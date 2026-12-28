package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.LanServerConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.data.local.*
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import io.ktor.client.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class BackupDialogTab(val title: String, val icon: String) {
    LOCAL_FILE("Trong máy", "💾"),
    PC_MIGRATION("Chuyển máy mới", "🔄"),
    REMOTE_SERVER("Máy chủ Cloud", "☁️")
}

/**
 * Hộp thoại Sao lưu & Đồng bộ dữ liệu SQLite:
 * - Tab 1: Sao lưu trực tiếp ra tệp (.db & .json) trên bộ nhớ máy, chia sẻ tệp hoặc khôi phục không cần mạng.
 * - Tab 2: Kết nối tới Máy chủ (Firebase Cloud hoặc Máy chủ LAN) để sao lưu lên máy chủ hoặc tải thực đơn về máy.
 */
@Composable
fun BackupSyncDialog(
    initialTab: BackupDialogTab = BackupDialogTab.LOCAL_FILE,
    onDismissRequest: () -> Unit,
    onDataChanged: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val licStatus by com.kitsoft.quanlysan.license.LicenseManager.statusFlow.collectAsState()
    val canSelectProServer = licStatus.canSelectServer
    var activeTab by remember {
        mutableStateOf(if (licStatus.canSelectServer) initialTab else BackupDialogTab.LOCAL_FILE)
    }
    LaunchedEffect(canSelectProServer) {
        if (!canSelectProServer && activeTab != BackupDialogTab.LOCAL_FILE) {
            activeTab = BackupDialogTab.LOCAL_FILE
        }
    }

    var stats by remember { mutableStateOf(SqliteDbStats()) }
    var localBackups by remember { mutableStateOf<List<LocalBackupFileInfo>>(emptyList()) }
    var lastSavedFilePath by remember { mutableStateOf("") }

    // Trạng thái Tab Kết nối Máy chủ để sao lưu
    var remoteTargetType by remember { mutableStateOf(ServerType.FIREBASE) }
    var maQuanInput by remember { mutableStateOf(AppConfig.maQuan.ifBlank { SessionManager.savedMaQuan.ifBlank { "QUAN01" } }) }
    var firebaseUrlInput by remember { mutableStateOf(AppConfig.firebaseUrl) }
    var lanHostInput by remember { mutableStateOf(AppConfig.lanHost) }
    var lanPortInput by remember { mutableStateOf(if (AppConfig.lanPort > 0) AppConfig.lanPort.toString() else "8081") }
    var lanProtocolInput by remember { mutableStateOf(AppConfig.lanProtocol) }
    var lanUser by remember { mutableStateOf(SessionManager.savedUsername.ifBlank { "admin" }) }
    var lanPass by remember { mutableStateOf("123456") }

    // Trạng thái Tab Chuyển dữ liệu sang máy mới qua Wi-Fi LAN
    var oldPcHost by remember { mutableStateOf(AppConfig.mayQuayHost) }
    var oldPcPort by remember { mutableStateOf(AppConfig.DEFAULT_MAY_QUAY_PORT.toString()) }
    var oldPcPin by remember { mutableStateOf("") }
    val localIps by LanHostPlatform.localIpsFlow.collectAsState()
    val isLocalHostRunning by LanHostPlatform.isRunningFlow.collectAsState()

    var isBusy by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    fun reloadLocalInfo() {
        scope.launch {
            stats = LocalSqliteService.getDatabaseStats()
            localBackups = LocalDbPlatform.listLocalBackups()
            if (lastSavedFilePath.isBlank() && localBackups.isNotEmpty()) {
                lastSavedFilePath = localBackups.first().filePath
            }
        }
    }

    LaunchedEffect(Unit) {
        reloadLocalInfo()
    }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismissRequest() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.STANDARD.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .padding(vertical = 12.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("🛡️", fontSize = 22.sp)
                        Column {
                            Text(
                                text = "SAO LƯU & ĐỒNG BỘ SQLITE",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Bảo vệ dữ liệu quán an toàn trên máy hoặc đẩy lên máy chủ",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { if (!isBusy) onDismissRequest() }) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                // Tóm tắt nhanh trạng thái DB SQLite hiện tại
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF059669).copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, Color(0xFF059669).copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "💾 SQLite trong máy (${(stats.sizeBytes / 1024L).coerceAtLeast(1L)} KB)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF047857)
                            )
                            Text(
                                text = "Sao lưu cuối: ${stats.lastBackupTime}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Hiện có: ${stats.sanCount} bàn/sân • ${stats.menuCount} món • ${stats.paidInvoiceCount} hóa đơn đã thu",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Chuyển Tab: Sao lưu trong máy vs Kết nối Máy chủ
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BackupDialogTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            val lockedByFree = !canSelectProServer && tab != BackupDialogTab.LOCAL_FILE
                            Surface(
                                onClick = {
                                    if (lockedByFree) {
                                        activeTab = BackupDialogTab.LOCAL_FILE
                                        statusBanner = false to "🔒 Vui lòng đăng nhập Tài khoản Cửa hàng để đồng bộ Máy chủ. Bạn vẫn có thể Sao lưu & Khôi phục tệp trong máy!"
                                    } else {
                                        activeTab = tab
                                        statusBanner = null
                                    }
                                },
                                shape = RoundedCornerShape(9.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(if (lockedByFree) "🔒" else tab.icon, fontSize = 14.sp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = tab.title,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Nội dung theo Tab
                if (activeTab == BackupDialogTab.LOCAL_FILE) {
                    Text(
                        text = "Xuất toàn bộ cơ sở dữ liệu ra tệp .db & .json trong thư mục Download/QuanLyPosBackup của máy (hoạt động 100% không cần mạng).",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = {
                            isBusy = true
                            statusBanner = null
                            scope.launch {
                                val res = SqliteBackupManager.backupToLocalDevice()
                                isBusy = false
                                res.onSuccess { info ->
                                    lastSavedFilePath = info.savedFilePath
                                    statusBanner = true to "${info.title}\n${info.message}"
                                    reloadLocalInfo()
                                }.onFailure { err ->
                                    statusBanner = false to (err.message ?: "Lỗi khi tạo tệp sao lưu cục bộ!")
                                }
                            }
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Đang ghi tệp sao lưu...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sao lưu ngay vào máy (.db & .json)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (lastSavedFilePath.isNotBlank()) {
                                    val shared = LocalDbPlatform.shareBackupFile(lastSavedFilePath)
                                    if (!shared) {
                                        statusBanner = true to "Tệp đã lưu tại: $lastSavedFilePath"
                                    }
                                }
                            },
                            enabled = !isBusy && lastSavedFilePath.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Chia sẻ tệp", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                isBusy = true
                                statusBanner = null
                                scope.launch {
                                    val res = SqliteBackupManager.restoreFromLocalDevice(null)
                                    isBusy = false
                                    res.onSuccess { info ->
                                        statusBanner = true to "${info.title}\n${info.message}"
                                        reloadLocalInfo()
                                        onDataChanged()
                                    }.onFailure { err ->
                                        statusBanner = false to (err.message ?: "Không thể khôi phục tệp sao lưu!")
                                    }
                                }
                            },
                            enabled = !isBusy && localBackups.isNotEmpty(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1.2f)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Khôi phục bản gần nhất", fontSize = 12.sp)
                        }
                    }

                    if (localBackups.isNotEmpty()) {
                        Text(
                            text = "📂 Các bản sao lưu có sẵn trên máy (${localBackups.size}):",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        localBackups.take(3).forEach { bk ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isBusy) {
                                        isBusy = true
                                        scope.launch {
                                            val res = SqliteBackupManager.restoreFromLocalDevice(bk.filePath)
                                            isBusy = false
                                            res.onSuccess { info ->
                                                statusBanner = true to "${info.title}\n${info.message}"
                                                reloadLocalInfo()
                                                onDataChanged()
                                            }.onFailure { err ->
                                                statusBanner = false to (err.message ?: "Lỗi khôi phục!")
                                            }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bk.fileName,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${(bk.sizeBytes / 1024L).coerceAtLeast(1L)} KB • Chạm để khôi phục bản này",
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        Icons.Default.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                } else if (activeTab == BackupDialogTab.PC_MIGRATION) {
                    // TAB CHUYỂN TOÀN BỘ DỮ LIỆU TỪ MÁY CŨ -> MÁY MỚI QUA WI-FI LAN
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFEFF6FF),
                        border = BorderStroke(1.dp, Color(0xFF93C5FD)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "🅰️ Nếu ĐÂY LÀ MÁY CŨ (đang chứa dữ liệu gốc):",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF1E3A8A)
                            )
                            val myIp = localIps.firstOrNull().orEmpty().ifBlank { "Chưa có Wi-Fi" }
                            Text(
                                text = if (isLocalHostRunning) {
                                    "🟢 Máy chủ chuyển dữ liệu đang bật! Hãy mở phần mềm trên MÁY MỚI (cùng Wi-Fi) và nhập:\n• IP Máy cũ: $myIp   • Cổng: ${LanServerConfig.port}   • Mã PIN: ${LanServerConfig.pin}"
                                } else {
                                    "⚪ Bấm nút dưới đây để bật cổng phát dữ liệu trên Máy cũ (hoặc xuất file ở tab Trong máy copy qua USB):"
                                },
                                fontSize = 11.5.sp,
                                color = Color(0xFF1E40AF)
                            )
                            if (!isLocalHostRunning && LanHostPlatform.canHostServer) {
                                Button(
                                    onClick = {
                                        LanServerConfig.save(true, LanServerConfig.port, LanServerConfig.pin, LanServerConfig.serverName)
                                        LanHostPlatform.syncServerState()
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Bật phát dữ liệu trên Máy cũ này (PIN: ${LanServerConfig.pin})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "🅱️ Nếu ĐÂY LÀ MÁY MỚI (muốn nhận toàn bộ dữ liệu từ Máy cũ):",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Kéo trọn vẹn 100% Bàn/Sân, Thực đơn, Kho XNT, Định lượng, Công nợ NCC, Nhân sự, Hóa đơn & Sổ chi phí vận hành chỉ trong vài giây:",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = oldPcHost,
                                    onValueChange = { oldPcHost = it },
                                    label = { Text("IP Máy cũ (VD: 192.168.1.15)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.4f)
                                )
                                OutlinedTextField(
                                    value = oldPcPort,
                                    onValueChange = { oldPcPort = it.filter { ch -> ch.isDigit() } },
                                    label = { Text("Cổng") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(0.7f)
                                )
                            }

                            OutlinedTextField(
                                value = oldPcPin,
                                onValueChange = { oldPcPin = it.trim() },
                                label = { Text("Mã PIN 6 số hiển thị trên Máy cũ (*)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    isBusy = true
                                    statusBanner = null
                                    scope.launch {
                                        val portNum = oldPcPort.toIntOrNull() ?: AppConfig.DEFAULT_MAY_QUAY_PORT
                                        val res = SqliteBackupManager.pullFullMigrationFromOldMachine(oldPcHost, portNum, oldPcPin)
                                        isBusy = false
                                        res.onSuccess { info ->
                                            statusBanner = true to "${info.title}\n${info.message}"
                                            reloadLocalInfo()
                                            onDataChanged()
                                        }.onFailure { err ->
                                            statusBanner = false to (err.message ?: "Không thể kéo dữ liệu từ Máy cũ!")
                                        }
                                    }
                                },
                                enabled = !isBusy && oldPcHost.isNotBlank() && oldPcPin.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Icon(Icons.Default.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("⚡ KÉO TOÀN BỘ DỮ LIỆU SANG MÁY NÀY", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                            }
                        }
                    }
                } else {
                    // TAB 2: KẾT NỐI MÁY CHỦ ĐỂ SAO LƯU / ĐỒNG BỘ
                    Text(
                        text = "Khi có Wi-Fi / 4G, bạn có thể kết nối tới máy chủ để đẩy bản sao lưu SQLite lên lưu trữ an toàn mà vẫn giữ chế độ chạy Offline trên máy.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            ServerType.FIREBASE to "🔥 Firebase Cloud",
                            ServerType.NOI_BO to "🏢 Máy chủ LAN"
                        ).forEach { (type, label) ->
                            val selected = remoteTargetType == type
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    remoteTargetType = type
                                    statusBanner = null
                                },
                                label = {
                                    Text(
                                        text = label,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 12.sp
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = maQuanInput,
                        onValueChange = { maQuanInput = it.uppercase() },
                        label = { Text("Mã quán / Chi nhánh") },
                        placeholder = { Text("QUAN01") },
                        leadingIcon = { Icon(Icons.Default.Storefront, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )

                    if (remoteTargetType == ServerType.FIREBASE) {
                        OutlinedTextField(
                            value = firebaseUrlInput,
                            onValueChange = { firebaseUrlInput = it },
                            label = { Text("URL Firebase Realtime Database") },
                            placeholder = { Text("https://xxx-default-rtdb.firebaseio.com") },
                            leadingIcon = { Icon(Icons.Default.CloudQueue, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = lanHostInput,
                                onValueChange = { lanHostInput = it },
                                label = { Text("IP Máy chủ LAN") },
                                placeholder = { Text("192.168.1.100") },
                                singleLine = true,
                                modifier = Modifier.weight(1.8f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            OutlinedTextField(
                                value = lanPortInput,
                                onValueChange = { lanPortInput = it.filter { c -> c.isDigit() } },
                                label = { Text("Cổng") },
                                placeholder = { Text("8081") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = lanUser,
                                onValueChange = { lanUser = it },
                                label = { Text("Tài khoản máy chủ") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            OutlinedTextField(
                                value = lanPass,
                                onValueChange = { lanPass = it },
                                label = { Text("Mật khẩu") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                    }

                    // Nút kiểm tra kết nối máy chủ trước khi sao lưu
                    OutlinedButton(
                        onClick = {
                            isBusy = true
                            statusBanner = null
                            scope.launch {
                                try {
                                    val client = HttpClient {
                                        install(HttpTimeout) {
                                            connectTimeoutMillis = 4_500
                                            requestTimeoutMillis = 7_000
                                        }
                                        expectSuccess = false
                                    }
                                    val testUrl = if (remoteTargetType == ServerType.FIREBASE) {
                                        "${firebaseUrlInput.trim().trimEnd('/')}/.json?shallow=true"
                                    } else {
                                        val built = AppConfig.buildLanUrl(lanHostInput, lanPortInput, lanProtocolInput)
                                        "$built/api/san/danh-sach"
                                    }
                                    val resp = try {
                                        client.get(testUrl)
                                    } finally {
                                        client.close()
                                    }
                                    if (resp.status.isSuccess()) {
                                        statusBanner = true to "Kết nối máy chủ thành công (HTTP ${resp.status.value})! Sẵn sàng sao lưu."
                                    } else {
                                        statusBanner = false to "Máy chủ phản hồi mã HTTP ${resp.status.value}"
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    val msg = AppDiagnosticLogger.rootCauseMessage(t)
                                    AppDiagnosticLogger.connection("Lỗi kiểm tra máy chủ sao lưu", msg, isError = true, tr = t)
                                    statusBanner = false to "Không thể kết nối máy chủ: $msg"
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Kiểm tra kết nối máy chủ", fontSize = 12.5.sp)
                    }

                    // Nút Đẩy bản sao lưu SQLite lên máy chủ
                    Button(
                        onClick = {
                            isBusy = true
                            statusBanner = null
                            AppConfig.updateMaQuan(maQuanInput)
                            scope.launch {
                                val res = if (remoteTargetType == ServerType.FIREBASE) {
                                    AppConfig.updateFirebaseConfig(firebaseUrlInput)
                                    SqliteBackupManager.backupToFirebaseServer(firebaseUrlInput, maQuanInput)
                                } else {
                                    val port = lanPortInput.toIntOrNull() ?: 0
                                    AppConfig.updateLanConfig(lanHostInput, port, lanProtocolInput)
                                    val built = AppConfig.buildLanUrl(lanHostInput, port, lanProtocolInput)
                                    SqliteBackupManager.backupToLanServer(built, maQuanInput, lanUser, lanPass)
                                }
                                isBusy = false
                                res.onSuccess { info ->
                                    statusBanner = true to "${info.title}\n${info.message}"
                                    reloadLocalInfo()
                                }.onFailure { err ->
                                    statusBanner = false to (err.message ?: "Sao lưu lên máy chủ thất bại!")
                                }
                            }
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Đang đồng bộ lên máy chủ...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sao lưu dữ liệu SQLite lên Máy chủ", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        }
                    }

                    // Nút chiều ngược lại: Tải dữ liệu từ máy chủ về SQLite
                    OutlinedButton(
                        onClick = {
                            isBusy = true
                            statusBanner = null
                            AppConfig.updateMaQuan(maQuanInput)
                            scope.launch {
                                val targetUrl = if (remoteTargetType == ServerType.FIREBASE) {
                                    AppConfig.updateFirebaseConfig(firebaseUrlInput)
                                    firebaseUrlInput
                                } else {
                                    val port = lanPortInput.toIntOrNull() ?: 0
                                    AppConfig.updateLanConfig(lanHostInput, port, lanProtocolInput)
                                    AppConfig.buildLanUrl(lanHostInput, port, lanProtocolInput)
                                }
                                val res = SqliteBackupManager.pullServerDataIntoSqlite(remoteTargetType, targetUrl, maQuanInput)
                                isBusy = false
                                res.onSuccess { info ->
                                    statusBanner = true to "${info.title}\n${info.message}"
                                    reloadLocalInfo()
                                    onDataChanged()
                                }.onFailure { err ->
                                    statusBanner = false to (err.message ?: "Không thể tải dữ liệu từ máy chủ!")
                                }
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tải Bàn & Thực đơn từ Máy chủ về SQLite", fontSize = 12.sp)
                    }
                }

                // Hiển thị kết quả thực hiện
                if (statusBanner != null) {
                    val (ok, msg) = statusBanner!!
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (ok) Color(0xFF10B981).copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(
                            1.dp,
                            if (ok) Color(0xFF10B981).copy(alpha = 0.4f) else MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(if (ok) "✅" else "⚠️", fontSize = 15.sp)
                            Text(
                                text = msg,
                                fontSize = 12.sp,
                                color = if (ok) Color(0xFF065F46) else MaterialTheme.colorScheme.onErrorContainer,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }
        }
    }

    ConnectionLoadingDialog(
        visible = isBusy,
        title = "Đang xử lý Sao lưu & Kết nối...",
        message = "Đang giao tiếp với tệp SQLite / máy chủ đồng bộ, vui lòng đợi..."
    )
}
