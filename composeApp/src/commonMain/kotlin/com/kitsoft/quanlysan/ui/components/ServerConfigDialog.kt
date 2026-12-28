package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.ServerConfigSync
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.AdaptiveSheet
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import io.ktor.client.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ServerConfigDialog(
    onDismissRequest: () -> Unit,
    onConfigApplied: () -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val licStatus by LicenseManager.statusFlow.collectAsState()
    val canSelectProServer = licStatus.canSelectServer

    var selectedType by remember {
        mutableStateOf(if (licStatus.canSelectServer) AppConfig.serverType else ServerType.SQLITE_LOCAL)
    }
    LaunchedEffect(canSelectProServer) {
        if (!canSelectProServer) {
            selectedType = ServerType.SQLITE_LOCAL
        }
    }
    var lanProtocolInput by remember { mutableStateOf(AppConfig.lanProtocol) }
    var lanHostInput by remember { mutableStateOf(AppConfig.lanHost) }
    var lanPortInput by remember { mutableStateOf(if (AppConfig.lanPort > 0) AppConfig.lanPort.toString() else "") }

    var mayQuayHostInput by remember { mutableStateOf(AppConfig.mayQuayHost) }
    var mayQuayPortInput by remember { mutableStateOf(AppConfig.mayQuayPort.toString()) }
    var mayQuayPinInput by remember { mutableStateOf(AppConfig.mayQuayPin) }
    var mayQuayNameInput by remember { mutableStateOf(AppConfig.mayQuayName) }

    var firebaseUrlInput by remember { mutableStateOf(AppConfig.firebaseUrl) }
    var firebaseProjectIdInput by remember { mutableStateOf(AppConfig.firebaseProjectId) }
    var selectedBusinessModel by remember { mutableStateOf(AppConfig.businessModel) }
    var loadSampleOnApply by remember { mutableStateOf(false) }

    var isTestingConnection by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    fun testConnection() {
        isTestingConnection = true
        testResult = null
        coroutineScope.launch {
            try {
                when (selectedType) {
                    ServerType.SQLITE_LOCAL -> {
                        val stats = LocalSqliteService.getDatabaseStats()
                        testResult = true to "SQLite cục bộ ổn định! Đang lưu ${stats.sanCount} bàn/sân, ${stats.menuCount} món (${(stats.sizeBytes / 1024L).coerceAtLeast(1L)} KB)."
                    }
                    ServerType.MAY_QUAY -> {
                        val port = mayQuayPortInput.trim().toIntOrNull() ?: AppConfig.DEFAULT_MAY_QUAY_PORT
                        val res = PosLanClient.testConnection(mayQuayHostInput.trim(), port, mayQuayPinInput.trim())
                        res.onSuccess { info ->
                            mayQuayNameInput = info.name
                            testResult = true to "Kết nối Máy quầy '${info.name}' (${mayQuayHostInput.trim()}:$port) & xác thực mã PIN thành công!"
                        }.onFailure { err ->
                            testResult = false to (err.message ?: "Không kết nối được Máy quầy!")
                        }
                    }
                    ServerType.NOI_BO -> {
                        val targetUrl = AppConfig.buildLanUrl(lanHostInput, lanPortInput, lanProtocolInput)
                        val client = HttpClient {
                            install(HttpTimeout) {
                                connectTimeoutMillis = 4_500
                                requestTimeoutMillis = 6_500
                            }
                            expectSuccess = false
                        }
                        val response = try {
                            client.get("$targetUrl/api/san/danh-sach")
                        } finally {
                            client.close()
                        }
                        testResult = if (response.status.isSuccess()) {
                            true to "Kết nối máy chủ LAN thành công (HTTP ${response.status.value})"
                        } else {
                            false to "Máy chủ phản hồi lỗi HTTP ${response.status.value}"
                        }
                    }
                    ServerType.FIREBASE -> {
                        val targetUrl = firebaseUrlInput.trim().trimEnd('/')
                        val client = HttpClient {
                            install(HttpTimeout) {
                                connectTimeoutMillis = 5_000
                                requestTimeoutMillis = 7_500
                            }
                            expectSuccess = false
                        }
                        val response = try {
                            client.get("$targetUrl/.json?shallow=true")
                        } finally {
                            client.close()
                        }
                        testResult = if (response.status.isSuccess()) {
                            true to "Kết nối Firebase Cloud thành công!"
                        } else {
                            false to "Firebase phản hồi mã lỗi ${response.status.value}"
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = AppDiagnosticLogger.rootCauseMessage(t)
                AppDiagnosticLogger.connection("Kiểm tra kết nối thất bại (${selectedType.name})", msg, isError = true, tr = t)
                testResult = false to msg
            } finally {
                isTestingConnection = false
            }
        }
    }

    AdaptiveSheet(
        title = "THIẾT LẬP DỮ LIỆU & KẾT NỐI",
        subtitle = "Chọn Máy quầy Wi-Fi, SQLite trong máy, LAN hoặc Cloud",
        emoji = "🌐",
        maxWidth = 540.dp,
        onDismissRequest = onDismissRequest
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ServerType.entries.forEach { type ->
                val isLockedByFree = !canSelectProServer && type != ServerType.SQLITE_LOCAL
                FilterPill(
                    label = if (isLockedByFree) "🔒 ${type.shortLabel}" else "${type.icon} ${type.shortLabel}",
                    selected = selectedType == type,
                    color = if (isLockedByFree) PosColors.Slate else MaterialTheme.colorScheme.primary,
                    onClick = {
                        if (isLockedByFree) {
                            selectedType = ServerType.SQLITE_LOCAL
                            testResult = false to "Vui lòng đăng nhập Tài khoản Cửa hàng đã cấp để kết nối Máy chủ (${type.shortLabel})."
                        } else {
                            selectedType = type
                            testResult = null
                        }
                    }
                )
            }
        }

        when (selectedType) {
            ServerType.MAY_QUAY -> {
                MayQuayConnectFields(
                    host = mayQuayHostInput,
                    onHostChange = { mayQuayHostInput = it },
                    portStr = mayQuayPortInput,
                    onPortChange = { mayQuayPortInput = it },
                    pin = mayQuayPinInput,
                    onPinChange = { mayQuayPinInput = it },
                    onScannedAndApplied = { info ->
                        mayQuayNameInput = info.name
                    }
                )
            }

            ServerType.NOI_BO -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var expandedProtocol by remember { mutableStateOf(false) }
                    Box {
                        OutlinedCard(
                            onClick = { expandedProtocol = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(56.dp).width(98.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(lanProtocolInput.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                        }
                        DropdownMenu(expanded = expandedProtocol, onDismissRequest = { expandedProtocol = false }) {
                            DropdownMenuItem(text = { Text("HTTP (LAN)") }, onClick = { lanProtocolInput = "http"; expandedProtocol = false })
                            DropdownMenuItem(text = { Text("HTTPS (Bảo mật)") }, onClick = { lanProtocolInput = "https"; expandedProtocol = false })
                        }
                    }

                    OutlinedTextField(
                        value = lanHostInput,
                        onValueChange = { lanHostInput = it },
                        label = { Text("IP Máy chủ Spring Boot") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = lanPortInput,
                    onValueChange = { lanPortInput = it },
                    label = { Text("Cổng (Port)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            ServerType.FIREBASE -> {
                OutlinedTextField(
                    value = firebaseUrlInput,
                    onValueChange = { firebaseUrlInput = it },
                    label = { Text("URL Firebase Realtime Database") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = firebaseProjectIdInput,
                    onValueChange = { firebaseProjectIdInput = it },
                    label = { Text("Firebase Project ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            ServerType.SQLITE_LOCAL -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PosColors.EmeraldBg,
                    border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "💾 Lưu trực tiếp vào tệp SQLite trên thiết bị (chế độ WAL an toàn). Trên máy tính thu ngân, bạn có thể bật thêm công tắc \"Máy chủ nội bộ\" để các điện thoại kết nối vào!",
                        fontSize = 12.sp,
                        color = PosColors.EmeraldDark,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                BusinessModel.entries.forEach { bm ->
                    val isBm = selectedBusinessModel == bm
                    Surface(
                        onClick = {
                            if (selectedBusinessModel != bm && bm != AppConfig.businessModel) {
                                loadSampleOnApply = true
                            }
                            selectedBusinessModel = bm
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isBm) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(if (isBm) 1.5.dp else 1.dp, if (isBm) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(bm.icon, fontSize = 20.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.title, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(bm.description, fontSize = 11.sp, color = PosColors.TextMuted)
                            }
                            RadioButton(
                                selected = isBm,
                                onClick = {
                                    if (selectedBusinessModel != bm && bm != AppConfig.businessModel) {
                                        loadSampleOnApply = true
                                    }
                                    selectedBusinessModel = bm
                                }
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().clickable { loadSampleOnApply = !loadSampleOnApply }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = loadSampleOnApply,
                            onCheckedChange = { loadSampleOnApply = it }
                        )
                        Text(
                            text = "Nạp dữ liệu mẫu từ JSON (${selectedBusinessModel.presetJsonFile})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (testResult != null) {
            val (success, msg) = testResult!!
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (success) PosColors.EmeraldBg else PosColors.RoseBg,
                border = BorderStroke(1.dp, (if (success) PosColors.Emerald else PosColors.Rose).copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = (if (success) "✅ " else "⚠️ ") + msg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (success) PosColors.EmeraldDark else PosColors.Rose,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        OutlinedButton(
            onClick = { testConnection() },
            enabled = !isTestingConnection,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(42.dp)
        ) {
            if (isTestingConnection) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Đang kiểm tra...")
            } else {
                Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Kiểm tra kết nối & Mã PIN", fontWeight = FontWeight.SemiBold)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDismissRequest,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(0.9f).height(44.dp)
            ) {
                Text("Đóng")
            }

            Button(
                onClick = {
                    when (selectedType) {
                        ServerType.MAY_QUAY -> {
                            val p = mayQuayPortInput.trim().toIntOrNull() ?: AppConfig.DEFAULT_MAY_QUAY_PORT
                            AppConfig.updateMayQuayConfig(mayQuayHostInput, p, mayQuayPinInput, mayQuayNameInput)
                        }
                        ServerType.NOI_BO -> {
                            val port = lanPortInput.trim().toIntOrNull() ?: 0
                            AppConfig.updateLanConfig(lanHostInput, port, lanProtocolInput)
                        }
                        ServerType.FIREBASE -> {
                            AppConfig.updateFirebaseConfig(firebaseUrlInput, firebaseProjectIdInput)
                        }
                        ServerType.SQLITE_LOCAL -> {
                            AppConfig.updateBusinessModel(selectedBusinessModel)
                            ThemePreferences.saveLayoutAndUnit(
                                ThemePreferences.gridColumns,
                                selectedBusinessModel.unitTitle,
                                selectedBusinessModel.unitLower
                            )
                        }
                    }
                    val finalType = if (!canSelectProServer) ServerType.SQLITE_LOCAL else selectedType
                    AppDiagnosticLogger.connection("Áp dụng cấu hình kết nối mới", "Loại=${finalType.name}")
                    AppConfig.switchServerType(finalType)
                    ThemePreferences.serverBaseUrl = AppConfig.baseUrl
                    if (finalType == ServerType.SQLITE_LOCAL && loadSampleOnApply) {
                        ServerConfigSync.doiMoHinhKinhDoanhAsync(
                            model = selectedBusinessModel,
                            columns = ThemePreferences.gridColumns,
                            resetExistingData = true,
                            onSuccess = { onConfigApplied() }
                        )
                    } else {
                        onConfigApplied()
                    }
                    onDismissRequest()
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1.4f).height(44.dp)
            ) {
                Text("Lưu & Áp dụng", fontWeight = FontWeight.Bold)
            }
        }
    }

    ConnectionLoadingDialog(
        visible = isTestingConnection,
        title = "Đang kiểm tra kết nối...",
        message = "Đang gửi tín hiệu kiểm tra tới ${selectedType.title} và xác thực thông số kết nối..."
    )
}
