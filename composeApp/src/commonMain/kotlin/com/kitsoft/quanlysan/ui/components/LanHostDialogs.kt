package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.LanServerConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.lan.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.AdaptiveSheet
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.ui.design.PosCard
import com.kitsoft.quanlysan.ui.design.StatusPill
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Khối nhập & kết nối Máy quầy dùng chung cho Màn hình Đăng nhập, Hộp thoại Kết nối và Cài đặt:
 *  1. Nút Quét mã QR (trên Android)
 *  2. Nút Tự tìm máy chủ trong Wi-Fi (UDP + quét dải LAN)
 *  3. Ô nhập tay IP + Cổng + Mã PIN (dự phòng khi không quét được QR)
 */
@Composable
fun MayQuayConnectFields(
    host: String,
    onHostChange: (String) -> Unit,
    portStr: String,
    onPortChange: (String) -> Unit,
    pin: String,
    onPinChange: (String) -> Unit,
    onScannedAndApplied: ((PosConnectInfo) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var isDiscovering by remember { mutableStateOf(false) }
    var discoveredList by remember { mutableStateOf<List<DiscoveredLanServer>>(emptyList()) }
    var feedbackMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = PosColors.BlueBg,
            border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "📡 Kết nối Máy quầy cùng mạng Wi-Fi",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.Blue
                )
                Text(
                    text = "Quét mã QR hiển thị trên màn hình máy tính quầy, bấm Tự tìm hoặc nhập IP + Mã PIN. Khi mất Wi-Fi vẫn gọi món tạm được, tính tiền bắt buộc có mạng.",
                    fontSize = 11.5.sp,
                    color = PosColors.TextSecondary
                )
            }
        }

        // Hàng nút nhanh: Quét QR + Tự tìm trong mạng Wi-Fi
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (LanHostPlatform.canScanQr) {
                Button(
                    onClick = {
                        feedbackMessage = null
                        LanHostPlatform.startQrScan(
                            onResult = { raw ->
                                val parsed = PosConnectInfo.parse(
                                    raw,
                                    portStr.toIntOrNull() ?: AppConfig.DEFAULT_MAY_QUAY_PORT
                                )
                                if (parsed != null) {
                                    onHostChange(parsed.host)
                                    onPortChange(parsed.port.toString())
                                    if (parsed.pin.isNotBlank()) onPinChange(parsed.pin)
                                    feedbackMessage = true to "Đã quét mã QR: ${parsed.name.ifBlank { parsed.host }} (${parsed.host}:${parsed.port})"
                                    onScannedAndApplied?.invoke(parsed)
                                } else {
                                    feedbackMessage = false to "Mã QR không đúng định dạng KitPOS. Vui lòng nhập IP bên dưới."
                                }
                            },
                            onError = { errMsg ->
                                feedbackMessage = false to errMsg
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.weight(1.1f).height(44.dp)
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Quét mã QR", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            OutlinedButton(
                onClick = {
                    isDiscovering = true
                    feedbackMessage = null
                    scope.launch {
                        try {
                            val port = portStr.trim().toIntOrNull() ?: AppConfig.DEFAULT_MAY_QUAY_PORT
                            val found = LanHostPlatform.discoverServersOnLan(fallbackPort = port)
                            discoveredList = found
                            if (found.size == 1) {
                                val s = found.first()
                                onHostChange(s.host)
                                onPortChange(s.port.toString())
                                feedbackMessage = true to "Đã tìm thấy '${s.name}' (${s.host}:${s.port})! Hãy nhập mã PIN."
                            } else if (found.isEmpty()) {
                                feedbackMessage = false to "Chưa dò thấy tự động — hãy nhập trực tiếp IP hiện trên góc trên Máy chủ."
                            } else {
                                feedbackMessage = true to "Tìm thấy ${found.size} máy chủ, hãy chạm chọn bên dưới."
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            val errMsg = AppDiagnosticLogger.rootCauseMessage(t)
                            AppDiagnosticLogger.connection("Lỗi khi tự tìm IP Máy quầy", errMsg, isError = true, tr = t)
                            feedbackMessage = false to "Không thể dò tự động ($errMsg). Vui lòng nhập trực tiếp IP Máy chủ."
                        } finally {
                            isDiscovering = false
                        }
                    }
                },
                enabled = !isDiscovering,
                shape = RoundedCornerShape(11.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier.weight(1f).height(44.dp)
            ) {
                if (isDiscovering) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Đang dò...", fontSize = 12.5.sp, maxLines = 1)
                } else {
                    Icon(Icons.Default.WifiFind, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tự tìm IP", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }

        // Danh sách máy chủ tìm thấy
        if (discoveredList.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                discoveredList.forEach { srv ->
                    val selected = host == srv.host && portStr == srv.port.toString()
                    PosCard(
                        onClick = {
                            onHostChange(srv.host)
                            onPortChange(srv.port.toString())
                        },
                        borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("🖥️ ${srv.name}", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("${srv.host}:${srv.port}", fontSize = 11.5.sp, color = PosColors.TextMuted)
                            }
                            StatusPill(if (selected) "Đã chọn" else "Chọn", MaterialTheme.colorScheme.primary, filled = selected)
                        }
                    }
                }
            }
        }

        if (feedbackMessage != null) {
            val (ok, msg) = feedbackMessage!!
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (ok) PosColors.EmeraldBg else PosColors.AmberBg,
                border = BorderStroke(1.dp, (if (ok) PosColors.Emerald else PosColors.Amber).copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = (if (ok) "✅ " else "💡 ") + msg,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (ok) PosColors.EmeraldDark else Color(0xFF92400E),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }

        // Nhập thủ công IP + Cổng + Mã PIN (luôn sẵn sàng nếu không quét được QR)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = host,
                onValueChange = onHostChange,
                label = { Text("IP Máy chủ") },
                placeholder = { Text("192.168.1.15") },
                leadingIcon = { Icon(Icons.Default.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1.85f)
            )

            OutlinedTextField(
                value = portStr,
                onValueChange = { onPortChange(it.filter { ch -> ch.isDigit() }) },
                label = { Text("Cổng") },
                placeholder = { Text("8686") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = pin,
            onValueChange = { onPinChange(it.trim()) },
            label = { Text("Mã PIN ghép nối (xem trên Máy chủ)") },
            placeholder = { Text("Nhập mã PIN 6 số...") },
            leadingIcon = { Icon(Icons.Default.Pin, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }

    ConnectionLoadingDialog(
        visible = isDiscovering,
        title = "Đang dò tìm Máy quầy",
        message = "Đang quét mạng Wi-Fi nội bộ (UDP & HTTP) để tìm địa chỉ IP Máy chủ..."
    )
}

/**
 * Hộp thoại hiển thị trên Máy tính quầy (khi bấm vào dải IP phía trên Header hoặc trong Cài đặt):
 *  - Cho phép bật ngay chế độ Máy chủ, hiện Mã QR lớn, Địa chỉ IP, Cổng, Mã PIN và các điện thoại đang kết nối.
 */
@Composable
fun LanHostQrDialog(
    onDismissRequest: () -> Unit,
    onOpenSettings: (() -> Unit)? = null
) {
    val isRunning by LanHostPlatform.isRunningFlow.collectAsState()
    val runningPort by LanHostPlatform.runningPortFlow.collectAsState()
    val localIps by LanHostPlatform.localIpsFlow.collectAsState()
    val clients by LanHostPlatform.connectedClientsFlow.collectAsState()
    val serverError by LanHostPlatform.serverErrorFlow.collectAsState()
    val isSwitching by LanHostPlatform.isSwitchingFlow.collectAsState()

    LaunchedEffect(Unit) {
        LanHostPlatform.refreshLocalIps()
    }

    var selectedIp by remember(localIps) {
        mutableStateOf(localIps.firstOrNull().orEmpty())
    }

    val activePort = if (isRunning) runningPort else LanServerConfig.port
    val connectInfo = remember(selectedIp, activePort, LanServerConfig.pin, LanServerConfig.displayName) {
        PosConnectInfo(
            host = selectedIp.ifBlank { "127.0.0.1" },
            port = activePort,
            pin = LanServerConfig.pin,
            name = LanServerConfig.displayName
        )
    }

    val qrBitmap = remember(connectInfo, isRunning) {
        if (selectedIp.isNotBlank()) {
            LanHostPlatform.generateQrImageBitmap(connectInfo.toQrString(), sizePx = 520)
        } else null
    }

    AdaptiveSheet(
        title = "MÁY CHỦ NỘI BỘ (MÁY QUẦY)",
        subtitle = "Điện thoại cùng Wi-Fi quét mã QR hoặc nhập IP + PIN bên dưới để bán hàng chung SQLite",
        emoji = "📡",
        maxWidth = 540.dp,
        onDismissRequest = onDismissRequest
    ) {
        // Công tắc bật/tắt nhanh ngay trên hộp thoại
        PosCard(
            containerColor = if (isRunning) PosColors.EmeraldBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            borderColor = if (isRunning) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isRunning) "🟢 Đang phát Máy chủ trên cổng $runningPort" else "⚪ Chế độ Máy chủ đang tắt",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isRunning) PosColors.EmeraldDark else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isRunning)
                            "Dữ liệu ghi tập trung vào SQLite của máy tính này"
                        else
                            "Bật công tắc để điện thoại nhân viên kết nối vào máy tính này",
                        fontSize = 12.sp,
                        color = PosColors.TextSecondary
                    )
                }
                Switch(
                    checked = LanServerConfig.enabled,
                    enabled = !isSwitching,
                    onCheckedChange = { enabled ->
                        if (enabled && AppConfig.serverType != ServerType.SQLITE_LOCAL) {
                            AppConfig.switchServerType(ServerType.SQLITE_LOCAL)
                        }
                        LanServerConfig.save(
                            enabled = enabled,
                            port = LanServerConfig.port,
                            pin = LanServerConfig.pin,
                            serverName = LanServerConfig.serverName
                        )
                        LanHostPlatform.syncServerState()
                    }
                )
            }
        }

        if (serverError != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = PosColors.RoseBg,
                border = BorderStroke(1.dp, PosColors.Rose),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "⚠️ $serverError",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.Rose,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (localIps.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Chọn card mạng:", fontSize = 12.sp, color = PosColors.TextMuted)
                localIps.forEach { ip ->
                    FilterPill(
                        label = ip,
                        selected = selectedIp == ip,
                        onClick = { selectedIp = ip }
                    )
                }
            }
        }

        // Khung QR + Thông số IP / Cổng / PIN to rõ
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (qrBitmap != null && isRunning) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(186.dp)
                ) {
                    Image(
                        bitmap = qrBitmap,
                        contentDescription = "Mã QR kết nối Máy quầy",
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InfoParamBox("ĐỊA CHỈ IP MÁY CHỦ", selectedIp.ifBlank { "Chưa có mạng LAN" }, MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoParamBox("CỔNG", "$activePort", PosColors.Blue, Modifier.weight(1f))
                    InfoParamBox("MÃ PIN", LanServerConfig.pin, PosColors.EmeraldDark, Modifier.weight(1.2f))
                }
                Text(
                    text = "Trên điện thoại: chọn tab \"📡 Máy quầy\" → bấm \"Quét mã QR\" hoặc nhập 3 thông số trên.",
                    fontSize = 11.5.sp,
                    color = PosColors.TextMuted
                )
            }
        }

        // Danh sách các điện thoại đang kết nối
        PosCard {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📱 Thiết bị đang kết nối (${clients.size})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = { LanHostPlatform.refreshLocalIps() }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = "Làm mới IP", modifier = Modifier.size(16.dp))
                    }
                }

                if (clients.isEmpty()) {
                    Text(
                        text = "Chưa có điện thoại nào kết nối.",
                        fontSize = 12.sp,
                        color = PosColors.TextMuted
                    )
                } else {
                    clients.forEach { cl ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (cl.sseConnected) PosColors.Emerald else PosColors.Amber)
                            )
                            Text(
                                text = cl.deviceName,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(cl.ip, fontSize = 11.5.sp, color = PosColors.TextMuted)
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (onOpenSettings != null) {
                OutlinedButton(
                    onClick = {
                        onDismissRequest()
                        onOpenSettings()
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(44.dp)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Đổi Cổng / Mã PIN", fontWeight = FontWeight.SemiBold)
                }
            }

            Button(
                onClick = onDismissRequest,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(44.dp)
            ) {
                Text("Đóng", fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun InfoParamBox(label: String, value: String, color: Color, modifier: Modifier = Modifier.fillMaxWidth()) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.28f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PosColors.TextMuted)
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1)
        }
    }
}
